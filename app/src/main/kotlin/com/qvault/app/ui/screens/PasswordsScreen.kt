package com.qvault.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.qvault.app.security.VaultSessionManager
import com.qvault.crypto.PasswordGenerator
import com.qvault.crypto.PasswordOptions
import com.qvault.database.entity.PasswordEntryEntity
import kotlinx.coroutines.launch

@Composable
fun PasswordsScreen(
    activity: FragmentActivity,
    session: VaultSessionManager,
) {
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    val passwords by remember(searchQuery) { session.observePasswords(searchQuery) }.collectAsState(initial = emptyList())
    var editingEntry by remember { mutableStateOf<PasswordEntryEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val autofillManager = remember { activity.getSystemService(AutofillManager::class.java) }
    val isAutofillEnabled = autofillManager?.hasEnabledAutofillServices() == true

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!isAutofillEnabled) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Enable Auto-Detect & Save",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "Set QVault as Android Autofill service to automatically detect, save, and fill passwords across apps & browsers.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        TextButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                                    data = Uri.parse("package:${activity.packageName}")
                                }
                                runCatching { activity.startActivity(intent) }
                            },
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search passwords, sites, usernames...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            if (passwords.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (searchQuery.isBlank()) "No saved passwords yet.\nTap + or log into any app to auto-save." else "No matches found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(passwords, key = { it.id }) { entry ->
                        PasswordCard(
                            entry = entry,
                            session = session,
                            onEdit = { editingEntry = entry },
                            onDelete = { scope.launch { session.deletePassword(entry.id) } },
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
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
}

@Composable
private fun PasswordCard(
    entry: PasswordEntryEntity,
    session: VaultSessionManager,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var revealed by remember(entry.id) { mutableStateOf(false) }
    val decryptedPassword = remember(entry.id, revealed, entry.updatedAt) {
        if (revealed) runCatching { session.decryptPassword(entry) }.getOrDefault("") else "••••••••••••"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (entry.username.isNotBlank()) {
                        Text(entry.username, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    entry.normalizedDomain?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
                Row {
                    IconButton(onClick = { revealed = !revealed }) {
                        Icon(
                            if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Reveal Password",
                        )
                    }
                    IconButton(
                        onClick = {
                            val secret = runCatching { session.decryptPassword(entry) }.getOrNull() ?: return@IconButton
                            session.clipboard.copySensitive(entry.title, secret, 30)
                        },
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy Password")
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (revealed) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = decryptedPassword,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialEntry == null) "Add Password" else "Edit Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title (e.g. GitHub)") }, singleLine = true)
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username / Email") }, singleLine = true)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                password = PasswordGenerator.generate(PasswordOptions(length = genLength.toInt()))
                            },
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = "Generate Quantum-Grade Password")
                        }
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Gen length: ${genLength.toInt()}", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = genLength,
                        onValueChange = { genLength = it },
                        valueRange = 12f..40f,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                }
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Website URL (optional)") }, singleLine = true)
                OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("Android App Package (optional)") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Encrypted Notes") }, maxLines = 3)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (password.isNotBlank()) {
                        onSave(title, username, password, url.ifBlank { null }, pkg.ifBlank { null }, notes.ifBlank { null }, category)
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
