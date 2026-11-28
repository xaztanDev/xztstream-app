package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.preferences.AppLanguage
import com.example.data.preferences.ThemeAccent
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.stringsFor

val XztShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

object XztMotion {
    const val FastMs = 180
    const val StandardMs = 240
}

@Composable
fun XztStreamTheme(
    themeAccent: ThemeAccent = ThemeAccent.CRIMSON,
    pureOledBlack: Boolean = true,
    language: AppLanguage = AppLanguage.INDONESIAN,
    content: @Composable () -> Unit
) {
    val accentColor = Color(themeAccent.hex)
    val canvasColor = if (pureOledBlack) ObsidianCanvas else SlateCanvas
    val elevated = if (pureOledBlack) ElevatedSurface else Color(0xFF151822)
    val card = if (pureOledBlack) SurfaceCard else Color(0xFF1D212E)

    val colorScheme = darkColorScheme(
        primary = accentColor,
        onPrimary = TextPrimary,
        primaryContainer = accentColor.copy(alpha = 0.78f),
        onPrimaryContainer = TextPrimary,
        secondary = card,
        onSecondary = TextPrimary,
        secondaryContainer = elevated,
        onSecondaryContainer = TextSecondary,
        tertiary = TextSecondary,
        onTertiary = canvasColor,
        background = canvasColor,
        onBackground = TextPrimary,
        surface = elevated,
        onSurface = TextPrimary,
        surfaceVariant = card,
        onSurfaceVariant = TextSecondary,
        surfaceContainerLowest = canvasColor,
        surfaceContainerLow = elevated,
        surfaceContainer = card,
        surfaceContainerHigh = card,
        outline = HairlineBorder,
        outlineVariant = HairlineBorder,
        error = CrimsonRed,
        onError = TextPrimary
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    CompositionLocalProvider(
        LocalAppStrings provides stringsFor(language)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = XztTypography,
            shapes = XztShapes,
            content = content
        )
    }
}
