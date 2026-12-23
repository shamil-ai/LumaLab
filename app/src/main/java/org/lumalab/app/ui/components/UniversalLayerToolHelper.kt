package org.lumalab.app.ui.components

import org.lumalab.app.model.*

/**
 * Uniform accessor & mutator helpers so universal tools (Adjust, Filter, Texture,
 * Inner Shadow, Color Overlay, Erase Color, 3D Shape) work across ALL visual layers
 * cleanly without duplicating giant when-branches inside BottomGlassDock.kt.
 */
internal object UniversalLayerToolHelper {

    fun supportsLayerAdjust(layer: CanvasLayer?): Boolean =
        layer is ImageLayer || layer is ShapeLayer || layer is TextLayer ||
            layer is VectorLayer || layer is DrawingLayer || layer is BezierLayer ||
            layer is ArrowLayer || layer is GroupLayer

    fun supportsLayerFilter(layer: CanvasLayer?): Boolean = supportsLayerAdjust(layer)

    fun supportsUniversalVisualTools(layer: CanvasLayer?): Boolean =
        layer is ImageLayer || layer is ShapeLayer || layer is VectorLayer ||
            layer is DrawingLayer || layer is BezierLayer || layer is ArrowLayer ||
            layer is GroupLayer

    fun getAdjustments(layer: CanvasLayer?): ProAdjustments = when (layer) {
        is ImageLayer -> layer.adjustments
        is ShapeLayer -> layer.adjustments
        is TextLayer -> layer.adjustments
        is VectorLayer -> layer.adjustments
        is DrawingLayer -> layer.adjustments
        is BezierLayer -> layer.adjustments
        is ArrowLayer -> layer.adjustments
        is GroupLayer -> layer.adjustments
        else -> ProAdjustments()
    }

    fun setAdjustments(layer: CanvasLayer, next: ProAdjustments): CanvasLayer = when (layer) {
        is ImageLayer -> layer.copy(adjustments = next)
        is ShapeLayer -> layer.copy(adjustments = next)
        is TextLayer -> layer.copy(adjustments = next)
        is VectorLayer -> layer.copy(adjustments = next)
        is DrawingLayer -> layer.copy(adjustments = next)
        is BezierLayer -> layer.copy(adjustments = next)
        is ArrowLayer -> layer.copy(adjustments = next)
        is GroupLayer -> layer.copy(adjustments = next)
        else -> layer
    }

    fun getFilter(layer: CanvasLayer?): PhotoshopFilterConfig = when (layer) {
        is ImageLayer -> layer.psFilter
        is ShapeLayer -> layer.psFilter
        is TextLayer -> layer.psFilter
        is VectorLayer -> layer.psFilter
        is DrawingLayer -> layer.psFilter
        is BezierLayer -> layer.psFilter
        is ArrowLayer -> layer.psFilter
        is GroupLayer -> layer.psFilter
        else -> PhotoshopFilterConfig()
    }

    fun setFilter(layer: CanvasLayer, next: PhotoshopFilterConfig): CanvasLayer = when (layer) {
        is ImageLayer -> layer.copy(psFilter = next)
        is ShapeLayer -> layer.copy(psFilter = next)
        is TextLayer -> layer.copy(psFilter = next)
        is VectorLayer -> layer.copy(psFilter = next)
        is DrawingLayer -> layer.copy(psFilter = next)
        is BezierLayer -> layer.copy(psFilter = next)
        is ArrowLayer -> layer.copy(psFilter = next)
        is GroupLayer -> layer.copy(psFilter = next)
        else -> layer
    }

    fun getTexture(layer: CanvasLayer?): Triple<String?, Float, Boolean> = when (layer) {
        is TextLayer -> Triple(layer.texturePath, layer.textureScale, layer.textureMaintainRatio)
        is ShapeLayer -> Triple(layer.texturePath, layer.textureScale, layer.textureMaintainRatio)
        is ImageLayer -> Triple(layer.texturePath, layer.textureScale, layer.textureMaintainRatio)
        is VectorLayer -> Triple(layer.texturePath, layer.textureScale, layer.textureMaintainRatio)
        is DrawingLayer -> Triple(layer.texturePath, layer.textureScale, layer.textureMaintainRatio)
        is BezierLayer -> Triple(layer.texturePath, layer.textureScale, layer.textureMaintainRatio)
        is ArrowLayer -> Triple(layer.texturePath, layer.textureScale, layer.textureMaintainRatio)
        is GroupLayer -> Triple(layer.texturePath, layer.textureScale, layer.textureMaintainRatio)
        else -> Triple(null, 1f, true)
    }

    fun setTexture(
        layer: CanvasLayer,
        path: String? = getTexture(layer).first,
        scale: Float = getTexture(layer).second,
        maintainRatio: Boolean = getTexture(layer).third
    ): CanvasLayer = when (layer) {
        is TextLayer -> layer.copy(texturePath = path, textureScale = scale, textureMaintainRatio = maintainRatio)
        is ShapeLayer -> layer.copy(texturePath = path, textureScale = scale, textureMaintainRatio = maintainRatio)
        is ImageLayer -> layer.copy(texturePath = path, textureScale = scale, textureMaintainRatio = maintainRatio)
        is VectorLayer -> layer.copy(texturePath = path, textureScale = scale, textureMaintainRatio = maintainRatio)
        is DrawingLayer -> layer.copy(texturePath = path, textureScale = scale, textureMaintainRatio = maintainRatio)
        is BezierLayer -> layer.copy(texturePath = path, textureScale = scale, textureMaintainRatio = maintainRatio)
        is ArrowLayer -> layer.copy(texturePath = path, textureScale = scale, textureMaintainRatio = maintainRatio)
        is GroupLayer -> layer.copy(texturePath = path, textureScale = scale, textureMaintainRatio = maintainRatio)
        else -> layer
    }

    fun getInnerShadow(layer: CanvasLayer?): ShadowConfig? = when (layer) {
        is TextLayer -> layer.innerShadow
        is ShapeLayer -> layer.innerShadow
        is ImageLayer -> layer.innerShadow
        is VectorLayer -> layer.innerShadow
        is DrawingLayer -> layer.innerShadow
        is BezierLayer -> layer.innerShadow
        is ArrowLayer -> layer.innerShadow
        is GroupLayer -> layer.innerShadow
        else -> null
    }

    fun setInnerShadow(layer: CanvasLayer, s: ShadowConfig): CanvasLayer = when (layer) {
        is TextLayer -> layer.copy(innerShadow = s)
        is ShapeLayer -> layer.copy(innerShadow = s)
        is ImageLayer -> layer.copy(innerShadow = s)
        is VectorLayer -> layer.copy(innerShadow = s)
        is DrawingLayer -> layer.copy(innerShadow = s)
        is BezierLayer -> layer.copy(innerShadow = s)
        is ArrowLayer -> layer.copy(innerShadow = s)
        is GroupLayer -> layer.copy(innerShadow = s)
        else -> layer
    }

    fun getColorOverlay(layer: CanvasLayer?): Pair<Int?, GradientConfig?> = when (layer) {
        is ImageLayer -> layer.colorOverlay to layer.colorOverlayGradient
        is ShapeLayer -> layer.colorOverlay to layer.colorOverlayGradient
        is VectorLayer -> layer.colorOverlay to layer.colorOverlayGradient
        is DrawingLayer -> layer.colorOverlay to layer.colorOverlayGradient
        is BezierLayer -> layer.colorOverlay to layer.colorOverlayGradient
        is ArrowLayer -> layer.colorOverlay to layer.colorOverlayGradient
        is GroupLayer -> layer.colorOverlay to layer.colorOverlayGradient
        else -> null to null
    }

    fun setColorOverlay(layer: CanvasLayer, solid: Int?, gradient: GradientConfig?): CanvasLayer = when (layer) {
        is ImageLayer -> layer.copy(colorOverlay = solid, colorOverlayGradient = gradient)
        is ShapeLayer -> layer.copy(colorOverlay = solid, colorOverlayGradient = gradient)
        is VectorLayer -> layer.copy(colorOverlay = solid, colorOverlayGradient = gradient)
        is DrawingLayer -> layer.copy(colorOverlay = solid, colorOverlayGradient = gradient)
        is BezierLayer -> layer.copy(colorOverlay = solid, colorOverlayGradient = gradient)
        is ArrowLayer -> layer.copy(colorOverlay = solid, colorOverlayGradient = gradient)
        is GroupLayer -> layer.copy(colorOverlay = solid, colorOverlayGradient = gradient)
        else -> layer
    }

    fun getEraseColor(layer: CanvasLayer?): Pair<Boolean, List<EraseColorRule>> = when (layer) {
        is ImageLayer -> layer.eraseColorEnabled to layer.eraseColorRules
        is ShapeLayer -> layer.eraseColorEnabled to layer.eraseColorRules
        is VectorLayer -> layer.eraseColorEnabled to layer.eraseColorRules
        is DrawingLayer -> layer.eraseColorEnabled to layer.eraseColorRules
        is BezierLayer -> layer.eraseColorEnabled to layer.eraseColorRules
        is ArrowLayer -> layer.eraseColorEnabled to layer.eraseColorRules
        is GroupLayer -> layer.eraseColorEnabled to layer.eraseColorRules
        else -> false to emptyList()
    }

    fun setEraseColor(layer: CanvasLayer, enabled: Boolean, rules: List<EraseColorRule>): CanvasLayer = when (layer) {
        is ImageLayer -> layer.copy(eraseColorEnabled = enabled, eraseColorRules = rules)
        is ShapeLayer -> layer.copy(eraseColorEnabled = enabled, eraseColorRules = rules)
        is VectorLayer -> layer.copy(eraseColorEnabled = enabled, eraseColorRules = rules)
        is DrawingLayer -> layer.copy(eraseColorEnabled = enabled, eraseColorRules = rules)
        is BezierLayer -> layer.copy(eraseColorEnabled = enabled, eraseColorRules = rules)
        is ArrowLayer -> layer.copy(eraseColorEnabled = enabled, eraseColorRules = rules)
        is GroupLayer -> layer.copy(eraseColorEnabled = enabled, eraseColorRules = rules)
        else -> layer
    }

    fun getLayer3D(layer: CanvasLayer?): Layer3DConfig? = when (layer) {
        is ShapeLayer -> layer.effectiveLayer3DConfig()
        is ImageLayer -> layer.layer3d
        is VectorLayer -> layer.layer3d
        is DrawingLayer -> layer.layer3d
        is BezierLayer -> layer.layer3d
        is ArrowLayer -> layer.layer3d
        is GroupLayer -> layer.layer3d
        else -> null
    }

    fun setLayer3D(layer: CanvasLayer, cfg: Layer3DConfig): CanvasLayer = when (layer) {
        is ShapeLayer -> layer.copy(layer3d = cfg, depth3d = if (cfg.enabled) cfg.depth else 0f)
        is ImageLayer -> layer.copy(layer3d = cfg)
        is VectorLayer -> layer.copy(layer3d = cfg)
        is DrawingLayer -> layer.copy(layer3d = cfg)
        is BezierLayer -> layer.copy(layer3d = cfg)
        is ArrowLayer -> layer.copy(layer3d = cfg)
        is GroupLayer -> layer.copy(layer3d = cfg)
        else -> layer
    }

    fun getShapeMask(layer: CanvasLayer?): ShapeMaskConfig = when (layer) {
        is ImageLayer -> layer.shapeMask
        is TextLayer -> layer.shapeMask
        is ShapeLayer -> layer.shapeMask
        is VectorLayer -> layer.shapeMask
        is DrawingLayer -> layer.shapeMask
        is BezierLayer -> layer.shapeMask
        is ArrowLayer -> layer.shapeMask
        else -> ShapeMaskConfig()
    }

    fun getBezierMask(layer: CanvasLayer?): BezierMaskConfig = when (layer) {
        is ImageLayer -> layer.bezierMask
        is TextLayer -> layer.bezierMask
        is ShapeLayer -> layer.bezierMask
        is VectorLayer -> layer.bezierMask
        is DrawingLayer -> layer.bezierMask
        is BezierLayer -> layer.bezierMask
        is ArrowLayer -> layer.bezierMask
        else -> BezierMaskConfig()
    }

    fun getRasterMask(layer: CanvasLayer?): RasterMaskConfig = when (layer) {
        is ImageLayer -> layer.rasterMask
        is TextLayer -> layer.rasterMask
        is ShapeLayer -> layer.rasterMask
        is VectorLayer -> layer.rasterMask
        is DrawingLayer -> layer.rasterMask
        is BezierLayer -> layer.rasterMask
        is ArrowLayer -> layer.rasterMask
        else -> RasterMaskConfig()
    }

    fun setClipAdjust(layer: CanvasLayer, panX: Float, panY: Float, zoom: Float): CanvasLayer = when (layer) {
        is ImageLayer -> layer.copy(clipPanX = panX, clipPanY = panY, clipZoom = zoom)
        is TextLayer -> layer.copy(clipPanX = panX, clipPanY = panY, clipZoom = zoom)
        is ShapeLayer -> layer.copy(clipPanX = panX, clipPanY = panY, clipZoom = zoom)
        is VectorLayer -> layer.copy(clipPanX = panX, clipPanY = panY, clipZoom = zoom)
        is DrawingLayer -> layer.copy(clipPanX = panX, clipPanY = panY, clipZoom = zoom)
        is BezierLayer -> layer.copy(clipPanX = panX, clipPanY = panY, clipZoom = zoom)
        is ArrowLayer -> layer.copy(clipPanX = panX, clipPanY = panY, clipZoom = zoom)
        is GroupLayer -> layer.copy(clipPanX = panX, clipPanY = panY, clipZoom = zoom)
        else -> layer
    }
}
