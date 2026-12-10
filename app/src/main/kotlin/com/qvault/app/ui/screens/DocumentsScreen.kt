package com.qvault.app.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.qvault.app.security.VaultSessionManager
import com.qvault.crypto.SecretBytes
import com.qvault.database.entity.DocumentEntity
import com.qvault.scanner.DocumentScannerFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

private sealed interface PendingDocumentSource {
    data class Scanned(val result: GmsDocumentScanningResult) : PendingDocumentSource
    data class Imported(val uri: Uri) : PendingDocumentSource
}

@Composable
fun DocumentsScreen(
    activity: FragmentActivity,
    session: VaultSessionManager,
) {
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    val documents by remember(searchQuery) { session.observeDocuments(searchQuery) }.collectAsState(initial = emptyList())
    var pendingSource by remember { mutableStateOf<PendingDocumentSource?>(null) }
    var viewingDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }

    val scanLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val scanResult = DocumentScannerFactory.parseResult(activityResult.data)
            if (scanResult != null) {
                pendingSource = PendingDocumentSource.Scanned(scanResult)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingSource = PendingDocumentSource.Imported(uri)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search docs, tags, or scanned OCR text...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            if (statusError != null) {
                Text(
                    text = statusError!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (isProcessing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Running offline OCR & encrypting with AES-256-GCM...")
                }
            }

            if (documents.isEmpty() && !isProcessing) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (searchQuery.isBlank()) {
                            "No encrypted documents yet.\nTap Scan Document to capture IDs, passports, or PDFs."
                        } else {
                            "No matching documents or OCR text found."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(documents, key = { it.id }) { doc ->
                        DocumentCard(
                            doc = doc,
                            session = session,
                            onClick = { viewingDoc = doc },
                            onDelete = { scope.launch { session.deleteDocument(doc) } },
                        )
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            SmallFloatingActionButton(
                onClick = {
                    importLauncher.launch(arrayOf("application/pdf", "image/*"))
                },
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = "Import PDF or Image")
            }

            ExtendedFloatingActionButton(
                onClick = {
                    statusError = null
                    scope.launch {
                        try {
                            val sender = DocumentScannerFactory.getStartScanIntentSender(activity)
                            scanLauncher.launch(IntentSenderRequest.Builder(sender).build())
                        } catch (e: Exception) {
                            statusError = "Document scanner unavailable: ${e.message}. Use Import button instead."
                        }
                    }
                },
                icon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                text = { Text("Scan Document") },
            )
        }
    }

    pendingSource?.let { source ->
        DocumentSaveMetadataDialog(
            onDismiss = { pendingSource = null },
            onConfirm = { title, category, tags ->
                pendingSource = null
                isProcessing = true
                statusError = null
                scope.launch {
                    try {
                        when (source) {
                            is PendingDocumentSource.Scanned ->
                                session.ingestScannedDocument(source.result, title, category, tags)
                            is PendingDocumentSource.Imported ->
                                session.ingestImportedDocument(source.uri, title, category, tags)
                        }
                    } catch (e: Exception) {
                        statusError = "Failed to encrypt document: ${e.message}"
                    } finally {
                        isProcessing = false
                    }
                }
            },
        )
    }

    viewingDoc?.let { doc ->
        SecureDocumentViewerDialog(
            activity = activity,
            doc = doc,
            session = session,
            onDismiss = { viewingDoc = null },
        )
    }
}

@Composable
private fun DocumentCard(
    doc: DocumentEntity,
    session: VaultSessionManager,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    var thumbBitmap by remember(doc.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(doc.id) {
        val bytes = session.readDecryptedThumbnailBytes(doc)
        if (bytes != null) {
            thumbBitmap = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            SecretBytes.zeroize(bytes)
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = thumbBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(doc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${doc.category} • ${doc.pageCount} page(s) • ${formatSize(doc.fileSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                if (doc.ocrText.isNotBlank()) {
                    Text(
                        text = doc.ocrText.replace("\n", " "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Secure Delete", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun DocumentSaveMetadataDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, category: String, tags: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("ID / Passport") }
    var tags by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Encrypt & Save Document") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Document Title") }, singleLine = true)
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category (Passport, Financial, Medical...)") }, singleLine = true)
                OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
                Text(
                    "Will be indexed with offline OCR and encrypted with a unique 256-bit DEK (AES-256-GCM).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(title.ifBlank { "Scanned Document" }, category.ifBlank { "General" }, tags) }) {
                Text("Encrypt & Save")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun SecureDocumentViewerDialog(
    activity: FragmentActivity,
    doc: DocumentEntity,
    session: VaultSessionManager,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var renderedPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(doc.id) {
        withContext(Dispatchers.IO) {
            var tempPdfFile: File? = null
            try {
                val plainBytes = session.readDecryptedDocumentBytes(doc)
                try {
                    if (doc.mimeType == "application/pdf") {
                        tempPdfFile = File.createTempFile("qv_view_", ".pdf", activity.cacheDir)
                        tempPdfFile.writeBytes(plainBytes)
                        val bitmaps = mutableListOf<Bitmap>()
                        ParcelFileDescriptor.open(tempPdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                            PdfRenderer(pfd).use { renderer ->
                                for (i in 0 until renderer.pageCount) {
                                    renderer.openPage(i).use { page ->
                                        val scale = (1400f / maxOf(page.width, page.height, 1)).coerceIn(1f, 2f)
                                        val bmp = Bitmap.createBitmap(
                                            (page.width * scale).toInt(),
                                            (page.height * scale).toInt(),
                                            Bitmap.Config.ARGB_8888,
                                        )
                                        bmp.eraseColor(Color.WHITE)
                                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        bitmaps += bmp
                                    }
                                }
                            }
                        }
                        renderedPages = bitmaps
                    } else {
                        val bmp = BitmapFactory.decodeByteArray(plainBytes, 0, plainBytes.size)
                        if (bmp != null) renderedPages = listOf(bmp)
                    }
                } finally {
                    SecretBytes.zeroize(plainBytes)
                    // Overwrite and immediately delete temporary PDF cache file
                    tempPdfFile?.let { file ->
                        runCatching {
                            val len = file.length()
                            if (len > 0) {
                                RandomAccessFile(file, "rws").use { raf ->
                                    raf.write(ByteArray(len.toInt()))
                                    raf.fd.sync()
                                }
                            }
                            file.delete()
                        }
                    }
                }
            } catch (e: Exception) {
                errorMsg = e.message ?: "Unable to decrypt document"
            } finally {
                loading = false
            }
        }
    }

    DisposableEffect(doc.id) {
        onDispose {
            renderedPages.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(doc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close Viewer")
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Document (${doc.pageCount}p)") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("OCR Text") })
            }

            if (selectedTab == 0) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    errorMsg != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
                    }
                    else -> LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(renderedPages) { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (doc.ocrText.isNotBlank()) {
                        OutlinedButton(
                            onClick = { session.clipboard.copySensitive("${doc.title} OCR", doc.ocrText, 30) },
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Extracted Text (30s auto-wipe)")
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(doc.ocrText, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text("No OCR text detected on this document.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
