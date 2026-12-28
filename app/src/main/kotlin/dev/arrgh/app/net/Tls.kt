package dev.arrgh.app.net

import dev.arrgh.app.tr
import dev.arrgh.app.R
import dev.arrgh.app.data.Profile
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.*

/** Fiducia nel certificato del server per profilo: sistema (default), certificato fissato (TOFU) o CA personale. */
object Tls {
    fun sha256Hex(c: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(c.encoded).joinToString("") { "%02X".format(it) }

    /** Formato leggibile: 12:AB:... */
    fun colon(hex: String) = hex.chunked(2).joinToString(":")

    fun parsePem(pem: String): X509Certificate =
        CertificateFactory.getInstance("X.509").generateCertificate(pem.trim().byteInputStream()) as X509Certificate

    /** Accetta solo se il certificato del server (il primo della catena, quello che dimostra il possesso della chiave) ha l'impronta fissata e non e' scaduto. */
    internal class PinnedTrustManager(private val pin: String) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = throw CertificateException(tr(R.string.t_non_supportato_d60c))
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            val c = chain.firstOrNull()?.takeIf { sha256Hex(it).equals(pin, ignoreCase = true) }
                ?: throw CertificateException(tr(R.string.t_il_certificato_del_server_non_corr_ef14))
            c.checkValidity()
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun caTrustManager(pem: String): X509TrustManager {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null); setCertificateEntry("ca", parsePem(pem)) }
        val f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
        return f.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    /** Applica al builder la politica TLS del profilo (nessuna modifica se usa i certificati di sistema). */
    fun apply(b: OkHttpClient.Builder, p: Profile): OkHttpClient.Builder {
        val tm: X509TrustManager = when {
            p.caPem != null -> caTrustManager(p.caPem)
            p.pin != null -> PinnedTrustManager(p.pin)
            else -> return b
        }
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
        b.sslSocketFactory(ctx.socketFactory, tm)
        // con il certificato fissato l'identita' e' l'impronta stessa (spesso self-signed su un IP): niente controllo del nome
        if (p.caPem == null) b.hostnameVerifier { _, _ -> true }
        return b
    }

    /** Legge la catena presentata dal server SENZA fidarsi: serve solo a mostrarla all'utente (TOFU). Non invia dati. */
    fun fetchChain(host: String, port: Int, timeoutMs: Int = 8000): List<X509Certificate> {
        var seen: Array<X509Certificate> = emptyArray()
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>, a: String) {}
            override fun checkServerTrusted(c: Array<X509Certificate>, a: String) { seen = c }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
        (ctx.socketFactory.createSocket() as SSLSocket).use { s ->
            s.soTimeout = timeoutMs
            s.connect(InetSocketAddress(host, port), timeoutMs)
            val isIp = host.all { it.isDigit() || it == '.' || it == ':' }
            if (!isIp) s.sslParameters = s.sslParameters.apply { serverNames = listOf(SNIHostName(host)) }
            s.startHandshake()
        }
        return seen.toList()
    }
}
