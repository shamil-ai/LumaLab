package org.lumalab.app.state

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lumalab.app.engine.*
import org.lumalab.app.model.*
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ImportTarget {
    LAYER,
    BACKGROUND,
    TEXTURE
}

enum class PastePlacementMode {
    SMART,
    IN_PLACE,
    CENTERED
}

sealed interface PendingImportProject {
    val displayName: String
    data class LocalFile(val file: File, override val displayName: String) : PendingImportProject
    data class ContentUri(val uri: Uri, override val displayName: String) : PendingImportProject
}

enum class ToolKey {
    NONE,
    // Text tools
    TEXT_STYLES, TEXT_PADDING, TEXT_FONT, TEXT_SIZE, TEXT_COLOR, TEXT_STYLE, TEXT_FORMAT, TEXT_ALIGN,
    TEXT_SPACING, TEXT_LINE_SPACING, TEXT_BACKGROUND, TEXT_STROKE, TEXT_SHADOW,
    TEXT_INNER_SHADOW, TEXT_EMBOSS, TEXT_FILTER, TEXT_OPACITY, TEXT_ROTATE, TEXT_3D_ROTATE,
    TEXT_3D_DEPTH, TEXT_3D_SHADOW, TEXT_REFLECTION, TEXT_PERSPECTIVE, TEXT_CURVE,
    TEXT_TEXTURE, TEXT_WRAP, TEXT_COLUMNS,
    // Element / Image / Shape tools
    SHAPE_PICKER, STICKER_PICKER, BEZIER_EDITOR, ARROW_EDITOR, IMAGE_TO_VECTOR,
    LAYER_COLOR, LAYER_COLOR_OVERLAY, LAYER_TEXTURE, LAYER_CORNERS, LAYER_BLENDING, LAYER_FILTER, LAYER_ADJUST,
    LAYER_SIZE, LAYER_OPACITY, LAYER_STROKE, LAYER_SHADOW, LAYER_INNER_SHADOW,
    LAYER_EMBOSS, LAYER_ROTATE, LAYER_3D_ROTATE, LAYER_3D_SHAPE, LAYER_PERSPECTIVE,
    LAYER_POSITION, LAYER_RELATIVE_POS, LAYER_ERASE_COLOR, LAYER_TEXT_WRAP, LAYER_LINK,
    // Background tools
    BG_COLOR, BG_SIZE, BG_PAGE_LAYOUT,
    // Effects tools
    FX_ROTATE, FX_ADJUST,
    FX_VIGNETTE, FX_NOISE, FX_STRIPES,
    FX_BRIGHTNESS, FX_CONTRAST, FX_HUE, FX_SATURATION
}

@Immutable
data class OperationProgress(
    val title: String,
    val step: String,
    val fraction: Float
)

@Immutable
data class FileErrorReport(
    val title: String,
    val message: String,
    val diagnosticLog: String
)

@Immutable
data class LiveTransformPreview(
    val layerId: String,
    val x: Float,
    val y: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotation: Float,
    val pendingTextFontSize: Float? = null
)

enum class BatchToolMode {
    NONE, POSITION, ROTATE, REL_SIZE, REL_POS, OPACITY
}

@Immutable
data class LumaUiState(
    val isSplashFinished: Boolean = true,
    val isStartupReady: Boolean = true,
    val activeTab: BottomTab = BottomTab.TEXT,
    val activeTool: ToolKey = ToolKey.NONE,
    val isZoomMode: Boolean = false,
    val autoResetZoomOnOff: Boolean = false,
    val zoomLevelPercent: Int = 100,
    val resetZoomTrigger: Int = 0,
    val isRulerEnabled: Boolean = false,
    val rulerUnit: RulerUnit = RulerUnit.PIXELS,
    val isGridEnabled: Boolean = false,
    val isGridEditMode: Boolean = false,
    val isPreviewMode: Boolean = false,
    val gridConfig: GridConfig = GridConfig(),
    val selectedGuide: SelectedGuide? = null,
    val showGuidePositionDialog: Boolean = false,
    val rulerVerticalGuides: List<Float> = emptyList(),
    val rulerHorizontalGuides: List<Float> = emptyList(),
    val selectedRulerGuide: SelectedRulerGuide? = null,
    val isLayerDrawerOpen: Boolean = false,
    val batchToolMode: BatchToolMode = BatchToolMode.NONE,
    val multiSelectedIds: Set<String> = emptySet(),
    val isMultiSelectMode: Boolean = false,
    val isBatchMenuExpanded: Boolean = false,
    val isFullscreenMode: Boolean = false,
    val isDrawMode: Boolean = false,
    val drawColor: Int = 0xFF38BDF8.toInt(),
    val drawSize: Float = 14f,
    val drawIsEraser: Boolean = false,
    val drawSmoothness: Float = 0.5f,
    val drawFillInside: Boolean = false,
    val drawIsDashed: Boolean = false,
    val drawIsNeon: Boolean = false,
    val drawNeonRadius: Float = 12f,
    val bezierEditMode: Int = 0, // 0=Move, 1=Add Node, 2=Delete Node
    val bezierTextMode: Boolean = false,
    val selectedBezierNodeIdx: Int? = null,
    // Modals & Full-screen Editors
    val showTextInputDialog: Boolean = false,
    val editingTextLayerId: String? = null,
    val showExportSheet: Boolean = false,
    val showCropDialog: Boolean = false,
    val cropIsForBackground: Boolean = false,
    val pendingImportCropBitmap: Bitmap? = null,
    val pendingImportTarget: ImportTarget = ImportTarget.LAYER,
    val pendingImportReplaceLayerId: String? = null,
    val showCustomBgSizeDialog: Boolean = false,
    val showSaveProjectDialog: Boolean = false,
    val showSaveLlpDialog: Boolean = false,
    val showGridSettingsDialog: Boolean = false,
    val showFontDialog: Boolean = false,
    val showBezierFontDialog: Boolean = false,
    val showStickerBrowserDialog: Boolean = false,
    val showBgGalleryDialog: Boolean = false,
    val showTextStylesDialog: Boolean = false,
    val showProjectBrowserDialog: Boolean = false,
    val showStorageImportDialog: Boolean = false,
    val isPageRailExpanded: Boolean = false,
    val showQuoteDialog: Boolean = false,
    val showAboutDialog: Boolean = false,
    val showAiStudioDialog: Boolean = false,
    val aiBusy: Boolean = false,
    val aiStatusMessage: String? = null,
    val aiLiveSteps: List<AiChatStep> = emptyList(),
    val aiTileProgressText: String? = null,
    val aiChatMessages: List<AiChatMessage> = emptyList(),
    val currentAiSessionId: String = java.util.UUID.randomUUID().toString().take(8),
    val showRecoverSessionDialog: Boolean = false,
    val showProAdjustSheet: Boolean = false,
    val proAdjustForLayer: Boolean = false,
    val adjustmentPreviewBitmap: Bitmap? = null,
    val showEraseEditor: Boolean = false,
    val showModernEraseEditor: Boolean = false,
    val isEraseLoupeActive: Boolean = false,
    val eraseLoupeRuleIndex: Int = 0,
    val isMaskEditMode: Boolean = false,
    val maskEditTabIsBezier: Boolean = false,
    val maskEditMode: Int = 0, // 0=Shape, 1=Bezier, 2=Brush
    val maskBrushSize: Float = 42f,
    val maskBrushHardness: Float = 0.75f,
    val maskBrushReveal: Boolean = false,
    val filterBrushActive: Boolean = false,
    val filterBrushSize: Float = 48f,
    val filterBrushEraser: Boolean = false,
    // Bundled & Saved Libraries
    val savedProjects: List<SavedProjectMeta> = emptyList(),
    val isScanningProjects: Boolean = false,
    val bundledFonts: List<FontEntry> = FontManager.builtInFonts,
    val userCustomFonts: List<FontEntry> = emptyList(),
    val recentFontKeys: List<String> = emptyList(),
    val isScanningFonts: Boolean = false,
    val scannedFontCount: Int = 0,
    val hasAllFilesAccessForFonts: Boolean = true,
    val typography: List<AssetMediaItem> = emptyList(),
    val stickers: List<AssetMediaItem> = emptyList(),
    val proStickers: List<AssetMediaItem> = emptyList(),
    val bundledBackgrounds: List<AssetMediaItem> = emptyList(),
    val plabTextStyles: List<PlabTextStyle> = emptyList(),
    val userTextStyles: List<PlabTextStyle> = emptyList(),
    val plabPresets: List<PlabPreset> = emptyList(),
    val showStoragePermissionDialog: Boolean = false,
    val currentProjectSource: String? = null,
    val currentProjectDisplayName: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isBusy: Boolean = false,
    val isOpeningProject: Boolean = false,
    val openingProjectName: String? = null,
    val operationProgress: OperationProgress? = null,
    val fileErrorReport: FileErrorReport? = null,
    val snackbarMessage: String? = null,
    val vectorizeMode: VectorizeMode = VectorizeMode.COLOR_VECTOR,
    val vectorizeColors: Int = 8,
    val vectorizeSmoothness: Float = 45f,
    val vectorizeRemoveBg: Boolean = false,
    val vectorizeThreshold: Float = 128f,
    val vectorizeInvert: Boolean = false,
    val vectorizeDespeckle: Float = 15f,
    val vectorizeGrayscale: Boolean = false,
    val vectorizeSplitGroups: Boolean = true,
    val vectorizeCornerFidelity: Float = 60f,
    val isVectorizing: Boolean = false,
    val vectorizePathCount: Int = 0,
    val vectorizePreview: VectorizeResult? = null,
    val pendingSvgShareIntent: android.content.Intent? = null,
    val svgSavedLabel: String? = null,
    val pendingImportProject: PendingImportProject? = null,
    val pendingImportStep: Int = 0, // 0=none, 1=OPEN ONLY / OPEN AND ADD, 2=confirm overwrite unsaved
    val pendingImportAddToProjects: Boolean = false
)

class LumaViewModel(application: Application) : AndroidViewModel(application) {

    private val _project = MutableStateFlow(
        ProjectState(
            projectName = "New Project",
            canvasWidth = 1080,
            canvasHeight = 1080,
            background = CanvasBackground.Image("asset:presets/new_project_cover.webp"),
            layers = emptyList(),
            selectedLayerId = null
        )
    )
    val project: StateFlow<ProjectState> = _project.asStateFlow()

    private val _zoomPercentFlow = MutableStateFlow(100)
    val zoomPercentFlow: StateFlow<Int> = _zoomPercentFlow.asStateFlow()

    private val _ui = MutableStateFlow(LumaUiState(savedProjects = MyProjectsRepository.projectsFlow.value))
    val ui: StateFlow<LumaUiState> = _ui.asStateFlow()

    private val _hasFirstCanvasRendered = MutableStateFlow(false)
    val hasFirstCanvasRendered: StateFlow<Boolean> = _hasFirstCanvasRendered.asStateFlow()

    private val _liveTransform = MutableStateFlow<LiveTransformPreview?>(null)
    val liveTransform: StateFlow<LiveTransformPreview?> = _liveTransform.asStateFlow()
    val clipboardSummary: StateFlow<ClipboardSummary?> = LumaLayerClipboard.summary

    fun updateLiveTransform(
        layerId: String,
        x: Float,
        y: Float,
        scaleX: Float,
        scaleY: Float,
        rotation: Float,
        pendingTextFontSize: Float? = null
    ) {
        _liveTransform.value = LiveTransformPreview(
            layerId = layerId,
            x = x,
            y = y,
            scaleX = CanvasRenderer.clampSignedScale(scaleX),
            scaleY = CanvasRenderer.clampSignedScale(scaleY),
            rotation = rotation,
            pendingTextFontSize = pendingTextFontSize
        )
    }

    fun commitLiveTransform() {
        val lt = _liveTransform.value ?: return
        val target = _project.value.layers.firstOrNull { it.id == lt.layerId }
        if (target != null && !target.isLocked) {
            beginGestureBatch()
            if (lt.pendingTextFontSize != null && target is TextLayer) {
                val ratio = if (target.fontSize > 1f) lt.pendingTextFontSize / target.fontSize else 1f
                commitTextCornerResize(lt.x, lt.y, ratio, anchorCornerIndex = 0)
            } else {
                updateSelectedLayerTransform(lt.x, lt.y, lt.scaleX, lt.scaleY, lt.rotation, recordHistory = false)
            }
            endGestureBatch()
        }
        _liveTransform.value = null
    }

    fun clearLiveTransform() {
        _liveTransform.value = null
    }

    private val pageUndoStacks = HashMap<String, ArrayDeque<ProjectState>>()
    private val pageRedoStacks = HashMap<String, ArrayDeque<ProjectState>>()
    private val maxHistory = 40
    private var gestureSnapshot: ProjectState? = null
    private var toolSnapshot: ProjectState? = null
    private var drawSnapshot: ProjectState? = null

    private fun activePageId(state: ProjectState = _project.value): String {
        return state.pages.getOrNull(state.currentPageIndex)?.id ?: "page_0"
    }

    private fun curUndoStack(state: ProjectState = _project.value): ArrayDeque<ProjectState> =
        pageUndoStacks.getOrPut(activePageId(state)) { ArrayDeque() }

    private fun curRedoStack(state: ProjectState = _project.value): ArrayDeque<ProjectState> =
        pageRedoStacks.getOrPut(activePageId(state)) { ArrayDeque() }

    @Volatile
    private var hasUserEditedSession: Boolean = false
    @Volatile
    private var deferredWarmupsTriggered: Boolean = false
    @Volatile
    private var pendingImportOriginalPath: String? = null

    init {
        viewModelScope.launch {
            MyProjectsRepository.projectsFlow.collect { cached ->
                if (cached.isNotEmpty() || _ui.value.savedProjects.isEmpty()) {
                    _ui.update { it.copy(savedProjects = cached) }
                }
            }
        }
        // Pre-warm ONLY the 22KB default canvas cover into memoryCache on Dispatchers.IO.
        // All non-critical warmups (OpenCV, FontManager 8750-font scan, MyProjects, AssetCache, AI, Updates)
        // are strictly deferred until AFTER the first canvas frame is visible on screen.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                BitmapUtils.getCachedBitmap(
                    path = BitmapUtils.NEW_PROJECT_COVER_PATH,
                    maxDim = minOf(DeviceTierManager.maxEffectEdgePx, DeviceTierManager.maxWorkingProxyEdgePx),
                    allowSyncDecode = true,
                    pinForProject = false,
                    preferRgb565 = true
                )
            }
            _ui.update { if (it.isStartupReady) it else it.copy(isStartupReady = true) }
        }
    }

    private fun triggerPostCanvasWarmups() {
        if (deferredWarmupsTriggered) return
        deferredWarmupsTriggered = true
        val ctx = getApplication<Application>()
        runCatching { org.lumalab.app.LumaLabApplication.instance.startDeferredWarmups() }
        viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.yield()
            runCatching { AssetCacheManager.initPreferences(ctx) }
            val recents = runCatching { FontManager.getRecentFontKeys(ctx) }.getOrDefault(emptyList())
            if (recents.isNotEmpty()) {
                _ui.update { it.copy(recentFontKeys = recents) }
            }
            refreshLibraries()
            preloadBundledAssets()
            checkForRecoverableAutosave()
        }
    }

    private fun checkForRecoverableAutosave() {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val hasRecovery = AutoSaveManager.hasUncleanRecovery(ctx)
            val internalLb = File(ctx.filesDir, "autosave.lb")
            val internalLegacy = File(ctx.filesDir, "autosave.lumalab")
            val hasInternal = (internalLb.exists() && internalLb.length() > 120L) || (internalLegacy.exists() && internalLegacy.length() > 120L)
            val hasExt = runCatching {
                PixelLabStorage.hasAllFilesAccess(ctx) &&
                    PixelLabStorage.LUMALAB_AUTOSAVE_DIR.exists() &&
                    PixelLabStorage.LUMALAB_AUTOSAVE_DIR.listFiles()?.any { d ->
                        d.isDirectory && File(d, "valid").exists() &&
                            (File(d, "lumalab_ext.json").exists() || File(d, "data.plab").exists())
                    } == true
            }.getOrDefault(false)
            if (hasRecovery || hasInternal || hasExt) {
                _ui.update { it.copy(showRecoverSessionDialog = true) }
            }
        }
    }

    fun markSplashFinished() {
        _ui.update { if (it.isSplashFinished) it else it.copy(isSplashFinished = true) }
    }

    fun markFirstCanvasReady() {
        if (!_hasFirstCanvasRendered.value) {
            _hasFirstCanvasRendered.value = true
            triggerPostCanvasWarmups()
        }
    }

    fun dismissRecoverSessionDialog(discardAutosave: Boolean = false) {
        _ui.update { it.copy(showRecoverSessionDialog = false) }
        val ctx = getApplication<Application>()
        if (discardAutosave) {
            viewModelScope.launch(Dispatchers.IO) {
                AutoSaveManager.clearRecovery(ctx)
                runCatching { File(ctx.filesDir, "autosave.lb").delete(); File(ctx.filesDir, "autosave.lumalab").delete() }
            }
        }
    }

    fun saveAutosaveNow() {
        if (!hasUserEditedSession) return
        val ctx = getApplication<Application>()
        val latest = _project.value
        autosaveJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            AutoSaveManager.saveRecoverySnapshot(ctx, latest)
            ProjectSerializer.saveAutosave(ctx, latest)
        }
    }

    private fun preloadBundledAssets() {
        val ctx = getApplication<Application>()
        // Run non-critical bundled catalog hydration on Dispatchers.IO (never BitmapUtils.decodeDispatcher)
        viewModelScope.launch(Dispatchers.IO) {
            val fonts = runCatching { FontManager.listBundledFonts(ctx) }.getOrDefault(FontManager.builtInFonts)
            _ui.update { it.copy(bundledFonts = fonts) }
            kotlinx.coroutines.delay(600L)
            ensureStickersLoaded()
            ensureTextStylesLoaded()
            ensureBackgroundsLoaded()
            ensurePresetsLoaded()
        }
    }

    private fun ensureStickersLoaded() {
        val cur = _ui.value
        val ctx = getApplication<Application>()
        AssetCacheManager.ensureCatalogLoadedAsync(ctx)
        if (cur.stickers.isNotEmpty() && cur.proStickers.isNotEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val stickers = BundledAssetManager.loadStickers(ctx)
            val proStickers = BundledAssetManager.loadProStickers(ctx)
            _ui.update {
                it.copy(
                    typography = emptyList(),
                    stickers = stickers,
                    proStickers = proStickers
                )
            }
        }
    }

    private fun ensureBackgroundsLoaded() {
        if (_ui.value.bundledBackgrounds.isNotEmpty()) return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val bgs = BundledAssetManager.loadBackgrounds(ctx)
            _ui.update { it.copy(bundledBackgrounds = bgs) }
        }
    }

    private fun ensureTextStylesLoaded() {
        if (_ui.value.plabTextStyles.isNotEmpty()) return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val styles = BundledAssetManager.loadTextStyles(ctx)
            _ui.update { it.copy(plabTextStyles = styles) }
        }
    }

    private fun ensurePresetsLoaded() {
        if (_ui.value.plabPresets.isNotEmpty()) return
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val presets = BundledAssetManager.loadPresets(ctx)
            _ui.update { it.copy(plabPresets = presets) }
        }
    }

    private var fontScanJob: kotlinx.coroutines.Job? = null
    private var lastFontScanCompletedMs: Long = 0L
    private var projectsScanJob: kotlinx.coroutines.Job? = null
    private var lastProjectsScanCompletedMs: Long = 0L

    fun refreshLibraries(force: Boolean = false) {
        val ctx = getApplication<Application>()
        val now = System.currentTimeMillis()
        val alreadyRunning = projectsScanJob?.isActive == true
        val recentlyCompleted = _ui.value.savedProjects.isNotEmpty() && (now - lastProjectsScanCompletedMs) < 10_000L

        if (force || (!alreadyRunning && !recentlyCompleted)) {
            projectsScanJob?.cancel()
            projectsScanJob = viewModelScope.launch(Dispatchers.IO) {
                try {
                    val hasAccess = PixelLabStorage.hasAllFilesAccess(ctx)
                    // 1. Instant warm-cache hydration (< 30ms) so My Projects & My Fonts never show empty
                    val repoLive = MyProjectsRepository.projectsFlow.value
                    val cachedPresets = if (_ui.value.savedProjects.isEmpty()) {
                        repoLive.ifEmpty { runCatching { MyProjectsRepository.loadCachedPresetsIndex(ctx) }.getOrDefault(emptyList()) }
                    } else emptyList()
                    val cachedFonts = if (_ui.value.userCustomFonts.isEmpty()) {
                        runCatching { FontManager.loadCachedCustomFontsIndex(ctx) }.getOrDefault(emptyList())
                    } else emptyList()
                    val recents = runCatching { FontManager.getRecentFontKeys(ctx) }.getOrDefault(emptyList())

                    _ui.update {
                        it.copy(
                            savedProjects = if (cachedPresets.isNotEmpty()) cachedPresets else it.savedProjects,
                            userCustomFonts = if (cachedFonts.isNotEmpty()) cachedFonts else it.userCustomFonts,
                            recentFontKeys = recents,
                            hasAllFilesAccessForFonts = hasAccess,
                            isScanningProjects = it.savedProjects.isEmpty() && cachedPresets.isEmpty()
                        )
                    }

                    // 2. Incremental live preset scan (updates My Projects without clearing existing items)
                    val presets = runCatching { MyProjectsRepository.scanAllPresets(ctx) }.getOrElse { _ui.value.savedProjects }
                    lastProjectsScanCompletedMs = System.currentTimeMillis()
                    _ui.update {
                        it.copy(
                            savedProjects = presets,
                            isScanningProjects = false,
                            hasAllFilesAccessForFonts = hasAccess
                        )
                    }

                    // 3. Text styles scan (never blocks My Projects!)
                    val userStyles = runCatching { ProjectSerializer.listUserTextStyles(ctx) }.getOrElse { _ui.value.userTextStyles }
                    _ui.update { it.copy(userTextStyles = userStyles) }
                } catch (_: Throwable) {
                    _ui.update { it.copy(isScanningProjects = false) }
                }
            }
        }

        // 4. Incremental background font sync (never blocks My Projects!)
        if (fontScanJob?.isActive != true) {
            rescanDeviceFonts(silent = true)
        }
    }

    fun importSharedPlpUri(uri: Uri) {
        val ctx = getApplication<Application>()
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                val resolvedName = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.query(
                            uri,
                            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                            null, null, null
                        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull()
                } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Shared_Project"

                val impRes = UniversalDocumentImporter.importResultFromUri(ctx, uri, resolvedName)
                val parsed = impRes.state
                if (parsed == null) {
                    val diag = impRes.errorMessage ?: UniversalDocumentImporter.lastImportDiagnostic ?: PsdAiImporter.lastImportDiagnostic ?: "Could not open shared file ($resolvedName)."
                    _ui.update {
                        it.copy(
                            isBusy = false,
                            fileErrorReport = FileErrorReport(
                                title = "Import Failed ($resolvedName)",
                                message = diag.lineSequence().firstOrNull() ?: "Could not open shared file.",
                                diagnosticLog = diag
                            )
                        )
                    }
                    return@launch
                }
                val cleanName = parsed.projectName.ifBlank { resolvedName.substringBeforeLast('.').ifBlank { "LumaLab_${System.currentTimeMillis() % 10000}" } }
                val namedState = parsed.copy(projectName = cleanName)
                val savedKey = ProjectSerializer.saveProject(ctx, namedState, cleanName)
                refreshLibraries(force = true)
                withContext(Dispatchers.IO) {
                    BitmapUtils.clearPinnedProxies()
                    runCatching { BitmapUtils.predecodeProjectCriticalAssets(namedState) }
                }
                commitProjectChange { namedState }
                _ui.update {
                    it.copy(
                        activeTool = ToolKey.NONE,
                        isDrawMode = false,
                        currentProjectSource = savedKey,
                        currentProjectDisplayName = cleanName,
                        snackbarMessage = impRes.noticeMessage ?: "Imported '$cleanName' into LumaLab/presets"
                    )
                }
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(
                        fileErrorReport = FileErrorReport(
                            title = "Import Failed",
                            message = t.message ?: "Unexpected error while opening shared file.",
                            diagnosticLog = t.stackTraceToString()
                        )
                    )
                }
            } finally {
                _ui.update { it.copy(isBusy = false) }
            }
        }
    }

    fun rescanDeviceFonts(silent: Boolean = false) {
        if (silent && fontScanJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (silent && _ui.value.userCustomFonts.isNotEmpty() && (now - lastFontScanCompletedMs) < 60_000L) {
            return
        }
        val ctx = getApplication<Application>()
        fontScanJob?.cancel()
        fontScanJob = viewModelScope.launch(Dispatchers.IO) {
            val hasAccess = PixelLabStorage.hasAllFilesAccess(ctx)
            if (silent && _ui.value.userCustomFonts.isNotEmpty() && !FontManager.haveCustomFontDirectoriesChanged(ctx)) {
                lastFontScanCompletedMs = System.currentTimeMillis()
                _ui.update { it.copy(hasAllFilesAccessForFonts = hasAccess) }
                return@launch
            }
            _ui.update {
                it.copy(
                    isScanningFonts = true,
                    scannedFontCount = it.userCustomFonts.size,
                    hasAllFilesAccessForFonts = hasAccess
                )
            }
            val allFonts = FontManager.scanAllDeviceFonts(ctx) { partial, count ->
                _ui.update { st ->
                    st.copy(
                        userCustomFonts = if (partial.isNotEmpty()) partial else st.userCustomFonts,
                        scannedFontCount = count,
                        isScanningFonts = true
                    )
                }
            }
            lastFontScanCompletedMs = System.currentTimeMillis()
            _ui.update {
                it.copy(
                    userCustomFonts = allFonts,
                    scannedFontCount = allFonts.size,
                    isScanningFonts = false,
                    hasAllFilesAccessForFonts = hasAccess,
                    snackbarMessage = if (!silent) "Found ${allFonts.size} fonts on device" else it.snackbarMessage
                )
            }
        }
    }

    private var autosaveJob: kotlinx.coroutines.Job? = null

    private fun pushHistory(snapshot: ProjectState) {
        val targetPageId = activePageId(_project.value)
        val uStack = pageUndoStacks.getOrPut(targetPageId) { ArrayDeque() }
        val rStack = pageRedoStacks.getOrPut(targetPageId) { ArrayDeque() }
        if (uStack.lastOrNull() == snapshot) return
        if (uStack.size >= maxHistory) uStack.removeFirst()
        uStack.addLast(snapshot)
        rStack.clear()
        syncUndoFlags()
        val ctx = getApplication<Application>()
        autosaveJob?.cancel()
        hasUserEditedSession = true
        autosaveJob = viewModelScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(32_000L)
            if (gestureSnapshot != null) return@launch
            val latest = _project.value
            ProjectSerializer.saveAutosave(ctx, latest)
            AutoSaveManager.saveRecoverySnapshot(ctx, latest)
        }
    }

    private fun syncUndoFlags() {
        val u = curUndoStack()
        val r = curRedoStack()
        _ui.update { it.copy(canUndo = u.isNotEmpty(), canRedo = r.isNotEmpty()) }
    }

    private var activeMaskStrokePath: String? = null

    fun beginGestureBatch() {
        if (gestureSnapshot == null) gestureSnapshot = _project.value
        activeMaskStrokePath = null
    }

    fun endGestureBatch() {
        activeMaskStrokePath = null
        val snap = gestureSnapshot ?: return
        gestureSnapshot = null
        if (toolSnapshot != null && _ui.value.activeTool != ToolKey.NONE) {
            return
        }
        if (snap != _project.value) pushHistory(snap)
    }

    fun cancelGestureBatch() {
        activeMaskStrokePath = null
        _liveTransform.value = null
        val snap = gestureSnapshot ?: return
        gestureSnapshot = null
        if (_project.value != snap) {
            _project.value = snap
        }
    }

    private fun commitProjectChange(recordHistory: Boolean = true, transform: (ProjectState) -> ProjectState) {
        val current = _project.value
        val updated = transform(current)
        if (updated == current) return
        if (recordHistory) pushHistory(current)
        _project.value = updated
    }

    fun undo() {
        _liveTransform.value = null
        val before = _project.value
        val uStack = curUndoStack(before)
        if (uStack.isEmpty()) return
        val prev = uStack.removeLast()
        pageRedoStacks.getOrPut(activePageId(prev)) { ArrayDeque() }.addLast(before)
        _project.value = prev
        syncUndoFlags()
    }

    fun redo() {
        _liveTransform.value = null
        val before = _project.value
        val rStack = curRedoStack(before)
        if (rStack.isEmpty()) return
        val next = rStack.removeLast()
        pageUndoStacks.getOrPut(activePageId(next)) { ArrayDeque() }.addLast(before)
        _project.value = next
        syncUndoFlags()
    }

    fun setActiveTab(tab: BottomTab) {
        if (tab == BottomTab.PRESETS) ensurePresetsLoaded()
        _ui.update {
            it.copy(
                activeTab = tab,
                activeTool = ToolKey.NONE,
                isDrawMode = false,
                isMaskEditMode = false,
                filterBrushActive = false
            )
        }
    }

    fun toggleTool(tool: ToolKey) {
        when (tool) {
            ToolKey.TEXT_FONT -> {
                _ui.update { it.copy(showFontDialog = true) }
                return
            }
            ToolKey.TEXT_STYLES -> ensureTextStylesLoaded()
            ToolKey.STICKER_PICKER -> ensureStickersLoaded()
            ToolKey.BG_SIZE -> {
                _ui.update { it.copy(showCustomBgSizeDialog = true) }
                return
            }
            ToolKey.SHAPE_PICKER -> {
                if (_project.value.selectedLayer !is ShapeLayer) {
                    addShapeLayer(ShapeType.RECTANGLE)
                    return
                }
            }
            else -> Unit
        }
        val current = _ui.value.activeTool
        if (current == tool) {
            applyToolDrawer()
        } else {
            toolSnapshot = _project.value
            _ui.update { it.copy(activeTool = tool, filterBrushActive = false, vectorizePreview = null) }
            if (tool == ToolKey.IMAGE_TO_VECTOR) {
                scheduleVectorizePreview()
            }
        }
    }

    fun openImageTrace(isColorMode: Boolean) {
        toolSnapshot = _project.value
        val nextMode = if (isColorMode) VectorizeMode.COLOR_VECTOR else VectorizeMode.LOGO_BW
        _ui.update {
            it.copy(
                activeTool = ToolKey.IMAGE_TO_VECTOR,
                vectorizeMode = nextMode,
                vectorizePathCount = 0,
                filterBrushActive = false,
                vectorizePreview = null
            )
        }
        scheduleVectorizePreview()
    }

    fun applyToolDrawer() {
        if (_liveTransform.value != null) {
            commitLiveTransform()
        }
        val snap = toolSnapshot
        toolSnapshot = null
        vectorizePreviewJob?.cancel()
        if (snap != null && snap != _project.value) {
            pushHistory(snap)
        }
        _ui.update { it.copy(activeTool = ToolKey.NONE, bezierTextMode = false, filterBrushActive = false, vectorizePreview = null) }
    }

    fun cancelToolDrawer() {
        _liveTransform.value = null
        val snap = toolSnapshot
        toolSnapshot = null
        vectorizePreviewJob?.cancel()
        if (snap != null) {
            _project.value = snap
        }
        _ui.update { it.copy(activeTool = ToolKey.NONE, bezierTextMode = false, filterBrushActive = false, vectorizePreview = null) }
    }

    fun toggleZoomMode() {
        var didReset = false
        _ui.update { s ->
            val nextZoomMode = !s.isZoomMode
            if (!nextZoomMode && s.autoResetZoomOnOff && (_zoomPercentFlow.value != 100 || s.zoomLevelPercent != 100)) {
                didReset = true
                s.copy(
                    isZoomMode = false,
                    zoomLevelPercent = 100,
                    resetZoomTrigger = s.resetZoomTrigger + 1,
                    isDrawMode = false
                )
            } else {
                s.copy(isZoomMode = nextZoomMode, isDrawMode = false)
            }
        }
        if (didReset) _zoomPercentFlow.value = 100
    }

    fun resetZoomTo100() {
        _zoomPercentFlow.value = 100
        _ui.update { s ->
            s.copy(
                zoomLevelPercent = 100,
                resetZoomTrigger = s.resetZoomTrigger + 1,
                isDrawMode = false
            )
        }
    }

    fun toggleAutoResetZoom() {
        _ui.update { it.copy(autoResetZoomOnOff = !it.autoResetZoomOnOff) }
    }

    fun toggleRuler() {
        _ui.update { it.copy(isRulerEnabled = !it.isRulerEnabled) }
    }

    fun setRulerUnit(unit: RulerUnit) {
        _ui.update { it.copy(rulerUnit = unit) }
    }

    fun addRulerGuide(isHorizontal: Boolean, pos: Float): Int {
        val p = pos.coerceIn(0.0f, 1.0f)
        var newIdx = 0
        _ui.update { s ->
            if (isHorizontal) {
                val next = s.rulerHorizontalGuides + p
                newIdx = next.lastIndex
                s.copy(
                    rulerHorizontalGuides = next,
                    selectedRulerGuide = SelectedRulerGuide.Horizontal(newIdx)
                )
            } else {
                val next = s.rulerVerticalGuides + p
                newIdx = next.lastIndex
                s.copy(
                    rulerVerticalGuides = next,
                    selectedRulerGuide = SelectedRulerGuide.Vertical(newIdx)
                )
            }
        }
        return newIdx
    }

    fun moveRulerGuide(isHorizontal: Boolean, index: Int, pos: Float) {
        val p = pos.coerceIn(0.0f, 1.0f)
        _ui.update { s ->
            if (isHorizontal) {
                val list = s.rulerHorizontalGuides.toMutableList()
                if (index in list.indices) list[index] = p
                s.copy(rulerHorizontalGuides = list)
            } else {
                val list = s.rulerVerticalGuides.toMutableList()
                if (index in list.indices) list[index] = p
                s.copy(rulerVerticalGuides = list)
            }
        }
    }

    fun selectRulerGuide(guide: SelectedRulerGuide?) {
        _ui.update { it.copy(selectedRulerGuide = guide) }
    }

    fun removeRulerGuide(isHorizontal: Boolean, index: Int, showToast: Boolean = false) {
        _ui.update { s ->
            if (isHorizontal) {
                val list = s.rulerHorizontalGuides.toMutableList()
                if (index in list.indices) list.removeAt(index)
                s.copy(rulerHorizontalGuides = list, selectedRulerGuide = null)
            } else {
                val list = s.rulerVerticalGuides.toMutableList()
                if (index in list.indices) list.removeAt(index)
                s.copy(rulerVerticalGuides = list, selectedRulerGuide = null)
            }
        }
        if (showToast) showMessage("Guide deleted")
    }

    fun removeSelectedRulerGuide() {
        val sel = _ui.value.selectedRulerGuide ?: return
        when (sel) {
            is SelectedRulerGuide.Horizontal -> removeRulerGuide(true, sel.index, showToast = true)
            is SelectedRulerGuide.Vertical -> removeRulerGuide(false, sel.index, showToast = true)
        }
    }

    fun clearAllRulerGuides() {
        _ui.update {
            it.copy(
                rulerVerticalGuides = emptyList(),
                rulerHorizontalGuides = emptyList(),
                selectedRulerGuide = null
            )
        }
        showMessage("Cleared all ruler guides")
    }

    fun updateZoomPercent(pct: Int) {
        _zoomPercentFlow.value = pct.coerceIn(100, 800)
    }

    fun toggleGrid() {
        _ui.update { s ->
            val next = !s.isGridEnabled
            if (next) {
                s.copy(isGridEnabled = true)
            } else {
                s.copy(
                    isGridEnabled = false,
                    isGridEditMode = false,
                    selectedGuide = null,
                    showGuidePositionDialog = false
                )
            }
        }
    }

    fun toggleGridEditMode() {
        _ui.update { s ->
            val next = !s.isGridEditMode
            s.copy(
                isGridEditMode = next,
                selectedGuide = if (next) s.selectedGuide else null,
                showGuidePositionDialog = if (next) s.showGuidePositionDialog else false
            )
        }
    }

    fun toggleMagnetSnap() {
        _ui.update {
            it.copy(gridConfig = it.gridConfig.copy(isMagnetSnapEnabled = !it.gridConfig.isMagnetSnapEnabled))
        }
    }

    fun toggleHapticSnap() {
        _ui.update {
            it.copy(gridConfig = it.gridConfig.copy(isHapticSnapEnabled = !it.gridConfig.isHapticSnapEnabled))
        }
    }

    fun toggleShowPrintBleed() {
        _ui.update {
            val next = !it.gridConfig.showPrintBleed
            it.copy(
                gridConfig = it.gridConfig.copy(showPrintBleed = next),
                snackbarMessage = if (next) "Print Bleed Guide ON (${it.gridConfig.bleedTopMm.roundToInt()}mm)" else "Print Bleed Guide OFF"
            )
        }
    }

    fun togglePreviewMode() {
        _ui.update { s ->
            val next = !s.isPreviewMode
            s.copy(
                isPreviewMode = next,
                snackbarMessage = if (next) "Preview Mode ON (Guides Hidden)" else "Preview Mode OFF"
            )
        }
    }

    fun updateGridConfig(updater: (GridConfig) -> GridConfig) {
        _ui.update { it.copy(gridConfig = updater(it.gridConfig)) }
    }

    fun updateWrapEdgePoints(layerId: String, pts: List<StrokePoint>, recordHistory: Boolean = false) {
        commitProjectChange(recordHistory = recordHistory) { st ->
            st.copy(
                layers = st.layers.map { l ->
                    if (l.id != layerId) l else when (l) {
                        is ImageLayer -> l.copy(textWrapEdgePoints = pts)
                        is ShapeLayer -> l.copy(textWrapEdgePoints = pts)
                        is VectorLayer -> l.copy(textWrapEdgePoints = pts)
                        is BezierLayer -> l.copy(textWrapEdgePoints = pts)
                        else -> l
                    }
                }
            )
        }
    }

    fun insertBreakTokenInSelectedText(breakChar: Char) {
        val sel = _project.value.selectedLayer as? TextLayer ?: return
        updateSelectedText(true) { l ->
            val nextText = l.text + breakChar
            val u = l.copy(text = nextText)
            u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
        }
        val label = if (breakChar == TextWrapEngine.CHAR_COLUMN_BREAK) "Column Break inserted" else "Box Break inserted"
        showMessage(label)
    }

    fun setGridCounts(hCount: Int, vCount: Int) {
        val hc = hCount.coerceIn(0, 12)
        val vc = vCount.coerceIn(0, 12)
        val hList = if (hc == 0) emptyList() else (1..hc).map { it.toFloat() / (hc + 1) }
        val vList = if (vc == 0) emptyList() else (1..vc).map { it.toFloat() / (vc + 1) }
        _ui.update {
            it.copy(
                gridConfig = it.gridConfig.copy(
                    horizontalCount = hc,
                    verticalCount = vc,
                    horizontalGuides = hList,
                    verticalGuides = vList
                ),
                selectedGuide = null,
                showGridSettingsDialog = false
            )
        }
    }

    private fun nextGuideInsertPos(existing: List<Float>): Float {
        val candidates = floatArrayOf(0.5f, 0.55f, 0.45f, 0.6f, 0.4f, 0.65f, 0.35f, 0.7f, 0.3f, 0.8f, 0.2f, 0.52f)
        for (c in candidates) {
            if (existing.none { abs(it - c) < 0.015f }) return c
        }
        return 0.52f
    }

    fun addHorizontalGuide() {
        _ui.update {
            val pos = nextGuideInsertPos(it.gridConfig.horizontalGuides)
            val next = it.gridConfig.horizontalGuides + pos
            it.copy(
                gridConfig = it.gridConfig.copy(horizontalGuides = next, horizontalCount = next.size),
                selectedGuide = SelectedGuide.Horizontal(next.lastIndex)
            )
        }
    }

    fun addVerticalGuide() {
        _ui.update {
            val pos = nextGuideInsertPos(it.gridConfig.verticalGuides)
            val next = it.gridConfig.verticalGuides + pos
            it.copy(
                gridConfig = it.gridConfig.copy(verticalGuides = next, verticalCount = next.size),
                selectedGuide = SelectedGuide.Vertical(next.lastIndex)
            )
        }
    }

    fun selectGuide(guide: SelectedGuide?) {
        _ui.update { it.copy(selectedGuide = guide) }
    }

    fun moveGuide(guide: SelectedGuide, pos: Float) {
        val p = pos.coerceIn(0.0f, 1.0f)
        _ui.update { s ->
            when (guide) {
                is SelectedGuide.Horizontal -> {
                    val list = s.gridConfig.horizontalGuides.toMutableList()
                    if (guide.index in list.indices) list[guide.index] = p
                    s.copy(gridConfig = s.gridConfig.copy(horizontalGuides = list))
                }
                is SelectedGuide.Vertical -> {
                    val list = s.gridConfig.verticalGuides.toMutableList()
                    if (guide.index in list.indices) list[guide.index] = p
                    s.copy(gridConfig = s.gridConfig.copy(verticalGuides = list))
                }
            }
        }
    }

    fun removeSelectedGuide() {
        val cur = _ui.value.selectedGuide
        if (cur == null) {
            showMessage("Tap a guide line to select it")
            return
        }
        _ui.update { s ->
            when (cur) {
                is SelectedGuide.Horizontal -> {
                    val list = s.gridConfig.horizontalGuides.toMutableList()
                    if (cur.index in list.indices) list.removeAt(cur.index)
                    s.copy(
                        gridConfig = s.gridConfig.copy(horizontalGuides = list, horizontalCount = list.size),
                        selectedGuide = null,
                        showGuidePositionDialog = false
                    )
                }
                is SelectedGuide.Vertical -> {
                    val list = s.gridConfig.verticalGuides.toMutableList()
                    if (cur.index in list.indices) list.removeAt(cur.index)
                    s.copy(
                        gridConfig = s.gridConfig.copy(verticalGuides = list, verticalCount = list.size),
                        selectedGuide = null,
                        showGuidePositionDialog = false
                    )
                }
            }
        }
    }

    fun openGuidePositionDialog() {
        if (_ui.value.selectedGuide == null) {
            showMessage("Tap a guide line first")
            return
        }
        _ui.update { it.copy(showGuidePositionDialog = true) }
    }

    fun closeGuidePositionDialog() {
        _ui.update { it.copy(showGuidePositionDialog = false) }
    }

    fun resetGuides() {
        _ui.update {
            it.copy(
                gridConfig = GridConfig(isMagnetSnapEnabled = it.gridConfig.isMagnetSnapEnabled),
                selectedGuide = null,
                showGuidePositionDialog = false
            )
        }
    }

    fun setLayerDrawerOpen(open: Boolean) {
        _ui.update {
            it.copy(
                isLayerDrawerOpen = open,
                isBatchMenuExpanded = if (open) false else it.isBatchMenuExpanded
            )
        }
    }

    fun toggleLayerDrawer() {
        _ui.update { s ->
            val nextOpen = !s.isLayerDrawerOpen
            s.copy(
                isLayerDrawerOpen = nextOpen,
                isBatchMenuExpanded = false
            )
        }
    }

    fun enterMultiSelectMode() {
        _ui.update {
            it.copy(
                isMultiSelectMode = true,
                isBatchMenuExpanded = false,
                multiSelectedIds = emptySet()
            )
        }
    }

    fun exitMultiSelectMode() {
        _ui.update {
            it.copy(
                isMultiSelectMode = false,
                isBatchMenuExpanded = false,
                multiSelectedIds = emptySet()
            )
        }
    }

    fun toggleBatchMenuExpanded() {
        val valid = _ui.value.multiSelectedIds.isNotEmpty()
        if (!valid) {
            showMessage("You haven't selected anything!")
            _ui.update { it.copy(isBatchMenuExpanded = false) }
            return
        }
        _ui.update { it.copy(isBatchMenuExpanded = !it.isBatchMenuExpanded) }
    }

    fun setMultiSelectedLayerIds(ids: Set<String>) {
        _ui.update { it.copy(multiSelectedIds = ids) }
    }

    private val batchAlignStepSnapshots = ArrayDeque<ProjectState>()
    private val _canUndoBatchAlign = MutableStateFlow(false)
    val canUndoBatchAlign: StateFlow<Boolean> = _canUndoBatchAlign.asStateFlow()
    private var batchScaleBaselineLayers: List<CanvasLayer>? = null

    fun openBatchTool(mode: BatchToolMode) {
        val ids = _ui.value.multiSelectedIds
        if (ids.isEmpty()) {
            showMessage("You haven't selected anything!")
            return
        }
        batchAlignStepSnapshots.clear()
        batchScaleBaselineLayers = null
        _canUndoBatchAlign.value = false
        beginGestureBatch()
        _ui.update {
            it.copy(
                isLayerDrawerOpen = false,
                isBatchMenuExpanded = false,
                batchToolMode = mode,
                activeTool = ToolKey.NONE
            )
        }
    }

    fun switchBatchTool(mode: BatchToolMode) {
        batchScaleBaselineLayers = null
        _ui.update { it.copy(batchToolMode = mode) }
    }

    fun undoBatchAlignStep() {
        val prev = batchAlignStepSnapshots.removeLastOrNull() ?: return
        batchScaleBaselineLayers = null
        _canUndoBatchAlign.value = batchAlignStepSnapshots.isNotEmpty()
        _project.value = prev
    }

    fun commitBatchTool() {
        batchAlignStepSnapshots.clear()
        batchScaleBaselineLayers = null
        _canUndoBatchAlign.value = false
        endGestureBatch()
        _ui.update {
            it.copy(
                batchToolMode = BatchToolMode.NONE,
                multiSelectedIds = emptySet(),
                isMultiSelectMode = false,
                isBatchMenuExpanded = false
            )
        }
    }

    fun cancelBatchTool() {
        batchAlignStepSnapshots.clear()
        batchScaleBaselineLayers = null
        _canUndoBatchAlign.value = false
        val snap = gestureSnapshot
        gestureSnapshot = null
        activeMaskStrokePath = null
        if (snap != null) {
            _project.value = snap
        }
        _ui.update {
            it.copy(
                batchToolMode = BatchToolMode.NONE,
                multiSelectedIds = emptySet(),
                isMultiSelectMode = false,
                isBatchMenuExpanded = false
            )
        }
    }

    fun toggleFullscreen() {
        _ui.update { it.copy(isFullscreenMode = !it.isFullscreenMode) }
    }

    fun enterDrawMode() {
        drawSnapshot = _project.value
        val existingDrawing = _project.value.selectedLayer as? DrawingLayer
            ?: _project.value.layers.lastOrNull { it is DrawingLayer && !it.isLocked && it.isVisible } as? DrawingLayer

        if (existingDrawing == null) {
            val cw = _project.value.canvasWidth.toFloat()
            val ch = _project.value.canvasHeight.toFloat()
            val drawLayer = DrawingLayer(
                name = "Drawing ${countLayersOfType<DrawingLayer>() + 1}",
                x = cw / 2f,
                y = ch / 2f,
                width = cw,
                height = ch
            )
            _project.update { state ->
                state.copy(layers = state.layers + drawLayer, selectedLayerId = drawLayer.id)
            }
        } else {
            _project.update { it.copy(selectedLayerId = existingDrawing.id) }
        }
        _ui.update { it.copy(isDrawMode = true, isZoomMode = false, activeTool = ToolKey.NONE, isMaskEditMode = false) }
    }

    fun exitDrawMode(commit: Boolean = true) {
        val snap = drawSnapshot
        drawSnapshot = null
        _ui.update { it.copy(isDrawMode = false) }
        if (!commit) {
            if (snap != null) _project.value = snap
            return
        }
        val state = _project.value
        val drawLayer = (state.selectedLayer as? DrawingLayer)
            ?: (state.layers.lastOrNull { it is DrawingLayer } as? DrawingLayer)
        if (drawLayer == null) {
            if (snap != null && snap != state) pushHistory(snap)
            return
        }
        val nonEraser = drawLayer.strokes.filter { !it.isEraser && it.points.isNotEmpty() }
        if (nonEraser.isEmpty()) {
            val cleaned = state.layers.filterNot { it.id == drawLayer.id }
            val nextSel = cleaned.lastOrNull()?.id
            _project.value = state.copy(layers = cleaned, selectedLayerId = nextSel)
            if (snap != null && snap != _project.value) pushHistory(snap)
            return
        }

        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val converted = withContext(Dispatchers.Default) {
                val tightLocal = CanvasRenderer.computeLocalTightBounds(drawLayer)
                val tw = tightLocal.width().coerceAtLeast(16f)
                val th = tightLocal.height().coerceAtLeast(16f)
                val maxSide = maxOf(tw, th).coerceAtLeast(1f)
                val ss = minOf(2f, 2048f / maxSide).coerceAtLeast(1f)
                val bw = kotlin.math.ceil(tw * ss).toInt().coerceIn(16, 2400)
                val bh = kotlin.math.ceil(th * ss).toInt().coerceIn(16, 2400)
                val rawBmp = BitmapUtils.safeCreateBitmap(bw, bh)
                val c = android.graphics.Canvas(rawBmp)
                c.scale(bw / tw, bh / th)
                c.translate(-tightLocal.left, -tightLocal.top)
                CanvasRenderer.drawDrawingLayer(
                    c,
                    drawLayer.copy(
                        shadow = ShadowConfig(),
                        stroke = StrokeConfig(),
                        emboss = EmbossConfig()
                    )
                )
                val trimmed = BitmapUtils.trimTransparentPadding(rawBmp, marginPx = 3)
                val outBmp = trimmed?.first ?: rawBmp
                val trimRectPx = trimmed?.second ?: android.graphics.Rect(0, 0, bw, bh)
                if (trimmed != null && outBmp !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()

                val invSx = tw / bw.toFloat()
                val invSy = th / bh.toFloat()
                val localTrimCx = tightLocal.left + trimRectPx.exactCenterX() * invSx
                val localTrimCy = tightLocal.top + trimRectPx.exactCenterY() * invSy
                val localTrimW = (trimRectPx.width() * invSx).coerceAtLeast(12f)
                val localTrimH = (trimRectPx.height() * invSy).coerceAtLeast(12f)

                val rad = Math.toRadians(drawLayer.rotation.toDouble())
                val cosA = kotlin.math.cos(rad).toFloat()
                val sinA = kotlin.math.sin(rad).toFloat()
                val scaledLx = localTrimCx * drawLayer.scaleX
                val scaledLy = localTrimCy * drawLayer.scaleY
                val worldCx = drawLayer.x + scaledLx * cosA - scaledLy * sinA
                val worldCy = drawLayer.y + scaledLx * sinA + scaledLy * cosA

                val savedPath = BitmapUtils.saveBitmapAsProjectAsset(ctx, outBmp)
                if (!outBmp.isRecycled) outBmp.recycle()
                if (savedPath == null) null else ImageLayer(
                    id = drawLayer.id,
                    name = drawLayer.name,
                    x = worldCx,
                    y = worldCy,
                    width = localTrimW,
                    height = localTrimH,
                    scaleX = drawLayer.scaleX,
                    scaleY = drawLayer.scaleY,
                    rotation = drawLayer.rotation,
                    opacity = drawLayer.opacity,
                    isVisible = drawLayer.isVisible,
                    isLocked = drawLayer.isLocked,
                    rotateX = drawLayer.rotateX,
                    rotateY = drawLayer.rotateY,
                    perspectiveX = drawLayer.perspectiveX,
                    perspectiveY = drawLayer.perspectiveY,
                    perspective = drawLayer.perspective,
                    shadow = drawLayer.shadow,
                    stroke = drawLayer.stroke,
                    emboss = drawLayer.emboss,
                    isClippedToBelow = drawLayer.isClippedToBelow,
                    blendMode = drawLayer.blendMode,
                    parentGroupId = drawLayer.parentGroupId,
                    imagePath = savedPath
                )
            }
            if (converted != null) {
                val cur = _project.value
                val replaced = cur.layers.map { if (it.id == drawLayer.id) converted else it }
                _project.value = cur.copy(
                    layers = replaced,
                    selectedLayerId = if (cur.selectedLayerId == drawLayer.id) converted.id else cur.selectedLayerId
                )
                if (snap != null && snap != _project.value) pushHistory(snap)
                BitmapUtils.notifyAsyncUpdate()
            } else if (snap != null && snap != state) {
                pushHistory(snap)
            }
        }
    }

    fun updateBrushSettings(
        color: Int? = null,
        size: Float? = null,
        isEraser: Boolean? = null,
        smoothness: Float? = null,
        fillInside: Boolean? = null,
        isDashed: Boolean? = null,
        isNeon: Boolean? = null,
        neonRadius: Float? = null
    ) {
        _ui.update {
            it.copy(
                drawColor = color ?: it.drawColor,
                drawSize = size ?: it.drawSize,
                drawIsEraser = isEraser ?: it.drawIsEraser,
                drawSmoothness = smoothness ?: it.drawSmoothness,
                drawFillInside = fillInside ?: it.drawFillInside,
                drawIsDashed = isDashed ?: it.drawIsDashed,
                drawIsNeon = isNeon ?: it.drawIsNeon,
                drawNeonRadius = neonRadius ?: it.drawNeonRadius
            )
        }
    }

    fun setBezierEditMode(mode: Int) {
        _ui.update { it.copy(bezierEditMode = mode) }
    }

    fun setBezierTextMode(enabled: Boolean) {
        _ui.update { it.copy(bezierTextMode = enabled) }
        if (enabled) {
            updateSelectedBezier(false) { bl ->
                if (!bl.textOnPathEnabled) bl.copy(textOnPathEnabled = true) else bl
            }
        }
    }

    fun applyBezierPathFont(fontKey: String) {
        val ctx = getApplication<Application>()
        FontManager.recordRecentFont(ctx, fontKey)
        updateSelectedBezier(true) { it.copy(pathFontKey = fontKey, textOnPathEnabled = true) }
        _ui.update {
            it.copy(
                recentFontKeys = FontManager.getRecentFontKeys(ctx),
                showBezierFontDialog = false
            )
        }
    }

    fun updateSelectedTextBox(
        width: Float? = null,
        fontSize: Float? = null,
        areaHeight: Float? = null,
        recordHistory: Boolean = false
    ) {
        val id = _project.value.selectedLayerId ?: return
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id == id && l is TextLayer && !l.isLocked) {
                        val nextFs = (fontSize ?: l.fontSize).coerceAtLeast(6f)
                        val fsRatio = if (fontSize != null && l.fontSize > 1f) nextFs / l.fontSize else 1f
                        val temp = l.copy(fontSize = nextFs)
                        val minCharW = maxOf(nextFs * 0.9f, 36f)
                        val targetW = if (width != null) width else (l.width * fsRatio)
                        val nextW = maxOf(targetW, minCharW)
                        val nextAreaH = when {
                            areaHeight != null && areaHeight <= 0f -> 0f
                            areaHeight != null -> areaHeight.coerceAtLeast(nextFs * 1.4f)
                            l.flowGroupId.isNullOrBlank() -> 0f
                            else -> l.areaHeight
                        }
                        val updated = temp.copy(width = nextW, areaHeight = nextAreaH)
                        val measured = updated.copy(height = CanvasRenderer.measureTextLayerHeight(updated))
                        if (fontSize != null) {
                            val (ax, ay) = CanvasRenderer.computeCornerAnchoredPositionAfterResize(l, measured, anchorCornerIndex = 0)
                            measured.copy(x = ax, y = ay)
                        } else {
                            measured
                        }
                    } else l
                }
            )
        }
    }

    fun autoFitSelectedTextSize() {
        val state = _project.value
        val target = state.selectedLayer as? TextLayer ?: return
        val fitFs = CanvasRenderer.autoFitTextFontSize(target, state.layers)
        updateSelectedText(recordHistory = true) { l ->
            val u = l.copy(fontSize = fitFs)
            u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
        }
    }

    fun commitTextCornerResize(x: Float, y: Float, ratio: Float, anchorCornerIndex: Int = 0) {
        val id = _project.value.selectedLayerId ?: return
        val safeRatio = if (ratio.isFinite() && ratio > 0.01f) ratio else 1f
        commitProjectChange(recordHistory = false) { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id == id && l is TextLayer && !l.isLocked) {
                        val nextFs = (l.fontSize * safeRatio).coerceAtLeast(6f)
                        val actualRatio = if (l.fontSize > 0.5f) nextFs / l.fontSize else safeRatio
                        val rawW = (l.width * actualRatio).coerceAtLeast(48f)
                        val updated = l.copy(
                            fontSize = nextFs,
                            width = rawW,
                            paddingH = l.paddingH * actualRatio,
                            paddingV = l.paddingV * actualRatio,
                            paddingLeft = l.paddingLeft * actualRatio,
                            paddingRight = l.paddingRight * actualRatio,
                            paddingTop = l.paddingTop * actualRatio,
                            paddingBottom = l.paddingBottom * actualRatio,
                            textBgRadius = l.textBgRadius * actualRatio,
                            stroke = l.stroke.copy(width = l.stroke.width * actualRatio)
                        )
                        val finalW = maxOf(rawW, nextFs * 0.9f, 36f)
                        val measured = updated.copy(width = finalW).let { m ->
                            m.copy(height = CanvasRenderer.measureTextLayerHeight(m))
                        }
                        val (anchoredX, anchoredY) = CanvasRenderer.computeCornerAnchoredPositionAfterResize(
                            oldLayer = l,
                            newLayerAtOldPos = measured,
                            anchorCornerIndex = anchorCornerIndex
                        )
                        measured.copy(x = anchoredX, y = anchoredY)
                    } else l
                }
            )
        }
    }

    fun selectBezierNode(idx: Int?) {
        _ui.update { it.copy(selectedBezierNodeIdx = idx) }
    }

    fun openBezierCreator() {
        val existing = _project.value.selectedLayer as? BezierLayer
        if (existing != null) {
            toolSnapshot = _project.value
            _ui.update {
                it.copy(
                    activeTab = BottomTab.ELEMENTS,
                    activeTool = ToolKey.BEZIER_EDITOR,
                    selectedBezierNodeIdx = 0,
                    bezierEditMode = 0
                )
            }
            return
        }
        toolSnapshot = _project.value
        val cw = _project.value.canvasWidth.toFloat()
        val ch = _project.value.canvasHeight.toFloat()
        val sz = minOf(cw, ch) * 0.56f
        val newLayer = BezierLayer(
            name = "Bezier ${countLayersOfType<BezierLayer>() + 1}",
            x = cw / 2f,
            y = ch / 2f,
            width = sz,
            height = sz
        )
        _project.update { state ->
            state.copy(layers = state.layers + newLayer, selectedLayerId = newLayer.id)
        }
        _ui.update {
            it.copy(
                activeTab = BottomTab.ELEMENTS,
                activeTool = ToolKey.BEZIER_EDITOR,
                isDrawMode = false,
                selectedBezierNodeIdx = 0,
                bezierEditMode = 0
            )
        }
    }

    fun openArrowCreator() {
        val existing = _project.value.selectedLayer as? ArrowLayer
        if (existing != null) {
            toolSnapshot = _project.value
            _ui.update { it.copy(activeTab = BottomTab.ELEMENTS, activeTool = ToolKey.ARROW_EDITOR) }
            return
        }
        toolSnapshot = _project.value
        val cw = _project.value.canvasWidth.toFloat()
        val ch = _project.value.canvasHeight.toFloat()
        val w = (minOf(cw, ch) * 0.42f).coerceIn(220f, 640f)
        val h = (w * 0.42f).coerceIn(100f, 280f)
        val newLayer = ArrowLayer(
            name = "Arrow ${countLayersOfType<ArrowLayer>() + 1}",
            x = cw / 2f,
            y = ch / 2f,
            width = w,
            height = h
        )
        _project.update { state ->
            state.copy(layers = state.layers + newLayer, selectedLayerId = newLayer.id)
        }
        _ui.update {
            it.copy(
                activeTab = BottomTab.ELEMENTS,
                activeTool = ToolKey.ARROW_EDITOR,
                isDrawMode = false
            )
        }
    }

    fun openStickerDrawer() {
        ensureStickersLoaded()
        toolSnapshot = _project.value
        _ui.update {
            it.copy(
                activeTab = BottomTab.ELEMENTS,
                activeTool = ToolKey.STICKER_PICKER,
                isDrawMode = false,
                isMaskEditMode = false
            )
        }
    }

    fun commitDrawStroke(stroke: DrawStroke) {
        if (stroke.points.isEmpty()) return
        val targetId = (_project.value.selectedLayer as? DrawingLayer)?.id
            ?: (_project.value.layers.lastOrNull { it is DrawingLayer } as? DrawingLayer)?.id
            ?: return
        commitProjectChange { state ->
            state.copy(
                layers = state.layers.map { layer ->
                    if (layer.id == targetId && layer is DrawingLayer) {
                        layer.copy(strokes = layer.strokes + stroke)
                    } else layer
                }
            )
        }
    }

    fun undoLastDrawStroke() {
        val target = _project.value.selectedLayer as? DrawingLayer ?: return
        if (target.strokes.isEmpty()) return
        commitProjectChange { state ->
            state.copy(
                layers = state.layers.map { layer ->
                    if (layer.id == target.id && layer is DrawingLayer) {
                        layer.copy(strokes = layer.strokes.dropLast(1))
                    } else layer
                }
            )
        }
    }

    fun resolveToolForLayer(tool: ToolKey, layer: CanvasLayer?): ToolKey {
        if (layer == null || tool == ToolKey.NONE) return ToolKey.NONE
        return when (tool) {
            ToolKey.LAYER_POSITION, ToolKey.LAYER_RELATIVE_POS, ToolKey.LAYER_LINK -> tool
            ToolKey.LAYER_BLENDING -> if (layer !is GroupLayer) tool else ToolKey.NONE
            ToolKey.LAYER_ADJUST -> if (layer !is GroupLayer) tool else ToolKey.NONE
            ToolKey.TEXT_STYLES, ToolKey.TEXT_PADDING, ToolKey.TEXT_FONT, ToolKey.TEXT_SIZE,
            ToolKey.TEXT_COLOR, ToolKey.TEXT_STYLE, ToolKey.TEXT_FORMAT, ToolKey.TEXT_ALIGN,
            ToolKey.TEXT_SPACING, ToolKey.TEXT_LINE_SPACING, ToolKey.TEXT_BACKGROUND,
            ToolKey.TEXT_3D_DEPTH, ToolKey.TEXT_3D_SHADOW, ToolKey.TEXT_REFLECTION, ToolKey.TEXT_CURVE ->
                if (layer is TextLayer) tool else ToolKey.NONE
            ToolKey.TEXT_OPACITY, ToolKey.LAYER_OPACITY ->
                if (layer is TextLayer) ToolKey.TEXT_OPACITY else ToolKey.LAYER_OPACITY
            ToolKey.TEXT_ROTATE, ToolKey.LAYER_ROTATE ->
                if (layer is TextLayer) ToolKey.TEXT_ROTATE else ToolKey.LAYER_ROTATE
            ToolKey.TEXT_STROKE, ToolKey.LAYER_STROKE ->
                when {
                    layer is TextLayer -> ToolKey.TEXT_STROKE
                    layer !is GroupLayer -> ToolKey.LAYER_STROKE
                    else -> ToolKey.NONE
                }
            ToolKey.TEXT_SHADOW, ToolKey.LAYER_SHADOW ->
                when {
                    layer is TextLayer -> ToolKey.TEXT_SHADOW
                    layer !is GroupLayer -> ToolKey.LAYER_SHADOW
                    else -> ToolKey.NONE
                }
            ToolKey.TEXT_INNER_SHADOW, ToolKey.LAYER_INNER_SHADOW ->
                when {
                    layer is TextLayer -> ToolKey.TEXT_INNER_SHADOW
                    layer !is GroupLayer -> ToolKey.LAYER_INNER_SHADOW
                    else -> ToolKey.NONE
                }
            ToolKey.TEXT_EMBOSS, ToolKey.LAYER_EMBOSS ->
                when {
                    layer is TextLayer -> ToolKey.TEXT_EMBOSS
                    layer !is GroupLayer -> ToolKey.LAYER_EMBOSS
                    else -> ToolKey.NONE
                }
            ToolKey.TEXT_3D_ROTATE, ToolKey.LAYER_3D_ROTATE ->
                when {
                    layer is TextLayer -> ToolKey.TEXT_3D_ROTATE
                    layer !is GroupLayer -> ToolKey.LAYER_3D_ROTATE
                    else -> ToolKey.NONE
                }
            ToolKey.TEXT_PERSPECTIVE, ToolKey.LAYER_PERSPECTIVE ->
                when {
                    layer is TextLayer -> ToolKey.TEXT_PERSPECTIVE
                    layer !is GroupLayer -> ToolKey.LAYER_PERSPECTIVE
                    else -> ToolKey.NONE
                }
            ToolKey.TEXT_TEXTURE, ToolKey.LAYER_TEXTURE ->
                when (layer) {
                    is TextLayer -> ToolKey.TEXT_TEXTURE
                    !is GroupLayer -> ToolKey.LAYER_TEXTURE
                    else -> ToolKey.NONE
                }
            ToolKey.TEXT_FILTER, ToolKey.LAYER_FILTER ->
                when (layer) {
                    is TextLayer -> ToolKey.TEXT_FILTER
                    !is GroupLayer -> ToolKey.LAYER_FILTER
                    else -> ToolKey.NONE
                }
            ToolKey.LAYER_SIZE -> if (layer !is TextLayer) tool else ToolKey.NONE
            ToolKey.LAYER_COLOR ->
                if (layer is ShapeLayer || layer is BezierLayer || layer is ArrowLayer || layer is VectorLayer) tool else ToolKey.NONE
            ToolKey.LAYER_COLOR_OVERLAY, ToolKey.LAYER_ERASE_COLOR ->
                if (layer !is TextLayer && layer !is GroupLayer) tool else ToolKey.NONE
            ToolKey.LAYER_CORNERS ->
                if (layer is ImageLayer || layer is ShapeLayer) tool else ToolKey.NONE
            ToolKey.LAYER_3D_SHAPE ->
                if (layer !is TextLayer && layer !is GroupLayer) tool else ToolKey.NONE
            ToolKey.LAYER_TEXT_WRAP ->
                if (layer is ImageLayer || layer is ShapeLayer || layer is VectorLayer || layer is BezierLayer) tool else ToolKey.NONE
            ToolKey.SHAPE_PICKER -> if (layer is ShapeLayer) tool else ToolKey.NONE
            ToolKey.BEZIER_EDITOR -> if (layer is BezierLayer) tool else ToolKey.NONE
            ToolKey.ARROW_EDITOR -> if (layer is ArrowLayer) tool else ToolKey.NONE
            else -> ToolKey.NONE
        }
    }

    fun isToolSupportedForLayer(tool: ToolKey, layer: CanvasLayer?): Boolean =
        resolveToolForLayer(tool, layer) != ToolKey.NONE

    fun selectLayer(layerId: String?) {
        val curUi = _ui.value
        val modalLocked = curUi.isDrawMode ||
            curUi.isMaskEditMode ||
            curUi.isEraseLoupeActive ||
            curUi.batchToolMode != BatchToolMode.NONE
        if (modalLocked && layerId == null) return

        if (modalLocked) {
            _liveTransform.value = null
            _project.update { state ->
                if (state.selectedLayerId == layerId) return@update state
                state.copy(selectedLayerId = layerId)
            }
            return
        }

        val currentSelectedId = _project.value.selectedLayerId
        if (layerId != null && layerId == currentSelectedId) {
            return
        }

        // Commit any active/uncommitted live transform or tool changes on Layer A before switching
        if (_liveTransform.value != null) {
            commitLiveTransform()
        }
        val activeToolBefore = curUi.activeTool
        if (activeToolBefore != ToolKey.NONE) {
            val prevSnap = toolSnapshot
            toolSnapshot = null
            vectorizePreviewJob?.cancel()
            if (prevSnap != null && prevSnap != _project.value) {
                pushHistory(prevSnap)
            }
        }

        _project.update { state ->
            if (state.selectedLayerId == layerId) return@update state
            state.copy(selectedLayerId = layerId)
        }

        val selected = _project.value.layers.firstOrNull { it.id == layerId }
        val nextTool = if (activeToolBefore != ToolKey.NONE && selected != null) {
            resolveToolForLayer(activeToolBefore, selected)
        } else {
            ToolKey.NONE
        }
        if (nextTool != ToolKey.NONE) {
            toolSnapshot = _project.value
        }

        when (selected) {
            is TextLayer -> _ui.update {
                it.copy(
                    activeTab = BottomTab.TEXT,
                    activeTool = nextTool,
                    isMaskEditMode = false,
                    filterBrushActive = false,
                    vectorizePreview = null
                )
            }
            is ImageLayer, is ShapeLayer, is DrawingLayer, is BezierLayer, is ArrowLayer, is VectorLayer, is GroupLayer ->
                _ui.update {
                    it.copy(
                        activeTab = BottomTab.ELEMENTS,
                        activeTool = nextTool,
                        isMaskEditMode = false,
                        filterBrushActive = false,
                        vectorizePreview = null
                    )
                }
            null -> _ui.update {
                it.copy(
                    activeTool = ToolKey.NONE,
                    isMaskEditMode = false,
                    filterBrushActive = false,
                    vectorizePreview = null
                )
            }
        }
    }

    fun startDefaultProject() {
        val ctx = getApplication<Application>()
        BitmapUtils.clearPinnedProxies()
        pageUndoStacks.clear()
        pageRedoStacks.clear()
        autosaveJob?.cancel()
        hasUserEditedSession = false
        _project.value = ProjectState(
            projectName = "New Project",
            canvasWidth = 1080,
            canvasHeight = 1080,
            background = CanvasBackground.Image(BitmapUtils.NEW_PROJECT_COVER_PATH),
            layers = emptyList(),
            selectedLayerId = null
        )
        syncUndoFlags()
        _ui.update {
            it.copy(
                activeTool = ToolKey.NONE,
                isDrawMode = false,
                currentProjectSource = null,
                currentProjectDisplayName = "Untitled"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                BitmapUtils.getCachedBitmap(
                    path = BitmapUtils.NEW_PROJECT_COVER_PATH,
                    maxDim = minOf(DeviceTierManager.maxEffectEdgePx, DeviceTierManager.maxWorkingProxyEdgePx),
                    allowSyncDecode = true,
                    pinForProject = false,
                    preferRgb565 = true
                )
            }
            runCatching { AutoSaveManager.clearRecovery(ctx) }
            runCatching {
                File(ctx.filesDir, "autosave.lb").delete()
                File(ctx.filesDir, "autosave.lumalab").delete()
            }
        }
    }

    private fun defaultNewTextColor(bg: CanvasBackground): Int {
        val lum = when (bg) {
            is CanvasBackground.SolidColor -> android.graphics.Color.luminance(bg.color)
            is CanvasBackground.Gradient -> {
                val stops = bg.config.resolvedStops()
                if (stops.isEmpty()) 0.5f
                else stops.map { android.graphics.Color.luminance(it.color) }.average().toFloat()
            }
            is CanvasBackground.Transparent -> 1.0f
            is CanvasBackground.Image -> {
                val bmp = BitmapUtils.getCachedBitmap(bg.imagePath, 64, allowSyncDecode = true)
                if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                    var sum = 0f
                    var cnt = 0
                    val stepX = (bmp.width / 5).coerceAtLeast(1)
                    val stepY = (bmp.height / 5).coerceAtLeast(1)
                    for (py in 0 until bmp.height step stepY) {
                        for (px in 0 until bmp.width step stepX) {
                            sum += android.graphics.Color.luminance(bmp.getPixel(px, py))
                            cnt++
                        }
                    }
                    if (cnt > 0) sum / cnt else 0.5f
                } else {
                    if (bg.imagePath.contains("new_project_cover", ignoreCase = true)) 0.15f else 0.5f
                }
            }
        }
        return if (lum < 0.35f) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }

    fun addTextLayer(initialText: String = "New Text", openEditor: Boolean = true, withHighContrastShadow: Boolean = false) {
        val stateNow = _project.value
        val cw = stateNow.canvasWidth.toFloat()
        val ch = stateNow.canvasHeight.toFloat()
        val defaultCol = defaultNewTextColor(stateNow.background)
        val draftLayer = TextLayer(
            name = initialText.lineSequence().firstOrNull()?.take(18) ?: "Text ${countLayersOfType<TextLayer>() + 1}",
            x = cw / 2f,
            y = ch / 2f,
            width = (cw * 0.86f).coerceIn(320f, 1400f),
            height = 120f,
            text = initialText,
            fontSize = (minOf(cw, ch) * 0.085f).coerceIn(48f, 140f),
            color = defaultCol,
            verticalAlignment = TextVerticalAlign.TOP,
            shadow = if (withHighContrastShadow) {
                val shadowCol = if (defaultCol == 0xFF000000.toInt()) 0x55FFFFFF.toInt() else 0xBB000000.toInt()
                ShadowConfig(enabled = true, blurRadius = 8f, offsetX = 0f, offsetY = 2f, color = shadowCol)
            } else {
                ShadowConfig()
            }
        )
        val (tightW, tightH) = CanvasRenderer.measureTextLayerTightSize(draftLayer)
        val newLayer = draftLayer.copy(
            width = (tightW + 24f).coerceIn(80f, (cw * 0.88f).coerceAtLeast(320f)),
            height = tightH.coerceAtLeast(draftLayer.fontSize * 1.15f)
        )
        commitProjectChange { state ->
            state.copy(layers = state.layers + newLayer, selectedLayerId = newLayer.id)
        }
        _ui.update {
            it.copy(
                activeTab = BottomTab.TEXT,
                isDrawMode = false,
                showTextInputDialog = openEditor,
                editingTextLayerId = if (openEditor) newLayer.id else null
            )
        }
    }

    fun openTextEditor(layerId: String) {
        _ui.update { it.copy(showTextInputDialog = true, editingTextLayerId = layerId) }
    }

    fun openPrimaryEditForLayer(layerId: String) {
        val layer = _project.value.layers.firstOrNull { it.id == layerId } ?: return
        selectLayer(layerId)
        when (layer) {
            is TextLayer -> openTextEditor(layer.id)
            is ShapeLayer -> if (layer.inShapeText.enabled) openTextEditor(layer.id) else openToolForLayer(layer.id, ToolKey.SHAPE_PICKER)
            is BezierLayer -> if (layer.textOnPathEnabled || layer.inShapeText.enabled) openTextEditor(layer.id) else openToolForLayer(layer.id, ToolKey.BEZIER_EDITOR)
            is ArrowLayer -> openToolForLayer(layer.id, ToolKey.ARROW_EDITOR)
            is VectorLayer -> openToolForLayer(layer.id, ToolKey.LAYER_COLOR)
            is DrawingLayer -> enterDrawMode()
            is ImageLayer -> openToolForLayer(layer.id, ToolKey.LAYER_ADJUST)
            is GroupLayer -> openToolForLayer(layer.id, ToolKey.LAYER_POSITION)
        }
    }

    fun closeTextEditor() {
        _ui.update { it.copy(showTextInputDialog = false, editingTextLayerId = null) }
    }

    fun updateTextContent(layerId: String, newText: String) {
        val clean = newText.ifBlank { "Text" }
        commitProjectChange { state ->
            val target = state.layers.firstOrNull { it.id == layerId }
            val fgid = TextWrapEngine.flowGroupIdOf(target)
            state.copy(
                layers = state.layers.map { l ->
                    when {
                        l.id == layerId && l is TextLayer -> {
                            val clampedFontSpans = l.fontSpans.mapNotNull { sp ->
                                val s = sp.start.coerceIn(0, clean.length)
                                val e = sp.end.coerceIn(0, clean.length)
                                if (s < e) sp.copy(start = s, end = e) else null
                            }
                            val clampedColorSpans = l.colorSpans.mapNotNull { sp ->
                                val s = sp.start.coerceIn(0, clean.length)
                                val e = sp.end.coerceIn(0, clean.length)
                                if (s < e) sp.copy(start = s, end = e) else null
                            }
                            val temp = l.copy(
                                text = clean,
                                name = clean.lineSequence().firstOrNull()?.take(18) ?: l.name,
                                fontSpans = clampedFontSpans,
                                colorSpans = clampedColorSpans,
                                areaHeight = if (l.flowGroupId.isNullOrBlank()) 0f else l.areaHeight
                            )
                            val unwrappedW = CanvasRenderer.measureMinUnwrappedTextWidth(temp)
                            val maxBoxW = (state.canvasWidth * 0.90f).coerceAtLeast(320f)
                            val sized = temp.copy(width = unwrappedW.coerceIn(80f, maxBoxW))
                            sized.copy(height = CanvasRenderer.measureTextLayerHeight(sized))
                        }
                        l.id == layerId && l is BezierLayer && !l.inShapeText.enabled -> {
                            l.copy(textOnPathEnabled = true, pathText = clean)
                        }
                        l.id == layerId || (fgid != null && TextWrapEngine.flowGroupIdOf(l) == fgid) -> {
                            val curIn = TextWrapEngine.inShapeTextOf(l)
                            if (curIn != null && (curIn.enabled || l.id == layerId)) {
                                val clampedF = curIn.fontSpans.mapNotNull { sp ->
                                    val s = sp.start.coerceIn(0, clean.length)
                                    val e = sp.end.coerceIn(0, clean.length)
                                    if (s < e) sp.copy(start = s, end = e) else null
                                }
                                val clampedC = curIn.colorSpans.mapNotNull { sp ->
                                    val s = sp.start.coerceIn(0, clean.length)
                                    val e = sp.end.coerceIn(0, clean.length)
                                    if (s < e) sp.copy(start = s, end = e) else null
                                }
                                TextWrapEngine.withInShapeAndFlow(
                                    l,
                                    inShapeText = curIn.copy(
                                        enabled = true,
                                        text = clean,
                                        fontSpans = clampedF,
                                        colorSpans = clampedC
                                    )
                                )
                            } else l
                        }
                        else -> l
                    }
                }
            )
        }
        closeTextEditor()
    }

    fun addShapeLayer(shapeType: ShapeType) {
        toolSnapshot = _project.value
        val cw = _project.value.canvasWidth.toFloat()
        val ch = _project.value.canvasHeight.toFloat()
        val size = minOf(cw, ch) * 0.36f
        val newLayer = ShapeLayer(
            name = shapeType.displayName,
            x = cw / 2f,
            y = ch / 2f,
            width = size,
            height = size,
            shapeType = shapeType,
            fillColor = 0xFFFFFFFF.toInt(),
            cornerRadius = if (shapeType == ShapeType.ROUNDED_RECT) (size / 2f) * 0.20f else 0f,
            cornerRadiusPercent = if (shapeType == ShapeType.ROUNDED_RECT) 20f else 0f
        )
        _project.update { state ->
            state.copy(layers = state.layers + newLayer, selectedLayerId = newLayer.id)
        }
        _ui.update { it.copy(activeTab = BottomTab.ELEMENTS, activeTool = ToolKey.SHAPE_PICKER, isDrawMode = false) }
    }

    fun addImageAssetLayer(assetPath: String, title: String) {
        viewModelScope.launch {
            val dims = withContext(Dispatchers.IO) {
                BitmapUtils.getSourceDimensions(assetPath) ?: run {
                    val bmp = BitmapUtils.getCachedBitmap(assetPath, BitmapUtils.MAX_PREVIEW_DIM)
                    if (bmp != null) bmp.width to bmp.height else null
                }
            }
            val imgW = (dims?.first ?: 420).toFloat().coerceAtLeast(1f)
            val imgH = (dims?.second ?: 420).toFloat().coerceAtLeast(1f)
            val cw = _project.value.canvasWidth.toFloat()
            val ch = _project.value.canvasHeight.toFloat()
            val fitScale = minOf((cw * 0.42f) / imgW, (ch * 0.42f) / imgH)
            val minScale = minOf(80f / imgW, 80f / imgH)
            val finalScale = fitScale.coerceAtLeast(minScale)
            val w = (imgW * finalScale).coerceAtLeast(1f)
            val h = (imgH * finalScale).coerceAtLeast(1f)

            val imgLayer = ImageLayer(
                name = title,
                x = cw / 2f,
                y = ch / 2f,
                width = w,
                height = h,
                imagePath = assetPath
            )
            val inDrawer = _ui.value.activeTool == ToolKey.STICKER_PICKER
            commitProjectChange(recordHistory = !inDrawer) { state ->
                state.copy(layers = state.layers + imgLayer, selectedLayerId = imgLayer.id)
            }
            _ui.update {
                it.copy(
                    activeTab = BottomTab.ELEMENTS,
                    showStickerBrowserDialog = false,
                    isDrawMode = false
                )
            }
        }
    }

    fun stageImageImportForCrop(
        uri: Uri,
        target: ImportTarget,
        replaceLayerId: String? = null
    ) {
        val ctx = getApplication<Application>()
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val origPath = BitmapUtils.importUriOriginalToFile(ctx, uri)
            if (origPath == null) {
                _ui.update { it.copy(isBusy = false, snackbarMessage = "Could not decode selected image") }
                return@launch
            }
            val proxyCap = DeviceTierManager.maxWorkingProxyEdgePx
            val decoded = withContext(Dispatchers.IO) {
                BitmapUtils.decodeFileSafe(
                    path = origPath,
                    maxDim = proxyCap,
                    preferRgb565 = (target == ImportTarget.BACKGROUND)
                )
            }
            if (decoded == null) {
                File(origPath).delete()
                _ui.update { it.copy(isBusy = false, snackbarMessage = "Could not decode selected image") }
                return@launch
            }
            val prevOrig = pendingImportOriginalPath
            if (prevOrig != null && prevOrig != origPath) {
                File(prevOrig).delete()
            }
            pendingImportOriginalPath = origPath
            val prevPending = _ui.value.pendingImportCropBitmap
            if (prevPending != null && prevPending !== decoded && !prevPending.isRecycled) {
                prevPending.recycle()
            }
            _ui.update {
                it.copy(
                    isBusy = false,
                    pendingImportCropBitmap = decoded,
                    pendingImportTarget = target,
                    pendingImportReplaceLayerId = replaceLayerId
                )
            }
        }
    }

    fun cancelPendingImportCrop() {
        val pending = _ui.value.pendingImportCropBitmap
        val origPath = pendingImportOriginalPath
        pendingImportOriginalPath = null
        _ui.update {
            it.copy(
                pendingImportCropBitmap = null,
                pendingImportReplaceLayerId = null
            )
        }
        if (pending != null && !pending.isRecycled) {
            pending.recycle()
        }
        if (origPath != null) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { File(origPath).delete() } }
        }
    }

    private fun resizeProjectCanvasToImageAspect(
        state: ProjectState,
        imgW: Int,
        imgH: Int,
        assetPath: String
    ): ProjectState {
        val w = imgW.coerceAtLeast(1)
        val h = imgH.coerceAtLeast(1)
        val aspect = (w.toFloat() / h.toFloat()).coerceIn(0.15f, 6.5f)
        val targetMax = maxOf(state.canvasWidth, state.canvasHeight).coerceIn(1080, 1920)
        val (newW, newH) = if (aspect >= 1f) {
            targetMax to (targetMax / aspect).roundToInt().coerceIn(256, 2048)
        } else {
            (targetMax * aspect).roundToInt().coerceIn(256, 2048) to targetMax
        }
        val oldCx = state.canvasWidth / 2f
        val oldCy = state.canvasHeight / 2f
        val newCx = newW / 2f
        val newCy = newH / 2f
        val shiftedLayers = if (newW != state.canvasWidth || newH != state.canvasHeight) {
            state.layers.map { l -> l.withTransform(x = l.x - oldCx + newCx, y = l.y - oldCy + newCy) }
        } else state.layers
        return state.copy(
            canvasWidth = newW,
            canvasHeight = newH,
            layers = shiftedLayers,
            background = CanvasBackground.Image(assetPath)
        )
    }

    fun confirmPendingImportCrop(croppedBitmap: Bitmap, cropRect: NormalizedRect = NormalizedRect()) {
        val ctx = getApplication<Application>()
        val target = _ui.value.pendingImportTarget
        val replaceLayerId = _ui.value.pendingImportReplaceLayerId
        val origPending = _ui.value.pendingImportCropBitmap
        val origFilePath = pendingImportOriginalPath
        pendingImportOriginalPath = null
        _ui.update { it.copy(isBusy = true, pendingImportCropBitmap = null, pendingImportReplaceLayerId = null) }
        viewModelScope.launch {
            val isFullUnchanged = origFilePath != null &&
                origPending != null &&
                !origPending.isRecycled &&
                croppedBitmap.width == origPending.width &&
                croppedBitmap.height == origPending.height &&
                cropRect.left <= 0.005f && cropRect.top <= 0.005f &&
                cropRect.right >= 0.995f && cropRect.bottom >= 0.995f

            val assetPath = if (isFullUnchanged && origFilePath != null) {
                // Keep original full-res file path on disk for Export; store only bounded working proxy in RAM
                val proxyCap = DeviceTierManager.maxWorkingProxyEdgePx
                BitmapUtils.putCachedBitmap(origFilePath, croppedBitmap, proxyCap)
                BitmapUtils.putCachedAlphaTightBounds(origFilePath, BitmapUtils.computeAlphaTightBoundsSync(croppedBitmap))
                origFilePath
            } else {
                if (origFilePath != null) {
                    withContext(Dispatchers.IO) { runCatching { File(origFilePath).delete() } }
                }
                val safeCrop = BitmapUtils.ensureSoftwareArgb8888(croppedBitmap)
                val saved = BitmapUtils.saveBitmapAsProjectAsset(ctx, safeCrop)
                if (safeCrop !== croppedBitmap && !safeCrop.isRecycled) {
                    safeCrop.recycle()
                }
                saved
            }
            if (origPending != null && origPending !== croppedBitmap && !origPending.isRecycled) {
                origPending.recycle()
            }
            if (assetPath == null) {
                _ui.update { it.copy(isBusy = false, snackbarMessage = "Failed to save cropped image") }
                return@launch
            }
            when (target) {
                ImportTarget.LAYER -> {
                    val imgW = croppedBitmap.width.coerceAtLeast(1).toFloat()
                    val imgH = croppedBitmap.height.coerceAtLeast(1).toFloat()
                    val cw = _project.value.canvasWidth.toFloat()
                    val ch = _project.value.canvasHeight.toFloat()
                    val fitScale = minOf((cw * 0.65f) / imgW, (ch * 0.65f) / imgH)
                    val minScale = minOf(80f / imgW, 80f / imgH)
                    val finalScale = fitScale.coerceAtLeast(minScale)
                    val w = imgW * finalScale
                    val h = imgH * finalScale

                    commitProjectChange { state ->
                        if (replaceLayerId != null && state.layers.any { it.id == replaceLayerId && it is ImageLayer }) {
                            state.copy(
                                layers = state.layers.map { l ->
                                    if (l.id == replaceLayerId && l is ImageLayer) {
                                        l.copy(imagePath = assetPath, width = w, height = h, cropRect = NormalizedRect())
                                    } else l
                                }
                            )
                        } else {
                            val imgLayer = ImageLayer(
                                name = "Image ${countLayersOfType<ImageLayer>() + 1}",
                                x = cw / 2f,
                                y = ch / 2f,
                                width = w,
                                height = h,
                                imagePath = assetPath
                            )
                            state.copy(layers = state.layers + imgLayer, selectedLayerId = imgLayer.id)
                        }
                    }
                    _ui.update {
                        it.copy(isBusy = false, activeTab = BottomTab.ELEMENTS, activeTool = ToolKey.NONE, isDrawMode = false)
                    }
                }
                ImportTarget.BACKGROUND -> {
                    val imgW = croppedBitmap.width.coerceAtLeast(1)
                    val imgH = croppedBitmap.height.coerceAtLeast(1)
                    commitProjectChange { state ->
                        resizeProjectCanvasToImageAspect(state, imgW, imgH, assetPath)
                    }
                    _ui.update { it.copy(isBusy = false, snackbarMessage = "Background updated") }
                }
                ImportTarget.TEXTURE -> {
                    updateSelectedLayer(true) { l ->
                        when (l) {
                            is TextLayer -> l.copy(texturePath = assetPath)
                            is ShapeLayer -> l.copy(texturePath = assetPath)
                            is ImageLayer -> l.copy(texturePath = assetPath)
                            else -> l
                        }
                    }
                    _ui.update { it.copy(isBusy = false, snackbarMessage = "Texture applied") }
                }
            }
        }
    }

    fun importImageLayer(uri: Uri, replaceLayerId: String? = null) {
        stageImageImportForCrop(uri, ImportTarget.LAYER, replaceLayerId)
    }

    fun commitEditedImageBitmap(layerId: String, editedBitmap: Bitmap) {
        val ctx = getApplication<Application>()
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val (newPath, tightNorm) = withContext(Dispatchers.IO) {
                val p = BitmapUtils.saveBitmapAsProjectAsset(ctx, editedBitmap)
                val b = if (p != null) BitmapUtils.computeAlphaTightBoundsSync(editedBitmap) else null
                p to b
            }
            if (newPath != null) {
                if (tightNorm != null) {
                    BitmapUtils.putCachedAlphaTightBounds(newPath, tightNorm)
                }
                commitProjectChange { state ->
                    state.copy(
                        layers = state.layers.map { l ->
                            if (l.id == layerId && l is ImageLayer) l.copy(imagePath = newPath) else l
                        }
                    )
                }
                BitmapUtils.notifyAsyncUpdate()
                _ui.update {
                    it.copy(
                        isBusy = false,
                        showEraseEditor = false,
                        showModernEraseEditor = false,
                        snackbarMessage = "Image updated"
                    )
                }
            } else {
                _ui.update { it.copy(isBusy = false, snackbarMessage = "Failed to save edited image") }
            }
        }
    }

    fun applyColorRemoveToSelected(targetColor: Int, tolerance: Float, smoothEdges: Float) {
        val layer = _project.value.selectedLayer as? ImageLayer ?: return
        val bmp = BitmapUtils.getCachedBitmap(layer.imagePath) ?: return
        val ctx = getApplication<Application>()
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val (newPath, tightNorm) = withContext(Dispatchers.IO) {
                val out = OpenCvEraseEngine.applyColorRemove(bmp, targetColor, tolerance, smoothEdges)
                val p = BitmapUtils.saveBitmapAsProjectAsset(ctx, out)
                val b = if (p != null) BitmapUtils.computeAlphaTightBoundsSync(out) else null
                if (!out.isRecycled) out.recycle()
                p to b
            }
            if (newPath != null) {
                if (tightNorm != null) {
                    BitmapUtils.putCachedAlphaTightBounds(newPath, tightNorm)
                }
                commitProjectChange { state ->
                    state.copy(
                        layers = state.layers.map { l ->
                            if (l.id == layer.id && l is ImageLayer) l.copy(imagePath = newPath) else l
                        }
                    )
                }
                BitmapUtils.notifyAsyncUpdate()
                _ui.update { it.copy(isBusy = false, snackbarMessage = "Color removed") }
            } else {
                _ui.update { it.copy(isBusy = false, snackbarMessage = "Color remove failed") }
            }
        }
    }

    fun applyPlabTextStyle(style: PlabTextStyle) {
        updateSelectedText(true) { t ->
            val l3d = if (style.layer3d.enabled || style.depth3d > 0.5f) {
                style.layer3d.copy(
                    enabled = style.layer3d.enabled || style.depth3d > 0.5f,
                    depth = if (style.layer3d.enabled) style.layer3d.depth else style.depth3d
                )
            } else {
                Layer3DConfig()
            }
            t.copy(
                color = style.color,
                gradient = style.gradient,
                stroke = style.stroke,
                shadow = style.shadow,
                innerShadow = style.innerShadow,
                emboss = style.emboss,
                fontKey = style.fontKey ?: t.fontKey,
                opacity = style.opacity,
                isBold = style.isBold,
                isItalic = style.isItalic,
                isUnderline = style.isUnderline,
                letterSpacing = style.letterSpacing,
                lineSpacing = style.lineSpacing,
                shadow3dEnabled = style.shadow3dEnabled,
                shadow3dColor = style.shadow3dColor,
                shadow3dOpacity = style.shadow3dOpacity,
                shadow3dBlur = style.shadow3dBlur,
                shadow3dExpand = style.shadow3dExpand,
                reflectionEnabled = style.reflectionEnabled,
                reflectionOpacity = style.reflectionOpacity,
                reflectionOffsetY = style.reflectionOffsetY,
                textBgColor = style.textBgColor,
                textBgGradient = style.textBgGradient,
                textBgRadius = style.textBgRadius
            ).withLayer3DConfig(l3d)
        }
        _ui.update { it.copy(showTextStylesDialog = false, snackbarMessage = "Applied style: ${style.name}") }
    }

    fun saveCurrentTextStyle() {
        val textLayer = _project.value.selectedLayer as? TextLayer ?: return
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val saved = ProjectSerializer.saveUserTextStyle(ctx, textLayer)
            val userStyles = withContext(Dispatchers.IO) { ProjectSerializer.listUserTextStyles(ctx) }
            _ui.update {
                it.copy(
                    userTextStyles = userStyles,
                    snackbarMessage = if (saved != null) "Text style saved to My Styles!" else "Unable to save text style"
                )
            }
        }
    }

    fun deleteUserTextStyle(style: PlabTextStyle) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { ProjectSerializer.deleteUserTextStyle(style) }
            val userStyles = withContext(Dispatchers.IO) { ProjectSerializer.listUserTextStyles(ctx) }
            _ui.update {
                it.copy(
                    userTextStyles = userStyles,
                    snackbarMessage = if (ok) "Deleted saved style" else "Could not delete style"
                )
            }
        }
    }

    fun setShowStoragePermissionDialog(show: Boolean) {
        _ui.update { it.copy(showStoragePermissionDialog = show) }
    }

    fun applyPlabPreset(preset: PlabPreset) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val state = withContext(Dispatchers.IO) {
                val parsed = BundledAssetManager.plabPresetToProjectState(ctx, preset).withSyncedActivePage()
                BitmapUtils.clearPinnedProxies()
                runCatching { BitmapUtils.predecodeProjectCriticalAssets(parsed) }
                parsed
            }
            commitProjectChange { state }
            _ui.update { it.copy(activeTool = ToolKey.NONE, isDrawMode = false, isMaskEditMode = false) }
            showMessage("Loaded preset: ${preset.name}")
        }
    }

    fun setBackgroundFromUri(uri: Uri) {
        stageImageImportForCrop(uri, ImportTarget.BACKGROUND)
    }

    fun setBackground(bg: CanvasBackground) {
        commitProjectChange { it.copy(background = bg) }
    }

    private fun resizePageState(page: PageState, w: Int, h: Int, dontRecrop: Boolean): PageState {
        val oldW = page.canvasWidth.coerceAtLeast(1).toFloat()
        val oldH = page.canvasHeight.coerceAtLeast(1).toFloat()
        if (oldW.roundToInt() == w && oldH.roundToInt() == h) return page
        return if (dontRecrop) {
            val dx = (w - oldW) / 2f
            val dy = (h - oldH) / 2f
            page.copy(
                canvasWidth = w,
                canvasHeight = h,
                layers = page.layers.map { l -> l.withTransform(x = l.x + dx, y = l.y + dy) }
            )
        } else {
            val sx = w.toFloat() / oldW
            val sy = h.toFloat() / oldH
            val uScale = minOf(sx, sy).coerceIn(0.05f, 20f)
            fun scaleShadow(sh: ShadowConfig) = sh.copy(
                blurRadius = sh.blurRadius * uScale,
                offsetX = sh.offsetX * uScale,
                offsetY = sh.offsetY * uScale
            )
            fun scaleStroke(st: StrokeConfig) = st.copy(width = st.width * uScale)

            page.copy(
                canvasWidth = w,
                canvasHeight = h,
                layers = page.layers.map { l ->
                    val nx = l.x * sx
                    val ny = l.y * sy
                    when (l) {
                        is TextLayer -> {
                            val nextFs = (l.fontSize * uScale).coerceAtLeast(6f)
                            val rawW = (l.width * uScale).coerceAtLeast(48f)
                            val scaled = l.copy(
                                x = nx,
                                y = ny,
                                fontSize = nextFs,
                                width = rawW,
                                paddingH = l.paddingH * uScale,
                                paddingV = l.paddingV * uScale,
                                paddingLeft = l.paddingLeft * uScale,
                                paddingRight = l.paddingRight * uScale,
                                paddingTop = l.paddingTop * uScale,
                                paddingBottom = l.paddingBottom * uScale,
                                textBgRadius = l.textBgRadius * uScale,
                                stroke = scaleStroke(l.stroke),
                                shadow = scaleShadow(l.shadow),
                                innerShadow = scaleShadow(l.innerShadow)
                            )
                            val safeW = maxOf(rawW, nextFs * 0.9f, 36f)
                            val withW = scaled.copy(width = safeW)
                            withW.copy(height = CanvasRenderer.measureTextLayerHeight(withW))
                        }
                        is ImageLayer -> l.copy(
                            x = nx,
                            y = ny,
                            width = (l.width * uScale).coerceAtLeast(8f),
                            height = (l.height * uScale).coerceAtLeast(8f),
                            cornerRadius = l.cornerRadius * uScale,
                            stroke = scaleStroke(l.stroke),
                            shadow = scaleShadow(l.shadow),
                            innerShadow = scaleShadow(l.innerShadow)
                        )
                        is ShapeLayer -> l.copy(
                            x = nx,
                            y = ny,
                            width = (l.width * uScale).coerceAtLeast(8f),
                            height = (l.height * uScale).coerceAtLeast(8f),
                            cornerRadius = l.cornerRadius * uScale,
                            stroke = scaleStroke(l.stroke),
                            shadow = scaleShadow(l.shadow),
                            innerShadow = scaleShadow(l.innerShadow)
                        )
                        is DrawingLayer -> l.copy(
                            x = nx,
                            y = ny,
                            width = (l.width * sx).coerceAtLeast(8f),
                            height = (l.height * sy).coerceAtLeast(8f),
                            strokes = l.strokes.map { ds ->
                                ds.copy(
                                    width = ds.width * uScale,
                                    neonRadius = ds.neonRadius * uScale,
                                    points = ds.points.map { pt -> StrokePoint(pt.x * sx, pt.y * sy) }
                                )
                            },
                            stroke = scaleStroke(l.stroke),
                            shadow = scaleShadow(l.shadow)
                        )
                        is ArrowLayer -> l.copy(
                            x = nx,
                            y = ny,
                            width = (l.width * uScale).coerceAtLeast(8f),
                            height = (l.height * uScale).coerceAtLeast(8f),
                            headSize = l.headSize * uScale,
                            shaftThickness = l.shaftThickness * uScale,
                            stroke = scaleStroke(l.stroke),
                            shadow = scaleShadow(l.shadow)
                        )
                        is BezierLayer -> l.copy(
                            x = nx,
                            y = ny,
                            width = (l.width * uScale).coerceAtLeast(8f),
                            height = (l.height * uScale).coerceAtLeast(8f),
                            pathTextSize = l.pathTextSize * uScale,
                            stroke = scaleStroke(l.stroke),
                            shadow = scaleShadow(l.shadow)
                        )
                        is VectorLayer -> l.copy(
                            x = nx,
                            y = ny,
                            width = (l.width * uScale).coerceAtLeast(8f),
                            height = (l.height * uScale).coerceAtLeast(8f),
                            stroke = scaleStroke(l.stroke),
                            shadow = scaleShadow(l.shadow)
                        )
                        else -> l.withTransform(x = nx, y = ny)
                    }
                }
            )
        }
    }

    fun setCanvasSize(
        newWidth: Int,
        newHeight: Int,
        dontRecrop: Boolean = false,
        pageScope: ExportPageScope = ExportPageScope.CURRENT_PAGE,
        customRange: String = ""
    ) {
        val w = newWidth.coerceIn(64, 4096)
        val h = newHeight.coerceIn(64, 4096)
        commitProjectChange { state ->
            val pages = state.resolvedPages()
            val targetIndices = ExportManager.parsePageIndices(
                totalPages = pages.size,
                currentIdx = state.currentPageIndex,
                scope = pageScope,
                customRange = customRange
            ).toSet()
            val nextPages = pages.mapIndexed { idx, p ->
                if (idx in targetIndices) resizePageState(p, w, h, dontRecrop) else p
            }
            val synced = applyPagesAndSelect(state, nextPages, state.currentPageIndex)
            if (state.pages.isEmpty() && nextPages.size <= 1) synced.copy(pages = emptyList()) else synced
        }
    }

    fun importTextureForSelected(uri: Uri) {
        stageImageImportForCrop(uri, ImportTarget.TEXTURE)
    }

    fun updateSelectedLayerTransform(
        x: Float? = null, y: Float? = null, scaleX: Float? = null,
        scaleY: Float? = null, rotation: Float? = null, recordHistory: Boolean = false
    ) {
        val id = _project.value.selectedLayerId ?: return
        commitProjectChange(recordHistory = recordHistory) { state ->
            val target = state.layers.firstOrNull { it.id == id } ?: return@commitProjectChange state
            if (target.isLocked) return@commitProjectChange state
            if (target is GroupLayer) {
                val nextX = x ?: target.x
                val nextY = y ?: target.y
                val nextSx = CanvasRenderer.clampSignedScale(scaleX ?: target.scaleX)
                val nextSy = CanvasRenderer.clampSignedScale(scaleY ?: target.scaleY)
                val nextRot = rotation ?: target.rotation
                val rsx = if (kotlin.math.abs(target.scaleX) > 0.001f) nextSx / target.scaleX else 1f
                val rsy = if (kotlin.math.abs(target.scaleY) > 0.001f) nextSy / target.scaleY else 1f
                val dRot = nextRot - target.rotation
                val rad = Math.toRadians(dRot.toDouble())
                val cs = kotlin.math.cos(rad).toFloat()
                val sn = kotlin.math.sin(rad).toFloat()
                val descendants = LayerGroupUtils.collectDescendantIds(target.id, state.layers)
                val byId = state.layers.associateBy { it.id }

                return@commitProjectChange state.copy(
                    layers = state.layers.map { l ->
                        when {
                            l.id == target.id -> l.withTransform(nextX, nextY, nextSx, nextSy, nextRot)
                            l.id in descendants && !LayerGroupUtils.isEffectivelyLocked(l, byId) -> {
                                val relX = (l.x - target.x) * rsx
                                val relY = (l.y - target.y) * rsy
                                val rotX = relX * cs - relY * sn
                                val rotY = relX * sn + relY * cs
                                l.withTransform(
                                    x = nextX + rotX,
                                    y = nextY + rotY,
                                    scaleX = CanvasRenderer.clampSignedScale(l.scaleX * rsx),
                                    scaleY = CanvasRenderer.clampSignedScale(l.scaleY * rsy),
                                    rotation = l.rotation + dRot
                                )
                            }
                            else -> l
                        }
                    }
                )
            }

            val updatedLayers = state.layers.map { l ->
                if (l.id == id && !l.isLocked) {
                    l.withTransform(
                        x = x ?: l.x,
                        y = y ?: l.y,
                        scaleX = CanvasRenderer.clampSignedScale(scaleX ?: l.scaleX),
                        scaleY = CanvasRenderer.clampSignedScale(scaleY ?: l.scaleY),
                        rotation = rotation ?: l.rotation
                    )
                } else l
            }
            state.copy(
                layers = if (target.parentGroupId != null) recomputeAncestorGroupBounds(updatedLayers, target.parentGroupId) else updatedLayers
            )
        }
    }

    private fun recomputeAncestorGroupBounds(layers: List<CanvasLayer>, startGroupId: String?): List<CanvasLayer> {
        var curLayers = layers
        var curGid = startGroupId
        val visited = HashSet<String>()
        while (curGid != null && visited.add(curGid)) {
            val grp = curLayers.firstOrNull { it.id == curGid } as? GroupLayer ?: break
            val descIds = LayerGroupUtils.collectDescendantIds(grp.id, curLayers)
            val members = curLayers.filter { it.id in descIds && it !is GroupLayer }
            if (members.isNotEmpty()) {
                val aabb = CanvasRenderer.computeGroupWorldAabb(grp, curLayers)
                val updatedGrp = grp.copy(
                    x = aabb.centerX(),
                    y = aabb.centerY(),
                    width = aabb.width().coerceAtLeast(16f),
                    height = aabb.height().coerceAtLeast(16f),
                    scaleX = 1f,
                    scaleY = 1f,
                    rotation = 0f
                )
                curLayers = curLayers.map { if (it.id == grp.id) updatedGrp else it }
            }
            curGid = grp.parentGroupId
        }
        return curLayers
    }

    fun updateSelectedLayer(recordHistory: Boolean = true, updater: (CanvasLayer) -> CanvasLayer) {
        val id = _project.value.selectedLayerId ?: return
        var shouldInvalidate3d = false
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(layers = state.layers.map { l ->
                if (l.id != id) l else {
                    val next = updater(l)
                    val prevPs = when (l) {
                        is ImageLayer -> l.psFilter
                        is TextLayer -> l.psFilter
                        is ShapeLayer -> l.psFilter
                        else -> null
                    }
                    val nextPs = when (next) {
                        is ImageLayer -> next.psFilter
                        is TextLayer -> next.psFilter
                        is ShapeLayer -> next.psFilter
                        else -> null
                    }
                    val prev3d = (l as? TextLayer)?.let { Triple(it.is3dTextEnabled, it.depth3d, it.obliqueAngle3d) }
                    val next3d = (next as? TextLayer)?.let { Triple(it.is3dTextEnabled, it.depth3d, it.obliqueAngle3d) }
                    if (prevPs != nextPs || prev3d != next3d) {
                        shouldInvalidate3d = true
                    }
                    next
                }
            })
        }
        if (shouldInvalidate3d) {
            MetalGlass3DEngine.invalidateLayer(id)
            PhotoshopFilterEngine.invalidateLayer(id)
            BitmapUtils.evictProcessedLayersFor(id)
        }
    }

    fun addDirectLayer(layer: CanvasLayer) {
        commitProjectChange(recordHistory = true) { state ->
            state.copy(
                layers = state.layers + layer,
                selectedLayerId = layer.id
            )
        }
        val nextTab = if (layer is TextLayer) BottomTab.TEXT else BottomTab.ELEMENTS
        _ui.update { it.copy(activeTab = nextTab, activeTool = ToolKey.NONE) }
    }

    fun addDesignerVectorIcon(icon: org.lumalab.app.assets.DesignerVectorIcon) {
        val state = _project.value
        val dim = minOf(state.canvasWidth, state.canvasHeight) * 0.24f
        addDirectLayer(
            VectorLayer(
                name = icon.title,
                x = state.canvasWidth / 2f,
                y = state.canvasHeight / 2f,
                width = dim,
                height = dim,
                paths = icon.paths,
                sourceWidth = 24f,
                sourceHeight = 24f
            )
        )
    }

    fun convertSelectedTextToVectorPath() {
        val sel = _project.value.selectedLayer as? TextLayer ?: return
        val vec = TextPathConverter.convertTextLayerToVector(getApplication(), sel)
        if (vec == null) {
            showMessage("Could not outline empty text")
            return
        }
        commitProjectChange(recordHistory = true) { state ->
            state.copy(
                layers = state.layers.map { if (it.id == sel.id) vec else it },
                selectedLayerId = vec.id
            )
        }
        _ui.update { it.copy(activeTab = BottomTab.ELEMENTS, activeTool = ToolKey.NONE) }
        showMessage("Converted text to editable Vector Path!")
    }

    fun applyMagicResize(newW: Int, newH: Int) {
        commitProjectChange(recordHistory = true) { state ->
            MagicResizeEngine.resizeProject(state, newW, newH)
        }
        showMessage("Resized to ${newW}×${newH}")
    }

    fun loadDirectProjectState(loaded: ProjectState, displayName: String? = null) {
        BitmapUtils.clearPinnedProxies()
        _project.value = loaded
        pageUndoStacks.clear()
        pageRedoStacks.clear()
        syncUndoFlags()
        _ui.update {
            it.copy(
                currentProjectSource = null,
                currentProjectDisplayName = displayName ?: loaded.projectName,
                activeTool = ToolKey.NONE
            )
        }
        showMessage("Opened ${displayName ?: loaded.projectName}")
    }

    fun updateSelectedText(recordHistory: Boolean = true, updater: (TextLayer) -> TextLayer) {
        updateSelectedLayer(recordHistory) { l ->
            if (l is TextLayer) {
                val rawNext = updater(l)
                val next = if (rawNext.flowGroupId.isNullOrBlank() && !rawNext.wrapInEnabled) {
                    rawNext.copy(areaHeight = 0f)
                } else rawNext
                if (next.flowGroupId.isNullOrBlank() && next.areaHeight <= 0f) {
                    next.copy(height = CanvasRenderer.measureTextLayerHeight(next))
                } else next
            } else l
        }
    }

    fun updateSelectedShape(recordHistory: Boolean = true, updater: (ShapeLayer) -> ShapeLayer) {
        updateSelectedLayer(recordHistory) { l -> if (l is ShapeLayer) updater(l) else l }
    }

    fun updateSelectedShapeGeometry(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        cornerRadius: Float,
        cornerRadiusPercent: Float?,
        recordHistory: Boolean = false
    ) {
        updateSelectedShape(recordHistory) { shp ->
            if (shp.isLocked) shp
            else shp.copy(
                x = x,
                y = y,
                width = width.coerceAtLeast(16f),
                height = height.coerceAtLeast(16f),
                cornerRadius = cornerRadius.coerceAtLeast(0f),
                cornerRadiusPercent = cornerRadiusPercent
            )
        }
    }

    fun updateSelectedBezierGeometry(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        scaleX: Float,
        scaleY: Float,
        recordHistory: Boolean = false
    ) {
        updateSelectedBezier(recordHistory) { bl ->
            if (bl.isLocked) bl
            else bl.copy(
                x = x,
                y = y,
                width = width.coerceAtLeast(24f),
                height = height.coerceAtLeast(24f),
                scaleX = if (scaleX < 0f) -1f else 1f,
                scaleY = if (scaleY < 0f) -1f else 1f
            )
        }
    }

    fun openTextFrameCreator() {
        val state = _project.value
        val cw = state.canvasWidth.toFloat()
        val ch = state.canvasHeight.toFloat()
        val fw = (cw * 0.62f).coerceIn(260f, 720f)
        val fh = (ch * 0.44f).coerceIn(200f, 600f)
        val frame = TextLayer(
            name = "Text Frame ${countLayersOfType<TextLayer>() + 1}",
            x = cw * 0.5f,
            y = ch * 0.5f,
            width = fw,
            height = fh,
            areaHeight = fh,
            text = "Tap Edit to type or paste your paragraph...",
            fontSize = (minOf(cw, ch) * 0.045f).coerceIn(24f, 64f),
            color = defaultNewTextColor(state.background),
            isBold = false,
            alignment = TextAlignMode.LEFT,
            verticalAlignment = TextVerticalAlign.TOP,
            paddingH = 18f,
            paddingV = 18f,
            paddingLeft = 18f,
            paddingRight = 18f,
            paddingTop = 18f,
            paddingBottom = 18f,
            textBgColor = null,
            textBgGradient = null,
            wrapInEnabled = true,
            wrapInShape = WrapInShapeType.ROUNDED_RECT,
            wrapInPadding = 18f,
            wrapInShowBorder = false
        )
        commitProjectChange(recordHistory = true) { st ->
            st.copy(layers = st.layers + frame, selectedLayerId = frame.id)
        }
        _ui.update {
            it.copy(
                activeTab = BottomTab.TEXT,
                activeTool = ToolKey.TEXT_WRAP,
                isDrawMode = false,
                isMaskEditMode = false
            )
        }
    }

    fun addLinkedTextFrameFromSelected() {
        val state = _project.value
        val sel = state.selectedLayer
        if (sel is TextLayer) {
            val fgid = sel.flowGroupId ?: "tflow_${java.util.UUID.randomUUID().toString().take(8)}"
            val existingChain = state.layers.filterIsInstance<TextLayer>().filter { it.flowGroupId == fgid }
            val maxOrder = existingChain.maxOfOrNull { it.flowOrder } ?: 1
            val selOrder = if (sel.flowGroupId != null) sel.flowOrder else 1
            val cw = state.canvasWidth.toFloat()
            val ch = state.canvasHeight.toFloat()
            val selW = (sel.width * kotlin.math.abs(sel.scaleX)).coerceAtLeast(140f)
            val curH = (if (sel.areaHeight > 0f) sel.areaHeight else CanvasRenderer.measureTextLayerHeight(sel))
                .coerceIn(140f, ch * 0.72f)
            val gap = 24f
            val canPlaceRight = sel.x + selW * 0.5f + gap + selW <= cw - 12f
            val canPlaceLeft = sel.x - selW * 0.5f - gap - selW >= 12f
            val canPlaceBelow = sel.y + curH * 0.5f + gap + curH <= ch - 12f
            val canPlaceAbove = sel.y - curH * 0.5f - gap - curH >= 12f

            var box1X = sel.x
            var box1Y = sel.y
            var box1W = selW
            var box2W = selW
            val box2X: Float
            val box2Y: Float

            when {
                canPlaceRight -> {
                    box2X = sel.x + selW * 0.5f + gap + box2W * 0.5f
                    box2Y = sel.y
                }
                canPlaceLeft -> {
                    box2X = sel.x - selW * 0.5f - gap - box2W * 0.5f
                    box2Y = sel.y
                }
                canPlaceBelow -> {
                    box2X = sel.x
                    box2Y = sel.y + curH * 0.5f + gap + curH * 0.5f
                }
                canPlaceAbove -> {
                    box2X = sel.x
                    box2Y = sel.y - curH * 0.5f - gap - curH * 0.5f
                }
                else -> {
                    // Split wide/tall box into clean non-overlapping side-by-side columns
                    val colW = ((cw - 48f - gap) * 0.5f).coerceAtLeast(160f)
                    box1W = colW
                    box2W = colW
                    box1X = 24f + colW * 0.5f
                    box2X = cw - 24f - colW * 0.5f
                    val clampedY = sel.y.coerceIn(curH * 0.5f + 16f, (ch - curH * 0.5f - 16f).coerceAtLeast(curH * 0.5f + 16f))
                    box1Y = clampedY
                    box2Y = clampedY
                }
            }

            val nextOrder = maxOrder + 1
            val box2 = sel.copy(
                id = java.util.UUID.randomUUID().toString(),
                name = "Text Box $nextOrder",
                x = box2X.coerceIn(box2W * 0.5f + 8f, (cw - box2W * 0.5f - 8f).coerceAtLeast(box2W * 0.5f + 8f)),
                y = box2Y.coerceIn(curH * 0.5f + 8f, (ch - curH * 0.5f - 8f).coerceAtLeast(curH * 0.5f + 8f)),
                width = box2W,
                height = curH,
                scaleX = 1f,
                scaleY = 1f,
                areaHeight = curH,
                verticalAlignment = TextVerticalAlign.TOP,
                textBgColor = null,
                textBgGradient = null,
                flowGroupId = fgid,
                flowOrder = nextOrder
            )
            commitProjectChange(recordHistory = true) { st ->
                val updated = st.layers.map { l ->
                    if (l.id == sel.id && l is TextLayer) {
                        val nextArea = if (l.areaHeight > 0f) l.areaHeight else curH
                        l.copy(
                            x = box1X,
                            y = box1Y,
                            width = box1W,
                            scaleX = 1f,
                            scaleY = 1f,
                            flowGroupId = fgid,
                            flowOrder = selOrder,
                            areaHeight = nextArea,
                            height = nextArea,
                            verticalAlignment = TextVerticalAlign.TOP
                        )
                    } else l
                } + box2
                st.copy(layers = updated, selectedLayerId = sel.id)
            }
            showMessage("Linked Text Box $nextOrder added (1 -> $nextOrder)")
            return
        }
        if (sel == null || (sel !is ShapeLayer && sel !is BezierLayer && sel !is ImageLayer)) {
            openTextFrameCreator()
            return
        }
        val fgid = TextWrapEngine.flowGroupIdOf(sel) ?: "flow_${java.util.UUID.randomUUID().toString().take(8)}"
        val existingChain = state.layers.filter { TextWrapEngine.flowGroupIdOf(it) == fgid }
        val maxOrder = existingChain.maxOfOrNull { TextWrapEngine.flowOrderOf(it) } ?: 1
        val selOrder = if (TextWrapEngine.flowGroupIdOf(sel) != null) TextWrapEngine.flowOrderOf(sel) else 1
        val masterCfg = (TextWrapEngine.inShapeTextOf(sel) ?: ShapeInTextConfig()).copy(enabled = true)

        val cw = state.canvasWidth.toFloat()
        val ch = state.canvasHeight.toFloat()
        val fw = (sel.width * kotlin.math.abs(sel.scaleX)).coerceIn(180f, cw * 0.45f)
        val fh = (sel.height * kotlin.math.abs(sel.scaleY)).coerceIn(180f, ch * 0.45f)
        val candX = sel.x + fw + 28f
        val newX = if (candX + fw * 0.5f <= cw - 16f) candX else (sel.x - fw - 28f).coerceAtLeast(fw * 0.5f + 16f)
        val newY = if (candX + fw * 0.5f <= cw - 16f || sel.x - fw - 28f >= fw * 0.5f + 16f) sel.y
        else (sel.y + fh + 28f).coerceAtMost(ch - fh * 0.5f - 16f)

        val nextOrder = maxOrder + 1
        val newFrame = ShapeLayer(
            name = "Text Frame $nextOrder",
            x = newX.coerceIn(fw * 0.5f + 8f, (cw - fw * 0.5f - 8f).coerceAtLeast(fw * 0.5f + 8f)),
            y = newY.coerceIn(fh * 0.5f + 8f, (ch - fh * 0.5f - 8f).coerceAtLeast(fh * 0.5f + 8f)),
            width = fw,
            height = fh,
            shapeType = if (sel is ShapeLayer) sel.shapeType else ShapeType.ROUNDED_RECT,
            fillColor = if (sel is ShapeLayer) sel.fillColor else 0x00000000,
            stroke = if (sel is ShapeLayer) sel.stroke else StrokeConfig(enabled = false),
            cornerRadius = if (sel is ShapeLayer) sel.cornerRadius else 18f,
            inShapeText = masterCfg.copy(showShape = false),
            flowGroupId = fgid,
            flowOrder = nextOrder
        )
        commitProjectChange(recordHistory = true) { st ->
            val updated = st.layers.map { l ->
                if (l.id == sel.id) {
                    TextWrapEngine.withInShapeAndFlow(
                        l,
                        inShapeText = masterCfg,
                        flowGroupId = fgid,
                        flowOrder = selOrder
                    )
                } else l
            } + newFrame
            st.copy(layers = updated, selectedLayerId = sel.id)
        }
        showMessage("Linked Frame $nextOrder added (${existingChain.size.coerceAtLeast(1)} -> $nextOrder)")
    }

    fun linkFramesIntoFlow(ids: Set<String>) {
        val state = _project.value
        val targets = state.layers.filter {
            it.id in ids && (it is ShapeLayer || it is BezierLayer || it is ImageLayer)
        }
        if (targets.size < 2) {
            showMessage("Select 2 or more shapes/frames to link text flow")
            return
        }
        val ordered = targets.sortedWith(compareBy<CanvasLayer> { it.y }.thenBy { it.x })
        val fgid = "flow_${java.util.UUID.randomUUID().toString().take(8)}"
        val masterBase = ordered.firstNotNullOfOrNull { l ->
            TextWrapEngine.inShapeTextOf(l)?.takeIf { it.enabled }
        } ?: TextWrapEngine.inShapeTextOf(ordered.first()) ?: ShapeInTextConfig()
        val masterCfg = masterBase.copy(enabled = true)
        val orderMap = ordered.mapIndexed { idx, l -> l.id to (idx + 1) }.toMap()

        commitProjectChange(recordHistory = true) { st ->
            st.copy(
                layers = st.layers.map { l ->
                    val ord = orderMap[l.id] ?: return@map l
                    val ownPad = TextWrapEngine.inShapeTextOf(l)?.innerPadding ?: masterCfg.innerPadding
                    val ownShow = TextWrapEngine.inShapeTextOf(l)?.showShape ?: masterCfg.showShape
                    TextWrapEngine.withInShapeAndFlow(
                        l,
                        inShapeText = masterCfg.copy(innerPadding = ownPad, showShape = ownShow),
                        flowGroupId = fgid,
                        flowOrder = ord
                    )
                },
                selectedLayerId = ordered.first().id
            )
        }
        _ui.update { it.copy(activeTab = BottomTab.ELEMENTS, activeTool = ToolKey.LAYER_TEXT_WRAP) }
        showMessage("Linked ${ordered.size} shapes into Text Flow (1->${ordered.size})")
    }

    fun unlinkSelectedFrameFromFlow() {
        val state = _project.value
        val sel = state.selectedLayer ?: return
        if (sel is TextLayer) {
            val oldGroup = sel.flowGroupId ?: return
            commitProjectChange(recordHistory = true) { st ->
                val unlinked = st.layers.map { l ->
                    if (l.id == sel.id && l is TextLayer) l.copy(flowGroupId = null, flowOrder = 0) else l
                }
                val remaining = unlinked.filterIsInstance<TextLayer>().filter { it.flowGroupId == oldGroup }
                    .sortedBy { it.flowOrder }
                val renumbered = if (remaining.size <= 1) {
                    unlinked.map { l ->
                        if (l is TextLayer && l.flowGroupId == oldGroup) l.copy(flowGroupId = null, flowOrder = 0) else l
                    }
                } else {
                    val ordMap = remaining.mapIndexed { i, l -> l.id to (i + 1) }.toMap()
                    unlinked.map { l ->
                        val ord = ordMap[l.id] ?: return@map l
                        if (l is TextLayer) l.copy(flowOrder = ord) else l
                    }
                }
                st.copy(layers = renumbered)
            }
            showMessage("Unlinked Text Box from flow")
            return
        }
        val oldGroup = TextWrapEngine.flowGroupIdOf(sel) ?: return
        commitProjectChange(recordHistory = true) { st ->
            val unlinked = st.layers.map { l ->
                if (l.id == sel.id) TextWrapEngine.withInShapeAndFlow(l, flowGroupId = null, flowOrder = 0) else l
            }
            val remaining = unlinked.filter { TextWrapEngine.flowGroupIdOf(it) == oldGroup }
                .sortedBy { TextWrapEngine.flowOrderOf(it) }
            val renumbered = if (remaining.size <= 1) {
                unlinked.map { l ->
                    if (TextWrapEngine.flowGroupIdOf(l) == oldGroup) TextWrapEngine.withInShapeAndFlow(l, flowGroupId = null, flowOrder = 0) else l
                }
            } else {
                val ordMap = remaining.mapIndexed { i, l -> l.id to (i + 1) }.toMap()
                unlinked.map { l ->
                    val ord = ordMap[l.id] ?: return@map l
                    TextWrapEngine.withInShapeAndFlow(l, flowOrder = ord)
                }
            }
            st.copy(layers = renumbered)
        }
        showMessage("Unlinked frame from flow")
    }

    fun updateSelectedInShapeText(
        recordHistory: Boolean = true,
        syncChain: Boolean = true,
        updater: (ShapeInTextConfig) -> ShapeInTextConfig
    ) {
        val sel = _project.value.selectedLayer ?: return
        val curIn = TextWrapEngine.inShapeTextOf(sel) ?: return
        val nextSelIn = updater(curIn)
        val fgid = TextWrapEngine.flowGroupIdOf(sel)
        commitProjectChange(recordHistory = recordHistory) { st ->
            st.copy(
                layers = st.layers.map { l ->
                    when {
                        l.id == sel.id -> TextWrapEngine.withInShapeAndFlow(l, inShapeText = nextSelIn)
                        syncChain && fgid != null && TextWrapEngine.flowGroupIdOf(l) == fgid -> {
                            val otherIn = TextWrapEngine.inShapeTextOf(l) ?: nextSelIn
                            TextWrapEngine.withInShapeAndFlow(
                                l,
                                inShapeText = nextSelIn.copy(
                                    enabled = otherIn.enabled,
                                    innerPadding = otherIn.innerPadding,
                                    showShape = otherIn.showShape
                                )
                            )
                        }
                        else -> l
                    }
                }
            )
        }
    }

    fun updateSelectedImage(recordHistory: Boolean = true, updater: (ImageLayer) -> ImageLayer) {
        updateSelectedLayer(recordHistory) { l -> if (l is ImageLayer) updater(l) else l }
    }

    fun updateSelectedBezier(recordHistory: Boolean = true, updater: (BezierLayer) -> BezierLayer) {
        updateSelectedLayer(recordHistory) { l -> if (l is BezierLayer) updater(l) else l }
    }

    fun updateSelectedArrow(recordHistory: Boolean = true, updater: (ArrowLayer) -> ArrowLayer) {
        updateSelectedLayer(recordHistory) { l -> if (l is ArrowLayer) updater(l) else l }
    }

    fun updateSelectedVector(recordHistory: Boolean = true, updater: (VectorLayer) -> VectorLayer) {
        updateSelectedLayer(recordHistory) { l -> if (l is VectorLayer) updater(l) else l }
    }

    fun updateGlobalEffects(recordHistory: Boolean = true, updater: (GlobalEffects) -> GlobalEffects) {
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(globalEffects = updater(state.globalEffects))
        }
    }

    fun recordRecentFont(fontKey: String) {
        if (fontKey.isBlank()) return
        val ctx = getApplication<Application>()
        FontManager.recordRecentFont(ctx, fontKey)
        _ui.update { it.copy(recentFontKeys = FontManager.getRecentFontKeys(ctx)) }
    }

    fun applyMultiFontSelection(baseFontKey: String, fontSpans: List<TextFontSpan>) {
        val ctx = getApplication<Application>()
        FontManager.recordRecentFont(ctx, baseFontKey)
        fontSpans.map { it.fontKey }.distinct().forEach { FontManager.recordRecentFont(ctx, it) }
        val sel = _project.value.selectedLayer
        if (sel is TextLayer) {
            updateSelectedText(true) { t ->
                val len = t.text.length
                val normalized = TextFontSpanUtils.normalizeSpans(fontSpans, baseFontKey, len)
                t.copy(fontKey = baseFontKey, fontSpans = normalized)
            }
        } else if (TextWrapEngine.inShapeTextOf(sel)?.enabled == true) {
            updateSelectedInShapeText(recordHistory = true, syncChain = true) { cfg ->
                val normalized = TextFontSpanUtils.normalizeSpans(fontSpans, baseFontKey, cfg.text.length)
                cfg.copy(fontKey = baseFontKey, fontSpans = normalized)
            }
        }
        _ui.update {
            it.copy(
                recentFontKeys = FontManager.getRecentFontKeys(ctx),
                showFontDialog = false
            )
        }
    }

    fun applyFontSelection(fontKey: String, selStart: Int = 0, selEnd: Int = Int.MAX_VALUE) {
        val ctx = getApplication<Application>()
        FontManager.recordRecentFont(ctx, fontKey)
        val sel = _project.value.selectedLayer
        if (sel is TextLayer) {
            updateSelectedText(true) { t ->
                val (nextBase, nextSpans) = TextFontSpanUtils.applyFontToRange(
                    baseFontKey = t.fontKey,
                    existingSpans = t.fontSpans,
                    newFontKey = fontKey,
                    selStart = selStart,
                    selEnd = selEnd,
                    textLength = t.text.length
                )
                t.copy(fontKey = nextBase, fontSpans = nextSpans)
            }
        } else if (TextWrapEngine.inShapeTextOf(sel)?.enabled == true) {
            updateSelectedInShapeText(recordHistory = true, syncChain = true) { cfg ->
                val (nextBase, nextSpans) = TextFontSpanUtils.applyFontToRange(
                    baseFontKey = cfg.fontKey,
                    existingSpans = cfg.fontSpans,
                    newFontKey = fontKey,
                    selStart = selStart,
                    selEnd = selEnd,
                    textLength = cfg.text.length
                )
                cfg.copy(fontKey = nextBase, fontSpans = nextSpans)
            }
        }
        _ui.update {
            it.copy(
                recentFontKeys = FontManager.getRecentFontKeys(ctx),
                showFontDialog = false
            )
        }
    }

    fun duplicateLayer(layerId: String) {
        val stateSnap = _project.value
        val target = stateSnap.layers.firstOrNull { it.id == layerId } ?: return
        val ctx = getApplication<Application>()
        val suffix = java.util.UUID.randomUUID().toString().take(8)
        fun cloneWithMasks(src: CanvasLayer, newId: String, newName: String, dx: Float, dy: Float, newParentId: String?): CanvasLayer {
            var copy = src.duplicateLayer(newId).withCommon(name = newName, isClippedToBelow = false)
                .withTransform(x = src.x + dx, y = src.y + dy, scaleX = src.scaleX, scaleY = src.scaleY, rotation = src.rotation)
                .withParentGroup(newParentId)
            copy = when (copy) {
                is ImageLayer -> {
                    val rPath = MaskRenderer.cloneMaskFileSync(ctx, copy.rasterMask.maskPath, "rmask_${copy.id}_$suffix.png")
                    val bPath = MaskRenderer.cloneMaskFileSync(ctx, copy.psFilter.brushMaskPath, "lfilter_${copy.id}_$suffix.png")
                    copy.copy(
                        rasterMask = copy.rasterMask.copy(maskPath = rPath ?: copy.rasterMask.maskPath),
                        psFilter = copy.psFilter.copy(brushMaskPath = bPath ?: copy.psFilter.brushMaskPath)
                    )
                }
                is TextLayer -> {
                    val rPath = MaskRenderer.cloneMaskFileSync(ctx, copy.rasterMask.maskPath, "rmask_${copy.id}_$suffix.png")
                    val bPath = MaskRenderer.cloneMaskFileSync(ctx, copy.psFilter.brushMaskPath, "lfilter_${copy.id}_$suffix.png")
                    copy.copy(
                        rasterMask = copy.rasterMask.copy(maskPath = rPath ?: copy.rasterMask.maskPath),
                        psFilter = copy.psFilter.copy(brushMaskPath = bPath ?: copy.psFilter.brushMaskPath)
                    )
                }
                is ShapeLayer -> {
                    val rPath = MaskRenderer.cloneMaskFileSync(ctx, copy.rasterMask.maskPath, "rmask_${copy.id}_$suffix.png")
                    val bPath = MaskRenderer.cloneMaskFileSync(ctx, copy.psFilter.brushMaskPath, "lfilter_${copy.id}_$suffix.png")
                    copy.copy(
                        rasterMask = copy.rasterMask.copy(maskPath = rPath ?: copy.rasterMask.maskPath),
                        psFilter = copy.psFilter.copy(brushMaskPath = bPath ?: copy.psFilter.brushMaskPath)
                    )
                }
                is VectorLayer -> {
                    val rPath = MaskRenderer.cloneMaskFileSync(ctx, copy.rasterMask.maskPath, "rmask_${copy.id}_$suffix.png")
                    copy.copy(rasterMask = copy.rasterMask.copy(maskPath = rPath ?: copy.rasterMask.maskPath))
                }
                else -> copy
            }
            return copy
        }

        if (target is GroupLayer) {
            val descIds = LayerGroupUtils.collectDescendantIds(target.id, stateSnap.layers)
            val blockIds = descIds + target.id
            val block = stateSnap.layers.filter { it.id in blockIds }
            val idMap = block.associate { it.id to java.util.UUID.randomUUID().toString() }
            val clonedBlock = block.map { src ->
                val newId = idMap[src.id] ?: java.util.UUID.randomUUID().toString()
                val mappedParent = if (src.id == target.id) target.parentGroupId else (idMap[src.parentGroupId] ?: target.parentGroupId)
                val nextName = if (src.id == target.id) "${src.name} Copy" else src.name
                cloneWithMasks(src, newId, nextName, 24f, 24f, mappedParent)
            }
            val newRootId = idMap[target.id] ?: clonedBlock.lastOrNull()?.id
            commitProjectChange { state ->
                val lastIdx = state.layers.indexOfLast { it.id in blockIds }.coerceAtLeast(0)
                val next = state.layers.toMutableList()
                next.addAll((lastIdx + 1).coerceAtMost(next.size), clonedBlock)
                state.copy(layers = next, selectedLayerId = newRootId ?: state.selectedLayerId)
            }
            return
        }

        val newId = java.util.UUID.randomUUID().toString()
        val copy = cloneWithMasks(target, newId, "${target.name} Copy", 32f, 32f, target.parentGroupId)
        commitProjectChange { state ->
            val idx = state.layers.indexOfFirst { it.id == layerId }
            val next = state.layers.toMutableList()
            next.add((idx + 1).coerceAtMost(next.size), copy)
            val finalLayers = if (target.parentGroupId != null) recomputeAncestorGroupBounds(next, target.parentGroupId) else next
            state.copy(layers = finalLayers, selectedLayerId = copy.id)
        }
    }

    fun openToolForLayer(layerId: String, tool: ToolKey) {
        selectLayer(layerId)
        toolSnapshot = _project.value
        _ui.update { it.copy(activeTool = tool, isDrawMode = false, isMaskEditMode = false) }
    }

    fun openProAdjust(forLayer: Boolean) {
        beginGestureBatch()
        val state = _project.value
        val bmp = CanvasRenderer.prepareAdjustmentPreviewBitmap(state, forLayer)
        _ui.update {
            it.copy(
                showProAdjustSheet = true,
                proAdjustForLayer = forLayer,
                adjustmentPreviewBitmap = bmp
            )
        }
    }

    fun closeProAdjust() {
        _ui.update {
            it.copy(
                showProAdjustSheet = false,
                adjustmentPreviewBitmap = null
            )
        }
    }

    fun toggleLayerClippingMask(layerId: String) {
        commitProjectChange { state ->
            val idx = state.layers.indexOfFirst { it.id == layerId }
            if (idx <= 0) return@commitProjectChange state
            state.copy(
                layers = state.layers.mapIndexed { i, l ->
                    if (i == idx) l.withCommon(isClippedToBelow = !l.isClippedToBelow) else l
                }
            )
        }
    }

    fun updateLayerClipAdjust(layerId: String, panX: Float, panY: Float, zoom: Float, recordHistory: Boolean) {
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id == layerId) {
                        org.lumalab.app.ui.components.UniversalLayerToolHelper.setClipAdjust(l, panX, panY, zoom)
                    } else l
                }
            )
        }
    }

    fun deleteLayer(layerId: String) {
        _liveTransform.value = null
        vectorizePreviewJob?.cancel()
        toolSnapshot = null
        var deletedIds: Set<String> = emptySet()
        commitProjectChange { state ->
            val toDelete = if (state.layers.firstOrNull { it.id == layerId } is GroupLayer) {
                LayerGroupUtils.collectDescendantIds(layerId, state.layers) + layerId
            } else {
                setOf(layerId)
            }
            deletedIds = toDelete
            val filtered = state.layers.filterNot { it.id in toDelete }
                .mapIndexed { idx, l -> if (idx == 0 && l.isClippedToBelow) l.withCommon(isClippedToBelow = false) else l }
            val nextSelected = if (state.selectedLayerId in toDelete) filtered.lastOrNull()?.id else state.selectedLayerId
            state.copy(layers = filtered, selectedLayerId = nextSelected)
        }
        _ui.update { s ->
            val updatedMulti = if (deletedIds.isNotEmpty()) s.multiSelectedIds - deletedIds else s.multiSelectedIds
            s.copy(
                multiSelectedIds = updatedMulti,
                activeTool = ToolKey.NONE,
                isMaskEditMode = false,
                isDrawMode = false,
                filterBrushActive = false,
                bezierTextMode = false,
                isEraseLoupeActive = false,
                vectorizePreview = null
            )
        }
    }

    fun createGroup(layerIds: Set<String> = emptySet()) {
        commitProjectChange { state ->
            val groupNum = state.layers.count { it is GroupLayer } + 1
            val selectedTargets = state.layers.filter { it.id in layerIds }
            val selectedGroup = state.selectedLayer as? GroupLayer
            val commonParent = if (selectedTargets.isNotEmpty()) {
                selectedTargets.map { it.parentGroupId }.distinct().singleOrNull()
            } else {
                selectedGroup?.id
            }
            val cw = state.canvasWidth.toFloat()
            val ch = state.canvasHeight.toFloat()
            val expandedIds = LinkedHashSet<String>(layerIds)
            for (l in selectedTargets) {
                if (l is GroupLayer) {
                    expandedIds.addAll(LayerGroupUtils.collectDescendantIds(l.id, state.layers))
                }
            }
            val nonGroupMembers = state.layers.filter { it.id in expandedIds && it !is GroupLayer }
            var cx = cw / 2f
            var cy = ch / 2f
            var gw = 100f
            var gh = 100f
            if (nonGroupMembers.isNotEmpty()) {
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                for (m in nonGroupMembers) {
                    val b = CanvasRenderer.computeWorldTightAabb(m)
                    minX = minOf(minX, b.left)
                    minY = minOf(minY, b.top)
                    maxX = maxOf(maxX, b.right)
                    maxY = maxOf(maxY, b.bottom)
                }
                if (minX.isFinite() && minY.isFinite() && maxX.isFinite() && maxY.isFinite()) {
                    cx = (minX + maxX) * 0.5f
                    cy = (minY + maxY) * 0.5f
                    gw = (maxX - minX).coerceAtLeast(16f)
                    gh = (maxY - minY).coerceAtLeast(16f)
                }
            }
            val group = GroupLayer(
                name = "Folder $groupNum",
                x = cx,
                y = cy,
                width = gw,
                height = gh,
                parentGroupId = commonParent,
                isExpanded = true
            )
            if (selectedTargets.isEmpty()) {
                val next = state.layers + group
                state.copy(layers = next, selectedLayerId = group.id)
            } else {
                val maxIdx = state.layers.indexOfLast { it.id in expandedIds }.coerceAtLeast(0)
                val updated = state.layers.map { l ->
                    if (l.id in layerIds && (l.parentGroupId == null || l.parentGroupId !in layerIds)) {
                        l.withParentGroup(group.id)
                    } else l
                }.toMutableList()
                updated.add((maxIdx + 1).coerceAtMost(updated.size), group)
                state.copy(layers = updated, selectedLayerId = group.id)
            }
        }
    }

    fun groupSelectedLayers(layerIds: Set<String>) {
        val validIds = _project.value.layers.filter { it.id in layerIds }.map { it.id }.toSet()
        if (validIds.isEmpty()) {
            showMessage("Select at least 1 layer to create a folder")
            return
        }
        createGroup(validIds)
        _ui.update {
            it.copy(
                multiSelectedIds = emptySet(),
                isMultiSelectMode = false,
                isBatchMenuExpanded = false,
                activeTab = BottomTab.ELEMENTS,
                activeTool = ToolKey.NONE,
                isMaskEditMode = false,
                snackbarMessage = "Created folder with ${validIds.size} item(s)"
            )
        }
    }

    fun addLayersToGroup(layerIds: Set<String>, targetGroupId: String) {
        val targetGroup = _project.value.layers.firstOrNull { it.id == targetGroupId } as? GroupLayer ?: return
        val candidates = layerIds.filter { it != targetGroupId }.toSet()
        if (candidates.isEmpty()) return
        commitProjectChange { state ->
            val oldParents = HashSet<String>()
            val filteredMoveIds = candidates.filter { candId ->
                val l = state.layers.firstOrNull { it.id == candId } ?: return@filter false
                if (l is GroupLayer) {
                    val desc = LayerGroupUtils.collectDescendantIds(l.id, state.layers)
                    if (targetGroupId in desc) return@filter false
                }
                l.parentGroupId?.let { if (it != targetGroupId) oldParents.add(it) }
                true
            }.toSet()
            if (filteredMoveIds.isEmpty()) return@commitProjectChange state

            var updated = state.layers.map { l ->
                when {
                    l.id in filteredMoveIds && (l.parentGroupId == null || l.parentGroupId !in filteredMoveIds) ->
                        l.withParentGroup(targetGroupId)
                    l is GroupLayer && l.id == targetGroupId ->
                        l.copy(isExpanded = true)
                    else -> l
                }
            }
            updated = pruneEmptyGroups(updated, oldParents)
            for (op in oldParents) {
                if (updated.any { it.id == op }) updated = recomputeAncestorGroupBounds(updated, op)
            }
            updated = recomputeAncestorGroupBounds(updated, targetGroupId)
            state.copy(layers = updated, selectedLayerId = targetGroupId)
        }
        val groupLabel = targetGroup.name.ifBlank { "Folder" }
        _ui.update {
            it.copy(
                multiSelectedIds = emptySet(),
                isMultiSelectMode = false,
                isBatchMenuExpanded = false,
                activeTab = BottomTab.ELEMENTS,
                activeTool = ToolKey.NONE,
                isMaskEditMode = false,
                snackbarMessage = "Added to $groupLabel"
            )
        }
    }

    private fun pruneEmptyGroups(layers: List<CanvasLayer>, candidateGroupIds: Set<String>): List<CanvasLayer> {
        if (candidateGroupIds.isEmpty()) return layers
        var cur = layers
        val queue = ArrayDeque(candidateGroupIds)
        while (queue.isNotEmpty()) {
            val gid = queue.removeFirst()
            val grp = cur.firstOrNull { it.id == gid } as? GroupLayer ?: continue
            val hasChildren = cur.any { it.parentGroupId == gid }
            if (!hasChildren) {
                cur = cur.filterNot { it.id == gid }
                grp.parentGroupId?.let { queue.addLast(it) }
            }
        }
        return cur
    }

    fun selectChildInsideGroup(groupId: String) {
        val state = _project.value
        val children = state.layers.filter { it.parentGroupId == groupId }
        val target = children.lastOrNull { it.isVisible && !it.isLocked }
            ?: children.lastOrNull()
        if (target == null) {
            showMessage("Group has no layers inside")
            return
        }
        _project.update { s ->
            s.copy(
                layers = s.layers.map { l -> if (l is GroupLayer && l.id == groupId && !l.isExpanded) l.copy(isExpanded = true) else l },
                selectedLayerId = target.id
            )
        }
        val nextTab = if (target is TextLayer) BottomTab.TEXT else BottomTab.ELEMENTS
        _ui.update {
            it.copy(
                activeTab = nextTab,
                activeTool = ToolKey.NONE,
                isMaskEditMode = false,
                snackbarMessage = "Editing inside group (${target.name})"
            )
        }
    }

    fun selectParentGroup(layerId: String) {
        val layer = _project.value.layers.firstOrNull { it.id == layerId } ?: return
        val pid = layer.parentGroupId ?: return
        selectLayer(pid)
    }

    fun toggleGroupExpanded(groupId: String) {
        commitProjectChange(recordHistory = false) { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l is GroupLayer && l.id == groupId) l.copy(isExpanded = !l.isExpanded) else l
                }
            )
        }
    }

    fun ungroupLayer(groupId: String) {
        commitProjectChange { state ->
            val grp = state.layers.firstOrNull { it.id == groupId } as? GroupLayer ?: return@commitProjectChange state
            var firstRestoredId: String? = null
            val next = state.layers.filterNot { it.id == groupId }.map { l ->
                if (l.parentGroupId == groupId) {
                    firstRestoredId = l.id
                    val bakedOp = (l.opacity * grp.opacity).coerceIn(0f, 1f)
                    l.withParentGroup(grp.parentGroupId).withCommon(
                        opacity = bakedOp,
                        isVisible = l.isVisible && grp.isVisible,
                        isLocked = l.isLocked || grp.isLocked
                    )
                } else l
            }
            val nextSel = if (state.selectedLayerId == groupId) (firstRestoredId ?: next.lastOrNull()?.id) else state.selectedLayerId
            state.copy(layers = next, selectedLayerId = nextSel)
        }
        val sel = _project.value.selectedLayer
        _ui.update {
            it.copy(
                activeTab = if (sel is TextLayer) BottomTab.TEXT else BottomTab.ELEMENTS,
                activeTool = ToolKey.NONE,
                snackbarMessage = "Group ungrouped"
            )
        }
    }

    fun renameLayer(layerId: String, newName: String) {
        val clean = newName.trim().ifBlank { return }
        commitProjectChange { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id == layerId) l.withCommon(name = clean) else l
                }
            )
        }
    }

    fun updateLayerBlendMode(layerId: String, blendMode: LayerBlendMode) {
        commitProjectChange { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id == layerId) l.withCommon(blendMode = blendMode) else l
                }
            )
        }
    }

    fun updateLayerOpacity(layerId: String, opacity: Float, recordHistory: Boolean = false) {
        val clamped = opacity.coerceIn(0f, 1f)
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id == layerId) l.withCommon(opacity = clamped) else l
                }
            )
        }
    }

    fun moveLayerToGroup(layerId: String, targetGroupId: String?) {
        if (layerId == targetGroupId) return
        commitProjectChange { state ->
            val target = state.layers.firstOrNull { it.id == layerId } ?: return@commitProjectChange state
            val oldParentId = target.parentGroupId
            if (oldParentId == targetGroupId) return@commitProjectChange state
            if (targetGroupId != null) {
                val descendants = LayerGroupUtils.collectDescendantIds(layerId, state.layers)
                if (targetGroupId in descendants) return@commitProjectChange state
            }
            val oldGrp = oldParentId?.let { pid -> state.layers.firstOrNull { it.id == pid } as? GroupLayer }
            var updated = state.layers.map { l ->
                when {
                    l.id == layerId -> {
                        val nextOp = if (oldGrp != null && targetGroupId == oldGrp.parentGroupId && oldGrp.opacity < 0.995f) {
                            (l.opacity * oldGrp.opacity).coerceIn(0f, 1f)
                        } else l.opacity
                        l.withParentGroup(targetGroupId).withCommon(opacity = nextOp)
                    }
                    targetGroupId != null && l is GroupLayer && l.id == targetGroupId ->
                        l.copy(isExpanded = true)
                    else -> l
                }
            }
            if (oldParentId != null) {
                updated = pruneEmptyGroups(updated, setOf(oldParentId))
                if (updated.any { it.id == oldParentId }) {
                    updated = recomputeAncestorGroupBounds(updated, oldParentId)
                }
            }
            if (targetGroupId != null && updated.any { it.id == targetGroupId }) {
                updated = recomputeAncestorGroupBounds(updated, targetGroupId)
            }
            val nextSel = if (state.selectedLayerId != null && updated.none { it.id == state.selectedLayerId }) {
                layerId
            } else state.selectedLayerId
            state.copy(layers = updated, selectedLayerId = nextSel)
        }
    }

    fun removeLayerFromGroup(layerId: String) {
        val layer = _project.value.layers.firstOrNull { it.id == layerId } ?: return
        val parentId = layer.parentGroupId ?: return
        val parentGrp = _project.value.layers.firstOrNull { it.id == parentId } as? GroupLayer
        moveLayerToGroup(layerId, parentGrp?.parentGroupId)
        showMessage("Removed from folder")
    }

    fun batchDeleteLayers(layerIds: Set<String>) {
        if (layerIds.isEmpty()) return
        commitProjectChange { state ->
            val filtered = state.layers.filterNot { it.id in layerIds }
                .mapIndexed { idx, l -> if (idx == 0 && l.isClippedToBelow) l.withCommon(isClippedToBelow = false) else l }
            val nextSel = if (state.selectedLayerId in layerIds) filtered.lastOrNull()?.id else state.selectedLayerId
            state.copy(layers = filtered, selectedLayerId = nextSel)
        }
        _ui.update {
            it.copy(
                multiSelectedIds = emptySet(),
                isMultiSelectMode = false,
                isBatchMenuExpanded = false
            )
        }
    }

    fun openEraseColorLoupe(ruleIndex: Int) {
        _ui.update { it.copy(isEraseLoupeActive = true, eraseLoupeRuleIndex = ruleIndex) }
    }

    fun closeEraseColorLoupe() {
        _ui.update { it.copy(isEraseLoupeActive = false) }
    }

    fun applyEraseLoupeColor(ruleIndex: Int, pickedColor: Int) {
        val recHist = (_ui.value.activeTool == ToolKey.NONE)
        val opaqueColor = (0xFF shl 24) or (pickedColor and 0x00FFFFFF)
        _ui.update { it.copy(isEraseLoupeActive = false) }
        updateSelectedImage(recordHistory = recHist) { img ->
            val rules = img.eraseColorRules.ifEmpty { listOf(EraseColorRule()) }.toMutableList()
            val idx = ruleIndex.coerceIn(0, rules.lastIndex)
            rules[idx] = rules[idx].copy(color = opaqueColor)
            img.copy(eraseColorEnabled = true, eraseColorRules = rules)
        }
    }

    fun batchMoveLayers(layerIds: Set<String>, dx: Float, dy: Float, recordHistory: Boolean = true) {
        if (layerIds.isEmpty()) return
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id in layerIds && !l.isLocked && l !is GroupLayer) {
                        l.withTransform(x = l.x + dx, y = l.y + dy)
                    } else l
                }
            )
        }
    }

    fun batchToggleVisibility(layerIds: Set<String>) {
        if (layerIds.isEmpty()) return
        commitProjectChange(recordHistory = true) { state ->
            val anyVisible = state.layers.any { it.id in layerIds && it.isVisible }
            val targetVisible = !anyVisible
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id in layerIds) l.withCommon(isVisible = targetVisible) else l
                }
            )
        }
    }

    fun batchToggleLock(layerIds: Set<String>) {
        if (layerIds.isEmpty()) return
        commitProjectChange(recordHistory = true) { state ->
            val anyUnlocked = state.layers.any { it.id in layerIds && !it.isLocked }
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id in layerIds) l.withCommon(isLocked = anyUnlocked) else l
                }
            )
        }
    }

    private fun computeCollectiveCenter(layers: List<CanvasLayer>, layerIds: Set<String>): Pair<Float, Float>? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (l in layers) {
            if (l.id !in layerIds || l.isLocked || l is GroupLayer) continue
            val hw = (l.width * abs(l.scaleX)).coerceAtLeast(1f) * 0.5f
            val hh = ((if (l is TextLayer) maxOf(l.height, CanvasRenderer.measureTextLayerHeight(l)) else l.height) * abs(l.scaleY)).coerceAtLeast(1f) * 0.5f
            minX = minOf(minX, l.x - hw)
            minY = minOf(minY, l.y - hh)
            maxX = maxOf(maxX, l.x + hw)
            maxY = maxOf(maxY, l.y + hh)
        }
        if (!minX.isFinite() || !minY.isFinite()) return null
        return ((minX + maxX) * 0.5f) to ((minY + maxY) * 0.5f)
    }

    private fun computeCollectiveTopLeft(layers: List<CanvasLayer>, layerIds: Set<String>): Pair<Float, Float>? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        for (l in layers) {
            if (l.id !in layerIds || l.isLocked || l is GroupLayer) continue
            val aabb = CanvasRenderer.computeWorldTightAabb(l)
            if (aabb.left < minX) minX = aabb.left
            if (aabb.top < minY) minY = aabb.top
        }
        if (!minX.isFinite() || !minY.isFinite()) return null
        return minX to minY
    }

    private fun applyBatchTopLeftScale(
        sourceLayers: List<CanvasLayer>,
        layerIds: Set<String>,
        scaleFactor: Float
    ): List<CanvasLayer> {
        val anchor = computeCollectiveTopLeft(sourceLayers, layerIds) ?: return sourceLayers
        val ax = anchor.first
        val ay = anchor.second
        var minFactor = 0.01f
        var maxFactor = 30f
        for (l in sourceLayers) {
            if (l.id !in layerIds || l.isLocked || l is GroupLayer) continue
            val sxMag = abs(l.scaleX).coerceAtLeast(0.02f)
            val syMag = abs(l.scaleY).coerceAtLeast(0.02f)
            minFactor = maxOf(minFactor, 0.02f / sxMag, 0.02f / syMag)
            maxFactor = minOf(maxFactor, 20f / sxMag, 20f / syMag)
        }
        val effFactor = scaleFactor.coerceIn(minFactor, maxOf(minFactor, maxFactor))
        return sourceLayers.map { l ->
            if (l.id in layerIds && !l.isLocked && l !is GroupLayer) {
                val nx = ax + (l.x - ax) * effFactor
                val ny = ay + (l.y - ay) * effFactor
                val sxSign = if (l.scaleX < 0f) -1f else 1f
                val sySign = if (l.scaleY < 0f) -1f else 1f
                l.withTransform(
                    x = nx,
                    y = ny,
                    scaleX = sxSign * abs(l.scaleX) * effFactor,
                    scaleY = sySign * abs(l.scaleY) * effFactor
                )
            } else l
        }
    }

    fun batchScaleLayers(layerIds: Set<String>, scaleFactor: Float, recordHistory: Boolean = true) {
        if (layerIds.isEmpty() || !scaleFactor.isFinite() || scaleFactor <= 0.01f) return
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(layers = applyBatchTopLeftScale(state.layers, layerIds, scaleFactor))
        }
    }

    /** Scales selected batch layers from the captured entry baseline to avoid cumulative float drift. */
    fun batchScaleToFactor(layerIds: Set<String>, totalScaleFactor: Float, recordHistory: Boolean = false) {
        if (layerIds.isEmpty() || !totalScaleFactor.isFinite() || totalScaleFactor <= 0.01f) return
        val baseline = batchScaleBaselineLayers ?: _project.value.layers.also { batchScaleBaselineLayers = it }
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(layers = applyBatchTopLeftScale(baseline, layerIds, totalScaleFactor))
        }
    }

    fun batchRotateLayers(layerIds: Set<String>, deltaDeg: Float, recordHistory: Boolean = true) {
        if (layerIds.isEmpty() || !deltaDeg.isFinite()) return
        commitProjectChange(recordHistory = recordHistory) { state ->
            val center = computeCollectiveCenter(state.layers, layerIds) ?: return@commitProjectChange state
            val cx = center.first
            val cy = center.second
            val rad = Math.toRadians(deltaDeg.toDouble())
            val cosA = kotlin.math.cos(rad).toFloat()
            val sinA = kotlin.math.sin(rad).toFloat()
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id in layerIds && !l.isLocked && l !is GroupLayer) {
                        val dx = l.x - cx
                        val dy = l.y - cy
                        val nx = cx + dx * cosA - dy * sinA
                        val ny = cy + dx * sinA + dy * cosA
                        l.withTransform(
                            x = nx,
                            y = ny,
                            rotation = (l.rotation + deltaDeg) % 360f
                        )
                    } else l
                }
            )
        }
    }

    fun batchDuplicateLayers(layerIds: Set<String>) {
        if (layerIds.isEmpty()) return
        commitProjectChange(recordHistory = true) { state ->
            val clones = state.layers.filter { it.id in layerIds && it !is GroupLayer }.map { l ->
                val nid = java.util.UUID.randomUUID().toString()
                when (l) {
                    is TextLayer -> l.copy(id = nid, name = "${l.name} Copy", x = l.x + 24f, y = l.y + 24f, isClippedToBelow = false)
                    is ImageLayer -> l.copy(id = nid, name = "${l.name} Copy", x = l.x + 24f, y = l.y + 24f, isClippedToBelow = false)
                    is ShapeLayer -> l.copy(id = nid, name = "${l.name} Copy", x = l.x + 24f, y = l.y + 24f, isClippedToBelow = false)
                    is DrawingLayer -> l.copy(id = nid, name = "${l.name} Copy", x = l.x + 24f, y = l.y + 24f, isClippedToBelow = false)
                    is BezierLayer -> l.copy(id = nid, name = "${l.name} Copy", x = l.x + 24f, y = l.y + 24f, isClippedToBelow = false)
                    is ArrowLayer -> l.copy(id = nid, name = "${l.name} Copy", x = l.x + 24f, y = l.y + 24f, isClippedToBelow = false)
                    is VectorLayer -> l.copy(id = nid, name = "${l.name} Copy", x = l.x + 24f, y = l.y + 24f, isClippedToBelow = false)
                    is GroupLayer -> l
                }
            }
            if (clones.isEmpty()) return@commitProjectChange state
            state.copy(
                layers = state.layers + clones,
                selectedLayerId = clones.last().id
            )
        }
    }

    fun copySelectedToClipboard(explicitIds: Set<String>? = null) {
        val state = _project.value
        val validIds = state.layers.map { it.id }.toSet()
        val targetIds = when {
            !explicitIds.isNullOrEmpty() -> explicitIds.filter { it in validIds }.toSet()
            _ui.value.multiSelectedIds.isNotEmpty() -> _ui.value.multiSelectedIds.filter { it in validIds }.toSet()
            state.selectedLayerId != null && state.selectedLayerId in validIds -> setOf(state.selectedLayerId)
            else -> emptySet()
        }
        if (targetIds.isEmpty()) {
            _ui.update { it.copy(snackbarMessage = "Select a layer or multiple layers to copy") }
            return
        }
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val summary = runCatching {
                LumaLayerClipboard.copyLayers(ctx, state, targetIds)
            }.getOrNull()
            if (summary != null) {
                val msg = if (summary.count == 1) {
                    "Copied 1 layer — tap Paste on any page or project"
                } else {
                    "Copied ${summary.count} layers — tap Paste on any page or project"
                }
                _ui.update { it.copy(snackbarMessage = msg) }
            } else {
                _ui.update { it.copy(snackbarMessage = "Could not copy selected layer(s)") }
            }
        }
    }

    fun pasteFromClipboard(mode: PastePlacementMode = PastePlacementMode.SMART) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val payload = runCatching { LumaLayerClipboard.readForPaste(ctx) }.getOrNull()
            if (payload == null || payload.layers.isEmpty()) {
                _ui.update { it.copy(snackbarMessage = "Clipboard is empty") }
                return@launch
            }
            var pastedIds = emptySet<String>()
            var pastedLastId: String? = null
            var pastedVisibleCount = 0

            commitProjectChange(recordHistory = true) { state ->
                val srcLayers = payload.layers
                val idMap = HashMap<String, String>(srcLayers.size)
                for (l in srcLayers) {
                    idMap[l.id] = java.util.UUID.randomUUID().toString()
                }
                val dstW = state.canvasWidth.toFloat().coerceAtLeast(1f)
                val dstH = state.canvasHeight.toFloat().coerceAtLeast(1f)
                val srcW = payload.summary.sourceCanvasWidth.toFloat().coerceAtLeast(1f)
                val srcH = payload.summary.sourceCanvasHeight.toFloat().coerceAtLeast(1f)
                val sameSize = abs(srcW - dstW) < 2f && abs(srcH - dstH) < 2f
                val sameExactPage = payload.summary.sourceProjectId == state.projectId &&
                    payload.summary.sourcePageIndex == state.currentPageIndex

                val nonGroup = srcLayers.filter { it !is GroupLayer }
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                for (l in nonGroup) {
                    val aabb = CanvasRenderer.computeWorldTightAabb(l)
                    minX = minOf(minX, aabb.left)
                    minY = minOf(minY, aabb.top)
                    maxX = maxOf(maxX, aabb.right)
                    maxY = maxOf(maxY, aabb.bottom)
                }
                val hasBounds = minX.isFinite() && minY.isFinite() && maxX.isFinite() && maxY.isFinite()
                val groupW = if (hasBounds) (maxX - minX).coerceAtLeast(1f) else srcW
                val groupH = if (hasBounds) (maxY - minY).coerceAtLeast(1f) else srcH
                val groupCx = if (hasBounds) (minX + maxX) * 0.5f else srcW * 0.5f
                val groupCy = if (hasBounds) (minY + maxY) * 0.5f else srcH * 0.5f

                val useCenteredOrScaled = !sameSize || mode == PastePlacementMode.CENTERED
                val fitScale = if (useCenteredOrScaled) {
                    val canvasScale = if (!sameSize) minOf(dstW / srcW, dstH / srcH) else 1f
                    val bboxScale = minOf((dstW * 0.90f) / groupW, (dstH * 0.90f) / groupH)
                    minOf(1f, canvasScale, bboxScale).coerceAtLeast(0.05f)
                } else 1f
                val samePageOffset = if (sameSize && sameExactPage && mode == PastePlacementMode.SMART) 24f else 0f

                val pastedLayers = srcLayers.mapIndexed { idx, l ->
                    val newId = idMap[l.id] ?: java.util.UUID.randomUUID().toString()
                    val mappedParent = l.parentGroupId?.let { idMap[it] }
                    val canKeepClip = idx > 0 && l.isClippedToBelow && srcLayers[idx - 1] !is GroupLayer
                    val nx = if (useCenteredOrScaled) {
                        dstW * 0.5f + (l.x - groupCx) * fitScale
                    } else {
                        (l.x + samePageOffset).coerceIn(-dstW * 0.5f, dstW * 1.5f)
                    }
                    val ny = if (useCenteredOrScaled) {
                        dstH * 0.5f + (l.y - groupCy) * fitScale
                    } else {
                        (l.y + samePageOffset).coerceIn(-dstH * 0.5f, dstH * 1.5f)
                    }
                    scaleAndRetargetPastedLayer(
                        layer = l,
                        newId = newId,
                        newParentId = mappedParent,
                        newX = nx,
                        newY = ny,
                        scale = fitScale,
                        keepClip = canKeepClip
                    )
                }

                val pastedNonGroup = pastedLayers.filter { it !is GroupLayer }
                pastedVisibleCount = pastedNonGroup.size.coerceAtLeast(pastedLayers.size)
                pastedIds = pastedNonGroup.map { it.id }.toSet()
                pastedLastId = (pastedNonGroup.lastOrNull() ?: pastedLayers.lastOrNull())?.id

                state.copy(
                    layers = state.layers + pastedLayers,
                    selectedLayerId = pastedLastId ?: state.selectedLayerId
                )
            }

            if (pastedLastId != null) {
                _ui.update {
                    it.copy(
                        multiSelectedIds = if (pastedIds.size > 1) pastedIds else emptySet(),
                        snackbarMessage = "Pasted $pastedVisibleCount layer${if (pastedVisibleCount == 1) "" else "s"}"
                    )
                }
            }
        }
    }

    fun clearClipboard() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            runCatching { LumaLayerClipboard.clear(ctx) }
            _ui.update { it.copy(snackbarMessage = "Clipboard cleared") }
        }
    }

    private fun scaleAndRetargetPastedLayer(
        layer: CanvasLayer,
        newId: String,
        newParentId: String?,
        newX: Float,
        newY: Float,
        scale: Float,
        keepClip: Boolean
    ): CanvasLayer {
        fun sStroke(st: StrokeConfig) = if (abs(scale - 1f) < 0.005f) st else st.copy(width = st.width * scale)
        fun sShadow(sh: ShadowConfig) = if (abs(scale - 1f) < 0.005f) sh else sh.copy(
            blurRadius = sh.blurRadius * scale,
            offsetX = sh.offsetX * scale,
            offsetY = sh.offsetY * scale
        )
        val s = scale
        return when (layer) {
            is TextLayer -> {
                val base = layer.copy(
                    id = newId,
                    parentGroupId = newParentId,
                    isClippedToBelow = keepClip,
                    x = newX,
                    y = newY
                )
                if (abs(s - 1f) < 0.005f) base else base.copy(
                    fontSize = (base.fontSize * s).coerceAtLeast(6f),
                    width = (base.width * s).coerceAtLeast(36f),
                    height = (base.height * s).coerceAtLeast(24f),
                    paddingH = base.paddingH * s,
                    paddingV = base.paddingV * s,
                    paddingLeft = base.paddingLeft * s,
                    paddingRight = base.paddingRight * s,
                    paddingTop = base.paddingTop * s,
                    paddingBottom = base.paddingBottom * s,
                    textBgRadius = base.textBgRadius * s,
                    stroke = sStroke(base.stroke),
                    shadow = sShadow(base.shadow),
                    innerShadow = sShadow(base.innerShadow)
                )
            }
            is ImageLayer -> layer.copy(
                id = newId,
                parentGroupId = newParentId,
                isClippedToBelow = keepClip,
                x = newX,
                y = newY,
                width = if (abs(s - 1f) < 0.005f) layer.width else (layer.width * s).coerceAtLeast(8f),
                height = if (abs(s - 1f) < 0.005f) layer.height else (layer.height * s).coerceAtLeast(8f),
                cornerRadius = if (abs(s - 1f) < 0.005f) layer.cornerRadius else layer.cornerRadius * s,
                stroke = sStroke(layer.stroke),
                shadow = sShadow(layer.shadow),
                innerShadow = sShadow(layer.innerShadow)
            )
            is ShapeLayer -> layer.copy(
                id = newId,
                parentGroupId = newParentId,
                isClippedToBelow = keepClip,
                x = newX,
                y = newY,
                width = if (abs(s - 1f) < 0.005f) layer.width else (layer.width * s).coerceAtLeast(8f),
                height = if (abs(s - 1f) < 0.005f) layer.height else (layer.height * s).coerceAtLeast(8f),
                cornerRadius = if (abs(s - 1f) < 0.005f) layer.cornerRadius else layer.cornerRadius * s,
                stroke = sStroke(layer.stroke),
                shadow = sShadow(layer.shadow),
                innerShadow = sShadow(layer.innerShadow)
            )
            is DrawingLayer -> layer.copy(
                id = newId,
                parentGroupId = newParentId,
                isClippedToBelow = keepClip,
                x = newX,
                y = newY,
                width = if (abs(s - 1f) < 0.005f) layer.width else (layer.width * s).coerceAtLeast(8f),
                height = if (abs(s - 1f) < 0.005f) layer.height else (layer.height * s).coerceAtLeast(8f),
                strokes = if (abs(s - 1f) < 0.005f) layer.strokes else layer.strokes.map { ds ->
                    ds.copy(
                        width = ds.width * s,
                        neonRadius = ds.neonRadius * s,
                        points = ds.points.map { pt -> StrokePoint(pt.x * s, pt.y * s) }
                    )
                },
                stroke = sStroke(layer.stroke),
                shadow = sShadow(layer.shadow)
            )
            is ArrowLayer -> layer.copy(
                id = newId,
                parentGroupId = newParentId,
                isClippedToBelow = keepClip,
                x = newX,
                y = newY,
                width = if (abs(s - 1f) < 0.005f) layer.width else (layer.width * s).coerceAtLeast(8f),
                height = if (abs(s - 1f) < 0.005f) layer.height else (layer.height * s).coerceAtLeast(8f),
                headSize = if (abs(s - 1f) < 0.005f) layer.headSize else layer.headSize * s,
                shaftThickness = if (abs(s - 1f) < 0.005f) layer.shaftThickness else layer.shaftThickness * s,
                stroke = sStroke(layer.stroke),
                shadow = sShadow(layer.shadow)
            )
            is BezierLayer -> layer.copy(
                id = newId,
                parentGroupId = newParentId,
                isClippedToBelow = keepClip,
                x = newX,
                y = newY,
                width = if (abs(s - 1f) < 0.005f) layer.width else (layer.width * s).coerceAtLeast(8f),
                height = if (abs(s - 1f) < 0.005f) layer.height else (layer.height * s).coerceAtLeast(8f),
                pathTextSize = if (abs(s - 1f) < 0.005f) layer.pathTextSize else layer.pathTextSize * s,
                stroke = sStroke(layer.stroke),
                shadow = sShadow(layer.shadow)
            )
            is VectorLayer -> layer.copy(
                id = newId,
                parentGroupId = newParentId,
                isClippedToBelow = keepClip,
                x = newX,
                y = newY,
                width = if (abs(s - 1f) < 0.005f) layer.width else (layer.width * s).coerceAtLeast(8f),
                height = if (abs(s - 1f) < 0.005f) layer.height else (layer.height * s).coerceAtLeast(8f),
                stroke = sStroke(layer.stroke),
                shadow = sShadow(layer.shadow)
            )
            is GroupLayer -> layer.copy(
                id = newId,
                parentGroupId = newParentId,
                isClippedToBelow = false,
                x = newX,
                y = newY
            )
        }
    }

    fun batchUpdateOpacity(layerIds: Set<String>, opacity: Float, recordHistory: Boolean = true) {
        if (layerIds.isEmpty()) return
        val clamped = opacity.coerceIn(0f, 1f)
        commitProjectChange(recordHistory = recordHistory) { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id in layerIds && !l.isLocked && l !is GroupLayer) l.withCommon(opacity = clamped) else l
                }
            )
        }
    }

    private fun pushBatchAlignUndoSnapshot() {
        if (batchAlignStepSnapshots.size >= 30) {
            batchAlignStepSnapshots.removeFirst()
        }
        batchAlignStepSnapshots.addLast(_project.value)
        _canUndoBatchAlign.value = true
    }

    /**
     * Canva-style Element-to-Element alignment within the multi-selection's collective bounding box.
     * Falls back to aligning to canvas edge if only 1 unlocked layer is selected.
     */
    fun batchAlignElements(layerIds: Set<String>, horizontalFraction: Float?, verticalFraction: Float?, recordHistory: Boolean = false) {
        if (layerIds.isEmpty()) return
        val cw = _project.value.canvasWidth.toFloat()
        val ch = _project.value.canvasHeight.toFloat()
        val before = _project.value
        commitProjectChange(recordHistory = recordHistory) { state ->
            val targets = state.layers.filter { it.id in layerIds && !it.isLocked && it !is GroupLayer }
            if (targets.isEmpty()) return@commitProjectChange state
            if (targets.size == 1) {
                val single = targets.first()
                val aabb = CanvasRenderer.computeWorldTightAabb(single)
                val dx = horizontalFraction?.let { h ->
                    when {
                        h < 0.25f -> -aabb.left
                        h > 0.75f -> cw - aabb.right
                        else -> (cw * 0.5f) - ((aabb.left + aabb.right) * 0.5f)
                    }
                } ?: 0f
                val dy = verticalFraction?.let { v ->
                    when {
                        v < 0.25f -> -aabb.top
                        v > 0.75f -> ch - aabb.bottom
                        else -> (ch * 0.5f) - ((aabb.top + aabb.bottom) * 0.5f)
                    }
                } ?: 0f
                if (abs(dx) < 0.01f && abs(dy) < 0.01f) return@commitProjectChange state
                return@commitProjectChange state.copy(
                    layers = state.layers.map { l ->
                        if (l.id == single.id) l.withTransform(x = l.x + dx, y = l.y + dy) else l
                    }
                )
            }

            val aabbs = HashMap<String, android.graphics.RectF>(targets.size)
            var minLeft = Float.POSITIVE_INFINITY
            var maxRight = Float.NEGATIVE_INFINITY
            var minTop = Float.POSITIVE_INFINITY
            var maxBottom = Float.NEGATIVE_INFINITY
            for (l in targets) {
                val aabb = CanvasRenderer.computeWorldTightAabb(l)
                aabbs[l.id] = aabb
                minLeft = minOf(minLeft, aabb.left)
                maxRight = maxOf(maxRight, aabb.right)
                minTop = minOf(minTop, aabb.top)
                maxBottom = maxOf(maxBottom, aabb.bottom)
            }
            if (!minLeft.isFinite() || !minTop.isFinite()) return@commitProjectChange state
            val selCenterX = (minLeft + maxRight) * 0.5f
            val selCenterY = (minTop + maxBottom) * 0.5f

            var changed = false
            val mapped = state.layers.map { layer ->
                val aabb = aabbs[layer.id] ?: return@map layer
                val dx = horizontalFraction?.let { h ->
                    when {
                        h < 0.25f -> minLeft - aabb.left
                        h > 0.75f -> maxRight - aabb.right
                        else -> selCenterX - ((aabb.left + aabb.right) * 0.5f)
                    }
                } ?: 0f
                val dy = verticalFraction?.let { v ->
                    when {
                        v < 0.25f -> minTop - aabb.top
                        v > 0.75f -> maxBottom - aabb.bottom
                        else -> selCenterY - ((aabb.top + aabb.bottom) * 0.5f)
                    }
                } ?: 0f
                if (abs(dx) >= 0.01f || abs(dy) >= 0.01f) {
                    changed = true
                    layer.withTransform(x = layer.x + dx, y = layer.y + dy)
                } else {
                    layer
                }
            }
            if (!changed) state else state.copy(layers = mapped)
        }
        if (!recordHistory && _project.value !== before) {
            if (batchAlignStepSnapshots.size >= 30) batchAlignStepSnapshots.removeFirst()
            batchAlignStepSnapshots.addLast(before)
            _canUndoBatchAlign.value = true
        }
    }

    fun batchAlignRelative(layerIds: Set<String>, horizontalFraction: Float?, verticalFraction: Float?, recordHistory: Boolean = false) {
        if (layerIds.isEmpty()) return
        val cw = _project.value.canvasWidth.toFloat()
        val ch = _project.value.canvasHeight.toFloat()
        val before = _project.value
        commitProjectChange(recordHistory = recordHistory) { state ->
            val targets = state.layers.filter { it.id in layerIds && !it.isLocked && it !is GroupLayer }
            if (targets.isEmpty()) return@commitProjectChange state
            var minX = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (l in targets) {
                val aabb = CanvasRenderer.computeWorldTightAabb(l)
                minX = minOf(minX, aabb.left)
                maxX = maxOf(maxX, aabb.right)
                minY = minOf(minY, aabb.top)
                maxY = maxOf(maxY, aabb.bottom)
            }
            if (!minX.isFinite() || !minY.isFinite()) return@commitProjectChange state
            val deltaX = horizontalFraction?.let { h ->
                when {
                    h < 0.25f -> -minX
                    h > 0.75f -> cw - maxX
                    else -> (cw * 0.5f) - ((minX + maxX) * 0.5f)
                }
            } ?: 0f
            val deltaY = verticalFraction?.let { v ->
                when {
                    v < 0.25f -> -minY
                    v > 0.75f -> ch - maxY
                    else -> (ch * 0.5f) - ((minY + maxY) * 0.5f)
                }
            } ?: 0f
            if (abs(deltaX) < 0.01f && abs(deltaY) < 0.01f) return@commitProjectChange state
            state.copy(
                layers = state.layers.map { layer ->
                    if (layer.id in layerIds && !layer.isLocked && layer !is GroupLayer) {
                        layer.withTransform(x = layer.x + deltaX, y = layer.y + deltaY)
                    } else layer
                }
            )
        }
        if (!recordHistory && _project.value !== before) {
            if (batchAlignStepSnapshots.size >= 30) batchAlignStepSnapshots.removeFirst()
            batchAlignStepSnapshots.addLast(before)
            _canUndoBatchAlign.value = true
        }
    }

    fun toggleLayerVisibility(layerId: String) {
        commitProjectChange { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id == layerId) l.withCommon(isVisible = !l.isVisible) else l
                }
            )
        }
    }

    fun toggleLayerLock(layerId: String) {
        commitProjectChange { state ->
            state.copy(
                layers = state.layers.map { l ->
                    if (l.id == layerId) l.withCommon(isLocked = !l.isLocked) else l
                }
            )
        }
    }

    fun bringToFront(layerId: String) {
        commitProjectChange { state ->
            val target = state.layers.firstOrNull { it.id == layerId } ?: return@commitProjectChange state
            val movingSet = if (target is GroupLayer) {
                LayerGroupUtils.collectDescendantIds(layerId, state.layers) + layerId
            } else setOf(layerId)
            val movingBlock = state.layers.filter { it.id in movingSet }
            val next = (state.layers.filterNot { it.id in movingSet } + movingBlock).mapIndexed { idx, l ->
                if (idx == 0 && l.isClippedToBelow) l.withCommon(isClippedToBelow = false) else l
            }
            state.copy(layers = next)
        }
    }

    fun sendToBack(layerId: String) {
        commitProjectChange { state ->
            val target = state.layers.firstOrNull { it.id == layerId } ?: return@commitProjectChange state
            val movingSet = if (target is GroupLayer) {
                LayerGroupUtils.collectDescendantIds(layerId, state.layers) + layerId
            } else setOf(layerId)
            val movingBlock = state.layers.filter { it.id in movingSet }.mapIndexed { idx, l ->
                if (idx == 0) l.withCommon(isClippedToBelow = false) else l
            }
            val next = (movingBlock + state.layers.filterNot { it.id in movingSet })
                .mapIndexed { idx, l ->
                    if (idx == 0 && l.isClippedToBelow) l.withCommon(isClippedToBelow = false) else l
                }
            state.copy(layers = next)
        }
    }

    fun moveLayerOrder(fromIndex: Int, toIndex: Int) {
        val current = _project.value.layers
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        commitProjectChange { state ->
            val mutable = state.layers.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            val normalized = mutable.mapIndexed { idx, l ->
                if (idx == 0 && l.isClippedToBelow) l.withCommon(isClippedToBelow = false) else l
            }
            state.copy(layers = normalized)
        }
    }

    fun reorderLayerWithParent(layerId: String, targetActualIndex: Int, newParentGroupId: String?) {
        val current = _project.value.layers
        val fromIndex = current.indexOfFirst { it.id == layerId }
        if (fromIndex !in current.indices) return
        val clampedTo = targetActualIndex.coerceIn(0, current.lastIndex)
        commitProjectChange { state ->
            val descendants = LayerGroupUtils.collectDescendantIds(layerId, state.layers)
            if (newParentGroupId != null) {
                if (newParentGroupId == layerId || newParentGroupId in descendants) return@commitProjectChange state
            }
            val anchorLayer = state.layers.getOrNull(clampedTo) ?: return@commitProjectChange state
            val movingSet = descendants + layerId
            val movingBlock = state.layers.mapNotNull { l ->
                when {
                    l.id == layerId -> l.withParentGroup(newParentGroupId)
                    l.id in descendants -> l
                    else -> null
                }
            }
            val remaining = state.layers.filterNot { it.id in movingSet }.toMutableList()
            if (anchorLayer.id in movingSet) {
                // Only updating parentGroupId without changing z-order relative to self/descendant
                val updated = state.layers.map { if (it.id == layerId) it.withParentGroup(newParentGroupId) else it }
                return@commitProjectChange state.copy(layers = updated)
            }
            val anchorIdx = remaining.indexOfFirst { it.id == anchorLayer.id }
            val insertAt = if (anchorIdx >= 0) {
                if (fromIndex < clampedTo) (anchorIdx + 1).coerceAtMost(remaining.size) else anchorIdx
            } else {
                clampedTo.coerceIn(0, remaining.size)
            }
            remaining.addAll(insertAt, movingBlock)
            val normalized = remaining.mapIndexed { idx, l ->
                if (idx == 0 && l.isClippedToBelow) l.withCommon(isClippedToBelow = false) else l
            }
            state.copy(layers = normalized)
        }
    }

    fun mergeLayers(layerIds: Set<String>) {
        if (layerIds.size < 2) {
            showMessage("Select at least 2 layers to merge")
            return
        }
        val state = _project.value
        val toMerge = state.layers.filter { it.id in layerIds && it.isVisible }
        if (toMerge.size < 2) {
            showMessage("Select at least 2 visible layers to merge")
            return
        }
        val ctx = getApplication<Application>()
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                CanvasRenderer.mergeLayersToBitmap(toMerge, state.canvasWidth, state.canvasHeight)
            }
            val path = BitmapUtils.saveBitmapAsProjectAsset(ctx, result.first)
            if (!result.first.isRecycled) result.first.recycle()

            if (path == null) {
                _ui.update { it.copy(isBusy = false, snackbarMessage = "Failed to merge layers") }
                return@launch
            }

            val bounds = result.second
            val mergedLayer = ImageLayer(
                name = "Merged (${toMerge.size})",
                x = bounds.centerX(),
                y = bounds.centerY(),
                width = bounds.width(),
                height = bounds.height(),
                imagePath = path
            )

            commitProjectChange { cur ->
                val insertAt = cur.layers.indexOfFirst { it.id in layerIds }.coerceAtLeast(0)
                val remaining = cur.layers.filterNot { it.id in layerIds }.toMutableList()
                remaining.add(insertAt.coerceAtMost(remaining.size), mergedLayer)
                cur.copy(layers = remaining, selectedLayerId = mergedLayer.id)
            }
            _ui.update {
                it.copy(
                    isBusy = false,
                    multiSelectedIds = emptySet(),
                    isMultiSelectMode = false,
                    isBatchMenuExpanded = false,
                    snackbarMessage = "Merged ${toMerge.size} layers"
                )
            }
        }
    }

    fun applyPreset(preset: PosterPreset) {
        val next = preset.createProject().withSyncedActivePage()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                BitmapUtils.clearPinnedProxies()
                runCatching { BitmapUtils.predecodeProjectCriticalAssets(next) }
            }
            commitProjectChange { next }
            _ui.update {
                it.copy(
                    activeTool = ToolKey.NONE,
                    isDrawMode = false,
                    isMaskEditMode = false,
                    currentProjectSource = null,
                    currentProjectDisplayName = null
                )
            }
            showMessage("Loaded preset: ${preset.title}")
        }
    }

    fun saveCurrentProjectInPlace() {
        val src = _ui.value.currentProjectSource
        if (src.isNullOrBlank()) {
            _ui.update { it.copy(showSaveProjectDialog = true) }
            return
        }
        val ctx = getApplication<Application>()
        commitLiveTransform()
        val syncedState = _project.value.withSyncedActivePage()
        _project.value = syncedState
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val ok = ProjectSerializer.saveProjectInPlace(ctx, syncedState, src)
            val liveProjects = MyProjectsRepository.projectsFlow.value
            if (ok) lastProjectsScanCompletedMs = System.currentTimeMillis()
            _ui.update {
                it.copy(
                    isBusy = false,
                    savedProjects = if (liveProjects.isNotEmpty()) liveProjects else it.savedProjects,
                    snackbarMessage = if (ok) "Updated project '${syncedState.projectName}'" else "Failed to update project"
                )
            }
        }
    }

    fun saveProject(projectName: String) {
        val ctx = getApplication<Application>()
        commitLiveTransform()
        val cleanName = projectName.trim().ifBlank { _project.value.projectName }
        val syncedState = _project.value.withSyncedActivePage().copy(projectName = cleanName)
        _project.value = syncedState
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val savedFile = ProjectSerializer.saveProject(ctx, syncedState, cleanName)
            val liveProjects = MyProjectsRepository.projectsFlow.value
            if (savedFile != null) lastProjectsScanCompletedMs = System.currentTimeMillis()
            _ui.update {
                it.copy(
                    isBusy = false,
                    showSaveProjectDialog = false,
                    savedProjects = if (liveProjects.isNotEmpty()) liveProjects else it.savedProjects,
                    currentProjectSource = savedFile ?: it.currentProjectSource,
                    currentProjectDisplayName = if (savedFile != null) cleanName else it.currentProjectDisplayName,
                    snackbarMessage = if (savedFile != null) "Saved '$cleanName'" else "Failed to save project"
                )
            }
        }
    }

    fun loadProject(fileName: String, overrideSourceKey: String? = null, displayName: String? = null) {
        if (_ui.value.isOpeningProject) return
        val ctx = getApplication<Application>()
        val label = displayName?.takeIf { it.isNotBlank() }
            ?: _ui.value.savedProjects.firstOrNull { it.fileName == fileName }?.projectName
            ?: fileName.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Project" }
        _ui.update { it.copy(isBusy = true, isOpeningProject = true, openingProjectName = label) }
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val raw = ProjectSerializer.loadProject(ctx, fileName) ?: return@withContext null
                    val synced = raw.withSyncedActivePage()
                    BitmapUtils.clearPinnedProxies()
                    runCatching {
                        BitmapUtils.predecodeProjectCriticalAssets(synced, notifyFonts = false)
                    }
                    synced
                }
                if (loaded != null) {
                    _liveTransform.value = null
                    gestureSnapshot = null
                    toolSnapshot = null
                    drawSnapshot = null
                    pageUndoStacks.clear()
                    pageRedoStacks.clear()
                    hasUserEditedSession = false
                    _project.value = loaded
                    syncUndoFlags()
                    _ui.update {
                        it.copy(
                            activeTool = ToolKey.NONE,
                            isDrawMode = false,
                            isMaskEditMode = false,
                            showProjectBrowserDialog = false,
                            currentProjectSource = overrideSourceKey ?: fileName,
                            currentProjectDisplayName = loaded.projectName,
                            snackbarMessage = "Loaded ${loaded.projectName}"
                        )
                    }
                } else {
                    val diag = PsdAiImporter.lastImportDiagnostic ?: "Could not load project: $fileName"
                    _ui.update {
                        it.copy(
                            fileErrorReport = FileErrorReport(
                                title = "Project Load Failed",
                                message = diag.lineSequence().firstOrNull() ?: "Could not load project.",
                                diagnosticLog = diag
                            )
                        )
                    }
                }
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(
                        fileErrorReport = FileErrorReport(
                            title = "Project Load Error",
                            message = t.message ?: "Error reading project file.",
                            diagnosticLog = t.stackTraceToString()
                        )
                    )
                }
            } finally {
                _ui.update { it.copy(isBusy = false, isOpeningProject = false, openingProjectName = null) }
            }
        }
    }

    fun recoverAutosave() {
        val ctx = getApplication<Application>()
        _ui.update {
            it.copy(
                showRecoverSessionDialog = false,
                isBusy = true,
                isOpeningProject = true,
                openingProjectName = "Last Session"
            )
        }
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val raw = AutoSaveManager.loadRecoverySnapshot(ctx) ?: ProjectSerializer.loadAutosave(ctx)
                        ?: return@withContext null
                    val synced = raw.withSyncedActivePage()
                    BitmapUtils.clearPinnedProxies()
                    runCatching { BitmapUtils.predecodeProjectCriticalAssets(synced, notifyFonts = false) }
                    synced
                }
                if (loaded != null) {
                    hasUserEditedSession = true
                    _project.value = loaded
                    syncUndoFlags()
                    _ui.update { it.copy(currentProjectSource = null, currentProjectDisplayName = loaded.projectName) }
                    showMessage("Recovered last session")
                } else {
                    showMessage("No autosave found")
                }
            } finally {
                _ui.update { it.copy(isBusy = false, isOpeningProject = false, openingProjectName = null) }
            }
        }
    }

    private var pageReorderSnapshot: ProjectState? = null

    private fun applyPagesAndSelect(
        base: ProjectState,
        nextPages: List<PageState>,
        targetIndex: Int
    ): ProjectState {
        val idx = targetIndex.coerceIn(0, nextPages.lastIndex)
        val p = nextPages[idx]
        return base.copy(
            canvasWidth = p.canvasWidth,
            canvasHeight = p.canvasHeight,
            background = p.background,
            layers = p.layers,
            selectedLayerId = p.selectedLayerId,
            globalEffects = p.globalEffects,
            pages = nextPages,
            currentPageIndex = idx
        )
    }

    fun togglePageRail() {
        _ui.update { it.copy(isPageRailExpanded = !it.isPageRailExpanded) }
    }

    fun addPage() {
        val cur = _project.value
        val pages = cur.resolvedPages()
        val curIdx = cur.currentPageIndex.coerceIn(0, pages.lastIndex)
        val insertIdx = (curIdx + 1).coerceIn(0, pages.size)
        val newPage = PageState(
            id = java.util.UUID.randomUUID().toString(),
            name = "Page ${pages.size + 1}",
            canvasWidth = cur.canvasWidth,
            canvasHeight = cur.canvasHeight,
            background = CanvasBackground.SolidColor(0xFFFFFFFF.toInt()),
            layers = emptyList(),
            selectedLayerId = null,
            globalEffects = GlobalEffects()
        )
        val nextPages = pages.toMutableList().apply { add(insertIdx, newPage) }
        _project.value = applyPagesAndSelect(cur, nextPages, insertIdx)
        _ui.update {
            it.copy(
                activeTool = ToolKey.NONE,
                isDrawMode = false,
                isMaskEditMode = false,
                filterBrushActive = false,
                multiSelectedIds = emptySet(),
                isMultiSelectMode = false,
                isBatchMenuExpanded = false
            )
        }
        pushHistory(cur)
    }

    fun duplicateCurrentPage() {
        val cur = _project.value
        val pages = cur.resolvedPages()
        val idx = cur.currentPageIndex.coerceIn(0, pages.lastIndex)
        val src = pages[idx]
        val dup = src.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = "${src.name} Copy",
            layers = src.layers.map { it.duplicateLayer() },
            selectedLayerId = null
        )
        val nextPages = pages.toMutableList().apply { add(idx + 1, dup) }
        _project.value = applyPagesAndSelect(cur, nextPages, idx + 1)
        _ui.update {
            it.copy(
                activeTool = ToolKey.NONE,
                isDrawMode = false,
                isMaskEditMode = false,
                filterBrushActive = false,
                multiSelectedIds = emptySet(),
                isMultiSelectMode = false,
                isBatchMenuExpanded = false
            )
        }
        pushHistory(cur)
    }

    fun switchToPage(index: Int) {
        val cur = _project.value
        val pages = cur.resolvedPages()
        val nextIdx = index.coerceIn(0, pages.lastIndex)
        if (nextIdx == cur.currentPageIndex && cur.pages.isNotEmpty()) return
        _project.value = applyPagesAndSelect(cur, pages, nextIdx)
        _ui.update {
            it.copy(
                activeTool = ToolKey.NONE,
                isDrawMode = false,
                isMaskEditMode = false,
                filterBrushActive = false,
                multiSelectedIds = emptySet(),
                isMultiSelectMode = false,
                isBatchMenuExpanded = false
            )
        }
        syncUndoFlags()
    }

    fun deletePage(index: Int) {
        val cur = _project.value
        val pages = cur.resolvedPages()
        if (pages.size <= 1 || index !in pages.indices) return
        val removed = pages[index]
        pageUndoStacks.remove(removed.id)
        pageRedoStacks.remove(removed.id)
        val curIdx = cur.currentPageIndex.coerceIn(0, pages.lastIndex)
        val nextPages = pages.filterIndexed { i, _ -> i != index }
        val nextIdx = when {
            index < curIdx -> (curIdx - 1).coerceIn(0, nextPages.lastIndex)
            else -> curIdx.coerceIn(0, nextPages.lastIndex)
        }
        _project.value = applyPagesAndSelect(cur, nextPages, nextIdx)
        pushHistory(cur)
    }

    fun beginPageReorderGesture() {
        if (pageReorderSnapshot == null) {
            pageReorderSnapshot = _project.value
        }
    }

    fun endPageReorderGesture() {
        val snap = pageReorderSnapshot ?: return
        pageReorderSnapshot = null
        if (snap != _project.value) {
            pushHistory(snap)
        }
    }

    fun reorderPage(fromIndex: Int, toIndex: Int, recordHistory: Boolean = false) {
        val cur = _project.value
        val pages = cur.resolvedPages()
        if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) return
        val mutable = pages.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val nextIdx = when (cur.currentPageIndex) {
            fromIndex -> toIndex
            in (minOf(fromIndex, toIndex)..maxOf(fromIndex, toIndex)) -> {
                if (fromIndex < toIndex) cur.currentPageIndex - 1 else cur.currentPageIndex + 1
            }
            else -> cur.currentPageIndex
        }.coerceIn(0, mutable.lastIndex)
        _project.value = applyPagesAndSelect(cur, mutable, nextIdx)
        if (recordHistory) {
            pushHistory(cur)
        }
    }

    fun movePage(fromIndex: Int, toIndex: Int) {
        reorderPage(fromIndex, toIndex, recordHistory = true)
    }

    fun rotateCanvas90Step() {
        commitProjectChange { state ->
            val nextRot = (((state.globalEffects.canvasRotation.roundToInt() / 90) * 90 + 90) % 360).toFloat()
            val newW = state.canvasHeight
            val newH = state.canvasWidth
            val oldCx = state.canvasWidth / 2f
            val oldCy = state.canvasHeight / 2f
            val newCx = newW / 2f
            val newCy = newH / 2f
            state.copy(
                canvasWidth = newW,
                canvasHeight = newH,
                layers = state.layers.map { l ->
                    l.withTransform(x = l.x - oldCx + newCx, y = l.y - oldCy + newCy)
                },
                globalEffects = state.globalEffects.copy(canvasRotation = nextRot)
            )
        }
    }

    fun addLiquifyOp(op: LiquifyWarpOp) {
        updateSelectedLayer(recordHistory = false) { l ->
            when (l) {
                is ImageLayer -> l.copy(psFilter = l.psFilter.copy(liquifyOps = l.psFilter.liquifyOps + op))
                is TextLayer -> l.copy(psFilter = l.psFilter.copy(liquifyOps = l.psFilter.liquifyOps + op))
                is ShapeLayer -> l.copy(psFilter = l.psFilter.copy(liquifyOps = l.psFilter.liquifyOps + op))
                else -> l
            }
        }
    }

    fun commitCropResult(isForBackground: Boolean, cropRect: NormalizedRect, transformedBitmap: Bitmap?) {
        val ctx = getApplication<Application>()
        if (transformedBitmap == null && !isForBackground) {
            val newCrop = cropRect.clamped()
            val targetLayer = _project.value.selectedLayer as? ImageLayer
            if (targetLayer == null) {
                _ui.update { it.copy(showCropDialog = false) }
                return
            }
            val targetLayerId = targetLayer.id
            val targetPath = targetLayer.imagePath
            _ui.update { it.copy(showCropDialog = false) }
            viewModelScope.launch {
                val cachedDims = BitmapUtils.getCachedBitmap(targetPath, 1536, allowSyncDecode = false)
                    ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
                    ?.let { it.width to it.height }
                val dims = cachedDims ?: withContext(Dispatchers.IO) {
                    BitmapUtils.getSourceDimensions(targetPath)
                }
                commitProjectChange(recordHistory = true) { state ->
                    state.copy(
                        layers = state.layers.map { l ->
                            if (l.id != targetLayerId || l !is ImageLayer) {
                                l
                            } else {
                                val oldCrop = l.cropRect.clamped()
                                val oldCW = (oldCrop.right - oldCrop.left).coerceAtLeast(0.001f)
                                val oldCH = (oldCrop.bottom - oldCrop.top).coerceAtLeast(0.001f)
                                val newCW = (newCrop.right - newCrop.left).coerceAtLeast(0.001f)
                                val newCH = (newCrop.bottom - newCrop.top).coerceAtLeast(0.001f)

                                val absSX = kotlin.math.abs(l.scaleX).coerceAtLeast(0.01f)
                                val absSY = kotlin.math.abs(l.scaleY).coerceAtLeast(0.01f)
                                val signX = if (l.scaleX < 0f) -1f else 1f
                                val signY = if (l.scaleY < 0f) -1f else 1f
                                val isUnequalScale = kotlin.math.abs(absSX - absSY) / maxOf(absSX, absSY) >= 0.02f
                                val uniScaleMag = if (isUnequalScale) kotlin.math.sqrt(absSX * absSY) else absSX
                                val effOldW = (l.width.coerceAtLeast(1f) * absSX) / uniScaleMag
                                val effOldH = (l.height.coerceAtLeast(1f) * absSY) / uniScaleMag

                                val srcW = dims?.first?.takeIf { it > 0 }?.toFloat()
                                val srcH = dims?.second?.takeIf { it > 0 }?.toFloat()

                                val newW: Float
                                val newH: Float
                                var nextX = l.x
                                var nextY = l.y

                                val oldCx = (oldCrop.left + oldCrop.right) * 0.5f
                                val oldCy = (oldCrop.top + oldCrop.bottom) * 0.5f
                                val newCx = (newCrop.left + newCrop.right) * 0.5f
                                val newCy = (newCrop.top + newCrop.bottom) * 0.5f
                                val rad = Math.toRadians(l.rotation.toDouble())
                                val cosR = kotlin.math.cos(rad).toFloat()
                                val sinR = kotlin.math.sin(rad).toFloat()

                                if (srcW != null && srcH != null) {
                                    val oldCropPxW = (srcW * oldCW).coerceAtLeast(1f)
                                    val oldCropPxH = (srcH * oldCH).coerceAtLeast(1f)
                                    val newCropPxW = (srcW * newCW).coerceAtLeast(1f)
                                    val newCropPxH = (srcH * newCH).coerceAtLeast(1f)
                                    val pxScaleX = effOldW / oldCropPxW
                                    val pxScaleY = effOldH / oldCropPxH
                                    val wasDistorted = kotlin.math.abs(pxScaleX - pxScaleY) / maxOf(pxScaleX, pxScaleY) >= 0.03f
                                    val pxScale = if (wasDistorted) {
                                        kotlin.math.sqrt((pxScaleX * pxScaleY).coerceAtLeast(0.000001f))
                                    } else {
                                        (pxScaleX + pxScaleY) * 0.5f
                                    }
                                    newW = (newCropPxW * pxScale).coerceAtLeast(1f)
                                    newH = (newCropPxH * pxScale).coerceAtLeast(1f)
                                    if (!wasDistorted) {
                                        val sDx = (newCx - oldCx) * srcW * pxScale * uniScaleMag * signX
                                        val sDy = (newCy - oldCy) * srcH * pxScale * uniScaleMag * signY
                                        nextX = l.x + (sDx * cosR - sDy * sinR)
                                        nextY = l.y + (sDx * sinR + sDy * cosR)
                                    }
                                } else {
                                    newW = (effOldW * (newCW / oldCW)).coerceAtLeast(1f)
                                    newH = (effOldH * (newCH / oldCH)).coerceAtLeast(1f)
                                    val sDx = ((newCx - oldCx) / oldCW) * effOldW * uniScaleMag * signX
                                    val sDy = ((newCy - oldCy) / oldCH) * effOldH * uniScaleMag * signY
                                    nextX = l.x + (sDx * cosR - sDy * sinR)
                                    nextY = l.y + (sDx * sinR + sDy * cosR)
                                }

                                val minTouch = 48f
                                val curMaxVis = maxOf(newW, newH) * uniScaleMag
                                val upScale = if (curMaxVis < minTouch && curMaxVis > 0f) minTouch / curMaxVis else 1f
                                l.copy(
                                    x = nextX,
                                    y = nextY,
                                    width = (newW * upScale).coerceAtLeast(1f),
                                    height = (newH * upScale).coerceAtLeast(1f),
                                    scaleX = if (isUnequalScale) uniScaleMag * signX else l.scaleX,
                                    scaleY = if (isUnequalScale) uniScaleMag * signY else l.scaleY,
                                    cropRect = newCrop
                                )
                            }
                        }
                    )
                }
            }
            return
        }
        val targetLayerId = if (!isForBackground) (_project.value.selectedLayer as? ImageLayer)?.id else null
        val bmp = transformedBitmap ?: run {
            val bgPath = (_project.value.background as? CanvasBackground.Image)?.imagePath
            val raw = bgPath?.let { BitmapUtils.getCachedBitmap(it) }
            if (raw != null && raw.width > 0 && raw.height > 0) {
                val sx = (cropRect.left * raw.width).toInt().coerceIn(0, (raw.width - 1).coerceAtLeast(0))
                val sy = (cropRect.top * raw.height).toInt().coerceIn(0, (raw.height - 1).coerceAtLeast(0))
                val sw = ((cropRect.right - cropRect.left) * raw.width).toInt().coerceIn(1, (raw.width - sx).coerceAtLeast(1))
                val sh = ((cropRect.bottom - cropRect.top) * raw.height).toInt().coerceIn(1, (raw.height - sy).coerceAtLeast(1))
                Bitmap.createBitmap(raw, sx, sy, sw, sh)
            } else null
        } ?: run {
            _ui.update { it.copy(showCropDialog = false) }
            return
        }
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val imgW = bmp.width.coerceAtLeast(1)
            val imgH = bmp.height.coerceAtLeast(1)
            val newPath = BitmapUtils.saveBitmapAsProjectAsset(ctx, bmp)
            if (transformedBitmap == null && !bmp.isRecycled) bmp.recycle()
            if (newPath != null) {
                if (isForBackground) {
                    commitProjectChange { state ->
                        resizeProjectCanvasToImageAspect(state, imgW, imgH, newPath)
                    }
                } else if (targetLayerId != null) {
                    commitProjectChange(recordHistory = true) { state ->
                        state.copy(
                            layers = state.layers.map { l ->
                                if (l.id != targetLayerId || l !is ImageLayer) {
                                    l
                                } else {
                                    val absSX = kotlin.math.abs(l.scaleX).coerceAtLeast(0.01f)
                                    val absSY = kotlin.math.abs(l.scaleY).coerceAtLeast(0.01f)
                                    val signX = if (l.scaleX < 0f) -1f else 1f
                                    val signY = if (l.scaleY < 0f) -1f else 1f
                                    val isUnequalScale = kotlin.math.abs(absSX - absSY) / maxOf(absSX, absSY) >= 0.02f
                                    val uniScaleMag = if (isUnequalScale) kotlin.math.sqrt(absSX * absSY) else absSX
                                    val effOldW = (l.width.coerceAtLeast(1f) * absSX) / uniScaleMag
                                    val effOldH = (l.height.coerceAtLeast(1f) * absSY) / uniScaleMag

                                    val newAspect = (imgW.toFloat() / imgH.toFloat()).coerceIn(0.05f, 20f)
                                    val oldArea = (effOldW * effOldH).coerceAtLeast(1f)
                                    var newW = kotlin.math.sqrt(oldArea * newAspect)
                                    var newH = newW / newAspect
                                    val maxCap = maxOf(effOldW, effOldH).coerceAtLeast(80f)
                                    val maxNew = maxOf(newW, newH)
                                    if (maxNew > maxCap && maxNew > 0f) {
                                        val fit = maxCap / maxNew
                                        newW *= fit
                                        newH *= fit
                                    }
                                    val minTouch = 48f
                                    val curMaxVis = maxOf(newW, newH) * uniScaleMag
                                    if (curMaxVis < minTouch && curMaxVis > 0f) {
                                        val up = minTouch / curMaxVis
                                        newW *= up
                                        newH *= up
                                    }
                                    l.copy(
                                        width = newW.coerceAtLeast(1f),
                                        height = newH.coerceAtLeast(1f),
                                        scaleX = if (isUnequalScale) uniScaleMag * signX else l.scaleX,
                                        scaleY = if (isUnequalScale) uniScaleMag * signY else l.scaleY,
                                        imagePath = newPath,
                                        cropRect = NormalizedRect()
                                    )
                                }
                            }
                        )
                    }
                }
            }
            _ui.update { it.copy(isBusy = false, showCropDialog = false) }
        }
    }

    fun deleteSavedProject(fileName: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            ProjectSerializer.deleteProject(ctx, fileName)
            refreshLibraries(force = true)
        }
    }

    fun deleteSavedProjects(fileNames: Collection<String>) {
        if (fileNames.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = MyProjectsRepository.deletePresets(fileNames)
            val presets = MyProjectsRepository.scanAllPresets(getApplication())
            _ui.update {
                it.copy(
                    savedProjects = presets,
                    snackbarMessage = if (deleted > 0) "Deleted $deleted project(s)" else "Read-only PixelLab presets cannot be deleted"
                )
            }
        }
    }

    fun renameSavedProject(oldFileName: String, newName: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            ProjectSerializer.renameProject(ctx, oldFileName, newName)
            refreshLibraries(force = true)
        }
    }

    fun stageImportProjectFile(file: File) {
        _ui.update {
            it.copy(
                showStorageImportDialog = false,
                pendingImportProject = PendingImportProject.LocalFile(file, file.name),
                pendingImportStep = 1,
                pendingImportAddToProjects = false
            )
        }
    }

    fun stageImportProjectUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            try {
                val displayName = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.query(
                            uri,
                            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                            null, null, null
                        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull()
                } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Imported_Project"

                // Copy raw URI into cache BEFORE staging so Android temporary URI expiration never breaks Step 2 confirmation.
                val stagedLocal: File? = withContext(Dispatchers.IO) {
                    runCatching {
                        val safeName = displayName.replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "import.tmp" }
                        val tmp = File(ctx.cacheDir, "staged_${System.currentTimeMillis()}_$safeName")
                        ctx.contentResolver.openInputStream(uri)?.use { ins ->
                            tmp.outputStream().use { outs -> ins.copyTo(outs) }
                        }
                        if (tmp.exists() && tmp.length() > 0L) tmp else null
                    }.getOrNull()
                }

                if (stagedLocal != null) {
                    _ui.update {
                        it.copy(
                            showStorageImportDialog = false,
                            pendingImportProject = PendingImportProject.LocalFile(stagedLocal, displayName),
                            pendingImportStep = 1,
                            pendingImportAddToProjects = false
                        )
                    }
                } else {
                    _ui.update {
                        it.copy(
                            showStorageImportDialog = false,
                            pendingImportProject = PendingImportProject.ContentUri(uri, displayName),
                            pendingImportStep = 1,
                            pendingImportAddToProjects = false
                        )
                    }
                }
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(
                        showStorageImportDialog = false,
                        fileErrorReport = FileErrorReport(
                            title = "Could Not Read Selected File",
                            message = t.message ?: "Unable to access selected document.",
                            diagnosticLog = t.stackTraceToString()
                        )
                    )
                }
            }
        }
    }

    fun selectPendingImportMode(addToProjects: Boolean) {
        _ui.update {
            it.copy(
                pendingImportAddToProjects = addToProjects,
                pendingImportStep = 2
            )
        }
    }

    fun cancelPendingImportProject() {
        _ui.update {
            it.copy(
                pendingImportProject = null,
                pendingImportStep = 0,
                pendingImportAddToProjects = false
            )
        }
    }

    fun confirmPendingImportProject() {
        val pending = _ui.value.pendingImportProject ?: return
        val addToProjects = _ui.value.pendingImportAddToProjects
        val ctx = getApplication<Application>()
        _ui.update {
            it.copy(
                isBusy = true,
                showStorageImportDialog = false,
                pendingImportProject = null,
                pendingImportStep = 0,
                pendingImportAddToProjects = false
            )
        }
        viewModelScope.launch {
            try {
                val impRes = when (pending) {
                    is PendingImportProject.LocalFile -> UniversalDocumentImporter.importResultFromFile(ctx, pending.file, pending.displayName)
                    is PendingImportProject.ContentUri -> UniversalDocumentImporter.importResultFromUri(ctx, pending.uri, pending.displayName)
                }
                val parsed = impRes.state
                if (parsed == null) {
                    val diag = impRes.errorMessage ?: UniversalDocumentImporter.lastImportDiagnostic ?: PsdAiImporter.lastImportDiagnostic ?: "Could not parse ${pending.displayName}."
                    _ui.update {
                        it.copy(
                            isBusy = false,
                            operationProgress = null,
                            fileErrorReport = FileErrorReport(
                                title = "Import Failed (${pending.displayName})",
                                message = diag.lineSequence().firstOrNull() ?: "Invalid or corrupted file.",
                                diagnosticLog = diag
                            )
                        )
                    }
                    return@launch
                }
                val cleanName = parsed.projectName.ifBlank {
                    pending.displayName.substringBeforeLast('.').ifBlank { "Imported Project" }
                }
                val namedState = parsed.copy(projectName = cleanName)

                val savedKey = if (addToProjects) {
                    ProjectSerializer.saveProject(ctx, namedState, cleanName).also {
                        refreshLibraries(force = true)
                    }
                } else null

                withContext(Dispatchers.IO) {
                    runCatching {
                        BitmapUtils.clearPinnedProxies()
                        BitmapUtils.predecodeProjectCriticalAssets(namedState, notifyFonts = false)
                    }
                }
                commitProjectChange { namedState }
                _ui.update {
                    it.copy(
                        isBusy = false,
                        activeTool = ToolKey.NONE,
                        isDrawMode = false,
                        isMaskEditMode = false,
                        showProjectBrowserDialog = false,
                        currentProjectSource = savedKey,
                        currentProjectDisplayName = cleanName,
                        snackbarMessage = impRes.noticeMessage ?: if (savedKey != null) "Opened & added '$cleanName' to My Projects" else "Opened '$cleanName'"
                    )
                }
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(
                        isBusy = false,
                        operationProgress = null,
                        fileErrorReport = FileErrorReport(
                            title = "Import Error (${pending.displayName})",
                            message = t.message ?: "Unexpected error while importing file.",
                            diagnosticLog = t.stackTraceToString()
                        )
                    )
                }
            }
        }
    }

    fun importProjectFromFile(file: File) {
        stageImportProjectFile(file)
    }

    fun importProjectFile(uri: Uri) {
        stageImportProjectUri(uri)
    }

    fun importCustomFont(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val font = FontManager.importFontFromUri(ctx, uri)
            if (font != null) {
                lastFontScanCompletedMs = 0L
                _ui.update { st ->
                    val updated = if (st.userCustomFonts.any { it.key == font.key }) {
                        st.userCustomFonts.map { if (it.key == font.key) font else it }
                    } else {
                        listOf(font) + st.userCustomFonts
                    }
                    st.copy(
                        userCustomFonts = updated,
                        snackbarMessage = "Added font: ${font.displayName}"
                    )
                }
                applyFontSelection(font.key)
            } else {
                _ui.update { it.copy(snackbarMessage = "Unsupported or corrupt font file") }
            }
            rescanDeviceFonts(silent = true)
        }
    }

    fun importFontsFromFolder(treeUri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val added = FontManager.importFontsFromFolderUri(ctx, treeUri)
            if (added > 0) lastFontScanCompletedMs = 0L
            rescanDeviceFonts(silent = true)
            _ui.update {
                it.copy(
                    snackbarMessage = if (added > 0) "Imported $added fonts" else "No supported fonts found in folder"
                )
            }
        }
    }

    fun saveCurrentProjectAsPsd() {
        val ctx = getApplication<Application>()
        val st = _project.value
        val baseName = st.projectName.trim().ifBlank { "LumaLab_Project" }
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = ExportManager.exportProject(
                context = ctx,
                state = st,
                format = ExportFormat.PSD,
                targetWidth = st.canvasWidth,
                targetHeight = st.canvasHeight,
                rawFileName = baseName
            )
            _ui.update {
                it.copy(
                    isBusy = false,
                    snackbarMessage = if (res.success) "Saved PSD: ${res.displayLocation}" else (res.errorMessage ?: "PSD export failed")
                )
            }
        }
    }

    private var activeIoJob: kotlinx.coroutines.Job? = null

    fun cancelActiveIoOperation() {
        activeIoJob?.cancel()
        activeIoJob = null
        _ui.update {
            it.copy(
                isBusy = false,
                operationProgress = null,
                snackbarMessage = "Operation cancelled"
            )
        }
    }

    fun dismissFileErrorReport() {
        _ui.update { it.copy(fileErrorReport = null) }
    }

    fun saveProjectAsLlp(projectName: String) {
        val ctx = getApplication<Application>()
        commitLiveTransform()
        val synced = _project.value.withSyncedActivePage()
        _ui.update { it.copy(isBusy = true, showSaveLlpDialog = false) }
        viewModelScope.launch {
            val res = ExportManager.saveLlpToDownloads(ctx, synced, projectName)
            if (res.success) refreshLibraries(force = true)
            _ui.update {
                it.copy(
                    isBusy = false,
                    snackbarMessage = if (res.success) "Saved .llp: ${res.displayLocation}" else (res.errorMessage ?: "Failed saving .llp")
                )
            }
        }
    }

    fun saveProjectAsLlpToUri(uri: Uri, projectName: String) {
        val ctx = getApplication<Application>()
        commitLiveTransform()
        val synced = _project.value.withSyncedActivePage()
        _ui.update { it.copy(isBusy = true, showSaveLlpDialog = false) }
        viewModelScope.launch {
            val res = ExportManager.saveLlpToUri(ctx, synced, uri, projectName)
            _ui.update {
                it.copy(
                    isBusy = false,
                    snackbarMessage = if (res.success) "Saved ${res.displayLocation}" else (res.errorMessage ?: "Failed saving .llp")
                )
            }
        }
    }

    fun shareProjectAsLlp(projectName: String, onShareIntentReady: (android.content.Intent?) -> Unit) {
        val ctx = getApplication<Application>()
        commitLiveTransform()
        val synced = _project.value.withSyncedActivePage()
        _ui.update { it.copy(isBusy = true, showSaveLlpDialog = false) }
        viewModelScope.launch {
            val intent = ExportManager.shareProjectAsLlp(ctx, synced, projectName)
            _ui.update { it.copy(isBusy = false) }
            onShareIntentReady(intent)
        }
    }

    fun exportProject(
        format: ExportFormat,
        width: Int,
        height: Int,
        fileName: String,
        pageScope: ExportPageScope = ExportPageScope.CURRENT_PAGE,
        customRange: String = "1",
        outlineText: Boolean = true,
        dpi: Int = 300,
        colorMode: String = "RGB",
        targetPdfBytes: Long? = null,
        showBleedCropMarks: Boolean = false,
        quality: Int = 95,
        transparentBg: Boolean = false
    ) {
        val ctx = getApplication<Application>()
        activeIoJob?.cancel()
        _ui.update {
            it.copy(
                isBusy = true,
                operationProgress = OperationProgress("Exporting .${format.label}", "Starting...", 0.02f)
            )
        }
        activeIoJob = viewModelScope.launch {
            try {
                val res = ExportManager.exportProject(
                    context = ctx,
                    state = _project.value,
                    format = format,
                    targetWidth = width,
                    targetHeight = height,
                    rawFileName = fileName,
                    pageScope = pageScope,
                    customRange = customRange,
                    options = ExportOptions(
                        dpi = dpi,
                        outlineText = outlineText,
                        colorMode = colorMode,
                        targetPdfBytes = targetPdfBytes,
                        showBleedCropMarks = showBleedCropMarks,
                        quality = quality,
                        transparentBg = transparentBg
                    ),
                    onProgress = { step, frac ->
                        _ui.update { cur ->
                            cur.copy(operationProgress = OperationProgress("Exporting .${format.label}", step, frac.coerceIn(0f, 1f)))
                        }
                    }
                )
                _ui.update {
                    it.copy(
                        isBusy = false,
                        operationProgress = null,
                        showExportSheet = !res.success,
                        fileErrorReport = if (!res.success && !res.errorMessage.isNullOrBlank()) {
                            FileErrorReport(
                                title = "Export Failed (.${format.label})",
                                message = res.errorMessage,
                                diagnosticLog = "Format: ${format.name}\nTarget: ${width}x${height} @ ${dpi}DPI\nOutline Text: $outlineText\nError: ${res.errorMessage}"
                            )
                        } else null,
                        snackbarMessage = if (res.success) "Exported to ${res.displayLocation}" else (res.errorMessage ?: "Export failed")
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _ui.update { it.copy(isBusy = false, operationProgress = null, snackbarMessage = "Export cancelled") }
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(
                        isBusy = false,
                        operationProgress = null,
                        fileErrorReport = FileErrorReport(
                            title = "Export Error (.${format.label})",
                            message = t.message ?: "Unexpected error",
                            diagnosticLog = t.stackTraceToString().take(2500)
                        )
                    )
                }
            }
        }
    }

    fun setDialogFlags(
        showExportSheet: Boolean? = null,
        showCropDialog: Boolean? = null,
        cropIsForBackground: Boolean? = null,
        showCustomBgSizeDialog: Boolean? = null,
        showSaveProjectDialog: Boolean? = null,
        showSaveLlpDialog: Boolean? = null,
        showGridSettingsDialog: Boolean? = null,
        showFontDialog: Boolean? = null,
        showBezierFontDialog: Boolean? = null,
        showStickerBrowserDialog: Boolean? = null,
        showBgGalleryDialog: Boolean? = null,
        showTextStylesDialog: Boolean? = null,
        showProjectBrowserDialog: Boolean? = null,
        showStorageImportDialog: Boolean? = null,
        showQuoteDialog: Boolean? = null,
        showAboutDialog: Boolean? = null,
        showAiStudioDialog: Boolean? = null,
        showProAdjustSheet: Boolean? = null,
        proAdjustForLayer: Boolean? = null,
        showEraseEditor: Boolean? = null,
        showModernEraseEditor: Boolean? = null,
        isMaskEditMode: Boolean? = null,
        maskEditTabIsBezier: Boolean? = null,
        maskEditMode: Int? = null
    ) {
        if (showStickerBrowserDialog == true) ensureStickersLoaded()
        if (showBgGalleryDialog == true) ensureBackgroundsLoaded()
        if (showTextStylesDialog == true) ensureTextStylesLoaded()
        _ui.update {
            it.copy(
                showExportSheet = showExportSheet ?: it.showExportSheet,
                showCropDialog = showCropDialog ?: it.showCropDialog,
                cropIsForBackground = cropIsForBackground ?: it.cropIsForBackground,
                showCustomBgSizeDialog = showCustomBgSizeDialog ?: it.showCustomBgSizeDialog,
                showSaveProjectDialog = showSaveProjectDialog ?: it.showSaveProjectDialog,
                showSaveLlpDialog = showSaveLlpDialog ?: it.showSaveLlpDialog,
                showGridSettingsDialog = showGridSettingsDialog ?: it.showGridSettingsDialog,
                showFontDialog = showFontDialog ?: it.showFontDialog,
                showBezierFontDialog = showBezierFontDialog ?: it.showBezierFontDialog,
                showStickerBrowserDialog = showStickerBrowserDialog ?: it.showStickerBrowserDialog,
                showBgGalleryDialog = showBgGalleryDialog ?: it.showBgGalleryDialog,
                showTextStylesDialog = showTextStylesDialog ?: it.showTextStylesDialog,
                showProjectBrowserDialog = showProjectBrowserDialog ?: it.showProjectBrowserDialog,
                showStorageImportDialog = showStorageImportDialog ?: it.showStorageImportDialog,
                showQuoteDialog = showQuoteDialog ?: it.showQuoteDialog,
                showAboutDialog = showAboutDialog ?: it.showAboutDialog,
                showAiStudioDialog = showAiStudioDialog ?: it.showAiStudioDialog,
                showProAdjustSheet = showProAdjustSheet ?: it.showProAdjustSheet,
                proAdjustForLayer = proAdjustForLayer ?: it.proAdjustForLayer,
                showEraseEditor = showEraseEditor ?: it.showEraseEditor,
                showModernEraseEditor = showModernEraseEditor ?: it.showModernEraseEditor,
                isMaskEditMode = isMaskEditMode ?: it.isMaskEditMode,
                maskEditTabIsBezier = maskEditTabIsBezier ?: (maskEditMode?.let { m -> m == 1 } ?: it.maskEditTabIsBezier),
                maskEditMode = maskEditMode ?: if (maskEditTabIsBezier != null) (if (maskEditTabIsBezier) 1 else 0) else it.maskEditMode
            )
        }
    }

    fun updateMaskBrushSettings(size: Float? = null, hardness: Float? = null, reveal: Boolean? = null) {
        _ui.update {
            it.copy(
                maskBrushSize = (size ?: it.maskBrushSize).coerceIn(6f, 160f),
                maskBrushHardness = (hardness ?: it.maskBrushHardness).coerceIn(0f, 1f),
                maskBrushReveal = reveal ?: it.maskBrushReveal
            )
        }
    }

    fun paintRasterMaskStroke(nx0: Float, ny0: Float, nx1: Float, ny1: Float, persist: Boolean) {
        val ctx = getApplication<Application>()
        val sel = _project.value.selectedLayer ?: return
        val curMask = when (sel) {
            is ImageLayer -> sel.rasterMask
            is TextLayer -> sel.rasterMask
            is ShapeLayer -> sel.rasterMask
            is VectorLayer -> sel.rasterMask
            else -> return
        }
        val effH = if (sel is TextLayer) maxOf(sel.height, CanvasRenderer.measureTextLayerHeight(sel)) else sel.height
        val existingMaskPath = activeMaskStrokePath
        val (path, bmp) = if (existingMaskPath == null) {
            val freshName = "rmask_${sel.id}_${java.util.UUID.randomUUID().toString().take(8)}.png"
            MaskRenderer.cloneOrCreateMaskBitmap(
                ctx, curMask.maskPath, freshName, sel.width, effH, android.graphics.Color.WHITE
            ).also { activeMaskStrokePath = it.first }
        } else {
            val fileName = existingMaskPath.substringAfterLast('/')
            MaskRenderer.getOrCreateMaskBitmap(
                ctx, fileName, sel.width, effH, android.graphics.Color.WHITE
            )
        }
        val u = _ui.value
        MaskRenderer.paintMaskStroke(
            maskBitmap = bmp,
            nx0 = nx0, ny0 = ny0, nx1 = nx1, ny1 = ny1,
            brushSizePxInLayer = u.maskBrushSize,
            layerWidth = sel.width,
            hardness = u.maskBrushHardness,
            eraseMode = !u.maskBrushReveal
        )
        val nextMask = curMask.copy(enabled = true, maskPath = path, version = curMask.version + 1)
        updateSelectedLayer(recordHistory = false) { l ->
            when (l) {
                is ImageLayer -> l.copy(rasterMask = nextMask)
                is TextLayer -> l.copy(rasterMask = nextMask)
                is ShapeLayer -> l.copy(rasterMask = nextMask)
                is VectorLayer -> l.copy(rasterMask = nextMask)
                else -> l
            }
        }
        if (persist) {
            viewModelScope.launch { MaskRenderer.persistMaskBitmapAsync(path, bmp) }
        }
    }

    fun clearRasterMask() {
        val sel = _project.value.selectedLayer ?: return
        val curMask = when (sel) {
            is ImageLayer -> sel.rasterMask
            is TextLayer -> sel.rasterMask
            is ShapeLayer -> sel.rasterMask
            is VectorLayer -> sel.rasterMask
            else -> return
        }
        activeMaskStrokePath = null
        updateSelectedLayer(recordHistory = true) { l ->
            val next = curMask.copy(enabled = false, maskPath = null, version = curMask.version + 1)
            when (l) {
                is ImageLayer -> l.copy(rasterMask = next)
                is TextLayer -> l.copy(rasterMask = next)
                is ShapeLayer -> l.copy(rasterMask = next)
                is VectorLayer -> l.copy(rasterMask = next)
                else -> l
            }
        }
    }

    fun toggleFilterBrush(active: Boolean? = null, isGlobal: Boolean = false) {
        val ctx = getApplication<Application>()
        if (isGlobal) {
            val fx = _project.value.globalEffects
            val next = active ?: !(_ui.value.filterBrushActive && fx.filterBrushEnabled)
            val path = fx.filterBrushMaskPath ?: MaskRenderer.getOrCreateMaskBitmap(
                ctx, "gfilter_${_project.value.projectId}.png",
                _project.value.canvasWidth.toFloat(), _project.value.canvasHeight.toFloat(),
                android.graphics.Color.TRANSPARENT
            ).first
            updateGlobalEffects(recordHistory = true) {
                it.copy(filterBrushEnabled = next, filterBrushMaskPath = path, filterBrushMaskVersion = it.filterBrushMaskVersion + 1)
            }
            _ui.update { it.copy(filterBrushActive = next) }
        } else {
            val sel = _project.value.selectedLayer
            if (sel is ImageLayer || sel is TextLayer || sel is ShapeLayer) {
                val cur = when (sel) {
                    is ImageLayer -> sel.psFilter
                    is TextLayer -> sel.psFilter
                    is ShapeLayer -> sel.psFilter
                    else -> PhotoshopFilterConfig()
                }
                val next = active ?: !(_ui.value.filterBrushActive && cur.brushMaskEnabled)
                val effH = if (sel is TextLayer) maxOf(sel.height, CanvasRenderer.measureTextLayerHeight(sel)) else sel.height
                val path = cur.brushMaskPath ?: MaskRenderer.getOrCreateMaskBitmap(
                    ctx, "lfilter_${sel.id}.png", sel.width, effH, android.graphics.Color.TRANSPARENT
                ).first
                updateSelectedLayer(recordHistory = true) { l ->
                    when (l) {
                        is ImageLayer -> l.copy(psFilter = l.psFilter.copy(brushMaskEnabled = next, brushMaskPath = path, brushMaskVersion = l.psFilter.brushMaskVersion + 1))
                        is TextLayer -> l.copy(psFilter = l.psFilter.copy(brushMaskEnabled = next, brushMaskPath = path, brushMaskVersion = l.psFilter.brushMaskVersion + 1))
                        is ShapeLayer -> l.copy(psFilter = l.psFilter.copy(brushMaskEnabled = next, brushMaskPath = path, brushMaskVersion = l.psFilter.brushMaskVersion + 1))
                        else -> l
                    }
                }
                _ui.update { it.copy(filterBrushActive = next) }
            } else {
                _ui.update { it.copy(filterBrushActive = false) }
            }
        }
    }

    fun updateFilterBrushSettings(size: Float? = null, eraser: Boolean? = null) {
        _ui.update {
            it.copy(
                filterBrushSize = (size ?: it.filterBrushSize).coerceIn(6f, 180f),
                filterBrushEraser = eraser ?: it.filterBrushEraser
            )
        }
    }

    fun paintLayerFilterBrushStroke(nx0: Float, ny0: Float, nx1: Float, ny1: Float, persist: Boolean) {
        val ctx = getApplication<Application>()
        val sel = _project.value.selectedLayer ?: return
        val cur = when (sel) {
            is ImageLayer -> sel.psFilter
            is TextLayer -> sel.psFilter
            is ShapeLayer -> sel.psFilter
            else -> return
        }
        val effH = if (sel is TextLayer) maxOf(sel.height, CanvasRenderer.measureTextLayerHeight(sel)) else sel.height
        val existingMaskPath = activeMaskStrokePath
        val (path, bmp) = if (existingMaskPath == null) {
            val freshName = "lfilter_${sel.id}_${java.util.UUID.randomUUID().toString().take(8)}.png"
            MaskRenderer.cloneOrCreateMaskBitmap(
                ctx, cur.brushMaskPath, freshName, sel.width, effH, android.graphics.Color.TRANSPARENT
            ).also { activeMaskStrokePath = it.first }
        } else {
            val fileName = existingMaskPath.substringAfterLast('/')
            MaskRenderer.getOrCreateMaskBitmap(
                ctx, fileName, sel.width, effH, android.graphics.Color.TRANSPARENT
            )
        }
        val u = _ui.value
        MaskRenderer.paintMaskStroke(
            maskBitmap = bmp,
            nx0 = nx0, ny0 = ny0, nx1 = nx1, ny1 = ny1,
            brushSizePxInLayer = u.filterBrushSize,
            layerWidth = sel.width,
            hardness = 0.65f,
            eraseMode = u.filterBrushEraser
        )
        val nextCfg = cur.copy(brushMaskEnabled = true, brushMaskPath = path, brushMaskVersion = cur.brushMaskVersion + 1)
        updateSelectedLayer(recordHistory = false) { l ->
            when (l) {
                is ImageLayer -> l.copy(psFilter = nextCfg)
                is TextLayer -> l.copy(psFilter = nextCfg)
                is ShapeLayer -> l.copy(psFilter = nextCfg)
                else -> l
            }
        }
        if (persist) {
            viewModelScope.launch { MaskRenderer.persistMaskBitmapAsync(path, bmp) }
        }
    }

    fun clearLayerFilterBrushMask() {
        val sel = _project.value.selectedLayer ?: return
        val cur = when (sel) {
            is ImageLayer -> sel.psFilter
            is TextLayer -> sel.psFilter
            is ShapeLayer -> sel.psFilter
            else -> return
        }
        activeMaskStrokePath = null
        updateSelectedLayer(recordHistory = true) { l ->
            val next = cur.copy(brushMaskPath = null, brushMaskVersion = cur.brushMaskVersion + 1)
            when (l) {
                is ImageLayer -> l.copy(psFilter = next)
                is TextLayer -> l.copy(psFilter = next)
                is ShapeLayer -> l.copy(psFilter = next)
                else -> l
            }
        }
    }

    fun paintGlobalFilterBrushStroke(nx0: Float, ny0: Float, nx1: Float, ny1: Float, persist: Boolean) {
        val ctx = getApplication<Application>()
        val st = _project.value
        val fx = st.globalEffects
        val existingMaskPath = activeMaskStrokePath
        val (path, bmp) = if (existingMaskPath == null) {
            val freshName = "gfilter_${st.projectId}_${java.util.UUID.randomUUID().toString().take(8)}.png"
            MaskRenderer.cloneOrCreateMaskBitmap(
                ctx, fx.filterBrushMaskPath, freshName, st.canvasWidth.toFloat(), st.canvasHeight.toFloat(), android.graphics.Color.TRANSPARENT
            ).also { activeMaskStrokePath = it.first }
        } else {
            val fileName = existingMaskPath.substringAfterLast('/')
            MaskRenderer.getOrCreateMaskBitmap(
                ctx, fileName, st.canvasWidth.toFloat(), st.canvasHeight.toFloat(), android.graphics.Color.TRANSPARENT
            )
        }
        val u = _ui.value
        MaskRenderer.paintMaskStroke(
            maskBitmap = bmp,
            nx0 = nx0, ny0 = ny0, nx1 = nx1, ny1 = ny1,
            brushSizePxInLayer = u.filterBrushSize,
            layerWidth = st.canvasWidth.toFloat(),
            hardness = 0.65f,
            eraseMode = u.filterBrushEraser
        )
        updateGlobalEffects(recordHistory = false) {
            it.copy(filterBrushEnabled = true, filterBrushMaskPath = path, filterBrushMaskVersion = it.filterBrushMaskVersion + 1)
        }
        if (persist) {
            viewModelScope.launch { MaskRenderer.persistMaskBitmapAsync(path, bmp) }
        }
    }

    fun clearGlobalFilterBrushMask() {
        activeMaskStrokePath = null
        updateGlobalEffects(recordHistory = true) {
            it.copy(filterBrushMaskPath = null, filterBrushMaskVersion = it.filterBrushMaskVersion + 1)
        }
    }

    fun showMessage(msg: String) {
        _ui.update { it.copy(snackbarMessage = msg) }
    }

    fun consumeSnackbar() {
        _ui.update { it.copy(snackbarMessage = null) }
    }

    fun dismissSvgShareBanner() {
        _ui.update { it.copy(pendingSvgShareIntent = null, svgSavedLabel = null) }
    }

    private var vectorizePreviewJob: kotlinx.coroutines.Job? = null

    fun updateVectorizeParams(
        mode: VectorizeMode? = null,
        colors: Int? = null,
        smoothness: Float? = null,
        removeBg: Boolean? = null,
        threshold: Float? = null,
        invert: Boolean? = null,
        despeckle: Float? = null,
        grayscale: Boolean? = null,
        splitGroups: Boolean? = null,
        cornerFidelity: Float? = null
    ) {
        _ui.update {
            it.copy(
                vectorizeMode = mode ?: it.vectorizeMode,
                vectorizeColors = (colors ?: it.vectorizeColors).coerceIn(2, 32),
                vectorizeSmoothness = (smoothness ?: it.vectorizeSmoothness).coerceIn(1f, 100f),
                vectorizeRemoveBg = removeBg ?: it.vectorizeRemoveBg,
                vectorizeThreshold = (threshold ?: it.vectorizeThreshold).coerceIn(0f, 255f),
                vectorizeInvert = invert ?: it.vectorizeInvert,
                vectorizeDespeckle = (despeckle ?: it.vectorizeDespeckle).coerceIn(0f, 100f),
                vectorizeGrayscale = grayscale ?: it.vectorizeGrayscale,
                vectorizeSplitGroups = splitGroups ?: it.vectorizeSplitGroups,
                vectorizeCornerFidelity = (cornerFidelity ?: it.vectorizeCornerFidelity).coerceIn(0f, 100f)
            )
        }
        scheduleVectorizePreview()
    }

    private fun scheduleVectorizePreview() {
        val imgLayer = _project.value.selectedLayer as? ImageLayer ?: return
        vectorizePreviewJob?.cancel()
        vectorizePreviewJob = viewModelScope.launch {
            _ui.update { it.copy(isVectorizing = true) }
            try {
                kotlinx.coroutines.delay(180L)
                val res = withContext(Dispatchers.Default) { traceSelectedImageLayer(imgLayer) }
                _ui.update {
                    it.copy(
                        isVectorizing = false,
                        vectorizePathCount = res?.paths?.size ?: it.vectorizePathCount,
                        vectorizePreview = res ?: it.vectorizePreview
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _ui.update { it.copy(isVectorizing = false) }
            }
        }
    }

    private suspend fun traceSelectedImageLayer(layer: ImageLayer): VectorizeResult? {
        val hasVisualEdits = layer.eraseColorEnabled ||
            !layer.adjustments.isIdentity() ||
            layer.psFilter.isActive() ||
            layer.colorOverlay != null ||
            layer.colorOverlayGradient != null
        val sourceBmp: Bitmap?
        val shouldRecycleSource: Boolean
        if (hasVisualEdits) {
            val aspect = (layer.width / layer.height.coerceAtLeast(1f)).coerceIn(0.15f, 6.5f)
            val cw = if (aspect >= 1f) 640 else (640f * aspect).roundToInt().coerceIn(32, 640)
            val ch = if (aspect >= 1f) (640f / aspect).roundToInt().coerceIn(32, 640) else 640
            val off = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(off)
            val flatLayer = layer.copy(
                x = cw / 2f,
                y = ch / 2f,
                width = cw.toFloat(),
                height = ch.toFloat(),
                scaleX = 1f,
                scaleY = 1f,
                rotation = 0f,
                opacity = 1f,
                rotateX = 0f,
                rotateY = 0f,
                perspectiveX = 0f,
                perspectiveY = 0f,
                perspective = PerspectiveConfig(),
                shadow = ShadowConfig(),
                stroke = StrokeConfig(),
                emboss = EmbossConfig(),
                isClippedToBelow = false,
                blendMode = LayerBlendMode.NORMAL,
                parentGroupId = null
            )
            val tempProject = ProjectState(
                canvasWidth = cw,
                canvasHeight = ch,
                background = CanvasBackground.Transparent,
                layers = listOf(flatLayer)
            )
            CanvasRenderer.renderProject(c, tempProject, 640, synchronous = true)
            sourceBmp = off
            shouldRecycleSource = true
        } else {
            val raw = withContext(Dispatchers.IO) {
                BitmapUtils.getCachedBitmap(layer.imagePath, 1024, allowSyncDecode = true)
            } ?: return null
            val crop = layer.cropRect.clamped()
            val sx = (crop.left * raw.width).roundToInt().coerceIn(0, raw.width - 1)
            val sy = (crop.top * raw.height).roundToInt().coerceIn(0, raw.height - 1)
            val sw = ((crop.right - crop.left) * raw.width).roundToInt().coerceIn(1, raw.width - sx)
            val sh = ((crop.bottom - crop.top) * raw.height).roundToInt().coerceIn(1, raw.height - sy)
            if (sx == 0 && sy == 0 && sw == raw.width && sh == raw.height) {
                sourceBmp = raw
                shouldRecycleSource = false
            } else {
                sourceBmp = Bitmap.createBitmap(raw, sx, sy, sw, sh)
                shouldRecycleSource = true
            }
        }
        val cropped = sourceBmp ?: return null
        return try {
            val u = _ui.value
            VectorizeEngine.traceBitmap(
                source = cropped,
                mode = u.vectorizeMode,
                colorCount = u.vectorizeColors,
                smoothness = u.vectorizeSmoothness,
                removeBackground = u.vectorizeRemoveBg,
                threshold = u.vectorizeThreshold,
                invert = u.vectorizeInvert,
                despeckle = u.vectorizeDespeckle,
                grayscale = u.vectorizeGrayscale,
                cornerFidelity = u.vectorizeCornerFidelity
            )
        } finally {
            if (shouldRecycleSource && !cropped.isRecycled) cropped.recycle()
        }
    }

    fun applyVectorizeToCanvas(openNodeEditor: Boolean = false) {
        val imgLayer = _project.value.selectedLayer as? ImageLayer ?: return
        val u = _ui.value
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res = traceSelectedImageLayer(imgLayer)
            if (res == null || res.paths.isEmpty()) {
                _ui.update { it.copy(isBusy = false, snackbarMessage = "Could not trace vector paths") }
                return@launch
            }
            var createdLayerId = ""
            if (u.vectorizeSplitGroups && res.paths.size >= 2) {
                val grp = GroupLayer(
                    name = "${imgLayer.name} Trace Group",
                    x = imgLayer.x,
                    y = imgLayer.y,
                    width = imgLayer.width,
                    height = imgLayer.height,
                    scaleX = imgLayer.scaleX,
                    scaleY = imgLayer.scaleY,
                    rotation = imgLayer.rotation,
                    opacity = imgLayer.opacity,
                    parentGroupId = imgLayer.parentGroupId,
                    isExpanded = true
                )
                val childVectors = res.paths.mapIndexed { idx, vp ->
                    VectorLayer(
                        name = "Color ${idx + 1}",
                        x = imgLayer.x,
                        y = imgLayer.y,
                        width = imgLayer.width,
                        height = imgLayer.height,
                        scaleX = imgLayer.scaleX,
                        scaleY = imgLayer.scaleY,
                        rotation = imgLayer.rotation,
                        opacity = 1f,
                        isVisible = imgLayer.isVisible,
                        perspective = imgLayer.perspective,
                        blendMode = imgLayer.blendMode,
                        parentGroupId = grp.id,
                        paths = listOf(vp),
                        sourceWidth = res.width,
                        sourceHeight = res.height
                    )
                }
                createdLayerId = grp.id
                commitProjectChange { state ->
                    val nextList = ArrayList<CanvasLayer>()
                    for (l in state.layers) {
                        if (l.id == imgLayer.id) {
                            nextList.add(grp)
                            nextList.addAll(childVectors)
                        } else nextList.add(l)
                    }
                    state.copy(layers = nextList, selectedLayerId = grp.id)
                }
            } else {
                val vecLayer = VectorLayer(
                    name = "${imgLayer.name} (Vector)",
                    x = imgLayer.x,
                    y = imgLayer.y,
                    width = imgLayer.width,
                    height = imgLayer.height,
                    scaleX = imgLayer.scaleX,
                    scaleY = imgLayer.scaleY,
                    rotation = imgLayer.rotation,
                    opacity = imgLayer.opacity,
                    isVisible = imgLayer.isVisible,
                    isLocked = imgLayer.isLocked,
                    rotateX = imgLayer.rotateX,
                    rotateY = imgLayer.rotateY,
                    perspectiveX = imgLayer.perspectiveX,
                    perspectiveY = imgLayer.perspectiveY,
                    perspective = imgLayer.perspective,
                    shadow = imgLayer.shadow,
                    stroke = imgLayer.stroke,
                    emboss = imgLayer.emboss,
                    isClippedToBelow = imgLayer.isClippedToBelow,
                    blendMode = imgLayer.blendMode,
                    parentGroupId = imgLayer.parentGroupId,
                    paths = res.paths,
                    sourceWidth = res.width,
                    sourceHeight = res.height
                )
                createdLayerId = vecLayer.id
                commitProjectChange { state ->
                    state.copy(
                        layers = state.layers.map { if (it.id == imgLayer.id) vecLayer else it },
                        selectedLayerId = vecLayer.id
                    )
                }
            }
            toolSnapshot = null
            _ui.update {
                it.copy(
                    isBusy = false,
                    activeTool = ToolKey.NONE,
                    vectorizePathCount = res.paths.size,
                    vectorizePreview = null,
                    snackbarMessage = "Converted to ${res.paths.size} vector paths"
                )
            }
            if (openNodeEditor && createdLayerId.isNotBlank()) {
                convertLayerToBezierPenTool(createdLayerId)
            }
        }
    }

    fun saveVectorizeAsSvg(format: ExportFormat = ExportFormat.SVG) {
        val sel = _project.value.selectedLayer ?: return
        val ctx = getApplication<Application>()
        _ui.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            val res: VectorizeResult? = when (sel) {
                is VectorLayer -> VectorizeResult(sel.paths, sel.sourceWidth, sel.sourceHeight)
                is ImageLayer -> withContext(Dispatchers.Default) { traceSelectedImageLayer(sel) }
                else -> null
            }
            if (res == null || res.paths.isEmpty()) {
                _ui.update { it.copy(isBusy = false, snackbarMessage = "No vector paths to save") }
                return@launch
            }
            val (expRes, shareIntent) = VectorizeEngine.saveStandaloneVector(ctx, res.paths, res.width, res.height, format)
            _ui.update {
                it.copy(
                    isBusy = false,
                    vectorizePathCount = res.paths.size,
                    pendingSvgShareIntent = if (expRes.success) shareIntent else null,
                    svgSavedLabel = if (expRes.success) expRes.displayLocation else null,
                    snackbarMessage = if (expRes.success) "Saved ${expRes.displayLocation}" else (expRes.errorMessage ?: "${format.label} save failed")
                )
            }
        }
    }

    private fun effectiveLayerHeight(layer: CanvasLayer): Float {
        return if (layer is TextLayer) maxOf(layer.height, CanvasRenderer.measureTextLayerHeight(layer))
        else layer.height
    }

    fun alignSelectedRelative(horizontalFraction: Float?, verticalFraction: Float?, alignToMode: Int = 0, recordHistory: Boolean = true) {
        val cw = _project.value.canvasWidth.toFloat()
        val ch = _project.value.canvasHeight.toFloat()
        val layer = _project.value.selectedLayer ?: return
        val selAabb = if (layer is GroupLayer) {
            CanvasRenderer.computeGroupWorldAabb(layer, _project.value.layers)
        } else {
            CanvasRenderer.computeWorldTightAabb(layer)
        }
        val selOffX = selAabb.centerX() - layer.x
        val selOffY = selAabb.centerY() - layer.y
        val halfW = selAabb.width() / 2f
        val halfH = selAabb.height() / 2f

        val allTargets = _project.value.layers.filter { it.isVisible && !it.isLocked && it !is GroupLayer }
        val (minX, maxX, minY, maxY) = when (alignToMode) {
            1 -> { // Selection bounds
                if (allTargets.size < 2) listOf(0f, cw, 0f, ch)
                else {
                    val aabbs = allTargets.map { CanvasRenderer.computeWorldTightAabb(it) }
                    listOf(
                        aabbs.minOf { it.left },
                        aabbs.maxOf { it.right },
                        aabbs.minOf { it.top },
                        aabbs.maxOf { it.bottom }
                    )
                }
            }
            2 -> { // Key Object (first non-group visible unlocked layer or active if sole)
                val key = allTargets.firstOrNull { it.id != layer.id } ?: allTargets.firstOrNull() ?: layer
                val kb = CanvasRenderer.computeWorldTightAabb(key)
                listOf(kb.left, kb.right, kb.top, kb.bottom)
            }
            else -> listOf(0f, cw, 0f, ch) // Canvas
        }

        val targetX = horizontalFraction?.let { h ->
            val desiredCenterX = when {
                h < 0.25f -> minX + halfW
                h > 0.75f -> maxX - halfW
                else -> (minX + maxX) / 2f
            }
            desiredCenterX - selOffX
        }
        val targetY = verticalFraction?.let { v ->
            val desiredCenterY = when {
                v < 0.25f -> minY + halfH
                v > 0.75f -> maxY - halfH
                else -> (minY + maxY) / 2f
            }
            desiredCenterY - selOffY
        }
        updateSelectedLayerTransform(x = targetX, y = targetY, recordHistory = recordHistory)
    }

    /**
     * mode: 0=Distribute H Centers, 1=Distribute V Centers, 2=Distribute H Lefts, 3=Distribute H Rights,
     *       4=Distribute V Tops, 5=Distribute V Bottoms, 6=Distribute H Spacing, 7=Distribute V Spacing
     * alignToMode: 0=Canvas, 1=Selection, 2=Key Object
     * spacingGapPx: optional exact numeric spacing gap in document pixels for modes 6 & 7
     */
    fun distributeLayers(mode: Int, alignToMode: Int = 0, spacingGapPx: Float? = null, recordHistory: Boolean = true) {
        val proj = _project.value
        val targets = proj.layers.filter { it.isVisible && !it.isLocked && it !is GroupLayer }
        if (alignToMode != 0 && targets.size < 3) {
            showMessage("Select 3+ layers to distribute")
            return
        }
        if (targets.isEmpty()) {
            showMessage("Select 3+ layers to distribute")
            return
        }
        if (targets.size == 1 && alignToMode == 0) {
            val isHoriz = mode in listOf(0, 2, 3, 6)
            alignSelectedRelative(
                horizontalFraction = if (isHoriz) 0.5f else null,
                verticalFraction = if (!isHoriz) 0.5f else null,
                alignToMode = 0,
                recordHistory = recordHistory
            )
            return
        }
        val cw = proj.canvasWidth.toFloat()
        val ch = proj.canvasHeight.toFloat()

        val boundsMap = targets.associate { it.id to CanvasRenderer.computeWorldTightAabb(it) }
        fun aabbOf(l: CanvasLayer) = boundsMap[l.id] ?: CanvasRenderer.computeWorldTightAabb(l)
        fun offX(l: CanvasLayer) = aabbOf(l).centerX() - l.x
        fun offY(l: CanvasLayer) = aabbOf(l).centerY() - l.y

        val sorted = when (mode) {
            2 -> targets.sortedBy { aabbOf(it).left }
            3 -> targets.sortedBy { aabbOf(it).right }
            0, 6 -> targets.sortedBy { aabbOf(it).centerX() }
            4 -> targets.sortedBy { aabbOf(it).top }
            5 -> targets.sortedBy { aabbOf(it).bottom }
            else -> targets.sortedBy { aabbOf(it).centerY() }
        }
        val n = sorted.size
        val updates = HashMap<String, Pair<Float?, Float?>>()

        when (mode) {
            0 -> { // H Centers
                val startC = if (alignToMode == 0) aabbOf(sorted.first()).width() / 2f else aabbOf(sorted.first()).centerX()
                val endC = if (alignToMode == 0) (cw - aabbOf(sorted.last()).width() / 2f).coerceAtLeast(startC) else aabbOf(sorted.last()).centerX()
                val step = if (n > 1) (endC - startC) / (n - 1) else 0f
                sorted.forEachIndexed { idx, l -> updates[l.id] = (startC + step * idx - offX(l)) to null }
            }
            2 -> { // H Left Edges
                val startL = if (alignToMode == 0) 0f else aabbOf(sorted.first()).left
                val endL = if (alignToMode == 0) (cw - aabbOf(sorted.last()).width()).coerceAtLeast(startL) else aabbOf(sorted.last()).left
                val step = if (n > 1) (endL - startL) / (n - 1) else 0f
                sorted.forEachIndexed { idx, l ->
                    val b = aabbOf(l)
                    updates[l.id] = (startL + step * idx + b.width() / 2f - offX(l)) to null
                }
            }
            3 -> { // H Right Edges
                val startR = if (alignToMode == 0) aabbOf(sorted.first()).width() else aabbOf(sorted.first()).right
                val endR = if (alignToMode == 0) cw.coerceAtLeast(startR) else aabbOf(sorted.last()).right
                val step = if (n > 1) (endR - startR) / (n - 1) else 0f
                sorted.forEachIndexed { idx, l ->
                    val b = aabbOf(l)
                    updates[l.id] = (startR + step * idx - b.width() / 2f - offX(l)) to null
                }
            }
            1 -> { // V Centers
                val startC = if (alignToMode == 0) aabbOf(sorted.first()).height() / 2f else aabbOf(sorted.first()).centerY()
                val endC = if (alignToMode == 0) (ch - aabbOf(sorted.last()).height() / 2f).coerceAtLeast(startC) else aabbOf(sorted.last()).centerY()
                val step = if (n > 1) (endC - startC) / (n - 1) else 0f
                sorted.forEachIndexed { idx, l -> updates[l.id] = null to (startC + step * idx - offY(l)) }
            }
            4 -> { // V Top Edges
                val startT = if (alignToMode == 0) 0f else aabbOf(sorted.first()).top
                val endT = if (alignToMode == 0) (ch - aabbOf(sorted.last()).height()).coerceAtLeast(startT) else aabbOf(sorted.last()).top
                val step = if (n > 1) (endT - startT) / (n - 1) else 0f
                sorted.forEachIndexed { idx, l ->
                    val b = aabbOf(l)
                    updates[l.id] = null to (startT + step * idx + b.height() / 2f - offY(l))
                }
            }
            5 -> { // V Bottom Edges
                val startB = if (alignToMode == 0) aabbOf(sorted.first()).height() else aabbOf(sorted.first()).bottom
                val endB = if (alignToMode == 0) ch.coerceAtLeast(startB) else aabbOf(sorted.last()).bottom
                val step = if (n > 1) (endB - startB) / (n - 1) else 0f
                sorted.forEachIndexed { idx, l ->
                    val b = aabbOf(l)
                    updates[l.id] = null to (startB + step * idx - b.height() / 2f - offY(l))
                }
            }
            6 -> { // Distribute H Spacing (exact numeric gap or auto)
                val totalW = sorted.sumOf { aabbOf(it).width().toDouble() }.toFloat()
                if (spacingGapPx != null) {
                    val gap = spacingGapPx.coerceAtLeast(-500f)
                    val totalSpan = totalW + gap * (n - 1)
                    var cursor = if (alignToMode == 0) (cw - totalSpan) / 2f else aabbOf(sorted.first()).left
                    sorted.forEach { l ->
                        val w = aabbOf(l).width()
                        updates[l.id] = (cursor + w / 2f - offX(l)) to null
                        cursor += w + gap
                    }
                } else if (alignToMode == 0) {
                    val gap = (cw - totalW) / (n + 1)
                    var cursor = gap
                    sorted.forEach { l ->
                        val w = aabbOf(l).width()
                        updates[l.id] = (cursor + w / 2f - offX(l)) to null
                        cursor += w + gap
                    }
                } else {
                    val minL = aabbOf(sorted.first()).left
                    val maxR = aabbOf(sorted.last()).right
                    val gap = ((maxR - minL) - totalW) / (n - 1).coerceAtLeast(1)
                    var cursor = minL
                    sorted.forEach { l ->
                        val w = aabbOf(l).width()
                        updates[l.id] = (cursor + w / 2f - offX(l)) to null
                        cursor += w + gap
                    }
                }
            }
            7 -> { // Distribute V Spacing (exact numeric gap or auto)
                val totalH = sorted.sumOf { aabbOf(it).height().toDouble() }.toFloat()
                if (spacingGapPx != null) {
                    val gap = spacingGapPx.coerceAtLeast(-500f)
                    val totalSpan = totalH + gap * (n - 1)
                    var cursor = if (alignToMode == 0) (ch - totalSpan) / 2f else aabbOf(sorted.first()).top
                    sorted.forEach { l ->
                        val h = aabbOf(l).height()
                        updates[l.id] = null to (cursor + h / 2f - offY(l))
                        cursor += h + gap
                    }
                } else if (alignToMode == 0) {
                    val gap = (ch - totalH) / (n + 1)
                    var cursor = gap
                    sorted.forEach { l ->
                        val h = aabbOf(l).height()
                        updates[l.id] = null to (cursor + h / 2f - offY(l))
                        cursor += h + gap
                    }
                } else {
                    val minT = aabbOf(sorted.first()).top
                    val maxB = aabbOf(sorted.last()).bottom
                    val gap = ((maxB - minT) - totalH) / (n - 1).coerceAtLeast(1)
                    var cursor = minT
                    sorted.forEach { l ->
                        val h = aabbOf(l).height()
                        updates[l.id] = null to (cursor + h / 2f - offY(l))
                        cursor += h + gap
                    }
                }
            }
        }
        commitProjectChange(recordHistory = recordHistory) { cur ->
            cur.copy(
                layers = cur.layers.map { l ->
                    val u = updates[l.id] ?: return@map l
                    l.withTransform(x = u.first ?: l.x, y = u.second ?: l.y)
                }
            )
        }
    }


    private fun parseHexSafe(hex: String, fallback: Int): Int {
        return runCatching {
            val clean = hex.trim().let { if (it.startsWith("#")) it else "#$it" }
            android.graphics.Color.parseColor(clean)
        }.getOrDefault(fallback)
    }

    private fun appendAiChat(msg: AiChatMessage) {
        _ui.update { cur ->
            val updated = (cur.aiChatMessages + msg).takeLast(40)
            val title = updated.firstOrNull { it.isUser }?.text?.take(38)?.ifBlank { "Design Chat" } ?: "Design Chat"
            AiStudioEngine.saveChatSession(
                getApplication(),
                AiChatSession(id = cur.currentAiSessionId, title = title, messages = updated)
            )
            cur.copy(aiChatMessages = updated)
        }
    }

    fun startNewAiChat() {
        _ui.update { it.copy(aiChatMessages = emptyList(), currentAiSessionId = java.util.UUID.randomUUID().toString().take(8), aiStatusMessage = null, aiLiveSteps = emptyList(), aiTileProgressText = null) }
    }

    fun loadAiChatSession(session: AiChatSession) {
        _ui.update { it.copy(aiChatMessages = session.messages, currentAiSessionId = session.id, aiStatusMessage = null, aiLiveSteps = emptyList(), aiTileProgressText = null) }
    }

    private var activeAiJob: kotlinx.coroutines.Job? = null
    private var aiBatchSnapshot: ProjectState? = null

    fun beginAiBatch() {
        if (aiBatchSnapshot == null) aiBatchSnapshot = _project.value
    }

    fun commitAiBatch(finalState: ProjectState) {
        val snap = aiBatchSnapshot ?: _project.value
        aiBatchSnapshot = null
        if (finalState != snap) {
            pushHistory(snap)
            _project.value = finalState
            syncUndoFlags()
        }
    }

    fun cancelAiBatch() {
        val snap = aiBatchSnapshot ?: return
        aiBatchSnapshot = null
        _project.value = snap
        syncUndoFlags()
    }

    fun cancelAiCommand() {
        activeAiJob?.cancel()
        activeAiJob = null
        cancelAiBatch()
        if (_ui.value.aiBusy) {
            appendAiChat(AiChatMessage(isUser = false, text = "Stopped.", isError = false))
            _ui.update { it.copy(aiBusy = false, aiStatusMessage = "Stopped", aiLiveSteps = emptyList(), aiTileProgressText = null) }
        }
    }

    fun applyAiLayoutBlueprint(planJson: String, attachments: List<AiReferenceAttachment> = emptyList()) {
        val ctx = getApplication<Application>()
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _ui.update { it.copy(aiBusy = true, aiStatusMessage = "Applying blueprint layout...") }
            beginAiBatch()
            try {
                val allFonts = _ui.value.userCustomFonts + _ui.value.bundledFonts
                val photoRefs = attachments.filter { it.tag == AiRefTag.PHOTO }
                val exec = AiToolExecutor.executePlanJson(
                    context = ctx,
                    initialProject = _project.value,
                    planJsonText = planJson,
                    installedFonts = allFonts,
                    photoRefs = photoRefs,
                    billingConfig = AiStudioEngine.loadConfig(ctx),
                    allowImageGeneration = false
                )
                val clean = AiToolExecutor.enforceLayoutGeometry(exec.state)
                commitAiBatch(clean)
                BitmapUtils.notifyAsyncUpdate()
                appendAiChat(
                    AiChatMessage(
                        isUser = false,
                        text = "Applied editable blueprint (${clean.layers.size} layers). Tap Undo once to revert.",
                        canUndoEdit = true,
                        actionType = "ai_design_edit"
                    )
                )
                _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, snackbarMessage = "Blueprint applied!") }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                cancelAiBatch()
                throw ce
            } catch (t: Throwable) {
                cancelAiBatch()
                _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, snackbarMessage = t.message ?: "Blueprint failed") }
            }
        }
    }

    private fun scaleAiBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val maxSide = maxOf(w, h)
        if (maxSide <= maxDim) return src.copy(Bitmap.Config.ARGB_8888, false)
        val s = maxDim.toFloat() / maxSide.toFloat()
        val tw = (w * s).toInt().coerceAtLeast(1)
        val th = (h * s).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, tw, th, true)
    }

    /**
     * Zero-Chip Plain-Text Universal Multilingual AI Agent Router:
     * Understands English, Malayalam (മലയാളം), Manglish, Urdu (اردو), Arabic, and Hindi.
     * - Routes REMOVE_TEXT, DECOMPOSE_EDITABLE, UPSCALE_4K, REMOVE_BG offline-first & reliably.
     * - Routes GENERATE_IMAGE / AI_IMAGE_EDIT / EDIT_CANVAS_LAYERS / CREATE_POSTER / CHAT cleanly.
     * - NEVER silently creates a blind 4-text-layer poster for non-poster commands!
     */
    fun runUniversalAiCommand(
        promptText: String,
        config: AiConfig,
        attachments: List<AiReferenceAttachment> = emptyList()
    ) {
        val ctx = getApplication<Application>()
        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isBlank() && attachments.isEmpty()) return

        val previewThumb: Bitmap? = attachments.firstOrNull()?.bitmap?.let { b ->
            runCatching { scaleAiBitmap(b, 320) }.getOrNull()
        }
        val userBubbleText = cleanPrompt.ifBlank { "Convert attached image into editable layers" }
        appendAiChat(AiChatMessage(isUser = true, text = userBubbleText, previewBitmap = previewThumb))

        val stSnapshot = _project.value
        val lang = AiUniversalRouter.detectUserScript(cleanPrompt)
            val hasCanvasImg = attachments.isNotEmpty() || stSnapshot.layers.any { it is ImageLayer }
            val hasCanvasTxt = stSnapshot.layers.any { it is TextLayer }
            val intent = if (cleanPrompt.isBlank() && attachments.isNotEmpty()) {
                AiUniversalIntent.DECOMPOSE_EDITABLE
            } else {
                AiUniversalRouter.detectIntent(
                    rawPrompt = cleanPrompt,
                    hasCanvasImage = hasCanvasImg,
                    hasCanvasText = hasCanvasTxt,
                    hasCanvasLayers = stSnapshot.layers.isNotEmpty()
                )
            }
            if (intent == AiUniversalIntent.EDIT_CANVAS_LAYERS) {
                val attachedBmp = attachments.firstOrNull { !it.bitmap.isRecycled }?.bitmap
                runAiDesignCommand(
                    prompt = cleanPrompt,
                    config = config,
                    attachedImage = attachedBmp,
                    fromSelectedLayer = false,
                    appendUserBubble = false
                )
                return
            }
            if (intent == AiUniversalIntent.DECOMPOSE_EDITABLE &&
                config.provider != AiProvider.LOCAL &&
                config.provider != AiProvider.POLLINATIONS &&
                GitHubAutoUpdater.isNetworkAvailable(ctx) &&
                AiStudioEngine.hasVisionCloudKey(ctx, config) &&
                (attachments.any { !it.bitmap.isRecycled } || stSnapshot.layers.any { it is ImageLayer } || stSnapshot.background is CanvasBackground.Image)
            ) {
                val attachedBmp = attachments.firstOrNull { !it.bitmap.isRecycled }?.bitmap
                runAiDesignCommand(
                    prompt = cleanPrompt.ifBlank { "Convert attached poster into 100% editable separate layers" },
                    config = config,
                    attachedImage = attachedBmp,
                    fromSelectedLayer = stSnapshot.selectedLayer is ImageLayer,
                    appendUserBubble = false
                )
                return
            }

        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _ui.update {
                it.copy(
                    aiBusy = true,
                    aiStatusMessage = "Understanding request...",
                    aiLiveSteps = emptyList(),
                    aiTileProgressText = null
                )
            }
            val t0 = System.currentTimeMillis()

            fun elapsedStr(): String =
                String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000f)

            fun pickTargetImageLayer(st: ProjectState): ImageLayer? =
                (st.selectedLayer as? ImageLayer)
                    ?: (st.layers.lastOrNull { it is ImageLayer && it.isVisible } as? ImageLayer)
                    ?: (st.layers.lastOrNull { it is ImageLayer } as? ImageLayer)

            suspend fun loadSourceBitmap(st: ProjectState, maxEdge: Int = 1440): Pair<Bitmap?, ImageLayer?> {
                val attached = attachments.firstOrNull { !it.bitmap.isRecycled }?.bitmap
                val imgLayer = pickTargetImageLayer(st)
                val bmp = when {
                    attached != null && st.selectedLayer !is ImageLayer -> attached
                    imgLayer != null -> withContext(Dispatchers.IO) {
                        BitmapUtils.getCachedBitmap(imgLayer.imagePath, maxEdge, allowSyncDecode = true)
                    }
                    attached != null -> attached
                    else -> null
                }
                return bmp to imgLayer
            }

            try {
                when (intent) {
                    AiUniversalIntent.REMOVE_TEXT -> {
                        val st = _project.value
                        val editableTextLayers = st.layers.filterIsInstance<TextLayer>()
                        val attachedBmp = attachments.firstOrNull { !it.bitmap.isRecycled }?.bitmap
                        val selectedImg = st.selectedLayer as? ImageLayer
                        val anyImg = pickTargetImageLayer(st)

                        // If user has editable TextLayers and didn't target a baked image explicitly, delete TextLayers cleanly
                        if (editableTextLayers.isNotEmpty() && selectedImg == null && attachedBmp == null) {
                            beginAiBatch()
                            val kept = st.layers.filterNot { it is TextLayer }
                            val nextSel = kept.lastOrNull()?.id
                            commitAiBatch(st.copy(layers = kept, selectedLayerId = nextSel))
                            val msg = when (lang) {
                                UserScriptLang.MALAYALAM -> "${editableTextLayers.size} എഡിറ്റബിൾ ടെക്സ്റ്റ് ലെയറുകൾ നീക്കം ചെയ്തു."
                                UserScriptLang.URDU -> "${editableTextLayers.size} ٹیکسٹ لیئرز ہٹا دی گئیں۔"
                                else -> "Removed ${editableTextLayers.size} editable Text layer(s) cleanly."
                            }
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = msg,
                                    steps = listOf(AiChatStep("Removed ${editableTextLayers.size} text layer(s)", elapsedStr(), done = true)),
                                    canUndoEdit = true,
                                    actionType = "ai_design_edit",
                                    telemetryBadge = "Executed by: On-Device Layer Engine (Local Offline)"
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        val (srcBmp, targetLayer) = loadSourceBitmap(st, maxEdge = 1440)
                        if (srcBmp == null || srcBmp.isRecycled) {
                            val hint = "No text layers or image layer found on canvas to erase text from."
                            appendAiChat(AiChatMessage(isUser = false, text = hint, isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        _ui.update { it.copy(aiStatusMessage = "Detecting & erasing baked text offline...") }
                        val rmRes = AiUniversalRouter.removeBakedTextOffline(ctx, srcBmp, config.effortLevel)
                        val rmData = rmRes.getOrNull()
                        if (rmData == null || rmData.cleanedBitmap.isRecycled) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = rmRes.exceptionOrNull()?.message ?: "Offline text removal failed",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        if (rmData.detectedRegions == 0) {
                            if (!rmData.cleanedBitmap.isRecycled) rmData.cleanedBitmap.recycle()
                            if (editableTextLayers.isNotEmpty()) {
                                beginAiBatch()
                                val kept = st.layers.filterNot { it is TextLayer }
                                commitAiBatch(st.copy(layers = kept, selectedLayerId = kept.lastOrNull()?.id))
                                appendAiChat(
                                    AiChatMessage(
                                        isUser = false,
                                        text = "Removed ${editableTextLayers.size} editable Text layer(s). No additional baked text detected on image.",
                                        canUndoEdit = true,
                                        actionType = "ai_design_edit",
                                        telemetryBadge = "Executed by: Tesseract OCR + Layer Engine (Local Offline)"
                                    )
                                )
                            } else {
                                appendAiChat(
                                    AiChatMessage(
                                        isUser = false,
                                        text = "No text layers or baked text blocks were detected on this image.",
                                        telemetryBadge = "Executed by: Tesseract OCR (mal+eng+ara) (Local Offline)"
                                    )
                                )
                            }
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        val savedPath = withContext(Dispatchers.IO) {
                            BitmapUtils.saveBitmapAsProjectAsset(ctx, rmData.cleanedBitmap)
                        }
                        val thumb = scaleAiBitmap(rmData.cleanedBitmap, 360)
                        if (!rmData.cleanedBitmap.isRecycled) rmData.cleanedBitmap.recycle()
                        if (savedPath == null) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Failed to save cleaned bitmap.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        beginAiBatch()
                        val cur = _project.value
                        val mutable = cur.layers.filterNot { it is TextLayer && selectedImg == null }.toMutableList()
                        val cleanLayer: ImageLayer
                        if (targetLayer != null && attachedBmp == null) {
                            val idx = mutable.indexOfFirst { it.id == targetLayer.id }
                            cleanLayer = targetLayer.copy(
                                id = java.util.UUID.randomUUID().toString(),
                                name = "${targetLayer.name} (Text Removed)",
                                imagePath = savedPath,
                                isVisible = true
                            )
                            if (idx >= 0) {
                                mutable[idx] = targetLayer.copy(isVisible = false)
                                mutable.add(idx + 1, cleanLayer)
                            } else {
                                mutable.add(cleanLayer)
                            }
                        } else {
                            cleanLayer = ImageLayer(
                                name = "Text Removed Image",
                                x = cur.canvasWidth * 0.5f,
                                y = cur.canvasHeight * 0.5f,
                                width = cur.canvasWidth * 0.9f,
                                height = cur.canvasHeight * 0.9f,
                                imagePath = savedPath
                            )
                            mutable.add(cleanLayer)
                        }
                        commitAiBatch(cur.copy(layers = mutable, selectedLayerId = cleanLayer.id))
                        BitmapUtils.notifyAsyncUpdate()

                        val okMsg = when (lang) {
                            UserScriptLang.MALAYALAM -> "ഇമേജിൽ നിന്ന് ${rmData.detectedRegions} ടെക്സ്റ്റ് ഭാഗങ്ങൾ ക്ലീനായി നീക്കം ചെയ്തു."
                            UserScriptLang.URDU -> "تصویر سے ${rmData.detectedRegions} ٹیکسٹ حصے صاف کر کے ہٹا دیے گئے۔"
                            else -> "Cleanly erased ${rmData.detectedRegions} text region(s) offline while preserving background artwork (original safely preserved)."
                        }
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = okMsg,
                                steps = listOf(AiChatStep("OCR + OpenCV Text Erase (${rmData.detectedRegions} regions)", elapsedStr(), done = true)),
                                previewBitmap = thumb,
                                canUndoEdit = true,
                                actionType = "ai_design_edit",
                                telemetryBadge = "Executed by: Tesseract OCR + OpenCV Inpaint (Local Offline)"
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                    }

                    AiUniversalIntent.DECOMPOSE_EDITABLE -> {
                        val st = _project.value
                        val attachedBmp = attachments.firstOrNull { !it.bitmap.isRecycled }?.bitmap
                        var decomposeTargetLayer: ImageLayer? = if (attachedBmp == null) pickTargetImageLayer(st) else null
                        var canvasCompositeBmp: Bitmap? = null
                        val srcBmp: Bitmap? = when {
                            attachedBmp != null -> attachedBmp
                            decomposeTargetLayer != null -> withContext(Dispatchers.IO) {
                                BitmapUtils.getCachedBitmap(decomposeTargetLayer!!.imagePath, 1440, allowSyncDecode = true)
                            }
                            st.layers.isNotEmpty() -> withContext(Dispatchers.Default) {
                                val w = st.canvasWidth.coerceIn(256, 1280)
                                val h = ((w.toFloat() * st.canvasHeight) / st.canvasWidth.coerceAtLeast(1)).roundToInt().coerceIn(256, 1280)
                                val snap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                val c = android.graphics.Canvas(snap)
                                c.scale(w.toFloat() / st.canvasWidth.coerceAtLeast(1), h.toFloat() / st.canvasHeight.coerceAtLeast(1))
                                CanvasRenderer.renderProject(c, st, maxOf(w, h), synchronous = true)
                                canvasCompositeBmp = snap
                                snap
                            }
                            else -> null
                        }
                        if (srcBmp == null || srcBmp.isRecycled) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = "Select an Image Layer on canvas or attach a poster/image with + to convert into editable layers.",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        _ui.update { it.copy(aiStatusMessage = "Decomposing poster into full editable layers...") }
                        var targetW = st.canvasWidth
                        var targetH = st.canvasHeight
                        if (decomposeTargetLayer == null && attachedBmp != null && srcBmp.width > 0 && srcBmp.height > 0) {
                            val sc = 1280f / maxOf(srcBmp.width, srcBmp.height).toFloat()
                            targetW = (srcBmp.width * sc).roundToInt().coerceIn(360, 1440)
                            targetH = (srcBmp.height * sc).roundToInt().coerceIn(360, 1440)
                        }
                        val frameW = if (decomposeTargetLayer != null) {
                            (decomposeTargetLayer!!.width * kotlin.math.abs(decomposeTargetLayer!!.scaleX)).coerceAtLeast(32f)
                        } else targetW.toFloat()
                        val frameH = if (decomposeTargetLayer != null) {
                            (decomposeTargetLayer!!.height * kotlin.math.abs(decomposeTargetLayer!!.scaleY)).coerceAtLeast(32f)
                        } else targetH.toFloat()
                        val frameCx = decomposeTargetLayer?.x ?: (targetW * 0.5f)
                        val frameCy = decomposeTargetLayer?.y ?: (targetH * 0.5f)
                        val frameRot = decomposeTargetLayer?.rotation ?: 0f

                        val decompRes = AiUniversalRouter.decomposeImageOfflineFirst(
                            context = ctx,
                            source = srcBmp,
                            canvasW = frameW.roundToInt(),
                            canvasH = frameH.roundToInt(),
                            effortLevel = config.effortLevel,
                            lang = lang
                        )
                        if (canvasCompositeBmp != null && !canvasCompositeBmp!!.isRecycled) canvasCompositeBmp!!.recycle()
                        val data = decompRes.getOrNull()
                        if (data == null) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = decompRes.exceptionOrNull()?.message ?: "Image decomposition failed.",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        val bgPath = withContext(Dispatchers.IO) {
                            BitmapUtils.saveBitmapAsProjectAsset(ctx, data.cleanBackground)
                        }
                        val subjPath = data.subjectCutout?.let { sb ->
                            withContext(Dispatchers.IO) { BitmapUtils.saveBitmapAsProjectAsset(ctx, sb) }
                        }
                        val savedGraphics = withContext(Dispatchers.IO) {
                            data.graphicElements.mapNotNull { g ->
                                val gp = BitmapUtils.saveBitmapAsProjectAsset(ctx, g.bitmap)
                                if (!g.bitmap.isRecycled) g.bitmap.recycle()
                                if (gp != null) Triple(g.name, gp, g.rectNorm) else null
                            }
                        }
                        val previewThumbDecomp = scaleAiBitmap(data.cleanBackground, 360)
                        if (!data.cleanBackground.isRecycled) data.cleanBackground.recycle()
                        data.subjectCutout?.let { if (!it.isRecycled) it.recycle() }

                        beginAiBatch()
                        val cur = _project.value
                        val list = cur.layers.toMutableList()
                        val added = ArrayList<CanvasLayer>()
                        var nextSelId = cur.selectedLayerId

                        fun mapPt(nx: Float, ny: Float): Pair<Float, Float> {
                            val lx = (nx - 0.5f) * frameW
                            val ly = (ny - 0.5f) * frameH
                            return if (kotlin.math.abs(frameRot) > 0.01f) {
                                val rad = Math.toRadians(frameRot.toDouble())
                                val c = kotlin.math.cos(rad).toFloat()
                                val s = kotlin.math.sin(rad).toFloat()
                                (frameCx + lx * c - ly * s) to (frameCy + lx * s + ly * c)
                            } else {
                                (frameCx + lx) to (frameCy + ly)
                            }
                        }

                        if (bgPath != null) {
                            val bgLayer = ImageLayer(
                                name = "Clean Background",
                                x = frameCx,
                                y = frameCy,
                                width = frameW,
                                height = frameH,
                                rotation = frameRot,
                                opacity = decomposeTargetLayer?.opacity ?: 1f,
                                parentGroupId = decomposeTargetLayer?.parentGroupId,
                                imagePath = bgPath
                            )
                            added.add(bgLayer)
                            nextSelId = bgLayer.id
                        }
                        data.shapes.forEach { act ->
                            val sType = runCatching { ShapeType.valueOf(act.shapeType.uppercase()) }.getOrDefault(ShapeType.RECTANGLE)
                            val (wx, wy) = mapPt(act.xNorm.coerceIn(0f, 1f), act.yNorm.coerceIn(0f, 1f))
                            val fillCol = parseHexSafe(act.hexColor, 0xFF2680EB.toInt())
                            val fillGrad = act.gradientHexEnd?.let { gEnd ->
                                GradientConfig(
                                    startColor = fillCol,
                                    endColor = parseHexSafe(gEnd, fillCol),
                                    type = GradientType.LINEAR,
                                    angleDegrees = act.gradientAngle
                                )
                            }
                            added.add(
                                ShapeLayer(
                                    name = sType.displayName,
                                    x = wx,
                                    y = wy,
                                    width = (act.widthNorm.coerceIn(0.03f, 1.2f) * frameW),
                                    height = (act.heightNorm.coerceIn(0.02f, 1.2f) * frameH),
                                    rotation = act.rotation + frameRot,
                                    opacity = (act.opacity * (decomposeTargetLayer?.opacity ?: 1f)).coerceIn(0.05f, 1f),
                                    parentGroupId = decomposeTargetLayer?.parentGroupId,
                                    shapeType = sType,
                                    fillColor = fillCol,
                                    fillGradient = fillGrad,
                                    cornerRadius = act.cornerRadius.coerceIn(0f, 200f)
                                )
                            )
                        }
                        savedGraphics.forEach { (gName, gPath, gRect) ->
                            val (gx, gy) = mapPt(gRect.centerX(), gRect.centerY())
                            val gLayer = ImageLayer(
                                name = gName,
                                x = gx,
                                y = gy,
                                width = (gRect.width() * frameW).coerceAtLeast(24f),
                                height = (gRect.height() * frameH).coerceAtLeast(24f),
                                rotation = frameRot,
                                opacity = decomposeTargetLayer?.opacity ?: 1f,
                                parentGroupId = decomposeTargetLayer?.parentGroupId,
                                imagePath = gPath
                            )
                            added.add(gLayer)
                            nextSelId = gLayer.id
                        }
                        if (subjPath != null && data.subjectRectNorm != null) {
                            val r = data.subjectRectNorm
                            val (sx, sy) = mapPt(r.centerX(), r.centerY())
                            val subjLayer = ImageLayer(
                                name = "Subject Cutout",
                                x = sx,
                                y = sy,
                                width = (r.width() * frameW).coerceAtLeast(24f),
                                height = (r.height() * frameH).coerceAtLeast(24f),
                                rotation = frameRot,
                                opacity = decomposeTargetLayer?.opacity ?: 1f,
                                parentGroupId = decomposeTargetLayer?.parentGroupId,
                                imagePath = subjPath
                            )
                            added.add(subjLayer)
                            nextSelId = subjLayer.id
                        }
                        data.texts.forEach { act ->
                            val align = when (act.alignment.uppercase()) {
                                "LEFT" -> TextAlignMode.LEFT
                                "RIGHT" -> TextAlignMode.RIGHT
                                else -> TextAlignMode.CENTER
                            }
                            val (wx, wy) = mapPt(act.xNorm.coerceIn(0.04f, 0.96f), act.yNorm.coerceIn(0.04f, 0.96f))
                            val fillCol = parseHexSafe(act.hexColor, 0xFFFFFFFF.toInt())
                            val gradCfg = act.gradientHexEnd?.let { gEnd ->
                                GradientConfig(
                                    startColor = fillCol,
                                    endColor = parseHexSafe(gEnd, fillCol),
                                    type = GradientType.LINEAR,
                                    angleDegrees = 90f
                                )
                            }
                            val strokeCfg = if (!act.strokeHex.isNullOrBlank() && act.strokeWidth > 0.4f) {
                                StrokeConfig(enabled = true, color = parseHexSafe(act.strokeHex, 0xFF000000.toInt()), width = act.strokeWidth.coerceIn(1f, 36f))
                            } else StrokeConfig()
                            val draft = TextLayer(
                                name = act.text.lineSequence().firstOrNull()?.take(20) ?: "Extracted Text",
                                x = wx,
                                y = wy,
                                width = (act.widthNorm.coerceIn(0.14f, 0.96f) * frameW),
                                height = 140f,
                                rotation = act.rotation + frameRot,
                                opacity = decomposeTargetLayer?.opacity ?: 1f,
                                parentGroupId = decomposeTargetLayer?.parentGroupId,
                                text = act.text,
                                fontKey = matchAiFontKey(act.text, act.fontFamilyHint, act.isBold, act.isItalic, act.weightHint),
                                fontSize = act.fontSize.coerceIn(14f, 320f),
                                color = fillCol,
                                gradient = gradCfg,
                                isBold = act.isBold,
                                isItalic = act.isItalic,
                                fontWeight = act.weightHint,
                                letterSpacing = act.letterSpacing,
                                alignment = align,
                                lineSpacing = act.lineSpacing.coerceIn(0.75f, 2.4f),
                                stroke = strokeCfg,
                                shadow = if (act.shadowEnabled) ShadowConfig(enabled = true, blurRadius = 8f, offsetX = 0f, offsetY = 3f, color = parseHexSafe(act.shadowHex, 0xAA000000.toInt())) else ShadowConfig()
                            )
                            val measured = draft.copy(height = CanvasRenderer.measureTextLayerHeight(draft))
                            added.add(measured)
                            nextSelId = measured.id
                        }

                        val nextCanvasW = if (decomposeTargetLayer == null && attachedBmp != null) targetW else cur.canvasWidth
                        val nextCanvasH = if (decomposeTargetLayer == null && attachedBmp != null) targetH else cur.canvasHeight
                        if (decomposeTargetLayer != null) {
                            val idx = list.indexOfFirst { it.id == decomposeTargetLayer!!.id }
                            if (idx >= 0) {
                                list[idx] = decomposeTargetLayer!!.copy(isVisible = false)
                                list.addAll(idx + 1, added)
                            } else {
                                list.addAll(added)
                            }
                        } else {
                            list.addAll(added)
                        }
                        commitAiBatch(
                            cur.copy(
                                canvasWidth = nextCanvasW,
                                canvasHeight = nextCanvasH,
                                layers = list,
                                selectedLayerId = nextSelId
                            )
                        )
                        BitmapUtils.notifyAsyncUpdate()
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = data.summaryMessage,
                                steps = listOf(AiChatStep("OCR + Subject Cutout + BG Inpaint (${added.size} layers)", elapsedStr(), done = true)),
                                previewBitmap = previewThumbDecomp,
                                canUndoEdit = true,
                                actionType = "ai_design_edit",
                                telemetryBadge = "Executed by: Tesseract OCR + BestQualityEngineSelector (Local Offline)"
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                    }

                    AiUniversalIntent.UPSCALE_4K -> {
                        val (srcBmp, targetLayer) = loadSourceBitmap(_project.value, maxEdge = 2048)
                        if (srcBmp == null || srcBmp.isRecycled) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Select an Image Layer on canvas or attach an image to upscale to 4K.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiTileProgressText = null) }
                            return@launch
                        }
                        val upRes = AiUpscaler.upscaleTiled4K(
                            context = ctx,
                            source = srcBmp,
                            targetLongEdge = 3840
                        ) { prog ->
                            _ui.update {
                                it.copy(
                                    aiStatusMessage = prog.statusText,
                                    aiTileProgressText = "${(prog.progress * 100f).toInt()}% (${prog.currentTile}/${prog.totalTiles} tiles)"
                                )
                            }
                        }
                        val data = upRes.getOrNull()
                        if (data == null || data.bitmap.isRecycled) {
                            appendAiChat(AiChatMessage(isUser = false, text = upRes.exceptionOrNull()?.message ?: "4K Upscale failed", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiTileProgressText = null) }
                            return@launch
                        }
                        val outPath = withContext(Dispatchers.IO) {
                            val dir = java.io.File(ctx.filesDir, "ai_upscale").apply { mkdirs() }
                            val f = java.io.File(dir, "upscale_4k_${System.currentTimeMillis()}.png")
                            f.outputStream().use { data.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                            f.absolutePath
                        }
                        val thumb = scaleAiBitmap(data.bitmap, 420)
                        val outSizeLabel = "${data.bitmap.width}×${data.bitmap.height}"
                        if (!data.bitmap.isRecycled) data.bitmap.recycle()
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = "4K Upscale Ready ($outSizeLabel) • ${data.note}",
                                steps = listOf(AiChatStep("Tiled 4K Upscale (${data.totalTiles} tiles)", elapsedStr(), done = true)),
                                previewBitmap = thumb,
                                actionType = "upscale_4k",
                                actionBitmapPath = outPath,
                                actionTargetLayerId = targetLayer?.id,
                                telemetryBadge = AiExecutionTelemetry(
                                    fulfilledBy = if (data.usedRealEsrganWeights) "Real-ESRGAN x4plus (Local)" else "On-Device Tiled 4K",
                                    modelUsed = if (data.usedRealEsrganWeights) "realesrgan-x4plus-int8" else "opencv-lanczos-4k",
                                    billingMode = AiBillingMode.FREE
                                ).formatBadge()
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiTileProgressText = null) }
                    }

                    AiUniversalIntent.REMOVE_BG -> {
                        val (srcBmp, targetLayer) = loadSourceBitmap(_project.value, maxEdge = 1440)
                        if (srcBmp == null || srcBmp.isRecycled) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Select an Image Layer on canvas or attach an image to remove background.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        _ui.update { it.copy(aiStatusMessage = "Removing background (best quality engine)...") }
                        val bgRes = BestQualityEngineSelector.removeBackgroundBestQuality(
                            context = ctx,
                            source = srcBmp,
                            config = config,
                            mode = AiCutoutMode.AUTO_SUBJECT,
                            edgeRefine = 3,
                            preferCloudIfConfigured = config.bgApiKey.isNotBlank()
                        )
                        val cut = bgRes.getOrNull()
                        if (cut == null || cut.bitmap.isRecycled) {
                            appendAiChat(AiChatMessage(isUser = false, text = bgRes.exceptionOrNull()?.message ?: "Background removal failed.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        val savedPath = withContext(Dispatchers.IO) { BitmapUtils.saveBitmapAsProjectAsset(ctx, cut.bitmap) }
                        val thumb = scaleAiBitmap(cut.bitmap, 360)
                        if (!cut.bitmap.isRecycled) cut.bitmap.recycle()
                        if (savedPath == null) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Failed to save transparent cutout.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        beginAiBatch()
                        val cur = _project.value
                        val mutable = cur.layers.toMutableList()
                        val newLayer: ImageLayer
                        if (targetLayer != null && attachments.isEmpty()) {
                            val idx = mutable.indexOfFirst { it.id == targetLayer.id }
                            newLayer = targetLayer.copy(
                                id = java.util.UUID.randomUUID().toString(),
                                name = "${targetLayer.name} (Cutout)",
                                imagePath = savedPath,
                                isVisible = true
                            )
                            if (idx >= 0) {
                                mutable[idx] = targetLayer.copy(isVisible = false)
                                mutable.add(idx + 1, newLayer)
                            } else {
                                mutable.add(newLayer)
                            }
                        } else {
                            newLayer = ImageLayer(
                                name = "Subject Cutout",
                                x = cur.canvasWidth * 0.5f,
                                y = cur.canvasHeight * 0.5f,
                                width = cur.canvasWidth * 0.85f,
                                height = cur.canvasHeight * 0.85f,
                                imagePath = savedPath
                            )
                            mutable.add(newLayer)
                        }
                        commitAiBatch(cur.copy(layers = mutable, selectedLayerId = newLayer.id))
                        BitmapUtils.notifyAsyncUpdate()
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = "Removed background cleanly (${cut.engineLabel}). Original layer preserved hidden.",
                                steps = listOf(AiChatStep("Remove BG (${cut.engineLabel})", elapsedStr(), done = true)),
                                previewBitmap = thumb,
                                canUndoEdit = true,
                                actionType = "ai_design_edit",
                                telemetryBadge = "Executed by: ${cut.engineLabel}"
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                    }

                    AiUniversalIntent.GENERATE_IMAGE -> {
                        val effProv = config.imageProvider.takeIf { it != AiProvider.AUTO } ?: config.provider
                        val effMdl = config.imageModel.ifBlank { config.model }
                        if (!AiRouter.isProviderAllowedInMode(effProv, effMdl, config.billingMode) && effProv != AiProvider.AUTO) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = "$effMdl (${effProv.displayName}) is a Paid model. Switch to Paid mode or choose a Free image model.",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        val lowP = cleanPrompt.lowercase(java.util.Locale.US)
                        val detectedRatio = when {
                            "9:16" in lowP || "story" in lowP || "reel" in lowP -> "9:16"
                            "16:9" in lowP || "youtube" in lowP || "thumbnail" in lowP -> "16:9"
                            "1:1" in lowP || "square" in lowP -> "1:1"
                            "4:5" in lowP || "portrait" in lowP -> "4:5"
                            else -> null
                        }
                        val st = _project.value
                        val cw = st.canvasWidth.toFloat()
                        val ch = st.canvasHeight.toFloat()
                        val tierCap = DeviceTierManager.maxEffectEdgePx.coerceIn(768, 1280)
                        val (reqW, reqH) = when (detectedRatio) {
                            "1:1" -> tierCap to tierCap
                            "4:5" -> (tierCap * 0.8f).toInt() to tierCap
                            "9:16" -> (tierCap * 9f / 16f).toInt() to tierCap
                            "16:9" -> tierCap to (tierCap * 9f / 16f).toInt()
                            else -> {
                                val r = cw / ch.coerceAtLeast(1f)
                                if (r >= 1f) tierCap to (tierCap / r).toInt().coerceAtLeast(512)
                                else (tierCap * r).toInt().coerceAtLeast(512) to tierCap
                            }
                        }
                        _ui.update { it.copy(aiStatusMessage = "Generating image...") }
                        val res = AiStudioEngine.generateAiImageDetailed(
                            config = config,
                            prompt = cleanPrompt,
                            targetW = reqW,
                            targetH = reqH,
                            context = ctx,
                            aspectRatio = detectedRatio
                        )
                        val imgData = res.getOrNull()
                        if (imgData == null || imgData.bitmap.isRecycled) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = res.exceptionOrNull()?.message ?: "Image generation failed.",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        val savedPath = withContext(Dispatchers.IO) {
                            val capped = scaleAiBitmap(imgData.bitmap, tierCap)
                            val p = BitmapUtils.saveBitmapAsProjectAsset(ctx, capped)
                            if (capped !== imgData.bitmap && !capped.isRecycled) capped.recycle()
                            p
                        }
                        val thumb = scaleAiBitmap(imgData.bitmap, 360)
                        if (!imgData.bitmap.isRecycled) imgData.bitmap.recycle()
                        if (savedPath == null) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Could not save generated bitmap.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        val scaleFit = minOf((cw * 0.85f) / reqW.coerceAtLeast(1), (ch * 0.85f) / reqH.coerceAtLeast(1))
                        val added = ImageLayer(
                            name = "AI Image",
                            x = cw * 0.5f,
                            y = ch * 0.5f,
                            width = reqW * scaleFit,
                            height = reqH * scaleFit,
                            imagePath = savedPath
                        )
                        beginAiBatch()
                        commitAiBatch(st.copy(layers = st.layers + added, selectedLayerId = added.id))
                        BitmapUtils.notifyAsyncUpdate()
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = "Generated image layer added to canvas.",
                                steps = listOf(AiChatStep("Generated image", elapsedStr(), done = true)),
                                previewBitmap = thumb,
                                canUndoEdit = true,
                                actionType = "ai_design_edit",
                                telemetryBadge = AiExecutionTelemetry(
                                    fulfilledBy = imgData.fulfilledProvider.displayName,
                                    modelUsed = imgData.modelUsed,
                                    billingMode = config.billingMode
                                ).formatBadge()
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                    }

                    AiUniversalIntent.AI_IMAGE_EDIT -> {
                        val (srcBmp, targetLayer) = loadSourceBitmap(_project.value, maxEdge = 1440)
                        if (srcBmp == null || srcBmp.isRecycled) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Select an Image Layer on canvas or attach an image to edit.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        _ui.update { it.copy(aiStatusMessage = "Editing image...") }
                        val editRes = AiStudioEngine.editAiImageDetailed(ctx, config, srcBmp, cleanPrompt)
                        val detailed = editRes.getOrNull()
                        if (detailed == null || detailed.bitmap.isRecycled) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = editRes.exceptionOrNull()?.message ?: "Image edit failed.",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        val savedPath = withContext(Dispatchers.IO) { BitmapUtils.saveBitmapAsProjectAsset(ctx, detailed.bitmap) }
                        val thumb = scaleAiBitmap(detailed.bitmap, 360)
                        if (!detailed.bitmap.isRecycled) detailed.bitmap.recycle()
                        if (savedPath == null) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Failed to save edited bitmap.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        beginAiBatch()
                        val cur = _project.value
                        val mutable = cur.layers.toMutableList()
                        val editedLayer = if (targetLayer != null) {
                            val idx = mutable.indexOfFirst { it.id == targetLayer.id }
                            val created = targetLayer.copy(
                                id = java.util.UUID.randomUUID().toString(),
                                name = "${targetLayer.name} (Edited)",
                                imagePath = savedPath,
                                isVisible = true
                            )
                            if (idx >= 0) {
                                mutable[idx] = targetLayer.copy(isVisible = false)
                                mutable.add(idx + 1, created)
                            } else {
                                mutable.add(created)
                            }
                            created
                        } else {
                            ImageLayer(
                                name = "AI Edited Layer",
                                x = cur.canvasWidth * 0.5f,
                                y = cur.canvasHeight * 0.5f,
                                width = cur.canvasWidth * 0.85f,
                                height = cur.canvasHeight * 0.85f,
                                imagePath = savedPath
                            ).also { mutable.add(it) }
                        }
                        commitAiBatch(cur.copy(layers = mutable, selectedLayerId = editedLayer.id))
                        BitmapUtils.notifyAsyncUpdate()
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = "Edited layer created non-destructively (original preserved hidden).",
                                steps = listOf(AiChatStep("AI Image Edit", elapsedStr(), done = true)),
                                previewBitmap = thumb,
                                canUndoEdit = true,
                                actionType = "ai_design_edit",
                                telemetryBadge = AiExecutionTelemetry(
                                    fulfilledBy = detailed.fulfilledProvider.displayName,
                                    modelUsed = detailed.modelUsed,
                                    billingMode = config.billingMode
                                ).formatBadge()
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                    }

                    AiUniversalIntent.CREATE_POSTER -> {
                        if (!AiRouter.isProviderAllowedInMode(config.provider, config.model, config.billingMode) && config.provider != AiProvider.AUTO) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = "${config.provider.displayName} is a Paid model. Switch to Paid mode or choose a Free / Local model.",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        beginAiBatch()
                        val installedFonts = _ui.value.userCustomFonts + _ui.value.bundledFonts
                        val activeBrand = withContext(Dispatchers.IO) {
                            BrandKitManager.getActiveProfile(ctx).takeIf { it.injectIntoAi }
                        }
                        val wantThree = "3 layout" in cleanPrompt.lowercase(java.util.Locale.US) || "variations" in cleanPrompt.lowercase(java.util.Locale.US)
                        val runRes = AiDesignAgent.runEditablePosterAgent(
                            context = ctx,
                            prompt = cleanPrompt,
                            config = config,
                            initialProject = _project.value,
                            installedFonts = installedFonts,
                            attachments = attachments.take(6),
                            brandKit = activeBrand,
                            generateThreeLayouts = wantThree,
                            onChecklistUpdate = { liveSteps, statusTxt ->
                                _ui.update { it.copy(aiLiveSteps = liveSteps, aiStatusMessage = statusTxt) }
                            }
                        )
                        if (!runRes.success) {
                            cancelAiBatch()
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = runRes.errorMessage ?: runRes.replyText,
                                    isError = true,
                                    telemetryBadge = runRes.telemetry.formatBadge()
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiLiveSteps = emptyList()) }
                            return@launch
                        }
                        commitAiBatch(runRes.projectState)
                        BitmapUtils.notifyAsyncUpdate()
                        val optJson = if (runRes.layoutOptions.isNotEmpty()) {
                            org.json.JSONArray().apply {
                                runRes.layoutOptions.forEach { opt ->
                                    put(
                                        org.json.JSONObject().apply {
                                            put("id", opt.id)
                                            put("title", opt.title)
                                            put("subtitle", opt.subtitle)
                                            put("planJson", opt.planJson)
                                        }
                                    )
                                }
                            }.toString()
                        } else null
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = runRes.replyText,
                                steps = runRes.steps,
                                previewBitmap = runRes.previewBitmap,
                                actionType = "ai_design_edit",
                                canUndoEdit = true,
                                telemetryBadge = runRes.telemetry.formatBadge(),
                                layoutOptionsJson = optJson
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiLiveSteps = emptyList()) }
                    }

                    AiUniversalIntent.EDIT_CANVAS_LAYERS -> Unit

                    AiUniversalIntent.CHAT -> {
                        val st = _project.value
                        val attachedB64 = attachments.firstOrNull { !it.bitmap.isRecycled }?.bitmap?.let { bmp ->
                            withContext(Dispatchers.Default) { AiStudioEngine.bitmapToJpegB64(bmp, 640f, 80) }
                        }
                        val prevHistory = _ui.value.aiChatMessages.takeLast(6)
                        val sysPrompt = """
                            You are LumaLab's helpful graphic design AI assistant inside an offline/cloud studio app.
                            Reply naturally, concisely, and directly in the SAME language/script the user wrote in (English, Malayalam, Manglish, Urdu, Arabic, or Hindi).
                            Do NOT output tool JSON unless explicitly asked, and keep your reply clear.
                            Live canvas context: ${AiUniversalRouter.buildCompactCanvasSummary(st)}
                        """.trimIndent()
                        _ui.update { it.copy(aiStatusMessage = "Thinking...") }
                        val chatRes = AiStudioEngine.executeConversationalChat(
                            context = ctx,
                            config = config,
                            systemPrompt = sysPrompt,
                            userPrompt = cleanPrompt,
                            imageB64 = attachedB64,
                            history = prevHistory
                        )
                        if (chatRes.success) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = chatRes.rawText,
                                    telemetryBadge = chatRes.telemetry.formatBadge()
                                )
                            )
                        } else if (config.provider == AiProvider.AUTO) {
                            // Auto mode gracefully offers natural offline assistance when offline / unkeyed, without touching canvas!
                            val reply = AiUniversalRouter.buildOfflineConversationalReply(cleanPrompt, lang, st)
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = reply,
                                    telemetryBadge = "Executed by: On-Device Assistant (Auto Offline)"
                                )
                            )
                        } else {
                            // Strict exact-model honesty: never swallow specific model failures!
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = chatRes.errorMessage ?: "${config.model} failed to reply.",
                                    isError = true,
                                    telemetryBadge = chatRes.telemetry.formatBadge()
                                )
                            )
                        }
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                cancelAiBatch()
                _ui.update { it.copy(aiBusy = false, aiStatusMessage = "Cancelled", aiLiveSteps = emptyList(), aiTileProgressText = null) }
                throw ce
            } catch (t: Throwable) {
                cancelAiBatch()
                appendAiChat(
                    AiChatMessage(
                        isUser = false,
                        text = AiUniversalRouter.formatLocalScriptError(t.message ?: "Unexpected AI error", lang),
                        isError = true
                    )
                )
                _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiLiveSteps = emptyList(), aiTileProgressText = null) }
            }
        }
    }

    /**
     * Unified Phases 1-4 AI Chip Runner:
     * Handles DESIGN_AGENT (editable layers + 3 layout options + vision pass + 6 refs + atomic undo),
     * GENERATE_IMAGE (aspect ratio + 1..4 variations, Free|Paid isolation),
     * EDIT_IMAGE (non-destructive original hidden + edited layer above + offline BG removal),
     * and UPSCALE_4K (crash-proof overlapping tiled Real-ESRGAN/OpenCV 4K upscale with cancel).
     */
    fun runAiChipCommand(
        promptText: String,
        config: AiConfig,
        chip: AiActiveChip,
        attachments: List<AiReferenceAttachment> = emptyList(),
        aspectRatioLabel: String = "Canvas",
        variations: Int = 1,
        generateThreeLayouts: Boolean = false
    ) {
        val ctx = getApplication<Application>()
        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isBlank() && attachments.isEmpty() && chip != AiActiveChip.UPSCALE_4K) return

        val previewThumb: Bitmap? = attachments.firstOrNull()?.bitmap?.let { b: Bitmap ->
            runCatching { scaleAiBitmap(b, 320) }.getOrNull()
        }
        val chipLabel = when (chip) {
            AiActiveChip.DESIGN_AGENT -> cleanPrompt
            AiActiveChip.GENERATE_IMAGE -> "[Generate $aspectRatioLabel ×${variations.coerceIn(1, 4)}] $cleanPrompt"
            AiActiveChip.EDIT_IMAGE -> "[Edit Layer] $cleanPrompt"
            AiActiveChip.UPSCALE_4K -> cleanPrompt.ifBlank { "4K Tiled Upscale" }
        }
        appendAiChat(AiChatMessage(isUser = true, text = chipLabel, previewBitmap = previewThumb))

        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            _ui.update {
                it.copy(
                    aiBusy = true,
                    aiStatusMessage = "Starting ${chip.label}...",
                    aiLiveSteps = emptyList(),
                    aiTileProgressText = null
                )
            }
            val t0 = System.currentTimeMillis()
            try {
                when (chip) {
                    AiActiveChip.DESIGN_AGENT -> {
                        if (!AiRouter.isProviderAllowedInMode(config.provider, config.model, config.billingMode) && config.provider != AiProvider.AUTO) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = "${config.provider.displayName} is a Paid model. Switch to Paid mode or choose a Free / Local model.",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        beginAiBatch()
                        val installedFonts = _ui.value.userCustomFonts + _ui.value.bundledFonts
                        val activeBrand = withContext(Dispatchers.IO) {
                            BrandKitManager.getActiveProfile(ctx).takeIf { it.injectIntoAi }
                        }
                        val runRes = AiDesignAgent.runEditablePosterAgent(
                            context = ctx,
                            prompt = cleanPrompt.ifBlank { "Create a balanced graphic poster using the attached reference images" },
                            config = config,
                            initialProject = _project.value,
                            installedFonts = installedFonts,
                            attachments = attachments.take(6),
                            brandKit = activeBrand,
                            generateThreeLayouts = generateThreeLayouts,
                            onChecklistUpdate = { liveSteps, statusTxt ->
                                _ui.update { it.copy(aiLiveSteps = liveSteps, aiStatusMessage = statusTxt) }
                            }
                        )
                        if (!runRes.success) {
                            cancelAiBatch()
                            appendAiChat(AiChatMessage(isUser = false, text = runRes.errorMessage ?: runRes.replyText, isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiLiveSteps = emptyList()) }
                            return@launch
                        }
                        commitAiBatch(runRes.projectState)
                        BitmapUtils.notifyAsyncUpdate()

                        val optJson = if (runRes.layoutOptions.isNotEmpty()) {
                            org.json.JSONArray().apply {
                                runRes.layoutOptions.forEach { opt ->
                                    put(
                                        org.json.JSONObject().apply {
                                            put("id", opt.id)
                                            put("title", opt.title)
                                            put("subtitle", opt.subtitle)
                                            put("planJson", opt.planJson)
                                        }
                                    )
                                }
                            }.toString()
                        } else null

                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = runRes.replyText,
                                steps = runRes.steps,
                                previewBitmap = runRes.previewBitmap,
                                actionType = "ai_design_edit",
                                canUndoEdit = true,
                                telemetryBadge = runRes.telemetry.formatBadge(),
                                layoutOptionsJson = optJson
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiLiveSteps = emptyList()) }
                    }

                    AiActiveChip.GENERATE_IMAGE -> {
                        val effImgProv = config.imageProvider.takeIf { it != AiProvider.AUTO } ?: config.provider
                        val effImgMdl = config.imageModel.ifBlank { config.model }
                        if (!AiRouter.isProviderAllowedInMode(effImgProv, effImgMdl, config.billingMode) && effImgProv != AiProvider.AUTO) {
                            appendAiChat(
                                AiChatMessage(
                                    isUser = false,
                                    text = "$effImgMdl (${effImgProv.displayName}) requires Paid mode. Switch the model toggle to Paid or select Pollinations FLUX / HF FLUX Free.",
                                    isError = true
                                )
                            )
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        val state = _project.value
                        val cw = state.canvasWidth.toFloat()
                        val ch = state.canvasHeight.toFloat()
                        val tierCap = DeviceTierManager.maxEffectEdgePx.coerceIn(768, 1280)
                        val (reqW, reqH) = when (aspectRatioLabel) {
                            "1:1" -> tierCap to tierCap
                            "4:5" -> (tierCap * 0.8f).toInt() to tierCap
                            "9:16" -> (tierCap * 9f / 16f).toInt() to tierCap
                            "16:9" -> tierCap to (tierCap * 9f / 16f).toInt()
                            "A3" -> (tierCap * 0.707f).toInt() to tierCap
                            else -> {
                                val r = cw / ch.coerceAtLeast(1f)
                                if (r >= 1f) tierCap to (tierCap / r).toInt().coerceAtLeast(512)
                                else (tierCap * r).toInt().coerceAtLeast(512) to tierCap
                            }
                        }
                        val count = variations.coerceIn(1, 4)
                        val addedLayers = ArrayList<ImageLayer>(count)
                        var lastThumb: Bitmap? = null
                        var firstErr: String? = null
                        var actualImgProvider = effImgProv
                        var actualImgModel = effImgMdl
                        for (idx in 0 until count) {
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            _ui.update { it.copy(aiStatusMessage = "Generating image ${idx + 1}/$count...") }
                            val varPrompt = if (count == 1) cleanPrompt else "$cleanPrompt, distinct composition variation ${idx + 1}"
                            val res = AiStudioEngine.generateAiImageDetailed(
                                config = config,
                                prompt = varPrompt,
                                targetW = reqW,
                                targetH = reqH,
                                context = ctx,
                                aspectRatio = aspectRatioLabel.takeIf { it != "Canvas" }
                            )
                            val imgRes = res.getOrNull()
                            val bmp = imgRes?.bitmap
                            if (imgRes != null && bmp != null && !bmp.isRecycled) {
                                actualImgProvider = imgRes.fulfilledProvider
                                actualImgModel = imgRes.modelUsed
                                val savedPath = withContext(Dispatchers.IO) {
                                    val capped = scaleAiBitmap(bmp, tierCap)
                                    val path = BitmapUtils.saveBitmapAsProjectAsset(ctx, capped)
                                    if (idx == 0) lastThumb = scaleAiBitmap(capped, 360)
                                    if (capped !== bmp && !capped.isRecycled) capped.recycle()
                                    if (!bmp.isRecycled) bmp.recycle()
                                    path
                                }
                                if (savedPath != null) {
                                    val scaleFit = minOf((cw * 0.82f) / reqW.coerceAtLeast(1), (ch * 0.82f) / reqH.coerceAtLeast(1))
                                    val lw = reqW * scaleFit
                                    val lh = reqH * scaleFit
                                    val offset = idx * (cw * 0.03f)
                                    addedLayers.add(
                                        ImageLayer(
                                            name = if (count == 1) "AI Generated" else "AI Option ${idx + 1}",
                                            x = (cw * 0.5f + offset).coerceIn(lw * 0.35f, cw - lw * 0.35f),
                                            y = (ch * 0.5f + offset).coerceIn(lh * 0.35f, ch - lh * 0.35f),
                                            width = lw,
                                            height = lh,
                                            imagePath = savedPath
                                        )
                                    )
                                }
                            } else {
                                firstErr = res.exceptionOrNull()?.message ?: "Image generation failed"
                                if (idx == 0) break
                            }
                        }
                        if (addedLayers.isEmpty()) {
                            val rateHint = if (config.billingMode == AiBillingMode.FREE && firstErr?.contains("rate", true) == true) {
                                "\nFree provider hit rate limit. Try Hugging Face FLUX or Local mode."
                            } else ""
                            appendAiChat(AiChatMessage(isUser = false, text = (firstErr ?: "Generation failed") + rateHint, isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        beginAiBatch()
                        val nextState = _project.value.copy(
                            layers = _project.value.layers + addedLayers,
                            selectedLayerId = addedLayers.last().id
                        )
                        commitAiBatch(nextState)
                        BitmapUtils.notifyAsyncUpdate()
                        val elapsed = String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000f)
                        val estCost = if (config.billingMode == AiBillingMode.FREE) 0.0 else {
                            AiRouter.estimatePaidImageCost(actualImgProvider, actualImgModel, addedLayers.size, isEdit = false).estimatedTotalUsd
                        }
                        val badge = AiExecutionTelemetry(
                            fulfilledBy = actualImgProvider.displayName,
                            modelUsed = actualImgModel.ifBlank { "default" },
                            billingMode = config.billingMode,
                            estimatedCostUsd = estCost
                        ).formatBadge()
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = "Added ${addedLayers.size} generated image layer${if (addedLayers.size > 1) "s" else ""} ($aspectRatioLabel).",
                                steps = listOf(AiChatStep("Generated ${addedLayers.size} variation(s)", elapsed, done = true)),
                                previewBitmap = lastThumb,
                                canUndoEdit = true,
                                actionType = "ai_design_edit",
                                telemetryBadge = badge
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                    }

                    AiActiveChip.EDIT_IMAGE -> {
                        val targetLayer = (_project.value.selectedLayer as? ImageLayer)
                            ?: (_project.value.layers.lastOrNull { it is ImageLayer && it.isVisible } as? ImageLayer)
                            ?: (_project.value.layers.lastOrNull { it is ImageLayer } as? ImageLayer)
                        val srcBmp: Bitmap? = targetLayer?.let { l ->
                            withContext(Dispatchers.IO) { BitmapUtils.getCachedBitmap(l.imagePath, 1440, allowSyncDecode = true) }
                        } ?: attachments.firstOrNull()?.bitmap
                        if (srcBmp == null) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Select an Image Layer on the canvas or attach an image to edit.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }
                        val isBgRemoveIntent = cleanPrompt.isBlank() ||
                            cleanPrompt.contains("remove bg", true) ||
                            cleanPrompt.contains("remove background", true) ||
                            cleanPrompt.contains("cutout", true) ||
                            cleanPrompt.contains("transparent", true)

                        val editedBmp: Bitmap?
                        val usedModeLabel: String
                        val usedModelId: String
                        var errNote: String? = null
                        if (isBgRemoveIntent && (config.billingMode == AiBillingMode.FREE || cleanPrompt.contains("bg", true) || cleanPrompt.contains("cutout", true))) {
                            _ui.update { it.copy(aiStatusMessage = "Removing background (best quality engine)...") }
                            val bgRes = BestQualityEngineSelector.removeBackgroundBestQuality(
                                context = ctx,
                                source = srcBmp,
                                config = config,
                                mode = AiCutoutMode.AUTO_SUBJECT,
                                edgeRefine = 3,
                                preferCloudIfConfigured = config.bgApiKey.isNotBlank()
                            ).getOrNull()
                            editedBmp = bgRes?.bitmap
                            usedModeLabel = bgRes?.engineLabel ?: "On-Device Subject Cutout"
                            usedModelId = usedModeLabel
                        } else {
                            val imgModeLabel = config.imageProvider.takeIf { it != AiProvider.AUTO } ?: config.provider
                            val imgMdlLabel = config.imageModel.ifBlank { config.model }
                            _ui.update { it.copy(aiStatusMessage = "Editing selected layer (${config.billingMode.label} • $imgMdlLabel)...") }
                            val editRes = AiStudioEngine.editAiImageDetailed(ctx, config, srcBmp, cleanPrompt)
                            val detailed = editRes.getOrNull()
                            editedBmp = detailed?.bitmap
                            errNote = editRes.exceptionOrNull()?.message
                            usedModeLabel = detailed?.fulfilledProvider?.displayName ?: imgModeLabel.displayName
                            usedModelId = detailed?.modelUsed ?: imgMdlLabel
                        }

                        if (editedBmp == null || editedBmp.isRecycled) {
                            appendAiChat(AiChatMessage(isUser = false, text = errNote ?: "Image edit failed", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        val savedPath = withContext(Dispatchers.IO) { BitmapUtils.saveBitmapAsProjectAsset(ctx, editedBmp) }
                        val chatThumb = scaleAiBitmap(editedBmp, 360)
                        if (!editedBmp.isRecycled) editedBmp.recycle()

                        if (savedPath == null) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Could not save edited layer bitmap", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                            return@launch
                        }

                        // Non-destructive insertion: keep original hidden (`isVisible = false`) and insert edited right above it
                        beginAiBatch()
                        val cur = _project.value
                        val mutable = cur.layers.toMutableList()
                        val editedLayer: ImageLayer
                        if (targetLayer != null) {
                            val idx = mutable.indexOfFirst { it.id == targetLayer.id }
                            editedLayer = targetLayer.copy(
                                id = java.util.UUID.randomUUID().toString(),
                                name = "${targetLayer.name} (Edited)",
                                imagePath = savedPath,
                                isVisible = true
                            )
                            if (idx >= 0) {
                                mutable[idx] = targetLayer.copy(isVisible = false)
                                mutable.add(idx + 1, editedLayer)
                            } else {
                                mutable.add(editedLayer)
                            }
                        } else {
                            editedLayer = ImageLayer(
                                name = "AI Edited Layer",
                                x = cur.canvasWidth * 0.5f,
                                y = cur.canvasHeight * 0.5f,
                                width = cur.canvasWidth * 0.85f,
                                height = cur.canvasHeight * 0.85f,
                                imagePath = savedPath
                            )
                            mutable.add(editedLayer)
                        }
                        commitAiBatch(cur.copy(layers = mutable, selectedLayerId = editedLayer.id))
                        BitmapUtils.notifyAsyncUpdate()
                        val elapsed = String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000f)
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = "Created non-destructive edited layer above original (original safely preserved hidden).",
                                steps = listOf(AiChatStep("Edited non-destructively", elapsed, done = true)),
                                previewBitmap = chatThumb,
                                canUndoEdit = true,
                                actionType = "ai_design_edit",
                                telemetryBadge = AiExecutionTelemetry(
                                    fulfilledBy = usedModeLabel,
                                    modelUsed = usedModelId,
                                    billingMode = if (isBgRemoveIntent) AiBillingMode.FREE else config.billingMode,
                                    estimatedCostUsd = if (isBgRemoveIntent || config.billingMode == AiBillingMode.FREE) 0.0 else 0.039
                                ).formatBadge()
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                    }

                    AiActiveChip.UPSCALE_4K -> {
                        val targetLayer = (_project.value.selectedLayer as? ImageLayer)
                            ?: (_project.value.layers.lastOrNull { it is ImageLayer } as? ImageLayer)
                        val srcBmp: Bitmap? = attachments.firstOrNull()?.bitmap ?: targetLayer?.let { l ->
                            withContext(Dispatchers.IO) { BitmapUtils.getCachedBitmap(l.imagePath, 2048, allowSyncDecode = true) }
                        }
                        if (srcBmp == null) {
                            appendAiChat(AiChatMessage(isUser = false, text = "Select an Image Layer on canvas or attach an image to upscale to 4K.", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiTileProgressText = null) }
                            return@launch
                        }
                        val upRes = AiUpscaler.upscaleTiled4K(
                            context = ctx,
                            source = srcBmp,
                            targetLongEdge = 3840
                        ) { prog ->
                            _ui.update {
                                it.copy(
                                    aiStatusMessage = prog.statusText,
                                    aiTileProgressText = "${(prog.progress * 100f).toInt()}% (${prog.currentTile}/${prog.totalTiles} tiles)"
                                )
                            }
                        }
                        val data = upRes.getOrNull()
                        if (data == null || data.bitmap.isRecycled) {
                            appendAiChat(AiChatMessage(isUser = false, text = upRes.exceptionOrNull()?.message ?: "4K Upscale failed", isError = true))
                            _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiTileProgressText = null) }
                            return@launch
                        }
                        val outPath = withContext(Dispatchers.IO) {
                            val dir = java.io.File(ctx.filesDir, "ai_upscale").apply { mkdirs() }
                            val f = java.io.File(dir, "upscale_4k_${System.currentTimeMillis()}.png")
                            f.outputStream().use { data.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                            f.absolutePath
                        }
                        val thumb = scaleAiBitmap(data.bitmap, 420)
                        val elapsed = String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000f)
                        val outSizeLabel = "${data.bitmap.width}×${data.bitmap.height}"
                        if (!data.bitmap.isRecycled) data.bitmap.recycle()
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = "4K Upscale Ready ($outSizeLabel) • ${data.note}",
                                steps = listOf(AiChatStep("Tiled 4K Upscale (${data.totalTiles} tiles)", elapsed, done = true)),
                                previewBitmap = thumb,
                                actionType = "upscale_4k",
                                actionBitmapPath = outPath,
                                actionTargetLayerId = targetLayer?.id,
                                telemetryBadge = AiExecutionTelemetry(
                                    fulfilledBy = if (data.usedRealEsrganWeights) "Real-ESRGAN x4plus (Local)" else "On-Device Tiled 4K",
                                    modelUsed = if (data.usedRealEsrganWeights) "realesrgan-x4plus-int8" else "opencv-lanczos-4k",
                                    billingMode = AiBillingMode.FREE
                                ).formatBadge()
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiTileProgressText = null) }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                cancelAiBatch()
                _ui.update { it.copy(aiBusy = false, aiStatusMessage = "Cancelled", aiLiveSteps = emptyList(), aiTileProgressText = null) }
                throw ce
            } catch (t: Throwable) {
                cancelAiBatch()
                val errMsg = t.message ?: "Unexpected AI error"
                appendAiChat(AiChatMessage(isUser = false, text = errMsg, isError = true))
                _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, aiLiveSteps = emptyList(), aiTileProgressText = null) }
            }
        }
    }

    private fun matchAiFontKey(
        text: String,
        hint: String?,
        isBold: Boolean,
        isItalic: Boolean,
        weightHint: Int = if (isBold) 700 else 400
    ): String {
        val ctx = getApplication<Application>()
        val allFonts = _ui.value.userCustomFonts + _ui.value.bundledFonts
        return FontManager.matchSmartPosterFont(
            context = ctx,
            installedFonts = allFonts,
            text = text,
            fontHint = hint,
            isBold = isBold,
            isItalic = isItalic,
            weightHint = weightHint
        )
    }

    fun runAiDesignCommand(
        prompt: String,
        config: AiConfig,
        attachedImage: Bitmap? = null,
        fromSelectedLayer: Boolean = false,
        appendUserBubble: Boolean = true
    ) {
        val ctx = getApplication<Application>()
        val st = _project.value
        val sel = st.selectedLayer
        val cwSafe = st.canvasWidth.coerceAtLeast(1).toFloat()
        val chSafe = st.canvasHeight.coerceAtLeast(1).toFloat()
        val layerListStr = st.layers.takeLast(30).joinToString("; ") { l ->
            val nx = String.format(java.util.Locale.US, "%.2f", l.x / cwSafe)
            val ny = String.format(java.util.Locale.US, "%.2f", l.y / chSafe)
            val nw = String.format(java.util.Locale.US, "%.2f", l.width / cwSafe)
            val nh = String.format(java.util.Locale.US, "%.2f", l.height / chSafe)
            val extra = when (l) {
                is TextLayer -> " text='${l.text.take(36)}' sz=${l.fontSize.toInt()} col=#${String.format("%06X", l.color and 0xFFFFFF)}"
                is ShapeLayer -> " shape=${l.shapeType.name} col=#${String.format("%06X", l.fillColor and 0xFFFFFF)}"
                else -> ""
            }
            "${l.name}(${l.javaClass.simpleName} @[$nx,$ny ${nw}x$nh]$extra)"
        }
        val summary = "layers=${st.layers.size} [$layerListStr], selected=${sel?.name ?: "none"}(${sel?.javaClass?.simpleName ?: "none"})"
        val prevHistory = _ui.value.aiChatMessages.takeLast(6)
        if (appendUserBubble) {
            appendAiChat(AiChatMessage(isUser = true, text = prompt, previewBitmap = attachedImage))
        }
        _ui.update { it.copy(aiBusy = true, aiStatusMessage = "Analyzing layout...") }
        val t0 = System.currentTimeMillis()
        activeAiJob?.cancel()
        activeAiJob = viewModelScope.launch {
            try {
                val lowPrompt = prompt.trim().lowercase()
                val is4KUpscaleIntent = listOf(
                    "upscale 4k", "4k", "make 4k", "4k ആക്കുക", "enhance quality", "upscale"
                ).any { it in lowPrompt }

                if (is4KUpscaleIntent) {
                    _ui.update { it.copy(aiStatusMessage = "Preparing 4K Upscaler...") }
                    val selectedImg = st.selectedLayer as? ImageLayer
                    val srcBmp: Bitmap? = attachedImage ?: withContext(Dispatchers.IO) {
                        if (selectedImg != null) {
                            BitmapUtils.getCachedBitmap(selectedImg.imagePath, 2048, allowSyncDecode = true)
                        } else {
                            val w = st.canvasWidth.coerceIn(256, 1600)
                            val h = ((w.toFloat() * st.canvasHeight) / st.canvasWidth.coerceAtLeast(1)).roundToInt().coerceIn(256, 1600)
                            val snap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            val c = android.graphics.Canvas(snap)
                            c.scale(w.toFloat() / st.canvasWidth.coerceAtLeast(1), h.toFloat() / st.canvasHeight.coerceAtLeast(1))
                            CanvasRenderer.renderProject(c, st, maxOf(w, h), synchronous = true)
                            snap
                        }
                    }
                    if (srcBmp == null || srcBmp.isRecycled) {
                        appendAiChat(AiChatMessage(isUser = false, text = "Could not load an image to upscale. Select an Image layer or attach one with +.", isError = true))
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                        return@launch
                    }
                    val upRes = Tiled4KUpscaler.upscaleTo4K(ctx, srcBmp, 3840) { p, msg ->
                        _ui.update { it.copy(aiStatusMessage = "${(p * 100).roundToInt()}% • $msg") }
                    }
                    val outBmp = upRes.getOrNull()
                    if (outBmp == null || outBmp.isRecycled) {
                        val err = upRes.exceptionOrNull()?.message ?: "4K Upscale failed"
                        appendAiChat(AiChatMessage(isUser = false, text = err, isError = true))
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                        return@launch
                    }
                    val outFile = withContext(Dispatchers.IO) {
                        val upDir = File(ctx.filesDir, "ai_upscale").apply { mkdirs() }
                        val f = File(upDir, "ai_4k_${System.currentTimeMillis()}.png")
                        java.io.FileOutputStream(f).use { outBmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
                        f
                    }
                    val thumb = withContext(Dispatchers.Default) {
                        val sc = minOf(1f, 260f / maxOf(outBmp.width, outBmp.height).coerceAtLeast(1))
                        Bitmap.createScaledBitmap(outBmp, (outBmp.width * sc).roundToInt().coerceAtLeast(1), (outBmp.height * sc).roundToInt().coerceAtLeast(1), true)
                    }
                    val elapsed = String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000f)
                    appendAiChat(
                        AiChatMessage(
                            isUser = false,
                            text = "4K Upscale complete (${outBmp.width}×${outBmp.height})! Tap Apply to Canvas or Download 4K:",
                            steps = listOf(AiChatStep("4K Tiled Upscaler", elapsed)),
                            previewBitmap = thumb,
                            actionType = "upscale_4k",
                            actionBitmapPath = outFile.absolutePath,
                            actionTargetLayerId = if (attachedImage == null) selectedImg?.id else null
                        )
                    )
                    if (!outBmp.isRecycled) outBmp.recycle()
                    _ui.update { it.copy(aiBusy = false, aiStatusMessage = "4K Upscale Ready") }
                    return@launch
                }

                val isEditableReq = AiStudioEngine.isFullEditableIntent(prompt)
                val selectedImgLayer = st.selectedLayer as? ImageLayer
                val decomposeTargetLayer = if (isEditableReq && selectedImgLayer != null && (fromSelectedLayer || attachedImage == null)) {
                    selectedImgLayer
                } else null
                val bgImgPath = (st.background as? CanvasBackground.Image)?.imagePath

                val effectiveAttachedImage: Bitmap? = attachedImage ?: if (isEditableReq) {
                    val sourcePath = decomposeTargetLayer?.imagePath
                        ?: bgImgPath
                        ?: (st.layers.lastOrNull { it is ImageLayer } as? ImageLayer)?.imagePath
                    if (!sourcePath.isNullOrBlank()) {
                        withContext(Dispatchers.IO) {
                            val raw = BitmapUtils.getCachedBitmap(sourcePath, 1440, allowSyncDecode = true)
                            if (raw != null && !raw.isRecycled && decomposeTargetLayer != null) {
                                val crop = decomposeTargetLayer.cropRect.clamped()
                                val flipH = decomposeTargetLayer.scaleX < 0f
                                val flipV = decomposeTargetLayer.scaleY < 0f
                                val sx = (crop.left * raw.width).roundToInt().coerceIn(0, raw.width - 1)
                                val sy = (crop.top * raw.height).roundToInt().coerceIn(0, raw.height - 1)
                                val sw = ((crop.right - crop.left) * raw.width).roundToInt().coerceIn(1, raw.width - sx)
                                val sh = ((crop.bottom - crop.top) * raw.height).roundToInt().coerceIn(1, raw.height - sy)
                                if (sx > 0 || sy > 0 || sw < raw.width || sh < raw.height || flipH || flipV) {
                                    val m = android.graphics.Matrix().apply {
                                        if (flipH || flipV) postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
                                    }
                                    Bitmap.createBitmap(raw, sx, sy, sw, sh, m, true)
                                } else raw
                            } else raw
                        }
                    } else null
                } else null

                var targetCanvasW = st.canvasWidth
                var targetCanvasH = st.canvasHeight
                if (isEditableReq && decomposeTargetLayer == null && effectiveAttachedImage != null && effectiveAttachedImage.width > 0 && effectiveAttachedImage.height > 0) {
                    val maxSide = 1280f
                    val sc = maxSide / maxOf(effectiveAttachedImage.width, effectiveAttachedImage.height).toFloat()
                    targetCanvasW = (effectiveAttachedImage.width * sc).toInt().coerceIn(360, 1440)
                    targetCanvasH = (effectiveAttachedImage.height * sc).toInt().coerceIn(360, 1440)
                }

                val analysisW = if (decomposeTargetLayer != null) {
                    (decomposeTargetLayer.width * kotlin.math.abs(decomposeTargetLayer.scaleX)).roundToInt().coerceIn(120, 2048)
                } else targetCanvasW
                val analysisH = if (decomposeTargetLayer != null) {
                    (decomposeTargetLayer.height * kotlin.math.abs(decomposeTargetLayer.scaleY)).roundToInt().coerceIn(120, 2048)
                } else targetCanvasH

                // True Gemini Function Calling Copilot (gemini-4-hydrogen / gemini-helium / gemini-3.8-flash + Nano Banana 3)
                val gemCfg = if (config.provider == AiProvider.GEMINI) config else AiStudioEngine.loadConfigForProvider(ctx, AiProvider.GEMINI, config.billingMode)
                val geminiKey = gemCfg.apiKey.trim()
                val useGeminiAgent = !isEditableReq &&
                    geminiKey.isNotBlank() &&
                    (config.provider == AiProvider.GEMINI || config.provider == AiProvider.AUTO)

                if (useGeminiAgent) {
                    _ui.update { it.copy(aiStatusMessage = "Running Gemini Agent...") }
                    val allFonts = (_ui.value.userCustomFonts + _ui.value.bundledFonts).distinctBy { it.key }
                    val recentFontKeys = FontManager.getRecentFontKeys(ctx)
                    val session = AiToolSession(
                        context = ctx,
                        initialProject = st,
                        installedFonts = allFonts,
                        recentFontKeys = recentFontKeys,
                        apiKey = geminiKey,
                        baseUrl = gemCfg.customBaseUrl.ifBlank { GeminiApiClient.DEFAULT_BASE_URL },
                        fallbackAiConfig = gemCfg
                    )
                    val canvasThumbB64 = withContext(Dispatchers.Default) {
                        runCatching {
                            val tw = st.canvasWidth.coerceIn(128, 512)
                            val th = ((tw.toFloat() * st.canvasHeight) / st.canvasWidth.coerceAtLeast(1)).roundToInt().coerceIn(128, 512)
                            val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                            val c = android.graphics.Canvas(bmp)
                            c.scale(tw.toFloat() / st.canvasWidth.coerceAtLeast(1), th.toFloat() / st.canvasHeight.coerceAtLeast(1))
                            CanvasRenderer.renderProject(c, st, maxOf(tw, th), synchronous = true)
                            GeminiApiClient.bitmapToBase64Jpeg(bmp, 512f, 80).also { if (!bmp.isRecycled) bmp.recycle() }
                        }.getOrNull()
                    }
                    val attachedB64 = attachedImage?.takeIf { !it.isRecycled }?.let {
                        withContext(Dispatchers.Default) { GeminiApiClient.bitmapToBase64Jpeg(it, 768f, 84) }
                    }
                    val sysPrompt = """
                        You are LumaLab's Autonomous Graphic Design & Typography Agent.
                        Reply naturally and concisely in the SAME language the user writes (Malayalam, English, Arabic, or Hindi).
                        Use the provided function tools to create, update, align, style, generate/edit images, or apply 3D materials directly on the canvas!
                        When a user requests a specific font (for example FKL-Ghanam), match its installed name from the font catalog below or call list_installed_fonts first.
                        LIVE CANVAS STATE JSON:
                        ${session.buildLiveCanvasContextJson()}
                        AVAILABLE INSTALLED FONTS:
                        ${session.buildFontCatalogPromptLine()}
                    """.trimIndent()

                    val agentRes = GeminiApiClient.runAgenticLoop(
                        apiKey = geminiKey,
                        selectedModel = gemCfg.model.ifBlank { GeminiApiClient.DEFAULT_MODEL },
                        baseUrl = gemCfg.customBaseUrl.ifBlank { GeminiApiClient.DEFAULT_BASE_URL },
                        systemPrompt = sysPrompt,
                        userPrompt = prompt,
                        canvasThumbJpegB64 = canvasThumbB64,
                        attachedImageJpegB64 = attachedB64,
                        history = prevHistory,
                        toolDeclarations = AiToolSession.buildFunctionDeclarations(),
                        allowModelFallback = (config.provider == AiProvider.AUTO),
                        onExecuteTool = { fn, args ->
                            _ui.update { it.copy(aiStatusMessage = "Running $fn...") }
                            session.executeTool(fn, args)
                        }
                    )
                    if (agentRes.success) {
                        if (session.mutatedCanvas) {
                            commitProjectChange(recordHistory = true) { session.projectState }
                        }
                        appendAiChat(
                            AiChatMessage(
                                isUser = false,
                                text = agentRes.replyText.ifBlank { "Updated your design." },
                                steps = agentRes.executedSteps,
                                previewBitmap = session.generatedUpscaleThumb ?: session.lastPreviewBitmap,
                                actionType = if (session.generatedUpscalePath != null) "upscale_4k" else if (session.mutatedCanvas) "ai_design_edit" else null,
                                actionBitmapPath = session.generatedUpscalePath,
                                actionTargetLayerId = session.generatedUpscaleTargetLayerId,
                                canUndoEdit = session.mutatedCanvas,
                                telemetryBadge = AiExecutionTelemetry(
                                    fulfilledBy = "Google Gemini",
                                    modelUsed = agentRes.modelUsed,
                                    billingMode = config.billingMode
                                ).formatBadge()
                            )
                        )
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = "${agentRes.modelUsed} • Done") }
                        return@launch
                    } else if (config.provider == AiProvider.GEMINI || !config.autoFailover) {
                        appendAiChat(AiChatMessage(isUser = false, text = agentRes.errorMessage ?: "Gemini request failed", isError = true))
                        _ui.update { it.copy(aiBusy = false, aiStatusMessage = null) }
                        return@launch
                    }
                }

                _ui.update { it.copy(aiStatusMessage = "Extracting text & styles...") }
                val res = AiStudioEngine.runDesignCommand(ctx, config, prompt, analysisW, analysisH, summary, effectiveAttachedImage, prevHistory)
                val elapsed = String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000f)
                if (!res.success) {
                    appendAiChat(AiChatMessage(isUser = false, text = res.message, isError = true))
                    _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, snackbarMessage = res.message) }
                    return@launch
                }

                val cw = targetCanvasW.toFloat()
                val ch = targetCanvasH.toFloat()
                val frameCx = decomposeTargetLayer?.x ?: (cw / 2f)
                val frameCy = decomposeTargetLayer?.y ?: (ch / 2f)
                val frameW = if (decomposeTargetLayer != null) (decomposeTargetLayer.width * kotlin.math.abs(decomposeTargetLayer.scaleX)).coerceAtLeast(16f) else cw
                val frameH = if (decomposeTargetLayer != null) (decomposeTargetLayer.height * kotlin.math.abs(decomposeTargetLayer.scaleY)).coerceAtLeast(16f) else ch
                val frameRot = decomposeTargetLayer?.rotation ?: 0f
                val rad = Math.toRadians(frameRot.toDouble())
                val cosR = kotlin.math.cos(rad).toFloat()
                val sinR = kotlin.math.sin(rad).toFloat()

                fun mapWorldPoint(nx: Float, ny: Float): Pair<Float, Float> {
                    val lx = (nx - 0.5f) * frameW
                    val ly = (ny - 0.5f) * frameH
                    return if (kotlin.math.abs(frameRot) > 0.01f) {
                        (frameCx + lx * cosR - ly * sinR) to (frameCy + lx * sinR + ly * cosR)
                    } else {
                        (frameCx + lx) to (frameCy + ly)
                    }
                }

                var needBgRemove = false
                var blurRadiusReq: Int? = null
                var needDuplicate = false
                var reorderFront: Boolean? = null
                val pendingImgJobs = ArrayList<AiDesignAction.GenerateImage>()
                var pendingEditInstruction: String? = null

                // Pre-extract Editable Background & Subject/Photo cutout layers before atomic canvas commit
                var preparedBgPath: String? = null
                val preparedRegionPaths = HashMap<AiDesignAction.ExtractPosterRegion, String>()
                val hasPosterExtract = res.actions.any { it is AiDesignAction.ExtractPosterBackground || it is AiDesignAction.ExtractPosterRegion }
                if (hasPosterExtract && effectiveAttachedImage != null && !effectiveAttachedImage.isRecycled) {
                    _ui.update { it.copy(aiStatusMessage = "Separating layers...") }
                    val eraseBoxes = ArrayList<android.graphics.RectF>()
                    eraseBoxes.addAll(LocalPosterDecomposer.detectTextBoxesForRemoval(ctx, effectiveAttachedImage, config.effortLevel))
                    for (a in res.actions) {
                        when (a) {
                            is AiDesignAction.AddText -> {
                                val halfW = a.widthNorm.coerceIn(0.08f, 0.96f) * 0.5f
                                val estH = ((a.fontSize * (a.text.count { it == '\n' } + 1) * 1.45f) / frameH.coerceAtLeast(1f)).coerceIn(0.04f, 0.45f)
                                eraseBoxes.add(android.graphics.RectF(a.xNorm - halfW, a.yNorm - estH * 0.5f, a.xNorm + halfW, a.yNorm + estH * 0.5f))
                            }
                            is AiDesignAction.AddShape -> {
                                eraseBoxes.add(android.graphics.RectF(a.xNorm - a.widthNorm * 0.5f, a.yNorm - a.heightNorm * 0.5f, a.xNorm + a.widthNorm * 0.5f, a.yNorm + a.heightNorm * 0.5f))
                            }
                            is AiDesignAction.ExtractPosterRegion -> {
                                eraseBoxes.add(android.graphics.RectF(a.xNorm - a.widthNorm * 0.5f, a.yNorm - a.heightNorm * 0.5f, a.xNorm + a.widthNorm * 0.5f, a.yNorm + a.heightNorm * 0.5f))
                            }
                            else -> {}
                        }
                    }
                    val bgAct = res.actions.filterIsInstance<AiDesignAction.ExtractPosterBackground>().firstOrNull()
                    if (bgAct != null) {
                        val cleanBg = AiStudioEngine.cleanPosterBackground(ctx, config, effectiveAttachedImage, eraseBoxes, bgAct.useGeminiClean)
                        preparedBgPath = BitmapUtils.saveBitmapAsProjectAsset(ctx, cleanBg)
                        if (cleanBg !== effectiveAttachedImage && !cleanBg.isRecycled) cleanBg.recycle()
                    }
                    for (reg in res.actions.filterIsInstance<AiDesignAction.ExtractPosterRegion>()) {
                        val srcW = effectiveAttachedImage.width
                        val srcH = effectiveAttachedImage.height
                        val left = ((reg.xNorm - reg.widthNorm * 0.5f) * srcW).toInt().coerceIn(0, (srcW - 4).coerceAtLeast(0))
                        val top = ((reg.yNorm - reg.heightNorm * 0.5f) * srcH).toInt().coerceIn(0, (srcH - 4).coerceAtLeast(0))
                        val rw = (reg.widthNorm * srcW).toInt().coerceIn(4, srcW - left)
                        val rh = (reg.heightNorm * srcH).toInt().coerceIn(4, srcH - top)
                        val cropped = Bitmap.createBitmap(effectiveAttachedImage, left, top, rw, rh)
                        val finalRegionBmp = if (reg.removeBg) {
                            BestQualityEngineSelector.removeBackgroundBestQuality(
                                context = ctx,
                                source = cropped,
                                config = config,
                                mode = AiCutoutMode.AUTO_SUBJECT,
                                edgeRefine = 2,
                                preferCloudIfConfigured = config.bgApiKey.isNotBlank()
                            ).getOrNull()?.bitmap ?: cropped
                        } else cropped
                        val savedReg = BitmapUtils.saveBitmapAsProjectAsset(ctx, finalRegionBmp)
                        if (finalRegionBmp !== cropped && !finalRegionBmp.isRecycled) finalRegionBmp.recycle()
                        if (!cropped.isRecycled) cropped.recycle()
                        if (savedReg != null) preparedRegionPaths[reg] = savedReg
                    }
                }

            if (res.actions.isNotEmpty()) {
                commitProjectChange { cur ->
                    var nextBg = cur.background
                    val list = cur.layers.toMutableList()
                    var selId = cur.selectedLayerId
                    var nextCanvasW = cur.canvasWidth
                    var nextCanvasH = cur.canvasHeight
                    val replaceLayerIdx = if (decomposeTargetLayer != null) {
                        list.indexOfFirst { it.id == decomposeTargetLayer.id }
                    } else -1
                    var insertOffset = replaceLayerIdx
                    val decomposedAdded = ArrayList<CanvasLayer>()

                    fun findTargetIndex(targetName: String?, wantText: Boolean): Int {
                        if (!targetName.isNullOrBlank()) {
                            val byName = list.indexOfLast { it.name.contains(targetName, true) && (!wantText || it is TextLayer) }
                            if (byName >= 0) return byName
                        }
                        val curIdx = list.indexOfFirst { it.id == selId }
                        if (curIdx >= 0 && (!wantText || list[curIdx] is TextLayer)) return curIdx
                        return if (wantText) list.indexOfLast { it is TextLayer } else list.lastIndex
                    }

                    for (act in res.actions) {
                        when (act) {
                            is AiDesignAction.ClearCanvas -> if (act.clearLayers && decomposeTargetLayer == null) {
                                list.clear(); selId = null
                                nextCanvasW = targetCanvasW; nextCanvasH = targetCanvasH
                            }
                            is AiDesignAction.SetBackgroundColor -> if (decomposeTargetLayer == null) {
                                nextBg = CanvasBackground.SolidColor(parseHexSafe(act.hexColor, 0xFF111827.toInt()))
                            }
                            is AiDesignAction.AddShape -> {
                                val sType = runCatching { ShapeType.valueOf(act.shapeType.uppercase()) }.getOrDefault(ShapeType.RECTANGLE)
                                val (wx, wy) = mapWorldPoint(act.xNorm.coerceIn(0f, 1f), act.yNorm.coerceIn(0f, 1f))
                                val fillCol = parseHexSafe(act.hexColor, 0xFF2680EB.toInt())
                                val fillGrad = act.gradientHexEnd?.let { gEnd ->
                                    GradientConfig(
                                        startColor = fillCol,
                                        endColor = parseHexSafe(gEnd, fillCol),
                                        type = GradientType.LINEAR,
                                        angleDegrees = act.gradientAngle
                                    )
                                }
                                val sl = ShapeLayer(
                                    name = sType.displayName,
                                    x = wx,
                                    y = wy,
                                    width = (act.widthNorm.coerceIn(0.04f, 1.4f) * frameW),
                                    height = (act.heightNorm.coerceIn(0.02f, 1.4f) * frameH),
                                    rotation = act.rotation + frameRot,
                                    opacity = (act.opacity * (decomposeTargetLayer?.opacity ?: 1f)).coerceIn(0.05f, 1f),
                                    parentGroupId = decomposeTargetLayer?.parentGroupId,
                                    shapeType = sType,
                                    fillColor = fillCol,
                                    fillGradient = fillGrad,
                                    cornerRadius = act.cornerRadius.coerceIn(0f, 200f)
                                )
                                if (decomposeTargetLayer != null) decomposedAdded.add(sl) else list.add(sl)
                                selId = sl.id
                            }
                            is AiDesignAction.AddText -> {
                                val align = when (act.alignment.uppercase()) {
                                    "LEFT" -> TextAlignMode.LEFT
                                    "RIGHT" -> TextAlignMode.RIGHT
                                    "JUSTIFY" -> TextAlignMode.JUSTIFY
                                    "JUSTIFY_CENTER" -> TextAlignMode.JUSTIFY_CENTER
                                    "JUSTIFY_RIGHT" -> TextAlignMode.JUSTIFY_RIGHT
                                    "JUSTIFY_ALL" -> TextAlignMode.JUSTIFY_ALL
                                    else -> TextAlignMode.CENTER
                                }
                                val (wx, wy) = mapWorldPoint(act.xNorm.coerceIn(0.04f, 0.96f), act.yNorm.coerceIn(0.04f, 0.96f))
                                val fillCol = parseHexSafe(act.hexColor, 0xFFFFFFFF.toInt())
                                val gradCfg = act.gradientHexEnd?.let { gEnd ->
                                    val endCol = parseHexSafe(gEnd, fillCol)
                                    GradientConfig(
                                        startColor = fillCol,
                                        endColor = endCol,
                                        type = GradientType.LINEAR,
                                        angleDegrees = 90f
                                    )
                                }
                                val strokeCfg = if (!act.strokeHex.isNullOrBlank() && act.strokeWidth > 0.4f) {
                                    StrokeConfig(enabled = true, color = parseHexSafe(act.strokeHex, 0xFF000000.toInt()), width = act.strokeWidth.coerceIn(1f, 36f))
                                } else StrokeConfig()
                                val matchedFont = matchAiFontKey(act.text, act.fontFamilyHint, act.isBold, act.isItalic, act.weightHint)
                                val draft = TextLayer(
                                    name = act.text.lineSequence().firstOrNull()?.take(20) ?: "AI Text",
                                    x = wx,
                                    y = wy,
                                    width = (act.widthNorm.coerceIn(0.16f, 0.96f) * frameW),
                                    height = 160f,
                                    rotation = act.rotation + frameRot,
                                    opacity = decomposeTargetLayer?.opacity ?: 1f,
                                    parentGroupId = decomposeTargetLayer?.parentGroupId,
                                    text = act.text,
                                    fontKey = matchedFont,
                                    fontSize = (act.fontSize * (frameH / analysisH.coerceAtLeast(1).toFloat())).coerceIn(14f, 320f),
                                    color = fillCol,
                                    gradient = gradCfg,
                                    isBold = act.isBold,
                                    isItalic = act.isItalic,
                                    fontWeight = act.weightHint,
                                    letterSpacing = act.letterSpacing,
                                    alignment = align,
                                    lineSpacing = act.lineSpacing.coerceIn(0.7f, 2.5f),
                                    stroke = strokeCfg,
                                    shadow = if (act.shadowEnabled) ShadowConfig(enabled = true, blurRadius = 10f, offsetX = 0f, offsetY = 4f, color = parseHexSafe(act.shadowHex, 0xAA000000.toInt())) else ShadowConfig()
                                )
                                val measured = draft.copy(height = CanvasRenderer.measureTextLayerHeight(draft))
                                if (decomposeTargetLayer != null) decomposedAdded.add(measured) else list.add(measured)
                                selId = measured.id
                            }
                            is AiDesignAction.UpdateSelectedText -> {
                                val idx = findTargetIndex(act.targetName, wantText = true)
                                val curL = list.getOrNull(idx) as? TextLayer
                                if (curL != null) {
                                    val u = curL.copy(
                                        text = act.text ?: curL.text,
                                        color = act.hexColor?.let { parseHexSafe(it, curL.color) } ?: curL.color,
                                        fontSize = act.fontSize?.coerceIn(12f, 320f) ?: curL.fontSize,
                                        lineSpacing = act.lineSpacing?.coerceIn(0.65f, 2.8f) ?: curL.lineSpacing,
                                        letterSpacing = act.letterSpacing?.coerceIn(-0.2f, 1.0f) ?: curL.letterSpacing,
                                        isBold = act.isBold ?: curL.isBold
                                    )
                                    list[idx] = u.copy(height = CanvasRenderer.measureTextLayerHeight(u))
                                }
                            }
                            is AiDesignAction.UpdateSelectedTransform -> {
                                val idx = findTargetIndex(act.targetName, wantText = false)
                                val curL = list.getOrNull(idx)
                                if (curL != null) {
                                    val t = curL.withTransform(
                                        x = act.xNorm?.let { it * cw } ?: curL.x,
                                        y = act.yNorm?.let { it * ch } ?: curL.y,
                                        scaleX = act.scale ?: curL.scaleX,
                                        scaleY = act.scale ?: curL.scaleY,
                                        rotation = act.rotation ?: curL.rotation
                                    )
                                    list[idx] = if (act.opacity != null) t.withCommon(opacity = act.opacity.coerceIn(0.05f, 1f)) else t
                                }
                            }
                            is AiDesignAction.MoveSelectedRelative -> {
                                val idx = findTargetIndex(act.targetName, wantText = false)
                                val curL = list.getOrNull(idx)
                                if (curL != null) {
                                    list[idx] = curL.withTransform(x = curL.x + act.dxPx, y = curL.y + act.dyPx)
                                }
                            }
                            is AiDesignAction.ScaleSelectedRelative -> {
                                val idx = findTargetIndex(act.targetName, wantText = false)
                                val curL = list.getOrNull(idx)
                                if (curL != null) {
                                    val f = act.factor.coerceIn(0.2f, 4f)
                                    list[idx] = curL.withTransform(scaleX = (curL.scaleX * f).coerceIn(0.1f, 10f), scaleY = (curL.scaleY * f).coerceIn(0.1f, 10f))
                                }
                            }
                            is AiDesignAction.RotateSelectedRelative -> {
                                val idx = findTargetIndex(act.targetName, wantText = false)
                                val curL = list.getOrNull(idx)
                                if (curL != null) {
                                    list[idx] = curL.withTransform(rotation = (curL.rotation + act.deltaDeg) % 360f)
                                }
                            }
                            is AiDesignAction.DuplicateSelected -> needDuplicate = true
                            is AiDesignAction.ReorderSelected -> reorderFront = act.toFront
                            is AiDesignAction.DeleteSelected -> if (selId != null) {
                                list.removeAll { it.id == selId }
                                selId = list.lastOrNull()?.id
                            }
                            is AiDesignAction.GenerateImage -> if (act.prompt.isNotBlank()) pendingImgJobs.add(act)
                            is AiDesignAction.ApplyBlur -> blurRadiusReq = act.radius
                            is AiDesignAction.AdjustSelectedImage -> {
                                val idx = findTargetIndex(null, wantText = false)
                                val curImg = list.getOrNull(idx) as? ImageLayer
                                if (curImg != null) {
                                    val a = curImg.adjustments
                                    list[idx] = curImg.copy(
                                        adjustments = a.copy(
                                            exposure = act.exposure?.coerceIn(-100f, 100f) ?: a.exposure,
                                            contrast = act.contrast?.coerceIn(-100f, 100f) ?: a.contrast,
                                            saturation = act.saturation?.coerceIn(-100f, 100f) ?: a.saturation,
                                            hue = act.hue?.coerceIn(-180f, 180f) ?: a.hue
                                        )
                                    )
                                }
                            }
                            is AiDesignAction.SetSelectedStroke -> {
                                val idx = findTargetIndex(null, wantText = false)
                                val curL = list.getOrNull(idx)
                                if (curL != null) {
                                    list[idx] = curL.withCommon(
                                        stroke = StrokeConfig(
                                            enabled = act.enabled,
                                            color = parseHexSafe(act.hexColor, 0xFFFFFFFF.toInt()),
                                            width = act.width.coerceIn(1f, 60f)
                                        )
                                    )
                                }
                            }
                            is AiDesignAction.SetSelectedShadow -> {
                                val idx = findTargetIndex(null, wantText = false)
                                val curL = list.getOrNull(idx)
                                if (curL != null) {
                                    list[idx] = curL.withCommon(
                                        shadow = ShadowConfig(
                                            enabled = act.enabled,
                                            color = parseHexSafe(act.hexColor, 0xBB000000.toInt()),
                                            blurRadius = act.blurRadius.coerceIn(1f, 60f),
                                            offsetX = 0f,
                                            offsetY = 6f
                                        )
                                    )
                                }
                            }
                            is AiDesignAction.FlipSelected -> {
                                val idx = findTargetIndex(null, wantText = false)
                                val curL = list.getOrNull(idx)
                                if (curL != null) {
                                    list[idx] = curL.withTransform(
                                        scaleX = if (act.horizontal) -curL.scaleX else curL.scaleX,
                                        scaleY = if (!act.horizontal) -curL.scaleY else curL.scaleY
                                    )
                                }
                            }
                            is AiDesignAction.SetSelectedCircleMask -> {
                                val idx = findTargetIndex(null, wantText = false)
                                val curImg = list.getOrNull(idx) as? ImageLayer
                                if (curImg != null) {
                                    list[idx] = curImg.copy(
                                        shapeMask = if (act.enabled) {
                                            ShapeMaskConfig(
                                                type = ShapeMaskType.CIRCLE,
                                                centerX = 0.5f, centerY = 0.5f,
                                                width = 1f, height = 1f, feather = 0f
                                            )
                                        } else ShapeMaskConfig()
                                    )
                                }
                            }
                            is AiDesignAction.RemoveSelectedBgApi -> needBgRemove = true
                            is AiDesignAction.EditSelectedImage -> {
                                if (act.instruction.isNotBlank()) pendingEditInstruction = act.instruction
                            }
                            is AiDesignAction.UpdateSelectedColor -> {
                                val idx = findTargetIndex(null, false)
                                if (idx >= 0) {
                                    val cInt = parseHexSafe(act.hexColor, 0xFFFFFFFF.toInt())
                                    list[idx] = when (val target = list[idx]) {
                                        is ShapeLayer -> target.copy(fillColor = cInt)
                                        is TextLayer -> target.copy(color = cInt, gradient = null)
                                        else -> target
                                    }
                                }
                            }
                            is AiDesignAction.ExtractPosterBackground -> {
                                val bgCol = parseHexSafe(act.fallbackHexColor, 0xFF111827.toInt())
                                val bgPath = preparedBgPath
                                if (decomposeTargetLayer != null) {
                                    if (bgPath != null) {
                                        val bgLayer = ImageLayer(
                                            name = "${decomposeTargetLayer.name} (BG)",
                                            x = frameCx, y = frameCy, width = frameW, height = frameH,
                                            rotation = frameRot,
                                            opacity = decomposeTargetLayer.opacity,
                                            parentGroupId = decomposeTargetLayer.parentGroupId,
                                            imagePath = bgPath
                                        )
                                        decomposedAdded.add(0, bgLayer)
                                        selId = bgLayer.id
                                    } else {
                                        val bgShape = ShapeLayer(
                                            name = "${decomposeTargetLayer.name} (BG)",
                                            x = frameCx, y = frameCy, width = frameW, height = frameH,
                                            rotation = frameRot,
                                            opacity = decomposeTargetLayer.opacity,
                                            parentGroupId = decomposeTargetLayer.parentGroupId,
                                            shapeType = ShapeType.RECTANGLE,
                                            fillColor = bgCol
                                        )
                                        decomposedAdded.add(0, bgShape)
                                        selId = bgShape.id
                                    }
                                } else {
                                    nextBg = CanvasBackground.SolidColor(bgCol)
                                    if (bgPath != null) {
                                        val bgLayer = ImageLayer(
                                            name = "Editable Background",
                                            x = cw / 2f, y = ch / 2f, width = cw, height = ch, imagePath = bgPath
                                        )
                                        list.add(0, bgLayer)
                                        selId = bgLayer.id
                                    }
                                }
                            }
                            is AiDesignAction.ExtractPosterRegion -> {
                                val regPath = preparedRegionPaths[act]
                                if (regPath != null) {
                                    val (wx, wy) = mapWorldPoint(act.xNorm.coerceIn(0.02f, 0.98f), act.yNorm.coerceIn(0.02f, 0.98f))
                                    val rl = ImageLayer(
                                        name = act.name.ifBlank { "Subject" },
                                        x = wx,
                                        y = wy,
                                        width = (act.widthNorm.coerceIn(0.05f, 1.2f) * frameW),
                                        height = (act.heightNorm.coerceIn(0.05f, 1.2f) * frameH),
                                        rotation = frameRot,
                                        opacity = decomposeTargetLayer?.opacity ?: 1f,
                                        parentGroupId = decomposeTargetLayer?.parentGroupId,
                                        imagePath = regPath
                                    )
                                    if (decomposeTargetLayer != null) decomposedAdded.add(rl) else list.add(rl)
                                    selId = rl.id
                                }
                            }
                        }
                    }
                    if (decomposeTargetLayer != null && decomposedAdded.isNotEmpty() && replaceLayerIdx in list.indices) {
                        list.removeAt(replaceLayerIdx)
                        list.addAll(replaceLayerIdx, decomposedAdded)
                    }
                    cur.copy(canvasWidth = nextCanvasW, canvasHeight = nextCanvasH, background = nextBg, layers = list, selectedLayerId = selId)
                }
            }

            if (needDuplicate) _project.value.selectedLayerId?.let { duplicateLayer(it) }
            if (reorderFront != null) {
                _project.value.selectedLayerId?.let { if (reorderFront == true) bringToFront(it) else sendToBack(it) }
            }

            for (imgJob in pendingImgJobs) {
                val imgCfg = if (config.provider == AiProvider.AUTO) {
                    val gem = AiStudioEngine.loadConfigForProvider(ctx, AiProvider.GEMINI)
                    if (gem.apiKey.isNotBlank()) gem else config
                } else config
                val reqW = (imgJob.widthNorm.coerceIn(0.2f, 1f) * cw).toInt().coerceIn(512, 1280)
                val reqH = (imgJob.heightNorm.coerceIn(0.2f, 1f) * ch).toInt().coerceIn(512, 1280)
                val imgRes = AiStudioEngine.generateAiImage(imgCfg, imgJob.prompt, reqW, reqH)
                val bmp = imgRes.getOrNull()
                if (bmp != null) {
                    val saved = BitmapUtils.saveBitmapAsProjectAsset(ctx, bmp)
                    if (!bmp.isRecycled) bmp.recycle()
                    if (saved != null) {
                        val il = ImageLayer(
                            name = "AI Image",
                            x = imgJob.xNorm.coerceIn(0.1f, 0.9f) * cw,
                            y = imgJob.yNorm.coerceIn(0.1f, 0.9f) * ch,
                            width = (imgJob.widthNorm.coerceIn(0.15f, 1f) * cw),
                            height = (imgJob.heightNorm.coerceIn(0.15f, 1f) * ch),
                            imagePath = saved
                        )
                        commitProjectChange { c -> c.copy(layers = c.layers + il, selectedLayerId = il.id) }
                        BitmapUtils.notifyAsyncUpdate()
                    }
                } else {
                    val errTxt = imgRes.exceptionOrNull()?.message ?: "Image generation failed"
                    appendAiChat(AiChatMessage(isUser = false, text = "Image Gen Error: $errTxt", isError = true))
                }
            }

            if (pendingEditInstruction != null) {
                val editLayer = (_project.value.selectedLayer as? ImageLayer)
                    ?: (_project.value.layers.lastOrNull { it is ImageLayer } as? ImageLayer)
                val editSrc = effectiveAttachedImage ?: editLayer?.let {
                    withContext(Dispatchers.IO) { BitmapUtils.getCachedBitmap(it.imagePath, 1280, allowSyncDecode = true) }
                }
                if (editSrc != null) {
                    val gemCfg = if (config.provider == AiProvider.GEMINI && config.apiKey.isNotBlank()) config
                    else AiStudioEngine.loadConfigForProvider(ctx, AiProvider.GEMINI)
                    val editInst = pendingEditInstruction
                    val editRes = if (editInst != null) AiStudioEngine.editImageWithGemini(gemCfg, editSrc, editInst) else Result.failure(IllegalStateException("Missing edit instruction"))
                    val editedBmp = editRes.getOrNull()
                    if (editedBmp != null) {
                        val savedEd = BitmapUtils.saveBitmapAsProjectAsset(ctx, editedBmp)
                        if (!editedBmp.isRecycled) editedBmp.recycle()
                        if (savedEd != null) {
                            if (editLayer != null) {
                                commitProjectChange { c ->
                                    c.copy(layers = c.layers.map { if (it.id == editLayer.id && it is ImageLayer) it.copy(imagePath = savedEd) else it })
                                }
                            } else {
                                val il = ImageLayer(name = "AI Edited", x = cw / 2f, y = ch / 2f, width = cw * 0.9f, height = ch * 0.9f, imagePath = savedEd)
                                commitProjectChange { c -> c.copy(layers = c.layers + il, selectedLayerId = il.id) }
                            }
                            BitmapUtils.notifyAsyncUpdate()
                        }
                    } else {
                        val errTxt = editRes.exceptionOrNull()?.message ?: "Image edit requires a Google Gemini API key"
                        appendAiChat(AiChatMessage(isUser = false, text = "Image Edit Error: $errTxt", isError = true))
                    }
                }
            }

                appendAiChat(
                    AiChatMessage(
                        isUser = false,
                        text = res.message,
                        steps = listOf(AiChatStep(res.stepSummary, elapsed)),
                        telemetryBadge = res.telemetry?.formatBadge()
                    )
                )
                _ui.update { it.copy(aiBusy = false, aiStatusMessage = res.message) }
                if (needBgRemove) removeSelectedBgWithApi(config)
                blurRadiusReq?.let { blurSelectedImageForAi(it) }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val errMsg = "AI error: ${t.message ?: "unexpected failure"}"
                appendAiChat(AiChatMessage(isUser = false, text = errMsg, isError = true))
                _ui.update { it.copy(aiBusy = false, aiStatusMessage = null, snackbarMessage = errMsg) }
            }
        }
    }

    fun generateAiImageLayer(prompt: String, config: AiConfig) {
        runAiDesignCommand("generate image: $prompt", config, null)
    }

    fun applyAi4KUpscaledToCanvas(bitmapPath: String, targetLayerId: String?) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                val bmp = BitmapUtils.decodeFileSafe(bitmapPath, 3840) ?: return@withContext null
                val res = BitmapUtils.saveBitmapAsProjectAsset(ctx, bmp)
                if (!bmp.isRecycled) bmp.recycle()
                res
            }
            if (savedPath != null) {
                val targetExists = targetLayerId != null && _project.value.layers.any { it.id == targetLayerId && it is ImageLayer }
                if (targetExists && targetLayerId != null) {
                    commitProjectChange(recordHistory = true) { state ->
                        state.copy(
                            layers = state.layers.map { l ->
                                if (l.id == targetLayerId && l is ImageLayer) l.copy(imagePath = savedPath) else l
                            }
                        )
                    }
                } else {
                    addImageAssetLayer(savedPath, "4K Upscaled")
                }
                BitmapUtils.notifyAsyncUpdate()
                showMessage("4K Upscaled image applied to canvas!")
            } else {
                showMessage("Could not load 4K file")
            }
        }
    }

    fun downloadAi4KToGallery(bitmapPath: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                val bmp = BitmapUtils.decodeFileSafe(bitmapPath, 3840)
                    ?: return@withContext Result.failure<String>(IllegalStateException("4K file not found"))
                val saved = Tiled4KUpscaler.save4KToPictures(ctx, bmp)
                if (!bmp.isRecycled) bmp.recycle()
                saved
            }
            val msg = res.getOrNull()?.let { "Saved 4K: $it" } ?: (res.exceptionOrNull()?.message ?: "Save failed")
            showMessage(msg)
        }
    }

    fun blurSelectedImageForAi(radius: Int = 16) {
        val layer = (_project.value.selectedLayer as? ImageLayer)
            ?: (_project.value.layers.lastOrNull { it is ImageLayer } as? ImageLayer)
            ?: run {
                appendAiChat(AiChatMessage(isUser = false, text = "Select an image layer first to blur.", isError = true))
                return
            }
        val ctx = getApplication<Application>()
        _ui.update { it.copy(aiBusy = true) }
        val t0 = System.currentTimeMillis()
        viewModelScope.launch {
            val outPath = withContext(Dispatchers.Default) {
                val src = BitmapUtils.getCachedBitmap(layer.imagePath, 1440, allowSyncDecode = true) ?: return@withContext null
                val blurred = AiStudioEngine.fastBoxBlur(src, radius)
                val saved = BitmapUtils.saveBitmapAsProjectAsset(ctx, blurred)
                if (!blurred.isRecycled) blurred.recycle()
                saved
            }
            val elapsed = String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000f)
            if (outPath != null) {
                commitProjectChange { c ->
                    c.copy(layers = c.layers.map { if (it.id == layer.id && it is ImageLayer) it.copy(imagePath = outPath) else it })
                }
                BitmapUtils.notifyAsyncUpdate()
                appendAiChat(AiChatMessage(isUser = false, text = "Blurred '${layer.name}'.", steps = listOf(AiChatStep("Applied blur", elapsed))))
            }
            _ui.update { it.copy(aiBusy = false) }
        }
    }

    fun removeSelectedBgWithApi(config: AiConfig) {
        val layer = (_project.value.selectedLayer as? ImageLayer)
            ?: (_project.value.layers.lastOrNull { it is ImageLayer } as? ImageLayer)
            ?: run {
                appendAiChat(AiChatMessage(isUser = false, text = "Select an Image Layer first to remove its background.", isError = true))
                return
            }
        val ctx = getApplication<Application>()
        _ui.update { it.copy(aiBusy = true) }
        val t0 = System.currentTimeMillis()
        viewModelScope.launch {
            try {
                val src = withContext(Dispatchers.IO) { BitmapUtils.getCachedBitmap(layer.imagePath, 1440, allowSyncDecode = true) }
                if (src == null) { _ui.update { it.copy(aiBusy = false) }; return@launch }
                val bgRes = BestQualityEngineSelector.removeBackgroundBestQuality(
                    context = ctx,
                    source = src,
                    config = config,
                    mode = AiCutoutMode.AUTO_SUBJECT,
                    edgeRefine = 2,
                    preferCloudIfConfigured = config.bgApiKey.isNotBlank()
                ).getOrNull()
                val outBmp = bgRes?.bitmap
                val engineLabel = bgRes?.engineLabel ?: "On-Device Cutout"
                val elapsed = String.format(java.util.Locale.US, "%.1fs", (System.currentTimeMillis() - t0) / 1000f)
                if (outBmp != null) {
                    val saved = BitmapUtils.saveBitmapAsProjectAsset(ctx, outBmp)
                    if (!outBmp.isRecycled) outBmp.recycle()
                    if (saved != null) {
                        commitProjectChange { c ->
                            c.copy(layers = c.layers.map { if (it.id == layer.id && it is ImageLayer) it.copy(imagePath = saved) else it })
                        }
                        BitmapUtils.notifyAsyncUpdate()
                        val note = "Background removed ($engineLabel)!"
                        appendAiChat(AiChatMessage(isUser = false, text = note, steps = listOf(AiChatStep("Removed BG • $engineLabel", elapsed))))
                        _ui.update { it.copy(aiBusy = false, snackbarMessage = "Background removed!") }
                        return@launch
                    }
                }
            } catch (t: Throwable) {
                val msg = if (t is OutOfMemoryError) "Image too large for RAM — try again or use Cloud BG API." else (t.message ?: "BG removal error")
                appendAiChat(AiChatMessage(isUser = false, text = msg, isError = true))
                _ui.update { it.copy(snackbarMessage = msg) }
            } finally {
                _ui.update { it.copy(aiBusy = false) }
            }
        }
    }

    private inline fun <reified T : CanvasLayer> countLayersOfType(): Int {
        return _project.value.layers.count { it is T }
    }

    fun convertLayerToBezierPenTool(layerId: String) {
        val state = _project.value
        val target = state.layers.firstOrNull { it.id == layerId } ?: return
        when (target) {
            is BezierLayer -> {
                toolSnapshot = state
                _project.update { it.copy(selectedLayerId = target.id) }
                _ui.update {
                    it.copy(
                        activeTab = BottomTab.ELEMENTS,
                        activeTool = ToolKey.BEZIER_EDITOR,
                        isDrawMode = false,
                        bezierTextMode = false,
                        selectedBezierNodeIdx = 0,
                        bezierEditMode = 0
                    )
                }
            }
            is ShapeLayer -> {
                val nodes = buildBezierNodesForShape(target)
                val bezier = BezierLayer(
                    name = "${target.name} (Path)",
                    x = target.x,
                    y = target.y,
                    width = target.width,
                    height = target.height,
                    scaleX = target.scaleX,
                    scaleY = target.scaleY,
                    rotation = target.rotation,
                    opacity = target.opacity,
                    isVisible = target.isVisible,
                    isLocked = target.isLocked,
                    rotateX = target.rotateX,
                    rotateY = target.rotateY,
                    perspectiveX = target.perspectiveX,
                    perspectiveY = target.perspectiveY,
                    perspective = target.perspective,
                    shadow = target.shadow,
                    stroke = target.stroke,
                    emboss = target.emboss,
                    isClippedToBelow = target.isClippedToBelow,
                    blendMode = target.blendMode,
                    parentGroupId = target.parentGroupId,
                    nodes = nodes,
                    isClosed = true,
                    fillColor = target.fillColor,
                    fillGradient = target.fillGradient,
                    fillEnabled = true,
                    textOnPathEnabled = false
                )
                commitProjectChange { cur ->
                    cur.copy(
                        layers = cur.layers.map { if (it.id == target.id) bezier else it },
                        selectedLayerId = bezier.id
                    )
                }
                toolSnapshot = _project.value
                _ui.update {
                    it.copy(
                        activeTab = BottomTab.ELEMENTS,
                        activeTool = ToolKey.BEZIER_EDITOR,
                        isDrawMode = false,
                        bezierTextMode = false,
                        selectedBezierNodeIdx = 0,
                        bezierEditMode = 0,
                        snackbarMessage = "Converted to Pen Tool path — drag points to edit"
                    )
                }
            }
            is VectorLayer -> {
                val createdBeziers = convertVectorToBeziers(target, overrideParentGroupId = target.parentGroupId)
                if (createdBeziers.isEmpty()) return
                if (createdBeziers.size == 1) {
                    val single = createdBeziers.first()
                    commitProjectChange { cur ->
                        cur.copy(
                            layers = cur.layers.map { if (it.id == target.id) single else it },
                            selectedLayerId = single.id
                        )
                    }
                } else {
                    val grp = GroupLayer(
                        name = "${target.name} (Paths)",
                        x = target.x,
                        y = target.y,
                        width = target.width,
                        height = target.height,
                        scaleX = target.scaleX,
                        scaleY = target.scaleY,
                        rotation = target.rotation,
                        opacity = target.opacity,
                        isVisible = target.isVisible,
                        parentGroupId = target.parentGroupId,
                        isExpanded = true
                    )
                    val children = createdBeziers.map { it.copy(parentGroupId = grp.id) }
                    val firstId = children.first().id
                    commitProjectChange { cur ->
                        val next = ArrayList<CanvasLayer>(cur.layers.size + children.size)
                        for (l in cur.layers) {
                            if (l.id == target.id) {
                                next.add(grp)
                                next.addAll(children)
                            } else next.add(l)
                        }
                        cur.copy(layers = next, selectedLayerId = firstId)
                    }
                }
                toolSnapshot = _project.value
                _ui.update {
                    it.copy(
                        activeTab = BottomTab.ELEMENTS,
                        activeTool = ToolKey.BEZIER_EDITOR,
                        isDrawMode = false,
                        bezierTextMode = false,
                        selectedBezierNodeIdx = 0,
                        bezierEditMode = 0,
                        snackbarMessage = if (createdBeziers.size == 1) {
                            "Vector opened in Pen Tool — edit points freely"
                        } else {
                            "Converted ${createdBeziers.size} paths to editable Pen nodes"
                        }
                    )
                }
            }
            is GroupLayer -> {
                val children = state.layers.filter { it.parentGroupId == target.id }
                val hasEditableVectorOrBezier = children.any { it is VectorLayer || it is BezierLayer }
                if (!hasEditableVectorOrBezier) {
                    showMessage("Group has no vector paths to edit")
                    return
                }
                var firstBezierId: String? = null
                val hadVectors = children.any { it is VectorLayer }
                if (hadVectors) {
                    commitProjectChange { cur ->
                        val expandedGrp = target.copy(isExpanded = true)
                        val next = ArrayList<CanvasLayer>(cur.layers.size + 8)
                        for (l in cur.layers) {
                            when {
                                l.id == target.id -> next.add(expandedGrp)
                                l.parentGroupId == target.id && l is VectorLayer -> {
                                    val conv = convertVectorToBeziers(l, overrideParentGroupId = target.id)
                                    if (conv.isNotEmpty()) {
                                        if (firstBezierId == null) firstBezierId = conv.first().id
                                        next.addAll(conv)
                                    } else {
                                        next.add(l)
                                    }
                                }
                                l.parentGroupId == target.id && l is BezierLayer -> {
                                    if (firstBezierId == null) firstBezierId = l.id
                                    next.add(l)
                                }
                                else -> next.add(l)
                            }
                        }
                        cur.copy(layers = next, selectedLayerId = firstBezierId ?: target.id)
                    }
                } else {
                    firstBezierId = children.firstOrNull { it is BezierLayer }?.id
                    if (firstBezierId != null) {
                        _project.update { it.copy(selectedLayerId = firstBezierId) }
                    }
                }
                if (firstBezierId != null) {
                    toolSnapshot = _project.value
                    _ui.update {
                        it.copy(
                            activeTab = BottomTab.ELEMENTS,
                            activeTool = ToolKey.BEZIER_EDITOR,
                            isDrawMode = false,
                            bezierTextMode = false,
                            selectedBezierNodeIdx = 0,
                            bezierEditMode = 0,
                            snackbarMessage = "Editing traced vector nodes — use Prev/Next Path"
                        )
                    }
                }
            }
            else -> Unit
        }
    }

    fun selectSiblingBezierInGroup(delta: Int) {
        val state = _project.value
        val cur = state.selectedLayer as? BezierLayer ?: return
        val gid = cur.parentGroupId ?: return
        val siblings = state.layers.filter { it is BezierLayer && it.parentGroupId == gid }
        if (siblings.size <= 1) return
        val curIdx = siblings.indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
        val nextIdx = (curIdx + delta + siblings.size) % siblings.size
        val nextLayer = siblings[nextIdx]
        _project.update { it.copy(selectedLayerId = nextLayer.id) }
        _ui.update {
            it.copy(
                activeTab = BottomTab.ELEMENTS,
                activeTool = ToolKey.BEZIER_EDITOR,
                bezierTextMode = false,
                selectedBezierNodeIdx = 0,
                bezierEditMode = 0
            )
        }
    }

    private fun convertVectorToBeziers(vec: VectorLayer, overrideParentGroupId: String?): List<BezierLayer> {
        val result = ArrayList<BezierLayer>()
        val sw = vec.sourceWidth.coerceAtLeast(1f)
        val sh = vec.sourceHeight.coerceAtLeast(1f)
        vec.paths.forEachIndexed { pathIdx, vp ->
            val contours = VectorizeEngine.svgPathToBezierContours(vp.svgPathData, sw, sh, maxNodesPerContour = 48)
            val fillCol = vec.fillColorOverride ?: vp.fillColor
            val stCfg = if (vec.stroke.enabled) vec.stroke else if (vp.strokeColor != null && vp.strokeWidth > 0f) {
                StrokeConfig(enabled = true, color = vp.strokeColor, width = vp.strokeWidth)
            } else StrokeConfig(enabled = false)
            if (contours.isEmpty() && pathIdx == 0) {
                val fallbackNodes = buildBezierNodesFromVector(vec)
                result.add(
                    BezierLayer(
                        name = "${vec.name} (Path)",
                        x = vec.x, y = vec.y, width = vec.width, height = vec.height,
                        scaleX = vec.scaleX, scaleY = vec.scaleY, rotation = vec.rotation,
                        opacity = vec.opacity, isVisible = vec.isVisible, isLocked = vec.isLocked,
                        rotateX = vec.rotateX, rotateY = vec.rotateY,
                        perspectiveX = vec.perspectiveX, perspectiveY = vec.perspectiveY,
                        perspective = vec.perspective, shadow = vec.shadow, stroke = stCfg,
                        emboss = vec.emboss, isClippedToBelow = vec.isClippedToBelow,
                        blendMode = vec.blendMode, parentGroupId = overrideParentGroupId,
                        nodes = fallbackNodes, isClosed = true,
                        fillColor = fillCol, fillGradient = null, fillEnabled = true,
                        textOnPathEnabled = false
                    )
                )
            } else {
                contours.forEach { (closed, nodes) ->
                    val label = if (vec.paths.size == 1 && contours.size == 1) "${vec.name} (Path)"
                    else "${vec.name} #${result.size + 1}"
                    result.add(
                        BezierLayer(
                            name = label,
                            x = vec.x, y = vec.y, width = vec.width, height = vec.height,
                            scaleX = vec.scaleX, scaleY = vec.scaleY, rotation = vec.rotation,
                            opacity = vec.opacity, isVisible = vec.isVisible, isLocked = vec.isLocked,
                            rotateX = vec.rotateX, rotateY = vec.rotateY,
                            perspectiveX = vec.perspectiveX, perspectiveY = vec.perspectiveY,
                            perspective = vec.perspective, shadow = vec.shadow, stroke = stCfg,
                            emboss = vec.emboss, isClippedToBelow = vec.isClippedToBelow,
                            blendMode = vec.blendMode, parentGroupId = overrideParentGroupId,
                            nodes = nodes, isClosed = closed,
                            fillColor = fillCol, fillGradient = null, fillEnabled = true,
                            textOnPathEnabled = false
                        )
                    )
                }
            }
        }
        return result
    }

    private fun buildBezierNodesForShape(shape: ShapeLayer): List<BezierNode> {
        fun corner(x: Float, y: Float) = BezierNode(x, y, x, y, x, y, isSmooth = false)
        fun regularPolyNodes(sides: Int): List<BezierNode> = List(sides) { i ->
            val a = -kotlin.math.PI / 2.0 + i * (2.0 * kotlin.math.PI / sides)
            corner((0.5 + 0.5 * kotlin.math.cos(a)).toFloat(), (0.5 + 0.5 * kotlin.math.sin(a)).toFloat())
        }
        fun starNodes(points: Int, innerR: Float): List<BezierNode> = List(points * 2) { i ->
            val r = if (i % 2 == 0) 0.5f else (0.5f * innerR)
            val a = -kotlin.math.PI / 2.0 + i * (kotlin.math.PI / points)
            corner((0.5 + r * kotlin.math.cos(a)).toFloat(), (0.5 + r * kotlin.math.sin(a)).toFloat())
        }

        return when (shape.shapeType) {
            ShapeType.CIRCLE -> {
                val k = 0.27614f
                listOf(
                    BezierNode(0.5f, 0.0f, 0.5f - k, 0.0f, 0.5f + k, 0.0f, true),
                    BezierNode(1.0f, 0.5f, 1.0f, 0.5f - k, 1.0f, 0.5f + k, true),
                    BezierNode(0.5f, 1.0f, 0.5f + k, 1.0f, 0.5f - k, 1.0f, true),
                    BezierNode(0.0f, 0.5f, 0.0f, 0.5f + k, 0.0f, 0.5f - k, true)
                )
            }
            ShapeType.TRIANGLE -> listOf(corner(0.5f, 0.0f), corner(1.0f, 1.0f), corner(0.0f, 1.0f))
            ShapeType.RIGHT_TRIANGLE -> listOf(corner(0.0f, 0.0f), corner(1.0f, 1.0f), corner(0.0f, 1.0f))
            ShapeType.DIAMOND -> listOf(corner(0.5f, 0.0f), corner(1.0f, 0.5f), corner(0.5f, 1.0f), corner(0.0f, 0.5f))
            ShapeType.PENTAGON -> regularPolyNodes(5)
            ShapeType.HEXAGON -> regularPolyNodes(6)
            ShapeType.OCTAGON -> regularPolyNodes(8)
            ShapeType.STAR -> starNodes(5, 0.42f)
            ShapeType.STAR_6 -> starNodes(6, 0.48f)
            ShapeType.STARBURST -> starNodes(12, 0.62f)
            ShapeType.HEART -> listOf(
                BezierNode(0.5f, 0.28f, 0.38f, 0.02f, 0.62f, 0.02f, false),
                BezierNode(0.95f, 0.34f, 0.96f, 0.08f, 0.92f, 0.60f, true),
                BezierNode(0.5f, 0.96f, 0.72f, 0.80f, 0.28f, 0.80f, false),
                BezierNode(0.05f, 0.34f, 0.08f, 0.60f, 0.04f, 0.08f, true)
            )
            ShapeType.ARROW -> listOf(
                corner(0.0f, 0.30f), corner(0.55f, 0.30f), corner(0.55f, 0.08f),
                corner(1.0f, 0.50f), corner(0.55f, 0.92f), corner(0.55f, 0.70f), corner(0.0f, 0.70f)
            )
            ShapeType.CROSS -> listOf(
                corner(0.35f, 0.0f), corner(0.65f, 0.0f), corner(0.65f, 0.35f), corner(1.0f, 0.35f),
                corner(1.0f, 0.65f), corner(0.65f, 0.65f), corner(0.65f, 1.0f), corner(0.35f, 1.0f),
                corner(0.35f, 0.65f), corner(0.0f, 0.65f), corner(0.0f, 0.35f), corner(0.35f, 0.35f)
            )
            ShapeType.SEMI_CIRCLE -> listOf(
                BezierNode(0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.45f, false),
                BezierNode(0.5f, 0.0f, 0.22f, 0.0f, 0.78f, 0.0f, true),
                BezierNode(1.0f, 1.0f, 1.0f, 0.45f, 1.0f, 1.0f, false)
            )
            else -> {
                val rx = (shape.cornerRadius / shape.width.coerceAtLeast(1f)).coerceIn(0f, 0.45f)
                val ry = (shape.cornerRadius / shape.height.coerceAtLeast(1f)).coerceIn(0f, 0.45f)
                if (rx > 0.02f || ry > 0.02f) {
                    val kx = rx * 0.552f
                    val ky = ry * 0.552f
                    listOf(
                        BezierNode(rx, 0f, rx - kx, 0f, rx, 0f, false),
                        BezierNode(1f - rx, 0f, 1f - rx, 0f, 1f - rx + kx, 0f, false),
                        BezierNode(1f, ry, 1f, ry - ky, 1f, ry, false),
                        BezierNode(1f, 1f - ry, 1f, 1f - ry, 1f, 1f - ry + ky, false),
                        BezierNode(1f - rx, 1f, 1f - rx + kx, 1f, 1f - rx, 1f, false),
                        BezierNode(rx, 1f, rx, 1f, rx - kx, 1f, false),
                        BezierNode(0f, 1f - ry, 0f, 1f - ry + ky, 0f, 1f - ry, false),
                        BezierNode(0f, ry, 0f, ry, 0f, ry - ky, false)
                    )
                } else {
                    listOf(corner(0f, 0f), corner(1f, 0f), corner(1f, 1f), corner(0f, 1f))
                }
            }
        }
    }

    private fun buildBezierNodesFromVector(vec: VectorLayer): List<BezierNode> {
        val rawPts = ArrayList<Pair<Float, Float>>()
        val sw = vec.sourceWidth.coerceAtLeast(1f)
        val sh = vec.sourceHeight.coerceAtLeast(1f)
        val pathStr = vec.paths.firstOrNull()?.svgPathData.orEmpty()
        if (pathStr.isNotBlank()) {
            val tokens = Regex("""[MmLlHhVvCcQqSsTtZz]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?""")
                .findAll(pathStr).map { it.value }.toList()
            var idx = 0
            var cmd = 'M'
            var cx = 0f; var cy = 0f
            fun nextF(): Float? = tokens.getOrNull(idx++)?.toFloatOrNull()
            while (idx < tokens.size) {
                val t = tokens[idx]
                if (t.length == 1 && t[0].isLetter()) {
                    cmd = t[0]; idx++
                    if (cmd == 'Z' || cmd == 'z') break
                    continue
                }
                when (cmd) {
                    'M', 'L' -> {
                        val x = nextF() ?: break; val y = nextF() ?: break
                        cx = x; cy = y; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f))
                        if (cmd == 'M') cmd = 'L'
                    }
                    'm', 'l' -> {
                        val dx = nextF() ?: break; val dy = nextF() ?: break
                        cx += dx; cy += dy; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f))
                        if (cmd == 'm') cmd = 'l'
                    }
                    'H' -> { cx = nextF() ?: break; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f)) }
                    'h' -> { cx += nextF() ?: break; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f)) }
                    'V' -> { cy = nextF() ?: break; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f)) }
                    'v' -> { cy += nextF() ?: break; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f)) }
                    'C' -> {
                        nextF(); nextF(); nextF(); nextF()
                        val x = nextF() ?: break; val y = nextF() ?: break
                        cx = x; cy = y; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f))
                    }
                    'c' -> {
                        nextF(); nextF(); nextF(); nextF()
                        val dx = nextF() ?: break; val dy = nextF() ?: break
                        cx += dx; cy += dy; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f))
                    }
                    'Q', 'S' -> {
                        nextF(); nextF()
                        val x = nextF() ?: break; val y = nextF() ?: break
                        cx = x; cy = y; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f))
                    }
                    'q', 's' -> {
                        nextF(); nextF()
                        val dx = nextF() ?: break; val dy = nextF() ?: break
                        cx += dx; cy += dy; rawPts.add((cx / sw).coerceIn(0f, 1f) to (cy / sh).coerceIn(0f, 1f))
                    }
                    else -> idx++
                }
            }
        }
        if (rawPts.size < 3) {
            return listOf(
                BezierNode(0f, 0f, 0f, 0f, 0f, 0f, false),
                BezierNode(1f, 0f, 1f, 0f, 1f, 0f, false),
                BezierNode(1f, 1f, 1f, 1f, 1f, 1f, false),
                BezierNode(0f, 1f, 0f, 1f, 0f, 1f, false)
            )
        }
        val maxNodes = 24
        val sampled = if (rawPts.size > maxNodes) {
            val step = rawPts.size.toFloat() / maxNodes.toFloat()
            List(maxNodes) { i -> rawPts[(i * step).toInt().coerceIn(0, rawPts.lastIndex)] }
        } else rawPts

        val n = sampled.size
        return List(n) { i ->
            val (px, py) = sampled[i]
            val (prevX, prevY) = sampled[(i - 1 + n) % n]
            val (nextX, nextY) = sampled[(i + 1) % n]
            val tx = (nextX - prevX) * 0.16f
            val ty = (nextY - prevY) * 0.16f
            BezierNode(
                x = px, y = py,
                c1x = (px - tx).coerceIn(0f, 1f), c1y = (py - ty).coerceIn(0f, 1f),
                c2x = (px + tx).coerceIn(0f, 1f), c2y = (py + ty).coerceIn(0f, 1f),
                isSmooth = true
            )
        }
    }

}
