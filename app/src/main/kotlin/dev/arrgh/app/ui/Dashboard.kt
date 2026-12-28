package dev.arrgh.app.ui

import dev.arrgh.app.appLocale
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.numeric
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Un elemento che aspetta una decisione dell'utente. [type] = servizio di provenienza (etichetta colorata). */
internal data class Todo(val key: String, val source: String, val title: String, val note: String, val seerrId: Int? = null,
                         val type: ServiceType = ServiceType.SONARR, val profileId: String = "")
/** Uscita di oggi: locandina locale (da caricare con la chiave del profilo [profileId]) o remota; [time] HH:mm locale se noto. */
internal data class Today(val title: String, val note: String, val poster: String? = null, val posterLocal: Boolean = false,
                          val profileId: String = "", val time: String? = null, val isSeries: Boolean = true, val hasFile: Boolean = false,
                          val airUtc: Long? = null)
internal class DashData(
    val todo: List<Todo> = emptyList(), val plex: List<PlexSession> = emptyList(), val today: List<Today> = emptyList(),
    val minFree: Long? = null, val minTotal: Long? = null,
    /** Seerr ha risposto male alla lettura delle richieste (il perche'), anche se il controllo di salute lo vede su. */
    val seerrErr: String? = null, val seerrId: String? = null, val loaded: Boolean = false,
    /** Arrivati di recente: profilo (per la chiave delle copertine) + titolo. */
    val recent: List<Pair<String, RecentImport>> = emptyList(),
    /** Ultimi import di Sonarr/Radarr, mostrati a parte quando gli arrivi vengono da Plex. */
    val arrRecent: List<Pair<String, RecentImport>> = emptyList(),
)

/** Filtri e scelte di Tautulli per profilo (lette dal telefono prima del caricamento). */
internal class TautOptions(val hidden: Set<String> = emptySet(), val plexRecent: Boolean = true)
/** Profili Seerr le cui richieste NON vanno in Plancia. */
internal val SeerrOffKey = "__seerr_off"

internal suspend fun loadDash(v: Vault, taut: Map<String, TautOptions> = emptyMap()): DashData = withContext(Dispatchers.IO) {
    fun of(t: ServiceType) = v.profiles.filter { it.type == t }.map { it.resolved(v.tokens) }
    coroutineScope {
        val todoJobs = of(ServiceType.SONARR).map { p -> async { runCatching { SonarrClient(p).queue().filter { it.trackedStatus == "warning" || it.trackedStatus == "error" }
            .map { Todo("q-${p.id}-${it.id}", "SONARR", it.subtitle.ifBlank { it.title }, it.error.ifBlank { tr(R.string.t_import_bloccato_2f35) }, type = ServiceType.SONARR, profileId = p.id) } }.getOrDefault(emptyList()) } } +
            of(ServiceType.RADARR).map { p -> async { runCatching { RadarrClient(p).queue().filter { it.trackedStatus == "warning" || it.trackedStatus == "error" }
                .map { Todo("q-${p.id}-${it.id}", "RADARR", it.subtitle.ifBlank { it.title }, it.error.ifBlank { tr(R.string.t_import_bloccato_2f35) }, type = ServiceType.RADARR, profileId = p.id) } }.getOrDefault(emptyList()) } }
        var seerrErr: String? = null; var seerrId: String? = null
        val seerr = of(ServiceType.SEERR).filter { taut[SeerrOffKey + it.id] == null }.map { p -> async { runCatching { SeerrClient(p).requests("pending").map {
            Todo("s-${p.id}-${it.id}", "SEERR", it.title, tr(R.string.n_richiesto_da, it.requestedBy.ifBlank { "?" }), it.id, ServiceType.SEERR, p.id) } }
            .getOrElse { e -> seerrErr = describeError(e); seerrId = p.id; emptyList() } } }
        val plex = of(ServiceType.TAUTULLI).map { p -> async { runCatching { TautulliClient(p).activity().sessions
            .filter { it.sectionId !in (taut[p.id]?.hidden ?: emptySet()) } }.getOrDefault(emptyList()) } }
        // arrivi da Plex (via Tautulli): tutto cio' che e' davvero guardabile, anche se non e' passato da Sonarr/Radarr
        val plexAdded = of(ServiceType.TAUTULLI).filter { taut[it.id]?.plexRecent != false }.map { p -> async { runCatching {
            val c = TautulliClient(p)
            plexRecentList(c.recentlyAdded(40), taut[p.id]?.hidden ?: emptySet(), { u: String, w: Int -> c.imageUrl(u, w) }).map { p.id to it }
        }.getOrDefault(emptyList()) } }
        // da ieri a domani: un episodio americano di ieri sera puo' cadere oggi in ora locale (il filtro fine lo fa todayList)
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()); val end = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() + 86_400_000L))
        val from = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() - 86_400_000L))
        val today = (of(ServiceType.SONARR).map { p -> async { runCatching { SonarrClient(p).calendar(from, end).map { p.id to it } }.getOrDefault(emptyList()) } } +
            of(ServiceType.RADARR).map { p -> async { runCatching { RadarrClient(p).calendar(day, end).map { p.id to it } }.getOrDefault(emptyList()) } })
        val recent = of(ServiceType.SONARR).map { p -> async { runCatching { SonarrClient(p).recentImports().map { p.id to it } }.getOrDefault(emptyList()) } } +
            of(ServiceType.RADARR).map { p -> async { runCatching { RadarrClient(p).recentImports().map { p.id to it } }.getOrDefault(emptyList()) } }
        val arrRecent = recent.flatMap { it.await() }.filter { System.currentTimeMillis() - it.second.at < 30L * 86_400_000L }.sortedByDescending { it.second.at }.take(14)
        val disks = (of(ServiceType.SONARR) + of(ServiceType.RADARR)).map { p -> async { runCatching { ArrClient(p).diskSpace() }.getOrDefault(emptyList()) } }
        val worst = disks.flatMap { it.await() }.filter { it.total > 0 && it.free >= 0 }.minByOrNull { it.free.toDouble() / it.total }
        DashData(todo = (todoJobs.flatMap { it.await() } + seerr.flatMap { it.await() }), plex = plex.flatMap { it.await() },
            today = todayList(today.flatMap { it.await() }, day),
            minFree = worst?.free, minTotal = worst?.total, seerrErr = seerrErr, seerrId = seerrId, loaded = true,
            recent = plexAdded.flatMap { it.await() }.ifEmpty { arrRecent }, arrRecent = arrRecent)
    }
}

/**
 * Uscite del giorno [day] (yyyy-MM-dd, locale): gli episodi con orario contano nel giorno locale della messa in onda
 * (una prima serata americana del 10 cade il 11 mattina in Italia), gli altri nella data indicata. In ordine di orario
 * (quelle senza ora in fondo), una per titolo.
 */
internal fun todayList(entries: List<Pair<String, CalendarEntry>>, day: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<Today> =
    entries.filter { (_, e) -> e.airUtc?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString() == day } ?: e.date.startsWith(day) }
        .map { (pid, e) -> Today(e.title, e.subtitle, e.poster, e.posterLocal, pid,
            e.airUtc?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime().let { t -> "%02d:%02d".format(t.hour, t.minute) } } ?: e.time,
            e.isSeries, e.hasFile, e.airUtc) }
        .sortedWith(compareBy<Today> { it.airUtc == null }.thenBy { it.airUtc }).distinctBy { it.title }

/** Plancia: prima cio' che aspetta una decisione, poi la flotta, Plex in diretta, i download in arrivo e le uscite di oggi. */
@Composable
fun DashboardScreen(vault: Vault, hub: Hub, snack: (String) -> Unit, goDownloads: () -> Unit, goLibrary: () -> Unit, goPlex: () -> Unit, goServices: () -> Unit) {
    var data by remember { mutableStateOf(DashData()) }
    var tick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val fv = PlexFilter.version
    LaunchedEffect(vault.profiles, tick, fv) {
        val opts = vault.profiles.filter { it.type == ServiceType.TAUTULLI }.associate { it.id to TautOptions(PlexFilter.hidden(ctx, it.id), PlexFilter.useForRecent(ctx, it.id)) } +
            vault.profiles.filter { it.type == ServiceType.SEERR && !SearchPrefs.seerrOnDash(ctx, it.id) }.associate { (SeerrOffKey + it.id) to TautOptions() }
        while (true) { data = runCatching { loadDash(vault, opts) }.getOrDefault(DashData(loaded = true)); delay(60_000) }
    }
    if (vault.profiles.isEmpty()) { SetupNeeded("", YIcons.Gauge); return }
    val resolved = remember(vault) { vault.profiles.map { it.resolved(vault.tokens) } }
    // locandine locali di Sonarr/Radarr e immagini di Tautulli: ciascuna col client del proprio profilo (chiave in header)
    val loaders = remember(resolved) { resolved.filter { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR || it.type == ServiceType.TAUTULLI }
        .associate { p -> p.id to ImageLoader.Builder(ctx).callFactory { Http.client(p) }.build() } }
    val plain = remember { ImageLoader.Builder(ctx).build() }
    val taut = resolved.firstOrNull { it.type == ServiceType.TAUTULLI }
    val tautClient = remember(taut) { taut?.let { TautulliClient(it) } }
    val finder = rememberCoverFinder(resolved.firstOrNull { it.type == ServiceType.RADARR }, resolved.firstOrNull { it.type == ServiceType.SONARR })
    val going = hub.items.filter { it.state == DlState.DOWNLOADING }.sortedByDescending { it.progress }.take(3)
    val covers = rememberDlCovers(going, finder)
    fun decide(t: Todo, approve: Boolean) {
        val p = resolved.firstOrNull { it.id == t.profileId } ?: return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { if (approve) SeerrClient(p).approve(t.seerrId!!) else SeerrClient(p).decline(t.seerrId!!) } }
                .onSuccess { snack(if (approve) tr(R.string.t_approvata_321e) else tr(R.string.t_rifiutata_09ae)); tick++ }.onFailure { snack(tr(R.string.t_errore_7eae, describeError(it))) }
        }
    }
    DashboardContent(data, hub, resolved, imageFor = { url, local, pid -> if (url == null) null else if (local) loaders[pid] else plain },
        plexImage = { s -> tautClient?.imageUrl(s.poster, 160) to taut?.let { loaders[it.id] } },
        dlCovers = covers, coverLoader = plain, onDecide = ::decide,
        goDownloads = goDownloads, goLibrary = goLibrary, goPlex = goPlex, goServices = goServices)
}

private fun todoText(n: Int) = if (n == 1) tr(R.string.n_cosa_1) else tr(R.string.n_cose, n)

private fun greeting(loaded: Boolean, down: Int, todo: Int) = when {
    !loaded -> tr(R.string.g_controllo) to null
    down > 0 -> tr(R.string.g_rotta_controllare) to (if (todo > 0) todoText(todo) else null)
    else -> tr(R.string.g_rotta_tranquilla) to (if (todo > 0) todoText(todo) else null)
}

/** Parte visiva della Plancia, senza rete (anteprime). [imageFor] sceglie il loader giusto per una locandina (null = nessuna immagine). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DashboardContent(data: DashData, hub: Hub, profiles: List<Profile>,
                              imageFor: (String?, Boolean, String) -> ImageLoader?, plexImage: (PlexSession) -> Pair<String?, ImageLoader?>,
                              dlCovers: Map<String, CoverRef>, coverLoader: ImageLoader?, onDecide: (Todo, Boolean) -> Unit,
                              goDownloads: () -> Unit, goLibrary: () -> Unit, goPlex: () -> Unit, goServices: () -> Unit) {
    val st = ArrghTheme.status
    var explain by remember { mutableStateOf<Profile?>(null) }
    explain?.let { p -> ServiceProblemDialog(p, hub, onDismiss = { explain = null }) }
    val health = profiles.associate { it.id to hub.health(it.id) }
    val down = profiles.filter { health[it.id] == Health.DOWN }
    val ok = health.values.count { it == Health.OK }
    val checking = health.values.count { it == Health.CHECKING }
    val todo = data.todo
    val going = hub.items.filter { it.state == DlState.DOWNLOADING }.sortedByDescending { it.progress }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl).animateContentSize()) {
        // testata: data e saluto
        Text(SimpleDateFormat("EEEE d MMMM", appLocale()).format(Date()).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = Space.xxs, top = Space.xs))
        val (head, cose) = greeting(data.loaded, down.size, todo.size)
        Text(buildAnnotatedString {
            append(head)
            if (cose != null) { append(",\n"); withStyle(SpanStyle(color = st.brandInk)) { append(cose) }; append(" " + tr(R.string.y_per_te)) }
        }, fontSize = 26.sp, lineHeight = 29.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp,
            modifier = Modifier.padding(start = Space.xxs, top = Space.xxs, bottom = Space.m).semantics { heading() })
        // testata grande stile nzb360: l'ultimo arrivato a tutta larghezza, con il suo fondale
        data.recent.firstOrNull()?.let { (pid, r) ->
            HeroArrival(r, imageFor(r.fanart ?: r.poster, if (r.fanart != null) r.fanartLocal else r.posterLocal, pid), imageFor(r.poster, r.posterLocal, pid), onClick = goLibrary)
            Spacer(Modifier.height(Space.m))
        }
        // flotta: un pallino per stato, ogni servizio giu' e' una pillola che si tocca per il perche'
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FleetPill(if (ok == 1) tr(R.string.n_servizio_ok) else tr(R.string.n_servizi_ok, ok), st.ok, null, onClick = goServices, desc = tr(R.string.t_servizi_ok_apri_il_registro_di_bor_1424, ok))
            if (checking > 0) FleetPill("$checking in controllo…", st.neutral, null, onClick = goServices, desc = tr(R.string.t_servizi_in_controllo_fe62, checking))
            down.forEach { p -> FleetPill(tr(R.string.t_non_risponde_ecd9, p.name), st.error, st.error, onClick = { explain = p }, desc = tr(R.string.t_non_risponde_tocca_per_il_motivo_e_25ac, p.name)) }
            data.minFree?.let { FleetPill(tr(R.string.n_liberi, fmtBytes(it)), null, null, icon = YIcons.Storage, onClick = null, desc = tr(R.string.t_liberi_sul_disco_pi_pieno_9d10, fmtBytes(it))) }
        }
        // da decidere
        val seerrNote = data.seerrErr?.takeIf { data.seerrId != null && hub.health(data.seerrId) == Health.OK }
        if (todo.isNotEmpty() || seerrNote != null) {
            Eyebrow(tr(R.string.t_da_decidere_e3d7), count = todo.size.takeIf { it > 0 })
            if (seerrNote != null) Callout(tr(R.string.t_seerr_risponde_ma_le_richieste_in_b614, seerrNote), Tone.Warn, YIcons.Warning, Modifier.padding(bottom = Space.s))
            if (todo.isNotEmpty()) DashCard {
                todo.take(6).forEachIndexed { n, t ->
                    if (n > 0) HorizontalDivider(color = lineColor())
                    TodoRow(t, onApprove = { onDecide(t, true) }, onDecline = { onDecide(t, false) }, onResolve = goLibrary)
                }
            }
        }
        // plex
        if (data.plex.isNotEmpty()) {
            Eyebrow(tr(R.string.t_in_onda_su_plex_378f), count = data.plex.size, more = tr(R.string.t_tautulli_7604), onMore = goPlex)
            DashCard(onClick = goPlex) {
                data.plex.take(4).forEachIndexed { n, s ->
                    if (n > 0) HorizontalDivider(color = lineColor())
                    val (url, loader) = plexImage(s)
                    PlexRow(s, url, loader)
                }
            }
        }
        // in rotta: i download in arrivo
        if (going.isNotEmpty()) {
            Eyebrow(tr(R.string.t_in_rotta_f513), count = going.size, more = tr(R.string.t_download_801a), onMore = goDownloads)
            DashCard(onClick = goDownloads) {
                going.take(3).forEachIndexed { n, i ->
                    if (n > 0) HorizontalDivider(color = lineColor())
                    val c = dlCovers[CoverCache.key(i)]
                    GoingRow(i, c, coverLoader)
                }
            }
        }
        // uscite di oggi
        if (data.today.isNotEmpty()) {
            Eyebrow(tr(R.string.t_uscite_di_oggi_4a92), count = data.today.size, more = tr(R.string.t_calendario_b074), onMore = goLibrary)
            DashCard(onClick = goLibrary) {
                data.today.take(5).forEachIndexed { n, t ->
                    if (n > 0) HorizontalDivider(color = lineColor())
                    TodayRow(t, imageFor(t.poster, t.posterLocal, t.profileId))
                }
            }
        }
        // arrivati di recente: la fila di locandine da sfogliare, anche quando la rotta e' tranquilla
        if (data.recent.size > 1) {
            Eyebrow(tr(R.string.t_arrivati_di_recente_ab3a), count = null, more = tr(R.string.t_libreria_7f26), onMore = goLibrary)
            androidx.compose.foundation.lazy.LazyRow(Modifier.padding(bottom = Space.s), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(data.recent.size - 1) { k -> val (pid, r) = data.recent[k + 1]
                    RecentCard(r, imageFor(r.poster, r.posterLocal, pid), onClick = goLibrary) }
            }
        }
        // ultime da Sonarr/Radarr: compare a parte quando testata e fila mostrano gli arrivi di Plex
        val arrOnly = data.arrRecent.filter { a -> data.recent.none { it.second === a.second } }
        if (arrOnly.isNotEmpty()) {
            Eyebrow(tr(R.string.t_ultime_da_sonarr_e_radarr_2cde), count = null)
            DashCard(onClick = goLibrary) {
                arrOnly.take(4).forEachIndexed { n, (pid, r) ->
                    if (n > 0) HorizontalDivider(color = lineColor())
                    ArrImportRow(r, imageFor(r.poster, r.posterLocal, pid))
                }
            }
        }
        if (data.loaded && todo.isEmpty() && data.plex.isEmpty() && going.isEmpty() && data.today.isEmpty() && seerrNote == null && data.recent.isEmpty()) {
            Spacer(Modifier.height(Space.xl))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).clip(MaterialTheme.shapes.large).background(st.ok.copy(alpha = st.containerAlpha)), Alignment.Center) {
                    Icon(YIcons.Check, null, Modifier.size(26.dp), tint = st.ok) }
                Spacer(Modifier.height(Space.m))
                Text(stringResource(R.string.s_niente_da_segnalare), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.s_qui_compaiono_le_richieste_da_approvar),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = Space.xl, vertical = Space.xs))
            }
        }
    }
}

/** Pillola della flotta (28dp di aspetto, area di tocco 48dp se toccabile). */
@Composable
private fun FleetPill(text: String, dot: Color?, alarm: Color?, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: (() -> Unit)?, desc: String) {
    val st = ArrghTheme.status
    val bg = alarm?.copy(alpha = 0.08f) ?: MaterialTheme.colorScheme.surfaceContainer
    val border = alarm?.copy(alpha = 0.45f) ?: lineColor(2f)
    // tutte alte 44dp (area di tocco >= 48 con il bordo della riga), aspetto 34dp: le righe restano allineate anche andando a capo
    val base = Modifier.heightIn(min = Space.touch).let { if (onClick != null) it.clip(CircleShape).clickable(role = Role.Button, onClick = onClick) else it }
    Box(base.clearAndSetSemantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
        Row(Modifier.heightIn(min = 34.dp).clip(CircleShape).background(bg).border(1.dp, border, CircleShape).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) { Box(Modifier.size(8.dp).clip(CircleShape).background(dot)); Spacer(Modifier.width(6.dp)) }
            if (icon != null) { Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(6.dp)) }
            Text(text, style = MaterialTheme.typography.labelMedium.numeric(), color = alarm ?: MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** Riquadro della Plancia: superficie piena, raggio 20, righe interne separate da filetti. */
@Composable
private fun DashCard(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    TonalCard(Modifier.animateContentSize(), onClick = onClick, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = Space.xs), content = content)
    }
}

@Composable
private fun TodoRow(t: Todo, onApprove: () -> Unit, onDecline: () -> Unit, onResolve: () -> Unit) {
    val st = ArrghTheme.status
    // con font grandi le azioni vanno sotto il testo, altrimenti il titolo resta di poche lettere
    val stacked = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    val info = @Composable { m: Modifier ->
        Row(m, verticalAlignment = Alignment.CenterVertically) {
            CoverArt(null, null, t.title, Modifier.width(40.dp).height(58.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                SourceTag(t.source, typeColor(t.type), Modifier.padding(top = 3.dp))
                Text(t.note, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                    color = if (t.seerrId == null) st.warn else MaterialTheme.colorScheme.outline)
            }
        }
    }
    val actions = @Composable { TodoActions(t, onApprove, onDecline, onResolve) }
    if (stacked) Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        info(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { actions() }
    } else Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        info(Modifier.weight(1f)); Spacer(Modifier.width(Space.s)); actions()
    }
}

@Composable
private fun TodoActions(t: Todo, onApprove: () -> Unit, onDecline: () -> Unit, onResolve: () -> Unit) {
    val st = ArrghTheme.status
        if (t.seerrId != null) {
            OutlinedIconButton(onClick = onDecline, modifier = Modifier.size(Space.touch), border = BorderStroke(1.dp, lineColor(3f))) {
                Icon(YIcons.Close, tr(R.string.n_rifiuta, t.title), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.width(6.dp))
            FilledIconButton(onClick = onApprove, modifier = Modifier.size(Space.touch),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = st.brand, contentColor = st.onBrand)) {
                Icon(YIcons.Check, tr(R.string.n_approva, t.title), Modifier.size(18.dp)) }
        } else FilledTonalButton(onClick = onResolve, modifier = Modifier.heightIn(min = Space.touch),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurface)) { Text(stringResource(R.string.s_risolvi)) }
}

private val USER_TINTS = listOf(0xFFFFC93C, 0xFFB79CFF, 0xFF6AB0FF, 0xFF4ADE9B, 0xFFFF9A4A, 0xFFFF8A7A)

@Composable
private fun PlexRow(s: PlexSession, url: String?, loader: ImageLoader?) {
    val st = ArrghTheme.status
    val tint = Color(USER_TINTS[(s.user.lowercase().hashCode() and 0x7fffffff) % USER_TINTS.size])
    val transcode = s.decision.contains("transcode", true)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CoverArt(url, loader, s.title, Modifier.width(40.dp).height(58.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).clip(CircleShape).background(tint), Alignment.Center) {
                    Text(s.user.take(1).uppercase(), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF1A1300)) }
                Spacer(Modifier.width(6.dp))
                Text(listOf(s.user, s.player.ifBlank { s.platform }).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            ColorProgress(s.progress / 100f, if (st.dark) tint else MaterialTheme.colorScheme.onSurface, Modifier.padding(vertical = 6.dp), height = 4.dp)
            Text(buildString {
                append(if (transcode) tr(R.string.t_transcodifica_cb00) else tr(R.string.t_diretta_8f25))
                if (s.resolution.isNotBlank()) append(" · ${s.resolution.uppercase().let { if (it.all { c -> c.isDigit() }) "${it}p" else it }}")
                if (transcode && s.bandwidthKbps > 0) append(" · ${"%.0f".format(s.bandwidthKbps / 1000.0)} Mbps")
                if (s.state == "paused") append(" · in pausa")
            }, style = MaterialTheme.typography.bodySmall, color = if (transcode) st.warn else MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun GoingRow(i: DlItem, cover: CoverRef?, loader: ImageLoader?) {
    val st = ArrghTheme.status
    val title = prettyTitle(i.name, cover?.title?.takeIf { cover.poster != null })
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CoverArt(cover?.poster, loader, title, Modifier.width(34.dp).height(50.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ColorProgress(i.progress, if (i.kind == DlKind.USENET) st.active else if (st.dark) st.brand else st.brandInk, Modifier.padding(vertical = 6.dp))
            Text(listOfNotNull("${"%.0f".format(i.progress * 100)}%", if (i.downRate > 0) "↓ ${rateShort(i.downRate)}" else null, arrivalLabel(i.etaSeconds)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Space.s))
        Icon(YIcons.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun TodayRow(t: Today, loader: ImageLoader?) {
    val st = ArrghTheme.status
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.widthIn(min = 48.dp)) {
            Text(t.time ?: tr(R.string.n_oggi), style = MaterialTheme.typography.titleSmall.numeric(), fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text(if (t.isSeries) "serie" else "film", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1)
        }
        CoverArt(t.poster, loader, t.title, Modifier.width(34.dp).height(50.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (t.note.isNotBlank()) Text(t.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (t.hasFile) { Spacer(Modifier.width(Space.s)); Text(stringResource(R.string.s_pronto), style = MaterialTheme.typography.labelMedium, color = st.ok, maxLines = 1) }
    }
}


/** Quanto tempo fa, in parole brevi ("ora", "3 h fa", "ieri", "4 g fa"). */
internal fun agoShort(at: Long, now: Long = System.currentTimeMillis()): String {
    if (at <= 0) return ""
    val m = (now - at) / 60_000
    return when { m < 60 -> if (m < 2) tr(R.string.n_ora) else tr(R.string.n_min_fa, m); m < 24 * 60 -> tr(R.string.n_h_fa, m / 60); m < 48 * 60 -> tr(R.string.n_ieri); else -> tr(R.string.n_g_fa, m / (24 * 60)) }
}

/** Locandina della fila "Arrivati di recente": immagine grande, titolo, episodio o anno, quando. */
@Composable
private fun RecentCard(r: RecentImport, loader: ImageLoader?, onClick: () -> Unit) {
    Column(Modifier.width(104.dp).clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClickLabel = tr(R.string.t_apri_la_libreria_f5ee), onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = tr(R.string.t_arrivato_cf8c, r.title, r.subtitle, agoShort(r.at)) }) {
        CoverArt(r.poster, loader, r.title, Modifier.width(104.dp).height(156.dp))
        Text(r.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(listOf(r.subtitle, agoShort(r.at)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall.numeric(),
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


/**
 * Testata della Plancia: il titolo arrivato per ultimo a tutta larghezza (fondale orizzontale, o la locandina se manca),
 * sfumato verso il basso, con locandina piccola, "ARRIVATO · 10 h fa" nella tinta, titolo grande e dettaglio.
 */
@Composable
private fun HeroArrival(r: RecentImport, backdrop: ImageLoader?, posterLoader: ImageLoader?, onClick: () -> Unit) {
    val tint = ArrghTheme.tint
    val shape = RoundedCornerShape(24.dp)
    Box(Modifier.fillMaxWidth().height(210.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.02f))), shape)
        .clickable(role = Role.Button, onClickLabel = tr(R.string.t_apri_la_libreria_f5ee), onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = tr(R.string.t_arrivato_da_poco_6591, r.title, r.subtitle, agoShort(r.at)) }) {
        val url = r.fanart ?: r.poster
        if (url != null && backdrop != null) coil.compose.AsyncImage(model = url, imageLoader = backdrop, contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize())
        // velo: scuro in basso per il testo, una punta di tinta in diagonale
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.05f), 0.45f to Color.Black.copy(alpha = 0.35f), 1f to Color.Black.copy(alpha = 0.88f))))
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(tint.copy(alpha = 0.28f), Color.Transparent), start = androidx.compose.ui.geometry.Offset.Zero,
            end = androidx.compose.ui.geometry.Offset(700f, 500f))))
        Row(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalAlignment = Alignment.Bottom) {
            if (r.fanart != null) { CoverArt(r.poster, posterLoader, r.title, Modifier.width(62.dp).height(93.dp).border(1.dp, Color.White.copy(alpha = 0.2f), MaterialTheme.shapes.extraSmall))
                Spacer(Modifier.width(14.dp)) }
            Column {
                Text(tr(R.string.t_arrivato_34e9, agoShort(r.at).uppercase()), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp, color = tint)
                Text(r.title, color = Color.White, fontSize = 24.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                if (r.subtitle.isNotBlank()) Text(r.subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f))
            }
        }
    }
}


/**
 * Arrivi di Plex per la Plancia: librerie nascoste escluse, piu' episodi della stessa serie raccolti in una voce ("3 nuovi episodi"),
 * solo ultimi 30 giorni. Immagini tramite il proxy di Tautulli (stesso servizio, stessa chiave).
 */
internal fun plexRecentList(items: List<dev.arrgh.app.net.PlexAdded>, hidden: Set<String>, img: (String, Int) -> String?,
                            now: Long = System.currentTimeMillis()): List<RecentImport> =
    items.filter { it.sectionId !in hidden && now - it.addedAt * 1000 < 30L * 86_400_000L }
        .groupBy { it.title }.values.map { g ->
            val f = g.maxBy { it.addedAt }
            RecentImport("p" + f.key, f.title, if (g.size > 1 && f.isSeries) tr(R.string.n_nuovi, g.size) else f.subtitle,
                f.poster.takeIf { it.isNotBlank() }?.let { img(it, 300) }, true, f.addedAt * 1000, f.isSeries,
                f.art.takeIf { it.isNotBlank() }?.let { img(it, 1280) }, true)
        }.sortedByDescending { it.at }.take(14)

/** Riga compatta di un import Sonarr/Radarr: locandina, titolo, episodio o anno, quando. */
@Composable
private fun ArrImportRow(r: RecentImport, loader: ImageLoader?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        CoverArt(r.poster, loader, r.title, Modifier.width(34.dp).height(50.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(agoShort(r.at), style = MaterialTheme.typography.labelMedium.numeric(), color = MaterialTheme.colorScheme.outline)
    }
}
