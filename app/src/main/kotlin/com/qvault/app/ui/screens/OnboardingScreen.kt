package com.qvault.app.ui.screens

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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.qvault.app.security.VaultSessionManager
import com.qvault.app.ui.theme.QuantumEmerald
import com.qvault.app.ui.theme.VaultDanger
import com.qvault.app.ui.theme.VaultWarning
import com.qvault.crypto.PasswordGenerator
import com.qvault.crypto.PasswordStrength
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    session: VaultSessionManager,
    generatedRecoveryKey: String?,
    onVaultCreated: (String) -> Unit,
    onRecoveryAcknowledged: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.height(52.dp),
            )
            Spacer(Modifier.height(12.dp))

            if (generatedRecoveryKey != null) {
                Text(
                    text = "Save Your Quantum Recovery Kit",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Write this 256-bit post-quantum recovery key down offline. Combined with your backup passphrase, it lets you restore `.qvault` backups on a brand-new phone if this device is ever lost.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = generatedRecoveryKey,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = {
                                session.clipboard.copySensitive("QVault Recovery Key", generatedRecoveryKey, 60)
                            },
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(Modifier.padding(4.dp))
                            Text("Copy Temporarily (60s auto-wipe)")
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                var confirmed by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = confirmed, onCheckedChange = { confirmed = it })
                    Text(
                        text = "I have securely stored my Quantum Recovery Kit offline.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onRecoveryAcknowledged,
                    enabled = confirmed,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Enter QVault")
                }
                return@Column
            }

            // Step 1: Create Master Password
            var masterPassword by remember { mutableStateOf("") }
            var confirmPassword by remember { mutableStateOf("") }
            var showPassword by remember { mutableStateOf(false) }
            var isGenerating by remember { mutableStateOf(false) }
            var errorMessage by remember { mutableStateOf<String?>(null) }

            val analysis = remember(masterPassword) { PasswordGenerator.analyze(masterPassword) }
            val progress = (analysis.entropyBits / 120.0).toFloat().coerceIn(0f, 1f)
            val barColor = when (analysis.strength) {
                PasswordStrength.VERY_WEAK, PasswordStrength.WEAK -> VaultDanger
                PasswordStrength.FAIR -> VaultWarning
                PasswordStrength.STRONG, PasswordStrength.QUANTUM_GRADE -> QuantumEmerald
            }

            Text(
                text = "Create Your Post-Quantum Vault",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Protected by Argon2id (64 MiB), ML-KEM-1024 + X25519, ML-DSA-87 + Ed25519, and AES-256-GCM. Zero cloud servers, zero internet permissions.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            OutlinedTextField(
                value = masterPassword,
                onValueChange = {
                    masterPassword = it
                    errorMessage = null
                },
                label = { Text("Master Password (min 12 chars)") },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Toggle visibility",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                color = barColor,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Strength: ${analysis.strength.label} (~${analysis.entropyBits.toInt()} bits entropy)",
                style = MaterialTheme.typography.labelMedium,
                color = barColor,
            )

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    errorMessage = null
                },
                label = { Text("Confirm Master Password") },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )

            if (errorMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(errorMessage!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    when {
                        masterPassword.length < 12 -> errorMessage = "Use at least 12 characters for quantum-grade security."
                        masterPassword != confirmPassword -> errorMessage = "Passwords do not match."
                        else -> {
                            isGenerating = true
                            scope.launch {
                                try {
                                    val recoveryKey = session.initializeNewVault(masterPassword.toCharArray())
                                    masterPassword = ""
                                    confirmPassword = ""
                                    onVaultCreated(recoveryKey)
                                } catch (e: Exception) {
                                    errorMessage = e.message ?: "Vault initialization failed"
                                } finally {
                                    isGenerating = false
                                }
                            }
                        }
                    }
                },
                enabled = !isGenerating,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isGenerating) {
                    CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.padding(6.dp))
                    Text("Generating ML-KEM-1024 & ML-DSA-87 Keys...")
                } else {
                    Text("Initialize Quantum Vault")
                }
            }
        }
    }
}
