package com.setazumbi.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.os.Build

object Notif {
    private const val CHANNEL = "seta_canal"
    private const val ID = 1

    private fun build(ctx: Context, text: String, actions: Array<out Notification.Action>): Notification {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Zerach Chess", NotificationManager.IMPORTANCE_LOW)
        )
        val nb = Notification.Builder(ctx, CHANNEL)
            .setContentTitle("Zerach Chess")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
        for (a in actions) nb.addAction(a)
        return nb.build()
    }

    fun startFg(s: Service, text: String, type: Int, vararg actions: Notification.Action) {
        val n = build(s, text, actions)
        if (Build.VERSION.SDK_INT >= 29) {
            s.startForeground(ID, n, type)
        } else {
            s.startForeground(ID, n)
        }
    }

    fun update(ctx: Context, text: String, vararg actions: Notification.Action) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ID, build(ctx, text, actions))
    }
}
