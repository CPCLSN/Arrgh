package dev.arrgh.app.ui

import androidx.annotation.StringRes
import dev.arrgh.app.tr
import dev.arrgh.app.R
import dev.arrgh.app.net.Torrent

enum class SortKey(@StringRes private val res: Int) {
    ADDED(R.string.t_data_di_aggiunta_b846), NAME(R.string.s_nome), PROGRESS(R.string.t_avanzamento_284a), SPEED_DOWN(R.string.t_velocit_di_download_98cb),
    SPEED_UP(R.string.t_velocit_di_upload_ab34), SIZE(R.string.t_dimensione_cc3b), ETA(R.string.t_tempo_rimanente_b1a8), RATIO(R.string.t_rapporto_di_condivisione_5f21);
    val label: String get() = tr(res)
    companion object { fun of(k: String?) = entries.firstOrNull { it.name == k } ?: ADDED }
}

enum class StatusFilter(@StringRes private val res: Int) {
    ALL(R.string.t_tutti_096c), DOWNLOADING(R.string.t_in_download_fc37), SEEDING(R.string.t_in_seed_6bf4), PAUSED(R.string.t_in_pausa_4aee), ERROR(R.string.t_errori_3546);
    val label: String get() = tr(res)
    companion object { fun of(k: String?) = entries.firstOrNull { it.name == k } ?: ALL }
    fun matches(t: Torrent) = when (this) {
        ALL -> true
        DOWNLOADING -> t.error.isBlank() && (t.status == 3 || t.status == 4)
        SEEDING -> t.error.isBlank() && (t.status == 5 || t.status == 6)
        PAUSED -> t.error.isBlank() && t.status == 0
        ERROR -> t.error.isNotBlank()
    }
}

/** Ordinamento, filtro per stato e ricerca per nome dell'elenco torrent. */
data class TorrentView(val sort: SortKey = SortKey.ADDED, val desc: Boolean = true, val filter: StatusFilter = StatusFilter.ALL, val query: String = "")

/** Applica filtro e ricerca, poi ordina. Con ETA sconosciuto (negativo) i torrent vanno sempre in fondo. */
fun applyView(list: List<Torrent>, v: TorrentView): List<Torrent> {
    val filtered = list.filter { v.filter.matches(it) && (v.query.isBlank() || it.name.contains(v.query.trim(), ignoreCase = true)) }
    if (v.sort == SortKey.ETA) {
        val (known, unknown) = filtered.partition { it.eta >= 0 }
        return (if (v.desc) known.sortedByDescending { it.eta } else known.sortedBy { it.eta }) + unknown
    }
    val cmp: Comparator<Torrent> = when (v.sort) {
        SortKey.ADDED -> compareBy { it.addedDate }
        SortKey.NAME -> Comparator { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
        SortKey.PROGRESS -> compareBy { it.progress }
        SortKey.SPEED_DOWN -> compareBy { it.rateDown }
        SortKey.SPEED_UP -> compareBy { it.rateUp }
        SortKey.SIZE -> compareBy { it.size }
        SortKey.RATIO -> compareBy { it.ratio }
        SortKey.ETA -> compareBy { it.eta }
    }
    return filtered.sortedWith(if (v.desc) cmp.reversed() else cmp)
}
