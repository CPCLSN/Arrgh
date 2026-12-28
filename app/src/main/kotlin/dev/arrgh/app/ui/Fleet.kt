package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import dev.arrgh.app.ui.theme.numeric
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap

// ---------------------------------------------------------------------------------------------------------------
// Titoli e tempi leggibili (puri, testati)
// ---------------------------------------------------------------------------------------------------------------

private val EP_SXE = Regex("""(?i)(?<![a-z0-9])s(\d{1,2})[ ._-]?e(\d{1,3})(?!\d)""")
private val EP_NX = Regex("""(?i)(?<![a-z0-9])(\d{1,2})x(\d{2,3})(?![a-z0-9])""")
private val SEASON_S = Regex("""(?i)(?<![a-z0-9])s(\d{1,2})(?![0-9e])""")
private val SEASON_WORD = Regex("""(?i)(?<![a-z0-9])(?:season|stagione)[ ._-]?(\d{1,2})(?!\d)""")

/**
 * Titolo pulito di un release: "Severance.S02E10.1080p..." -> "Severance · 2x10", "Dark.S03.COMPLETE..." -> "Dark · Stagione 3",
 * "The.Wild.Robot.2024.2160p..." -> "The Wild Robot". Con una copertina abbinata si usa il suo titolo (scritto bene).
 */
internal fun prettyTitle(raw: String, coverTitle: String? = null): String {
    // nome che non sembra un film o una serie (niente anno, episodio o sigle tecniche): resta com'e', con i punti tra cifre ("Ubuntu 24.04.1")
    val plain = raw.replace(Regex("(?i)\\.(mkv|mp4|avi|m4v|iso|zip)$"), "")
    val c = CoverNames.clean(plain)
    if (coverTitle.isNullOrBlank() && !c.isSeries && c.year == null && CoverNames.norm(c.title) == CoverNames.norm(plain))
        return plain.replace(Regex("(?<!\\d)\\.|\\.(?!\\d)"), " ").replace(Regex("\\s+"), " ").trim()
    val base = coverTitle?.takeIf { it.isNotBlank() } ?: c.title.ifBlank { raw }
    val ep = EP_SXE.find(raw)?.let { "${it.groupValues[1].toInt()}x${"%02d".format(it.groupValues[2].toInt())}" }
        ?: EP_NX.find(raw)?.let { "${it.groupValues[1].toInt()}x${"%02d".format(it.groupValues[2].toInt())}" }
        ?: (SEASON_S.find(raw) ?: SEASON_WORD.find(raw))?.let { tr(R.string.n_stagione, it.groupValues[1].toInt()) }
    return if (ep != null && c.isSeries) "$base · $ep" else base
}

/** Tempo rimanente breve: "45 s", "12 min", "1 h 05", "3 g". Vuoto se sconosciuto. */
internal fun etaShort(sec: Long): String = when {
    sec < 0 -> ""
    sec < 60 -> "$sec s"
    sec < 3600 -> "${sec / 60} min"
    sec < 86_400 -> "${sec / 3600} h %02d".format(sec % 3600 / 60)
    else -> "${sec / 86_400} g"
}

/** "arriva alle 21:34" / "arriva domani alle 07:10" / "arriva tra 3 g"; null se il tempo rimanente non e' noto. */
internal fun arrivalLabel(etaSec: Long, now: ZonedDateTime = ZonedDateTime.now()): String? {
    if (etaSec < 0) return null
    val at = now.plusSeconds(etaSec)
    val hm = "%02d:%02d".format(at.hour, at.minute)
    val days = java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), at.toLocalDate())
    return when (days) { 0L -> tr(R.string.n_arriva_alle, hm); 1L -> tr(R.string.n_arriva_domani, hm); else -> tr(R.string.t_arriva_tra_g_08f8, days) }
}

// ---------------------------------------------------------------------------------------------------------------
// Copertine dei download: cache di processo, un solo tentativo per titolo
// ---------------------------------------------------------------------------------------------------------------

/**
 * Copertine abbinate ai download (tutti i client). Chiave: hash per i torrent (la stessa della schermata Transmission, quindi
 * gli abbinamenti si condividono), "nzb:<nome>" per l'usenet. Le mancate corrispondenze restano in memoria fino alla chiusura
 * dell'app: cambiare scheda non rifa' le ricerche (ogni ricerca costa fino a 4 richieste a Radarr/Sonarr).
 */
internal object CoverCache {
    val refs = mutableStateMapOf<String, CoverRef>()
    private val misses: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val busy: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun key(i: DlItem) = if (i.kind == DlKind.TORRENT) i.id.lowercase() else "nzb:" + i.name
    fun key(t: Torrent) = t.hash.lowercase()
    fun known(k: String) = k in refs || k in misses

    /** Prima le preferenze (abbinamenti salvati), poi un solo tentativo automatico; i risultati si salvano. */
    suspend fun ensure(ctx: Context, finder: CoverFinder, wanted: List<Pair<String, String>>) {
        for ((k, name) in wanted) {
            if (known(k) || !busy.add(k)) continue
            try {
                val saved = Covers.load(ctx, k)
                if (saved != null) { refs[k] = saved; continue }
                if (!finder.available) continue
                val found = withContext(Dispatchers.IO) { runCatching { finder.auto(name) }.getOrNull() }
                if (found != null) { Covers.save(ctx, k, found); refs[k] = found } else misses.add(k)
            } finally { busy.remove(k) }
        }
    }

    fun put(ctx: Context, k: String, ref: CoverRef) { Covers.save(ctx, k, ref); refs[k] = ref; misses.remove(k) }
}

/** Copertine dei download indicati, caricate pigramente (solo quelle richieste, una alla volta). */
@Composable
internal fun rememberDlCovers(items: List<DlItem>, finder: CoverFinder?): Map<String, CoverRef> {
    val ctx = LocalContext.current
    val wanted = items.map { CoverCache.key(it) to it.name }
    LaunchedEffect(wanted.map { it.first }, finder) { if (finder != null) CoverCache.ensure(ctx, finder, wanted) }
    return CoverCache.refs
}

@Composable
internal fun rememberCoverFinder(radarr: Profile?, sonarr: Profile?): CoverFinder? = remember(radarr, sonarr) {
    CoverFinder(radarr?.let { RadarrClient(it) }, sonarr?.let { SonarrClient(it) }).takeIf { it.available }
}

// ---------------------------------------------------------------------------------------------------------------
// Servizi: sigla e colore, stato con il perche'
// ---------------------------------------------------------------------------------------------------------------

internal fun typeShort(t: ServiceType) = when (t) {
    ServiceType.TRANSMISSION -> "TR"; ServiceType.QBITTORRENT -> "qB"; ServiceType.DELUGE -> "DE"; ServiceType.SABNZBD -> "SAB"; ServiceType.NZBGET -> "NZB"
    ServiceType.SONARR -> "SO"; ServiceType.RADARR -> "RA"; ServiceType.PROWLARR -> "PR"; ServiceType.SEERR -> "SE"; ServiceType.TAUTULLI -> "TA"
}

/** Colore di riconoscimento del tipo di servizio (sigle, etichette della fonte). Nel chiaro e' scurito per il contrasto (>= 4.5:1 sul fondo). */
@Composable
internal fun typeColor(t: ServiceType): Color {
    val dark = ArrghTheme.status.dark
    return when (t) {
        ServiceType.TRANSMISSION -> if (dark) Color(0xFFFF8A7A) else Color(0xFFA8352A)
        ServiceType.QBITTORRENT -> if (dark) Color(0xFF7CC4FF) else Color(0xFF1F5F9A)
        ServiceType.DELUGE -> if (dark) Color(0xFF5CD6D6) else Color(0xFF0B6E73)
        ServiceType.SABNZBD -> if (dark) Color(0xFFFFD75E) else Color(0xFF7A5A00)
        ServiceType.NZBGET -> if (dark) Color(0xFF4ADE9B) else Color(0xFF0B7148)
        ServiceType.SONARR -> if (dark) Color(0xFF6AB0FF) else Color(0xFF1A5296)
        ServiceType.RADARR -> if (dark) Color(0xFFFFC93C) else Color(0xFF7A5A00)
        ServiceType.PROWLARR -> if (dark) Color(0xFFFF9A4A) else Color(0xFF9A4F00)
        ServiceType.SEERR -> if (dark) Color(0xFFB79CFF) else Color(0xFF5B3FB0)
        ServiceType.TAUTULLI -> if (dark) Color(0xFFE5A00D) else Color(0xFF7A5200)
    }
}

/** Sigla del servizio in un riquadro tinto (registro di bordo). */
@Composable
internal fun TypeBadge(t: ServiceType, modifier: Modifier = Modifier) {
    val c = typeColor(t)
    Box(modifier.size(32.dp).clip(MaterialTheme.shapes.extraSmall).background(c.copy(alpha = if (ArrghTheme.status.dark) 0.16f else 0.12f)), Alignment.Center) {
        Text(typeShort(t), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black, color = c, maxLines = 1)
    }
}

/** Etichetta piccola della fonte (SEERR, SONARR, "Casa · TR"): testo nel colore del tipo su velo tenue. */
@Composable
internal fun SourceTag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(text, modifier.clip(MaterialTheme.shapes.extraSmall).background(color.copy(alpha = if (ArrghTheme.status.dark) 0.15f else 0.10f))
        .padding(horizontal = 6.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

internal fun healthLabel(h: Health) = when (h) { Health.CHECKING -> tr(R.string.x_controllo_min); Health.OK -> "ok"; Health.DOWN -> tr(R.string.t_non_risponde_3b67) }

@Composable
internal fun healthColor(h: Health) = when (h) { Health.CHECKING -> ArrghTheme.status.neutral; Health.OK -> ArrghTheme.status.ok; Health.DOWN -> ArrghTheme.status.error }

/**
 * Pallino di salute con parola. Se c'e' un perche' (errore, anche isolato) l'area diventa toccabile (48dp) e apre il motivo.
 * [extra] = testo informativo prima dello stato (es. "2 attivi").
 */
@Composable
internal fun HealthMark(p: Profile, hub: Hub, extra: String?, onExplain: () -> Unit) {
    val h = hub.health(p.id)
    val why = hub.reason(p.id)
    val c = healthColor(h)
    val label = when { h == Health.DOWN -> healthLabel(h); h == Health.CHECKING -> healthLabel(h); why != null -> "instabile"; else -> extra }
    val m = if (why != null) Modifier.heightIn(min = Space.touch).clip(MaterialTheme.shapes.small)
        .clickable(role = Role.Button, onClickLabel = tr(R.string.t_mostra_il_motivo_2ef2), onClick = onExplain)
        .semantics(mergeDescendants = true) { contentDescription = tr(R.string.t_tocca_per_il_motivo_81c0, p.name, label ?: healthLabel(h)) }
    else Modifier.heightIn(min = Space.touch).semantics(mergeDescendants = true) { contentDescription = "${p.name}: ${listOfNotNull(extra, healthLabel(h)).joinToString(", ")}" }
    Row(m.padding(horizontal = Space.s), verticalAlignment = Alignment.CenterVertically) {
        if (label != null) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                color = if (h == Health.DOWN) c else if (why != null || extra?.contains("error") == true) ArrghTheme.status.warn else MaterialTheme.colorScheme.outline)
            Spacer(Modifier.width(6.dp))
        }
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (h == Health.OK && why != null) ArrghTheme.status.warn else c))
    }
}

/** Il perche' di un servizio che non risponde, con "Riprova ora" (un controllo subito) e accesso alla sua pagina. */
@Composable
internal fun ServiceProblemDialog(p: Profile, hub: Hub, onDismiss: () -> Unit, onOpen: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val h = hub.health(p.id)
    val why = hub.reason(p.id)
    val busy = hub.retrying[p.id] == true
    AlertDialog(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = { Icon(if (h == Health.OK) YIcons.CheckCircle else YIcons.Warning, null, tint = healthColor(h)) },
        title = { Text(p.name, style = MaterialTheme.typography.titleLarge) },
        text = { ServiceProblemBody(p, hub) },
        confirmButton = { TextButton(onClick = { scope.launch { hub.checkOne(p.id) } }, enabled = !busy) { Text(if (busy) tr(R.string.t_controllo_8f43) else tr(R.string.t_riprova_ora_809e)) } },
        dismissButton = {
            Row {
                if (onOpen != null) TextButton(onClick = { onDismiss(); onOpen() }) { Text(stringResource(R.string.s_apri)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_chiudi)) }
            }
        })
}

// ---------------------------------------------------------------------------------------------------------------
// Copertina con segnaposto
// ---------------------------------------------------------------------------------------------------------------

private val COVER_TINTS = listOf(
    0xFFC9853A to 0xFF5B2A12, 0xFF173B57 to 0xFF0D1B2A, 0xFF2F6B4F to 0xFF123425, 0xFF8B2D3B to 0xFF3A0F1B,
    0xFF5F5AA8 to 0xFF28204F, 0xFF2A2A46 to 0xFF0F0F1D, 0xFF3E7A8C to 0xFF173C47, 0xFFA24F8A to 0xFF47183F,
    0xFF4B6B2A to 0xFF1F2D10, 0xFFC43D2E to 0xFF5A130C, 0xFF2C5D9E to 0xFF10264A,
)

/** Iniziali per il segnaposto: prime lettere delle prime due parole significative. */
internal fun coverInitials(title: String): String =
    title.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() && it.lowercase() !in setOf("il", "lo", "la", "i", "gli", "le", "the", "a", "an", "l") }
        .take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { title.take(1).uppercase() }

/**
 * Copertina: immagine caricata pigramente (Coil, solo quando la riga e' a schermo) sopra un segnaposto elegante e stabile
 * per titolo (sfumatura scura come nel mockup + iniziali), cosi' l'elenco non "salta" e senza immagine resta ordinato.
 */
@Composable
internal fun CoverArt(url: String?, loader: coil.ImageLoader?, title: String, modifier: Modifier = Modifier, dim: Boolean = false, media: Boolean = true) {
    // non e' un film ne' una serie (ISO, archivi, programmi): niente finta locandina con le iniziali, solo l'icona del file su fondo neutro
    if (!media) {
        Box(modifier.clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
            Icon(YIcons.File, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (dim) 0.5f else 0.9f))
        }
        return
    }
    val (a, b) = COVER_TINTS[(title.lowercase().hashCode() and 0x7fffffff) % COVER_TINTS.size]
    Box(modifier.clip(MaterialTheme.shapes.extraSmall)
        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(a), Color(b))))) {
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
        Text(coverInitials(title), Modifier.align(Alignment.Center), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        if (url != null && loader != null) coil.compose.AsyncImage(model = url, imageLoader = loader, contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize())
        if (dim) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.35f)))
    }
}

/** Corpo del dialogo del perche' (stato, ultimo errore, regola dei due errori), separato per le anteprime. */
@Composable
internal fun ServiceProblemBody(p: Profile, hub: Hub) {
    val h = hub.health(p.id)
    val why = hub.reason(p.id)
    val busy = hub.retrying[p.id] == true
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(when (h) { Health.OK -> "Risponde"; Health.DOWN -> "Non risponde"; Health.CHECKING -> tr(R.string.t_controllo_in_corso_b0ca) },
                        when (h) { Health.OK -> Tone.Ok; Health.DOWN -> Tone.Error; Health.CHECKING -> Tone.Neutral })
                    Spacer(Modifier.width(Space.s))
                    Text(p.type.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (why != null) {
                    Text(if (h == Health.OK) tr(R.string.t_ultimo_errore_isolato_il_servizio_18bd) else tr(R.string.t_ultimo_errore_ad1c), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(why, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(Space.m))
                } else Text(stringResource(R.string.s_nessun_errore_registrato), style = MaterialTheme.typography.bodyMedium)
                Text(tr(R.string.y_due_errori),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
}


private val MEDIA_HINT = Regex("(?i)(\\b(19|20)\\d{2}\\b|\\bS\\d{1,2}(E\\d{1,3})?\\b|\\b\\d{1,2}x\\d{2}\\b|\\b(480|576|720|1080|2160)p\\b|\\b(web-?dl|webrip|bluray|bdrip|hdtv|remux|x26[45]|hevc)\\b|stagion[ei]|season)")

/** Il nome sembra un film o una serie (anno, episodio, risoluzione, sorgente): solo allora ha senso una locandina. */
internal fun looksLikeMedia(raw: String): Boolean = MEDIA_HINT.containsMatchIn(raw.replace('.', ' ').replace('_', ' '))

/** Titolo e nome del release dicono la stessa cosa (a meno di punteggiatura): la riga in monospazio sarebbe un doppione. */
internal fun sameName(title: String, raw: String): Boolean {
    fun n(x: String) = x.lowercase().replace(Regex("[^a-z0-9]"), "")
    return n(title) == n(raw) || n(title) == n(raw.replace(Regex("(?i)\\.(mkv|mp4|avi|m4v|iso|zip)$"), ""))
}


/**
 * "In arrivo": il download piu' avanti in cima alla lista, in grande. Fondo = la sua copertina sfocata con un velo scuro e la
 * tinta della sezione; locandina, titolo, barra spessa, percentuale grande, velocita' e ora di arrivo. Solo se qualcosa scarica.
 */
@Composable
internal fun DownloadHero(title: String, progress: Float, rate: Long, etaSec: Long, poster: String?, loader: coil.ImageLoader?, others: Int,
                          modifier: Modifier = Modifier, media: Boolean = true, onPause: (() -> Unit)? = null, onClick: () -> Unit = {}) {
    val tint = dev.arrgh.app.ui.theme.ArrghTheme.tint
    val shape = MaterialTheme.shapes.large
    val pct = "%.0f".format(progress * 100)
    val arrival = arrivalLabel(etaSec)
    Box(modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .border(1.dp, Brush.verticalGradient(listOf(tint.copy(alpha = 0.55f), tint.copy(alpha = 0.08f))), shape)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = tr(R.string.n_in_arrivo_desc, title, pct, rateShort(rate), arrival?.let { ", $it" } ?: "") }) {
        if (poster != null && loader != null) coil.compose.AsyncImage(model = poster, imageLoader = loader, contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.matchParentSize().graphicsLayer { scaleX = 1.3f; scaleY = 1.3f; alpha = 0.55f }.blur(26.dp))
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.78f)))))
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(tint.copy(alpha = 0.30f), Color.Transparent),
            start = androidx.compose.ui.geometry.Offset.Zero, end = androidx.compose.ui.geometry.Offset(600f, 400f))))
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverArt(poster, loader, title, Modifier.width(64.dp).height(96.dp).border(1.dp, Color.White.copy(alpha = 0.18f), MaterialTheme.shapes.extraSmall), media = media)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.b_in_arrivo) + if (others > 0) " · +$others" else "", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.4.sp, color = tint)
                    // la riga di questo download non si ripete sotto: la pausa sta qui
                    if (onPause != null) IconAction(YIcons.Pause, tr(R.string.t_metti_in_pausa_2562, title), onPause, tint = Color.White)
                }
                Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.7f), tint))))
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(pct, color = Color.White, fontSize = 26.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge.numeric())
                    Text("%", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("\u2193 ${rateShort(rate)}", color = Color.White, style = MaterialTheme.typography.labelLarge.numeric(), fontWeight = FontWeight.Bold)
                        arrival?.let { Text(it, color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
    }
}
