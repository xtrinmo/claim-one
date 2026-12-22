package com.claimone.app.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class LinkedAccountProfile(
    val platform: String,
    val loginMethod: String,
    val accountId: String,
    val displayName: String,
    val avatarUrl: String = "",
    val isSessionActive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Stores provider profile metadata and refresh tokens encrypted with an Android Keystore AES key.
 * Passwords are never accepted or stored here.
 */
object TokenStore {
    private const val PREFS = "claimone_oauth_profiles"
    private const val KEY_ALIAS = "claimone_oauth_token_key"
    private const val STORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(byteArrayOf(iv.size.toByte()) + iv + body, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? = runCatching {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLength = raw[0].toInt()
        val iv = raw.copyOfRange(1, 1 + ivLength)
        val body = raw.copyOfRange(1 + ivLength, raw.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(body), Charsets.UTF_8)
    }.getOrNull()

    private fun keyFor(platform: String, accountId: String) = "${platform.lowercase()}:$accountId"

    fun saveProfile(context: Context, profile: LinkedAccountProfile, refreshToken: String?) {
        val payload = JSONObject().apply {
            put("platform", profile.platform)
            put("loginMethod", profile.loginMethod)
            put("accountId", profile.accountId)
            put("displayName", profile.displayName)
            put("avatarUrl", profile.avatarUrl)
            put("isSessionActive", profile.isSessionActive)
            put("createdAt", profile.createdAt)
            put("refreshToken", refreshToken.orEmpty())
        }
        val encrypted = runCatching { encrypt(payload.toString()) }.getOrNull() ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(keyFor(profile.platform, profile.accountId), encrypted).apply()
    }

    fun profiles(context: Context): List<LinkedAccountProfile> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.all.mapNotNull { (_, value) ->
            val plain = decrypt(value as? String ?: return@mapNotNull null) ?: return@mapNotNull null
            runCatching {
                val json = JSONObject(plain)
                LinkedAccountProfile(
                    platform = json.optString("platform"),
                    loginMethod = json.optString("loginMethod"),
                    accountId = json.optString("accountId"),
                    displayName = json.optString("displayName"),
                    avatarUrl = json.optString("avatarUrl"),
                    isSessionActive = json.optBoolean("isSessionActive"),
                    createdAt = json.optLong("createdAt"),
                )
            }.getOrNull()
        }
    }

    fun refreshToken(context: Context, platform: String, accountId: String): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val encrypted = prefs.getString(keyFor(platform, accountId), null) ?: return null
        val plain = decrypt(encrypted) ?: return null
        return JSONObject(plain).optString("refreshToken").takeIf { it.isNotBlank() }
    }

    fun delete(context: Context, platform: String, accountId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(keyFor(platform, accountId)).apply()
    }
}
