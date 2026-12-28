package dev.arrgh.app.net

import dev.arrgh.app.tr
import dev.arrgh.app.R
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Errore con messaggio gia' pronto per l'utente. */
class ApiException(message: String) : IOException(message)

/** Unico punto in cui si costruisce il client HTTP di un profilo e si interpretano le risposte. */
object Http {
    fun client(p: Profile, base: OkHttpClient = defaultBase): OkHttpClient = Tls.apply(base.newBuilder(), p)
        .followRedirects(false) // un redirect al login (Cloudflare Access) non deve essere seguito
        .addInterceptor { chain -> // servizi di esempio: risposta locale, nessuna rete
            if (chain.request().url.host == Demo.HOST) Demo.intercept(chain.request()) else chain.proceed(chain.request())
        }
        .addInterceptor { chain ->
            val orig = chain.request()
            // indirizzo di casa: se raggiungibile si usa quello; se la connessione fallisce si ricade sull'indirizzo principale
            val lanReq = if (p.lanUrl != null && LanRoute.usable(p)) LanRoute.rewrite(p, orig.url)?.takeIf { httpAllowed(p, it) }
                ?.let { orig.newBuilder().url(it).build() } else null
            if (lanReq != null) {
                try { return@addInterceptor chain.proceed(decorate(p, lanReq)) }
                catch (e: java.io.IOException) {
                    if (!connectFailure(e)) throw e
                    LanRoute.markFailed(p)
                }
            }
            send(chain, p, orig)
        }.build()

    private fun connectFailure(e: java.io.IOException) = e is java.net.ConnectException || e is java.net.UnknownHostException ||
        e is java.net.NoRouteToHostException || e is javax.net.ssl.SSLException ||
        (e is java.net.SocketTimeoutException && e.message?.contains("connect", ignoreCase = true) == true)

    private fun httpAllowed(p: Profile, url: okhttp3.HttpUrl) = url.scheme != "http" || (p.allowHttp && LocalNet.isLocalHost(url.host))

    private fun decorate(p: Profile, req: okhttp3.Request): okhttp3.Request {
        val b = req.newBuilder()
        p.headers.forEach { (k, v) -> b.header(k, v) }
        when (p.type) {
            ServiceType.TRANSMISSION, ServiceType.NZBGET -> if (p.user.isNotEmpty()) b.header("Authorization", Credentials.basic(p.user, p.secret))
            // API key sempre in header, mai nell'URL (finirebbe nei log di proxy e Cloudflare)
            ServiceType.SONARR, ServiceType.RADARR, ServiceType.TAUTULLI, ServiceType.PROWLARR, ServiceType.SEERR -> if (p.secret.isNotBlank()) b.header("X-Api-Key", p.secret)
            // qBittorrent e Deluge: login con cookie; SABnzbd: chiave nel corpo del POST (vedi DownloadClients.kt)
            ServiceType.QBITTORRENT, ServiceType.SABNZBD, ServiceType.DELUGE -> {}
        }
        return b.build()
    }

    private fun send(chain: okhttp3.Interceptor.Chain, p: Profile, req: okhttp3.Request): Response {
        if (req.url.scheme == "http") { // HTTP non cifrato: solo se il servizio lo consente e solo verso la rete locale
            if (!p.allowHttp) throw ApiException(tr(R.string.t_connessione_http_non_consentita_ab_f945))
            if (!LocalNet.isLocalHost(req.url.host)) throw ApiException(tr(R.string.t_l_http_non_cifrato_e_consentito_so_350d, req.url.host))
        }
        try { return chain.proceed(decorate(p, req)) }
        catch (e: javax.net.ssl.SSLException) {
            throw ApiException(when {
                p.pin != null -> tr(R.string.t_il_certificato_del_server_e_cambia_3f8b)
                p.caPem != null -> tr(R.string.t_il_certificato_del_server_non_e_fi_7346)
                else -> tr(R.string.t_certificato_https_non_attendibile_107a)
            })
        }
    }

    private val defaultBase = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    /** Lancia ApiException con un messaggio leggibile se la risposta non e' un successo. */
    fun check(r: Response): Response {
        val c = r.code
        if (c in 300..399) throw ApiException(redirectMessage(r))
        if (c == 401 || c == 403)
            throw ApiException(tr(R.string.t_accesso_negato_http_controlla_uten_759c, c))
        if (r.isSuccessful) return r
        val body = runCatching { r.body?.string().orEmpty() }.getOrDefault("")
        throw ApiException(arrErrors(body) ?: tr(R.string.t_errore_del_server_http_fc83, c))
    }

    /**
     * Un reindirizzamento non e' sempre "accesso negato": verso un altro host e' quasi sempre una pagina di accesso
     * (Cloudflare Access, Authentik); sullo stesso host di solito e' http->https o un percorso diverso (URL base sbagliato).
     */
    internal fun redirectMessage(r: Response): String {
        val c = r.code
        val target = r.header("Location")?.let { r.request.url.resolve(it) }
        return when {
            target == null -> tr(R.string.t_reindirizzamento_senza_destinazion_d736, c)
            target.host != r.request.url.host -> tr(R.string.t_accesso_negato_reindirizzato_a_htt_ada5, target.host, c)
            target.scheme != r.request.url.scheme -> tr(R.string.t_il_server_chiede_http_cambia_l_ind_6d5f, target.scheme.uppercase(), c, target.scheme)
            else -> tr(R.string.t_reindirizzato_a_http_controlla_il_8c55, target.encodedPath, c)
        }
    }

    /** Sonarr/Radarr rispondono ai 400 con [{propertyName, errorMessage}] (o {message}). */
    internal fun arrErrors(body: String): String? = runCatching {
        val t = body.trim()
        if (t.startsWith("[")) {
            val a = JSONArray(t)
            List(a.length()) { a.getJSONObject(it).optString("errorMessage") }.filter { it.isNotBlank() }
                .joinToString("; ").ifBlank { null }
        } else JSONObject(t).optString("message").ifBlank { null }
    }.getOrNull()
}

/**
 * Testo per l'utente di un errore di rete: dice il perche' in italiano e conserva il dettaglio tecnico tra parentesi.
 * Una risposta non JSON quasi sempre e' una pagina HTML (login del proxy, servizio sbagliato all'indirizzo indicato).
 */
fun describeError(e: Throwable): String {
    val msg = e.message?.trim().orEmpty()
    fun with(text: String) = if (msg.isBlank()) text else "$text ($msg)"
    return when (e) {
        is ApiException -> msg.ifBlank { tr(R.string.t_errore_del_servizio_2367) }
        is java.net.UnknownHostException -> with(tr(R.string.t_indirizzo_sconosciuto_il_nome_non_9455))
        is java.net.NoRouteToHostException -> with(tr(R.string.t_nessun_percorso_verso_il_server_se_6fdf))
        is java.net.ConnectException -> with(tr(R.string.t_connessione_rifiutata_il_server_e_bcbd))
        is java.net.SocketTimeoutException -> if (msg.contains("connect", true)) with(tr(R.string.t_il_server_non_risponde_alla_connes_227f))
            else with(tr(R.string.t_il_server_ha_accettato_la_connessi_8257))
        is javax.net.ssl.SSLException -> with(tr(R.string.t_errore_tls_durante_la_connessione_2797))
        is org.json.JSONException -> tr(R.string.t_risposta_non_valida_all_indirizzo_c26b)
        is java.io.IOException -> with(tr(R.string.t_errore_di_rete_37ff))
        else -> msg.ifBlank { e.javaClass.simpleName }
    }
}
