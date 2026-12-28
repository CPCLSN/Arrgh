package dev.arrgh.app.ui

import dev.arrgh.app.appLocale
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.*
import coil.ImageLoader
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import org.json.JSONArray
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import dev.arrgh.app.net.SessionInfo
import dev.arrgh.app.net.TransmissionClient
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Radii
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.bigNumber
import dev.arrgh.app.ui.theme.numeric
import dev.arrgh.app.ui.theme.overline
import dev.arrgh.app.ui.theme.mono
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun statusLabel(t: Torrent) = when {
    t.error.isNotBlank() -> tr(R.string.t_errore_20e4)
    else -> when (t.status) {
        0 -> if (t.progress >= 1.0) tr(R.string.t_completato_b34c) else tr(R.string.s_in_pausa_x); 1 -> tr(R.string.s_coda_verifica); 2 -> tr(R.string.s_verifica); 3 -> tr(R.string.s_in_coda)
        4 -> tr(R.string.s_scaricando); 5 -> tr(R.string.s_coda_seed); 6 -> tr(R.string.s_seeding); else -> "?"
    }
}
internal fun fmtBytes(b: Long): String = when {
    b < 0 -> "?"
    b >= 1L shl 40 -> "%.1f TB".format(b / (1L shl 40).toDouble())
    b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> "%.0f MB".format(b / (1L shl 20).toDouble())
    else -> "%d KB".format(b / 1024)
}
internal fun fmtEta(s: Long): String = when {
    s < 0 -> "" ; s < 60 -> "${s}s"; s < 3600 -> "${s / 60}m"; s < 86400 -> "${s / 3600}h ${s % 3600 / 60}m"; else -> "${s / 86400}g"
}

/** Tono e icona dello stato: il colore non e' mai l'unica informazione (c'e' sempre l'etichetta). */
private fun toneOf(t: Torrent) = when {
    t.error.isNotBlank() -> Tone.Error to YIcons.Error
    t.status == 4 -> Tone.Active to YIcons.ArrowDown
    t.status == 6 -> Tone.Ok to YIcons.ArrowUp
    t.status == 0 && t.progress >= 1.0 -> Tone.Active to YIcons.Check
    t.status == 0 -> Tone.Neutral to YIcons.Pause
    else -> Tone.Warn to YIcons.Clock
}

@Composable
fun DownloadsScreen(p: Profile?, bio: Biometrics, snack: (String) -> Unit, radarr: Profile? = null, sonarr: Profile? = null) {
    if (p == null) { SetupNeeded(stringResource(R.string.s_transmission), YIcons.Download); return }
    val client = remember(p) { TransmissionClient(p) }
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Torrent>?>(null) }
    var info by remember { mutableStateOf<SessionInfo?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var toRemove by remember { mutableStateOf<Torrent?>(null) }
    val ctx = LocalContext.current
    val prefs = remember { uiPrefs(ctx) }
    var view by remember { mutableStateOf(TorrentView(SortKey.of(prefs.getString("tr_sort", null)), prefs.getBoolean("tr_desc", true),
        StatusFilter.of(prefs.getString("tr_filter", null)))) }
    var openHash by remember { mutableStateOf<String?>(null) }
    var showServer by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Torrent?>(null) }
    val presets = remember(p.id) { mutableStateOf(DirPresets.load(ctx, p.id)) }
    val finder = remember(radarr, sonarr) { CoverFinder(radarr?.let { RadarrClient(it) }, sonarr?.let { SonarrClient(it) }) }
    val coverLoader = remember { if (finder.available) ImageLoader.Builder(ctx).build() else null }
    // copertine dalla cache condivisa con l'elenco Attivita' e la Plancia: un solo tentativo per titolo finche' l'app e' aperta
    val covers = CoverCache.refs
    var matching by remember { mutableStateOf<Torrent?>(null) }
    val hashes = list?.map { it.hash }.orEmpty()
    LaunchedEffect(hashes, finder) {
        if (finder.available) CoverCache.ensure(ctx, finder, list.orEmpty().map { CoverCache.key(it) to it.name })
    }

    LaunchedEffect(client, tick) {
        while (true) {
            try {
                withContext(Dispatchers.IO) { client.torrents() to client.session() }.let { list = it.first; info = it.second }
                err = null
            } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
            delay(5000)
        }
    }
    fun act(okMsg: String, block: TransmissionClient.() -> Unit) = scope.launch {
        try { withContext(Dispatchers.IO) { client.block() }; snack(okMsg) }
        catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
        tick++
    }

    matching?.let { t ->
        CoverMatchDialog(t, finder, onDismiss = { matching = null }) { ref ->
            matching = null; CoverCache.put(ctx, CoverCache.key(t), ref)
        }
    }
    if (showServer) TransmissionServerScreen(client, p, presets, snack, onDismiss = { showServer = false; tick++ })
    list?.firstOrNull { it.hash == openHash }?.let { t ->
        TorrentDetail(t, onDismiss = { openHash = null },
            onToggle = { if (t.status == 0) act(tr(R.string.t_avviato_68ea)) { start(listOf(t.hash)) } else act(tr(R.string.t_fermato_05ee)) { stop(listOf(t.hash)) } },
            onVerify = { act(tr(R.string.t_verifica_avviata_fabc)) { verify(listOf(t.hash)) } },
            onMove = { moving = t }, onRemove = { toRemove = t })
    }
    moving?.let { t ->
        MoveDialog(t, client, info?.downloadDir ?: "", presets.value, onDismiss = { moving = null }) { dir, move ->
            moving = null; act(tr(R.string.t_spostamento_avviato_9f35)) { setLocation(listOf(t.hash), dir, move) }
        }
    }
    if (showAdd) AddTorrentDialog(client, info?.downloadDir ?: "", presets.value, onDone = { msg -> showAdd = false; snack(msg); tick++ }, onDismiss = { showAdd = false })
    toRemove?.let { t ->
        RemoveDialog(t, onDismiss = { toRemove = null }) { withData ->
            val go = { act(if (withData) tr(R.string.t_rimosso_con_i_file_6e6f) else tr(R.string.t_rimosso_a5e7)) { remove(listOf(t.hash), withData) }; Unit }
            if (withData && bio.available()) bio.prompt(onOk = go, onFail = { snack(it) }, title = tr(R.string.t_conferma_eliminazione_file_01dd)) else go()
        }
    }

    DownloadsContent(list, info, err,
        onRetry = { tick++ },
        onAdd = { showAdd = true },
        onToggle = { t -> if (t.status == 0) act(tr(R.string.t_avviato_68ea)) { start(listOf(t.hash)) } else act(tr(R.string.t_fermato_05ee)) { stop(listOf(t.hash)) } },
        onVerify = { t -> act(tr(R.string.t_verifica_avviata_fabc)) { verify(listOf(t.hash)) } },
        onRemove = { t -> toRemove = t },
        view = view,
        onView = { v -> view = v; prefs.edit().putString("tr_sort", v.sort.name).putBoolean("tr_desc", v.desc).putString("tr_filter", v.filter.name).apply() },
        onOpen = { t -> openHash = t.hash },
        onServer = { showServer = true },
        covers = covers, coverLoader = coverLoader, onMatch = { matching = it })
}

/**
 * Parte visiva della schermata Download (senza stato ne' rete). Velocita', modalita' lenta e pausa/ripresa di tutto
 * stanno nel Timone (pillola in alto e pannello dei limiti): qui restano ricerca, filtri, ordinamento, spazio libero,
 * accesso al server e l'elenco, che parte subito sotto i filtri.
 */
@Composable
internal fun DownloadsContent(list: List<Torrent>?, info: SessionInfo?, err: String?, onRetry: () -> Unit, onAdd: () -> Unit,
                              onToggle: (Torrent) -> Unit, onVerify: (Torrent) -> Unit, onRemove: (Torrent) -> Unit,
                              view: TorrentView = TorrentView(), onView: (TorrentView) -> Unit = {}, onOpen: (Torrent) -> Unit = {},
                              onServer: () -> Unit = {}, covers: Map<String, CoverRef?> = emptyMap(), coverLoader: ImageLoader? = null, onMatch: (Torrent) -> Unit = {}) {
    // luce di sala: copertina stabile (non cambia a ogni aggiornamento delle velocita'): il torrent in download aggiunto
    // per ultimo che ha una copertina, altrimenti l'ultimo aggiunto con copertina
    val byAdded = list.orEmpty().sortedByDescending { it.addedDate }
    val lead = (byAdded.filter { it.status == 4 } + byAdded).firstNotNullOfOrNull { covers[it.hash.lowercase()]?.poster }
    PublishAmbient(lead, coverLoader)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        val l = list
        if (l != null && l.isNotEmpty()) {
            val shown = applyView(l, view)
            // errore e barra dei filtri scorrono insieme ai torrent (in orizzontale o con font grandi lo spazio e' poco)
            val entries = groupBySeries(shown) { t -> prettyTitle(t.name, covers[t.hash.lowercase()]?.takeIf { it.poster != null }?.title) }
            var open by rememberSaveable { mutableStateOf(setOf<String>()) }
            LazyColumn(Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(start = Space.screen, end = Space.screen, top = Space.xs, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(Space.s)) {
                err?.let { item(key = "err") { ErrorBanner(it, onRetry) } }
                item(key = "viewbar") { ViewBar(view, onView, l, info?.freeBytes, onServer) }
                // in evidenza: il torrent in download piu' avanti (solo con filtro e ricerca a riposo, per non duplicare la lista filtrata)
                val going = l.filter { it.status == 4 && it.error.isBlank() }.sortedByDescending { it.progress }
                if (going.isNotEmpty() && view.query.isBlank()) item(key = "hero") { val t = going[0]; val c = covers[t.hash.lowercase()]
                    DownloadHero(prettyTitle(t.name, c?.title?.takeIf { c.poster != null }), t.progress.toFloat(), t.rateDown, t.eta, c?.poster, coverLoader,
                        going.size - 1, Modifier.animateItem(), media = c?.poster != null || looksLikeMedia(t.name), onPause = { onToggle(t) }, onClick = { onOpen(t) }) }
                val heroHash = if (going.isNotEmpty() && view.query.isBlank()) going[0].hash else null
                if (shown.isEmpty()) item(key = "nomatch") {
                    Column(Modifier.fillMaxWidth().padding(vertical = Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.s_nessun_bottino_in_vista), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.s_nessun_torrent_corrisponde_a_filtri_e), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                entries.map { e -> TorrentGroup(e.key, e.items.filter { it.hash != heroHash }) }.filter { it.items.isNotEmpty() }.forEach { e ->
                    if (e.items.size == 1) { val t = e.items[0]
                        item(key = t.hash) { TorrentRow(t, onToggle = { onToggle(t) }, onVerify = { onVerify(t) }, onRemove = { onRemove(t) }, onOpen = { onOpen(t) },
                            cover = covers[t.hash.lowercase()], coverLoader = coverLoader, onMatch = { onMatch(t) }, modifier = Modifier.animateItem()) } }
                    else {
                        val isOpen = e.key in open
                        item(key = "g:" + e.key) { SeriesGroupCard(e.key, e.items, covers[e.items[0].hash.lowercase()], coverLoader, isOpen,
                            { open = if (isOpen) open - e.key else open + e.key }, Modifier.animateItem()) }
                        if (isOpen) items(e.items, key = { it.hash }) { t -> TorrentRow(t, onToggle = { onToggle(t) }, onVerify = { onVerify(t) }, onRemove = { onRemove(t) }, onOpen = { onOpen(t) },
                            cover = covers[t.hash.lowercase()], coverLoader = coverLoader, onMatch = { onMatch(t) }, modifier = Modifier.padding(start = Space.l).animateItem(), inGroup = true) }
                    }
                }
            }
        } else Column(Modifier.fillMaxSize()) {
            // anche con la stiva vuota restano spazio libero e accesso al server
            info?.let { i -> Row(Modifier.fillMaxWidth().padding(start = Space.screen + Space.xs, end = Space.s), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.t_liberi_56b5, fmtBytes(i.freeBytes)), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onServer, modifier = Modifier.heightIn(min = Space.touch)) { Icon(YIcons.Server, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_server)) }
            } }
            if (l != null) err?.let { Box(Modifier.padding(horizontal = Space.screen)) { ErrorBanner(it, onRetry) } }
            when {
                l == null && err != null -> UnreachableState(err, onRetry)
                l == null -> LoadingBox()
                else -> EmptyBox(stringResource(R.string.s_stiva_vuota_capitano), YIcons.Download, tr(R.string.t_nessun_torrent_a_bordo_aggiungi_un_4f85))
            }
        }
        // si restringe a sola icona appena si scorre: non copre le righe
        ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(YIcons.Add, tr(R.string.s_aggiungi)) }, text = { Text(stringResource(R.string.s_aggiungi)) }, expanded = listState.firstVisibleItemIndex == 0,
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shape = Radii.full,
            modifier = Modifier.align(Alignment.BottomEnd).padding(Space.l))
    }
}

/**
 * Riga torrent: copertina (o icona file per cio' che non e' un film/serie), titolo su due righe, release in monospazio solo se dice
 * qualcosa in piu' del titolo, poi DUE righe di cifre: la prima dice lo stato (percentuale e velocita', oppure In seed / Completato
 * con il ratio), la seconda i dettagli (quantita', invio, ratio). A destra un solo pulsante: pausa/riprendi. Tocco = dettagli,
 * pressione lunga = altre azioni (anche come azioni di TalkBack).
 */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TorrentRow(t: Torrent, onToggle: () -> Unit, onVerify: () -> Unit, onRemove: () -> Unit, onOpen: () -> Unit = {},
                        cover: CoverRef? = null, coverLoader: ImageLoader? = null, onMatch: () -> Unit = {}, modifier: Modifier = Modifier, inGroup: Boolean = false) {
    var menu by remember { mutableStateOf(false) }
    val (tone, _) = toneOf(t)
    val st = ArrghTheme.status
    val err = t.error.isNotBlank()
    val completed = !err && t.status == 0 && t.progress >= 1.0   // finito e fermo: non condivide
    val seeding = !err && (t.status == 5 || t.status == 6)
    val done = seeding || completed
    val paused = t.status == 0
    // dentro il gruppo della serie basta l'episodio: la locandina e il nome della serie sono gia' nella riga del gruppo
    val full = prettyTitle(t.name, cover?.title?.takeIf { cover.poster != null })
    val title = if (inGroup) full.substringAfter(" · ") else full
    val bar = when { err -> st.error; t.status == 4 -> if (st.dark) st.brand else st.brandInk; else -> toneColor(tone) }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val toggleLabel = if (completed) tr(R.string.t_riprendi_il_seed_9b90) else if (paused) tr(R.string.t_riprendi_bf5b) else tr(R.string.t_metti_in_pausa_96d1)
    Surface(modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
        .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onClickLabel = tr(R.string.t_dettagli_eeb5), onLongClickLabel = tr(R.string.t_altre_azioni_bbc8))
        .semantics { customActions = listOfNotNull(
            CustomAccessibilityAction(toggleLabel) { onToggle(); true },
            CustomAccessibilityAction(tr(R.string.s_verifica)) { onVerify(); true },
            if (coverLoader != null) CustomAccessibilityAction(tr(R.string.t_abbina_copertina_ed6e)) { onMatch(); true } else null,
            CustomAccessibilityAction(tr(R.string.t_rimuovi_3501)) { onRemove(); true }) },
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, if (err) st.error.copy(alpha = 0.35f) else lineColor())) {
      Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = Space.s), verticalAlignment = Alignment.CenterVertically) {
        if (!inGroup) { CoverArt(cover?.poster, coverLoader, title, Modifier.width(46.dp).height(68.dp), dim = done, media = cover?.poster != null || looksLikeMedia(t.name))
            Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!sameName(title, t.name)) Text(t.name, style = MaterialTheme.typography.labelSmall.mono(), fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (err) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
                Icon(YIcons.Warning, null, Modifier.size(14.dp).padding(top = 1.dp), tint = st.error); Spacer(Modifier.width(Space.xs))
                Text(t.error, color = st.error, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!done) ColorProgress(t.progress.toFloat(), bar, Modifier.padding(top = Space.s))
            // riga 1: lo stato, in grande
            FlowRow(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (done) { StateBadge(if (seeding) DlState.SEEDING else DlState.COMPLETED, statusLabel(t)); RatioBadge(t.ratio, true) }
                else {
                    Text("%.0f%%".format(t.progress * 100), style = MaterialTheme.typography.labelLarge.numeric(), fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, maxLines = 1)
                    when {
                        err -> {}
                        t.status == 4 -> {
                            Text("\u2193 ${fmtRate(t.rateDown)}", style = MaterialTheme.typography.labelMedium.numeric(), color = dim, maxLines = 1)
                            if (t.eta >= 0) Text(etaShort(t.eta), style = MaterialTheme.typography.labelMedium.numeric(), color = dim, maxLines = 1)
                        }
                        paused -> StateBadge(DlState.PAUSED, statusLabel(t))
                        else -> Text(statusLabel(t).lowercase(), style = MaterialTheme.typography.labelMedium, color = dim, maxLines = 1)
                    }
                }
            }
            // riga 2: i dettagli, in piccolo
            val details = buildList {
                add(if (done) fmtBytes(t.size) else tr(R.string.n_x_di_y, fmtBytes((t.size * t.progress.coerceIn(0.0, 1.0)).toLong()), fmtBytes(t.size)))
                if (t.rateUp > 0) add("\u2191 ${fmtRate(t.rateUp)}")
                if (!done && t.ratio > 0) add("ratio ${"%.2f".format(appLocale(), t.ratio)}")
            }
            FlowRow(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                details.forEach { Text(it, style = MaterialTheme.typography.labelSmall.numeric(), color = MaterialTheme.colorScheme.outline, maxLines = 1) }
            }
        }
        Spacer(Modifier.width(Space.s))
        Box {
            FilledTonalIconButton(onClick = onToggle, modifier = Modifier.size(Space.touch),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = if (paused) dev.arrgh.app.ui.theme.ArrghTheme.tintInk else MaterialTheme.colorScheme.onSurface)) {
                Icon(if (paused) YIcons.Play else YIcons.Pause, "$toggleLabel $title", Modifier.size(20.dp))
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text(toggleLabel) }, leadingIcon = { Icon(if (paused) YIcons.Play else YIcons.Pause, null) }, onClick = { menu = false; onToggle() })
                if (coverLoader != null) DropdownMenuItem(text = { Text(stringResource(R.string.s_abbina_copertina)) }, leadingIcon = { Icon(YIcons.Search, null) }, onClick = { menu = false; onMatch() })
                DropdownMenuItem(text = { Text(stringResource(R.string.s_verifica)) }, leadingIcon = { Icon(YIcons.Refresh, null) }, onClick = { menu = false; onVerify() })
                DropdownMenuItem(text = { Text(stringResource(R.string.s_rimuovi), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(YIcons.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onRemove() })
            }
        }
      }
    }
}

@Composable
private fun RemoveDialog(t: Torrent, onDismiss: () -> Unit, onConfirm: (withData: Boolean) -> Unit) {
    var withData by remember { mutableStateOf(false) }
    AppDialog(tr(R.string.t_rimuovere_il_torrent_ef25), onDismiss, if (withData) tr(R.string.t_rimuovi_con_i_file_beb2) else tr(R.string.t_rimuovi_3501),
        onConfirm = { onDismiss(); onConfirm(withData) }, icon = YIcons.Delete, destructive = true) {
        Text(t.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(Space.m))
        CheckRow(tr(R.string.t_elimina_anche_i_file_scaricati_dbc0), withData, { withData = it }, supporting = tr(R.string.t_richiede_lo_sblocco_biometria_o_pi_e2bc))
    }
}

@Composable
private fun AddTorrentDialog(client: TransmissionClient, defaultDir: String, presets: List<String>, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf<String?>(null) }
    var fileBytes by remember { mutableStateOf<ByteArray?>(null) }
    var paused by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var dest by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) try {
            val b = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            if (b.size > 5_000_000) err = tr(R.string.t_file_troppo_grande_max_5_mb_d002) else {
                fileBytes = b; err = null
                fileName = ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow("_display_name")) else null } ?: "file.torrent"
            }
        } catch (e: Exception) { err = tr(R.string.t_impossibile_leggere_il_file_8bfd) }
    }

    fun submit() {
        val l = link.trim(); val fb = fileBytes
        if (fb == null && !(l.startsWith("magnet:") || l.startsWith("https://") || l.startsWith("http://"))) {
            err = tr(R.string.y_inserisci_magnet); return }
        busy = true; err = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { if (fb != null) client.addFile(fb, paused, dest) else client.addUrl(l, paused, dest) }
                onDone(if (r.duplicate) tr(R.string.t_gia_presente_a544, r.name) else "Aggiunto: ${r.name}")
            } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName; busy = false }
        }
    }

    AppDialog(tr(R.string.t_aggiungi_torrent_eb37), onDismiss, if (busy) tr(R.string.t_aggiungo_9fcc) else tr(R.string.s_aggiungi), onConfirm = { submit() }, icon = YIcons.Download,
        confirmEnabled = !busy, dismissEnabled = !busy, dismissOnOutside = !busy) {
        OutlinedTextField(link, { link = it; if (it.isNotBlank()) { fileBytes = null; fileName = null } },
            label = { Text(stringResource(R.string.s_magnet_o_url_torrent)) }, leadingIcon = { Icon(YIcons.Magnet, null) },
            modifier = Modifier.fillMaxWidth(), maxLines = 3)
        Row(verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
            Text(stringResource(R.string.s_oppure), Modifier.padding(horizontal = Space.s), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        }
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Icon(if (fileName != null) YIcons.CheckCircle else YIcons.File, null, Modifier.size(18.dp)); Spacer(Modifier.width(Space.s))
            Text(fileName ?: tr(R.string.t_scegli_file_torrent_47ac), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CheckRow(tr(R.string.t_aggiungi_in_pausa_2aa7), paused, { paused = it })
        Text(stringResource(R.string.s_cartella_di_destinazione), style = MaterialTheme.typography.titleSmall)
        DestinationPicker(client, defaultDir, presets, dest, { dest = it })
        err?.let { ErrorBanner(it) }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Ordinamento / filtri, dettaglio, spostamento, cartelle di destinazione
// ---------------------------------------------------------------------------------------------------------------

/** Cartelle di destinazione preferite, salvate sul telefono per profilo (non sono segreti). */
internal object DirPresets {
    private fun key(profileId: String) = "tr_dirs_$profileId"
    fun load(ctx: android.content.Context, profileId: String): List<String> = runCatching {
        JSONArray(uiPrefs(ctx).getString(key(profileId), "[]")).let { a -> List(a.length()) { a.getString(it) } }
    }.getOrDefault(emptyList())
    fun save(ctx: android.content.Context, profileId: String, list: List<String>) {
        uiPrefs(ctx).edit().putString(key(profileId), JSONArray(list.map { it.trim() }.filter { it.isNotBlank() }.distinct()).toString()).apply()
    }
}

private fun StatusFilter.tone(): Tone? = when (this) {
    StatusFilter.ALL -> null; StatusFilter.DOWNLOADING -> Tone.Active; StatusFilter.SEEDING -> Tone.Ok
    StatusFilter.PAUSED -> Tone.Neutral; StatusFilter.ERROR -> Tone.Error
}

/** Barra sopra l'elenco: ricerca per nome e server, filtri a pillola per stato con conteggio, riepilogo (con spazio libero) e ordinamento. */
/**
 * Barra della vista, compatta: UNA riga di filtri (con la lente in testa: la ricerca si apre solo quando serve) e UNA riga sottile
 * con conteggio, spazio libero, ordinamento e server. Prima erano quattro righe e il primo torrent stava a un terzo dello schermo.
 */
@Composable
private fun ViewBar(view: TorrentView, onView: (TorrentView) -> Unit, all: List<Torrent>, free: Long? = null, onServer: () -> Unit = {}) {
    var menu by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(view.query.isNotBlank()) }
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (searching) Row(verticalAlignment = Alignment.CenterVertically) {
            FilterField(view.query, { onView(view.copy(query = it)) }, tr(R.string.t_filtra_per_nome_f6b3), Modifier.weight(1f))
            IconAction(YIcons.Close, tr(R.string.t_chiudi_la_ricerca_7370), { onView(view.copy(query = "")); searching = false })
        } else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = { searching = true }, modifier = Modifier.size(40.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                Icon(YIcons.Search, tr(R.string.t_filtra_per_nome_f6b3), Modifier.size(20.dp))
            }
            StatusFilter.entries.forEach { f ->
                val n = all.count { f.matches(it) }
                if (f == view.filter || n > 0 || f == StatusFilter.entries.first())
                    PillChip(view.filter == f, { onView(view.copy(filter = f)) }, f.label, count = n, dot = f.tone()?.let { toneColor(it) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${all.size} torrent · ${fmtBytes(all.sumOf { it.size })}" + (free?.takeIf { it >= 0 }?.let { " · " + tr(R.string.n_liberi, fmtBytes(it)) } ?: ""),
                Modifier.weight(1f).padding(start = Space.xs), style = MaterialTheme.typography.labelMedium.numeric(), color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                TextButton(onClick = { menu = true }, colors = ButtonDefaults.textButtonColors(contentColor = dim), contentPadding = PaddingValues(horizontal = Space.s),
                    modifier = Modifier.semantics { contentDescription = tr(R.string.t_ordina_per_fb85, view.sort.label) }) {
                    Text(view.sort.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(2.dp))
                    Icon(if (view.desc) YIcons.ArrowDown else YIcons.ArrowUp, null, Modifier.size(14.dp))
                }
                DropdownMenu(menu, { menu = false }) {
                    SortKey.entries.forEach { k ->
                        DropdownMenuItem(text = { Text(k.label, color = if (k == view.sort) toneColor(Tone.Accent) else MaterialTheme.colorScheme.onSurface) },
                            leadingIcon = if (k == view.sort) { { Icon(YIcons.Check, null, tint = toneColor(Tone.Accent)) } } else null,
                            onClick = { menu = false; onView(view.copy(sort = k)) })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(if (view.desc) tr(R.string.t_inverti_crescente_9873) else tr(R.string.t_inverti_decrescente_f973)) },
                        leadingIcon = { Icon(if (view.desc) YIcons.ArrowUp else YIcons.ArrowDown, null) }, onClick = { menu = false; onView(view.copy(desc = !view.desc)) })
                }
            }
            IconAction(YIcons.Server, tr(R.string.t_server_transmission_limiti_cartell_1182), onServer)
        }
    }
}

private val DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault())

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), verticalAlignment = Alignment.Top) {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium.numeric())
    }
}

@Composable
private fun TorrentDetail(t: Torrent, onDismiss: () -> Unit, onToggle: () -> Unit, onVerify: () -> Unit, onMove: () -> Unit, onRemove: () -> Unit) {
    val (tone, icon) = toneOf(t)
    FullScreenDialog(tr(R.string.t_dettagli_torrent_dee5), onDismiss, subtitle = statusLabel(t), bottomBar = {
        ActionBar {
            TextButton(onClick = onRemove, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.s_rimuovi)) }
            OutlinedButton(onClick = onMove) { Text(stringResource(R.string.s_sposta)) }
            Button(onClick = onToggle) { Text(if (t.status == 0) tr(R.string.t_riprendi_bf5b) else tr(R.string.t_pausa_df41)) }
        }
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(Space.screen), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium)
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(statusLabel(t), tone, icon); Spacer(Modifier.weight(1f))
                    Text("%.1f%%".format(t.progress * 100), style = MaterialTheme.typography.titleMedium.numeric())
                }
                Spacer(Modifier.height(Space.s)); ToneProgress(t.progress.toFloat(), tone)
            }
            Panel {
                DetailRow(tr(R.string.t_dimensione_cc3b), fmtBytes(t.size))
                DetailRow(tr(R.string.t_velocit_7fca), "↓ ${fmtRate(t.rateDown)}   ↑ ${fmtRate(t.rateUp)}")
                if (t.status == 4 && fmtEta(t.eta).isNotEmpty()) DetailRow(tr(R.string.t_tempo_rimanente_b1a8), fmtEta(t.eta))
                DetailRow(tr(R.string.t_rapporto_di_condivisione_5f21), "%.2f".format(t.ratio.coerceAtLeast(0.0)))
                DetailRow(tr(R.string.t_peer_connessi_3322), t.peers.toString())
                DetailRow(tr(R.string.t_cartella_814e), t.downloadDir.ifBlank { "—" })
                if (t.addedDate > 0) DetailRow(tr(R.string.t_aggiunto_il_a62f), DATE_FMT.format(Instant.ofEpochSecond(t.addedDate)))
            }
            if (t.error.isNotBlank()) Callout(t.error, Tone.Error, YIcons.Warning)
            Spacer(Modifier.height(Space.l))
        }
    }
}

/** Scelta della cartella: predefinita del server, preferite salvate o percorso libero; mostra lo spazio libero. */
@Composable
internal fun DestinationPicker(client: TransmissionClient, defaultDir: String, presets: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    var custom by remember { mutableStateOf("") }
    var customMode by remember { mutableStateOf(false) }
    val effective = selected ?: defaultDir
    var free by remember(effective) { mutableStateOf<Long?>(null) }
    LaunchedEffect(effective) { if (effective.isNotBlank()) free = withContext(Dispatchers.IO) { client.freeSpace(effective) } }
    Column {
        RadioRow(tr(R.string.t_cartella_predefinita_89fa), defaultDir.ifBlank { tr(R.string.t_del_server_ed8b) }, selected == null && !customMode) { customMode = false; onSelect(null) }
        presets.forEach { d -> RadioRow(d, null, selected == d && !customMode) { customMode = false; onSelect(d) } }
        RadioRow(tr(R.string.t_altra_cartella_1728), null, customMode) { customMode = true; onSelect(custom.trim().ifBlank { null }) }
        if (customMode) OutlinedTextField(custom, { custom = it; onSelect(it.trim().ifBlank { null }) }, label = { Text(stringResource(R.string.s_percorso_sul_server)) },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        free?.let { f -> if (f >= 0) Text(tr(R.string.t_liberi_6a32, fmtBytes(f)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.xs)) }
    }
}

@Composable
private fun MoveDialog(t: Torrent, client: TransmissionClient, defaultDir: String, presets: List<String>, onDismiss: () -> Unit, onConfirm: (dir: String, move: Boolean) -> Unit) {
    var dest by remember { mutableStateOf<String?>(null) }
    var move by remember { mutableStateOf(true) }
    val target = dest ?: defaultDir
    AppDialog(tr(R.string.t_sposta_torrent_9482), onDismiss, tr(R.string.t_sposta_7f11), onConfirm = { onDismiss(); onConfirm(target, move) }, icon = YIcons.Folder, confirmEnabled = target.isNotBlank()) {
        Text(t.name, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(tr(R.string.x_ora_in, t.downloadDir.ifBlank { "—" }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DestinationPicker(client, defaultDir, presets, dest, { dest = it })
        CheckRow(tr(R.string.t_sposta_anche_i_file_gi_scaricati_be63), move, { move = it }, supporting = tr(R.string.t_se_spento_transmission_cercher_i_f_61e1))
    }
}

/** Abbinamenti torrent -> copertina, salvati sul telefono (titolo e URL pubblico del poster: nessun segreto). */
internal object Covers {
    private fun key(hash: String) = "cv_$hash"
    fun load(ctx: android.content.Context, hash: String): CoverRef? =
        uiPrefs(ctx).getString(key(hash), null)?.let { runCatching { CoverRef.fromJson(org.json.JSONObject(it)) }.getOrNull() }
    fun save(ctx: android.content.Context, hash: String, ref: CoverRef) { uiPrefs(ctx).edit().putString(key(hash), ref.toJson().toString()).apply() }
}

/** Abbinamento manuale: ricerca libera tra film e serie, o "nessuna copertina". */
@Composable
private fun CoverMatchDialog(t: Torrent, finder: CoverFinder, onDismiss: () -> Unit, onPick: (CoverRef) -> Unit) {
    val scope = rememberCoroutineScope()
    val cctx = LocalContext.current
    val plain = remember { ImageLoader.Builder(cctx).build() }
    var term by remember { mutableStateOf(CoverNames.clean(t.name).title) }
    var results by remember { mutableStateOf<List<CoverRef>?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun run() { busy = true; scope.launch { results = withContext(Dispatchers.IO) { finder.search(term.trim()) }; busy = false } }
    LaunchedEffect(Unit) { run() }
    FullScreenDialog(tr(R.string.t_abbina_copertina_ed6e), onDismiss, subtitle = t.name) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
            item { SearchField(term, { term = it }, { run() }, tr(R.string.t_titolo_del_film_o_della_serie_eed2)) }
            if (busy) item { Box(Modifier.fillMaxWidth().height(80.dp), Alignment.Center) { CircularProgressIndicator() } }
            results?.let { l ->
                if (l.isEmpty() && !busy) item { Text(stringResource(R.string.s_nessun_risultato_prova_con_un_titolo_p), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(l, key = { "${it.kind}${it.title}${it.year}" }) { r ->
                    Surface(onClick = { onPick(r.copy(manual = true)) }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(Modifier.padding(Space.s), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
                            Poster(r.poster, false, plain, plain, Modifier.width(44.dp).height(66.dp), if (r.kind == "series") YIcons.Tv else YIcons.Movie)
                            Column(Modifier.weight(1f)) {
                                Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                MetaLine(if (r.kind == "series") tr(R.string.t_serie_cd4b) else tr(R.string.t_film_bae9), if (r.year > 0) r.year.toString() else "")
                            }
                        }
                    }
                }
            }
            item { TextButton(onClick = { onPick(CoverRef("", 0, null, "none", true)) }) { Text(stringResource(R.string.s_nessuna_copertina_per_questo_torrent)) } }
        }
    }
}


/** Gruppo di righe: un solo torrent (key = hash) o piu' episodi della stessa serie (key = nome della serie). L'ordine segue la prima comparsa. */
internal class TorrentGroup(val key: String, val items: List<Torrent>)

/** "Nocturne · 1x07" -> "Nocturne"; null se il titolo non e' un episodio/stagione di una serie. */
internal fun seriesKeyOf(title: String): String? {
    val i = title.indexOf(" · "); if (i <= 0) return null
    val rest = title.substring(i + 3)
    return if (Regex("(?i)^(\\d+x\\d+|stagion)").containsMatchIn(rest)) title.substring(0, i) else null
}

/** Raggruppa gli episodi della stessa serie (almeno due) in una riga sola: nove "Nocturne" di fila diventano "Nocturne · 9 episodi". */
internal fun groupBySeries(list: List<Torrent>, titleOf: (Torrent) -> String): List<TorrentGroup> {
    val keys = list.associate { it.hash to seriesKeyOf(titleOf(it)) }
    val counts = keys.values.filterNotNull().groupingBy { it }.eachCount()
    val out = LinkedHashMap<String, MutableList<Torrent>>()
    list.forEach { t -> val k = keys[t.hash]?.takeIf { (counts[it] ?: 0) >= 2 }; out.getOrPut(k ?: ("#" + t.hash)) { mutableListOf() }.add(t) }
    return out.map { (k, v) -> TorrentGroup(if (k.startsWith("#")) v[0].hash else k, v) }
}

/** Riga di gruppo: copertina della serie, quanti episodi, stato complessivo, invio totale e ratio medio; si apre per vedere i singoli episodi. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeriesGroupCard(title: String, items: List<Torrent>, cover: CoverRef?, loader: ImageLoader?, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val st = ArrghTheme.status
    val seeding = items.count { it.error.isBlank() && (it.status == 5 || it.status == 6) }
    val downloading = items.count { it.status == 4 }
    val errors = items.count { it.error.isNotBlank() }
    val done = items.all { it.error.isBlank() && it.progress >= 1.0 }
    val ratios = items.map { it.ratio }.filter { it >= 0 }
    val up = items.sumOf { it.rateUp }
    Surface(onClick = onToggle, modifier = modifier.fillMaxWidth().semantics { stateDescription = if (open) "aperto" else "chiuso" },
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, if (errors > 0) st.error.copy(alpha = 0.35f) else lineColor())) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = Space.s), verticalAlignment = Alignment.CenterVertically) {
            Box {
                // pila di locandine: si capisce a colpo d'occhio che dentro ci sono piu' elementi
                CoverArt(cover?.poster, loader, title, Modifier.padding(start = 6.dp).width(46.dp).height(68.dp).alpha(0.45f), dim = true)
                CoverArt(cover?.poster, loader, title, Modifier.padding(top = 4.dp).width(46.dp).height(68.dp), dim = done && seeding == 0)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(tr(R.string.n_items_episodi, items.size, fmtBytes(items.sumOf { it.size })), style = MaterialTheme.typography.labelMedium.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (downloading > 0) Text("\u2193 $downloading in download", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = st.brandInk)
                    if (seeding > 0) StateBadge(DlState.SEEDING, if (seeding == items.size) tr(R.string.t_tutti_in_seed_4192) else "$seeding in seed")
                    if (errors > 0) Text(tr(R.string.t_con_errori_7ddd, errors), style = MaterialTheme.typography.labelMedium, color = st.error)
                    if (ratios.isNotEmpty()) RatioBadge(ratios.average(), done)
                    if (up > 0) Text("\u2191 ${fmtRate(up)}", style = MaterialTheme.typography.labelMedium.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(YIcons.ChevronRight, if (open) tr(R.string.t_chiudi_gli_episodi_9e00) else tr(R.string.t_mostra_gli_episodi_c638), Modifier.padding(horizontal = Space.s).rotate(if (open) 90f else 0f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
