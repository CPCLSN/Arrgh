package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MoviesScreen(p: Profile?, bio: Biometrics, snack: (String) -> Unit) {
    if (p == null) { SetupNeeded(stringResource(R.string.s_radarr), YIcons.Movie); return }
    val client = remember(p) { RadarrClient(p) }
    val (authLoader, plainLoader) = rememberLoaders(p)
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) } // 0 libreria, 1 coda
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var sort by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var bulkSearch by remember { mutableStateOf<List<Int>?>(null) }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    var query by remember { mutableStateOf("") }
    var library by remember { mutableStateOf<List<Movie>?>(null) }
    var results by remember { mutableStateOf<List<Movie>?>(null) }
    var queue by remember { mutableStateOf<List<QueueItem>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var toAdd by remember { mutableStateOf<Movie?>(null) }
    var detail by remember { mutableStateOf<Movie?>(null) }
    var releases by remember { mutableStateOf<ReleaseRequest?>(null) }

    LaunchedEffect(client, tick) {
        try {
            withContext(Dispatchers.IO) { client.movies() to client.queue() }.let { library = it.first; queue = it.second }
            err = null
        } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    fun act(okMsg: String, block: RadarrClient.() -> Unit) = scope.launch {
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

    toAdd?.let { m ->
        AddDialog(m.title, m.year, "Radarr", client.arr, "radarr", onDismiss = { toAdd = null }) { quality, root, monitored, searchNow, _ ->
            toAdd = null
            act(tr(R.string.t_aggiunto_665e, m.title)) { add(m, quality, root, monitored, searchNow) }
            results = null; query = ""
        }
    }
    releases?.let { ReleasesDialog(it, snack) { releases = null } }
    detail?.let { m ->
        MovieDetail(m, authLoader, plainLoader, bio, onDismiss = { detail = null },
            onReleases = { releases = ReleaseRequest("${m.title} (${m.year})", { client.releases(m.id) }, { client.arr.grab(it) }); detail = null },
            onMonitor = { on -> act(if (on) tr(R.string.t_monitorato_db8c) else tr(R.string.t_non_monitorato_8847)) { setMonitored(m.id, on) }; detail = null },
            onSearch = { act(tr(R.string.t_ricerca_avviata_ccef)) { search(m.id) }; detail = null },
            onDelete = { files -> act(if (files) tr(R.string.t_eliminato_con_i_file_05d5) else tr(R.string.t_eliminato_3e26)) { delete(m.id, files) }; detail = null })
    }

    bulkSearch?.let { ids ->
        ConfirmDialog(if (ids.size == 1) tr(R.string.t_cercare_1_film_94d1) else tr(R.string.t_cercare_film_3cfc, ids.size),
            tr(R.string.t_radarr_interroga_gli_indexer_per_o_abcf), tr(R.string.s_cerca),
            onConfirm = { act(tr(R.string.t_ricerca_avviata_per_film_57b0, ids.size)) { searchBulk(ids) }; selected = emptySet(); bulkSearch = null }, onDismiss = { bulkSearch = null })
    }
    MediaScaffold(query, { query = it; if (it.isBlank()) results = null }, { doSearch() }, tr(R.string.t_cerca_o_filtra_film_9147),
        tab, { tab = it }, if (results != null) tr(R.string.t_risultati_bcc1) else tr(R.string.d_libreria_n, library?.size ?: 0), tr(R.string.d_coda_n, queue?.size ?: 0),
        err, onRetry = { tick++ }) {
        if (busy) LoadingBox()
        else if (tab == 1) QueueList(queue, onRemove = { q, client2, bl -> act(tr(R.string.t_rimosso_dalla_coda_a10b)) { arr.removeFromQueue(q.id, client2, bl) } })
        else {
            val f = MovieFilter.entries[filter.coerceIn(0, MovieFilter.entries.size - 1)]
            val shown = results ?: library?.filter { f.test(it) && (query.isBlank() || it.title.contains(query, true)) }?.let { sortMovies(it, MovieSort.entries[sort.coerceIn(0, MovieSort.entries.size - 1)]) }
            Column(Modifier.fillMaxSize()) {
                if (selected.isNotEmpty()) {
                    SelectionBar(selected.size,
                        onMonitor = { val ids = selected.toList(); act(tr(R.string.t_monitorati_4742)) { setMonitoredBulk(ids, true) }; selected = emptySet() },
                        onUnmonitor = { val ids = selected.toList(); act(tr(R.string.t_non_piu_monitorati_3d5c)) { setMonitoredBulk(ids, false) }; selected = emptySet() },
                        onSearch = { bulkSearch = selected.toList() }, onClear = { selected = emptySet() })
                    Spacer(Modifier.height(Space.xs))
                } else if (results == null && !library.isNullOrEmpty()) {
                    val counts = MovieFilter.entries.map { e -> library?.count { e.test(it) } ?: 0 }
                    FilterRow(MovieFilter.entries.map { it.label }, counts, MovieFilter.entries.indexOf(f),
                        leading = { SortChip(MovieSort.entries[sort.coerceIn(0, MovieSort.entries.size - 1)].label, MovieSort.entries.map { it.label }) { sort = it } }) { filter = it }
                    val missingIds = if (f == MovieFilter.Missing) shown?.filter { it.inLibrary }?.map { it.id }.orEmpty() else emptyList()
                    if (missingIds.isNotEmpty()) OutlinedButton(onClick = { bulkSearch = missingIds }, modifier = Modifier.padding(horizontal = Space.screen)) {
                        Icon(YIcons.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(tr(R.string.t_cerca_tutti_i_mancanti_5323, missingIds.size))
                    }
                    Spacer(Modifier.height(Space.xs))
                }
                Box(Modifier.weight(1f)) {
                    when {
                        shown == null && err == null -> LoadingBox()
                        shown != null && shown.isEmpty() -> if (results != null) EmptyBox(stringResource(R.string.s_niente_allorizzonte), YIcons.Search, tr(R.string.t_nessun_risultato_prova_con_un_altr_9c92))
                            else if (f != MovieFilter.All) EmptyBox(stringResource(R.string.s_niente_qui), YIcons.Movie, tr(R.string.x_nessun_film_filtro, f.label))
                            else EmptyBox(stringResource(R.string.s_nessun_film_nella_stiva), YIcons.Movie, if (query.isBlank()) tr(R.string.t_cerca_un_titolo_qui_sopra_per_aggi_f665) else tr(R.string.t_nessun_film_in_libreria_corrispond_72e4))
                        shown != null -> MovieList(shown, authLoader, plainLoader, selected = selected, onLongClick = { m -> if (m.inLibrary && results == null) selected = selected + m.id },
                            onClick = { m -> if (selected.isNotEmpty() && m.inLibrary) selected = selected.toggle(m.id) else if (m.inLibrary) detail = m else toAdd = m },
                            featured = if (results == null && query.isBlank() && f == MovieFilter.All) library?.filter { it.hasFile && recentlyAdded(addedOf(it.raw)) }?.maxByOrNull { addedOf(it.raw) } else null)
                    }
                }
            }
        }
    }
}

/** (featured prima di onClick: la lambda finale delle chiamate esistenti resta onClick.)
 * Griglia della libreria (3 colonne in verticale, adattiva in orizzontale), con l'ultimo arrivato in testa se c'e'. */
@Composable
internal fun MovieList(shown: List<Movie>, auth: ImageLoader, plain: ImageLoader, featured: Movie? = null, selected: Set<Int> = emptySet(),
                       onLongClick: (Movie) -> Unit = {}, onClick: (Movie) -> Unit) {
    val lead = featured ?: shown.firstOrNull { it.poster != null }
    PublishAmbient(lead?.poster, if (lead?.posterLocal == true) auth else plain)
    LazyVerticalGrid(GridCells.Adaptive(100.dp), Modifier.fillMaxSize(), contentPadding = ListPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (featured != null) item(key = "featured", span = { GridItemSpan(maxLineSpan) }) {
            FeaturedCard(tr(R.string.t_appena_arrivato_980d), featured.title, listOf(addedLabel(addedOf(featured.raw)), if (featured.year > 0) "${featured.year}" else "")
                .filter { it.isNotBlank() }.joinToString(" · "), featured.poster, featured.posterLocal, auth, plain, YIcons.Movie) { onClick(featured) }
        }
        items(shown, key = { "${it.id}-${it.tmdbId}" }) { m -> MovieTile(m, auth, plain, onClick = { onClick(m) }, selected = m.inLibrary && m.id in selected, onLongClick = { onLongClick(m) }) }
    }
}

private fun movieState(m: Movie): Triple<TileBadge, String, Tone> = when {
    m.hasFile -> Triple(TileBadge.Done, tr(R.string.t_scaricato_9b43), Tone.Ok)
    m.inLibrary && m.monitored -> Triple(TileBadge.Waiting, tr(R.string.t_monitorato_db8c), Tone.Active)
    m.inLibrary -> Triple(TileBadge.Idle, tr(R.string.t_non_monitorato_8847), Tone.Neutral)
    else -> Triple(TileBadge.Add, "Da aggiungere", Tone.Neutral)
}

@Composable
private fun MovieTile(m: Movie, auth: ImageLoader, plain: ImageLoader, onClick: () -> Unit, selected: Boolean = false, onLongClick: (() -> Unit)? = null) {
    val (badge, label, tone) = movieState(m)
    val missing = m.inLibrary && !m.hasFile && m.monitored && m.raw.optBoolean("isAvailable")
    MediaTile(m.title, m.year, m.poster, m.posterLocal, auth, plain, YIcons.Movie, badge, label, tone, onClick, selected = selected, onLongClick = onLongClick,
        cornerLabel = if (m.hasFile) fmtBytes(m.sizeOnDisk) else if (missing) tr(R.string.t_mancante_ca11) else null, cornerWarn = missing, rating = ratingOf(m.raw))
}

@Composable
private fun MovieDetail(m: Movie, auth: ImageLoader, plain: ImageLoader, bio: Biometrics, onDismiss: () -> Unit, onReleases: () -> Unit,
                        onMonitor: (Boolean) -> Unit, onSearch: () -> Unit, onDelete: (Boolean) -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) DeleteWithFilesDialog(tr(R.string.t_eliminare_il_film_a906), "${m.title} (${m.year})", onDismiss = { confirmDelete = false }) { files ->
        confirmDelete = false
        if (files && bio.available()) bio.prompt(onOk = { onDelete(true) }, onFail = {}, title = tr(R.string.t_conferma_eliminazione_file_01dd)) else onDelete(files)
    }
    // titolo e anno stanno gia' nella testata con la locandina: la barra in alto resta solo con la X
    FullScreenDialog("", onDismiss) { pad ->
        MovieDetailBody(m, auth, plain, Modifier.padding(pad), onReleases, onMonitor, onSearch, onDelete = { confirmDelete = true })
    }
}

private fun releaseStatus(st: String) = when (st.lowercase()) {
    "released" -> tr(R.string.x_uscito); "incinemas" -> tr(R.string.x_al_cinema); "announced" -> tr(R.string.x_annunciato); "tba" -> tr(R.string.x_da_annunciare); "deleted" -> tr(R.string.x_rimosso); else -> st
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MovieDetailBody(m: Movie, auth: ImageLoader, plain: ImageLoader, modifier: Modifier, onReleases: () -> Unit,
                             onMonitor: (Boolean) -> Unit, onSearch: () -> Unit, onDelete: () -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        DetailHeader(m.poster, m.posterLocal, auth, plain, YIcons.Movie, raw = m.raw) {
            Text(m.title, style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
            MetaLine(if (m.year > 0) "${m.year}" else "", releaseStatus(m.status))
        }
        Column(Modifier.padding(Space.screen), verticalArrangement = Arrangement.spacedBy(Space.l)) {
            when {
                m.hasFile -> StatusCard(YIcons.CheckCircle, tr(R.string.t_scaricato_9b43), listOfNotNull(fileQuality(m.raw), fmtBytes(m.sizeOnDisk)).joinToString(" · "), Tone.Ok)
                m.monitored -> StatusCard(YIcons.Clock, tr(R.string.t_in_attesa_di_una_release_baa3), tr(R.string.t_monitorato_verra_scaricato_appena_0b4c), Tone.Active)
                else -> StatusCard(YIcons.EyeOff, tr(R.string.t_non_ancora_scaricato_227b), tr(R.string.t_non_monitorato_avvia_una_ricerca_o_7377), Tone.Warn)
            }
            Overview(m.overview)
            Panel { SwitchRow(tr(R.string.t_monitorato_db8c), m.monitored, onMonitor, supporting = tr(R.string.t_scarica_in_automatico_quando_e_dis_55c4), icon = YIcons.Eye) }
            DetailActions(if (m.hasFile) tr(R.string.y_versione_migliore) to onSearch else tr(R.string.y_cerca_ora) to onSearch, YIcons.Search, tr(R.string.y_scegli_release) to onReleases, YIcons.List,
                tr(R.string.b_elimina_film) to onDelete, primaryFilled = !m.hasFile)
        }
    }
}

/** Scelta di profilo qualita' e cartella root (le ultime scelte sono ricordate nelle preferenze non segrete). */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun AddDialog(title: String, year: Int, kind: String, arr: ArrClient, prefKey: String, onDismiss: () -> Unit,
              withMonitorMode: Boolean = false,
              onConfirm: (quality: Int, root: String, monitored: Boolean, searchNow: Boolean, mode: String) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { uiPrefs(ctx) }
    var profiles by remember { mutableStateOf<List<Named>?>(null) }
    var roots by remember { mutableStateOf<List<RootFolder>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var quality by remember { mutableIntStateOf(prefs.getInt("${prefKey}_quality", -1)) }
    var root by remember { mutableStateOf(prefs.getString("${prefKey}_root", null)) }
    var monitored by remember { mutableStateOf(true) }
    var searchNow by remember { mutableStateOf(true) }
    var mode by remember { mutableStateOf(prefs.getString("${prefKey}_mode", "all") ?: "all") }
    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) { arr.qualityProfiles() to arr.rootFolders() }.let { (q, r) ->
                profiles = q; roots = r
                if (q.none { it.id == quality }) quality = q.firstOrNull()?.id ?: -1
                if (r.none { it.path == root }) root = r.firstOrNull()?.path
            }
        } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    FullScreenDialog(tr(R.string.n_aggiungi_a, kind), onDismiss, subtitle = if (year > 0) "$title ($year)" else title, bottomBar = {
        ActionBar {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.s_annulla)) }
            Button(enabled = quality >= 0 && root != null, onClick = {
                prefs.edit().putInt("${prefKey}_quality", quality).putString("${prefKey}_root", root).putString("${prefKey}_mode", mode).apply()
                onConfirm(quality, root!!, monitored, searchNow, mode)
            }) { Icon(YIcons.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_aggiungi)) }
        }
    }) { pad ->
        AddBody(Modifier.padding(pad), title, year, err, profiles, roots, quality, { quality = it }, root, { root = it },
            withMonitorMode, mode, { mode = it }, monitored, { monitored = it }, searchNow, { searchNow = it })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddBody(modifier: Modifier, title: String, year: Int, err: String?, profiles: List<Named>?, roots: List<RootFolder>?,
                     quality: Int, onQuality: (Int) -> Unit, root: String?, onRoot: (String) -> Unit,
                     withMonitorMode: Boolean, mode: String, onMode: (String) -> Unit,
                     monitored: Boolean, onMonitored: (Boolean) -> Unit, searchNow: Boolean, onSearchNow: (Boolean) -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.screen), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Text(if (year > 0) "$title ($year)" else title, style = MaterialTheme.typography.titleLarge)
        err?.let { ErrorBanner(it) }
        if (profiles == null && err == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        profiles?.let { l ->
            SectionHeader(stringResource(R.string.s_profilo_qualit), YIcons.Gauge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                l.forEach { FilterChip(quality == it.id, { onQuality(it.id) }, label = { Text(it.name) },
                    leadingIcon = if (quality == it.id) { { Icon(YIcons.Check, null, Modifier.size(18.dp)) } } else null) }
            }
        }
        roots?.let { l ->
            SectionHeader(stringResource(R.string.s_cartella), YIcons.Folder)
            Column { l.forEach { RadioRow(it.path, if (it.freeBytes >= 0) tr(R.string.n_liberi, fmtBytes(it.freeBytes)) else null, root == it.path) { onRoot(it.path) } } }
        }
        if (withMonitorMode) {
            SectionHeader(stringResource(R.string.s_episodi_da_monitorare), YIcons.Eye)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                MONITOR_MODES.forEach { (k, l) -> FilterChip(mode == k, { onMode(k) }, label = { Text(l) },
                    leadingIcon = if (mode == k) { { Icon(YIcons.Check, null, Modifier.size(18.dp)) } } else null) }
            }
        }
        SectionHeader(stringResource(R.string.s_opzioni), YIcons.Settings)
        Column {
            CheckRow(tr(R.string.t_monitorato_db8c), monitored, onMonitored)
            CheckRow(tr(R.string.t_cerca_subito_7992), searchNow, onSearchNow, supporting = tr(R.string.t_avvia_la_ricerca_appena_aggiunto_bdf1))
        }
    }
}


/** Qualita' del file scaricato ("Bluray-1080p"), se Radarr la riporta. */
internal fun fileQuality(raw: org.json.JSONObject): String? =
    raw.optJSONObject("movieFile")?.optJSONObject("quality")?.optJSONObject("quality")?.optString("name")?.takeIf { it.isNotBlank() && it != "Unknown" }
