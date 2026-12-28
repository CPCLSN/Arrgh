package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.LibraryInfo
import dev.arrgh.app.net.TautulliClient
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Preferenze di Tautulli salvate SOLO sul telefono (nessuna modifica al server): quali librerie di Plex contano nell'app
 * ("In onda", arrivi, cronologia recente). [version] cambia a ogni modifica, cosi' Plancia e pagina Plex si ricaricano.
 */
object PlexFilter {
    var version by mutableIntStateOf(0); private set
    private fun key(pid: String) = "taut_hide_$pid"
    fun hidden(ctx: Context, pid: String): Set<String> = uiPrefs(ctx).getStringSet(key(pid), emptySet())!!.toSet()
    fun setHidden(ctx: Context, pid: String, ids: Set<String>) { uiPrefs(ctx).edit().putStringSet(key(pid), ids).apply(); version++ }
    fun useForRecent(ctx: Context, pid: String) = uiPrefs(ctx).getBoolean("taut_recent_$pid", true)
    fun setUseForRecent(ctx: Context, pid: String, on: Boolean) { uiPrefs(ctx).edit().putBoolean("taut_recent_$pid", on).apply(); version++ }
    fun bump() { version++ }
}

/**
 * La cronologia di Tautulli non dice da quale libreria arriva un elemento: si nascondono i brani solo se TUTTE le librerie
 * musicali sono nascoste (stesso discorso per foto). Film e serie restano, perche' potrebbero venire da librerie visibili.
 */
internal fun hiddenHistoryTypes(libs: List<LibraryInfo>, hidden: Set<String>): Set<String> {
    val music = libs.filter { it.type == "artist" }
    return if (music.isNotEmpty() && music.all { it.sectionId in hidden }) setOf("track") else emptySet()
}

/** Apre la pagina preferenze di un servizio (fornita dalla shell). */
val LocalOpenServiceSettings = compositionLocalOf<((Profile) -> Unit)?> { null }

/** Servizi che hanno gia' una pagina di preferenze. */
internal fun hasServiceSettings(p: Profile) = p.type in setOf(dev.arrgh.app.data.ServiceType.TAUTULLI, dev.arrgh.app.data.ServiceType.SONARR, dev.arrgh.app.data.ServiceType.RADARR,
    dev.arrgh.app.data.ServiceType.PROWLARR, dev.arrgh.app.data.ServiceType.SEERR)

/** Pagina preferenze di un servizio. Per ora Tautulli: librerie mostrate e fonte degli arrivi in Plancia. */
@Composable
internal fun ServiceSettingsDialog(p: Profile, onDismiss: () -> Unit) {
    FullScreenDialog(p.name, onDismiss, subtitle = tr(R.string.t_preferenze_30c8, p.type.label)) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen, vertical = Space.s),
            verticalArrangement = Arrangement.spacedBy(Space.m)) {
            when (p.type) {
                dev.arrgh.app.data.ServiceType.TAUTULLI -> TautulliPrefs(p)
                dev.arrgh.app.data.ServiceType.SONARR, dev.arrgh.app.data.ServiceType.RADARR -> ArrPrefs(p)
                dev.arrgh.app.data.ServiceType.PROWLARR -> ProwlarrPrefs(p)
                dev.arrgh.app.data.ServiceType.SEERR -> SeerrPrefs(p)
                else -> {}
            }
        }
    }
}

@Composable
private fun TautulliPrefs(p: Profile) {
    val ctx = LocalContext.current
    var libs by remember { mutableStateOf<List<LibraryInfo>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var hidden by remember { mutableStateOf(PlexFilter.hidden(ctx, p.id)) }
    var recent by remember { mutableStateOf(PlexFilter.useForRecent(ctx, p.id)) }
    LaunchedEffect(p.id) {
        try { libs = withContext(Dispatchers.IO) { TautulliClient(p).libraries() } } catch (e: Exception) { err = dev.arrgh.app.net.describeError(e) }
    }
    Callout(stringResource(R.string.s_queste_scelte_restano_su_questo_telefo), Tone.Accent, YIcons.Lock)
    SectionHeader(stringResource(R.string.s_librerie_mostrate), YIcons.Movie)
    Text(tr(R.string.y_contano),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val l = libs
    when {
        err != null -> ErrorBanner(err!!, onRetry = null)
        l == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        else -> Panel {
            l.forEach { lib ->
                val on = lib.sectionId !in hidden
                SwitchRow(lib.name, on, { v ->
                    hidden = if (v) hidden - lib.sectionId else hidden + lib.sectionId
                    PlexFilter.setHidden(ctx, p.id, hidden)
                }, supporting = tr(R.string.t_elementi_b4f9, libraryKind(lib.type), lib.count))
            }
        }
    }
    SectionHeader(stringResource(R.string.s_plancia), YIcons.Gauge)
    Panel {
        SwitchRow(tr(R.string.t_arrivi_da_plex_75c7), recent, { recent = it; PlexFilter.setUseForRecent(ctx, p.id, it) },
            supporting = tr(R.string.y_testata_plex))
    }
}

private fun libraryKind(t: String) = when (t) { "movie" -> tr(R.string.x_lib_film); "show" -> tr(R.string.x_lib_serie); "artist" -> tr(R.string.x_lib_musica); "photo" -> tr(R.string.x_lib_foto); else -> t }


/**
 * Sonarr/Radarr: stato del servizio in sola lettura (versione, avvisi, dischi) e i predefiniti per tr(R.string.s_aggiungi)
 * (profilo qualita' e cartella), salvati sul telefono: sono gli stessi che il dialogo di aggiunta ricorda.
 */
@Composable
private fun ArrPrefs(p: Profile) {
    val ctx = LocalContext.current
    val key = if (p.type == dev.arrgh.app.data.ServiceType.SONARR) "sonarr" else "radarr"
    val prefs = remember { uiPrefs(ctx) }
    class Info(val version: String, val health: List<dev.arrgh.app.net.HealthIssue>, val disks: List<dev.arrgh.app.net.DiskInfo>,
               val profiles: List<dev.arrgh.app.net.Named>, val roots: List<dev.arrgh.app.net.RootFolder>)
    var info by remember { mutableStateOf<Info?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var quality by remember { mutableIntStateOf(prefs.getInt("${key}_quality", -1)) }
    var root by remember { mutableStateOf(prefs.getString("${key}_root", null)) }
    LaunchedEffect(p.id) {
        try {
            info = withContext(Dispatchers.IO) { val a = dev.arrgh.app.net.ArrClient(p)
                Info(a.status(), a.health(), a.diskSpace(), a.qualityProfiles(), a.rootFolders()) }
        } catch (e: Exception) { err = dev.arrgh.app.net.describeError(e) }
    }
    val i = info
    if (err != null) { ErrorBanner(err!!, onRetry = null); return }
    if (i == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    SectionHeader(stringResource(R.string.s_stato), YIcons.Pulse)
    Text(i.version, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (i.health.isEmpty()) Callout(stringResource(R.string.s_nessun_avviso_dal_servizio), Tone.Ok, YIcons.Check)
    else i.health.forEach { h -> Callout(h.message, if (h.type.equals("error", true)) Tone.Error else Tone.Warn, YIcons.Warning) }
    if (i.disks.isNotEmpty()) {
        SectionHeader(stringResource(R.string.s_dischi), YIcons.Storage)
        Panel {
            // stesso disco montato in piu' punti (/, /backup, /config): una riga sola
            i.disks.filter { it.total > 0 }.distinctBy { it.free to it.total }.forEach { d ->
                Column(Modifier.fillMaxWidth().padding(vertical = Space.xs)) {
                    Row { Text(d.path, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        Text(tr(R.string.t_liberi_56b5, fmtBytes(d.free)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    val used = 1f - d.free.toFloat() / d.total
                    ToneProgress(used, if (used > 0.9f) Tone.Error else if (used > 0.8f) Tone.Warn else Tone.Ok, Modifier.padding(top = Space.xs))
                }
            }
        }
    }
    SectionHeader(stringResource(R.string.s_predefiniti_per_aggiungi), YIcons.Add)
    Text(stringResource(R.string.s_salvati_su_questo_telefono_il_dialogo),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Panel {
        Text(stringResource(R.string.s_profilo_qualit), style = MaterialTheme.typography.titleSmall)
        i.profiles.forEach { q -> RadioRow(q.name, quality == q.id) { quality = q.id; prefs.edit().putInt("${key}_quality", q.id).apply() } }
    }
    Panel {
        Text(stringResource(R.string.s_cartella), style = MaterialTheme.typography.titleSmall)
        i.roots.forEach { r -> RadioRow("${r.path} · " + tr(R.string.n_liberi, fmtBytes(r.freeBytes)), root == r.path) { root = r.path; prefs.edit().putString("${key}_root", r.path).apply() } }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Space.touch).selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        RadioButton(selected, onClick = null); Spacer(Modifier.width(Space.s))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
    }
}


/**
 * Icona "server" che apre le preferenze del servizio, la stessa di Transmission nei Download: a destra delle schede di sezione.
 * Non compare se il servizio non ha (ancora) una pagina di preferenze.
 */
@Composable
internal fun ServicePrefsButton(p: Profile?) {
    val open = LocalOpenServiceSettings.current
    if (p == null || open == null || !hasServiceSettings(p)) return
    IconAction(YIcons.Server, tr(R.string.n_preferenze_di_t, p.name, p.type.label), { open(p) })
}


/** Preferenze di Prowlarr e Seerr salvate sul telefono. */
object SearchPrefs {
    fun excluded(ctx: Context, pid: String): Set<Int> = uiPrefs(ctx).getStringSet("prowlarr_off_$pid", emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet()
    fun setExcluded(ctx: Context, pid: String, ids: Set<Int>) { uiPrefs(ctx).edit().putStringSet("prowlarr_off_$pid", ids.map { it.toString() }.toSet()).apply(); PlexFilter.bump() }
    fun sort(ctx: Context) = uiPrefs(ctx).getInt("prowlarr_sort", 0)
    fun setSort(ctx: Context, i: Int) = uiPrefs(ctx).edit().putInt("prowlarr_sort", i).apply()
    fun seerrOnDash(ctx: Context, pid: String) = uiPrefs(ctx).getBoolean("seerr_dash_$pid", true)
    fun setSeerrOnDash(ctx: Context, pid: String, on: Boolean) { uiPrefs(ctx).edit().putBoolean("seerr_dash_$pid", on).apply(); PlexFilter.bump() }
}

/** Indexer da interrogare: quelli attivi in Prowlarr tolti gli esclusi; vuoto = nessuna esclusione (li sceglie Prowlarr). */
internal fun searchIndexerIds(all: List<dev.arrgh.app.net.IndexerInfo>, excluded: Set<Int>): List<Int> =
    if (excluded.isEmpty()) emptyList() else all.filter { it.enabled && it.id !in excluded }.map { it.id }

@Composable
private fun ProwlarrPrefs(p: Profile) {
    val ctx = LocalContext.current
    var ix by remember { mutableStateOf<List<dev.arrgh.app.net.IndexerInfo>?>(null) }
    var version by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var off by remember { mutableStateOf(SearchPrefs.excluded(ctx, p.id)) }
    var sort by remember { mutableIntStateOf(SearchPrefs.sort(ctx)) }
    LaunchedEffect(p.id) {
        try { withContext(Dispatchers.IO) { val c = dev.arrgh.app.net.ProwlarrClient(p); c.status() to c.indexers() }.let { version = it.first; ix = it.second } }
        catch (e: Exception) { err = dev.arrgh.app.net.describeError(e) }
    }
    Callout(stringResource(R.string.s_queste_scelte_restano_su_questo_telefo_7a22), Tone.Accent, YIcons.Lock)
    if (version.isNotBlank()) Text(version, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SectionHeader(stringResource(R.string.s_indexer_usati_nella_ricerca), YIcons.Search)
    Text(stringResource(R.string.s_spegni_gli_indexer_che_non_vuoi_interr),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val l = ix
    when {
        err != null -> ErrorBanner(err!!, onRetry = null)
        l == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        else -> Panel {
            l.forEach { i ->
                SwitchRow(i.name, i.enabled && i.id !in off, { v -> off = if (v) off - i.id else off + i.id; SearchPrefs.setExcluded(ctx, p.id, off) },
                    supporting = (if (i.protocol == "usenet") "Usenet" else "Torrent") + if (!i.enabled) tr(R.string.x_disattivato_prowlarr) else "", enabled = i.enabled)
            }
        }
    }
    SectionHeader(stringResource(R.string.s_ordine_dei_risultati), YIcons.List)
    Panel { HitSort.entries.forEachIndexed { k, s -> RadioRow(s.label, sort == k) { sort = k; SearchPrefs.setSort(ctx, k) } } }
}

@Composable
private fun SeerrPrefs(p: Profile) {
    val ctx = LocalContext.current
    var version by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Int?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var dash by remember { mutableStateOf(SearchPrefs.seerrOnDash(ctx, p.id)) }
    LaunchedEffect(p.id) {
        try { withContext(Dispatchers.IO) { val c = dev.arrgh.app.net.SeerrClient(p); c.status() to c.requests("pending").size }.let { version = it.first; pending = it.second } }
        catch (e: Exception) { err = dev.arrgh.app.net.describeError(e) }
    }
    Callout(stringResource(R.string.s_queste_scelte_restano_su_questo_telefo_9a60), Tone.Accent, YIcons.Lock)
    SectionHeader(stringResource(R.string.s_stato), YIcons.Pulse)
    when {
        err != null -> ErrorBanner(err!!, onRetry = null)
        pending == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        else -> Text("$version · ${if (pending == 0) tr(R.string.t_nessuna_richiesta_in_attesa_4129) else tr(R.string.t_richieste_in_attesa_0403, pending)}",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    SectionHeader(stringResource(R.string.s_plancia), YIcons.Gauge)
    Panel {
        SwitchRow("Richieste in \"Da decidere\"", dash, { dash = it; SearchPrefs.setSeerrOnDash(ctx, p.id, it) },
            supporting = tr(R.string.t_le_richieste_in_attesa_compaiono_i_dbe5))
    }
}
