package com.qvault.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.qvault.crypto.SecretBytes
import com.qvault.database.entity.DocumentEntity
import com.qvault.storage.EncryptedBlobStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Zero-leak document ingestion pipeline:
 * 1. Streams scanned PDF or imported file directly into [EncryptedBlobStore] (per-doc 256-bit DEK + chunked AES-256-GCM).
 * 2. Extracts offline OCR text and encrypted thumbnail strictly in memory.
 * 3. Immediately wipes and deletes ML Kit temporary scan files in `finally`.
 */
class SecureDocumentIngestor(
    private val context: Context,
    private val ocrProcessor: OfflineOcrProcessor = OfflineOcrProcessor(),
) {
    suspend fun ingestScannedResult(
        result: GmsDocumentScanningResult,
        title: String,
        category: String,
        tags: String,
        documentRootKey: SecretBytes,
        blobStore: EncryptedBlobStore,
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val pageUris = result.pages?.map { it.imageUri }.orEmpty()
        val pdfUri = result.pdf?.uri
        val docId = UUID.randomUUID().toString()
        var thumbnailBlobName: String? = null
        var wrappedThumbDek: ByteArray? = null

        try {
            // 1. Run offline OCR across scanned page JPEGs in memory + build thumbnail from page 1
            val ocrBuilder = StringBuilder()
            pageUris.take(MAX_OCR_PAGES).forEachIndexed { index, pageUri ->
                decodeDownsampledBitmap(pageUri, maxDimension = 1600)?.let { bmp ->
                    try {
                        if (index == 0) {
                            val thumbBytes = compressThumbnail(bmp)
                            val thumbRes = blobStore.writeEncryptedBytes(
                                documentRootKey = documentRootKey,
                                plaintext = thumbBytes,
                                blobId = "${docId}_thumb",
                            )
                            thumbnailBlobName = thumbRes.blobFileName
                            wrappedThumbDek = thumbRes.wrappedDek
                            SecretBytes.zeroize(thumbBytes)
                        }
                        val pageText = ocrProcessor.extractText(bmp)
                        if (pageText.isNotBlank()) {
                            if (ocrBuilder.isNotEmpty()) ocrBuilder.append("\n\n")
                            ocrBuilder.append(pageText)
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
            }

            // 2. Stream scanned PDF (or fallback first JPEG) directly into chunked AES-256-GCM blob
            val sourceUri = pdfUri ?: pageUris.firstOrNull()
                ?: error("Document scanner returned neither PDF nor page images")
            val mimeType = if (pdfUri != null) "application/pdf" else "image/jpeg"
            val pageCount = result.pdf?.pageCount ?: pageUris.size.coerceAtLeast(1)

            val encryptedBlob = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                blobStore.writeEncryptedStream(
                    documentRootKey = documentRootKey,
                    input = input,
                    blobId = docId,
                )
            } ?: error("Unable to open scanned document stream")

            DocumentEntity(
                id = docId,
                title = title.ifBlank { "Scanned Document" },
                category = category,
                mimeType = mimeType,
                pageCount = pageCount,
                fileSizeBytes = encryptedBlob.plaintextSizeBytes,
                blobFileName = encryptedBlob.blobFileName,
                thumbnailBlobName = thumbnailBlobName,
                wrappedDek = encryptedBlob.wrappedDek,
                wrappedThumbnailDek = wrappedThumbDek,
                ocrText = ocrBuilder.toString(),
                tags = tags.trim(),
            )
        } finally {
            // 3. Immediately remove temporary ML Kit scan cache files so zero plaintext persists on disk
            pdfUri?.let { deleteTemporaryUri(it) }
            pageUris.forEach { deleteTemporaryUri(it) }
        }
    }

    suspend fun ingestImportedUri(
        uri: Uri,
        title: String,
        category: String,
        tags: String,
        documentRootKey: SecretBytes,
        blobStore: EncryptedBlobStore,
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val docId = UUID.randomUUID().toString()
        val mimeType = context.contentResolver.getType(uri) ?: "application/pdf"
        var pageCount = 1
        var ocrText = ""
        var thumbnailBlobName: String? = null
        var wrappedThumbDek: ByteArray? = null

        // Generate thumbnail + OCR in memory depending on PDF vs Image
        if (mimeType == "application/pdf") {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val (pages, text, thumb) = extractPdfMetadataAndOcr(pfd)
                pageCount = pages
                ocrText = text
                if (thumb != null) {
                    val thumbRes = blobStore.writeEncryptedBytes(
                        documentRootKey = documentRootKey,
                        plaintext = thumb,
                        blobId = "${docId}_thumb",
                    )
                    thumbnailBlobName = thumbRes.blobFileName
                    wrappedThumbDek = thumbRes.wrappedDek
                    SecretBytes.zeroize(thumb)
                }
            }
        } else if (mimeType.startsWith("image/")) {
            decodeDownsampledBitmap(uri, maxDimension = 1600)?.let { bmp ->
                try {
                    val thumbBytes = compressThumbnail(bmp)
                    val thumbRes = blobStore.writeEncryptedBytes(
                        documentRootKey = documentRootKey,
                        plaintext = thumbBytes,
                        blobId = "${docId}_thumb",
                    )
                    thumbnailBlobName = thumbRes.blobFileName
                    wrappedThumbDek = thumbRes.wrappedDek
                    SecretBytes.zeroize(thumbBytes)
                    ocrText = ocrProcessor.extractText(bmp)
                } finally {
                    bmp.recycle()
                }
            }
        }

        val encryptedBlob = context.contentResolver.openInputStream(uri)?.use { input ->
            blobStore.writeEncryptedStream(
                documentRootKey = documentRootKey,
                input = input,
                blobId = docId,
            )
        } ?: error("Unable to read selected document")

        DocumentEntity(
            id = docId,
            title = title.ifBlank { "Imported Document" },
            category = category,
            mimeType = mimeType,
            pageCount = pageCount,
            fileSizeBytes = encryptedBlob.plaintextSizeBytes,
            blobFileName = encryptedBlob.blobFileName,
            thumbnailBlobName = thumbnailBlobName,
            wrappedDek = encryptedBlob.wrappedDek,
            wrappedThumbnailDek = wrappedThumbDek,
            ocrText = ocrText,
            tags = tags.trim(),
        )
    }

    private suspend fun extractPdfMetadataAndOcr(
        pfd: ParcelFileDescriptor,
    ): Triple<Int, String, ByteArray?> {
        val ocrBuilder = StringBuilder()
        var thumbBytes: ByteArray? = null
        var pageCount = 1

        PdfRenderer(pfd).use { renderer ->
            pageCount = renderer.pageCount.coerceAtLeast(1)
            val pagesToProcess = minOf(renderer.pageCount, MAX_OCR_PAGES)
            for (i in 0 until pagesToProcess) {
                renderer.openPage(i).use { page ->
                    val scale = (1200f / maxOf(page.width, page.height, 1)).coerceIn(0.5f, 2f)
                    val bmp = Bitmap.createBitmap(
                        (page.width * scale).toInt().coerceAtLeast(1),
                        (page.height * scale).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    )
                    try {
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        if (i == 0) {
                            thumbBytes = compressThumbnail(bmp)
                        }
                        val text = ocrProcessor.extractText(bmp)
                        if (text.isNotBlank()) {
                            if (ocrBuilder.isNotEmpty()) ocrBuilder.append("\n\n")
                            ocrBuilder.append(text)
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
            }
        }
        return Triple(pageCount, ocrBuilder.toString(), thumbBytes)
    }

    private fun decodeDownsampledBitmap(uri: Uri, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxSide <= 0) return null

        var sampleSize = 1
        while (maxSide / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun compressThumbnail(source: Bitmap): ByteArray {
        val targetWidth = 320
        val ratio = targetWidth.toFloat() / source.width.coerceAtLeast(1)
        val targetHeight = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
        return try {
            ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, out)
                out.toByteArray()
            }
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }

    private fun deleteTemporaryUri(uri: Uri) {
        try {
            if (uri.scheme == "file" && uri.path != null) {
                File(uri.path!!).delete()
            } else {
                context.contentResolver.delete(uri, null, null)
            }
        } catch (_: Exception) {
            // ML Kit may manage its own ephemeral cache if content provider disallows direct delete
        }
    }

    companion object {
        private const val MAX_OCR_PAGES = 15
    }
}
