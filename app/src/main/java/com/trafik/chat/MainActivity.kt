package com.trafik.chat

import android.app.Activity
import android.app.RemoteInput
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    companion object { const val ACTION_REFRESH = "com.trafik.chat.REFRESH" }

    private lateinit var root: LinearLayout
    private var msgBox: LinearLayout? = null
    private var scroll: ScrollView? = null
    private var current: String? = null
    private var player: MediaPlayer? = null

    private val cBg = Color.rgb(17, 27, 33)
    private val cCard = Color.rgb(32, 46, 53)
    private val cOut = Color.rgb(0, 92, 75)
    private val cGreen = Color.rgb(37, 211, 102)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { refresh() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = cBg
        window.navigationBarColor = cBg
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
            setPadding(dp(12), dp(16), dp(12), dp(8))
        }
        setContentView(root)
        Wa.start(this)
        try { startForegroundService(Intent(this, WaService::class.java)) } catch (_: Exception) {}
        render()
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(receiver, IntentFilter(ACTION_REFRESH), RECEIVER_NOT_EXPORTED)
        refresh()
    }

    override fun onPause() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        super.onPause()
    }

    override fun onDestroy() { player?.release(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (current != null) { current = null; render() } else super.onBackPressed()
    }

    private fun render() {
        root.removeAllViews(); msgBox = null; scroll = null
        val c = current
        if (c == null) renderChats() else renderChat(c)
    }

    private fun refresh() {
        val c = current
        if (c == null) render() else fillMessages(c)
    }

    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    // ---------- список чатов ----------
    private fun renderChats() {
        root.addView(tv("TRAFIK CHAT", 24f, Color.WHITE, true))
        val status = when {
            Wa.connected -> "WhatsApp: подключено"
            Wa.paired -> "WhatsApp: подключаюсь…"
            Wa.error.isNotEmpty() -> "Ошибка: ${Wa.error}"
            else -> "WhatsApp: не привязан"
        }
        root.addView(tv(status, 13f, if (Wa.connected) cGreen else Color.LTGRAY))

        if (!Wa.paired) renderPairing()

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))

        val chats = MessageStore.all(this).groupBy { it.chat }
            .map { it.key to it.value }.sortedByDescending { it.second.last().time }
        if (chats.isEmpty()) list.addView(tv("Пока нет сообщений.", 15f, Color.LTGRAY))
        chats.forEach { (name, msgs) ->
            val last = msgs.last()
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(cCard)
                setOnClickListener { current = name; render() }
            }
            card.addView(tv(name, 16f, cGreen, true))
            card.addView(tv(last.body, 14f, Color.WHITE).apply { maxLines = 2 })
            card.addView(tv(DateFormat.format("dd.MM HH:mm", last.time).toString(), 11f, Color.LTGRAY))
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    private fun renderPairing() {
        root.addView(tv(
            "Привязка: введи свой номер с кодом страны (например 79001234567), получи код и введи его в WhatsApp: Настройки → Связанные устройства → Привязать устройство → Привязать по номеру телефона.",
            13f, Color.LTGRAY
        ).apply { setPadding(0, dp(6), 0, dp(6)) })
        val phone = EditText(this).apply {
            hint = "Номер телефона"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            inputType = android.text.InputType.TYPE_CLASS_PHONE
        }
        root.addView(phone)
        val code = tv("", 28f, cGreen, true).apply { gravity = Gravity.CENTER }
        root.addView(Button(this).apply {
            text = "Получить код привязки"
            setOnClickListener {
                val n = phone.text.toString().trim()
                if (n.isEmpty()) return@setOnClickListener
                code.text = "…"
                Thread {
                    try {
                        val c = Wa.pair(n)
                        runOnUiThread { code.text = c }
                    } catch (e: Exception) {
                        runOnUiThread { code.text = ""; Toast.makeText(this@MainActivity, "Ошибка: ${e.message}", Toast.LENGTH_LONG).show() }
                    }
                }.start()
            }
        })
        root.addView(code)
        root.addView(Button(this).apply {
            text = "Резерв: читать из уведомлений"
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        })
    }

    // ---------- один чат ----------
    private fun renderChat(chat: String) {
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(Button(this).apply { text = "←"; setOnClickListener { current = null; render() } })
        header.addView(tv(chat, 18f, Color.WHITE, true).apply { maxLines = 1 }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(Button(this).apply { text = "WhatsApp"; setOnClickListener { openWhatsApp(chat) } })
        root.addView(header)

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val sv = ScrollView(this).apply { addView(box) }
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        msgBox = box; scroll = sv

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val input = EditText(this).apply { hint = "Сообщение"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(this).apply {
            text = "▶"
            setOnClickListener {
                val t = input.text.toString().trim()
                if (t.isNotEmpty()) send(chat, t) { input.setText("") }
            }
        })
        root.addView(row)
        fillMessages(chat)
    }

    private fun fillMessages(chat: String) {
        val box = msgBox ?: return
        box.removeAllViews()
        MessageStore.all(this).filter { it.chat == chat }.forEach { m ->
            val bubble = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setBackgroundColor(if (m.out) cOut else cCard)
            }
            bubble.addView(tv(m.body, 16f, Color.WHITE))
            if (m.type == TYPE_VOICE) {
                if (m.media.isNotEmpty()) {
                    bubble.addView(Button(this).apply { text = "▶ Слушать"; setOnClickListener { play(m.media) } })
                } else {
                    bubble.addView(Button(this).apply { text = "Открыть в WhatsApp"; setOnClickListener { openWhatsApp(chat) } })
                }
            } else if (m.type == TYPE_CALL) {
                bubble.addView(Button(this).apply { text = "Перезвонить в WhatsApp"; setOnClickListener { openWhatsApp(chat) } })
            }
            bubble.addView(tv(DateFormat.format("dd.MM HH:mm", m.time).toString(), 11f, Color.LTGRAY))
            box.addView(bubble, LinearLayout.LayoutParams(-2, -2).apply {
                bottomMargin = dp(6); gravity = if (m.out) Gravity.END else Gravity.START
            })
        }
        scroll?.post { scroll?.fullScroll(View.FOCUS_DOWN) }
    }

    // ---------- действия ----------
    private fun addOut(chat: String, text: String, jid: String) {
        val now = System.currentTimeMillis()
        MessageStore.add(this, Message("out|$chat|$now", chat, text, now, TYPE_TEXT, true, jid))
    }

    private fun send(chat: String, text: String, done: () -> Unit) {
        val jid = MessageStore.jidOf(this, chat)
        if (Wa.connected && jid != null) {
            Thread {
                try {
                    Wa.send(jid, text)
                    addOut(chat, text, jid)
                    runOnUiThread { done(); fillMessages(chat) }
                } catch (e: Exception) {
                    runOnUiThread { Toast.makeText(this, "Не отправлено: ${e.message}", Toast.LENGTH_LONG).show() }
                }
            }.start()
            return
        }
        // запасной путь: быстрый ответ из уведомления
        val action = ChatRegistry.get(chat)?.reply
        val remote = action?.remoteInputs
        if (action == null || remote.isNullOrEmpty()) {
            Toast.makeText(this, "Нет связи с WhatsApp. Привяжи устройство или дождись нового сообщения.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val fill = Intent()
            val results = Bundle()
            remote.forEach { results.putCharSequence(it.resultKey, text) }
            RemoteInput.addResultsToIntent(remote, fill, results)
            action.actionIntent.send(this, 0, fill)
            addOut(chat, text, "")
            done(); fillMessages(chat)
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось отправить", Toast.LENGTH_LONG).show()
        }
    }

    private fun play(path: String) {
        try {
            player?.release()
            player = MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener { it.release() }
                prepare(); start()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Не удалось проиграть: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openWhatsApp(chat: String) {
        try {
            val pi = ChatRegistry.get(chat)?.open
            if (pi != null) { pi.send(); return }
        } catch (_: Exception) {}
        val i = packageManager.getLaunchIntentForPackage("com.whatsapp")
            ?: packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
        if (i != null) startActivity(i) else Toast.makeText(this, "WhatsApp не найден", Toast.LENGTH_SHORT).show()
    }
}
