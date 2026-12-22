package com.claimone.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.claimone.app.BuildConfig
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
import java.time.Instant

private val Context.freePrefs by preferencesDataStore(name = "claimone_preferences")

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
    val code: String = "",
    val claim_url: String = "",
    val discount_percent: Int = 0,
    val normal_price: String = "",
    val deal_price: String = "",
)

class FreeDataStore(private val context: Context) {
    private val gson = Gson()
    private val cacheKey = stringPreferencesKey("giveaways_cache")
    private val cacheUpdatedKey = stringPreferencesKey("giveaways_cache_updated")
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

    suspend fun cachedGiveaways(): List<Giveaway> = readValidCache()
    suspend fun cachedAt(): String? = context.freePrefs.data.first()[cacheUpdatedKey]

    suspend fun giveaways(): Pair<List<Giveaway>, Boolean> {
        return try {
            val fresh = GamerPower.fetch().filter(::isUsableOffer).distinctBy { it.id }
            if (fresh.isNotEmpty()) {
                context.freePrefs.edit {
                    it[cacheKey] = gson.toJson(fresh)
                    it[cacheUpdatedKey] = Instant.now().toString()
                }
                fresh to false
            } else {
                readValidCache() to true
            }
        } catch (_: Exception) {
            readValidCache() to true
        }
    }

    private suspend fun readValidCache(): List<Giveaway> {
        val raw = context.freePrefs.data.first()[cacheKey].orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching { gson.fromJson<List<Giveaway>>(raw, itemsType).orEmpty().filter(::isUsableOffer) }
            .getOrDefault(emptyList())
    }

    private fun isUsableOffer(item: Giveaway): Boolean = item.id.isNotBlank() && item.title.isNotBlank() && item.source.isNotBlank() && !item.isExpired()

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
        val PLATFORM_FILTERS = listOf("All", "Epic", "Steam", "GOG", "Xbox", "PlayStation", "Android")
        val NOTIFICATION_TYPES = listOf("new_big_free", "ending_soon", "wishlist_free", "weekly_digest", "backup_reminder")
    }
}

fun Giveaway.claimUrl(): String = claim_url.takeIf { it.startsWith("https://", true) }.orEmpty()
fun Giveaway.isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
    val raw = end_date.trim()
    if (raw.isBlank() || raw.equals("N/A", true) || raw.equals("never", true)) return false
    val expiry = runCatching { java.time.LocalDateTime.parse(raw.replace(' ', 'T')).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
        .recoverCatching { java.time.Instant.parse(raw).toEpochMilli() }.getOrNull()
    return expiry != null && expiry <= nowMillis
}
fun Giveaway.matchesPlatform(filter: String): Boolean = filter == "All" || platforms.contains(filter, ignoreCase = true)
fun Giveaway.worthValue(): Double = Regex("[0-9]+(?:\\.[0-9]+)?").find(worth)?.value?.toDoubleOrNull() ?: 0.0
fun Giveaway.stableId(): String = id.ifBlank { UUID.nameUUIDFromBytes(title.toByteArray()).toString() }
