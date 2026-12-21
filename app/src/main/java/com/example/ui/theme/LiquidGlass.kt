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
): Modifier {
    val rim = if (activeRim) LiquidGlassTokens.ActiveRimBrush else LiquidGlassTokens.SpecularRimBrush
    return if (highOpacityDock) {
        this
            .clip(shape)
            .background(brush = LiquidGlassTokens.DockOpaqueBaseBrush, shape = shape)
            .background(brush = LiquidGlassTokens.DockTopSpecularBrush, shape = shape)
            .border(width = borderWidth, brush = rim, shape = shape)
    } else {
        this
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
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = Color.Transparent,
        border = if (activeRim) BorderStroke(1.dp, LiquidGlassTokens.ActiveRimBrush) else LiquidGlassTokens.SpecularBorderStroke,
    ) {
        Box(
            modifier = Modifier.then(
                if (highOpacityDock) {
                    Modifier
                        .background(brush = LiquidGlassTokens.DockOpaqueBaseBrush, shape = shape)
                        .background(brush = LiquidGlassTokens.DockTopSpecularBrush, shape = shape)
                } else {
                    Modifier.background(brush = LiquidGlassTokens.FillBrush, shape = shape)
                },
            ),
            content = content,
        )
    }
}
