package io.github.cyarrow.ao3reader.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import io.github.cyarrow.ao3reader.R
import io.github.cyarrow.ao3reader.data.AppAccent

/** Accent tones per theme color: light-mode primary/container/on-container, dark-mode the same. */
private data class AccentTones(
    val lightPrimary: Long, val lightContainer: Long, val lightOnContainer: Long,
    val darkPrimary: Long, val darkOnPrimary: Long, val darkContainer: Long, val darkOnContainer: Long,
)

private fun AppAccent.tones() = when (this) {
    AppAccent.Ao3Red -> AccentTones(0xFF8E1B1B, 0xFFF6DAD3, 0xFF3B0907, 0xFFF0A79B, 0xFF561410, 0xFF722420, 0xFFFFDAD4)
    AppAccent.Forest -> AccentTones(0xFF2F6B4F, 0xFFC9EBD5, 0xFF0B2E1F, 0xFF95D5B2, 0xFF0A3824, 0xFF1F5139, 0xFFC9EBD5)
    AppAccent.Indigo -> AccentTones(0xFF3A5A98, 0xFFD9E2FF, 0xFF0E1F47, 0xFFAFC6FF, 0xFF15295A, 0xFF2E4478, 0xFFD9E2FF)
    AppAccent.Wisteria -> AccentTones(0xFF6B4F9A, 0xFFEADDFF, 0xFF25124A, 0xFFD0BCFF, 0xFF3A2368, 0xFF523C80, 0xFFEADDFF)
    AppAccent.Amber -> AccentTones(0xFF8A5A00, 0xFFFFDDB0, 0xFF2C1800, 0xFFFFB95C, 0xFF4A2900, 0xFF6A3C00, 0xFFFFDDB0)
    AppAccent.Rose -> AccentTones(0xFFA23B63, 0xFFFFD9E3, 0xFF3E0020, 0xFFFFB0C8, 0xFF5E1133, 0xFF80284A, 0xFFFFD9E3)
}

/** Swatch shown in settings for each accent. */
fun AppAccent.swatch(): Color = Color(tones().lightPrimary)

/**
 * The whole app shares the reader's "paper" world: warm neutral surfaces, with a chosen accent color
 * (AO3 red by default) or, optionally, Material You colors from the wallpaper.
 */
private fun lightScheme(t: AccentTones) = lightColorScheme(
    primary = Color(t.lightPrimary),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(t.lightContainer),
    onPrimaryContainer = Color(t.lightOnContainer),
    secondary = Color(0xFF6E5B4A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEFE2D0),
    onSecondaryContainer = Color(0xFF2A1F14),
    tertiary = Color(0xFF55633F),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFAF6EE),
    onBackground = Color(0xFF221C16),
    surface = Color(0xFFFAF6EE),
    onSurface = Color(0xFF221C16),
    surfaceVariant = Color(0xFFEDE4D6),
    onSurfaceVariant = Color(0xFF51463A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5EFE4),
    surfaceContainer = Color(0xFFF0E9DD),
    surfaceContainerHigh = Color(0xFFEBE3D5),
    surfaceContainerHighest = Color(0xFFE5DCCD),
    outline = Color(0xFF85796B),
    outlineVariant = Color(0xFFD8CDBC),
    error = Color(0xFFB3261E),
)

private fun darkScheme(t: AccentTones) = darkColorScheme(
    primary = Color(t.darkPrimary),
    onPrimary = Color(t.darkOnPrimary),
    primaryContainer = Color(t.darkContainer),
    onPrimaryContainer = Color(t.darkOnContainer),
    secondary = Color(0xFFD9C4AE),
    onSecondary = Color(0xFF3C2E21),
    secondaryContainer = Color(0xFF4A3D31),
    onSecondaryContainer = Color(0xFFF2E1CC),
    tertiary = Color(0xFFBCCBA0),
    background = Color(0xFF1B1916),
    onBackground = Color(0xFFE9E1D6),
    surface = Color(0xFF1B1916),
    onSurface = Color(0xFFE9E1D6),
    surfaceVariant = Color(0xFF3A342D),
    onSurfaceVariant = Color(0xFFCFC4B6),
    surfaceContainerLowest = Color(0xFF151311),
    surfaceContainerLow = Color(0xFF221F1B),
    surfaceContainer = Color(0xFF26231F),
    surfaceContainerHigh = Color(0xFF312D28),
    surfaceContainerHighest = Color(0xFF3C3832),
    outline = Color(0xFF998E80),
    outlineVariant = Color(0xFF4A433B),
    error = Color(0xFFF2B8B5),
)

/**
 * The reader's bundled serif, for titles outside the reader. Loaded asynchronously: the file is 16 MB and
 * must not hold up the first frame, so titles start in the system font.
 */
@OptIn(ExperimentalTextApi::class)
val BookSerif = FontFamily(
    listOf(FontWeight.SemiBold, FontWeight.Bold).map {
        Font(R.font.noto_serif_tc, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)),
            loadingStrategy = FontLoadingStrategy.Async)
    },
)

/** Titles are set like a book; body text, labels and buttons stay in the system sans for legibility at small sizes. */
private val AppTypography = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontFamily = BookSerif, fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontFamily = BookSerif, fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontFamily = BookSerif, fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun AO3ReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accent: AppAccent = AppAccent.Ao3Red,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> darkScheme(accent.tones())
        else -> lightScheme(accent.tones())
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, content = content)
}
