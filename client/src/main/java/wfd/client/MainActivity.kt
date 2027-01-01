package wfd.client

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import java.io.File
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.provider.OpenableColumns
import android.util.Base64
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

    private var to = ""
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var voice: Button? = null

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun record() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            return
        }
        val file = File(cacheDir, "grabando.m4a")
        val current = recorder
        try {
            if (current == null) {
                recorder = MediaRecorder().apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(64000)
                    setAudioSamplingRate(44100)
                    setMaxDuration(300000)
                    setOutputFile(file.absolutePath)
                    prepare()
                    start()
                }
                voice?.text = "⏹ Detener y enviar"
            } else {
                current.stop()
                stopRecording()
                if (out == null) toast("Sin conexión")
                else post(JSONObject().put("to", to).put("text", "nota-voz-${System.currentTimeMillis()}.m4a")
                    .put("data", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)))
            }
        } catch (e: Exception) {
            stopRecording()
            toast("No se pudo grabar")
        }
    }

    private fun stopRecording() {
        recorder?.release()
        recorder = null
        voice?.text = "🎤 Nota de voz"
    }

    private fun play(bytes: ByteArray) {
        try {
            val f = File(cacheDir, "escuchar.m4a")
            f.writeBytes(bytes)
            player?.release()
            player = MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); start() }
        } catch (e: Exception) {
            toast("No se pudo reproducir")
        }
    }

    override fun onStop() {
        stopRecording()
        player?.release()
        player = null
        super.onStop()
    }
    private var people = listOf<String>()
    private var pending: ByteArray? = null

    private fun post(o: JSONObject) {
        val w = out
        if (w == null) Toast.makeText(this, "Sin conexión", Toast.LENGTH_SHORT).show()
        else sender.execute { w.println(o.toString()) }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (res != RESULT_OK) return
        try {
            if (req == 2) {
                contentResolver.openOutputStream(uri)!!.use { it.write(pending!!) }
                Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show()
                return
            }
            var name = "archivo"
            var size = 0L
            contentResolver.query(uri, null, null, null, null)?.use {
                if (it.moveToFirst()) {
                    name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
                    size = it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE))
                }
            }
            if (size > 8_000_000) {
                Toast.makeText(this, "Máximo 8 MB", Toast.LENGTH_LONG).show()
                return
            }
            val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            post(JSONObject().put("to", to).put("text", name)
                .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP)))
        } catch (e: Exception) {
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val ip = EditText(this).apply { hint = "IP del servidor" }
        val name = EditText(this).apply { hint = "Tu nombre" }
        val connect = Button(this).apply { text = "Conectar" }
        val online = TextView(this)
        title = "WFD Chat 4"
        val log = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun show(t: String, tap: (() -> Unit)? = null) {
            log.addView(TextView(this).apply {
                text = t
                textSize = 18f
                setPadding(0, 8, 0, 8)
                if (tap != null) setOnClickListener { tap() }
            })
        }
        val target = Button(this).apply { text = "Para: Todos" }
        target.setOnClickListener {
            val options = (listOf("Todos") + people).toTypedArray()
            AlertDialog.Builder(this).setItems(options) { _, i ->
                to = if (i == 0) "" else options[i]
                target.text = "Para: ${options[i]}"
            }.show()
        }
        val attach = Button(this).apply { text = "Adjuntar archivo" }
        attach.setOnClickListener {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE), 1)
        }
        voice = Button(this).apply {
            text = "🎤 Nota de voz"
            setOnClickListener { record() }
        }
        val scroll = ScrollView(this).apply { addView(log) }
        val msg = EditText(this).apply { hint = "Mensaje" }
        val send = Button(this).apply { text = "Enviar" }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            addView(ip); addView(name); addView(connect); addView(online)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(target); addView(msg); addView(send); addView(voice); addView(attach)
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
                            runOnUiThread { log.removeAllViews() }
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
                                        "msg" -> {
                                            val dest = o.optString("to")
                                            val tag = if (dest.isEmpty()) "" else " (privado a $dest)"
                                            val line2 = "${o.getString("from")}$tag: ${o.getString("text")}"
                                            if (o.has("file")) show(if (o.getString("text").startsWith("nota-voz-")) "🎤 ${o.getString("from")}$tag  [tocar para escuchar]" else "📎 $line2  [tocar para guardar]") {
                                                post(JSONObject().put("get", o.getString("file")).put("name", o.getString("text")))
                                            } else show(line2)
                                        }
                                        "file" -> {
                                            val bytes = Base64.decode(o.getString("data"), Base64.NO_WRAP)
                                            if (o.getString("name").startsWith("nota-voz-")) play(bytes)
                                            else {
                                                pending = bytes
                                                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("*/*")
                                                    .addCategory(Intent.CATEGORY_OPENABLE)
                                                    .putExtra(Intent.EXTRA_TITLE, o.getString("name")), 2)
                                            }
                                        }
                                        "users" -> {
                                            val l = o.getJSONArray("list")
                                            people = (0 until l.length()).map { l.getString(it) }.filter { it != user }
                                            online.text = "Conectados: ${l.join(", ").replace("\"", "")}"
                                        }
                                        "error" -> show(o.getString("text"))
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
            val t = msg.text.toString()
            if (t.isBlank() || out == null) return@setOnClickListener
            msg.text.clear()
            post(JSONObject().put("to", to).put("text", t))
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
