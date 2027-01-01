package com.allniteco.nitelm

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.view.View
import android.widget.RemoteViews

/** What NiteLM can be opened to do, from its icon or its widget. */
internal enum class Quick(val label: Int, val icon: Int) {
    Ask(R.string.quick_ask, R.drawable.shortcut_ask), Deep(R.string.quick_deep, R.drawable.shortcut_search), Talk(R.string.quick_talk, R.drawable.shortcut_talk);

    val action get() = "com.allniteco.nitelm.$name"
    fun intent(context: Context) = Intent(action, null, context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        // shortcut: Talk is debug-only until the release may ask for the microphone (privacy page, Data safety).
        val offered = entries.filter { it != Talk || BuildConfig.DEBUG }
        fun of(action: String?) = offered.firstOrNull { it.action == action }

        /** The list shown when the app's icon is held. Set here and not in a file, so every build offers what it has. */
        fun publish(context: Context) {
            val shortcuts = offered.mapIndexed { rank, it ->
                ShortcutInfo.Builder(context, it.name).setShortLabel(context.getString(it.label)).setIcon(Icon.createWithResource(context, it.icon)).setIntent(it.intent(context)).setRank(rank).build()
            }
            // The launcher may be busy or the phone not unlocked yet: the next start tries again.
            runCatching { context.getSystemService(ShortcutManager::class.java)?.dynamicShortcuts = shortcuts }
        }
    }
}

/** "Ask NiteLM" on the phone's home screen. */
class AskWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_ask)
        fun open(view: Int, quick: Quick) = views.setOnClickPendingIntent(view,
            PendingIntent.getActivity(context, 0, quick.intent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        open(R.id.widget_ask, Quick.Ask)
        open(R.id.widget_deep, Quick.Deep)
        if (Quick.Talk in Quick.offered) { open(R.id.widget_talk, Quick.Talk); views.setViewVisibility(R.id.widget_talk, View.VISIBLE) }
        manager.updateAppWidget(ids, views)
    }
}
