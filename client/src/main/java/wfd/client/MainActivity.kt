package wfd.client

import android.app.Activity
import android.os.Bundle
import android.widget.*
import org.json.JSONObject
import java.io.PrintWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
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

        val prefs = getSharedPreferences("wfd", MODE_PRIVATE)
        ip.setText(prefs.getString("ip", ""))
        ip.hint = "IP (opcional, se busca sola)"
        name.setText(prefs.getString("name", ""))

        fun start() {
            val user = name.text.toString().trim()
            if (user.isEmpty()) return
            val typed = ip.text.toString().trim()
            prefs.edit().putString("name", user).putString("ip", typed).apply()
            connect.isEnabled = false
            thread {
                while (!isDestroyed) {
                    try {
                        Socket().use { s ->
                            socket = s
                            s.connect(InetSocketAddress(find() ?: typed.ifEmpty { throw Exception("No encuentro el servidor") }, 5050), 5000)
                            s.soTimeout = 30000
                            val w = PrintWriter(s.getOutputStream().bufferedWriter(), true)
                            w.println(JSONObject().put("name", user).toString())
                            out = w
                            thread {
                                while (!s.isClosed) {
                                    sender.execute { w.println("{\"ping\":1}") }
                                    Thread.sleep(10000)
                                }
                            }
                            s.getInputStream().bufferedReader().forEachLine { line ->
                                val o = JSONObject(line)
                                runOnUiThread {
                                    when (o.getString("type")) {
                                        "msg" -> log.append("${o.getString("from")}: ${o.getString("text")}\n")
                                        "users" -> online.text = "Conectados: ${o.getJSONArray("list").join(", ").replace("\"", "")}"
                                        "error" -> log.append("${o.getString("text")}\n")
                                    }
                                    scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
                                }
                            }
                        }
                    } catch (_: Exception) {}
                    out = null
                    runOnUiThread { online.text = "Buscando servidor…" }
                    Thread.sleep(3000)
                }
            }
        }
        connect.setOnClickListener { start() }
        start()

        send.setOnClickListener {
            val w = out ?: return@setOnClickListener
            val t = msg.text.toString()
            if (t.isBlank()) return@setOnClickListener
            msg.text.clear()
            sender.execute { w.println(JSONObject().put("text", t).toString()) }
        }
    }

    private fun find(): String? = try {
        DatagramSocket().use { u ->
            u.broadcast = true
            u.soTimeout = 2000
            u.send(DatagramPacket("WFD?".toByteArray(), 4, InetAddress.getByName("255.255.255.255"), 5051))
            val p = DatagramPacket(ByteArray(16), 16)
            u.receive(p)
            p.address.hostAddress
        }
    } catch (_: Exception) { null }

    override fun onDestroy() {
        socket?.close()
        super.onDestroy()
    }
}
