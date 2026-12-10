package com.qvault.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val QuantumEmerald = Color(0xFF10B981)
val QuantumEmeraldSoft = Color(0xFF064E3B)
val QuantumCyan = Color(0xFF22D3EE)
val QuantumViolet = Color(0xFF8B5CF6)
val VaultObsidian = Color(0xFF050810)
val VaultSurface = Color(0xFF0F1624)
val VaultSurfaceElevated = Color(0xFF162033)
val VaultSurfaceVariant = Color(0xFF1B263B)
val VaultBorder = Color(0xFF24324A)
val VaultOnSurface = Color(0xFFF3F6FB)
val VaultMuted = Color(0xFF94A3B8)
val VaultDanger = Color(0xFFF87171)
val VaultDangerContainer = Color(0xFF3F151A)
val VaultWarning = Color(0xFFFBBF24)

private val QVaultDarkColors = darkColorScheme(
    primary = QuantumEmerald,
    onPrimary = Color(0xFF022C22),
    primaryContainer = QuantumEmeraldSoft,
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = QuantumCyan,
    onSecondary = Color(0xFF083344),
    secondaryContainer = Color(0xFF113946),
    onSecondaryContainer = Color(0xFFCFFAFE),
    background = VaultObsidian,
    onBackground = VaultOnSurface,
    surface = VaultSurface,
    onSurface = VaultOnSurface,
    surfaceVariant = VaultSurfaceVariant,
    onSurfaceVariant = VaultMuted,
    outline = VaultBorder,
    outlineVariant = Color(0xFF1A2538),
    error = VaultDanger,
    onError = Color(0xFF450A0A),
    errorContainer = VaultDangerContainer,
    onErrorContainer = Color(0xFFFECACA),
)

private val QVaultTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.25).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.15).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
    ),
)

private val QVaultShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun QVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = QVaultDarkColors,
        typography = QVaultTypography,
        shapes = QVaultShapes,
        content = content,
    )
}
