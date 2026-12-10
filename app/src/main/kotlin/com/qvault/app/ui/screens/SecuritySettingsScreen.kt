package com.qvault.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.qvault.app.security.VaultSessionManager
import com.qvault.crypto.HybridKemEngine
import com.qvault.crypto.HybridSignatureEngine
import kotlinx.coroutines.launch

@Composable
fun SecuritySettingsScreen(
    activity: FragmentActivity,
    session: VaultSessionManager,
) {
    val scope = rememberCoroutineScope()
    var biometricEnabled by remember { mutableStateOf(session.isBiometricEnabled()) }
    var autoLockMs by remember { mutableLongStateOf(session.getAutoLockTimeoutMs()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var pendingExportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri != null) pendingExportUri = uri
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) pendingImportUri = uri
    }

    val hardwareLevel = remember(biometricEnabled) { session.biometricKeystore.getHardwareSecurityLevel() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (statusBanner != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = statusBanner!!,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        // 1. Quantum Security Audit Panel
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Quantum Security Audit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                AuditRow("Symmetric Vault Cipher", "AES-256-GCM (Chunked 64 KiB + AEAD)")
                AuditRow("Key Derivation", "Argon2id (64 MiB, t=3, p=4)")
                AuditRow("Post-Quantum KEM", HybridKemEngine.ALGORITHM_NAME)
                AuditRow("Post-Quantum Signatures", HybridSignatureEngine.ALGORITHM_NAME)
                AuditRow("Encrypted Database", "SQLCipher 4 (AES-256 + HMAC-SHA512)")
                AuditRow("Hardware Keystore", hardwareLevel.label)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "100% Offline: INTERNET permission excluded from APK",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // 2. Biometric & Auto-Lock Controls
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Unlock & Auto-Lock", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null)
                        Column {
                            Text("Biometric Unlock", style = MaterialTheme.typography.bodyLarge)
                            Text("Hardware-backed Android Keystore key", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(
                        checked = biometricEnabled,
                        enabled = session.biometricKeystore.canUseBiometrics(),
                        onCheckedChange = { enable ->
                            if (enable) {
                                val cipher = runCatching { session.biometricKeystore.createEncryptCipher() }.getOrNull()
                                if (cipher == null) {
                                    statusBanner = "Biometric hardware keystore unavailable on this device."
                                } else {
                                    session.biometricKeystore.authenticate(
                                        activity = activity,
                                        title = "Enable Biometric Unlock",
                                        subtitle = "Wrap vault key in hardware Keystore",
                                        cipher = cipher,
                                        onSuccess = { authed ->
                                            scope.launch {
                                                biometricEnabled = session.enableBiometricsWithCipher(authed)
                                                statusBanner = "Hardware-backed biometric unlock enabled."
                                            }
                                        },
                                        onError = { err -> statusBanner = err },
                                    )
                                }
                            } else {
                                scope.launch {
                                    session.disableBiometrics()
                                    biometricEnabled = false
                                    statusBanner = "Biometric unlock disabled & hardware key deleted."
                                }
                            }
                        },
                    )
                }

                Text("Auto-Lock Timeout", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VaultSessionManager.AUTO_LOCK_OPTIONS.forEach { opt ->
                        FilterChip(
                            selected = autoLockMs == opt.timeoutMs,
                            onClick = {
                                autoLockMs = opt.timeoutMs
                                session.setAutoLockTimeoutMs(opt.timeoutMs)
                            },
                            label = { Text(opt.label) },
                        )
                    }
                }
            }
        }

        // 3. System Autofill & Credential Manager Integration
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Android Autofill & Credential Manager", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Enable QVault in Android Settings to automatically detect new logins, offer Save prompts, and autofill credentials across apps and browsers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                            data = Uri.parse("package:${activity.packageName}")
                        }
                        runCatching { activity.startActivity(intent) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open Android Autofill Settings")
                }
            }
        }

        // 4. Quantum-Resistant Portable Backup (.qvault)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quantum-Resistant Portable Backups", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Exports all passwords & scanned documents into a `.qvault` archive encrypted with Argon2id + ML-KEM-1024 + X25519 + AES-256-GCM and signed with ML-DSA-87 + Ed25519.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { exportLauncher.launch("qvault_backup_${System.currentTimeMillis()}.qvault") },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text("Export .qvault")
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text("Restore .qvault")
                    }
                }
            }
        }
    }

    pendingExportUri?.let { uri ->
        var passphrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingExportUri = null },
            title = { Text("Seal Quantum Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter a strong backup passphrase. The archive will be dual-sealed for both this device and your Quantum Recovery Kit.")
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Backup Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val passChars = passphrase.toCharArray()
                        pendingExportUri = null
                        scope.launch {
                            try {
                                val (pwCount, docCount) = activity.contentResolver.openOutputStream(uri)?.use { out ->
                                    session.exportQuantumBackup(out, passChars)
                                } ?: error("Unable to open destination file")
                                statusBanner = "Exported $pwCount passwords & $docCount documents (ML-KEM-1024 + ML-DSA-87 signed)."
                            } catch (e: Exception) {
                                statusBanner = "Export failed: ${e.message}"
                            }
                        }
                    },
                    enabled = passphrase.length >= 8,
                ) { Text("Export") }
            },
            dismissButton = { OutlinedButton(onClick = { pendingExportUri = null }) { Text("Cancel") } },
        )
    }

    pendingImportUri?.let { uri ->
        var passphrase by remember { mutableStateOf("") }
        var recoveryKey by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            title = { Text("Verify & Restore Quantum Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ML-DSA-87 + Ed25519 signatures are verified before decryption. Leave Recovery Key blank when restoring on the original device.")
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Backup Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = recoveryKey,
                        onValueChange = { recoveryKey = it },
                        label = { Text("Quantum Recovery Kit QV1-... (optional)") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val passChars = passphrase.toCharArray()
                        val recKey = recoveryKey.trim().ifBlank { null }
                        pendingImportUri = null
                        scope.launch {
                            try {
                                val (pwCount, docCount) = activity.contentResolver.openInputStream(uri)?.use { input ->
                                    session.importQuantumBackup(input, passChars, recKey)
                                } ?: error("Unable to read backup file")
                                statusBanner = "Verified ML-DSA-87 signature & restored $pwCount passwords + $docCount documents."
                            } catch (e: Exception) {
                                statusBanner = "Restore rejected: ${e.message}"
                            }
                        }
                    },
                    enabled = passphrase.isNotBlank(),
                ) { Text("Verify & Restore") }
            },
            dismissButton = { OutlinedButton(onClick = { pendingImportUri = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AuditRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
    }
}
