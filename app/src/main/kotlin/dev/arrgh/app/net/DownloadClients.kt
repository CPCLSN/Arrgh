package dev.arrgh.app.net

import dev.arrgh.app.tr
import dev.arrgh.app.R
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

enum class DlKind { TORRENT, USENET }
enum class DlState { DOWNLOADING, QUEUED, PAUSED, SEEDING, COMPLETED, ERROR, OTHER }

/** Un download di un client (torrent o usenet) in forma comune. `rawState` e' lo stato originale del client, da mostrare se serve. */
data class DlItem(
    val id: String, val name: String, val source: String, val kind: DlKind, val state: DlState, val rawState: String,
    val progress: Float, val size: Long, val downRate: Long = 0, val upRate: Long = 0, val etaSeconds: Long = -1,
    /** Rapporto di condivisione (solo torrent); negativo = non disponibile. */
    val ratio: Double = -1.0,
)

/** Limiti di velocita' in byte/s (0 = nessun limite). `upSupported` e' falso per l'usenet, dove l'invio non esiste. `slow` = modalita' lenta/alternativa, se il client la ha. */
data class SpeedLimits(val down: Long, val up: Long, val upSupported: Boolean = true, val slow: Boolean? = null)

/** Operazioni minime comuni a tutti i client di download; le funzioni avanzate restano nelle schermate dedicate (Transmission). */
interface DownloadClient {
    fun items(): List<DlItem>
    fun pause(id: String)
    fun resume(id: String)
    fun remove(id: String, deleteData: Boolean)
    fun limits(): SpeedLimits
    /** null = lascia com'e'; 0 = nessun limite. */
    fun setLimits(down: Long?, up: Long?)
    fun setSlow(on: Boolean) { throw ApiException(tr(R.string.t_modalita_lenta_non_disponibile_su_d943)) }
    fun pauseAll()
    fun resumeAll()
}

/** Esegue la richiesta e restituisce il corpo; i codici d'errore diventano ApiException con testo leggibile. */
internal fun execText(http: OkHttpClient, req: Request, what: String): String = http.newCall(req).execute().use { r ->
    val code = r.code
    if (code in 300..399 || code == 401 || code == 403) throw ApiException(tr(R.string.t_accesso_negato_a_http_controlla_ut_db0a, what, code))
    if (!r.isSuccessful) throw ApiException(tr(R.string.t_errore_di_http_489c, what, code))
    r.body?.string().orEmpty()
}

private fun form(vararg kv: Pair<String, String>) = FormBody.Builder().also { b -> kv.forEach { (k, v) -> b.add(k, v) } }.build()

/** qBittorrent (WebUI API v2): accesso con utente e password, cookie di sessione ripetuto a ogni richiesta; se scade rifa' il login. */
class QbitClient(private val p: Profile, private val http: OkHttpClient = Http.client(p)) : DownloadClient {
    private var cookie: String? = null

    private fun login() {
        val req = Request.Builder().url(p.baseUrl + "/api/v2/auth/login").post(form("username" to p.user, "password" to p.secret)).build()
        http.newCall(req).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw ApiException(tr(R.string.t_qbittorrent_ha_rifiutato_l_accesso_b13e, r.code))
            if (!r.isSuccessful) throw ApiException(tr(R.string.t_errore_di_qbittorrent_http_f6f6, r.code))
            val body = r.body?.string().orEmpty().trim()
            if (body.equals("Fails.", ignoreCase = true)) throw ApiException(tr(R.string.t_qbittorrent_utente_o_password_non_fb30))
            val cookies = r.headers("Set-Cookie").map { it.substringBefore(';') }.filter { it.contains('=') }
            cookie = cookies.joinToString("; ").ifBlank { null }
        }
    }

    private fun call(path: String, body: FormBody? = null, retry: Boolean = true): String {
        if (cookie == null && p.user.isNotBlank()) login()
        val b = Request.Builder().url(p.baseUrl + path)
        cookie?.let { b.header("Cookie", it) }
        if (body != null) b.post(body)
        return http.newCall(b.build()).execute().use { r ->
            if ((r.code == 401 || r.code == 403) && retry && p.user.isNotBlank()) { cookie = null; return call(path, body, retry = false) }
            if (r.code == 401 || r.code == 403) throw ApiException(tr(R.string.t_qbittorrent_ha_rifiutato_l_accesso_1a3f, r.code))
            if (!r.isSuccessful) throw ApiException(tr(R.string.t_errore_di_qbittorrent_http_f6f6, r.code))
            r.body?.string().orEmpty()
        }
    }

    fun status(): String = "qBittorrent " + call("/api/v2/app/version").trim().removePrefix("v")

    override fun items(): List<DlItem> = parse(call("/api/v2/torrents/info"), p.name)

    override fun pause(id: String) { runCatching { call("/api/v2/torrents/stop", form("hashes" to id)) }.getOrElse { call("/api/v2/torrents/pause", form("hashes" to id)) } }
    override fun resume(id: String) { runCatching { call("/api/v2/torrents/start", form("hashes" to id)) }.getOrElse { call("/api/v2/torrents/resume", form("hashes" to id)) } }
    override fun remove(id: String, deleteData: Boolean) { call("/api/v2/torrents/delete", form("hashes" to id, "deleteFiles" to deleteData.toString())) }

    override fun limits(): SpeedLimits = SpeedLimits(call("/api/v2/transfer/downloadLimit").trim().toLongOrNull() ?: 0, call("/api/v2/transfer/uploadLimit").trim().toLongOrNull() ?: 0,
        slow = call("/api/v2/transfer/speedLimitsMode").trim() == "1")
    override fun setLimits(down: Long?, up: Long?) {
        down?.let { call("/api/v2/transfer/setDownloadLimit", form("limit" to it.toString())) }
        up?.let { call("/api/v2/transfer/setUploadLimit", form("limit" to it.toString())) }
    }
    override fun setSlow(on: Boolean) { if ((call("/api/v2/transfer/speedLimitsMode").trim() == "1") != on) call("/api/v2/transfer/toggleSpeedLimitsMode", form()) }
    override fun pauseAll() = pause("all")
    override fun resumeAll() = resume("all")

    internal fun parse(body: String, source: String): List<DlItem> {
        val a = JSONArray(body)
        return List(a.length()) { a.getJSONObject(it) }.map { o ->
            val st = o.optString("state")
            val state = when (st) {
                "downloading", "forcedDL", "metaDL", "forcedMetaDL" -> DlState.DOWNLOADING
                "stalledDL", "queuedDL", "checkingDL", "allocating" -> DlState.QUEUED
                "pausedDL", "stoppedDL" -> DlState.PAUSED
                "uploading", "forcedUP", "stalledUP", "queuedUP", "checkingUP" -> DlState.SEEDING
                "pausedUP", "stoppedUP" -> DlState.COMPLETED
                "error", "missingFiles" -> DlState.ERROR
                else -> DlState.OTHER
            }
            val eta = o.optLong("eta", -1).let { if (it >= 8_640_000L) -1 else it }
            DlItem(o.getString("hash"), o.optString("name"), source, DlKind.TORRENT, state, st, o.optDouble("progress", 0.0).toFloat(),
                o.optLong("size"), o.optLong("dlspeed"), o.optLong("upspeed"), eta, o.optDouble("ratio", -1.0))
        }
    }
}

/**
 * Deluge (Web UI, JSON-RPC su /json): accesso con la sola password della Web UI, cookie di sessione; se scade rifa' il login.
 * La Web UI deve essere collegata a un demone: se non lo e', si collega al primo configurato (come fa la Web UI stessa).
 * Velocita' in KiB/s nel client, -1 = nessun limite.
 */
class DelugeClient(private val p: Profile, private val http: OkHttpClient = Http.client(p)) : DownloadClient {
    private var cookie: String? = null
    private var seq = 0
    private val endpoint get() = p.baseUrl.trimEnd('/') + "/json"

    private fun raw(method: String, params: JSONArray): Pair<JSONObject, List<String>> {
        val body = JSONObject().put("method", method).put("params", params).put("id", ++seq).toString().toRequestBody("application/json".toMediaType())
        val b = Request.Builder().url(endpoint).post(body)
        cookie?.let { b.header("Cookie", it) }
        return http.newCall(b.build()).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw ApiException(tr(R.string.t_deluge_ha_rifiutato_l_accesso_http_541c, r.code))
            if (!r.isSuccessful) throw ApiException(tr(R.string.t_errore_di_deluge_http_l_url_deve_e_72e4, r.code))
            val text = r.body?.string().orEmpty()
            val o = runCatching { JSONObject(text) }.getOrElse { throw ApiException(tr(R.string.t_deluge_risposta_non_valida_l_url_e_5da2)) }
            o to r.headers("Set-Cookie").map { it.substringBefore(';') }.filter { '=' in it }
        }
    }

    private fun login() {
        val (o, ck) = raw("auth.login", JSONArray().put(p.secret))
        if (!o.optBoolean("result")) throw ApiException(tr(R.string.t_deluge_password_della_web_ui_non_v_bf15))
        cookie = ck.joinToString("; ").ifBlank { null }
        if (!raw("web.connected", JSONArray()).first.optBoolean("result")) {
            val hosts = raw("web.get_hosts", JSONArray()).first.optJSONArray("result")
            if (hosts == null || hosts.length() == 0) throw ApiException(tr(R.string.t_deluge_la_web_ui_non_ha_un_demone_b4b8))
            raw("web.connect", JSONArray().put(hosts.getJSONArray(0).getString(0)))
        }
    }

    private fun call(method: String, params: JSONArray = JSONArray()): Any? {
        if (cookie == null) login()
        var o = raw(method, params).first
        // codice 1 = sessione scaduta o mai aperta
        if ((o.opt("error") as? JSONObject)?.optInt("code") == 1) { cookie = null; login(); o = raw(method, params).first }
        (o.opt("error") as? JSONObject)?.let { throw ApiException("Deluge: " + it.optString("message").ifBlank { "errore" }) }
        return o.opt("result")
    }

    // Deluge 2: daemon.get_version; Deluge 1.3: daemon.info
    fun status(): String = "Deluge " + ((runCatching { call("daemon.get_version") }.getOrElse { call("daemon.info") }) as? String).orEmpty()

    override fun items(): List<DlItem> = parse(call("core.get_torrents_status", JSONArray().put(JSONObject()).put(JSONArray(KEYS))) as? JSONObject ?: JSONObject(), p.name)

    // Deluge 2: pause_torrents([id]) (pause_torrent vuole un id solo); Deluge 1.3: pause_torrent([id])
    override fun pause(id: String) { runCatching { call("core.pause_torrents", JSONArray().put(JSONArray().put(id))) }.getOrElse { call("core.pause_torrent", JSONArray().put(JSONArray().put(id))) } }
    override fun resume(id: String) { runCatching { call("core.resume_torrents", JSONArray().put(JSONArray().put(id))) }.getOrElse { call("core.resume_torrent", JSONArray().put(JSONArray().put(id))) } }
    override fun remove(id: String, deleteData: Boolean) { call("core.remove_torrent", JSONArray().put(id).put(deleteData)) }

    override fun limits(): SpeedLimits {
        val c = call("core.get_config_values", JSONArray().put(JSONArray().put("max_download_speed").put("max_upload_speed"))) as? JSONObject ?: JSONObject()
        return SpeedLimits(kibToBytes(c.optDouble("max_download_speed", -1.0)), kibToBytes(c.optDouble("max_upload_speed", -1.0)))
    }
    override fun setLimits(down: Long?, up: Long?) {
        val m = JSONObject()
        down?.let { m.put("max_download_speed", bytesToKib(it)) }
        up?.let { m.put("max_upload_speed", bytesToKib(it)) }
        if (m.length() > 0) call("core.set_config", JSONArray().put(m))
    }
    // Deluge 2: pause_session/resume_session; Deluge 1.3: pause_all_torrents/resume_all_torrents
    override fun pauseAll() { runCatching { call("core.pause_session") }.getOrElse { call("core.pause_all_torrents") } }
    override fun resumeAll() { runCatching { call("core.resume_session") }.getOrElse { call("core.resume_all_torrents") } }

    companion object {
        private val KEYS = listOf("name", "state", "progress", "total_wanted", "download_payload_rate", "upload_payload_rate", "eta", "ratio")
        internal fun kibToBytes(k: Double) = if (k <= 0) 0L else (k * 1024).toLong()
        internal fun bytesToKib(b: Long): Double = if (b <= 0) -1.0 else b / 1024.0

        internal fun parse(o: JSONObject, source: String): List<DlItem> = o.keys().asSequence().mapNotNull { hash ->
            val t = o.optJSONObject(hash) ?: return@mapNotNull null
            val st = t.optString("state")
            val prog = (t.optDouble("progress", 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
            val state = when (st) {
                "Downloading" -> DlState.DOWNLOADING
                "Seeding" -> DlState.SEEDING
                "Paused" -> if (prog >= 0.999f) DlState.COMPLETED else DlState.PAUSED
                "Queued", "Checking", "Allocating", "Moving" -> DlState.QUEUED
                "Error" -> DlState.ERROR
                else -> DlState.OTHER
            }
            val eta = t.optLong("eta", 0).let { if (it <= 0 || it >= 8_640_000L) -1 else it }
            DlItem(hash, t.optString("name"), source, DlKind.TORRENT, state, st, prog, t.optLong("total_wanted"),
                t.optLong("download_payload_rate"), t.optLong("upload_payload_rate"), eta, t.optDouble("ratio", -1.0))
        }.sortedBy { it.name.lowercase() }.toList()
    }
}

/** SABnzbd: tutte le chiamate sono POST /api con l'API key nel corpo (mai nell'URL, che finisce nei log dei proxy). */
class SabClient(private val p: Profile, private val http: OkHttpClient = Http.client(p)) : DownloadClient {
    private fun call(vararg kv: Pair<String, String>): JSONObject {
        val body = form("apikey" to p.secret, "output" to "json", *kv)
        val text = execText(http, Request.Builder().url(p.baseUrl + "/api").post(body).build(), "SABnzbd")
        val o = JSONObject(text)
        if (o.has("error")) throw ApiException("SABnzbd: ${o.optString("error")}")
        if (o.has("status") && o.opt("status") == false) throw ApiException("SABnzbd: ${o.optString("error", tr(R.string.t_richiesta_rifiutata_0553))}")
        return o
    }

    fun status(): String = "SABnzbd " + call("mode" to "version").optString("version")

    override fun items(): List<DlItem> = parse(call("mode" to "queue").toString(), p.name)
    override fun pause(id: String) { call("mode" to "queue", "name" to "pause", "value" to id) }
    override fun resume(id: String) { call("mode" to "queue", "name" to "resume", "value" to id) }
    override fun remove(id: String, deleteData: Boolean) { call("mode" to "queue", "name" to "delete", "value" to id, "del_files" to if (deleteData) "1" else "0") }

    override fun limits(): SpeedLimits = SpeedLimits(call("mode" to "queue").optJSONObject("queue")?.optString("speedlimit_abs")?.toDoubleOrNull()?.toLong() ?: 0, 0, upSupported = false)
    override fun setLimits(down: Long?, up: Long?) { down?.let { call("mode" to "config", "name" to "speedlimit", "value" to if (it <= 0) "0" else "${it / 1024}K") } }
    override fun pauseAll() { call("mode" to "pause") }
    override fun resumeAll() { call("mode" to "resume") }

    internal fun parse(body: String, source: String): List<DlItem> {
        val q = JSONObject(body).optJSONObject("queue") ?: return emptyList()
        val rate = (q.optString("kbpersec").toDoubleOrNull() ?: 0.0) * 1024
        val slots = q.optJSONArray("slots") ?: JSONArray()
        var rateGiven = false
        return List(slots.length()) { slots.getJSONObject(it) }.map { o ->
            val st = o.optString("status")
            val state = when (st) {
                "Downloading", "Fetching", "Grabbing" -> DlState.DOWNLOADING
                "Paused" -> DlState.PAUSED
                "Queued", "Checking", "Propagating" -> DlState.QUEUED
                "Failed" -> DlState.ERROR
                else -> DlState.OTHER
            }
            val mb = o.optString("mb").toDoubleOrNull() ?: 0.0
            val pct = (o.optString("percentage").toDoubleOrNull() ?: 0.0) / 100.0
            val r = if (state == DlState.DOWNLOADING && !rateGiven) { rateGiven = true; rate.toLong() } else 0L
            DlItem(o.getString("nzo_id"), o.optString("filename"), source, DlKind.USENET, state, st, pct.toFloat(), (mb * 1024 * 1024).toLong(), r, 0, parseHms(o.optString("timeleft")))
        }
    }

    private fun parseHms(s: String): Long {
        val p = s.split(':').mapNotNull { it.toLongOrNull() }
        return if (p.size == 3 && s != "0:00:00") p[0] * 3600 + p[1] * 60 + p[2] else -1
    }
}

/** NZBGet: JSON-RPC con autenticazione di base (utente e password del servizio). */
class NzbGetClient(private val p: Profile, private val http: OkHttpClient = Http.client(p)) : DownloadClient {
    private fun rpc(method: String, params: JSONArray = JSONArray()): Any? {
        val body = JSONObject().put("method", method).put("params", params).put("id", 1).toString().toRequestBody("application/json".toMediaType())
        val text = execText(http, Request.Builder().url(p.baseUrl + "/jsonrpc").post(body).build(), "NZBGet")
        val o = JSONObject(text)
        o.optJSONObject("error")?.let { throw ApiException("NZBGet: ${it.optString("message")}") }
        return o.opt("result")
    }

    fun status(): String = "NZBGet " + rpc("version")

    override fun items(): List<DlItem> {
        val rate = (rpc("status") as? JSONObject)?.optLong("DownloadRate") ?: 0L
        return parse(rpc("listgroups").toString(), p.name, rate)
    }
    private fun edit(cmd: String, id: String) { rpc("editqueue", JSONArray().put(cmd).put(0).put("").put(JSONArray().put(id.toLong()))) }
    override fun pause(id: String) = edit("GroupPause", id)
    override fun resume(id: String) = edit("GroupResume", id)
    override fun remove(id: String, deleteData: Boolean) = edit(if (deleteData) "GroupFinalDelete" else "GroupDelete", id)

    override fun limits(): SpeedLimits = SpeedLimits((rpc("status") as? JSONObject)?.optLong("DownloadLimit") ?: 0, 0, upSupported = false)
    override fun setLimits(down: Long?, up: Long?) { down?.let { rpc("rate", JSONArray().put(it / 1024)) } }
    override fun pauseAll() { rpc("pausedownload") }
    override fun resumeAll() { rpc("resumedownload") }

    internal fun parse(body: String, source: String, rate: Long): List<DlItem> {
        val a = JSONArray(body)
        var rateGiven = false
        return List(a.length()) { a.getJSONObject(it) }.map { o ->
            val st = o.optString("Status")
            val state = when {
                st == "DOWNLOADING" -> DlState.DOWNLOADING
                st == "PAUSED" -> DlState.PAUSED
                st == "QUEUED" || st.startsWith("PP_") || st == "FETCHING" -> DlState.QUEUED
                st in setOf("UNPACKING", "POSTPROCESSING", "REPAIRING", "VERIFYING", "RENAMING", "MOVING", "EXECUTING_SCRIPT", "LOADING_PARS") -> DlState.OTHER
                else -> DlState.OTHER
            }
            val total = o.optDouble("FileSizeMB"); val left = o.optDouble("RemainingSizeMB")
            val r = if (state == DlState.DOWNLOADING && !rateGiven) { rateGiven = true; rate } else 0L
            val eta = if (r > 0) ((left * 1024 * 1024) / r).toLong() else -1
            DlItem(o.optLong("NZBID").toString(), o.optString("NZBName"), source, DlKind.USENET, state, st,
                if (total > 0) (1 - left / total).coerceIn(0.0, 1.0).toFloat() else 0f, (total * 1024 * 1024).toLong(), r, 0, eta)
        }
    }
}

/** Transmission nella forma comune (la schermata Download resta quella ricca: dettaglio, cartelle, server). */
class TransmissionDownloads(private val p: Profile, private val c: TransmissionClient = TransmissionClient(p)) : DownloadClient {
    override fun items(): List<DlItem> = c.torrents().map { t ->
        // stati di Transmission: 0 fermo, 1-2 verifica, 3-4 download (3 in coda), 5-6 seed (5 in coda)
        val state = when {
            t.error.isNotBlank() -> DlState.ERROR
            t.status == 0 -> if (t.progress >= 1.0) DlState.COMPLETED else DlState.PAUSED
            t.status == 4 -> DlState.DOWNLOADING
            t.status == 3 || t.status == 1 || t.status == 2 -> DlState.QUEUED
            t.status == 5 || t.status == 6 -> DlState.SEEDING
            else -> DlState.OTHER
        }
        DlItem(t.hash, t.name, p.name, DlKind.TORRENT, state, "status ${t.status}", t.progress.toFloat(), t.size, t.rateDown, t.rateUp, t.eta, t.ratio)
    }
    override fun pause(id: String) = c.stop(listOf(id))
    override fun resume(id: String) = c.start(listOf(id))
    override fun remove(id: String, deleteData: Boolean) = c.remove(listOf(id), deleteData)
    override fun limits(): SpeedLimits {
        val s = c.serverPrefs()
        return SpeedLimits(if (s.bool("speed-limit-down-enabled")) s.int("speed-limit-down") * 1024L else 0, if (s.bool("speed-limit-up-enabled")) s.int("speed-limit-up") * 1024L else 0, slow = s.bool("alt-speed-enabled"))
    }
    override fun setLimits(down: Long?, up: Long?) {
        val m = mutableMapOf<String, Any>()
        down?.let { m["speed-limit-down-enabled"] = it > 0; if (it > 0) m["speed-limit-down"] = (it / 1024).toInt() }
        up?.let { m["speed-limit-up-enabled"] = it > 0; if (it > 0) m["speed-limit-up"] = (it / 1024).toInt() }
        if (m.isNotEmpty()) c.setServerPrefs(m)
    }
    override fun setSlow(on: Boolean) = c.setAltSpeed(on)
    override fun pauseAll() = c.stopAll()
    override fun resumeAll() = c.startAll()
}

fun downloadClientFor(p: Profile): DownloadClient? = when (p.type) {
    ServiceType.TRANSMISSION -> TransmissionDownloads(p)
    ServiceType.QBITTORRENT -> QbitClient(p)
    ServiceType.DELUGE -> DelugeClient(p)
    ServiceType.SABNZBD -> SabClient(p)
    ServiceType.NZBGET -> NzbGetClient(p)
    else -> null
}
