package org.lumalab.app.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.lumalab.app.model.ProjectState
import java.io.File

/**
 * Atomic auto-save & crash recovery manager (`filesDir/autosave/recovery.lb`).
 * Marks a clean-exit flag when the user exits normally; if killed unexpectedly with unsaved
 * edits, offers a 1-tap Recover / Discard prompt on next launch.
 */
object AutoSaveManager {

    private const val DIR_NAME = "autosave"
    private const val FILE_NAME = "recovery.lb"
    private const val PREFS = "lumalab_autosave_prefs"
    private const val KEY_DIRTY = "session_dirty_unclean_exit"

    private fun recoveryFile(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        return File(dir, FILE_NAME)
    }

    suspend fun saveRecoverySnapshot(context: Context, state: ProjectState) {
        withContext(Dispatchers.IO) {
            runCatching {
                val jsonText = ProjectSerializer.toJson(state).toString()
                ProjectSerializer.writeTextAtomic(recoveryFile(context), jsonText)
                context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_DIRTY, true)
                    .apply()
            }
        }
    }

    fun markCleanExit(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DIRTY, false)
            .apply()
    }

    fun hasUncleanRecovery(context: Context): Boolean {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val file = recoveryFile(context)
        return sp.getBoolean(KEY_DIRTY, false) && file.exists() && file.length() > 120L
    }

    suspend fun loadRecoverySnapshot(context: Context): ProjectState? = withContext(Dispatchers.IO) {
        runCatching {
            val file = recoveryFile(context)
            if (!file.exists()) return@runCatching null
            ProjectSerializer.fromJson(JSONObject(file.readText()))
        }.getOrNull()
    }

    fun clearRecovery(context: Context) {
        markCleanExit(context)
        runCatching { recoveryFile(context).delete() }
    }
}
