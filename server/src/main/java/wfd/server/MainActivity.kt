package wfd.server

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        startForegroundService(Intent(this, ChatService::class.java))
        val ips = NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .filter { it is Inet4Address && !it.isLoopbackAddress }
            .joinToString("\n") { it.hostAddress ?: "" }
        setContentView(TextView(this).apply {
            textSize = 22f
            setPadding(40, 40, 40, 40)
            text = "Servidor en el puerto 5050\nEscribe esta IP en los clientes:\n$ips"
        })
    }
}
