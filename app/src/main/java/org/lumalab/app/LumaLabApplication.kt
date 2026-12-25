package org.lumalab.app

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import org.opencv.android.OpenCVLoader
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LumaLabApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Keep DeviceTierManager.init synchronous (<2ms, zero disk I/O) so CanvasRenderer,
        // BitmapUtils, and LumaViewModel never hit an uninitialized tier profile.
        runCatching { org.lumalab.app.engine.DeviceTierManager.init(this) }
        installCrashHandler()
        // Defer heavy native OpenCV loading and repository prewarming off the Main Thread
        // so MainActivity + SplashIntroOverlay mount on frame 1 with zero black-screen delay.
        Thread({
            isOpenCvReady = try {
                OpenCVLoader.initLocal().also { loaded ->
                    if (!loaded) {
                        Log.w(TAG, "OpenCVLoader.initLocal() returned false")
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize OpenCV locally", t)
                false
            }
            runCatching { org.lumalab.app.engine.MyProjectsRepository.prewarmAsync(this) }
            runCatching { org.lumalab.app.engine.LumaLayerClipboard.initializeAsync(this) }
        }, "lumalab-app-init").start()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        runCatching { org.lumalab.app.engine.DeviceTierManager.onTrimMemory(level) }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { org.lumalab.app.engine.DeviceTierManager.onTrimMemory(TRIM_MEMORY_RUNNING_CRITICAL) }
    }

    private fun installCrashHandler() {
        val currentProcess = getCurrentProcessNameSafe()
        if (currentProcess.endsWith(":crash")) return

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                val report = buildString {
                    appendLine("LumaLab Uncaught Exception")
                    appendLine("Time: $ts")
                    appendLine("Thread: ${thread.name}")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})")
                    appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                    appendLine("OpenCV Ready: $isOpenCvReady")
                    appendLine()
                    appendLine(throwable.stackTraceToString())
                }

                runCatching {
                    org.lumalab.app.engine.LumaAnalytics.recordUncaughtCrash(this, throwable)
                }

                runCatching {
                    getExternalFilesDir(null)?.let { dir ->
                        dir.mkdirs()
                        File(dir, "last_crash.txt").writeText(report)
                        File(dir, "lumalab_last_crash.txt").writeText(report)
                    }
                }
                runCatching {
                    val dlDir = android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_DOWNLOADS
                    )
                    if (dlDir.exists() || dlDir.mkdirs()) {
                        File(dlDir, "lumalab_last_crash.txt").writeText(report)
                        File(dlDir, "lumalab_crash.txt").writeText(report)
                    }
                }.onFailure {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        runCatching {
                            val cv = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "lumalab_last_crash.txt")
                                put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
                                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                            }
                            contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)?.let { u ->
                                contentResolver.openOutputStream(u)?.use { os -> os.write(report.toByteArray()) }
                            }
                        }
                    }
                }

                val intent = Intent(this, CrashReportActivity::class.java).apply {
                    putExtra(CrashReportActivity.EXTRA_CRASH_TEXT, report.take(24000))
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TASK or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
                startActivity(intent)
                Thread.sleep(250)
                Process.killProcess(Process.myPid())
                System.exit(10)
            } catch (ignored: Throwable) {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    private fun getCurrentProcessNameSafe(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { getProcessName() }.getOrDefault("")
        } else {
            ""
        }
    }

    companion object {
        private const val TAG = "LumaLabApp"

        lateinit var instance: LumaLabApplication
            private set

        @Volatile
        var isOpenCvReady: Boolean = false
            private set
    }
}
