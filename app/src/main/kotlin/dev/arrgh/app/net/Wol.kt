package dev.arrgh.app.net

import dev.arrgh.app.tr
import dev.arrgh.app.R
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/** Wake-on-LAN: pacchetto magico UDP (6 x FF + 16 x MAC) in broadcast. Non passa da nessun servizio esterno. */
object Wol {
    fun magicPacket(mac: String): ByteArray {
        val m = mac.split(':').map { it.toInt(16).toByte() }.toByteArray()
        require(m.size == 6) { tr(R.string.t_mac_non_valido_572d) }
        return ByteArray(6) { 0xFF.toByte() } + ByteArray(96) { m[it % 6] }
    }

    /** Broadcast di sottorete (assumendo /24) se l'host e' un IPv4 letterale, piu' il broadcast generale. */
    fun targets(lanHost: String?): List<String> {
        val r = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.\\d{1,3}$").find(lanHost.orEmpty())
        return listOfNotNull(r?.let { "${it.groupValues[1]}.${it.groupValues[2]}.${it.groupValues[3]}.255" }, "255.255.255.255").distinct()
    }

    fun send(mac: String, lanHost: String?) {
        val data = magicPacket(mac)
        DatagramSocket().use { s ->
            s.broadcast = true
            for (t in targets(lanHost)) for (port in intArrayOf(9, 7)) runCatching { s.send(DatagramPacket(data, data.size, InetAddress.getByName(t), port)) }
        }
    }
}
