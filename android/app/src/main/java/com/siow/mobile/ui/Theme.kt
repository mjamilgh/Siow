package com.siow.mobile.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Siow dark identity: deep ink backgrounds with a violet/blue accent gradient. */
object SiowColors {
    val Bg = Color(0xFF0B0D12)
    val Surface = Color(0xFF12151D)
    val Surface2 = Color(0xFF191E2A)
    val Surface3 = Color(0xFF232A3A)
    val Outline = Color(0xFF2B3346)
    val OutlineSoft = Color(0xFF1F2634)
    val Accent = Color(0xFF7C5CFF)
    val Accent2 = Color(0xFF5B8CFF)
    val AccentSoft = Color(0x337C5CFF)
    val Text = Color(0xFFE9ECF5)
    val TextDim = Color(0xFFB4BCD0)
    val Muted = Color(0xFF8A93A8)
    val Danger = Color(0xFFFF5C7A)
    val Success = Color(0xFF3DDC97)
    val Warning = Color(0xFFFFB454)
    val Idle = Color(0xFFFFC857)
    val Offline = Color(0xFF5E6679)

    val BrandBrush: Brush = Brush.linearGradient(listOf(Accent, Accent2))
    val OwnBubble: Brush = Brush.linearGradient(listOf(Color(0xFF3B2F8F), Color(0xFF2B3D8F)))
}

fun parseHexColor(hex: String?, fallback: Color = SiowColors.Accent): Color {
    val raw = hex?.trim()?.removePrefix("#") ?: return fallback
    if (raw.length != 6 && raw.length != 8) return fallback
    return try {
        val v = raw.toLong(16)
        if (raw.length == 6) Color(0xFF000000L or v) else Color(v)
    } catch (_: Throwable) {
        fallback
    }
}

@Composable
fun hexColor(hex: String?, fallback: Color = SiowColors.Accent): Color =
    remember(hex, fallback) { parseHexColor(hex, fallback) }

fun presenceColor(presence: String, online: Boolean): Color {
    val p = presence.lowercase()
    if (!online) return SiowColors.Offline
    return when (p) {
        "dnd" -> SiowColors.Danger
        "idle" -> SiowColors.Idle
        "invisible", "offline" -> SiowColors.Offline
        else -> SiowColors.Success
    }
}

fun presenceKey(online: Boolean, presence: String): String {
    // Matches the desktop client: a specific public presence wins, "offline"
    // (or absent) falls back to the live online flag so stale/incomplete
    // presence strings never make an offline member look available.
    val p = presence.trim().lowercase()
    val key = if (p.isNotEmpty() && p != "offline") p else if (online) "online" else "offline"
    return "presence.$key"
}

private val SiowTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

@Composable
fun SiowTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = SiowColors.Accent,
        onPrimary = Color.White,
        primaryContainer = Color(0xFF31256B),
        onPrimaryContainer = Color(0xFFE6E0FF),
        secondary = SiowColors.Accent2,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFF24345F),
        onSecondaryContainer = Color(0xFFDCE6FF),
        tertiary = SiowColors.Success,
        onTertiary = Color(0xFF06281C),
        background = SiowColors.Bg,
        onBackground = SiowColors.Text,
        surface = SiowColors.Surface,
        onSurface = SiowColors.Text,
        surfaceVariant = SiowColors.Surface2,
        onSurfaceVariant = SiowColors.TextDim,
        surfaceContainerLowest = SiowColors.Bg,
        surfaceContainerLow = SiowColors.Surface,
        surfaceContainer = SiowColors.Surface,
        surfaceContainerHigh = SiowColors.Surface2,
        surfaceContainerHighest = SiowColors.Surface3,
        outline = SiowColors.Outline,
        outlineVariant = SiowColors.OutlineSoft,
        error = SiowColors.Danger,
        onError = Color.White,
        errorContainer = Color(0xFF4A1B29),
        onErrorContainer = Color(0xFFFFD9E0),
        scrim = Color(0xCC000000),
    )
    MaterialTheme(colorScheme = scheme, typography = SiowTypography, content = content)
}
