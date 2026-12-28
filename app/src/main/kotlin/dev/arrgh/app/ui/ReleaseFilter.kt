package dev.arrgh.app.ui

import androidx.annotation.StringRes
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.arrgh.app.net.Release
import dev.arrgh.app.ui.components.PillChip
import dev.arrgh.app.ui.components.YIcons
import dev.arrgh.app.ui.theme.Space

enum class ReleaseSort(@StringRes private val res: Int) {
    Seeders(R.string.t_seeder_db34), Size(R.string.t_dimensione_cc3b), Age(R.string.t_piu_recenti_35e2), Score(R.string.t_punteggio_custom_format_6caa)
;
    val label: String get() = tr(res)}

/** Filtri e ordinamento della lista release. Le scartate vanno sempre in fondo. */
data class ReleaseView(
    val onlyApproved: Boolean = false, val protocol: String? = null, val quality: String? = null,
    val language: String? = null, val indexer: String? = null, val sort: ReleaseSort = ReleaseSort.Seeders,
) {
    val active get() = onlyApproved || protocol != null || quality != null || language != null || indexer != null
}

fun applyReleaseView(l: List<Release>, v: ReleaseView): List<Release> {
    val sel = l.filter {
        (!v.onlyApproved || !it.rejected) && (v.protocol == null || it.protocol == v.protocol) && (v.quality == null || it.quality == v.quality) &&
            (v.language == null || v.language in it.languages) && (v.indexer == null || it.indexer == v.indexer)
    }
    val by: Comparator<Release> = when (v.sort) {
        ReleaseSort.Seeders -> compareByDescending<Release> { it.seeders }.thenBy { it.ageDays }
        ReleaseSort.Size -> compareByDescending { it.size }
        ReleaseSort.Age -> compareBy { it.ageDays }
        ReleaseSort.Score -> compareByDescending<Release> { it.score }.thenByDescending { it.seeders }
    }
    return sel.sortedWith(compareBy<Release> { it.rejected }.then(by))
}

/** Valori distinti disponibili per ogni filtro, ricavati dalla lista caricata (nessuna opzione che non darebbe risultati). */
data class ReleaseOptions(val protocols: List<String>, val qualities: List<String>, val languages: List<String>, val indexers: List<String>)

fun releaseOptions(l: List<Release>) = ReleaseOptions(
    l.map { it.protocol }.filter { it.isNotBlank() }.distinct().sorted(),
    l.map { it.quality }.filter { it.isNotBlank() }.distinct().sorted(),
    l.flatMap { it.languages }.distinct().sorted(),
    l.map { it.indexer }.filter { it.isNotBlank() }.distinct().sorted())

@Composable
private fun MenuChip(label: String, selected: String?, options: List<String>, onSelect: (String?) -> Unit, allLabel: String = tr(R.string.t_tutti_096c)) {
    var open by remember { mutableStateOf(false) }
    PillChip(selected != null, { open = true }, if (selected != null) "$label: $selected" else label, leading = if (selected != null) YIcons.Check else null)
    DropdownMenu(open, { open = false }) {
        DropdownMenuItem(text = { Text(allLabel) }, onClick = { onSelect(null); open = false })
        options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { onSelect(o); open = false }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReleaseFilterBar(all: List<Release>, v: ReleaseView, onView: (ReleaseView) -> Unit) {
    val o = remember(all) { releaseOptions(all) }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.screen, vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        PillChip(v.onlyApproved, { onView(v.copy(onlyApproved = !v.onlyApproved)) }, tr(R.string.t_solo_non_scartate_8652), count = all.count { !it.rejected },
            leading = if (v.onlyApproved) YIcons.Check else null)
        if (o.protocols.size > 1) MenuChip(tr(R.string.t_protocollo_386b), v.protocol, o.protocols, { onView(v.copy(protocol = it)) })
        if (o.qualities.size > 1) MenuChip(tr(R.string.x_qualita), v.quality, o.qualities, { onView(v.copy(quality = it)) })
        if (o.languages.size > 1) MenuChip(tr(R.string.t_lingua_f12b), v.language, o.languages, { onView(v.copy(language = it)) })
        if (o.indexers.size > 1) MenuChip("Indexer", v.indexer, o.indexers, { onView(v.copy(indexer = it)) })
        var sortOpen by remember { mutableStateOf(false) }
        PillChip(false, { sortOpen = true }, tr(R.string.n_ordina, v.sort.label), leading = YIcons.List)
        DropdownMenu(sortOpen, { sortOpen = false }) {
            ReleaseSort.entries.forEach { s -> DropdownMenuItem(text = { Text(s.label) }, onClick = { onView(v.copy(sort = s)); sortOpen = false }) }
        }
        if (v.active) PillChip(false, { onView(ReleaseView(sort = v.sort)) }, tr(R.string.t_azzera_filtri_6958), leading = YIcons.Close)
    }
}
