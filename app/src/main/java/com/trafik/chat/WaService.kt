package com.trafik.chat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/** Держит приложение живым, чтобы соединение с WhatsApp не обрывалось в фоне. */
class WaService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("wa", "Соединение с WhatsApp", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "wa")
            .setContentTitle("TRAFIK CHAT")
            .setContentText("Связь с WhatsApp активна")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(1, n)
        Wa.start(this)
        return START_STICKY
    }
}
