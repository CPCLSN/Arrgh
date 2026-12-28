package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.Profile
import dev.arrgh.app.net.ServerPrefs
import dev.arrgh.app.net.SessionStats
import dev.arrgh.app.net.TransferStats
import dev.arrgh.app.net.TransmissionClient
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.Radii
import dev.arrgh.app.ui.theme.bigNumber
import dev.arrgh.app.ui.theme.mono
import dev.arrgh.app.ui.theme.numeric
import dev.arrgh.app.ui.theme.overline
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun fmtDuration(sec: Long): String = when {
    sec < 3600 -> "${sec / 60} min"
    sec < 86400 -> "${sec / 3600} h ${sec % 3600 / 60} min"
    else -> "${sec / 86400} g ${sec % 86400 / 3600} h"
}

@Composable
private fun KV(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.numeric())
    }
}

@Composable
private fun TransferBlock(title: String, t: TransferStats, showSessions: Boolean) {
    SectionHeader(title)
    Panel {
        KV(tr(R.string.t_scaricato_9b43), fmtBytes(t.downloaded)); KV(tr(R.string.t_caricato_a7b4), fmtBytes(t.uploaded))
        KV(tr(R.string.t_rapporto_di_condivisione_5f21), if (t.downloaded > 0) "%.2f".format(t.uploaded.toDouble() / t.downloaded) else "—")
        KV(tr(R.string.t_tempo_attivo_e045), fmtDuration(t.seconds)); KV(tr(R.string.t_file_aggiunti_80da), t.files.toString())
        if (showSessions) KV(tr(R.string.t_sessioni_e4d3), t.sessions.toString())
    }
}

@Composable
private fun NumField(label: String, text: String, unit: String?, valid: Boolean, onText: (String) -> Unit, enabled: Boolean = true, decimal: Boolean = false) {
    OutlinedTextField(text, onText, label = { Text(label) }, singleLine = true, enabled = enabled, isError = !valid, suffix = unit?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        supportingText = if (valid) null else ({ Text(stringResource(R.string.s_valore_non_valido)) }), modifier = Modifier.fillMaxWidth())
}

/** Stato vivo del server: "battito" verde, versione e conteggi, tempo attivo della sessione in grande. */
@Composable
internal fun OnlineCard(version: String, s: SessionStats) {
    val ok = toneColor(Tone.Ok)
    GlassCard(padding = 16.dp) {
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(ok.copy(alpha = 0.15f)), Alignment.Center) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(ok.copy(alpha = 0.12f)), Alignment.Center) { Dot(ok, 12.dp) }
            }
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.s_online_e_connesso), style = MaterialTheme.typography.titleSmall)
                Text(listOf(if (version.isNotBlank()) "Versione $version" else "", tr(R.string.t_torrent_attivi_in_pausa_5b9d, s.total, s.active, s.paused))
                    .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(Space.s))
            Column(horizontalAlignment = Alignment.End) {
                Text(fmtDuration(s.current.seconds), style = MaterialTheme.typography.titleLarge.numeric(), maxLines = 1)
                Text(stringResource(R.string.s_attivo_da), style = MaterialTheme.typography.labelSmall.overline(), color = MaterialTheme.colorScheme.outline, maxLines = 1)
            }
        }
    }
}

/** Tre riquadri: velocita' di scarico e invio, rapporto complessivo. Valori grandi tabulari, unita' piccola. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Kpis(s: SessionStats) {
    @Composable fun Tile(m: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, unit: String, sub: String, labelColor: androidx.compose.ui.graphics.Color) {
        Column(m.clip(Radii.m).background(MaterialTheme.colorScheme.surfaceContainer).border(1.dp, lineColor(), Radii.m)
            .semantics(mergeDescendants = true) {}.padding(start = Space.m, end = 10.dp, top = Space.m, bottom = Space.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(13.dp), tint = labelColor); Spacer(Modifier.width(Space.xs))
                Text(label.uppercase(), style = MaterialTheme.typography.labelSmall.overline(), color = labelColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = Space.xs)) {
                Text(value, style = MaterialTheme.typography.headlineSmall.bigNumber(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (unit.isNotBlank()) { Spacer(Modifier.width(2.dp)); Text(unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(bottom = 3.dp)) }
            }
            Text(sub, style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.outline, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    val dn = fmtRate(s.downSpeed); val up = fmtRate(s.upSpeed)
    val c = s.cumulative
    val ratio = if (c.downloaded > 0) "%.2f".format(c.uploaded.toDouble() / c.downloaded) else "—"
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s), maxItemsInEachRow = 3) {
        val m = Modifier.weight(1f).widthIn(min = 96.dp)
        Tile(m, YIcons.ArrowDown, tr(R.string.t_scarico_3cb5), dn.substringBeforeLast(' '), dn.substringAfterLast(' '), "${fmtBytes(s.current.downloaded)} in sessione", toneColor(Tone.Accent))
        Tile(m, YIcons.ArrowUp, tr(R.string.t_invio_ea4a), up.substringBeforeLast(' '), up.substringAfterLast(' '), "${fmtBytes(s.current.uploaded)} in sessione", MaterialTheme.colorScheme.outline)
        Tile(m, YIcons.Gauge, tr(R.string.t_rapporto_33fe), ratio, "", "dall'installazione", MaterialTheme.colorScheme.outline)
    }
}

/** Statistiche e impostazioni del server Transmission. Si inviano solo i valori modificati, dopo il tasto Salva. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransmissionServerScreen(client: TransmissionClient, profile: Profile, presets: MutableState<List<String>>, snack: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var prefs by remember { mutableStateOf<ServerPrefs?>(null) }
    var stats by remember { mutableStateOf<SessionStats?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var confirmDirs by remember { mutableStateOf(false) }
    var newDir by remember { mutableStateOf("") }
    val edits = remember { mutableStateMapOf<String, Any>() }
    val texts = remember { mutableStateMapOf<String, String>() }
    val invalid = remember { mutableStateListOf<String>() }

    LaunchedEffect(client, tick) {
        try { withContext(Dispatchers.IO) { client.serverPrefs() to client.stats() }.let { prefs = it.first; stats = it.second }; err = null }
        catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
    }
    val p = prefs
    fun setE(k: String, v: Any) {
        val o = p?.raw?.opt(k)
        if (o == v || (o is Number && v is Number && o.toDouble() == v.toDouble())) edits.remove(k) else edits[k] = v
    }
    fun bool(k: String) = (edits[k] as? Boolean) ?: p?.bool(k) ?: false
    fun str(k: String) = (edits[k] as? String) ?: p?.str(k).orEmpty()
    fun save() {
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { client.setServerPrefs(edits.toMap()) }
                snack(tr(R.string.t_impostazioni_salvate_36f5)); edits.clear(); texts.clear(); invalid.clear(); tick++
            } catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
            saving = false
        }
    }
    @Composable fun Num(label: String, key: String, unit: String?, decimal: Boolean = false, enabled: Boolean = true) {
        val orig = if (decimal) "%s".format(p?.dbl(key)?.let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }) else p?.int(key).toString()
        NumField(label, texts[key] ?: orig, unit, key !in invalid, { t ->
            texts[key] = t
            val v: Number? = if (decimal) t.toDoubleOrNull()?.takeIf { it >= 0 } else t.toIntOrNull()?.takeIf { it >= 0 }
            if (v == null) { if (key !in invalid) invalid.add(key) } else { invalid.remove(key); setE(key, v) }
        }, enabled, decimal)
    }
    @Composable fun Toggle(title: String, key: String, supporting: String? = null) =
        SwitchRow(title, bool(key), { setE(key, it) }, supporting = supporting)

    if (confirmDirs) AppDialog(tr(R.string.t_cambiare_le_cartelle_del_server_bff0), { confirmDirs = false }, tr(R.string.s_salva), onConfirm = { confirmDirs = false; save() }, icon = YIcons.Folder) {
        Text(stringResource(R.string.s_i_nuovi_torrent_useranno_le_nuove_cart),
            style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.s_cambiare_la_cartella_dei_file_incomple), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    FullScreenDialog(tr(R.string.t_server_transmission_3b8d), onDismiss, subtitle = p?.str("version")?.let { "Versione $it" }, actions = {
        IconAction(YIcons.Refresh, tr(R.string.t_aggiorna_48b8), { tick++ })
    }, bottomBar = {
        if (edits.isNotEmpty()) ActionBar {
            TextButton(onClick = { edits.clear(); texts.clear(); invalid.clear() }) { Text(stringResource(R.string.s_annulla_modifiche)) }
            Button(enabled = !saving && invalid.isEmpty(), onClick = {
                if ("download-dir" in edits || "incomplete-dir" in edits || "incomplete-dir-enabled" in edits) confirmDirs = true else save()
            }) { Text(if (saving) tr(R.string.t_salvo_7f73) else "Salva (${edits.size})") }
        }
    }) { pad ->
        if (p == null) { if (err != null) UnreachableState(err!!, { tick++ }) else LoadingBox(); return@FullScreenDialog }
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(Space.screen), verticalArrangement = Arrangement.spacedBy(Space.s)) {
            err?.let { item { ErrorBanner(it, { tick++ }) } }
            stats?.let { s ->
                item { OnlineCard(p.str("version"), s) }
                item { Kpis(s) }
                item { TransferBlock(tr(R.string.t_questa_sessione_c207), s.current, false) }
                item { TransferBlock(tr(R.string.t_totali_dall_installazione_67a8), s.cumulative, true) }
            }
            item {
                Callout(stringResource(R.string.s_se_transmission_gira_in_un_container_d),
                    Tone.Neutral, YIcons.Info)
            }
            item {
                SectionHeader(stringResource(R.string.s_velocit), YIcons.Gauge)
                Panel {
                    Toggle(tr(R.string.t_limita_il_download_8032), "speed-limit-down-enabled"); Num(tr(R.string.t_limite_download_844d), "speed-limit-down", "KB/s", enabled = bool("speed-limit-down-enabled"))
                    Toggle(tr(R.string.t_limita_l_upload_5af6), "speed-limit-up-enabled"); Num(tr(R.string.t_limite_upload_36d6), "speed-limit-up", "KB/s", enabled = bool("speed-limit-up-enabled"))
                    HorizontalDivider(Modifier.padding(vertical = Space.s), color = MaterialTheme.colorScheme.outlineVariant)
                    Toggle(tr(R.string.t_modalit_lenta_attiva_a709), "alt-speed-enabled", tr(R.string.t_usa_i_limiti_qui_sotto_al_posto_di_976b))
                    Num(tr(R.string.t_download_in_modalit_lenta_573f), "alt-speed-down", "KB/s"); Num(tr(R.string.t_upload_in_modalit_lenta_4a52), "alt-speed-up", "KB/s")
                }
            }
            item {
                SectionHeader(stringResource(R.string.s_cartelle), YIcons.Folder)
                Panel {
                    OutlinedTextField(str("download-dir"), { setE("download-dir", it) }, label = { Text(stringResource(R.string.s_cartella_di_download_predefinita)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.mono())
                    Toggle(tr(R.string.t_usa_una_cartella_per_i_file_incomp_c095), "incomplete-dir-enabled")
                    OutlinedTextField(str("incomplete-dir"), { setE("incomplete-dir", it) }, label = { Text(stringResource(R.string.s_cartella_dei_file_incompleti)) }, singleLine = true,
                        enabled = bool("incomplete-dir-enabled"), modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyMedium.mono())
                }
            }
            item {
                SectionHeader(stringResource(R.string.s_cartelle_preferite), YIcons.Folder)
                Panel {
                    Text(stringResource(R.string.s_le_trovi_quando_aggiungi_o_sposti_un_t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    presets.value.forEach { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(YIcons.Folder, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(Space.s))
                            Text(d, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.mono())
                            IconAction(YIcons.Delete, tr(R.string.n_rimuovi_d, d), { presets.value = presets.value - d; DirPresets.save(ctx, profile.id, presets.value) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        OutlinedTextField(newDir, { newDir = it }, label = { Text(stringResource(R.string.s_nuova_cartella)) }, singleLine = true, modifier = Modifier.weight(1f))
                        FilledTonalButton(enabled = newDir.isNotBlank(), onClick = {
                            presets.value = (presets.value + newDir.trim()).distinct(); DirPresets.save(ctx, profile.id, presets.value); newDir = ""
                        }) { Text(stringResource(R.string.s_aggiungi)) }
                    }
                }
            }
            item {
                SectionHeader(stringResource(R.string.s_coda_e_condivisione), YIcons.List)
                Panel {
                    Toggle(tr(R.string.t_limita_i_download_contemporanei_9ebe), "download-queue-enabled"); Num(tr(R.string.t_download_contemporanei_9658), "download-queue-size", null, enabled = bool("download-queue-enabled"))
                    Toggle(tr(R.string.t_limita_i_seed_contemporanei_e97e), "seed-queue-enabled"); Num(tr(R.string.t_seed_contemporanei_3735), "seed-queue-size", null, enabled = bool("seed-queue-enabled"))
                    Toggle(tr(R.string.t_ferma_il_seed_al_raggiungere_il_ra_4eac), "seedRatioLimited"); Num(tr(R.string.t_rapporto_di_condivisione_5f21), "seedRatioLimit", null, decimal = true, enabled = bool("seedRatioLimited"))
                    Toggle(tr(R.string.t_ferma_il_seed_dopo_inattivit_9183), "idle-seeding-limit-enabled"); Num(tr(R.string.t_inattivit_massima_914e), "idle-seeding-limit", "min", enabled = bool("idle-seeding-limit-enabled"))
                }
            }
            item {
                SectionHeader(stringResource(R.string.s_rete), YIcons.Server)
                Panel {
                    Num(tr(R.string.t_peer_totali_0e21), "peer-limit-global", null); Num(tr(R.string.t_peer_per_torrent_e217), "peer-limit-per-torrent", null)
                    Toggle("DHT", "dht-enabled"); Toggle(tr(R.string.t_scambio_di_peer_pex_a146), "pex-enabled"); Toggle(tr(R.string.t_ricerca_peer_in_rete_locale_lpd_9d79), "lpd-enabled"); Toggle("uTP", "utp-enabled")
                    Text(stringResource(R.string.s_cifratura), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = Space.s))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                        listOf("required" to tr(R.string.t_obbligatoria_5646), "preferred" to tr(R.string.t_preferita_c6c3), "tolerated" to tr(R.string.t_tollerata_0656)).forEach { (v, l) ->
                            PillChip(str("encryption") == v, { setE("encryption", v) }, l)
                        }
                    }
                    Num(tr(R.string.t_cache_del_disco_215c), "cache-size-mb", "MB")
                }
            }
            item {
                SectionHeader(stringResource(R.string.s_comportamento), YIcons.Settings)
                Panel {
                    Toggle(tr(R.string.t_avvia_subito_i_torrent_aggiunti_55bf), "start-added-torrents")
                    Toggle(tr(R.string.t_elimina_i_file_torrent_dopo_l_aggi_8ba9), "trash-original-torrent-files")
                }
                Spacer(Modifier.height(Space.xxl))
            }
        }
    }
}
