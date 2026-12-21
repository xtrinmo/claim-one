package com.freevault.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.freevault.app.MainActivity
import com.freevault.app.R
import com.freevault.app.data.FreeDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FreeDropWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val job = SupervisorJob()
        CoroutineScope(Dispatchers.IO + job).launch {
            try {
                val offers = FreeDataStore(context).cachedGiveaways()
                val title = offers.firstOrNull()?.title ?: "Open FreeVault to find free drops"
                val id = offers.firstOrNull()?.id
                ids.forEach { widgetId ->
                    val views = RemoteViews(context.packageName, R.layout.free_drop_widget)
                    views.setTextViewText(R.id.widget_count, "${offers.size} free drops")
                    views.setTextViewText(R.id.widget_title, title.take(70))
                    val target = Intent(context, MainActivity::class.java).apply {
                        action = Intent.ACTION_VIEW
                        data = Uri.parse(if (id == null) "freevault://free" else "freevault://giveaway/$id")
                    }
                    val click = PendingIntent.getActivity(context, widgetId, target, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    views.setOnClickPendingIntent(R.id.widget_open, click)
                    manager.updateAppWidget(widgetId, views)
                }
            } finally { pending.finish(); job.cancel() }
        }
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = android.content.ComponentName(context, FreeDropWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) context.sendBroadcast(Intent(context, FreeDropWidgetProvider::class.java)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }
}
