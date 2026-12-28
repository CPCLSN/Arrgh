package dev.arrgh.app.net

import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Dati di esempio per provare l'app senza server (revisori, tester, curiosi).
 * Nessuna rete: un intercettore di [Http.client] risponde al posto di un server finto (host riservato, mai risolvibile).
 * Titoli inventati, nessuna locandina, nessun ID di TMDB. Le scritture (pausa, ricerca, eliminazione) non cambiano nulla.
 * I servizi di esempio non entrano mai in notifiche, widget e backup ([withoutDemo]).
 */
object Demo {
    const val HOST = "demo.arrgh.invalid"
    private const val BASE = "https://$HOST"
    private val JSON = "application/json".toMediaType()

    fun isDemo(p: Profile) = p.baseUrl.contains(HOST)
    fun hasDemo(v: Vault) = v.profiles.any { isDemo(it) }
    fun withoutDemo(v: Vault) = if (hasDemo(v)) v.copy(profiles = v.profiles.filterNot { isDemo(it) }) else v

    /** I tre servizi di esempio da aggiungere al vault. */
    fun profiles(): List<Profile> = listOf(
        Profile("demo-transmission", "Demo · Transmission", ServiceType.TRANSMISSION, "$BASE/t"),
        Profile("demo-radarr", "Demo · Radarr", ServiceType.RADARR, "$BASE/r", secret = "demo"),
        Profile("demo-sonarr", "Demo · Sonarr", ServiceType.SONARR, "$BASE/s", secret = "demo"),
        Profile("demo-seerr", "Demo · Seerr", ServiceType.SEERR, "$BASE/se", secret = "demo"),
        Profile("demo-tautulli", "Demo · Tautulli", ServiceType.TAUTULLI, "$BASE/ta", secret = "demo"),
        Profile("demo-prowlarr", "Demo · Prowlarr", ServiceType.PROWLARR, "$BASE/p", secret = "demo"),
    )

    fun intercept(req: Request): Response {
        val path = req.url.encodedPath
        val body = runCatching {
            when {
                path.startsWith("/t/") -> transmission(req)
                path.startsWith("/r/") -> arr(req, path.removePrefix("/r"), radarr = true)
                path.startsWith("/s/") -> arr(req, path.removePrefix("/s"), radarr = false)
                path.startsWith("/se/") -> seerr(req, path.removePrefix("/se"))
                path.startsWith("/ta/") -> tautulli(req)
                path.startsWith("/p/") -> prowlarr(req, path.removePrefix("/p"))
                else -> null
            }
        }.onFailure { runCatching { android.util.Log.w("ArrghDemo", "demo $path: $it") } }.getOrNull()
        return Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
            .code(if (body != null) 200 else 404).message(if (body != null) "OK" else "Not Found")
            .header("Content-Type", "application/json")
            .body((body ?: "{}").toResponseBody(JSON)).build()
    }

    // ---------- Transmission ----------
    private fun transmission(req: Request): String {
        val buf = okio.Buffer(); req.body?.writeTo(buf)
        val method = JSONObject(buf.readUtf8().ifBlank { "{}" }).optString("method")
        val now = System.currentTimeMillis() / 1000
        val args = when (method) {
            "torrent-get" -> JSONObject().put("torrents", JSONArray(listOf<JSONObject>(
                tor("a1", "Ubuntu 24.04.1 Desktop amd64", 0.42, 4, 6_100_000, 120_000, 1_340, 5_900_000_000, 0.0, now - 1_800),
                tor("a2", "Debian 12 netinst", 1.0, 6, 0, 830_000, -1, 620_000_000, 2.4, now - 86_400),
                tor("a3", "Fedora Workstation Live 41", 0.07, 0, 0, 0, -1, 2_100_000_000, 0.0, now - 7_200),
                tor("a4", "Arch Linux 2026.12.01 x86_64", 1.0, 6, 0, 54_000, -1, 1_300_000_000, 1.1, now - 172_800),
            )))
            "session-get" -> JSONObject().put("version", "4.0.6 (demo)").put("download-dir", "/downloads").put("alt-speed-enabled", false)
                .put("speed-limit-down", 10_000).put("speed-limit-down-enabled", false).put("speed-limit-up", 2_000).put("speed-limit-up-enabled", false)
            "session-stats" -> JSONObject().put("activeTorrentCount", 3).put("pausedTorrentCount", 1).put("torrentCount", 4)
                .put("downloadSpeed", 6_100_000).put("uploadSpeed", 1_004_000)
            "free-space" -> JSONObject().put("size-bytes", 1_200_000_000_000L)
            else -> JSONObject()
        }
        return JSONObject().put("result", "success").put("arguments", args).toString()
    }

    private fun tor(h: String, name: String, pct: Double, st: Int, down: Long, up: Long, eta: Long, size: Long, ratio: Double, added: Long) =
        JSONObject().put("hashString", h.padEnd(40, '0')).put("name", name).put("percentDone", pct).put("status", st)
            .put("rateDownload", down).put("rateUpload", up).put("eta", eta).put("totalSize", size).put("uploadRatio", ratio)
            .put("errorString", "").put("addedDate", added).put("downloadDir", "/downloads").put("peersConnected", if (st == 0) 0 else 12)

    // ---------- Seerr ----------
    private fun mediaItem(id: Int, tv: Boolean, title: String, year: Int, status: Int? = null, vote: Double = 7.4) =
        JSONObject().put("id", id).put("mediaType", if (tv) "tv" else "movie").put(if (tv) "name" else "title", title)
            .put(if (tv) "firstAirDate" else "releaseDate", "$year-05-01").put("voteAverage", vote)
            .put("overview", "A made-up ${if (tv) "series" else "film"} used by the demo mode of ARRGH.")
            .apply { if (status != null) put("mediaInfo", JSONObject().put("status", status)) }

    private fun catalog() = listOf(
        mediaItem(900001, false, "The Long Voyage", 2025, 5, 8.1), mediaItem(900002, false, "Paper Lanterns", 2026, 3, 7.2),
        mediaItem(900003, false, "Glass Meridian", 2026, null, 7.9), mediaItem(900004, false, "Winter Signal", 2025, null, 6.8),
        mediaItem(900005, true, "Harbor Lights", 2023, 4, 8.4), mediaItem(900006, true, "Station Eleven Nine", 2026, 3, 7.7),
        mediaItem(900007, true, "The Salt Road", 2025, null, 7.5), mediaItem(900008, true, "Quiet Engines", 2024, null, 7.0),
    )

    private fun seerr(req: Request, path: String): String? {
        if (req.method != "GET") return "{}"
        fun list(l: List<JSONObject>) = JSONObject().put("results", JSONArray(l)).toString()
        return when {
            path == "/api/v1/status" -> JSONObject().put("version", "demo").toString()
            path == "/api/v1/request" -> {
                val rs = listOf(
                    JSONObject().put("id", 1).put("status", 1).put("type", "movie").put("title", "Glass Meridian")
                        .put("media", JSONObject().put("tmdbId", 900003).put("status", 1).put("mediaType", "movie")).put("requestedBy", JSONObject().put("displayName", "Alex")),
                    JSONObject().put("id", 2).put("status", 1).put("type", "tv").put("title", "The Salt Road")
                        .put("media", JSONObject().put("tmdbId", 900007).put("status", 1).put("mediaType", "tv")).put("requestedBy", JSONObject().put("displayName", "Sam")),
                )
                if (req.url.queryParameter("filter") == "pending" || req.url.queryParameter("filter") == null) list(rs) else "{\"results\":[]}"
            }
            path.startsWith("/api/v1/discover/") -> when (path.removePrefix("/api/v1/discover/")) {
                "movies", "movies/upcoming" -> list(catalog().filter { it.getString("mediaType") == "movie" })
                "tv", "tv/upcoming" -> list(catalog().filter { it.getString("mediaType") == "tv" })
                else -> list(catalog())
            }
            path == "/api/v1/search" -> {
                val q = (req.url.queryParameter("query") ?: "").lowercase()
                list(catalog().filter { (it.optString("title") + it.optString("name")).lowercase().contains(q) })
            }
            path.startsWith("/api/v1/movie/") || path.startsWith("/api/v1/tv/") -> {
                val tv = path.startsWith("/api/v1/tv/")
                val id = path.substringAfterLast('/').toIntOrNull()
                val m = catalog().firstOrNull { it.getInt("id") == id } ?: return null
                m.put("tagline", "Made up for the demo").put("genres", JSONArray().put(JSONObject().put("name", "Drama")).put(JSONObject().put("name", "Adventure")))
                    .put(if (tv) "numberOfSeasons" else "runtime", if (tv) 3 else 118).apply { if (tv) put("episodeRunTime", JSONArray().put(45)).put("networks", JSONArray().put(JSONObject().put("name", "Demo Network"))) }
                    .toString()
            }
            else -> null
        }
    }

    // ---------- Tautulli ----------
    private fun session(id: String, user: String, title: String, type: String, state: String, pct: Int, platform: String, player: String, decision: String, res: String, bw: Int) =
        JSONObject().put("session_id", id).put("friendly_name", user).put("full_title", title).put("media_type", type).put("state", state)
            .put("progress_percent", pct).put("platform", platform).put("player", player).put("transcode_decision", decision)
            .put("stream_video_full_resolution", res).put("bandwidth", bw).put("thumb", "").put("section_id", if (type == "movie") "1" else "2")

    // ---------- Prowlarr ----------
    private fun prowlarr(req: Request, path: String): String? {
        if (req.method != "GET") return "{}"
        fun hit(id: String, ix: Int, name: String, title: String, mb: Long, se: Int?, le: Int?, age: Int, proto: String, cat: String) =
            JSONObject().put("guid", "demo-$id").put("indexerId", ix).put("indexer", name).put("title", title).put("size", mb * 1_048_576)
                .put("age", age).put("protocol", proto).put("categories", JSONArray(listOf(JSONObject().put("name", cat))))
                .also { if (se != null) it.put("seeders", se); if (le != null) it.put("leechers", le) }
        return when {
            path == "/api/v1/system/status" -> JSONObject().put("appName", "Prowlarr").put("version", "demo").toString()
            path == "/api/v1/health" -> "[]"
            path == "/api/v1/indexer" -> JSONArray(listOf(
                JSONObject().put("id", 1).put("name", "Demo Tracker").put("enable", true).put("protocol", "torrent"),
                JSONObject().put("id", 2).put("name", "Demo Usenet").put("enable", true).put("protocol", "usenet"))).toString()
            path == "/api/v1/search" -> {
                val all = listOf(
                    hit("1", 1, "Demo Tracker", "Debian 12.5 netinst amd64", 630, 412, 8, 40, "torrent", "Linux ISO"),
                    hit("2", 1, "Demo Tracker", "Ubuntu 24.04 LTS Desktop amd64", 5900, 960, 21, 12, "torrent", "Linux ISO"),
                    hit("3", 1, "Demo Tracker", "Fedora Workstation 40 Live x86_64", 2100, 188, 4, 95, "torrent", "Linux ISO"),
                    hit("4", 1, "Demo Tracker", "Arch Linux 2025.01.01 x86_64", 1100, 301, 6, 20, "torrent", "Linux ISO"),
                    hit("5", 2, "Demo Usenet", "Linux Mint 22 Cinnamon 64-bit", 2800, null, null, 33, "usenet", "Linux ISO"),
                    hit("6", 2, "Demo Usenet", "Big Buck Bunny 2008 1080p Blender open movie", 880, null, null, 400, "usenet", "Open movie"),
                    hit("7", 1, "Demo Tracker", "Sintel 2010 1080p Blender open movie", 1400, 77, 2, 380, "torrent", "Open movie"))
                val words = (req.url.queryParameter("query") ?: "").lowercase().split(' ').filter { it.length > 1 }
                val ids = req.url.queryParameterValues("indexerIds").mapNotNull { it?.toIntOrNull() }
                val m = all.filter { h -> (ids.isEmpty() || h.getInt("indexerId") in ids) && (words.isEmpty() || words.any { h.getString("title").lowercase().contains(it) }) }
                JSONArray(m.ifEmpty { all.filter { ids.isEmpty() || it.getInt("indexerId") in ids } }).toString()
            }
            else -> null
        }
    }

    private fun tautulli(req: Request): String? {
        val cmd = req.url.queryParameter("cmd") ?: return null
        val now = System.currentTimeMillis() / 1000
        fun hist(user: String, id: Int, title: String, type: String, ago: Long, pct: Int, platform: String) =
            JSONObject().put("friendly_name", user).put("user_id", id).put("full_title", title).put("media_type", type).put("started", now - ago)
                .put("percent_complete", pct).put("platform", platform).put("watched_status", if (pct >= 90) 1.0 else 0.0).put("thumb", "").put("play_duration", 3_000)
        fun rows(vararg r: JSONObject) = JSONArray(r.toList())
        fun stat(id: String, vararg r: JSONObject) = JSONObject().put("stat_id", id).put("rows", rows(*r))
        fun row(title: String, plays: Int, users: Int = 1, key: String = "title") =
            JSONObject().put(key, title).put("title", title).put("total_plays", plays).put("users_watched", users).put("total_duration", plays * 3_000L)
                .put("thumb", "").put("rating_key", title.hashCode().toString()).put("section_id", "1").put("year", "2025")
        val data: Any = when (cmd) {
            "get_tautulli_info" -> JSONObject().put("tautulli_version", "demo")
            "get_activity" -> JSONObject().put("stream_count", 2).put("stream_count_transcode", 1).put("total_bandwidth", 8_200)
                .put("sessions", rows(session("s1", "Alex", "The Long Voyage", "movie", "playing", 38, "Android", "Pixel", "direct play", "1080", 6_000),
                    session("s2", "Sam", "Harbor Lights - Low Tide", "episode", "paused", 71, "Chrome", "Web", "transcode", "720", 2_200)))
            "get_history" -> JSONObject().put("recordsFiltered", 4).put("recordsTotal", 4).put("data", rows(
                hist("Alex", 1, "The Long Voyage", "movie", 600, 38, "Android"), hist("Sam", 2, "Harbor Lights - Low Tide", "episode", 4_000, 71, "Chrome"),
                hist("Alex", 1, "Blue Harbor", "movie", 90_000, 100, "Android"), hist("Jo", 3, "The Cartographers - Pilot", "episode", 180_000, 96, "Roku")))
            "get_users_table" -> JSONObject().put("data", rows(
                JSONObject().put("user_id", 1).put("friendly_name", "Alex").put("plays", 42).put("duration", 126_000).put("last_seen", now - 600).put("last_played", "The Long Voyage").put("platform", "Android").put("is_active", 1),
                JSONObject().put("user_id", 2).put("friendly_name", "Sam").put("plays", 27).put("duration", 80_000).put("last_seen", now - 4_000).put("last_played", "Harbor Lights").put("platform", "Chrome").put("is_active", 1),
                JSONObject().put("user_id", 3).put("friendly_name", "Jo").put("plays", 9).put("duration", 25_000).put("last_seen", now - 180_000).put("last_played", "The Cartographers").put("platform", "Roku").put("is_active", 0)))
            "get_user_watch_time_stats" -> JSONArray(listOf(1, 7, 30, 0).map { d -> JSONObject().put("query_days", d).put("total_plays", if (d == 0) 42 else d.coerceAtMost(9)).put("total_time", if (d == 0) 126_000 else d * 2_000L) })
            "get_home_stats" -> JSONArray(listOf(
                stat("top_movies", row("The Long Voyage", 14), row("Blue Harbor", 9), row("Northern Lights Club", 5)),
                stat("top_tv", row("Harbor Lights", 22), row("The Cartographers", 11), row("Station Eleven Nine", 6)),
                stat("top_users", row("Alex", 42, key = "friendly_name"), row("Sam", 27, key = "friendly_name"), row("Jo", 9, key = "friendly_name")),
                stat("top_platforms", row("Android", 40, key = "platform"), row("Chrome", 25, key = "platform"), row("Roku", 12, key = "platform")),
                stat("popular_movies", row("The Long Voyage", 14, 3), row("Blue Harbor", 9, 2)),
                stat("popular_tv", row("Harbor Lights", 22, 3), row("The Cartographers", 11, 2)),
            ))
            "get_plays_by_date" -> {
                val days = (13 downTo 0).map { java.time.LocalDate.now().minusDays(it.toLong()).toString() }
                JSONObject().put("categories", JSONArray(days))
                    .put("series", JSONArray(listOf(JSONObject().put("name", "TV").put("data", JSONArray(days.indices.map { (it * 3) % 5 + 1 })),
                        JSONObject().put("name", "Movies").put("data", JSONArray(days.indices.map { (it * 2) % 4 })))))
            }
            "get_libraries" -> JSONArray(listOf(
                JSONObject().put("section_name", "Movies").put("section_type", "movie").put("count", 6).put("section_id", "1"),
                JSONObject().put("section_name", "TV Shows").put("section_type", "show").put("count", 3).put("section_id", "2")))
            "get_recently_added" -> JSONObject().put("recently_added", rows(
                JSONObject().put("media_type", "movie").put("title", "Blue Harbor").put("year", "2024").put("rating_key", "m1").put("added_at", now - 3_600).put("section_id", "1").put("library_name", "Movies").put("thumb", "").put("art", ""),
                JSONObject().put("media_type", "episode").put("grandparent_title", "Harbor Lights").put("parent_media_index", "3").put("media_index", "6").put("title", "Low Tide")
                    .put("rating_key", "e1").put("added_at", now - 20_000).put("section_id", "2").put("library_name", "TV Shows").put("thumb", "").put("art", "")))
            "terminate_session" -> JSONObject()
            else -> return null // pms_image_proxy e altri: nessuna immagine
        }
        return JSONObject().put("response", JSONObject().put("result", "success").put("data", data)).toString()
    }

    // ---------- Sonarr / Radarr ----------
    private fun arr(req: Request, path: String, radarr: Boolean): String? {
        if (req.method != "GET") return "{}" // scritture: accettate e ignorate
        val today = LocalDate.now()
        return when {
            path == "/api/v3/system/status" -> JSONObject().put("appName", if (radarr) "Radarr" else "Sonarr").put("version", "demo").toString()
            path == "/api/v3/health" -> "[]"
            path == "/api/v3/diskspace" -> """[{"path":"/media","label":"media","freeSpace":1200000000000,"totalSpace":4000000000000}]"""
            path == "/api/v3/rootfolder" -> """[{"path":"/media/${if (radarr) "movies" else "shows"}","freeSpace":1200000000000}]"""
            path == "/api/v3/qualityprofile" -> """[{"id":1,"name":"HD-1080p"},{"id":2,"name":"Ultra-HD"}]"""
            path == "/api/v3/queue" -> queue(radarr)
            path == "/api/v3/history" -> history(radarr, today)
            path == "/api/v3/calendar" -> calendar(radarr, today)
            radarr && path == "/api/v3/movie" -> JSONArray(movies(today)).toString()
            radarr && path == "/api/v3/movie/lookup" -> "[]"
            radarr && path.startsWith("/api/v3/movie/") -> movies(today).firstOrNull { path.endsWith("/${it.getInt("id")}") }?.toString()
            !radarr && path == "/api/v3/series" -> JSONArray(series()).toString()
            !radarr && path.startsWith("/api/v3/series/") && path != "/api/v3/series/lookup" -> series().firstOrNull { path.endsWith("/${it.getInt("id")}") }?.toString()
            !radarr && path == "/api/v3/series/lookup" -> "[]"
            !radarr && path == "/api/v3/episode" -> episodes(req.url.queryParameter("seasonNumber")?.toIntOrNull() ?: 1, today)
            path == "/api/v3/release" -> "[]"
            else -> null
        }
    }

    private fun movie(id: Int, title: String, year: Int, file: Boolean, today: LocalDate, daysToRelease: Long = -30, monitored: Boolean = true) =
        JSONObject().put("id", id).put("title", title).put("year", year).put("monitored", monitored).put("hasFile", file)
            .put("overview", "A made-up film used by the demo mode of ARRGH. Nothing here is real.")
            .put("sizeOnDisk", if (file) 8_400_000_000L else 0L).put("status", "released").put("tmdbId", 0)
            .put("digitalRelease", today.plusDays(daysToRelease).toString() + "T00:00:00Z")
            .put("inCinemas", today.plusDays(daysToRelease - 60).toString() + "T00:00:00Z")
            .put("images", JSONArray())

    private fun movies(t: LocalDate) = listOf(
        movie(1, "The Long Voyage", 2025, true, t), movie(2, "Blue Harbor", 2024, true, t, -200), movie(3, "Paper Lanterns", 2026, false, t, 6),
        movie(4, "Northern Lights Club", 2023, true, t, -400), movie(5, "Midnight Ferry", 2026, false, t, 12), movie(6, "The Quiet Orchard", 2022, true, t, -700, false),
    )

    private fun season(n: Int, have: Int, total: Int) = JSONObject().put("seasonNumber", n).put("monitored", true)
        .put("statistics", JSONObject().put("episodeFileCount", have).put("totalEpisodeCount", total))

    private fun show(id: Int, title: String, year: Int, seasons: List<JSONObject>, status: String): JSONObject {
        val have = seasons.sumOf { it.getJSONObject("statistics").getInt("episodeFileCount") }
        val total = seasons.sumOf { it.getJSONObject("statistics").getInt("totalEpisodeCount") }
        return JSONObject().put("id", id).put("title", title).put("year", year).put("monitored", true).put("status", status).put("tvdbId", 0)
            .put("overview", "A made-up series used by the demo mode of ARRGH.").put("seasons", JSONArray(seasons)).put("images", JSONArray())
            .put("statistics", JSONObject().put("episodeFileCount", have).put("episodeCount", total).put("sizeOnDisk", have * 1_200_000_000L))
    }

    private fun series() = listOf(
        show(1, "Harbor Lights", 2023, listOf(season(1, 8, 8), season(2, 8, 8), season(3, 5, 8)), "continuing"),
        show(2, "The Cartographers", 2021, listOf(season(1, 10, 10), season(2, 10, 10)), "ended"),
        show(3, "Station Eleven Nine", 2026, listOf(season(1, 3, 10)), "continuing"),
    )

    private fun episodes(season: Int, t: LocalDate): String = JSONArray().also { a ->
        for (n in 1..8) a.put(JSONObject().put("id", season * 100 + n).put("episodeNumber", n).put("title", "Episode $n")
            .put("airDate", t.minusDays((8 - n) * 7L + 14).toString()).put("hasFile", n <= 5).put("monitored", true))
    }.toString()

    private fun queue(radarr: Boolean): String {
        val rec = JSONObject().put("id", 1).put("status", "downloading").put("trackedDownloadStatus", "ok").put("size", 8_400_000_000.0)
            .put("sizeleft", 3_100_000_000.0).put("timeleft", "00:23:10").put("errorMessage", "")
        if (radarr) rec.put("title", "Paper.Lanterns.2026.1080p").put("movie", JSONObject().put("title", "Paper Lanterns"))
        else rec.put("title", "Harbor.Lights.S03E06.1080p").put("series", JSONObject().put("title", "Harbor Lights"))
        return JSONObject().put("records", JSONArray().put(rec)).toString()
    }

    private fun history(radarr: Boolean, t: LocalDate): String {
        val recs = JSONArray()
        if (radarr) movies(t).filter { it.getBoolean("hasFile") }.take(3).forEachIndexed { i, m ->
            recs.put(JSONObject().put("date", t.minusDays(i.toLong()).toString() + "T08:00:00Z").put("movie", m))
        } else series().take(2).forEachIndexed { i, s ->
            recs.put(JSONObject().put("date", t.minusDays(i.toLong()).toString() + "T20:00:00Z").put("series", s)
                .put("episode", JSONObject().put("seasonNumber", 1).put("episodeNumber", i + 1)))
        }
        return JSONObject().put("records", recs).toString()
    }

    private fun calendar(radarr: Boolean, t: LocalDate): String {
        val a = JSONArray()
        if (radarr) movies(t).filter { !it.getBoolean("hasFile") }.forEach { a.put(it) }
        else a.put(JSONObject().put("seasonNumber", 3).put("episodeNumber", 7).put("title", "Low Tide").put("airDate", t.plusDays(2).toString())
            .put("hasFile", false).put("monitored", true).put("series", series()[0]))
            .put(JSONObject().put("seasonNumber", 1).put("episodeNumber", 4).put("title", "Signal").put("airDate", t.plusDays(5).toString())
                .put("hasFile", false).put("monitored", true).put("series", series()[2]))
        return a.toString()
    }
}
