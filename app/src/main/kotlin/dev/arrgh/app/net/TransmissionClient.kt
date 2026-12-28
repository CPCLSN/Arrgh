package dev.arrgh.app.net

import dev.arrgh.app.tr
import dev.arrgh.app.R
import dev.arrgh.app.data.Profile
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

data class Torrent(
    val hash: String, val name: String, val progress: Double, val status: Int,
    val rateDown: Long, val rateUp: Long, val eta: Long, val size: Long, val ratio: Double, val error: String,
    val addedDate: Long = 0, val downloadDir: String = "", val peers: Int = 0,
)
data class SessionInfo(val altSpeed: Boolean, val downloadDir: String, val freeBytes: Long)
data class AddResult(val duplicate: Boolean, val name: String)

data class TransferStats(val downloaded: Long, val uploaded: Long, val files: Int, val seconds: Long, val sessions: Int)
data class SessionStats(val active: Int, val paused: Int, val total: Int, val downSpeed: Long, val upSpeed: Long,
                        val current: TransferStats, val cumulative: TransferStats)

/** Impostazioni del server (session-get). `raw` conserva tutto; si inviano solo le chiavi modificate. */
class ServerPrefs(val raw: JSONObject) {
    fun str(k: String): String = raw.optString(k)
    fun int(k: String): Int = raw.optInt(k)
    fun dbl(k: String): Double = raw.optDouble(k)
    fun bool(k: String): Boolean = raw.optBoolean(k)
    fun has(k: String): Boolean = raw.has(k)
}

/** Client RPC di Transmission (gestisce l'handshake X-Transmission-Session-Id). I torrent si indirizzano per hashString. */
class TransmissionClient(private val p: Profile, private val http: OkHttpClient = Http.client(p)) {
    @Volatile private var sessionId = ""

    fun torrents(): List<Torrent> {
        val a = JSONObject().put("fields", JSONArray(listOf("hashString", "name", "percentDone", "status",
            "rateDownload", "rateUpload", "eta", "totalSize", "uploadRatio", "errorString", "addedDate", "downloadDir", "peersConnected")))
        return parse(call("torrent-get", a).getJSONObject("arguments").getJSONArray("torrents"))
    }

    /** Es. "Transmission 4.0.6". */
    fun status(): String =
        "Transmission ${call("session-get").getJSONObject("arguments").optString("version")}".trim()

    fun session(): SessionInfo {
        val a = call("session-get").getJSONObject("arguments")
        val dir = a.optString("download-dir")
        return SessionInfo(a.optBoolean("alt-speed-enabled"), dir, freeSpace(dir))
    }

    /** Spazio libero (byte) del percorso, -1 se non disponibile. */
    fun freeSpace(path: String): Long = runCatching {
        call("free-space", JSONObject().put("path", path)).getJSONObject("arguments").getLong("size-bytes")
    }.getOrDefault(-1L)

    fun setAltSpeed(on: Boolean) { call("session-set", JSONObject().put("alt-speed-enabled", on)) }

    /** Magnet o URL di un .torrent; `downloadDir` = cartella di destinazione (null = quella predefinita del server). */
    fun addUrl(url: String, paused: Boolean = false, downloadDir: String? = null) =
        add(JSONObject().put("filename", url).put("paused", paused), downloadDir)

    /** Contenuto di un file .torrent. */
    fun addFile(bytes: ByteArray, paused: Boolean = false, downloadDir: String? = null) =
        add(JSONObject().put("metainfo", Base64.getEncoder().encodeToString(bytes)).put("paused", paused), downloadDir)

    private fun add(a: JSONObject, downloadDir: String?): AddResult {
        if (!downloadDir.isNullOrBlank()) a.put("download-dir", downloadDir)
        val r = call("torrent-add", a).getJSONObject("arguments")
        val dup = r.has("torrent-duplicate")
        return AddResult(dup, r.optJSONObject(if (dup) "torrent-duplicate" else "torrent-added")?.optString("name").orEmpty())
    }

    fun start(hashes: List<String>) { call("torrent-start", ids(hashes)) }
    fun stop(hashes: List<String>) { call("torrent-stop", ids(hashes)) }
    fun verify(hashes: List<String>) { call("torrent-verify", ids(hashes)) }
    fun startAll() { call("torrent-start") }
    fun stopAll() { call("torrent-stop") }
    fun remove(hashes: List<String>, deleteData: Boolean) {
        call("torrent-remove", ids(hashes).put("delete-local-data", deleteData))
    }

    /** Sposta i torrent in un'altra cartella; con `move` sposta anche i file gia' scaricati. */
    fun setLocation(hashes: List<String>, location: String, move: Boolean) {
        require(location.isNotBlank()) { tr(R.string.t_cartella_vuota_dabf) }
        call("torrent-set-location", ids(hashes).put("location", location).put("move", move))
    }

    fun stats(): SessionStats {
        val a = call("session-stats").getJSONObject("arguments")
        fun t(k: String) = a.optJSONObject(k)?.let {
            TransferStats(it.optLong("downloadedBytes"), it.optLong("uploadedBytes"), it.optInt("filesAdded"), it.optLong("secondsActive"), it.optInt("sessionCount"))
        } ?: TransferStats(0, 0, 0, 0, 0)
        return SessionStats(a.optInt("activeTorrentCount"), a.optInt("pausedTorrentCount"), a.optInt("torrentCount"),
            a.optLong("downloadSpeed"), a.optLong("uploadSpeed"), t("current-stats"), t("cumulative-stats"))
    }

    fun serverPrefs() = ServerPrefs(call("session-get").getJSONObject("arguments"))

    /** Applica SOLO le chiavi indicate (e solo quelle note): niente invii arbitrari. */
    fun setServerPrefs(changes: Map<String, Any>) {
        require(changes.isNotEmpty()) { tr(R.string.t_nessuna_modifica_a3d7) }
        require(changes.keys.all { it in PREF_KEYS }) { tr(R.string.t_impostazione_non_supportata_2b15) }
        call("session-set", JSONObject(changes))
    }

    private fun ids(h: List<String>) = JSONObject().put("ids", JSONArray(h))

    internal fun parse(arr: JSONArray) = List(arr.length()) {
        val t = arr.getJSONObject(it)
        Torrent(t.getString("hashString"), t.getString("name"), t.getDouble("percentDone"), t.getInt("status"),
            t.getLong("rateDownload"), t.getLong("rateUpload"), t.getLong("eta"), t.optLong("totalSize"),
            t.optDouble("uploadRatio", 0.0), t.optString("errorString"),
            t.optLong("addedDate"), t.optString("downloadDir"), t.optInt("peersConnected"))
    }

    private fun call(method: String, args: JSONObject = JSONObject()) =
        rpc(JSONObject().put("method", method).put("arguments", args))

    internal fun rpc(body: JSONObject): JSONObject {
        repeat(2) {
            val req = Request.Builder().url(p.baseUrl + "/transmission/rpc")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("X-Transmission-Session-Id", sessionId).build()
            http.newCall(req).execute().use { r ->
                if (r.code == 409) { sessionId = r.header("X-Transmission-Session-Id").orEmpty(); return@repeat }
                val res = JSONObject(Http.check(r).body!!.string())
                val result = res.optString("result")
                if (result != "success") throw ApiException("Transmission: $result")
                return res
            }
        }
        throw ApiException(tr(R.string.t_handshake_transmission_fallito_4a9c))
    }

    companion object {
        /** Impostazioni modificabili dall'app. */
        val PREF_KEYS = setOf(
            "download-dir", "incomplete-dir", "incomplete-dir-enabled",
            "speed-limit-down", "speed-limit-down-enabled", "speed-limit-up", "speed-limit-up-enabled",
            "alt-speed-down", "alt-speed-up", "alt-speed-enabled",
            "peer-limit-global", "peer-limit-per-torrent",
            "seedRatioLimit", "seedRatioLimited", "idle-seeding-limit", "idle-seeding-limit-enabled",
            "download-queue-size", "download-queue-enabled", "seed-queue-size", "seed-queue-enabled",
            "start-added-torrents", "trash-original-torrent-files",
            "dht-enabled", "pex-enabled", "lpd-enabled", "utp-enabled", "encryption", "cache-size-mb",
        )
    }
}
