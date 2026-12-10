package com.qvault.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Metadata and encrypted offline OCR text for a scanned or imported document.
 * The raw PDF/image bytes are stored outside SQLite in chunked AES-256-GCM `.qblob` files,
 * each encrypted with its own unique 256-bit DEK wrapped by `K_doc_root` (`wrappedDek`).
 */
@Entity(
    tableName = "documents",
    indices = [
        Index(value = ["category"]),
        Index(value = ["title"]),
        Index(value = ["updatedAt"]),
    ],
)
data class DocumentEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: String = "General", // ID, Passport, Financial, Medical, Legal, General
    val mimeType: String = "application/pdf",
    val pageCount: Int = 1,
    val fileSizeBytes: Long = 0L,
    val blobFileName: String,
    val thumbnailBlobName: String? = null,
    val wrappedDek: ByteArray,
    val wrappedThumbnailDek: ByteArray? = null,
    val ocrText: String = "",
    val tags: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DocumentEntity) return false
        return id == other.id &&
            title == other.title &&
            blobFileName == other.blobFileName &&
            wrappedDek.contentEquals(other.wrappedDek)
    }

    override fun hashCode(): Int = id.hashCode()
}
