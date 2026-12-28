package dev.arrgh.app

import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.net.DelugeClient
import dev.arrgh.app.net.DlState
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Prova contro un Deluge vero: gira solo con -Ddeluge.url=http://127.0.0.1:18112 (container di prova). */
class DelugeLiveTest {
    @Test fun ciclo() {
        val url = System.getProperty("deluge.url").orEmpty(); assumeTrue(url.isNotBlank())
        val add = { m: String -> okhttp3.OkHttpClient() }
        val c = DelugeClient(Profile("d", "Prova", ServiceType.DELUGE, url, "", "deluge", allowHttp = true))
        println("STATUS " + c.status())
        val hash = System.getProperty("deluge.hash")!!
        val l = c.items(); println("ITEMS " + l.map { "${it.name} ${it.state} ${it.rawState} ${it.progress}" })
        val t = l.first { it.id == hash }
        c.pause(hash); Thread.sleep(1500); val p = c.items().first { it.id == hash }; println("PAUSA ${p.state} ${p.rawState}"); assertEquals(DlState.PAUSED, p.state)
        c.resume(hash); Thread.sleep(1500); val r = c.items().first { it.id == hash }; println("RIPRESO ${r.state} ${r.rawState}"); assertNotEquals(DlState.PAUSED, r.state)
        c.setLimits(1_048_576, 262_144); val lim = c.limits(); println("LIMITI $lim"); assertEquals(1_048_576L, lim.down); assertEquals(262_144L, lim.up)
        c.setLimits(0, 0); val lim0 = c.limits(); println("SENZA LIMITI $lim0"); assertEquals(0L, lim0.down)
        c.pauseAll(); Thread.sleep(1500); println("PAUSA TUTTO " + c.items().first { it.id == hash }.rawState)
        c.resumeAll(); Thread.sleep(1500); println("RIPRENDI TUTTO " + c.items().first { it.id == hash }.rawState)
        c.remove(hash, false); Thread.sleep(1500); val after = c.items(); println("DOPO RIMOZIONE ${after.size}"); assertTrue(after.none { it.id == hash })
        assertNotNull(t)
    }
}
