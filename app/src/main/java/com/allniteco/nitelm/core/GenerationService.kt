package com.allniteco.nitelm.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.allniteco.nitelm.MainActivity
import com.allniteco.nitelm.R

/**
 * Holds the app in the foreground while an answer is written or a model loads, so switching to recents (or another
 * app) does not freeze or kill it mid-answer. It does no work itself; the view model starts and stops it.
 * shortcut: a short service is capped at about 3 minutes by Android 14+; past that the answer carries on as an
 * ordinary background process (it may pause until the app is reopened), never cancelled.
 */
class GenerationService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Answers in progress", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_nitelm)
            .setContentTitle("NiteLM is answering")
            .setContentText("Your answer keeps going on this phone.")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0)
        } catch (_: RuntimeException) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    // A short service must stop when its time is up, or Android ends the app.
    override fun onTimeout(startId: Int) = stopSelf()
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    companion object {
        private const val CHANNEL = "answers"
        private const val NOTIFICATION_ID = 7

        fun keep(context: Context, busy: Boolean) {
            val intent = Intent(context, GenerationService::class.java)
            if (!busy) { context.stopService(intent); return }
            // Starting is only allowed while the app is in front; an answer always starts there.
            try { context.startForegroundService(intent) } catch (_: RuntimeException) { }
        }
    }
}
