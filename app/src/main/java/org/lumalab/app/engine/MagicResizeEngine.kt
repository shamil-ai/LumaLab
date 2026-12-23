package org.lumalab.app.engine

import org.lumalab.app.model.*

enum class MagicResizePreset(val label: String, val width: Int, val height: Int, val tag: String) {
    SQUARE_1_1("1:1 Square", 1080, 1080, "Instagram / Post"),
    PORTRAIT_4_5("4:5 Portrait", 1080, 1350, "IG Feed"),
    STORY_9_16("9:16 Story", 1080, 1920, "Reels / WhatsApp"),
    YOUTUBE_16_9("16:9 YouTube", 1920, 1080, "Thumbnail / HD"),
    A4_PRINT("A4 Print", 1240, 1754, "Poster / Print"),
    BUSINESS_CARD("Business Card", 1050, 600, "3.5 × 2 in")
}

/**
 * Proportionally repositions and scales every layer when adapting a page to a new aspect ratio.
 */
object MagicResizeEngine {

    fun resizeProject(state: ProjectState, newW: Int, newH: Int): ProjectState {
        val oldW = state.canvasWidth.coerceAtLeast(1).toFloat()
        val oldH = state.canvasHeight.coerceAtLeast(1).toFloat()
        val targetW = newW.coerceIn(64, 4096).toFloat()
        val targetH = newH.coerceIn(64, 4096).toFloat()
        val sx = targetW / oldW
        val sy = targetH / oldH
        val uniformScale = minOf(sx, sy)

        val updatedLayers = state.layers.map { layer ->
            val nx = (layer.x / oldW) * targetW
            val ny = (layer.y / oldH) * targetH
            when (layer) {
                is TextLayer -> layer.copy(
                    x = nx,
                    y = ny,
                    width = (layer.width * sx).coerceAtLeast(48f),
                    height = (layer.height * sy).coerceAtLeast(24f),
                    fontSize = (layer.fontSize * uniformScale).coerceIn(8f, 600f)
                )
                is GroupLayer -> layer.copy(
                    x = nx,
                    y = ny,
                    width = layer.width * sx,
                    height = layer.height * sy
                )
                else -> layer.withTransform(
                    x = nx,
                    y = ny,
                    scaleX = layer.scaleX * uniformScale,
                    scaleY = layer.scaleY * uniformScale,
                    rotation = layer.rotation
                )
            }
        }

        return state.copy(
            canvasWidth = newW.coerceIn(64, 4096),
            canvasHeight = newH.coerceIn(64, 4096),
            layers = updatedLayers
        )
    }
}
