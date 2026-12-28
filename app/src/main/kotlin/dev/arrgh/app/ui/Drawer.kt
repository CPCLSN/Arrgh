package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.arrgh.app.data.Profile
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.net.DlState
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.Radii
import dev.arrgh.app.ui.theme.Space

/** Destinazione di una voce del registro di bordo. */
internal enum class Dest { DOWNLOAD_ATTIVITA, DOWNLOAD_TRANSMISSION, FILM, SERIE, RICHIESTE, RELEASE, PLEX, SETTINGS }

private val GROUPS = listOf(
    tr(R.string.b_scaricano) to setOf(ServiceType.TRANSMISSION, ServiceType.QBITTORRENT, ServiceType.DELUGE, ServiceType.SABNZBD, ServiceType.NZBGET),
    tr(R.string.y_organizzano) to setOf(ServiceType.SONARR, ServiceType.RADARR),
    tr(R.string.y_trovano) to setOf(ServiceType.PROWLARR, ServiceType.SEERR, ServiceType.TAUTULLI),
)

internal fun destOf(p: Profile) = when (p.type) {
    ServiceType.TRANSMISSION -> Dest.DOWNLOAD_TRANSMISSION
    ServiceType.QBITTORRENT, ServiceType.DELUGE, ServiceType.SABNZBD, ServiceType.NZBGET -> Dest.DOWNLOAD_ATTIVITA
    ServiceType.SONARR -> Dest.SERIE; ServiceType.RADARR -> Dest.FILM
    ServiceType.PROWLARR -> Dest.RELEASE; ServiceType.SEERR -> Dest.RICHIESTE; ServiceType.TAUTULLI -> Dest.PLEX
}

/** Conteggio informativo accanto allo stato: download attivi, in coda o in errore del client. */
internal fun clientCount(items: List<dev.arrgh.app.net.DlItem>, name: String): String? {
    val mine = items.filter { it.source == name }
    val err = mine.count { it.state == DlState.ERROR }; val act = mine.count { it.state == DlState.DOWNLOADING }; val q = mine.count { it.state == DlState.QUEUED }
    return when {
        err > 0 -> if (err == 1) tr(R.string.n_errore_1) else tr(R.string.n_errori, err)
        act > 0 -> if (act == 1) tr(R.string.n_attivo_1) else tr(R.string.n_attivi, act)
        q > 0 -> tr(R.string.n_in_coda_q, q)
        else -> null
    }
}

/** Bordo tratteggiato (voce tr(R.string.t_aggiungi_servizio_a527)). */
private fun Modifier.dashed(color: androidx.compose.ui.graphics.Color, radius: androidx.compose.ui.unit.Dp) = drawBehind {
    drawRoundRect(color, cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
}

/**
 * Registro di bordo: le istanze configurate per gruppo, con sigla colorata, conteggio e salute. Una voce apre la pagina di
 * quel servizio; lo stato (se c'e' un errore) si tocca per leggere il perche' e riprovare subito.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun BoardLog(profiles: List<Profile>, hub: Hub, lockOn: Boolean, onGo: (Dest) -> Unit, onWake: (Profile) -> Unit, onAdd: () -> Unit) {
    val st = ArrghTheme.status
    var explain by remember { mutableStateOf<Profile?>(null) }
    explain?.let { p -> ServiceProblemDialog(p, hub, onDismiss = { explain = null }, onOpen = { onGo(destOf(p)) }) }
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = Space.m).padding(top = Space.l, bottom = Space.l)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, bottom = Space.s)) {
            AppMark(Modifier.size(44.dp)); Spacer(Modifier.width(Space.m))
            Column {
                Text(stringResource(R.string.s_arrgh), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.s_remains_gloriously_homemade), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.outline)
            }
        }
        GROUPS.forEach { (title, types) ->
            val list = profiles.filter { it.type in types }
            if (list.isNotEmpty()) {
                Text(title.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold), color = MaterialTheme.colorScheme.outline,
                    letterSpacing = TextUnit(1.4f, TextUnitType.Sp), modifier = Modifier.padding(top = Space.m, bottom = Space.xs, start = 12.dp).semantics { heading() })
                list.forEach { p ->
                    val count = if (p.type.isDownloadClient) clientCount(hub.items, p.name) else null
                    val openPrefs = LocalOpenServiceSettings.current
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(Radii.full).combinedClickable(role = Role.Button, onClickLabel = tr(R.string.t_apri_729b, p.name),
                        onLongClickLabel = if (hasServiceSettings(p)) tr(R.string.n_preferenze_di, p.name) else null,
                        onLongClick = if (hasServiceSettings(p) && openPrefs != null) ({ openPrefs(p) }) else null) { onGo(destOf(p)) }
                        .padding(start = 10.dp, end = Space.xxs), verticalAlignment = Alignment.CenterVertically) {
                        TypeBadge(p.type)
                        Spacer(Modifier.width(Space.m))
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.type.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.outline, maxLines = 1)
                        }
                        if (!p.mac.isNullOrBlank()) IconAction(YIcons.Power, tr(R.string.n_sveglia, p.name), { onWake(p) }, tint = st.brandInk)
                        HealthMark(p, hub, count) { explain = p }
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.s))
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium).dashed(lineColor(4f), 18.dp)
            .clickable(role = Role.Button, onClick = onAdd).padding(horizontal = 10.dp, vertical = Space.s), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                Icon(YIcons.Add, null, Modifier.size(18.dp), tint = st.brandInk) }
            Spacer(Modifier.width(Space.m))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.s_aggiungi_servizio), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.s_sonarr_radarr_client_di_download_prowl), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.outline)
            }
        }
        // Impostazioni come una voce normale del registro (prima era un quadratino isolato accanto al riquadro privacy)
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { onGo(Dest.SETTINGS) }.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp), Alignment.Center) { Icon(YIcons.Settings, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.width(Space.m))
            Text(stringResource(R.string.s_impostazioni), style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.weight(1f, fill = false).heightIn(min = Space.l))
        // la promessa di privacy in piedipagina: una riga sobria, non un riquadro che compete con i servizi
        Row(Modifier.padding(horizontal = 10.dp, vertical = Space.s).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
            Icon(YIcons.Lock, null, Modifier.size(14.dp).padding(top = 1.dp), tint = if (lockOn) st.ok else st.warn); Spacer(Modifier.width(Space.s))
            Text(if (lockOn) tr(R.string.t_tutto_resta_su_questo_telefono_blo_e566) else tr(R.string.t_tutto_resta_su_questo_telefono_blo_72d2),
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.outline)
        }
    }
}
