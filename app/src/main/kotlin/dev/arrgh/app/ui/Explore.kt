package dev.arrgh.app.ui

import dev.arrgh.app.appLocale
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.Http
import dev.arrgh.app.net.PlexPopular
import dev.arrgh.app.net.SeerrClient
import dev.arrgh.app.net.SeerrDetail
import dev.arrgh.app.net.SeerrResult
import dev.arrgh.app.net.TautulliClient
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.Space
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * Esplora: i titoli del momento (da Seerr, che li chiede a TMDB), i piu' visti sul tuo Plex (Tautulli),
 * la ricerca di cose nuove da richiedere; poi Release (Prowlarr) e Richieste da approvare (Seerr).
 * Il telefono parla solo con i tuoi servizi; le locandine arrivano da TMDB come quelle dei download.
 */

/** Sezioni della scheda Esplora, nell'ordine, secondo i servizi configurati. */
internal fun exploreTabs(prowlarr: Boolean, seerr: Boolean, tautulli: Boolean): List<String> = buildList {
    if (seerr || tautulli) add(tr(R.string.t_scopri_b978)); if (prowlarr) add("Release"); if (seerr) add(tr(R.string.t_richieste_2776))
}

/** Una fila di Esplora: titoli da Seerr oppure i piu' visti su Plex. */
internal class ExploreRow(val key: String, val title: String, val sub: String? = null,
                          val seerr: List<SeerrResult> = emptyList(), val plex: List<PlexPopular> = emptyList())

/** Etichetta d'angolo dallo stato Seerr del titolo (5 disponibile, 4 in parte, 3 in lavorazione, 2 in attesa). */
internal fun seerrBadge(status: Int): Pair<String, Tone>? = when {
    status >= 5 -> tr(R.string.b_su_plex) to Tone.Ok
    status == 4 -> tr(R.string.x_in_parte) to Tone.Ok
    status == 3 -> tr(R.string.b_richiesto) to Tone.Active
    status == 2 -> tr(R.string.x_in_attesa) to Tone.Warn
    else -> null
}

/** Le liste cambiano poco: tenute in memoria 10 minuti, cosi' passare da una scheda all'altra non ricarica tutto. */
private object ExploreCache { var key = ""; var at = 0L; var rows: List<ExploreRow> = emptyList() }
private const val CACHE_MS = 10 * 60_000L

internal suspend fun loadExplore(sc: SeerrClient?, tc: TautulliClient?, hiddenSections: Set<String>): Pair<List<ExploreRow>, String?> = coroutineScope {
    val errs = java.util.concurrent.ConcurrentLinkedQueue<String>()
    fun <T> safe(b: () -> T): T? = try { b() } catch (e: CancellationException) { throw e } catch (e: Exception) { errs += (e.message ?: e.javaClass.simpleName); null }
    fun disc(path: String) = async(Dispatchers.IO) { sc?.let { c -> safe { c.discover(path) } } }
    val trend = disc("trending"); val movies = disc("movies"); val tv = disc("tv"); val up = disc("movies/upcoming")
    val plex = async(Dispatchers.IO) { tc?.let { c -> safe { c.popular(30, 10) } }?.filter { it.sectionId !in hiddenSections } }
    val rows = listOfNotNull(
        trend.await()?.let { ExploreRow("trend", tr(R.string.x_di_tendenza), tr(R.string.t_film_e_serie_di_cui_si_parla_quest_114b), seerr = it) },
        plex.await()?.let { ExploreRow("plex", tr(R.string.t_i_pi_visti_su_plex_c8b4), tr(R.string.t_negli_ultimi_30_giorni_per_numero_d64f), plex = it) },
        movies.await()?.let { ExploreRow("movies", tr(R.string.t_film_popolari_ce7a), seerr = it) },
        tv.await()?.let { ExploreRow("tv", tr(R.string.t_serie_popolari_a12c), seerr = it) },
        up.await()?.let { ExploreRow("up", tr(R.string.t_in_arrivo_al_cinema_fa37), seerr = it) },
    ).filter { it.seerr.isNotEmpty() || it.plex.isNotEmpty() }
    rows to errs.firstOrNull()
}

/** Scheda Esplora: Scopri, Release, Richieste; l'icona a destra apre le preferenze del servizio della sezione. */
@Composable
internal fun ExploreHost(prowlarr: Profile?, seerr: Profile?, taut: Profile?, snack: (String) -> Unit, sel: Int, onSel: (Int) -> Unit) {
    val tabs = exploreTabs(prowlarr != null, seerr != null, taut != null)
    if (tabs.isEmpty()) { SetupNeeded(stringResource(R.string.s_seerr_tautulli_o_prowlarr), YIcons.Explore); return }
    val cur = tabs.getOrNull(sel) ?: tabs.first()
    Column(Modifier.fillMaxSize()) {
        SectionTabs(tabs, tabs.indexOf(cur), onSel, Modifier.padding(start = Space.screen, end = Space.s),
            trailing = { ServicePrefsButton(when (cur) { "Release" -> prowlarr; tr(R.string.t_richieste_2776) -> seerr; else -> seerr ?: taut }) })
        Spacer(Modifier.height(Space.s))
        Box(Modifier.weight(1f)) {
            when (cur) {
                "Release" -> IndexerSearchScreen(prowlarr!!, snack)
                tr(R.string.t_richieste_2776) -> SeerrScreen(seerr!!, snack, withSearch = false)
                else -> DiscoverScreen(seerr, taut, snack)
            }
        }
    }
}

@Composable
internal fun DiscoverScreen(seerr: Profile?, taut: Profile?, snack: (String) -> Unit) {
    val ctx = LocalContext.current
    val sc = remember(seerr) { seerr?.let { SeerrClient(it) } }
    val tc = remember(taut) { taut?.let { TautulliClient(it) } }
    val plain = remember { ImageLoader.Builder(ctx).build() } // TMDB: nessuna credenziale
    val tautLoader = remember(taut) { taut?.let { t -> ImageLoader.Builder(ctx).callFactory { Http.client(t) }.build() } }
    val scope = rememberCoroutineScope()
    val key = "${seerr?.id}|${taut?.id}|${PlexFilter.version}"
    val fresh = ExploreCache.key == key && System.currentTimeMillis() - ExploreCache.at < CACHE_MS
    var rows by remember(key) { mutableStateOf(if (fresh) ExploreCache.rows else null) }
    var err by remember(key) { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var q by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SeerrResult>?>(null) }
    var open by remember { mutableStateOf<SeerrResult?>(null) }
    LaunchedEffect(key, tick) {
        if (rows != null && tick == 0) return@LaunchedEffect
        val hidden = taut?.let { PlexFilter.hidden(ctx, it.id) } ?: emptySet()
        val (r, e) = loadExplore(sc, tc, hidden)
        rows = r; err = e
        if (r.isNotEmpty()) { ExploreCache.key = key; ExploreCache.at = System.currentTimeMillis(); ExploreCache.rows = r }
    }
    fun go() {
        val c = sc ?: return
        if (q.isBlank()) { results = null; return }
        scope.launch { try { results = withContext(Dispatchers.IO) { c.search(q.trim()) } } catch (e: CancellationException) { throw e } catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) } }
    }
    // dopo una richiesta: aggiorna l'etichetta del titolo ovunque compaia
    fun mark(r: SeerrResult) {
        fun List<SeerrResult>.fix() = map { if (it.tmdbId == r.tmdbId && it.isSeries == r.isSeries) it.copy(mediaStatus = r.mediaStatus) else it }
        rows = rows?.map { row -> if (row.seerr.isEmpty()) row else ExploreRow(row.key, row.title, row.sub, row.seerr.fix(), row.plex) }
        results = results?.fix()
        rows?.let { ExploreCache.rows = it }
    }
    open?.let { r -> if (sc != null) DiscoverDetail(r, sc, plain, snack, onDismiss = { open = null }, onChanged = { mark(it) }) }
    DiscoverContent(rows, err, searchable = sc != null, query = q, onQuery = { q = it; if (it.isBlank()) results = null }, onSearch = { go() }, results = results,
        plain = plain, tautLoader = tautLoader, plexUrl = { p -> tc?.imageUrl(p.thumb, 240) }, onRetry = { rows = null; err = null; tick++ }, onOpen = { open = it })
}

/** Contenuto di Scopri senza stato (usato anche dalle anteprime). */
@Composable
internal fun DiscoverContent(rows: List<ExploreRow>?, err: String?, searchable: Boolean, query: String, onQuery: (String) -> Unit, onSearch: () -> Unit,
                             results: List<SeerrResult>?, plain: ImageLoader?, tautLoader: ImageLoader?, plexUrl: (PlexPopular) -> String?,
                             onRetry: () -> Unit, onOpen: (SeerrResult) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (searchable) {
            SearchField(query, onQuery, onSearch, tr(R.string.t_cerca_un_film_o_una_serie_2084), Modifier.padding(horizontal = Space.screen))
            Spacer(Modifier.height(Space.m))
        }
        when {
            results != null -> if (results.isEmpty()) EmptyBox(stringResource(R.string.s_nessun_risultato), YIcons.Search, tr(R.string.t_prova_con_il_titolo_originale_cce4))
                else LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = ListPadding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    gridItems(results, key = { "${it.isSeries}${it.tmdbId}" }) { r -> PosterCard(r, plain, Modifier.fillMaxWidth()) { onOpen(r) } }
                }
            rows == null -> LoadingBox()
            rows.isEmpty() -> if (err != null) Column(Modifier.padding(horizontal = Space.screen)) { ErrorBanner(err, onRetry) }
                else EmptyBox(stringResource(R.string.s_niente_da_mostrare), YIcons.Explore, tr(R.string.t_seerr_e_tautulli_non_hanno_restitu_b0d9))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = Space.xs, bottom = Space.xl)) {
                if (err != null) item("err") {
                    Text(tr(R.string.t_alcune_liste_non_sono_arrivate_057b, err), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Space.screen).padding(bottom = Space.m), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                items(rows, key = { it.key }) { row -> Rail(row, plain, tautLoader, plexUrl, onOpen) }
            }
        }
    }
}

@Composable
private fun Rail(row: ExploreRow, plain: ImageLoader?, tautLoader: ImageLoader?, plexUrl: (PlexPopular) -> String?, onOpen: (SeerrResult) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 26.dp)) {
        Column(Modifier.padding(horizontal = Space.screen).semantics(mergeDescendants = true) {}) {
            Text(row.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp)
            if (row.sub != null) Text(row.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = Space.screen), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                row.plex.isNotEmpty() -> itemsIndexed(row.plex, key = { _, p -> "${p.isSeries}${p.ratingKey}" }) { i, p -> PlexCard(p, i + 1, plexUrl(p), tautLoader) }
                row.key == "trend" -> itemsIndexed(row.seerr, key = { _, r -> "${r.isSeries}${r.tmdbId}" }) { i, r -> WideCard(r, i + 1, plain) { onOpen(r) } }
                else -> items(row.seerr, key = { "${it.isSeries}${it.tmdbId}" }) { r -> PosterCard(r, plain, Modifier.width(112.dp)) { onOpen(r) } }
            }
        }
    }
}

private fun kindYear(r: SeerrResult) = listOf(if (r.isSeries) tr(R.string.t_serie_cd4b) else tr(R.string.t_film_bae9), r.year).filter { it.isNotBlank() }.joinToString(" · ")
private fun stars(v: Double) = if (v > 0) "★ " + "%.1f".format(appLocale(), v) else ""

@Composable
private fun CornerBadge(label: String, tone: Tone, modifier: Modifier = Modifier) {
    val c = toneColor(tone)
    Text(label, modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.62f)).border(1.dp, c.copy(alpha = 0.7f), RoundedCornerShape(50))
        .padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = c, maxLines = 1)
}

@Composable
private fun PosterCard(r: SeerrResult, loader: ImageLoader?, modifier: Modifier, onClick: () -> Unit) {
    val badge = seerrBadge(r.mediaStatus)
    Column(modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClickLabel = tr(R.string.t_apri_la_scheda_d724), onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(r.title, kindYear(r), badge?.first).joinToString(", ") }) {
        Box {
            CoverArt(r.poster, loader, r.title, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
            if (badge != null) CornerBadge(badge.first, badge.second, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Text(r.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
        Text(listOf(kindYear(r), stars(r.vote)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Card larga per "Di tendenza": fondale orizzontale, numero di classifica nella tinta, titolo sopra la sfumatura. */
@Composable
private fun WideCard(r: SeerrResult, rank: Int, loader: ImageLoader?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val badge = seerrBadge(r.mediaStatus)
    Box(Modifier.width(276.dp).height(156.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.02f))), shape)
        .clickable(role = Role.Button, onClickLabel = tr(R.string.t_apri_la_scheda_d724), onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = listOfNotNull("$rank. ${r.title}", kindYear(r), badge?.first).joinToString(", ") }) {
        val url = r.backdrop ?: r.poster
        if (url != null && loader != null) AsyncImage(model = url, imageLoader = loader, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        else CoverArt(null, null, r.title, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.10f), 0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))))
        Text("$rank", Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 6.dp), color = ArrghTheme.tint, fontSize = 30.sp, fontWeight = FontWeight.Black,
            style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 8f)))
        if (badge != null) CornerBadge(badge.first, badge.second, Modifier.align(Alignment.TopEnd).padding(10.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(r.title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(kindYear(r), stars(r.vote)).filter { it.isNotBlank() }.joinToString(" · "), color = Color.White.copy(alpha = 0.78f),
                style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/** Locandina dal tuo Plex con il numero di classifica grande in basso a sinistra. */
@Composable
private fun PlexCard(p: PlexPopular, rank: Int, url: String?, loader: ImageLoader?) {
    val who = if (p.users == 1) tr(R.string.n_persona_1) else tr(R.string.n_persone, p.users)
    Column(Modifier.width(112.dp).semantics(mergeDescendants = true) { contentDescription = tr(R.string.t_visioni_7ccb, rank, p.title, p.plays, who) }) {
        Box {
            CoverArt(url, loader, p.title, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
            Box(Modifier.matchParentSize().clip(MaterialTheme.shapes.small)
                .background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
            Text("$rank", Modifier.align(Alignment.BottomStart).padding(start = 8.dp), color = Color.White, fontSize = 38.sp, lineHeight = 40.sp, fontWeight = FontWeight.Black,
                style = TextStyle(shadow = Shadow(ArrghTheme.tint.copy(alpha = 0.9f), blurRadius = 14f)))
        }
        Text(p.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
        Text(tr(R.string.t_visioni_c14d, p.plays, who), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

/** Scheda di un titolo da Seerr: fondale, trama in italiano, generi, e Richiedi se non c'e' ancora. */
@Composable
private fun DiscoverDetail(r0: SeerrResult, c: SeerrClient, loader: ImageLoader, snack: (String) -> Unit, onDismiss: () -> Unit, onChanged: (SeerrResult) -> Unit) {
    var r by remember(r0) { mutableStateOf(r0) }
    var d by remember(r0) { mutableStateOf<SeerrDetail?>(null) }
    var ask by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(r0) {
        d = try { withContext(Dispatchers.IO) { c.details(r0) } } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        d?.let { if (it.mediaStatus != r.mediaStatus) { r = r.copy(mediaStatus = it.mediaStatus); onChanged(r) } }
    }
    if (ask) ConfirmDialog("Richiedere \"${italianTitle(r, d)}\"?",
        if (r.isSeries) tr(R.string.t_verranno_richieste_tutte_le_stagio_47a7) else tr(R.string.t_il_film_verr_richiesto_a_seerr_753d), tr(R.string.t_richiedi_ee0f),
        onConfirm = { scope.launch {
            busy = true
            try { withContext(Dispatchers.IO) { c.request(r) }; r = r.copy(mediaStatus = 2); onChanged(r); snack(tr(R.string.t_richiesta_inviata_d7fb)) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
            busy = false
        } }, onDismiss = { ask = false })
    FullScreenDialog("", onDismiss) { pad -> DiscoverDetailBody(r, d, loader, busy, Modifier.padding(pad)) { ask = true } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscoverDetailBody(r: SeerrResult, d: SeerrDetail?, loader: ImageLoader?, busy: Boolean, modifier: Modifier = Modifier, onRequest: () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    val title = italianTitle(r, d)
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(330.dp)) {
                val url = r.backdrop ?: r.poster
                if (url != null && loader != null) AsyncImage(model = url, imageLoader = loader, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(ArrghTheme.tint.copy(alpha = 0.22f), Color.Transparent))))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.40f), 0.22f to Color.Transparent)))
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.45f to bg.copy(alpha = 0.35f), 0.75f to bg.copy(alpha = 0.82f), 1f to bg)))
            }
            Row(Modifier.padding(start = Space.screen, end = Space.screen, top = 150.dp), horizontalArrangement = Arrangement.spacedBy(Space.l), verticalAlignment = Alignment.Bottom) {
                CoverArt(r.poster, loader, r.title, Modifier.width(112.dp).height(168.dp).clip(MaterialTheme.shapes.small).border(1.dp, lineColor(1.4f), MaterialTheme.shapes.small))
                Column(Modifier.weight(1f).padding(bottom = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(listOf(kindYear(r), stars(r.vote)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (d != null && d.genres.isNotEmpty()) Text(d.genres.take(3).joinToString(" · "), style = MaterialTheme.typography.labelLarge,
                        color = ArrghTheme.tint, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    seerrBadge(r.mediaStatus)?.let { (l, t) -> StatusChip(l, t) }
                }
            }
        }
        Column(Modifier.padding(horizontal = Space.screen, vertical = Space.l), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            when {
                r.mediaStatus >= 5 -> StatusCard(YIcons.CheckCircle, tr(R.string.t_gi_su_plex_83aa), tr(R.string.t_nella_tua_libreria_d395), Tone.Ok)
                r.mediaStatus == 4 -> StatusCard(YIcons.CheckCircle, tr(R.string.t_in_parte_su_plex_008e), tr(R.string.t_alcune_stagioni_o_episodi_ci_sono_f719), Tone.Ok)
                r.mediaStatus == 3 -> StatusCard(YIcons.Clock, tr(R.string.t_richiesto_ab75), tr(R.string.t_approvato_sonarr_o_radarr_lo_stann_1560), Tone.Active)
                r.mediaStatus == 2 -> StatusCard(YIcons.Clock, tr(R.string.t_richiesta_in_attesa_dcd4), tr(R.string.t_da_approvare_in_esplora_richieste_cde4), Tone.Warn)
                else -> Button(onClick = onRequest, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ArrghTheme.tint, contentColor = ArrghTheme.onTint)) {
                    Icon(YIcons.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(Space.s)); Text(if (busy) tr(R.string.t_invio_1953) else tr(R.string.t_richiedi_ee0f))
                }
            }
            if (d != null && d.tagline.isNotBlank()) Text(d.tagline, style = MaterialTheme.typography.titleSmall, fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val plot = d?.overview?.ifBlank { null } ?: r.overview
            if (plot.isNotBlank()) Text(plot, style = MaterialTheme.typography.bodyMedium)
            else if (d == null) Text(stringResource(R.string.s_carico_la_trama), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (d != null) Facts(
                (if (r.isSeries) tr(R.string.x_stagioni) to (if (d.seasons > 0) "${d.seasons}" else "") else tr(R.string.x_durata) to durationText(d.runtimeMin)),
                (if (r.isSeries) tr(R.string.b_rete) to d.network else tr(R.string.b_uscita) to dateIt(d.date)),
            )
        }
    }
}

/** Titolo italiano se TMDB ce l'ha; se manca la traduzione TMDB rimanda l'originale (es. turco): meglio il titolo della lista. */
internal fun italianTitle(r: SeerrResult, d: SeerrDetail?): String {
    val t = d?.title?.ifBlank { null } ?: return r.title
    return if (t == d.originalTitle && t != r.title) r.title else t
}

private fun durationText(min: Int) = when { min <= 0 -> ""; min < 60 -> "$min min"; else -> "${min / 60} h ${(min % 60).toString().padStart(2, '0')}" }
private fun dateIt(iso: String): String = runCatching {
    java.time.LocalDate.parse(iso.take(10)).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", appLocale()))
}.getOrDefault("")
