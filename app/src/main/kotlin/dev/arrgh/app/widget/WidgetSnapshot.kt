package dev.arrgh.app.widget

import dev.arrgh.app.appLocale
import dev.arrgh.app.tr
import dev.arrgh.app.R
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import dev.arrgh.app.data.ServiceType
import dev.arrgh.app.data.Vault
import dev.arrgh.app.net.*
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Una tessera del widget: numero grande, etichetta, dettaglio facoltativo. */
data class WidgetCell(val value: String, val label: String, val detail: String = "")

/** Cosa puo' mostrare il widget. Scelto dall'utente in Impostazioni > Widget. */
enum class WidgetItem(val key: String, val label: String, val hint: String) {
    DOWNLOADS("downloads", tr(R.string.t_download_attivi_1e0f), tr(R.string.t_quanti_ne_sono_in_corso_sui_tuoi_c_3334)),
    SPEED("speed", tr(R.string.t_velocita_di_download_de9d), tr(R.string.t_somma_delle_velocita_dei_client_cda5)),
    TODAY("today", tr(R.string.t_uscite_di_oggi_4a92), tr(R.string.t_titoli_in_uscita_oggi_sonarr_e_rad_4b1a)),
    DISK("disk", tr(R.string.t_spazio_libero_160e), tr(R.string.t_il_disco_piu_pieno_tra_quelli_vist_2265)),
}

/**
 * Il widget non ha credenziali e non apre mai la rete: mostra un'istantanea di testo che l'app scrive mentre e' sbloccata,
 * solo con le voci scelte dall'utente. Se il blocco e' attivo e l'app non viene aperta, il widget resta fermo all'ultimo aggiornamento (con l'ora).
 */
object WidgetSnapshot {
    private const val PREFS = "widget_snapshot" // escluso dal backup di sistema
    fun enabled(ctx: Context): Set<WidgetItem> {
        val s = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("items", null) ?: return emptySet()
        return WidgetItem.entries.filter { it.key in s }.toSet()
    }
    fun setEnabled(ctx: Context, items: Set<WidgetItem>) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("items", items.map { it.key }.toSet()).apply()
        if (items.isEmpty()) clear(ctx) else render(ctx)
    }
    fun clear(ctx: Context) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("lines").remove("at").apply(); render(ctx) }

    fun cells(ctx: Context): Pair<List<WidgetCell>, Long> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val a = runCatching { JSONArray(p.getString("lines", "[]")) }.getOrDefault(JSONArray())
        return List(a.length()) { a.optJSONObject(it) }.filterNotNull().map { WidgetCell(it.optString("v"), it.optString("l"), it.optString("d")) } to p.getLong("at", 0)
    }

    /** Da chiamare fuori dal thread principale, con l'app sbloccata. */
    fun refresh(ctx: Context, vault: Vault, now: Long = System.currentTimeMillis()) {
        val items = enabled(ctx); if (items.isEmpty()) return
        val out = buildCells(items, vault)
        val arr = JSONArray().also { a -> out.forEach { a.put(org.json.JSONObject().put("v", it.value).put("l", it.label).put("d", it.detail)) } }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lines", arr.toString()).putLong("at", now).apply()
        render(ctx)
    }

    internal fun rateText(b: Long): String = if (b >= 1_048_576) "%.1f MB/s".format(appLocale(), b / 1_048_576.0) else "%.0f KB/s".format(appLocale(), b / 1024.0)

    internal fun buildCells(items: Set<WidgetItem>, vault: Vault): List<WidgetCell> {
        val out = mutableListOf<WidgetCell>()
        val dl = dev.arrgh.app.net.Demo.withoutDemo(vault).profiles.filter { it.type.isDownloadClient }.map { it.resolved(vault.tokens) }
        if (WidgetItem.DOWNLOADS in items || WidgetItem.SPEED in items) {
            var n = 0; var seed = 0; var down = 0L; var up = 0L; var ok = dl.isNotEmpty()
            dl.forEach { p -> runCatching { downloadClientFor(p)!!.items() }.onSuccess { l ->
                n += l.count { it.state == DlState.DOWNLOADING }; seed += l.count { it.state == DlState.SEEDING }; down += l.sumOf { it.downRate }; up += l.sumOf { it.upRate } }.onFailure { ok = false } }
            if (WidgetItem.DOWNLOADS in items) out += when {
                dl.isEmpty() -> WidgetCell("\u2013", "download", tr(R.string.t_nessun_client_7428))
                !ok && n + seed == 0 -> WidgetCell("!", "download", tr(R.string.t_non_raggiungibile_4e81))
                else -> WidgetCell("\u2193 $n   \u2191 $seed", tr(R.string.t_in_download_in_seed_f69e), if (dl.size > 1) "su ${dl.size} client" else "")
            }
            if (WidgetItem.SPEED in items) out += if (dl.isEmpty()) WidgetCell("\u2013", "velocit\u00e0", tr(R.string.t_nessun_client_7428))
                else WidgetCell("\u2193 ${rateText(down)}", "\u2191 ${rateText(up)}", tr(R.string.t_velocit_di_scarico_e_invio_1765))
        }
        val arr = dev.arrgh.app.net.Demo.withoutDemo(vault).profiles.filter { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR }.map { it.resolved(vault.tokens) }
        if (WidgetItem.TODAY in items) {
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val end = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() + 86_400_000L))
            val titles = arr.flatMap { p -> runCatching {
                if (p.type == ServiceType.SONARR) SonarrClient(p).calendar(day, end) else RadarrClient(p).calendar(day, end) }.getOrDefault(emptyList()) }
                .filter { it.date.startsWith(day) }.map { it.title }.distinct()
            out += if (arr.isEmpty()) WidgetCell("\u2013", tr(R.string.t_uscite_oggi_13b7), tr(R.string.t_nessun_servizio_c353))
                else WidgetCell("${titles.size}", if (titles.size == 1) tr(R.string.t_uscita_oggi_5255) else tr(R.string.t_uscite_oggi_13b7), titles.take(3).joinToString(", ") + if (titles.size > 3) " +${titles.size - 3}" else "")
        }
        if (WidgetItem.DISK in items) {
            val worst = arr.flatMap { p -> runCatching { ArrClient(p).diskSpace() }.getOrDefault(emptyList()) }.filter { it.total > 0 && it.free >= 0 }.minByOrNull { it.free.toDouble() / it.total }
            out += if (worst == null) WidgetCell("n/d", tr(R.string.t_spazio_libero_a283), "")
                else WidgetCell("%.0f%%".format(appLocale(), 100.0 * worst.free / worst.total), tr(R.string.t_spazio_libero_a283), "%.0f GB".format(appLocale(), worst.free / 1073741824.0))
        }
        return out
    }

    fun render(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val ids = mgr.getAppWidgetIds(ComponentName(ctx, ArrghWidget::class.java))
        if (ids.isNotEmpty()) ArrghWidget.update(ctx, mgr, ids)
    }
}
