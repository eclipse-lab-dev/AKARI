package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

@Immutable
data class AurisPalette(
    val canvasTop: Color,
    val canvasMid: Color,
    val canvasBottom: Color,
    val canvas: Color,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val faint: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val surfaceRaised: Color,
    val hairline: Color,
    val edge: Color,
    val glassTint: Color,
    val accent: Color,
    val glowSecondary: Color = accent,
    val tertiaryAccent: Color = glowSecondary,
    val softHighlight: Color = Color(0x14FFFFFF),
    val softShadow: Color = Color(0xFF000000),
    val primaryContainer: Color = Color(0xFF231D38),
    val onPrimaryContainer: Color = Color(0xFFF3E8FF),
    val isLight: Boolean = false,
    val isAmoled: Boolean = false,
)

/**
 * 0. Midnight Rose (Default) — Obsidian Navy #0A0D16 / #06080F, Crimson-Rose #F43F5E, Magenta #EC4899, Coral #FB7185
 */
val MidnightRosePalette = AurisPalette(
    canvasTop = Color(0xFF0A0D16),
    canvasMid = Color(0xFF06080F),
    canvasBottom = Color(0xFF04050A),
    canvas = Color(0xFF06080F),
    primary = Color(0xFFFFFFFF),
    secondary = Color(0xFFB8C0D0),
    tertiary = Color(0xFF7D879A),
    faint = Color(0xFF1A2033),
    surface = Color(0xFF0F1320),
    surfaceVariant = Color(0xFF161B2C),
    surfaceRaised = Color(0xFF0C101B),
    hairline = Color(0xFFFFFFFF).copy(alpha = 0.08f),
    edge = Color(0xFFF43F5E).copy(alpha = 0.24f),
    glassTint = Color(0xFF101422),
    accent = Color(0xFFF43F5E),
    glowSecondary = Color(0xFFEC4899),
    tertiaryAccent = Color(0xFFFB7185),
    softHighlight = Color(0xFFFFFFFF).copy(alpha = 0.10f),
    softShadow = Color(0xFF020307),
    primaryContainer = Color(0xFF2D1122),
    onPrimaryContainer = Color(0xFFFFE4EC),
    isLight = false,
    isAmoled = false,
)

/**
 * 1. Frost Sakura — Midnight Navy #09132B, Lavender #E9B8FF, Sakura Pink #F9A8D4, Frost Blue #BAE6FD
 */
val AlyaFrostSakuraPalette = AurisPalette(
    canvasTop = Color(0xFF09132B),
    canvasMid = Color(0xFF060B1A),
    canvasBottom = Color(0xFF040711),
    canvas = Color(0xFF09132B),
    primary = Color(0xFFFFFFFF),
    secondary = Color(0xFFE6ECFF).copy(alpha = 0.76f),
    tertiary = Color(0xFFE6ECFF).copy(alpha = 0.54f),
    faint = Color(0xFF15203D),
    surface = Color(0xFF0E172E),
    surfaceVariant = Color(0xFF15203D),
    surfaceRaised = Color(0xFF0E162B),
    hairline = Color(0xFFBAE6FD).copy(alpha = 0.18f),
    edge = Color(0xFFBAE6FD).copy(alpha = 0.28f),
    glassTint = Color(0xFF0E172E),
    accent = Color(0xFFE9B8FF),
    glowSecondary = Color(0xFFF9A8D4),
    tertiaryAccent = Color(0xFFBAE6FD),
    softHighlight = Color(0xFFBAE6FD).copy(alpha = 0.14f),
    softShadow = Color(0xFF040711),
    primaryContainer = Color(0xFF1A2546),
    onPrimaryContainer = Color(0xFFF5E6FF),
    isLight = false,
    isAmoled = false,
)

/**
 * 2. Phantom AMOLED — True #000000 Pitch Black, Violet #8B5CF6, Lavender #C4B5FD
 */
val PhantomAmoledPalette = AurisPalette(
    canvasTop = Color(0xFF000000),
    canvasMid = Color(0xFF000000),
    canvasBottom = Color(0xFF000000),
    canvas = Color(0xFF000000),
    primary = Color(0xFFFFFFFF),
    secondary = Color(0xFFE5E0FF).copy(alpha = 0.78f),
    tertiary = Color(0xFFD4CCFF).copy(alpha = 0.56f),
    faint = Color(0xFF181526),
    surface = Color(0xFF0B0A12),
    surfaceVariant = Color(0xFF151322),
    surfaceRaised = Color(0xFF090810),
    hairline = Color(0xFFC4B5FD).copy(alpha = 0.18f),
    edge = Color(0xFF8B5CF6).copy(alpha = 0.34f),
    glassTint = Color(0xFF0B0A12),
    accent = Color(0xFF8B5CF6),
    glowSecondary = Color(0xFFC4B5FD),
    tertiaryAccent = Color(0xFFDDD6FE),
    softHighlight = Color(0xFF8B5CF6).copy(alpha = 0.16f),
    softShadow = Color(0xFF000000),
    primaryContainer = Color(0xFF1D1538),
    onPrimaryContainer = Color(0xFFEDE9FE),
    isLight = false,
    isAmoled = true,
)

/**
 * 3. Cyber Ocean — Deep Ocean #071A2E, Cyan #00D9FF, Mint #5EEAD4
 */
val CyberOceanPalette = AurisPalette(
    canvasTop = Color(0xFF071A2E),
    canvasMid = Color(0xFF051322),
    canvasBottom = Color(0xFF030B14),
    canvas = Color(0xFF071A2E),
    primary = Color(0xFFF4FDFF),
    secondary = Color(0xFFCFF7FF).copy(alpha = 0.78f),
    tertiary = Color(0xFFA5EBF5).copy(alpha = 0.56f),
    faint = Color(0xFF102A45),
    surface = Color(0xFF0B243E),
    surfaceVariant = Color(0xFF123252),
    surfaceRaised = Color(0xFF081D33),
    hairline = Color(0xFF00D9FF).copy(alpha = 0.18f),
    edge = Color(0xFF5EEAD4).copy(alpha = 0.28f),
    glassTint = Color(0xFF0B243E),
    accent = Color(0xFF00D9FF),
    glowSecondary = Color(0xFF5EEAD4),
    tertiaryAccent = Color(0xFF99F6E4),
    softHighlight = Color(0xFF00D9FF).copy(alpha = 0.14f),
    softShadow = Color(0xFF020810),
    primaryContainer = Color(0xFF0E3454),
    onPrimaryContainer = Color(0xFFE0FCFF),
    isLight = false,
    isAmoled = false,
)

/**
 * 4. Emerald Aura — Deep Forest #071B17, Emerald #10B981, Mint #A7F3D0
 */
val EmeraldAuraPalette = AurisPalette(
    canvasTop = Color(0xFF071B17),
    canvasMid = Color(0xFF051411),
    canvasBottom = Color(0xFF030C0A),
    canvas = Color(0xFF071B17),
    primary = Color(0xFFF3FFF9),
    secondary = Color(0xFFD1FAE5).copy(alpha = 0.78f),
    tertiary = Color(0xFFA7F3D0).copy(alpha = 0.56f),
    faint = Color(0xFF123029),
    surface = Color(0xFF0C2620),
    surfaceVariant = Color(0xFF13362D),
    surfaceRaised = Color(0xFF091F1A),
    hairline = Color(0xFF10B981).copy(alpha = 0.20f),
    edge = Color(0xFFA7F3D0).copy(alpha = 0.28f),
    glassTint = Color(0xFF0C2620),
    accent = Color(0xFF10B981),
    glowSecondary = Color(0xFFA7F3D0),
    tertiaryAccent = Color(0xFF6EE7B7),
    softHighlight = Color(0xFF10B981).copy(alpha = 0.15f),
    softShadow = Color(0xFF020807),
    primaryContainer = Color(0xFF0F382C),
    onPrimaryContainer = Color(0xFFECFDF5),
    isLight = false,
    isAmoled = false,
)

/**
 * 5. Crimson Pulse — Velvet Noir #12070D, Crimson #EF4444, Pink #FDA4AF
 */
val CrimsonPulsePalette = AurisPalette(
    canvasTop = Color(0xFF12070D),
    canvasMid = Color(0xFF0C0509),
    canvasBottom = Color(0xFF070305),
    canvas = Color(0xFF12070D),
    primary = Color(0xFFFFF5F7),
    secondary = Color(0xFFFFDCE2).copy(alpha = 0.78f),
    tertiary = Color(0xFFFDA4AF).copy(alpha = 0.56f),
    faint = Color(0xFF2B121E),
    surface = Color(0xFF1D0D16),
    surfaceVariant = Color(0xFF2B1320),
    surfaceRaised = Color(0xFF160910),
    hairline = Color(0xFFEF4444).copy(alpha = 0.20f),
    edge = Color(0xFFFDA4AF).copy(alpha = 0.28f),
    glassTint = Color(0xFF1D0D16),
    accent = Color(0xFFEF4444),
    glowSecondary = Color(0xFFFDA4AF),
    tertiaryAccent = Color(0xFFFECDD3),
    softHighlight = Color(0xFFEF4444).copy(alpha = 0.15f),
    softShadow = Color(0xFF050204),
    primaryContainer = Color(0xFF3A1320),
    onPrimaryContainer = Color(0xFFFFE4E6),
    isLight = false,
    isAmoled = false,
)

/**
 * 6. Golden Eclipse — Obsidian Charcoal #121212, Gold #D6B56D, Champagne #F5E6C8
 */
val GoldenEclipsePalette = AurisPalette(
    canvasTop = Color(0xFF121212),
    canvasMid = Color(0xFF0C0B0A),
    canvasBottom = Color(0xFF070706),
    canvas = Color(0xFF121212),
    primary = Color(0xFFFFFBF2),
    secondary = Color(0xFFF5E6C8).copy(alpha = 0.78f),
    tertiary = Color(0xFFD6B56D).copy(alpha = 0.58f),
    faint = Color(0xFF29251E),
    surface = Color(0xFF1C1A16),
    surfaceVariant = Color(0xFF27241D),
    surfaceRaised = Color(0xFF161411),
    hairline = Color(0xFFD6B56D).copy(alpha = 0.22f),
    edge = Color(0xFFF5E6C8).copy(alpha = 0.28f),
    glassTint = Color(0xFF1C1A16),
    accent = Color(0xFFD6B56D),
    glowSecondary = Color(0xFFF5E6C8),
    tertiaryAccent = Color(0xFFFEF3C7),
    softHighlight = Color(0xFFD6B56D).copy(alpha = 0.15f),
    softShadow = Color(0xFF050505),
    primaryContainer = Color(0xFF332B1B),
    onPrimaryContainer = Color(0xFFFFF7E6),
    isLight = false,
    isAmoled = false,
)

enum class AurisPaletteTheme(
    val id: String,
    val label: String,
    val tagline: String,
    val isGlowy: Boolean = false,
    val palette: AurisPalette,
) {
    MIDNIGHT_ROSE(
        id = "midnight_rose",
        label = "Midnight Rose",
        tagline = "Obsidian navy with crimson-rose & live ambient glow",
        isGlowy = true,
        palette = MidnightRosePalette,
    ),
    ALYA_OBSIDIAN(
        id = "alya_obsidian",
        label = "Frost Sakura",
        tagline = "Midnight navy with lavender, sakura pink & frost blue",
        isGlowy = true,
        palette = AlyaFrostSakuraPalette,
    ),
    AMOLED_GHOST(
        id = "amoled_ghost",
        label = "Phantom AMOLED",
        tagline = "Pure #000000 black with luminous violet & lavender",
        isGlowy = true,
        palette = PhantomAmoledPalette,
    ),
    BLUE(
        id = "blue",
        label = "Cyber Ocean",
        tagline = "Deep oceanic twilight with electric cyan & mint",
        isGlowy = true,
        palette = CyberOceanPalette,
    ),
    GREEN(
        id = "green",
        label = "Emerald Aura",
        tagline = "Serene botanical dark with emerald & soft mint",
        isGlowy = true,
        palette = EmeraldAuraPalette,
    ),
    CRIMSON(
        id = "crimson",
        label = "Crimson Pulse",
        tagline = "Velvet dark berry with crimson glow & rose pink",
        isGlowy = true,
        palette = CrimsonPulsePalette,
    ),
    ORANGE(
        id = "orange",
        label = "Golden Eclipse",
        tagline = "Obsidian charcoal with brushed gold & champagne",
        isGlowy = false,
        palette = GoldenEclipsePalette,
    ),
    // Legacy enum entries preserved for SettingsStore/BackupRestoreHelper backward compatibility
    PURPLE(
        id = "purple",
        label = "Phantom AMOLED",
        tagline = "Pure #000000 black with luminous violet & lavender",
        isGlowy = true,
        palette = PhantomAmoledPalette,
    ),
    AMOLED_BLACK(
        id = "amoled_black",
        label = "Phantom AMOLED",
        tagline = "Pure #000000 black with luminous violet & lavender",
        isGlowy = true,
        palette = PhantomAmoledPalette,
    ),
    OBSIDIAN_BLUE(
        id = "obsidian_blue",
        label = "Cyber Ocean",
        tagline = "Deep oceanic twilight with electric cyan & mint",
        isGlowy = true,
        palette = CyberOceanPalette,
    );

    companion object {
        val coreThemes: List<AurisPaletteTheme> = listOf(
            MIDNIGHT_ROSE,
            ALYA_OBSIDIAN,
            AMOLED_GHOST,
            BLUE,
            GREEN,
            CRIMSON,
            ORANGE,
        )

        fun byId(id: String?): AurisPaletteTheme {
            val key = id?.trim()?.lowercase().orEmpty()
            return when (key) {
                "", "midnight_rose", "rose_noir", "crimson_night", "default" -> MIDNIGHT_ROSE
                "alya_obsidian", "frost_sakura", "sakura" -> ALYA_OBSIDIAN
                "amoled_ghost", "phantom_amoled", "amoled_black", "amoled", "purple", "violet" -> AMOLED_GHOST
                "blue", "cyber_ocean", "obsidian_blue", "ocean", "cyan" -> BLUE
                "green", "emerald_aura", "emerald", "mint" -> GREEN
                "crimson", "crimson_pulse", "red", "rose" -> CRIMSON
                "orange", "golden_eclipse", "gold", "champagne" -> ORANGE
                else -> entries.firstOrNull { it.id.equals(key, ignoreCase = true) } ?: MIDNIGHT_ROSE
            }
        }
    }
}

/**
 * Six distinct built-in abstract ambient wallpaper presets (fully functional & persisted).
 */
enum class AurisWallpaperPreset(
    val id: String,
    val label: String,
    val colors: List<Color>,
    val accentOrb: Color,
) {
    NONE(
        id = "none",
        label = "Theme Default",
        colors = listOf(Color(0xFF09132B), Color(0xFF060B1A), Color(0xFF040711)),
        accentOrb = Color(0xFFE9B8FF),
    ),
    CRIMSON_SILK(
        id = "crimson_silk",
        label = "Crimson Silk",
        colors = listOf(Color(0xFF280B18), Color(0xFF14060D), Color(0xFF080205)),
        accentOrb = Color(0xFFEF4444),
    ),
    DEEP_OCEAN(
        id = "deep_ocean",
        label = "Deep Ocean",
        colors = listOf(Color(0xFF08253E), Color(0xFF051526), Color(0xFF020A13)),
        accentOrb = Color(0xFF00D9FF),
    ),
    AURORA_VIOLET(
        id = "aurora_violet",
        label = "Aurora Violet",
        colors = listOf(Color(0xFF1B0F38), Color(0xFF0D071E), Color(0xFF05030C)),
        accentOrb = Color(0xFF8B5CF6),
    ),
    EMERALD_MIST(
        id = "emerald_mist",
        label = "Emerald Mist",
        colors = listOf(Color(0xFF0A2B23), Color(0xFF061915), Color(0xFF020B09)),
        accentOrb = Color(0xFF10B981),
    ),
    SOLAR_DUSK(
        id = "solar_dusk",
        label = "Golden Dusk",
        colors = listOf(Color(0xFF261E11), Color(0xFF14110B), Color(0xFF090806)),
        accentOrb = Color(0xFFD6B56D),
    );

    companion object {
        fun byId(id: String?): AurisWallpaperPreset {
            val key = id?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id.equals(key, ignoreCase = true) } ?: NONE
        }
    }
}

/**
 * Reactive palette tokens for Alya Beat — every color and brush reads the live animatedPalette
 * so switching any of the 6 themes updates the entire application immediately.
 */
object AurisColors {
    var theme by mutableStateOf(AurisPaletteTheme.MIDNIGHT_ROSE)
    var animatedPalette by mutableStateOf<AurisPalette?>(MidnightRosePalette)
    var remoteAccentOverride by mutableStateOf<Color?>(null)
    var hasCustomWallpaper by mutableStateOf(false)

    private val activePalette: AurisPalette get() = animatedPalette ?: theme.palette

    val IsLight: Boolean get() = activePalette.isLight
    val IsAmoled: Boolean get() = activePalette.isAmoled
    val IsGlowy: Boolean get() = theme.isGlowy
    val IsNeonMidnight: Boolean get() = theme == AurisPaletteTheme.BLUE || theme == AurisPaletteTheme.AMOLED_GHOST
    val IsCoreSolidTheme: Boolean get() = true

    // Reactive Canonical Tokens
    val Background: Color get() = activePalette.canvas
    val SurfaceCardToken: Color get() = activePalette.surface
    val SurfaceVariant: Color get() = activePalette.surfaceVariant
    val OpaqueSheet: Color get() = activePalette.surfaceRaised
    val BorderSubtle: Color get() = activePalette.hairline
    val TextPrimary: Color get() = activePalette.primary
    val TextSecondary: Color get() = activePalette.secondary
    val AlyaAccentSolid: Color get() = remoteAccentOverride ?: activePalette.accent
    val OnAlyaAccent: Color
        get() = if (AlyaAccentSolid.luminance() > 0.36f) Color(0xFF060B1A) else Color(0xFFFFFFFF)
    val AlyaFrostBlue: Color get() = activePalette.tertiaryAccent
    val AlyaLavender: Color get() = activePalette.accent
    val AlyaSakura: Color get() = activePalette.glowSecondary

    val AlyaCanvasGradient: Brush
        get() = Brush.verticalGradient(
            colors = listOf(
                activePalette.canvasTop,
                activePalette.canvasMid,
                activePalette.canvasBottom,
            ),
        )

    val AlyaAccentGradient: Brush
        get() = Brush.linearGradient(
            colors = listOf(
                AlyaAccentSolid,
                activePalette.glowSecondary,
                activePalette.tertiaryAccent,
            ),
        )

    val AlyaHeroCardGradient: Brush
        get() = Brush.linearGradient(
            colors = listOf(
                AlyaAccentSolid.copy(alpha = 0.92f),
                activePalette.tertiaryAccent.copy(alpha = 0.88f),
                activePalette.glowSecondary.copy(alpha = 0.92f),
            ),
        )

    val CanvasTop: Color get() = activePalette.canvasTop
    val CanvasMid: Color get() = activePalette.canvasMid
    val Void: Color get() = activePalette.canvas
    val VoidBottom: Color get() = activePalette.canvasBottom

    val BackgroundGradientColors: List<Color>
        get() = listOf(
            activePalette.canvasTop,
            activePalette.canvasMid,
            activePalette.canvasBottom,
        )

    val BackgroundBrush: Brush
        get() = AlyaCanvasGradient

    val ScreenCanvas: Color get() = Color.Transparent

    val Surface: Color get() = activePalette.surface
    val SurfaceElevated: Color get() = activePalette.surfaceRaised
    val SurfaceCard: Color get() = activePalette.surface
    val SoftHighlight: Color get() = activePalette.softHighlight
    val SoftShadow: Color get() = activePalette.softShadow

    val Ink: Color get() = activePalette.primary
    val InkSecondary: Color get() = activePalette.secondary
    val InkTertiary: Color get() = activePalette.tertiary
    val InkDim: Color get() = activePalette.faint

    val Hairline: Color get() = activePalette.hairline
    val HairlineStrong: Color get() = activePalette.edge

    val GlassFill: Color get() = activePalette.surface
    val GlassFillSubtle: Color get() = activePalette.surfaceVariant
    val GlassFillDark: Color get() = activePalette.surfaceRaised
    val GlassRim: Color get() = activePalette.edge

    val WarningAmber: Color = Color(0xFFF59E0B)
    val WarningContainer: Color = Color(0xFF261D0A)
    val SlateMuted: Color = Color(0xFF94A3B8)

    val Accent: Color get() = remoteAccentOverride ?: activePalette.accent
    val GlowSecondary: Color get() = activePalette.glowSecondary
    val NeedleRed: Color get() = remoteAccentOverride ?: activePalette.accent
}
