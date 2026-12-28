package dev.arrgh.app.ui

import dev.arrgh.app.net.CalendarEntry

/** Filtri del calendario. "Premiere e finali" riguarda gli episodi: primo episodio di stagione e finali (anche di meta' stagione). */
data class CalendarView(val kind: Int = 0, val onlyMissing: Boolean = false, val onlyMonitored: Boolean = false, val onlySpecial: Boolean = false) {
    val active get() = kind != 0 || onlyMissing || onlyMonitored || onlySpecial
}

fun applyCalendarView(l: List<CalendarEntry>, v: CalendarView): List<CalendarEntry> = l.filter {
    (v.kind == 0 || (v.kind == 1 && it.isSeries) || (v.kind == 2 && !it.isSeries)) &&
        (!v.onlyMissing || !it.hasFile) && (!v.onlyMonitored || it.monitored) && (!v.onlySpecial || it.premiere || it.finale)
}
