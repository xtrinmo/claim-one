package com.freevault.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object BiometricVault {
    private const val STORE = "freevault_biometric"
    private const val ALIAS = "freevault_master_password"
    private const val CIPHER = "AES/GCM/NoPadding"
    private const val KEYSTORE = "AndroidKeyStore"

    fun isConfigured(context: Context): Boolean = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).contains("ciphertext")

    fun enable(activity: FragmentActivity, password: String, onDone: (Result<Unit>) -> Unit) {
        try {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key) }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val encrypted = result.cryptoObject?.cipher?.doFinal(password.toByteArray(Charsets.UTF_8))
                            ?: error("Biometric cipher is unavailable")
                        activity.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
                            .putString("ciphertext", android.util.Base64.encodeToString(encrypted, android.util.Base64.NO_WRAP))
                            .putString("iv", android.util.Base64.encodeToString(result.cryptoObject?.cipher?.iv ?: byteArrayOf(), android.util.Base64.NO_WRAP))
                            .apply()
                        encrypted.fill(0)
                        onDone(Result.success(Unit))
                    } catch (error: Exception) { onDone(Result.failure(error)) }
                }
                override fun onAuthenticationError(code: Int, message: CharSequence) { onDone(Result.failure(IllegalStateException(message.toString()))) }
            })
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Enable biometric unlock")
                .setSubtitle("Secure this device's vault access")
                .setNegativeButtonText("Cancel").build(), BiometricPrompt.CryptoObject(cipher))
        } catch (error: Exception) { onDone(Result.failure(error)) }
    }

    fun prompt(activity: FragmentActivity, onPassword: (String) -> Unit, onError: (String) -> Unit) {
        val preferences = activity.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val encoded = preferences.getString("ciphertext", null)
        val iv = preferences.getString("iv", null)
        if (encoded == null || iv == null) { onError("Biometric unlock has not been enabled"); return }
        try {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(CIPHER).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, android.util.Base64.decode(iv, android.util.Base64.NO_WRAP)))
            }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val encrypted = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
                        val bytes = result.cryptoObject?.cipher?.doFinal(encrypted) ?: error("Biometric cipher is unavailable")
                        onPassword(String(bytes, Charsets.UTF_8))
                        bytes.fill(0)
                    } catch (error: Exception) { onError(error.message ?: "Biometric unlock failed") }
                }
                override fun onAuthenticationError(code: Int, message: CharSequence) { onError(message.toString()) }
            })
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock FreeVault")
                .setSubtitle("Use biometrics to unlock your encrypted vault")
                .setNegativeButtonText("Cancel")
                .build(), BiometricPrompt.CryptoObject(cipher))
        } catch (error: Exception) { onError(error.message ?: "Biometric unlock is unavailable") }
    }

    fun disable(context: Context) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().clear().apply()
        runCatching { (KeyStore.getInstance(KEYSTORE).apply { load(null) }).deleteEntry(ALIAS) }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build())
        }.generateKey()
    }
}
