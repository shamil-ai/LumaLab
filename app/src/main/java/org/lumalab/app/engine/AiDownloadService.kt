package org.lumalab.app.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.lumalab.app.MainActivity
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Persistent foreground dataSync service for local AI weight downloads.
 * Keeps downloads running across app minimize, screen-off, and recents swipe-away.
 * Only stops when the user taps Pause/Stop or when all active downloads finish.
 */
class AiDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val lastNotifMs = AtomicLong(0L)

    @Volatile
    private var primaryModelId: String? = null

    private val notifManager: NotificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Intentionally keep active downloads running when user swipes app from recents.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        val action = intent?.action
        val modelId = intent?.getStringExtra(EXTRA_MODEL_ID)

        when (action) {
            ACTION_START, ACTION_RESUME -> {
                val model = modelId?.let { AiModelDownloader.modelById(it) }
                if (model == null) {
                    stopIfIdle()
                    return START_NOT_STICKY
                }
                primaryModelId = model.id
                val existingProg = AiModelDownloader.activeDownloads.value[model.id]
                promoteForeground(buildDownloadingNotification(model, existingProg))
                addPersistedActiveId(this, model.id)
                launchDownload(model)
            }

            ACTION_PAUSE -> {
                if (modelId != null) {
                    val model = AiModelDownloader.modelById(modelId)
                    promoteForeground(
                        if (model != null) buildPausedNotification(model, AiModelDownloader.activeDownloads.value[modelId])
                        else buildGenericSyncNotification("Pausing download...")
                    )
                    removePersistedActiveId(this, modelId)
                    AiModelDownloader.requestPause(applicationContext, modelId)
                    activeJobs.remove(modelId)?.cancel()

                    val nextActiveId = activeJobs.keys.firstOrNull { it != modelId }
                    if (nextActiveId != null) {
                        primaryModelId = nextActiveId
                        val nextModel = AiModelDownloader.modelById(nextActiveId)
                        if (nextModel != null) {
                            promoteForeground(buildDownloadingNotification(nextModel, AiModelDownloader.activeDownloads.value[nextActiveId]))
                        }
                    } else if (model != null) {
                        val pausedProg = AiModelDownloader.activeDownloads.value[modelId]
                        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                        notifManager.notify(NOTIF_ID, buildPausedNotification(model, pausedProg))
                        stopSelf()
                    } else {
                        stopForegroundAndSelf()
                    }
                } else {
                    stopIfIdle()
                }
            }

            ACTION_STOP -> {
                if (modelId != null) {
                    val model = AiModelDownloader.modelById(modelId)
                    promoteForeground(buildGenericSyncNotification("Stopping ${model?.name ?: "download"}..."))
                    removePersistedActiveId(this, modelId)
                    AiModelDownloader.requestStop(applicationContext, modelId)
                    activeJobs.remove(modelId)?.cancel()

                    val nextActiveId = activeJobs.keys.firstOrNull { it != modelId }
                    if (nextActiveId != null) {
                        primaryModelId = nextActiveId
                        val nextModel = AiModelDownloader.modelById(nextActiveId)
                        if (nextModel != null) {
                            promoteForeground(buildDownloadingNotification(nextModel, AiModelDownloader.activeDownloads.value[nextActiveId]))
                        }
                    } else {
                        stopForegroundAndSelf()
                    }
                } else {
                    stopIfIdle()
                }
            }

            null -> {
                val persisted = getPersistedActiveIds(this)
                val firstModel = persisted.firstNotNullOfOrNull { AiModelDownloader.modelById(it) }
                if (firstModel == null) {
                    promoteForeground(buildGenericSyncNotification("Checking downloads..."))
                    stopForegroundAndSelf()
                    return START_NOT_STICKY
                }
                primaryModelId = firstModel.id
                promoteForeground(buildDownloadingNotification(firstModel, AiModelDownloader.activeDownloads.value[firstModel.id]))
                for (id in persisted) {
                    val m = AiModelDownloader.modelById(id) ?: continue
                    if (!AiModelDownloader.isDownloaded(applicationContext, m)) {
                        launchDownload(m)
                    } else {
                        removePersistedActiveId(this, id)
                    }
                }
                if (activeJobs.isEmpty()) {
                    stopForegroundAndSelf()
                }
            }

            else -> stopIfIdle()
        }

        return START_STICKY
    }

    private fun launchDownload(model: AiDownloadableModel) {
        val current = activeJobs[model.id]
        if (current != null && current.isActive) return

        val job = serviceScope.launch {
            try {
                val res = AiModelDownloader.downloadModel(
                    context = applicationContext,
                    model = model,
                    onDetailedProgress = { prog ->
                        if (prog.state == ModelDownloadState.DOWNLOADING || prog.state == ModelDownloadState.VERIFYING) {
                            maybeNotifyProgress(model, prog)
                        }
                    }
                )
                removePersistedActiveId(applicationContext, model.id)
                activeJobs.remove(model.id)
                if (res.isSuccess) {
                    postCompletionNotification(model, success = true, detail = "Ready for offline AI (${model.sizeLabel})")
                } else {
                    val err = res.exceptionOrNull()?.message ?: "Download failed"
                    postCompletionNotification(model, success = false, detail = err)
                }
                advanceOrStopAfterFinish(model.id)
            } catch (_: CancellationException) {
                activeJobs.remove(model.id)
            }
        }
        activeJobs[model.id] = job
    }

    private fun advanceOrStopAfterFinish(finishedId: String) {
        val nextId = activeJobs.keys.firstOrNull { it != finishedId }
        if (nextId != null) {
            primaryModelId = nextId
            val nextModel = AiModelDownloader.modelById(nextId)
            if (nextModel != null) {
                notifManager.notify(
                    NOTIF_ID,
                    buildDownloadingNotification(nextModel, AiModelDownloader.activeDownloads.value[nextId])
                )
            }
        } else {
            stopForegroundAndSelf()
        }
    }

    private fun maybeNotifyProgress(model: AiDownloadableModel, prog: ModelDownloadProgress) {
        val focusId = primaryModelId ?: model.id
        if (focusId != model.id && activeJobs.containsKey(focusId)) return
        primaryModelId = model.id
        val now = SystemClock.uptimeMillis()
        val prev = lastNotifMs.get()
        if (now - prev < NOTIF_UPDATE_INTERVAL_MS && prog.state != ModelDownloadState.VERIFYING) return
        if (!lastNotifMs.compareAndSet(prev, now)) return
        notifManager.notify(NOTIF_ID, buildDownloadingNotification(model, prog))
    }

    private fun promoteForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun stopIfIdle() {
        if (activeJobs.isEmpty()) {
            promoteForeground(buildGenericSyncNotification("Finishing..."))
            stopForegroundAndSelf()
        }
    }

    private fun stopForegroundAndSelf() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notifManager.cancel(NOTIF_ID)
        stopSelf()
    }

    private fun postCompletionNotification(model: AiDownloadableModel, success: Boolean, detail: String) {
        val idx = AiModelDownloader.catalog.indexOfFirst { it.id == model.id }.coerceAtLeast(0)
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(
                if (success) android.R.drawable.stat_sys_download_done
                else android.R.drawable.stat_notify_error
            )
            .setContentTitle(if (success) "Downloaded ${model.name}" else "Download Failed: ${model.name}")
            .setContentText(detail)
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(openAppPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        notifManager.notify(NOTIF_COMPLETE_BASE + idx, notif)
    }

    private fun buildDownloadingNotification(
        model: AiDownloadableModel,
        prog: ModelDownloadProgress?
    ): Notification {
        val idx = AiModelDownloader.catalog.indexOfFirst { it.id == model.id }.coerceAtLeast(0)
        val totalBytes = (prog?.totalBytes?.takeIf { it > 0L } ?: model.sizeBytes).coerceAtLeast(1L)
        val dlBytes = (prog?.downloadedBytes ?: 0L).coerceIn(0L, totalBytes)
        val frac = (prog?.progress ?: 0f).coerceIn(0f, 1f)
        val pct = (frac * 100f).toInt().coerceIn(0, 100)
        val dlMb = dlBytes / (1024.0 * 1024.0)
        val totMb = totalBytes / (1024.0 * 1024.0)
        val speedMb = (prog?.speedBytesPerSec ?: 0.0) / (1024.0 * 1024.0)
        val extraCount = (activeJobs.size - 1).coerceAtLeast(0)

        val title = if (extraCount > 0) "${model.name} (+$extraCount more)" else model.name
        val text = when {
            prog?.state == ModelDownloadState.VERIFYING -> "Verifying SHA-256 integrity..."
            dlBytes <= 0L -> "Connecting (${model.sizeLabel})..."
            else -> String.format(Locale.US, "%.1f / %.1f MB • %.1f MB/s", dlMb, totMb, speedMb)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText("$pct%")
            .setProgress(1000, (frac * 1000f).toInt().coerceIn(0, 1000), dlBytes <= 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPendingIntent())
            .addAction(
                android.R.drawable.ic_media_pause,
                "Pause",
                serviceActionPendingIntent(ACTION_PAUSE, model.id, 100 + idx)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                serviceActionPendingIntent(ACTION_STOP, model.id, 200 + idx)
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun buildPausedNotification(
        model: AiDownloadableModel,
        prog: ModelDownloadProgress?
    ): Notification {
        val idx = AiModelDownloader.catalog.indexOfFirst { it.id == model.id }.coerceAtLeast(0)
        val totalBytes = (prog?.totalBytes?.takeIf { it > 0L } ?: model.sizeBytes).coerceAtLeast(1L)
        val dlBytes = (prog?.downloadedBytes ?: 0L).coerceIn(0L, totalBytes)
        val frac = (prog?.progress ?: (dlBytes.toFloat() / totalBytes)).coerceIn(0f, 0.99f)
        val pct = (frac * 100f).toInt().coerceIn(0, 99)
        val dlMb = dlBytes / (1024.0 * 1024.0)
        val totMb = totalBytes / (1024.0 * 1024.0)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setContentTitle("Paused: ${model.name}")
            .setContentText(String.format(Locale.US, "%.1f / %.1f MB saved", dlMb, totMb))
            .setSubText("$pct%")
            .setProgress(1000, (frac * 1000f).toInt().coerceIn(0, 1000), false)
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPendingIntent())
            .addAction(
                android.R.drawable.ic_media_play,
                "Resume",
                serviceActionPendingIntent(ACTION_RESUME, model.id, 300 + idx)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                serviceActionPendingIntent(ACTION_STOP, model.id, 400 + idx)
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun buildGenericSyncNotification(msg: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("LumaLab AI Downloads")
            .setContentText(msg)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            901,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun serviceActionPendingIntent(action: String, modelId: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, AiDownloadService::class.java).apply {
            this.action = action
            putExtra(EXTRA_MODEL_ID, modelId)
        }
        return PendingIntent.getForegroundService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ID = "lumalab_ai_downloads"
        private const val NOTIF_ID = 4201
        private const val NOTIF_COMPLETE_BASE = 4220
        private const val NOTIF_UPDATE_INTERVAL_MS = 350L

        private const val PREFS = "lumalab_ai_download_svc"
        private const val KEY_ACTIVE_IDS = "active_model_ids"

        const val ACTION_START = "org.lumalab.app.action.AI_DOWNLOAD_START"
        const val ACTION_RESUME = "org.lumalab.app.action.AI_DOWNLOAD_RESUME"
        const val ACTION_PAUSE = "org.lumalab.app.action.AI_DOWNLOAD_PAUSE"
        const val ACTION_STOP = "org.lumalab.app.action.AI_DOWNLOAD_STOP"
        const val EXTRA_MODEL_ID = "extra_model_id"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "AI Model Downloads",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Background download progress and pause/resume controls for local AI models"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }

        fun startDownload(context: Context, modelId: String) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, AiDownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MODEL_ID, modelId)
            }
            ContextCompat.startForegroundService(appCtx, intent)
        }

        fun resumeDownload(context: Context, modelId: String) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, AiDownloadService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_MODEL_ID, modelId)
            }
            ContextCompat.startForegroundService(appCtx, intent)
        }

        fun pauseDownload(context: Context, modelId: String) {
            val appCtx = context.applicationContext
            AiModelDownloader.requestPause(appCtx, modelId)
            val intent = Intent(appCtx, AiDownloadService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_MODEL_ID, modelId)
            }
            runCatching { ContextCompat.startForegroundService(appCtx, intent) }
        }

        fun stopDownload(context: Context, modelId: String) {
            val appCtx = context.applicationContext
            AiModelDownloader.requestStop(appCtx, modelId)
            removePersistedActiveId(appCtx, modelId)
            val isRunning = AiModelDownloader.activeDownloads.value.values.any {
                it.state == ModelDownloadState.DOWNLOADING || it.state == ModelDownloadState.VERIFYING
            }
            if (isRunning) {
                val intent = Intent(appCtx, AiDownloadService::class.java).apply {
                    action = ACTION_STOP
                    putExtra(EXTRA_MODEL_ID, modelId)
                }
                runCatching { ContextCompat.startForegroundService(appCtx, intent) }
            } else {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIF_ID)
                runCatching { appCtx.stopService(Intent(appCtx, AiDownloadService::class.java)) }
            }
        }

        private fun getPersistedActiveIds(context: Context): Set<String> =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_ACTIVE_IDS, emptySet())
                ?.toSet()
                .orEmpty()

        private fun addPersistedActiveId(context: Context, modelId: String) {
            val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val next = getPersistedActiveIds(context).toMutableSet().apply { add(modelId) }
            sp.edit().putStringSet(KEY_ACTIVE_IDS, next).apply()
        }

        private fun removePersistedActiveId(context: Context, modelId: String) {
            val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val next = getPersistedActiveIds(context).toMutableSet().apply { remove(modelId) }
            sp.edit().putStringSet(KEY_ACTIVE_IDS, next).apply()
        }
    }
}
