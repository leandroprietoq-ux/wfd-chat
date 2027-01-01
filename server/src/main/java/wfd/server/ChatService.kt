package wfd.server

import android.app.*
import android.content.Intent
import android.os.IBinder
import org.json.JSONArray
import org.json.JSONObject
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

class ChatService : Service() {
    private var server: ServerSocket? = null
    private val users = ConcurrentHashMap<String, PrintWriter>()

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("s", "Servidor", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "s")
            .setContentTitle("WFD Chat Hosting activo")
            .setSmallIcon(android.R.drawable.stat_notify_chat).build())
        if (server == null) {
        getSystemService(android.net.wifi.WifiManager::class.java)
            .createMulticastLock("wfd").acquire()
        thread {
            try {
                val udp = java.net.DatagramSocket(5051)
                while (true) {
                    val p = java.net.DatagramPacket(ByteArray(16), 16)
                    udp.receive(p)
                    if (String(p.data, 0, p.length) == "WFD?")
                        udp.send(java.net.DatagramPacket("WFD!".toByteArray(), 4, p.socketAddress))
                }
            } catch (_: Exception) {}
        }
        thread {
            try {
                val s = ServerSocket(5050).also { server = it }
                while (true) { val c = s.accept(); thread { handle(c) } }
            } catch (_: Exception) { stopSelf() }
        }
        }
        return START_STICKY
    }

    private fun handle(socket: Socket) {
        var name: String? = null
        try {
            socket.use {
                it.soTimeout = 30000
                val input = it.getInputStream().bufferedReader()
                val out = PrintWriter(it.getOutputStream().bufferedWriter(), true)
                val wanted = JSONObject(input.readLine()).getString("name").trim()
                if (wanted.isEmpty() || users.putIfAbsent(wanted, out) != null) {
                    send(out, JSONObject().put("type", "error").put("text", "Nombre vacío o en uso"))
                    return
                }
                name = wanted
                sendUsers()
                while (true) {
                    val line = input.readLine() ?: break
                    val o = JSONObject(line)
                    if (o.has("ping")) { send(out, JSONObject().put("type", "pong")); continue }
                    val text = o.getString("text")
                    broadcast(JSONObject().put("type", "msg").put("from", wanted).put("text", text))
                }
            }
        } catch (_: Exception) {
        } finally {
            name?.let { users.remove(it); sendUsers() }
        }
    }

    private fun send(out: PrintWriter, o: JSONObject) = synchronized(out) { out.println(o.toString()) }
    private fun broadcast(o: JSONObject) = users.values.forEach { send(it, o) }
    private fun sendUsers() = broadcast(JSONObject().put("type", "users").put("list", JSONArray(users.keys.toList())))

    override fun onDestroy() {
        server?.close()
        server = null
    }
}
