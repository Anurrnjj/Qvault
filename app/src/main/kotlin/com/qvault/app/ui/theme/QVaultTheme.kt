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

// Moody cyber-organic editorial palette matching smoky violet/bio-lime aurora + ice-slate stipple mesh
val QuantumEmerald = Color(0xFFB8FF3B)      // Primary crisp acid bio-lime accent (high contrast on void)
val QuantumEmeraldSoft = Color(0xFF1D2C0A)  // Deep translucent mossy container
val QuantumCyan = Color(0xFF38BDF8)         // Clean crisp ice-aqua eyebrow accent
val QuantumViolet = Color(0xFF8B5CF6)       // Smoky iridescent ultraviolet aurora accent
val StippleMist = Color(0xFFC8D6F0)         // Silky slate-silver stipple wave luminance
val VaultObsidian = Color(0xFF06070B)       // Pitch dark matte obsidian void
val VaultSurface = Color(0xFF0C0E15)        // Translucent smoked glass card base
val VaultSurfaceElevated = Color(0xFF141724)// Slightly lifted pill/input base
val VaultSurfaceVariant = Color(0xFF1A1E2E)
val VaultBorder = Color(0xFF262A3B)         // Delicate low-glare hairline glass border
val VaultOnSurface = Color(0xFFF4F6FA)      // Clean bone-white ink
val VaultMuted = Color(0xFF8F96AB)          // Cool editorial secondary text
val VaultDanger = Color(0xFFF87171)
val VaultDangerContainer = Color(0xFF351318)
val VaultWarning = Color(0xFFFBBF24)

private val QVaultDarkColors = darkColorScheme(
    primary = QuantumEmerald,
    onPrimary = Color(0xFF080C03),
    primaryContainer = QuantumEmeraldSoft,
    onPrimaryContainer = Color(0xFFD9FF8C),
    secondary = QuantumCyan,
    onSecondary = Color(0xFF041C2C),
    secondaryContainer = Color(0xFF132234),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = QuantumViolet,
    onTertiary = Color(0xFFF5F3FF),
    background = VaultObsidian,
    onBackground = VaultOnSurface,
    surface = VaultSurface,
    onSurface = VaultOnSurface,
    surfaceVariant = VaultSurfaceVariant,
    onSurfaceVariant = VaultMuted,
    outline = VaultBorder,
    outlineVariant = Color(0xFF1A1D2B),
    error = VaultDanger,
    onError = Color(0xFF450A0A),
    errorContainer = VaultDangerContainer,
    onErrorContainer = Color(0xFFFECACA),
)

private val QVaultTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 27.sp,
        lineHeight = 33.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.6).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.35).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.25).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.5.sp,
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
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp,
    ),
)

private val QVaultShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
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
