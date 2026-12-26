package org.lumalab.app.engine

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore (AES/GCM/NoPadding) key vault for all AI provider API keys.
 * - Encrypts keys before persisting to SharedPreferences
 * - Migrates legacy plaintext or older encrypted keys transparently
 * - NEVER logs keys to Logcat or analytics
 */
object AiKeyStore {
    private const val PREFS_NAME = "lumalab_ai_secure_vault"
    private const val LEGACY_SECURE_PREFS = "lumalab_ai_secure_prefs"
    private const val LEGACY_STUDIO_PREFS = "lumalab_ai_studio_prefs"
    private const val KEY_ALIAS = "lumalab_ai_master_gcm_key_v1"

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            kg.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            kg.generateKey()
        }
    }.getOrNull()

    fun saveKey(context: Context, slotKey: String, rawValue: String) {
        val appCtx = context.applicationContext
        val trimmed = rawValue.trim()
        val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (trimmed.isEmpty()) {
            sp.edit()
                .remove("enc_$slotKey")
                .remove("iv_$slotKey")
                .remove("plain_fb_$slotKey")
                .apply()
            return
        }
        val sk = getOrCreateKey()
        val encrypted = if (sk != null) {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, sk)
                val ct = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
                val iv = cipher.iv
                sp.edit()
                    .putString("enc_$slotKey", Base64.encodeToString(ct, Base64.NO_WRAP))
                    .putString("iv_$slotKey", Base64.encodeToString(iv, Base64.NO_WRAP))
                    .remove("plain_fb_$slotKey")
                    .apply()
                true
            }.getOrDefault(false)
        } else false

        if (!encrypted) {
            sp.edit().putString("plain_fb_$slotKey", trimmed).apply()
        }
    }

    fun loadKey(context: Context, slotKey: String): String {
        val appCtx = context.applicationContext
        val sp = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ctStr = sp.getString("enc_$slotKey", null)
        val ivStr = sp.getString("iv_$slotKey", null)
        val sk = getOrCreateKey()
        if (!ctStr.isNullOrBlank() && !ivStr.isNullOrBlank() && sk != null) {
            val dec = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    sk,
                    GCMParameterSpec(128, Base64.decode(ivStr, Base64.NO_WRAP))
                )
                String(cipher.doFinal(Base64.decode(ctStr, Base64.NO_WRAP)), Charsets.UTF_8)
            }.getOrNull()
            if (!dec.isNullOrBlank()) return dec
        }
        sp.getString("plain_fb_$slotKey", null)?.takeIf { it.isNotBlank() }?.let { return it }
        return ""
    }

    fun saveProviderKey(context: Context, provider: AiProvider, rawKey: String) {
        saveKey(context, "prov_${provider.name}", rawKey)
        // Clear any legacy plaintext entry cleanly
        context.applicationContext.getSharedPreferences(LEGACY_STUDIO_PREFS, Context.MODE_PRIVATE)
            .edit().remove("api_key_${provider.name}").apply()
    }

    fun loadProviderKey(context: Context, provider: AiProvider): String {
        val direct = loadKey(context, "prov_${provider.name}")
        if (direct.isNotBlank()) return direct
        val appCtx = context.applicationContext
        // Transparent one-time migration from legacy storage
        if (provider == AiProvider.GEMINI) {
            val legacyGem = GeminiApiClient.loadLegacyKeyOnly(appCtx)
            if (legacyGem.isNotBlank()) {
                saveProviderKey(appCtx, AiProvider.GEMINI, legacyGem)
                return legacyGem
            }
        }
        val legacyStudio = appCtx.getSharedPreferences(LEGACY_STUDIO_PREFS, Context.MODE_PRIVATE)
        val legacyPlain = legacyStudio.getString("api_key_${provider.name}", "")?.trim().orEmpty()
        if (legacyPlain.isNotBlank()) {
            saveProviderKey(appCtx, provider, legacyPlain)
            return legacyPlain
        }
        return ""
    }

    fun saveBgProviderKey(context: Context, provider: BgRemoveProvider, rawKey: String) {
        saveKey(context, "bg_${provider.name}", rawKey)
        context.applicationContext.getSharedPreferences(LEGACY_STUDIO_PREFS, Context.MODE_PRIVATE)
            .edit().remove("bg_api_key_${provider.name}").apply()
    }

    fun loadBgProviderKey(context: Context, provider: BgRemoveProvider): String {
        val direct = loadKey(context, "bg_${provider.name}")
        if (direct.isNotBlank()) return direct
        val legacyStudio = context.applicationContext.getSharedPreferences(LEGACY_STUDIO_PREFS, Context.MODE_PRIVATE)
        val legacyPlain = legacyStudio.getString("bg_api_key_${provider.name}", "")?.trim().orEmpty()
        if (legacyPlain.isNotBlank()) {
            saveBgProviderKey(context, provider, legacyPlain)
            return legacyPlain
        }
        return ""
    }

    fun isEncryptedVaultActive(context: Context): Boolean = getOrCreateKey() != null
}
