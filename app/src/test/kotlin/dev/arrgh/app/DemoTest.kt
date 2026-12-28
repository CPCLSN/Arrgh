package dev.arrgh.app

import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.*
import org.junit.Assert.*
import org.junit.Test

/** La modalita' demo deve far funzionare i client veri senza alcuna rete. */
class DemoTest {
    init { TestI18n.install() }
    private val ps = Demo.profiles()
    private val tp = ps[0]; private val rp = ps[1]; private val sp = ps[2]

    @Test fun transmissionAnswers() {
        val c = TransmissionClient(tp)
        val t = c.torrents()
        assertEquals(4, t.size)
        assertTrue(t.all { it.name.isNotBlank() && it.hash.length == 40 })
        assertEquals(3, c.stats().active)
        assertTrue(c.session().freeBytes > 0)
        assertTrue(c.status().startsWith("Transmission"))
    }

    @Test fun radarrAnswers() {
        val c = RadarrClient(rp); val a = ArrClient(rp)
        assertEquals(6, c.movies().size)
        assertEquals(1, c.queue().size)
        assertEquals(3, c.recentImports(12).size)
        assertTrue(a.health().isEmpty())
        assertTrue(a.diskSpace().isNotEmpty() && a.rootFolders().isNotEmpty() && a.qualityProfiles().isNotEmpty())
        val t = java.time.LocalDate.now()
        assertTrue(c.calendar(t.toString(), t.plusDays(30).toString()).isNotEmpty())
        assertTrue(c.lookup("x").isEmpty())
    }

    @Test fun sonarrAnswers() {
        val c = SonarrClient(sp)
        val s = c.series()
        assertEquals(3, s.size)
        assertEquals(8, c.episodes(1, 1).size)
        assertEquals(1, c.queue().size)
        assertEquals(2, c.recentImports(12).size)
        val t = java.time.LocalDate.now()
        assertEquals(2, c.calendar(t.toString(), t.plusDays(30).toString()).size)
    }

    @Test fun seerrAnswers() {
        val c = SeerrClient(ps[3])
        assertTrue(c.status().startsWith("Seerr"))
        assertEquals(2, c.requests("pending").size)
        val trending = c.discover("trending")
        assertEquals(8, trending.size)
        assertTrue(trending.all { it.poster == null && it.title.isNotBlank() })
        assertEquals(4, c.discover("movies").size)
        assertTrue(c.discover("tv/upcoming").all { it.isSeries })
        assertEquals(1, c.search("lanterns").size)
        val d = c.details(trending.first())
        assertTrue(d.title.isNotBlank() && d.genres.isNotEmpty())
        c.request(trending.first()); c.approve(1); c.decline(2)
    }

    @Test fun tautulliAnswers() {
        val c = TautulliClient(ps[4])
        assertTrue(c.status().startsWith("Tautulli"))
        val a = c.activity()
        assertEquals(2, a.streams); assertEquals(2, a.sessions.size); assertEquals(1, a.transcodes)
        assertEquals(4, c.history().size)
        assertEquals(3, c.users().size)
        assertEquals(4, c.userWatchTime(1).size)
        val h = c.homeStats(30)
        assertEquals(3, h.topMovies.size); assertEquals(3, h.topTv.size); assertEquals(3, h.topUsers.size); assertEquals(3, h.topPlatforms.size)
        assertEquals(4, c.popular().size)
        assertEquals(14, c.playsByDate(14).days.size)
        assertEquals(2, c.libraries().size)
        assertEquals(2, c.recentlyAdded().size)
        c.terminate("s1", "")
    }

    @Test fun prowlarrAnswers() {
        val c = ProwlarrClient(ps.first { it.id == "demo-prowlarr" })
        assertEquals(2, c.indexers().size)
        assertTrue(c.health().isEmpty())
        assertEquals(1, c.search("ubuntu").size)
        assertEquals(7, c.search("nonexistentxyz").size)
        assertEquals(2, c.search("", listOf(2)).size)
    }

    @Test fun writesAreIgnored() {
        RadarrClient(rp).search(1); SonarrClient(sp).search(1)
        TransmissionClient(tp).setAltSpeed(true)
    }

    @Test fun demoNeverLeaksIntoBackupOrNotifications() {
        val real = dev.arrgh.app.data.Profile("r", "Mio", dev.arrgh.app.data.ServiceType.SONARR, "https://sonarr.example.com", secret = "k")
        val v = Vault(listOf(real) + ps)
        assertTrue(Demo.hasDemo(v))
        assertEquals(listOf(real), Demo.withoutDemo(v).profiles)
        val sealed = dev.arrgh.app.data.Backup.seal(v, "una-password-lunga".toCharArray(), iter = 1000)
        assertEquals(listOf("r"), dev.arrgh.app.data.Backup.open(sealed, "una-password-lunga".toCharArray(), iter = 1000).profiles.map { it.id })
    }
}
