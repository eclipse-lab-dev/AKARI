package com.example.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Theme-reactive Pure Compose Liquid Glass primitives for Alya Beat:
 * - Adapts surface fills, specular rims, dock bases, and top highlights to the active theme
 * - Preserves crisp AMOLED contrast on Phantom AMOLED (#000000) and luminous frost glass on Frost Sakura
 * - High-opacity dock variant prevents list bleed-through while keeping subtle glass depth
 */
object LiquidGlassTokens {
    val FillBrush: Brush
        get() {
            val baseAlpha = if (AurisColors.IsAmoled) 0.94f else 0.88f
            val midAlpha = if (AurisColors.IsAmoled) 0.96f else 0.91f
            val botAlpha = if (AurisColors.IsAmoled) 0.98f else 0.94f
            return Brush.verticalGradient(
                colors = listOf(
                    AurisColors.Surface.copy(alpha = baseAlpha),
                    AurisColors.SurfaceElevated.copy(alpha = midAlpha),
                    AurisColors.CanvasMid.copy(alpha = botAlpha),
                ),
            )
        }

    val DockOpaqueBaseBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                AurisColors.Surface.copy(alpha = 0.95f),
                AurisColors.Void.copy(alpha = 0.97f),
                AurisColors.VoidBottom.copy(alpha = 0.99f),
            ),
        )

    val DockTopSpecularBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                AurisColors.AlyaFrostBlue.copy(alpha = 0.14f),
                Color.Transparent,
                Color.Transparent,
            ),
        )

    /** Translucent frosted glass fill for the bottom dock so the live ambient glow shines softly through. */
    val AmbientDockBaseBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                AurisColors.Surface.copy(alpha = if (AurisColors.IsAmoled) 0.72f else 0.56f),
                AurisColors.Void.copy(alpha = if (AurisColors.IsAmoled) 0.78f else 0.64f),
                AurisColors.VoidBottom.copy(alpha = if (AurisColors.IsAmoled) 0.84f else 0.72f),
            ),
        )

    val AmbientDockTopSpecularBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.12f),
                Color.White.copy(alpha = 0.03f),
                Color.Transparent,
            ),
        )

    val AmbientDockRimBrush: Brush
        get() = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                AurisColors.Accent.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.10f),
            ),
        )

    val SpecularRimBrush: Brush
        get() = Brush.linearGradient(
            colors = listOf(
                AurisColors.AlyaFrostBlue.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.16f),
                AurisColors.Accent.copy(alpha = 0.18f),
            ),
        )

    val DockRimBrush: Brush
        get() = SpecularRimBrush

    val ActiveRimBrush: Brush
        get() = Brush.linearGradient(
            colors = listOf(
                AurisColors.Accent.copy(alpha = 0.60f),
                Color.White.copy(alpha = 0.36f),
                AurisColors.GlowSecondary.copy(alpha = 0.42f),
            ),
        )

    val LavenderBadgeFill: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                AurisColors.Accent.copy(alpha = 0.24f),
                AurisColors.GlowSecondary.copy(alpha = 0.16f),
                AurisColors.AlyaFrostBlue.copy(alpha = 0.10f),
            ),
        )

    val LavenderBadgeRim: Brush
        get() = Brush.linearGradient(
            colors = listOf(
                AurisColors.Accent.copy(alpha = 0.36f),
                Color.White.copy(alpha = 0.24f),
                AurisColors.GlowSecondary.copy(alpha = 0.20f),
            ),
        )

    val OpaqueSheetTopRimBrush: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                AurisColors.Accent.copy(alpha = 0.30f),
                Color.White.copy(alpha = 0.14f),
                Color.Transparent,
            ),
        )

    val SpecularBorderStroke: BorderStroke
        get() = BorderStroke(1.dp, SpecularRimBrush)
}

fun Modifier.liquidGlass(
    shape: Shape = CircleShape,
    borderWidth: Dp = 1.dp,
    highOpacityDock: Boolean = false,
    activeRim: Boolean = false,
    ambientDock: Boolean = false,
): Modifier {
    val rim = when {
        activeRim -> LiquidGlassTokens.ActiveRimBrush
        ambientDock -> LiquidGlassTokens.AmbientDockRimBrush
        else -> LiquidGlassTokens.SpecularRimBrush
    }
    return when {
        ambientDock -> this
            .clip(shape)
            .background(brush = LiquidGlassTokens.AmbientDockBaseBrush, shape = shape)
            .background(brush = LiquidGlassTokens.AmbientDockTopSpecularBrush, shape = shape)
            .border(width = borderWidth, brush = rim, shape = shape)
        highOpacityDock -> this
            .clip(shape)
            .background(brush = LiquidGlassTokens.DockOpaqueBaseBrush, shape = shape)
            .background(brush = LiquidGlassTokens.DockTopSpecularBrush, shape = shape)
            .border(width = borderWidth, brush = rim, shape = shape)
        else -> this
            .clip(shape)
            .background(brush = LiquidGlassTokens.FillBrush, shape = shape)
            .border(width = borderWidth, brush = rim, shape = shape)
    }
}

fun Modifier.opaqueSheetRim(
    shape: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    borderWidth: Dp = 1.dp,
): Modifier = this
    .clip(shape)
    .background(color = AurisColors.OpaqueSheet, shape = shape)
    .border(width = borderWidth, brush = LiquidGlassTokens.OpaqueSheetTopRimBrush, shape = shape)

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    highOpacityDock: Boolean = false,
    activeRim: Boolean = false,
    ambientDock: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val borderStroke = when {
        activeRim -> BorderStroke(1.dp, LiquidGlassTokens.ActiveRimBrush)
        ambientDock -> BorderStroke(1.dp, LiquidGlassTokens.AmbientDockRimBrush)
        else -> LiquidGlassTokens.SpecularBorderStroke
    }
    Surface(
        modifier = modifier,
        shape = shape,
        color = Color.Transparent,
        border = borderStroke,
    ) {
        Box(
            modifier = Modifier.then(
                when {
                    ambientDock -> Modifier
                        .background(brush = LiquidGlassTokens.AmbientDockBaseBrush, shape = shape)
                        .background(brush = LiquidGlassTokens.AmbientDockTopSpecularBrush, shape = shape)
                    highOpacityDock -> Modifier
                        .background(brush = LiquidGlassTokens.DockOpaqueBaseBrush, shape = shape)
                        .background(brush = LiquidGlassTokens.DockTopSpecularBrush, shape = shape)
                    else -> Modifier.background(brush = LiquidGlassTokens.FillBrush, shape = shape)
                },
            ),
            content = content,
        )
    }
}
