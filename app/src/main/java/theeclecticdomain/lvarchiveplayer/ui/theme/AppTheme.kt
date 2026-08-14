package theeclecticdomain.lvarchiveplayer.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Centralized styling so the whole app feels consistent and "finished".
 */
@Composable
fun LVAppTheme(
    themeMode: String,
    ui: UiCustomization = UiCustomization(),
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }

    val context = LocalContext.current

    val fallbackDark = darkColorScheme(
        primary = Color(0xFF7AA2FF),
        secondary = Color(0xFF8BD5CA),
        background = Color(0xFF0B0B0D),
        surface = Color(0xFF0F1115),
        surfaceVariant = Color(0xFF1A1D24),
        onPrimary = Color(0xFF0B0B0D),
        onSecondary = Color(0xFF0B0B0D),
        onBackground = Color(0xFFF2F2F5),
        onSurface = Color(0xFFF2F2F5),
    )

    val fallbackLight = lightColorScheme(
        primary = Color(0xFF2457FF),
        secondary = Color(0xFF0F766E),
        background = Color(0xFFF8F9FC),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF0F2F7),
        onPrimary = Color.White,
        onSecondary = Color.White,
        onBackground = Color(0xFF0B0B0D),
        onSurface = Color(0xFF0B0B0D),
    )

    val colors: ColorScheme = if (Build.VERSION.SDK_INT >= 31) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (isDark) fallbackDark else fallbackLight
    }

    val shapes = Shapes(
        extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
        small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
        extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)
    )

    // Slightly more "product" typography than the default.
    val typography = Typography(
        headlineSmall = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 28.sp
        ),
        titleLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 22.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        labelLarge = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 18.sp
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
    )

        val finalColors: ColorScheme = if (ui.enabled) {
        val bg = ui.backgroundColor()
        val onBg = ui.textColor()
        val btn = ui.buttonColor()
        val onBtn = if (btn.luminance() > 0.5f) Color(0xFF0B0B0D) else Color(0xFFF2F2F5)

        // Keep most of the system/dynamic palette, but override the key "brand" surfaces.
        colors.copy(
            background = bg,
            surface = bg,
            surfaceVariant = bg,
            onBackground = onBg,
            onSurface = onBg,
            onSurfaceVariant = onBg,
            primary = btn,
            primaryContainer = btn,
            onPrimary = onBtn,
            onPrimaryContainer = onBtn,
        )
    } else {
        colors
    }

MaterialTheme(
        colorScheme = finalColors,
        shapes = shapes,
        typography = typography,
        content = content
    )
}
