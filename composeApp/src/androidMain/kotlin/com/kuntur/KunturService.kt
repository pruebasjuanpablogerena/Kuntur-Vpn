package com.kuntur

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import com.kuntur.core.AppHolder

/**
 * Notificación permanente mientras la VPN está activa, con botones para desconectar y
 * compartir internet. También mantiene viva la app para que no la cierre el sistema.
 */
class KunturService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> { AppHolder.get().disconnect(); return START_NOT_STICKY }
            ACTION_TOGGLE_SHARE -> { AppHolder.get().toggleSharing(); return START_NOT_STICKY }
        }
        show(intent)
        return START_NOT_STICKY
    }

    private fun pending(action: String): PendingIntent = PendingIntent.getService(
        this, action.hashCode(), Intent(this, KunturService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun show(intent: Intent?) {
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Kuntur"
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: ""
        val sharing = intent?.getBooleanExtra(EXTRA_SHARING, false) ?: false
        val canShare = intent?.getBooleanExtra(EXTRA_CAN_SHARE, false) ?: false

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Estado de la VPN", NotificationManager.IMPORTANCE_LOW))

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(this, CHANNEL)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Desconectar", pending(ACTION_DISCONNECT),
                ).build()
            )
        if (canShare) {
            builder.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_share),
                    if (sharing) "Dejar de compartir" else "Compartir", pending(ACTION_TOGGLE_SHARE),
                ).build()
            )
        }
        val n = builder.build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID, n)
        }
    }

    companion object {
        const val ACTION_SHOW = "com.kuntur.SHOW"
        const val ACTION_DISCONNECT = "com.kuntur.DISCONNECT"
        const val ACTION_TOGGLE_SHARE = "com.kuntur.TOGGLE_SHARE"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
        const val EXTRA_SHARING = "sharing"
        const val EXTRA_CAN_SHARE = "canShare"
        private const val CHANNEL = "status"
        private const val ID = 1
    }
}
