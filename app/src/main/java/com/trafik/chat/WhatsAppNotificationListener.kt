package com.trafik.chat

import android.app.Notification
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class WhatsAppNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        try { activeNotifications?.forEach { handle(it) } } catch (_: Exception) {}
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)

    private fun handle(sbn: StatusBarNotification) {
        if (Wa.connected) return // сообщения уже приходят напрямую из WhatsApp
        if (sbn.packageName != "com.whatsapp" && sbn.packageName != "com.whatsapp.w4b") return
        val n = sbn.notification
        // общая «сводка» вида «3 новых сообщения» — пропускаем
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        val chat = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        if (chat.isBlank()) return

        val reply = n.actions?.firstOrNull { it.remoteInputs?.isNotEmpty() == true }
        ChatRegistry.save(chat, ChatRegistry.Entry(sbn.key, reply, n.contentIntent))

        val isCall = n.category == Notification.CATEGORY_CALL
        val items = mutableListOf<Triple<String, String, Long>>() // отправитель, текст, время

        @Suppress("DEPRECATION")
        val arr = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (arr != null && arr.isNotEmpty()) {
            arr.filterIsInstance<Bundle>().forEach { b ->
                val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
                if (text.isNotBlank()) {
                    val sender = b.getCharSequence("sender")?.toString()?.trim().orEmpty()
                    items.add(Triple(sender, text, b.getLong("time", sbn.postTime)))
                }
            }
        }
        if (items.isEmpty()) {
            val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
            if (body.isNotBlank()) items.add(Triple("", body, sbn.postTime))
        }

        var added = false
        items.forEach { (sender, text, time) ->
            val shown = if (sender.isNotBlank() && sender != chat) "$sender: $text" else text
            val id = "$chat|$time|${text.hashCode()}"
            if (MessageStore.add(this, Message(id, chat, shown, time, typeOf(text, isCall)))) added = true
        }
        if (added) sendBroadcast(Intent(MainActivity.ACTION_REFRESH).setPackage(packageName))
    }

    private fun typeOf(body: String, isCall: Boolean): Int {
        val b = body.lowercase()
        val short = body.length < 60
        return when {
            isCall || (short && (b.contains("voice call") || b.contains("video call") || b.contains("звонок"))) -> TYPE_CALL
            body.startsWith("🎤") || (short && (b.contains("voice message") || b.contains("голосовое"))) -> TYPE_VOICE
            else -> TYPE_TEXT
        }
    }
}
