package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.arrgh.app.net.Release
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Richiesta di ricerca manuale: titolo da mostrare, come caricare le release e come scaricarne una. */
class ReleaseRequest(val title: String, val load: () -> List<Release>, val grab: (Release) -> Unit)

@Composable
fun ReleasesDialog(req: ReleaseRequest, snack: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Release>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Release?>(null) }
    var view by remember { mutableStateOf(ReleaseView()) }
    LaunchedEffect(req) {
        try {
            list = withContext(Dispatchers.IO) { req.load() }
        } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    picked?.let { r ->
        AppDialog(if (r.rejected) tr(R.string.t_release_scartata_8021) else tr(R.string.t_scaricare_questa_release_afd0), { picked = null },
            if (r.rejected) tr(R.string.t_scarica_comunque_0caf) else tr(R.string.t_scarica_a48d), confirmEnabled = r.downloadAllowed,
            icon = if (r.rejected) YIcons.Warning else YIcons.Download,
            onConfirm = {
                picked = null
                scope.launch {
                    try { withContext(Dispatchers.IO) { req.grab(r) }; snack(tr(R.string.t_download_avviato_f777)); onDismiss() }
                    catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
                }
            }) { PickedBody(r) }
    }
    FullScreenDialog(req.title, onDismiss, subtitle = tr(R.string.t_ricerca_manuale_delle_release_3d85)) { pad ->
        ReleasesBody(list, err, view, { view = it }, { picked = it }, Modifier.padding(pad))
    }
}

@Composable
internal fun PickedBody(r: Release) {
    Text(r.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    MetaLine(r.quality, fmtBytes(r.size), r.indexer, maxLines = 2)
    if (r.rejected) {
        Text(stringResource(R.string.s_radarr_sonarr_lhanno_scartata_per), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
        r.rejections.forEach { Callout(it, Tone.Error, YIcons.Block) }
        Text(stringResource(R.string.s_scaricarla_comunque), style = MaterialTheme.typography.bodyMedium)
    }
    if (!r.downloadAllowed) Callout(stringResource(R.string.s_il_download_di_questa_release_non_e_co), Tone.Error, YIcons.Error)
}

@Composable
internal fun ReleasesBody(list: List<Release>?, err: String?, view: ReleaseView, onView: (ReleaseView) -> Unit,
                          onPick: (Release) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        err?.let { Box(Modifier.padding(horizontal = Space.screen, vertical = Space.s)) { ErrorBanner(it) } }
        val l = list
        when {
            l == null && err == null -> Column(Modifier.fillMaxWidth().padding(Space.screen), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.s_interrogo_gli_indexer_pu_richiedere_un), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            l != null -> {
                ReleaseFilterBar(l, view, onView)
                val shown = applyReleaseView(l, view)
                Text(if (shown.size == l.size) tr(R.string.n_release_n, l.size) else tr(R.string.n_release_di, shown.size, l.size), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = Space.screen))
                if (shown.isEmpty()) EmptyBox(if (view.active) tr(R.string.t_nessuna_corrisponde_a6ad) else tr(R.string.t_reti_vuote_1030), YIcons.Search,
                    if (view.active) tr(R.string.t_nessuna_release_corrisponde_ai_fil_a252) else tr(R.string.t_gli_indexer_non_hanno_restituito_r_d149))
                else LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    items(shown, key = { it.guid }) { r -> ReleaseRow(r, onClick = { onPick(r) }) }
                }
            }
        }
    }
}

/** Riga densa: titolo, qualita', dimensione, eta', indexer, seeders; motivo di scarto in evidenza. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReleaseRow(r: Release, onClick: () -> Unit) {
    TonalCard(onClick = onClick, shape = dev.arrgh.app.ui.theme.Radii.s,
        color = if (r.rejected) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = Space.m, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(r.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (r.rejected) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                StatusChip(r.quality, Tone.Accent)
                Stat(YIcons.Storage, fmtBytes(r.size), tr(R.string.t_dimensione_cc3b), small = true)
                Stat(YIcons.Clock, "${r.ageDays}g", tr(R.string.t_et_a0f2), small = true)
                if (r.protocol == "torrent") {
                    Stat(YIcons.ArrowUp, "${r.seeders}", "Seeder", tint = toneColor(if (r.seeders > 0) Tone.Ok else Tone.Neutral), small = true)
                    Stat(YIcons.ArrowDown, "${r.leechers}", "Leecher", small = true)
                }
                Text(r.indexer, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            if (r.rejected) Row(verticalAlignment = Alignment.Top) {
                Icon(YIcons.Block, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(Space.xs))
                val more = if (r.rejections.size > 1) "  (+${r.rejections.size - 1})" else ""
                Text(tr(R.string.x_scartata, "${r.rejections.firstOrNull() ?: ""}$more"), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
