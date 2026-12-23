package org.lumalab.app.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.lumalab.app.BuildConfig
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class GitHubReleaseUpdate(
    val releaseId: Long,
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val assetId: Long,
    val assetName: String,
    val assetSizeBytes: Long,
    val updatedAtIso: String,
    val updatedAtEpochMs: Long,
    val remoteSha256: String,
    val downloadUrl: String,
    val fullApkUrl: String = downloadUrl,
    val isDeltaPatch: Boolean = false,
    val patchDownloadUrl: String = "",
    val patchSizeBytes: Long = 0L,
    val patchSha256: String = "",
    val targetApkSha256: String = remoteSha256,
    val deltaManifestUrl: String = "",
    val remoteVersionCode: Int = 0
) {
    val remoteKey: String
        get() = "${assetId}_${remoteSha256.ifBlank { "${assetSizeBytes}_$updatedAtEpochMs" }}"
}

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val update: GitHubReleaseUpdate) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

data class MultilingualReleaseNotes(
    val en: String = "",
    val ml: String = "",
    val ar: String = "",
    val hi: String = "",
    val rawFallback: String = ""
) {
    val hasStructuredLanguages: Boolean
        get() = en.isNotBlank() || ml.isNotBlank() || ar.isNotBlank() || hi.isNotBlank()
}

data class ApkDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val statusText: String = ""
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

object GitHubAutoUpdater {

    private const val REPO_OWNER = "shamil-ai"
    private const val REPO_NAME = "LumaLab"
    private const val PREFS_NAME = "lumalab_updater_prefs"

    private const val KEY_LOCAL_PKG_TIME = "local_pkg_update_time"
    private const val KEY_LOCAL_SHA256 = "local_apk_sha256"
    private const val KEY_SNOOZED_KEY = "snoozed_remote_key"
    private const val KEY_SNOOZED_AT = "snoozed_at_ms"
    private const val KEY_PENDING_ASSET_ID = "pending_update_asset_id"
    private const val KEY_PENDING_ASSET_SIZE = "pending_update_asset_size"
    private const val KEY_PENDING_PKG_TIME = "pending_update_pkg_time"
    private const val KEY_INSTALLED_ASSET_ID = "installed_asset_id"
    private const val KEY_INSTALLED_ASSET_SIZE = "installed_asset_size"
    private const val KEY_AUTO_CHECK_ENABLED = "auto_check_updates_enabled"

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    fun isAutoCheckEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_AUTO_CHECK_ENABLED, true)
    }

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_AUTO_CHECK_ENABLED, enabled).apply()
    }

    fun updateSessionKey(update: GitHubReleaseUpdate): String {
        val sha = update.targetApkSha256.ifBlank { update.remoteSha256 }.trim().lowercase(Locale.US)
        val tag = update.tagName.trim().lowercase(Locale.US)
        return if (tag.isNotBlank() || sha.isNotBlank()) "${tag}|${sha}" else update.remoteKey
    }

    fun isNetworkAvailable(context: Context): Boolean = runCatching {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrElse {
        runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(false)
    }

    fun registerNetworkAvailableCallback(
        context: Context,
        onConnected: () -> Unit,
        onDisconnected: () -> Unit = {}
    ): ConnectivityManager.NetworkCallback? {
        return runCatching {
            val appCtx = context.applicationContext
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                .build()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                    if (caps == null || (
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                        )
                    ) {
                        onConnected()
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    ) {
                        onConnected()
                    }
                }

                override fun onLost(network: Network) {
                    if (!isNetworkAvailable(appCtx)) {
                        onDisconnected()
                    }
                }
            }
            cm.registerNetworkCallback(request, callback)
            callback
        }.getOrNull()
    }

    fun unregisterNetworkCallback(context: Context, callback: ConnectivityManager.NetworkCallback?) {
        if (callback == null) return
        runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            cm.unregisterNetworkCallback(callback)
        }
    }

    fun snoozeUpdateForLater(context: Context, update: GitHubReleaseUpdate) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SNOOZED_KEY, update.remoteKey)
            .putLong(KEY_SNOOZED_AT, System.currentTimeMillis())
            .apply()
    }

    fun markPendingInstall(context: Context, update: GitHubReleaseUpdate) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pkgTime = getPackageLastUpdateTime(context)
        prefs.edit()
            .putLong(KEY_PENDING_ASSET_ID, update.assetId)
            .putLong(KEY_PENDING_ASSET_SIZE, update.assetSizeBytes)
            .putLong(KEY_PENDING_PKG_TIME, pkgTime)
            .apply()
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
        } else {
            true
        }
    }

    fun buildManageUnknownSourcesIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean = runCatching {
        if (!apkFile.exists() || apkFile.length() <= 0L) return false
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    suspend fun checkForUpdates(
        context: Context,
        manualCheck: Boolean = false
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        runCatching {
            if (!isNetworkAvailable(context)) {
                return@withContext UpdateCheckResult.Error("No internet connection")
            }

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val currentPkgTime = getPackageLastUpdateTime(context)

            // Promote any completed pending install so fallback checks know this asset is already installed
            val pendingAssetId = prefs.getLong(KEY_PENDING_ASSET_ID, -1L)
            val pendingPkgTime = prefs.getLong(KEY_PENDING_PKG_TIME, -1L)
            if (pendingAssetId > 0L && pendingPkgTime > 0L && currentPkgTime > pendingPkgTime) {
                prefs.edit()
                    .putLong(KEY_INSTALLED_ASSET_ID, pendingAssetId)
                    .putLong(KEY_INSTALLED_ASSET_SIZE, prefs.getLong(KEY_PENDING_ASSET_SIZE, -1L))
                    .remove(KEY_PENDING_ASSET_ID)
                    .remove(KEY_PENDING_ASSET_SIZE)
                    .remove(KEY_PENDING_PKG_TIME)
                    .apply()
            }

            val rawCandidate = fetchNewestReleaseWithApk()
                ?: return@withContext UpdateCheckResult.UpToDate

            val localSha256 = getOrComputeInstalledApkSha256(context, currentPkgTime)
            val enrichedCandidate = resolveDeltaPatchCandidate(
                candidate = rawCandidate,
                localSha256 = localSha256
            )
            val effectiveTargetSha = enrichedCandidate.targetApkSha256.ifBlank { enrichedCandidate.remoteSha256 }

            val shouldPrompt = if (effectiveTargetSha.isNotBlank() && localSha256.isNotBlank()) {
                if (effectiveTargetSha.equals(localSha256, ignoreCase = true)) {
                    false
                } else {
                    (enrichedCandidate.remoteVersionCode > BuildConfig.VERSION_CODE) ||
                        isRemoteTagNewer(enrichedCandidate.tagName, BuildConfig.VERSION_NAME) ||
                        !isRemoteTagNewer(BuildConfig.VERSION_NAME, enrichedCandidate.tagName)
                }
            } else {
                val installedAssetId = prefs.getLong(KEY_INSTALLED_ASSET_ID, -1L)
                val installedAssetSize = prefs.getLong(KEY_INSTALLED_ASSET_SIZE, -1L)
                val sameAsset = installedAssetId == enrichedCandidate.assetId &&
                    installedAssetSize == enrichedCandidate.assetSizeBytes
                if (sameAsset) {
                    false
                } else {
                    (enrichedCandidate.remoteVersionCode > BuildConfig.VERSION_CODE) ||
                        isRemoteTagNewer(enrichedCandidate.tagName, BuildConfig.VERSION_NAME) ||
                        enrichedCandidate.updatedAtEpochMs > (BuildConfig.BUILD_TIME_UTC + 600_000L)
                }
            }

            if (!shouldPrompt) {
                return@withContext UpdateCheckResult.UpToDate
            }

            UpdateCheckResult.UpdateAvailable(enrichedCandidate)
        }.getOrElse { err ->
            UpdateCheckResult.Error(err.message ?: "Update check failed")
        }
    }

    suspend fun downloadUpdateApk(
        context: Context,
        update: GitHubReleaseUpdate,
        onProgress: (ApkDownloadProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val finalFile = File(updatesDir, "LumaLab-update.apk")

        // 1. Try Smart Delta Patch first when matched
        if (update.isDeltaPatch && update.patchDownloadUrl.isNotBlank()) {
            val patchTmp = File(updatesDir, "LumaLab-update.lpatch.tmp")
            val patchedTmp = File(updatesDir, "LumaLab-patched.apk.tmp")
            try {
                if (patchTmp.exists()) patchTmp.delete()
                if (patchedTmp.exists()) patchedTmp.delete()

                downloadStreamToFile(
                    urlStr = update.patchDownloadUrl,
                    outFile = patchTmp,
                    expectedSize = update.patchSizeBytes,
                    statusLabel = "Downloading smart update...",
                    onProgress = onProgress
                )

                val patchShaOk = update.patchSha256.isBlank() ||
                    computeFileSha256(patchTmp).equals(update.patchSha256, ignoreCase = true)
                if (!patchShaOk) {
                    throw IllegalStateException("Patch SHA-256 mismatch")
                }

                val currentPkgTime = getPackageLastUpdateTime(context)
                val localSha256 = getOrComputeInstalledApkSha256(context, currentPkgTime)
                val oldApkPath = runCatching { context.applicationInfo.sourceDir }.getOrNull()
                    ?: throw IllegalStateException("Cannot resolve installed APK path")
                val targetSha = update.targetApkSha256.ifBlank { update.remoteSha256 }

                onProgress(ApkDownloadProgress(0L, update.assetSizeBytes, "Applying Smart Patch..."))
                val patchRes = DeltaApkPatcher.applyPatch(
                    oldApkFile = File(oldApkPath),
                    patchFile = patchTmp,
                    outputApkFile = patchedTmp,
                    expectedOldSha256 = localSha256,
                    expectedNewSha256 = targetSha
                ) { frac ->
                    onProgress(
                        ApkDownloadProgress(
                            downloadedBytes = (frac * update.assetSizeBytes).toLong(),
                            totalBytes = update.assetSizeBytes,
                            statusText = if (frac >= 0.96f) "Verifying integrity..." else "Applying Smart Patch..."
                        )
                    )
                }

                onProgress(ApkDownloadProgress(update.assetSizeBytes, update.assetSizeBytes, "Verifying integrity..."))
                patchRes.getOrThrow()
                if (finalFile.exists()) finalFile.delete()
                if (!patchedTmp.renameTo(finalFile)) {
                    patchedTmp.copyTo(finalFile, overwrite = true)
                    patchedTmp.delete()
                }
                return@withContext Result.success(finalFile)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Automatic fallback to full APK download below
            } finally {
                runCatching { if (patchTmp.exists()) patchTmp.delete() }
                runCatching { if (patchedTmp.exists()) patchedTmp.delete() }
            }
        }

        // 2. Full APK download (default or automatic fallback)
        val tempFile = File(updatesDir, "LumaLab-update.apk.tmp")
        try {
            if (tempFile.exists()) tempFile.delete()
            downloadStreamToFile(
                urlStr = update.fullApkUrl.ifBlank { update.downloadUrl },
                outFile = tempFile,
                expectedSize = update.assetSizeBytes,
                statusLabel = "Downloading ${update.assetName}...",
                onProgress = onProgress
            )

            if (tempFile.length() <= 0L) {
                tempFile.delete()
                return@withContext Result.failure(IllegalStateException("Downloaded APK is empty"))
            }

            val expectedSha = update.targetApkSha256.ifBlank { update.remoteSha256 }
            if (expectedSha.isNotBlank()) {
                onProgress(ApkDownloadProgress(tempFile.length(), tempFile.length(), "Verifying integrity..."))
                val actualSha = computeFileSha256(tempFile)
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    tempFile.delete()
                    return@withContext Result.failure(
                        IllegalStateException("APK verification failed (SHA-256 mismatch). Please retry.")
                    )
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }

            Result.success(finalFile)
        } catch (ce: CancellationException) {
            runCatching { if (tempFile.exists()) tempFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { if (tempFile.exists()) tempFile.delete() }
            Result.failure(t)
        }
    }

    private suspend fun downloadStreamToFile(
        urlStr: String,
        outFile: File,
        expectedSize: Long,
        statusLabel: String,
        onProgress: (ApkDownloadProgress) -> Unit
    ) {
        val maxAttempts = 3
        var lastError: Throwable? = null
        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            if (outFile.exists()) outFile.delete()
            val conn = try {
                openFollowingRedirects(
                    urlStr = urlStr,
                    acceptHeader = "application/octet-stream"
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = t
                if (attempt < maxAttempts) {
                    kotlinx.coroutines.delay(1200L * attempt)
                    continue
                }
                throw t
            }
            try {
                val status = conn.responseCode
                if (status !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $status)")
                }
                val contentLength = conn.contentLengthLong.let {
                    if (it > 0L) it else expectedSize
                }

                var downloaded = 0L
                var lastReportTime = 0L
                val buf = ByteArray(16 * 1024)
                BufferedInputStream(conn.inputStream).use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportTime >= 60L || (contentLength > 0 && downloaded >= contentLength)) {
                                lastReportTime = now
                                onProgress(ApkDownloadProgress(downloaded, contentLength, statusLabel))
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(ApkDownloadProgress(downloaded, contentLength, statusLabel))
                return
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastError = t
                if (outFile.exists()) outFile.delete()
                if (attempt < maxAttempts) {
                    kotlinx.coroutines.delay(1200L * attempt)
                }
            } finally {
                conn.disconnect()
            }
        }
        throw lastError ?: IllegalStateException("Download failed")
    }

    private fun resolveDeltaPatchCandidate(
        candidate: GitHubReleaseUpdate,
        localSha256: String
    ): GitHubReleaseUpdate {
        if (candidate.deltaManifestUrl.isBlank()) return candidate
        return runCatching {
            val jsonStr = fetchPlainText(appendCacheBuster(candidate.deltaManifestUrl)) ?: return candidate
            val manifest = JSONObject(jsonStr)
            val targetSha = manifest.optString("target_sha256", "").trim().ifBlank { candidate.remoteSha256 }
            val fullSize = manifest.optLong("target_size", candidate.assetSizeBytes)
                .let { if (it > 0L) it else candidate.assetSizeBytes }
            val remoteVCode = manifest.optInt("version_code", candidate.remoteVersionCode)
            val baseCandidate = candidate.copy(
                targetApkSha256 = targetSha,
                assetSizeBytes = fullSize,
                remoteVersionCode = remoteVCode
            )
            if (localSha256.isBlank() || targetSha.equals(localSha256, ignoreCase = true)) {
                return baseCandidate
            }

            val patches = manifest.optJSONArray("patches") ?: return baseCandidate
            val maxWorthwhileSize = (fullSize * 0.75).toLong()
            for (i in 0 until patches.length()) {
                val p = patches.optJSONObject(i) ?: continue
                val fromSha = p.optString("from_sha256", "").trim()
                val patchSize = p.optLong("patch_size", 0L)
                val patchUrl = p.optString("download_url", "").trim()
                val patchSha = p.optString("patch_sha256", "").trim()
                if (fromSha.equals(localSha256, ignoreCase = true) &&
                    patchSize in 1L until maxWorthwhileSize &&
                    patchUrl.isNotBlank()
                ) {
                    return baseCandidate.copy(
                        downloadUrl = patchUrl,
                        fullApkUrl = candidate.downloadUrl,
                        isDeltaPatch = true,
                        patchDownloadUrl = patchUrl,
                        patchSizeBytes = patchSize,
                        patchSha256 = patchSha
                    )
                }
            }
            baseCandidate
        }.getOrDefault(candidate)
    }

    private fun appendCacheBuster(urlStr: String): String {
        val sep = if ('?' in urlStr) '&' else '?'
        return "${urlStr}${sep}t=${System.currentTimeMillis()}"
    }

    private fun fetchNewestReleaseWithApk(): GitHubReleaseUpdate? {
        val latestUrl = appendCacheBuster("https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest")
        val latestBody = fetchJsonText(latestUrl)
        val latestParsed = latestBody?.let {
            runCatching { JSONObject(it) }.getOrNull()?.let(::parseReleaseWithApk)
        }

        val listUrl = appendCacheBuster("https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=5")
        val listJson = fetchJsonText(listUrl)
        var bestFromList: GitHubReleaseUpdate? = null
        if (!listJson.isNullOrBlank()) {
            val arr = runCatching { JSONArray(listJson) }.getOrNull()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val parsed = parseReleaseWithApk(obj) ?: continue
                    if (bestFromList == null ||
                        isRemoteTagNewer(parsed.tagName, bestFromList.tagName) ||
                        (parsed.tagName == bestFromList.tagName && parsed.updatedAtEpochMs > bestFromList.updatedAtEpochMs)
                    ) {
                        bestFromList = parsed
                    }
                }
            }
        }

        if (latestParsed != null && bestFromList != null) {
            return if (isRemoteTagNewer(bestFromList.tagName, latestParsed.tagName) ||
                (bestFromList.tagName == latestParsed.tagName && bestFromList.updatedAtEpochMs > latestParsed.updatedAtEpochMs)
            ) bestFromList else latestParsed
        }
        if (latestParsed != null) return latestParsed
        if (bestFromList != null) return bestFromList

        val fallbackUrls = listOf(
            "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/tags/v1.0.5",
            "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/tags/v1.0.4",
            "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/tags/v1.0.3",
            "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/tags/v1.0.2"
        )
        for (url in fallbackUrls) {
            val body = fetchJsonText(appendCacheBuster(url)) ?: continue
            val obj = runCatching { JSONObject(body) }.getOrNull() ?: continue
            parseReleaseWithApk(obj)?.let { return it }
        }
        return fetchNewestReleaseFromManifestFallback()
    }

    private fun fetchNewestReleaseFromManifestFallback(): GitHubReleaseUpdate? {
        val manifestUrl = appendCacheBuster("https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest/download/delta_manifest.json")
        val jsonStr = fetchPlainText(manifestUrl) ?: return null
        val manifest = runCatching { JSONObject(jsonStr) }.getOrNull() ?: return null
        val tag = manifest.optString("tag", "").trim()
        val targetAsset = manifest.optString("target_asset", "").trim()
        val targetSha = manifest.optString("target_sha256", "").trim()
        val targetSize = manifest.optLong("target_size", 0L)
        val vCode = manifest.optInt("version_code", 0)
        if (tag.isBlank() || targetAsset.isBlank()) return null
        val fullApkUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tag/$targetAsset"
        val tagManifestUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/$tag/delta_manifest.json"
        return GitHubReleaseUpdate(
            releaseId = vCode.toLong(),
            tagName = tag,
            releaseTitle = "LumaLab $tag",
            releaseNotes = "",
            assetId = vCode.toLong(),
            assetName = targetAsset,
            assetSizeBytes = targetSize,
            updatedAtIso = "",
            updatedAtEpochMs = 0L,
            remoteSha256 = targetSha,
            downloadUrl = fullApkUrl,
            fullApkUrl = fullApkUrl,
            targetApkSha256 = targetSha,
            deltaManifestUrl = tagManifestUrl,
            remoteVersionCode = vCode
        )
    }

    private fun parseReleaseWithApk(releaseObj: JSONObject): GitHubReleaseUpdate? {
        if (releaseObj.optBoolean("draft", false)) return null
        val assets = releaseObj.optJSONArray("assets") ?: return null

        var chosenAsset: JSONObject? = null
        var checksumAssetUrl: String? = null
        var deltaManifestUrl: String? = null

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            val lower = name.lowercase(Locale.US)
            if (lower.endsWith(".uploading") || lower.endsWith(".tmp")) continue
            if (lower.endsWith(".apk") && chosenAsset == null) {
                chosenAsset = asset
            } else if ((lower == "checksums.sha256" || lower.endsWith(".sha256")) && checksumAssetUrl == null) {
                checksumAssetUrl = asset.optString("browser_download_url", "")
            } else if (lower == "delta_manifest.json" && deltaManifestUrl == null) {
                deltaManifestUrl = asset.optString("browser_download_url", "")
            }
        }

        val apkAsset = chosenAsset ?: return null
        val downloadUrl = apkAsset.optString("browser_download_url", "")
        if (downloadUrl.isBlank()) return null

        val apkName = apkAsset.optString("name", "LumaLab.apk")
        var sha256 = parseSha256FromDigest(apkAsset.optString("digest", ""))
        if (sha256.isBlank() && !checksumAssetUrl.isNullOrBlank()) {
            sha256 = fetchSha256FromChecksumsFile(checksumAssetUrl, apkName)
        }

        val updatedAtIso = apkAsset.optString("updated_at", "").ifBlank {
            releaseObj.optString("published_at", "")
        }
        val updatedAtEpoch = parseIso8601UtcMs(updatedAtIso)

        val tagName = releaseObj.optString("tag_name", "").ifBlank { "v${BuildConfig.VERSION_NAME}" }
        val releaseName = releaseObj.optString("name", "").ifBlank { tagName }
        val notes = releaseObj.optString("body", "").trim()

        return GitHubReleaseUpdate(
            releaseId = releaseObj.optLong("id", 0L),
            tagName = tagName,
            releaseTitle = releaseName,
            releaseNotes = notes,
            assetId = apkAsset.optLong("id", 0L),
            assetName = apkName,
            assetSizeBytes = apkAsset.optLong("size", 0L),
            updatedAtIso = updatedAtIso,
            updatedAtEpochMs = updatedAtEpoch,
            remoteSha256 = sha256,
            downloadUrl = downloadUrl,
            fullApkUrl = downloadUrl,
            targetApkSha256 = sha256,
            deltaManifestUrl = deltaManifestUrl.orEmpty()
        )
    }

    private fun parseSha256FromDigest(raw: String): String {
        val trimmed = raw.trim().lowercase(Locale.US)
        if (trimmed.isBlank()) return ""
        val hex = if (trimmed.startsWith("sha256:")) trimmed.removePrefix("sha256:") else trimmed
        return if (hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' }) hex else ""
    }

    private fun fetchSha256FromChecksumsFile(url: String, apkName: String): String {
        val text = fetchPlainText(appendCacheBuster(url)) ?: return ""
        var singleHex = ""
        var count = 0
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            val match = Regex("([0-9a-fA-F]{64})").find(line) ?: continue
            val hex = match.groupValues[1].lowercase(Locale.US)
            count++
            if (singleHex.isBlank()) singleHex = hex
            if (line.contains(apkName, ignoreCase = true)) {
                return hex
            }
        }
        return if (count == 1) singleHex else ""
    }

    private fun fetchJsonText(urlStr: String): String? = runCatching {
        val conn = openFollowingRedirects(urlStr, "application/vnd.github+json")
        try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun fetchPlainText(urlStr: String): String? = runCatching {
        val conn = openFollowingRedirects(urlStr, "text/plain")
        try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun openFollowingRedirects(urlStr: String, acceptHeader: String): HttpURLConnection {
        var currentUrl = urlStr
        var redirects = 0
        while (true) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Pragma", "no-cache")
                setRequestProperty("User-Agent", "LumaLab-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 300..399 && redirects < 6) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect without Location")
                currentUrl = URL(URL(currentUrl), loc).toString()
                redirects++
                continue
            }
            return conn
        }
    }

    private fun getPackageLastUpdateTime(context: Context): Long = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        info.lastUpdateTime
    }.getOrDefault(0L)

    private fun getOrComputeInstalledApkSha256(context: Context, pkgLastUpdateTime: Long): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cachedTime = prefs.getLong(KEY_LOCAL_PKG_TIME, -1L)
        val cachedHash = prefs.getString(KEY_LOCAL_SHA256, null)
        if (pkgLastUpdateTime > 0L && cachedTime == pkgLastUpdateTime && !cachedHash.isNullOrBlank()) {
            return cachedHash
        }
        val apkPath = runCatching { context.applicationInfo.sourceDir }.getOrNull() ?: return ""
        val file = File(apkPath)
        if (!file.exists()) return ""
        val computed = computeFileSha256(file)
        if (computed.isNotBlank() && pkgLastUpdateTime > 0L) {
            prefs.edit()
                .putLong(KEY_LOCAL_PKG_TIME, pkgLastUpdateTime)
                .putString(KEY_LOCAL_SHA256, computed)
                .apply()
        }
        return computed
    }

    fun computeFileSha256(file: File): String = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buffer)
                if (n <= 0) break
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    fun parseIso8601UtcMs(iso: String): Long {
        if (iso.isBlank()) return 0L
        val formats = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX"
        )
        for (pat in formats) {
            val parsed = runCatching {
                SimpleDateFormat(pat, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    fun isRemoteTagNewer(remoteTag: String, localVersion: String): Boolean {
        val rParts = parseVersionParts(remoteTag)
        val lParts = parseVersionParts(localVersion)
        if (rParts.isEmpty() || lParts.isEmpty()) return false
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    fun parseMultilingualReleaseNotes(rawBody: String): MultilingualReleaseNotes {
        val text = rawBody.trim()
        if (text.isBlank()) return MultilingualReleaseNotes()

        val markerRegex = Regex("""<!--\s*LANG:(EN|ML|AR|HI)\s*-->""", RegexOption.IGNORE_CASE)
        val matches = markerRegex.findAll(text).toList()
        if (matches.isEmpty()) {
            return MultilingualReleaseNotes(rawFallback = text)
        }

        val sections = mutableMapOf<String, String>()
        for (i in matches.indices) {
            val code = matches[i].groupValues[1].uppercase(Locale.US)
            val start = matches[i].range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else text.length
            var slice = text.substring(start, end).trim()
            // Trim trailing shared contact/footer block separated by --- if it appears after the last language section
            if (i == matches.lastIndex) {
                val hrIdx = slice.indexOf("\n---")
                if (hrIdx > 0) {
                    slice = slice.substring(0, hrIdx).trim()
                }
            }
            // Strip any standalone markdown heading like "## English" or "### മലയാളം" right at start of marker block
            slice = slice.replace(Regex("""^#{1,3}\s+[^\n]+\n+"""), "").trim()
            if (slice.isNotBlank()) {
                sections[code] = slice
            }
        }
        return MultilingualReleaseNotes(
            en = sections["EN"].orEmpty(),
            ml = sections["ML"].orEmpty(),
            ar = sections["AR"].orEmpty(),
            hi = sections["HI"].orEmpty(),
            rawFallback = text
        )
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        return cleaned.split('.', '-', '_')
            .mapNotNull { seg ->
                val digits = seg.takeWhile { it.isDigit() }
                digits.toIntOrNull()
            }
    }
}
