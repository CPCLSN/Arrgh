package dev.arrgh.app.net

import dev.arrgh.app.data.Profile
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject

data class IndexerInfo(val id: Int, val name: String, val enabled: Boolean, val protocol: String)
data class IndexerHit(val guid: String, val indexerId: Int, val indexer: String, val title: String, val size: Long, val seeders: Int?, val leechers: Int?,
                      val ageDays: Int, val protocol: String, val categories: List<String>)

/** Prowlarr (API v1): ricerca sugli indexer e invio al client di download. */
class ProwlarrClient(private val p: Profile, http: OkHttpClient = Http.client(p)) {
    private val arr = ArrClient(p, http)

    fun status(): String { val o = JSONObject(arr.get("/api/v1/system/status")); return "Prowlarr ${o.optString("version")}".trim() }
    fun health(): List<HealthIssue> = arr.parseHealth(arr.get("/api/v1/health"))

    fun indexers(): List<IndexerInfo> {
        val a = JSONArray(arr.get("/api/v1/indexer"))
        return List(a.length()) { a.getJSONObject(it) }.map { IndexerInfo(it.getInt("id"), it.optString("name"), it.optBoolean("enable"), it.optString("protocol")) }
    }

    /** [indexerIds] vuoto = tutti gli indexer attivi; altrimenti solo quelli (piu' veloce). */
    fun search(query: String, indexerIds: List<Int> = emptyList()): List<IndexerHit> {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        return parseHits(arr.get("/api/v1/search?query=$q&type=search&limit=100" + indexerIds.joinToString("") { "&indexerIds=$it" }))
    }

    /** Manda la release al client di download configurato in Prowlarr. */
    fun grab(h: IndexerHit) { arr.send("POST", "/api/v1/search", JSONObject().put("guid", h.guid).put("indexerId", h.indexerId).toString()) }

    internal fun parseHits(s: String): List<IndexerHit> {
        val a = JSONArray(s)
        return List(a.length()) { a.getJSONObject(it) }.map { o ->
            val cats = o.optJSONArray("categories")
            IndexerHit(o.optString("guid"), o.optInt("indexerId"), o.optString("indexer"), o.optString("title"), o.optLong("size"),
                if (o.has("seeders")) o.optInt("seeders") else null, if (o.has("leechers")) o.optInt("leechers") else null,
                o.optInt("age"), o.optString("protocol"),
                if (cats == null) emptyList() else List(cats.length()) { cats.getJSONObject(it).optString("name") }.filter { it.isNotBlank() })
        }.sortedWith(compareByDescending<IndexerHit> { it.seeders ?: -1 }.thenByDescending { it.size })
    }
}

/** Richiesta Seerr/Overseerr: stato 1 in attesa, 2 approvata, 3 rifiutata; `mediaStatus` 5 = disponibile, 4 = in parte, 3 = in elaborazione. */
data class SeerrRequest(val id: Int, val title: String, val isSeries: Boolean, val status: Int, val mediaStatus: Int, val requestedBy: String, val tmdbId: Int)
data class SeerrResult(val tmdbId: Int, val title: String, val year: String, val isSeries: Boolean, val mediaStatus: Int, val poster: String?,
                       val backdrop: String? = null, val vote: Double = 0.0, val overview: String = "")
/** Scheda di un titolo (in italiano): trama, generi, durata o stagioni, stato aggiornato. */
data class SeerrDetail(val title: String, val overview: String, val tagline: String, val genres: List<String>, val runtimeMin: Int, val seasons: Int,
                       val date: String, val network: String, val mediaStatus: Int, val originalTitle: String = "")

/** Seerr (API v1): elenco richieste con approvazione/rifiuto e nuove richieste da ricerca. Serve una chiave API di amministratore. */
class SeerrClient(private val p: Profile, http: OkHttpClient = Http.client(p)) {
    private val arr = ArrClient(p, http)

    fun status(): String { val o = JSONObject(arr.get("/api/v1/status")); return "Seerr ${o.optString("version")}".trim() }

    fun requests(filter: String = "pending"): List<SeerrRequest> {
        val o = JSONObject(arr.get("/api/v1/request?take=50&skip=0&filter=$filter&sort=added"))
        val r = o.optJSONArray("results") ?: JSONArray()
        return List(r.length()) { r.getJSONObject(it) }.map { q ->
            val m = q.optJSONObject("media")
            val tmdb = m?.optInt("tmdbId") ?: 0
            SeerrRequest(q.getInt("id"), q.optString("title", "").ifBlank { "TMDB $tmdb" }, q.optString("type") == "tv" || m?.optString("mediaType") == "tv",
                q.optInt("status"), m?.optInt("status") ?: 1, q.optJSONObject("requestedBy")?.let { u -> u.optString("displayName").ifBlank { u.optString("username") } }.orEmpty(), tmdb)
        }
    }
    fun approve(id: Int) { arr.send("POST", "/api/v1/request/$id/approve") }
    fun decline(id: Int) { arr.send("POST", "/api/v1/request/$id/decline") }

    fun search(query: String): List<SeerrResult> {
        val q = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        return parseResults(arr.get("/api/v1/search?query=$q&page=1"))
    }

    /** Liste di Seerr (le stesse della sua pagina Scopri): "trending", "movies", "tv", "movies/upcoming", "tv/upcoming". */
    fun discover(path: String): List<SeerrResult> = parseResults(arr.get("/api/v1/discover/$path?page=1"))

    /** Dettaglio in italiano (le liste arrivano nella lingua impostata in Seerr). */
    fun details(r: SeerrResult): SeerrDetail = parseDetail(JSONObject(arr.get("/api/v1/${if (r.isSeries) "tv" else "movie"}/${r.tmdbId}?language=it")), r.isSeries)

    internal fun parseResults(s: String): List<SeerrResult> {
        val r = JSONObject(s).optJSONArray("results") ?: JSONArray()
        return List(r.length()) { r.getJSONObject(it) }.filter { it.optString("mediaType") == "movie" || it.optString("mediaType") == "tv" }.map { o ->
            val tv = o.optString("mediaType") == "tv"
            SeerrResult(o.getInt("id"), o.optString(if (tv) "name" else "title"), o.optString(if (tv) "firstAirDate" else "releaseDate").take(4), tv,
                o.optJSONObject("mediaInfo")?.optInt("status") ?: 1, o.optString("posterPath").ifBlank { null }?.let { "https://image.tmdb.org/t/p/w342$it" },
                o.optString("backdropPath").ifBlank { null }?.let { "https://image.tmdb.org/t/p/w780$it" }, o.optDouble("voteAverage").takeIf { !it.isNaN() } ?: 0.0,
                o.optString("overview"))
        }.distinctBy { "${it.isSeries}${it.tmdbId}" }
    }

    internal fun parseDetail(o: JSONObject, tv: Boolean): SeerrDetail {
        val g = o.optJSONArray("genres") ?: JSONArray()
        val rt = if (tv) o.optJSONArray("episodeRunTime")?.optInt(0) ?: 0 else o.optInt("runtime")
        return SeerrDetail(o.optString(if (tv) "name" else "title"), o.optString("overview"), o.optString("tagline"),
            List(g.length()) { g.getJSONObject(it).optString("name") }.filter { it.isNotBlank() }, rt, o.optInt("numberOfSeasons"),
            o.optString(if (tv) "firstAirDate" else "releaseDate"), o.optJSONArray("networks")?.optJSONObject(0)?.optString("name").orEmpty(),
            o.optJSONObject("mediaInfo")?.optInt("status") ?: 1, o.optString(if (tv) "originalName" else "originalTitle"))
    }

    /** Nuova richiesta; per le serie chiede tutte le stagioni. */
    fun request(r: SeerrResult) {
        val b = JSONObject().put("mediaType", if (r.isSeries) "tv" else "movie").put("mediaId", r.tmdbId)
        if (r.isSeries) b.put("seasons", "all")
        arr.send("POST", "/api/v1/request", b.toString())
    }
}
