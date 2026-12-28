package dev.arrgh.app

import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.Health
import dev.arrgh.app.ui.Hub
import dev.arrgh.app.ui.prettyTitle
import dev.arrgh.app.ui.etaShort
import dev.arrgh.app.ui.arrivalLabel
import dev.arrgh.app.ui.CoverCache
import dev.arrgh.app.ui.tightestDown
import dev.arrgh.app.ui.todayList
import dev.arrgh.app.ui.clientCount
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

/** Test della rifinitura dell'interfaccia: salute dei servizi, messaggi d'errore, titoli puliti, copertine, orari. */
class PolishTest {
    init { TestI18n.install() }
    private fun prof(s: MockWebServer, t: ServiceType, id: String = "1") =
        Profile(id, "T", t, s.url("").toString().trimEnd('/'), "", "KEY", allowHttp = true)

    // --- messaggi d'errore ---

    @Test fun redirectToOtherHostIsALoginPage() {
        val s = MockWebServer(); s.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://auth.example.com/login")); s.start()
        try { ArrClient(prof(s, ServiceType.SONARR)).status(); fail() }
        catch (e: ApiException) { assertTrue(e.message!!.contains("auth.example.com")); assertTrue(e.message!!.contains("Accesso negato")) }
        s.shutdown()
    }

    @Test fun redirectOnSameHostPointsAtTheAddress() {
        val s = MockWebServer(); s.enqueue(MockResponse().setResponseCode(301).setHeader("Location", "/sonarr/api/v3/system/status")); s.start()
        try { ArrClient(prof(s, ServiceType.SONARR)).status(); fail() }
        catch (e: ApiException) { assertTrue(e.message!!, e.message!!.contains("/sonarr/api/v3/system/status")); assertFalse(e.message!!.contains("Accesso negato")) }
        s.shutdown()
    }

    @Test fun htmlInsteadOfJsonIsExplained() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody("<!DOCTYPE html><html>login</html>")); s.start()
        val e = runCatching { ArrClient(prof(s, ServiceType.SONARR)).status() }.exceptionOrNull()!!
        assertTrue(describeError(e).startsWith("Risposta non valida"))
        s.shutdown()
    }

    @Test fun networkErrorsInItalian() {
        assertTrue(describeError(java.net.UnknownHostException("x.example")).startsWith("Indirizzo sconosciuto"))
        assertTrue(describeError(java.net.ConnectException("refused")).startsWith("Connessione rifiutata"))
        assertTrue(describeError(java.net.SocketTimeoutException("connect timed out")).contains("alla connessione"))
        assertTrue(describeError(java.net.SocketTimeoutException("timeout")).contains("non ha risposto in tempo"))
        assertEquals("Messaggio pronto", describeError(ApiException("Messaggio pronto")))
        assertTrue(describeError(java.net.ConnectException("refused")).endsWith("(refused)"))
    }

    // --- salute dei servizi nel Hub ---

    @Test fun serviceStaysCheckingThenNeedsTwoFailuresThenRetryRecovers() = runBlocking {
        val s = MockWebServer(); s.start()
        val sonarr = prof(s, ServiceType.SONARR, id = "so")
        val hub = Hub(emptyList(), listOf(sonarr))
        assertEquals(Health.CHECKING, hub.health("so"))
        // primo giro: due tentativi falliti (con ripetizione interna) = un solo "colpo": resta in controllo, ma il motivo si vede gia'
        repeat(2) { s.enqueue(MockResponse().setResponseCode(500)) }
        hub.checkOthers()
        assertEquals(Health.CHECKING, hub.health("so"))
        assertTrue(hub.reason("so")!!.contains("HTTP 500"))
        // secondo giro fallito: giu'
        repeat(2) { s.enqueue(MockResponse().setResponseCode(500)) }
        hub.checkOthers()
        assertEquals(Health.DOWN, hub.health("so"))
        // "Riprova ora": un solo controllo, esito immediato
        s.enqueue(MockResponse().setBody("""{"appName":"Sonarr","version":"4"}"""))
        hub.checkOne("so")
        assertEquals(Health.OK, hub.health("so"))
        assertNull(hub.reason("so"))
        assertTrue(hub.retrying.isEmpty())
        hub.close(); s.shutdown()
    }

    @Test fun manualRetryFailureIsImmediate() = runBlocking {
        val s = MockWebServer(); s.start()
        val hub = Hub(emptyList(), listOf(prof(s, ServiceType.PROWLARR, id = "pr")))
        s.enqueue(MockResponse().setResponseCode(401))
        hub.checkOne("pr")
        assertEquals(Health.DOWN, hub.health("pr"))
        assertTrue(hub.reason("pr")!!.contains("Accesso negato"))
        hub.close(); s.shutdown()
    }

    @Test fun downloadClientErrorNeedsTwoRoundsAndKeepsLastList() = runBlocking {
        val s = MockWebServer(); s.start()
        val qb = Profile("qb", "Seedbox", ServiceType.QBITTORRENT, s.url("").toString().trimEnd('/'), "u", "p", allowHttp = true)
        val hub = Hub(listOf(qb), emptyList())
        assertEquals(Health.CHECKING, hub.health("qb"))
        s.enqueue(MockResponse().setBody("Ok.").setHeader("Set-Cookie", "SID=abc; path=/"))
        s.enqueue(MockResponse().setBody("""[{"hash":"h1","name":"Film.2024.1080p","state":"downloading","progress":0.5,"size":100,"dlspeed":10,"upspeed":0,"eta":5}]"""))
        hub.refresh(1)
        assertEquals(Health.OK, hub.health("qb")); assertEquals(1, hub.items.size)
        s.enqueue(MockResponse().setResponseCode(500))
        hub.refresh(1)
        assertEquals(Health.OK, hub.health("qb")); assertEquals("un errore isolato tiene l'ultimo elenco", 1, hub.items.size)
        s.enqueue(MockResponse().setResponseCode(500))
        hub.refresh(1)
        assertEquals(Health.DOWN, hub.health("qb"))
        hub.close(); s.shutdown()
    }

    // --- titoli puliti e tempi ---

    @Test fun prettyTitles() {
        assertEquals("Severance · 2x10", prettyTitle("Severance.S02E10.1080p.ATVP.WEB-DL.DDP5.1"))
        assertEquals("Dark · Stagione 3", prettyTitle("Dark.S03.COMPLETE.1080p.NF.WEB-DL.ITA"))
        assertEquals("The Wild Robot", prettyTitle("The.Wild.Robot.2024.2160p.WEB-DL.ITA.ENG.DDP5.1"))
        assertEquals("Il robot selvaggio", prettyTitle("The.Wild.Robot.2024.2160p.WEB-DL", "Il robot selvaggio"))
        assertEquals("Andor · 2x06", prettyTitle("Andor 2x06 Un titolo", null))
        assertEquals("Shogun · Stagione 1", prettyTitle("Shogun Season 1 1080p"))
        assertEquals("1917", prettyTitle("1917.2019.1080p.BluRay"))
        // nomi che non sono film o serie restano leggibili com'erano
        assertEquals("Ubuntu 24.04.1 Desktop amd64", prettyTitle("Ubuntu 24.04.1 Desktop amd64"))
        assertEquals("Fedora Workstation Live x86_64-41", prettyTitle("Fedora.Workstation.Live.x86_64-41"))
        assertEquals("debian 12 netinst", prettyTitle("debian.12.netinst.iso"))
        // una risoluzione tipo 1920x1080 non e' un episodio
        assertEquals("Video", prettyTitle("Video.1920x1080.mkv"))
    }

    @Test fun etaAndArrival() {
        assertEquals("", etaShort(-1)); assertEquals("45 s", etaShort(45)); assertEquals("12 min", etaShort(720))
        assertEquals("1 h 05", etaShort(3900)); assertEquals("3 g", etaShort(3 * 86_400 + 5))
        val now = java.time.ZonedDateTime.of(2026, 12, 11, 21, 14, 0, 0, java.time.ZoneId.of("Europe/Rome"))
        assertEquals("arriva alle 21:34", arrivalLabel(1200, now))
        assertEquals("arriva domani alle 00:14", arrivalLabel(3 * 3600, now))
        assertEquals("arriva tra 3 g", arrivalLabel(3 * 86_400, now))
        assertNull(arrivalLabel(-1, now))
        assertEquals("21:00", localTime("2026-12-11T20:00:00Z", java.time.ZoneId.of("Europe/Rome")))
        assertNull(localTime("non una data"))
    }

    @Test fun coverKeysShareTorrentHashes() {
        val t = DlItem("ABCDEF", "x", "Casa", DlKind.TORRENT, DlState.DOWNLOADING, "", 0f, 0)
        val u = DlItem("SABnzbd_nzo_1", "Film.2024", "Usenet", DlKind.USENET, DlState.DOWNLOADING, "", 0f, 0)
        assertEquals("abcdef", CoverCache.key(t)); assertEquals("nzb:Film.2024", CoverCache.key(u))
    }

    // --- copertine nel calendario e in Plex ---

    @Test fun sonarrCalendarCarriesLocalPosterAndTime() {
        val s = MockWebServer()
        s.enqueue(MockResponse().setBody("""[{"airDate":"2026-12-11","airDateUtc":"2026-12-11T20:00:00Z","seasonNumber":2,"episodeNumber":7,"title":"Ep","hasFile":false,
            "series":{"id":12,"title":"Andor","images":[{"coverType":"fanart","url":"/MediaCover/12/fanart.jpg"},{"coverType":"poster","url":"/MediaCover/12/poster.jpg?lastWrite=1","remoteUrl":"https://artworks.thetvdb.com/p.jpg"}]}}]"""))
        s.start()
        val e = SonarrClient(prof(s, ServiceType.SONARR)).calendar("2026-12-11", "2026-12-12").single()
        assertEquals("Andor", e.title)
        assertTrue(e.poster!!.endsWith("/api/v3/mediacover/12/poster.jpg?lastWrite=1")); assertTrue(e.posterLocal)
        assertNotNull(e.time)
        s.shutdown()
    }

    @Test fun radarrCalendarCarriesPoster() {
        val s = MockWebServer()
        s.enqueue(MockResponse().setBody("""[{"id":5,"title":"Dune","year":2024,"digitalRelease":"2026-12-11T00:00:00Z","hasFile":false,
            "images":[{"coverType":"poster","url":"/MediaCover/5/poster.jpg","remoteUrl":"https://image.tmdb.org/t/p/original/x.jpg"}]},
            {"id":0,"title":"Altro","year":2025,"inCinemas":"2026-12-11","images":[{"coverType":"poster","remoteUrl":"https://image.tmdb.org/t/p/original/y.jpg"}]}]"""))
        s.start()
        val l = RadarrClient(prof(s, ServiceType.RADARR)).calendar("2026-12-11", "2026-12-12")
        assertEquals(2, l.size)
        assertTrue(l[0].poster!!.endsWith("/api/v3/mediacover/5/poster.jpg")); assertTrue(l[0].posterLocal)
        assertEquals("https://image.tmdb.org/t/p/original/y.jpg", l[1].poster); assertFalse(l[1].posterLocal)
        s.shutdown()
    }

    @Test fun plexSessionPosterPrefersSeriesArt() {
        val s = MockWebServer()
        s.enqueue(MockResponse().setBody("""{"response":{"result":"success","data":{"stream_count":2,"sessions":[
            {"session_id":"a","friendly_name":"marco","full_title":"Andor - Ep","media_type":"episode","thumb":"/library/metadata/9/thumb/1","grandparent_thumb":"/library/metadata/3/thumb/2"},
            {"session_id":"b","friendly_name":"giulia","full_title":"Dune","media_type":"movie","thumb":"/library/metadata/7/thumb/3"}]}}}"""))
        s.start()
        val a = TautulliClient(prof(s, ServiceType.TAUTULLI)).activity()
        assertEquals("/library/metadata/3/thumb/2", a.sessions[0].poster)
        assertEquals("/library/metadata/7/thumb/3", a.sessions[1].poster)
        s.shutdown()
    }

    @Test fun tightestLimitIgnoresUnlimitedClients() {
        assertEquals(0L, tightestDown(listOf(SpeedLimits(0, 0), SpeedLimits(0, 5))))
        assertEquals(1L shl 20, tightestDown(listOf(SpeedLimits(5L shl 20, 0), SpeedLimits(1L shl 20, 0), SpeedLimits(0, 0))))
    }

    @Test fun todayUsesLocalDayOfTheAiringAndSortsByTime() {
        val rome = java.time.ZoneId.of("Europe/Rome")
        fun utc(s: String) = java.time.Instant.parse(s).toEpochMilli()
        val l = todayList(listOf(
            "so" to CalendarEntry("2026-12-11", "Sera", "1x01", true, false, airUtc = utc("2026-12-11T20:00:00Z")),          // 21:00 in Italia
            "so" to CalendarEntry("2026-12-11", "Notte USA", "1x02", true, false, airUtc = utc("2026-12-12T02:00:00Z")),     // airDate 11 ma 03:00 del 12 in Italia: domani
            "so" to CalendarEntry("2026-12-10", "Ieri USA", "1x03", true, true, airUtc = utc("2026-12-11T02:00:00Z")),       // airDate 10 ma 03:00 dell'11 in Italia: oggi
            "ra" to CalendarEntry("2026-12-11", "Film (2026)", "Digitale", false, false),
            "ra" to CalendarEntry("2026-12-11", "Film (2026)", "Fisico", false, false),
            "ra" to CalendarEntry("2026-12-12", "Domani (2026)", "Digitale", false, false)), "2026-12-11", rome)
        assertEquals(listOf("Ieri USA", "Sera", "Film (2026)"), l.map { it.title })
        assertEquals("03:00", l[0].time); assertEquals("21:00", l[1].time); assertNull(l[2].time)
        assertEquals("ra", l[2].profileId)
    }

    @Test fun clientCountPrefersErrorsThenActiveThenQueued() {
        fun i(src: String, s: DlState) = DlItem(src + s, "x", src, DlKind.TORRENT, s, "", 0f, 0)
        val items = listOf(i("A", DlState.DOWNLOADING), i("A", DlState.DOWNLOADING), i("B", DlState.QUEUED), i("C", DlState.ERROR), i("C", DlState.DOWNLOADING), i("D", DlState.SEEDING))
        assertEquals("2 attivi", clientCount(items, "A")); assertEquals("1 in coda", clientCount(items, "B"))
        assertEquals("1 errore", clientCount(items, "C")); assertNull(clientCount(items, "D")); assertNull(clientCount(items, "Z"))
    }

    @Test fun sonarrCalendarKeepsAiringInstant() {
        val s = MockWebServer()
        s.enqueue(MockResponse().setBody("""[{"airDate":"2026-12-11","airDateUtc":"2026-12-12T02:00:00Z","seasonNumber":1,"episodeNumber":2,"title":"E","series":{"id":1,"title":"S"}}]"""))
        s.start()
        val e = SonarrClient(prof(s, ServiceType.SONARR)).calendar("2026-12-10", "2026-12-12").single()
        assertEquals(java.time.Instant.parse("2026-12-12T02:00:00Z").toEpochMilli(), e.airUtc)
        s.shutdown()
    }
}
