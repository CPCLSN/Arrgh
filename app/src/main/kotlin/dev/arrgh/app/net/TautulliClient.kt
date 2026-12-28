package dev.arrgh.app.net

import dev.arrgh.app.tr
import dev.arrgh.app.R
import dev.arrgh.app.data.Profile
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class PlexSession(
    val id: String, val user: String, val title: String, val type: String, val state: String, val progress: Int,
    val platform: String, val player: String, val decision: String, val resolution: String, val bandwidthKbps: Int, val thumb: String,
    /** Locandina verticale: per un episodio quella della serie (thumb e' il fotogramma orizzontale dell'episodio). */
    val poster: String = thumb,
    /** Libreria di Plex da cui arriva (section_id di Tautulli), per i filtri delle librerie. */
    val sectionId: String = "",
)
/** Elemento aggiunto di recente a Plex. [art] = fondale orizzontale; [addedAt] in secondi. */
data class PlexAdded(val key: String, val title: String, val subtitle: String, val poster: String, val art: String, val addedAt: Long,
                     val sectionId: String, val library: String, val isSeries: Boolean)
data class Activity(val streams: Int, val transcodes: Int, val bandwidthKbps: Int, val sessions: List<PlexSession>)
data class HistoryItem(val user: String, val title: String, val type: String, val epochSec: Long, val percent: Int, val platform: String, val watched: Boolean, val thumb: String,
                       val userId: Int = 0, val playedSec: Long = 0)
/** Filtri della cronologia. mediaType: movie / episode / track. after: data yyyy-MM-dd. */
data class HistoryFilter(val userId: Int? = null, val mediaType: String? = null, val search: String = "", val after: String? = null)
data class HistoryPage(val items: List<HistoryItem>, val filtered: Int, val total: Int)
/** Utente di Plex come lo vede Tautulli. Email e indirizzi IP non vengono letti. */
data class TautUser(val id: Int, val name: String, val plays: Int, val durationSec: Long, val lastSeen: Long, val lastPlayed: String, val platform: String, val active: Boolean)
data class WatchStat(val days: Int, val plays: Int, val seconds: Long)
data class HomeRow(val title: String, val plays: Int, val seconds: Long, val thumb: String)
data class HomeStats(val topMovies: List<HomeRow>, val topTv: List<HomeRow>, val topUsers: List<HomeRow>, val topPlatforms: List<HomeRow>)
data class PlaysByDate(val days: List<String>, val tv: List<Int>, val movies: List<Int>, val music: List<Int>)
data class LibraryInfo(val name: String, val type: String, val count: Int, val sectionId: String = "")

/** Client di Tautulli. La chiave viaggia solo nell'header X-Api-Key (aggiunto da Http.client), mai nell'URL. */
/** Titolo tra i piu' visti: [users] persone diverse, [plays] visioni nel periodo. */
data class PlexPopular(val ratingKey: String, val title: String, val year: String, val isSeries: Boolean, val plays: Int, val users: Int,
                       val thumb: String, val sectionId: String)

class TautulliClient(private val p: Profile, private val http: OkHttpClient = Http.client(p)) {
    val profileId get() = p.id

    private fun api(cmd: String, params: Map<String, String> = emptyMap()): JSONObject {
        val url = p.baseUrl.toHttpUrl().newBuilder().addPathSegment("api").addPathSegment("v2").addQueryParameter("cmd", cmd)
            .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        http.newCall(Request.Builder().url(url).get().build()).execute().use { r ->
            val res = JSONObject(Http.check(r).body!!.string()).getJSONObject("response")
            // Tautulli risponde 200 anche in caso di errore (chiave errata, comando non valido)
            if (res.optString("result") != "success") throw ApiException("Tautulli: " + res.optString("message").ifBlank { "errore" })
            return res
        }
    }

    /** Es. "Tautulli v2.19.2". */
    fun status() = "Tautulli " + api("get_tautulli_info").getJSONObject("data").optString("tautulli_version")

    fun activity(): Activity {
        val d = api("get_activity").getJSONObject("data")
        val a = d.optJSONArray("sessions")
        val sessions = List(a?.length() ?: 0) {
            val s = a!!.getJSONObject(it)
            PlexSession(s.optString("session_id"), s.optString("friendly_name", s.optString("user")),
                s.optString("full_title", s.optString("title")), s.optString("media_type"), s.optString("state"),
                s.optInt("progress_percent"), s.optString("platform"), s.optString("player"), s.optString("transcode_decision"),
                s.optString("stream_video_full_resolution", s.optString("video_full_resolution")), s.optInt("bandwidth"), s.optString("thumb"),
                sessionPoster(s), s.optString("section_id"))
        }
        return Activity(d.optInt("stream_count"), d.optInt("stream_count_transcode"), d.optInt("total_bandwidth"), sessions)
    }

    fun history(length: Int = 30): List<HistoryItem> = historyPage(HistoryFilter(), 0, length).items

    /** Cronologia con filtri e paginazione (start = indice del primo elemento). */
    fun historyPage(f: HistoryFilter = HistoryFilter(), start: Int = 0, length: Int = 30): HistoryPage {
        val params = buildMap {
            put("start", start.toString()); put("length", length.toString())
            f.userId?.let { put("user_id", it.toString()) }
            f.mediaType?.let { put("media_type", it) }
            if (f.search.isNotBlank()) put("search", f.search.trim())
            f.after?.let { put("after", it) }
        }
        val d = api("get_history", params).getJSONObject("data")
        val a = d.getJSONArray("data")
        return HistoryPage(parseHistory(a), d.optInt("recordsFiltered"), d.optInt("recordsTotal"))
    }

    fun users(): List<TautUser> {
        val a = api("get_users_table", mapOf("length" to "200", "order_column" to "last_seen", "order_dir" to "desc")).getJSONObject("data").getJSONArray("data")
        return List(a.length()) {
            val u = a.getJSONObject(it)
            TautUser(u.optInt("user_id"), u.optString("friendly_name"), u.optInt("plays"), u.optLong("duration"), u.optLong("last_seen"),
                u.optString("last_played"), u.optString("platform"), u.optInt("is_active") == 1)
        }
    }

    /** Tempo guardato da un utente su 1, 7, 30 giorni e in totale (days = 0). */
    fun userWatchTime(userId: Int): List<WatchStat> {
        val a = api("get_user_watch_time_stats", mapOf("user_id" to userId.toString())).getJSONArray("data")
        return List(a.length()) { WatchStat(a.getJSONObject(it).optInt("query_days"), a.getJSONObject(it).optInt("total_plays"), a.getJSONObject(it).optLong("total_time")) }
    }

    fun homeStats(days: Int): HomeStats {
        val a = api("get_home_stats", mapOf("time_range" to days.toString(), "stats_count" to "5")).getJSONArray("data")
        fun rows(id: String, titleKey: String): List<HomeRow> {
            for (i in 0 until a.length()) {
                val s = a.getJSONObject(i)
                if (s.optString("stat_id") == id) {
                    val r = s.optJSONArray("rows") ?: return emptyList()
                    return List(r.length()) { j ->
                        val o = r.getJSONObject(j)
                        HomeRow(o.optString(titleKey).ifBlank { o.optString("title") }, o.optInt("total_plays"), o.optLong("total_duration"), o.optString("thumb"))
                    }
                }
            }
            return emptyList()
        }
        return HomeStats(rows("top_movies", "title"), rows("top_tv", "title"), rows("top_users", "friendly_name"), rows("top_platforms", "platform"))
    }

    fun playsByDate(days: Int): PlaysByDate {
        val d = api("get_plays_by_date", mapOf("time_range" to days.toString())).getJSONObject("data")
        val cats = d.getJSONArray("categories")
        val series = d.getJSONArray("series")
        fun s(name: String): List<Int> {
            for (i in 0 until series.length()) {
                val o = series.getJSONObject(i)
                if (o.optString("name").equals(name, true)) { val v = o.getJSONArray("data"); return List(v.length()) { v.optInt(it) } }
            }
            return List(cats.length()) { 0 }
        }
        return PlaysByDate(List(cats.length()) { cats.getString(it) }, s("TV"), s("Movies"), s("Music"))
    }

    private fun parseHistory(a: org.json.JSONArray) = List(a.length()) {
        val h = a.getJSONObject(it)
        HistoryItem(h.optString("friendly_name"), h.optString("full_title"), h.optString("media_type"), h.optLong("started"),
            h.optInt("percent_complete"), h.optString("platform"), h.optDouble("watched_status") >= 1.0, h.optString("thumb"),
            h.optInt("user_id"), h.optLong("play_duration"))
    }

    fun libraries(): List<LibraryInfo> {
        val a = api("get_libraries").getJSONArray("data")
        return List(a.length()) { val o = a.getJSONObject(it); LibraryInfo(o.optString("section_name"), o.optString("section_type"), o.optInt("count"), o.optString("section_id")) }
    }

    /** I piu' visti su Plex (Tautulli, statistiche della home): film e serie insieme, prima per numero di persone poi per visioni. */
    fun popular(days: Int = 30, count: Int = 10): List<PlexPopular> =
        parsePopular(api("get_home_stats", mapOf("time_range" to "$days", "stats_count" to "$count")).getJSONArray("data"))

    internal fun parsePopular(a: org.json.JSONArray): List<PlexPopular> =
        List(a.length()) { a.getJSONObject(it) }.filter { it.optString("stat_id") == "popular_movies" || it.optString("stat_id") == "popular_tv" }.flatMap { s ->
            val tv = s.optString("stat_id") == "popular_tv"
            val rows = s.optJSONArray("rows") ?: org.json.JSONArray()
            List(rows.length()) { rows.getJSONObject(it) }.map { o ->
                PlexPopular(o.optString(if (tv) "grandparent_rating_key" else "rating_key").ifBlank { o.optString("rating_key") }, o.optString("title"),
                    o.optString("year"), tv, o.optInt("total_plays"), o.optInt("users_watched"),
                    (if (tv) o.optString("grandparent_thumb") else "").ifBlank { o.optString("thumb") }, o.optString("section_id"))
            }
        }.filter { it.title.isNotBlank() }.sortedWith(compareByDescending<PlexPopular> { it.users }.thenByDescending { it.plays })

    /** Ultimi elementi aggiunti a Plex (film, episodi, stagioni; i brani musicali si filtrano per libreria). */
    fun recentlyAdded(count: Int = 30): List<PlexAdded> = parseRecent(api("get_recently_added", mapOf("count" to count.toString())).getJSONObject("data"))

    internal fun parseRecent(d: JSONObject): List<PlexAdded> {
        val a = d.optJSONArray("recently_added") ?: return emptyList()
        return List(a.length()) { a.getJSONObject(it) }.mapNotNull { o ->
            val type = o.optString("media_type")
            val (title, sub, poster, series) = when (type) {
                "movie" -> Quad(o.optString("title"), o.optString("year"), o.optString("thumb"), false)
                "episode" -> Quad(o.optString("grandparent_title"), "${o.optString("parent_media_index")}x${o.optString("media_index").padStart(2, '0')} · ${o.optString("title")}",
                    o.optString("grandparent_thumb").ifBlank { o.optString("parent_thumb") }, true)
                "season" -> Quad(o.optString("parent_title"), o.optString("title"), o.optString("thumb").ifBlank { o.optString("parent_thumb") }, true)
                "show" -> Quad(o.optString("title"), tr(R.string.t_nuova_serie_438d), o.optString("thumb"), true)
                "album", "artist", "track" -> Quad(o.optString("parent_title").ifBlank { o.optString("title") }, o.optString("title"), o.optString("thumb"), false)
                else -> return@mapNotNull null
            }
            if (title.isBlank()) null else PlexAdded(o.optString("rating_key"), title, sub, poster, o.optString("art"), o.optLong("added_at"),
                o.optString("section_id"), o.optString("library_name"), series)
        }
    }
    private data class Quad(val a: String, val b: String, val c: String, val d: Boolean)

    /** Interrompe una riproduzione (l'utente vede il messaggio, se presente). */
    fun terminate(sessionId: String, message: String) {
        api("terminate_session", buildMap { put("session_id", sessionId); if (message.isNotBlank()) put("message", message) })
    }

    internal fun sessionPoster(s: JSONObject): String = when (s.optString("media_type")) {
        "episode" -> s.optString("grandparent_thumb").ifBlank { s.optString("parent_thumb") }
        "track" -> s.optString("parent_thumb")
        else -> ""
    }.ifBlank { s.optString("thumb") }

    /** URL dell'immagine tramite il proxy di Tautulli: da caricare con il client autenticato. */
    fun imageUrl(thumb: String, width: Int = 120): String? =
        if (thumb.isBlank()) null else p.baseUrl.toHttpUrl().newBuilder().addPathSegment("api").addPathSegment("v2")
            .addQueryParameter("cmd", "pms_image_proxy").addQueryParameter("img", thumb).addQueryParameter("width", width.toString()).build().toString()
}
