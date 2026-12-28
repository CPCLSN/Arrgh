package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.ArrClient
import dev.arrgh.app.net.DiskInfo
import dev.arrgh.app.net.HealthIssue
import dev.arrgh.app.net.Services
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

internal data class ServiceHealth(val p: Profile, val info: String?, val error: String?, val issues: List<HealthIssue>, val disks: List<DiskInfo>)

private fun check(resolved: Profile, orig: Profile): ServiceHealth = try {
    val info = Services.test(resolved)
    if (resolved.type == ServiceType.SONARR || resolved.type == ServiceType.RADARR) {
        val a = ArrClient(resolved)
        ServiceHealth(orig, info, null, runCatching { a.health() }.getOrDefault(emptyList()), runCatching { a.diskSpace() }.getOrDefault(emptyList()))
    } else ServiceHealth(orig, info, null, emptyList(), emptyList())
} catch (e: Exception) { ServiceHealth(orig, null, dev.arrgh.app.net.describeError(e), emptyList(), emptyList()) }

/** Controllo dello stato: raggiungibilita', versione, avvisi di salute e spazio disco di ogni servizio configurato. */
@Composable
fun ServiceHealthDialog(vault: Vault, onDismiss: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<ServiceHealth>?>(null) }
    LaunchedEffect(tick) {
        results = null
        results = withContext(Dispatchers.IO) {
            coroutineScope { vault.profiles.map { p -> async { check(p.resolved(vault.tokens), p) } }.awaitAll() }
        }
    }
    FullScreenDialog(tr(R.string.t_stato_dei_servizi_e5d4), onDismiss, actions = { IconAction(YIcons.Refresh, tr(R.string.t_ricontrolla_00b9), { tick++ }) }) { pad ->
        val r = results
        if (r == null) { Box(Modifier.padding(pad).fillMaxSize()) { LoadingBox() }; return@FullScreenDialog }
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screen).padding(bottom = Space.xl),
            verticalArrangement = Arrangement.spacedBy(Space.s)) { r.forEach { HealthCard(it) } }
    }
}

@Composable
private fun HealthCard(h: ServiceHealth) {
    Panel {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Text(h.p.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (h.error != null) StatusChip(stringResource(R.string.s_non_raggiungibile), Tone.Error, YIcons.Error)
            else if (h.issues.any { it.type == "error" }) StatusChip(stringResource(R.string.s_problemi), Tone.Error, YIcons.Error)
            else if (h.issues.any { it.type == "warning" }) StatusChip(stringResource(R.string.s_avvisi), Tone.Warn, YIcons.Warning)
            else StatusChip(stringResource(R.string.s_in_ordine), Tone.Ok, YIcons.CheckCircle)
        }
        Text(h.info ?: h.p.type.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        h.error?.let { Callout(it, Tone.Error, YIcons.Error) }
        h.issues.forEach { i ->
            Callout(i.message, if (i.type == "error") Tone.Error else if (i.type == "warning") Tone.Warn else Tone.Accent,
                if (i.type == "error") YIcons.Error else if (i.type == "warning") YIcons.Warning else YIcons.Info)
        }
        h.disks.filter { it.total > 0 }.forEach { d ->
            val used = ((d.total - d.free).coerceAtLeast(0)).toFloat() / d.total
            Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(d.label.ifBlank { d.path }, style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { used }, modifier = Modifier.fillMaxWidth().height(6.dp))
                Text(tr(R.string.t_liberi_su_84d4, fmtBytes(d.free), fmtBytes(d.total)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
