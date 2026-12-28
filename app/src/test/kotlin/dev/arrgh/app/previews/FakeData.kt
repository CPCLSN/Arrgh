package dev.arrgh.app.previews

import dev.arrgh.app.net.*

object Fake {
    val longName = "Il.Signore.degli.Anelli.La.Compagnia.dell.Anello.Extended.Edition.2001.ITA.ENG.2160p.UHD.BluRay.REMUX.HDR10.DV.TrueHD.Atmos.7.1.DTS-HD.MA.Sub.ITA.ENG.FRA.DEU.SPA-GRUPPOCONNOMEMOLTOLUNGO.mkv"
    val torrents = listOf(
        Torrent("a", "Ubuntu 24.04.1 Desktop amd64", 0.42, 4, 6_400_000, 120_000, 1260, 6_100_000_000, 0.1, ""),
        Torrent("b", longName, 1.0, 6, 0, 850_000, -1, 78_000_000_000, 2.4, ""),
        Torrent("c", "Debian 12 netinst", 0.07, 0, 0, 0, -1, 650_000_000, 0.0, ""),
        Torrent("d", "Archivio.Foto.2019.zip", 0.63, 4, 0, 0, -1, 2_300_000_000, 0.0, "Tracker gave HTTP response code 404 (Not Found)"),
        Torrent("e", "Fedora-Workstation-Live-x86_64-41", 0.0, 3, 0, 0, -1, 2_200_000_000, 0.0, ""),
        Torrent("f", "Klara.and.the.Sun.2026.1080p.ITA-ENG.WEBRip.x265", 1.0, 0, 0, 0, -1, 2_100_000_000, 4.67, ""),
    )
    val session = SessionInfo(altSpeed = true, downloadDir = "/data", freeBytes = 1_230_000_000_000)
}

object FakeMedia {
    private val raw = org.json.JSONObject()
    val movies = listOf(
        Movie(1, "Dune - Parte due", 2024, "Paul Atreides si unisce a Chani e ai Fremen in un percorso di vendetta contro i cospiratori che hanno distrutto la sua famiglia.", null, false, true, true, 58_000_000_000, "released", 11, raw),
        Movie(2, "Il ragazzo e l'airone", 2023, "Dopo la morte della madre, Mahito si trasferisce in campagna, dove un airone parlante lo guida in un mondo fantastico.", null, false, true, false, 0, "released", 12, raw),
        Movie(3, "Un titolo di film davvero molto lungo per verificare che il testo vada a capo senza rompere niente nella riga", 1999, "", null, false, false, false, 0, "released", 13, raw),
        Movie(0, "Perfect Days", 2023, "Hirayama pulisce i bagni pubblici di Tokyo e sembra pienamente soddisfatto della sua vita semplice.", null, false, false, false, 0, "released", 14, raw),
    )
    val series = listOf(
        Series(1, "Andor", 2022, "La storia del ladro diventato ribelle Cassian Andor negli anni che precedono la Ribellione.", null, false, true, "continuing", 1,
            listOf(SeasonInfo(0, false, 0, 3), SeasonInfo(1, true, 12, 12), SeasonInfo(2, true, 5, 12)), 17, 27, 96_000_000_000, raw),
        Series(2, "Dark", 2017, "Una famiglia tedesca e le sue scoperte su un viaggio nel tempo.", null, false, false, "ended", 2, emptyList(), 26, 26, 120_000_000_000, raw),
        Series(0, "Shogun", 2024, "Nel Giappone del 1600 un navigatore inglese naufraga in un villaggio di pescatori.", null, false, false, "continuing", 3, emptyList(), 0, 0, 0, raw),
    )
    val queue = listOf(
        QueueItem(1, "Andor.S02E06.2160p.WEB.H265-GRUPPO", "Andor · 2x06", "downloading", "ok", 0.37, "00:12:40", ""),
        QueueItem(2, "Dune.Part.Two.2024.1080p.BluRay.x264", "Dune - Parte due", "warning", "warning", 1.0, "", "No files found are eligible for import in /downloads/complete/Dune.Part.Two"),
        QueueItem(3, "Dark.S01E01.720p", "", "queued", "ok", 0.0, "", ""),
    )
    val episodes = listOf(
        Episode(1, 1, "Episodio di apertura", "2025-04-22", true, true),
        Episode(2, 2, "Un titolo di episodio piuttosto lungo che occupa due righe sullo schermo", "2025-04-22", true, true),
        Episode(3, 3, "Senza file", "2025-04-29", false, true),
        Episode(4, 4, "Non monitorato", "2025-05-06", false, false),
    )
    val releases = listOf(
        Release("g1", 1, "Andor.S02.2160p.DSNP.WEB-DL.DDP5.1.Atmos.DV.HDR.H.265-GRUPPO", "Indexer Uno", "WEBDL-2160p", 48_000_000_000, 3, 154, 12, "torrent", false, emptyList(), true),
        Release("g2", 1, "Andor.S02.1080p.DSNP.WEB-DL.DDP5.1.H.264-ALTRO", "Indexer Due", "WEBDL-1080p", 22_000_000_000, 4, 88, 3, "torrent", false, emptyList(), true),
        Release("g3", 2, Fake.longName, "Indexer Tre", "Remux-2160p", 92_000_000_000, 400, 0, 0, "torrent", true,
            listOf("Il profilo qualità non accetta questa release (Remux-2160p)", "Nessun seeder disponibile", "Dimensione oltre il limite"), true),
        Release("g4", 2, "Andor.S02.720p.HDTV.x264", "Usenet Uno", "HDTV-720p", 9_000_000_000, 12, 0, 0, "usenet", true, listOf("Qualità sotto il minimo"), true),
    )
    val calendar = run {
        val t = java.time.LocalDate.now()
        listOf(
            CalendarEntry(t.toString(), "Andor", "2x07 · Un titolo di episodio", true, false),
            CalendarEntry(t.toString(), "Dune - Parte due", "Uscita digitale", false, true),
            CalendarEntry(t.plusDays(1).toString(), "Dark", "3x01 · Inizio e fine", true, true),
            CalendarEntry(t.plusDays(4).toString(), "Un film con un titolo lunghissimo per vedere come si comporta la riga del calendario", "Uscita al cinema", false, false),
        )
    }
    val activity = Activity(2, 1, 28_400, listOf(
        PlexSession("s1", "marco", "Andor - Un titolo di episodio molto lungo", "episode", "playing", 42, "Android", "Pixel 8", "transcode", "1080", 12_000, "/t"),
        PlexSession("s2", "giulia", "Perfect Days", "movie", "paused", 77, "Roku", "Salotto", "direct play", "4k", 16_000, "/t"),
    ))
    val history = listOf(
        HistoryItem("marco", "Dark - Inizio e fine", "episode", 1_733_800_000, 100, "Android", true, "/t"),
        HistoryItem("giulia", "Dune - Parte due", "movie", 1_733_700_000, 46, "Chrome", false, "/t"),
    )
    val libs = listOf(LibraryInfo("Film", "movie", 812), LibraryInfo("Serie TV", "show", 143), LibraryInfo("Musica", "artist", 1204))
}

/** Flotta finta per le anteprime della nuova shell (Timone, registro, Plancia, Attivita'). */
object FakeFleet {
    private fun p(id: String, n: String, t: dev.arrgh.app.data.ServiceType) =
        dev.arrgh.app.data.Profile(id = id, name = n, type = t, baseUrl = "https://x.example", secret = "k")
    val clients = listOf(p("1", "Casa", dev.arrgh.app.data.ServiceType.TRANSMISSION), p("2", "Seedbox", dev.arrgh.app.data.ServiceType.QBITTORRENT),
        p("3", "Usenet", dev.arrgh.app.data.ServiceType.SABNZBD))
    val others = listOf(p("4", "Serie", dev.arrgh.app.data.ServiceType.SONARR), p("5", "Film", dev.arrgh.app.data.ServiceType.RADARR),
        p("6", "Indexer", dev.arrgh.app.data.ServiceType.PROWLARR), p("7", "Richieste", dev.arrgh.app.data.ServiceType.SEERR),
        p("8", "Plex", dev.arrgh.app.data.ServiceType.TAUTULLI))
    val all = clients + others

    fun hub(): dev.arrgh.app.ui.Hub = dev.arrgh.app.ui.Hub(clients, others).also { h ->
        h.items = listOf(
            DlItem("a", "The.Wild.Robot.2024.2160p.WEB-DL.ITA.ENG.DDP5.1", "Casa", DlKind.TORRENT, DlState.DOWNLOADING, "d", 0.64f, 9_000_000_000, 5_400_000, 100_000, 720),
            DlItem("b", "Severance.S02E10.1080p.ATVP.WEB-DL.DDP5.1", "Usenet", DlKind.USENET, DlState.DOWNLOADING, "d", 0.31f, 3_000_000_000, 900_000, 0, 2280),
            DlItem("c", "Dark.S03.COMPLETE.1080p.NF.WEB-DL.ITA", "Seedbox", DlKind.TORRENT, DlState.SEEDING, "s", 1f, 40_000_000_000, 0, 410_000, -1, 2.41),
            DlItem("f", "The.Witch.2015.2160p.UHD.BluRay.x265", "Seedbox", DlKind.TORRENT, DlState.COMPLETED, "pausedUP", 1f, 11_700_000_000, 0, 0, -1, 10.0),
            DlItem("d", "Ballerina.2025.1080p.iT.WEB-DL.ITA.ENG", "Seedbox", DlKind.TORRENT, DlState.ERROR, "missingFiles", 0.88f, 5_000_000_000, 0, 0, -1),
            DlItem("e", "Andor.S02E07.2160p.DSNP.WEB-DL", "Casa", DlKind.TORRENT, DlState.PAUSED, "p", 0.12f, 6_000_000_000, 0, 0, -1, 0.04))
        h.loaded = true
        repeat(30) { i -> h.history.add((2_000_000L + (i % 7) * 900_000L + i * 60_000L) to 300_000L) }
        h.limits["1"] = SpeedLimits(5L shl 20, 512L * 1024, slow = false)
        h.limits["2"] = SpeedLimits(0, 0)
        h.limits["3"] = SpeedLimits(0, 0, upSupported = false)
        h.reach["4"] = true; h.reach["5"] = true; h.reach["6"] = true; h.reach["7"] = false
        h.reachErr["6"] = "Il server ha accettato la connessione ma non ha risposto in tempo (timeout)"
        h.reachErr["7"] = "Accesso negato: reindirizzato a auth.example.com (HTTP 302), una pagina di accesso (Cloudflare Access, Authentik). Controlla header o token del servizio."
        // "8" (Tautulli) non ancora controllato: deve apparire neutro, "controllo…"
    }

    internal val dash = dev.arrgh.app.ui.DashData(
        todo = listOf(
            dev.arrgh.app.ui.Todo("s1", "SEERR", "Wicked", "richiesto da giulia", 12, dev.arrgh.app.data.ServiceType.SEERR, "7"),
            dev.arrgh.app.ui.Todo("q1", "SONARR", "Severance · 2x09", "Import bloccato: lingua non riconosciuta", null, dev.arrgh.app.data.ServiceType.SONARR, "4")),
        plex = FakeMedia.activity.sessions,
        today = listOf(
            dev.arrgh.app.ui.Today("Andor", "2x07 · Un titolo di episodio", time = "21:00", isSeries = true),
            dev.arrgh.app.ui.Today("The Last of Us", "2x03 · Il lungo viaggio", time = "03:00", isSeries = true, hasFile = true),
            dev.arrgh.app.ui.Today("Dune - Parte due (2024)", "Digitale", isSeries = false)),
        minFree = 1_230_000_000_000, minTotal = 4_000_000_000_000, loaded = true)
}

/** Indici delle vecchie anteprime (0 Download, 1 Film, 2 Serie, 3 Uscite, 4 Plex) -> schede attuali (1 Download, 2 Libreria; -1 nessuna). */
fun newTab(old: Int) = when (old) { 0 -> 1; 1, 2, 3 -> 2; else -> -1 }
