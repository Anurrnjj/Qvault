package com.qvault.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.qvault.app.security.VaultSessionManager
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
                scope.launch {
                    val ok = session.unlockWithBiometricCipher(authedCipher)
                    unlocking = false
                    if (ok) {
                        onUnlocked()
                    } else {
                        errorMsg = "Biometric unlock failed. Please enter Master Password."
                    }
                }
            },
            onError = { msg -> errorMsg = msg },
        )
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

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.height(52.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "QVault Locked",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitleOverride ?: "Decrypt ML-KEM-1024 + AES-256-GCM Vault",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    errorMsg = null
                },
                label = { Text("Master Password") },
                singleLine = true,
                enabled = !unlocking && cooldownSeconds == 0,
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

            if (errorMsg != null) {
                Spacer(Modifier.height(8.dp))
                Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            if (cooldownSeconds > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Too many attempts. Retry in ${cooldownSeconds}s.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    if (password.isBlank()) return@Button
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
                            if (failedAttempts >= 2) {
                                cooldownSeconds = min(60, 2.0.pow((failedAttempts - 1).toDouble()).toInt())
                            }
                        }
                    }
                },
                enabled = !unlocking && cooldownSeconds == 0,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (unlocking) {
                    CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.padding(6.dp))
                    Text("Deriving Argon2id & Decapsulating ML-KEM...")
                } else {
                    Text("Unlock Vault")
                }
            }

            if (biometricReady) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { triggerBiometric() },
                    enabled = !unlocking,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Spacer(Modifier.padding(4.dp))
                    Text("Unlock with Biometrics")
                }
            }
        }
    }
}
