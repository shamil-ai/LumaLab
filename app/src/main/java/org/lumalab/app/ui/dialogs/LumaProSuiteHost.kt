package org.lumalab.app.ui.dialogs

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lumalab.app.engine.*
import org.lumalab.app.model.*
import org.lumalab.app.state.LumaViewModel
import org.lumalab.app.ui.components.PosterBackgroundDialog
import java.io.File
import java.io.FileOutputStream

enum class ProSuiteDialogType {
    NONE,
    POSTER_BG,
    UPSCALE_4K,
    EXTRACT_POSTER_BG,
    QR_GENERATOR,
    BRAND_KIT,
    OFFLINE_BG_REMOVE,
    BULK_GENERATOR,
    MOCKUP_STUDIO,
    MAGIC_RESIZE,
    TEMPLATE_STORE,
    ANIMATION_STUDIO
}

@Composable
fun LumaProSuiteHost(
    activeDialog: ProSuiteDialogType,
    project: ProjectState,
    vm: LumaViewModel,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    when (activeDialog) {
        ProSuiteDialogType.NONE -> Unit
        ProSuiteDialogType.POSTER_BG -> {
            PosterBackgroundDialog(
                canvasWidth = project.canvasWidth,
                canvasHeight = project.canvasHeight,
                onApplyBackgroundPath = { path ->
                    vm.setBackground(CanvasBackground.Image(path))
                    vm.showMessage("Poster background applied")
                },
                onDismiss = onDismiss
            )
        }
        ProSuiteDialogType.UPSCALE_4K -> {
            val selImg = project.selectedLayer as? ImageLayer
            val initBmp by produceState<Bitmap?>(initialValue = null, key1 = selImg?.imagePath) {
                value = withContext(Dispatchers.IO) {
                    selImg?.let { BitmapUtils.getCachedBitmap(it.imagePath, 1600, allowSyncDecode = true) }
                }
            }
            Upscale4KDialog(
                initialSource = initBmp,
                onApplyToCanvas = { outBmp ->
                    scope.launch(Dispatchers.IO) {
                        val path = BitmapUtils.saveBitmapAsProjectAsset(ctx, outBmp)
                        withContext(Dispatchers.Main) {
                            if (path != null) {
                                if (selImg != null) {
                                    vm.updateSelectedImage(true) { it.copy(imagePath = path) }
                                } else {
                                    vm.addImageAssetLayer(path, "4K Upscaled")
                                }
                                vm.showMessage("4K Upscaled image applied!")
                            }
                        }
                    }
                },
                onDismiss = onDismiss
            )
        }
        ProSuiteDialogType.EXTRACT_POSTER_BG -> {
            val selImg = project.selectedLayer as? ImageLayer
            val initBmp by produceState<Bitmap?>(initialValue = null, key1 = selImg?.imagePath) {
                value = withContext(Dispatchers.IO) {
                    selImg?.let { BitmapUtils.getCachedBitmap(it.imagePath, 1400, allowSyncDecode = true) }
                }
            }
            PosterBgExtractorDialog(
                initialPoster = initBmp,
                onSetAsCanvasBg = { path ->
                    vm.setBackground(CanvasBackground.Image(path))
                    vm.showMessage("Clean poster background applied!")
                },
                onDismiss = onDismiss
            )
        }
        ProSuiteDialogType.QR_GENERATOR -> {
            QrCodeGeneratorDialog(
                canvasWidth = project.canvasWidth,
                canvasHeight = project.canvasHeight,
                onInsertQrVector = { vl ->
                    vm.addDirectLayer(vl)
                    vm.showMessage("Vector QR Code added")
                },
                onDismiss = onDismiss
            )
        }
        ProSuiteDialogType.BRAND_KIT -> {
            BrandKitDialog(
                onInsertLogo = { logoPath ->
                    vm.addImageAssetLayer(logoPath, "Brand Logo")
                },
                onApplyColorToSelected = { col ->
                    vm.updateSelectedLayer(true) { l ->
                        when (l) {
                            is TextLayer -> l.copy(color = col)
                            is ShapeLayer -> l.copy(fillColor = col, fillGradient = null)
                            is VectorLayer -> l.copy(fillColorOverride = col)
                            is ArrowLayer -> l.copy(fillColor = col, fillGradient = null)
                            is BezierLayer -> l.copy(fillColor = col, fillEnabled = true)
                            is ImageLayer -> l.copy(colorOverlay = col)
                            else -> l
                        }
                    }
                },
                onAttachLinkToSelected = { link ->
                    vm.updateSelectedLayer(true) { it.withCommon(linkUrl = link) }
                    vm.showMessage("Attached Brand link to layer")
                },
                onDismiss = onDismiss
            )
        }
        ProSuiteDialogType.OFFLINE_BG_REMOVE -> {
            val selImg = project.selectedLayer as? ImageLayer
            val srcBmp by produceState<Bitmap?>(initialValue = null, key1 = selImg?.imagePath) {
                value = withContext(Dispatchers.IO) {
                    selImg?.let { BitmapUtils.getCachedBitmap(it.imagePath, 1280, allowSyncDecode = true) }
                }
            }
            val bmp = srcBmp
            if (selImg != null && bmp != null && !bmp.isRecycled) {
                OfflineBgRemoveDialog(
                    sourceBitmap = bmp,
                    onApplyCutout = { cutout ->
                        vm.commitEditedImageBitmap(selImg.id, cutout)
                    },
                    onDismiss = onDismiss
                )
            } else {
                LaunchedEffect(Unit) {
                    vm.showMessage("Select an Image layer first")
                    onDismiss()
                }
            }
        }
        ProSuiteDialogType.BULK_GENERATOR -> {
            BulkGeneratorDialog(project = project, onDismiss = onDismiss)
        }
        ProSuiteDialogType.MOCKUP_STUDIO -> {
            MockupStudioDialog(
                project = project,
                onApplyToCanvas = { bmp ->
                    vm.applyMockupBitmap(bmp, replaceSelected = project.selectedLayer is ImageLayer)
                },
                onAddAsLayer = { bmp ->
                    vm.applyMockupBitmap(bmp, replaceSelected = false)
                },
                onDismiss = onDismiss
            )
        }
        ProSuiteDialogType.MAGIC_RESIZE -> {
            MagicResizeDialog(
                currentW = project.canvasWidth,
                currentH = project.canvasHeight,
                onApplyResize = { nw, nh ->
                    vm.applyMagicResize(nw, nh)
                },
                onDismiss = onDismiss
            )
        }
        ProSuiteDialogType.TEMPLATE_STORE -> {
            TemplateStoreDialog(
                onOpenTemplate = { loaded ->
                    vm.loadDirectProjectState(loaded, loaded.projectName)
                },
                onDismiss = onDismiss
            )
        }
        ProSuiteDialogType.ANIMATION_STUDIO -> {
            AnimationStudioDialog(
                project = project,
                onUpdateLayerAnim = { lid, anim, dur, del ->
                    vm.updateLayerAnimation(lid, anim, dur, del)
                },
                onDismiss = onDismiss
            )
        }
    }
}
