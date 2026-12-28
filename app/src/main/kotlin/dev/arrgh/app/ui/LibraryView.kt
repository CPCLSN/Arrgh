package dev.arrgh.app.ui

import androidx.annotation.StringRes
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.arrgh.app.net.Movie
import dev.arrgh.app.net.Series
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.Space

enum class MovieSort(@StringRes private val res: Int) { Title(R.string.t_titolo_5960), Added(R.string.t_aggiunti_di_recente_c77b), Year(R.string.t_anno_nuovi_prima_9f7c), Size(R.string.t_dimensione_cc3b) ; val label: String get() = tr(res)}
enum class SeriesSort(@StringRes private val res: Int) { Title(R.string.t_titolo_5960), Added(R.string.t_aggiunte_di_recente_c83e), Year(R.string.t_anno_nuove_prima_0884), Size(R.string.t_dimensione_cc3b), Missing(R.string.t_episodi_mancanti_d39d) ; val label: String get() = tr(res)}

fun sortMovies(l: List<Movie>, s: MovieSort): List<Movie> = when (s) {
    MovieSort.Title -> l.sortedBy { it.title.lowercase() }
    MovieSort.Added -> l.sortedWith(compareByDescending<Movie> { addedOf(it.raw) }.thenBy { it.title.lowercase() })
    MovieSort.Year -> l.sortedWith(compareByDescending<Movie> { it.year }.thenBy { it.title.lowercase() })
    MovieSort.Size -> l.sortedWith(compareByDescending<Movie> { it.sizeOnDisk }.thenBy { it.title.lowercase() })
}

fun sortSeries(l: List<Series>, s: SeriesSort): List<Series> = when (s) {
    SeriesSort.Title -> l.sortedBy { it.title.lowercase() }
    SeriesSort.Added -> l.sortedWith(compareByDescending<Series> { addedOf(it.raw) }.thenBy { it.title.lowercase() })
    SeriesSort.Year -> l.sortedWith(compareByDescending<Series> { it.year }.thenBy { it.title.lowercase() })
    SeriesSort.Size -> l.sortedWith(compareByDescending<Series> { it.sizeOnDisk }.thenBy { it.title.lowercase() })
    SeriesSort.Missing -> l.sortedWith(compareByDescending<Series> { (it.episodes - it.episodeFiles).coerceAtLeast(0) }.thenBy { it.title.lowercase() })
}

internal fun Set<Int>.toggle(id: Int): Set<Int> = if (id in this) this - id else this + id

/** Chip "Ordina: ..." con menu a tendina. */
@Composable
internal fun SortChip(current: String, options: List<String>, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // solo icona (come la lente dei Download): il criterio scelto si legge nel menu e da TalkBack
    Box {
        FilledTonalIconButton(onClick = { open = true }, modifier = Modifier.size(40.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Icon(YIcons.List, tr(R.string.t_ordina_per_fb85, current), Modifier.size(20.dp))
        }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o -> DropdownMenuItem(text = { Text(o, color = if (o == current) toneColor(Tone.Accent) else MaterialTheme.colorScheme.onSurface) },
                leadingIcon = if (o == current) { { Icon(YIcons.Check, null, tint = toneColor(Tone.Accent)) } } else null, onClick = { onSelect(i); open = false }) }
        }
    }
}

/** Barra contestuale della selezione multipla: monitora, non monitorare, cerca (con conferma a chi chiama), chiudi. */
@Composable
internal fun SelectionBar(count: Int, onMonitor: () -> Unit, onUnmonitor: () -> Unit, onSearch: () -> Unit, onClear: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = Space.screen), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(start = Space.m), verticalAlignment = Alignment.CenterVertically) {
            Text(if (count == 1) tr(R.string.n_selez_1) else tr(R.string.n_selez, count), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            IconAction(YIcons.Eye, tr(R.string.t_monitora_i_selezionati_db95), onMonitor)
            IconAction(YIcons.EyeOff, tr(R.string.t_smetti_di_monitorare_i_selezionati_df5d), onUnmonitor)
            IconAction(YIcons.Search, tr(R.string.t_cerca_i_selezionati_83c5), onSearch)
            IconAction(YIcons.Close, tr(R.string.t_annulla_la_selezione_ba09), onClear)
        }
    }
}
