package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.bigNumber
import dev.arrgh.app.ui.theme.numeric
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

private val SECTIONS = listOf("Ora", tr(R.string.t_cronologia_5da0), tr(R.string.t_utenti_74ce), tr(R.string.t_statistiche_64a9))

/** Scheda Plex (Tautulli): riproduzioni in corso, cronologia filtrabile, utenti e statistiche. */
@Composable
fun PlexScreen(p: Profile?, snack: (String) -> Unit) {
    if (p == null) { SetupNeeded(stringResource(R.string.s_tautulli), YIcons.Live); return }
    val client = remember(p) { TautulliClient(p) }
    val (auth, plain) = rememberLoaders(p)
    var section by remember { mutableIntStateOf(0) }
    var historyUser by remember { mutableStateOf<TautUser?>(null) }
    Column(Modifier.fillMaxSize()) {
        SectionTabs(SECTIONS, section, { section = it }, Modifier.padding(start = Space.screen, end = Space.s), trailing = { ServicePrefsButton(p) })
        Box(Modifier.weight(1f)) {
            when (section) {
                0 -> NowTab(client, auth, plain, snack)
                1 -> HistoryTab(client, auth, plain, historyUser, onUserChange = { historyUser = it })
                2 -> UsersTab(client, auth, plain, onShowHistory = { historyUser = it; section = 1 })
                else -> StatsTab(client, auth, plain)
            }
        }
    }
}

private val TYPES = listOf(null to tr(R.string.t_tutto_d75a), "movie" to tr(R.string.t_film_bae9), "episode" to tr(R.string.t_serie_cd4b), "track" to tr(R.string.t_musica_d24e))
private val PERIODS = listOf(0 to tr(R.string.t_sempre_2c0d), 7 to "7 giorni", 30 to "30 giorni", 90 to "90 giorni")
private const val PAGE = 30

@Composable
private fun HistoryTab(client: TautulliClient, auth: ImageLoader, plain: ImageLoader, user: TautUser?, onUserChange: (TautUser?) -> Unit) {
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf<String?>(null) }
    var period by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<HistoryItem>?>(null) }
    var total by remember { mutableIntStateOf(0) }
    var err by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var users by remember { mutableStateOf<List<TautUser>>(emptyList()) }
    var menu by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }

    // librerie nascoste nelle preferenze di Tautulli: la cronologia non dice la libreria, si filtrano i brani se tutta la musica e' nascosta
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var hideTypes by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(client, PlexFilter.version) { hideTypes = runCatching { withContext(Dispatchers.IO) { hiddenHistoryTypes(client.libraries(), PlexFilter.hidden(ctx, client.profileId)) } }.getOrDefault(emptySet()) }
    fun filter() = HistoryFilter(user?.id, type, search, if (period == 0) null else LocalDate.now().minusDays(period.toLong()).toString())
    var raw by remember { mutableIntStateOf(0) }
    // musica nascosta + "Tutto": Tautulli non sa escludere un tipo, quindi si chiedono film ed episodi separatamente e si uniscono per data
    var offM by remember { mutableIntStateOf(0) }; var offE by remember { mutableIntStateOf(0) }
    var totM by remember { mutableIntStateOf(0) }; var totE by remember { mutableIntStateOf(0) }
    fun merged() = type == null && "track" in hideTypes
    fun loadMerged(): List<HistoryItem> {
        val a = if (offM == 0 || offM < totM) client.historyPage(filter().copy(mediaType = "movie"), offM, PAGE) else null
        val b = if (offE == 0 || offE < totE) client.historyPage(filter().copy(mediaType = "episode"), offE, PAGE) else null
        a?.let { offM += it.items.size; totM = it.filtered }; b?.let { offE += it.items.size; totE = it.filtered }
        raw = offM + offE; total = totM + totE
        return (a?.items.orEmpty() + b?.items.orEmpty()).sortedByDescending { it.epochSec }
    }
    LaunchedEffect(Unit) { try { users = withContext(Dispatchers.IO) { client.users() } } catch (_: Exception) {} }
    LaunchedEffect(user, type, period, search, tick, hideTypes) {
        items = null; err = null
        // con la musica nascosta si leggono pagine piu' grandi e si scartano i brani; [raw] tiene il conto delle righe lette dal server
        try {
            if (merged()) { offM = 0; offE = 0; items = withContext(Dispatchers.IO) { loadMerged() } }
            else withContext(Dispatchers.IO) { client.historyPage(filter(), 0, PAGE) }.let { items = it.items; raw = it.items.size; total = it.filtered }
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; err = e.message ?: e.javaClass.simpleName }
    }
    val thumb: (String, Int?) -> String? = { u, w -> if (w == null) client.imageUrl(u) else client.imageUrl(u, w) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
        item { SearchField(text, { text = it; if (it.isBlank() && search.isNotBlank()) search = "" }, { search = text }, tr(R.string.t_cerca_titolo_o_utente_d0d6)) }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                TYPES.filter { it.first == null || it.first !in hideTypes }.forEach { (v, l) -> PillChip(type == v, { type = v }, l) }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
                PERIODS.forEach { (v, l) -> PillChip(period == v, { period = v }, l) }
                Box {
                    PillChip(user != null, { menu = true }, user?.name?.let { "Utente: $it" } ?: tr(R.string.t_tutti_gli_utenti_273b), leading = YIcons.Person)
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.s_tutti_gli_utenti)) }, onClick = { menu = false; onUserChange(null) })
                        users.forEach { u -> DropdownMenuItem(text = { Text(u.name) }, onClick = { menu = false; onUserChange(u) }) }
                    }
                }
            }
        }
        err?.let { item { ErrorBanner(it, { tick++ }) } }
        val l = items
        if (l == null && err == null) item { Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) { CircularProgressIndicator() } }
        if (l != null) {
            item { Text(if (total == 0) tr(R.string.t_nessuna_visione_trovata_c95f) else if (merged()) tr(R.string.t_visioni_musica_esclusa_b90b, total) else "$total visioni", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(l, key = { "${it.epochSec}${it.userId}${it.title}" }) { i -> HistoryRow(i, thumb, auth, plain) }
            if (raw < total) item {
                OutlinedButton(enabled = !loadingMore, onClick = {
                    loadingMore = true
                    scope.launch {
                        try {
                            if (merged()) items = l + withContext(Dispatchers.IO) { loadMerged() }
                            else withContext(Dispatchers.IO) { client.historyPage(filter(), raw, PAGE) }.let { items = l + it.items; raw += it.items.size; total = it.filtered }
                        }
                        catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
                        loadingMore = false
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (loadingMore) tr(R.string.t_carico_b831) else tr(R.string.t_carica_altre_1754)) }
            }
        }
    }
}

private val DAY = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(java.time.ZoneId.systemDefault())

@Composable
private fun UsersTab(client: TautulliClient, auth: ImageLoader, plain: ImageLoader, onShowHistory: (TautUser) -> Unit) {
    var users by remember { mutableStateOf<List<TautUser>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<TautUser?>(null) }
    LaunchedEffect(client, tick) {
        err = null
        try { users = withContext(Dispatchers.IO) { client.users() } } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    open?.let { u -> UserDetail(u, client, auth, plain, onDismiss = { open = null }, onShowHistory = { open = null; onShowHistory(u) }) }
    val l = users
    when {
        l == null && err != null -> UnreachableState(err!!, { tick++ })
        l == null -> LoadingBox()
        l.isEmpty() -> EmptyBox(stringResource(R.string.s_nessun_utente), YIcons.Users)
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
            item { Text(tr(R.string.t_utenti_538a, l.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(l, key = { it.id }) { u ->
                TonalCard(onClick = { open = u }) {
                    Row(Modifier.padding(Space.m), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                        // niente avatar scaricati da servizi esterni: iniziale in un cerchio
                        Avatar(u.name, 44.dp)
                        Column(Modifier.weight(1f)) {
                            Text(u.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            MetaLine(tr(R.string.n_visioni, u.plays), fmtDuration(u.durationSec))
                            if (u.lastSeen > 0) MetaLine(tr(R.string.t_ultimo_accesso_1651, DAY.format(Instant.ofEpochSecond(u.lastSeen))), u.platform)
                            if (u.lastPlayed.isNotBlank()) MetaLine(tr(R.string.t_ultimo_titolo_e902, u.lastPlayed), maxLines = 1)
                        }
                        Icon(YIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun UserDetail(u: TautUser, client: TautulliClient, auth: ImageLoader, plain: ImageLoader, onDismiss: () -> Unit, onShowHistory: () -> Unit) {
    var stats by remember { mutableStateOf<List<WatchStat>?>(null) }
    var recent by remember { mutableStateOf<List<HistoryItem>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(u.id) {
        try { withContext(Dispatchers.IO) { client.userWatchTime(u.id) to client.historyPage(HistoryFilter(userId = u.id), 0, 10).items }.let { stats = it.first; recent = it.second } }
        catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    val thumb: (String, Int?) -> String? = { t, w -> if (w == null) client.imageUrl(t) else client.imageUrl(t, w) }
    FullScreenDialog(u.name, onDismiss, subtitle = tr(R.string.t_visioni_c14d, u.plays, fmtDuration(u.durationSec)), bottomBar = {
        ActionBar { Button(onClick = onShowHistory) { Text(stringResource(R.string.s_tutta_la_cronologia)) } }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
            err?.let { item { ErrorBanner(it) } }
            stats?.let { st ->
                item {
                    SectionHeader(stringResource(R.string.s_tempo_guardato), YIcons.Clock)
                    Panel {
                        st.forEach { w ->
                            Row(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
                                Text(when (w.days) { 0 -> "Sempre"; 1 -> "Ultime 24 ore"; else -> tr(R.string.t_ultimi_giorni_a6f8, w.days) }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(tr(R.string.t_visioni_c14d, w.plays, fmtDuration(w.seconds)), style = MaterialTheme.typography.bodyMedium.numeric())
                            }
                        }
                    }
                }
            }
            item { SectionHeader(stringResource(R.string.s_ultime_visioni), YIcons.Live) }
            val r = recent
            if (r == null && err == null) item { Box(Modifier.fillMaxWidth().height(80.dp), Alignment.Center) { CircularProgressIndicator() } }
            r?.let { l -> items(l, key = { "${it.epochSec}${it.title}" }) { HistoryRow(it, thumb, auth, plain) } }
        }
    }
}

private val RANGES = listOf(7, 14, 30, 90)

@Composable
private fun StatsTab(client: TautulliClient, auth: ImageLoader, plain: ImageLoader) {
    var days by remember { mutableIntStateOf(14) }
    var plays by remember { mutableStateOf<PlaysByDate?>(null) }
    var home by remember { mutableStateOf<HomeStats?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(client, days, tick) {
        plays = null; home = null; err = null
        try { withContext(Dispatchers.IO) { client.playsByDate(days) to client.homeStats(days) }.let { plays = it.first; home = it.second } }
        catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    val thumb: (String) -> String? = { client.imageUrl(it, 80) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
        item { Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) { RANGES.forEach { d -> PillChip(days == d, { days = d }, tr(R.string.n_giorni, d)) } } }
        err?.let { item { ErrorBanner(it, { tick++ }) } }
        if (err == null && (plays == null || home == null)) item { Box(Modifier.fillMaxWidth().height(160.dp), Alignment.Center) { CircularProgressIndicator() } }
        plays?.let { p -> item { SectionHeader(stringResource(R.string.s_riproduzioni_al_giorno), YIcons.Pulse); PlaysChart(p) } }
        home?.let { h ->
            item { TopList(tr(R.string.t_film_pi_visti_3a81), h.topMovies, YIcons.Movie, thumb, auth, plain) }
            item { TopList(tr(R.string.t_serie_pi_viste_0191), h.topTv, YIcons.Tv, thumb, auth, plain) }
            item { TopList(tr(R.string.t_utenti_pi_attivi_0214), h.topUsers, YIcons.Users, null, auth, plain) }
            item { TopList(tr(R.string.t_dispositivi_pi_usati_e585), h.topPlatforms, YIcons.Server, null, auth, plain) }
        }
    }
}

/**
 * Barre impilate per giorno (Serie / Film / Musica) con il giorno di picco evidenziato (alone oro + etichetta scritta).
 * La legenda ha etichette e totali: il colore non e' l'unica informazione.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaysChart(p: PlaysByDate) {
    val tv = toneColor(Tone.Active); val mv = dev.arrgh.app.ui.theme.ArrghTheme.status.movie; val mu = toneColor(Tone.Ok)
    val brand = dev.arrgh.app.ui.theme.ArrghTheme.status.brand
    val totals = p.days.indices.map { p.tv.getOrElse(it) { 0 } + p.movies.getOrElse(it) { 0 } + p.music.getOrElse(it) { 0 } }
    val max = (totals.maxOrNull() ?: 0).coerceAtLeast(1)
    val peak = totals.indices.maxByOrNull { totals[it] } ?: -1
    val peakDay = p.days.getOrNull(peak)?.let { d -> runCatching { LocalDate.parse(d.take(10)).format(java.time.format.DateTimeFormatter.ofPattern("d/M")) }.getOrDefault(d) }
    GlassCard {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.semantics(mergeDescendants = true) {}) {
            Text("${totals.sum()}", style = MaterialTheme.typography.displaySmall.bigNumber())
            Spacer(Modifier.width(Space.s))
            Text(tr(R.string.t_riproduzioni_in_giorni_e7c4, p.days.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.height(Space.s))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Legend(tr(R.string.t_serie_cd4b), p.tv.sum(), tv); Legend(tr(R.string.t_film_bae9), p.movies.sum(), mv); Legend(tr(R.string.t_musica_d24e), p.music.sum(), mu)
        }
        Spacer(Modifier.height(Space.m))
        Canvas(Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = tr(R.string.t_grafico_delle_riproduzioni_in_gior_efe3, totals.sum(), p.days.size, max, peakDay) }) {
            val n = p.days.size.coerceAtLeast(1)
            val slot = size.width / n; val bar = slot * 0.66f
            val top = 10.dp.toPx(); val h0 = size.height - top
            for (i in 0 until n) {
                var y = size.height
                val x = i * slot + (slot - bar) / 2
                if (i == peak && totals[i] > 0) {
                    val ph = h0 * totals[i] / max
                    drawRoundRect(brand.copy(alpha = 0.22f), Offset(x - 3.dp.toPx(), y - ph - 3.dp.toPx()), Size(bar + 6.dp.toPx(), ph + 3.dp.toPx()),
                        androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
                    drawCircle(brand, 3.dp.toPx(), Offset(x + bar / 2, y - ph - 7.dp.toPx()))
                }
                fun seg(v: Int, c: androidx.compose.ui.graphics.Color) {
                    if (v <= 0) return
                    val h = h0 * v / max
                    drawRect(c, Offset(x, y - h), Size(bar, h)); y -= h
                }
                seg(p.tv.getOrElse(i) { 0 }, tv); seg(p.movies.getOrElse(i) { 0 }, mv); seg(p.music.getOrElse(i) { 0 }, mu)
            }
        }
        HorizontalDivider(color = lineColor())
        Row(Modifier.fillMaxWidth().padding(top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(p.days.firstOrNull()?.takeLast(5).orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            if (peakDay != null && max > 0) Text(tr(R.string.t_picco_il_a545, max, peakDay), style = MaterialTheme.typography.labelSmall.numeric(), color = toneColor(Tone.Accent))
            Spacer(Modifier.weight(1f))
            Text(p.days.lastOrNull()?.takeLast(5).orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Legend(label: String, total: Int, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(color, 10.dp); Spacer(Modifier.width(6.dp))
        Text("$label $total", style = MaterialTheme.typography.labelMedium.numeric())
    }
}

@Composable
private fun TopList(title: String, rows: List<HomeRow>, icon: androidx.compose.ui.graphics.vector.ImageVector, thumb: ((String) -> String?)?, auth: ImageLoader, plain: ImageLoader) {
    SectionHeader(title, icon)
    Panel {
        if (rows.isEmpty()) Text(stringResource(R.string.s_nessun_dato_nel_periodo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val top = rows.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
        rows.forEachIndexed { i, r ->
            Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", Modifier.width(20.dp), style = MaterialTheme.typography.titleSmall.numeric(), color = toneColor(Tone.Accent))
                if (thumb != null) Poster(thumb(r.thumb), true, auth, plain, Modifier.width(32.dp).height(48.dp), icon)
                else if (icon == YIcons.Users) Avatar(r.title, 28.dp)
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (thumb == null) ColorProgress(r.plays.toFloat() / top, if (icon == YIcons.Users) avatarColor(r.title) else toneColor(Tone.Accent),
                        Modifier.padding(top = Space.xs), height = 4.dp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(tr(R.string.t_visioni_5009, r.plays), style = MaterialTheme.typography.labelLarge.numeric())
                    Text(fmtDuration(r.seconds), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
