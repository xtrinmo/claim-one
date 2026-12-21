package com.freevault.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.freevault.app.BuildConfig
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.UUID

private val Context.freePrefs by preferencesDataStore(name = "freevault_preferences")

interface GamerPowerApi {
    @GET("giveaways") suspend fun giveaways(@Query("platform") platform: String? = null): List<Giveaway>
}

object GamerPower {
    private val api = Retrofit.Builder()
        .baseUrl("https://www.gamerpower.com/api/")
        .addConverterFactory(GsonConverterFactory.create())
        .build().create(GamerPowerApi::class.java)
    private val gson = Gson()
    private val offerListType = object : TypeToken<List<Giveaway>>() {}.type

    suspend fun fetch(): List<Giveaway> {
        val readyDataUrl = BuildConfig.PUBLIC_DATA_URL
        if (readyDataUrl.isNotBlank()) {
            try {
                return withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val connection = java.net.URL(readyDataUrl).openConnection().apply {
                        connectTimeout = 12_000
                        readTimeout = 18_000
                        setRequestProperty("Accept", "application/json")
                    }
                    connection.getInputStream().bufferedReader().use { gson.fromJson<List<Giveaway>>(it, offerListType) ?: emptyList() }
                }
            } catch (_: Exception) { /* Fall back to the public API when the cloud cache is not configured. */ }
        }
        return api.giveaways()
    }
}

data class Giveaway(
    val id: String = "",
    val title: String = "",
    val worth: String = "N/A",
    val thumbnail: String = "",
    val image: String = "",
    val description: String = "",
    val instructions: String = "",
    val open_giveaway_url: String = "",
    val published_date: String = "",
    @com.google.gson.annotations.SerializedName("type") val type: String = "Game",
    val platforms: String = "",
    val end_date: String = "N/A",
    val status: String = "Active",
    val gamerpower_url: String = "",
    val source: String = "GamerPower",
)

class FreeDataStore(private val context: Context) {
    private val gson = Gson()
    private val cacheKey = stringPreferencesKey("giveaways_cache")
    private val claimedKey = stringSetPreferencesKey("claimed_ids")
    private val claimedRecordsKey = stringPreferencesKey("claimed_records")
    private val claimedListType = object : TypeToken<List<Giveaway>>() {}.type
    private val savedKey = stringSetPreferencesKey("saved_ids")
    private val wishlistKey = stringSetPreferencesKey("wishlist_keywords")
    private val knownKey = stringSetPreferencesKey("known_giveaway_ids")
    private val notifiedKey = stringSetPreferencesKey("notified_giveaway_ids")
    private val enabledPlatformsKey = stringSetPreferencesKey("enabled_platforms")
    private val typePrefix = "notification_type_"
    private val platformPrefix = "notification_platform_"
    private val lastDigestKey = stringPreferencesKey("last_weekly_digest")
    private val lastBackupKey = stringPreferencesKey("last_backup_time")
    private val lastBackupReminderKey = stringPreferencesKey("last_backup_reminder")
    private val hapticsKey = booleanPreferencesKey("haptics_enabled")
    private val itemsType = object : TypeToken<List<Giveaway>>() {}.type

    suspend fun cachedGiveaways(): List<Giveaway> {
        val cached = context.freePrefs.data.first()[cacheKey]
        return if (cached.isNullOrBlank()) emptyList() else gson.fromJson(cached, itemsType)
    }

    suspend fun giveaways(): Pair<List<Giveaway>, Boolean> {
        return try {
            val fresh = GamerPower.fetch().distinctBy { it.id }
            context.freePrefs.edit { it[cacheKey] = gson.toJson(fresh) }
            fresh to false
        } catch (_: Exception) {
            val cached = context.freePrefs.data.first()[cacheKey]
            (if (cached.isNullOrBlank()) emptyList() else gson.fromJson<List<Giveaway>>(cached, itemsType)) to true
        }
    }

    suspend fun claimed(): Set<String> = context.freePrefs.data.first()[claimedKey].orEmpty()
    suspend fun claimedLibrary(): List<Giveaway> {
        val raw = context.freePrefs.data.first()[claimedRecordsKey]
        return if (raw.isNullOrBlank()) emptyList() else gson.fromJson(raw, claimedListType)
    }
    suspend fun saved(): Set<String> = context.freePrefs.data.first()[savedKey].orEmpty()
    suspend fun wishlist(): Set<String> = context.freePrefs.data.first()[wishlistKey].orEmpty()
    suspend fun knownIds(): Set<String> = context.freePrefs.data.first()[knownKey].orEmpty()
    suspend fun notifiedIds(): Set<String> = context.freePrefs.data.first()[notifiedKey].orEmpty()
    suspend fun enabledPlatforms(): Set<String> = context.freePrefs.data.first()[enabledPlatformsKey] ?: DEFAULT_PLATFORMS
    suspend fun notificationTypeEnabled(type: String): Boolean = context.freePrefs.data.first()[booleanPreferencesKey(typePrefix + type)] ?: true
    suspend fun notificationPlatformEnabled(platform: String): Boolean = context.freePrefs.data.first()[booleanPreferencesKey(platformPrefix + platform.lowercase())] ?: true
    suspend fun lastDigest(): String? = context.freePrefs.data.first()[lastDigestKey]
    suspend fun lastBackup(): String? = context.freePrefs.data.first()[lastBackupKey]
    suspend fun lastBackupReminder(): String? = context.freePrefs.data.first()[lastBackupReminderKey]
    suspend fun hapticsEnabled(): Boolean = context.freePrefs.data.first()[hapticsKey] ?: true

    suspend fun toggleClaimed(id: String) = toggleSet(claimedKey, id)
    suspend fun markClaimed(item: Giveaway) { context.freePrefs.edit { prefs ->
        prefs[claimedKey] = prefs[claimedKey].orEmpty() + item.id
        val existing = prefs[claimedRecordsKey]?.let { runCatching { gson.fromJson<List<Giveaway>>(it, claimedListType) }.getOrNull() }.orEmpty()
        prefs[claimedRecordsKey] = gson.toJson((existing.filterNot { it.id == item.id } + item).takeLast(1000))
    } }
    suspend fun unmarkClaimed(id: String) { context.freePrefs.edit { prefs ->
        prefs[claimedKey] = prefs[claimedKey].orEmpty() - id
        val existing = prefs[claimedRecordsKey]?.let { runCatching { gson.fromJson<List<Giveaway>>(it, claimedListType) }.getOrNull() }.orEmpty()
        prefs[claimedRecordsKey] = gson.toJson(existing.filterNot { it.id == id })
    } }
    suspend fun toggleSaved(id: String) = toggleSet(savedKey, id)
    suspend fun addWishlist(keyword: String) { context.freePrefs.edit { prefs -> prefs[wishlistKey] = prefs[wishlistKey].orEmpty() + keyword.trim().lowercase() } }
    suspend fun removeWishlist(keyword: String) { context.freePrefs.edit { prefs -> prefs[wishlistKey] = prefs[wishlistKey].orEmpty() - keyword } }
    suspend fun updateKnown(ids: Set<String>) { context.freePrefs.edit { prefs -> prefs[knownKey] = (prefs[knownKey].orEmpty() + ids).toList().takeLast(500).toSet() } }
    suspend fun markNotified(id: String) { context.freePrefs.edit { prefs -> prefs[notifiedKey] = (prefs[notifiedKey].orEmpty() + id).toList().takeLast(1000).toSet() } }
    suspend fun setNotificationType(type: String, enabled: Boolean) { context.freePrefs.edit { it[booleanPreferencesKey(typePrefix + type)] = enabled } }
    suspend fun setNotificationPlatform(platform: String, enabled: Boolean) { context.freePrefs.edit { it[booleanPreferencesKey(platformPrefix + platform.lowercase())] = enabled } }
    suspend fun setPlatformEnabled(platform: String, enabled: Boolean) { context.freePrefs.edit { p -> p[enabledPlatformsKey] = if (enabled) p[enabledPlatformsKey].orEmpty() + platform else p[enabledPlatformsKey].orEmpty() - platform } }
    suspend fun setLastDigest(value: String) { context.freePrefs.edit { it[lastDigestKey] = value } }
    suspend fun setLastBackup(value: String) { context.freePrefs.edit { it[lastBackupKey] = value } }
    suspend fun setLastBackupReminder(value: String) { context.freePrefs.edit { it[lastBackupReminderKey] = value } }
    suspend fun setHapticsEnabled(value: Boolean) { context.freePrefs.edit { it[hapticsKey] = value } }

    private suspend fun toggleSet(key: androidx.datastore.preferences.core.Preferences.Key<Set<String>>, value: String) {
        context.freePrefs.edit { prefs -> prefs[key] = if (value in prefs[key].orEmpty()) prefs[key].orEmpty() - value else prefs[key].orEmpty() + value }
    }

    companion object {
        val DEFAULT_PLATFORMS = setOf("epic", "steam", "gog", "android")
        val ALERT_PLATFORMS = listOf("epic", "steam", "gog", "android", "playstation", "xbox", "nintendo", "riot", "ea", "ubisoft", "discord", "github")
        val PLATFORM_FILTERS = listOf("All", "Epic", "Steam", "GOG", "Android")
        val NOTIFICATION_TYPES = listOf("new_big_free", "ending_soon", "wishlist_free", "weekly_digest", "backup_reminder")
    }
}

fun Giveaway.claimUrl(): String = open_giveaway_url.ifBlank { gamerpower_url }
fun Giveaway.matchesPlatform(filter: String): Boolean = filter == "All" || platforms.contains(filter, ignoreCase = true)
fun Giveaway.worthValue(): Double = Regex("[0-9]+(?:\\.[0-9]+)?").find(worth)?.value?.toDoubleOrNull() ?: 0.0
fun Giveaway.stableId(): String = id.ifBlank { UUID.nameUUIDFromBytes(title.toByteArray()).toString() }

val ACCOUNT_TEMPLATES = listOf("Google", "Facebook", "Instagram", "Threads", "Steam", "Epic", "GOG", "Ubisoft", "EA", "Riot", "Xbox", "PlayStation", "Nintendo", "Discord", "GitHub")
val OFFICIAL_SECURITY_URLS = mapOf(
    "Google" to "https://myaccount.google.com/security",
    "Facebook" to "https://accountscenter.facebook.com/password_and_security/",
    "Instagram" to "https://accountscenter.instagram.com/password_and_security/",
    "Threads" to "https://accountscenter.instagram.com/password_and_security/",
    "Steam" to "steam://open/main",
    "Epic" to "https://www.epicgames.com/account/password",
    "GOG" to "https://www.gog.com/account/settings/security",
    "Ubisoft" to "https://account.ubisoft.com/",
    "EA" to "https://myaccount.ea.com/",
    "Riot" to "https://account.riotgames.com/",
    "Xbox" to "https://account.microsoft.com/security",
    "PlayStation" to "https://www.playstation.com/acct/security/",
    "Nintendo" to "https://accounts.nintendo.com/",
    "Discord" to "https://discord.com/users/@me",
    "GitHub" to "https://github.com/settings/security",
)
