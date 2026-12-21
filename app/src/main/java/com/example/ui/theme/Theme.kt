package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalLiquidGlass = staticCompositionLocalOf { true }
val LocalReduceMotion = staticCompositionLocalOf { false }
val LocalHapticsEnabled = staticCompositionLocalOf { true }

@Composable
fun AurisTheme(
    themeId: String = AurisPaletteTheme.ALYA_OBSIDIAN.id,
    fontStyleId: String = "modern",
    liquidGlass: Boolean = true,
    reduceMotion: Boolean = false,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val activeTheme = AurisPaletteTheme.byId(themeId)
    val activeFont = AurisFontStyle.byId(fontStyleId)
    if (AurisColors.theme != activeTheme) {
        AurisColors.theme = activeTheme
    }
    if (AurisType.fontStyle != activeFont) {
        AurisType.fontStyle = activeFont
    }

    val p = activeTheme.palette
    val targetAccent = AurisColors.remoteAccentOverride ?: p.accent
    val transitionSpec = if (reduceMotion) snap<Color>() else tween<Color>(durationMillis = 320)

    val canvasTop by animateColorAsState(p.canvasTop, transitionSpec, label = "theme_bg_top")
    val canvasMid by animateColorAsState(p.canvasMid, transitionSpec, label = "theme_bg_mid")
    val canvasBottom by animateColorAsState(p.canvasBottom, transitionSpec, label = "theme_bg_bottom")
    val background by animateColorAsState(p.canvas, transitionSpec, label = "theme_bg")
    val cardSurface by animateColorAsState(p.surface, transitionSpec, label = "theme_card_surface")
    val pillVariantSurface by animateColorAsState(p.surfaceVariant, transitionSpec, label = "theme_variant_surface")
    val opaqueSheetSurface by animateColorAsState(p.surfaceRaised, transitionSpec, label = "theme_opaque_surface")
    val softHighlight by animateColorAsState(p.softHighlight, transitionSpec, label = "theme_soft_hi")
    val softShadow by animateColorAsState(p.softShadow, transitionSpec, label = "theme_soft_sh")
    val primary by animateColorAsState(targetAccent, transitionSpec, label = "theme_primary")
    val secondary by animateColorAsState(p.glowSecondary, transitionSpec, label = "theme_secondary")
    val tertiaryAccent by animateColorAsState(p.tertiaryAccent, transitionSpec, label = "theme_tertiary_accent")
    val onBackground by animateColorAsState(p.primary, transitionSpec, label = "theme_on_bg")
    val onSurface by animateColorAsState(p.primary, transitionSpec, label = "theme_on_surface")
    val onSurfaceVariant by animateColorAsState(p.secondary, transitionSpec, label = "theme_on_surface_variant")
    val tertiaryText by animateColorAsState(p.tertiary, transitionSpec, label = "theme_tertiary")
    val faint by animateColorAsState(p.faint, transitionSpec, label = "theme_faint")
    val outline by animateColorAsState(p.hairline, transitionSpec, label = "theme_outline")
    val outlineVariant by animateColorAsState(p.edge, transitionSpec, label = "theme_outline_variant")
    val primaryContainer by animateColorAsState(p.primaryContainer, transitionSpec, label = "theme_primary_container")
    val onPrimaryContainer by animateColorAsState(p.onPrimaryContainer, transitionSpec, label = "theme_on_primary_container")
    val errorColor by animateColorAsState(AurisColors.WarningAmber, transitionSpec, label = "theme_error")
    val errorContainer by animateColorAsState(AurisColors.WarningContainer, transitionSpec, label = "theme_error_container")
    val scrimColor by animateColorAsState(p.canvasBottom.copy(alpha = 0.82f), transitionSpec, label = "theme_scrim")

    AurisColors.animatedPalette = AurisPalette(
        canvasTop = canvasTop,
        canvasMid = canvasMid,
        canvasBottom = canvasBottom,
        canvas = background,
        primary = onBackground,
        secondary = onSurfaceVariant,
        tertiary = tertiaryText,
        faint = faint,
        surface = cardSurface,
        surfaceVariant = pillVariantSurface,
        surfaceRaised = opaqueSheetSurface,
        hairline = outline,
        edge = outlineVariant,
        glassTint = cardSurface,
        accent = primary,
        glowSecondary = secondary,
        tertiaryAccent = tertiaryAccent,
        softHighlight = softHighlight,
        softShadow = softShadow,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        isLight = p.isLight,
        isAmoled = p.isAmoled,
    )

    val onAccent = AurisColors.OnAlyaAccent
    val colorScheme = darkColorScheme(
        primary = primary,
        onPrimary = onAccent,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onAccent,
        secondaryContainer = pillVariantSurface,
        onSecondaryContainer = onSurface,
        tertiary = tertiaryAccent,
        onTertiary = onAccent,
        tertiaryContainer = pillVariantSurface,
        onTertiaryContainer = onSurface,
        background = background,
        onBackground = onBackground,
        surface = opaqueSheetSurface,
        onSurface = onSurface,
        surfaceVariant = pillVariantSurface,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = background,
        surfaceContainerLow = opaqueSheetSurface,
        surfaceContainer = cardSurface,
        surfaceContainerHigh = pillVariantSurface,
        surfaceContainerHighest = pillVariantSurface,
        outline = outline,
        outlineVariant = outlineVariant,
        error = errorColor,
        onError = onAccent,
        errorContainer = errorContainer,
        onErrorContainer = AurisColors.WarningAmber,
        scrim = scrimColor,
    )

    CompositionLocalProvider(
        LocalLiquidGlass provides liquidGlass,
        LocalReduceMotion provides reduceMotion,
        LocalHapticsEnabled provides hapticsEnabled,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = aurisMaterialTypography(),
            content = content,
        )
    }
}
