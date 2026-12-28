package dev.arrgh.app.ui

import dev.arrgh.app.appLocale
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.mono
import dev.arrgh.app.ui.theme.numeric
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun stateLabel(s: DlState, raw: String) = when (s) {
    DlState.DOWNLOADING -> tr(R.string.x_st_download); DlState.QUEUED -> tr(R.string.x_st_coda); DlState.PAUSED -> tr(R.string.x_st_pausa)
    DlState.SEEDING -> tr(R.string.x_st_condivisione); DlState.COMPLETED -> tr(R.string.x_st_completato); DlState.ERROR -> tr(R.string.t_errore_20e4)
    DlState.OTHER -> raw.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }.ifBlank { tr(R.string.t_altro_7c86) }
}

internal fun activityOrder(l: List<DlItem>): List<DlItem> =
    l.sortedWith(compareBy<DlItem> { when (it.state) { DlState.DOWNLOADING -> 0; DlState.ERROR -> 1; DlState.QUEUED -> 2; DlState.OTHER -> 3; DlState.PAUSED -> 4; DlState.SEEDING -> 5; DlState.COMPLETED -> 6 } }
        .thenBy { it.name.lowercase() })

/**
 * Attivita': i download di tutti i client configurati (torrent e usenet) in un unico elenco, con pausa, ripresa e rimozione.
 * Dati dal Hub condiviso; copertine dalla cache comune (solo se ci sono Radarr/Sonarr).
 */
@Composable
fun ActivityScreen(hub: Hub, finder: CoverFinder? = null, snack: (String) -> Unit) {
    val clients = hub.clients
    if (clients.isEmpty()) { SetupNeeded(stringResource(R.string.s_un_client_di_download), YIcons.Download); return }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var toRemove by remember { mutableStateOf<Pair<Profile, DlItem>?>(null) }
    var explain by remember { mutableStateOf<Profile?>(null) }
    fun act(p: Profile, ok: String, block: DownloadClient.() -> Unit) = scope.launch {
        try { withContext(Dispatchers.IO) { hub.handles[p.id]!!.block() }; snack(ok); hub.refresh(1) }
        catch (e: Exception) { snack(tr(R.string.t_errore_7eae, describeError(e))) }
    }
    toRemove?.let { (p, i) ->
        DeleteWithFilesDialog(tr(R.string.t_rimuovere_il_download_3cfe), i.name, { toRemove = null }) { files ->
            toRemove = null; act(p, tr(R.string.t_rimosso_a5e7)) { remove(i.id, files) }
        }
    }
    explain?.let { p -> ServiceProblemDialog(p, hub, onDismiss = { explain = null }) }
    val all = activityOrder(hub.items)
    val covers = rememberDlCovers(all, finder)
    val loader = remember { if (finder != null) ImageLoader.Builder(ctx).build() else null }
    Column(Modifier.fillMaxSize()) {
        clients.filter { hub.errors[it.id] != null }.forEach { p ->
            Surface(onClick = { explain = p }, modifier = Modifier.padding(horizontal = Space.screen, vertical = Space.xxs).fillMaxWidth(),
                shape = MaterialTheme.shapes.medium, color = ArrghTheme.status.error.copy(alpha = ArrghTheme.status.containerAlpha * 0.7f),
                border = BorderStroke(1.dp, ArrghTheme.status.error.copy(alpha = 0.3f))) {
                Row(Modifier.heightIn(min = Space.touch).padding(horizontal = Space.m, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
                    Icon(YIcons.Warning, null, Modifier.size(18.dp), tint = ArrghTheme.status.error); Spacer(Modifier.width(Space.s))
                    Text(tr(R.string.t_non_risponde_6046, p.name, hub.errors[p.id]), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.s_perch), style = MaterialTheme.typography.labelLarge, color = ArrghTheme.status.error)
                }
            }
        }
        when {
            !hub.loaded -> LoadingBox()
            all.isEmpty() -> EmptyBox(stringResource(R.string.s_mare_calmo_niente_in_corso), YIcons.Clock, tr(R.string.t_qui_compaiono_i_download_di_tutti_9269))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val going = all.filter { it.state == DlState.DOWNLOADING }.sortedByDescending { it.progress }
                if (going.isNotEmpty()) item(key = "hero") { val i = going[0]; val c = covers[CoverCache.key(i)]
                    val p = clients.first { it.name == i.source }
                    DownloadHero(prettyTitle(i.name, c?.title?.takeIf { c.poster != null }), i.progress, i.downRate, i.etaSeconds, c?.poster, loader, going.size - 1, Modifier.animateItem(),
                        media = c?.poster != null || looksLikeMedia(i.name), onPause = { act(p, "In pausa") { pause(i.id) } }) }
                items(all.filter { going.isEmpty() || it !== going[0] }, key = { it.source + it.id }) { i ->
                    val p = clients.first { it.name == i.source }
                    DlRow(i, p, covers[CoverCache.key(i)], loader, Modifier.animateItem(),
                        onToggle = { if (i.state == DlState.PAUSED) act(p, tr(R.string.t_ripreso_079e)) { resume(i.id) } else act(p, "In pausa") { pause(i.id) } },
                        onRemove = { toRemove = p to i })
                }
            }
        }
    }
}

/** Colore della barra: oro per i torrent, blu per l'usenet (come nel mockup), rosso se in errore, neutro se fermo. */
@Composable
private fun barColor(i: DlItem) = when {
    i.state == DlState.ERROR -> ArrghTheme.status.error
    i.state == DlState.PAUSED || i.state == DlState.QUEUED -> ArrghTheme.status.neutral
    i.kind == DlKind.USENET -> ArrghTheme.status.active
    else -> if (ArrghTheme.status.dark) ArrghTheme.status.brand else ArrghTheme.status.brandInk
}

/**
 * Riga di download come nel mockup: copertina, titolo pulito, nome del release in piccolo monospazio, barra, percentuale,
 * velocita', tempo e client come etichetta; a destra il pulsante tondo pausa/riprendi. Tocco sulla riga = menu (pausa, rimuovi).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DlRow(i: DlItem, p: Profile, cover: CoverRef?, loader: ImageLoader?, modifier: Modifier = Modifier, onToggle: () -> Unit, onRemove: () -> Unit) {
    val st = ArrghTheme.status
    var menu by remember { mutableStateOf(false) }
    val title = prettyTitle(i.name, cover?.title?.takeIf { cover.poster != null })
    // un torrent completato e fermo si puo' rimettere in condivisione; l'usenet completato no
    val canToggle = i.state != DlState.ERROR && (i.state != DlState.COMPLETED || i.kind == DlKind.TORRENT)
    val paused = i.state == DlState.PAUSED || i.state == DlState.COMPLETED
    val err = i.state == DlState.ERROR
    val done = i.state == DlState.SEEDING || i.state == DlState.COMPLETED
    val pct = "%.0f%%".format(i.progress * 100)
    val desc = buildString {
        append(title); append(". "); append(stateLabel(i.state, i.rawState)); append(", $pct")
        if (i.downRate > 0) append(", " + tr(R.string.z_scarica_a, rateShort(i.downRate)))
        if (i.etaSeconds >= 0 && i.state == DlState.DOWNLOADING) append(", ${arrivalLabel(i.etaSeconds) ?: ""}")
        append(". ${p.name}, ${p.type.label}")
    }
    Surface(onClick = { menu = true }, modifier = modifier.fillMaxWidth().semantics(mergeDescendants = false) {
        customActions = listOfNotNull(
            if (canToggle) CustomAccessibilityAction(if (paused) tr(R.string.t_riprendi_bf5b) else tr(R.string.t_metti_in_pausa_96d1)) { onToggle(); true } else null,
            CustomAccessibilityAction(tr(R.string.t_rimuovi_3501)) { onRemove(); true })
    }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, if (err) st.error.copy(alpha = 0.35f) else lineColor())) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = Space.s), verticalAlignment = Alignment.CenterVertically) {
            CoverArt(cover?.poster, loader, title, Modifier.width(46.dp).height(68.dp), dim = done, media = cover?.poster != null || looksLikeMedia(i.name))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = desc }) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    SourceTag("${p.name} · ${typeShort(p.type)}", typeColor(p.type), Modifier.widthIn(max = 110.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(i.name, style = MaterialTheme.typography.labelSmall.mono(), fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.outline,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (err) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(YIcons.Warning, null, Modifier.size(14.dp), tint = st.error); Spacer(Modifier.width(Space.xs))
                    Text(if (i.rawState.isNotBlank() && !i.rawState.equals("error", true)) "Errore · ${i.rawState}" else tr(R.string.t_errore_del_client_aprilo_per_i_det_8c49),
                        style = MaterialTheme.typography.labelMedium, color = st.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!done) ColorProgress(i.progress, barColor(i), Modifier.padding(top = Space.s))
                FlowRow(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (done) {
                        StateBadge(i.state, stateLabel(i.state, i.rawState))
                        RatioBadge(i.ratio, true)
                        if (i.upRate > 0) Text("↑ ${rateShort(i.upRate)}", style = MaterialTheme.typography.labelMedium.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    } else {
                        Text(pct, style = MaterialTheme.typography.labelLarge.numeric(), fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        when {
                            i.state == DlState.DOWNLOADING && i.downRate > 0 -> Text("↓ ${rateShort(i.downRate)}", style = MaterialTheme.typography.labelMedium.numeric(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            i.state == DlState.PAUSED -> StateBadge(i.state, stateLabel(i.state, i.rawState))
                            i.state != DlState.DOWNLOADING -> Text(stateLabel(i.state, i.rawState).lowercase(), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            else -> Text(stringResource(R.string.s_fermo), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (i.state == DlState.DOWNLOADING && i.etaSeconds >= 0) Text(etaShort(i.etaSeconds), style = MaterialTheme.typography.labelMedium.numeric(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        RatioBadge(i.ratio, false)
                    }
                }
            }
            Spacer(Modifier.width(Space.s))
            Box {
                if (canToggle) FilledTonalIconButton(onClick = onToggle, modifier = Modifier.size(Space.touch),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (paused) dev.arrgh.app.ui.theme.ArrghTheme.tintInk else MaterialTheme.colorScheme.onSurface)) {
                    Icon(if (paused) YIcons.Play else YIcons.Pause, if (i.state == DlState.COMPLETED) tr(R.string.t_riprendi_il_seed_di_4997, title) else if (paused) "Riprendi $title" else tr(R.string.t_metti_in_pausa_2562, title), Modifier.size(20.dp))
                } else IconAction(YIcons.More, tr(R.string.t_altre_azioni_per_b23d, title), { menu = true })
                DropdownMenu(menu, { menu = false }) {
                    if (canToggle) DropdownMenuItem(text = { Text(if (i.state == DlState.COMPLETED) tr(R.string.t_riprendi_il_seed_9b90) else if (paused) tr(R.string.t_riprendi_bf5b) else tr(R.string.t_metti_in_pausa_96d1)) },
                        leadingIcon = { Icon(if (paused) YIcons.Play else YIcons.Pause, null) }, onClick = { menu = false; onToggle() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.s_rimuovi), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(YIcons.Delete, null, tint = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onRemove() })
                }
            }
        }
    }
}


/**
 * Stato finale ben distinto: "In seed" verde (condivide), "Completato" blu con spunta (finito e fermo), "In pausa" neutro con l'icona pausa.
 * Forma (icona) e colore insieme, cosi' si distinguono anche senza vedere i colori.
 */
@Composable
internal fun StateBadge(s: DlState, label: String) {
    val st = ArrghTheme.status
    val (c, icon) = when (s) {
        DlState.SEEDING -> st.ok to YIcons.ArrowUp
        DlState.COMPLETED -> st.active to YIcons.Check
        DlState.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant to YIcons.Pause
        else -> MaterialTheme.colorScheme.onSurfaceVariant to null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        icon?.let { Icon(it, null, Modifier.size(13.dp), tint = c); Spacer(Modifier.width(3.dp)) }
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1)
    }
}

/** Rapporto di condivisione: pillola verde con spunta da 1 in su sui torrent finiti, altrimenti cifra discreta. Niente se non disponibile. */
@Composable
internal fun RatioBadge(ratio: Double, done: Boolean) {
    if (ratio < 0 || (!done && ratio == 0.0)) return
    val st = ArrghTheme.status
    val v = "%.2f".format(appLocale(), ratio)
    if (done && ratio >= 1.0) Row(Modifier.clip(MaterialTheme.shapes.extraLarge).background(st.ok.copy(alpha = st.containerAlpha)).padding(horizontal = 7.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(YIcons.Check, null, Modifier.size(12.dp), tint = st.ok); Spacer(Modifier.width(3.dp))
        Text(v, style = MaterialTheme.typography.labelMedium.numeric(), fontWeight = FontWeight.Bold, color = st.ok)
        Text(stringResource(R.string.s_ratio), style = MaterialTheme.typography.labelSmall, color = st.ok)
    } else Row(verticalAlignment = Alignment.Bottom) {
        Text(v, style = MaterialTheme.typography.labelMedium.numeric(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(stringResource(R.string.s_ratio), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
