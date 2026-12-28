package dev.arrgh.app.net

import dev.arrgh.app.tr
import dev.arrgh.app.R
import dev.arrgh.app.data.Profile
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

data class SeasonInfo(val number: Int, val monitored: Boolean, val files: Int, val episodes: Int)

/** Serie di Sonarr. `raw` e' l'oggetto JSON originale, rimandato cosi' com'e' (piu' i campi scelti) per aggiungere o modificare. */
data class Series(
    val id: Int, val title: String, val year: Int, val overview: String, val poster: String?, val posterLocal: Boolean,
    val monitored: Boolean, val status: String, val tvdbId: Int, val seasons: List<SeasonInfo>,
    val episodeFiles: Int, val episodes: Int, val sizeOnDisk: Long, val raw: JSONObject,
) { val inLibrary get() = id > 0 }

data class Episode(val id: Int, val number: Int, val title: String, val airDate: String, val hasFile: Boolean, val monitored: Boolean)

/** Uscita del calendario. [poster]/[posterLocal] come in [Series]/[Movie] (locale = da caricare con la chiave del servizio); [time] = ora locale HH:mm, se nota. */
data class CalendarEntry(val date: String, val title: String, val subtitle: String, val isSeries: Boolean, val hasFile: Boolean,
                         val monitored: Boolean = true, val premiere: Boolean = false, val finale: Boolean = false,
                         val poster: String? = null, val posterLocal: Boolean = false, val time: String? = null,
                         /** Istante di messa in onda (ms epoch, da airDateUtc), per ordinare e collocare nel giorno locale giusto. */
                         val airUtc: Long? = null)

/** Ora locale "HH:mm" di un istante ISO-8601 (es. airDateUtc di Sonarr), o null se non leggibile. */
internal fun localTime(iso: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String? = runCatching {
    java.time.Instant.parse(iso).atZone(zone).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }
}.getOrNull()

/** Modalita' di monitoraggio all'aggiunta (valori dell'API di Sonarr). */
val MONITOR_MODES = listOf("all" to tr(R.string.t_tutti_gli_episodi_fcc5), "future" to tr(R.string.t_solo_futuri_3fae), "missing" to "Mancanti",
    "firstSeason" to tr(R.string.t_prima_stagione_cf5e), "lastSeason" to tr(R.string.t_ultima_stagione_7411), "pilot" to tr(R.string.t_solo_pilota_0f23), "none" to "Nessuno")

class SonarrClient(private val p: Profile, http: OkHttpClient = Http.client(p)) {
    val arr = ArrClient(p, http)

    /** Riconoscimento del nome di un release da parte di Sonarr: la serie, o null. */
    fun parseTitle(name: String): Series? =
        JSONObject(arr.get("/api/v3/parse?title=" + URLEncoder.encode(name, "UTF-8"))).optJSONObject("series")?.let { parse(it) }

    fun series(): List<Series> = parseList(arr.get("/api/v3/series"))
    fun lookup(term: String): List<Series> = parseList(arr.get("/api/v3/series/lookup?term=" + URLEncoder.encode(term, "UTF-8")))

    fun add(s: Series, qualityProfileId: Int, rootFolderPath: String, monitored: Boolean, monitorMode: String, searchNow: Boolean): Series {
        val body = JSONObject(s.raw.toString())
            .put("qualityProfileId", qualityProfileId).put("rootFolderPath", rootFolderPath).put("monitored", monitored)
            .put("seasonFolder", true)
            .put("addOptions", JSONObject().put("monitor", monitorMode)
                .put("searchForMissingEpisodes", searchNow).put("searchForCutoffUnmetEpisodes", false))
        return parse(JSONObject(arr.send("POST", "/api/v3/series", body.toString())))
    }

    fun setMonitored(id: Int, on: Boolean) = modify(id) { it.put("monitored", on) }

    fun setSeasonMonitored(id: Int, season: Int, on: Boolean) = modify(id) { o ->
        val a = o.getJSONArray("seasons")
        for (i in 0 until a.length()) if (a.getJSONObject(i).getInt("seasonNumber") == season) a.getJSONObject(i).put("monitored", on)
    }

    private fun modify(id: Int, change: (JSONObject) -> Unit) {
        val o = JSONObject(arr.get("/api/v3/series/$id")); change(o)
        arr.send("PUT", "/api/v3/series/$id", o.toString())
    }

    fun search(id: Int) { arr.command(JSONObject().put("name", "SeriesSearch").put("seriesId", id)) }

    /** Monitoraggio su piu' serie con l'editor in blocco di Sonarr; la ricerca e' un comando per serie. */
    fun setMonitoredBulk(ids: List<Int>, on: Boolean) {
        arr.send("PUT", "/api/v3/series/editor", JSONObject().put("seriesIds", JSONArray(ids)).put("monitored", on).toString())
    }
    fun searchBulk(ids: List<Int>) { ids.forEach { search(it) } }
    fun searchSeason(id: Int, season: Int) {
        arr.command(JSONObject().put("name", "SeasonSearch").put("seriesId", id).put("seasonNumber", season))
    }

    fun delete(id: Int, deleteFiles: Boolean, addExclusion: Boolean = false) {
        arr.send("DELETE", "/api/v3/series/$id?deleteFiles=$deleteFiles&addImportListExclusion=$addExclusion")
    }

    fun queue() = arr.queue("includeSeries")
    fun seasonReleases(seriesId: Int, season: Int) = arr.releases("seriesId=$seriesId&seasonNumber=$season")
    fun episodeReleases(episodeId: Int) = arr.releases("episodeId=$episodeId")
    fun searchEpisode(episodeId: Int) { arr.command(JSONObject().put("name", "EpisodeSearch").put("episodeIds", JSONArray(listOf(episodeId)))) }

    fun episodes(seriesId: Int, season: Int): List<Episode> {
        val a = JSONArray(arr.get("/api/v3/episode?seriesId=$seriesId&seasonNumber=$season"))
        return List(a.length()) {
            val e = a.getJSONObject(it)
            Episode(e.getInt("id"), e.optInt("episodeNumber"), e.optString("title"), e.optString("airDate"), e.optBoolean("hasFile"), e.optBoolean("monitored"))
        }.sortedBy { it.number }
    }

    /** Episodi in uscita tra due date (yyyy-MM-dd). */
    fun calendar(start: String, end: String): List<CalendarEntry> {
        val a = JSONArray(arr.get("/api/v3/calendar?start=$start&end=$end&includeSeries=true"))
        return List(a.length()) {
            val e = a.getJSONObject(it)
            val n = "%dx%02d".format(e.optInt("seasonNumber"), e.optInt("episodeNumber"))
            val s = e.optJSONObject("series")?.let { runCatching { parse(it) }.getOrNull() }
            CalendarEntry(e.optString("airDate"), e.optJSONObject("series")?.optString("title") ?: "?", "$n · ${e.optString("title")}", true, e.optBoolean("hasFile"),
                e.optBoolean("monitored", true), e.optInt("episodeNumber") == 1, e.optString("finaleType").isNotBlank(),
                s?.poster, s?.posterLocal ?: false, e.optString("airDateUtc").ifBlank { null }?.let { localTime(it) },
                e.optString("airDateUtc").ifBlank { null }?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() })
        }
    }

    /** Ultimi episodi importati, uno per serie (sette episodi della stessa serie sono una riga sola: "7 episodi"). */
    fun recentImports(n: Int = 12): List<RecentImport> = parseRecent(arr.get("/api/v3/history?page=1&pageSize=60&sortKey=date&sortDirection=descending&eventType=3&includeSeries=true&includeEpisode=true"), n)

    internal fun parseRecent(body: String, n: Int): List<RecentImport> {
        val recs = JSONObject(body).optJSONArray("records") ?: JSONArray()
        val all = List(recs.length()) { recs.getJSONObject(it) }.mapNotNull { r ->
            val so = r.optJSONObject("series") ?: return@mapNotNull null
            val e = r.optJSONObject("episode")
            Triple(so.optInt("id"), r, e)
        }
        return all.groupBy { it.first }.values.map { g ->
            val (_, r, e) = g.first()
            val s = parse(r.getJSONObject("series"))
            val eps = g.mapNotNull { it.third?.let { x -> x.optInt("seasonNumber") to x.optInt("episodeNumber") } }.distinct()
            val sub = if (eps.size > 1) tr(R.string.x_n_episodi, eps.size) else e?.let { "${it.optInt("seasonNumber")}x%02d".format(it.optInt("episodeNumber")) } ?: ""
            val (fa, faLocal) = fanartOf(p.baseUrl, r.getJSONObject("series"))
            RecentImport("s${s.id}", s.title, sub, s.poster, s.posterLocal, isoMillis(r.optString("date")), true, fa, faLocal)
        }.sortedByDescending { it.at }.take(n)
    }

    internal fun parseList(s: String): List<Series> { val a = JSONArray(s); return List(a.length()) { parse(a.getJSONObject(it)) } }

    internal fun parse(o: JSONObject): Series {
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
        val sa = o.optJSONArray("seasons") ?: JSONArray()
        val seasons = List(sa.length()) {
            val s = sa.getJSONObject(it); val st = s.optJSONObject("statistics")
            SeasonInfo(s.getInt("seasonNumber"), s.optBoolean("monitored"), st?.optInt("episodeFileCount") ?: 0, st?.optInt("totalEpisodeCount") ?: 0)
        }
        val st = o.optJSONObject("statistics")
        return Series(o.optInt("id"), o.optString("title"), o.optInt("year"), o.optString("overview"), url, local,
            o.optBoolean("monitored"), o.optString("status"), o.optInt("tvdbId"), seasons,
            st?.optInt("episodeFileCount") ?: 0, st?.optInt("episodeCount") ?: 0, st?.optLong("sizeOnDisk") ?: 0L, o)
    }
}
