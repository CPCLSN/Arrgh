package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.TransmissionClient
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Torrent arrivato da un'altra app (magnet: o file .torrent). Mai aggiunto in automatico: serve la conferma dell'utente. */
class Incoming private constructor(val magnet: String?, val uri: Uri?, val backup: String? = null) {
    val label: String get() = magnet?.let { magnetName(it) ?: tr(R.string.t_magnet_link_bbcb) } ?: tr(R.string.t_file_torrent_139c)

    companion object {
        const val MAX_FILE = 5_000_000
        fun validMagnet(s: String) = s.length <= 8192 && s.startsWith("magnet:?") && (s.contains("xt=urn:btih:") || s.contains("xt=urn:btmh:"))

        /** Nome leggibile dal parametro dn= del magnet. */
        fun magnetName(m: String): String? = m.substringAfter('?').split('&').firstOrNull { it.startsWith("dn=") }
            ?.substring(3)?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.take(120)?.ifBlank { null }

        fun from(i: Intent?): Incoming? {
            if (i == null || i.action != Intent.ACTION_VIEW) return null
            val d = i.data ?: return null
            return when (d.scheme) {
                "magnet" -> d.toString().takeIf { validMagnet(it) }?.let { Incoming(it, null) }
                // backup cifrato (link/QR): non fa nulla da solo, apre la richiesta di password dopo lo sblocco
                "arrgh" -> d.fragment?.takeIf { d.host == "import" && it.startsWith(dev.arrgh.app.data.Backup.PREFIX) && it.length < 200_000 }?.let { Incoming(null, null, it) }
                "content" -> Incoming(null, d) // i file:// non vengono accettati
                else -> null
            }
        }
    }
}

@Composable
fun IncomingDialog(inc: Incoming, vault: Vault, snack: (String) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val profiles = vault.profiles.filter { it.type == ServiceType.TRANSMISSION }
    var sel by remember { mutableStateOf(profiles.firstOrNull()?.id) }
    var paused by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun confirm() {
        val p = profiles.first { it.id == sel }.resolved(vault.tokens)
        busy = true
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) {
                    val c = TransmissionClient(p)
                    if (inc.magnet != null) c.addUrl(inc.magnet, paused) else {
                        val b = ctx.contentResolver.openInputStream(inc.uri!!)!!.use { it.readNBytes(Incoming.MAX_FILE + 1) }
                        require(b.size <= Incoming.MAX_FILE) { tr(R.string.t_file_troppo_grande_max_5_mb_d002) }
                        c.addFile(b, paused)
                    }
                }
                snack(if (r.duplicate) tr(R.string.t_gia_presente_a544, r.name) else "Aggiunto: ${r.name}")
            } catch (e: Exception) { snack(tr(R.string.t_errore_7eae, e.message ?: e.javaClass.simpleName)) }
            onDone()
        }
    }

    AppDialog(tr(R.string.t_aggiungere_questo_torrent_a3df), onDone, if (busy) tr(R.string.t_aggiungo_9fcc) else tr(R.string.s_aggiungi), onConfirm = { confirm() },
        icon = if (inc.magnet != null) YIcons.Magnet else YIcons.File,
        confirmEnabled = !busy && sel != null, dismissEnabled = !busy, dismissOnOutside = !busy) {
        IncomingBody(inc.label, profiles.map { it.id to it.name }, sel, { sel = it }, paused, { paused = it })
    }
}

/** Corpo del dialogo, separato per le anteprime. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IncomingBody(label: String, profiles: List<Pair<String, String>>, sel: String?, onSel: (String) -> Unit,
                          paused: Boolean, onPaused: (Boolean) -> Unit) {
    Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(Space.m))
    Callout(stringResource(R.string.s_arriva_da_unaltra_app_controlla_che_si), Tone.Warn, YIcons.Warning)
    if (profiles.isEmpty()) Callout(stringResource(R.string.s_nessun_servizio_transmission_configura), Tone.Error, YIcons.Error)
    else {
        if (profiles.size > 1) {
            Text(stringResource(R.string.s_destinazione), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                profiles.forEach { (id, name) -> FilterChip(sel == id, { onSel(id) }, label = { Text(name) },
                    leadingIcon = if (sel == id) { { Icon(YIcons.Check, null, Modifier.size(18.dp)) } } else null) }
            }
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(YIcons.Server, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(Space.s))
            Text(tr(R.string.t_verso_7dc5, profiles[0].second), style = MaterialTheme.typography.bodyMedium)
        }
        CheckRow(tr(R.string.t_aggiungi_in_pausa_2aa7), paused, onPaused)
    }
}
