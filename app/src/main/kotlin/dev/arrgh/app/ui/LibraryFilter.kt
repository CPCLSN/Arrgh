package dev.arrgh.app.ui

import androidx.annotation.StringRes
import dev.arrgh.app.tr
import dev.arrgh.app.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.arrgh.app.net.Movie
import dev.arrgh.app.net.Series
import dev.arrgh.app.ui.theme.Space

/** Filtri della libreria Radarr. "Mancanti" = monitorato, gia' disponibile (secondo la disponibilita' minima di Radarr) e senza file. */
enum class MovieFilter(@StringRes private val res: Int) {
    All(R.string.t_tutti_096c), Missing(R.string.t_mancanti_1559), Downloaded(R.string.t_scaricati_ef23), Unreleased(R.string.t_non_ancora_usciti_e2ff), Unmonitored(R.string.t_non_monitorati_96d8);
    val label: String get() = tr(res)

    fun test(m: Movie): Boolean = when (this) {
        All -> true
        Missing -> m.monitored && !m.hasFile && m.raw.optBoolean("isAvailable", true)
        Downloaded -> m.hasFile
        Unreleased -> m.monitored && !m.hasFile && !m.raw.optBoolean("isAvailable", true)
        Unmonitored -> !m.monitored
    }
}

/** Filtri della libreria Sonarr. "Mancanti" = serie monitorata con meno file che episodi gia' andati in onda e monitorati. */
enum class SeriesFilter(@StringRes private val res: Int) {
    All(R.string.t_tutte_7265), Missing(R.string.t_con_episodi_mancanti_3e54), Complete(R.string.t_complete_ae94), Continuing(R.string.t_in_corso_d8b4), Ended(R.string.t_terminate_056f), Unmonitored(R.string.t_non_monitorate_1a59);
    val label: String get() = tr(res)

    fun test(s: Series): Boolean = when (this) {
        All -> true
        Missing -> s.monitored && s.episodes > 0 && s.episodeFiles < s.episodes
        Complete -> s.episodes > 0 && s.episodeFiles >= s.episodes
        Continuing -> s.status == "continuing"
        Ended -> s.status == "ended"
        Unmonitored -> !s.monitored
    }
}

/** Riga di chip scorrevole con i filtri; i filtri a zero risultati si nascondono, tranne "tutti" e quello scelto. */
@Composable
internal fun FilterRow(labels: List<String>, counts: List<Int>, selected: Int, leading: @Composable () -> Unit = {}, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.screen), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        leading()
        labels.forEachIndexed { i, l ->
            if (i == 0 || i == selected || counts[i] > 0)
                FilterChip(selected == i, { onSelect(i) }, label = { Text(if (i == 0) "$l · ${counts[0]}" else "$l · ${counts[i]}") })
        }
    }
}
