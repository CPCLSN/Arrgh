package dev.arrgh.app

import dev.arrgh.app.data.Profile
import dev.arrgh.app.ui.CalendarView
import dev.arrgh.app.ui.applyCalendarView
import dev.arrgh.app.ui.MovieFilter
import dev.arrgh.app.ui.MovieSort
import dev.arrgh.app.ui.SeriesSort
import dev.arrgh.app.ui.sortMovies
import dev.arrgh.app.ui.sortSeries
import dev.arrgh.app.ui.ReleaseSort
import dev.arrgh.app.ui.ReleaseView
import dev.arrgh.app.ui.applyReleaseView
import dev.arrgh.app.ui.SeriesFilter
import dev.arrgh.app.ui.Incoming
import dev.arrgh.app.ui.SortKey
import dev.arrgh.app.ui.StatusFilter
import dev.arrgh.app.ui.TorrentView
import dev.arrgh.app.ui.applyView
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import dev.arrgh.app.data.CfToken
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.*
import dev.arrgh.app.data.Backup
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    init { TestI18n.install() }
    private fun prof(s: MockWebServer, t: ServiceType, user: String = "", secret: String = "", h: Map<String, String> = emptyMap()) =
        Profile("1", "T", t, s.url("").toString().trimEnd('/'), user, secret, h, allowHttp = true)

    @Test fun httpsOnly() {
        assertNull(Profile.validateUrl("http://192.168.1.10:9091"))
        assertEquals("http://192.168.1.10:9091", Profile.validateUrl("http://192.168.1.10:9091/", allowHttp = true))
        assertNull(Profile.validateUrl("ftp://x", allowHttp = true))
        assertNull(Profile.validateUrl("https://"))
        assertNull(Profile.validateUrl("https://a b"))
        assertEquals("https://host:9092", Profile.validateUrl(" https://host:9092/ "))
    }
    @Test fun profileJsonRoundTrip() {
        val l = listOf(Profile("1", "T", ServiceType.SONARR, "https://h", "u", "s", mapOf("CF-Access-Client-Id" to "i")))
        assertEquals(l, Profile.listFromJson(Profile.listToJson(l)))
    }
    @Test fun transmissionHandshakeAndHeaders() {
        val s = MockWebServer()
        s.enqueue(MockResponse().setResponseCode(409).setHeader("X-Transmission-Session-Id", "abc"))
        s.enqueue(MockResponse().setBody("""{"arguments":{"torrents":[{"hashString":"h1","name":"x","percentDone":0.5,"status":4,"rateDownload":2048,"rateUpload":0,"eta":60,"totalSize":100,"uploadRatio":0.5,"errorString":""}]},"result":"success"}"""))
        s.start()
        val t = TransmissionClient(prof(s, ServiceType.TRANSMISSION, "u", "p", mapOf("CF-Access-Client-Id" to "i"))).torrents()
        assertEquals(0.5, t[0].progress, 0.0)
        val first = s.takeRequest(); assertEquals("i", first.getHeader("CF-Access-Client-Id")); assertNotNull(first.getHeader("Authorization"))
        assertEquals("abc", s.takeRequest().getHeader("X-Transmission-Session-Id"))
        s.shutdown()
    }
    @Test fun arrStatusUsesHeaderNotUrl() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody("""{"appName":"Sonarr","version":"4.0.1"}""")); s.start()
        assertEquals("Sonarr 4.0.1", ArrClient(prof(s, ServiceType.SONARR, secret = "KEY")).status())
        val r = s.takeRequest()
        assertEquals("/api/v3/system/status", r.path); assertEquals("KEY", r.getHeader("X-Api-Key")); assertFalse(r.path!!.contains("apikey", true))
        s.shutdown()
    }
    @Test fun loginRedirectAndForbiddenGiveClearError() {
        for (code in listOf(302, 401, 403)) {
            val s = MockWebServer(); s.enqueue(MockResponse().setResponseCode(code).setHeader("Location", "https://x/login")); s.start()
            try { ArrClient(prof(s, ServiceType.RADARR, secret = "k")).status(); fail() }
            catch (e: ApiException) { assertTrue(e.message!!.contains("Accesso negato")) }
            s.shutdown()
        }
    }
    @Test fun arrValidationErrorsAreShown() {
        val s = MockWebServer(); s.enqueue(MockResponse().setResponseCode(400).setBody("""[{"propertyName":"RootFolderPath","errorMessage":"Cartella root non valida"}]""")); s.start()
        try { ArrClient(prof(s, ServiceType.RADARR, secret = "k")).get("/api/v3/movie"); fail() }
        catch (e: ApiException) { assertEquals("Cartella root non valida", e.message) }
        s.shutdown()
    }

    // --- Transmission: azioni (verifica metodo, argomenti e forma del corpo) ---
    private fun trans(s: MockWebServer) = TransmissionClient(prof(s, ServiceType.TRANSMISSION))
    private fun okBody(args: String = "{}") = MockResponse().setBody("""{"arguments":$args,"result":"success"}""")
    private fun body(s: MockWebServer) = org.json.JSONObject(s.takeRequest().body.readUtf8())

    @Test fun addMagnetAndDuplicate() {
        val s = MockWebServer(); s.start()
        s.enqueue(okBody("""{"torrent-added":{"name":"Film"}}""")); s.enqueue(okBody("""{"torrent-duplicate":{"name":"Film"}}"""))
        val c = trans(s)
        val r1 = c.addUrl("magnet:?xt=urn:btih:abc"); assertFalse(r1.duplicate); assertEquals("Film", r1.name)
        assertTrue(c.addUrl("magnet:?xt=urn:btih:abc").duplicate); s.shutdown()
    }
    @Test fun addMagnetBodyShape() {
        val s = MockWebServer(); s.enqueue(okBody("""{"torrent-added":{"name":"F"}}""")); s.start()
        trans(s).addUrl("magnet:?xt=urn:btih:abc", paused = true)
        val b = body(s); assertEquals("torrent-add", b.getString("method"))
        assertEquals("magnet:?xt=urn:btih:abc", b.getJSONObject("arguments").getString("filename"))
        assertTrue(b.getJSONObject("arguments").getBoolean("paused")); s.shutdown()
    }
    @Test fun addFileSendsBase64Metainfo() {
        val s = MockWebServer(); s.enqueue(okBody("""{"torrent-added":{"name":"F"}}""")); s.start()
        trans(s).addFile(byteArrayOf(1, 2, 3))
        assertEquals("AQID", body(s).getJSONObject("arguments").getString("metainfo")); s.shutdown()
    }
    @Test fun removeSendsHashesAndDeleteFlag() {
        for (flag in listOf(false, true)) {
            val s = MockWebServer(); s.enqueue(okBody()); s.start()
            trans(s).remove(listOf("h1", "h2"), flag)
            val b = body(s); assertEquals("torrent-remove", b.getString("method"))
            val a = b.getJSONObject("arguments"); assertEquals("h2", a.getJSONArray("ids").getString(1)); assertEquals(flag, a.getBoolean("delete-local-data"))
            s.shutdown()
        }
    }
    @Test fun startStopVerifyAndAll() {
        val s = MockWebServer(); repeat(5) { s.enqueue(okBody()) }; s.start(); val c = trans(s)
        c.start(listOf("h")); c.stop(listOf("h")); c.verify(listOf("h")); c.startAll(); c.stopAll()
        assertEquals("torrent-start", body(s).getString("method")); assertEquals("torrent-stop", body(s).getString("method"))
        assertEquals("torrent-verify", body(s).getString("method"))
        val all = body(s); assertEquals("torrent-start", all.getString("method")); assertFalse(all.getJSONObject("arguments").has("ids"))
        assertFalse(body(s).getJSONObject("arguments").has("ids")); s.shutdown()
    }
    @Test fun altSpeedAndSession() {
        val s = MockWebServer(); s.start()
        s.enqueue(okBody()); trans(s).setAltSpeed(true)
        val b = body(s); assertEquals("session-set", b.getString("method")); assertTrue(b.getJSONObject("arguments").getBoolean("alt-speed-enabled"))
        s.enqueue(okBody("""{"alt-speed-enabled":true,"download-dir":"/d"}""")); s.enqueue(okBody("""{"size-bytes":5000}"""))
        val i = trans(s).session(); assertTrue(i.altSpeed); assertEquals(5000L, i.freeBytes)
        s.shutdown()
    }

    @Test fun vaultRoundTripAndLegacyFormat() {
        val p = Profile("1", "T", ServiceType.RADARR, "https://h", "", "k", emptyMap(), "tok")
        val v = Vault(listOf(p), listOf(CfToken("tok", "Casa", "i", "s")))
        assertEquals(v, Vault.fromJson(v.toJson()))
        val legacy = Vault.fromJson(Profile.listToJson(listOf(p)))
        assertEquals(listOf(p), legacy.profiles); assertTrue(legacy.tokens.isEmpty())
    }
    @Test fun sharedTokenHeadersAreMergedAndRotationApplies() {
        val p = Profile("1", "T", ServiceType.SONARR, "https://h", "", "k", mapOf("X-Custom" to "1"), "tok")
        val r = p.resolved(listOf(CfToken("tok", "Casa", "id1", "sec1")))
        assertEquals("id1", r.headers["CF-Access-Client-Id"]); assertEquals("1", r.headers["X-Custom"])
        assertEquals("id2", p.resolved(listOf(CfToken("tok", "Casa", "id2", "sec2"))).headers["CF-Access-Client-Id"])
        assertEquals(p, p.resolved(emptyList())) // token mancante: nessun crash
    }

    // --- Radarr ---
    private fun radarr(s: MockWebServer) = RadarrClient(prof(s, ServiceType.RADARR, secret = "KEY"))
    private val lookupJson = """[{"id":0,"title":"Matrix","year":1999,"tmdbId":603,"overview":"o","monitored":false,"remotePoster":"https://image.tmdb.org/p.jpg","images":[{"coverType":"poster","url":"/MediaCover/1/poster.jpg","remoteUrl":"https://image.tmdb.org/p.jpg"}],"titleSlug":"603"}]"""

    @Test fun radarrAddPostsLookupObjectPlusChosenFields() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody(lookupJson)); s.enqueue(MockResponse().setBody("""{"id":9,"title":"Matrix","year":1999,"tmdbId":603}""")); s.start()
        val c = radarr(s); val m = c.lookup("matrix & co")[0]
        assertFalse(m.inLibrary); assertEquals("https://image.tmdb.org/p.jpg", m.poster); assertFalse(m.posterLocal)
        assertTrue(s.takeRequest().path!!.contains("term=matrix+%26+co"))
        c.add(m, 4, "/movies", true, true)
        val r = s.takeRequest(); assertEquals("POST", r.method); assertEquals("/api/v3/movie", r.path); assertEquals("KEY", r.getHeader("X-Api-Key"))
        val b = org.json.JSONObject(r.body.readUtf8())
        assertEquals(603, b.getInt("tmdbId")); assertEquals("603", b.getString("titleSlug"))           // campi del lookup conservati
        assertEquals(4, b.getInt("qualityProfileId")); assertEquals("/movies", b.getString("rootFolderPath")); assertTrue(b.getBoolean("monitored"))
        assertTrue(b.getJSONObject("addOptions").getBoolean("searchForMovie")); s.shutdown()
    }
    @Test fun radarrLibraryPosterIsLocalAndAuthenticated() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody("""[{"id":5,"title":"X","year":2000,"images":[{"coverType":"poster","url":"/MediaCover/5/poster.jpg","remoteUrl":"https://t/p.jpg"}],"hasFile":true,"sizeOnDisk":10}]""")); s.start()
        val m = radarr(s).movies()[0]; assertTrue(m.inLibrary); assertTrue(m.posterLocal); assertTrue(m.poster!!.endsWith("/api/v3/mediacover/5/poster.jpg")); s.shutdown()
    }
    @Test fun radarrDeleteMonitorSearchQueueRequests() {
        val s = MockWebServer(); s.start(); val c = radarr(s)
        s.enqueue(MockResponse()); c.delete(5, false)
        s.takeRequest().let { assertEquals("DELETE", it.method); assertEquals("/api/v3/movie/5?deleteFiles=false&addImportExclusion=false", it.path) }
        s.enqueue(MockResponse()); c.delete(5, true)
        assertTrue(s.takeRequest().path!!.contains("deleteFiles=true"))
        s.enqueue(MockResponse()); c.search(5)
        s.takeRequest().let { val b = org.json.JSONObject(it.body.readUtf8()); assertEquals("/api/v3/command", it.path); assertEquals("MoviesSearch", b.getString("name")); assertEquals(5, b.getJSONArray("movieIds").getInt(0)) }
        s.enqueue(MockResponse().setBody("""{"id":5,"title":"X","monitored":false}""")); s.enqueue(MockResponse()); c.setMonitored(5, true)
        assertEquals("GET", s.takeRequest().method)
        s.takeRequest().let { assertEquals("PUT", it.method); assertTrue(org.json.JSONObject(it.body.readUtf8()).getBoolean("monitored")) }
        s.enqueue(MockResponse().setBody("""{"records":[{"id":3,"title":"T","status":"downloading","size":100.0,"sizeleft":25.0,"timeleft":"00:10:00","movie":{"title":"M"}}]}"""))
        val q = c.queue()[0]; assertEquals(0.75, q.progress, 0.001); assertEquals("M", q.subtitle)
        assertTrue(s.takeRequest().path!!.contains("includeMovie=true"))
        s.enqueue(MockResponse()); c.arr.removeFromQueue(3, true, false)
        assertEquals("/api/v3/queue/3?removeFromClient=true&blocklist=false", s.takeRequest().path); s.shutdown()
    }

    // --- Sonarr ---
    private fun sonarr(s: MockWebServer) = SonarrClient(prof(s, ServiceType.SONARR, secret = "KEY"))
    private val seriesLookup = """[{"title":"Lost","year":2004,"tvdbId":73739,"remotePoster":"https://tv/p.jpg","images":[{"coverType":"poster","url":"/MediaCoverProxy/abc/p.jpg","remoteUrl":"https://tv/p.jpg"}],"seasons":[{"seasonNumber":0,"monitored":false},{"seasonNumber":1,"monitored":true}],"seriesType":"standard","titleSlug":"lost","languageProfileId":1}]"""

    @Test fun sonarrAddPostsLookupObjectWithMonitorOptions() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody(seriesLookup)); s.enqueue(MockResponse().setBody("""{"id":7,"title":"Lost","year":2004,"tvdbId":73739}""")); s.start()
        val c = sonarr(s); val m = c.lookup("lost")[0]
        assertFalse(m.inLibrary); assertEquals("https://tv/p.jpg", m.poster); assertFalse(m.posterLocal); assertEquals(2, m.seasons.size)
        s.takeRequest()
        c.add(m, 4, "/tv", true, "firstSeason", false)
        val r = s.takeRequest(); assertEquals("POST", r.method); assertEquals("/api/v3/series", r.path); assertEquals("KEY", r.getHeader("X-Api-Key"))
        val b = org.json.JSONObject(r.body.readUtf8())
        assertEquals(73739, b.getInt("tvdbId")); assertEquals("lost", b.getString("titleSlug")); assertEquals(1, b.getInt("languageProfileId")) // conservati
        assertEquals(4, b.getInt("qualityProfileId")); assertEquals("/tv", b.getString("rootFolderPath")); assertTrue(b.getBoolean("seasonFolder"))
        val o = b.getJSONObject("addOptions"); assertEquals("firstSeason", o.getString("monitor")); assertFalse(o.getBoolean("searchForMissingEpisodes")); assertFalse(o.getBoolean("searchForCutoffUnmetEpisodes"))
        s.shutdown()
    }
    @Test fun sonarrSeasonMonitorSearchDeleteCalendar() {
        val s = MockWebServer(); s.start(); val c = sonarr(s)
        s.enqueue(MockResponse().setBody("""{"id":7,"monitored":true,"seasons":[{"seasonNumber":1,"monitored":false},{"seasonNumber":2,"monitored":false}]}""")); s.enqueue(MockResponse())
        c.setSeasonMonitored(7, 2, true)
        assertEquals("GET", s.takeRequest().method)
        s.takeRequest().let { val a = org.json.JSONObject(it.body.readUtf8()).getJSONArray("seasons"); assertEquals("PUT", it.method); assertFalse(a.getJSONObject(0).getBoolean("monitored")); assertTrue(a.getJSONObject(1).getBoolean("monitored")) }
        s.enqueue(MockResponse()); c.search(7)
        s.takeRequest().let { val b = org.json.JSONObject(it.body.readUtf8()); assertEquals("SeriesSearch", b.getString("name")); assertEquals(7, b.getInt("seriesId")) }
        s.enqueue(MockResponse()); c.searchSeason(7, 2)
        s.takeRequest().let { val b = org.json.JSONObject(it.body.readUtf8()); assertEquals("SeasonSearch", b.getString("name")); assertEquals(2, b.getInt("seasonNumber")) }
        s.enqueue(MockResponse()); c.delete(7, true)
        assertEquals("/api/v3/series/7?deleteFiles=true&addImportListExclusion=false", s.takeRequest().path)
        s.enqueue(MockResponse().setBody("""[{"airDate":"2026-12-12","seasonNumber":2,"episodeNumber":3,"title":"Ep","hasFile":false,"series":{"title":"Lost"}}]"""))
        val e = c.calendar("2026-12-10", "2026-12-24")[0]; assertEquals("Lost", e.title); assertEquals("2x03 · Ep", e.subtitle)
        assertTrue(s.takeRequest().path!!.contains("includeSeries=true")); s.shutdown()
    }
    @Test fun radarrCalendarKeepsOnlyReleasesInRange() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody("""[{"title":"F","year":2026,"inCinemas":"2026-12-12T00:00:00Z","digitalRelease":"2027-03-01T00:00:00Z","hasFile":false}]""")); s.start()
        val l = radarr(s).calendar("2026-12-10", "2026-12-24"); assertEquals(1, l.size); assertEquals("Al cinema", l[0].subtitle); s.shutdown()
    }

    // --- Ricerca manuale ---
    private val releaseJson = """[{"guid":"g1","indexerId":7,"title":"Film.2160p","indexer":"YTS","quality":{"quality":{"name":"WEBRip-2160p"}},"size":5357971702,"age":409,"seeders":4,"leechers":0,"protocol":"torrent","rejected":true,"rejections":["non voluto","lingua"],"downloadAllowed":true},{"guid":"g2","indexerId":3,"title":"Film.1080p","indexer":"X","quality":{"quality":{"name":"Bluray-1080p"}},"size":100,"age":1,"seeders":50,"leechers":2,"protocol":"torrent","rejected":false,"rejections":[]}]"""

    @Test fun releasesAreParsedAndRequestedByMovieAndSeason() {
        val s = MockWebServer(); s.start()
        s.enqueue(MockResponse().setBody(releaseJson)); val l = radarr(s).releases(5)
        assertEquals("/api/v3/release?movieId=5", s.takeRequest().path)
        assertEquals(2, l.size); assertTrue(l[0].rejected); assertEquals(2, l[0].rejections.size); assertEquals("WEBRip-2160p", l[0].quality); assertTrue(l[1].downloadAllowed)
        s.enqueue(MockResponse().setBody("[]")); sonarr(s).seasonReleases(7, 2)
        assertEquals("/api/v3/release?seriesId=7&seasonNumber=2", s.takeRequest().path)
        s.enqueue(MockResponse().setBody("[]")); sonarr(s).episodeReleases(99)
        assertEquals("/api/v3/release?episodeId=99", s.takeRequest().path); s.shutdown()
    }
    @Test fun grabPostsOnlyGuidAndIndexer() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody(releaseJson)); s.enqueue(MockResponse().setBody("{}")); s.start()
        val c = radarr(s); val r = c.releases(5)[1]; s.takeRequest()
        c.arr.grab(r)
        val q = s.takeRequest(); assertEquals("POST", q.method); assertEquals("/api/v3/release", q.path)
        val b = org.json.JSONObject(q.body.readUtf8()); assertEquals("g2", b.getString("guid")); assertEquals(3, b.getInt("indexerId")); assertEquals(2, b.length()); s.shutdown()
    }
    @Test fun sonarrEpisodesAndEpisodeSearch() {
        val s = MockWebServer(); s.start(); val c = sonarr(s)
        s.enqueue(MockResponse().setBody("""[{"id":12,"episodeNumber":2,"title":"B","airDate":"2020-01-02","hasFile":true,"monitored":true},{"id":11,"episodeNumber":1,"title":"A","airDate":"2020-01-01","hasFile":false,"monitored":false}]"""))
        val e = c.episodes(7, 1); assertEquals(listOf(1, 2), e.map { it.number }); assertEquals("/api/v3/episode?seriesId=7&seasonNumber=1", s.takeRequest().path)
        s.enqueue(MockResponse()); c.searchEpisode(12)
        val b = org.json.JSONObject(s.takeRequest().body.readUtf8()); assertEquals("EpisodeSearch", b.getString("name")); assertEquals(12, b.getJSONArray("episodeIds").getInt(0)); s.shutdown()
    }

    // --- Tautulli ---
    private fun taut(s: MockWebServer) = TautulliClient(prof(s, ServiceType.TAUTULLI, secret = "KEY"))
    @Test fun tautulliKeyIsInHeaderNotInUrl() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody("""{"response":{"result":"success","data":{"tautulli_version":"v2.19.2"}}}""")); s.start()
        assertEquals("Tautulli v2.19.2", taut(s).status())
        val r = s.takeRequest(); assertEquals("KEY", r.getHeader("X-Api-Key")); assertEquals("/api/v2?cmd=get_tautulli_info", r.path); s.shutdown()
    }
    @Test fun tautulliErrorResultBecomesException() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody("""{"response":{"result":"error","message":"Invalid apikey","data":{}}}""")); s.start()
        try { taut(s).activity(); fail() } catch (e: ApiException) { assertTrue(e.message!!.contains("Invalid apikey")) }; s.shutdown()
    }
    @Test fun tautulliActivityHistoryAndTerminate() {
        val s = MockWebServer(); s.start(); val c = taut(s)
        s.enqueue(MockResponse().setBody("""{"response":{"result":"success","data":{"stream_count":"2","stream_count_transcode":1,"total_bandwidth":8000,"sessions":[{"session_id":"abc","friendly_name":"mario","full_title":"Show - Ep","media_type":"episode","state":"playing","progress_percent":"42","player":"TV","transcode_decision":"transcode","stream_video_full_resolution":"1080p","bandwidth":"8000","thumb":"/library/metadata/1/thumb/2"}]}}}"""))
        val a = c.activity(); assertEquals(2, a.streams); assertEquals(1, a.transcodes); assertEquals("mario", a.sessions[0].user); assertEquals(42, a.sessions[0].progress); assertEquals("1080p", a.sessions[0].resolution)
        s.enqueue(MockResponse().setBody("""{"response":{"result":"success","data":{"data":[{"friendly_name":"u","full_title":"T","media_type":"movie","started":1796885870,"percent_complete":100,"watched_status":1,"platform":"Android","thumb":"/x"}]}}}"""))
        val h = c.history(5)[0]; assertTrue(h.watched); assertEquals(1796885870L, h.epochSec)
        assertTrue(s.takeRequest().let { s.takeRequest() }.path!!.contains("length=5"))
        s.enqueue(MockResponse().setBody("""{"response":{"result":"success","data":{}}}""")); c.terminate("abc", "ciao a tutti")
        val p = s.takeRequest().path!!; assertTrue(p.contains("cmd=terminate_session")); assertTrue(p.contains("session_id=abc")); assertTrue(p.contains("message=ciao%20a%20tutti") || p.contains("message=ciao+a+tutti"))
        assertTrue(c.imageUrl("/library/x")!!.contains("cmd=pms_image_proxy")); assertNull(c.imageUrl("")); assertFalse(c.imageUrl("/x")!!.contains("KEY")); s.shutdown()
    }

    // --- Magnet in arrivo ---
    @Test fun magnetValidationAndName() {
        assertTrue(Incoming.validMagnet("magnet:?xt=urn:btih:abc&dn=Film%20Bello"))
        assertFalse(Incoming.validMagnet("magnet:?dn=senza-hash")); assertFalse(Incoming.validMagnet("http://x/a.torrent"))
        assertFalse(Incoming.validMagnet("magnet:?xt=urn:btih:" + "a".repeat(9000)))
        assertEquals("Film Bello", Incoming.magnetName("magnet:?xt=urn:btih:abc&dn=Film%20Bello")); assertNull(Incoming.magnetName("magnet:?xt=urn:btih:abc"))
    }

    // --- TLS: certificato fissato e CA personale (server HTTPS finto) ---
    private fun tlsServer(vararg chain: HeldCertificate): MockWebServer {
        val b = HandshakeCertificates.Builder().heldCertificate(chain[0], *chain.drop(1).map { it.certificate }.toTypedArray())
        return MockWebServer().apply { useHttps(b.build().sslSocketFactory(), false); enqueue(MockResponse().setBody("""{"appName":"Radarr","version":"1"}""")); start() }
    }
    private fun tlsProf(s: MockWebServer, pin: String? = null, ca: String? = null) =
        Profile("1", "T", ServiceType.RADARR, "https://localhost:${s.port}", "", "k", emptyMap(), null, pin, ca)

    @Test fun selfSignedFailsByDefaultWorksWithPinAndFailsWithWrongPin() {
        val cert = HeldCertificate.Builder().commonName("srv").addSubjectAlternativeName("localhost").build()
        var s = tlsServer(cert)
        try { ArrClient(tlsProf(s)).status(); fail() } catch (e: ApiException) { assertTrue(e.message!!.contains("non attendibile")) }; s.shutdown()
        s = tlsServer(cert); assertEquals("Radarr 1", ArrClient(tlsProf(s, pin = Tls.sha256Hex(cert.certificate))).status()); s.shutdown()
        s = tlsServer(cert)
        try { ArrClient(tlsProf(s, pin = "00".repeat(32))).status(); fail() } catch (e: ApiException) { assertTrue(e.message!!.contains("cambiato")) }; s.shutdown()
    }
    @Test fun pinRejectsForeignLeafEvenIfPinnedCertIsAppendedToChain() {
        // un intercettatore presenta il PROPRIO certificato e accoda quello vero (pubblico): non deve passare
        val real = HeldCertificate.Builder().commonName("srv").addSubjectAlternativeName("localhost").build()
        val attacker = HeldCertificate.Builder().commonName("evil").addSubjectAlternativeName("localhost").build()
        val tm = Tls.PinnedTrustManager(Tls.sha256Hex(real.certificate))
        tm.checkServerTrusted(arrayOf(real.certificate), "RSA")                                   // il vero server passa
        tm.checkServerTrusted(arrayOf(real.certificate, attacker.certificate), "RSA")             // il certificato fissato e' in testa: passa
        try { tm.checkServerTrusted(arrayOf(attacker.certificate, real.certificate), "RSA"); fail() } catch (e: java.security.cert.CertificateException) { }
        try { tm.checkServerTrusted(arrayOf(attacker.certificate), "RSA"); fail() } catch (e: java.security.cert.CertificateException) { }
    }
    @Test fun personalCaTrustsOnlyItsOwnChain() {
        val root = HeldCertificate.Builder().certificateAuthority(0).commonName("root").build()
        val leaf = HeldCertificate.Builder().commonName("srv").addSubjectAlternativeName("localhost").signedBy(root).build()
        var s = tlsServer(leaf, root); assertEquals("Radarr 1", ArrClient(tlsProf(s, ca = root.certificatePem())).status()); s.shutdown()
        val other = HeldCertificate.Builder().certificateAuthority(0).commonName("altra").build()
        s = tlsServer(leaf, root)
        try { ArrClient(tlsProf(s, ca = other.certificatePem())).status(); fail() } catch (e: ApiException) { assertTrue(e.message!!.contains("CA personale")) }; s.shutdown()
    }
    @Test fun fetchChainReturnsServerCertWithoutTrusting() {
        val cert = HeldCertificate.Builder().commonName("srv").addSubjectAlternativeName("localhost").build()
        val s = tlsServer(cert); val chain = Tls.fetchChain("localhost", s.port)
        assertEquals(Tls.sha256Hex(cert.certificate), Tls.sha256Hex(chain[0])); s.shutdown()
    }
    @Test fun pinAndCaSurviveVaultRoundTrip() {
        val p = Profile("1", "T", ServiceType.SONARR, "https://h", "", "k", emptyMap(), null, "ABCD", "-----BEGIN CERTIFICATE-----x")
        assertEquals(p, Vault.fromJson(Vault(listOf(p)).toJson()).profiles[0])
    }

    // --- HTTP solo in rete locale ---
    @Test fun localAddressClassification() {
        for (ip in listOf("10.0.0.5", "192.168.1.20", "172.16.0.9", "172.31.255.1", "100.64.0.7", "127.0.0.1", "169.254.1.1", "::1", "fd12:3456::1"))
            assertTrue(ip, LocalNet.isLocalHost(ip))
        for (ip in listOf("8.8.8.8", "1.1.1.1", "172.32.0.1", "100.128.0.1", "2001:4860:4860::8888"))
            assertFalse(ip, LocalNet.isLocalHost(ip))
    }
    @Test fun httpNeedsOptInAndLocalTarget() {
        val s = MockWebServer(); s.enqueue(MockResponse().setBody("""{"appName":"Radarr","version":"1"}""")); s.start()
        val off = prof(s, ServiceType.RADARR, secret = "k").copy(allowHttp = false)
        try { ArrClient(off).status(); fail() } catch (e: ApiException) { assertTrue(e.message!!.contains("non consentita")) }
        assertEquals(0, s.requestCount) // nessuna richiesta e' partita
        assertEquals("Radarr 1", ArrClient(off.copy(allowHttp = true)).status()); s.shutdown()
        val pub = Profile("1", "T", ServiceType.RADARR, "http://8.8.8.8:7878", "", "k", allowHttp = true)
        try { ArrClient(pub).status(); fail() } catch (e: ApiException) { assertTrue(e.message!!.contains("rete locale")) }
    }

    // --- Transmission: ordinamento, filtri, cartelle, impostazioni server, statistiche ---
    private fun tor(h: String, name: String, status: Int = 4, progress: Double = 0.5, down: Long = 0, up: Long = 0, eta: Long = -1, size: Long = 5, ratio: Double = 0.0, err: String = "", added: Long = 0) =
        Torrent(h, name, progress, status, down, up, eta, size, ratio, err, added)

    @Test fun torrentViewSortsFiltersAndSearches() {
        val l = listOf(tor("a", "Zeta", 4, 0.2, down = 500, eta = 300, size = 10, added = 1), tor("b", "alfa", 6, 1.0, up = 900, ratio = 2.0, size = 30, added = 3),
            tor("c", "Mela", 0, 0.7, size = 20, added = 2), tor("d", "Pera", 4, 0.1, down = 100, eta = 60, err = "boom", added = 4), tor("e", "Kiwi", 3, 0.0, eta = -1, added = 0))
        fun names(v: TorrentView) = applyView(l, v).map { it.hash }
        assertEquals(listOf("d", "b", "c", "a", "e"), names(TorrentView(SortKey.ADDED, desc = true)))
        assertEquals(listOf("b", "e", "c", "d", "a"), names(TorrentView(SortKey.NAME, desc = false)))       // senza distinzione maiuscole
        assertEquals(listOf("a", "d"), names(TorrentView(SortKey.SPEED_DOWN, desc = true)).take(2))
        assertEquals(listOf("b", "c"), names(TorrentView(SortKey.PROGRESS, desc = true)).take(2))
        assertEquals("b", names(TorrentView(SortKey.SPEED_UP, desc = true)).first())
        assertEquals("b", names(TorrentView(SortKey.SIZE, desc = true)).first())
        assertEquals("b", names(TorrentView(SortKey.RATIO, desc = true)).first())
        // ETA: i noti per primi nell'ordine scelto, gli sconosciuti sempre in fondo (anche invertendo)
        assertEquals(listOf("d", "a"), names(TorrentView(SortKey.ETA, desc = false)).take(2))
        assertEquals(listOf("a", "d"), names(TorrentView(SortKey.ETA, desc = true)).take(2))
        assertTrue(names(TorrentView(SortKey.ETA, desc = true)).takeLast(3).containsAll(listOf("b", "c", "e")))
        // filtri: un torrent con errore e' solo negli Errori, mai tra Download
        assertEquals(setOf("a", "e"), names(TorrentView(filter = StatusFilter.DOWNLOADING)).toSet())
        assertEquals(setOf("b"), names(TorrentView(filter = StatusFilter.SEEDING)).toSet())
        assertEquals(setOf("c"), names(TorrentView(filter = StatusFilter.PAUSED)).toSet())
        assertEquals(setOf("d"), names(TorrentView(filter = StatusFilter.ERROR)).toSet())
        assertEquals(setOf("c"), names(TorrentView(query = " mEL ")).toSet())
        assertEquals(StatusFilter.ALL, StatusFilter.of("boh")); assertEquals(SortKey.ADDED, SortKey.of(null))
    }
    @Test fun setLocationAndAddWithDestination() {
        val s = MockWebServer(); s.start()
        s.enqueue(okBody()); trans(s).setLocation(listOf("h1"), "/data/film", true)
        val b = body(s); assertEquals("torrent-set-location", b.getString("method"))
        b.getJSONObject("arguments").let { assertEquals("/data/film", it.getString("location")); assertTrue(it.getBoolean("move")); assertEquals("h1", it.getJSONArray("ids").getString(0)) }
        s.enqueue(okBody("""{"torrent-added":{"name":"F"}}""")); trans(s).addUrl("magnet:?xt=urn:btih:abc", false, "/data/serie")
        assertEquals("/data/serie", body(s).getJSONObject("arguments").getString("download-dir"))
        s.enqueue(okBody("""{"torrent-added":{"name":"F"}}""")); trans(s).addUrl("magnet:?xt=urn:btih:abc")
        assertFalse(body(s).getJSONObject("arguments").has("download-dir"))                 // predefinita: nessuna cartella inviata
        try { trans(s).setLocation(listOf("h"), " ", true); fail() } catch (e: IllegalArgumentException) {}
        s.shutdown()
    }
    @Test fun serverPrefsSendOnlyChangedKnownKeys() {
        val s = MockWebServer(); s.start(); val c = trans(s)
        s.enqueue(okBody("""{"speed-limit-down":10000,"speed-limit-down-enabled":false,"download-dir":"/d","encryption":"preferred","version":"4.1.3"}"""))
        val p = c.serverPrefs(); assertEquals(10000, p.int("speed-limit-down")); assertFalse(p.bool("speed-limit-down-enabled")); assertEquals("preferred", p.str("encryption"))
        s.takeRequest()
        s.enqueue(okBody()); c.setServerPrefs(mapOf("speed-limit-down-enabled" to true, "speed-limit-down" to 5000))
        val a = body(s); assertEquals("session-set", a.getString("method"))
        a.getJSONObject("arguments").let { assertEquals(2, it.length()); assertTrue(it.getBoolean("speed-limit-down-enabled")); assertEquals(5000, it.getInt("speed-limit-down")) }
        try { c.setServerPrefs(mapOf("rpc-password" to "x")); fail() } catch (e: IllegalArgumentException) {}   // chiavi non in elenco rifiutate
        try { c.setServerPrefs(emptyMap()); fail() } catch (e: IllegalArgumentException) {}
        assertEquals(2, s.requestCount)   // nessuna richiesta partita per i casi rifiutati
        s.shutdown()
    }
    @Test fun sessionStatsAreParsed() {
        val s = MockWebServer(); s.enqueue(okBody("""{"activeTorrentCount":3,"pausedTorrentCount":2,"torrentCount":5,"downloadSpeed":1000,"uploadSpeed":2000,"current-stats":{"downloadedBytes":10,"uploadedBytes":20,"filesAdded":1,"secondsActive":60,"sessionCount":1},"cumulative-stats":{"downloadedBytes":100,"uploadedBytes":900,"filesAdded":9,"secondsActive":7200,"sessionCount":4}}""")); s.start()
        val st = trans(s).stats(); assertEquals(3, st.active); assertEquals(5, st.total); assertEquals(900L, st.cumulative.uploaded); assertEquals(4, st.cumulative.sessions); assertEquals(60L, st.current.seconds); s.shutdown()
    }

    // --- Tautulli: filtri, utenti, statistiche ---
    private fun tok(data: String) = MockResponse().setBody("""{"response":{"result":"success","data":$data}}""")

    @Test fun tautulliHistoryFiltersGoAsQueryParams() {
        val s = MockWebServer(); s.start(); val c = taut(s)
        s.enqueue(tok("""{"recordsFiltered":42,"recordsTotal":900,"data":[{"friendly_name":"u","user_id":7,"full_title":"T","media_type":"movie","started":1796885870,"percent_complete":100,"watched_status":1,"platform":"Android","thumb":"/x","play_duration":600}]}"""))
        val pg = c.historyPage(HistoryFilter(userId = 7, mediaType = "movie", search = " dune ", after = "2026-11-01"), start = 30, length = 30)
        assertEquals(42, pg.filtered); assertEquals(900, pg.total); assertEquals(7, pg.items[0].userId); assertEquals(600L, pg.items[0].playedSec)
        val path = s.takeRequest().path!!
        for (q in listOf("cmd=get_history", "start=30", "length=30", "user_id=7", "media_type=movie", "search=dune", "after=2026-11-01")) assertTrue(q, path.contains(q))
        s.enqueue(tok("""{"recordsFiltered":0,"recordsTotal":0,"data":[]}""")); c.historyPage()
        val p2 = s.takeRequest().path!!; assertFalse(p2.contains("user_id")); assertFalse(p2.contains("media_type")); assertFalse(p2.contains("search")); assertFalse(p2.contains("after"))
        s.shutdown()
    }
    @Test fun tautulliUsersDoNotReadEmailOrIp() {
        val s = MockWebServer(); s.start(); val c = taut(s)
        s.enqueue(tok("""{"data":[{"user_id":5,"friendly_name":"sam","plays":10,"duration":3600,"last_seen":1796157494,"last_played":"Film","platform":"Android","is_active":1,"email":"x@y.z","ip_address":"1.2.3.4"}]}"""))
        val u = c.users()[0]; assertEquals("sam", u.name); assertEquals(10, u.plays); assertTrue(u.active)
        assertFalse(u.toString().contains("x@y.z")); assertFalse(u.toString().contains("1.2.3.4"))
        assertTrue(s.takeRequest().path!!.contains("cmd=get_users_table"))
        s.enqueue(tok("""[{"query_days":1,"total_plays":0,"total_time":0},{"query_days":0,"total_plays":160,"total_time":585675}]"""))
        val w = c.userWatchTime(5); assertEquals(0, w[1].days); assertEquals(160, w[1].plays)
        assertTrue(s.takeRequest().path!!.contains("user_id=5")); s.shutdown()
    }
    @Test fun tautulliHomeStatsAndPlaysByDate() {
        val s = MockWebServer(); s.start(); val c = taut(s)
        s.enqueue(tok("""[{"stat_id":"top_movies","rows":[{"title":"Film A","total_plays":9,"total_duration":5400,"thumb":"/t1"}]},{"stat_id":"top_users","rows":[{"friendly_name":"sam","title":"x","total_plays":3,"total_duration":100}]},{"stat_id":"top_platforms","rows":[{"platform":"Android","total_plays":2,"total_duration":50}]}]"""))
        val h = c.homeStats(30); assertEquals("Film A", h.topMovies[0].title); assertEquals(9, h.topMovies[0].plays); assertEquals("sam", h.topUsers[0].title)
        assertEquals("Android", h.topPlatforms[0].title); assertTrue(h.topTv.isEmpty())
        val q = s.takeRequest().path!!; assertTrue(q.contains("time_range=30")); assertTrue(q.contains("cmd=get_home_stats"))
        s.enqueue(tok("""{"categories":["2026-12-01","2026-12-02"],"series":[{"name":"TV","data":[4,3]},{"name":"Movies","data":[0,1]},{"name":"Music","data":[27,0]},{"name":"Total","data":[31,4]}]}"""))
        val d = c.playsByDate(14); assertEquals(listOf(4, 3), d.tv); assertEquals(listOf(0, 1), d.movies); assertEquals(listOf(27, 0), d.music); assertEquals(2, d.days.size)
        s.shutdown()
    }

    // --- Copertine dei torrent ---
    @Test fun releaseNamesAreCleaned() {
        CoverNames.clean("Dune.Part.Two.2024.1080p.WEB-DL.x264-GRP").let { assertEquals("Dune Part Two", it.title); assertEquals(2024, it.year); assertFalse(it.isSeries) }
        CoverNames.clean("The.Last.of.Us.S02E03.ITA.1080p.WEB-DL").let { assertEquals("The Last of Us", it.title); assertNull(it.year); assertTrue(it.isSeries) }
        CoverNames.clean("[YTS] Perfect Days (2023) [1080p]").let { assertEquals("Perfect Days", it.title); assertEquals(2023, it.year) }
        CoverNames.clean("2012.2009.720p.BluRay").let { assertEquals("2012", it.title); assertEquals(2009, it.year) }   // l'anno iniziale e' il titolo
        CoverNames.clean("The Witch - The VVitch A New-England Folktale (2015) [2160p H265 8bit ITA AAC 2.0] [11,7 GiB] [FOREMOST].mkv").let {
            assertEquals(2015, it.year); assertTrue(it.alts.contains("The Witch")); assertTrue(it.alts.any { a -> a.startsWith("The VVitch") }) }
        CoverNames.clean("Strange Show Season 3 Complete").let { assertEquals("Strange Show", it.title); assertTrue(it.isSeries) }
    }
    @Test fun titleMatchingIsStrictEnoughToAvoidWrongCovers() {
        assertTrue(CoverNames.titleMatches("Amélie", "Amelie")); assertTrue(CoverNames.titleMatches("The Matrix", "the.matrix"))
        assertFalse(CoverNames.titleMatches("Dune", "Dune: Part Two"))           // un film diverso
        assertFalse(CoverNames.titleMatches("It", "Its"))                        // troppo corto per fidarsi del prefisso
        assertTrue(CoverNames.yearOk(null, 2020)); assertTrue(CoverNames.yearOk(2024, 2023)); assertFalse(CoverNames.yearOk(2024, 1999)); assertTrue(CoverNames.yearOk(2024, 0))
    }
    @Test fun coverFinderUsesParseThenLookupAndRejectsMismatches() {
        val s = MockWebServer(); s.start(); val r = radarr(s)
        // 1) parse riconosce un film in libreria -> poster remoto, 1 sola richiesta
        s.enqueue(MockResponse().setBody("""{"movie":{"id":4,"title":"Perfect Days","year":2023,"images":[{"coverType":"poster","url":"/MediaCover/4/p.jpg","remoteUrl":"https://image.tmdb.org/t/p/original/abc.jpg"}]}}"""))
        val a = CoverFinder(r, null).auto("Perfect.Days.2023.1080p.WEB-DL"); assertEquals("https://image.tmdb.org/t/p/original/abc.jpg", a?.poster); assertEquals("movie", a?.kind)
        assertTrue(s.takeRequest().path!!.contains("/api/v3/parse?title=")); assertEquals(1, s.requestCount)
        // 2) parse senza film -> lookup; primo risultato con titolo diverso scartato, poi quello giusto
        s.enqueue(MockResponse().setBody("""{"movie":null}"""))
        s.enqueue(MockResponse().setBody("""[{"id":0,"title":"Dune: Part Two","year":2024,"remotePoster":"https://image.tmdb.org/t/p/original/x.jpg"},{"id":0,"title":"Dune","year":2021,"remotePoster":"https://image.tmdb.org/t/p/original/d.jpg"}]"""))
        val b = CoverFinder(r, null).auto("Dune.2021.2160p.BluRay"); assertEquals("https://image.tmdb.org/t/p/original/d.jpg", b?.poster)
        // 2b) titolo doppio "The Witch - The VVitch ...": si prova ogni parte
        s.enqueue(MockResponse().setBody("""{"movie":null}"""))
        s.enqueue(MockResponse().setBody("""[]"""))
        s.enqueue(MockResponse().setBody("""[{"id":0,"title":"The Witch","year":2015,"remotePoster":"https://image.tmdb.org/t/p/original/w.jpg"}]"""))
        assertEquals("https://image.tmdb.org/t/p/original/w.jpg", CoverFinder(r, null).auto("The Witch - The VVitch A New-England Folktale (2015) [2160p H265 ITA].mkv")?.poster)
        // 3) nessun titolo compatibile -> null (l'utente abbinera' a mano)
        s.enqueue(MockResponse().setBody("""{"movie":null}""")); s.enqueue(MockResponse().setBody("""[{"id":0,"title":"Qualcos'altro","year":2020,"remotePoster":"https://image.tmdb.org/t/p/original/z.jpg"}]"""))
        assertNull(CoverFinder(r, null).auto("Film.Sconosciuto.2020.720p"))
        // poster non https scartati
        assertNull(CoverNames.remotePoster(org.json.JSONObject("""{"remotePoster":"http://evil.example/p.jpg"}""")))
        s.shutdown()
    }
    @Test fun coverRefRoundTripsAndSearchMergesBothServices() {
        val c = CoverRef("Film", 2020, null, "none", true); val d = CoverRef.fromJson(c.toJson()); assertEquals(c, d); assertNull(d.poster)
        val rs = MockWebServer(); rs.start(); val ss = MockWebServer(); ss.start()
        rs.enqueue(MockResponse().setBody("""[{"id":0,"title":"Andor Movie","year":2020,"remotePoster":"https://image.tmdb.org/t/p/original/m.jpg"}]"""))
        ss.enqueue(MockResponse().setBody("""[{"id":0,"title":"Andor","year":2022,"remotePoster":"https://artworks.thetvdb.com/p.jpg"}]"""))
        val res = CoverFinder(radarr(rs), sonarr(ss)).search("andor"); assertEquals(listOf("movie", "series"), res.map { it.kind })
        rs.shutdown(); ss.shutdown()
    }

    @Test fun `filtri libreria film`() {
        fun movie(monitored: Boolean, hasFile: Boolean, available: Boolean) = Movie(1, "t", 2020, "", null, false, monitored, hasFile, 0L, "released", 1,
            org.json.JSONObject().put("isAvailable", available))
        val missing = movie(true, false, true); val unreleased = movie(true, false, false); val have = movie(true, true, true); val off = movie(false, false, true)
        assertEquals(listOf(true, false, false, false), listOf(missing, unreleased, have, off).map { MovieFilter.Missing.test(it) })
        assertEquals(listOf(false, true, false, false), listOf(missing, unreleased, have, off).map { MovieFilter.Unreleased.test(it) })
        assertEquals(listOf(false, false, true, false), listOf(missing, unreleased, have, off).map { MovieFilter.Downloaded.test(it) })
        assertEquals(listOf(false, false, false, true), listOf(missing, unreleased, have, off).map { MovieFilter.Unmonitored.test(it) })
        assertTrue(listOf(missing, off).all { MovieFilter.All.test(it) })
    }

    @Test fun `filtri libreria serie`() {
        fun series(monitored: Boolean, status: String, files: Int, eps: Int) = Series(1, "t", 2020, "", null, false, monitored, status, 1, emptyList(), files, eps, 0L, org.json.JSONObject())
        val incomplete = series(true, "continuing", 5, 8); val complete = series(true, "ended", 8, 8); val off = series(false, "ended", 0, 8); val none = series(true, "upcoming", 0, 0)
        val all = listOf(incomplete, complete, off, none)
        assertEquals(listOf(true, false, false, false), all.map { SeriesFilter.Missing.test(it) })
        assertEquals(listOf(false, true, false, false), all.map { SeriesFilter.Complete.test(it) })
        assertEquals(listOf(true, false, false, false), all.map { SeriesFilter.Continuing.test(it) })
        assertEquals(listOf(false, true, true, false), all.map { SeriesFilter.Ended.test(it) })
        assertEquals(listOf(false, false, true, false), all.map { SeriesFilter.Unmonitored.test(it) })
    }

    @Test fun `vault in formato vecchio resta leggibile e i nuovi campi si salvano`() {
        val old = """{"v":2,"profiles":[{"id":"a","name":"Radarr","type":"radarr","baseUrl":"https://r.example","user":"","secret":"k","headers":{"X-A":"1"}}],"tokens":[]}"""
        val v = dev.arrgh.app.data.Vault.fromJson(old)
        assertEquals(1, v.profiles.size); assertNull(v.profiles[0].lanUrl); assertNull(v.profiles[0].mac); assertEquals("1", v.profiles[0].headers["X-A"])
        val p = v.profiles[0].copy(lanUrl = "http://192.168.1.5:7878", mac = "AA:BB:CC:DD:EE:FF", allowHttp = true)
        val back = dev.arrgh.app.data.Vault.fromJson(dev.arrgh.app.data.Vault(listOf(p)).toJson()).profiles[0]
        assertEquals(p, back)
    }

    @Test fun `mac e header personalizzati`() {
        assertEquals("AA:BB:CC:DD:EE:FF", Profile.normalizeMac("aa-bb-cc-dd-ee-ff")); assertEquals("AA:BB:CC:DD:EE:FF", Profile.normalizeMac("aabb.ccdd.eeff"))
        assertNull(Profile.normalizeMac("zz:bb:cc:dd:ee:ff")); assertNull(Profile.normalizeMac("aa:bb:cc"))
        val (h, e) = Profile.parseHeaderLines("X-Token: abc\n\n Foo-Bar :  v:1 ")
        assertNull(e); assertEquals(mapOf("X-Token" to "abc", "Foo-Bar" to "v:1"), h)
        assertNotNull(Profile.parseHeaderLines("senza due punti").second)
        assertNotNull(Profile.parseHeaderLines("Host: x").second)
        assertNotNull(Profile.parseHeaderLines("Na me: x").second)
    }

    @Test fun `pacchetto wake on lan`() {
        val pk = Wol.magicPacket("AA:BB:CC:DD:EE:FF")
        assertEquals(102, pk.size); assertTrue(pk.take(6).all { it == 0xFF.toByte() }); assertEquals(0xAA.toByte(), pk[6]); assertEquals(0xFF.toByte(), pk[101])
        assertEquals(listOf("192.168.1.255", "255.255.255.255"), Wol.targets("192.168.1.5")); assertEquals(listOf("255.255.255.255"), Wol.targets("nas.local"))
    }

    @Test fun `indirizzo di casa riscrive l'url e ricorda l'esito`() {
        LanRoute.reset()
        val p = Profile("x", "r", ServiceType.RADARR, "https://r.example.com/radarr", lanUrl = "http://10.0.0.2:7878/radarr", allowHttp = true)
        val u = "https://r.example.com/radarr/api/v3/movie?a=1".toHttpUrl()
        assertEquals("http://10.0.0.2:7878/radarr/api/v3/movie?a=1", LanRoute.rewrite(p, u).toString())
        assertNull(LanRoute.rewrite(p, "https://altro.example.com/radarr/api".toHttpUrl()))
        var probes = 0
        assertTrue(LanRoute.usable(p, 0L) { probes++; true }); assertTrue(LanRoute.usable(p, 1000L) { probes++; false }); assertEquals(1, probes)
        assertFalse(LanRoute.usable(p, 70_000L) { probes++; false }); assertEquals(2, probes)
        LanRoute.markFailed(p, 70_001L); assertFalse(LanRoute.usable(p, 80_000L) { probes++; true }); assertEquals(2, probes)
        LanRoute.reset()
    }

    @Test fun `salute e spazio disco di sonarr e radarr`() {
        val c = ArrClient(Profile("x", "r", ServiceType.RADARR, "https://r.example"))
        val h = c.parseHealth("""[{"source":"IndexerStatusCheck","type":"warning","message":"Indexer non disponibili","wikiUrl":"x"}]""")
        assertEquals(listOf(HealthIssue("warning", "IndexerStatusCheck", "Indexer non disponibili")), h)
        val d = c.parseDisks("""[{"path":"/movies","label":"","freeSpace":100,"totalSpace":400},{"path":"/movies","label":"dup","freeSpace":1,"totalSpace":2}]""")
        assertEquals(listOf(DiskInfo("/movies", "", 100, 400)), d)
    }

    @Test fun `filtri e ordinamento delle release`() {
        val a = ArrClient(Profile("x", "r", ServiceType.RADARR, "https://r.example")).parseReleases("""[
          {"guid":"1","indexerId":1,"title":"A","indexer":"I1","quality":{"quality":{"name":"WEBDL-1080p"}},"size":10,"age":5,"seeders":50,"leechers":1,"protocol":"torrent","rejected":false,"languages":[{"name":"Italian"},{"name":"English"}],"customFormatScore":100},
          {"guid":"2","indexerId":2,"title":"B","indexer":"I2","quality":{"quality":{"name":"Bluray-2160p"}},"size":90,"age":900,"seeders":0,"leechers":0,"protocol":"usenet","rejected":true,"rejections":["x"],"languages":[{"name":"English"}],"customFormatScore":-5},
          {"guid":"3","indexerId":1,"title":"C","indexer":"I1","quality":{"quality":{"name":"WEBDL-1080p"}},"size":30,"age":1,"seeders":10,"leechers":0,"protocol":"torrent","rejected":false,"languages":[{"name":"English"}]}]""")
        assertEquals(listOf("Italian", "English"), a[0].languages); assertEquals(100, a[0].score); assertEquals(0, a[2].score)
        assertEquals(listOf("1", "3", "2"), applyReleaseView(a, ReleaseView()).map { it.guid })               // seeder, scartate in fondo
        assertEquals(listOf("3", "1", "2"), applyReleaseView(a, ReleaseView(sort = ReleaseSort.Size)).map { it.guid })
        assertEquals(listOf("3", "1", "2"), applyReleaseView(a, ReleaseView(sort = ReleaseSort.Age)).map { it.guid })
        assertEquals(listOf("1", "3", "2"), applyReleaseView(a, ReleaseView(sort = ReleaseSort.Score)).map { it.guid })
        assertEquals(listOf("1"), applyReleaseView(a, ReleaseView(language = "Italian")).map { it.guid })
        assertEquals(listOf("2"), applyReleaseView(a, ReleaseView(protocol = "usenet")).map { it.guid })
        assertEquals(listOf("1", "3"), applyReleaseView(a, ReleaseView(onlyApproved = true, quality = "WEBDL-1080p")).map { it.guid })
        assertEquals(listOf("1", "3"), applyReleaseView(a, ReleaseView(indexer = "I1")).map { it.guid })
    }

    @Test fun `filtri del calendario`() {
        val l = listOf(
            CalendarEntry("2026-12-12", "S", "1x01 · a", true, false, true, premiere = true),
            CalendarEntry("2026-12-12", "S", "1x08 · b", true, true, true, finale = true),
            CalendarEntry("2026-12-13", "S2", "2x03 · c", true, false, false),
            CalendarEntry("2026-12-14", "F (2026)", "Digitale", false, false, true))
        fun ids(v: CalendarView) = applyCalendarView(l, v).map { it.subtitle }
        assertEquals(4, ids(CalendarView()).size)
        assertEquals(listOf("Digitale"), ids(CalendarView(kind = 2)))
        assertEquals(listOf("1x01 · a", "2x03 · c", "Digitale"), ids(CalendarView(onlyMissing = true)))
        assertEquals(listOf("1x01 · a", "1x08 · b", "Digitale"), ids(CalendarView(onlyMonitored = true)))
        assertEquals(listOf("1x01 · a", "1x08 · b"), ids(CalendarView(onlySpecial = true)))
        assertEquals(listOf("1x01 · a"), ids(CalendarView(kind = 1, onlyMissing = true, onlyMonitored = true, onlySpecial = true)))
    }

    @Test fun `azioni in blocco su film e serie`() {
        val s = MockWebServer(); s.start(); val c = radarr(s)
        s.enqueue(MockResponse()); c.setMonitoredBulk(listOf(1, 2), false)
        s.takeRequest().let { assertEquals("PUT", it.method); assertEquals("/api/v3/movie/editor", it.path)
            val b = org.json.JSONObject(it.body.readUtf8()); assertEquals(false, b.getBoolean("monitored")); assertEquals(2, b.getJSONArray("movieIds").length()) }
        s.enqueue(MockResponse()); c.searchBulk(listOf(1, 2))
        s.takeRequest().let { assertEquals("/api/v3/command", it.path); val b = org.json.JSONObject(it.body.readUtf8()); assertEquals("MoviesSearch", b.getString("name")); assertEquals(2, b.getJSONArray("movieIds").length()) }
        val t = MockWebServer(); t.start(); val sc = SonarrClient(prof(t, ServiceType.SONARR, secret = "KEY"))
        t.enqueue(MockResponse()); sc.setMonitoredBulk(listOf(7), true)
        t.takeRequest().let { assertEquals("/api/v3/series/editor", it.path); assertEquals(7, org.json.JSONObject(it.body.readUtf8()).getJSONArray("seriesIds").getInt(0)) }
        t.enqueue(MockResponse()); t.enqueue(MockResponse()); sc.searchBulk(listOf(7, 8))
        assertEquals(7, org.json.JSONObject(t.takeRequest().body.readUtf8()).getInt("seriesId")); assertEquals(8, org.json.JSONObject(t.takeRequest().body.readUtf8()).getInt("seriesId"))
        s.shutdown(); t.shutdown()
    }

    @Test fun `ordinamento della libreria`() {
        fun m(id: Int, t: String, y: Int, size: Long, added: String) = Movie(id, t, y, "", null, false, true, size > 0, size, "released", id, org.json.JSONObject().put("added", added))
        val l = listOf(m(1, "b", 2020, 5, "2026-01-01"), m(2, "a", 2024, 50, "2026-03-01"), m(3, "c", 2010, 0, "2026-02-01"))
        assertEquals(listOf(2, 1, 3), sortMovies(l, MovieSort.Title).map { it.id })
        assertEquals(listOf(2, 3, 1), sortMovies(l, MovieSort.Added).map { it.id })
        assertEquals(listOf(2, 1, 3), sortMovies(l, MovieSort.Year).map { it.id })
        assertEquals(listOf(2, 1, 3), sortMovies(l, MovieSort.Size).map { it.id })
        fun sr(id: Int, t: String, files: Int, eps: Int) = Series(id, t, 2020, "", null, false, true, "continuing", id, emptyList(), files, eps, 0L, org.json.JSONObject())
        assertEquals(listOf(2, 1, 3), sortSeries(listOf(sr(1, "a", 5, 8), sr(2, "b", 0, 10), sr(3, "c", 8, 8)), SeriesSort.Missing).map { it.id })
    }

    @Test fun `qBittorrent fa il login una volta e rifa il login se la sessione scade`() {
        val s = MockWebServer(); s.start()
        val c = QbitClient(prof(s, ServiceType.QBITTORRENT, user = "admin", secret = "pw"))
        s.enqueue(MockResponse().setResponseCode(204).addHeader("Set-Cookie", "QBT_SID_8080=abc; HttpOnly"))
        s.enqueue(MockResponse().setBody("""[{"hash":"h1","name":"A","state":"downloading","progress":0.5,"size":100,"dlspeed":10,"upspeed":0,"eta":8640000}]"""))
        val l = c.items()
        assertEquals(DlState.DOWNLOADING, l[0].state); assertEquals(-1L, l[0].etaSeconds); assertEquals(0.5f, l[0].progress)
        assertEquals("/api/v2/auth/login", s.takeRequest().path)
        assertEquals("QBT_SID_8080=abc", s.takeRequest().getHeader("Cookie"))
        s.enqueue(MockResponse().setResponseCode(403))
        s.enqueue(MockResponse().setResponseCode(204).addHeader("Set-Cookie", "QBT_SID_8080=def"))
        s.enqueue(MockResponse().setBody("[]"))
        assertTrue(c.items().isEmpty())
        s.takeRequest(); assertEquals("/api/v2/auth/login", s.takeRequest().path); assertEquals("QBT_SID_8080=def", s.takeRequest().getHeader("Cookie"))
        s.shutdown()
    }

    @Test fun `SABnzbd manda la chiave nel corpo e non nell URL`() {
        val s = MockWebServer(); s.start()
        s.enqueue(MockResponse().setBody("""{"queue":{"kbpersec":"100.0","slots":[{"nzo_id":"SABnzbd_nzo_x","filename":"F","status":"Downloading","mb":"10.0","percentage":"50","timeleft":"0:01:05"},{"nzo_id":"y","filename":"G","status":"Paused","mb":"1","percentage":"0","timeleft":"0:00:00"}]}}"""))
        val l = SabClient(prof(s, ServiceType.SABNZBD, secret = "KEY123")).items()
        val r = s.takeRequest()
        assertFalse(r.path!!.contains("KEY123")); assertTrue(r.body.readUtf8().contains("apikey=KEY123"))
        assertEquals(DlState.DOWNLOADING, l[0].state); assertEquals(65L, l[0].etaSeconds); assertEquals(DlState.PAUSED, l[1].state); assertEquals(0.5f, l[0].progress)
        s.enqueue(MockResponse().setBody("""{"status":true}""")); SabClient(prof(s, ServiceType.SABNZBD, secret = "K")).remove("y", true)
        val b = s.takeRequest().body.readUtf8(); assertTrue(b.contains("name=delete") && b.contains("del_files=1") && b.contains("value=y"))
        s.shutdown()
    }

    @Test fun `NZBGet usa JSON-RPC con auth di base`() {
        val s = MockWebServer(); s.start()
        s.enqueue(MockResponse().setBody("""{"result":{"DownloadRate":2048}}"""))
        s.enqueue(MockResponse().setBody("""{"result":[{"NZBID":5,"NZBName":"N","Status":"DOWNLOADING","FileSizeMB":100,"RemainingSizeMB":50},{"NZBID":6,"NZBName":"M","Status":"PAUSED","FileSizeMB":10,"RemainingSizeMB":10}]}"""))
        val l = NzbGetClient(prof(s, ServiceType.NZBGET, user = "u", secret = "p")).items()
        val r = s.takeRequest(); assertNotNull(r.getHeader("Authorization")); assertEquals("/jsonrpc", r.path)
        s.takeRequest()
        assertEquals("5", l[0].id); assertEquals(0.5f, l[0].progress); assertEquals(DlState.PAUSED, l[1].state); assertEquals(25600L, l[0].etaSeconds)
        s.enqueue(MockResponse().setBody("""{"result":true}""")); NzbGetClient(prof(s, ServiceType.NZBGET, user = "u", secret = "p")).remove("5", false)
        val b = org.json.JSONObject(s.takeRequest().body.readUtf8()); assertEquals("editqueue", b.getString("method")); assertEquals("GroupDelete", b.getJSONArray("params").getString(0))
        s.shutdown()
    }

    @Test fun `Prowlarr cerca e invia la release`() {
        val s = MockWebServer(); s.start(); val c = ProwlarrClient(prof(s, ServiceType.PROWLARR, secret = "K"))
        s.enqueue(MockResponse().setBody("""[{"guid":"g1","indexerId":3,"indexer":"IX","title":"A","size":100,"seeders":5,"age":2,"protocol":"torrent","categories":[{"name":"Movies"}]},{"guid":"g2","indexerId":4,"indexer":"NZ","title":"B","size":50,"age":9,"protocol":"usenet"}]"""))
        val l = c.search("big buck & co")
        val r = s.takeRequest(); assertTrue(r.path!!.startsWith("/api/v1/search?query=big+buck+%26+co")); assertEquals("K", r.getHeader("X-Api-Key"))
        assertEquals("g1", l[0].guid); assertNull(l[1].seeders); assertEquals(listOf("Movies"), l[0].categories)
        s.enqueue(MockResponse()); c.grab(l[0])
        s.takeRequest().let { assertEquals("POST", it.method); val b = org.json.JSONObject(it.body.readUtf8()); assertEquals("g1", b.getString("guid")); assertEquals(3, b.getInt("indexerId")) }
        s.shutdown()
    }

    @Test fun `Seerr richieste, approvazione e nuova richiesta`() {
        val s = MockWebServer(); s.start(); val c = SeerrClient(prof(s, ServiceType.SEERR, secret = "K"))
        s.enqueue(MockResponse().setBody("""{"results":[{"id":7,"status":1,"type":"movie","media":{"tmdbId":603,"status":1,"mediaType":"movie"},"requestedBy":{"displayName":"Sam"}}]}"""))
        val l = c.requests(); assertEquals(7, l[0].id); assertEquals("Sam", l[0].requestedBy); assertFalse(l[0].isSeries)
        assertTrue(s.takeRequest().path!!.contains("filter=pending"))
        s.enqueue(MockResponse()); c.approve(7); assertEquals("/api/v1/request/7/approve", s.takeRequest().path)
        s.enqueue(MockResponse()); c.request(SeerrResult(1396, "BB", "2008", true, 1, null))
        val b = org.json.JSONObject(s.takeRequest().body.readUtf8()); assertEquals("tv", b.getString("mediaType")); assertEquals(1396, b.getInt("mediaId")); assertEquals("all", b.getString("seasons"))
        s.enqueue(MockResponse().setBody("""{"results":[{"id":1,"mediaType":"movie","title":"M","releaseDate":"1999-03-31","mediaInfo":{"status":5}},{"id":2,"mediaType":"person","name":"X"}]}"""))
        val r = c.search("matrix"); assertEquals(1, r.size); assertEquals("1999", r[0].year); assertEquals(5, r[0].mediaStatus)
        s.shutdown()
    }

    @Test fun `backup cifrato giro completo password errata manomissione e unione`() {
        val p = Profile(id = "id1", name = "Casa", type = ServiceType.RADARR, baseUrl = "https://r.example", secret = "SECRETKEY")
        val v = Vault(listOf(p), listOf(CfToken("t1", "CF", "cid", "csecret")))
        val b = Backup.seal(v, "una password lunga".toCharArray(), iter = 1000)
        assertTrue(b.startsWith("ARRGH1.")); assertFalse(b.contains("SECRETKEY")); assertFalse(b.contains("Casa"))
        assertEquals(v, Backup.open(Backup.LINK + b, "una password lunga".toCharArray(), iter = 1000))
        assertNotEquals(b, Backup.seal(v, "una password lunga".toCharArray(), iter = 1000)) // sale e iv casuali
        assertThrows(Backup.BadBackup::class.java) { Backup.open(b, "password sbagliata!".toCharArray(), iter = 1000) }
        val tampered = b.dropLast(3) + (if (b.takeLast(3) == "AAA") "BBB" else "AAA")
        assertThrows(Backup.BadBackup::class.java) { Backup.open(tampered, "una password lunga".toCharArray(), iter = 1000) }
        assertThrows(Backup.BadBackup::class.java) { Backup.open("ciao", "x".toCharArray()) }
        assertThrows(IllegalArgumentException::class.java) { Backup.seal(v, "corta".toCharArray()) }
        val p2 = p.copy(name = "Nuovo"); val q = p.copy(id = "id2", name = "Altro")
        val m = Backup.merge(v, Vault(listOf(p2, q), emptyList()))
        assertEquals(listOf("Nuovo", "Altro"), m.profiles.map { it.name }); assertEquals(1, m.tokens.size)
    }

    @Test fun `widget mostra solo le voci scelte e nessun segreto`() {
        val s = MockWebServer(); s.start()
        val q = Profile(id = "q", name = "Q", type = ServiceType.QBITTORRENT, baseUrl = s.url("/").toString().trimEnd('/'), secret = "PW", user = "u", allowHttp = true)
        s.enqueue(MockResponse().setResponseCode(204).addHeader("Set-Cookie", "SID=a"))
        s.enqueue(MockResponse().setBody("""[{"hash":"h","name":"SEGRETO","state":"downloading","progress":0.1,"size":1,"dlspeed":2097152,"upspeed":0,"eta":10}]""").addHeader("Set-Cookie", "SID=a"))
        val v = Vault(listOf(q))
        val only = dev.arrgh.app.widget.WidgetSnapshot.buildCells(setOf(dev.arrgh.app.widget.WidgetItem.SPEED), v)
        assertEquals(1, only.size); assertTrue(only[0].value.startsWith("\u2193 2") && only[0].value.contains("MB/s")); assertTrue(only[0].label.startsWith("\u2191 ")); assertFalse(only.toString().contains("SEGRETO"))
        val none = dev.arrgh.app.widget.WidgetSnapshot.buildCells(setOf(dev.arrgh.app.widget.WidgetItem.TODAY, dev.arrgh.app.widget.WidgetItem.DISK), Vault())
        assertEquals(listOf("nessun servizio", ""), none.map { it.detail }); assertEquals("n/d", none[1].value)
        // disposizione: stretto = colonna, largo = griglia; il numero di tessere segue l'altezza
        val narrow = dev.arrgh.app.widget.ArrghWidget.plan(120, 230, 4); assertFalse(narrow.grid); assertEquals(4, narrow.shown)
        val wideLow = dev.arrgh.app.widget.ArrghWidget.plan(300, 70, 4); assertTrue(wideLow.grid); assertEquals(2, wideLow.shown)
        val wideTall = dev.arrgh.app.widget.ArrghWidget.plan(300, 200, 4); assertEquals(4, wideTall.shown); assertTrue(wideTall.detail)
        assertEquals(1, dev.arrgh.app.widget.ArrghWidget.plan(300, 70, 1).shown)
        s.shutdown()
    }

    @Test fun `limiti di velocita e pausa globale sui quattro client`() {
        // SABnzbd: limite assoluto in byte, scrittura in K, invio non supportato
        val a = MockWebServer(); a.start(); val sab = SabClient(prof(a, ServiceType.SABNZBD, secret = "K"))
        a.enqueue(MockResponse().setBody("""{"queue":{"speedlimit_abs":"5242880","slots":[]}}"""))
        sab.limits().let { assertEquals(5242880L, it.down); assertFalse(it.upSupported) }
        a.takeRequest()
        a.enqueue(MockResponse().setBody("""{"status":true}""")); sab.setLimits(2_097_152, null)
        a.takeRequest().body.readUtf8().let { assertTrue(it.contains("name=speedlimit") && it.contains("value=2048K")) }
        a.enqueue(MockResponse().setBody("""{"status":true}""")); sab.pauseAll(); assertTrue(a.takeRequest().body.readUtf8().contains("mode=pause"))
        // NZBGet: rate in KB/s
        val n = MockWebServer(); n.start(); val nz = NzbGetClient(prof(n, ServiceType.NZBGET, user = "u", secret = "p"))
        n.enqueue(MockResponse().setBody("""{"result":{"DownloadLimit":1048576}}""")); assertEquals(1048576L, nz.limits().down); n.takeRequest()
        n.enqueue(MockResponse().setBody("""{"result":true}""")); nz.setLimits(512 * 1024L, null)
        org.json.JSONObject(n.takeRequest().body.readUtf8()).let { assertEquals("rate", it.getString("method")); assertEquals(512L, it.getJSONArray("params").getLong(0)) }
        // qBittorrent: byte/s, login una volta
        val q = MockWebServer(); q.start(); val qb = QbitClient(prof(q, ServiceType.QBITTORRENT, user = "u", secret = "p"))
        q.enqueue(MockResponse().setResponseCode(204).addHeader("Set-Cookie", "SID=1"))
        q.enqueue(MockResponse().setBody("0")); q.enqueue(MockResponse().setBody("512000")); q.enqueue(MockResponse().setBody("1"))
        qb.limits().let { assertEquals(0L, it.down); assertEquals(512000L, it.up); assertEquals(true, it.slow) }
        repeat(4) { q.takeRequest() }
        q.enqueue(MockResponse()); qb.setLimits(1_048_576, null)
        q.takeRequest().let { assertEquals("/api/v2/transfer/setDownloadLimit", it.path); assertEquals("limit=1048576", it.body.readUtf8()) }
        // Transmission: KB/s abilitati a parte
        val t = MockWebServer(); t.start(); val tr = TransmissionDownloads(prof(t, ServiceType.TRANSMISSION))
        t.enqueue(MockResponse().setResponseCode(409).addHeader("X-Transmission-Session-Id", "S"))
        t.enqueue(MockResponse().setBody("""{"result":"success","arguments":{"speed-limit-down-enabled":true,"speed-limit-down":500,"speed-limit-up-enabled":false,"speed-limit-up":100,"alt-speed-enabled":true}}"""))
        tr.limits().let { assertEquals(512000L, it.down); assertEquals(0L, it.up); assertEquals(true, it.slow) }
        a.shutdown(); n.shutdown(); q.shutdown(); t.shutdown()
    }

    @Test fun `copertina solo per film e serie, release nascosto se uguale al titolo`() {
        assertTrue(dev.arrgh.app.ui.looksLikeMedia("Severance.S02E10.1080p.ATVP.WEB-DL"))
        assertTrue(dev.arrgh.app.ui.looksLikeMedia("The.Witch.2015.2160p.UHD.BluRay.x265"))
        assertTrue(dev.arrgh.app.ui.looksLikeMedia("Dark - Stagione 3"))
        assertFalse(dev.arrgh.app.ui.looksLikeMedia("Ubuntu 24.04.1 Desktop amd64"))
        assertFalse(dev.arrgh.app.ui.looksLikeMedia("debian-12.8.0-amd64-netinst.iso"))
        assertTrue(dev.arrgh.app.ui.sameName("Debian 12 netinst", "Debian 12 netinst"))
        assertTrue(dev.arrgh.app.ui.sameName("Archivio Foto 2019", "Archivio.Foto.2019.zip"))
        assertFalse(dev.arrgh.app.ui.sameName("Severance · 2x10", "Severance.S02E10.1080p"))
    }

    @Test fun `episodi della stessa serie raggruppati`() {
        assertEquals("Nocturne", dev.arrgh.app.ui.seriesKeyOf("Nocturne · 1x07"))
        assertEquals("Dark", dev.arrgh.app.ui.seriesKeyOf("Dark · Stagione 3"))
        assertNull(dev.arrgh.app.ui.seriesKeyOf("Il robot selvaggio"))
        fun t(h: String, n: String) = dev.arrgh.app.net.Torrent(h, n, 1.0, 6, 0, 0, -1, 1, 1.0, "")
        val l = listOf(t("a", "Nocturne · 1x02"), t("b", "Film X"), t("c", "Nocturne · 1x01"), t("d", "Dark · 1x01"))
        val g = dev.arrgh.app.ui.groupBySeries(l) { it.name }
        assertEquals(listOf("Nocturne", "b", "d"), g.map { it.key }); assertEquals(2, g[0].items.size)
    }

    @Test fun `arrivi da Plex filtrati per libreria e raggruppati`() {
        val now = 1_797_010_000_000L
        val c = dev.arrgh.app.net.TautulliClient(dev.arrgh.app.data.Profile("t", "Plex", dev.arrgh.app.data.ServiceType.TAUTULLI, "http://x", "", "k"))
        val d = org.json.JSONObject("""{"recently_added":[
          {"media_type":"episode","grandparent_title":"Tulsa King","parent_media_index":"4","media_index":"9","title":"Nerved Up","grandparent_thumb":"/g","art":"/a","added_at":"1797009727","section_id":"2","rating_key":"1"},
          {"media_type":"episode","grandparent_title":"Tulsa King","parent_media_index":"4","media_index":"8","title":"X","grandparent_thumb":"/g","art":"/a","added_at":"1797009000","section_id":"2","rating_key":"2"},
          {"media_type":"track","parent_title":"Bresh","title":"Guasto","thumb":"/m","added_at":"1797009800","section_id":"5","rating_key":"3"},
          {"media_type":"movie","title":"In nome di altri","year":"2026","thumb":"/p","art":"","added_at":"1797009360","section_id":"3","rating_key":"4"}]}""")
        val items = c.parseRecent(d)
        assertEquals(4, items.size); assertEquals("4x09 · Nerved Up", items[0].subtitle)
        val l = dev.arrgh.app.ui.plexRecentList(items, setOf("5"), { u, _ -> "img$u" }, now)
        assertEquals(listOf("Tulsa King", "In nome di altri"), l.map { it.title })
        assertEquals("2 nuovi", l[0].subtitle); assertEquals("img/a", l[0].fanart); assertNull(l[1].fanart)
        val libs = listOf(dev.arrgh.app.net.LibraryInfo("Musica", "artist", 3, "5"), dev.arrgh.app.net.LibraryInfo("Mini", "artist", 72, "6"))
        assertEquals(emptySet<String>(), dev.arrgh.app.ui.hiddenHistoryTypes(libs, setOf("5")))
        assertEquals(setOf("track"), dev.arrgh.app.ui.hiddenHistoryTypes(libs, setOf("5", "6")))
    }

    @Test fun `indexer esclusi nella ricerca`() {
        val all = listOf(dev.arrgh.app.net.IndexerInfo(1, "A", true, "torrent"), dev.arrgh.app.net.IndexerInfo(2, "B", true, "torrent"), dev.arrgh.app.net.IndexerInfo(3, "C", false, "usenet"))
        assertEquals(emptyList<Int>(), dev.arrgh.app.ui.searchIndexerIds(all, emptySet()))
        assertEquals(listOf(1), dev.arrgh.app.ui.searchIndexerIds(all, setOf(2)))
    }

    @Test fun esploraSchedeEPopolari() {
        assertEquals(listOf("Scopri", "Release", "Richieste"), dev.arrgh.app.ui.exploreTabs(true, true, false))
        assertEquals(listOf("Scopri"), dev.arrgh.app.ui.exploreTabs(false, false, true))
        assertEquals(listOf("Release"), dev.arrgh.app.ui.exploreTabs(true, false, false))
        assertEquals("Su Plex", dev.arrgh.app.ui.seerrBadge(5)?.first); assertNull(dev.arrgh.app.ui.seerrBadge(1))
        val c = TautulliClient(Profile("t", "Plex", ServiceType.TAUTULLI, "http://x", "", "k"))
        val a = org.json.JSONArray("""[{"stat_id":"top_movies","rows":[{"title":"X"}]},
            {"stat_id":"popular_movies","rows":[{"title":"Odissea","year":2026,"total_plays":5,"users_watched":3,"section_id":3,"rating_key":12806,"thumb":"/t/1"}]},
            {"stat_id":"popular_tv","rows":[{"title":"Lucky","total_plays":13,"users_watched":4,"section_id":2,"rating_key":1,"grandparent_rating_key":12836,"grandparent_thumb":"/t/2"}]}]""")
        val l = c.parsePopular(a)
        assertEquals(listOf("Lucky", "Odissea"), l.map { it.title })
        assertEquals("12836", l[0].ratingKey); assertTrue(l[0].isSeries); assertEquals("/t/2", l[0].thumb); assertEquals("3", l[1].sectionId)
    }

    @Test fun seerrScopriEDettaglio() {
        val c = SeerrClient(Profile("s", "Richieste", ServiceType.SEERR, "http://x", "", "k"))
        val r = c.parseResults("""{"results":[{"mediaType":"movie","id":1,"title":"Dune","releaseDate":"2026-12-15","posterPath":"/p.jpg","backdropPath":"/b.jpg","voteAverage":7.6,"mediaInfo":{"status":3}},
            {"mediaType":"person","id":2,"name":"Tizio"},{"mediaType":"tv","id":3,"name":"Lucky","firstAirDate":"2026-01-01"},{"mediaType":"movie","id":1,"title":"Dune"}]}""")
        assertEquals(2, r.size)
        assertEquals("https://image.tmdb.org/t/p/w780/b.jpg", r[0].backdrop); assertEquals(3, r[0].mediaStatus); assertEquals(7.6, r[0].vote, 0.01)
        assertTrue(r[1].isSeries); assertEquals(1, r[1].mediaStatus); assertNull(r[1].poster)
        val d = c.parseDetail(org.json.JSONObject("""{"name":"Lucky","overview":"Trama","genres":[{"name":"Dramma"}],"numberOfSeasons":2,"episodeRunTime":[50],
            "networks":[{"name":"Apple TV+"}],"mediaInfo":{"status":5}}"""), true)
        val base = dev.arrgh.app.net.SeerrResult(9, "Between 2 Families", "2026", false, 1, null)
        assertEquals("Between 2 Families", dev.arrgh.app.ui.italianTitle(base, d.copy(title = "2 Aile Arasında", originalTitle = "2 Aile Arasında")))
        assertEquals("Dune - Parte tre", dev.arrgh.app.ui.italianTitle(base, d.copy(title = "Dune - Parte tre", originalTitle = "Dune: Part Three")))
        assertEquals(listOf("Dramma"), d.genres); assertEquals(2, d.seasons); assertEquals(50, d.runtimeMin); assertEquals("Apple TV+", d.network); assertEquals(5, d.mediaStatus)
    }

    @Test fun notificheConfronti() {
        val W = dev.arrgh.app.notify.WatchLogic
        fun d(id: String, p: Float) = DlItem(id, "T$id", "Casa", DlKind.TORRENT, DlState.DOWNLOADING, "", p, 1)
        // finito: era incompleto e ora e' al 100%; il client che non risponde tiene il suo stato
        val (fin, inc) = W.finished(setOf("a|1", "a|2", "b|9"), mapOf("a" to listOf(d("1", 1f), d("2", 0.5f), d("3", 1f)), "b" to null))
        assertEquals(listOf("1"), fin.map { it.id }); assertEquals(setOf("a|2", "b|9"), inc)
        // salute: avviso solo al secondo errore di fila; nessuno risponde = fuori casa, niente avvisi
        val h1 = W.health(emptySet(), emptySet(), mapOf("x" to false, "y" to true)); assertTrue(h1.alert.isEmpty()); assertEquals(setOf("x"), h1.failed)
        val h2 = W.health(h1.failed, h1.alerted, mapOf("x" to false, "y" to true)); assertEquals(setOf("x"), h2.alert)
        val h3 = W.health(h2.failed, h2.alerted, mapOf("x" to false, "y" to false)); assertTrue(h3.alert.isEmpty()); assertEquals(setOf("x"), h3.alerted)
        val h4 = W.health(h3.failed, h3.alerted, mapOf("x" to true, "y" to true)); assertEquals(setOf("x"), h4.recovered); assertTrue(h4.alerted.isEmpty())
        // arrivi: primo giro solo linea di base
        val (n0, l0) = W.newer(0, listOf(5L, 9L)) { it }; assertTrue(n0.isEmpty()); assertEquals(9L, l0)
        val (n1, l1) = W.newer(9, listOf(5L, 9L, 12L)) { it }; assertEquals(listOf(12L), n1); assertEquals(12L, l1)
    }

    @Test fun deluge() {
        val s = MockWebServer(); s.start()
        // login -> web.connected (no) -> get_hosts -> connect -> chiamata; poi sessione scaduta (code 1) -> nuovo login -> chiamata
        s.enqueue(MockResponse().setBody("""{"result":true,"error":null,"id":1}""").addHeader("Set-Cookie", "_session_id=abc; Path=/json"))
        s.enqueue(MockResponse().setBody("""{"result":false,"error":null,"id":2}"""))
        s.enqueue(MockResponse().setBody("""{"result":[["h1","127.0.0.1",58846,"Online"]],"error":null,"id":3}"""))
        s.enqueue(MockResponse().setBody("""{"result":null,"error":null,"id":4}"""))
        s.enqueue(MockResponse().setBody("""{"result":{"aa":{"name":"Zeta","state":"Paused","progress":100.0,"total_wanted":10,"download_payload_rate":0,"upload_payload_rate":0,"eta":0,"ratio":1.5},
            "bb":{"name":"Alfa","state":"Downloading","progress":42.0,"total_wanted":100,"download_payload_rate":2048,"upload_payload_rate":5,"eta":60,"ratio":0.1}},"error":null,"id":5}"""))
        val c = DelugeClient(prof(s, ServiceType.DELUGE, secret = "deluge"))
        val l = c.items()
        assertEquals(listOf("Alfa", "Zeta"), l.map { it.name })
        assertEquals(DlState.DOWNLOADING, l[0].state); assertEquals(0.42f, l[0].progress, 0.001f); assertEquals(60L, l[0].etaSeconds)
        assertEquals(DlState.COMPLETED, l[1].state); assertEquals(-1L, l[1].etaSeconds); assertEquals(1.5, l[1].ratio, 0.001)
        val login = s.takeRequest(); assertTrue(login.body.readUtf8().contains("\"auth.login\""))
        repeat(3) { s.takeRequest() }
        val q = s.takeRequest(); assertEquals("_session_id=abc", q.getHeader("Cookie")); assertTrue(q.body.readUtf8().contains("core.get_torrents_status"))
        s.enqueue(MockResponse().setBody("""{"result":null,"error":{"message":"Not authenticated","code":1},"id":6}"""))
        s.enqueue(MockResponse().setBody("""{"result":true,"error":null,"id":7}""").addHeader("Set-Cookie", "_session_id=new"))
        s.enqueue(MockResponse().setBody("""{"result":true,"error":null,"id":8}"""))
        s.enqueue(MockResponse().setBody("""{"result":{"max_download_speed":-1.0,"max_upload_speed":512.0},"error":null,"id":9}"""))
        val lim = c.limits(); assertEquals(0L, lim.down); assertEquals(512L * 1024, lim.up)
        assertEquals(-1.0, DelugeClient.bytesToKib(0), 0.0); assertEquals(2.0, DelugeClient.bytesToKib(2048), 0.0)
        s.shutdown()
    }
}
