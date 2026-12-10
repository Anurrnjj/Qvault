package com.qvault.app.ui.screens

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.fragment.app.FragmentActivity
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.qvault.app.security.VaultSessionManager
import com.qvault.app.ui.components.EditorialSectionHeader
import com.qvault.app.ui.components.QuantumSynthesisPanel
import com.qvault.app.ui.components.StippleWaveCard
import com.qvault.app.ui.theme.QuantumEmerald
import com.qvault.app.ui.theme.VaultBorder
import com.qvault.app.ui.theme.VaultSurface
import com.qvault.app.ui.theme.VaultSurfaceElevated
import com.qvault.crypto.SecretBytes
import com.qvault.database.entity.DocumentEntity
import com.qvault.scanner.DocumentScannerFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

private val DOCUMENT_CATEGORIES = listOf("All", "ID / Passport", "Financial", "Medical", "Legal", "General")
private val DOCUMENT_PRESET_CATEGORIES = listOf("ID / Passport", "Financial", "Medical", "Legal", "General")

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
    var selectedCategory by remember { mutableStateOf("All") }
    val allDocuments by remember(searchQuery) { session.observeDocuments(searchQuery) }.collectAsState(initial = emptyList())
    val filteredDocuments = remember(allDocuments, selectedCategory) {
        if (selectedCategory == "All") allDocuments
        else allDocuments.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }

    var pendingSource by remember { mutableStateOf<PendingDocumentSource?>(null) }
    var viewingDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var deletingDoc by remember { mutableStateOf<DocumentEntity?>(null) }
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

    fun launchScanner() {
        statusError = null
        scope.launch {
            try {
                val sender = DocumentScannerFactory.getStartScanIntentSender(activity)
                scanLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } catch (e: Exception) {
                statusError = "Document scanner unavailable: ${e.message}. Use Import File instead."
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            EditorialSectionHeader(
                index = "02",
                label = "Documents",
                trailing = if (filteredDocuments.size == 1) "1 file" else "${filteredDocuments.size} files",
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 2.dp),
            )
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Search docs, tags, or OCR text",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = VaultSurface.copy(alpha = 0.76f),
                    unfocusedContainerColor = VaultSurface.copy(alpha = 0.72f),
                    unfocusedBorderColor = VaultBorder,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(DOCUMENT_CATEGORIES) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, maxLines = 1, softWrap = false) },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = QuantumEmerald.copy(alpha = 0.16f),
                            selectedLabelColor = QuantumEmerald,
                        ),
                    )
                }
            }

            if (statusError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = statusError!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { statusError = null }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            if (isProcessing) {
                QuantumSynthesisPanel(
                    title = "Sealing document",
                    subtitle = "OFFLINE OCR · AES-256-GCM",
                    compact = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }

            if (filteredDocuments.isEmpty() && !isProcessing) {
                val isVaultEmpty = searchQuery.isBlank() && selectedCategory == "All"
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 128.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    StippleWaveCard(
                        cornerRadius = 28.dp,
                        speed = 0.9f,
                        bioTint = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(310.dp)
                            .clickable(enabled = isVaultEmpty) { launchScanner() },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 28.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f)),
                                modifier = Modifier.size(54.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(
                                        imageVector = Icons.Default.DocumentScanner,
                                        contentDescription = null,
                                        tint = androidx.compose.ui.graphics.Color(0xFFF4F6FA),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = if (isVaultEmpty) "Scan your first document" else "No matching documents",
                                style = MaterialTheme.typography.titleLarge,
                                color = androidx.compose.ui.graphics.Color(0xFFF6F8FC),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (isVaultEmpty) {
                                    "Capture IDs, passports, or PDFs with auto-crop and offline searchable OCR"
                                } else {
                                    "Try another keyword from the document title or scanned text"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = androidx.compose.ui.graphics.Color(0xFFC8D2E6).copy(alpha = 0.84f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 140.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filteredDocuments, key = { it.id }) { doc ->
                        DocumentCard(
                            doc = doc,
                            session = session,
                            onClick = { viewingDoc = doc },
                            onDelete = { deletingDoc = doc },
                        )
                    }
                }
            }
        }

        // Bottom-right action cluster with explicit labels
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Surface(
                onClick = { importLauncher.launch(arrayOf("application/pdf", "image/*")) },
                shape = RoundedCornerShape(14.dp),
                color = VaultSurfaceElevated,
                border = BorderStroke(1.dp, VaultBorder),
                shadowElevation = 4.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Import File",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }

            ExtendedFloatingActionButton(
                onClick = { launchScanner() },
                containerColor = QuantumEmerald,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp),
                icon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                text = { Text("Scan Document", maxLines = 1) },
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

    deletingDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { deletingDoc = null },
            containerColor = VaultSurface,
            title = { Text("Securely Delete Document?") },
            text = {
                Text(
                    text = "\"${doc.title}\" and its encrypted blob will be overwritten and permanently removed from this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            session.deleteDocument(doc)
                            deletingDoc = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Wipe & Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingDoc = null }) { Text("Cancel") }
            },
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

    val pageLabel = if (doc.pageCount == 1) "1 page" else "${doc.pageCount} pages"

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VaultSurface.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.09f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = VaultSurfaceElevated,
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier.size(width = 52.dp, height = 66.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    val bmp = thumbBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Description,
                            contentDescription = null,
                            tint = QuantumEmerald,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${doc.category} • $pageLabel • ${formatSize(doc.fileSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (doc.ocrText.isNotBlank()) {
                    Text(
                        text = doc.ocrText.replace("\n", " ").trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Secure Delete",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
        containerColor = VaultSurface,
        title = {
            Text(
                text = "Encrypt & Save Document",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Document Title") },
                    placeholder = { Text("e.g. Passport, Insurance Card") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    DOCUMENT_PRESET_CATEGORIES.forEach { preset ->
                        FilterChip(
                            selected = category == preset,
                            onClick = { category = preset },
                            label = { Text(preset, maxLines = 1, softWrap = false) },
                            shape = RoundedCornerShape(10.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("Tags (optional)") },
                    placeholder = { Text("Comma separated") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Indexed locally with offline OCR and encrypted using a unique 256-bit AES-GCM key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title.ifBlank { "Scanned Document" }, category.ifBlank { "General" }, tags) },
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Encrypt & Save")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Cancel")
            }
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
    var copiedOcr by remember { mutableStateOf(false) }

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
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // Ensure the Dialog's dedicated window also blocks screenshots & screen recording
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VaultSurface)
                    .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${doc.category} • ${formatSize(doc.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close Viewer")
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = VaultSurface,
                divider = { HorizontalDivider(color = VaultBorder) },
            ) {
                val pageTabLabel = if (doc.pageCount == 1) "Document (1 page)" else "Document (${doc.pageCount} pages)"
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(pageTabLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("OCR Text", maxLines = 1) },
                )
            }

            if (selectedTab == 0) {
                when {
                    loading -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        QuantumSynthesisPanel(
                            title = "Decrypting pages",
                            subtitle = "AES-256-GCM STREAM",
                        )
                    }
                    errorMsg != null -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = errorMsg!!,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                    else -> LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        itemsIndexed(renderedPages) { index, bmp ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (renderedPages.size > 1) {
                                    Text(
                                        text = "Page ${index + 1} of ${renderedPages.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, VaultBorder),
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Page ${index + 1}",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (doc.ocrText.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        OutlinedButton(
                            onClick = {
                                session.clipboard.copySensitive("${doc.title} OCR", doc.ocrText, 30)
                                copiedOcr = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Icon(
                                imageVector = if (copiedOcr) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (copiedOcr) "Copied (auto-wipes in 30s)" else "Copy Extracted Text",
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VaultSurface,
                            border = BorderStroke(1.dp, VaultBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = doc.ocrText,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No OCR text was detected on this document.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
