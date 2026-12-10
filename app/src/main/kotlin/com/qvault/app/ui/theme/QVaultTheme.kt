package com.qvault.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val QuantumEmerald = Color(0xFF10B981)
val QuantumCyan = Color(0xFF22D3EE)
val VaultObsidian = Color(0xFF090D16)
val VaultSurface = Color(0xFF111827)
val VaultSurfaceVariant = Color(0xFF1F2937)
val VaultOnSurface = Color(0xFFF3F4F6)
val VaultMuted = Color(0xFF9CA3AF)
val VaultDanger = Color(0xFFEF4444)
val VaultWarning = Color(0xFFF59E0B)

private val QVaultDarkColors = darkColorScheme(
    primary = QuantumEmerald,
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = QuantumCyan,
    onSecondary = Color(0xFF083344),
    secondaryContainer = Color(0xFF164E63),
    onSecondaryContainer = Color(0xFFCFFAFE),
    background = VaultObsidian,
    onBackground = VaultOnSurface,
    surface = VaultSurface,
    onSurface = VaultOnSurface,
    surfaceVariant = VaultSurfaceVariant,
    onSurfaceVariant = VaultMuted,
    error = VaultDanger,
    onError = Color.White,
)

@Composable
fun QVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = QVaultDarkColors,
        content = content,
    )
}
