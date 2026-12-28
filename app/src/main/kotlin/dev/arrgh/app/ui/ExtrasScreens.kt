package dev.arrgh.app.ui

import dev.arrgh.app.appLocale
import androidx.annotation.StringRes
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import dev.arrgh.app.ui.theme.ArrghTheme
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.numeric
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun sizeText(b: Long) = when { b >= 1L shl 30 -> "%.1f GB".format(b / 1073741824.0); b >= 1L shl 20 -> "%.0f MB".format(b / 1048576.0); else -> "%.0f KB".format(b / 1024.0) }

/** Ricerca libera sugli indexer di Prowlarr; "Scarica" manda la release al client configurato in Prowlarr (dopo conferma). */
/** Ordine dei risultati della ricerca sugli indexer. */
internal enum class HitSort(@StringRes private val res: Int) { Seed(R.string.t_seed_dba0), Size(R.string.t_dimensione_cc3b), Age(R.string.t_pi_recenti_8c1c) ; val label: String get() = tr(res)}

internal fun sortHits(l: List<IndexerHit>, s: HitSort): List<IndexerHit> = when (s) {
    HitSort.Seed -> l.sortedWith(compareByDescending<IndexerHit> { it.seeders ?: -1 }.thenByDescending { it.size })
    HitSort.Size -> l.sortedByDescending { it.size }
    HitSort.Age -> l.sortedBy { it.ageDays }
}

/** Ricerche recenti (solo su questo telefono, escluse dal backup di sistema; si possono cancellare). */
private fun recentQueries(ctx: android.content.Context) = uiPrefs(ctx).getString("prowlarr_recent", "").orEmpty().split('\n').filter { it.isNotBlank() }
private fun saveRecent(ctx: android.content.Context, l: List<String>) = uiPrefs(ctx).edit().putString("prowlarr_recent", l.joinToString("\n")).apply()

/**
 * Ricerca sugli indexer di Prowlarr. A riposo mostra lo stato degli indexer e le ultime ricerche (invece di un grande vuoto);
 * i risultati hanno protocollo, indexer, dimensione, eta' e seed colorati, filtro torrent/usenet e ordinamento.
 * "Scarica" manda la release al client configurato in Prowlarr, sempre dopo conferma.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IndexerSearchScreen(p: Profile, snack: (String) -> Unit) {
    val client = remember(p) { ProwlarrClient(p) }
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val st = ArrghTheme.status
    var q by rememberSaveable { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<IndexerHit>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var toGrab by remember { mutableStateOf<IndexerHit?>(null) }
    var proto by rememberSaveable { mutableIntStateOf(0) } // 0 tutti, 1 torrent, 2 usenet
    var sort by rememberSaveable { mutableIntStateOf(SearchPrefs.sort(ctx)) }
    var recent by remember { mutableStateOf(recentQueries(ctx)) }
    var indexers by remember { mutableStateOf<List<IndexerInfo>?>(null) }
    LaunchedEffect(client) { indexers = runCatching { withContext(Dispatchers.IO) { client.indexers() } }.getOrNull() }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    fun go(text: String = q) {
        val t = text.trim(); if (t.isBlank() || busy) return
        focus.clearFocus() // via la tastiera: i risultati devono vedersi
        q = t; busy = true; err = null
        recent = (listOf(t) + recent.filter { !it.equals(t, true) }).take(8); saveRecent(ctx, recent)
        scope.launch {
            try { hits = withContext(Dispatchers.IO) { client.search(t, searchIndexerIds(indexers ?: client.indexers(), SearchPrefs.excluded(ctx, p.id))) } } catch (e: Exception) { err = describeError(e) }
            busy = false
        }
    }
    toGrab?.let { h ->
        ConfirmDialog(tr(R.string.t_scaricare_questa_release_afd0), "${h.title}\n${h.indexer} · ${sizeText(h.size)}", tr(R.string.t_scarica_a48d), onConfirm = {
            toGrab = null
            scope.launch {
                try { withContext(Dispatchers.IO) { client.grab(h) }; snack(tr(R.string.t_inviata_al_client_di_download_88c3)) }
                catch (e: Exception) { snack(tr(R.string.t_errore_7eae, describeError(e))) }
            }
        }, onDismiss = { toGrab = null })
    }
    Column(Modifier.fillMaxSize()) {
        SearchField(q, { q = it; if (it.isBlank()) { hits = null; err = null } }, { go() }, tr(R.string.t_cerca_negli_indexer_c8bf), Modifier.padding(horizontal = Space.screen))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = Space.screen + Space.l, vertical = Space.xs).height(2.dp)) else Spacer(Modifier.height(Space.s))
        val h = hits
        when {
            err != null -> ErrorBanner(err!!, onRetry = { go() }).let { }
            h == null -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                if (recent.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Eyebrow(tr(R.string.t_ricerche_recenti_21c5), Modifier.weight(1f))
                        TextButton(onClick = { recent = emptyList(); saveRecent(ctx, recent) }) { Text(stringResource(R.string.s_cancella)) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        recent.forEach { r -> AssistChip(onClick = { go(r) }, label = { Text(r, maxLines = 1) }, leadingIcon = { Icon(YIcons.Clock, null, Modifier.size(16.dp)) }) }
                    }
                }
                val ix = indexers
                Eyebrow(tr(R.string.t_indexer_84f2))
                if (ix == null) Text(stringResource(R.string.s_leggo_gli_indexer_da_prowlarr), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    val on = ix.count { it.enabled }
                    Text(if (ix.isEmpty()) tr(R.string.t_nessun_indexer_configurato_in_prow_79ac) else tr(R.string.t_di_attivi_una_ricerca_li_interroga_13cd, on, ix.size),
                        style = MaterialTheme.typography.bodySmall, color = if (on == 0) st.warn else MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                        val off = remember(PlexFilter.version) { SearchPrefs.excluded(ctx, p.id) }
                        ix.forEach { i -> ProtoTag(i.name, i.protocol, enabled = i.enabled && i.id !in off) }
                    }
                }
            }
            h.isEmpty() -> EmptyBox("Nessun risultato per \"$q\"", YIcons.Search, tr(R.string.t_prova_con_meno_parole_o_senza_l_an_1014))
            else -> {
                val filtered = sortHits(h.filter { proto == 0 || (proto == 1) == (it.protocol == "torrent") }, HitSort.entries[sort])
                Row(Modifier.padding(horizontal = Space.screen), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    listOf(tr(R.string.x_tutti_n, h.size), "Torrent", "Usenet").forEachIndexed { i, l ->
                        if (i == 0 || h.any { (i == 1) == (it.protocol == "torrent") }) FilterChip(proto == i, { proto = i }, label = { Text(l) }) }
                    Spacer(Modifier.weight(1f))
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { menu = true }) { Text(HitSort.entries[sort].label, style = MaterialTheme.typography.labelMedium); Icon(YIcons.ArrowDown, null, Modifier.size(14.dp)) }
                        DropdownMenu(menu, { menu = false }) { HitSort.entries.forEachIndexed { i, k -> DropdownMenuItem(text = { Text(k.label) }, onClick = { sort = i; menu = false }) } }
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    items(filtered, key = { it.guid + it.indexerId }) { x -> HitRow(x) { toGrab = x } }
                }
            }
        }
    }
}

/** Etichetta di indexer o protocollo: oro per i torrent, blu per l'usenet, spenta se l'indexer e' disattivato. */
@Composable
private fun ProtoTag(text: String, protocol: String, enabled: Boolean = true) {
    val st = ArrghTheme.status
    val c = if (!enabled) MaterialTheme.colorScheme.outline else if (protocol == "usenet") st.active else st.brandInk
    Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1,
        modifier = Modifier.clip(MaterialTheme.shapes.small).background(c.copy(alpha = if (enabled) st.containerAlpha else 0.06f)).padding(horizontal = 8.dp, vertical = 3.dp))
}

/** Risultato: titolo su due righe, poi protocollo, indexer, dimensione, eta' e seed (verde da 10, arancio sotto, rosso a zero). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HitRow(h: IndexerHit, onClick: () -> Unit) {
    val st = ArrghTheme.status
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    TonalCard(onClick = onClick) {
        Column(Modifier.padding(horizontal = Space.m, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(h.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ProtoTag(h.indexer, h.protocol)
                Text(sizeText(h.size), style = MaterialTheme.typography.labelMedium.numeric(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                if (h.ageDays >= 0) Text(ageText(h.ageDays), style = MaterialTheme.typography.labelMedium.numeric(), color = dim)
                h.seeders?.let { n -> Text("\u2191 $n seed", style = MaterialTheme.typography.labelMedium.numeric(), fontWeight = FontWeight.SemiBold,
                    color = when { n >= 10 -> st.ok; n > 0 -> st.warn; else -> st.error }) }
                h.categories.firstOrNull()?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = dim, maxLines = 1) }
            }
        }
    }
}

/** Richieste Seerr: in attesa (approva/rifiuta) e nuove richieste da ricerca. */
@Composable
fun SeerrScreen(p: Profile, snack: (String) -> Unit, withSearch: Boolean = true) {
    val client = remember(p) { SeerrClient(p) }
    val scope = rememberCoroutineScope()
    var q by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SeerrResult>?>(null) }
    var pending by remember { mutableStateOf<List<SeerrRequest>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var toRequest by remember { mutableStateOf<SeerrResult?>(null) }
    LaunchedEffect(client, tick) {
        try { pending = withContext(Dispatchers.IO) { client.requests("pending") }; err = null } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    fun act(ok: String, block: SeerrClient.() -> Unit) = scope.launch {
        try { withContext(Dispatchers.IO) { client.block() }; snack(ok) } catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
        tick++
    }
    fun go() { if (q.isBlank()) { results = null; return }
        scope.launch { try { results = withContext(Dispatchers.IO) { client.search(q.trim()) } } catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) } } }
    toRequest?.let { r ->
        ConfirmDialog("Richiedere \"${r.title}\"?", if (r.isSeries) tr(R.string.t_verranno_richieste_tutte_le_stagio_47a7) else tr(R.string.t_il_film_verra_richiesto_a_seerr_4534), tr(R.string.t_richiedi_ee0f),
            onConfirm = { toRequest = null; act(tr(R.string.t_richiesta_inviata_d7fb)) { request(r) } }, onDismiss = { toRequest = null })
    }
    Column(Modifier.fillMaxSize()) {
        if (withSearch) {
            SearchField(q, { q = it; if (it.isBlank()) results = null }, { go() }, tr(R.string.t_cerca_un_film_o_una_serie_da_richi_0d1f), Modifier.padding(horizontal = Space.screen))
            Spacer(Modifier.height(Space.s))
        }
        val res = results
        if (res != null) {
            if (res.isEmpty()) EmptyBox(stringResource(R.string.s_nessun_risultato), YIcons.Search) else LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
                items(res, key = { "${it.isSeries}${it.tmdbId}" }) { r ->
                    val avail = r.mediaStatus >= 2
                    TonalCard(onClick = if (avail) null else ({ toRequest = r })) {
                        Row(Modifier.padding(Space.m), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${if (r.isSeries) tr(R.string.t_serie_cd4b) else tr(R.string.t_film_bae9)}${if (r.year.isNotBlank()) " · ${r.year}" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusChip(if (r.mediaStatus >= 5) tr(R.string.t_disponibile_e571) else if (avail) tr(R.string.t_richiesto_ab75) else tr(R.string.t_richiedi_ee0f), if (avail) Tone.Ok else Tone.Accent)
                        }
                    }
                }
            }
        } else when {
            err != null -> EmptyBox(err!!, YIcons.Clock)
            pending == null -> LoadingBox()
            pending!!.isEmpty() -> EmptyBox(stringResource(R.string.s_nessuna_richiesta_in_attesa), YIcons.Clock, tr(R.string.t_le_richieste_da_approvare_compaion_a413))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.s)) {
                items(pending!!, key = { it.id }) { r ->
                    TonalCard {
                        Column(Modifier.padding(Space.m), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                            Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${if (r.isSeries) tr(R.string.t_serie_cd4b) else tr(R.string.t_film_bae9)} · " + tr(R.string.n_richiesto_da, r.requestedBy.ifBlank { "?" }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                                Button(onClick = { act(tr(R.string.t_approvata_321e)) { approve(r.id) } }) { Text(stringResource(R.string.s_approva)) }
                                OutlinedButton(onClick = { act(tr(R.string.t_rifiutata_09ae)) { decline(r.id) } }) { Text(stringResource(R.string.s_rifiuta)) }
                            }
                        }
                    }
                }
            }
        }
    }
}


/** Eta' di una release in parole brevi: "oggi", "12 g", "3 mesi", "2,7 anni". */
internal fun ageText(days: Int): String = when {
    days <= 0 -> tr(R.string.n_oggi); days < 60 -> tr(R.string.n_g, days); days < 365 -> tr(R.string.n_mesi, days / 30)
    else -> tr(R.string.n_anni, "%.1f".format(appLocale(), days / 365.0))
}
