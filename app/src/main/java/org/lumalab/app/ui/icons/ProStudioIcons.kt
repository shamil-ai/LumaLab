package org.lumalab.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object ProStudioIcons {
    private val w = SolidColor(Color.White)

    // --- PHOTOSHOP PATCH SUITE (Exact 5 Icons) ---

    // 1. Spot Healing Brush Tool (Band-aid + dotted halo arc top-left)
    val SpotHealingBrush: ImageVector by lazy {
        ImageVector.Builder("SpotHealingBrush", 24.dp, 24.dp, 24f, 24f).apply {
            // Band-aid diagonal body
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.8f, 6.2f); lineTo(18.8f, 10.2f); lineTo(10.2f, 18.8f); lineTo(6.2f, 14.8f); close()
            }
            // Inner pad lines
            path(stroke = w, strokeLineWidth = 1.3f) {
                moveTo(11.6f, 9.4f); lineTo(15.6f, 13.4f)
                moveTo(9.4f, 11.6f); lineTo(13.4f, 15.6f)
            }
            // Perforation dots
            path(fill = w) {
                moveTo(11.5f, 12.5f); arcToRelative(0.75f, 0.75f, 0f, true, true, 0.01f, 0f)
                moveTo(12.8f, 11.2f); arcToRelative(0.75f, 0.75f, 0f, true, true, 0.01f, 0f)
                moveTo(12.8f, 13.8f); arcToRelative(0.75f, 0.75f, 0f, true, true, 0.01f, 0f)
                moveTo(14.1f, 12.5f); arcToRelative(0.75f, 0.75f, 0f, true, true, 0.01f, 0f)
            }
            // Top-left dotted spot arc
            path(fill = w) {
                moveTo(4.0f, 11.0f); arcToRelative(0.85f, 0.85f, 0f, true, true, 0.01f, 0f)
                moveTo(4.5f, 8.0f); arcToRelative(0.85f, 0.85f, 0f, true, true, 0.01f, 0f)
                moveTo(6.2f, 5.5f); arcToRelative(0.85f, 0.85f, 0f, true, true, 0.01f, 0f)
                moveTo(9.0f, 4.2f); arcToRelative(0.85f, 0.85f, 0f, true, true, 0.01f, 0f)
                moveTo(12.0f, 4.0f); arcToRelative(0.85f, 0.85f, 0f, true, true, 0.01f, 0f)
            }
        }.build()
    }

    // 2. Healing Brush Tool (Clean diagonal band-aid)
    val HealingBrush: ImageVector by lazy {
        ImageVector.Builder("HealingBrush", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15.2f, 4.2f); lineTo(19.8f, 8.8f); lineTo(8.8f, 19.8f); lineTo(4.2f, 15.2f); close()
            }
            path(stroke = w, strokeLineWidth = 1.3f) {
                moveTo(11.4f, 8.0f); lineTo(16.0f, 12.6f)
                moveTo(8.0f, 11.4f); lineTo(12.6f, 16.0f)
            }
            path(fill = w) {
                moveTo(10.8f, 12.0f); arcToRelative(0.8f, 0.8f, 0f, true, true, 0.01f, 0f)
                moveTo(12.0f, 10.8f); arcToRelative(0.8f, 0.8f, 0f, true, true, 0.01f, 0f)
                moveTo(12.0f, 13.2f); arcToRelative(0.8f, 0.8f, 0f, true, true, 0.01f, 0f)
                moveTo(13.2f, 12.0f); arcToRelative(0.8f, 0.8f, 0f, true, true, 0.01f, 0f)
            }
        }.build()
    }

    // 3. Patch Tool (Square patch with 3 stitches on each side)
    val PatchTool: ImageVector by lazy {
        ImageVector.Builder("PatchTool", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(6f, 18f); close()
            }
            path(stroke = w, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                // Top stitches
                moveTo(9f, 3.5f); lineTo(9f, 7.5f)
                moveTo(12f, 3.5f); lineTo(12f, 7.5f)
                moveTo(15f, 3.5f); lineTo(15f, 7.5f)
                // Bottom stitches
                moveTo(9f, 16.5f); lineTo(9f, 20.5f)
                moveTo(12f, 16.5f); lineTo(12f, 20.5f)
                moveTo(15f, 16.5f); lineTo(15f, 20.5f)
                // Left stitches
                moveTo(3.5f, 9f); lineTo(7.5f, 9f)
                moveTo(3.5f, 12f); lineTo(7.5f, 12f)
                moveTo(3.5f, 15f); lineTo(7.5f, 15f)
                // Right stitches
                moveTo(16.5f, 9f); lineTo(20.5f, 9f)
                moveTo(16.5f, 12f); lineTo(20.5f, 12f)
                moveTo(16.5f, 15f); lineTo(20.5f, 15f)
            }
        }.build()
    }

    // 4. Content-Aware Move Tool (Crossing curved double arrows)
    val ContentAwareMove: ImageVector by lazy {
        ImageVector.Builder("ContentAwareMove", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 7f); curveTo(9.5f, 7f, 12f, 17f, 19.5f, 17f)
                moveTo(16.5f, 14f); lineTo(19.8f, 17f); lineTo(16.5f, 20f)
                moveTo(20f, 7f); curveTo(14.5f, 7f, 12f, 17f, 4.5f, 17f)
                moveTo(7.5f, 14f); lineTo(4.2f, 17f); lineTo(7.5f, 20f)
            }
        }.build()
    }

    // 5. Red Eye Tool (Eye + top-left plus crosshair)
    val RedEye: ImageVector by lazy {
        ImageVector.Builder("RedEye", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
                moveTo(5.5f, 3.5f); lineTo(5.5f, 9.5f)
                moveTo(2.5f, 6.5f); lineTo(8.5f, 6.5f)
            }
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7.5f, 15.5f)
                curveTo(10.0f, 11.5f, 18.0f, 11.5f, 21.5f, 15.5f)
                curveTo(18.0f, 19.5f, 10.0f, 19.5f, 7.5f, 15.5f)
                close()
            }
            path(fill = w) {
                moveTo(14.5f, 13.3f)
                arcToRelative(2.2f, 2.2f, 0f, true, true, -0.01f, 0f)
            }
        }.build()
    }

    // --- LIGHTROOM MASKING PANEL (Exact 9 Icons) ---

    // Main Masking Toggle Button (Circle inside dotted outer ring)
    val MaskButtonIcon: ImageVector by lazy {
        ImageVector.Builder("MaskButtonIcon", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = w) {
                moveTo(12f, 6.8f); arcToRelative(5.2f, 5.2f, 0f, true, true, -0.01f, 0f)
            }
            path(fill = w) {
                val r = 9.2f
                for (i in 0 until 12) {
                    val ang = Math.toRadians(i * 30.0)
                    val cx = 12f + (kotlin.math.cos(ang) * r).toFloat()
                    val cy = 12f + (kotlin.math.sin(ang) * r).toFloat()
                    moveTo(cx, cy - 1.0f); arcToRelative(1.0f, 1.0f, 0f, true, true, -0.01f, 0f)
                }
            }
        }.build()
    }

    // 1. Select Subject (Person inside dashed outline)
    val SelectSubject: ImageVector by lazy {
        ImageVector.Builder("SelectSubject", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = w) {
                moveTo(12f, 6.5f); arcToRelative(2.8f, 2.8f, 0f, true, true, -0.01f, 0f)
                moveTo(6.5f, 19f); curveTo(6.5f, 15.2f, 9f, 13.5f, 12f, 13.5f)
                curveTo(15f, 13.5f, 17.5f, 15.2f, 17.5f, 19f); close()
            }
            path(stroke = w, strokeLineWidth = 1.4f, strokeLineCap = StrokeCap.Round) {
                moveTo(3.5f, 7f); lineTo(3.5f, 4f); lineTo(6.5f, 4f)
                moveTo(17.5f, 4f); lineTo(20.5f, 4f); lineTo(20.5f, 7f)
                moveTo(3.5f, 17f); lineTo(3.5f, 20f); lineTo(6.5f, 20f)
                moveTo(17.5f, 20f); lineTo(20.5f, 20f); lineTo(20.5f, 17f)
            }
        }.build()
    }

    // 2. Select Sky (Landscape with dotted top frame)
    val SelectSky: ImageVector by lazy {
        ImageVector.Builder("SelectSky", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(3.5f, 4.5f); lineTo(7f, 4.5f)
                moveTo(10f, 4.5f); lineTo(14f, 4.5f)
                moveTo(17f, 4.5f); lineTo(20.5f, 4.5f)
                moveTo(3.5f, 4.5f); lineTo(3.5f, 12f)
                moveTo(20.5f, 4.5f); lineTo(20.5f, 12f)
            }
            path(fill = w) {
                moveTo(15.5f, 7.5f); arcToRelative(1.5f, 1.5f, 0f, true, true, -0.01f, 0f)
                moveTo(3.5f, 19.5f); lineTo(9.5f, 12.5f); lineTo(14f, 17f); lineTo(16.8f, 14f); lineTo(20.5f, 19.5f); close()
            }
        }.build()
    }

    // 3. Brush
    val MaskBrush: ImageVector by lazy {
        ImageVector.Builder("MaskBrush", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = w) {
                moveTo(18.5f, 3.5f); lineTo(20.5f, 5.5f); lineTo(11.5f, 14.5f); lineTo(9.5f, 12.5f); close()
                moveTo(8.8f, 13.4f); curveTo(6.8f, 13.8f, 5.8f, 15.6f, 5.3f, 17.5f)
                curveTo(4.9f, 18.8f, 4.0f, 19.4f, 3.5f, 19.8f)
                curveTo(6.2f, 20.4f, 9.6f, 19.6f, 10.6f, 17.2f)
                curveTo(11.0f, 16.2f, 10.8f, 14.8f, 8.8f, 13.4f); close()
            }
        }.build()
    }

    // 4. Linear Gradient
    val LinearGradient: ImageVector by lazy {
        ImageVector.Builder("LinearGradient", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f) {
                moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            }
            path(fill = w, fillAlpha = 0.85f) {
                moveTo(5f, 5f); lineTo(19f, 5f); lineTo(19f, 10f); lineTo(5f, 10f); close()
            }
            path(fill = w, fillAlpha = 0.40f) {
                moveTo(5f, 10f); lineTo(19f, 10f); lineTo(19f, 14.5f); lineTo(5f, 14.5f); close()
            }
        }.build()
    }

    // 5. Radial Gradient
    val RadialGradient: ImageVector by lazy {
        ImageVector.Builder("RadialGradient", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f) {
                moveTo(12f, 3.5f); arcToRelative(8.5f, 8.5f, 0f, true, true, -0.01f, 0f)
            }
            path(fill = w, fillAlpha = 0.45f) {
                moveTo(12f, 6.5f); arcToRelative(5.5f, 5.5f, 0f, true, true, -0.01f, 0f)
            }
            path(fill = w) {
                moveTo(12f, 9.2f); arcToRelative(2.8f, 2.8f, 0f, true, true, -0.01f, 0f)
            }
        }.build()
    }

    // 6. Color Range (Circle + Eyedropper)
    val ColorRange: ImageVector by lazy {
        ImageVector.Builder("ColorRange", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f) {
                moveTo(10.5f, 6.5f); arcToRelative(6.5f, 6.5f, 0f, true, true, -0.01f, 0f)
            }
            path(fill = w, fillAlpha = 0.55f) {
                moveTo(10.5f, 6.5f); lineTo(10.5f, 19.5f); arcToRelative(6.5f, 6.5f, 0f, false, true, 0f, -13f)
            }
            path(stroke = w, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(19.5f, 4.5f); lineTo(14.5f, 9.5f)
                moveTo(16.2f, 5.0f); lineTo(19.0f, 7.8f)
            }
        }.build()
    }

    // 7. Luminance Range (Sunburst + Eyedropper)
    val LuminanceRange: ImageVector by lazy {
        ImageVector.Builder("LuminanceRange", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = w) {
                moveTo(10.5f, 10f); arcToRelative(3.5f, 3.5f, 0f, true, true, -0.01f, 0f)
            }
            path(stroke = w, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(10.5f, 6f); lineTo(10.5f, 7.8f)
                moveTo(10.5f, 19.2f); lineTo(10.5f, 21f)
                moveTo(3f, 13.5f); lineTo(4.8f, 13.5f)
                moveTo(16.2f, 13.5f); lineTo(18f, 13.5f)
                moveTo(5.2f, 8.2f); lineTo(6.5f, 9.5f)
                moveTo(14.5f, 17.5f); lineTo(15.8f, 18.8f)
                moveTo(5.2f, 18.8f); lineTo(6.5f, 17.5f)
                // Eyedropper top-right
                moveTo(20f, 4f); lineTo(14.5f, 9.5f)
            }
        }.build()
    }

    // 8. Depth Range (Perspective Grid + Eyedropper)
    val DepthRange: ImageVector by lazy {
        ImageVector.Builder("DepthRange", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.4f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.5f, 11.5f); lineTo(16.5f, 11.5f); lineTo(20.5f, 19.5f); lineTo(3.5f, 19.5f); close()
                moveTo(5.0f, 15.5f); lineTo(18.5f, 15.5f)
                moveTo(11.5f, 11.5f); lineTo(11.5f, 19.5f)
            }
            path(stroke = w, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(19.5f, 3.5f); lineTo(14.0f, 9.0f)
                moveTo(16.0f, 4.2f); lineTo(18.8f, 7.0f)
            }
        }.build()
    }

    // --- PHOTOSHOP PEN TOOL SUITE ---

    // 1. Pen Tool (Fountain Pen Nib)
    val PenTool: ImageVector by lazy {
        ImageVector.Builder("PenTool", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 2.5f); lineTo(18.5f, 13.5f); lineTo(15.2f, 17.5f); lineTo(8.8f, 17.5f); lineTo(5.5f, 13.5f); close()
                moveTo(8.5f, 17.5f); lineTo(15.5f, 17.5f); lineTo(16.5f, 21f); lineTo(7.5f, 21f); close()
            }
            path(stroke = w, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 2.5f); lineTo(12f, 10.5f)
            }
            path(fill = w) {
                moveTo(12f, 10.2f); arcToRelative(1.5f, 1.5f, 0f, true, true, -0.01f, 0f)
            }
        }.build()
    }

    // 2. Freeform Pen Tool (Nib + Curved Dotted Path)
    val FreeformPen: ImageVector by lazy {
        ImageVector.Builder("FreeformPen", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.5f, 3.5f); lineTo(20f, 12.5f); lineTo(17.2f, 16f); lineTo(11.8f, 16f); lineTo(9f, 12.5f); close()
                moveTo(11.5f, 16f); lineTo(17.5f, 16f); lineTo(18.2f, 19.5f); lineTo(10.8f, 19.5f); close()
            }
            path(stroke = w, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(3.5f, 19f); curveTo(3.5f, 14f, 7.5f, 13f, 5.5f, 8.5f)
                curveTo(4.5f, 6.2f, 6.5f, 4.2f, 9f, 4.5f)
            }
        }.build()
    }

    // 3. Add Anchor Point Tool (Nib + Plus)
    val AddAnchorPoint: ImageVector by lazy {
        ImageVector.Builder("AddAnchorPoint", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14f, 3f); lineTo(19.5f, 12.5f); lineTo(16.5f, 16.5f); lineTo(11.5f, 16.5f); lineTo(8.5f, 12.5f); close()
                moveTo(11f, 16.5f); lineTo(17f, 16.5f); lineTo(17.8f, 20f); lineTo(10.2f, 20f); close()
            }
            path(stroke = w, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(5.5f, 6f); lineTo(5.5f, 12f)
                moveTo(2.5f, 9f); lineTo(8.5f, 9f)
            }
        }.build()
    }

    // 4. Delete Anchor Point Tool (Nib + Minus)
    val DeleteAnchorPoint: ImageVector by lazy {
        ImageVector.Builder("DeleteAnchorPoint", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14f, 3f); lineTo(19.5f, 12.5f); lineTo(16.5f, 16.5f); lineTo(11.5f, 16.5f); lineTo(8.5f, 12.5f); close()
                moveTo(11f, 16.5f); lineTo(17f, 16.5f); lineTo(17.8f, 20f); lineTo(10.2f, 20f); close()
            }
            path(stroke = w, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(2.5f, 9f); lineTo(8.5f, 9f)
            }
        }.build()
    }

    // 5. Convert Point Tool (Sharp Angle Caret)
    val ConvertPoint: ImageVector by lazy {
        ImageVector.Builder("ConvertPoint", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.5f, 20f); lineTo(11.5f, 4.5f); lineTo(19.5f, 16.5f)
            }
        }.build()
    }

    // 6. Direct Selection Tool (Hollow Pointer Arrow)
    val DirectSelect: ImageVector by lazy {
        ImageVector.Builder("DirectSelect", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.8f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 3.5f); lineTo(18.5f, 13.5f); lineTo(12.8f, 14.5f); lineTo(15.2f, 20f); lineTo(12.6f, 21f); lineTo(10.2f, 15.5f); lineTo(6f, 19f); close()
            }
        }.build()
    }

    // --- PHOTOSHOP LASSO & SELECTION SUITE (7 Icons) ---

    // 1. Freehand Lasso Tool (Classic curved rope loop + tail)
    val LassoFreehand: ImageVector by lazy {
        ImageVector.Builder("LassoFreehand", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4f)
                curveTo(17.2f, 4f, 20.5f, 7.2f, 20.5f, 10.8f)
                curveTo(20.5f, 14.4f, 16.8f, 16.5f, 11.8f, 16.5f)
                curveTo(6.8f, 16.5f, 3.5f, 14.1f, 3.5f, 10.5f)
                curveTo(3.5f, 6.9f, 7.2f, 4f, 12f, 4f)
                close()
            }
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
                moveTo(8.5f, 16.2f)
                curveTo(7.2f, 18.2f, 9.2f, 20.2f, 11.8f, 20.8f)
            }
        }.build()
    }

    // 2. Polygonal Lasso Tool (Angular faceted polygon + rope tail)
    val LassoPolygonal: ImageVector by lazy {
        ImageVector.Builder("LassoPolygonal", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.5f, 9.5f); lineTo(10.5f, 4f); lineTo(19.5f, 7.5f); lineTo(17.5f, 15.5f); lineTo(8.5f, 15.5f); close()
            }
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
                moveTo(8.5f, 15.5f); lineTo(7f, 19.5f); lineTo(11f, 20.5f)
            }
        }.build()
    }

    // 3. Magnetic Lasso Tool (Lasso loop + horseshoe magnet)
    val LassoMagnetic: ImageVector by lazy {
        ImageVector.Builder("LassoMagnetic", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11.5f, 4f)
                curveTo(16.5f, 4f, 19.8f, 6.8f, 19.8f, 10f)
                curveTo(19.8f, 13.2f, 16f, 15.5f, 11.2f, 15.5f)
                curveTo(6.5f, 15.5f, 3.5f, 13f, 3.5f, 9.8f)
                curveTo(3.5f, 6.8f, 7f, 4f, 11.5f, 4f)
            }
            // Horseshoe magnet bottom-right
            path(stroke = w, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(13.5f, 14f); lineTo(13.5f, 18.2f)
                arcToRelative(2.8f, 2.8f, 0f, false, false, 5.6f, 0f)
                lineTo(19.1f, 14f)
            }
        }.build()
    }

    // 4. Object Selection Tool (Dashed frame + pointer arrow)
    val ObjectSelection: ImageVector by lazy {
        ImageVector.Builder("ObjectSelection", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(4f, 4f); lineTo(7f, 4f)
                moveTo(11f, 4f); lineTo(14f, 4f)
                moveTo(18f, 4f); lineTo(20f, 4f); lineTo(20f, 7f)
                moveTo(4f, 11f); lineTo(4f, 14f)
                moveTo(4f, 18f); lineTo(4f, 20f); lineTo(7f, 20f)
            }
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11.5f, 10.5f); lineTo(20.5f, 16f); lineTo(16.2f, 16.8f); lineTo(14.5f, 20.8f); close()
            }
        }.build()
    }

    // 5. Quick Selection Brush (Brush tip + dashed selection arc)
    val QuickSelection: ImageVector by lazy {
        ImageVector.Builder("QuickSelection", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.5f, 4f); lineTo(20f, 9.5f); lineTo(11f, 18.5f); lineTo(6.5f, 18.5f); lineTo(6.5f, 14f); close()
            }
            path(fill = w) {
                moveTo(4.2f, 11f); arcToRelative(0.9f, 0.9f, 0f, true, true, 0.01f, 0f)
                moveTo(5.2f, 7.2f); arcToRelative(0.9f, 0.9f, 0f, true, true, 0.01f, 0f)
                moveTo(8.5f, 4.8f); arcToRelative(0.9f, 0.9f, 0f, true, true, 0.01f, 0f)
            }
        }.build()
    }

    // 6. Magic Wand Tool (Diagonal wand + star burst)
    val MagicWand: ImageVector by lazy {
        ImageVector.Builder("MagicWand", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round) {
                moveTo(4.5f, 19.5f); lineTo(15.5f, 8.5f)
            }
            path(stroke = w, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(16.5f, 3.5f); lineTo(16.5f, 6f)
                moveTo(16.5f, 10f); lineTo(16.5f, 12.5f)
                moveTo(12f, 7.5f); lineTo(14.5f, 7.5f)
                moveTo(18.5f, 7.5f); lineTo(21f, 7.5f)
                moveTo(19.5f, 4.5f); lineTo(18f, 6f)
            }
        }.build()
    }

    // 7. Selection Brush Tool (Circular brush nib + dashed ring)
    val SelectionBrush: ImageVector by lazy {
        ImageVector.Builder("SelectionBrush", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 4f); arcToRelative(8f, 8f, 0f, false, true, 7.5f, 5.2f)
                moveTo(19.5f, 14.8f); arcToRelative(8f, 8f, 0f, false, true, -7.5f, 5.2f)
                moveTo(7.2f, 18.4f); arcToRelative(8f, 8f, 0f, false, true, -3.2f, -6.4f)
                moveTo(4.8f, 8.4f); arcToRelative(8f, 8f, 0f, false, true, 4.2f, -3.8f)
            }
            path(fill = w) {
                moveTo(12f, 8.5f); arcToRelative(3.5f, 3.5f, 0f, true, true, -0.01f, 0f)
            }
        }.build()
    }

    // --- TEXT WRAP & MAGAZINE COLUMNS (3 Icons) ---

    // 8. Wrap Out (Text lines wrapping cleanly around a center object)
    val TextWrapOut: ImageVector by lazy {
        ImageVector.Builder("TextWrapOut", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round) {
                moveTo(3.5f, 5f); lineTo(20.5f, 5f)
                moveTo(3.5f, 9.5f); lineTo(7.5f, 9.5f)
                moveTo(16.5f, 9.5f); lineTo(20.5f, 9.5f)
                moveTo(3.5f, 14.5f); lineTo(7.5f, 14.5f)
                moveTo(16.5f, 14.5f); lineTo(20.5f, 14.5f)
                moveTo(3.5f, 19f); lineTo(20.5f, 19f)
            }
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.5f, 9f); lineTo(14.5f, 9f); lineTo(14.5f, 15f); lineTo(9.5f, 15f); close()
            }
        }.build()
    }

    // 9. Wrap In (Text lines fitted inside a circular/polygon shape frame)
    val TextWrapIn: ImageVector by lazy {
        ImageVector.Builder("TextWrapIn", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f) {
                moveTo(12f, 3.5f)
                arcToRelative(8.5f, 8.5f, 0f, true, true, -0.01f, 0f)
            }
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(8f, 8.5f); lineTo(16f, 8.5f)
                moveTo(6.5f, 12f); lineTo(17.5f, 12f)
                moveTo(8f, 15.5f); lineTo(16f, 15.5f)
            }
        }.build()
    }

    // 10. Magazine Multi-Column Area Text (3 columns inside page frame)
    val MagazineColumns: ImageVector by lazy {
        ImageVector.Builder("MagazineColumns", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3.5f, 4.5f); lineTo(20.5f, 4.5f); lineTo(20.5f, 19.5f); lineTo(3.5f, 19.5f); close()
            }
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(6.5f, 8f); lineTo(8.5f, 8f)
                moveTo(6.5f, 12f); lineTo(8.5f, 12f)
                moveTo(6.5f, 16f); lineTo(8.5f, 16f)
                moveTo(11f, 8f); lineTo(13f, 8f)
                moveTo(11f, 12f); lineTo(13f, 12f)
                moveTo(11f, 16f); lineTo(13f, 16f)
                moveTo(15.5f, 8f); lineTo(17.5f, 8f)
                moveTo(15.5f, 12f); lineTo(17.5f, 12f)
                moveTo(15.5f, 16f); lineTo(17.5f, 16f)
            }
        }.build()
    }

    // 11. Eraser AI-Auto Subject Cutout (Distinct framed person/object cutout icon)
    val EraserAiSubject: ImageVector by lazy {
        ImageVector.Builder("EraserAiSubject", 24.dp, 24.dp, 24f, 24f).apply {
            // Corner brackets
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 8.5f); lineTo(4f, 4f); lineTo(8.5f, 4f)
                moveTo(15.5f, 4f); lineTo(20f, 4f); lineTo(20f, 8.5f)
                moveTo(4f, 15.5f); lineTo(4f, 20f); lineTo(8.5f, 20f)
                moveTo(15.5f, 20f); lineTo(20f, 20f); lineTo(20f, 15.5f)
            }
            // Subject head + shoulders silhouette outline
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 7.2f)
                curveTo(13.6f, 7.2f, 14.8f, 8.4f, 14.8f, 10f)
                curveTo(14.8f, 11.6f, 13.6f, 12.8f, 12f, 12.8f)
                curveTo(10.4f, 12.8f, 9.2f, 11.6f, 9.2f, 10f)
                curveTo(9.2f, 8.4f, 10.4f, 7.2f, 12f, 7.2f); close()
                moveTo(7.4f, 17.5f)
                curveTo(8.1f, 15.0f, 9.9f, 14.0f, 12f, 14.0f)
                curveTo(14.1f, 14.0f, 15.9f, 15.0f, 16.6f, 17.5f)
            }
        }.build()
    }

    // 12. Eraser Color Dropper (Distinct eyedropper + droplet, replaces star icon)
    val EraserDropper: ImageVector by lazy {
        ImageVector.Builder("EraserDropper", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19.2f, 4.8f)
                curveTo(18.0f, 3.6f, 16.0f, 3.6f, 14.8f, 4.8f)
                lineTo(13.0f, 6.6f)
                lineTo(17.4f, 11.0f)
                lineTo(19.2f, 9.2f)
                curveTo(20.4f, 8.0f, 20.4f, 6.0f, 19.2f, 4.8f); close()
                moveTo(13.9f, 7.5f); lineTo(5.8f, 15.6f); lineTo(4.6f, 19.4f); lineTo(8.4f, 18.2f); lineTo(16.5f, 10.1f)
                moveTo(11.6f, 5.8f); lineTo(18.2f, 12.4f)
            }
        }.build()
    }

    // 13. Eraser Dashed Selection Box + Pointer
    val EraserSelectBox: ImageVector by lazy {
        ImageVector.Builder("EraserSelectBox", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(4f, 4f); lineTo(7f, 4f)
                moveTo(10.5f, 4f); lineTo(13.5f, 4f)
                moveTo(17f, 4f); lineTo(20f, 4f); lineTo(20f, 7f)
                moveTo(4f, 10.5f); lineTo(4f, 13.5f)
                moveTo(20f, 10.5f); lineTo(20f, 12.5f)
                moveTo(4f, 17f); lineTo(4f, 20f); lineTo(7f, 20f)
            }
            path(fill = w, stroke = w, strokeLineWidth = 1.1f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13f, 12f); lineTo(13f, 20.2f); lineTo(15.6f, 17.8f); lineTo(19.6f, 17.8f); close()
            }
        }.build()
    }

    // 14. Eraser Diagonal Magic Wand with Tiny Sparkles (NO star-in-circle)
    val EraserMagicWand: ImageVector by lazy {
        ImageVector.Builder("EraserMagicWand", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(4.2f, 19.8f); lineTo(14.5f, 9.5f)
            }
            path(stroke = w, strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
                moveTo(16.5f, 3.8f); lineTo(16.5f, 6.8f)
                moveTo(15f, 5.3f); lineTo(18f, 5.3f)
                moveTo(19.8f, 9.5f); lineTo(19.8f, 12.1f)
                moveTo(18.5f, 10.8f); lineTo(21.1f, 10.8f)
                moveTo(9.8f, 4.5f); lineTo(9.8f, 6.7f)
                moveTo(8.7f, 5.6f); lineTo(10.9f, 5.6f)
            }
        }.build()
    }

    // 15. Eraser Reset (Circular restore arrow)
    val EraserReset: ImageVector by lazy {
        ImageVector.Builder("EraserReset", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = w, strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.2f, 11.5f)
                curveTo(5.6f, 7.6f, 8.9f, 4.8f, 12.8f, 5.0f)
                curveTo(16.8f, 5.2f, 19.8f, 8.6f, 19.5f, 12.6f)
                curveTo(19.2f, 16.4f, 16.0f, 19.2f, 12.2f, 19.0f)
                curveTo(9.8f, 18.9f, 7.7f, 17.6f, 6.5f, 15.6f)
                moveTo(4.2f, 8.2f); lineTo(5.0f, 12.0f); lineTo(8.6f, 10.8f)
            }
        }.build()
    }
}
