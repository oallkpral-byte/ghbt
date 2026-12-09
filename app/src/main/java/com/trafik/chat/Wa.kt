package com.trafik.chat

import android.content.Context
import android.content.Intent
import wabridge.Listener
import wabridge.Wabridge

/** Обёртка над Go-мостом. Все события из WhatsApp приходят в onMessage и падают в MessageStore. */
object Wa : Listener {
    private lateinit var app: Context
    @Volatile var started = false
    @Volatile var paired = false
    @Volatile var connected = false
    @Volatile var error = ""

    fun start(c: Context) {
        if (started) return
        started = true
        app = c.applicationContext
        Thread {
            try {
                Wabridge.start(app.filesDir.absolutePath, this)
                paired = Wabridge.isPaired()
            } catch (e: Exception) {
                error = e.message ?: "ошибка запуска"
                started = false
            }
            ping()
        }.start()
    }

    @Throws(Exception::class)
    fun pair(phone: String): String = Wabridge.pairWithPhone(phone)

    @Throws(Exception::class)
    fun send(jid: String, text: String) = Wabridge.sendText(jid, text)

    private fun ping() {
        if (::app.isInitialized) app.sendBroadcast(Intent(MainActivity.ACTION_REFRESH).setPackage(app.packageName))
    }

    override fun onConnected() { connected = true; paired = true; ping() }
    override fun onLoggedOut() { connected = false; paired = false; ping() }

    override fun onMessage(
        id: String, jid: String, chatName: String, sender: String, text: String,
        media: String, kind: Long, ts: Long, out: Boolean
    ) {
        val body = if (jid.endsWith("@g.us") && !out && sender.isNotBlank()) "$sender: $text" else text
        MessageStore.add(app, Message(id, chatName, body, ts * 1000, kind.toInt(), out, jid, media))
        ping()
    }
}
