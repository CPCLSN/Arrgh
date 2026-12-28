package dev.arrgh.app.ui

import dev.arrgh.app.appLocale
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import dev.arrgh.app.ui.theme.Radii
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.numeric
import dev.arrgh.app.ui.theme.overline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SeriesScreen(p: Profile?, bio: Biometrics, snack: (String) -> Unit) {
    if (p == null) { SetupNeeded(stringResource(R.string.s_sonarr), YIcons.Tv); return }
    val client = remember(p) { SonarrClient(p) }
    val (authLoader, plainLoader) = rememberLoaders(p)
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var sort by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var bulkSearch by remember { mutableStateOf<List<Int>?>(null) }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    var query by remember { mutableStateOf("") }
    var library by remember { mutableStateOf<List<Series>?>(null) }
    var results by remember { mutableStateOf<List<Series>?>(null) }
    var queue by remember { mutableStateOf<List<QueueItem>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var toAdd by remember { mutableStateOf<Series?>(null) }
    var detailId by remember { mutableStateOf<Int?>(null) }
    var seasonView by remember { mutableStateOf<Pair<Series, Int>?>(null) }
    var releases by remember { mutableStateOf<ReleaseRequest?>(null) }

    LaunchedEffect(client, tick) {
        try {
            withContext(Dispatchers.IO) { client.series() to client.queue() }.let { library = it.first; queue = it.second }
            err = null
        } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    fun act(okMsg: String, block: SonarrClient.() -> Unit) = scope.launch {
        try { withContext(Dispatchers.IO) { client.block() }; snack(okMsg) }
        catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
        tick++
    }
    fun doSearch() {
        if (query.isBlank()) { results = null; return }
        busy = true; err = null
        scope.launch {
            try { results = withContext(Dispatchers.IO) { client.lookup(query.trim()) } }
            catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
            busy = false
        }
    }

    toAdd?.let { s ->
        AddDialog(s.title, s.year, "Sonarr", client.arr, "sonarr", onDismiss = { toAdd = null }, withMonitorMode = true) { quality, root, monitored, searchNow, mode ->
            toAdd = null
            act(tr(R.string.t_aggiunta_40a0, s.title)) { add(s, quality, root, monitored, mode, searchNow) }
            results = null; query = ""
        }
    }
    releases?.let { ReleasesDialog(it, snack) { releases = null } }
    seasonView?.let { (s, n) ->
        SeasonDialog(s, n, client, snack, onDismiss = { seasonView = null },
            onReleases = { releases = it })
    }
    // il dettaglio legge sempre la versione aggiornata dalla libreria
    detailId?.let { id ->
        library?.firstOrNull { it.id == id }?.let { s ->
            SeriesDetail(s, authLoader, plainLoader, bio, onDismiss = { detailId = null },
                onMonitor = { on -> act(if (on) tr(R.string.t_monitorata_d0bc) else tr(R.string.t_non_monitorata_a8a9)) { setMonitored(s.id, on) } },
                onSeasonMonitor = { n, on -> act("Stagione $n ${if (on) "monitorata" else tr(R.string.t_non_monitorata_b1eb)}") { setSeasonMonitored(s.id, n, on) } },
                onSearch = { act(tr(R.string.t_ricerca_avviata_ccef)) { search(s.id) }; detailId = null },
                onOpenSeason = { n -> seasonView = s to n },
                onDelete = { files -> act(if (files) tr(R.string.t_eliminata_con_i_file_4fd6) else tr(R.string.t_eliminata_a740)) { delete(s.id, files) }; detailId = null })
        }
    }

    bulkSearch?.let { ids ->
        ConfirmDialog(if (ids.size == 1) tr(R.string.t_cercare_1_serie_b6ae) else tr(R.string.t_cercare_serie_dfaa, ids.size),
            tr(R.string.t_sonarr_lancia_una_ricerca_per_ogni_16a1), tr(R.string.s_cerca),
            onConfirm = { act(tr(R.string.t_ricerca_avviata_per_serie_482d, ids.size)) { searchBulk(ids) }; selected = emptySet(); bulkSearch = null }, onDismiss = { bulkSearch = null })
    }
    MediaScaffold(query, { query = it; if (it.isBlank()) results = null }, { doSearch() }, tr(R.string.t_cerca_o_filtra_serie_b56f),
        tab, { tab = it }, if (results != null) tr(R.string.t_risultati_bcc1) else tr(R.string.d_libreria_n, library?.size ?: 0), tr(R.string.d_coda_n, queue?.size ?: 0),
        err, onRetry = { tick++ }) {
        if (busy) LoadingBox()
        else if (tab == 1) QueueList(queue, onRemove = { q, fromClient, bl -> act(tr(R.string.t_rimosso_dalla_coda_a10b)) { arr.removeFromQueue(q.id, fromClient, bl) } })
        else {
            val f = SeriesFilter.entries[filter.coerceIn(0, SeriesFilter.entries.size - 1)]
            val shown = results ?: library?.filter { f.test(it) && (query.isBlank() || it.title.contains(query, true)) }?.let { sortSeries(it, SeriesSort.entries[sort.coerceIn(0, SeriesSort.entries.size - 1)]) }
            Column(Modifier.fillMaxSize()) {
                if (selected.isNotEmpty()) {
                    SelectionBar(selected.size,
                        onMonitor = { val ids = selected.toList(); act(tr(R.string.t_monitorate_3321)) { setMonitoredBulk(ids, true) }; selected = emptySet() },
                        onUnmonitor = { val ids = selected.toList(); act(tr(R.string.t_non_piu_monitorate_3fd9)) { setMonitoredBulk(ids, false) }; selected = emptySet() },
                        onSearch = { bulkSearch = selected.toList() }, onClear = { selected = emptySet() })
                    Spacer(Modifier.height(Space.xs))
                } else if (results == null && !library.isNullOrEmpty()) {
                    val counts = SeriesFilter.entries.map { e -> library?.count { e.test(it) } ?: 0 }
                    FilterRow(SeriesFilter.entries.map { it.label }, counts, SeriesFilter.entries.indexOf(f),
                        leading = { SortChip(SeriesSort.entries[sort.coerceIn(0, SeriesSort.entries.size - 1)].label, SeriesSort.entries.map { it.label }) { sort = it } }) { filter = it }
                    val missingIds = if (f == SeriesFilter.Missing) shown?.filter { it.inLibrary }?.map { it.id }.orEmpty() else emptyList()
                    if (missingIds.isNotEmpty()) OutlinedButton(onClick = { bulkSearch = missingIds }, modifier = Modifier.padding(horizontal = Space.screen)) {
                        Icon(YIcons.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(tr(R.string.t_cerca_tutte_con_episodi_mancanti_86b8, missingIds.size))
                    }
                    Spacer(Modifier.height(Space.xs))
                }
                Box(Modifier.weight(1f)) {
                    when {
                        shown == null && err == null -> LoadingBox()
                        shown != null && shown.isEmpty() -> if (results != null) EmptyBox(stringResource(R.string.s_niente_allorizzonte), YIcons.Search, tr(R.string.t_nessun_risultato_prova_con_un_altr_aafa))
                            else if (f != SeriesFilter.All) EmptyBox(stringResource(R.string.s_niente_qui), YIcons.Tv, tr(R.string.x_nessuna_serie_filtro, f.label))
                            else EmptyBox(stringResource(R.string.s_nessuna_serie_nella_stiva), YIcons.Tv, if (query.isBlank()) tr(R.string.t_cerca_un_titolo_qui_sopra_per_aggi_453f) else tr(R.string.t_nessuna_serie_in_libreria_corrispo_cf67))
                        shown != null -> SeriesList(shown, authLoader, plainLoader, selected = selected, onLongClick = { s -> if (s.inLibrary && results == null) selected = selected + s.id },
                            onClick = { s -> if (selected.isNotEmpty() && s.inLibrary) selected = selected.toggle(s.id) else if (s.inLibrary) detailId = s.id else toAdd = s },
                            featured = if (results == null && query.isBlank() && f == SeriesFilter.All) library?.filter { it.episodeFiles > 0 && recentlyAdded(addedOf(it.raw)) }?.maxByOrNull { addedOf(it.raw) } else null)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeriesList(shown: List<Series>, auth: ImageLoader, plain: ImageLoader, featured: Series? = null, selected: Set<Int> = emptySet(),
                        onLongClick: (Series) -> Unit = {}, onClick: (Series) -> Unit) {
    val lead = featured ?: shown.firstOrNull { it.poster != null }
    PublishAmbient(lead?.poster, if (lead?.posterLocal == true) auth else plain)
    LazyVerticalGrid(GridCells.Adaptive(100.dp), Modifier.fillMaxSize(), contentPadding = ListPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (featured != null) item(key = "featured", span = { GridItemSpan(maxLineSpan) }) {
            FeaturedCard(tr(R.string.t_aggiunta_di_recente_953e), featured.title, listOf(addedLabel(addedOf(featured.raw)), "${featured.episodeFiles} di ${featured.episodes} episodi")
                .filter { it.isNotBlank() }.joinToString(" · "), featured.poster, featured.posterLocal, auth, plain, YIcons.Tv) { onClick(featured) }
        }
        items(shown, key = { "${it.id}-${it.tvdbId}" }) { s -> SeriesTile(s, auth, plain, onClick = { onClick(s) }, selected = s.inLibrary && s.id in selected, onLongClick = { onLongClick(s) }) }
    }
}

private fun seriesStatus(st: String) = when (st.lowercase()) {
    "continuing" -> tr(R.string.x_in_corso); "ended" -> tr(R.string.x_conclusa); "upcoming" -> tr(R.string.x_in_arrivo); "deleted" -> tr(R.string.x_rimossa); else -> st
}

@Composable
private fun SeriesTile(s: Series, auth: ImageLoader, plain: ImageLoader, onClick: () -> Unit, selected: Boolean = false, onLongClick: (() -> Unit)? = null) {
    val complete = s.episodes > 0 && s.episodeFiles >= s.episodes
    val (badge, label, tone) = when {
        !s.inLibrary -> Triple(TileBadge.Add, "Da aggiungere", Tone.Neutral)
        complete -> Triple(TileBadge.Done, tr(R.string.t_completa_f9dc), Tone.Ok)
        // Sonarr conta solo gli episodi monitorati gia' usciti: 0 su 0 non e' "in attesa", e' una serie senza nulla da scaricare
        s.episodes == 0 -> Triple(TileBadge.Idle, if (s.monitored) tr(R.string.t_nessun_episodio_da_scaricare_19f3) else tr(R.string.t_non_monitorata_b1eb), Tone.Neutral)
        !s.monitored -> Triple(TileBadge.Idle, tr(R.string.t_non_monitorata_8af2, s.episodeFiles, s.episodes), Tone.Neutral)
        else -> Triple(TileBadge.Waiting, tr(R.string.n_ep_files_di, s.episodeFiles, s.episodes), Tone.Active)
    }
    MediaTile(s.title, s.year, s.poster, s.posterLocal, auth, plain, YIcons.Tv, badge, label, tone, onClick,
        progress = if (s.inLibrary && s.episodes > 0) s.episodeFiles.toFloat() / s.episodes else null,
        selected = selected, onLongClick = onLongClick,
        cornerLabel = if (s.inLibrary && s.monitored && s.episodes > s.episodeFiles) tr(R.string.n_mancanti, s.episodes - s.episodeFiles) else null,
        cornerWarn = true, rating = ratingOf(s.raw))
}

@Composable
private fun SeriesDetail(s: Series, auth: ImageLoader, plain: ImageLoader, bio: Biometrics, onDismiss: () -> Unit, onMonitor: (Boolean) -> Unit,
                         onSeasonMonitor: (Int, Boolean) -> Unit, onSearch: () -> Unit, onOpenSeason: (Int) -> Unit, onDelete: (Boolean) -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) DeleteWithFilesDialog(tr(R.string.t_eliminare_la_serie_a4ee), "${s.title} (${s.year})", onDismiss = { confirmDelete = false }) { files ->
        confirmDelete = false
        if (files && bio.available()) bio.prompt(onOk = { onDelete(true) }, onFail = {}, title = tr(R.string.t_conferma_eliminazione_file_01dd)) else onDelete(files)
    }
    FullScreenDialog("", onDismiss) { pad ->
        SeriesDetailBody(s, auth, plain, Modifier.padding(pad), onMonitor, onSeasonMonitor, onSearch, onOpenSeason, onDelete = { confirmDelete = true })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeriesDetailBody(s: Series, auth: ImageLoader, plain: ImageLoader, modifier: Modifier, onMonitor: (Boolean) -> Unit,
                              onSeasonMonitor: (Int, Boolean) -> Unit, onSearch: () -> Unit, onOpenSeason: (Int) -> Unit, onDelete: () -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        DetailHeader(s.poster, s.posterLocal, auth, plain, YIcons.Tv, raw = s.raw) {
            Text(s.title, style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                if (s.status.isNotBlank()) StatusChip(seriesStatus(s.status), if (s.status.equals("continuing", true)) Tone.Active else Tone.Neutral)
                if (s.year > 0) Text("${s.year}", style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically))
            }
        }
        Column(Modifier.padding(Space.screen), verticalArrangement = Arrangement.spacedBy(Space.l)) {
            val complete = s.episodes > 0 && s.episodeFiles >= s.episodes
            val ringColor = if (complete) ArrghTheme.status.ok else toneColor(Tone.Accent)
            val noneMonitored = s.seasons.none { it.monitored }
            if (s.episodes == 0) StatusCard(YIcons.Info, tr(R.string.t_nessun_episodio_da_scaricare_28e2),
                if (noneMonitored) tr(R.string.t_nessuna_stagione_e_monitorata_atti_cd41) else tr(R.string.t_gli_episodi_monitorati_non_sono_an_a7e5), Tone.Neutral)
            else StatusCard(YIcons.List, tr(R.string.x_n_di_m_episodi, s.episodeFiles, s.episodes), if (complete) tr(R.string.t_completa_su_disco_1763, fmtBytes(s.sizeOnDisk)) else tr(R.string.x_su_disco, fmtBytes(s.sizeOnDisk)),
                if (complete) Tone.Ok else Tone.Neutral,
                leading = { ProgressRing(if (s.episodes > 0) s.episodeFiles.toFloat() / s.episodes else 0f, ringColor, Modifier.size(44.dp)) })
            Overview(s.overview)
            Panel { SwitchRow(tr(R.string.t_serie_monitorata_092f), s.monitored, onMonitor, icon = YIcons.Eye) }
            SectionHeader(stringResource(R.string.s_stagioni), YIcons.List)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                s.seasons.sortedByDescending { it.number }.forEach { se -> SeasonRow(se, { onOpenSeason(se.number) }, { onSeasonMonitor(se.number, it) }) }
            }
            DetailActions(tr(R.string.a_cerca_tutti_ep) to onSearch, YIcons.Search, destructive = tr(R.string.a_elimina_serie) to onDelete,
                primaryFilled = s.episodes > s.episodeFiles)
        }
    }
}

/** Stagione come card: anello di completamento, nome, conteggio; interruttore di monitoraggio a parte. Tocca per gli episodi. */
@Composable
private fun SeasonRow(se: SeasonInfo, onOpen: () -> Unit, onMonitor: (Boolean) -> Unit) {
    val name = if (se.number == 0) tr(R.string.t_speciali_97c5) else "Stagione ${se.number}"
    val complete = se.episodes > 0 && se.files >= se.episodes
    TonalCard(onClick = onOpen) {
        Row(Modifier.heightIn(min = 64.dp).padding(start = 14.dp, end = Space.s, top = Space.s, bottom = Space.s), verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(if (se.episodes > 0) se.files.toFloat() / se.episodes else 0f, if (complete) ArrghTheme.status.ok else toneColor(Tone.Accent), Modifier.size(36.dp))
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Text(if (complete) tr(R.string.n_se_completa, se.files, se.episodes) else tr(R.string.n_se_episodi, se.files, se.episodes), style = MaterialTheme.typography.bodySmall.numeric(),
                    color = if (complete) toneColor(Tone.Ok) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(Space.s))
            Switch(se.monitored, onMonitor, Modifier.semantics { contentDescription = tr(R.string.t_monitora_d8d9, name) })
        }
    }
}

@Composable
private fun SeasonDialog(s: Series, season: Int, client: SonarrClient, snack: (String) -> Unit, onDismiss: () -> Unit, onReleases: (ReleaseRequest) -> Unit) {
    val scope = rememberCoroutineScope()
    var eps by remember { mutableStateOf<List<Episode>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(s.id, season) {
        try { eps = withContext(Dispatchers.IO) { client.episodes(s.id, season) } } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    fun run(okMsg: String, block: SonarrClient.() -> Unit) = scope.launch {
        try { withContext(Dispatchers.IO) { client.block() }; snack(okMsg) } catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
    }
    val name = if (season == 0) tr(R.string.t_speciali_97c5) else "Stagione $season"
    FullScreenDialog(s.title, onDismiss, subtitle = name) { pad ->
        SeasonBody(eps, err, Modifier.padding(pad),
            onSearchSeason = { run(tr(R.string.t_ricerca_stagione_avviata_a4fe)) { searchSeason(s.id, season) } },
            onSeasonReleases = { onReleases(ReleaseRequest("${s.title} · $name", { client.seasonReleases(s.id, season) }, { client.arr.grab(it) })) },
            onSearchEpisode = { e -> run(tr(R.string.t_ricerca_avviata_ccef)) { searchEpisode(e.id) } },
            onEpisodeReleases = { e -> onReleases(ReleaseRequest("${s.title} ${season}x%02d".format(e.number), { client.episodeReleases(e.id) }, { client.arr.grab(it) })) })
    }
}

@Composable
internal fun SeasonBody(eps: List<Episode>?, err: String?, modifier: Modifier, onSearchSeason: () -> Unit, onSeasonReleases: () -> Unit,
                        onSearchEpisode: (Episode) -> Unit, onEpisodeReleases: (Episode) -> Unit) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                val pad = PaddingValues(horizontal = Space.m, vertical = Space.s)
                Button(onClick = onSearchSeason, modifier = Modifier.weight(1f), contentPadding = pad) {
                    Icon(YIcons.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_cerca_stagione), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onSeasonReleases, modifier = Modifier.weight(1f), contentPadding = pad) {
                    Icon(YIcons.List, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_release), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        err?.let { item { ErrorBanner(it) } }
        if (eps == null && err == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        eps?.let { l -> items(l, key = { it.id }) { e -> EpisodeRow(e, { onSearchEpisode(e) }, { onEpisodeReleases(e) }) } }
    }
}

/** Episodio in una riga: numero, titolo, data + stato scritto, icona di stato in cerchio; ricerca e release a destra (48dp). */
@Composable
private fun EpisodeRow(e: Episode, onSearch: () -> Unit, onReleases: () -> Unit) {
    val (label, tone, icon) = when {
        e.hasFile -> Triple(tr(R.string.t_scaricato_9b43), Tone.Ok, YIcons.Check)
        !e.monitored -> Triple(tr(R.string.t_non_monitorato_8847), Tone.Neutral, YIcons.EyeOff)
        else -> Triple(tr(R.string.t_mancante_ca11), Tone.Warn, YIcons.Clock)
    }
    val c = toneColor(tone)
    TonalCard(shape = Radii.s) {
        Row(Modifier.heightIn(min = 56.dp).padding(start = Space.m, top = Space.xs, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Text("%02d".format(e.number), style = MaterialTheme.typography.labelLarge.numeric(), color = MaterialTheme.colorScheme.outline, modifier = Modifier.width(28.dp))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(e.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(buildAnnotatedString {
                    if (e.airDate.isNotBlank()) withStyle(SpanStyle(color = MaterialTheme.colorScheme.outline)) { append("${e.airDate} · ") }
                    withStyle(SpanStyle(color = c)) { append(label) }
                }, style = MaterialTheme.typography.bodySmall.numeric(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.padding(start = Space.s).size(28.dp).clip(CircleShape).background(c.copy(alpha = ArrghTheme.status.containerAlpha)), Alignment.Center) {
                Icon(icon, null, Modifier.size(14.dp), tint = c)
            }
            IconAction(YIcons.Search, tr(R.string.t_cerca_episodio_80f3, e.number), onSearch)
            IconAction(YIcons.List, tr(R.string.t_release_dell_episodio_e680, e.number), onReleases)
        }
    }
}

/** Calendario unito: episodi (Sonarr) e uscite film (Radarr) dei prossimi giorni. */
@Composable
fun CalendarScreen(sonarr: Profile?, radarr: Profile?) {
    if (sonarr == null && radarr == null) { SetupNeeded(stringResource(R.string.s_sonarr_o_radarr), YIcons.Calendar); return }
    var days by remember { mutableIntStateOf(14) }
    var view by remember { mutableStateOf(CalendarView()) }
    var entries by remember { mutableStateOf<List<CalendarEntry>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(sonarr, radarr, days, tick) {
        entries = null; err = null
        val start = LocalDate.now().toString(); val end = LocalDate.now().plusDays(days.toLong()).toString()
        try {
            entries = withContext(Dispatchers.IO) {
                (sonarr?.let { SonarrClient(it).calendar(start, end) } ?: emptyList()) +
                    (radarr?.let { RadarrClient(it).calendar(start, end) } ?: emptyList())
            }.sortedWith(compareBy({ it.date }, { it.title }))
        } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    val ctx = LocalContext.current
    val sl = remember(sonarr) { sonarr?.let { p -> coil.ImageLoader.Builder(ctx).callFactory { dev.arrgh.app.net.Http.client(p) }.build() } }
    val rl = remember(radarr) { radarr?.let { p -> coil.ImageLoader.Builder(ctx).callFactory { dev.arrgh.app.net.Http.client(p) }.build() } }
    val plain = remember { coil.ImageLoader.Builder(ctx).build() }
    CalendarContent(days, { days = it }, entries, err, onRetry = { tick++ }, view = view, onView = { view = it },
        imageFor = { e -> if (e.poster == null) null else if (!e.posterLocal) plain else if (e.isSeries) sl else rl })
}

private val DAY_FMT get() = DateTimeFormatter.ofPattern("EEEE d MMMM", appLocale())

/** "Oggi", "Domani" oppure "giovedì 12 dicembre"; se la data non e' leggibile la mostra com'e'. */
internal fun dayLabel(date: String, today: LocalDate = LocalDate.now()): String {
    val d = runCatching { LocalDate.parse(date.take(10)) }.getOrNull() ?: return date
    return when (d) {
        today -> "Oggi"; today.plusDays(1) -> tr(R.string.t_domani_7bc7)
        else -> d.format(DAY_FMT).replaceFirstChar { it.titlecase(appLocale()) }
    }
}

private val DAY_SHORT get() = DateTimeFormatter.ofPattern("EEEE d", appLocale())

/** Agenda per giorno: selettore 7/14/30 giorni, legenda, intestazioni con "OGGI" in oro, uscite con filo colorato per tipo. */
@Composable
internal fun CalendarContent(days: Int, onDays: (Int) -> Unit, entries: List<CalendarEntry>?, err: String?, onRetry: () -> Unit,
                             view: CalendarView = CalendarView(), onView: (CalendarView) -> Unit = {}, imageFor: (CalendarEntry) -> coil.ImageLoader? = { null }) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Space.screen), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            val opts = listOf(7, 14, 30)
            // una sola riga: periodo (menu) e filtri. Niente legenda: ogni uscita dice gia' a parole se e' un episodio o un film
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    PillChip(true, { menu = true }, tr(R.string.n_giorni, days), leading = YIcons.Calendar)
                    DropdownMenu(menu, { menu = false }) { opts.forEach { d -> DropdownMenuItem(text = { Text(tr(R.string.t_prossimi_giorni_d2f4, d)) }, onClick = { onDays(d); menu = false },
                        leadingIcon = if (d == days) { { Icon(YIcons.Check, null) } } else null) } }
                }
                val kinds = listOf(tr(R.string.t_tutto_d75a), tr(R.string.t_episodi_a2a7), tr(R.string.t_film_bae9))
                PillChip(view.kind != 0, { onView(view.copy(kind = (view.kind + 1) % 3)) }, tr(R.string.n_mostra, kinds[view.kind]))
                PillChip(view.onlyMissing, { onView(view.copy(onlyMissing = !view.onlyMissing)) }, "Da scaricare", leading = if (view.onlyMissing) YIcons.Check else null)
                PillChip(view.onlyMonitored, { onView(view.copy(onlyMonitored = !view.onlyMonitored)) }, tr(R.string.t_monitorate_3321), leading = if (view.onlyMonitored) YIcons.Check else null)
                PillChip(view.onlySpecial, { onView(view.copy(onlySpecial = !view.onlySpecial)) }, tr(R.string.t_premiere_e_finali_72b9), leading = if (view.onlySpecial) YIcons.Check else null)
            }
        }
        val l = entries?.let { applyCalendarView(it, view) }
        when {
            l == null && err != null -> UnreachableState(err, onRetry)
            l == null -> LoadingBox()
            l.isEmpty() -> if (view.active) EmptyBox(stringResource(R.string.s_niente_con_questi_filtri), YIcons.Calendar, tr(R.string.t_nessuna_uscita_corrisponde_ai_filt_0a0a, days))
                else EmptyBox(stringResource(R.string.s_mare_calmo_allorizzonte), YIcons.Calendar, tr(R.string.t_niente_in_programma_nei_prossimi_g_4470, days))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
                l.groupBy { it.date }.forEach { (date, list) ->
                    item(key = "h$date") { DayHeader(date, list.size) }
                    items(list, key = { "$date${it.title}${it.subtitle}" }) { e -> CalendarRow(e, imageFor(e)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayHeader(date: String, count: Int) {
    val today = LocalDate.now()
    val d = runCatching { LocalDate.parse(date.take(10)) }.getOrNull()
    FlowRow(Modifier.fillMaxWidth().padding(top = Space.m, bottom = Space.xxs, start = Space.xs).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        if (d == today) Text(stringResource(R.string.s_oggi), style = MaterialTheme.typography.labelSmall.overline(), color = ArrghTheme.status.onBrand,
            modifier = Modifier.align(Alignment.CenterVertically).clip(Radii.full).background(ArrghTheme.status.brand).padding(horizontal = Space.s, vertical = 3.dp))
        val label = if (d != null && (d == today || d == today.plusDays(1)) ) {
            (if (d == today) "" else tr(R.string.x_domani)) + d.format(DAY_SHORT).replaceFirstChar { it.titlecase(appLocale()) }
        } else dayLabel(date)
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterVertically))
        Text(if (count == 1) tr(R.string.n_uscita_1) else tr(R.string.n_uscite, count), style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.align(Alignment.CenterVertically))
    }
}

@Composable
private fun LegendItem(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(Radii.xs).background(color)); Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Uscita: filo colorato a sinistra (episodio blu, film rosa, verde se il file e' gia' arrivato) + etichetta scritta del tipo. */
@Composable
private fun CalendarRow(e: CalendarEntry, loader: coil.ImageLoader? = null) {
    val c = when { e.hasFile -> toneColor(Tone.Ok); e.isSeries -> toneColor(Tone.Active); else -> ArrghTheme.status.movie }
    val kind = (if (e.isSeries) tr(R.string.t_episodio_b87f) else tr(R.string.t_film_bae9)) + (if (e.premiere) " · inizio stagione" else "") + (if (e.finale) " · finale" else "") +
        (if (!e.monitored) " · " + tr(R.string.y_non_monitorato) else "") + if (e.hasFile) " · " + tr(R.string.y_gia_in_libreria) else ""
    TonalCard {
        Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 72.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(c))
            Spacer(Modifier.width(Space.m))
            if (e.poster != null && loader != null) CoverArt(e.poster, loader, e.title, Modifier.padding(vertical = 10.dp).width(44.dp).height(66.dp))
            else Box(Modifier.size(44.dp).clip(Radii.s).background(c.copy(alpha = ArrghTheme.status.containerAlpha)), Alignment.Center) {
                Icon(if (e.isSeries) YIcons.Tv else YIcons.Movie, null, Modifier.size(22.dp), tint = c)
            }
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                Text(e.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (e.subtitle.isNotBlank()) Text(e.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(kind.uppercase(), style = MaterialTheme.typography.labelSmall.overline(), color = c, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Space.xs))
            }
            if (e.hasFile) Icon(YIcons.CheckCircle, null, Modifier.padding(horizontal = Space.m).size(20.dp), tint = c)
            else Spacer(Modifier.width(Space.m))
        }
    }
}
