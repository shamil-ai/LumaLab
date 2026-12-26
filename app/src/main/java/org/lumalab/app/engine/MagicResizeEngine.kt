package org.lumalab.app.engine

import org.lumalab.app.engine.CanvasRenderer
import org.lumalab.app.model.*

enum class MagicResizePreset(val label: String, val width: Int, val height: Int, val tag: String) {
    SQUARE_1_1("1:1 Square", 1080, 1080, "Instagram / Post"),
    PORTRAIT_4_5("4:5 Portrait", 1080, 1350, "IG Feed"),
    STORY_9_16("9:16 Story", 1080, 1920, "Story / Status"),
    YOUTUBE_16_9("16:9 YouTube", 1920, 1080, "Thumbnail / HD"),
    A3_PRINT("A3 Print", 3508, 4961, "Print Poster"),
    A4_PRINT("A4 Print", 1240, 1754, "Poster / Print"),
    BUSINESS_CARD("Business Card", 1050, 600, "3.5 × 2 in")
}

/**
 * Proportionally repositions and scales every editable layer when adapting a page to a new aspect ratio,
 * re-measuring wrapped text heights and guaranteeing zero layer overlap or off-canvas clipping.
 */
object MagicResizeEngine {

    fun resizeProject(state: ProjectState, newW: Int, newH: Int): ProjectState {
        val oldW = state.canvasWidth.coerceAtLeast(1).toFloat()
        val oldH = state.canvasHeight.coerceAtLeast(1).toFloat()
        val clampedW = newW.coerceIn(64, 5200)
        val clampedH = newH.coerceIn(64, 5200)
        val targetW = clampedW.toFloat()
        val targetH = clampedH.toFloat()
        val sx = targetW / oldW
        val sy = targetH / oldH
        val uniformScale = minOf(sx, sy)

        val updatedLayers = state.layers.map { layer ->
            val nx = (layer.x / oldW) * targetW
            val ny = (layer.y / oldH) * targetH
            when (layer) {
                is TextLayer -> {
                    val sized = layer.copy(
                        x = nx,
                        y = ny,
                        width = (layer.width * sx).coerceAtLeast(80f),
                        areaHeight = 0f,
                        fontSize = (layer.fontSize * uniformScale).coerceIn(10f, 600f)
                    )
                    sized.copy(height = CanvasRenderer.measureTextLayerHeight(sized))
                }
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

        val resized = state.copy(
            canvasWidth = clampedW,
            canvasHeight = clampedH,
            layers = updatedLayers
        )
        return AiToolExecutor.enforceLayoutGeometry(resized)
    }
}
