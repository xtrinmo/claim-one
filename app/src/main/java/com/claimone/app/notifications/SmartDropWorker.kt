package com.claimone.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.claimone.app.MainActivity
import com.claimone.app.data.FreeDataStore
import com.claimone.app.data.GamerPower
import com.claimone.app.data.claimUrl
import com.claimone.app.data.stableId
import com.claimone.app.security.NativeVault
import com.claimone.app.security.NotificationCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class SmartDropWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            NativeVault.initialize(applicationContext)
            val store = FreeDataStore(applicationContext)
            val giveaways = store.giveaways().first
            val claimed = store.claimed()
            val wishlist = store.wishlist()
            val known = store.knownIds()
            val enabledPlatforms = FreeDataStore.ALERT_PLATFORMS.filter { store.notificationPlatformEnabled(it) }.toSet()
            val types = FreeDataStore.NOTIFICATION_TYPES.associateWith { store.notificationTypeEnabled(it) }
            val input = JSONObject().apply {
                put("giveaways", org.json.JSONArray(com.google.gson.Gson().toJson(giveaways)))
                put("claimedIds", org.json.JSONArray(claimed.toList()))
                put("wishlist", org.json.JSONArray(wishlist.toList()))
                put("knownIds", org.json.JSONArray(known.toList()))
                put("enabledPlatforms", org.json.JSONArray(enabledPlatforms.toList()))
                put("enabledTypes", JSONObject(types as Map<*, *>))
            }
            val candidates = if (enabledPlatforms.isEmpty()) emptyList() else NativeVault.scoreNotifications(input.toString())
            val alreadyNotified = store.notifiedIds()
            val now = LocalTime.now()
            val quietHours = now >= LocalTime.MIDNIGHT && now < LocalTime.of(8, 0)
            candidates.asSequence()
                .filter { it.id !in alreadyNotified }
                .filter { !quietHours || (it.kind == "ending_soon" && it.score >= 100) }
                .filter { candidate -> enabledPlatforms.any { candidate.platform.contains(it, ignoreCase = true) } || enabledPlatforms.isEmpty() }
                .take(3)
                .forEach { candidate ->
                    if (postGiveaway(applicationContext, candidate)) store.markNotified(candidate.id)
                }
            store.updateKnown(giveaways.map { it.stableId() }.toSet())
            postScheduledNotices(store, giveaways.size)
            com.claimone.app.widget.FreeDropWidgetProvider.refresh(applicationContext)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private suspend fun postScheduledNotices(store: FreeDataStore, activeCount: Int) {
        val localTime = LocalTime.now()
        if (localTime >= LocalTime.MIDNIGHT && localTime < LocalTime.of(8, 0)) return
        val now = Instant.now()
        val lastDigest = store.lastDigest()?.let { runCatching { Instant.parse(it) }.getOrNull() }
        if (store.notificationTypeEnabled("weekly_digest") && (lastDigest == null || Duration.between(lastDigest, now).toDays() >= 7)) {
            if (postSimple(applicationContext, "weekly_digest", "Your weekly free-drop digest", "$activeCount active offers are ready to explore.", "claimone://free")) {
                store.setLastDigest(now.toString())
            }
        }
        val lastBackup = store.lastBackup()?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val lastReminder = store.lastBackupReminder()?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val backupDue = lastBackup == null || Duration.between(lastBackup, now).toDays() >= 30
        val reminderDue = lastReminder == null || Duration.between(lastReminder, now).toDays() >= 7
        if (store.notificationTypeEnabled("backup_reminder") && backupDue && reminderDue) {
            if (postSimple(applicationContext, "backup_reminder", "Protect your vault", "Create an encrypted backup of your Claim One accounts.", "claimone://backup")) {
                store.setLastBackupReminder(now.toString())
            }
        }
    }

    companion object {
        private const val UNIQUE_NAME = "claimone-smart-drop-check"
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SmartDropWorker>(3, TimeUnit.HOURS)
                .addTag(UNIQUE_NAME)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun postGiveaway(context: Context, candidate: NotificationCandidate): Boolean {
            createChannel(context)
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            val content = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = android.net.Uri.parse(candidate.deep_link)
                putExtra("giveaway_id", candidate.id)
            }
            val contentPending = PendingIntent.getActivity(context, candidate.id.hashCode(), content, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val claim = Intent(context, ClaimActionReceiver::class.java).apply {
                action = ClaimActionReceiver.ACTION_CLAIM
                putExtra("claim_url", candidate.claim_url)
            }
            val claimPending = PendingIntent.getBroadcast(context, candidate.id.hashCode() xor 0x434c, claim, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val title = when (candidate.kind) {
                "new_big_free" -> "New big free drop"
                "ending_soon" -> "Ending soon — still unclaimed"
                "wishlist_free" -> "On your wishlist and free"
                else -> "Free drop"
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.claimone.app.R.drawable.ic_claimone_notification)
                .setContentTitle(title)
                .setContentText(candidate.title)
                .setStyle(NotificationCompat.BigTextStyle().bigText("${candidate.title} · ${candidate.platform}"))
                .setContentIntent(contentPending)
                .addAction(android.R.drawable.ic_menu_view, "Claim", claimPending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            return runCatching { NotificationManagerCompat.from(context).notify(candidate.id.hashCode(), notification); true }.getOrDefault(false)
        }

        fun postSimple(context: Context, kind: String, title: String, message: String, deepLink: String): Boolean {
            createChannel(context)
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            val intent = Intent(context, MainActivity::class.java).apply { action = Intent.ACTION_VIEW; data = android.net.Uri.parse(deepLink) }
            val pending = PendingIntent.getActivity(context, kind.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(com.claimone.app.R.drawable.ic_claimone_notification).setContentTitle(title).setContentText(message)
                .setContentIntent(pending).setAutoCancel(true).build()
            return runCatching { NotificationManagerCompat.from(context).notify(kind.hashCode(), notification); true }.getOrDefault(false)
        }

        private const val CHANNEL_ID = "free_drops"
        private fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Free drop alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Smart giveaway, wishlist and vault reminders"
                })
            }
        }
    }
}

class ClaimActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val url = intent.getStringExtra("claim_url") ?: return
        if (url.isBlank()) return
        val view = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(view) }
    }

    companion object { const val ACTION_CLAIM = "com.claimone.app.action.CLAIM" }
}
