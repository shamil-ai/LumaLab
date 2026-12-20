package org.lumalab.app.engine

import org.lumalab.app.model.*
import java.util.UUID

data class PosterPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val accentStart: Int,
    val accentEnd: Int,
    val createProject: () -> ProjectState
)

object BuiltInPresets {

    val stickers: List<StickerPreset> = listOf(
        StickerPreset("st_badge_blue", "Pro Pill", ShapeType.ROUNDED_RECT, 0xFF2680EB.toInt(), 0xFF38BDF8.toInt(), 0xFFFFFFFF.toInt(), 4f),
        StickerPreset("st_star_gold", "Gold Star", ShapeType.STAR, 0xFFF59E0B.toInt(), 0xFFFDE047.toInt(), 0xFFFFFFFF.toInt(), 3f),
        StickerPreset("st_heart_neon", "Neon Heart", ShapeType.HEART, 0xFFF43F5E.toInt(), 0xFFFB7185.toInt(), 0xFFFFFFFF.toInt(), 3f),
        StickerPreset("st_orb_cyan", "Cyan Glow", ShapeType.CIRCLE, 0xFF06B6D4.toInt(), 0xFF3B82F6.toInt(), 0x80FFFFFF.toInt(), 4f),
        StickerPreset("st_arrow_sky", "Sky Arrow", ShapeType.ARROW, 0xFF38BDF8.toInt(), 0xFF2563EB.toInt(), 0xFFFFFFFF.toInt(), 2f),
        StickerPreset("st_prism", "Prism", ShapeType.TRIANGLE, 0xFFA855F7.toInt(), 0xFF38BDF8.toInt(), 0xFFFFFFFF.toInt(), 3f),
        StickerPreset("st_frame", "Glass Frame", ShapeType.RECTANGLE, 0x3316181F, 0x332680EB, 0xCCFFFFFF.toInt(), 6f),
        StickerPreset("st_emerald", "Emerald", ShapeType.CIRCLE, 0xFF10B981.toInt(), 0xFF34D399.toInt(), 0xFFFFFFFF.toInt(), 3f)
    )

    val posterPresets: List<PosterPreset> = listOf(
        PosterPreset(
            id = "obsidian_pro",
            title = "Obsidian Glass",
            subtitle = "1:1 • Electric Cyan",
            accentStart = 0xFF0F172A.toInt(),
            accentEnd = 0xFF2680EB.toInt()
        ) {
            ProjectState(
                projectId = UUID.randomUUID().toString(),
                projectName = "Obsidian Glass",
                canvasWidth = 1080,
                canvasHeight = 1080,
                background = CanvasBackground.Gradient(
                    GradientConfig(0xFF0E1320.toInt(), 0xFF07090E.toInt(), GradientType.RADIAL)
                ),
                layers = listOf(
                    ShapeLayer(
                        name = "Glow Halo",
                        x = 540f,
                        y = 520f,
                        width = 620f,
                        height = 620f,
                        opacity = 0.24f,
                        shapeType = ShapeType.CIRCLE,
                        fillGradient = GradientConfig(0xFF38BDF8.toInt(), 0xFF2680EB.toInt(), GradientType.RADIAL)
                    ),
                    ShapeLayer(
                        name = "Glass Card",
                        x = 540f,
                        y = 540f,
                        width = 820f,
                        height = 460f,
                        opacity = 0.85f,
                        shapeType = ShapeType.ROUNDED_RECT,
                        fillColor = 0xCC16181F.toInt(),
                        cornerRadius = 44f,
                        stroke = StrokeConfig(enabled = true, color = 0x44FFFFFF, width = 3f),
                        shadow = ShadowConfig(enabled = true, color = 0x99000000.toInt(), blurRadius = 28f, offsetY = 16f)
                    ),
                    TextLayer(
                        name = "Headline",
                        x = 540f,
                        y = 490f,
                        width = 760f,
                        height = 170f,
                        text = "LUMALAB STUDIO",
                        fontKey = "system:sans-bold",
                        fontSize = 82f,
                        gradient = GradientConfig(0xFFFFFFFF.toInt(), 0xFF38BDF8.toInt(), GradientType.LINEAR, 0f),
                        shadow = ShadowConfig(enabled = true, color = 0xAA2680EB.toInt(), blurRadius = 20f, offsetY = 4f)
                    ),
                    TextLayer(
                        name = "Subtitle",
                        x = 540f,
                        y = 605f,
                        width = 680f,
                        height = 90f,
                        text = "DARK GLASS EDITION",
                        fontKey = "system:condensed",
                        fontSize = 36f,
                        color = 0xFFB8BCC8.toInt(),
                        isBold = false,
                        letterSpacing = 0.22f
                    )
                ),
                globalEffects = GlobalEffects(vignetteEnabled = true, vignetteIntensity = 0.45f)
            )
        },
        PosterPreset(
            id = "yt_thumbnail",
            title = "YouTube Impact",
            subtitle = "16:9 • Bold Gold",
            accentStart = 0xFF18181B.toInt(),
            accentEnd = 0xFFF59E0B.toInt()
        ) {
            ProjectState(
                projectId = UUID.randomUUID().toString(),
                projectName = "YouTube Impact",
                canvasWidth = 1920,
                canvasHeight = 1080,
                background = CanvasBackground.Gradient(
                    GradientConfig(0xFF161C2E.toInt(), 0xFF0A0B10.toInt(), GradientType.LINEAR, 135f)
                ),
                layers = listOf(
                    ShapeLayer(
                        name = "Accent Ribbon",
                        x = 640f,
                        y = 540f,
                        width = 880f,
                        height = 240f,
                        rotation = -3f,
                        shapeType = ShapeType.ROUNDED_RECT,
                        fillGradient = GradientConfig(0xFF2680EB.toInt(), 0xFF38BDF8.toInt(), GradientType.LINEAR, 0f),
                        cornerRadius = 32f,
                        shadow = ShadowConfig(enabled = true, color = 0xBB000000.toInt(), blurRadius = 30f, offsetY = 14f)
                    ),
                    TextLayer(
                        name = "Main Title",
                        x = 640f,
                        y = 535f,
                        width = 860f,
                        height = 200f,
                        rotation = -3f,
                        text = "PRO WORKFLOW",
                        fontKey = "system:sans-bold",
                        fontSize = 112f,
                        color = 0xFFFFFFFF.toInt(),
                        stroke = StrokeConfig(enabled = true, color = 0xFF0A0C12.toInt(), width = 8f),
                        shadow = ShadowConfig(enabled = true, color = 0xCC000000.toInt(), blurRadius = 18f, offsetY = 10f)
                    ),
                    ShapeLayer(
                        name = "Star Badge",
                        x = 1520f,
                        y = 520f,
                        width = 360f,
                        height = 360f,
                        shapeType = ShapeType.STAR,
                        fillGradient = GradientConfig(0xFFFDE047.toInt(), 0xFFF59E0B.toInt(), GradientType.LINEAR, 90f),
                        shadow = ShadowConfig(enabled = true, color = 0x88F59E0B.toInt(), blurRadius = 32f)
                    )
                ),
                globalEffects = GlobalEffects(vignetteEnabled = true, vignetteIntensity = 0.5f)
            )
        },
        PosterPreset(
            id = "ig_quote",
            title = "Curved Quote",
            subtitle = "4:5 • Editorial",
            accentStart = 0xFF311042.toInt(),
            accentEnd = 0xFFEC4899.toInt()
        ) {
            ProjectState(
                projectId = UUID.randomUUID().toString(),
                projectName = "Curved Quote",
                canvasWidth = 1080,
                canvasHeight = 1350,
                background = CanvasBackground.Gradient(
                    GradientConfig(0xFF1F1032.toInt(), 0xFF0C0E16.toInt(), GradientType.LINEAR, 160f)
                ),
                layers = listOf(
                    ShapeLayer(
                        name = "Center Ring",
                        x = 540f,
                        y = 660f,
                        width = 720f,
                        height = 720f,
                        opacity = 0.25f,
                        shapeType = ShapeType.CIRCLE,
                        fillColor = 0x00000000,
                        stroke = StrokeConfig(enabled = true, color = 0xFF38BDF8.toInt(), width = 6f)
                    ),
                    TextLayer(
                        name = "Arc Header",
                        x = 540f,
                        y = 430f,
                        width = 760f,
                        height = 240f,
                        text = "CREATE BEYOND LIMITS",
                        fontKey = "system:serif",
                        fontSize = 62f,
                        gradient = GradientConfig(0xFFF472B6.toInt(), 0xFF38BDF8.toInt()),
                        curveAngle = 55f
                    ),
                    TextLayer(
                        name = "Quote Body",
                        x = 540f,
                        y = 740f,
                        width = 760f,
                        height = 240f,
                        text = "Design at 60 FPS\nZero Clutter • Pure Craft",
                        fontKey = "system:sans",
                        fontSize = 48f,
                        color = 0xFFE2E8F0.toInt(),
                        isBold = false,
                        lineSpacing = 1.35f
                    )
                )
            )
        },
        PosterPreset(
            id = "sunset_poster",
            title = "Poster 3:4",
            subtitle = "3:4 • Vibrant Coral",
            accentStart = 0xFFEA580C.toInt(),
            accentEnd = 0xFFDB2777.toInt()
        ) {
            ProjectState(
                projectId = UUID.randomUUID().toString(),
                projectName = "Sunset Poster",
                canvasWidth = 1200,
                canvasHeight = 1600,
                background = CanvasBackground.Gradient(
                    GradientConfig(0xFF2B102F.toInt(), 0xFF0E121E.toInt(), GradientType.LINEAR, 135f)
                ),
                layers = listOf(
                    ShapeLayer(
                        name = "Sun Disc",
                        x = 600f,
                        y = 580f,
                        width = 560f,
                        height = 560f,
                        shapeType = ShapeType.CIRCLE,
                        fillGradient = GradientConfig(0xFFFBBF24.toInt(), 0xFFEC4899.toInt(), GradientType.LINEAR, 90f),
                        shadow = ShadowConfig(enabled = true, color = 0x88EC4899.toInt(), blurRadius = 40f)
                    ),
                    TextLayer(
                        name = "Poster Title",
                        x = 600f,
                        y = 1120f,
                        width = 960f,
                        height = 200f,
                        text = "HORIZON",
                        fontKey = "system:sans-bold",
                        fontSize = 140f,
                        color = 0xFFFFFFFF.toInt(),
                        letterSpacing = 0.14f,
                        shadow = ShadowConfig(enabled = true, color = 0xAA000000.toInt(), blurRadius = 24f, offsetY = 12f)
                    )
                ),
                globalEffects = GlobalEffects(
                    vignetteEnabled = true,
                    vignetteIntensity = 0.42f,
                    stripesEnabled = true,
                    stripesIntensity = 0.08f,
                    stripesSpacing = 18f
                )
            )
        }
    )
}
