package org.lumalab.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

@Immutable
data class CloudStickerItem(
    val fileName: String,
    val relPath: String,
    val thumbRelPath: String
)

@Immutable
data class CloudStickerFolder(
    val id: String,
    val rawPath: String,
    val displayName: String,
    val count: Int,
    val zipName: String,
    val zipBytes: Long,
    val previewThumbPaths: List<String>,
    val items: List<CloudStickerItem>
)

@Immutable
data class CloudStickerCategory(
    val id: String,
    val name: String,
    val totalCount: Int,
    val categoryZipName: String,
    val categoryZipBytes: Long,
    val folders: List<CloudStickerFolder>
)

@Immutable
data class FolderNode(
    val name: String,
    val fullPath: String,
    val pathSegments: List<String>,
    val subFolders: List<FolderNode>,
    val directItems: List<CloudStickerItem>,
    val leafFolders: List<CloudStickerFolder>,
    val totalStickerCount: Int,
    val totalBytes: Long,
    val previewThumbs: List<Pair<String, String>>,
    val isDownloaded: Boolean = false
)

@Immutable
data class CloudStickerCatalog(
    val version: Int,
    val repo: String,
    val releaseTag: String,
    val totalCount: Int,
    val totalBytes: Long,
    val thumbsZipName: String,
    val thumbsZipBytes: Long,
    val categories: List<CloudStickerCategory>
)

@Immutable
data class CloudAssetDownloadState(
    val isLoadingCatalog: Boolean = false,
    val isDownloadingThumbs: Boolean = false,
    val thumbsReady: Boolean = false,
    val catalogError: String? = null,
    val folderProgress: Map<String, Float> = emptyMap(),
    val categoryProgress: Map<String, Float> = emptyMap(),
    val isDownloadingAll: Boolean = false,
    val downloadAllProgress: Float = 0f,
    val activeItemRelPath: String? = null,
    val downloadedRevision: Int = 0
)

@Immutable
data class DownloadedFolderSummary(
    val categoryId: String,
    val categoryName: String,
    val folder: CloudStickerFolder,
    val downloadedCount: Int,
    val totalCount: Int,
    val storageBytes: Long,
    val folderSegs: List<String>
)

@Immutable
data class DownloadedCategorySummary(
    val category: CloudStickerCategory,
    val downloadedCount: Int,
    val totalCount: Int,
    val downloadedFolders: List<DownloadedFolderSummary>,
    val storageBytes: Long
)

@Immutable
data class DownloadedAssetsSnapshot(
    val categories: List<DownloadedCategorySummary> = emptyList(),
    val totalStickersBytes: Long = 0L,
    val tempThumbsCacheBytes: Long = 0L,
    val downloadsOtherBytes: Long = 0L,
    val customStickersBytes: Long = 0L,
    val customStickersCount: Int = 0,
    val totalDownloadedStickers: Int = 0
)

/**
 * Unified non-blocking cloud asset & temp-thumbnail cache engine.
 * - Loads manifest & 128px WebP temp thumbnails into `cacheDir/asset_thumbs/` on Dispatchers.IO (max 2 concurrent)
 * - Mirrors downloaded stickers to exact folder paths under `filesDir/stickers/<Category>/<SubFolder>/<file>.png`
 * - Mirrors other downloadable packs (e.g. backgrounds) under `filesDir/downloads/<type>/<category>/<file>`
 */
object AssetCacheManager {
    private const val REPO = "shamil-ai/lumalab-stickers"
    private const val RELEASE_TAG = "assets-v1"
    private const val RELEASE_BASE_URL = "https://github.com/$REPO/releases/download/$RELEASE_TAG"
    private const val MANIFEST_URL = "$RELEASE_BASE_URL/manifest.json"
    private const val RAW_BASE_URL = "https://raw.githubusercontent.com/$REPO/main"

    private const val PREFS_NAME = "lumalab_asset_cache_prefs"
    private const val KEY_AUTO_DOWNLOAD = "auto_download_enabled"
    private const val KEY_WIFI_ONLY = "auto_download_wifi_only"
    private const val MANIFEST_CACHE_FILE = "stickers_manifest_v1.json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadSemaphore = Semaphore(2)
    private val inFlightFetches = ConcurrentHashMap<String, Boolean>()
    private val localExistCache = ConcurrentHashMap<String, Boolean>()

    private val thumbMemoryCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>(if (BitmapUtils.isLowRamDevice) 4 * 1024 else 10 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    private val _catalog = MutableStateFlow<CloudStickerCatalog?>(null)
    val catalog: StateFlow<CloudStickerCatalog?> = _catalog.asStateFlow()

    private val _downloadState = MutableStateFlow(CloudAssetDownloadState())
    val downloadState: StateFlow<CloudAssetDownloadState> = _downloadState.asStateFlow()

    private val _autoDownloadEnabled = MutableStateFlow(true)
    val autoDownloadEnabled: StateFlow<Boolean> = _autoDownloadEnabled.asStateFlow()

    private val _wifiOnlyAutoDownload = MutableStateFlow(true)
    val wifiOnlyAutoDownload: StateFlow<Boolean> = _wifiOnlyAutoDownload.asStateFlow()

    @Volatile private var prefsInitialized = false
    @Volatile private var autoDownloadJob: Job? = null
    @Volatile private var allDownloadJob: Job? = null

    fun initPreferences(context: Context) {
        if (prefsInitialized) return
        prefsInitialized = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _autoDownloadEnabled.value = prefs.getBoolean(KEY_AUTO_DOWNLOAD, true)
        _wifiOnlyAutoDownload.value = prefs.getBoolean(KEY_WIFI_ONLY, true)
    }

    fun initPreferencesAsync(context: Context) {
        if (prefsInitialized) return
        val appCtx = context.applicationContext
        scope.launch {
            initPreferences(appCtx)
        }
    }

    fun setWifiOnlyAutoDownload(context: Context, wifiOnly: Boolean) {
        val appCtx = context.applicationContext
        initPreferences(appCtx)
        _wifiOnlyAutoDownload.value = wifiOnly
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_WIFI_ONLY, wifiOnly)
            .apply()
    }

    fun setAutoDownloadEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        initPreferences(appCtx)
        _autoDownloadEnabled.value = enabled
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_DOWNLOAD, enabled)
            .apply()
        if (enabled) {
            maybeStartBackgroundAutoDownload(appCtx)
        } else {
            autoDownloadJob?.cancel()
            autoDownloadJob = null
        }
    }

    fun stickersRootDir(context: Context): File =
        File(context.applicationContext.filesDir, "stickers").apply { mkdirs() }

    fun downloadsRootDir(context: Context, type: String, category: String = ""): File {
        val base = File(context.applicationContext.filesDir, "downloads/$type")
        val target = if (category.isBlank()) base else File(base, category)
        return target.apply { mkdirs() }
    }

    fun tempThumbsRootDir(context: Context): File =
        File(context.applicationContext.cacheDir, "asset_thumbs").apply { mkdirs() }

    fun localStickerFile(context: Context, relPath: String): File =
        File(stickersRootDir(context), relPath)

    fun localThumbFile(context: Context, thumbRelPath: String): File {
        val clean = thumbRelPath.removePrefix("_thumbs/").removePrefix("/")
        return File(File(tempThumbsRootDir(context), "stickers"), clean)
    }

    fun isStickerDownloaded(context: Context, relPath: String): Boolean {
        localExistCache[relPath]?.let { cached ->
            if (cached) return true
        }
        val f = localStickerFile(context, relPath)
        val ok = f.exists() && f.length() > 32L
        if (ok) localExistCache[relPath] = true
        return ok
    }

    fun isFolderDownloaded(context: Context, folder: CloudStickerFolder): Boolean {
        if (folder.items.isEmpty()) return false
        for (it in folder.items) {
            if (!isStickerDownloaded(context, it.relPath)) return false
        }
        return true
    }

    fun isCategoryDownloaded(context: Context, category: CloudStickerCategory): Boolean {
        if (category.folders.isEmpty()) return false
        for (f in category.folders) {
            if (!isFolderDownloaded(context, f)) return false
        }
        return true
    }

    fun isFolderNodeDownloaded(context: Context, node: FolderNode): Boolean {
        if (node.totalStickerCount <= 0) return false
        for (it in node.directItems) {
            if (!isStickerDownloaded(context, it.relPath)) return false
        }
        for (sub in node.subFolders) {
            if (!isFolderNodeDownloaded(context, sub)) return false
        }
        return true
    }

    fun buildCategoryFolderTree(category: CloudStickerCategory): FolderNode {
        class MutableNode(val name: String, val pathSegments: List<String>) {
            val children = LinkedHashMap<String, MutableNode>()
            val directItems = ArrayList<CloudStickerItem>()
            val directFolders = ArrayList<CloudStickerFolder>()
        }

        val root = MutableNode(category.name, emptyList())
        for (folder in category.folders) {
            val rawSegs = folder.rawPath.split('/').map { it.trim() }.filter { it.isNotBlank() }
            val relSegs = when {
                rawSegs.isNotEmpty() &&
                    (rawSegs.first().equals(category.name, ignoreCase = true) ||
                        rawSegs.first().equals(category.id, ignoreCase = true)) -> rawSegs.drop(1)
                rawSegs.isNotEmpty() -> rawSegs
                else -> folder.displayName.split('/').map { it.trim() }.filter { it.isNotBlank() }
            }
            var cur = root
            val acc = ArrayList<String>(relSegs.size)
            for (seg in relSegs) {
                acc.add(seg)
                cur = cur.children.getOrPut(seg) { MutableNode(seg, acc.toList()) }
            }
            cur.directFolders.add(folder)
            cur.directItems.addAll(folder.items)
        }

        fun freeze(m: MutableNode): FolderNode {
            val frozenChildren = m.children.values.map { freeze(it) }
            val dedupDirectItems = m.directItems.distinctBy { it.relPath }
            val allLeafFolders = (m.directFolders + frozenChildren.flatMap { it.leafFolders }).distinctBy { it.id }
            val totalCount = dedupDirectItems.size + frozenChildren.sumOf { it.totalStickerCount }
            val totalBytes = m.directFolders.sumOf { it.zipBytes } + frozenChildren.sumOf { it.totalBytes }
            val fullPath = if (m.pathSegments.isEmpty()) category.name else "${category.name}/${m.pathSegments.joinToString("/")}"

            val previews = ArrayList<Pair<String, String>>(4)
            val childQueues = frozenChildren.map { it.previewThumbs.iterator() }
            while (previews.size < 4 && childQueues.any { it.hasNext() }) {
                for (it in childQueues) {
                    if (previews.size >= 4) break
                    if (it.hasNext()) {
                        val pair = it.next()
                        if (previews.none { p -> p.second == pair.second && p.first == pair.first }) {
                            previews.add(pair)
                        }
                    }
                }
            }
            if (previews.size < 4) {
                for (item in dedupDirectItems) {
                    if (previews.size >= 4) break
                    val pair = item.thumbRelPath to item.relPath
                    if (previews.none { p -> p.second == pair.second && p.first == pair.first }) {
                        previews.add(pair)
                    }
                }
            }

            return FolderNode(
                name = m.name,
                fullPath = fullPath,
                pathSegments = m.pathSegments,
                subFolders = frozenChildren,
                directItems = dedupDirectItems,
                leafFolders = allLeafFolders,
                totalStickerCount = totalCount,
                totalBytes = totalBytes,
                previewThumbs = previews,
                isDownloaded = false
            )
        }

        return freeze(root)
    }

    fun resolveNodeAtPath(root: FolderNode, path: List<String>): FolderNode {
        var cur = root
        for (seg in path) {
            cur = cur.subFolders.firstOrNull { it.name == seg } ?: break
        }
        return cur
    }

    fun collectAllItems(node: FolderNode): List<Pair<CloudStickerItem, String>> {
        val out = ArrayList<Pair<CloudStickerItem, String>>(node.totalStickerCount.coerceAtLeast(16))
        fun walk(n: FolderNode) {
            for (item in n.directItems) {
                out.add(item to n.fullPath)
            }
            for (sub in n.subFolders) {
                walk(sub)
            }
        }
        walk(node)
        return out
    }

    fun resolveNodeProgress(node: FolderNode, progressMap: Map<String, Float>): Float? {
        progressMap[node.fullPath]?.let { return it }
        val activeLeaves = node.leafFolders.mapNotNull { progressMap[it.id] }
        if (activeLeaves.isEmpty()) return null
        return (activeLeaves.sum() / node.leafFolders.size.coerceAtLeast(1)).coerceIn(0.02f, 0.99f)
    }

    fun areAllCategoriesDownloaded(context: Context): Boolean {
        val cat = _catalog.value ?: return false
        if (cat.categories.isEmpty()) return false
        return cat.categories.all { isCategoryDownloaded(context, it) }
    }

    fun ensureCatalogLoadedAsync(context: Context, forceRefresh: Boolean = false) {
        val appCtx = context.applicationContext
        initPreferences(appCtx)
        scope.launch {
            val cacheFile = File(appCtx.filesDir, MANIFEST_CACHE_FILE)
            if (_catalog.value == null && cacheFile.exists() && cacheFile.length() > 64L) {
                val parsed = runCatching { parseManifestJson(cacheFile.readText(Charsets.UTF_8)) }.getOrNull()
                if (parsed != null) {
                    _catalog.value = parsed
                    if (isThumbsArchiveReady(appCtx)) {
                        _downloadState.update { it.copy(thumbsReady = true) }
                    }
                }
            }

            if (_catalog.value != null && !forceRefresh && isThumbsArchiveReady(appCtx)) {
                maybeStartBackgroundAutoDownload(appCtx)
                return@launch
            }

            _downloadState.update { it.copy(isLoadingCatalog = _catalog.value == null, catalogError = null) }
            val fetchedRaw = runCatching { downloadText(MANIFEST_URL) }.getOrNull()
            if (!fetchedRaw.isNullOrBlank()) {
                val parsed = runCatching { parseManifestJson(fetchedRaw) }.getOrNull()
                if (parsed != null) {
                    runCatching {
                        val tmp = File(appCtx.filesDir, "$MANIFEST_CACHE_FILE.tmp")
                        tmp.writeText(fetchedRaw, Charsets.UTF_8)
                        tmp.renameTo(cacheFile)
                    }
                    _catalog.value = parsed
                    _downloadState.update { it.copy(isLoadingCatalog = false, catalogError = null) }
                    ensureThumbsExtracted(appCtx, parsed.thumbsZipName)
                    maybeStartBackgroundAutoDownload(appCtx)
                    return@launch
                }
            }

            if (_catalog.value == null) {
                _downloadState.update {
                    it.copy(
                        isLoadingCatalog = false,
                        catalogError = "Unable to load sticker catalog. Check internet connection."
                    )
                }
            } else {
                _downloadState.update { it.copy(isLoadingCatalog = false) }
                ensureThumbsExtracted(appCtx, _catalog.value?.thumbsZipName ?: "thumbs.zip")
            }
        }
    }

    private fun isThumbsArchiveReady(context: Context): Boolean {
        val marker = File(tempThumbsRootDir(context), "stickers/.thumbs_ready_v1")
        return marker.exists()
    }

    private suspend fun ensureThumbsExtracted(context: Context, thumbsZipName: String) {
        if (isThumbsArchiveReady(context)) {
            _downloadState.update { it.copy(thumbsReady = true, isDownloadingThumbs = false) }
            return
        }
        val key = "thumbs_zip"
        if (inFlightFetches.putIfAbsent(key, true) != null) return
        _downloadState.update { it.copy(isDownloadingThumbs = true) }
        try {
            downloadSemaphore.withPermit {
                val url = "$RELEASE_BASE_URL/$thumbsZipName"
                val tmpZip = File(context.cacheDir, "thumbs_tmp_${System.currentTimeMillis()}.zip")
                val ok = downloadFileTo(url, tmpZip)
                if (ok && tmpZip.exists() && tmpZip.length() > 128L) {
                    val thumbsDest = File(tempThumbsRootDir(context), "stickers").apply { mkdirs() }
                    unzipToRoot(tmpZip, thumbsDest, stripLeadingPrefix = "_thumbs/")
                    File(thumbsDest, ".thumbs_ready_v1").writeText("1")
                    _downloadState.update {
                        it.copy(
                            thumbsReady = true,
                            isDownloadingThumbs = false,
                            downloadedRevision = it.downloadedRevision + 1
                        )
                    }
                } else {
                    _downloadState.update { it.copy(isDownloadingThumbs = false) }
                }
                runCatching { tmpZip.delete() }
            }
        } finally {
            inFlightFetches.remove(key)
        }
    }

    suspend fun getOrLoadStickerThumbBitmap(
        context: Context,
        thumbRelPath: String,
        relPath: String
    ): Bitmap? = withContext(Dispatchers.IO) {
        val memKey = "st:$thumbRelPath"
        thumbMemoryCache.get(memKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        // 1. Extracted 128px WebP temp thumb
        val thumbFile = localThumbFile(context, thumbRelPath)
        if (thumbFile.exists() && thumbFile.length() > 16L) {
            val bmp = BitmapUtils.decodeFileSafe(thumbFile.absolutePath, 160)
            if (bmp != null && !bmp.isRecycled) {
                thumbMemoryCache.put(memKey, bmp)
                return@withContext bmp
            }
        }

        // 2. If full sticker is already downloaded locally, decode bounded thumb
        val fullLocal = localStickerFile(context, relPath)
        if (fullLocal.exists() && fullLocal.length() > 32L) {
            val bmp = BitmapUtils.decodeFileSafe(fullLocal.absolutePath, 160)
            if (bmp != null && !bmp.isRecycled) {
                saveTempWebpThumb(bmp, thumbFile)
                thumbMemoryCache.put(memKey, bmp)
                return@withContext bmp
            }
        }

        // 3. Fallback single-thumb network fetch into cacheDir/asset_thumbs/
        if (inFlightFetches.putIfAbsent(memKey, true) != null) return@withContext null
        try {
            downloadSemaphore.withPermit {
                val tmp = File(thumbFile.parentFile?.apply { mkdirs() }, "${thumbFile.name}.tmp")
                val url = buildRawGithubUrl(thumbRelPath)
                if (downloadFileTo(url, tmp) && tmp.length() > 16L) {
                    tmp.renameTo(thumbFile)
                    val bmp = BitmapUtils.decodeFileSafe(thumbFile.absolutePath, 160)
                    if (bmp != null && !bmp.isRecycled) {
                        thumbMemoryCache.put(memKey, bmp)
                        return@withContext bmp
                    }
                } else {
                    runCatching { tmp.delete() }
                }
            }
        } finally {
            inFlightFetches.remove(memKey)
        }
        null
    }

    suspend fun getOrFetchUrlTempThumb(
        context: Context,
        url: String,
        maxDim: Int = 128
    ): Bitmap? = withContext(Dispatchers.IO) {
        val memKey = "url:$url@$maxDim"
        thumbMemoryCache.get(memKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val hash = url.hashCode().toUInt().toString(16)
        val thumbDir = File(tempThumbsRootDir(context), "urls").apply { mkdirs() }
        val thumbFile = File(thumbDir, "t_${hash}_$maxDim.webp")
        if (thumbFile.exists() && thumbFile.length() > 16L) {
            val bmp = BitmapUtils.decodeFileSafe(thumbFile.absolutePath, maxDim)
            if (bmp != null && !bmp.isRecycled) {
                thumbMemoryCache.put(memKey, bmp)
                return@withContext bmp
            }
        }

        val rawFile = File(thumbDir, "raw_$hash")
        val ok = downloadSemaphore.withPermit { downloadFileTo(url, rawFile) }
        if (ok && rawFile.exists() && rawFile.length() > 32L) {
            val bmp = BitmapUtils.decodeFileSafe(rawFile.absolutePath, maxDim)
            runCatching { rawFile.delete() }
            if (bmp != null && !bmp.isRecycled) {
                saveTempWebpThumb(bmp, thumbFile)
                thumbMemoryCache.put(memKey, bmp)
                return@withContext bmp
            }
        } else {
            runCatching { rawFile.delete() }
        }
        null
    }

    /**
     * Immediate on-tap priority download for a single sticker (or returns local path immediately if cached).
     * Bypasses background auto-download queue semaphore so user taps respond instantly.
     */
    suspend fun ensureStickerFile(context: Context, item: CloudStickerItem): String? = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val dst = localStickerFile(appCtx, item.relPath)
        if (dst.exists() && dst.length() > 32L) {
            localExistCache[item.relPath] = true
            return@withContext dst.absolutePath
        }
        _downloadState.update { it.copy(activeItemRelPath = item.relPath) }
        try {
            dst.parentFile?.mkdirs()
            val tmp = File(dst.parentFile, ".${dst.name}.dl")
            val url = buildRawGithubUrl(item.relPath)
            val ok = downloadFileTo(url, tmp)
            if (ok && tmp.exists() && tmp.length() > 32L) {
                if (!tmp.renameTo(dst)) {
                    tmp.copyTo(dst, overwrite = true)
                    tmp.delete()
                }
                localExistCache[item.relPath] = true
                _downloadState.update {
                    it.copy(activeItemRelPath = null, downloadedRevision = it.downloadedRevision + 1)
                }
                return@withContext dst.absolutePath
            } else {
                runCatching { tmp.delete() }
            }
        } finally {
            _downloadState.update {
                if (it.activeItemRelPath == item.relPath) it.copy(activeItemRelPath = null) else it
            }
        }
        null
    }

    fun downloadFolderPack(context: Context, folder: CloudStickerFolder) {
        val appCtx = context.applicationContext
        val key = "folder:${folder.id}"
        if (inFlightFetches.putIfAbsent(key, true) != null) return
        scope.launch {
            try {
                _downloadState.update {
                    it.copy(folderProgress = it.folderProgress + (folder.id to 0.02f))
                }
                downloadSemaphore.withPermit {
                    downloadAndExtractZip(
                        context = appCtx,
                        zipName = folder.zipName,
                        expectedBytes = folder.zipBytes,
                        destRoot = stickersRootDir(appCtx)
                    ) { frac ->
                        _downloadState.update {
                            it.copy(folderProgress = it.folderProgress + (folder.id to frac.coerceIn(0.02f, 0.99f)))
                        }
                    }
                    folder.items.forEach {
                        val f = localStickerFile(appCtx, it.relPath)
                        if (f.exists() && f.length() > 32L) localExistCache[it.relPath] = true
                    }
                }
            } finally {
                inFlightFetches.remove(key)
                _downloadState.update {
                    it.copy(
                        folderProgress = it.folderProgress - folder.id,
                        downloadedRevision = it.downloadedRevision + 1
                    )
                }
            }
        }
    }

    /**
     * Downloads all un-downloaded leaf folder .zip packs inside [node] recursively
     * into their nested paths under `filesDir/stickers/<Category>/<Sub1>/<Sub2>/...`.
     */
    fun downloadFolderNode(context: Context, node: FolderNode) {
        val appCtx = context.applicationContext
        if (node.leafFolders.size == 1 && node.subFolders.isEmpty()) {
            downloadFolderPack(appCtx, node.leafFolders.first())
            return
        }
        val key = "node:${node.fullPath}"
        if (inFlightFetches.putIfAbsent(key, true) != null) return
        val pending = node.leafFolders.filter { !isFolderDownloaded(appCtx, it) }
        if (pending.isEmpty()) {
            inFlightFetches.remove(key)
            _downloadState.update { it.copy(downloadedRevision = it.downloadedRevision + 1) }
            return
        }
        scope.launch {
            try {
                _downloadState.update {
                    it.copy(folderProgress = it.folderProgress + (node.fullPath to 0.02f))
                }
                val totalBytes = pending.sumOf { it.zipBytes.coerceAtLeast(1L) }.coerceAtLeast(1L)
                var completedBytes = 0L
                for (folder in pending) {
                    if (isFolderDownloaded(appCtx, folder)) {
                        completedBytes += folder.zipBytes.coerceAtLeast(1L)
                        continue
                    }
                    val childKey = "folder:${folder.id}"
                    if (inFlightFetches.putIfAbsent(childKey, true) != null) continue
                    try {
                        downloadSemaphore.withPermit {
                            downloadAndExtractZip(
                                context = appCtx,
                                zipName = folder.zipName,
                                expectedBytes = folder.zipBytes,
                                destRoot = stickersRootDir(appCtx)
                            ) { frac ->
                                val overall = (completedBytes + (folder.zipBytes.coerceAtLeast(1L) * frac).toLong()).toFloat() / totalBytes
                                _downloadState.update {
                                    it.copy(
                                        folderProgress = it.folderProgress +
                                            (node.fullPath to overall.coerceIn(0.02f, 0.99f)) +
                                            (folder.id to frac.coerceIn(0.02f, 0.99f))
                                    )
                                }
                            }
                            folder.items.forEach { item ->
                                val f = localStickerFile(appCtx, item.relPath)
                                if (f.exists() && f.length() > 32L) localExistCache[item.relPath] = true
                            }
                        }
                    } finally {
                        inFlightFetches.remove(childKey)
                        _downloadState.update {
                            it.copy(
                                folderProgress = it.folderProgress - folder.id,
                                downloadedRevision = it.downloadedRevision + 1
                            )
                        }
                    }
                    completedBytes += folder.zipBytes.coerceAtLeast(1L)
                }
            } finally {
                inFlightFetches.remove(key)
                _downloadState.update {
                    it.copy(
                        folderProgress = it.folderProgress - node.fullPath,
                        downloadedRevision = it.downloadedRevision + 1
                    )
                }
            }
        }
    }

    fun downloadCategoryPack(context: Context, category: CloudStickerCategory) {
        val appCtx = context.applicationContext
        val key = "cat:${category.id}"
        if (inFlightFetches.putIfAbsent(key, true) != null) return
        scope.launch {
            try {
                _downloadState.update {
                    it.copy(categoryProgress = it.categoryProgress + (category.id to 0.02f))
                }
                downloadSemaphore.withPermit {
                    downloadAndExtractZip(
                        context = appCtx,
                        zipName = category.categoryZipName,
                        expectedBytes = category.categoryZipBytes,
                        destRoot = stickersRootDir(appCtx)
                    ) { frac ->
                        _downloadState.update {
                            it.copy(categoryProgress = it.categoryProgress + (category.id to frac.coerceIn(0.02f, 0.99f)))
                        }
                    }
                    category.folders.forEach { fld ->
                        fld.items.forEach { it ->
                            val f = localStickerFile(appCtx, it.relPath)
                            if (f.exists() && f.length() > 32L) localExistCache[it.relPath] = true
                        }
                    }
                }
            } finally {
                inFlightFetches.remove(key)
                _downloadState.update {
                    it.copy(
                        categoryProgress = it.categoryProgress - category.id,
                        downloadedRevision = it.downloadedRevision + 1
                    )
                }
            }
        }
    }

    fun downloadAllCategories(context: Context) {
        val appCtx = context.applicationContext
        val catList = _catalog.value?.categories ?: return
        if (allDownloadJob?.isActive == true) return
        allDownloadJob = scope.launch {
            _downloadState.update { it.copy(isDownloadingAll = true, downloadAllProgress = 0.01f) }
            try {
                val totalBytes = catList.sumOf { it.categoryZipBytes.coerceAtLeast(1L) }.coerceAtLeast(1L)
                var completedBytes = 0L
                for (category in catList) {
                    if (isCategoryDownloaded(appCtx, category)) {
                        completedBytes += category.categoryZipBytes
                        _downloadState.update {
                            it.copy(downloadAllProgress = (completedBytes.toFloat() / totalBytes).coerceIn(0.01f, 0.99f))
                        }
                        continue
                    }
                    _downloadState.update {
                        it.copy(categoryProgress = it.categoryProgress + (category.id to 0.02f))
                    }
                    downloadSemaphore.withPermit {
                        downloadAndExtractZip(
                            context = appCtx,
                            zipName = category.categoryZipName,
                            expectedBytes = category.categoryZipBytes,
                            destRoot = stickersRootDir(appCtx)
                        ) { frac ->
                            val overall = (completedBytes + (category.categoryZipBytes * frac).toLong()).toFloat() / totalBytes
                            _downloadState.update {
                                it.copy(
                                    categoryProgress = it.categoryProgress + (category.id to frac.coerceIn(0.02f, 0.99f)),
                                    downloadAllProgress = overall.coerceIn(0.01f, 0.99f)
                                )
                            }
                        }
                        category.folders.forEach { fld ->
                            fld.items.forEach { item ->
                                val f = localStickerFile(appCtx, item.relPath)
                                if (f.exists() && f.length() > 32L) localExistCache[item.relPath] = true
                            }
                        }
                    }
                    completedBytes += category.categoryZipBytes
                    _downloadState.update {
                        it.copy(
                            categoryProgress = it.categoryProgress - category.id,
                            downloadedRevision = it.downloadedRevision + 1,
                            downloadAllProgress = (completedBytes.toFloat() / totalBytes).coerceIn(0.01f, 1f)
                        )
                    }
                }
            } finally {
                _downloadState.update {
                    it.copy(
                        isDownloadingAll = false,
                        downloadAllProgress = 0f,
                        downloadedRevision = it.downloadedRevision + 1
                    )
                }
            }
        }
    }

    fun maybeStartBackgroundAutoDownload(context: Context) {
        val appCtx = context.applicationContext
        initPreferences(appCtx)
        if (!_autoDownloadEnabled.value) return
        if (!isFastNetworkAvailable(appCtx)) return
        val catList = _catalog.value?.categories ?: return
        if (autoDownloadJob?.isActive == true) return
        if (areAllCategoriesDownloaded(appCtx)) return

        autoDownloadJob = scope.launch {
            try {
                for (cat in catList) {
                    if (!_autoDownloadEnabled.value) break
                    for (folder in cat.folders) {
                        if (!_autoDownloadEnabled.value) break
                        if (isFolderDownloaded(appCtx, folder)) continue
                        downloadSemaphore.withPermit {
                            downloadAndExtractZip(
                                context = appCtx,
                                zipName = folder.zipName,
                                expectedBytes = folder.zipBytes,
                                destRoot = stickersRootDir(appCtx)
                            ) {}
                            folder.items.forEach { item ->
                                val f = localStickerFile(appCtx, item.relPath)
                                if (f.exists() && f.length() > 32L) localExistCache[item.relPath] = true
                            }
                        }
                        _downloadState.update { it.copy(downloadedRevision = it.downloadedRevision + 1) }
                    }
                }
            } catch (_: CancellationException) {
            } catch (_: Throwable) {
            }
        }
    }

    suspend fun downloadFullAssetPriority(
        context: Context,
        type: String,
        category: String,
        fileName: String,
        url: String
    ): String? = withContext(Dispatchers.IO) {
        val dir = downloadsRootDir(context, type, category.ifBlank { "general" })
        val dst = File(dir, fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
        if (dst.exists() && dst.length() > 64L) return@withContext dst.absolutePath
        val tmp = File(dir, ".${dst.name}.tmp")
        val ok = downloadFileTo(url, tmp)
        if (ok && tmp.exists() && tmp.length() > 64L) {
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
            dst.absolutePath
        } else {
            runCatching { tmp.delete() }
            null
        }
    }

    private fun isFastNetworkAvailable(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
            val isUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            if (_wifiOnlyAutoDownload.value) return isUnmetered
            val isFastCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                caps.linkDownstreamBandwidthKbps >= 5000
            isUnmetered || isFastCellular
        }.getOrDefault(false)
    }

    private fun dirSizeBytes(root: File): Pair<Long, Int> {
        if (!root.exists()) return 0L to 0
        var bytes = 0L
        var count = 0
        root.walkTopDown().forEach { f ->
            if (f.isFile) {
                bytes += f.length()
                count++
            }
        }
        return bytes to count
    }

    suspend fun loadDownloadedAssetsSnapshot(context: Context): DownloadedAssetsSnapshot = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        initPreferences(appCtx)
        val catList = _catalog.value?.categories ?: run {
            val cached = runCatching {
                val f = File(appCtx.filesDir, MANIFEST_CACHE_FILE)
                if (f.exists()) parseManifestJson(f.readText()) else null
            }.getOrNull()
            if (cached != null && _catalog.value == null) _catalog.value = cached
            cached?.categories.orEmpty()
        }

        val summaries = ArrayList<DownloadedCategorySummary>(catList.size)
        var totalDownloadedStickers = 0
        var totalCatBytes = 0L

        for (cat in catList) {
            val folderSummaries = ArrayList<DownloadedFolderSummary>()
            var catDownloadedCount = 0
            var catBytes = 0L
            for (folder in cat.folders) {
                var fDl = 0
                var fBytes = 0L
                for (it in folder.items) {
                    val f = localStickerFile(appCtx, it.relPath)
                    if (f.exists() && f.length() > 32L) {
                        localExistCache[it.relPath] = true
                        fDl++
                        fBytes += f.length()
                    }
                }
                if (fDl > 0) {
                    val rawSegs = folder.rawPath.split('/').map { s -> s.trim() }.filter { s -> s.isNotBlank() }
                    val relSegs = when {
                        rawSegs.isNotEmpty() &&
                            (rawSegs.first().equals(cat.name, ignoreCase = true) ||
                                rawSegs.first().equals(cat.id, ignoreCase = true)) -> rawSegs.drop(1)
                        rawSegs.isNotEmpty() -> rawSegs
                        else -> folder.displayName.split('/').map { s -> s.trim() }.filter { s -> s.isNotBlank() }
                    }
                    folderSummaries.add(
                        DownloadedFolderSummary(
                            categoryId = cat.id,
                            categoryName = cat.name,
                            folder = folder,
                            downloadedCount = fDl,
                            totalCount = folder.items.size,
                            storageBytes = fBytes,
                            folderSegs = relSegs
                        )
                    )
                    catDownloadedCount += fDl
                    catBytes += fBytes
                }
            }
            if (folderSummaries.isNotEmpty()) {
                totalDownloadedStickers += catDownloadedCount
                totalCatBytes += catBytes
                summaries.add(
                    DownloadedCategorySummary(
                        category = cat,
                        downloadedCount = catDownloadedCount,
                        totalCount = cat.totalCount,
                        downloadedFolders = folderSummaries.sortedBy { it.folder.displayName.lowercase() },
                        storageBytes = catBytes
                    )
                )
            }
        }

        val (rawStickersDirBytes, _) = dirSizeBytes(stickersRootDir(appCtx))
        val totalStickersBytes = maxOf(totalCatBytes, rawStickersDirBytes)
        val (tempThumbsBytes, _) = dirSizeBytes(tempThumbsRootDir(appCtx))
        val (downloadsOtherBytes, _) = dirSizeBytes(File(appCtx.filesDir, "downloads"))
        val customList = runCatching { CustomAssetLibrary.listStickers(appCtx) }.getOrDefault(emptyList())
        val customBytes = customList.sumOf { st ->
            runCatching { File(st.path).takeIf { it.exists() }?.length() ?: 0L }.getOrDefault(0L)
        }

        DownloadedAssetsSnapshot(
            categories = summaries,
            totalStickersBytes = totalStickersBytes,
            tempThumbsCacheBytes = tempThumbsBytes,
            downloadsOtherBytes = downloadsOtherBytes,
            customStickersBytes = customBytes,
            customStickersCount = customList.size,
            totalDownloadedStickers = totalDownloadedStickers
        )
    }

    suspend fun deleteDownloadedFolder(context: Context, folder: CloudStickerFolder): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        var deletedAny = false
        for (it in folder.items) {
            localExistCache.remove(it.relPath)
            val f = localStickerFile(appCtx, it.relPath)
            if (f.exists() && f.delete()) deletedAny = true
            f.parentFile?.let { p ->
                if (p.exists() && p.isDirectory && p.listFiles().isNullOrEmpty()) runCatching { p.delete() }
            }
        }
        _downloadState.update { it.copy(downloadedRevision = it.downloadedRevision + 1) }
        deletedAny
    }

    suspend fun deleteDownloadedCategory(context: Context, category: CloudStickerCategory): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        var deletedAny = false
        for (folder in category.folders) {
            for (it in folder.items) {
                localExistCache.remove(it.relPath)
                val f = localStickerFile(appCtx, it.relPath)
                if (f.exists() && f.delete()) deletedAny = true
            }
        }
        val catDirCandidates = listOf(category.name, category.id).distinct()
        for (dirName in catDirCandidates) {
            val d = File(stickersRootDir(appCtx), dirName)
            if (d.exists() && d.isDirectory) {
                if (d.deleteRecursively()) deletedAny = true
            }
        }
        _downloadState.update { it.copy(downloadedRevision = it.downloadedRevision + 1) }
        deletedAny
    }

    suspend fun clearAllDownloadedAssets(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        autoDownloadJob?.cancel()
        allDownloadJob?.cancel()
        localExistCache.clear()
        val sDir = stickersRootDir(appCtx)
        val ok1 = !sDir.exists() || sDir.deleteRecursively()
        sDir.mkdirs()
        val dDir = File(appCtx.filesDir, "downloads")
        if (dDir.exists()) dDir.deleteRecursively()
        _downloadState.update {
            it.copy(
                folderProgress = emptyMap(),
                categoryProgress = emptyMap(),
                isDownloadingAll = false,
                downloadAllProgress = 0f,
                downloadedRevision = it.downloadedRevision + 1
            )
        }
        ok1
    }

    suspend fun clearTempThumbsCache(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        thumbMemoryCache.evictAll()
        val tDir = tempThumbsRootDir(appCtx)
        val ok = !tDir.exists() || tDir.deleteRecursively()
        tDir.mkdirs()
        _downloadState.update { it.copy(downloadedRevision = it.downloadedRevision + 1) }
        ok
    }

    fun redownloadFolder(context: Context, folder: CloudStickerFolder) {
        val appCtx = context.applicationContext
        scope.launch {
            deleteDownloadedFolder(appCtx, folder)
            downloadFolderPack(appCtx, folder)
        }
    }

    fun redownloadCategory(context: Context, category: CloudStickerCategory) {
        val appCtx = context.applicationContext
        scope.launch {
            deleteDownloadedCategory(appCtx, category)
            downloadCategoryPack(appCtx, category)
        }
    }

    fun refreshCatalogForce(context: Context) {
        val appCtx = context.applicationContext
        inFlightFetches.remove("manifest")
        runCatching { File(appCtx.filesDir, MANIFEST_CACHE_FILE).delete() }
        ensureCatalogLoadedAsync(appCtx)
    }

    private fun downloadAndExtractZip(
        context: Context,
        zipName: String,
        expectedBytes: Long,
        destRoot: File,
        onProgress: (Float) -> Unit
    ): Boolean {
        val tmpZip = File(context.cacheDir, "dl_${zipName.hashCode().toUInt().toString(16)}_${System.currentTimeMillis()}.zip")
        return try {
            val url = "$RELEASE_BASE_URL/$zipName"
            val ok = downloadFileTo(url, tmpZip, expectedBytes = expectedBytes, onProgress = { frac ->
                onProgress(frac * 0.85f)
            })
            if (!ok || !tmpZip.exists() || tmpZip.length() < 32L) return false
            unzipToRoot(tmpZip, destRoot, stripLeadingPrefix = null)
            onProgress(1f)
            true
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { tmpZip.delete() }
        }
    }

    private fun unzipToRoot(zipFile: File, destRoot: File, stripLeadingPrefix: String?) {
        val canonicalDest = destRoot.canonicalPath
        ZipInputStream(BufferedInputStream(zipFile.inputStream(), 131_072)).use { zis ->
            val buf = ByteArray(131_072)
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    var rel = entry.name.replace('\\', '/').trimStart('/')
                    if (!stripLeadingPrefix.isNullOrEmpty() && rel.startsWith(stripLeadingPrefix)) {
                        rel = rel.removePrefix(stripLeadingPrefix)
                    }
                    if (rel.isNotBlank() && !rel.contains("..")) {
                        val outFile = File(destRoot, rel)
                        if (outFile.canonicalPath.startsWith(canonicalDest)) {
                            outFile.parentFile?.mkdirs()
                            val tmpOut = File(outFile.parentFile, ".${outFile.name}.part")
                            FileOutputStream(tmpOut).use { fos ->
                                BufferedOutputStream(fos, 32768).use { bos ->
                                    var n = zis.read(buf)
                                    while (n > 0) {
                                        bos.write(buf, 0, n)
                                        n = zis.read(buf)
                                    }
                                }
                            }
                            if (!tmpOut.renameTo(outFile)) {
                                tmpOut.copyTo(outFile, overwrite = true)
                                tmpOut.delete()
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun saveTempWebpThumb(bmp: Bitmap, destFile: File) {
        runCatching {
            destFile.parentFile?.mkdirs()
            val tmp = File(destFile.parentFile, ".${destFile.name}.part")
            val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            FileOutputStream(tmp).use { fos ->
                bmp.compress(fmt, 78, fos)
            }
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun buildRawGithubUrl(relPath: String): String {
        val encoded = relPath.split('/').joinToString("/") { seg ->
            URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
        return "$RAW_BASE_URL/$encoded"
    }

    private fun downloadText(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("User-Agent", "LumaLab-Android")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun downloadFileTo(
        urlStr: String,
        destFile: File,
        expectedBytes: Long = 0L,
        onProgress: ((Float) -> Unit)? = null
    ): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            destFile.parentFile?.mkdirs()
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", "LumaLab-Android")
            }
            if (conn.responseCode !in 200..299) return false
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: expectedBytes
            BufferedInputStream(conn.inputStream, 262_144).use { ins ->
                FileOutputStream(destFile).use { fos ->
                    BufferedOutputStream(fos, 262_144).use { bos ->
                        val buf = ByteArray(262_144)
                        var readTotal = 0L
                        var lastEmitMs = 0L
                        var n = ins.read(buf)
                        while (n > 0) {
                            bos.write(buf, 0, n)
                            readTotal += n
                            if (total > 0L && onProgress != null) {
                                val now = android.os.SystemClock.uptimeMillis()
                                if (now - lastEmitMs >= 350L || readTotal >= total) {
                                    lastEmitMs = now
                                    onProgress((readTotal.toFloat() / total).coerceIn(0f, 1f))
                                }
                            }
                            n = ins.read(buf)
                        }
                    }
                }
            }
            destFile.exists() && destFile.length() > 0L
        } catch (_: Throwable) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseManifestJson(raw: String): CloudStickerCatalog {
        val root = JSONObject(raw)
        val catsArr = root.optJSONArray("categories")
        val cats = ArrayList<CloudStickerCategory>(4)
        if (catsArr != null) {
            for (i in 0 until catsArr.length()) {
                val cObj = catsArr.optJSONObject(i) ?: continue
                val foldersArr = cObj.optJSONArray("folders")
                val folders = ArrayList<CloudStickerFolder>()
                if (foldersArr != null) {
                    for (j in 0 until foldersArr.length()) {
                        val fObj = foldersArr.optJSONObject(j) ?: continue
                        val previewsArr = fObj.optJSONArray("previewThumbPaths")
                        val previews = ArrayList<String>(4)
                        if (previewsArr != null) {
                            for (p in 0 until previewsArr.length()) {
                                previewsArr.optString(p).takeIf { it.isNotBlank() }?.let { previews.add(it) }
                            }
                        }
                        val itemsArr = fObj.optJSONArray("items")
                        val items = ArrayList<CloudStickerItem>(itemsArr?.length() ?: 0)
                        if (itemsArr != null) {
                            for (k in 0 until itemsArr.length()) {
                                val itObj = itemsArr.optJSONObject(k) ?: continue
                                val fn = itObj.optString("fileName")
                                val rp = itObj.optString("relPath")
                                val tp = itObj.optString("thumbRelPath")
                                if (fn.isNotBlank() && rp.isNotBlank()) {
                                    items.add(CloudStickerItem(fn, rp, tp))
                                }
                            }
                        }
                        folders.add(
                            CloudStickerFolder(
                                id = fObj.optString("id"),
                                rawPath = fObj.optString("rawPath"),
                                displayName = fObj.optString("displayName"),
                                count = fObj.optInt("count", items.size),
                                zipName = fObj.optString("zipName"),
                                zipBytes = fObj.optLong("zipBytes", 0L),
                                previewThumbPaths = previews,
                                items = items
                            )
                        )
                    }
                }
                cats.add(
                    CloudStickerCategory(
                        id = cObj.optString("id"),
                        name = cObj.optString("name"),
                        totalCount = cObj.optInt("totalCount", 0),
                        categoryZipName = cObj.optString("categoryZipName"),
                        categoryZipBytes = cObj.optLong("categoryZipBytes", 0L),
                        folders = folders
                    )
                )
            }
        }
        return CloudStickerCatalog(
            version = root.optInt("version", 1),
            repo = root.optString("repo", REPO),
            releaseTag = root.optString("releaseTag", RELEASE_TAG),
            totalCount = root.optInt("totalCount", 0),
            totalBytes = root.optLong("totalBytes", 0L),
            thumbsZipName = root.optString("thumbsZipName", "thumbs.zip"),
            thumbsZipBytes = root.optLong("thumbsZipBytes", 0L),
            categories = cats
        )
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
