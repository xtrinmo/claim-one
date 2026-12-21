package com.claimone.app.security

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File

object NativeVault {
    init { System.loadLibrary("claimone_core") }

    private external fun nativeInit(path: String): String
    private external fun nativeStatus(): String
    private external fun nativeCreate(password: String): String
    private external fun nativeUnlock(password: String): String
    private external fun nativeLock(): String
    private external fun nativeAutoLockExpired(): Boolean
    private external fun nativeListAccounts(): String
    private external fun nativeLoginCredentials(id: String): String
    private external fun nativeSaveAccount(accountJson: String): String
    private external fun nativeDeleteAccount(id: String): String
    private external fun nativeTotp(id: String): String
    private external fun nativeExportBackup(password: String): String
    private external fun nativeCreateRecoveryBackup(code: String): String
    private external fun nativeImportBackup(backup: String, password: String): String
    private external fun nativeSetUnlockPassword(password: String): String
    private external fun nativeScoreNotifications(input: String): String

    private val gson = Gson()

    @Synchronized fun initialize(context: Context) {
        checkResult(nativeInit(File(context.filesDir, "vault/claimone.enc").absolutePath))
    }

    @Synchronized fun status(): VaultStatus = data(nativeStatus(), VaultStatus::class.java)
    @Synchronized fun create(password: String): VaultStatus = data(nativeCreate(password), VaultStatus::class.java)
    @Synchronized fun unlock(password: String): VaultStatus = data(nativeUnlock(password), VaultStatus::class.java)
    @Synchronized fun lock() { checkResult(nativeLock()) }
    @Synchronized fun autoLockExpired(): Boolean = nativeAutoLockExpired()
    @Synchronized fun accounts(): List<AccountSummary> = data(nativeListAccounts(), Array<AccountSummary>::class.java).toList()
    @Synchronized fun loginCredentials(id: String): LoginCredentials = data(nativeLoginCredentials(id), LoginCredentials::class.java)
    @Synchronized fun saveAccount(account: AccountSecret): AccountSummary = data(nativeSaveAccount(gson.toJson(account)), AccountSummary::class.java)
    @Synchronized fun deleteAccount(id: String) { checkResult(nativeDeleteAccount(id)) }
    @Synchronized fun totp(id: String): TotpCode = data(nativeTotp(id), TotpCode::class.java)
    @Synchronized fun exportEncryptedBackup(password: String): String = data(nativeExportBackup(password), String::class.java)
    @Synchronized fun createRecoveryBackup(code: String): String = data(nativeCreateRecoveryBackup(code), String::class.java)
    @Synchronized fun importEncryptedBackup(contents: String, password: String): VaultStatus = data(nativeImportBackup(contents, password), VaultStatus::class.java)
    @Synchronized fun setUnlockPassword(password: String): VaultStatus = data(nativeSetUnlockPassword(password), VaultStatus::class.java)
    @Synchronized fun scoreNotifications(input: Any): List<NotificationCandidate> =
        data(nativeScoreNotifications(gson.toJson(input)), Array<NotificationCandidate>::class.java).toList()

    private fun <T> data(raw: String, type: Class<T>): T {
        val root = JsonParser.parseString(raw).asJsonObject
        if (!root.get("ok").asBoolean) error(root.get("error")?.asString ?: "Native core failed")
        val value = root.get("data") ?: error("Native core returned no data")
        return gson.fromJson(value, type)
    }

    private fun checkResult(raw: String) {
        val root: JsonObject = JsonParser.parseString(raw).asJsonObject
        if (!root.get("ok").asBoolean) error(root.get("error")?.asString ?: "Native core failed")
    }
}

data class VaultStatus(val configured: Boolean, val unlocked: Boolean)
data class AccountSummary(
    val id: String,
    val account_type: String,
    val account_name: String = "",
    val username: String,
    val has_password: Boolean = false,
    val has_totp: Boolean,
    val totp_algorithm: String = "SHA1",
    val totp_digits: Int = 6,
    val totp_period: Long = 30,
    val backup_code_count: Int,
    val passkey_enabled: Boolean,
    val notes: String = "",
    val logged_in: Boolean = false,
)
data class AccountSecret(
    val id: String,
    val accountType: String,
    val accountName: String = "",
    val username: String,
    val password: String = "",
    val totpInput: String = "",
    val totpAlgorithm: String = "SHA1",
    val totpDigits: Int = 6,
    val totpPeriod: Long = 30,
    val backupCodes: String = "",
    val passkeyEnabled: Boolean? = null,
    val notes: String = "",
    val loggedIn: Boolean = false,
    val clearTotp: Boolean = false,
    val clearBackupCodes: Boolean = false,
    val clearNotes: Boolean = false,
)
data class LoginCredentials(val username: String, val password: String)
data class TotpCode(val code: String, val seconds_left: Long)
data class NotificationCandidate(
    val id: String,
    val kind: String,
    val title: String,
    val platform: String,
    val claim_url: String,
    val deep_link: String,
    val score: Int,
)
