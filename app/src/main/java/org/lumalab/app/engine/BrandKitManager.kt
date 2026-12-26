package org.lumalab.app.engine

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

@Immutable
data class BrandKitProfile(
    val id: String = UUID.randomUUID().toString().take(8),
    val brandName: String = "My Brand",
    val logoPath: String? = null,
    val primaryColor: Int = 0xFF2680EB.toInt(),
    val secondaryColor: Int = 0xFFF59E0B.toInt(),
    val accentColor: Int = 0xFF10B981.toInt(),
    val favoriteFontKeys: List<String> = emptyList(),
    val whatsappLink: String = "",
    val websiteUrl: String = "",
    val phoneNumber: String = "",
    val instagramHandle: String = "",
    val injectIntoAi: Boolean = true
)

object BrandKitManager {
    private const val PREFS = "lumalab_brand_kit_prefs"
    private const val KEY_PROFILES = "brand_profiles_json"
    private const val KEY_ACTIVE_ID = "active_brand_id"

    fun listProfiles(context: Context): List<BrandKitProfile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PROFILES, null)
        if (raw.isNullOrBlank()) {
            val def = BrandKitProfile(
                id = "default_brand",
                brandName = "Grafyxora Studio",
                primaryColor = 0xFF2680EB.toInt(),
                secondaryColor = 0xFFF59E0B.toInt(),
                accentColor = 0xFF10B981.toInt(),
                whatsappLink = "https://wa.me/916238986403"
            )
            saveProfiles(context, listOf(def))
            setActiveProfileId(context, def.id)
            return listOf(def)
        }
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val fArr = o.optJSONArray("fonts") ?: JSONArray()
                val fonts = List(fArr.length()) { fArr.optString(it) }.filter { it.isNotBlank() }
                BrandKitProfile(
                    id = o.optString("id", UUID.randomUUID().toString().take(8)),
                    brandName = o.optString("brandName", "Brand"),
                    logoPath = o.optString("logoPath", "").ifBlank { null },
                    primaryColor = o.optInt("primaryColor", 0xFF2680EB.toInt()),
                    secondaryColor = o.optInt("secondaryColor", 0xFFF59E0B.toInt()),
                    accentColor = o.optInt("accentColor", 0xFF10B981.toInt()),
                    favoriteFontKeys = fonts,
                    whatsappLink = o.optString("whatsappLink", ""),
                    websiteUrl = o.optString("websiteUrl", ""),
                    phoneNumber = o.optString("phoneNumber", ""),
                    instagramHandle = o.optString("instagramHandle", ""),
                    injectIntoAi = o.optBoolean("injectIntoAi", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun getActiveProfile(context: Context): BrandKitProfile {
        val list = listProfiles(context)
        val activeId = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ACTIVE_ID, null)
        return list.firstOrNull { it.id == activeId } ?: list.first()
    }

    fun setActiveProfileId(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACTIVE_ID, id).apply()
    }

    fun saveProfile(context: Context, profile: BrandKitProfile): List<BrandKitProfile> {
        val existing = listProfiles(context).toMutableList()
        val idx = existing.indexOfFirst { it.id == profile.id }
        if (idx >= 0) existing[idx] = profile else existing.add(0, profile)
        saveProfiles(context, existing)
        setActiveProfileId(context, profile.id)
        return existing
    }

    fun deleteProfile(context: Context, id: String): List<BrandKitProfile> {
        val next = listProfiles(context).filterNot { it.id == id }
        saveProfiles(context, next)
        return listProfiles(context)
    }

    private fun saveProfiles(context: Context, list: List<BrandKitProfile>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("brandName", p.brandName)
                put("logoPath", p.logoPath ?: "")
                put("primaryColor", p.primaryColor)
                put("secondaryColor", p.secondaryColor)
                put("accentColor", p.accentColor)
                put("fonts", JSONArray(p.favoriteFontKeys))
                put("whatsappLink", p.whatsappLink)
                put("websiteUrl", p.websiteUrl)
                put("phoneNumber", p.phoneNumber)
                put("instagramHandle", p.instagramHandle)
                put("injectIntoAi", p.injectIntoAi)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PROFILES, arr.toString()).apply()
    }

    fun importLogoFromUri(context: Context, uri: Uri): String? = runCatching {
        val dir = File(context.filesDir, "brand_logos").apply { mkdirs() }
        val outFile = File(dir, "logo_${System.currentTimeMillis()}.png")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output -> input.copyTo(output) }
        }
        if (outFile.exists() && outFile.length() > 0L) outFile.absolutePath else null
    }.getOrNull()
}
