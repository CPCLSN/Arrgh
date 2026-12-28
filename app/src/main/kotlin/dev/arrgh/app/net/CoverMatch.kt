package dev.arrgh.app.net

import org.json.JSONObject
import java.text.Normalizer

/** Nome di un release ripulito: titolo, anno (film) o indizio di serie (S01E02, "Season 3"...). */
data class CleanName(val title: String, val year: Int?, val isSeries: Boolean, val alts: List<String> = emptyList())

/** Copertina abbinata a un torrent. poster e' sempre un URL remoto (TMDB/TVDB), cosi' non serve autenticazione. */
data class CoverRef(val title: String, val year: Int, val poster: String?, val kind: String, val manual: Boolean = false) {
    fun toJson(): JSONObject = JSONObject().put("t", title).put("y", year).put("p", poster ?: JSONObject.NULL).put("k", kind).put("m", manual)
    companion object {
        fun fromJson(o: JSONObject) = CoverRef(o.optString("t"), o.optInt("y"), if (o.isNull("p")) null else o.optString("p"), o.optString("k"), o.optBoolean("m"))
    }
}

object CoverNames {
    private val STOP = Regex("""(?i)(?<![a-z0-9])(s\d{1,2}(e\d{1,3})?|\d{1,2}x\d{2}|season|stagione|complete|ita|eng|multi|dubbed|(480|576|720|1080|2160)[pi]|4k|uhd|web[- ]?dl|web[- ]?rip|webrip|blu[- ]?ray|bdrip|brrip|dvdrip|hdtv|hdrip|remux|x26[45]|h[. ]?26[45]|hevc|avc|xvid|hdr10?|dv|proper|repack|extended|unrated|remastered)(?![a-z0-9])""")
    private val YEAR = Regex("""(?<![0-9])(19[2-9]\d|20[0-4]\d)(?![0-9])""")
    private val SERIES = Regex("""(?i)(?<![a-z0-9])(s\d{1,2}(e\d{1,3})?|\d{1,2}x\d{2}|season|stagione)(?![a-z0-9])""")

    fun clean(raw: String): CleanName {
        var s = raw.replace(Regex("(?i)\\.(mkv|mp4|avi|m4v)$"), "").replace(Regex("""^\s*(\[[^\]]*]\s*)+"""), "").replace('.', ' ').replace('_', ' ')
        val isSeries = SERIES.containsMatchIn(s)
        // l'anno taglia il titolo solo se non e' all'inizio ("2012" o "1917" sono titoli)
        val ym = YEAR.findAll(s).firstOrNull { it.range.first > 2 }
        val sm = STOP.find(s)
        var cut = s.length
        if (sm != null) cut = minOf(cut, sm.range.first)
        if (ym != null) cut = minOf(cut, ym.range.first)
        val head = s.substring(0, cut)
        fun tidy(x: String) = x.replace(Regex("""[\[\](){}\-]+"""), " ").replace(Regex("\\s+"), " ").trim()
        val title = tidy(head)
        // titoli doppi tipo "The Witch - The VVitch ...": ogni parte separata da " - " e' un titolo alternativo
        val alts = head.split(Regex("""\s[-–]\s""")).map { tidy(it) }.filter { it.length >= 2 && it != title }
        return CleanName(title.ifBlank { tidy(s) }, ym?.value?.toInt(), isSeries, alts)
    }

    fun norm(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), "")

    /** Titolo compatibile: uguale, oppure uno e' l'inizio dell'altro (es. "dune" / "dune parte due" NO: serve almeno il 70% della lunghezza). */
    fun titleMatches(wanted: String, candidate: String): Boolean {
        val a = norm(wanted); val b = norm(candidate)
        if (a.length < 2 || b.length < 2) return false
        if (a == b) return true
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return long.startsWith(short) && short.length >= 0.7 * long.length
    }

    /** Il candidato corrisponde al titolo ripulito o a uno dei titoli alternativi. */
    fun matchesAny(c: CleanName, candidate: String) = (listOf(c.title) + c.alts).any { titleMatches(it, candidate) }

    fun yearOk(wanted: Int?, candidate: Int) = wanted == null || candidate <= 0 || kotlin.math.abs(wanted - candidate) <= 1

    /** Poster remoto di un oggetto Radarr/Sonarr (libreria o lookup). */
    fun remotePoster(o: JSONObject): String? {
        o.optJSONArray("images")?.let { a ->
            for (i in 0 until a.length()) {
                val im = a.getJSONObject(i)
                if (im.optString("coverType") == "poster" && im.optString("remoteUrl").startsWith("https://")) return im.optString("remoteUrl")
            }
        }
        return o.optString("remotePoster").takeIf { it.startsWith("https://") }
    }
}

/** Trova la copertina di un torrent interrogando i tuoi Radarr/Sonarr (nessuna chiave TMDB, nessun servizio nuovo). */
class CoverFinder(private val radarr: RadarrClient?, private val sonarr: SonarrClient?) {
    val available get() = radarr != null || sonarr != null

    private fun movieRef(m: Movie) = CoverRef(m.title, m.year, CoverNames.remotePoster(m.raw), "movie")
    private fun seriesRef(s: Series) = CoverRef(s.title, s.year, CoverNames.remotePoster(s.raw), "series")

    /** Abbinamento automatico: 1) riconoscimento del nome (libreria), 2) ricerca per titolo con controllo di titolo e anno. */
    fun auto(releaseName: String): CoverRef? {
        val c = CoverNames.clean(releaseName)
        val order = if (c.isSeries) listOf("series", "movie") else listOf("movie", "series")
        for (kind in order) {
            val ref = when (kind) { "movie" -> autoMovie(releaseName, c); else -> autoSeries(releaseName, c) }
            if (ref?.poster != null) return ref
        }
        return null
    }

    private fun autoMovie(name: String, c: CleanName): CoverRef? {
        val r = radarr ?: return null
        if (c.isSeries) return null
        runCatching { r.parseTitle(name) }.getOrNull()?.takeIf { it.id > 0 && CoverNames.matchesAny(c, it.title) }?.let { return movieRef(it) }
        for (name0 in listOf(c.title) + c.alts) {
            val term = if (c.year != null) "$name0 ${c.year}" else name0
            val hit = runCatching { r.lookup(term) }.getOrNull().orEmpty().firstOrNull { m -> CoverNames.yearOk(c.year, m.year) && CoverNames.matchesAny(c, m.title) }
            if (hit != null) return movieRef(hit)
        }
        return null
    }

    private fun autoSeries(name: String, c: CleanName): CoverRef? {
        val s = sonarr ?: return null
        runCatching { s.parseTitle(name) }.getOrNull()?.takeIf { it.id > 0 && CoverNames.matchesAny(c, it.title) }?.let { return seriesRef(it) }
        for (name0 in listOf(c.title) + c.alts) {
            val hit = runCatching { s.lookup(name0) }.getOrNull().orEmpty().firstOrNull { CoverNames.matchesAny(c, it.title) }
            if (hit != null) return seriesRef(hit)
        }
        return null
    }

    /** Ricerca libera per l'abbinamento manuale: film e serie insieme. */
    fun search(term: String): List<CoverRef> {
        val out = mutableListOf<CoverRef>()
        radarr?.let { r -> runCatching { r.lookup(term) }.getOrNull().orEmpty().take(8).forEach { out += movieRef(it) } }
        sonarr?.let { s -> runCatching { s.lookup(term) }.getOrNull().orEmpty().take(8).forEach { out += seriesRef(it) } }
        return out
    }
}
