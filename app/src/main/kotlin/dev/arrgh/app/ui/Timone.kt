package dev.arrgh.app.ui

import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.arrgh.app.net.SpeedLimits
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.ArrghTheme
import dev.arrgh.app.ui.theme.Space
import dev.arrgh.app.ui.theme.numeric
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Limite di scarico piu' basso tra i client che ne hanno uno (per "max 5 MB/s" sotto la cifra), 0 = nessuno. */
internal fun tightestDown(limits: Collection<SpeedLimits>): Long = limits.map { it.down }.filter { it > 0 }.minOrNull() ?: 0L

/**
 * Il Timone: pillola fissa in alto con la banda in tempo reale (come nel mockup A: menu, freccia su velo d'oro, cifra grande con
 * unita' d'oro e tag LIMITE, invio in verde, mini grafico a barre, conteggi a destra). Tocco = pannello dei limiti,
 * hamburger = registro di bordo. Con font molto grandi il grafico e poi i conteggi lasciano spazio alla cifra.
 */
@Composable
fun Timone(hub: Hub, onMenu: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val st = ArrghTheme.status
    // in primo piano la direzione che conta adesso: se non scarica nulla ma condivide, il numero grande e' l'invio
    val upFirst = hub.down == 0L && hub.up > 0L
    val (num, unit) = rateParts(if (upFirst) hub.up else hub.down)
    val dirColor = if (upFirst) st.ok else ArrghTheme.tintInk
    val maxDown = tightestDown(hub.limits.values)
    val desc = tr(R.string.n_banda_desc, rateShort(hub.down), rateShort(hub.up), if (hub.limited) ", " + tr(R.string.y_limite_attivo) + (if (maxDown > 0) " (" + tr(R.string.y_massimo, rateShort(maxDown)) + ")" else "") else "", hub.active, hub.seeding)
    val scale = LocalDensity.current.fontScale
    // vetro scuro con una velatura della tinta da sinistra: la pillola "prende" il colore della sezione
    val tint = ArrghTheme.tint
    val pillBg = if (st.dark) Brush.horizontalGradient(listOf(lerp(MaterialTheme.colorScheme.surfaceContainerHigh, tint, 0.16f), MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)))
        else Brush.horizontalGradient(listOf(lerp(MaterialTheme.colorScheme.surfaceContainerLowest, tint, 0.14f), MaterialTheme.colorScheme.surfaceContainerLowest))
    val shape = CircleShape
    Row(modifier.fillMaxWidth().padding(horizontal = Space.screen).padding(top = 6.dp, bottom = Space.s)
        .heightIn(min = 64.dp).clip(shape).background(pillBg).border(1.dp, Brush.horizontalGradient(listOf(tint.copy(alpha = 0.55f), tint.copy(alpha = 0.08f))), shape)
        .padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(YIcons.Menu, tr(R.string.t_apri_il_registro_di_bordo_4b92), onMenu)
        Row(Modifier.weight(1f).heightIn(min = 56.dp).clip(shape).clickable(role = Role.Button, onClickLabel = tr(R.string.t_apri_i_limiti_di_velocit_387f), onClick = onOpen)
            .semantics(mergeDescendants = true) { contentDescription = desc }.padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(30.dp).clip(CircleShape).background((if (upFirst) st.ok else ArrghTheme.tint).copy(alpha = if (st.dark) 0.16f else 0.30f)), Alignment.Center) {
                Icon(if (upFirst) YIcons.ArrowUp else YIcons.ArrowDown, null, Modifier.size(18.dp), tint = dirColor)
            }
            Spacer(Modifier.width(Space.s))
            val big = scale >= 1.3f
            val tag = @Composable { m: Modifier ->
                // il limite e' uno stato normale, non un allarme: etichetta a filo, non un blocco pieno d'oro
                Text(stringResource(R.string.s_limite), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                    modifier = m.border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.extraSmall).padding(horizontal = 5.dp, vertical = 1.dp))
            }
            Column(if (big) Modifier.weight(1f) else Modifier) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(num, fontSize = 27.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp,
                        style = MaterialTheme.typography.titleLarge.numeric(), maxLines = 1)
                    Spacer(Modifier.width(3.dp))
                    Text(unit, style = MaterialTheme.typography.labelMedium, color = dirColor, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp))
                    if (hub.limited && !big) { Spacer(Modifier.width(6.dp)); tag(Modifier.align(Alignment.CenterVertically)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (upFirst) "↓ ${rateShort(hub.down)}" else "↑ ${rateShort(hub.up)}", style = MaterialTheme.typography.labelSmall.numeric(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    if (hub.limited && big) Text(stringResource(R.string.s_limite_a444), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            if (!big) {
                // il grafico prende lo spazio che resta; se e' troppo stretto (schermi da 360dp con LIMITE) non si disegna
                BoxWithConstraints(Modifier.weight(1f).padding(horizontal = Space.s), contentAlignment = Alignment.Center) {
                    if (maxWidth >= 28.dp) MiniBars(hub.history.map { if (upFirst) it.second else it.first }, if (upFirst) st.ok else ArrghTheme.tintInk, Modifier.fillMaxWidth().height(26.dp))
                }
            } else Spacer(Modifier.width(Space.s))
            if (scale < 1.4f) Column(horizontalAlignment = Alignment.End) {
                Text(if (hub.active == 0 && hub.loaded) tr(R.string.t_tutto_scaricato_7fad) else tr(R.string.n_x_in_arrivo, hub.active), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(tr(R.string.t_in_seed_854e, hub.seeding), style = MaterialTheme.typography.labelSmall, color = st.ok, maxLines = 1)
            }
        }
    }
}

/** Mini grafico a barre degli ultimi campioni: barre sottili con sfumatura verso il basso, le piu' recenti a destra. */
@Composable
private fun MiniBars(values: List<Long>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val bw = 3.dp.toPx(); val gap = 2.dp.toPx()
        val n = ((size.width + gap) / (bw + gap)).toInt().coerceIn(1, 30)
        val v = values.takeLast(n)
        val max = (v.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val x0 = size.width - n * (bw + gap) + gap
        for (i in 0 until n) {
            val idx = i - (n - v.size)
            val h = if (idx < 0) 2.dp.toPx() else (v[idx] / max * size.height).coerceAtLeast(2.dp.toPx())
            val top = size.height - h
            drawRoundRect(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.25f)), startY = top, endY = size.height),
                Offset(x0 + i * (bw + gap), top), Size(bw, h), CornerRadius(bw / 2), alpha = if (idx < 0) 0.3f else 1f)
        }
    }
}

private val DOWN_STEPS = listOf(512L * 1024, 1L shl 20, 2L shl 20, 5L shl 20, 10L shl 20, 20L shl 20, 50L shl 20, 0L)
private val UP_STEPS = listOf(64L * 1024, 128L * 1024, 256L * 1024, 512L * 1024, 1L shl 20, 2L shl 20, 5L shl 20, 0L)
private fun limitParts(b: Long) = if (b <= 0) tr(R.string.b_libero) to "" else rateParts(b).let { it.first.removeSuffix(",0") to it.second }
private fun nearest(steps: List<Long>, v: Long): Int = if (v <= 0) steps.lastIndex else steps.dropLast(1).indices.minByOrNull { kotlin.math.abs(steps[it] - v) } ?: steps.lastIndex

/** Pannello dei limiti in un foglio dal basso. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedSheet(hub: Hub, snack: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        SpeedPanel(hub, snack, onDismiss)
    }
}

/** Contenuto del pannello dei limiti: scelta del client, scarico e invio con slider e preset, modalita' lenta, pausa/ripresa di tutto. */
@Composable
fun SpeedPanel(hub: Hub, snack: (String) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val st = ArrghTheme.status
    var sel by remember { mutableStateOf(hub.clients.firstOrNull()?.id) }
    val lim: SpeedLimits? = sel?.let { hub.limits[it] }
    LaunchedEffect(sel) { if (sel != null && lim == null) hub.refreshLimits() }
    fun act(ok: String?, block: () -> Unit) = scope.launch {
        try { withContext(Dispatchers.IO) { block() }; hub.refreshLimits(); ok?.let(snack) } catch (e: Exception) { snack(tr(R.string.t_errore_7eae, dev.arrgh.app.net.describeError(e))) }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.s_limiti_di_velocit), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Text(tr(R.string.t_ora_6501, rateShort(hub.down), rateShort(hub.up)), style = MaterialTheme.typography.bodySmall.numeric(), color = MaterialTheme.colorScheme.outline)
            }
            OutlinedIconButton(onClick = onClose, modifier = Modifier.size(Space.touch), border = BorderStroke(1.dp, lineColor(2.4f))) { Icon(YIcons.Close, tr(R.string.s_chiudi), Modifier.size(18.dp)) }
        }
        if (hub.clients.isEmpty()) { Text(stringResource(R.string.s_nessun_client_di_download_configurato)); return@Column }
        // a quale client si applicano i limiti: riquadri con nome e tipo (selezione oro); con un solo client basta il nome
        if (hub.clients.size == 1) hub.clients[0].let { p -> Text("${p.name} · ${p.type.label}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            hub.clients.forEach { p ->
                val on = sel == p.id
                val l = hub.limits[p.id]
                Column(Modifier.weight(1f).heightIn(min = Space.touch).clip(MaterialTheme.shapes.small)
                    .background(if (on) st.brand.copy(alpha = if (st.dark) 0.14f else 0.28f) else Color.Transparent)
                    .border(1.dp, if (on) st.brand else lineColor(2.4f), MaterialTheme.shapes.small)
                    .selectable(on, role = Role.Tab, onClick = { sel = p.id }).padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
                    Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (l?.upSupported == false) "${typeShort(p.type)} · solo ↓" else p.type.label, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (lim == null) { LinearProgressIndicator(Modifier.fillMaxWidth()) } else {
            LimitBlock("SCARICO", YIcons.ArrowDown, st.brandInk, st.brand, st.onBrand, lim.down, DOWN_STEPS) { v -> act(null) { hub.handles[sel]!!.setLimits(v, null) } }
            if (lim.upSupported) LimitBlock("INVIO", YIcons.ArrowUp, st.ok, st.ok, if (st.dark) Color(0xFF03210F) else Color.White, lim.up, UP_STEPS) { v -> act(null) { hub.handles[sel]!!.setLimits(null, v) } }
            lim.slow?.let { on ->
                HorizontalDivider(color = lineColor(1.4f))
                Row(Modifier.fillMaxWidth().heightIn(min = Space.touch).clip(MaterialTheme.shapes.small)
                    .toggleable(on, role = Role.Switch, onValueChange = { v -> act(if (v) tr(R.string.t_modalit_lenta_attiva_a709) else tr(R.string.t_modalit_lenta_spenta_0f05)) { hub.handles[sel]!!.setSlow(v) } }),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                        Icon(YIcons.Gauge, null, Modifier.size(20.dp), tint = st.brandInk) }
                    Spacer(Modifier.width(Space.m))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.s_modalit_lenta), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.s_usa_i_limiti_alternativi_del_client_se),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    }
                    Spacer(Modifier.width(Space.m))
                    Switch(on, onCheckedChange = null)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            @Composable fun big(icon: ImageVector, tint: Color, label: String, ok: String, block: () -> Unit, m: Modifier) =
                FilledTonalButton(onClick = { act(ok, block) }, modifier = m.heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.onSurface)) {
                    Icon(icon, null, Modifier.size(18.dp), tint = tint); Spacer(Modifier.width(6.dp)); Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            big(YIcons.Pause, st.brandInk, tr(R.string.t_pausa_tutto_d57d), tr(R.string.t_tutto_in_pausa_8135), { hub.handles.values.forEach { runCatching { it.pauseAll() } } }, Modifier.weight(1f))
            big(YIcons.Play, st.ok, tr(R.string.t_riprendi_tutto_9c6a), tr(R.string.t_tutto_ripreso_283a), { hub.handles.values.forEach { runCatching { it.resumeAll() } } }, Modifier.weight(1f))
        }
    }
}

/** Un limite: etichetta spaziata con freccia, cifra grande, slider a gradini e preset a riquadri (selezione piena nel colore del verso). */
@Composable
private fun LimitBlock(title: String, icon: ImageVector, ink: Color, fill: Color, onFill: Color, current: Long, steps: List<Long>, onApply: (Long) -> Unit) {
    var idx by remember(current) { mutableFloatStateOf(nearest(steps, current).toFloat()) }
    val v = steps[idx.toInt().coerceIn(0, steps.lastIndex)]
    val (n, u) = limitParts(v)
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Row(Modifier.weight(1f).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(18.dp), tint = ink); Spacer(Modifier.width(Space.s))
                Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.3.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // senza limite non c'e' una cifra da leggere: testo normale, non un titolo enorme
            if (u.isEmpty()) Text(stringResource(R.string.s_nessun_limite), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp))
            else Text(n, fontSize = 34.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp, style = MaterialTheme.typography.headlineMedium.numeric(), maxLines = 1)
            if (u.isNotEmpty()) Text(" $u", style = MaterialTheme.typography.labelLarge, color = ink, modifier = Modifier.padding(bottom = 6.dp))
        }
        Slider(idx, { idx = it }, valueRange = 0f..steps.lastIndex.toFloat(), steps = steps.size - 2, onValueChangeFinished = { onApply(steps[idx.toInt().coerceIn(0, steps.lastIndex)]) },
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.onSurface, activeTrackColor = fill, inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                activeTickColor = onFill.copy(alpha = 0.5f), inactiveTickColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.semantics { contentDescription = "$title: $n $u" })
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 3, 4, 5, steps.lastIndex).distinct().forEach { i ->
                val (pn, pu) = limitParts(steps[i])
                val on = idx.toInt() == i
                Box(Modifier.weight(1f).heightIn(min = Space.touch).clip(MaterialTheme.shapes.small)
                    .background(if (on) fill else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .selectable(on, role = Role.RadioButton, onClick = { idx = i.toFloat(); onApply(steps[i]) })
                    .semantics { contentDescription = "$title: ${if (pu.isEmpty()) pn else "$pn $pu"}" }, Alignment.Center) {
                    Text(if (pu.isEmpty()) pn else "$pn ${pu.removeSuffix("/s")}", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (on) onFill else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 2.dp))
                }
            }
        }
    }
}
