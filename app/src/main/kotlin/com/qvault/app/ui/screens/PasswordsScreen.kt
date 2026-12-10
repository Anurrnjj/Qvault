package com.qvault.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.qvault.app.security.VaultSessionManager
import com.qvault.app.ui.components.EditorialSectionHeader
import com.qvault.app.ui.components.StippleWaveCard
import com.qvault.app.ui.theme.QuantumCyan
import com.qvault.app.ui.theme.QuantumEmerald
import com.qvault.app.ui.theme.VaultBorder
import com.qvault.app.ui.theme.VaultDanger
import com.qvault.app.ui.theme.VaultSurface
import com.qvault.app.ui.theme.VaultSurfaceElevated
import com.qvault.app.ui.theme.VaultWarning
import com.qvault.crypto.PasswordGenerator
import com.qvault.crypto.PasswordOptions
import com.qvault.crypto.PasswordStrength
import com.qvault.database.entity.PasswordEntryEntity
import kotlinx.coroutines.launch

private val PASSWORD_CATEGORIES = listOf("All", "Autofill", "General", "Finance", "Social", "Work")
private val PASSWORD_EDITOR_CATEGORIES = listOf("General", "Autofill", "Finance", "Social", "Work", "Other")

@Composable
fun PasswordsScreen(
    activity: FragmentActivity,
    session: VaultSessionManager,
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    val allPasswords by remember(searchQuery) { session.observePasswords(searchQuery) }.collectAsState(initial = emptyList())
    val filteredPasswords = remember(allPasswords, selectedCategory) {
        if (selectedCategory == "All") allPasswords
        else allPasswords.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }

    var expandedId by remember { mutableStateOf<String?>(null) }
    var editingEntry by remember { mutableStateOf<PasswordEntryEntity?>(null) }
    var deletingEntry by remember { mutableStateOf<PasswordEntryEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val autofillManager = remember { activity.getSystemService(AutofillManager::class.java) }
    var isAutofillEnabled by remember { mutableStateOf(autofillManager?.hasEnabledAutofillServices() == true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAutofillEnabled = autofillManager?.hasEnabledAutofillServices() == true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            EditorialSectionHeader(
                index = "01",
                label = "Passwords",
                trailing = if (filteredPasswords.size == 1) "1 login" else "${filteredPasswords.size} logins",
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 2.dp),
            )
            if (!isAutofillEnabled) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, QuantumCyan.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(QuantumCyan.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                tint = QuantumCyan,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Auto-Detect & Save",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Automatically detect, save, and fill logins in apps & browsers.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        FilledTonalButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                                    data = Uri.parse("package:${activity.packageName}")
                                }
                                runCatching { activity.startActivity(intent) }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("Enable", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Search titles, sites, usernames",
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
                items(PASSWORD_CATEGORIES) { cat ->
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

            if (filteredPasswords.isEmpty()) {
                val isVaultEmpty = searchQuery.isBlank() && selectedCategory == "All"
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 92.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    StippleWaveCard(
                        cornerRadius = 28.dp,
                        speed = 0.9f,
                        bioTint = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .clickable(enabled = isVaultEmpty) { showAddDialog = true },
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
                                        imageVector = Icons.Default.Key,
                                        contentDescription = null,
                                        tint = androidx.compose.ui.graphics.Color(0xFFF4F6FA),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = if (isVaultEmpty) "Add your first password" else "No matching logins",
                                style = MaterialTheme.typography.titleLarge,
                                color = androidx.compose.ui.graphics.Color(0xFFF6F8FC),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (isVaultEmpty) {
                                    "Tap here to create a login, or sign into any app to save it automatically"
                                } else {
                                    "Try a different keyword or switch back to the All filter"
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filteredPasswords, key = { it.id }) { entry ->
                        PasswordCard(
                            entry = entry,
                            expanded = expandedId == entry.id,
                            onToggleExpand = { expandedId = if (expandedId == entry.id) null else entry.id },
                            session = session,
                            onEdit = { editingEntry = entry },
                            onDelete = { deletingEntry = entry },
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = QuantumEmerald,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Password")
        }
    }

    if (showAddDialog || editingEntry != null) {
        PasswordEditorDialog(
            initialEntry = editingEntry,
            session = session,
            onDismiss = {
                showAddDialog = false
                editingEntry = null
            },
            onSave = { title, username, password, url, pkg, notes, category ->
                scope.launch {
                    session.savePassword(
                        id = editingEntry?.id,
                        title = title,
                        username = username,
                        password = password,
                        websiteUrl = url,
                        androidPackageName = pkg,
                        notes = notes,
                        category = category,
                    )
                    showAddDialog = false
                    editingEntry = null
                }
            },
        )
    }

    deletingEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { deletingEntry = null },
            containerColor = VaultSurface,
            title = { Text("Delete Password?") },
            text = {
                Text(
                    text = "Permanently remove \"${entry.title}\" (${entry.username.ifBlank { "no username" }}) from your encrypted vault?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            session.deletePassword(entry.id)
                            if (expandedId == entry.id) expandedId = null
                            deletingEntry = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingEntry = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun PasswordCard(
    entry: PasswordEntryEntity,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    session: VaultSessionManager,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var revealed by remember(entry.id, expanded) { mutableStateOf(false) }
    val decryptedPassword = remember(entry.id, revealed, entry.updatedAt) {
        if (revealed) runCatching { session.decryptPassword(entry) }.getOrDefault("") else ""
    }
    val decryptedNotes = remember(entry.id, expanded, entry.updatedAt) {
        if (expanded && entry.encryptedNotes != null) runCatching { session.decryptNotes(entry) }.getOrDefault("") else ""
    }
    val initial = entry.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VaultSurface.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, if (expanded) QuantumEmerald.copy(alpha = 0.45f) else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.09f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onToggleExpand),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Monogram badge
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(QuantumEmerald.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = QuantumEmerald,
                    )
                }

                Spacer(Modifier.width(12.dp))

                // Title / username / domain now gets generous width with zero crowding
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.username.isNotBlank()) {
                        Text(
                            text = entry.username,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val subtitleMeta = entry.normalizedDomain ?: entry.androidPackageName ?: entry.category
                    Text(
                        text = subtitleMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(4.dp))

                IconButton(
                    onClick = {
                        val secret = runCatching { session.decryptPassword(entry) }.getOrNull() ?: return@IconButton
                        session.clipboard.copySensitive(entry.title, secret, 30)
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy password",
                        tint = QuantumEmerald,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    // Password display box
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VaultSurfaceElevated,
                        border = BorderStroke(1.dp, VaultBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (revealed) decryptedPassword else "••••••••••••••••",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                color = if (revealed) QuantumEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { revealed = !revealed },
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    imageVector = if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (revealed) "Hide password" else "Reveal password",
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }

                    if (decryptedNotes.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = decryptedNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = VaultBorder.copy(alpha = 0.7f))
                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (entry.username.isNotBlank()) {
                            TextButton(
                                onClick = { session.clipboard.copySensitive("${entry.title} username", entry.username, 30) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy User", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = onEdit,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordEditorDialog(
    initialEntry: PasswordEntryEntity?,
    session: VaultSessionManager,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String?, String?, String?, String) -> Unit,
) {
    var title by remember { mutableStateOf(initialEntry?.title.orEmpty()) }
    var username by remember { mutableStateOf(initialEntry?.username.orEmpty()) }
    var password by remember {
        mutableStateOf(
            initialEntry?.let { runCatching { session.decryptPassword(it) }.getOrDefault("") }.orEmpty(),
        )
    }
    var url by remember { mutableStateOf(initialEntry?.websiteUrl.orEmpty()) }
    var pkg by remember { mutableStateOf(initialEntry?.androidPackageName.orEmpty()) }
    var notes by remember {
        mutableStateOf(
            initialEntry?.let { runCatching { session.decryptNotes(it) }.getOrDefault("") }.orEmpty(),
        )
    }
    var category by remember { mutableStateOf(initialEntry?.category ?: "General") }
    var genLength by remember { mutableFloatStateOf(22f) }

    val analysis = remember(password) { PasswordGenerator.analyze(password) }
    val strengthColor = when {
        password.isEmpty() -> VaultBorder
        analysis.strength == PasswordStrength.VERY_WEAK || analysis.strength == PasswordStrength.WEAK -> VaultDanger
        analysis.strength == PasswordStrength.FAIR -> VaultWarning
        else -> QuantumEmerald
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VaultSurface,
        title = {
            Text(
                text = if (initialEntry == null) "Add Password" else "Edit Password",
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
                    label = { Text("Title (e.g. GitHub)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username or Email") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password *") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                password = PasswordGenerator.generate(PasswordOptions(length = genLength.toInt()))
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoFixHigh,
                                contentDescription = "Generate strong password",
                                tint = QuantumEmerald,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (password.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { (analysis.entropyBits / 120.0).toFloat().coerceIn(0.08f, 1f) },
                        color = strengthColor,
                        trackColor = VaultSurfaceElevated,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp),
                    )
                    Text(
                        text = "${analysis.strength.label} • ${analysis.entropyBits.toInt()} bits entropy",
                        style = MaterialTheme.typography.labelSmall,
                        color = strengthColor,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Length: ${genLength.toInt()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = genLength,
                        onValueChange = { genLength = it },
                        valueRange = 12f..40f,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp),
                    )
                }
                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PASSWORD_EDITOR_CATEGORIES.forEach { cat ->
                        FilterChip(
                            selected = category.equals(cat, ignoreCase = true),
                            onClick = { category = cat },
                            label = { Text(cat, maxLines = 1, softWrap = false) },
                            shape = RoundedCornerShape(10.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pkg,
                    onValueChange = { pkg = it },
                    label = { Text("App Package (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Encrypted Notes") },
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (password.isNotBlank()) {
                        onSave(title, username, password, url.ifBlank { null }, pkg.ifBlank { null }, notes.ifBlank { null }, category)
                    }
                },
                enabled = password.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Save")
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
