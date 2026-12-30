package com.inkflow.pdfnotes.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Cohesive InkFlow visual palette inspired by physical stationery, warm paper, and anodized graphite.
 * Replaces stock Material 3 purple defaults with one unified, restrained ink-and-paper aesthetic.
 */
@Immutable
data class InkFlowPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceFrosted: Color,
    val surfaceSubtle: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val warmAccent: Color,
    val danger: Color
)

private val LightInkFlowPalette = InkFlowPalette(
    isDark = false,
    background = Color(0xFFF6F5F1),       // Warm stone paper
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFCFBF9),
    surfaceFrosted = Color(0xF5FFFFFF),
    surfaceSubtle = Color(0xFFECEAE4),
    border = Color(0x1418191D),
    borderStrong = Color(0x2618191D),
    textPrimary = Color(0xFF17181C),      // Deep graphite ink
    textSecondary = Color(0xFF474B57),
    textMuted = Color(0xFF7B808E),
    accent = Color(0xFF2F5CE0),           // Refined royal cobalt ink
    accentSoft = Color(0x1A2F5CE0),
    onAccent = Color(0xFFFFFFFF),
    warmAccent = Color(0xFFD97706),       // Bookmark amber
    danger = Color(0xFFD93838)
)

private val DarkInkFlowPalette = InkFlowPalette(
    isDark = true,
    background = Color(0xFF0F1013),       // Deep anodized obsidian
    surface = Color(0xFF181A1F),
    surfaceElevated = Color(0xFF20232A),
    surfaceFrosted = Color(0xF01A1C22),
    surfaceSubtle = Color(0xFF242730),
    border = Color(0x1AFFFFFF),
    borderStrong = Color(0x2EFFFFFF),
    textPrimary = Color(0xFFF3F4F6),
    textSecondary = Color(0xFFC2C6D1),
    textMuted = Color(0xFF838998),
    accent = Color(0xFF5B87FF),           // Luminous cobalt for dark surfaces
    accentSoft = Color(0x245B87FF),
    onAccent = Color(0xFF0A0D14),
    warmAccent = Color(0xFFF59E0B),
    danger = Color(0xFFEF5350)
)

val LocalInkFlowPalette = staticCompositionLocalOf { LightInkFlowPalette }

object InkFlowMotion {
    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> bouncySpring() = spring<T>(
        dampingRatio = 0.65f,
        stiffness = Spring.StiffnessMedium
    )
}

@Composable
fun InkFlowTheme(
    darkMode: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (darkMode) DarkInkFlowPalette else LightInkFlowPalette

    val colorScheme = if (darkMode) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            secondary = palette.textSecondary,
            onSecondary = palette.background,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.textMuted,
            surfaceContainerHigh = palette.surfaceElevated,
            outline = palette.borderStrong,
            outlineVariant = palette.border,
            error = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            secondary = palette.textSecondary,
            onSecondary = Color.White,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceSubtle,
            onSurfaceVariant = palette.textMuted,
            surfaceContainerHigh = palette.surfaceElevated,
            outline = palette.borderStrong,
            outlineVariant = palette.border,
            error = palette.danger
        )
    }

    CompositionLocalProvider(LocalInkFlowPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}

/**
 * Subtle tactile spring press scale for cards, chips, and floating buttons.
 */
fun Modifier.bounceClick(
    pressedScale: Float = 0.95f,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "bounceScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

object InkFlowIcons {
    /**
     * Classic tilted rubber eraser icon with filled upper sleeve, outlined tip, and surface line.
     */
    val Eraser: androidx.compose.ui.graphics.vector.ImageVector by lazy {
        androidx.compose.ui.graphics.vector.ImageVector.Builder(
            name = "Eraser",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Filled upper half (eraser sleeve)
            addPath(
                pathData = androidx.compose.ui.graphics.vector.PathParser()
                    .parsePathString("M 13.8 2.8 L 20.2 9.2 L 14.2 15.2 L 7.8 8.8 Z")
                    .toNodes(),
                fill = androidx.compose.ui.graphics.SolidColor(Color.Black)
            )
            // Full tilted eraser outline + bottom wipe line
            addPath(
                pathData = androidx.compose.ui.graphics.vector.PathParser()
                    .parsePathString("M 13.8 2.8 L 20.2 9.2 L 9.2 20.2 L 2.8 13.8 Z M 9.2 20.2 L 20.8 20.2")
                    .toNodes(),
                stroke = androidx.compose.ui.graphics.SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
                strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        }.build()
    }
}

