package com.qvault.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.qvault.app.security.VaultSessionManager
import com.qvault.app.ui.components.LiquidIridescentBubble
import com.qvault.app.ui.components.QVaultVectorMark
import com.qvault.app.ui.components.QuantumHairlineRule
import com.qvault.app.ui.components.QuantumNebulaBackdrop
import com.qvault.app.ui.components.QuantumSynthesisPanel
import com.qvault.app.ui.components.SmokedGlassCard
import com.qvault.app.ui.theme.QuantumCyan
import com.qvault.app.ui.theme.QuantumEmerald
import com.qvault.app.ui.theme.VaultBorder
import com.qvault.app.ui.theme.VaultSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.pow

@Composable
fun LockScreen(
    activity: FragmentActivity,
    session: VaultSessionManager,
    subtitleOverride: String? = null,
    onUnlocked: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val failedAttempts by session.failedAttempts.collectAsState()
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var unlocking by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var cooldownSeconds by remember { mutableIntStateOf(0) }

    val biometricReady = remember { session.isBiometricEnabled() && session.biometricKeystore.canUseBiometrics() }

    fun triggerBiometric() {
        val cipher = session.prepareBiometricUnlockCipher() ?: return
        session.biometricKeystore.authenticate(
            activity = activity,
            title = "Unlock QVault",
            subtitle = subtitleOverride ?: "Authenticate with hardware-backed biometrics",
            cipher = cipher,
            onSuccess = { authedCipher ->
                unlocking = true
                errorMsg = null
                scope.launch {
                    val ok = session.unlockWithBiometricCipher(authedCipher)
                    unlocking = false
                    if (ok) {
                        onUnlocked()
                    } else {
                        errorMsg = "Biometric unlock failed. Enter your master password."
                    }
                }
            },
            onError = { msg -> errorMsg = msg },
        )
    }

    fun submitMasterPassword() {
        if (password.isBlank() || unlocking || cooldownSeconds > 0) return
        focusManager.clearFocus()
        unlocking = true
        errorMsg = null
        scope.launch {
            val ok = session.unlockWithMasterPassword(password.toCharArray())
            password = ""
            unlocking = false
            if (ok) {
                onUnlocked()
            } else {
                errorMsg = "Incorrect master password."
                val attempts = session.failedAttempts.value
                if (attempts >= 3) {
                    cooldownSeconds = min(60, 2.0.pow((attempts - 2).toDouble()).toInt())
                }
            }
        }
    }

    LaunchedEffect(biometricReady) {
        if (biometricReady) {
            triggerBiometric()
        }
    }

    LaunchedEffect(cooldownSeconds) {
        if (cooldownSeconds > 0) {
            delay(1_000L)
            cooldownSeconds -= 1
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            QuantumNebulaBackdrop(intensity = if (unlocking) 1.3f else 1.02f)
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
                if (!unlocking) {
                    Box(contentAlignment = Alignment.Center) {
                        LiquidIridescentBubble(
                            size = 104.dp,
                            active = false,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    QVaultVectorMark(size = 24.dp)
                    Spacer(Modifier.height(10.dp))
                }

            Text(
                text = "QVault Locked",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitleOverride ?: "ML-KEM-1024 + AES-256-GCM Encrypted Vault",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            Spacer(Modifier.height(14.dp))
            QuantumHairlineRule(
                animatePulse = true,
                modifier = Modifier.fillMaxWidth(0.55f),
            )
            Spacer(Modifier.height(22.dp))

            if (unlocking) {
                QuantumSynthesisPanel(
                    title = "Decapsulating vault key",
                    subtitle = "ML-KEM-1024 + X25519 · ARGON2ID",
                    modifier = Modifier.fillMaxWidth(),
                )
            } else SmokedGlassCard(
                cornerRadius = 22.dp,
                highlighted = true,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            errorMsg = null
                        },
                        label = { Text("Master Password") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        enabled = !unlocking && cooldownSeconds == 0,
                        isError = errorMsg != null,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { submitMasterPassword() },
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

                    if (errorMsg != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = errorMsg!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (cooldownSeconds > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Too many failed attempts ($failedAttempts). Try again in ${cooldownSeconds}s.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    Button(
                        onClick = { submitMasterPassword() },
                        enabled = password.isNotBlank() && !unlocking && cooldownSeconds == 0,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        if (unlocking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Unlocking Vault...",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        } else {
                            Text(
                                text = "Unlock Vault",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }

                    if (biometricReady) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { triggerBiometric() },
                            enabled = !unlocking,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, VaultBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fingerprint,
                                contentDescription = null,
                                tint = QuantumEmerald,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock with Biometrics", maxLines = 1)
                        }
                    }
                }
            }
            }
        }
    }
}
