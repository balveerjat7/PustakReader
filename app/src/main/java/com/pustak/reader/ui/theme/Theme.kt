package com.pustak.reader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.pustak.reader.data.prefs.ReaderThemeMode

private val ForestGreen = Color(0xFF2E4A3E)
private val Terracotta = Color(0xFFC66B3D)
private val WarmCream = Color(0xFFF7F4EE)
private val SoftPaper = Color(0xFFFFFFFF)
private val InkCharcoal = Color(0xFF1F2320)
private val MutedSlate = Color(0xFF606861)

private val AppLightColors = lightColorScheme(
    primary = ForestGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E5DC),
    onPrimaryContainer = Color(0xFF12261E),
    secondary = Terracotta,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF7E0D3),
    onSecondaryContainer = Color(0xFF421E0B),
    background = WarmCream,
    onBackground = InkCharcoal,
    surface = SoftPaper,
    onSurface = InkCharcoal,
    surfaceVariant = Color(0xFFECE7DC),
    onSurfaceVariant = MutedSlate
)

private val AppDarkColors = darkColorScheme(
    primary = Color(0xFF8EC2AB),
    onPrimary = Color(0xFF0E291E),
    primaryContainer = Color(0xFF213C30),
    onPrimaryContainer = Color(0xFFD6E5DC),
    secondary = Color(0xFFE8A07A),
    onSecondary = Color(0xFF461D07),
    background = Color(0xFF141614),
    onBackground = Color(0xFFE6E3DC),
    surface = Color(0xFF1C201C),
    onSurface = Color(0xFFE6E3DC),
    surfaceVariant = Color(0xFF292E29),
    onSurfaceVariant = Color(0xFFAAB0AA)
)

data class ReaderPalette(
    val background: Color,
    val surface: Color,
    val text: Color,
    val mutedText: Color,
    val divider: Color,
    val accent: Color,
    val isDark: Boolean
)

fun ReaderThemeMode.toPalette(): ReaderPalette = when (this) {
    ReaderThemeMode.LIGHT -> ReaderPalette(
        background = Color(0xFFFCFCFA),
        surface = Color(0xFFF1EFE9),
        text = Color(0xFF1D1F1E),
        mutedText = Color(0xFF656A66),
        divider = Color(0xFFE0DDD5),
        accent = ForestGreen,
        isDark = false
    )
    ReaderThemeMode.SEPIA -> ReaderPalette(
        background = Color(0xFFF5ECD7),
        surface = Color(0xFFEBE0C6),
        text = Color(0xFF3A2E1F),
        mutedText = Color(0xFF72604A),
        divider = Color(0xFFD9CBB0),
        accent = Color(0xFF8B4A2B),
        isDark = false
    )
    ReaderThemeMode.DARK -> ReaderPalette(
        background = Color(0xFF1B1C1E),
        surface = Color(0xFF26282B),
        text = Color(0xFFDAD8D2),
        mutedText = Color(0xFF93969B),
        divider = Color(0xFF34373B),
        accent = Color(0xFF8EC2AB),
        isDark = true
    )
    ReaderThemeMode.AMOLED -> ReaderPalette(
        background = Color(0xFF000000),
        surface = Color(0xFF121212),
        text = Color(0xFFBDBAB2),
        mutedText = Color(0xFF7A7872),
        divider = Color(0xFF222222),
        accent = Color(0xFFD9956C),
        isDark = true
    )
}

object HighlightColors {
    val options = listOf(
        "#FFE082" to "Amber",
        "#A5D6A7" to "Mint",
        "#90CAF9" to "Sky",
        "#F48FB1" to "Rose"
    )

    fun parseColor(hex: String, alpha: Float = 0.45f): Color {
        val parsed = runCatching { Color(android.graphics.Color.parseColor(hex)) }
            .getOrDefault(Color(0xFFFFE082))
        return parsed.copy(alpha = alpha)
    }
}

@Composable
fun PustakTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) AppDarkColors else AppLightColors,
        content = content
    )
}
