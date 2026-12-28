package dev.arrgh.app.net

import java.net.Inet6Address
import java.net.InetAddress

/** Riconosce gli indirizzi di rete locale, gli unici verso cui e' consentito l'HTTP non cifrato. */
object LocalNet {
    fun isLocal(a: InetAddress): Boolean {
        if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress) return true
        val b = a.address
        if (a is Inet6Address) return (b[0].toInt() and 0xFE) == 0xFC            // fc00::/7 (ULA)
        return b[0].toInt() and 0xFF == 100 && (b[1].toInt() and 0xC0) == 64      // 100.64.0.0/10 (Tailscale/CGNAT)
    }

    /** Vero solo se TUTTI gli indirizzi a cui l'host risolve sono locali (un IP letterale non usa il DNS). */
    fun isLocalHost(host: String): Boolean = try {
        InetAddress.getAllByName(host).let { it.isNotEmpty() && it.all(::isLocal) }
    } catch (e: Exception) { false }
}
