package com.example.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class BillPulseColors(
    val gradientStart: Color,
    val gradientEnd: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val success: Color,
    val warning: Color,
    val isDark: Boolean
)

val LocalBillPulseColors = staticCompositionLocalOf {
    BillPulseColors(
        gradientStart = IndigoPrimary,
        gradientEnd = EmeraldSecondary,
        glassSurface = Color.White.copy(alpha = 0.78f),
        glassBorder = Color.White.copy(alpha = 0.45f),
        success = EmeraldSecondary,
        warning = WarningAmber,
        isDark = false
    )
}

val BillPulseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private fun buildColorScheme(palette: AppPalette, dark: Boolean): ColorScheme {
    return when (palette) {
        AppPalette.INDIGO -> if (dark) {
            darkColorScheme(
                primary = IndigoPrimaryDark,
                onPrimary = Color(0xFF0F172A),
                primaryContainer = IndigoContainerDark,
                onPrimaryContainer = Color(0xFFE0E7FF),
                secondary = EmeraldSecondaryDark,
                onSecondary = Color(0xFF022C22),
                secondaryContainer = EmeraldContainerDark,
                onSecondaryContainer = Color(0xFFD1FAE5),
                tertiary = CyanAccent,
                background = DarkBackground,
                onBackground = DarkOnSurface,
                surface = DarkSurface,
                onSurface = DarkOnSurface,
                surfaceVariant = DarkSurfaceVariant,
                onSurfaceVariant = DarkOnSurfaceVariant,
                outline = DarkOutline,
                error = ErrorRoseDark
            )
        } else {
            lightColorScheme(
                primary = IndigoPrimary,
                onPrimary = Color.White,
                primaryContainer = IndigoContainer,
                onPrimaryContainer = Color(0xFF1E1B4B),
                secondary = EmeraldSecondary,
                onSecondary = Color.White,
                secondaryContainer = EmeraldContainer,
                onSecondaryContainer = Color(0xFF064E3B),
                tertiary = CyanAccent,
                background = LightBackground,
                onBackground = LightOnSurface,
                surface = LightSurface,
                onSurface = LightOnSurface,
                surfaceVariant = LightSurfaceVariant,
                onSurfaceVariant = LightOnSurfaceVariant,
                outline = LightOutline,
                error = ErrorRose
            )
        }

        AppPalette.EMERALD -> if (dark) {
            darkColorScheme(
                primary = EmeraldSecondaryDark,
                onPrimary = Color(0xFF022C22),
                primaryContainer = EmeraldContainerDark,
                onPrimaryContainer = Color(0xFFD1FAE5),
                secondary = IndigoPrimaryDark,
                onSecondary = Color(0xFF0F172A),
                secondaryContainer = IndigoContainerDark,
                onSecondaryContainer = Color(0xFFE0E7FF),
                tertiary = CyanAccent,
                background = DarkBackground,
                onBackground = DarkOnSurface,
                surface = DarkSurface,
                onSurface = DarkOnSurface,
                surfaceVariant = DarkSurfaceVariant,
                onSurfaceVariant = DarkOnSurfaceVariant,
                outline = DarkOutline,
                error = ErrorRoseDark
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF059669),
                onPrimary = Color.White,
                primaryContainer = EmeraldContainer,
                onPrimaryContainer = Color(0xFF064E3B),
                secondary = IndigoPrimary,
                onSecondary = Color.White,
                secondaryContainer = IndigoContainer,
                onSecondaryContainer = Color(0xFF1E1B4B),
                tertiary = CyanAccent,
                background = LightBackground,
                onBackground = LightOnSurface,
                surface = LightSurface,
                onSurface = LightOnSurface,
                surfaceVariant = LightSurfaceVariant,
                onSurfaceVariant = LightOnSurfaceVariant,
                outline = LightOutline,
                error = ErrorRose
            )
        }

        AppPalette.PURPLE -> if (dark) {
            darkColorScheme(
                primary = PurplePrimaryDark,
                onPrimary = Color(0xFF1E1B4B),
                primaryContainer = PurpleContainerDark,
                onPrimaryContainer = Color(0xFFEDE9FE),
                secondary = EmeraldSecondaryDark,
                onSecondary = Color(0xFF022C22),
                secondaryContainer = EmeraldContainerDark,
                onSecondaryContainer = Color(0xFFD1FAE5),
                tertiary = CyanAccent,
                background = DarkBackground,
                onBackground = DarkOnSurface,
                surface = DarkSurface,
                onSurface = DarkOnSurface,
                surfaceVariant = DarkSurfaceVariant,
                onSurfaceVariant = DarkOnSurfaceVariant,
                outline = DarkOutline,
                error = ErrorRoseDark
            )
        } else {
            lightColorScheme(
                primary = PurplePrimary,
                onPrimary = Color.White,
                primaryContainer = PurpleContainer,
                onPrimaryContainer = Color(0xFF2E1065),
                secondary = EmeraldSecondary,
                onSecondary = Color.White,
                secondaryContainer = EmeraldContainer,
                onSecondaryContainer = Color(0xFF064E3B),
                tertiary = CyanAccent,
                background = LightBackground,
                onBackground = LightOnSurface,
                surface = LightSurface,
                onSurface = LightOnSurface,
                surfaceVariant = LightSurfaceVariant,
                onSurfaceVariant = LightOnSurfaceVariant,
                outline = LightOutline,
                error = ErrorRose
            )
        }

        AppPalette.DARK_SLATE -> darkColorScheme(
            primary = IndigoPrimaryDark,
            onPrimary = Color(0xFF0B1120),
            primaryContainer = Color(0xFF1E293B),
            onPrimaryContainer = Color(0xFFE0E7FF),
            secondary = EmeraldSecondaryDark,
            onSecondary = Color(0xFF022C22),
            secondaryContainer = Color(0xFF064E3B),
            onSecondaryContainer = Color(0xFFD1FAE5),
            tertiary = CyanAccent,
            background = Color(0xFF060A14),
            onBackground = DarkOnSurface,
            surface = Color(0xFF0F172A),
            onSurface = DarkOnSurface,
            surfaceVariant = Color(0xFF1E293B),
            onSurfaceVariant = DarkOnSurfaceVariant,
            outline = Color(0xFF334155),
            error = ErrorRoseDark
        )
    }
}

@Composable
fun BillPulseTheme(
    palette: AppPalette = AppPalette.INDIGO,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when {
        palette == AppPalette.DARK_SLATE -> true
        themeMode == ThemeMode.DARK -> true
        themeMode == ThemeMode.LIGHT -> false
        else -> systemDark
    }

    val colorScheme = buildColorScheme(palette, useDark)
    val customColors = when (palette) {
        AppPalette.INDIGO -> BillPulseColors(
            gradientStart = if (useDark) Color(0xFF312E81) else IndigoPrimary,
            gradientEnd = if (useDark) Color(0xFF065F46) else EmeraldSecondary,
            glassSurface = if (useDark) Color(0xFF1E293B).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.82f),
            glassBorder = if (useDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.70f),
            success = if (useDark) EmeraldSecondaryDark else EmeraldSecondary,
            warning = WarningAmber,
            isDark = useDark
        )
        AppPalette.EMERALD -> BillPulseColors(
            gradientStart = if (useDark) Color(0xFF064E3B) else Color(0xFF059669),
            gradientEnd = if (useDark) Color(0xFF312E81) else IndigoPrimary,
            glassSurface = if (useDark) Color(0xFF1E293B).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.82f),
            glassBorder = if (useDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.70f),
            success = if (useDark) EmeraldSecondaryDark else EmeraldSecondary,
            warning = WarningAmber,
            isDark = useDark
        )
        AppPalette.PURPLE -> BillPulseColors(
            gradientStart = if (useDark) Color(0xFF4C1D95) else PurplePrimary,
            gradientEnd = if (useDark) Color(0xFF065F46) else EmeraldSecondary,
            glassSurface = if (useDark) Color(0xFF1E293B).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.82f),
            glassBorder = if (useDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.70f),
            success = if (useDark) EmeraldSecondaryDark else EmeraldSecondary,
            warning = WarningAmber,
            isDark = useDark
        )
        AppPalette.DARK_SLATE -> BillPulseColors(
            gradientStart = Color(0xFF1E1B4B),
            gradientEnd = Color(0xFF064E3B),
            glassSurface = Color(0xFF1E293B).copy(alpha = 0.78f),
            glassBorder = Color.White.copy(alpha = 0.14f),
            success = EmeraldSecondaryDark,
            warning = WarningAmber,
            isDark = true
        )
    }

    CompositionLocalProvider(LocalBillPulseColors provides customColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BillPulseTypography,
            shapes = BillPulseShapes,
            content = content
        )
    }
}
