package com.qvault.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qvault.app.security.VaultSessionManager
import com.qvault.app.ui.components.QuantumAlienCoreOrb
import com.qvault.app.ui.components.QuantumNebulaBackdrop
import com.qvault.app.ui.components.QuantumPrismCard
import com.qvault.app.ui.components.QuantumSynthesisPanel
import com.qvault.app.ui.theme.QuantumCyan
import com.qvault.app.ui.theme.QuantumEmerald
import com.qvault.app.ui.theme.VaultBorder
import com.qvault.app.ui.theme.VaultDanger
import com.qvault.app.ui.theme.VaultSurface
import com.qvault.app.ui.theme.VaultSurfaceElevated
import com.qvault.app.ui.theme.VaultWarning
import com.qvault.crypto.PasswordGenerator
import com.qvault.crypto.PasswordStrength
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    session: VaultSessionManager,
    generatedRecoveryKey: String?,
    onVaultCreated: (String) -> Unit,
    onRecoveryAcknowledged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val isRecoveryStep = generatedRecoveryKey != null

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        var isGeneratingState by remember { mutableStateOf(false) }
        Box(modifier = Modifier.fillMaxSize()) {
            QuantumNebulaBackdrop(intensity = if (isGeneratingState) 1.35f else 0.92f)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Step pill indicator
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = QuantumEmerald.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, QuantumEmerald.copy(alpha = 0.38f)),
                ) {
                    Text(
                        text = if (isRecoveryStep) "STEP 2 OF 2 • RECOVERY KIT" else "STEP 1 OF 2 • VAULT SETUP",
                        style = MaterialTheme.typography.labelSmall,
                        color = QuantumEmerald,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))

                if (!isGeneratingState) {
                    QuantumAlienCoreOrb(
                        icon = if (isRecoveryStep) Icons.Default.VpnKey else Icons.Default.Shield,
                        size = 122.dp,
                        active = false,
                    )
                    Spacer(Modifier.height(12.dp))
                }

            if (generatedRecoveryKey != null) {
                val formattedLines = remember(generatedRecoveryKey) {
                    val groups = generatedRecoveryKey.split("-")
                    groups.chunked(4).joinToString("\n") { it.joinToString("-") }
                }
                var copied by remember { mutableStateOf(false) }
                var confirmed by remember { mutableStateOf(false) }

                Text(
                    text = "Save Your Recovery Kit",
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Write this 256-bit post-quantum recovery key down offline. Together with your backup passphrase, it restores QVault backup files on a new phone if this device is ever lost.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(22.dp))

                QuantumPrismCard(
                    cornerRadius = 20.dp,
                    borderAlpha = 0.68f,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = VaultSurfaceElevated,
                            border = BorderStroke(1.dp, QuantumEmerald.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = formattedLines,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.5.sp,
                                lineHeight = 26.sp,
                                letterSpacing = 0.7.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = QuantumEmerald,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 16.dp),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = {
                                session.clipboard.copySensitive("QVault Recovery Key", generatedRecoveryKey, 60)
                                copied = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Icon(
                                imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (copied) "Copied (auto-wipes in 60s)" else "Copy Key Temporarily",
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VaultSurface,
                    border = BorderStroke(
                        1.dp,
                        if (confirmed) QuantumEmerald.copy(alpha = 0.5f) else VaultBorder,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { confirmed = !confirmed },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = confirmed,
                            onCheckedChange = { confirmed = it },
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "I have securely stored my Quantum Recovery Kit offline.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = onRecoveryAcknowledged,
                    enabled = confirmed,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Text("Enter QVault", style = MaterialTheme.typography.labelLarge)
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
            val barColor = when {
                masterPassword.isEmpty() -> VaultBorder
                analysis.strength == PasswordStrength.VERY_WEAK || analysis.strength == PasswordStrength.WEAK -> VaultDanger
                analysis.strength == PasswordStrength.FAIR -> VaultWarning
                else -> QuantumEmerald
            }
            val passwordsMatch = confirmPassword.isNotEmpty() && masterPassword == confirmPassword

            fun submitVaultCreation() {
                if (isGenerating) return
                focusManager.clearFocus()
                when {
                    masterPassword.length < 12 ->
                        errorMessage = "Use at least 12 characters for quantum-grade security."
                    masterPassword != confirmPassword ->
                        errorMessage = "Passwords do not match."
                    else -> {
                        isGenerating = true
                        isGeneratingState = true
                        errorMessage = null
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
                                isGeneratingState = false
                            }
                        }
                    }
                }
            }

            Text(
                text = "Create Quantum Vault",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Zero cloud servers and zero internet permission. Choose a memorable master password you will not forget.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(14.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                listOf("ML-KEM-1024", "ML-DSA-87", "AES-256-GCM", "Argon2id").forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = VaultSurfaceElevated,
                        border = BorderStroke(1.dp, VaultBorder),
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            if (isGenerating) {
                QuantumSynthesisPanel(
                    title = "Synthesizing Quantum Keys",
                    subtitle = "ML-KEM-1024 • ML-DSA-87 • ARGON2ID",
                    icon = Icons.Default.Shield,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else QuantumPrismCard(
                cornerRadius = 22.dp,
                borderAlpha = 0.62f,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    OutlinedTextField(
                        value = masterPassword,
                        onValueChange = {
                            masterPassword = it
                            errorMessage = null
                        },
                        label = { Text("Master Password") },
                        placeholder = { Text("Minimum 12 characters") },
                        singleLine = true,
                        enabled = !isGenerating,
                        shape = RoundedCornerShape(12.dp),
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) },
                        ),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle password visibility",
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(10.dp))

                    LinearProgressIndicator(
                        progress = { if (masterPassword.isEmpty()) 0f else progress.coerceAtLeast(0.08f) },
                        color = barColor,
                        trackColor = VaultSurfaceElevated,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    )

                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (masterPassword.isEmpty()) "Enter 12+ characters" else analysis.strength.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (masterPassword.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else barColor,
                        )
                        Text(
                            text = if (masterPassword.isEmpty()) "${masterPassword.length}/12" else "${analysis.entropyBits.toInt()} bits",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            errorMessage = null
                        },
                        label = { Text("Confirm Master Password") },
                        singleLine = true,
                        enabled = !isGenerating,
                        shape = RoundedCornerShape(12.dp),
                        isError = confirmPassword.isNotEmpty() && !passwordsMatch,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { submitVaultCreation() },
                        ),
                        supportingText = if (confirmPassword.isNotEmpty()) {
                            {
                                Text(
                                    text = if (passwordsMatch) "Passwords match" else "Passwords do not match",
                                    color = if (passwordsMatch) QuantumEmerald else VaultDanger,
                                )
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (errorMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = errorMessage!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    Button(
                        onClick = { submitVaultCreation() },
                        enabled = !isGenerating,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Generating Quantum Keys...",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        } else {
                            Text(
                                text = "Initialize Quantum Vault",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            }
        }
    }
}
