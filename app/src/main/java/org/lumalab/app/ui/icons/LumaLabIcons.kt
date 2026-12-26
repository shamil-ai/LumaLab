package org.lumalab.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import org.lumalab.app.model.BlendCategory
import org.lumalab.app.model.FilterCategory
import org.lumalab.app.model.LayerBlendMode
import org.lumalab.app.model.PhotoshopFilterType

object LumaLabIcons {

    private fun icon(
        name: String,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        )
    }.build()

    private fun filledIcon(
        name: String,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.White),
            pathFillType = PathFillType.NonZero,
            pathBuilder = block
        )
    }.build()

    val Add: ImageVector by lazy {
        icon("Add") {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }

    val Save: ImageVector by lazy {
        icon("Save") {
            moveTo(5f, 4f); lineTo(16f, 4f); lineTo(20f, 8f); lineTo(20f, 19f)
            quadTo(20f, 20f, 19f, 20f); lineTo(5f, 20f); quadTo(4f, 20f, 4f, 19f)
            lineTo(4f, 5f); quadTo(4f, 4f, 5f, 4f)
            moveTo(8f, 4f); lineTo(8f, 9f); lineTo(15f, 9f); lineTo(15f, 4f)
            moveTo(8f, 20f); lineTo(8f, 14f); lineTo(16f, 14f); lineTo(16f, 20f)
        }
    }

    val Share: ImageVector by lazy {
        icon("Share") {
            moveTo(12f, 15f); lineTo(12f, 4f)
            moveTo(8f, 8f); lineTo(12f, 4f); lineTo(16f, 8f)
            moveTo(5f, 13f); lineTo(5f, 19f); lineTo(19f, 19f); lineTo(19f, 13f)
        }
    }

    val Undo: ImageVector by lazy {
        icon("Undo") {
            moveTo(9f, 14f); lineTo(4f, 9f); lineTo(9f, 4f)
            moveTo(4f, 9f); lineTo(14.5f, 9f)
            curveTo(17.8f, 9f, 20f, 11.2f, 20f, 14.5f)
            curveTo(20f, 17.8f, 17.8f, 20f, 14.5f, 20f)
            lineTo(11f, 20f)
        }
    }

    val Redo: ImageVector by lazy {
        icon("Redo") {
            moveTo(15f, 14f); lineTo(20f, 9f); lineTo(15f, 4f)
            moveTo(20f, 9f); lineTo(9.5f, 9f)
            curveTo(6.2f, 9f, 4f, 11.2f, 4f, 14.5f)
            curveTo(4f, 17.8f, 6.2f, 20f, 9.5f, 20f)
            lineTo(13f, 20f)
        }
    }

    val Zoom: ImageVector by lazy {
        icon("Zoom") {
            moveTo(10.5f, 4f)
            curveTo(14.1f, 4f, 17f, 6.9f, 17f, 10.5f)
            curveTo(17f, 14.1f, 14.1f, 17f, 10.5f, 17f)
            curveTo(6.9f, 17f, 4f, 14.1f, 4f, 10.5f)
            curveTo(4f, 6.9f, 6.9f, 4f, 10.5f, 4f)
            moveTo(15.5f, 15.5f); lineTo(20f, 20f)
            moveTo(8f, 10.5f); lineTo(13f, 10.5f)
            moveTo(10.5f, 8f); lineTo(10.5f, 13f)
        }
    }

    val Grid: ImageVector by lazy {
        icon("Grid") {
            moveTo(4f, 9f); lineTo(20f, 9f)
            moveTo(4f, 15f); lineTo(20f, 15f)
            moveTo(9f, 4f); lineTo(9f, 20f)
            moveTo(15f, 4f); lineTo(15f, 20f)
        }
    }

    val Layers: ImageVector by lazy {
        icon("Layers") {
            moveTo(12f, 3f); lineTo(21f, 8f); lineTo(12f, 13f); lineTo(3f, 8f); close()
            moveTo(3f, 12.5f); lineTo(12f, 17.5f); lineTo(21f, 12.5f)
            moveTo(3f, 17f); lineTo(12f, 22f); lineTo(21f, 17f)
        }
    }

    val PresetsTab: ImageVector by lazy {
        icon("PresetsTab") {
            moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close()
            moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close()
            moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close()
            moveTo(17f, 14f); lineTo(17f, 20f)
            moveTo(14f, 17f); lineTo(20f, 17f)
        }
    }

    val TextTab: ImageVector by lazy {
        icon("TextTab") {
            moveTo(6f, 19f); lineTo(12f, 5f); lineTo(18f, 19f)
            moveTo(8.3f, 14.5f); lineTo(15.7f, 14.5f)
        }
    }

    val ShapesTab: ImageVector by lazy {
        icon("ShapesTab") {
            moveTo(12f, 3f); lineTo(20f, 7.5f); lineTo(20f, 16.5f)
            lineTo(12f, 21f); lineTo(4f, 16.5f); lineTo(4f, 7.5f); close()
        }
    }

    val BackgroundTab: ImageVector by lazy {
        icon("BackgroundTab") {
            moveTo(4f, 4f); lineTo(15f, 4f); lineTo(15f, 15f); lineTo(4f, 15f); close()
            moveTo(9f, 15f); lineTo(9f, 20f); lineTo(20f, 20f); lineTo(20f, 9f); lineTo(15f, 9f)
        }
    }

    val EffectsTab: ImageVector by lazy {
        icon("EffectsTab") {
            moveTo(4f, 20f); lineTo(15f, 9f)
            moveTo(14f, 6f); lineTo(18f, 10f)
            moveTo(17f, 3f); lineTo(17f, 5f)
            moveTo(20f, 6f); lineTo(22f, 6f)
            moveTo(11f, 4f); lineTo(12f, 5f)
        }
    }

    val Edit: ImageVector by lazy {
        icon("Edit") {
            moveTo(4f, 20f); lineTo(8f, 19f); lineTo(19f, 8f); lineTo(16f, 5f); lineTo(5f, 16f); close()
            moveTo(13.5f, 7.5f); lineTo(16.5f, 10.5f)
        }
    }

    val Font: ImageVector by lazy {
        icon("Font") {
            moveTo(5f, 6f); lineTo(15f, 6f)
            moveTo(10f, 6f); lineTo(10f, 19f)
            moveTo(14f, 13f); lineTo(20f, 13f)
            moveTo(17f, 13f); lineTo(17f, 19f)
        }
    }

    val Size: ImageVector by lazy {
        icon("Size") {
            moveTo(4f, 17f); lineTo(8f, 7f); lineTo(12f, 17f)
            moveTo(5.5f, 14f); lineTo(10.5f, 14f)
            moveTo(14f, 17f); lineTo(17f, 11f); lineTo(20f, 17f)
        }
    }

    val Palette: ImageVector by lazy {
        icon("Palette") {
            moveTo(12f, 3f)
            curveTo(17f, 3f, 21f, 6.8f, 21f, 11.2f)
            curveTo(21f, 13.8f, 19.2f, 15.2f, 17f, 15.2f)
            lineTo(15f, 15.2f)
            curveTo(13.9f, 15.2f, 13.4f, 16.2f, 13.8f, 17.2f)
            curveTo(14.4f, 18.6f, 13.4f, 20.5f, 11.5f, 20.5f)
            curveTo(6.5f, 20.5f, 3f, 16.8f, 3f, 12f)
            curveTo(3f, 7f, 7f, 3f, 12f, 3f)
        }
    }

    val Style: ImageVector by lazy {
        icon("Style") {
            moveTo(6f, 5f); lineTo(11f, 5f)
            curveTo(13f, 5f, 14f, 6.2f, 14f, 7.8f)
            curveTo(14f, 9.4f, 13f, 10.5f, 11f, 10.5f); lineTo(6f, 10.5f); close()
            moveTo(6f, 10.5f); lineTo(12f, 10.5f)
            curveTo(14f, 10.5f, 15f, 11.8f, 15f, 13.6f)
            curveTo(15f, 15.5f, 14f, 17f, 11.5f, 17f); lineTo(6f, 17f); close()
            moveTo(5f, 20f); lineTo(19f, 20f)
        }
    }

    val Align: ImageVector by lazy {
        icon("Align") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(7f, 10f); lineTo(17f, 10f)
            moveTo(4f, 14f); lineTo(20f, 14f)
            moveTo(7f, 18f); lineTo(17f, 18f)
        }
    }

    val Spacing: ImageVector by lazy {
        icon("Spacing") {
            moveTo(4f, 5f); lineTo(4f, 19f)
            moveTo(20f, 5f); lineTo(20f, 19f)
            moveTo(8f, 12f); lineTo(16f, 12f)
            moveTo(10.5f, 9.5f); lineTo(8f, 12f); lineTo(10.5f, 14.5f)
            moveTo(13.5f, 9.5f); lineTo(16f, 12f); lineTo(13.5f, 14.5f)
        }
    }

    val Stroke: ImageVector by lazy {
        icon("Stroke") {
            moveTo(5f, 5f); lineTo(19f, 5f); lineTo(19f, 19f); lineTo(5f, 19f); close()
            moveTo(9f, 9f); lineTo(15f, 9f); lineTo(15f, 15f); lineTo(9f, 15f); close()
        }
    }

    val Shadow: ImageVector by lazy {
        icon("Shadow") {
            moveTo(4f, 4f); lineTo(15f, 4f); lineTo(15f, 15f); lineTo(4f, 15f); close()
            moveTo(15f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); lineTo(9f, 20f); lineTo(9f, 15f)
        }
    }

    val Opacity: ImageVector by lazy {
        icon("Opacity") {
            moveTo(12f, 3f); lineTo(18f, 11f)
            curveTo(19.5f, 13.3f, 19f, 16.5f, 17f, 18.5f)
            curveTo(14.3f, 21f, 9.7f, 21f, 7f, 18.5f)
            curveTo(5f, 16.5f, 4.5f, 13.3f, 6f, 11f); close()
        }
    }

    val Rotate: ImageVector by lazy {
        icon("Rotate") {
            moveTo(19f, 12f)
            curveTo(19f, 15.9f, 15.9f, 19f, 12f, 19f)
            curveTo(8.1f, 19f, 5f, 15.9f, 5f, 12f)
            curveTo(5f, 8.1f, 8.1f, 5f, 12f, 5f)
            curveTo(14.5f, 5f, 16.7f, 6.2f, 18f, 8.2f)
            moveTo(18.5f, 4.5f); lineTo(18.5f, 8.5f); lineTo(14.5f, 8.5f)
        }
    }

    val Rotate3D: ImageVector by lazy {
        icon("Rotate3D") {
            moveTo(12f, 3f); lineTo(20f, 7f); lineTo(20f, 17f); lineTo(12f, 21f); lineTo(4f, 17f); lineTo(4f, 7f); close()
            moveTo(12f, 3f); lineTo(12f, 13f); lineTo(20f, 17f)
            moveTo(12f, 13f); lineTo(4f, 17f)
        }
    }

    val Curve: ImageVector by lazy {
        icon("Curve") {
            moveTo(4f, 16f)
            curveTo(7f, 7f, 17f, 7f, 20f, 16f)
            moveTo(7f, 17f); lineTo(17f, 17f)
        }
    }

    val Copy: ImageVector by lazy {
        icon("Copy") {
            moveTo(8f, 8f); lineTo(19f, 8f); lineTo(19f, 19f); lineTo(8f, 19f); close()
            moveTo(5f, 15f); lineTo(5f, 5f); lineTo(15f, 5f)
        }
    }

    val Paste: ImageVector by lazy {
        icon("Paste") {
            moveTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f); lineTo(9f, 7f); close()
            moveTo(15f, 5f); lineTo(18.5f, 5f); lineTo(18.5f, 20f); lineTo(5.5f, 20f); lineTo(5.5f, 5f); lineTo(9f, 5f)
            moveTo(9f, 11.5f); lineTo(15f, 11.5f)
            moveTo(9f, 15.5f); lineTo(15f, 15.5f)
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            moveTo(5f, 7f); lineTo(19f, 7f)
            moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
            moveTo(7f, 7f); lineTo(8f, 20f); lineTo(16f, 20f); lineTo(17f, 7f)
        }
    }

    val ToFront: ImageVector by lazy {
        icon("ToFront") {
            moveTo(4f, 9f); lineTo(13f, 9f); lineTo(13f, 18f); lineTo(4f, 18f); close()
            moveTo(10f, 9f); lineTo(10f, 5f); lineTo(19f, 5f); lineTo(19f, 14f); lineTo(13f, 14f)
        }
    }

    val ToBack: ImageVector by lazy {
        icon("ToBack") {
            moveTo(11f, 11f); lineTo(20f, 11f); lineTo(20f, 20f); lineTo(11f, 20f); close()
            moveTo(4f, 4f); lineTo(13f, 4f); lineTo(13f, 11f)
            moveTo(4f, 4f); lineTo(4f, 13f); lineTo(11f, 13f)
        }
    }

    val Image: ImageVector by lazy {
        icon("Image") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
            moveTo(5f, 16f); lineTo(10f, 11f); lineTo(14f, 15f); lineTo(16.5f, 12.5f); lineTo(19.5f, 16f)
            moveTo(9f, 9f); lineTo(9.1f, 9f)
        }
    }

    val Brush: ImageVector by lazy {
        icon("Brush") {
            moveTo(18f, 4f); lineTo(20f, 6f); lineTo(10f, 16f); lineTo(8f, 14f); close()
            moveTo(8f, 14f); curveTo(6f, 14f, 4f, 16f, 4f, 19f)
            curveTo(7f, 19f, 10f, 18f, 10f, 16f)
        }
    }

    val Sticker: ImageVector by lazy {
        icon("Sticker") {
            moveTo(12f, 3f); lineTo(14.5f, 8.5f); lineTo(20.5f, 9.2f)
            lineTo(16f, 13.3f); lineTo(17.2f, 19.2f); lineTo(12f, 16.2f)
            lineTo(6.8f, 19.2f); lineTo(8f, 13.3f); lineTo(3.5f, 9.2f)
            lineTo(9.5f, 8.5f); close()
        }
    }

    val Crop: ImageVector by lazy {
        icon("Crop") {
            moveTo(7f, 3f); lineTo(7f, 17f); lineTo(21f, 17f)
            moveTo(3f, 7f); lineTo(17f, 7f); lineTo(17f, 21f)
        }
    }

    val Position: ImageVector by lazy {
        icon("Position") {
            moveTo(12f, 3f); lineTo(12f, 21f)
            moveTo(3f, 12f); lineTo(21f, 12f)
            moveTo(9f, 6f); lineTo(12f, 3f); lineTo(15f, 6f)
            moveTo(9f, 18f); lineTo(12f, 21f); lineTo(15f, 18f)
            moveTo(6f, 9f); lineTo(3f, 12f); lineTo(6f, 15f)
            moveTo(18f, 9f); lineTo(21f, 12f); lineTo(18f, 15f)
        }
    }

    val Perspective: ImageVector by lazy {
        icon("Perspective") {
            moveTo(6f, 5f); lineTo(18f, 7f); lineTo(20f, 19f); lineTo(4f, 17f); close()
        }
    }

    val Adjust: ImageVector by lazy {
        icon("Adjust") {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(4f, 17f); lineTo(20f, 17f)
            moveTo(9f, 5f); lineTo(9f, 9f)
            moveTo(15f, 10f); lineTo(15f, 14f)
            moveTo(11f, 15f); lineTo(11f, 19f)
        }
    }

    val Eraser: ImageVector by lazy {
        icon("Eraser") {
            moveTo(7f, 19f); lineTo(19f, 19f)
            moveTo(5f, 15f); lineTo(14f, 6f); lineTo(19f, 11f); lineTo(11f, 19f); lineTo(7f, 19f); close()
        }
    }

    val Camera: ImageVector by lazy {
        icon("Camera") {
            moveTo(4f, 8f); lineTo(8f, 8f); lineTo(10f, 5f); lineTo(14f, 5f)
            lineTo(16f, 8f); lineTo(20f, 8f); lineTo(20f, 19f); lineTo(4f, 19f); close()
            moveTo(12f, 10f); curveTo(14f, 10f, 15.5f, 11.5f, 15.5f, 13.5f)
            curveTo(15.5f, 15.5f, 14f, 17f, 12f, 17f)
            curveTo(10f, 17f, 8.5f, 15.5f, 8.5f, 13.5f)
            curveTo(8.5f, 11.5f, 10f, 10f, 12f, 10f)
        }
    }

    val Eye: ImageVector by lazy {
        icon("Eye") {
            moveTo(2f, 12f); curveTo(5.5f, 6.5f, 18.5f, 6.5f, 22f, 12f)
            curveTo(18.5f, 17.5f, 5.5f, 17.5f, 2f, 12f); close()
            moveTo(12f, 9.5f); curveTo(13.4f, 9.5f, 14.5f, 10.6f, 14.5f, 12f)
            curveTo(14.5f, 13.4f, 13.4f, 14.5f, 12f, 14.5f)
            curveTo(10.6f, 14.5f, 9.5f, 13.4f, 9.5f, 12f)
            curveTo(9.5f, 10.6f, 10.6f, 9.5f, 12f, 9.5f)
        }
    }

    val EyeOff: ImageVector by lazy {
        icon("EyeOff") {
            moveTo(3f, 3f); lineTo(21f, 21f)
            moveTo(5f, 8f); curveTo(8.5f, 5.5f, 15.5f, 5.5f, 21f, 12f)
            moveTo(3f, 12f); curveTo(6.5f, 16.5f, 12f, 18f, 16f, 16f)
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            moveTo(6f, 11f); lineTo(18f, 11f); lineTo(18f, 20f); lineTo(6f, 20f); close()
            moveTo(8.5f, 11f); lineTo(8.5f, 7.5f)
            curveTo(8.5f, 5.5f, 10f, 4f, 12f, 4f)
            curveTo(14f, 4f, 15.5f, 5.5f, 15.5f, 7.5f)
            lineTo(15.5f, 11f)
        }
    }

    val Unlock: ImageVector by lazy {
        icon("Unlock") {
            moveTo(6f, 11f); lineTo(18f, 11f); lineTo(18f, 20f); lineTo(6f, 20f); close()
            moveTo(8.5f, 11f); lineTo(8.5f, 7.5f)
            curveTo(8.5f, 5.5f, 10f, 4f, 12f, 4f)
            curveTo(13.8f, 4f, 15f, 5f, 15.4f, 6.5f)
        }
    }

    val DragHandle: ImageVector by lazy {
        icon("DragHandle") {
            moveTo(5f, 8f); lineTo(19f, 8f)
            moveTo(5f, 12f); lineTo(19f, 12f)
            moveTo(5f, 16f); lineTo(19f, 16f)
        }
    }

    val Merge: ImageVector by lazy {
        icon("Merge") {
            moveTo(7f, 5f); lineTo(7f, 11f); lineTo(12f, 14f); lineTo(17f, 11f); lineTo(17f, 5f)
            moveTo(12f, 14f); lineTo(12f, 20f)
            moveTo(9f, 17f); lineTo(12f, 20f); lineTo(15f, 17f)
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            moveTo(6f, 6f); lineTo(18f, 18f)
            moveTo(18f, 6f); lineTo(6f, 18f)
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 6.5f)
        }
    }

    val Vignette: ImageVector by lazy {
        icon("Vignette") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
            moveTo(12f, 8.5f); curveTo(14.5f, 8.5f, 16.5f, 10f, 16.5f, 12f)
            curveTo(16.5f, 14f, 14.5f, 15.5f, 12f, 15.5f)
            curveTo(9.5f, 15.5f, 7.5f, 14f, 7.5f, 12f)
            curveTo(7.5f, 10f, 9.5f, 8.5f, 12f, 8.5f)
        }
    }

    val Stripes: ImageVector by lazy {
        icon("Stripes") {
            moveTo(4f, 10f); lineTo(10f, 4f)
            moveTo(4f, 16f); lineTo(16f, 4f)
            moveTo(6f, 20f); lineTo(20f, 6f)
            moveTo(12f, 20f); lineTo(20f, 12f)
        }
    }

    val Ruler: ImageVector by lazy {
        icon("Ruler") {
            moveTo(3f, 8f); lineTo(21f, 8f); lineTo(21f, 16f); lineTo(3f, 16f); close()
            moveTo(7f, 8f); lineTo(7f, 12f)
            moveTo(10.5f, 8f); lineTo(10.5f, 11f)
            moveTo(14f, 8f); lineTo(14f, 12f)
            moveTo(17.5f, 8f); lineTo(17.5f, 11f)
        }
    }

    val GuidePosition: ImageVector by lazy {
        icon("GuidePosition") {
            // |<->| icon for Exact Guide Position Slider
            moveTo(4f, 4f); lineTo(4f, 20f)
            moveTo(20f, 4f); lineTo(20f, 20f)
            moveTo(7.5f, 12f); lineTo(16.5f, 12f)
            moveTo(10f, 9.5f); lineTo(7.5f, 12f); lineTo(10f, 14.5f)
            moveTo(14f, 9.5f); lineTo(16.5f, 12f); lineTo(14f, 14.5f)
        }
    }

    val GridEditGear: ImageVector by lazy {
        icon("GridEditGear") {
            // Grid lines + gear/edit badge
            moveTo(3f, 8f); lineTo(15f, 8f)
            moveTo(3f, 14f); lineTo(12f, 14f)
            moveTo(7f, 3f); lineTo(7f, 18f)
            moveTo(12f, 3f); lineTo(12f, 12f)
            moveTo(17.5f, 14.5f)
            curveTo(19.2f, 14.5f, 20.5f, 15.8f, 20.5f, 17.5f)
            curveTo(20.5f, 19.2f, 19.2f, 20.5f, 17.5f, 20.5f)
            curveTo(15.8f, 20.5f, 14.5f, 19.2f, 14.5f, 17.5f)
            curveTo(14.5f, 15.8f, 15.8f, 14.5f, 17.5f, 14.5f)
            moveTo(17.5f, 12.8f); lineTo(17.5f, 14.2f)
            moveTo(17.5f, 20.8f); lineTo(17.5f, 22f)
            moveTo(12.8f, 17.5f); lineTo(14.2f, 17.5f)
            moveTo(20.8f, 17.5f); lineTo(22f, 17.5f)
        }
    }

    val Fullscreen: ImageVector by lazy {
        icon("Fullscreen") {
            moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f)
            moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f)
            moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f)
            moveTo(9f, 20f); lineTo(4f, 20f); lineTo(4f, 15f)
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            moveTo(12f, 3f); curveTo(17f, 3f, 21f, 7f, 21f, 12f)
            curveTo(21f, 17f, 17f, 21f, 12f, 21f)
            curveTo(7f, 21f, 3f, 17f, 3f, 12f)
            curveTo(3f, 7f, 7f, 3f, 12f, 3f)
            moveTo(12f, 11f); lineTo(12f, 16f)
            moveTo(12f, 8f); lineTo(12f, 8.2f)
        }
    }

    val Exit: ImageVector by lazy {
        icon("Exit") {
            moveTo(14f, 4f); lineTo(19f, 4f); lineTo(19f, 20f); lineTo(14f, 20f)
            moveTo(4f, 12f); lineTo(15f, 12f)
            moveTo(11f, 8f); lineTo(15f, 12f); lineTo(11f, 16f)
        }
    }

    val ClippingMask: ImageVector by lazy {
        icon("ClippingMask") {
            moveTo(7f, 4f); lineTo(7f, 14f); lineTo(17f, 14f)
            moveTo(13.5f, 10.5f); lineTo(17f, 14f); lineTo(13.5f, 17.5f)
        }
    }

    val SelectAll: ImageVector by lazy {
        icon("SelectAll") {
            moveTo(4f, 7f); lineTo(4f, 4f); lineTo(7f, 4f)
            moveTo(17f, 4f); lineTo(20f, 4f); lineTo(20f, 7f)
            moveTo(20f, 17f); lineTo(20f, 20f); lineTo(17f, 20f)
            moveTo(7f, 20f); lineTo(4f, 20f); lineTo(4f, 17f)
            moveTo(8f, 12f); lineTo(11f, 15f); lineTo(16f, 9f)
        }
    }

    val SwapHoriz: ImageVector by lazy {
        icon("SwapHoriz") {
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(8f, 8f); lineTo(4f, 12f); lineTo(8f, 16f)
            moveTo(16f, 8f); lineTo(20f, 12f); lineTo(16f, 16f)
        }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft") {
            moveTo(15f, 6f); lineTo(9f, 12f); lineTo(15f, 18f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
        }
    }

    val ArrowLeft: ImageVector by lazy {
        icon("ArrowLeft") {
            moveTo(19f, 12f); lineTo(5f, 12f)
            moveTo(10f, 7f); lineTo(5f, 12f); lineTo(10f, 17f)
        }
    }

    val ArrowRight: ImageVector by lazy {
        icon("ArrowRight") {
            moveTo(5f, 12f); lineTo(19f, 12f)
            moveTo(14f, 7f); lineTo(19f, 12f); lineTo(14f, 17f)
        }
    }

    val ArrowUp: ImageVector by lazy {
        icon("ArrowUp") {
            moveTo(12f, 19f); lineTo(12f, 5f)
            moveTo(7f, 10f); lineTo(12f, 5f); lineTo(17f, 10f)
        }
    }

    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown") {
            moveTo(12f, 5f); lineTo(12f, 19f)
            moveTo(7f, 14f); lineTo(12f, 19f); lineTo(17f, 14f)
        }
    }

    val Minus: ImageVector by lazy {
        icon("Minus") {
            moveTo(5f, 12f); lineTo(19f, 12f)
        }
    }

    val RoundedCorner: ImageVector by lazy {
        icon("RoundedCorner") {
            moveTo(5f, 19f); lineTo(5f, 11f)
            curveTo(5f, 7.2f, 7.2f, 5f, 11f, 5f)
            lineTo(19f, 5f)
            moveTo(11f, 19f); lineTo(19f, 19f); lineTo(19f, 11f)
        }
    }

    val BlendCircles: ImageVector by lazy {
        icon("BlendCircles") {
            moveTo(9.5f, 5f)
            curveTo(12.3f, 5f, 14.5f, 7.2f, 14.5f, 10f)
            curveTo(14.5f, 12.8f, 12.3f, 15f, 9.5f, 15f)
            curveTo(6.7f, 15f, 4.5f, 12.8f, 4.5f, 10f)
            curveTo(4.5f, 7.2f, 6.7f, 5f, 9.5f, 5f)
            moveTo(14.5f, 9f)
            curveTo(17.3f, 9f, 19.5f, 11.2f, 19.5f, 14f)
            curveTo(19.5f, 16.8f, 17.3f, 19f, 14.5f, 19f)
            curveTo(11.7f, 19f, 9.5f, 16.8f, 9.5f, 14f)
            curveTo(9.5f, 11.2f, 11.7f, 9f, 14.5f, 9f)
        }
    }

    val FormatBold: ImageVector by lazy {
        icon("FormatBold") {
            moveTo(7f, 5f); lineTo(13f, 5f)
            curveTo(15f, 5f, 16.5f, 6.3f, 16.5f, 8.3f)
            curveTo(16.5f, 10.3f, 15f, 11.5f, 13f, 11.5f); lineTo(7f, 11.5f); close()
            moveTo(7f, 11.5f); lineTo(14f, 11.5f)
            curveTo(16.2f, 11.5f, 17.5f, 13f, 17.5f, 15.2f)
            curveTo(17.5f, 17.4f, 16f, 19f, 13.5f, 19f); lineTo(7f, 19f); close()
        }
    }

    val FormatItalic: ImageVector by lazy {
        icon("FormatItalic") {
            moveTo(10f, 5f); lineTo(17f, 5f)
            moveTo(7f, 19f); lineTo(14f, 19f)
            moveTo(13.5f, 5f); lineTo(10.5f, 19f)
        }
    }

    val FormatUnderline: ImageVector by lazy {
        icon("FormatUnderline") {
            moveTo(7f, 5f); lineTo(7f, 11.5f)
            curveTo(7f, 14.3f, 9.2f, 16.5f, 12f, 16.5f)
            curveTo(14.8f, 16.5f, 17f, 14.3f, 17f, 11.5f); lineTo(17f, 5f)
            moveTo(5f, 20f); lineTo(19f, 20f)
        }
    }

    val FormatStrike: ImageVector by lazy {
        icon("FormatStrike") {
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(16f, 7.5f); curveTo(16f, 5.5f, 14.2f, 4.5f, 12f, 4.5f)
            curveTo(9.8f, 4.5f, 8f, 5.8f, 8f, 7.5f)
            curveTo(8f, 9.2f, 9.5f, 10f, 12f, 10.5f)
            moveTo(8f, 16.5f); curveTo(8f, 18.5f, 9.8f, 19.5f, 12f, 19.5f)
            curveTo(14.5f, 19.5f, 16.2f, 18.2f, 16.2f, 16.2f)
        }
    }

    val FormatCase: ImageVector by lazy {
        icon("FormatCase") {
            moveTo(4f, 17f); lineTo(7.5f, 7f); lineTo(11f, 17f)
            moveTo(5.2f, 14f); lineTo(9.8f, 14f)
            moveTo(14f, 13f); curveTo(14f, 11.2f, 15.5f, 10f, 17.5f, 10f)
            curveTo(19f, 10f, 20f, 11f, 20f, 12.5f); lineTo(20f, 17f)
            moveTo(20f, 13.8f); curveTo(18f, 13.5f, 14f, 13.8f, 14f, 15.6f)
            curveTo(14f, 16.8f, 15.2f, 17.3f, 16.8f, 17.3f)
            curveTo(18.5f, 17.3f, 19.8f, 16.4f, 20f, 15.5f)
        }
    }

    val AlignLeft: ImageVector by lazy {
        icon("AlignLeft") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(4f, 10f); lineTo(14f, 10f)
            moveTo(4f, 14f); lineTo(20f, 14f)
            moveTo(4f, 18f); lineTo(14f, 18f)
        }
    }

    val AlignCenter: ImageVector by lazy {
        icon("AlignCenter") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(7f, 10f); lineTo(17f, 10f)
            moveTo(4f, 14f); lineTo(20f, 14f)
            moveTo(7f, 18f); lineTo(17f, 18f)
        }
    }

    val AlignRight: ImageVector by lazy {
        icon("AlignRight") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(10f, 10f); lineTo(20f, 10f)
            moveTo(4f, 14f); lineTo(20f, 14f)
            moveTo(10f, 18f); lineTo(20f, 18f)
        }
    }

    val AlignJustify: ImageVector by lazy {
        icon("AlignJustify") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(4f, 10f); lineTo(20f, 10f)
            moveTo(4f, 14f); lineTo(20f, 14f)
            moveTo(4f, 18f); lineTo(20f, 18f)
        }
    }

    val ListBullet: ImageVector by lazy {
        icon("ListBullet") {
            moveTo(5f, 7f); lineTo(5.2f, 7f)
            moveTo(5f, 12f); lineTo(5.2f, 12f)
            moveTo(5f, 17f); lineTo(5.2f, 17f)
            moveTo(9f, 7f); lineTo(20f, 7f)
            moveTo(9f, 12f); lineTo(20f, 12f)
            moveTo(9f, 17f); lineTo(20f, 17f)
        }
    }

    val ListNumbered: ImageVector by lazy {
        icon("ListNumbered") {
            moveTo(4f, 6f); lineTo(5.5f, 5f); lineTo(5.5f, 9f)
            moveTo(4f, 12f); lineTo(6f, 12f); lineTo(4f, 14.5f); lineTo(6f, 14.5f)
            moveTo(4f, 17.5f); lineTo(6f, 17.5f); lineTo(4.5f, 19.5f); lineTo(6f, 19.5f)
            moveTo(9.5f, 7f); lineTo(20f, 7f)
            moveTo(9.5f, 12.5f); lineTo(20f, 12.5f)
            moveTo(9.5f, 18f); lineTo(20f, 18f)
        }
    }

    val MoreHoriz: ImageVector by lazy {
        icon("MoreHoriz") {
            moveTo(6f, 12f); lineTo(6.2f, 12f)
            moveTo(12f, 12f); lineTo(12.2f, 12f)
            moveTo(18f, 12f); lineTo(18.2f, 12f)
        }
    }

    val ShapeRect: ImageVector by lazy {
        icon("ShapeRect") {
            moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
        }
    }

    val ShapeCircle: ImageVector by lazy {
        icon("ShapeCircle") {
            moveTo(12f, 4f)
            curveTo(16.4f, 4f, 20f, 7.6f, 20f, 12f)
            curveTo(20f, 16.4f, 16.4f, 20f, 12f, 20f)
            curveTo(7.6f, 20f, 4f, 16.4f, 4f, 12f)
            curveTo(4f, 7.6f, 7.6f, 4f, 12f, 4f)
        }
    }

    val ShapeTriangle: ImageVector by lazy {
        icon("ShapeTriangle") {
            moveTo(12f, 4f); lineTo(20f, 19f); lineTo(4f, 19f); close()
        }
    }

    val ShapeHeart: ImageVector by lazy {
        icon("ShapeHeart") {
            moveTo(12f, 20f)
            curveTo(6f, 15.5f, 3.5f, 12f, 3.5f, 8.5f)
            curveTo(3.5f, 5.8f, 5.6f, 4f, 8.2f, 4f)
            curveTo(10f, 4f, 11.3f, 5f, 12f, 6.4f)
            curveTo(12.7f, 5f, 14f, 4f, 15.8f, 4f)
            curveTo(18.4f, 4f, 20.5f, 5.8f, 20.5f, 8.5f)
            curveTo(20.5f, 12f, 18f, 15.5f, 12f, 20f)
        }
    }

    val InvertIcon: ImageVector by lazy {
        icon("InvertIcon") {
            moveTo(12f, 4f)
            curveTo(16.4f, 4f, 20f, 7.6f, 20f, 12f)
            curveTo(20f, 16.4f, 16.4f, 20f, 12f, 20f)
            curveTo(7.6f, 20f, 4f, 16.4f, 4f, 12f)
            curveTo(4f, 7.6f, 7.6f, 4f, 12f, 4f)
            moveTo(12f, 4f); lineTo(12f, 20f)
        }
    }

    val NodePoint: ImageVector by lazy {
        icon("NodePoint") {
            moveTo(4f, 17f); curveTo(8f, 6f, 16f, 6f, 20f, 17f)
            moveTo(10f, 6f); lineTo(14f, 6f); lineTo(14f, 10f); lineTo(10f, 10f); close()
        }
    }

    val SparkleFilter: ImageVector by lazy {
        icon("SparkleFilter") {
            moveTo(12f, 3f); lineTo(13.8f, 8.2f); lineTo(19f, 10f)
            lineTo(13.8f, 11.8f); lineTo(12f, 17f); lineTo(10.2f, 11.8f)
            lineTo(5f, 10f); lineTo(10.2f, 8.2f); close()
            moveTo(18.5f, 15f); lineTo(19.3f, 17.2f); lineTo(21.5f, 18f)
            lineTo(19.3f, 18.8f); lineTo(18.5f, 21f); lineTo(17.7f, 18.8f)
            lineTo(15.5f, 18f); lineTo(17.7f, 17.2f); close()
        }
    }

    val BlurDrop: ImageVector by lazy {
        icon("BlurDrop") {
            moveTo(12f, 3f); curveTo(15.5f, 8f, 18.5f, 11f, 18.5f, 14.5f)
            curveTo(18.5f, 18.2f, 15.6f, 21f, 12f, 21f)
            curveTo(8.4f, 21f, 5.5f, 18.2f, 5.5f, 14.5f)
            curveTo(5.5f, 11f, 8.5f, 8f, 12f, 3f)
        }
    }

    val DistortWave: ImageVector by lazy {
        icon("DistortWave") {
            moveTo(3f, 9f); curveTo(6f, 5f, 9f, 13f, 12f, 9f); curveTo(15f, 5f, 18f, 13f, 21f, 9f)
            moveTo(3f, 15f); curveTo(6f, 11f, 9f, 19f, 12f, 15f); curveTo(15f, 11f, 18f, 19f, 21f, 15f)
        }
    }

    val NoiseGrain: ImageVector by lazy {
        icon("NoiseGrain") {
            moveTo(6f, 6f); lineTo(6.3f, 6f); moveTo(12f, 5f); lineTo(12.3f, 5f); moveTo(18f, 7f); lineTo(18.3f, 7f)
            moveTo(8f, 11f); lineTo(8.3f, 11f); moveTo(15f, 11f); lineTo(15.3f, 11f); moveTo(5f, 16f); lineTo(5.3f, 16f)
            moveTo(11f, 15f); lineTo(11.3f, 15f); moveTo(17f, 16f); lineTo(17.3f, 16f); moveTo(13f, 19f); lineTo(13.3f, 19f)
        }
    }

    val PixelateGrid: ImageVector by lazy {
        icon("PixelateGrid") {
            moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(12f, 4f); lineTo(12f, 20f)
            moveTo(4f, 12f); lineTo(20f, 12f)
        }
    }

    val RenderSun: ImageVector by lazy {
        icon("RenderSun") {
            moveTo(12f, 8f); curveTo(14.2f, 8f, 16f, 9.8f, 16f, 12f)
            curveTo(16f, 14.2f, 14.2f, 16f, 12f, 16f)
            curveTo(9.8f, 16f, 8f, 14.2f, 8f, 12f)
            curveTo(8f, 9.8f, 9.8f, 8f, 12f, 8f)
            moveTo(12f, 3f); lineTo(12f, 5f); moveTo(12f, 19f); lineTo(12f, 21f)
            moveTo(3f, 12f); lineTo(5f, 12f); moveTo(19f, 12f); lineTo(21f, 12f)
            moveTo(5.6f, 5.6f); lineTo(7.1f, 7.1f); moveTo(16.9f, 16.9f); lineTo(18.4f, 18.4f)
            moveTo(18.4f, 5.6f); lineTo(16.9f, 7.1f); moveTo(7.1f, 16.9f); lineTo(5.6f, 18.4f)
        }
    }

    val SharpenTriangle: ImageVector by lazy {
        icon("SharpenTriangle") {
            moveTo(12f, 4f); lineTo(20f, 19f); lineTo(4f, 19f); close()
            moveTo(12f, 9f); lineTo(16f, 17f); lineTo(8f, 17f); close()
        }
    }

    val StylizeBrush: ImageVector by lazy {
        icon("StylizeBrush") {
            moveTo(5f, 18f); curveTo(7f, 13f, 11f, 14f, 13f, 10f); curveTo(15f, 6f, 19f, 5f, 20f, 5f)
            moveTo(4f, 20f); lineTo(9f, 20f)
        }
    }

    val LiquifySwirl: ImageVector by lazy {
        icon("LiquifySwirl") {
            moveTo(12f, 12f)
            curveTo(14f, 12f, 14.5f, 9.5f, 12f, 9f)
            curveTo(8.5f, 8.5f, 7.5f, 13f, 10.5f, 15.5f)
            curveTo(14.5f, 18.5f, 19f, 14.5f, 18f, 9.5f)
            curveTo(17f, 5f, 10.5f, 4f, 6.5f, 7.5f)
        }
    }

    val OtherFilter: ImageVector by lazy {
        icon("OtherFilter") {
            moveTo(5f, 5f); lineTo(19f, 5f); lineTo(19f, 19f); lineTo(5f, 19f); close()
            moveTo(9f, 12f); lineTo(15f, 12f)
            moveTo(12f, 9f); lineTo(12f, 15f)
        }
    }

    val Lasso: ImageVector by lazy {
        icon("Lasso") {
            moveTo(12f, 4f); curveTo(17f, 4f, 20f, 7f, 20f, 10.5f)
            curveTo(20f, 14f, 16.5f, 16.5f, 12f, 16.5f)
            curveTo(7.5f, 16.5f, 4f, 14f, 4f, 10.5f)
            curveTo(4f, 7f, 7f, 4f, 12f, 4f)
            moveTo(9f, 16f); curveTo(8f, 18.5f, 9.5f, 20.5f, 12f, 20.5f)
        }
    }

    val MagicWand: ImageVector by lazy {
        icon("MagicWand") {
            moveTo(4f, 20f); lineTo(15f, 9f)
            moveTo(14f, 6f); lineTo(18f, 10f)
            moveTo(17f, 3f); lineTo(17f, 5f)
            moveTo(20f, 6f); lineTo(22f, 6f)
            moveTo(11f, 4f); lineTo(12f, 5f)
        }
    }

    val AutoAiPerson: ImageVector by lazy {
        icon("AutoAiPerson") {
            moveTo(12f, 5f); curveTo(13.8f, 5f, 15f, 6.2f, 15f, 8f)
            curveTo(15f, 9.8f, 13.8f, 11f, 12f, 11f)
            curveTo(10.2f, 11f, 9f, 9.8f, 9f, 8f)
            curveTo(9f, 6.2f, 10.2f, 5f, 12f, 5f)
            moveTo(6f, 19f); curveTo(6f, 15.5f, 8.7f, 13.5f, 12f, 13.5f)
            curveTo(15.3f, 13.5f, 18f, 15.5f, 18f, 19f)
        }
    }

    val FloodBucket: ImageVector by lazy {
        icon("FloodBucket") {
            moveTo(16f, 10f); lineTo(10f, 4f); lineTo(4f, 10f); lineTo(10f, 16f); close()
            moveTo(18f, 13f); curveTo(20f, 15.5f, 20f, 18.5f, 18f, 19.5f)
            curveTo(16f, 18.5f, 16f, 15.5f, 18f, 13f)
        }
    }

    val RepairPlus: ImageVector by lazy {
        icon("RepairPlus") {
            moveTo(12f, 4f); lineTo(12f, 20f)
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(12f, 3f); curveTo(17f, 3f, 21f, 7f, 21f, 12f)
            curveTo(21f, 17f, 17f, 21f, 12f, 21f)
            curveTo(7f, 21f, 3f, 17f, 3f, 12f)
            curveTo(3f, 7f, 7f, 3f, 12f, 3f)
        }
    }

    val FlipH: ImageVector by lazy {
        icon("FlipH") {
            moveTo(12f, 4f); lineTo(12f, 20f)
            moveTo(9f, 7f); lineTo(4f, 17f); lineTo(9f, 17f); close()
            moveTo(15f, 7f); lineTo(20f, 17f); lineTo(15f, 17f); close()
        }
    }

    val FlipV: ImageVector by lazy {
        icon("FlipV") {
            moveTo(4f, 12f); lineTo(20f, 12f)
            moveTo(7f, 9f); lineTo(17f, 4f); lineTo(17f, 9f); close()
            moveTo(7f, 15f); lineTo(17f, 20f); lineTo(17f, 15f); close()
        }
    }

    val RotateLeft: ImageVector by lazy {
        icon("RotateLeft") {
            moveTo(5f, 12f); curveTo(5f, 15.9f, 8.1f, 19f, 12f, 19f)
            curveTo(15.9f, 19f, 19f, 15.9f, 19f, 12f)
            curveTo(19f, 8.1f, 15.9f, 5f, 12f, 5f)
            curveTo(9.5f, 5f, 7.3f, 6.2f, 6f, 8.2f)
            moveTo(5.5f, 4.5f); lineTo(5.5f, 8.5f); lineTo(9.5f, 8.5f)
        }
    }

    val PagesIcon: ImageVector by lazy {
        icon("PagesIcon") {
            moveTo(6f, 4f); lineTo(15f, 4f); lineTo(15f, 17f); lineTo(6f, 17f); close()
            moveTo(15f, 7f); lineTo(19f, 7f); lineTo(19f, 20f); lineTo(9f, 20f); lineTo(9f, 17f)
        }
    }

    val FolderIcon: ImageVector by lazy {
        icon("FolderIcon") {
            moveTo(3f, 6f); lineTo(9f, 6f); lineTo(11f, 8f); lineTo(21f, 8f)
            lineTo(21f, 19f); lineTo(3f, 19f); close()
        }
    }

    val FileDoc: ImageVector by lazy {
        icon("FileDoc") {
            moveTo(6f, 3f); lineTo(14f, 3f); lineTo(18f, 7f); lineTo(18f, 21f); lineTo(6f, 21f); close()
            moveTo(14f, 3f); lineTo(14f, 7f); lineTo(18f, 7f)
        }
    }

    val SortBars: ImageVector by lazy {
        icon("SortBars") {
            moveTo(4f, 6f); lineTo(20f, 6f)
            moveTo(6f, 12f); lineTo(18f, 12f)
            moveTo(9f, 18f); lineTo(15f, 18f)
        }
    }

    val TextPathIcon: ImageVector by lazy {
        icon("TextPathIcon") {
            moveTo(5f, 6f); lineTo(19f, 6f)
            moveTo(12f, 6f); lineTo(12f, 15f)
            moveTo(4f, 19f); curveTo(8f, 14f, 16f, 14f, 20f, 19f)
        }
    }

    val UpperCaseTT: ImageVector by lazy {
        icon("UpperCaseTT") {
            moveTo(3f, 6f); lineTo(11f, 6f); moveTo(7f, 6f); lineTo(7f, 18f)
            moveTo(13f, 9f); lineTo(21f, 9f); moveTo(17f, 9f); lineTo(17f, 18f)
        }
    }

    val QuoteMark: ImageVector by lazy {
        icon("QuoteMark") {
            moveTo(6f, 8f); lineTo(10f, 8f); lineTo(10f, 13f); lineTo(7f, 17f)
            moveTo(14f, 8f); lineTo(18f, 8f); lineTo(18f, 13f); lineTo(15f, 17f)
        }
    }

    val AiAutoBrackets: ImageVector by lazy {
        icon("AiAutoBrackets") {
            // 4 corner scan brackets + person silhouette
            moveTo(3f, 7f); lineTo(3f, 3f); lineTo(7f, 3f)
            moveTo(17f, 3f); lineTo(21f, 3f); lineTo(21f, 7f)
            moveTo(3f, 17f); lineTo(3f, 21f); lineTo(7f, 21f)
            moveTo(17f, 21f); lineTo(21f, 21f); lineTo(21f, 17f)
            // Head & shoulders
            moveTo(12f, 6.5f); curveTo(13.6f, 6.5f, 14.8f, 7.6f, 14.8f, 9.2f)
            curveTo(14.8f, 10.8f, 13.6f, 12f, 12f, 12f)
            curveTo(10.4f, 12f, 9.2f, 10.8f, 9.2f, 9.2f)
            curveTo(9.2f, 7.6f, 10.4f, 6.5f, 12f, 6.5f)
            moveTo(7.2f, 18.2f); curveTo(7.2f, 15.2f, 9.3f, 13.6f, 12f, 13.6f)
            curveTo(14.7f, 13.6f, 16.8f, 15.2f, 16.8f, 18.2f)
        }
    }

    val AutoColorStar: ImageVector by lazy {
        filledIcon("AutoColorStar") {
            moveTo(12f, 2.5f)
            lineTo(14.7f, 8.6f); lineTo(21.2f, 9.2f)
            lineTo(16.2f, 13.6f); lineTo(17.7f, 20.1f)
            lineTo(12f, 16.6f); lineTo(6.3f, 20.1f)
            lineTo(7.8f, 13.6f); lineTo(2.8f, 9.2f)
            lineTo(9.3f, 8.6f); close()
        }
    }

    val MagicCircleStar: ImageVector by lazy {
        icon("MagicCircleStar") {
            // Outer circle
            moveTo(12f, 2.5f)
            curveTo(17.2f, 2.5f, 21.5f, 6.8f, 21.5f, 12f)
            curveTo(21.5f, 17.2f, 17.2f, 21.5f, 12f, 21.5f)
            curveTo(6.8f, 21.5f, 2.5f, 17.2f, 2.5f, 12f)
            curveTo(2.5f, 6.8f, 6.8f, 2.5f, 12f, 2.5f)
            // Inner 5-point star
            moveTo(12f, 6.2f)
            lineTo(13.6f, 10.0f); lineTo(17.6f, 10.3f)
            lineTo(14.5f, 12.9f); lineTo(15.5f, 16.9f)
            lineTo(12f, 14.7f); lineTo(8.5f, 16.9f)
            lineTo(9.5f, 12.9f); lineTo(6.4f, 10.3f)
            lineTo(10.4f, 10.0f); close()
        }
    }

    val ManualEraserBlock: ImageVector by lazy {
        filledIcon("ManualEraserBlock") {
            moveTo(16.24f, 3.56f); lineTo(21.19f, 8.51f)
            curveTo(21.97f, 9.29f, 21.97f, 10.55f, 21.19f, 11.33f)
            lineTo(12.71f, 19.82f); lineTo(19f, 19.82f); lineTo(19f, 21.5f); lineTo(6.2f, 21.5f)
            lineTo(2.81f, 18.11f)
            curveTo(2.03f, 17.33f, 2.03f, 16.07f, 2.81f, 15.29f)
            lineTo(13.41f, 4.69f)
            curveTo(14.19f, 3.91f, 15.46f, 3.91f, 16.24f, 3.56f); close()
        }
    }

    val RepairBrush: ImageVector by lazy {
        filledIcon("RepairBrush") {
            moveTo(7f, 14f)
            curveTo(5.34f, 14f, 4f, 15.34f, 4f, 17f)
            curveTo(4f, 18.31f, 2.84f, 19f, 2f, 19f)
            curveTo(2.92f, 20.22f, 4.49f, 21f, 6f, 21f)
            curveTo(8.21f, 21f, 10f, 19.21f, 10f, 17f)
            curveTo(10f, 15.34f, 8.66f, 14f, 7f, 14f); close()
            moveTo(20.71f, 4.63f); lineTo(19.37f, 3.29f)
            curveTo(18.98f, 2.9f, 18.35f, 2.9f, 17.96f, 3.29f)
            lineTo(9f, 12.25f); lineTo(11.75f, 15f); lineTo(20.71f, 6.04f)
            curveTo(21.1f, 5.65f, 21.1f, 5.02f, 20.71f, 4.63f); close()
        }
    }

    val SelectionDottedBox: ImageVector by lazy {
        icon("SelectionDottedBox") {
            // Dotted/dashed bounding square with corner markers
            moveTo(4f, 4f); lineTo(7f, 4f); moveTo(10.5f, 4f); lineTo(13.5f, 4f); moveTo(17f, 4f); lineTo(20f, 4f)
            moveTo(20f, 4f); lineTo(20f, 7f); moveTo(20f, 10.5f); lineTo(20f, 13.5f); moveTo(20f, 17f); lineTo(20f, 20f)
            moveTo(4f, 20f); lineTo(7f, 20f); moveTo(10.5f, 20f); lineTo(13.5f, 20f); moveTo(17f, 20f); lineTo(20f, 20f)
            moveTo(4f, 4f); lineTo(4f, 7f); moveTo(4f, 10.5f); lineTo(4f, 13.5f); moveTo(4f, 17f); lineTo(4f, 20f)
        }
    }

    private fun PathBuilder.circleOutline(cx: Float, cy: Float, r: Float) {
        val k = r * 0.55228f
        moveTo(cx, cy - r)
        curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
        curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
        curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
        curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
    }

    val FullSizeArrows: ImageVector by lazy {
        icon("FullSizeArrows") {
            // 4 outward diagonal corner arrows (PixelLab Reset Fit)
            moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f); moveTo(4f, 4f); lineTo(9.5f, 9.5f)
            moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f); moveTo(20f, 4f); lineTo(14.5f, 9.5f)
            moveTo(4f, 15f); lineTo(4f, 20f); lineTo(9f, 20f); moveTo(4f, 20f); lineTo(9.5f, 14.5f)
            moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f); moveTo(20f, 20f); lineTo(14.5f, 14.5f)
        }
    }

    val HistogramWave: ImageVector by lazy {
        icon("HistogramWave") {
            moveTo(3f, 19f); lineTo(21f, 19f)
            moveTo(4f, 18.5f)
            curveTo(6.5f, 18.5f, 7f, 10f, 9.2f, 10f)
            curveTo(11.2f, 10f, 11.8f, 15f, 13.5f, 15f)
            curveTo(15.2f, 15f, 16f, 6f, 18f, 6f)
            curveTo(19.5f, 6f, 20f, 14f, 20.5f, 18.5f)
        }
    }

    val Grip8Dots: ImageVector by lazy {
        filledIcon("Grip8Dots") {
            val cols = floatArrayOf(8.5f, 15.5f)
            val rows = floatArrayOf(4.5f, 9.5f, 14.5f, 19.5f)
            for (cy in rows) for (cx in cols) {
                moveTo(cx, cy - 1.4f)
                curveTo(cx + 0.8f, cy - 1.4f, cx + 1.4f, cy - 0.8f, cx + 1.4f, cy)
                curveTo(cx + 1.4f, cy + 0.8f, cx + 0.8f, cy + 1.4f, cx, cy + 1.4f)
                curveTo(cx - 0.8f, cy + 1.4f, cx - 1.4f, cy + 0.8f, cx - 1.4f, cy)
                curveTo(cx - 1.4f, cy - 0.8f, cx - 0.8f, cy - 1.4f, cx, cy - 1.4f)
                close()
            }
        }
    }

    val TrueEyedropper: ImageVector by lazy {
        icon("TrueEyedropper") {
            moveTo(19.8f, 4.2f); curveTo(20.9f, 5.3f, 20.9f, 7.1f, 19.8f, 8.2f)
            lineTo(17.5f, 10.5f); lineTo(13.5f, 6.5f); lineTo(15.8f, 4.2f)
            curveTo(16.9f, 3.1f, 18.7f, 3.1f, 19.8f, 4.2f)
            moveTo(12.2f, 5.2f); lineTo(18.8f, 11.8f)
            moveTo(15.2f, 8.8f); lineTo(7.4f, 16.6f); lineTo(4.2f, 19.8f)
            lineTo(4.2f, 16.6f); lineTo(12f, 8.8f)
        }
    }

    val SoftBlurCircle: ImageVector by lazy {
        icon("SoftBlurCircle") {
            circleOutline(12f, 12f, 4f)
            circleOutline(12f, 12f, 7.2f)
            circleOutline(12f, 12f, 9.8f)
        }
    }

    val VectorPenNodes: ImageVector by lazy {
        icon("VectorPenNodes") {
            // Pen nib + Bezier node anchor points & handles
            moveTo(4f, 17f); curveTo(7f, 7f, 17f, 7f, 20f, 17f)
            moveTo(5.5f, 7f); lineTo(18.5f, 7f)
            moveTo(10.2f, 5.2f); lineTo(13.8f, 5.2f); lineTo(13.8f, 8.8f); lineTo(10.2f, 8.8f); close()
            circleOutline(4f, 17f, 1.8f)
            circleOutline(20f, 17f, 1.8f)
        }
    }

    val VecColorPalette: ImageVector by lazy {
        icon("VecColorPalette") {
            circleOutline(9f, 9f, 4.5f)
            circleOutline(15f, 9f, 4.5f)
            circleOutline(12f, 14.5f, 4.5f)
        }
    }

    val VecLogoBw: ImageVector by lazy {
        icon("VecLogoBw") {
            moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(4f, 20f); lineTo(20f, 4f)
            circleOutline(8.5f, 8.5f, 2.2f)
        }
    }

    val VecLineArt: ImageVector by lazy {
        icon("VecLineArt") {
            moveTo(17.5f, 3.5f); lineTo(20.5f, 6.5f); lineTo(9f, 18f); lineTo(4.5f, 19.5f); lineTo(6f, 15f); close()
            moveTo(14.5f, 6.5f); lineTo(17.5f, 9.5f)
            moveTo(12f, 19.5f); curveTo(15f, 17f, 17.5f, 20.5f, 20.5f, 18f)
        }
    }

    // === 11 UNIQUE FILTER CATEGORY ICONS ===
    private val CatArt2d3d by lazy { icon("CatArt2d3d") { moveTo(12f, 3f); lineTo(20f, 7.5f); lineTo(20f, 16.5f); lineTo(12f, 21f); lineTo(4f, 16.5f); lineTo(4f, 7.5f); close(); moveTo(12f, 3f); lineTo(12f, 12f); lineTo(20f, 16.5f); moveTo(12f, 12f); lineTo(4f, 16.5f) } }

    // === 10 UNIQUE ART / 2D-3D / CARTOON / ANIME SUB-FILTER ICONS ===
    private val FltCartoon by lazy { icon("FltCartoon") { moveTo(5f, 5f); lineTo(19f, 5f); curveTo(20.5f, 5f, 21f, 6f, 21f, 7.5f); lineTo(21f, 15f); curveTo(21f, 16.5f, 20f, 17f, 18.5f, 17f); lineTo(11f, 17f); lineTo(7f, 20.5f); lineTo(7.8f, 17f); lineTo(5f, 17f); curveTo(3.8f, 17f, 3f, 16f, 3f, 14.8f); lineTo(3f, 7.5f); curveTo(3f, 6f, 3.8f, 5f, 5f, 5f); circleOutline(9f, 11f, 1.1f); circleOutline(15f, 11f, 1.1f) } }
    private val FltAnime by lazy { icon("FltAnime") { moveTo(3.5f, 12f); curveTo(7f, 7.5f, 17f, 7.5f, 20.5f, 12f); curveTo(17f, 16.5f, 7f, 16.5f, 3.5f, 12f); circleOutline(12f, 12f, 3.2f); moveTo(13.2f, 10.6f); lineTo(13.6f, 10.6f); moveTo(6f, 5.5f); lineTo(8f, 7.5f); moveTo(18f, 5.5f); lineTo(16f, 7.5f) } }
    private val FltFlat2d by lazy { icon("FltFlat2d") { moveTo(4f, 6f); lineTo(15f, 6f); lineTo(15f, 15f); lineTo(4f, 15f); close(); moveTo(9f, 9f); lineTo(20f, 9f); lineTo(20f, 18f); lineTo(9f, 18f); close() } }
    private val FltStyle3d by lazy { icon("FltStyle3d") { moveTo(12f, 3f); lineTo(19.5f, 7f); lineTo(19.5f, 15f); lineTo(12f, 19.5f); lineTo(4.5f, 15f); lineTo(4.5f, 7f); close(); moveTo(4.5f, 7f); lineTo(12f, 11.2f); lineTo(19.5f, 7f); moveTo(12f, 11.2f); lineTo(12f, 19.5f) } }
    private val FltComic by lazy { icon("FltComic") { moveTo(12f, 3f); lineTo(14.5f, 7.5f); lineTo(19.5f, 5.5f); lineTo(17.5f, 10.5f); lineTo(21.5f, 13.5f); lineTo(16.5f, 15f); lineTo(17.5f, 20f); lineTo(12f, 17.5f); lineTo(7.5f, 20.5f); lineTo(8f, 15f); lineTo(3f, 13.5f); lineTo(7f, 10f); lineTo(5f, 5f); lineTo(10f, 7.5f); close() } }
    private val FltPencilSketch by lazy { icon("FltPencilSketch") { moveTo(16.5f, 3.5f); lineTo(20.5f, 7.5f); lineTo(8.5f, 19.5f); lineTo(3.5f, 20.5f); lineTo(4.5f, 15.5f); close(); moveTo(14f, 6f); lineTo(18f, 10f); moveTo(5f, 15.5f); lineTo(8.5f, 19f) } }
    private val FltWatercolor by lazy { icon("FltWatercolor") { moveTo(12f, 3.5f); curveTo(16.5f, 7.5f, 19f, 11f, 19f, 14.5f); curveTo(19f, 18.2f, 15.9f, 20.8f, 12f, 20.8f); curveTo(8.1f, 20.8f, 5f, 18.2f, 5f, 14.5f); curveTo(5f, 11f, 7.5f, 7.5f, 12f, 3.5f); moveTo(9f, 15f); curveTo(10.5f, 17f, 13.5f, 17f, 15f, 15f) } }
    private val FltNeonGlow by lazy { icon("FltNeonGlow") { moveTo(13f, 3f); lineTo(6f, 13f); lineTo(11.5f, 13f); lineTo(10.5f, 21f); lineTo(18f, 11f); lineTo(12.5f, 11f); close() } }
    private val FltPixelArt by lazy { icon("FltPixelArt") { moveTo(4f, 4f); lineTo(9.3f, 4f); lineTo(9.3f, 9.3f); lineTo(4f, 9.3f); close(); moveTo(14.7f, 4f); lineTo(20f, 4f); lineTo(20f, 9.3f); lineTo(14.7f, 9.3f); close(); moveTo(9.3f, 9.3f); lineTo(14.7f, 9.3f); lineTo(14.7f, 14.7f); lineTo(9.3f, 14.7f); close(); moveTo(4f, 14.7f); lineTo(9.3f, 14.7f); lineTo(9.3f, 20f); lineTo(4f, 20f); close(); moveTo(14.7f, 14.7f); lineTo(20f, 14.7f); lineTo(20f, 20f); lineTo(14.7f, 20f); close() } }
    private val FltDuotone by lazy { icon("FltDuotone") { circleOutline(12f, 12f, 8.5f); moveTo(12f, 3.5f); lineTo(12f, 20.5f); moveTo(12f, 7f); lineTo(18.5f, 7f); moveTo(12f, 12f); lineTo(20.5f, 12f); moveTo(12f, 17f); lineTo(18.5f, 17f) } }

    // === 10 CLASSIC FILTER CATEGORY ICONS ===
    private val CatBlur by lazy { icon("CatBlur") { moveTo(12f, 3.5f); curveTo(16.5f, 9f, 18f, 12f, 18f, 14.8f); curveTo(18f, 18.2f, 15.3f, 20.5f, 12f, 20.5f); curveTo(8.7f, 20.5f, 6f, 18.2f, 6f, 14.8f); curveTo(6f, 12f, 7.5f, 9f, 12f, 3.5f); circleOutline(12f, 14.5f, 3.2f) } }
    private val CatBlurGallery by lazy { icon("CatBlurGallery") { circleOutline(12f, 12f, 9f); moveTo(12f, 3f); lineTo(14.5f, 9.5f); moveTo(21f, 12f); lineTo(14.5f, 14.5f); moveTo(12f, 21f); lineTo(9.5f, 14.5f); moveTo(3f, 12f); lineTo(9.5f, 9.5f) } }
    private val CatDistort by lazy { icon("CatDistort") { moveTo(4f, 5f); curveTo(9f, 8f, 15f, 2f, 20f, 5f); moveTo(4f, 12f); curveTo(9f, 15f, 15f, 9f, 20f, 12f); moveTo(4f, 19f); curveTo(9f, 22f, 15f, 16f, 20f, 19f); moveTo(5f, 4f); curveTo(7f, 10f, 3f, 15f, 5f, 20f); moveTo(19f, 4f); curveTo(17f, 10f, 21f, 15f, 19f, 20f) } }
    private val CatNoise by lazy { icon("CatNoise") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(7.5f, 7.5f); lineTo(8.2f, 8.2f); moveTo(14f, 7f); lineTo(14.7f, 7.7f); moveTo(10.5f, 11.5f); lineTo(11.3f, 12.3f); moveTo(16f, 13f); lineTo(16.7f, 13.7f); moveTo(7.5f, 15.5f); lineTo(8.2f, 16.2f); moveTo(13f, 16.5f); lineTo(13.8f, 17.3f) } }
    private val CatPixelate by lazy { icon("CatPixelate") { moveTo(4f, 4f); lineTo(11f, 4f); lineTo(11f, 11f); lineTo(4f, 11f); close(); moveTo(13f, 4f); lineTo(20f, 4f); lineTo(20f, 11f); lineTo(13f, 11f); close(); moveTo(4f, 13f); lineTo(11f, 13f); lineTo(11f, 20f); lineTo(4f, 20f); close(); moveTo(13f, 13f); lineTo(17f, 13f); lineTo(17f, 17f); lineTo(13f, 17f); close() } }
    private val CatRender by lazy { icon("CatRender") { circleOutline(12f, 12f, 3.5f); moveTo(12f, 2.5f); lineTo(12f, 6f); moveTo(12f, 18f); lineTo(12f, 21.5f); moveTo(2.5f, 12f); lineTo(6f, 12f); moveTo(18f, 12f); lineTo(21.5f, 12f); moveTo(5.3f, 5.3f); lineTo(7.8f, 7.8f); moveTo(16.2f, 16.2f); lineTo(18.7f, 18.7f); moveTo(18.7f, 5.3f); lineTo(16.2f, 7.8f); moveTo(7.8f, 16.2f); lineTo(5.3f, 18.7f) } }
    private val CatSharpen by lazy { icon("CatSharpen") { moveTo(12f, 3.5f); lineTo(20.5f, 19.5f); lineTo(3.5f, 19.5f); close(); moveTo(12f, 8f); lineTo(12f, 16f) } }
    private val CatStylize by lazy { icon("CatStylize") { moveTo(4f, 19f); curveTo(7f, 14f, 11f, 13f, 19f, 5f); moveTo(15f, 3f); lineTo(16f, 5f); lineTo(18f, 6f); lineTo(16f, 7f); lineTo(15f, 9f); lineTo(14f, 7f); lineTo(12f, 6f); lineTo(14f, 5f); close() } }
    private val CatLiquify by lazy { icon("CatLiquify") { moveTo(12f, 12f); curveTo(14.5f, 12f, 15.5f, 9f, 13f, 7.5f); curveTo(9.5f, 5.5f, 6f, 9f, 7f, 13.5f); curveTo(8.5f, 18.5f, 16f, 19.5f, 19.5f, 14f); moveTo(16.5f, 14f); lineTo(19.5f, 14f); lineTo(19.5f, 17f) } }
    private val CatOther by lazy { icon("CatOther") { moveTo(4f, 7f); lineTo(20f, 7f); moveTo(8f, 5f); lineTo(8f, 9f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(16f, 10f); lineTo(16f, 14f); moveTo(4f, 17f); lineTo(20f, 17f); moveTo(11f, 15f); lineTo(11f, 19f) } }

    // === 14 UNIQUE BLUR & BLUR GALLERY SUB-FILTER ICONS ===
    private val FltAverage by lazy { icon("FltAverage") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(7.5f, 10f); curveTo(9.5f, 8.5f, 11.5f, 11.5f, 13.5f, 10f); curveTo(14.8f, 9f, 16f, 9.5f, 16.5f, 10f); moveTo(7.5f, 14.5f); curveTo(9.5f, 13f, 11.5f, 16f, 13.5f, 14.5f); curveTo(14.8f, 13.5f, 16f, 14f, 16.5f, 14.5f) } }
    private val FltBlurDrop by lazy { icon("FltBlurDrop") { moveTo(12f, 3.5f); curveTo(16f, 9.5f, 17.5f, 12.5f, 17.5f, 15f); curveTo(17.5f, 18.3f, 15f, 20.5f, 12f, 20.5f); curveTo(9f, 20.5f, 6.5f, 18.3f, 6.5f, 15f); curveTo(6.5f, 12.5f, 8f, 9.5f, 12f, 3.5f) } }
    private val FltBlurMore by lazy { icon("FltBlurMore") { moveTo(9f, 4f); curveTo(12f, 8.5f, 13f, 11f, 13f, 13.2f); curveTo(13f, 15.8f, 11.2f, 17.5f, 9f, 17.5f); curveTo(6.8f, 17.5f, 5f, 15.8f, 5f, 13.2f); curveTo(5f, 11f, 6f, 8.5f, 9f, 4f); moveTo(15.5f, 7.5f); curveTo(18f, 11.5f, 19f, 13.5f, 19f, 15.5f); curveTo(19f, 18f, 17.3f, 19.8f, 15.5f, 19.8f); curveTo(13.7f, 19.8f, 12f, 18f, 12f, 15.5f) } }
    private val FltBoxBlur by lazy { icon("FltBoxBlur") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(8.5f, 8.5f); lineTo(15.5f, 8.5f); lineTo(15.5f, 15.5f); lineTo(8.5f, 15.5f); close() } }
    private val FltGaussian by lazy { icon("FltGaussian") { moveTo(3f, 18f); curveTo(7f, 18f, 8.5f, 5f, 12f, 5f); curveTo(15.5f, 5f, 17f, 18f, 21f, 18f); moveTo(3f, 18f); lineTo(21f, 18f) } }
    private val FltLensBlur by lazy { icon("FltLensBlur") { moveTo(12f, 3f); lineTo(19.5f, 7.5f); lineTo(19.5f, 16.5f); lineTo(12f, 21f); lineTo(4.5f, 16.5f); lineTo(4.5f, 7.5f); close(); circleOutline(12f, 12f, 2.8f); circleOutline(15.5f, 8.5f, 1.1f) } }
    private val FltMotionBlur by lazy { icon("FltMotionBlur") { circleOutline(16f, 12f, 4.5f); moveTo(3f, 8.5f); lineTo(10f, 8.5f); moveTo(2f, 12f); lineTo(9f, 12f); moveTo(3f, 15.5f); lineTo(10f, 15.5f) } }
    private val FltRadialBlur by lazy { icon("FltRadialBlur") { circleOutline(12f, 12f, 2f); moveTo(12f, 3f); curveTo(15f, 6f, 15f, 8f, 13.5f, 10f); moveTo(21f, 12f); curveTo(18f, 15f, 16f, 15f, 14f, 13.5f); moveTo(12f, 21f); curveTo(9f, 18f, 9f, 16f, 10.5f, 14f); moveTo(3f, 12f); curveTo(6f, 9f, 8f, 9f, 10f, 10.5f) } }
    private val FltShapeBlur by lazy { icon("FltShapeBlur") { moveTo(12f, 3.5f); lineTo(14.6f, 9f); lineTo(20.5f, 9.8f); lineTo(16.2f, 14f); lineTo(17.2f, 20f); lineTo(12f, 17.1f); lineTo(6.8f, 20f); lineTo(7.8f, 14f); lineTo(3.5f, 9.8f); lineTo(9.4f, 9f); close() } }
    private val FltSmartBlur by lazy { icon("FltSmartBlur") { moveTo(12f, 3.5f); lineTo(12f, 20.5f); moveTo(4.5f, 6.5f); lineTo(10f, 6.5f); moveTo(4.5f, 12f); lineTo(10f, 12f); moveTo(4.5f, 17.5f); lineTo(10f, 17.5f); circleOutline(16.5f, 9f, 1.5f); circleOutline(16.5f, 15f, 1.5f) } }
    private val FltSurfaceBlur by lazy { icon("FltSurfaceBlur") { moveTo(4f, 16f); lineTo(4f, 6f); lineTo(11f, 6f); curveTo(13f, 13f, 16f, 16f, 20f, 15f); moveTo(4f, 19f); curveTo(10f, 19f, 15f, 18f, 20f, 19f) } }
    private val FltFieldBlur by lazy { icon("FltFieldBlur") { moveTo(12f, 4f); curveTo(14.8f, 4f, 16.5f, 6.2f, 16.5f, 8.8f); curveTo(16.5f, 12.2f, 12f, 16f, 12f, 16f); curveTo(12f, 16f, 7.5f, 12.2f, 7.5f, 8.8f); curveTo(7.5f, 6.2f, 9.2f, 4f, 12f, 4f); circleOutline(12f, 8.8f, 1.6f); moveTo(4f, 19.5f); lineTo(20f, 19.5f) } }
    private val FltIrisBlur by lazy { icon("FltIrisBlur") { moveTo(12f, 6f); curveTo(17.5f, 6f, 21f, 8.8f, 21f, 12f); curveTo(21f, 15.2f, 17.5f, 18f, 12f, 18f); curveTo(6.5f, 18f, 3f, 15.2f, 3f, 12f); curveTo(3f, 8.8f, 6.5f, 6f, 12f, 6f); circleOutline(12f, 12f, 1.6f); circleOutline(12f, 6f, 1.1f); circleOutline(12f, 18f, 1.1f) } }
    private val FltTiltShift by lazy { icon("FltTiltShift") { moveTo(3f, 8.5f); lineTo(21f, 8.5f); moveTo(3f, 15.5f); lineTo(21f, 15.5f); moveTo(12f, 6f); lineTo(12f, 3f); moveTo(9.8f, 4.8f); lineTo(12f, 2.8f); lineTo(14.2f, 4.8f); moveTo(12f, 18f); lineTo(12f, 21f); moveTo(9.8f, 19.2f); lineTo(12f, 21.2f); lineTo(14.2f, 19.2f) } }

    // === DISTORT (7 UNIQUE) ===
    private val FltPinch by lazy { icon("FltPinch") { moveTo(3f, 12f); lineTo(9.5f, 12f); moveTo(7f, 9f); lineTo(10f, 12f); lineTo(7f, 15f); moveTo(21f, 12f); lineTo(14.5f, 12f); moveTo(17f, 9f); lineTo(14f, 12f); lineTo(17f, 15f) } }
    private val FltSpherize by lazy { icon("FltSpherize") { circleOutline(12f, 12f, 8.5f); moveTo(12f, 3.5f); curveTo(16f, 7f, 16f, 17f, 12f, 20.5f); moveTo(12f, 3.5f); curveTo(8f, 7f, 8f, 17f, 12f, 20.5f); moveTo(3.5f, 12f); lineTo(20.5f, 12f) } }
    private val FltTwirl by lazy { icon("FltTwirl") { circleOutline(12f, 12f, 2f); moveTo(12f, 3f); curveTo(18f, 3f, 20f, 10f, 14f, 12f); moveTo(21f, 12f); curveTo(21f, 18f, 14f, 20f, 12f, 14f); moveTo(12f, 21f); curveTo(6f, 21f, 4f, 14f, 10f, 12f) } }
    private val FltWave by lazy { icon("FltWave") { moveTo(3f, 8f); curveTo(6f, 4f, 9f, 4f, 12f, 8f); curveTo(15f, 12f, 18f, 12f, 21f, 8f); moveTo(3f, 16f); curveTo(6f, 12f, 9f, 12f, 12f, 16f); curveTo(15f, 20f, 18f, 20f, 21f, 16f) } }
    private val FltRipple by lazy { icon("FltRipple") { circleOutline(12f, 12f, 2.5f); circleOutline(12f, 12f, 5.8f); circleOutline(12f, 12f, 9f) } }
    private val FltShear by lazy { icon("FltShear") { moveTo(7f, 5f); lineTo(20f, 5f); lineTo(17f, 19f); lineTo(4f, 19f); close() } }
    private val FltPolarCoords by lazy { icon("FltPolarCoords") { circleOutline(12f, 12f, 8.5f); moveTo(12f, 12f); lineTo(18f, 6f); moveTo(12f, 12f); lineTo(12f, 3.5f); moveTo(12f, 12f); lineTo(5f, 16f) } }

    // === NOISE (5 UNIQUE) ===
    private val FltAddNoise by lazy { icon("FltAddNoise") { moveTo(15f, 5f); lineTo(20f, 5f); moveTo(17.5f, 2.5f); lineTo(17.5f, 7.5f); circleOutline(7f, 8f, 1.2f); circleOutline(11f, 14f, 1.2f); circleOutline(6f, 17f, 1.2f); circleOutline(16f, 17f, 1.2f) } }
    private val FltDespeckle by lazy { icon("FltDespeckle") { moveTo(5f, 19f); lineTo(14f, 10f); moveTo(16f, 4f); lineTo(17f, 6.5f); lineTo(19.5f, 7.5f); lineTo(17f, 8.5f); lineTo(16f, 11f); lineTo(15f, 8.5f); lineTo(12.5f, 7.5f); lineTo(15f, 6.5f); close() } }
    private val FltDustScratches by lazy { icon("FltDustScratches") { moveTo(4f, 18f); lineTo(18f, 4f); moveTo(11f, 19f); lineTo(19f, 11f); circleOutline(6.5f, 7.5f, 1.2f); circleOutline(17f, 18f, 1.2f) } }
    private val FltMedian by lazy { icon("FltMedian") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(9.3f, 4f); lineTo(9.3f, 20f); moveTo(14.7f, 4f); lineTo(14.7f, 20f); moveTo(4f, 9.3f); lineTo(20f, 9.3f); moveTo(4f, 14.7f); lineTo(20f, 14.7f); circleOutline(12f, 12f, 1.2f) } }
    private val FltReduceNoise by lazy { icon("FltReduceNoise") { moveTo(12f, 4f); lineTo(12f, 20f); circleOutline(6.5f, 8f, 1.1f); circleOutline(8f, 13f, 1.1f); circleOutline(6f, 17f, 1.1f); moveTo(15f, 9f); curveTo(17f, 7.5f, 18.5f, 10.5f, 20.5f, 9f); moveTo(15f, 15f); curveTo(17f, 13.5f, 18.5f, 16.5f, 20.5f, 15f) } }

    // === PIXELATE (5 UNIQUE) ===
    private val FltMosaic by lazy { icon("FltMosaic") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(12f, 4f); lineTo(12f, 20f); moveTo(4f, 12f); lineTo(20f, 12f) } }
    private val FltCrystallize by lazy { icon("FltCrystallize") { moveTo(12f, 3f); lineTo(19.5f, 9f); lineTo(16.5f, 19.5f); lineTo(7.5f, 19.5f); lineTo(4.5f, 9f); close(); moveTo(12f, 3f); lineTo(12f, 12f); lineTo(19.5f, 9f); moveTo(12f, 12f); lineTo(4.5f, 9f); moveTo(12f, 12f); lineTo(16.5f, 19.5f) } }
    private val FltHalftone by lazy { icon("FltHalftone") { circleOutline(6.5f, 7f, 2.2f); circleOutline(13.5f, 7f, 1.6f); circleOutline(19f, 7f, 1f); circleOutline(6.5f, 13.5f, 1.6f); circleOutline(13.5f, 13.5f, 2.2f); circleOutline(19f, 13.5f, 1.2f); circleOutline(6.5f, 19f, 1f); circleOutline(13.5f, 19f, 1.6f) } }
    private val FltFacet by lazy { icon("FltFacet") { moveTo(12f, 3.5f); lineTo(20f, 11f); lineTo(12f, 20.5f); lineTo(4f, 11f); close(); moveTo(4f, 11f); lineTo(20f, 11f); moveTo(12f, 3.5f); lineTo(12f, 20.5f) } }
    private val FltPointillize by lazy { icon("FltPointillize") { circleOutline(7f, 6f, 1.3f); circleOutline(13f, 5.5f, 1.3f); circleOutline(18f, 9f, 1.3f); circleOutline(10f, 11.5f, 1.3f); circleOutline(15f, 14f, 1.3f); circleOutline(6f, 14.5f, 1.3f); circleOutline(10f, 18.5f, 1.3f); circleOutline(17.5f, 18f, 1.3f) } }

    // === RENDER (5 UNIQUE) ===
    private val FltClouds by lazy { icon("FltClouds") { moveTo(7.5f, 18f); lineTo(17f, 18f); curveTo(19.8f, 18f, 21f, 15.8f, 20.5f, 13.8f); curveTo(20f, 11.8f, 18f, 11f, 16.5f, 11.2f); curveTo(16f, 8f, 13.2f, 6.2f, 10.5f, 7f); curveTo(8.2f, 7.6f, 7f, 9.6f, 7f, 11.5f); curveTo(4.8f, 11.8f, 3.5f, 13.5f, 3.8f, 15.5f); curveTo(4.1f, 17.2f, 5.6f, 18f, 7.5f, 18f) } }
    private val FltDiffClouds by lazy { icon("FltDiffClouds") { moveTo(6f, 17.5f); lineTo(14.5f, 17.5f); curveTo(17f, 17.5f, 18f, 14.5f, 16f, 13f); curveTo(15.5f, 10f, 12f, 8.5f, 9.5f, 10f); curveTo(6.5f, 10f, 4f, 12.5f, 4f, 15f); curveTo(4f, 16.8f, 5f, 17.5f, 6f, 17.5f); moveTo(12.5f, 6.5f); curveTo(15f, 5f, 18.5f, 6f, 19.5f, 9f); curveTo(21f, 9.5f, 21.5f, 12f, 20f, 13.5f) } }
    private val FltFibers by lazy { icon("FltFibers") { moveTo(5f, 4f); curveTo(6.5f, 9f, 4f, 15f, 5.5f, 20f); moveTo(9.5f, 4f); curveTo(11f, 10f, 8.5f, 15f, 10f, 20f); moveTo(14f, 4f); curveTo(15.5f, 9f, 13f, 14f, 14.5f, 20f); moveTo(18.5f, 4f); curveTo(20f, 10f, 17.5f, 15f, 19f, 20f) } }
    private val FltLensFlare by lazy { icon("FltLensFlare") { circleOutline(7.5f, 7.5f, 3f); circleOutline(14f, 14f, 2f); circleOutline(18.5f, 18.5f, 1.2f); moveTo(7.5f, 2.5f); lineTo(7.5f, 12.5f); moveTo(2.5f, 7.5f); lineTo(12.5f, 7.5f) } }
    private val FltLightingFx by lazy { icon("FltLightingFx") { moveTo(9f, 4f); lineTo(15f, 4f); lineTo(19f, 20f); lineTo(5f, 20f); close(); circleOutline(12f, 14f, 2.5f) } }

    // === SHARPEN (5 UNIQUE) ===
    private val FltSharpen by lazy { icon("FltSharpen") { moveTo(12f, 3.5f); lineTo(19.5f, 12f); lineTo(12f, 20.5f); lineTo(4.5f, 12f); close() } }
    private val FltSharpenEdges by lazy { icon("FltSharpenEdges") { moveTo(12f, 3.5f); lineTo(20f, 19f); lineTo(4f, 19f); close(); moveTo(12f, 7.5f); lineTo(16.5f, 16.5f); lineTo(7.5f, 16.5f); close() } }
    private val FltSharpenMore by lazy { icon("FltSharpenMore") { moveTo(6f, 16f); lineTo(12f, 8f); lineTo(18f, 16f); moveTo(6f, 11f); lineTo(12f, 3.5f); lineTo(18f, 11f) } }
    private val FltUnsharpMask by lazy { icon("FltUnsharpMask") { moveTo(12f, 4f); lineTo(12f, 20f); moveTo(12f, 4f); curveTo(7f, 4f, 4f, 7.5f, 4f, 12f); curveTo(4f, 16.5f, 7f, 20f, 12f, 20f); moveTo(12f, 7.5f); lineTo(19f, 12f); lineTo(12f, 16.5f) } }
    private val FltSmartSharpen by lazy { icon("FltSmartSharpen") { moveTo(12f, 3.5f); lineTo(19f, 12f); lineTo(12f, 20.5f); lineTo(5f, 12f); close(); moveTo(9f, 12f); lineTo(15f, 12f); moveTo(12f, 9f); lineTo(12f, 15f) } }

    // === STYLIZE (7 UNIQUE) ===
    private val FltDiffuse by lazy { icon("FltDiffuse") { moveTo(4f, 6f); lineTo(11f, 6f); lineTo(11f, 18f); lineTo(4f, 18f); close(); circleOutline(15f, 7.5f, 1f); circleOutline(18.5f, 10f, 1f); circleOutline(15f, 13.5f, 1f); circleOutline(19f, 16.5f, 1f) } }
    private val FltEmboss by lazy { icon("FltEmboss") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(7.5f, 7.5f); lineTo(16.5f, 7.5f); lineTo(16.5f, 16.5f); lineTo(7.5f, 16.5f); close(); moveTo(4f, 4f); lineTo(7.5f, 7.5f); moveTo(20f, 4f); lineTo(16.5f, 7.5f); moveTo(20f, 20f); lineTo(16.5f, 16.5f); moveTo(4f, 20f); lineTo(7.5f, 16.5f) } }
    private val FltFindEdges by lazy { icon("FltFindEdges") { moveTo(5f, 18f); lineTo(8.5f, 7f); lineTo(13f, 13f); lineTo(16.5f, 5.5f); lineTo(19.5f, 18f); close() } }
    private val FltOilPaint by lazy { icon("FltOilPaint") { moveTo(4f, 16f); curveTo(6f, 10f, 10f, 9f, 12f, 13f); curveTo(14f, 17f, 18f, 15f, 20f, 8f); moveTo(5f, 8f); curveTo(8f, 5f, 12f, 6f, 14f, 9f) } }
    private val FltSolarize by lazy { icon("FltSolarize") { circleOutline(12f, 12f, 8f); moveTo(12f, 4f); lineTo(12f, 20f); moveTo(12f, 8f); lineTo(17.5f, 8f); moveTo(12f, 12f); lineTo(19.5f, 12f); moveTo(12f, 16f); lineTo(17.5f, 16f) } }
    private val FltWind by lazy { icon("FltWind") { moveTo(3f, 8f); lineTo(16f, 8f); curveTo(18f, 8f, 19f, 6f, 17f, 5f); moveTo(3f, 12.5f); lineTo(19.5f, 12.5f); curveTo(21.5f, 12.5f, 21.5f, 15.5f, 19f, 15.5f); moveTo(3f, 17f); lineTo(13f, 17f) } }
    private val FltTiles by lazy { icon("FltTiles") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(4f, 9.5f); lineTo(20f, 9.5f); moveTo(4f, 15f); lineTo(20f, 15f); moveTo(10f, 4f); lineTo(10f, 9.5f); moveTo(15f, 9.5f); lineTo(15f, 15f); moveTo(9f, 15f); lineTo(9f, 20f) } }

    // === LIQUIFY (4 UNIQUE) ===
    private val FltLiqPush by lazy { icon("FltLiqPush") { moveTo(4f, 12f); lineTo(17f, 12f); moveTo(12.5f, 7.5f); lineTo(17.5f, 12f); lineTo(12.5f, 16.5f); moveTo(20f, 6f); curveTo(18.5f, 10f, 18.5f, 14f, 20f, 18f) } }
    private val FltLiqBloat by lazy { icon("FltLiqBloat") { circleOutline(12f, 12f, 4f); moveTo(12f, 6f); lineTo(12f, 3f); moveTo(12f, 18f); lineTo(12f, 21f); moveTo(6f, 12f); lineTo(3f, 12f); moveTo(18f, 12f); lineTo(21f, 12f) } }
    private val FltLiqPucker by lazy { icon("FltLiqPucker") { circleOutline(12f, 12f, 8.5f); moveTo(12f, 3.5f); lineTo(12f, 9f); moveTo(12f, 20.5f); lineTo(12f, 15f); moveTo(3.5f, 12f); lineTo(9f, 12f); moveTo(20.5f, 12f); lineTo(15f, 12f); circleOutline(12f, 12f, 1.4f) } }
    private val FltLiqTwirl by lazy { icon("FltLiqTwirl") { moveTo(12f, 12f); curveTo(14f, 12f, 15f, 10f, 13.5f, 8.5f); curveTo(11f, 6.5f, 8f, 8.5f, 8.5f, 12f); curveTo(9f, 16.5f, 14.5f, 18f, 18f, 14.5f); moveTo(15.5f, 14.5f); lineTo(18.2f, 14.5f); lineTo(18.2f, 17.2f) } }

    // === OTHER (4 UNIQUE) ===
    private val FltHighPass by lazy { icon("FltHighPass") { moveTo(4f, 19f); lineTo(20f, 19f); moveTo(4f, 16f); lineTo(10f, 16f); lineTo(12f, 6f); lineTo(20f, 6f) } }
    private val FltMinimum by lazy { icon("FltMinimum") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(9f, 9f); lineTo(15f, 9f); lineTo(15f, 15f); lineTo(9f, 15f); close(); moveTo(4f, 4f); lineTo(8.5f, 8.5f); moveTo(20f, 20f); lineTo(15.5f, 15.5f) } }
    private val FltMaximum by lazy { icon("FltMaximum") { moveTo(8.5f, 8.5f); lineTo(15.5f, 8.5f); lineTo(15.5f, 15.5f); lineTo(8.5f, 15.5f); close(); moveTo(4f, 7f); lineTo(4f, 4f); lineTo(7f, 4f); moveTo(17f, 4f); lineTo(20f, 4f); lineTo(20f, 7f); moveTo(4f, 17f); lineTo(4f, 20f); lineTo(7f, 20f); moveTo(17f, 20f); lineTo(20f, 20f); lineTo(20f, 17f) } }
    private val FltOffset by lazy { icon("FltOffset") { moveTo(4f, 12f); lineTo(20f, 12f); moveTo(12f, 4f); lineTo(12f, 20f); moveTo(10f, 6f); lineTo(12f, 4f); lineTo(14f, 6f); moveTo(10f, 18f); lineTo(12f, 20f); lineTo(14f, 18f); moveTo(6f, 10f); lineTo(4f, 12f); lineTo(6f, 14f); moveTo(18f, 10f); lineTo(20f, 12f); lineTo(18f, 14f) } }

    // === GLASS & LIQUID + EXTRA COLOR/FX (100% UNIQUE) ===
    private val CatGlassLiquid by lazy { icon("CatGlassLiquid") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(7f, 8f); lineTo(12f, 8f); curveTo(15f, 8f, 17f, 10f, 17f, 13f); moveTo(6.5f, 15.5f); curveTo(9f, 13.5f, 11.5f, 17.5f, 14f, 15.5f) } }
    private val CatColorTone by lazy { icon("CatColorTone") { circleOutline(9.5f, 10f, 5.5f); circleOutline(14.5f, 10f, 5.5f); circleOutline(12f, 14.5f, 5.5f) } }
    private val FltGlassDrop by lazy { icon("FltGlassDrop") { moveTo(12f, 3.5f); curveTo(16f, 9f, 18.5f, 12.5f, 18.5f, 15.5f); curveTo(18.5f, 19f, 15.6f, 21f, 12f, 21f); curveTo(8.4f, 21f, 5.5f, 19f, 5.5f, 15.5f); curveTo(5.5f, 12.5f, 8f, 9f, 12f, 3.5f) } }
    private val FltGlassRibbed by lazy { icon("FltGlassRibbed") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(8f, 4f); lineTo(8f, 20f); moveTo(12f, 4f); lineTo(12f, 20f); moveTo(16f, 4f); lineTo(16f, 20f) } }
    private val FltBeveledGlass by lazy { icon("FltBeveledGlass") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(7.5f, 7.5f); lineTo(16.5f, 7.5f); lineTo(16.5f, 16.5f); lineTo(7.5f, 16.5f); close(); moveTo(4f, 4f); lineTo(7.5f, 7.5f); moveTo(20f, 4f); lineTo(16.5f, 7.5f) } }
    private val FltFrostedGlass by lazy { icon("FltFrostedGlass") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); circleOutline(8f, 9f, 0.9f); circleOutline(15f, 8f, 0.9f); circleOutline(11.5f, 12f, 0.9f); circleOutline(8.5f, 15.5f, 0.9f); circleOutline(16f, 15f, 0.9f) } }
    private val FltCrystalGlass by lazy { icon("FltCrystalGlass") { moveTo(12f, 3f); lineTo(19f, 8f); lineTo(17f, 19f); lineTo(7f, 19f); lineTo(5f, 8f); close(); moveTo(5f, 8f); lineTo(19f, 8f); moveTo(12f, 3f); lineTo(9f, 8f); lineTo(12f, 19f); lineTo(15f, 8f); close() } }
    private val FltWaterRipple by lazy { icon("FltWaterRipple") { circleOutline(12f, 12f, 2.5f); circleOutline(12f, 12f, 5.5f); circleOutline(12f, 12f, 8.8f) } }
    private val FltLiquidMelt by lazy { icon("FltLiquidMelt") { moveTo(4f, 6f); lineTo(20f, 6f); moveTo(4f, 10f); curveTo(7f, 10f, 7f, 17f, 9f, 17f); curveTo(11f, 17f, 11f, 11f, 13.5f, 11f); curveTo(16f, 11f, 15.5f, 19f, 17.5f, 19f); curveTo(19.5f, 19f, 20f, 12f, 20f, 10f) } }
    private val FltRaindrop by lazy { icon("FltRaindrop") { moveTo(7.5f, 5f); curveTo(9.5f, 8f, 9.5f, 10.5f, 7.5f, 10.5f); curveTo(5.5f, 10.5f, 5.5f, 8f, 7.5f, 5f); moveTo(15.5f, 4f); curveTo(17.5f, 7f, 17.5f, 9.5f, 15.5f, 9.5f); curveTo(13.5f, 9.5f, 13.5f, 7f, 15.5f, 4f); moveTo(12f, 12.5f); curveTo(14.5f, 16f, 14.5f, 19.5f, 12f, 19.5f); curveTo(9.5f, 19.5f, 9.5f, 16f, 12f, 12.5f) } }
    private val FltMosaicGlass by lazy { icon("FltMosaicGlass") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(4f, 11f); lineTo(14f, 4f); moveTo(10f, 20f); lineTo(20f, 12f); moveTo(14f, 4f); lineTo(11f, 19.5f) } }
    private val FltPebbledGlass by lazy { icon("FltPebbledGlass") { circleOutline(8f, 8f, 3f); circleOutline(15.5f, 8.5f, 2.5f); circleOutline(9f, 15.5f, 3.2f); circleOutline(16f, 15.5f, 2.8f) } }
    private val FltHueFx by lazy { icon("FltHueFx") { circleOutline(12f, 12f, 8f); circleOutline(12f, 12f, 3.5f); moveTo(12f, 4f); lineTo(12f, 8.5f) } }
    private val FltSatFx by lazy { icon("FltSatFx") { moveTo(4f, 16f); lineTo(12f, 5f); lineTo(20f, 16f); close(); moveTo(12f, 5f); lineTo(12f, 16f); moveTo(8f, 12.5f); lineTo(16f, 12.5f) } }
    private val FltBrightFx by lazy { icon("FltBrightFx") { circleOutline(12f, 12f, 4f); moveTo(12f, 3f); lineTo(12f, 5.5f); moveTo(12f, 18.5f); lineTo(12f, 21f); moveTo(3f, 12f); lineTo(5.5f, 12f); moveTo(18.5f, 12f); lineTo(21f, 12f); moveTo(5.8f, 5.8f); lineTo(7.5f, 7.5f); moveTo(16.5f, 16.5f); lineTo(18.2f, 18.2f); moveTo(18.2f, 5.8f); lineTo(16.5f, 7.5f); moveTo(7.5f, 16.5f); lineTo(5.8f, 18.2f) } }
    private val FltContrastFx by lazy { icon("FltContrastFx") { circleOutline(12f, 12f, 8.5f); moveTo(12f, 3.5f); lineTo(12f, 20.5f); moveTo(12f, 6f); lineTo(16f, 6f); moveTo(12f, 9f); lineTo(18.5f, 9f); moveTo(12f, 12f); lineTo(20f, 12f); moveTo(12f, 15f); lineTo(18.5f, 15f); moveTo(12f, 18f); lineTo(16f, 18f) } }
    private val FltExposureFx by lazy { icon("FltExposureFx") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(4f, 20f); lineTo(20f, 4f); moveTo(7f, 8.5f); lineTo(10.5f, 8.5f); moveTo(8.75f, 6.75f); lineTo(8.75f, 10.25f); moveTo(13.5f, 16f); lineTo(17f, 16f) } }
    private val FltHighlightsFx by lazy { icon("FltHighlightsFx") { moveTo(4f, 17f); curveTo(8f, 5f, 13f, 5f, 20f, 13f); moveTo(4f, 19.5f); lineTo(20f, 19.5f) } }
    private val FltShadowsFx by lazy { icon("FltShadowsFx") { moveTo(15.5f, 5f); curveTo(11f, 6f, 9f, 10f, 10f, 14.5f); curveTo(11f, 18f, 14.5f, 19.5f, 18f, 18.5f); curveTo(13.5f, 21f, 7.5f, 18.5f, 6.5f, 13.5f); curveTo(5.5f, 8.5f, 9.5f, 4.5f, 15.5f, 5f) } }
    private val FltTempFx by lazy { icon("FltTempFx") { moveTo(10f, 4f); lineTo(14f, 4f); lineTo(14f, 14f); curveTo(16f, 15.5f, 15.5f, 19.5f, 12f, 20f); curveTo(8.5f, 19.5f, 8f, 15.5f, 10f, 14f); close(); moveTo(12f, 9f); lineTo(12f, 16f) } }
    private val FltTintFx by lazy { icon("FltTintFx") { moveTo(12f, 4f); lineTo(18.5f, 12f); lineTo(12f, 20f); lineTo(5.5f, 12f); close(); moveTo(9f, 12f); lineTo(15f, 12f) } }
    private val FltChromaticFx by lazy { icon("FltChromaticFx") { moveTo(4f, 6f); lineTo(13f, 6f); lineTo(13f, 15f); lineTo(4f, 15f); close(); moveTo(11f, 9f); lineTo(20f, 9f); lineTo(20f, 18f); lineTo(11f, 18f); close() } }
    private val FltGlowFx by lazy { icon("FltGlowFx") { circleOutline(12f, 12f, 3.2f); circleOutline(12f, 12f, 7.2f); moveTo(12f, 2f); lineTo(12f, 4f); moveTo(12f, 20f); lineTo(12f, 22f); moveTo(2f, 12f); lineTo(4f, 12f); moveTo(20f, 12f); lineTo(22f, 12f) } }
    private val FltVignetteFx by lazy { icon("FltVignetteFx") { moveTo(3.5f, 5f); lineTo(20.5f, 5f); lineTo(20.5f, 19f); lineTo(3.5f, 19f); close(); moveTo(7.5f, 12f); curveTo(7.5f, 9f, 9.5f, 7.5f, 12f, 7.5f); curveTo(14.5f, 7.5f, 16.5f, 9f, 16.5f, 12f); curveTo(16.5f, 15f, 14.5f, 16.5f, 12f, 16.5f); curveTo(9.5f, 16.5f, 7.5f, 15f, 7.5f, 12f) } }

    // === EXTRA UNIQUE MASK / GRADIENT / CHARACTER / PARAGRAPH / ALIGN ICONS ===
    val MaskSplit: ImageVector by lazy { icon("MaskSplit") { moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close(); moveTo(12f, 4f); lineTo(12f, 20f); moveTo(6f, 8f); lineTo(10f, 8f); moveTo(6f, 12f); lineTo(10f, 12f); moveTo(6f, 16f); lineTo(10f, 16f) } }
    val GradientRamp: ImageVector by lazy { icon("GradientRamp") { moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close(); moveTo(8f, 5f); lineTo(8f, 19f); moveTo(12f, 5f); lineTo(12f, 19f); moveTo(15.5f, 5f); lineTo(15.5f, 19f); moveTo(18f, 5f); lineTo(18f, 19f) } }

    // Character metrics
    val TextDirHorizontal: ImageVector by lazy { icon("TextDirHorizontal") { moveTo(5f, 6f); lineTo(15f, 6f); moveTo(10f, 6f); lineTo(10f, 15f); moveTo(4f, 18.5f); lineTo(19f, 18.5f); moveTo(16f, 16f); lineTo(19.5f, 18.5f); lineTo(16f, 21f) } }
    val TextDirVertical: ImageVector by lazy { icon("TextDirVertical") { moveTo(6f, 5f); lineTo(14f, 5f); moveTo(10f, 5f); lineTo(10f, 14f); moveTo(18.5f, 4f); lineTo(18.5f, 19.5f); moveTo(16f, 16.5f); lineTo(18.5f, 20f); lineTo(21f, 16.5f) } }
    val CharSizeTT: ImageVector by lazy { icon("CharSizeTT") { moveTo(3f, 6.5f); lineTo(11f, 6.5f); moveTo(7f, 6.5f); lineTo(7f, 18f); moveTo(12.5f, 10.5f); lineTo(20.5f, 10.5f); moveTo(16.5f, 10.5f); lineTo(16.5f, 18f) } }
    val CharLeadingAA: ImageVector by lazy { icon("CharLeadingAA") { moveTo(5f, 9f); lineTo(7.5f, 4f); lineTo(10f, 9f); moveTo(5.8f, 7.5f); lineTo(9.2f, 7.5f); moveTo(5f, 20f); lineTo(7.5f, 15f); lineTo(10f, 20f); moveTo(5.8f, 18.5f); lineTo(9.2f, 18.5f); moveTo(16.5f, 4.5f); lineTo(16.5f, 19.5f); moveTo(14.5f, 7f); lineTo(16.5f, 4.5f); lineTo(18.5f, 7f); moveTo(14.5f, 17f); lineTo(16.5f, 19.5f); lineTo(18.5f, 17f) } }
    val CharKerningVA: ImageVector by lazy { icon("CharKerningVA") { moveTo(3.5f, 6f); lineTo(6.5f, 14f); lineTo(9.5f, 6f); moveTo(13.5f, 14f); lineTo(16.5f, 6f); lineTo(19.5f, 14f); moveTo(14.5f, 11.5f); lineTo(18.5f, 11.5f); moveTo(9f, 16f); lineTo(13f, 6f); moveTo(6f, 18.5f); lineTo(18f, 18.5f) } }
    val CharTrackingVA: ImageVector by lazy { icon("CharTrackingVA") { moveTo(4f, 6f); lineTo(7f, 14f); lineTo(10f, 6f); moveTo(14f, 14f); lineTo(17f, 6f); lineTo(20f, 14f); moveTo(15f, 11.5f); lineTo(19f, 11.5f); moveTo(4f, 18f); lineTo(20f, 18f); moveTo(6.5f, 16f); lineTo(4f, 18f); lineTo(6.5f, 20f); moveTo(17.5f, 16f); lineTo(20f, 18f); lineTo(17.5f, 20f) } }
    val CharScaleV: ImageVector by lazy { icon("CharScaleV") { moveTo(9f, 5.5f); lineTo(17f, 5.5f); moveTo(13f, 5.5f); lineTo(13f, 18.5f); moveTo(5f, 4f); lineTo(5f, 20f); moveTo(3.2f, 6.5f); lineTo(5f, 4f); lineTo(6.8f, 6.5f); moveTo(3.2f, 17.5f); lineTo(5f, 20f); lineTo(6.8f, 17.5f) } }
    val CharScaleH: ImageVector by lazy { icon("CharScaleH") { moveTo(8f, 5f); lineTo(16f, 5f); moveTo(12f, 5f); lineTo(12f, 14.5f); moveTo(4f, 18.5f); lineTo(20f, 18.5f); moveTo(6.5f, 16.5f); lineTo(4f, 18.5f); lineTo(6.5f, 20.5f); moveTo(17.5f, 16.5f); lineTo(20f, 18.5f); lineTo(17.5f, 20.5f) } }
    val CharBaselineShift: ImageVector by lazy { icon("CharBaselineShift") { moveTo(10f, 15f); lineTo(14f, 5f); lineTo(18f, 15f); moveTo(11.3f, 12f); lineTo(16.7f, 12f); moveTo(4f, 19f); lineTo(20f, 19f); moveTo(5.5f, 16f); lineTo(5.5f, 7f); moveTo(3.8f, 9.5f); lineTo(5.5f, 7f); lineTo(7.2f, 9.5f) } }

    // Paragraph indent/space icons
    val ParaIndentLeft: ImageVector by lazy { icon("ParaIndentLeft") { moveTo(10f, 6f); lineTo(20f, 6f); moveTo(10f, 10f); lineTo(20f, 10f); moveTo(10f, 14f); lineTo(20f, 14f); moveTo(10f, 18f); lineTo(20f, 18f); moveTo(4f, 12f); lineTo(8f, 12f); moveTo(6f, 9.5f); lineTo(8.5f, 12f); lineTo(6f, 14.5f) } }
    val ParaIndentRight: ImageVector by lazy { icon("ParaIndentRight") { moveTo(4f, 6f); lineTo(14f, 6f); moveTo(4f, 10f); lineTo(14f, 10f); moveTo(4f, 14f); lineTo(14f, 14f); moveTo(4f, 18f); lineTo(14f, 18f); moveTo(20f, 12f); lineTo(16f, 12f); moveTo(18f, 9.5f); lineTo(15.5f, 12f); lineTo(18f, 14.5f) } }
    val ParaIndentFirstLine: ImageVector by lazy { icon("ParaIndentFirstLine") { moveTo(10f, 6f); lineTo(20f, 6f); moveTo(4f, 10f); lineTo(20f, 10f); moveTo(4f, 14f); lineTo(20f, 14f); moveTo(4f, 18f); lineTo(20f, 18f); moveTo(4f, 6f); lineTo(8f, 6f); moveTo(6.5f, 4.2f); lineTo(8.3f, 6f); lineTo(6.5f, 7.8f) } }
    val ParaSpaceBefore: ImageVector by lazy { icon("ParaSpaceBefore") { moveTo(10f, 12f); lineTo(20f, 12f); moveTo(10f, 15.5f); lineTo(20f, 15.5f); moveTo(10f, 19f); lineTo(20f, 19f); moveTo(5.5f, 4f); lineTo(5.5f, 10f); moveTo(3.8f, 6f); lineTo(5.5f, 4f); lineTo(7.2f, 6f); moveTo(3.8f, 8f); lineTo(5.5f, 10f); lineTo(7.2f, 8f) } }
    val ParaSpaceAfter: ImageVector by lazy { icon("ParaSpaceAfter") { moveTo(10f, 5f); lineTo(20f, 5f); moveTo(10f, 8.5f); lineTo(20f, 8.5f); moveTo(10f, 12f); lineTo(20f, 12f); moveTo(5.5f, 14f); lineTo(5.5f, 20f); moveTo(3.8f, 16f); lineTo(5.5f, 14f); lineTo(7.2f, 16f); moveTo(3.8f, 18f); lineTo(5.5f, 20f); lineTo(7.2f, 18f) } }

    // 7 Horizontal Paragraph Align/Justify Icons (Photoshop line bars)
    val ParaLeft: ImageVector by lazy { icon("ParaLeft") { moveTo(4f, 5f); lineTo(20f, 5f); moveTo(4f, 9.5f); lineTo(14f, 9.5f); moveTo(4f, 14f); lineTo(19f, 14f); moveTo(4f, 18.5f); lineTo(12f, 18.5f) } }
    val ParaCenter: ImageVector by lazy { icon("ParaCenter") { moveTo(4f, 5f); lineTo(20f, 5f); moveTo(7f, 9.5f); lineTo(17f, 9.5f); moveTo(5f, 14f); lineTo(19f, 14f); moveTo(8f, 18.5f); lineTo(16f, 18.5f) } }
    val ParaRight: ImageVector by lazy { icon("ParaRight") { moveTo(4f, 5f); lineTo(20f, 5f); moveTo(10f, 9.5f); lineTo(20f, 9.5f); moveTo(5f, 14f); lineTo(20f, 14f); moveTo(12f, 18.5f); lineTo(20f, 18.5f) } }
    val ParaJustifyLastL: ImageVector by lazy { icon("ParaJustifyLastL") { moveTo(4f, 5f); lineTo(20f, 5f); moveTo(4f, 9.5f); lineTo(20f, 9.5f); moveTo(4f, 14f); lineTo(20f, 14f); moveTo(4f, 18.5f); lineTo(13f, 18.5f) } }
    val ParaJustifyLastC: ImageVector by lazy { icon("ParaJustifyLastC") { moveTo(4f, 5f); lineTo(20f, 5f); moveTo(4f, 9.5f); lineTo(20f, 9.5f); moveTo(4f, 14f); lineTo(20f, 14f); moveTo(7.5f, 18.5f); lineTo(16.5f, 18.5f) } }
    val ParaJustifyLastR: ImageVector by lazy { icon("ParaJustifyLastR") { moveTo(4f, 5f); lineTo(20f, 5f); moveTo(4f, 9.5f); lineTo(20f, 9.5f); moveTo(4f, 14f); lineTo(20f, 14f); moveTo(11f, 18.5f); lineTo(20f, 18.5f) } }
    val ParaJustifyAll: ImageVector by lazy { icon("ParaJustifyAll") { moveTo(4f, 5f); lineTo(20f, 5f); moveTo(4f, 9.5f); lineTo(20f, 9.5f); moveTo(4f, 14f); lineTo(20f, 14f); moveTo(4f, 18.5f); lineTo(20f, 18.5f) } }

    // 7 Vertical Paragraph Align/Justify Icons (Photoshop Vertical line bars)
    val ParaVTop: ImageVector by lazy { icon("ParaVTop") { moveTo(19f, 4f); lineTo(19f, 20f); moveTo(14.5f, 4f); lineTo(14.5f, 14f); moveTo(10f, 4f); lineTo(10f, 19f); moveTo(5.5f, 4f); lineTo(5.5f, 12f) } }
    val ParaVMiddle: ImageVector by lazy { icon("ParaVMiddle") { moveTo(19f, 4f); lineTo(19f, 20f); moveTo(14.5f, 7f); lineTo(14.5f, 17f); moveTo(10f, 5f); lineTo(10f, 19f); moveTo(5.5f, 8f); lineTo(5.5f, 16f) } }
    val ParaVBottom: ImageVector by lazy { icon("ParaVBottom") { moveTo(19f, 4f); lineTo(19f, 20f); moveTo(14.5f, 10f); lineTo(14.5f, 20f); moveTo(10f, 5f); lineTo(10f, 20f); moveTo(5.5f, 12f); lineTo(5.5f, 20f) } }
    val ParaVJustifyLastT: ImageVector by lazy { icon("ParaVJustifyLastT") { moveTo(19f, 4f); lineTo(19f, 20f); moveTo(14.5f, 4f); lineTo(14.5f, 20f); moveTo(10f, 4f); lineTo(10f, 20f); moveTo(5.5f, 4f); lineTo(5.5f, 13f) } }
    val ParaVJustifyLastC: ImageVector by lazy { icon("ParaVJustifyLastC") { moveTo(19f, 4f); lineTo(19f, 20f); moveTo(14.5f, 4f); lineTo(14.5f, 20f); moveTo(10f, 4f); lineTo(10f, 20f); moveTo(5.5f, 7.5f); lineTo(5.5f, 16.5f) } }
    val ParaVJustifyLastB: ImageVector by lazy { icon("ParaVJustifyLastB") { moveTo(19f, 4f); lineTo(19f, 20f); moveTo(14.5f, 4f); lineTo(14.5f, 20f); moveTo(10f, 4f); lineTo(10f, 20f); moveTo(5.5f, 11f); lineTo(5.5f, 20f) } }
    val ParaVJustifyAll: ImageVector by lazy { icon("ParaVJustifyAll") { moveTo(19f, 4f); lineTo(19f, 20f); moveTo(14.5f, 4f); lineTo(14.5f, 20f); moveTo(10f, 4f); lineTo(10f, 20f); moveTo(5.5f, 4f); lineTo(5.5f, 20f) } }

    // === 27 UNIQUE BLEND MODE ICONS + 6 UNIQUE CATEGORY ICONS ===
    private val BlendCatBasic by lazy { icon("BlendCatBasic") { moveTo(5f, 5f); lineTo(15f, 5f); lineTo(15f, 15f); lineTo(5f, 15f); close(); moveTo(10f, 10f); lineTo(19f, 10f); lineTo(19f, 19f); lineTo(10f, 19f); close() } }
    private val BlendCatDarken by lazy { icon("BlendCatDarken") { moveTo(15f, 4.5f); curveTo(11f, 5.5f, 9f, 9.5f, 10f, 14f); curveTo(11f, 17.5f, 15f, 19f, 18.5f, 17.5f); curveTo(13.5f, 20.5f, 7f, 18f, 6f, 12.5f); curveTo(5f, 7f, 10f, 3.5f, 15f, 4.5f) } }
    private val BlendCatLighten by lazy { icon("BlendCatLighten") { circleOutline(12f, 12f, 4f); moveTo(12f, 2.5f); lineTo(12f, 5.5f); moveTo(12f, 18.5f); lineTo(12f, 21.5f); moveTo(2.5f, 12f); lineTo(5.5f, 12f); moveTo(18.5f, 12f); lineTo(21.5f, 12f) } }
    private val BlendCatContrast by lazy { icon("BlendCatContrast") { circleOutline(12f, 12f, 8f); moveTo(12f, 4f); lineTo(12f, 20f); moveTo(12f, 7f); lineTo(18f, 7f); moveTo(12f, 12f); lineTo(20f, 12f); moveTo(12f, 17f); lineTo(18f, 17f) } }
    private val BlendCatComparative by lazy { icon("BlendCatComparative") { moveTo(4f, 6f); lineTo(14f, 6f); lineTo(14f, 16f); lineTo(4f, 16f); close(); moveTo(10f, 9f); lineTo(20f, 9f); lineTo(20f, 19f); lineTo(10f, 19f); close(); moveTo(10f, 9f); lineTo(14f, 16f) } }
    private val BlendCatComponent by lazy { icon("BlendCatComponent") { circleOutline(9f, 14f, 4.2f); circleOutline(15f, 14f, 4.2f); circleOutline(12f, 8.5f, 4.2f) } }

    private val BmNormal by lazy { icon("BmNormal") { moveTo(4.5f, 4.5f); lineTo(14.5f, 4.5f); lineTo(14.5f, 14.5f); lineTo(4.5f, 14.5f); close(); moveTo(9.5f, 9.5f); lineTo(19.5f, 9.5f); lineTo(19.5f, 19.5f); lineTo(9.5f, 19.5f); close() } }
    private val BmDissolve by lazy { icon("BmDissolve") { moveTo(4f, 4f); lineTo(13f, 4f); lineTo(13f, 13f); lineTo(4f, 13f); close(); circleOutline(15.5f, 6.5f, 1f); circleOutline(19f, 6.5f, 1f); circleOutline(16f, 11f, 1f); circleOutline(19.5f, 11.5f, 1f); circleOutline(8f, 17f, 1f); circleOutline(13f, 17f, 1f); circleOutline(18f, 17f, 1f) } }
    private val BmDarken by lazy { icon("BmDarken") { moveTo(5f, 5f); lineTo(19f, 5f); lineTo(19f, 19f); lineTo(5f, 19f); close(); moveTo(12f, 8f); lineTo(12f, 16f); moveTo(8.5f, 12.5f); lineTo(12f, 16f); lineTo(15.5f, 12.5f) } }
    private val BmMultiply by lazy { icon("BmMultiply") { moveTo(4.5f, 4.5f); lineTo(19.5f, 4.5f); lineTo(19.5f, 19.5f); lineTo(4.5f, 19.5f); close(); moveTo(8f, 8f); lineTo(16f, 16f); moveTo(16f, 8f); lineTo(8f, 16f) } }
    private val BmColorBurn by lazy { icon("BmColorBurn") { moveTo(12f, 3.5f); curveTo(17f, 8f, 18.5f, 12.5f, 17f, 16.5f); curveTo(15.5f, 19.5f, 12f, 20.5f, 9f, 19.5f); curveTo(6f, 18f, 5.5f, 14f, 7.5f, 10.5f); curveTo(9f, 8f, 10f, 11f, 11f, 10.5f); curveTo(12.5f, 9.5f, 11f, 5.5f, 12f, 3.5f) } }
    private val BmLinearBurn by lazy { icon("BmLinearBurn") { moveTo(4f, 18f); lineTo(19f, 4f); moveTo(6f, 11f); lineTo(12f, 11f); moveTo(13f, 18f); lineTo(19f, 18f); moveTo(16f, 15f); lineTo(16f, 21f) } }
    private val BmDarkerColor by lazy { icon("BmDarkerColor") { moveTo(4f, 8f); lineTo(14f, 8f); lineTo(14f, 18f); lineTo(4f, 18f); close(); moveTo(10f, 5f); lineTo(20f, 5f); lineTo(20f, 15f); lineTo(10f, 15f); close(); moveTo(5f, 10f); lineTo(13f, 16f) } }
    private val BmLighten by lazy { icon("BmLighten") { moveTo(5f, 5f); lineTo(19f, 5f); lineTo(19f, 19f); lineTo(5f, 19f); close(); moveTo(12f, 16f); lineTo(12f, 8f); moveTo(8.5f, 11.5f); lineTo(12f, 8f); lineTo(15.5f, 11.5f) } }
    private val BmScreen by lazy { icon("BmScreen") { moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 18f); lineTo(4f, 18f); close(); moveTo(6f, 14f); lineTo(11f, 8f); moveTo(11f, 15f); lineTo(17f, 8f) } }
    private val BmColorDodge by lazy { icon("BmColorDodge") { moveTo(12f, 3.5f); lineTo(19f, 17f); lineTo(5f, 17f); close(); moveTo(12f, 8.5f); lineTo(15f, 15f); lineTo(9f, 15f); close(); moveTo(4f, 20f); lineTo(20f, 20f) } }
    private val BmLinearDodge by lazy { icon("BmLinearDodge") { circleOutline(12f, 12f, 8f); moveTo(12f, 7.5f); lineTo(12f, 16.5f); moveTo(7.5f, 12f); lineTo(16.5f, 12f) } }
    private val BmLighterColor by lazy { icon("BmLighterColor") { circleOutline(9.5f, 14f, 5f); circleOutline(14.5f, 10f, 5f); moveTo(14.5f, 7f); lineTo(14.5f, 13f); moveTo(11.5f, 10f); lineTo(17.5f, 10f) } }
    private val BmOverlay by lazy { icon("BmOverlay") { moveTo(4f, 8f); lineTo(15f, 8f); lineTo(15f, 19f); lineTo(4f, 19f); close(); moveTo(9f, 4f); lineTo(20f, 4f); lineTo(20f, 15f); lineTo(9f, 15f); close(); moveTo(9f, 8f); lineTo(15f, 15f) } }
    private val BmSoftLight by lazy { icon("BmSoftLight") { circleOutline(12f, 12f, 4.5f); moveTo(12f, 4f); lineTo(12f, 5.5f); moveTo(12f, 18.5f); lineTo(12f, 20f); moveTo(4f, 12f); lineTo(5.5f, 12f); moveTo(18.5f, 12f); lineTo(20f, 12f) } }
    private val BmHardLight by lazy { icon("BmHardLight") { moveTo(13.5f, 3f); lineTo(6.5f, 13f); lineTo(12f, 13f); lineTo(10.5f, 21f); lineTo(17.5f, 11f); lineTo(12f, 11f); close() } }
    private val BmVividLight by lazy { icon("BmVividLight") { moveTo(12f, 3f); lineTo(19f, 12f); lineTo(12f, 21f); lineTo(5f, 12f); close(); moveTo(12f, 7f); lineTo(15.5f, 12f); lineTo(12f, 17f); lineTo(8.5f, 12f); close() } }
    private val BmLinearLight by lazy { icon("BmLinearLight") { moveTo(4f, 19f); lineTo(20f, 5f); moveTo(4f, 11f); lineTo(11f, 5f); moveTo(13f, 19f); lineTo(20f, 13f) } }
    private val BmPinLight by lazy { icon("BmPinLight") { moveTo(12f, 4f); lineTo(12f, 20f); moveTo(4f, 12f); lineTo(20f, 12f); circleOutline(12f, 12f, 3.2f) } }
    private val BmHardMix by lazy { icon("BmHardMix") { moveTo(4f, 17f); lineTo(11f, 17f); lineTo(11f, 7f); lineTo(20f, 7f); moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close() } }
    private val BmDifference by lazy { icon("BmDifference") { moveTo(12f, 4.5f); lineTo(20f, 18.5f); lineTo(4f, 18.5f); close(); moveTo(8.5f, 15.5f); lineTo(15.5f, 15.5f) } }
    private val BmExclusion by lazy { icon("BmExclusion") { circleOutline(9f, 12f, 5.2f); circleOutline(15f, 12f, 5.2f); moveTo(12f, 8.5f); lineTo(12f, 15.5f) } }
    private val BmSubtract by lazy { icon("BmSubtract") { moveTo(4.5f, 4.5f); lineTo(19.5f, 4.5f); lineTo(19.5f, 19.5f); lineTo(4.5f, 19.5f); close(); moveTo(7.5f, 12f); lineTo(16.5f, 12f) } }
    private val BmDivide by lazy { icon("BmDivide") { moveTo(5f, 19f); lineTo(19f, 5f); circleOutline(7.5f, 7.5f, 2f); circleOutline(16.5f, 16.5f, 2f) } }
    private val BmHue by lazy { icon("BmHue") { circleOutline(12f, 12f, 8f); moveTo(12f, 4f); lineTo(12f, 8f); moveTo(18.9f, 8f); lineTo(15.5f, 10f); moveTo(5.1f, 16f); lineTo(8.5f, 14f); circleOutline(12f, 12f, 3f) } }
    private val BmSaturation by lazy { icon("BmSaturation") { moveTo(12f, 4f); curveTo(16.5f, 10f, 18f, 13.5f, 17f, 16.5f); curveTo(16f, 19f, 14f, 20f, 12f, 20f); curveTo(10f, 20f, 8f, 19f, 7f, 16.5f); curveTo(6f, 13.5f, 7.5f, 10f, 12f, 4f); moveTo(7.5f, 14.5f); lineTo(16.5f, 14.5f) } }
    private val BmColor by lazy { icon("BmColor") { moveTo(5f, 12f); curveTo(5f, 8f, 8.5f, 5f, 12.5f, 5f); curveTo(16.5f, 5f, 19f, 7.5f, 19f, 10.5f); curveTo(19f, 12.8f, 17f, 14f, 15f, 14f); lineTo(14f, 14f); curveTo(13f, 14f, 12.5f, 14.8f, 12.5f, 15.8f); curveTo(12.5f, 17.8f, 10.8f, 19f, 8.8f, 19f); curveTo(6.5f, 19f, 5f, 16f, 5f, 12f); circleOutline(9f, 10f, 1f); circleOutline(14f, 9f, 1f) } }
    private val BmLuminosity by lazy { icon("BmLuminosity") { circleOutline(12f, 12f, 8f); moveTo(12f, 4f); lineTo(12f, 20f); moveTo(7f, 9f); lineTo(12f, 9f); moveTo(5.5f, 12f); lineTo(12f, 12f); moveTo(7f, 15f); lineTo(12f, 15f) } }

    fun blendCategoryIcon(cat: BlendCategory): ImageVector = when (cat) {
        BlendCategory.BASIC -> BlendCatBasic
        BlendCategory.DARKEN -> BlendCatDarken
        BlendCategory.LIGHTEN -> BlendCatLighten
        BlendCategory.CONTRAST -> BlendCatContrast
        BlendCategory.COMPARATIVE -> BlendCatComparative
        BlendCategory.COMPOSITE -> BlendCatComponent
    }

    fun blendModeIcon(mode: LayerBlendMode): ImageVector = when (mode) {
        LayerBlendMode.NORMAL -> BmNormal
        LayerBlendMode.DISSOLVE -> BmDissolve
        LayerBlendMode.DARKEN -> BmDarken
        LayerBlendMode.MULTIPLY -> BmMultiply
        LayerBlendMode.COLOR_BURN -> BmColorBurn
        LayerBlendMode.LINEAR_BURN -> BmLinearBurn
        LayerBlendMode.DARKER_COLOR -> BmDarkerColor
        LayerBlendMode.LIGHTEN -> BmLighten
        LayerBlendMode.SCREEN -> BmScreen
        LayerBlendMode.COLOR_DODGE -> BmColorDodge
        LayerBlendMode.LINEAR_DODGE -> BmLinearDodge
        LayerBlendMode.LIGHTER_COLOR -> BmLighterColor
        LayerBlendMode.OVERLAY -> BmOverlay
        LayerBlendMode.SOFT_LIGHT -> BmSoftLight
        LayerBlendMode.HARD_LIGHT -> BmHardLight
        LayerBlendMode.VIVID_LIGHT -> BmVividLight
        LayerBlendMode.LINEAR_LIGHT -> BmLinearLight
        LayerBlendMode.PIN_LIGHT -> BmPinLight
        LayerBlendMode.HARD_MIX -> BmHardMix
        LayerBlendMode.DIFFERENCE -> BmDifference
        LayerBlendMode.EXCLUSION -> BmExclusion
        LayerBlendMode.SUBTRACT -> BmSubtract
        LayerBlendMode.DIVIDE -> BmDivide
        LayerBlendMode.HUE -> BmHue
        LayerBlendMode.SATURATION -> BmSaturation
        LayerBlendMode.COLOR -> BmColor
        LayerBlendMode.LUMINOSITY -> BmLuminosity
    }

    // === 14 ADOBE PHOTOSHOP/ILLUSTRATOR ALIGN & DISTRIBUTE ICONS ===
    val AlignObjLeft: ImageVector by lazy { icon("AlignObjLeft") { moveTo(4f, 3f); lineTo(4f, 21f); moveTo(7.5f, 6f); lineTo(19f, 6f); lineTo(19f, 10.5f); lineTo(7.5f, 10.5f); close(); moveTo(7.5f, 13.5f); lineTo(15f, 13.5f); lineTo(15f, 18f); lineTo(7.5f, 18f); close() } }
    val AlignObjHCenter: ImageVector by lazy { icon("AlignObjHCenter") { moveTo(12f, 3f); lineTo(12f, 21f); moveTo(5f, 6f); lineTo(19f, 6f); lineTo(19f, 10.5f); lineTo(5f, 10.5f); close(); moveTo(7.5f, 13.5f); lineTo(16.5f, 13.5f); lineTo(16.5f, 18f); lineTo(7.5f, 18f); close() } }
    val AlignObjRight: ImageVector by lazy { icon("AlignObjRight") { moveTo(20f, 3f); lineTo(20f, 21f); moveTo(5f, 6f); lineTo(16.5f, 6f); lineTo(16.5f, 10.5f); lineTo(5f, 10.5f); close(); moveTo(9f, 13.5f); lineTo(16.5f, 13.5f); lineTo(16.5f, 18f); lineTo(9f, 18f); close() } }
    val AlignObjTop: ImageVector by lazy { icon("AlignObjTop") { moveTo(3f, 4f); lineTo(21f, 4f); moveTo(6f, 7.5f); lineTo(10.5f, 7.5f); lineTo(10.5f, 19f); lineTo(6f, 19f); close(); moveTo(13.5f, 7.5f); lineTo(18f, 7.5f); lineTo(18f, 15f); lineTo(13.5f, 15f); close() } }
    val AlignObjVCenter: ImageVector by lazy { icon("AlignObjVCenter") { moveTo(3f, 12f); lineTo(21f, 12f); moveTo(6f, 5f); lineTo(10.5f, 5f); lineTo(10.5f, 19f); lineTo(6f, 19f); close(); moveTo(13.5f, 7.5f); lineTo(18f, 7.5f); lineTo(18f, 16.5f); lineTo(13.5f, 16.5f); close() } }
    val AlignObjBottom: ImageVector by lazy { icon("AlignObjBottom") { moveTo(3f, 20f); lineTo(21f, 20f); moveTo(6f, 5f); lineTo(10.5f, 5f); lineTo(10.5f, 16.5f); lineTo(6f, 16.5f); close(); moveTo(13.5f, 9f); lineTo(18f, 9f); lineTo(18f, 16.5f); lineTo(13.5f, 16.5f); close() } }

    val DistVTop: ImageVector by lazy { icon("DistVTop") { moveTo(3f, 5.5f); lineTo(21f, 5.5f); moveTo(6f, 5.5f); lineTo(16f, 5.5f); lineTo(16f, 10f); lineTo(6f, 10f); close(); moveTo(3f, 13.5f); lineTo(21f, 13.5f); moveTo(6f, 13.5f); lineTo(19f, 13.5f); lineTo(19f, 18.5f); lineTo(6f, 18.5f); close() } }
    val DistVCenter: ImageVector by lazy { icon("DistVCenter") { moveTo(3f, 7.5f); lineTo(21f, 7.5f); moveTo(6f, 5f); lineTo(18f, 5f); lineTo(18f, 10f); lineTo(6f, 10f); close(); moveTo(3f, 16.5f); lineTo(21f, 16.5f); moveTo(8f, 14f); lineTo(16f, 14f); lineTo(16f, 19f); lineTo(8f, 19f); close() } }
    val DistVBottom: ImageVector by lazy { icon("DistVBottom") { moveTo(3f, 10f); lineTo(21f, 10f); moveTo(6f, 5f); lineTo(16f, 5f); lineTo(16f, 10f); lineTo(6f, 10f); close(); moveTo(3f, 18.5f); lineTo(21f, 18.5f); moveTo(6f, 13.5f); lineTo(19f, 13.5f); lineTo(19f, 18.5f); lineTo(6f, 18.5f); close() } }

    val DistHLeft: ImageVector by lazy { icon("DistHLeft") { moveTo(5.5f, 3f); lineTo(5.5f, 21f); moveTo(5.5f, 6f); lineTo(10f, 6f); lineTo(10f, 16f); lineTo(5.5f, 16f); close(); moveTo(13.5f, 3f); lineTo(13.5f, 21f); moveTo(13.5f, 6f); lineTo(18.5f, 6f); lineTo(18.5f, 19f); lineTo(13.5f, 19f); close() } }
    val DistHCenter: ImageVector by lazy { icon("DistHCenter") { moveTo(7.5f, 3f); lineTo(7.5f, 21f); moveTo(5f, 6f); lineTo(10f, 6f); lineTo(10f, 18f); lineTo(5f, 18f); close(); moveTo(16.5f, 3f); lineTo(16.5f, 21f); moveTo(14f, 8f); lineTo(19f, 8f); lineTo(19f, 16f); lineTo(14f, 16f); close() } }
    val DistHRight: ImageVector by lazy { icon("DistHRight") { moveTo(10f, 3f); lineTo(10f, 21f); moveTo(5f, 6f); lineTo(10f, 6f); lineTo(10f, 16f); lineTo(5f, 16f); close(); moveTo(18.5f, 3f); lineTo(18.5f, 21f); moveTo(13.5f, 6f); lineTo(18.5f, 6f); lineTo(18.5f, 19f); lineTo(13.5f, 19f); close() } }

    val DistVSpace: ImageVector by lazy { icon("DistVSpace") { moveTo(4f, 4f); lineTo(20f, 4f); moveTo(7f, 6.5f); lineTo(17f, 6.5f); lineTo(17f, 10f); lineTo(7f, 10f); close(); moveTo(7f, 14f); lineTo(17f, 14f); lineTo(17f, 17.5f); lineTo(7f, 17.5f); close(); moveTo(4f, 20f); lineTo(20f, 20f) } }
    val DistHSpace: ImageVector by lazy { icon("DistHSpace") { moveTo(4f, 4f); lineTo(4f, 20f); moveTo(6.5f, 7f); lineTo(10f, 7f); lineTo(10f, 17f); lineTo(6.5f, 17f); close(); moveTo(14f, 7f); lineTo(17.5f, 7f); lineTo(17.5f, 17f); lineTo(14f, 17f); close(); moveTo(20f, 4f); lineTo(20f, 20f) } }
    val AlignToTarget: ImageVector by lazy { icon("AlignToTarget") { moveTo(3.5f, 4.5f); lineTo(20.5f, 4.5f); lineTo(20.5f, 19.5f); lineTo(3.5f, 19.5f); close(); moveTo(7.5f, 8.5f); lineTo(13f, 8.5f); lineTo(13f, 15.5f); lineTo(7.5f, 15.5f); close(); moveTo(16.5f, 9f); lineTo(16.5f, 15f) } }

    fun filterCategoryIcon(category: FilterCategory): ImageVector = when (category) {
        FilterCategory.METAL_GLASS_3D -> SparkleFilter
        FilterCategory.GLASS_LIQUID -> CatGlassLiquid
        FilterCategory.ART_2D_3D -> CatArt2d3d
        FilterCategory.BLUR -> CatBlur
        FilterCategory.BLUR_GALLERY -> CatBlurGallery
        FilterCategory.COLOR_TONE -> CatColorTone
        FilterCategory.DISTORT -> CatDistort
        FilterCategory.NOISE -> CatNoise
        FilterCategory.PIXELATE -> CatPixelate
        FilterCategory.RENDER -> CatRender
        FilterCategory.SHARPEN -> CatSharpen
        FilterCategory.STYLIZE -> CatStylize
        FilterCategory.LIQUIFY -> CatLiquify
        FilterCategory.OTHER -> CatOther
    }

    fun filterTypeIcon(type: PhotoshopFilterType): ImageVector = when (type) {
        PhotoshopFilterType.GOLD_24K_LUXURY,
        PhotoshopFilterType.GOLD_LIQUID_MOLTEN,
        PhotoshopFilterType.GOLD_BEVELED_CINEMA,
        PhotoshopFilterType.GOLD_ROSE,
        PhotoshopFilterType.GOLD_ANTIQUE_BRASS,
        PhotoshopFilterType.CHROME_MIRROR,
        PhotoshopFilterType.SILVER_BRUSHED_STEEL,
        PhotoshopFilterType.SILVER_LIQUID_MERCURY,
        PhotoshopFilterType.SILVER_DARK_TITANIUM,
        PhotoshopFilterType.SILVER_ENGRAVED_STONE -> FltStyle3d
        PhotoshopFilterType.GLASS_3D_CRYSTAL,
        PhotoshopFilterType.GLASS_3D_HOLO_PRISM,
        PhotoshopFilterType.GLASS_3D_FROSTED_ICE,
        PhotoshopFilterType.GLASS_3D_TINTED_GLOSS -> FltCrystalGlass
        PhotoshopFilterType.LIQUID_GLASS -> FltGlassDrop
        PhotoshopFilterType.BEVELED_GLASS_CARD -> FltBeveledGlass
        PhotoshopFilterType.FROSTED_GLASS -> FltFrostedGlass
        PhotoshopFilterType.CLEAR_CRYSTAL_GLASS -> FltCrystalGlass
        PhotoshopFilterType.RIBBED_FLUTED_GLASS -> FltGlassRibbed
        PhotoshopFilterType.WATER_RIPPLE_GLASS -> FltWaterRipple
        PhotoshopFilterType.LIQUID_MELT_GLASS -> FltLiquidMelt
        PhotoshopFilterType.RAINDROP_GLASS -> FltRaindrop
        PhotoshopFilterType.MOSAIC_FACET_GLASS -> FltMosaicGlass
        PhotoshopFilterType.CARTOON -> FltCartoon
        PhotoshopFilterType.ANIME -> FltAnime
        PhotoshopFilterType.FLAT_2D -> FltFlat2d
        PhotoshopFilterType.STYLE_3D -> FltStyle3d
        PhotoshopFilterType.COMIC -> FltComic
        PhotoshopFilterType.PENCIL_SKETCH -> FltPencilSketch
        PhotoshopFilterType.WATERCOLOR -> FltWatercolor
        PhotoshopFilterType.NEON_GLOW -> FltNeonGlow
        PhotoshopFilterType.PIXEL_ART -> FltPixelArt
        PhotoshopFilterType.DUOTONE -> FltDuotone
        PhotoshopFilterType.AVERAGE -> FltAverage
        PhotoshopFilterType.BLUR -> FltBlurDrop
        PhotoshopFilterType.BLUR_MORE -> FltBlurMore
        PhotoshopFilterType.BOX_BLUR -> FltBoxBlur
        PhotoshopFilterType.GAUSSIAN_BLUR -> FltGaussian
        PhotoshopFilterType.LENS_BLUR -> FltLensBlur
        PhotoshopFilterType.MOTION_BLUR -> FltMotionBlur
        PhotoshopFilterType.RADIAL_BLUR -> FltRadialBlur
        PhotoshopFilterType.SHAPE_BLUR -> FltShapeBlur
        PhotoshopFilterType.SMART_BLUR -> FltSmartBlur
        PhotoshopFilterType.SURFACE_BLUR -> FltSurfaceBlur
        PhotoshopFilterType.PEBBLED_GLASS -> FltPebbledGlass
        PhotoshopFilterType.FIELD_BLUR -> FltFieldBlur
        PhotoshopFilterType.IRIS_BLUR -> FltIrisBlur
        PhotoshopFilterType.TILT_SHIFT -> FltTiltShift
        PhotoshopFilterType.HUE_FX -> FltHueFx
        PhotoshopFilterType.SATURATION_FX -> FltSatFx
        PhotoshopFilterType.BRIGHTNESS_FX -> FltBrightFx
        PhotoshopFilterType.CONTRAST_FX -> FltContrastFx
        PhotoshopFilterType.EXPOSURE_FX -> FltExposureFx
        PhotoshopFilterType.HIGHLIGHTS_FX -> FltHighlightsFx
        PhotoshopFilterType.SHADOWS_FX -> FltShadowsFx
        PhotoshopFilterType.TEMPERATURE_FX -> FltTempFx
        PhotoshopFilterType.TINT_FX -> FltTintFx
        PhotoshopFilterType.CHROMATIC_ABERRATION -> FltChromaticFx
        PhotoshopFilterType.GLOW_FX -> FltGlowFx
        PhotoshopFilterType.VIGNETTE_FX -> FltVignetteFx
        PhotoshopFilterType.PINCH -> FltPinch
        PhotoshopFilterType.SPHERIZE -> FltSpherize
        PhotoshopFilterType.TWIRL -> FltTwirl
        PhotoshopFilterType.WAVE -> FltWave
        PhotoshopFilterType.RIPPLE -> FltRipple
        PhotoshopFilterType.SHEAR -> FltShear
        PhotoshopFilterType.POLAR_COORDS -> FltPolarCoords
        PhotoshopFilterType.ADD_NOISE -> FltAddNoise
        PhotoshopFilterType.DESPECKLE -> FltDespeckle
        PhotoshopFilterType.DUST_SCRATCHES -> FltDustScratches
        PhotoshopFilterType.MEDIAN -> FltMedian
        PhotoshopFilterType.REDUCE_NOISE -> FltReduceNoise
        PhotoshopFilterType.MOSAIC -> FltMosaic
        PhotoshopFilterType.CRYSTALLIZE -> FltCrystallize
        PhotoshopFilterType.COLOR_HALFTONE -> FltHalftone
        PhotoshopFilterType.FACET -> FltFacet
        PhotoshopFilterType.POINTILLIZE -> FltPointillize
        PhotoshopFilterType.CLOUDS -> FltClouds
        PhotoshopFilterType.DIFF_CLOUDS -> FltDiffClouds
        PhotoshopFilterType.FIBERS -> FltFibers
        PhotoshopFilterType.LENS_FLARE -> FltLensFlare
        PhotoshopFilterType.LIGHTING_FX -> FltLightingFx
        PhotoshopFilterType.SHARPEN -> FltSharpen
        PhotoshopFilterType.SHARPEN_EDGES -> FltSharpenEdges
        PhotoshopFilterType.SHARPEN_MORE -> FltSharpenMore
        PhotoshopFilterType.UNSHARP_MASK -> FltUnsharpMask
        PhotoshopFilterType.SMART_SHARPEN -> FltSmartSharpen
        PhotoshopFilterType.DIFFUSE -> FltDiffuse
        PhotoshopFilterType.EMBOSS_FILTER -> FltEmboss
        PhotoshopFilterType.FIND_EDGES -> FltFindEdges
        PhotoshopFilterType.OIL_PAINT -> FltOilPaint
        PhotoshopFilterType.SOLARIZE -> FltSolarize
        PhotoshopFilterType.WIND -> FltWind
        PhotoshopFilterType.TILES -> FltTiles
        PhotoshopFilterType.LIQUIFY_PUSH -> FltLiqPush
        PhotoshopFilterType.LIQUIFY_BLOAT -> FltLiqBloat
        PhotoshopFilterType.LIQUIFY_PUCKER -> FltLiqPucker
        PhotoshopFilterType.LIQUIFY_TWIRL -> FltLiqTwirl
        PhotoshopFilterType.HIGH_PASS -> FltHighPass
        PhotoshopFilterType.MINIMUM -> FltMinimum
        PhotoshopFilterType.MAXIMUM -> FltMaximum
        PhotoshopFilterType.OFFSET_FILTER -> FltOffset
        PhotoshopFilterType.MATERIAL_3D -> FltStyle3d
    }

    val GroupWorkspaces: ImageVector by lazy {
        icon("GroupWorkspaces") {
            // Clean Workspaces / grouped squares icon
            circleOutline(6.5f, 16.5f, 3.2f)
            circleOutline(17.5f, 16.5f, 3.2f)
            circleOutline(12f, 7.5f, 3.2f)
        }
    }

    val UngroupWorkspaces: ImageVector by lazy {
        icon("UngroupWorkspaces") {
            // Two separated squares + diagonal break arrow
            moveTo(3.5f, 3.5f); lineTo(11f, 3.5f); lineTo(11f, 11f); lineTo(3.5f, 11f); close()
            moveTo(13f, 13f); lineTo(20.5f, 13f); lineTo(20.5f, 20.5f); lineTo(13f, 20.5f); close()
            moveTo(14.5f, 5f); lineTo(19f, 5f); lineTo(19f, 9.5f)
            moveTo(9.5f, 19f); lineTo(5f, 19f); lineTo(5f, 14.5f)
        }
    }

    val Link: ImageVector by lazy {
        icon("Link") {
            moveTo(10.2f, 13.8f); lineTo(13.8f, 10.2f)
            moveTo(9f, 15f)
            lineTo(7.2f, 16.8f)
            curveTo(5.6f, 18.4f, 5.6f, 20.2f, 7.2f, 20.2f)
            curveTo(8.8f, 20.2f, 10.6f, 18.4f, 12.2f, 16.8f)
            lineTo(13.5f, 15.5f)
            moveTo(15f, 9f)
            lineTo(16.8f, 7.2f)
            curveTo(18.4f, 5.6f, 18.4f, 3.8f, 16.8f, 3.8f)
            curveTo(15.2f, 3.8f, 13.4f, 5.6f, 11.8f, 7.2f)
            lineTo(10.5f, 8.5f)
        }
    }

    val FolderOpen: ImageVector by lazy {
        icon("FolderOpen") {
            moveTo(3f, 6f); lineTo(9f, 6f); lineTo(11f, 8f); lineTo(19f, 8f); lineTo(19f, 10.5f)
            moveTo(3f, 6f); lineTo(3f, 18.5f); lineTo(18.5f, 18.5f); lineTo(21.5f, 11f); lineTo(6f, 11f); lineTo(3f, 18.5f)
        }
    }

    val GridView: ImageVector by lazy {
        icon("GridView") {
            moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close()
            moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close()
            moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close()
            moveTo(14f, 14f); lineTo(20f, 14f); lineTo(20f, 20f); lineTo(14f, 20f); close()
        }
    }

    val EjectFromFolder: ImageVector by lazy {
        icon("EjectFromFolder") {
            moveTo(9f, 20f); lineTo(4.5f, 20f); lineTo(4.5f, 4f); lineTo(9f, 4f)
            moveTo(11f, 12f); lineTo(20f, 12f)
            moveTo(16.5f, 8.5f); lineTo(20f, 12f); lineTo(16.5f, 15.5f)
        }
    }

    val QrCode: ImageVector by lazy {
        icon("QrCode") {
            moveTo(3f, 3f); lineTo(10f, 3f); lineTo(10f, 10f); lineTo(3f, 10f); close()
            moveTo(14f, 3f); lineTo(21f, 3f); lineTo(21f, 10f); lineTo(14f, 10f); close()
            moveTo(3f, 14f); lineTo(10f, 14f); lineTo(10f, 21f); lineTo(3f, 21f); close()
            moveTo(14f, 14f); lineTo(17f, 14f); moveTo(20f, 14f); lineTo(21f, 14f)
            moveTo(14f, 18f); lineTo(18f, 18f); moveTo(20f, 17f); lineTo(21f, 21f)
        }
    }

    val VideoPlay: ImageVector by lazy {
        icon("VideoPlay") {
            moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 19f); lineTo(3f, 19f); close()
            moveTo(10f, 9f); lineTo(15.5f, 12f); lineTo(10f, 15f); close()
        }
    }

    val ResizeMagic: ImageVector by lazy {
        icon("ResizeMagic") {
            moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f)
            moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f)
            moveTo(4f, 4f); lineTo(10f, 10f)
            moveTo(20f, 20f); lineTo(14f, 14f)
            moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f)
        }
    }

    val BrandKit: ImageVector by lazy {
        icon("BrandKit") {
            moveTo(4f, 7f); lineTo(20f, 7f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
            moveTo(4f, 12f); lineTo(20f, 12f)
        }
    }

    val PrintBleed: ImageVector by lazy {
        icon("PrintBleed") {
            moveTo(6f, 2f); lineTo(6f, 22f)
            moveTo(18f, 2f); lineTo(18f, 22f)
            moveTo(2f, 6f); lineTo(22f, 6f)
            moveTo(2f, 18f); lineTo(22f, 18f)
        }
    }

    val TemplateStore: ImageVector by lazy {
        icon("TemplateStore") {
            moveTo(3f, 4f); lineTo(21f, 4f); lineTo(21f, 9f); lineTo(3f, 9f); close()
            moveTo(3f, 12f); lineTo(11f, 12f); lineTo(11f, 20f); lineTo(3f, 20f); close()
            moveTo(14f, 12f); lineTo(21f, 12f); lineTo(21f, 20f); lineTo(14f, 20f); close()
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            moveTo(12f, 4f); lineTo(12f, 15f)
            moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
            moveTo(4f, 17f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 17f)
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            moveTo(20f, 11f)
            curveTo(19.5f, 7f, 16.1f, 4f, 12f, 4f)
            curveTo(8.5f, 4f, 5.5f, 6.2f, 4.4f, 9.3f)
            moveTo(20f, 4.5f); lineTo(20f, 11f); lineTo(13.5f, 11f)
            moveTo(4f, 13f)
            curveTo(4.5f, 17f, 7.9f, 20f, 12f, 20f)
            curveTo(15.5f, 20f, 18.5f, 17.8f, 19.6f, 14.7f)
            moveTo(4f, 19.5f); lineTo(4f, 13f); lineTo(10.5f, 13f)
        }
    }

    val SettingsGear: ImageVector by lazy {
        icon("SettingsGear") {
            // Center circle (octagonal smooth approximation) + gear teeth
            moveTo(12f, 8.8f)
            curveTo(13.8f, 8.8f, 15.2f, 10.2f, 15.2f, 12f)
            curveTo(15.2f, 13.8f, 13.8f, 15.2f, 12f, 15.2f)
            curveTo(10.2f, 15.2f, 8.8f, 13.8f, 8.8f, 12f)
            curveTo(8.8f, 10.2f, 10.2f, 8.8f, 12f, 8.8f)
            moveTo(12f, 3f); lineTo(12f, 5.5f)
            moveTo(12f, 18.5f); lineTo(12f, 21f)
            moveTo(3f, 12f); lineTo(5.5f, 12f)
            moveTo(18.5f, 12f); lineTo(21f, 12f)
            moveTo(5.6f, 5.6f); lineTo(7.4f, 7.4f)
            moveTo(16.6f, 16.6f); lineTo(18.4f, 18.4f)
            moveTo(18.4f, 5.6f); lineTo(16.6f, 7.4f)
            moveTo(7.4f, 16.6f); lineTo(5.6f, 18.4f)
        }
    }
}
