package dev.arrgh.app.net

import dev.arrgh.app.data.Profile
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Parte comune di Sonarr e Radarr (API v3). */
class ArrClient(private val p: Profile, private val http: OkHttpClient = Http.client(p)) {
    fun get(path: String) = send("GET", path)

    /** Esegue la richiesta e restituisce il corpo (vuoto se non c'e'). Gli errori diventano ApiException. */
    fun send(method: String, path: String, body: String? = null): String {
        val rb = body?.toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url(p.baseUrl + path).method(method, rb ?: if (method == "GET" || method == "DELETE") null else "".toRequestBody()).build()
        http.newCall(req).execute().use { return Http.check(it).body?.string().orEmpty() }
    }

    /** Es. "Sonarr 4.0.9.2244". */
    fun status(): String {
        val o = JSONObject(get("/api/v3/system/status"))
        return "${o.optString("appName", "Servizio")} ${o.optString("version")}".trim()
    }

    /** Avvisi di salute del servizio (/api/v3/health): tipo ok/notice/warning/error. */
    fun health(): List<HealthIssue> = parseHealth(get("/api/v3/health"))
    fun diskSpace(): List<DiskInfo> = parseDisks(get("/api/v3/diskspace"))

    internal fun parseHealth(s: String): List<HealthIssue> {
        val a = org.json.JSONArray(s)
        return List(a.length()) { a.getJSONObject(it) }.map { HealthIssue(it.optString("type"), it.optString("source"), it.optString("message")) }
    }
    internal fun parseDisks(s: String): List<DiskInfo> {
        val a = org.json.JSONArray(s)
        return List(a.length()) { a.getJSONObject(it) }.map { DiskInfo(it.optString("path"), it.optString("label"), it.optLong("freeSpace", -1), it.optLong("totalSpace", -1)) }
            .distinctBy { it.path }
    }

    fun qualityProfiles(): List<Named> = parseNamed(get("/api/v3/qualityprofile"))
    fun rootFolders(): List<RootFolder> {
        val a = org.json.JSONArray(get("/api/v3/rootfolder"))
        return List(a.length()) { RootFolder(a.getJSONObject(it).getString("path"), a.getJSONObject(it).optLong("freeSpace", -1)) }
    }

    internal fun parseNamed(s: String): List<Named> {
        val a = org.json.JSONArray(s)
        return List(a.length()) { Named(a.getJSONObject(it).getInt("id"), a.getJSONObject(it).getString("name")) }
    }

    /** Elemento in coda di download (Sonarr e Radarr). */
    fun queue(includeKey: String): List<QueueItem> {
        val o = JSONObject(get("/api/v3/queue?page=1&pageSize=100&$includeKey=true"))
        val r = o.getJSONArray("records")
        return List(r.length()) {
            val q = r.getJSONObject(it)
            val size = q.optDouble("size", 0.0); val left = q.optDouble("sizeleft", 0.0)
            val sub = q.optJSONObject("movie")?.optString("title") ?: q.optJSONObject("series")?.optString("title") ?: ""
            QueueItem(q.getInt("id"), q.optString("title"), sub, q.optString("status"), q.optString("trackedDownloadStatus"),
                if (size > 0) ((size - left) / size).coerceIn(0.0, 1.0) else 0.0, q.optString("timeleft"), q.optString("errorMessage"))
        }
    }

    fun removeFromQueue(id: Int, removeFromClient: Boolean, blocklist: Boolean) {
        send("DELETE", "/api/v3/queue/$id?removeFromClient=$removeFromClient&blocklist=$blocklist")
    }

    /** Ricerca interattiva: interroga gli indexer, puo' richiedere decine di secondi. `query` es. "movieId=5". */
    fun releases(query: String): List<Release> {
        val slow = http.newBuilder().readTimeout(120, java.util.concurrent.TimeUnit.SECONDS).build()
        val req = Request.Builder().url("${p.baseUrl}/api/v3/release?$query").get().build()
        return parseReleases(slow.newCall(req).execute().use { Http.check(it).body!!.string() })
    }

    internal fun parseReleases(body: String): List<Release> {
        val a = org.json.JSONArray(body)
        return List(a.length()) {
            val r = a.getJSONObject(it)
            val rej = r.optJSONArray("rejections")
            // Radarr scrive "languages" (lista di {name}); Sonarr 4 uguale; il punteggio dei custom format e' customFormatScore
            val langs = r.optJSONArray("languages")?.let { l -> List(l.length()) { i -> l.optJSONObject(i)?.optString("name").orEmpty() }.filter { n -> n.isNotBlank() } } ?: emptyList()
            Release(r.getString("guid"), r.getInt("indexerId"), r.optString("title"), r.optString("indexer"),
                r.optJSONObject("quality")?.optJSONObject("quality")?.optString("name").orEmpty(),
                r.optLong("size"), r.optInt("age"), r.optInt("seeders"), r.optInt("leechers"), r.optString("protocol"),
                r.optBoolean("rejected"), List(rej?.length() ?: 0) { i -> rej!!.getString(i) }, r.optBoolean("downloadAllowed", true),
                langs, r.optInt("customFormatScore"))
        }
    }

    /** Scarica una release scelta a mano. */
    fun grab(r: Release) { send("POST", "/api/v3/release", JSONObject().put("guid", r.guid).put("indexerId", r.indexerId).toString()) }

    fun command(body: JSONObject) { send("POST", "/api/v3/command", body.toString()) }
}

data class Release(val guid: String, val indexerId: Int, val title: String, val indexer: String, val quality: String,
                   val size: Long, val ageDays: Int, val seeders: Int, val leechers: Int, val protocol: String,
                   val rejected: Boolean, val rejections: List<String>, val downloadAllowed: Boolean,
                   val languages: List<String> = emptyList(), val score: Int = 0)
data class Named(val id: Int, val name: String)
data class HealthIssue(val type: String, val source: String, val message: String)
data class DiskInfo(val path: String, val label: String, val free: Long, val total: Long)
data class RootFolder(val path: String, val freeBytes: Long)
data class QueueItem(val id: Int, val title: String, val subtitle: String, val status: String, val trackedStatus: String,
                     val progress: Double, val timeLeft: String, val error: String)

/**
 * Le copertine della libreria: /MediaCover/... risponde con un redirect al login (vuole la sessione del sito web, non la chiave API).
 * L endpoint /api/v3/mediacover/... serve la stessa immagine con X-Api-Key (verificato su Sonarr e Radarr).
 */
internal fun coverApiPath(path: String): String = if (path.startsWith("/MediaCover/")) "/api/v3/mediacover/" + path.removePrefix("/MediaCover/") else path


/** Titolo importato di recente (cronologia di Sonarr/Radarr): per la fila "Arrivati di recente" della Plancia. */
data class RecentImport(val key: String, val title: String, val subtitle: String, val poster: String?, val posterLocal: Boolean, val at: Long, val isSeries: Boolean,
                        val fanart: String? = null, val fanartLocal: Boolean = false)

/** Immagine orizzontale di sfondo (fanart) di un film/serie: locale (con la chiave del servizio) se c'e', altrimenti quella remota. */
internal fun fanartOf(base: String, o: JSONObject): Pair<String?, Boolean> {
    val imgs = o.optJSONArray("images") ?: return null to false
    for (i in 0 until imgs.length()) {
        val im = imgs.getJSONObject(i)
        if (im.optString("coverType") != "fanart") continue
        val loc = im.optString("url"); val rem = im.optString("remoteUrl")
        return if (o.optInt("id") > 0 && loc.startsWith("/MediaCover/")) (base + coverApiPath(loc)) to true else rem.ifBlank { null } to false
    }
    return null to false
}

internal fun isoMillis(s: String): Long = runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrDefault(0L)
