package wfd.client

import android.app.Activity
import android.os.Bundle
import android.widget.*
import org.json.JSONObject
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private var socket: Socket? = null
    private var out: PrintWriter? = null
    private val sender = Executors.newSingleThreadExecutor()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val ip = EditText(this).apply { hint = "IP del servidor" }
        val name = EditText(this).apply { hint = "Tu nombre" }
        val connect = Button(this).apply { text = "Conectar" }
        val online = TextView(this)
        val log = TextView(this).apply { textSize = 18f }
        val scroll = ScrollView(this).apply { addView(log) }
        val msg = EditText(this).apply { hint = "Mensaje" }
        val send = Button(this).apply { text = "Enviar" }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            addView(ip); addView(name); addView(connect); addView(online)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(msg); addView(send)
        })

        connect.setOnClickListener {
            val host = ip.text.toString().trim()
            val user = name.text.toString().trim()
            connect.isEnabled = false
            thread {
                try {
                    val s = Socket()
                    socket = s
                    s.connect(InetSocketAddress(host, 5050), 5000)
                    val w = PrintWriter(s.getOutputStream().bufferedWriter(), true)
                    w.println(JSONObject().put("name", user).toString())
                    out = w
                    s.getInputStream().bufferedReader().forEachLine { line ->
                        val o = JSONObject(line)
                        runOnUiThread {
                            when (o.getString("type")) {
                                "msg" -> log.append("${o.getString("from")}: ${o.getString("text")}\n")
                                "users" -> online.text = "Conectados: ${o.getJSONArray("list").join(", ").replace("\"", "")}"
                                else -> log.append("${o.getString("text")}\n")
                            }
                            scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread { log.append("Error: ${e.message}\n") }
                }
                out = null
                socket?.close()
                runOnUiThread { log.append("Desconectado\n"); online.text = ""; connect.isEnabled = true }
            }
        }

        send.setOnClickListener {
            val w = out ?: return@setOnClickListener
            val t = msg.text.toString()
            if (t.isBlank()) return@setOnClickListener
            msg.text.clear()
            sender.execute { w.println(JSONObject().put("text", t).toString()) }
        }
    }

    override fun onDestroy() {
        socket?.close()
        super.onDestroy()
    }
}
