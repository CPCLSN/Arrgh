package dev.arrgh.app.net

import dev.arrgh.app.data.Profile
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Sceglie fra indirizzo di casa (lanUrl) e indirizzo principale (baseUrl). Niente SSID e niente permessi di posizione:
 * si prova una connessione TCP breve verso l'indirizzo di casa e il risultato si ricorda per un po'.
 */
object LanRoute {
    private val state = ConcurrentHashMap<String, Pair<Boolean, Long>>() // id servizio -> (usabile, valido fino a)
    private const val OK_MS = 60_000L
    private const val FAIL_MS = 30_000L

    fun usable(p: Profile, now: Long = System.currentTimeMillis(), probe: (String) -> Boolean = ::reachable): Boolean {
        val lan = p.lanUrl ?: return false
        state[p.id]?.let { if (it.second > now) return it.first }
        val ok = probe(lan)
        state[p.id] = ok to now + (if (ok) OK_MS else FAIL_MS)
        return ok
    }

    fun markFailed(p: Profile, now: Long = System.currentTimeMillis()) { state[p.id] = false to now + FAIL_MS }
    fun reset() = state.clear()

    fun reachable(url: String): Boolean = try {
        val h = url.toHttpUrl()
        Socket().use { it.connect(InetSocketAddress(h.host, h.port), 800); true }
    } catch (e: Exception) { false }

    /** Riscrive un URL che inizia con baseUrl in modo che inizi con lanUrl; null se non applicabile. */
    fun rewrite(p: Profile, url: HttpUrl): HttpUrl? {
        val base = p.baseUrl.toHttpUrlOrNull()?.toString()?.trimEnd('/') ?: return null
        val lan = p.lanUrl?.toHttpUrlOrNull()?.toString()?.trimEnd('/') ?: return null
        val full = url.toString()
        if (!full.startsWith(base)) return null
        return (lan + full.removePrefix(base)).toHttpUrlOrNull()
    }
}
