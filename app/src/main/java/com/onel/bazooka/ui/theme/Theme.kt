package com.onel.bazooka.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** Dark, light, or whatever the phone is set to. */
enum class AppearanceMode(val label: String) { SYSTEM("Match phone"), LIGHT("Light"), DARK("Dark") }

/**
 * The selectable looks. Each has a dark and a light version. To add another: add an entry here
 * and a branch in [schemeFor]. Everything in the UI reads MaterialTheme, so nothing else changes.
 * (BAZOOKA is the old internal name of Ember; it stays so saved choices still load.)
 */
enum class AppTheme(val label: String, val blurb: String) {
    BAZOOKA("Ember", "Gunmetal and muzzle-flash orange"),
    LUXURY("Luxury Cinema", "Black, bronze and champagne gold"),
    NEON("Neon Noir", "Electric cyan and hot magenta on midnight"),
    AURORA("Aurora", "Northern-lights green and violet"),
    OCEAN("Deep Ocean", "Abyss blue with glowing teal"),
    SAKURA("Sakura Dusk", "Cherry-blossom pink on twilight plum"),
    PLUS_ULTRA("Plus Ultra", "Hero red, gold and electric blue"),
    PLAIN("Plain", "Simple and quiet. No glows, no bouncing, no effects"),
}

/** False in the Plain theme: screens skip the glows, entrance slides and bouncy presses. */
val LocalFancy = staticCompositionLocalOf { true }

private fun darkScheme(
    primary: Long, secondary: Long, bg: Long, surface: Long, variant: Long, text: Long, muted: Long,
    onPrimary: Long = 0xFF000000, outline: Long = 0xFF5C6370, error: Long = 0xFFFF6B6B,
): ColorScheme = darkColorScheme(
    primary = Color(primary), onPrimary = Color(onPrimary),
    secondary = Color(secondary), onSecondary = Color(onPrimary),
    background = Color(bg), onBackground = Color(text),
    surface = Color(surface), onSurface = Color(text),
    surfaceVariant = Color(variant), onSurfaceVariant = Color(muted),
    outline = Color(outline), outlineVariant = Color(variant), error = Color(error),
)

private fun lightScheme(
    primary: Long, secondary: Long, bg: Long, surface: Long, variant: Long, text: Long, muted: Long,
    onPrimary: Long = 0xFFFFFFFF, outline: Long = 0xFF8A8F98, error: Long = 0xFFC62828,
): ColorScheme = lightColorScheme(
    primary = Color(primary), onPrimary = Color(onPrimary),
    secondary = Color(secondary), onSecondary = Color(onPrimary),
    background = Color(bg), onBackground = Color(text),
    surface = Color(surface), onSurface = Color(text),
    surfaceVariant = Color(variant), onSurfaceVariant = Color(muted),
    outline = Color(outline), outlineVariant = Color(variant), error = Color(error),
)

fun schemeFor(theme: AppTheme, dark: Boolean = true): ColorScheme = when (theme) {
    AppTheme.BAZOOKA -> if (dark)
        darkScheme(0xFFFF6A1A, 0xFFFFB347, 0xFF121417, 0xFF1C1F24, 0xFF262A31, 0xFFECEFF4, 0xFFB4BAC4)
    else lightScheme(0xFFD9480F, 0xFFB86E00, 0xFFFAF6F2, 0xFFFFFFFF, 0xFFEFE7E0, 0xFF1F1A17, 0xFF6B625B)

    AppTheme.LUXURY -> if (dark)
        darkScheme(0xFFD9BC82, 0xFFB07D4F, 0xFF0D0A08, 0xFF181310, 0xFF2A211B, 0xFFF3EADA, 0xFFC2B49C,
            onPrimary = 0xFF1B1409, outline = 0xFF6B5A47, error = 0xFFE08A7A)
    else lightScheme(0xFF8A6A2F, 0xFF8C5A30, 0xFFF8F2E6, 0xFFFFFCF5, 0xFFEBDFC8, 0xFF2A2015, 0xFF76674F)

    AppTheme.NEON -> if (dark)
        darkScheme(0xFF00E5FF, 0xFFFF2BD6, 0xFF080A18, 0xFF10132B, 0xFF1A1E40, 0xFFE8ECFF, 0xFF9AA3D6,
            outline = 0xFF3A4080)
    else lightScheme(0xFF007C91, 0xFFC2009B, 0xFFF3F5FF, 0xFFFFFFFF, 0xFFE2E6FA, 0xFF10132B, 0xFF565C86)

    AppTheme.AURORA -> if (dark)
        darkScheme(0xFF3DFFA8, 0xFFA77BFF, 0xFF07130F, 0xFF0E1F19, 0xFF173028, 0xFFE6FFF4, 0xFF9CC4B2,
            outline = 0xFF2F6050)
    else lightScheme(0xFF008A55, 0xFF6C3FD1, 0xFFF1FBF6, 0xFFFFFFFF, 0xFFDDF1E7, 0xFF0A1F17, 0xFF4F6B5E)

    AppTheme.OCEAN -> if (dark)
        darkScheme(0xFF2DE2D0, 0xFF5AA9FF, 0xFF06111F, 0xFF0B1B30, 0xFF132844, 0xFFE4F1FF, 0xFF93B1D1,
            outline = 0xFF2C4E78)
    else lightScheme(0xFF00796B, 0xFF1565C0, 0xFFEFF6FC, 0xFFFFFFFF, 0xFFDCE9F5, 0xFF0A1B2E, 0xFF4B6784)

    AppTheme.SAKURA -> if (dark)
        darkScheme(0xFFFF8FB8, 0xFFC9A0FF, 0xFF140C16, 0xFF1F1522, 0xFF2D1F32, 0xFFFFEAF2, 0xFFD3AFC2,
            outline = 0xFF6B4A5E)
    else lightScheme(0xFFC2185B, 0xFF7E57C2, 0xFFFFF4F8, 0xFFFFFFFF, 0xFFF9E1EB, 0xFF2A1020, 0xFF7C5468)

    AppTheme.PLAIN -> if (dark)
        darkScheme(0xFF8AB4F8, 0xFF9AA0A6, 0xFF121212, 0xFF1E1E1E, 0xFF2A2A2A, 0xFFE8EAED, 0xFF9AA0A6,
            outline = 0xFF5F6368)
    else lightScheme(0xFF1A73E8, 0xFF5F6368, 0xFFFFFFFF, 0xFFF3F4F6, 0xFFE8EAED, 0xFF202124, 0xFF5F6368)

    AppTheme.PLUS_ULTRA -> if (dark)
        darkScheme(0xFFFF3B3B, 0xFFFFC53D, 0xFF0A0F1F, 0xFF121A33, 0xFF1C2748, 0xFFF1F4FF, 0xFFA6B0D6,
            outline = 0xFF39467A)
    else lightScheme(0xFFD32020, 0xFF1F5FD6, 0xFFF4F6FF, 0xFFFFFFFF, 0xFFE2E8FA, 0xFF0A0F1F, 0xFF566089)
}

// Luxury uses a serif for headings and a more restrained, squarer shape language.
private val LuxuryTypography = Typography().let { base ->
    base.copy(
        headlineLarge = base.headlineLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal),
        headlineMedium = base.headlineMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal),
        headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal),
        titleLarge = base.titleLarge.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal),
        titleMedium = base.titleMedium.copy(fontFamily = FontFamily.Serif, letterSpacing = 0.4.sp),
        titleSmall = base.titleSmall.copy(letterSpacing = 1.2.sp),
    )
}

// Neon and Plus Ultra shout: heavy, slightly tracked headings.
private val BoldTypography = Typography().let { base ->
    base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Black, letterSpacing = 0.5.sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Black, letterSpacing = 0.5.sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.0.sp),
    )
}

private val LuxuryShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

private val SoftShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** True when this combination of mode and phone setting is a dark look. */
@Composable
fun isDark(mode: AppearanceMode): Boolean = when (mode) {
    AppearanceMode.SYSTEM -> isSystemInDarkTheme()
    AppearanceMode.LIGHT -> false
    AppearanceMode.DARK -> true
}

@Composable
fun CineVaultTheme(theme: AppTheme, mode: AppearanceMode, content: @Composable () -> Unit) {
    val dark = isDark(mode)
    val scheme = schemeFor(theme, dark)

    // keep the status and navigation bar icons readable in the chosen look, not just the phone's
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            val c = WindowCompat.getInsetsController(window, view)
            c.isAppearanceLightStatusBars = !dark
            c.isAppearanceLightNavigationBars = !dark
        }
    }

    // Text with no color of its own must use the theme's text color, not Compose's default black
    val withDefaults: @Composable () -> Unit = {
        CompositionLocalProvider(
            LocalContentColor provides scheme.onBackground,
            LocalFancy provides (theme != AppTheme.PLAIN),
            content = content
        )
    }
    when (theme) {
        AppTheme.LUXURY -> MaterialTheme(colorScheme = scheme, typography = LuxuryTypography, shapes = LuxuryShapes, content = withDefaults)
        AppTheme.NEON, AppTheme.PLUS_ULTRA -> MaterialTheme(colorScheme = scheme, typography = BoldTypography, content = withDefaults)
        AppTheme.SAKURA, AppTheme.AURORA -> MaterialTheme(colorScheme = scheme, shapes = SoftShapes, content = withDefaults)
        else -> MaterialTheme(colorScheme = scheme, content = withDefaults)
    }
}
