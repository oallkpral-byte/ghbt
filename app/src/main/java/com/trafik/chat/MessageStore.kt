package com.trafik.chat

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

const val TYPE_TEXT = 0
const val TYPE_VOICE = 1
const val TYPE_CALL = 2

data class Message(
    val id: String,
    val chat: String,
    val body: String,
    val time: Long,
    val type: Int = TYPE_TEXT,
    val out: Boolean = false,
    val jid: String = "",
    val media: String = ""
)

object MessageStore {
    private const val PREF = "messages2"
    private const val MAX = 1000

    @Synchronized
    fun add(c: Context, m: Message): Boolean {
        val p = c.getSharedPreferences(PREF, 0)
        val a = JSONArray(p.getString("items", "[]"))
        for (i in 0 until a.length()) if (a.optJSONObject(i)?.optString("id") == m.id) return false
        a.put(JSONObject().apply {
            put("id", m.id); put("chat", m.chat); put("body", m.body); put("time", m.time)
            put("type", m.type); put("out", m.out); put("jid", m.jid); put("media", m.media)
        })
        while (a.length() > MAX) a.remove(0)
        p.edit().putString("items", a.toString()).apply()
        return true
    }

    fun all(c: Context): List<Message> {
        val a = JSONArray(c.getSharedPreferences(PREF, 0).getString("items", "[]"))
        return (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let {
                Message(
                    it.optString("id"), it.optString("chat"), it.optString("body"), it.optLong("time"),
                    it.optInt("type"), it.optBoolean("out"), it.optString("jid"), it.optString("media")
                )
            }
        }.sortedBy { it.time }
    }

    fun jidOf(c: Context, chat: String): String? =
        all(c).lastOrNull { it.chat == chat && it.jid.isNotEmpty() }?.jid
}

/** Запасной путь (без связи с WhatsApp): быстрый ответ из уведомления. */
object ChatRegistry {
    class Entry(val key: String, val reply: Notification.Action?, val open: PendingIntent?)

    private val map = mutableMapOf<String, Entry>()
    @Synchronized fun save(chat: String, e: Entry) { map[chat] = e }
    @Synchronized fun get(chat: String): Entry? = map[chat]
}
