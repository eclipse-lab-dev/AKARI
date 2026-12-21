package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.AurisSettings
import com.example.ui.design.GlassPillButton
import com.example.ui.design.NeonSlider
import com.example.ui.design.PillToggle
import com.example.ui.theme.AurisColors
import com.example.ui.theme.AurisPaletteTheme
import com.example.ui.theme.AurisType
import com.example.ui.theme.AurisWallpaperPreset
import com.example.ui.theme.LocalReduceMotion
import com.example.ui.theme.liquidGlass
import java.io.File

/**
 * Renders Alya Beat's built-in abstract/gradient wallpaper presets with soft ambient glow
 * and a subtle readability scrim underneath foreground content.
 */
@Composable
fun WallpaperBackdropLayer(
    presetId: String,
    modifier: Modifier = Modifier,
) {
    val preset = AurisWallpaperPreset.byId(presetId)
    if (preset == AurisWallpaperPreset.NONE) return

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(brush = Brush.verticalGradient(preset.colors))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(preset.accentOrb.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.16f),
                    radius = size.maxDimension * 0.56f,
                ),
                center = Offset(size.width * 0.82f, size.height * 0.16f),
                radius = size.maxDimension * 0.56f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(preset.accentOrb.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(size.width * 0.14f, size.height * 0.78f),
                    radius = size.maxDimension * 0.48f,
                ),
                center = Offset(size.width * 0.14f, size.height * 0.78f),
                radius = size.maxDimension * 0.48f,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.24f)),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScreen(
    settings: AurisSettings,
    onBack: () -> Unit,
    onSelectTheme: (String) -> Unit,
    onSelectWallpaperPreset: (String) -> Unit,
    onPickCustomWallpaper: () -> Unit,
    onClearCustomWallpaper: () -> Unit,
    onToggleAutoMatchWallpaperTheme: (Boolean) -> Unit,
    onChangeWallpaperDim: (Float) -> Unit,
    onToggleReduceMotion: (Boolean) -> Unit = {},
) {
    BackHandler(onBack = onBack)

    val activeTheme = AurisPaletteTheme.byId(settings.themeId)
    val customWallpaperFile = remember(settings.wallpaperPath) {
        if (settings.wallpaperPath.isNotBlank()) File(settings.wallpaperPath).takeIf { it.exists() } else null
    }
    val hasCustomWallpaper = customWallpaperFile != null
    val activePreset = AurisWallpaperPreset.byId(settings.wallpaperPresetId)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AurisColors.BackgroundBrush),
    ) {
        if (!hasCustomWallpaper && activePreset != AurisWallpaperPreset.NONE) {
            WallpaperBackdropLayer(presetId = activePreset.id)
        } else if (customWallpaperFile != null) {
            AsyncImage(
                model = customWallpaperFile,
                contentDescription = "Active wallpaper backdrop",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            val baseDim = settings.wallpaperDim.coerceIn(0.62f, 0.90f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                AurisColors.CanvasTop.copy(alpha = baseDim),
                                AurisColors.CanvasMid.copy(alpha = (baseDim + 0.12f).coerceAtMost(0.92f)),
                                AurisColors.VoidBottom.copy(alpha = (baseDim + 0.18f).coerceAtMost(0.96f)),
                            ),
                        ),
                    ),
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.navigationBars,
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        modifier = Modifier.statusBarsPadding(),
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            titleContentColor = AurisColors.Ink,
                            navigationIconContentColor = AurisColors.Ink,
                        ),
                        title = {
                            Column {
                                Text(
                                    text = "Appearance Studio",
                                    style = AurisType.SectionEditorial.copy(
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Sound first. Everything else quiet.",
                                    style = AurisType.TrackSubtitle.copy(
                                        fontSize = 11.sp,
                                        color = AurisColors.InkSecondary,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("theme_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                )
                            }
                        },
                    )
                    HorizontalDivider(color = AurisColors.Hairline)
                }
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("theme_screen_list"),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // LIVE THEME PREVIEW CARD
                item(key = "live_preview") {
                    LiveThemePreviewCard(activeTheme = activeTheme)
                }

                // SIX SIGNATURE THEMES SECTION
                item(key = "color_section") {
                    ThemeSectionCard(
                        title = "Signature Themes",
                        subtitle = "${activeTheme.label} · ${activeTheme.tagline}",
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AurisPaletteTheme.coreThemes.chunked(2).forEach { rowThemes ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowThemes.forEach { preset ->
                                        ThemePreviewCard(
                                            preset = preset,
                                            selected = preset.id == activeTheme.id,
                                            onClick = { onSelectTheme(preset.id) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(2 - rowThemes.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // WALLPAPERS SECTION
                item(key = "wallpapers_section") {
                    val presetOptions = AurisWallpaperPreset.entries
                    val tiles: List<WallpaperGridItem> = buildList {
                        presetOptions.forEach { preset ->
                            add(WallpaperGridItem.Preset(preset))
                        }
                        add(WallpaperGridItem.Custom(customWallpaperFile))
                    }

                    ThemeSectionCard(
                        title = "Ambient Wallpapers",
                        subtitle = when {
                            hasCustomWallpaper -> "Custom photo active"
                            activePreset != AurisWallpaperPreset.NONE -> activePreset.label
                            else -> "Matched to ${activeTheme.label}"
                        },
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            tiles.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    rowItems.forEach { item ->
                                        when (item) {
                                            is WallpaperGridItem.Preset -> {
                                                val selected = !hasCustomWallpaper && activePreset == item.preset
                                                WallpaperPresetTile(
                                                    preset = item.preset,
                                                    themePalette = activeTheme,
                                                    selected = selected,
                                                    onClick = { onSelectWallpaperPreset(item.preset.id) },
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                            is WallpaperGridItem.Custom -> {
                                                CustomWallpaperTile(
                                                    file = item.file,
                                                    selected = hasCustomWallpaper,
                                                    onClick = onPickCustomWallpaper,
                                                    modifier = Modifier.weight(1f),
                                                )
                                            }
                                        }
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (hasCustomWallpaper) {
                                HorizontalDivider(
                                    color = AurisColors.Hairline,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Wallpaper Dim",
                                            style = AurisType.TrackTitle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${(settings.wallpaperDim * 100).toInt()}%",
                                            style = AurisType.MonoData.copy(color = AurisColors.Accent),
                                        )
                                    }
                                    NeonSlider(
                                        value = settings.wallpaperDim,
                                        onValueChange = onChangeWallpaperDim,
                                        valueRange = 0.45f..0.92f,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 12.dp),
                                        ) {
                                            Text(
                                                text = "Auto-match color",
                                                style = AurisType.TrackTitle,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "Adapt theme palette to custom wallpaper",
                                                style = AurisType.TrackSubtitle,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        PillToggle(
                                            checked = settings.autoMatchWallpaperTheme,
                                            onCheckedChange = onToggleAutoMatchWallpaperTheme,
                                            testTag = "theme_auto_match_toggle",
                                        )
                                    }
                                    GlassPillButton(
                                        text = "Remove Custom Wallpaper",
                                        leadingIcon = Icons.Rounded.DeleteOutline,
                                        onClick = onClearCustomWallpaper,
                                        testTag = "theme_remove_wallpaper_button",
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                // MOTION & PERFORMANCE SECTION
                item(key = "motion_section") {
                    ThemeSectionCard(
                        title = "Motion & Performance",
                        subtitle = if (settings.reduceMotion) {
                            "Reduced motion active · Battery-friendly static transitions"
                        } else {
                            "Smooth ambient glow & spring transitions enabled"
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                            ) {
                                Text(
                                    text = "Reduce Motion",
                                    style = AurisType.TrackTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Disable pulsing ambient glow and transition animations",
                                    style = AurisType.TrackSubtitle,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            PillToggle(
                                checked = settings.reduceMotion,
                                onCheckedChange = onToggleReduceMotion,
                                testTag = "theme_reduce_motion_toggle",
                            )
                        }
                    }
                }

                item(key = "bottom_space") {
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

private sealed interface WallpaperGridItem {
    data class Preset(val preset: AurisWallpaperPreset) : WallpaperGridItem
    data class Custom(val file: File?) : WallpaperGridItem
}

@Composable
private fun LiveThemePreviewCard(
    activeTheme: AurisPaletteTheme,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(shape = shape, activeRim = true)
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LIVE PREVIEW",
                    style = AurisType.MicroCaps.copy(
                        fontSize = 11.sp,
                        color = AurisColors.Accent,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AurisColors.Accent.copy(alpha = 0.16f), CircleShape)
                        .border(1.dp, AurisColors.Accent.copy(alpha = 0.36f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = activeTheme.label,
                        style = AurisType.TrackSubtitle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AurisColors.Ink,
                        ),
                        maxLines = 1,
                    )
                }
            }

            // Mini-player preview strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(AurisColors.SurfaceVariant.copy(alpha = 0.72f))
                    .border(1.dp, AurisColors.Hairline, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AurisColors.AlyaAccentGradient),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = AurisColors.OnAlyaAccent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Midnight Sakura",
                        style = AurisType.TrackTitle.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = AurisColors.Ink,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Alya Beat · Hi-Res Audio",
                        style = AurisType.TrackSubtitle.copy(
                            fontSize = 12.sp,
                            color = AurisColors.InkSecondary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(AurisColors.AlyaAccentGradient, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = AurisColors.OnAlyaAccent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = AurisColors.InkSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }

            // Progress bar preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(AurisColors.Hairline),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(AurisColors.AlyaAccentGradient),
                )
            }
        }
    }
}

@Composable
private fun ThemeSectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(shape = shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = AurisType.SectionEditorial.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AurisColors.Ink,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = AurisType.TrackSubtitle.copy(color = AurisColors.InkSecondary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        content()
    }
}

@Composable
private fun ThemePreviewCard(
    preset: AurisPaletteTheme,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    val shape = RoundedCornerShape(18.dp)
    val palette = preset.palette
    val borderColor by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.hairline,
        animationSpec = if (reduceMotion) snap() else tween(220),
        label = "theme_card_border",
    )

    Column(
        modifier = modifier
            .clip(shape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(palette.canvasTop, palette.canvasMid, palette.canvasBottom),
                ),
                shape = shape,
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag("theme_swatch_${preset.id}"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Mini gradient & ambient orb preview strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surface)
                .border(1.dp, palette.edge, RoundedCornerShape(12.dp)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.accent.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(size.width * 0.24f, size.height * 0.35f),
                        radius = size.maxDimension * 0.58f,
                    ),
                    center = Offset(size.width * 0.24f, size.height * 0.35f),
                    radius = size.maxDimension * 0.58f,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.glowSecondary.copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(size.width * 0.80f, size.height * 0.72f),
                        radius = size.maxDimension * 0.48f,
                    ),
                    center = Offset(size.width * 0.80f, size.height * 0.72f),
                    radius = size.maxDimension * 0.48f,
                )
            }

            // 3-dot palette swatch
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(palette.accent, CircleShape)
                        .border(0.75.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(palette.glowSecondary, CircleShape)
                        .border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(palette.tertiaryAccent, CircleShape)
                        .border(0.75.dp, Color.White.copy(alpha = 0.30f), CircleShape),
                )
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(palette.accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "${preset.label} active",
                        tint = if (palette.isAmoled) Color.White else Color(0xFF060B1A),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = preset.label,
                    style = AurisType.TrackTitle.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Text(
                        text = "ON",
                        style = AurisType.MicroCaps.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = palette.accent,
                        ),
                    )
                }
            }
            Text(
                text = if (palette.isAmoled) "Pure #000000 AMOLED" else preset.tagline,
                style = AurisType.TrackSubtitle.copy(
                    fontSize = 11.sp,
                    color = palette.secondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WallpaperPresetTile(
    preset: AurisWallpaperPreset,
    themePalette: AurisPaletteTheme,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val colors = if (preset == AurisWallpaperPreset.NONE) {
        listOf(themePalette.palette.canvasTop, themePalette.palette.canvasMid, themePalette.palette.canvasBottom)
    } else {
        preset.colors
    }
    val orb = if (preset == AurisWallpaperPreset.NONE) {
        themePalette.palette.accent
    } else {
        preset.accentOrb
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 112.dp)
            .aspectRatio(0.80f)
            .clip(shape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) AurisColors.Accent else AurisColors.Hairline,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .testTag("wallpaper_preset_${preset.id}"),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(brush = Brush.verticalGradient(colors))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(orb.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(size.width * 0.78f, size.height * 0.22f),
                    radius = size.maxDimension * 0.52f,
                ),
                center = Offset(size.width * 0.78f, size.height * 0.22f),
                radius = size.maxDimension * 0.52f,
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(AurisColors.Accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Active",
                    tint = AurisColors.OnAlyaAccent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Text(
                text = preset.label,
                style = AurisType.TrackSubtitle.copy(
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = Color.White,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CustomWallpaperTile(
    file: File?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 112.dp)
            .aspectRatio(0.80f)
            .clip(shape)
            .background(AurisColors.SurfaceElevated, shape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) AurisColors.Accent else AurisColors.HairlineStrong,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .testTag("theme_custom_wallpaper_tile"),
    ) {
        if (file != null) {
            AsyncImage(
                model = file,
                contentDescription = "Custom wallpaper",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f)),
            )
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = "Choose custom wallpaper",
                    tint = AurisColors.Ink,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(AurisColors.Accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Active",
                    tint = AurisColors.OnAlyaAccent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Text(
                text = "Custom",
                style = AurisType.TrackSubtitle.copy(
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = Color.White,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
