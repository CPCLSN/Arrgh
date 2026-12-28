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
import coil.ImageLoader
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.Radii
import dev.arrgh.app.ui.theme.bigNumber
import dev.arrgh.app.ui.theme.numeric
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault())

@Composable
internal fun NowTab(client: TautulliClient, authLoader: ImageLoader, plainLoader: ImageLoader, snack: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var activity by remember { mutableStateOf<Activity?>(null) }
    var history by remember { mutableStateOf<List<HistoryItem>?>(null) }
    var libs by remember { mutableStateOf<List<LibraryInfo>>(emptyList()) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var toStop by remember { mutableStateOf<PlexSession?>(null) }

    LaunchedEffect(client, tick) {
        try { libs = withContext(Dispatchers.IO) { client.libraries() } } catch (_: Exception) {}
        while (true) {
            try {
                withContext(Dispatchers.IO) {
                    // musica nascosta: film ed episodi chiesti a parte e uniti per data (Tautulli non sa escludere un tipo)
                    val noTracks = "track" in hiddenHistoryTypes(libs, PlexFilter.hidden(ctx, client.profileId))
                    client.activity() to (if (!noTracks) client.history() else
                        (client.historyPage(HistoryFilter(mediaType = "movie"), 0, 8).items + client.historyPage(HistoryFilter(mediaType = "episode"), 0, 8).items)
                            .sortedByDescending { it.epochSec })
                }.let { activity = it.first; history = it.second }
                err = null
            } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
            delay(5000)
        }
    }
    toStop?.let { s ->
        var msg by remember { mutableStateOf("") }
        AppDialog(tr(R.string.t_interrompere_la_riproduzione_d612), { toStop = null }, tr(R.string.t_interrompi_9f4e), icon = YIcons.Stop, destructive = true, onConfirm = {
            toStop = null
            scope.launch {
                try { withContext(Dispatchers.IO) { client.terminate(s.id, msg) }; snack(tr(R.string.t_riproduzione_interrotta_c21b)) }
                catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
                tick++
            }
        }) {
            Text("${s.user} · ${s.title}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            OutlinedTextField(msg, { msg = it }, label = { Text(stringResource(R.string.s_messaggio_per_lutente_opzionale)) }, modifier = Modifier.fillMaxWidth())
        }
    }

    val fv = PlexFilter.version
    val hidden = remember(client, fv) { PlexFilter.hidden(ctx, client.profileId) }
    val hideTypes = hiddenHistoryTypes(libs, hidden)
    val shownActivity = activity?.let { a -> a.sessions.filter { it.sectionId !in hidden }.let { s -> a.copy(streams = s.size, sessions = s) } }
    PlexContent(shownActivity, history?.filter { it.type !in hideTypes }?.take(6), libs.filter { it.sectionId !in hidden }, err, onRetry = { tick++ }, onStop = { toStop = it },
        thumb = { u, w -> if (w == null) client.imageUrl(u) else client.imageUrl(u, w) }, auth = authLoader, plain = plainLoader)
}

private fun stateOf(s: PlexSession) = when (s.state.lowercase()) {
    "playing" -> Triple("In riproduzione", Tone.Ok, YIcons.Play)
    "paused" -> Triple("In pausa", Tone.Neutral, YIcons.Pause)
    "buffering" -> Triple(tr(R.string.t_caricamento_2be1), Tone.Warn, YIcons.Clock)
    else -> Triple(s.state.ifBlank { "?" }, Tone.Neutral, YIcons.Info)
}

private fun decisionOf(d: String) = when (d.lowercase()) {
    "transcode" -> tr(R.string.b_transcodifica) to Tone.Warn
    "copy" -> tr(R.string.b_copia_diretta) to Tone.Active
    "direct play" -> tr(R.string.b_diretta) to Tone.Ok
    else -> d to Tone.Neutral
}

/** Colore dell'iniziale di un utente: fisso per nome, solo decorativo (il nome e' sempre scritto). */
private val AVATAR = listOf(Color(0xFFFFB4D9), Color(0xFF9FE3FF), Color(0xFFFFD98A), Color(0xFFB79BFF), Color(0xFFA7F3D0), Color(0xFFFFC2A8))
internal fun avatarColor(name: String) = AVATAR[(name.lowercase().hashCode() and 0x7fffffff) % AVATAR.size]

/** Iniziale in un cerchio colorato (nessun avatar scaricato da servizi esterni). */
@Composable
internal fun Avatar(name: String, size: androidx.compose.ui.unit.Dp = 24.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(avatarColor(name)), Alignment.Center) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.labelMedium, color = Color(0xFF141414), maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlexContent(a: Activity?, history: List<HistoryItem>?, libs: List<LibraryInfo>, err: String?, onRetry: () -> Unit,
                         onStop: (PlexSession) -> Unit, thumb: (String, Int?) -> String?, auth: ImageLoader, plain: ImageLoader) {
    PublishAmbient(a?.sessions?.firstOrNull()?.let { thumb(it.thumb, null) }, auth)
    if (a == null && err == null) { LoadingBox(); return }
    if (a == null && history == null) { UnreachableState(err ?: "", onRetry); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(Space.m)) {
        err?.let { item { ErrorBanner(it, onRetry) } }
        if (a != null) item {
            GlassCard {
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                    Text("${a.streams}", style = MaterialTheme.typography.displaySmall.bigNumber(), color = if (a.streams > 0) toneColor(Tone.Accent) else MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(Space.s))
                    Text(if (a.streams == 0) tr(R.string.t_nessuno_sta_guardando_a310) else if (a.streams == 1) tr(R.string.t_riproduzione_in_corso_1464) else tr(R.string.t_riproduzioni_in_corso_8063),
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                }
                if (a.streams > 0) {
                    Spacer(Modifier.height(Space.s))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        Stat(YIcons.Transcode, "${a.transcodes} transcod.", tr(R.string.t_transcodifiche_0d06), tint = toneColor(if (a.transcodes > 0) Tone.Warn else Tone.Neutral))
                        Stat(YIcons.Pulse, "${a.bandwidthKbps / 1000} Mbps", tr(R.string.t_banda_d698))
                    }
                }
                if (libs.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = Space.m), color = lineColor())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        libs.forEach { StatusChip("${it.name} ${it.count}", Tone.Neutral) }
                    }
                }
            }
        }
        if (a != null && a.sessions.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.s_in_onda_adesso), YIcons.Live) }
            if (a.sessions.size == 1) item(key = a.sessions[0].id) { SessionCard(a.sessions[0], thumb, auth, plain, Modifier.fillMaxWidth()) { onStop(a.sessions[0]) } }
            else item(key = "tickets") {
                // carosello di "biglietti": ogni flusso e' largo quasi quanto lo schermo, si scorre in orizzontale
                BoxWithConstraints {
                    val w = (maxWidth * 0.86f).coerceAtMost(340.dp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                        items(a.sessions, key = { it.id }) { s -> SessionCard(s, thumb, auth, plain, Modifier.width(w)) { onStop(s) } }
                    }
                }
            }
        }
        item { SectionHeader(stringResource(R.string.s_ultime_visioni), YIcons.Clock, Modifier.padding(top = Space.s)) }
        history?.let { h ->
            if (h.isEmpty()) item { Text(stringResource(R.string.s_ancora_nessuna_visione_registrata), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(h, key = { "${it.epochSec}${it.user}${it.title}" }) { i -> HistoryRow(i, thumb, auth, plain) }
        }
    }
}

/** Flusso attivo come "biglietto": banner sfocato dalla copertina con chi guarda e dove, poi avanzamento e stato. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionCard(s: PlexSession, thumb: (String, Int?) -> String?, auth: ImageLoader, plain: ImageLoader, modifier: Modifier, onStop: () -> Unit) {
    val (label, tone, _) = stateOf(s)
    val url = thumb(s.thumb, null)
    Column(modifier.clip(Radii.l).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, lineColor(), Radii.l)) {
        Box(Modifier.fillMaxWidth()) {
            HeroBackdrop(url, auth, Modifier.matchParentSize(), height = 300.dp, fade = MaterialTheme.colorScheme.surfaceContainer)
            Column(Modifier.padding(start = Space.m, end = Space.m, top = Space.s)) {
                Row(Modifier.align(Alignment.End).clip(Radii.full).background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f))
                    .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(s.user); Spacer(Modifier.width(6.dp))
                    Text(s.user, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(Space.s))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    Poster(url, true, auth, plain, Modifier.width(54.dp).height(80.dp).border(1.dp, lineColor(1.4f), MaterialTheme.shapes.small), YIcons.Live)
                    Column(Modifier.weight(1f).padding(bottom = Space.xs)) {
                        Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        MetaLine(s.player.ifBlank { s.platform }, s.resolution.uppercase())
                    }
                }
            }
        }
        Column(Modifier.padding(start = 14.dp, end = Space.xs, top = Space.s, bottom = Space.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorProgress(s.progress / 100f, toneColor(Tone.Accent), Modifier.weight(1f))
                        Spacer(Modifier.width(Space.s))
                        Text("${s.progress}%", style = MaterialTheme.typography.labelMedium.numeric())
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        StatusChip(label, tone)
                        if (s.decision.isNotBlank()) decisionOf(s.decision).let { (d, t) -> StatusChip(d, t) }
                    }
                }
                FilledTonalIconButton(onClick = onStop, colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = toneColor(Tone.Error).copy(alpha = 0.12f), contentColor = toneColor(Tone.Error)),
                    modifier = Modifier.padding(start = Space.xs).size(Space.touch)) { Icon(YIcons.Stop, tr(R.string.t_interrompi_la_riproduzione_di_b283, s.user), Modifier.size(20.dp)) }
            }
        }
    }
}

@Composable
internal fun HistoryRow(i: HistoryItem, thumb: (String, Int?) -> String?, auth: ImageLoader, plain: ImageLoader) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xxs), horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
        Poster(thumb(i.thumb, 80), true, auth, plain, Modifier.width(36.dp).height(54.dp).border(1.dp, lineColor(), MaterialTheme.shapes.small), YIcons.Live)
        Column(Modifier.weight(1f)) {
            Text(i.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            MetaLine(i.user, FMT.format(Instant.ofEpochSecond(i.epochSec)), i.platform)
        }
        if (i.watched) StatusChip(stringResource(R.string.s_visto), Tone.Ok, YIcons.Check)
        else Text("${i.percent}%", style = MaterialTheme.typography.labelMedium.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
