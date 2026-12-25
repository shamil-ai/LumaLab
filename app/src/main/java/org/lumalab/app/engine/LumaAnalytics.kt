package org.lumalab.app.engine

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.telephony.TelephonyManager
import android.view.Display
import android.view.WindowManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.lumalab.app.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Lightweight, permission-free telemetry & crash reporter for LumaLab.
 * All network I/O and filesystem checks run strictly on Dispatchers.IO with
 * silent error handling so UI stays 60fps and never crashes offline.
 */
object LumaAnalytics {

    private const val ANALYTICS_URL =
        "https://script.google.com/macros/s/AKfycbz9WIFgdcbaUC2IK-queCKmlAbmOCmQtNux8El6BTxvHorJZElKJRa6fsmxTtm1K-sB/exec"
    private const val GEO_URL = "https://ipwho.is/?fields=country,region,city,connection"
    private const val PREFS_NAME = "lumalab_analytics"
    private const val KEY_INSTALL_ID = "install_id"
    private const val KEY_CRASH_ERROR = "pending_crash_error"
    private const val KEY_CRASH_STACK = "pending_crash_stack"
    private const val KEY_CRASH_SCREEN = "pending_crash_screen"
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 6000
    private const val GEO_TIMEOUT_MS = 3000
    private const val HEARTBEAT_INTERVAL_MS = 60_000L

    private data class GeoInfo(
        val country: String = "",
        val region: String = "",
        val city: String = "",
        val isp: String = ""
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val coldSessionStarted = AtomicBoolean(false)
    private val geoFetchStarted = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cachedInstallId: String? = null

    @Volatile
    private var cachedGeo: GeoInfo = GeoInfo()

    @Volatile
    private var cachedProjectsCount: Int = 0

    @Volatile
    var currentScreen: String = "Editor"
        private set

    @Volatile
    private var isForeground: Boolean = false

    @Volatile
    private var sessionStartMs: Long = 0L

    @Volatile
    private var heartbeatJob: Job? = null

    fun setCurrentScreen(name: String) {
        if (name.isNotBlank()) {
            currentScreen = name
        }
    }

    fun initAndStartSession(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        if (!coldSessionStarted.compareAndSet(false, true)) return
        sessionStartMs = System.currentTimeMillis()
        isForeground = true

        scope.launch {
            fetchGeoOnceIfNeeded()
            refreshProjectsCountIo(ctx)
            flushPendingCrashIfAny(ctx)
            sendPayload(
                ctx = ctx,
                event = "session_start",
                isOnline = true,
                screen = currentScreen
            )
        }
    }

    fun onAppResume(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        isForeground = true
        if (sessionStartMs == 0L) {
            sessionStartMs = System.currentTimeMillis()
        }
        startHeartbeatLoop(ctx)
    }

    fun onAppPause() {
        isForeground = false
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    fun onAppStop() {
        val ctx = appContext ?: return
        isForeground = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        val elapsedMins = if (sessionStartMs > 0L) {
            val mins = (System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L) / 60_000.0
            (mins * 10.0).roundToInt() / 10.0
        } else {
            0.0
        }
        scope.launch {
            sendPayload(
                ctx = ctx,
                event = "session_end",
                isOnline = false,
                screen = currentScreen,
                sessionMins = elapsedMins
            )
        }
    }

    fun trackEvent(event: String, detail: String = "") {
        val ctx = appContext ?: return
        if (event.isBlank()) return
        val screenSnap = currentScreen
        val onlineSnap = isForeground
        scope.launch {
            sendPayload(
                ctx = ctx,
                event = event,
                detail = detail,
                isOnline = onlineSnap,
                screen = screenSnap
            )
        }
    }

    fun recordUncaughtCrash(context: Context, throwable: Throwable) {
        runCatching {
            val ctx = context.applicationContext ?: context
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val errMsg = "${throwable::class.java.simpleName}: ${throwable.message ?: "unknown"}".take(300)
            val stack = throwable.stackTraceToString().take(1500)
            prefs.edit()
                .putString(KEY_CRASH_ERROR, errMsg)
                .putString(KEY_CRASH_STACK, stack)
                .putString(KEY_CRASH_SCREEN, currentScreen)
                .commit()
        }
    }

    private fun startHeartbeatLoop(ctx: Context) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && isForeground) {
                delay(HEARTBEAT_INTERVAL_MS)
                if (!isActive || !isForeground) break
                refreshProjectsCountIo(ctx)
                sendPayload(
                    ctx = ctx,
                    event = "heartbeat",
                    isOnline = true,
                    screen = currentScreen
                )
            }
        }
    }

    private fun flushPendingCrashIfAny(ctx: Context) {
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val err = prefs.getString(KEY_CRASH_ERROR, null) ?: return
            val stack = prefs.getString(KEY_CRASH_STACK, "") ?: ""
            val crashScreen = prefs.getString(KEY_CRASH_SCREEN, "Editor") ?: "Editor"
            prefs.edit()
                .remove(KEY_CRASH_ERROR)
                .remove(KEY_CRASH_STACK)
                .remove(KEY_CRASH_SCREEN)
                .apply()
            sendPayload(
                ctx = ctx,
                event = "app_crash",
                detail = err,
                isOnline = true,
                screen = crashScreen,
                crashError = err,
                crashStack = stack
            )
        }
    }

    private fun fetchGeoOnceIfNeeded() {
        if (!geoFetchStarted.compareAndSet(false, true)) return
        runCatching {
            val conn = (URL(GEO_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = GEO_TIMEOUT_MS
                readTimeout = GEO_TIMEOUT_MS
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val json = JSONObject(body)
                    val isp = json.optJSONObject("connection")?.optString("isp", "") ?: ""
                    cachedGeo = GeoInfo(
                        country = json.optString("country", ""),
                        region = json.optString("region", ""),
                        city = json.optString("city", ""),
                        isp = isp
                    )
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun refreshProjectsCountIo(ctx: Context) {
        runCatching {
            val repoCount = MyProjectsRepository.projectsFlow.value.size
            if (repoCount > 0) {
                cachedProjectsCount = repoCount
                return
            }
            var total = 0
            val internalDir = File(ctx.filesDir, "projects")
            if (internalDir.exists() && internalDir.isDirectory) {
                total += internalDir.listFiles()?.count {
                    it.isDirectory || it.name.endsWith(".plab", true) || it.name.endsWith(".plp", true)
                } ?: 0
            }
            val extDir = PixelLabStorage.LUMALAB_PRESETS_DIR
            if (extDir.exists() && extDir.isDirectory) {
                total += extDir.listFiles()?.count {
                    it.isDirectory || it.name.endsWith(".plab", true) || it.name.endsWith(".plp", true)
                } ?: 0
            }
            cachedProjectsCount = total
        }
    }

    private fun getOrCreateInstallId(ctx: Context): String {
        cachedInstallId?.let { return it }
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_INSTALL_ID, null)
        if (!existing.isNullOrBlank()) {
            cachedInstallId = existing
            return existing
        }
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL_ID, created).apply()
        cachedInstallId = created
        return created
    }

    private fun resolveInstallerSource(ctx: Context): String = runCatching {
        val pm = ctx.packageManager
        val pkg = ctx.packageName
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pm.getInstallSourceInfo(pkg).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(pkg)
        }
        name?.takeIf { it.isNotBlank() } ?: "direct_apk"
    }.getOrDefault("direct_apk")

    private fun resolveRamMb(ctx: Context): Pair<Long, Long> = runCatching {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(mi)
            (mi.totalMem / (1024L * 1024L)) to (mi.availMem / (1024L * 1024L))
        } else {
            0L to 0L
        }
    }.getOrDefault(0L to 0L)

    private fun resolveStorageFreeGb(): Double = runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val gb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        (gb * 10.0).roundToInt() / 10.0
    }.getOrDefault(0.0)

    private fun resolveScreenResAndHz(ctx: Context): Pair<String, Int> {
        val res = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                val b = wm?.currentWindowMetrics?.bounds
                if (b != null && b.width() > 0 && b.height() > 0) {
                    "${b.width()}x${b.height()}"
                } else {
                    val dm = ctx.resources.displayMetrics
                    "${dm.widthPixels}x${dm.heightPixels}"
                }
            } else {
                val dm = ctx.resources.displayMetrics
                "${dm.widthPixels}x${dm.heightPixels}"
            }
        }.getOrDefault("unknown")

        val hz = runCatching {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            display?.refreshRate?.roundToInt()?.coerceAtLeast(30) ?: 60
        }.getOrDefault(60)

        return res to hz
    }

    private fun resolveBatteryPct(ctx: Context): Int = runCatching {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: -1
    }.getOrDefault(-1)

    private fun resolveNetworkType(ctx: Context): String = runCatching {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching "UNKNOWN"
        val net = cm.activeNetwork ?: return@runCatching "OFFLINE"
        val caps = cm.getNetworkCapabilities(net) ?: return@runCatching "OFFLINE"
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                val tm = ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                val netType = runCatching {
                    @Suppress("MissingPermission")
                    tm?.dataNetworkType ?: TelephonyManager.NETWORK_TYPE_UNKNOWN
                }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
                when (netType) {
                    TelephonyManager.NETWORK_TYPE_NR -> "5G"
                    TelephonyManager.NETWORK_TYPE_LTE -> "4G"
                    else -> "MOBILE"
                }
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            else -> "MOBILE"
        }
    }.getOrDefault("UNKNOWN")

    private fun buildPayload(
        ctx: Context,
        event: String,
        detail: String,
        isOnline: Boolean,
        screen: String,
        sessionMins: Double?,
        crashError: String?,
        crashStack: String?
    ): JSONObject {
        val (ramMb, freeRamMb) = resolveRamMb(ctx)
        val (screenRes, refreshHz) = resolveScreenResAndHz(ctx)
        val geo = cachedGeo
        val tier = runCatching { DeviceTierManager.tier.name }.getOrDefault("MID")

        return JSONObject().apply {
            put("install_id", getOrCreateInstallId(ctx))
            put("is_online", isOnline)
            put("event", event)
            if (detail.isNotBlank()) put("detail", detail)
            put("current_screen", screen)
            put("brand", Build.BRAND ?: "")
            put("model", Build.MODEL ?: "")
            put("manufacturer", Build.MANUFACTURER ?: "")
            put("android_ver", Build.VERSION.RELEASE ?: "")
            put("sdk_int", Build.VERSION.SDK_INT)
            put("app_ver", BuildConfig.VERSION_NAME)
            put("version_code", BuildConfig.VERSION_CODE)
            put("installer", resolveInstallerSource(ctx))
            put("ram_mb", ramMb)
            put("free_ram_mb", freeRamMb)
            put("storage_free_gb", resolveStorageFreeGb())
            put("cpu_abi", Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown")
            put("device_tier", tier)
            put("screen_res", screenRes)
            put("refresh_hz", refreshHz)
            put("battery_pct", resolveBatteryPct(ctx))
            put("network", resolveNetworkType(ctx))
            put("language", Locale.getDefault().language)
            put("timezone", TimeZone.getDefault().id)
            put("projects_count", cachedProjectsCount)
            if (geo.country.isNotBlank()) put("country", geo.country)
            if (geo.region.isNotBlank()) put("region", geo.region)
            if (geo.city.isNotBlank()) put("city", geo.city)
            if (geo.isp.isNotBlank()) put("isp", geo.isp)
            if (sessionMins != null) put("session_mins", sessionMins)
            if (!crashError.isNullOrBlank()) put("error", crashError)
            if (!crashStack.isNullOrBlank()) put("stack", crashStack)
        }
    }

    private fun sendPayload(
        ctx: Context,
        event: String,
        detail: String = "",
        isOnline: Boolean,
        screen: String,
        sessionMins: Double? = null,
        crashError: String? = null,
        crashStack: String? = null
    ) {
        runCatching {
            val payload = buildPayload(
                ctx = ctx,
                event = event,
                detail = detail,
                isOnline = isOnline,
                screen = screen,
                sessionMins = sessionMins,
                crashError = crashError,
                crashStack = crashStack
            ).toString()

            val conn = (URL(ANALYTICS_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                doOutput = true
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
            }
            try {
                conn.outputStream.use { os ->
                    os.write(payload.toByteArray(Charsets.UTF_8))
                    os.flush()
                }
                val code = conn.responseCode
                runCatching {
                    (if (code in 200..399) conn.inputStream else conn.errorStream)?.close()
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}
