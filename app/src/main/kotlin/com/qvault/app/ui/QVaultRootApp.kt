package com.qvault.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.qvault.app.security.VaultLockState
import com.qvault.app.security.VaultSessionManager
import com.qvault.app.ui.screens.DocumentsScreen
import com.qvault.app.ui.screens.LockScreen
import com.qvault.app.ui.screens.OnboardingScreen
import com.qvault.app.ui.screens.PasswordsScreen
import com.qvault.app.ui.screens.SecuritySettingsScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QVaultRootApp(
    activity: FragmentActivity,
    session: VaultSessionManager,
) {
    val lockState by session.lockState.collectAsState()
    var pendingRecoveryKey by rememberSaveable { mutableStateOf<String?>(null) }

    when {
        lockState == VaultLockState.UNINITIALIZED || pendingRecoveryKey != null -> {
            OnboardingScreen(
                session = session,
                generatedRecoveryKey = pendingRecoveryKey,
                onVaultCreated = { recoveryKey -> pendingRecoveryKey = recoveryKey },
                onRecoveryAcknowledged = { pendingRecoveryKey = null },
            )
        }

        lockState == VaultLockState.LOCKED -> {
            LockScreen(
                activity = activity,
                session = session,
                onUnlocked = {},
            )
        }

        else -> {
            var selectedTab by rememberSaveable { mutableIntStateOf(0) }
            val clipboardSeconds by session.clipboard.secondsRemaining.collectAsState()

            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = "QVault",
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "ML-KEM-1024 • AES-256-GCM • Offline",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        actions = {
                            IconButton(onClick = { session.lockVault() }) {
                                Icon(Icons.Default.Lock, contentDescription = "Lock Vault")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Default.Key, contentDescription = null) },
                            label = { Text("Passwords") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Default.Description, contentDescription = null) },
                            label = { Text("Documents") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Default.Shield, contentDescription = null) },
                            label = { Text("Security") },
                        )
                    }
                },
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (clipboardSeconds != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Copied securely — clipboard wipes in ${clipboardSeconds}s",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            TextButton(onClick = { session.clipboard.clearClipboardNow() }) {
                                Text("Clear Now")
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedTab) {
                            0 -> PasswordsScreen(activity = activity, session = session)
                            1 -> DocumentsScreen(activity = activity, session = session)
                            else -> SecuritySettingsScreen(activity = activity, session = session)
                        }
                    }
                }
            }
        }
    }
}
