package dev.arrgh.app.net

import dev.arrgh.app.R
import dev.arrgh.app.tr

import dev.arrgh.app.data.Profile
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/** Film di Radarr. `raw` e' l'oggetto JSON originale: per aggiungere o modificare si rimanda quello, senza indovinare lo schema. */
data class Movie(
    val id: Int, val title: String, val year: Int, val overview: String, val poster: String?, val posterLocal: Boolean,
    val monitored: Boolean, val hasFile: Boolean, val sizeOnDisk: Long, val status: String, val tmdbId: Int, val raw: JSONObject,
) { val inLibrary get() = id > 0 }

class RadarrClient(private val p: Profile, http: OkHttpClient = Http.client(p)) {
    val arr = ArrClient(p, http)

    /** Riconoscimento del nome di un release da parte di Radarr: il film se e' gia' in libreria o noto, altrimenti null. */
    fun parseTitle(name: String): Movie? =
        JSONObject(arr.get("/api/v3/parse?title=" + URLEncoder.encode(name, "UTF-8"))).optJSONObject("movie")?.let { parseMovie(it) }

    fun movies(): List<Movie> = parseMovies(arr.get("/api/v3/movie"))
    fun lookup(term: String): List<Movie> =
        parseMovies(arr.get("/api/v3/movie/lookup?term=" + URLEncoder.encode(term, "UTF-8")))

    /** Aggiunge un film: si rimanda l'oggetto del lookup con solo i campi scelti dall'utente. */
    fun add(m: Movie, qualityProfileId: Int, rootFolderPath: String, monitored: Boolean, searchNow: Boolean): Movie {
        val body = JSONObject(m.raw.toString())
            .put("qualityProfileId", qualityProfileId).put("rootFolderPath", rootFolderPath).put("monitored", monitored)
            .put("addOptions", JSONObject().put("searchForMovie", searchNow))
        return parseMovie(JSONObject(arr.send("POST", "/api/v3/movie", body.toString())))
    }

    fun setMonitored(id: Int, on: Boolean) {
        val o = JSONObject(arr.get("/api/v3/movie/$id")).put("monitored", on)
        arr.send("PUT", "/api/v3/movie/$id", o.toString())
    }

    fun search(id: Int) { arr.command(JSONObject().put("name", "MoviesSearch").put("movieIds", JSONArray(listOf(id)))) }

    /** Monitoraggio su piu' film con l'editor in blocco di Radarr. */
    fun setMonitoredBulk(ids: List<Int>, on: Boolean) {
        arr.send("PUT", "/api/v3/movie/editor", JSONObject().put("movieIds", JSONArray(ids)).put("monitored", on).toString())
    }
    fun searchBulk(ids: List<Int>) { arr.command(JSONObject().put("name", "MoviesSearch").put("movieIds", JSONArray(ids))) }

    fun delete(id: Int, deleteFiles: Boolean, addExclusion: Boolean = false) {
        arr.send("DELETE", "/api/v3/movie/$id?deleteFiles=$deleteFiles&addImportExclusion=$addExclusion")
    }

    fun queue() = arr.queue("includeMovie")
    fun releases(movieId: Int) = arr.releases("movieId=$movieId")

    /** Uscite di film (cinema, digitale, fisico) tra due date yyyy-MM-dd. */
    fun calendar(start: String, end: String): List<CalendarEntry> {
        val a = JSONArray(arr.get("/api/v3/calendar?start=$start&end=$end"))
        val out = mutableListOf<CalendarEntry>()
        for (i in 0 until a.length()) {
            val m = a.getJSONObject(i)
            for ((key, label) in listOf("inCinemas" to tr(R.string.x_al_cinema), "digitalRelease" to tr(R.string.x_digitale), "physicalRelease" to tr(R.string.x_fisico))) {
                val d = m.optString(key).take(10)
                if (d.length == 10 && d >= start && d <= end) {
                    val mv = runCatching { parseMovie(m) }.getOrNull()
                    out.add(CalendarEntry(d, "${m.optString("title")} (${m.optInt("year")})", label, false, m.optBoolean("hasFile"), m.optBoolean("monitored", true),
                        poster = mv?.poster, posterLocal = mv?.posterLocal ?: false))
                }
            }
        }
        return out
    }

    /** Ultimi film importati. */
    fun recentImports(n: Int = 12): List<RecentImport> = parseRecent(arr.get("/api/v3/history?page=1&pageSize=30&sortKey=date&sortDirection=descending&eventType=3&includeMovie=true"), n)

    internal fun parseRecent(body: String, n: Int): List<RecentImport> {
        val recs = JSONObject(body).optJSONArray("records") ?: JSONArray()
        return List(recs.length()) { recs.getJSONObject(it) }.mapNotNull { r ->
            val mo = r.optJSONObject("movie") ?: return@mapNotNull null
            val m = parseMovie(mo)
            val (fa, faLocal) = fanartOf(p.baseUrl, mo)
            RecentImport("m${m.id}", m.title, if (m.year > 0) "${m.year}" else "", m.poster, m.posterLocal, isoMillis(r.optString("date")), false, fa, faLocal)
        }.distinctBy { it.key }.take(n)
    }

    internal fun parseMovies(s: String): List<Movie> { val a = JSONArray(s); return List(a.length()) { parseMovie(a.getJSONObject(it)) } }

    internal fun parseMovie(o: JSONObject): Movie {
        var url: String? = null; var local = false
        val imgs = o.optJSONArray("images")
        if (imgs != null) for (i in 0 until imgs.length()) {
            val im = imgs.getJSONObject(i)
            if (im.optString("coverType") == "poster") {
                val loc = im.optString("url"); val rem = im.optString("remoteUrl")
                if (o.optInt("id") > 0 && loc.startsWith("/MediaCover/")) { url = p.baseUrl + coverApiPath(loc); local = true } else if (rem.isNotBlank()) url = rem
                break
            }
        }
        if (url == null) o.optString("remotePoster").takeIf { it.isNotBlank() }?.let { url = it }
        return Movie(o.optInt("id"), o.optString("title"), o.optInt("year"), o.optString("overview"), url, local,
            o.optBoolean("monitored"), o.optBoolean("hasFile"), o.optLong("sizeOnDisk"), o.optString("status"), o.optInt("tmdbId"), o)
    }
}
