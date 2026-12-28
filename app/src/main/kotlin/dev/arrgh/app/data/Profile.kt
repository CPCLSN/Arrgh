package dev.arrgh.app.data

import dev.arrgh.app.tr
import dev.arrgh.app.R
import org.json.JSONArray
import org.json.JSONObject

enum class ServiceType(val key: String, val label: String) {
    TRANSMISSION("transmission", "Transmission"),
    SONARR("sonarr", "Sonarr"),
    RADARR("radarr", "Radarr"),
    TAUTULLI("tautulli", "Tautulli"),
    QBITTORRENT("qbittorrent", "qBittorrent"),
    SABNZBD("sabnzbd", "SABnzbd"),
    NZBGET("nzbget", "NZBGet"),
    PROWLARR("prowlarr", "Prowlarr"),
    SEERR("seerr", "Seerr"),
    DELUGE("deluge", "Deluge");

    /** Serve una API key (il campo "secret" e' la chiave) invece di utente e password. */
    val apiKey get() = this == SONARR || this == RADARR || this == TAUTULLI || this == SABNZBD || this == PROWLARR || this == SEERR
    /** Ha il campo utente (con la password nel campo "secret"). */
    val usesUser get() = this == TRANSMISSION || this == QBITTORRENT || this == NZBGET
    val isDownloadClient get() = this == TRANSMISSION || this == QBITTORRENT || this == SABNZBD || this == NZBGET || this == DELUGE

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: TRANSMISSION }
}

/** Service token di Cloudflare Access riutilizzabile da piu' profili. */
data class CfToken(val id: String, val name: String, val clientId: String, val clientSecret: String) {
    fun toJson() = JSONObject().put("id", id).put("name", name).put("clientId", clientId).put("clientSecret", clientSecret)
    fun headers() = mapOf("CF-Access-Client-Id" to clientId, "CF-Access-Client-Secret" to clientSecret)
    companion object {
        fun fromJson(o: JSONObject) = CfToken(o.getString("id"), o.getString("name"), o.getString("clientId"), o.getString("clientSecret"))
    }
}

/**
 * Un'istanza di servizio. Solo HTTPS.
 * `secret` = password (Transmission) oppure API key (Sonarr/Radarr).
 * `headers` = header manuali; `cfTokenId` = riferimento a un token condiviso (ha la precedenza sugli header omonimi).
 */
data class Profile(
    val id: String,
    val name: String,
    val type: ServiceType,
    val baseUrl: String,
    val user: String = "",
    val secret: String = "",
    val headers: Map<String, String> = emptyMap(),
    val cfTokenId: String? = null,
    val pin: String? = null,    // impronta SHA-256 (hex) del certificato fissato (TOFU)
    val caPem: String? = null,  // CA personale (PEM) usata come unica radice di fiducia per questo profilo
    val allowHttp: Boolean = false, // consente http:// (solo verso la rete locale, imposto da Http.client)
    val lanUrl: String? = null, // indirizzo alternativo in rete locale: usato se raggiungibile, altrimenti baseUrl (stessa fiducia TLS del servizio)
    val mac: String? = null,    // MAC del server per Wake-on-LAN (formato AA:BB:CC:DD:EE:FF)
) {
    /** Copia con gli header del token condiviso gia' uniti: e' questa che si passa ai client di rete. */
    fun resolved(tokens: List<CfToken>): Profile {
        val t = cfTokenId?.let { id -> tokens.firstOrNull { it.id == id } } ?: return this
        return copy(headers = headers + t.headers())
    }

    fun toJson() = JSONObject().put("id", id).put("name", name).put("type", type.key)
        .put("baseUrl", baseUrl).put("user", user).put("secret", secret).put("headers", JSONObject(headers))
        .apply { cfTokenId?.let { put("cfTokenId", it) }; pin?.let { put("pin", it) }; caPem?.let { put("caPem", it) }; if (allowHttp) put("allowHttp", true); lanUrl?.let { put("lanUrl", it) }; mac?.let { put("mac", it) } }

    companion object {
        fun fromJson(o: JSONObject) = Profile(o.getString("id"), o.getString("name"), ServiceType.of(o.getString("type")),
            o.getString("baseUrl"), o.optString("user"), o.optString("secret"),
            o.optJSONObject("headers")?.let { h -> h.keys().asSequence().associateWith { k -> h.getString(k) } } ?: emptyMap(),
            o.optString("cfTokenId").ifBlank { null }, o.optString("pin").ifBlank { null }, o.optString("caPem").ifBlank { null }, o.optBoolean("allowHttp"),
            o.optString("lanUrl").ifBlank { null }, o.optString("mac").ifBlank { null })

        fun listToJson(l: List<Profile>) = JSONArray().also { a -> l.forEach { a.put(it.toJson()) } }.toString()
        fun listFromJson(s: String): List<Profile> {
            val a = JSONArray(s)
            return List(a.length()) { fromJson(a.getJSONObject(it)) }
        }

        /** MAC in formato AA:BB:CC:DD:EE:FF, oppure null se non e' un MAC valido (accetta ':' '-' '.' o nessun separatore). */
        fun normalizeMac(raw: String): String? {
            val h = raw.trim().filter { it != ':' && it != '-' && it != '.' && !it.isWhitespace() }
            if (h.length != 12 || !h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
            return h.uppercase().chunked(2).joinToString(":")
        }

        private val FORBIDDEN_HEADERS = setOf("host", "content-length", "transfer-encoding", "connection", "upgrade", "te", "trailer", "proxy-authorization")
        private val HEADER_NAME = Regex("^[A-Za-z0-9!#$%&'*+.^_`|~-]+$")

        /** Header personalizzati da testo "Nome: valore" (uno per riga). Restituisce (mappa, errore); l'errore e' null se tutto e' valido. */
        fun parseHeaderLines(text: String): Pair<Map<String, String>, String?> {
            val out = linkedMapOf<String, String>()
            for ((i, raw) in text.lines().withIndex()) {
                val line = raw.trim(); if (line.isEmpty()) continue
                val c = line.indexOf(':')
                if (c <= 0) return emptyMap<String, String>() to tr(R.string.t_riga_usa_il_formato_nome_valore_e157, i + 1)
                val name = line.substring(0, c).trim(); val value = line.substring(c + 1).trim()
                if (!HEADER_NAME.matches(name)) return emptyMap<String, String>() to tr(R.string.t_riga_nome_header_non_valido_57d4, i + 1)
                if (name.lowercase() in FORBIDDEN_HEADERS) return emptyMap<String, String>() to tr(R.string.t_riga_l_header_non_si_puo_impostare_8dbc, i + 1, name)
                if (value.any { it.code < 32 && it != '\t' || it.code == 127 }) return emptyMap<String, String>() to tr(R.string.t_riga_valore_non_valido_5918, i + 1)
                out[name] = value
            }
            return out to null
        }

        /** Restituisce l'URL normalizzato, oppure null se non valido. http:// e' accettato solo con [allowHttp]. */
        fun validateUrl(raw: String, allowHttp: Boolean = false): String? {
            val u = raw.trim().trimEnd('/')
            val https = u.startsWith("https://", ignoreCase = true) && u.length > 8
            val http = allowHttp && u.startsWith("http://", ignoreCase = true) && u.length > 7
            if (!(https || http) || u.any { it.isWhitespace() }) return null
            return u
        }
    }
}

/** Tutto cio' che e' segreto e viene cifrato: profili e token condivisi. */
data class Vault(val profiles: List<Profile> = emptyList(), val tokens: List<CfToken> = emptyList()) {
    fun toJson(): String = JSONObject().put("v", 2)
        .put("profiles", JSONArray().also { a -> profiles.forEach { a.put(it.toJson()) } })
        .put("tokens", JSONArray().also { a -> tokens.forEach { a.put(it.toJson()) } }).toString()

    companion object {
        /** Accetta anche il formato precedente (solo lista di profili). */
        fun fromJson(s: String): Vault {
            if (s.trimStart().startsWith("[")) return Vault(Profile.listFromJson(s))
            val o = JSONObject(s)
            val pa = o.optJSONArray("profiles") ?: JSONArray()
            val ta = o.optJSONArray("tokens") ?: JSONArray()
            return Vault(List(pa.length()) { Profile.fromJson(pa.getJSONObject(it)) },
                List(ta.length()) { CfToken.fromJson(ta.getJSONObject(it)) })
        }
    }
}
