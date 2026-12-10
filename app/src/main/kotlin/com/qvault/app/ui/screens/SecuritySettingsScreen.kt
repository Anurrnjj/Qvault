package com.qvault.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.qvault.app.security.VaultSessionManager
import com.qvault.app.ui.components.EditorialSectionHeader
import com.qvault.app.ui.components.LiquidIridescentBubble
import com.qvault.app.ui.components.QuantumSynthesisPanel
import com.qvault.app.ui.components.SmokedGlassCard
import com.qvault.app.ui.theme.QuantumEmerald
import com.qvault.app.ui.theme.VaultBorder
import com.qvault.app.ui.theme.VaultSurface
import com.qvault.app.ui.theme.VaultSurfaceElevated
import com.qvault.crypto.HybridKemEngine
import com.qvault.crypto.HybridSignatureEngine
import kotlinx.coroutines.launch

private data class SettingsBanner(val message: String, val isError: Boolean = false)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecuritySettingsScreen(
    activity: FragmentActivity,
    session: VaultSessionManager,
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var biometricEnabled by remember { mutableStateOf(session.isBiometricEnabled()) }
    var autoLockMs by remember { mutableLongStateOf(session.getAutoLockTimeoutMs()) }
    var statusBanner by remember { mutableStateOf<SettingsBanner?>(null) }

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

    var pendingExportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var backupBusyLabel by remember { mutableStateOf<String?>(null) }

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
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        statusBanner?.let { banner ->
            val containerColor = if (banner.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
            val contentColor = if (banner.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = containerColor,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (banner.isError) Icons.Default.ErrorOutline else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = banner.message,
                        color = contentColor,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { statusBanner = null }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = contentColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        backupBusyLabel?.let { label ->
            QuantumSynthesisPanel(
                title = label,
                subtitle = "ML-KEM-1024 · ML-DSA-87 · SHA3-512",
                compact = true,
            )
        }

        EditorialSectionHeader(
            index = "03",
            label = "Security",
            trailing = "offline",
        )

        // 1. Quantum Security Audit Panel (smoked obsidian glass + subtle floating iridescent droplet)
        SmokedGlassCard(
            cornerRadius = 20.dp,
            highlighted = true,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CRYPTOGRAPHY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Quantum Security Audit",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                LiquidIridescentBubble(
                    size = 44.dp,
                    active = false,
                )
            }
            Spacer(Modifier.height(10.dp))
            AuditRow("Vault Cipher", "AES-256-GCM (64 KiB chunks)")
            AuditDivider()
            AuditRow("Key Derivation", "Argon2id (64 MiB, t=3, p=4)")
            AuditDivider()
            AuditRow("Post-Quantum KEM", HybridKemEngine.ALGORITHM_NAME)
            AuditDivider()
            AuditRow("PQ Signatures", HybridSignatureEngine.ALGORITHM_NAME)
            AuditDivider()
            AuditRow("Database Engine", "SQLCipher 4 (HMAC-SHA512)")
            AuditDivider()
            AuditRow("Hardware Keystore", hardwareLevel.label)

            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = QuantumEmerald.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, QuantumEmerald.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = QuantumEmerald,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "100% Offline • No network permissions in APK",
                        style = MaterialTheme.typography.labelMedium,
                        color = QuantumEmerald,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            }
        }

        // 2. Biometric & Auto-Lock Controls
        SectionCard {
            Text(
                text = "Unlock & Auto-Lock",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Fingerprint,
                    contentDescription = null,
                    tint = QuantumEmerald,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                ) {
                    Text(
                        text = "Biometric Unlock",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Wrap vault key with hardware Keystore",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = biometricEnabled,
                    enabled = session.biometricKeystore.canUseBiometrics(),
                    onCheckedChange = { enable ->
                        if (enable) {
                            val cipher = runCatching { session.biometricKeystore.createEncryptCipher() }.getOrNull()
                            if (cipher == null) {
                                statusBanner = SettingsBanner("Biometric hardware keystore unavailable on this device.", isError = true)
                            } else {
                                session.biometricKeystore.authenticate(
                                    activity = activity,
                                    title = "Enable Biometric Unlock",
                                    subtitle = "Wrap vault key in hardware Keystore",
                                    cipher = cipher,
                                    onSuccess = { authed ->
                                        scope.launch {
                                            biometricEnabled = session.enableBiometricsWithCipher(authed)
                                            statusBanner = SettingsBanner("Hardware-backed biometric unlock enabled.")
                                        }
                                    },
                                    onError = { err -> statusBanner = SettingsBanner(err, isError = true) },
                                )
                            }
                        } else {
                            scope.launch {
                                session.disableBiometrics()
                                biometricEnabled = false
                                statusBanner = SettingsBanner("Biometric unlock disabled and hardware key deleted.")
                            }
                        }
                    },
                )
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = VaultBorder.copy(alpha = 0.7f))
            Spacer(Modifier.height(12.dp))

            Text(
                text = "Auto-Lock Timeout",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                VaultSessionManager.AUTO_LOCK_OPTIONS.forEach { opt ->
                    FilterChip(
                        selected = autoLockMs == opt.timeoutMs,
                        onClick = {
                            autoLockMs = opt.timeoutMs
                            session.setAutoLockTimeoutMs(opt.timeoutMs)
                        },
                        label = { Text(opt.label, maxLines = 1, softWrap = false) },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = QuantumEmerald.copy(alpha = 0.16f),
                            selectedLabelColor = QuantumEmerald,
                        ),
                    )
                }
            }
        }

        // 3. System Autofill & Credential Manager Integration
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Autofill & Credentials",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isAutofillEnabled) QuantumEmerald.copy(alpha = 0.16f) else VaultSurfaceElevated,
                    border = BorderStroke(1.dp, if (isAutofillEnabled) QuantumEmerald.copy(alpha = 0.4f) else VaultBorder),
                ) {
                    Text(
                        text = if (isAutofillEnabled) "Active" else "Off",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isAutofillEnabled) QuantumEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Enable QVault in Android Settings to automatically detect new logins, offer Save prompts, and autofill credentials across apps and browsers.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE).apply {
                        data = Uri.parse("package:${activity.packageName}")
                    }
                    runCatching { activity.startActivity(intent) }
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VaultBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp),
            ) {
                Text(
                    text = if (isAutofillEnabled) "Manage Autofill Settings" else "Open Android Autofill Settings",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 4. Quantum-Resistant Portable Backup (.qvault)
        SectionCard {
            Text(
                text = "Quantum-Resistant Backups",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Export all passwords and scanned documents into a signed .qvault archive protected with Argon2id, ML-KEM-1024 + X25519, AES-256-GCM, and ML-DSA-87 + Ed25519.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = { exportLauncher.launch("qvault_backup_${System.currentTimeMillis()}.qvault") },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Upload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Export", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, VaultBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Restore", maxLines = 1, softWrap = false)
                }
            }
        }
    }

    pendingExportUri?.let { uri ->
        var passphrase by remember { mutableStateOf("") }
        var showPass by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pendingExportUri = null },
            containerColor = VaultSurface,
            title = { Text("Seal Quantum Backup", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Enter a backup passphrase (min 8 characters). The archive is dual-sealed for both this device and your Quantum Recovery Kit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Backup Passphrase") },
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPass = !showPass }) {
                                Icon(
                                    if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle visibility",
                                )
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val passChars = passphrase.toCharArray()
                        pendingExportUri = null
                        backupBusyLabel = "Sealing Quantum Backup"
                        scope.launch {
                            try {
                                val (pwCount, docCount) = activity.contentResolver.openOutputStream(uri)?.use { out ->
                                    session.exportQuantumBackup(out, passChars)
                                } ?: error("Unable to open destination file")
                                statusBanner = SettingsBanner(
                                    "Exported $pwCount passwords and $docCount documents (ML-KEM-1024 + ML-DSA-87 signed).",
                                )
                            } catch (e: Exception) {
                                statusBanner = SettingsBanner("Export failed: ${e.message}", isError = true)
                            } finally {
                                backupBusyLabel = null
                            }
                        }
                    },
                    enabled = passphrase.length >= 8,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Export")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingExportUri = null },
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    pendingImportUri?.let { uri ->
        var passphrase by remember { mutableStateOf("") }
        var recoveryKey by remember { mutableStateOf("") }
        var showPass by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            containerColor = VaultSurface,
            title = { Text("Verify & Restore Backup", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "ML-DSA-87 + Ed25519 signatures are verified before decryption. Leave Recovery Key blank when restoring on the original device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Backup Passphrase") },
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPass = !showPass }) {
                                Icon(
                                    if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle visibility",
                                )
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = recoveryKey,
                        onValueChange = { recoveryKey = it },
                        label = { Text("Recovery Kit (optional)") },
                        placeholder = { Text("QV1-XXXX-XXXX-...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val passChars = passphrase.toCharArray()
                        val recKey = recoveryKey.trim().ifBlank { null }
                        pendingImportUri = null
                        backupBusyLabel = "Verifying Signature & Restoring"
                        scope.launch {
                            try {
                                val (pwCount, docCount) = activity.contentResolver.openInputStream(uri)?.use { input ->
                                    session.importQuantumBackup(input, passChars, recKey)
                                } ?: error("Unable to read backup file")
                                statusBanner = SettingsBanner(
                                    "Signature verified. Restored $pwCount passwords and $docCount documents.",
                                )
                            } catch (e: Exception) {
                                statusBanner = SettingsBanner("Restore rejected: ${e.message}", isError = true)
                            } finally {
                                backupBusyLabel = null
                            }
                        }
                    },
                    enabled = passphrase.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingImportUri = null },
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    SmokedGlassCard(
        cornerRadius = 20.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun AuditRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(0.42f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.58f),
        )
    }
}

@Composable
private fun AuditDivider() {
    HorizontalDivider(thickness = 0.5.dp, color = VaultBorder.copy(alpha = 0.65f))
}
