package dev.arrgh.app.widget

import dev.arrgh.app.appLocale
import dev.arrgh.app.tr
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import dev.arrgh.app.MainActivity
import dev.arrgh.app.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Widget a tessere, ridimensionabile a piacere: stretto = una colonna, largo = griglia 2x2; il numero di tessere e il dettaglio
 * seguono l'altezza. Le misure si leggono a ogni ridimensionamento (onAppWidgetOptionsChanged).
 */
class ArrghWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context, manager, ids)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) = update(context, manager, intArrayOf(id))

    companion object {
        private val GRID = intArrayOf(R.id.g1, R.id.g2, R.id.g3, R.id.g4)
        private val GV = intArrayOf(R.id.g1v, R.id.g2v, R.id.g3v, R.id.g4v)
        private val GL = intArrayOf(R.id.g1l, R.id.g2l, R.id.g3l, R.id.g4l)
        private val GD = intArrayOf(R.id.g1d, R.id.g2d, R.id.g3d, R.id.g4d)
        private val COL = intArrayOf(R.id.c1, R.id.c2, R.id.c3, R.id.c4)
        private val CV = intArrayOf(R.id.c1v, R.id.c2v, R.id.c3v, R.id.c4v)
        private val CL = intArrayOf(R.id.c1l, R.id.c2l, R.id.c3l, R.id.c4l)
        private val CD = intArrayOf(R.id.c1d, R.id.c2d, R.id.c3d, R.id.c4d)

        /** Quante tessere e quale disposizione per una certa misura (dp). Separato dal resto per i test. */
        internal fun plan(wDp: Int, hDp: Int, cells: Int): Plan {
            val grid = wDp >= 200
            val usable = (hDp - 34).coerceAtLeast(40) // intestazione e margini
            val shown = if (grid) (2 * (usable / 64).coerceIn(1, 2)).coerceAtMost(cells) else (usable / 46).coerceIn(1, 4).coerceAtMost(cells)
            return Plan(grid, shown.coerceAtLeast(if (cells > 0) 1 else 0), detail = if (grid) usable >= 130 else wDp >= 150)
        }
        internal data class Plan(val grid: Boolean, val shown: Int, val detail: Boolean)

        fun update(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            val (cells, at) = WidgetSnapshot.cells(ctx)
            val chosen = WidgetSnapshot.enabled(ctx)
            val msg = when { chosen.isEmpty() -> tr(R.string.y_widget_scegli); cells.isEmpty() -> tr(R.string.y_widget_apri); else -> null }
            val time = if (at > 0) SimpleDateFormat("HH:mm", appLocale()).format(Date(at)) else ""
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            for (id in ids) {
                val o = mgr.getAppWidgetOptions(id)
                val p = plan(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110), cells.size)
                val v = if (p.grid) RemoteViews(ctx.packageName, R.layout.widget_grid) else RemoteViews(ctx.packageName, R.layout.widget_col)
                val (t, m, root) = if (p.grid) Triple(R.id.g_time, R.id.g_msg, R.id.g_root) else Triple(R.id.c_time, R.id.c_msg, R.id.c_root)
                v.setTextViewText(t, time)
                v.setOnClickPendingIntent(root, open)
                val tiles = if (p.grid) GRID else COL
                if (msg != null) {
                    v.setTextViewText(m, msg); v.setViewVisibility(m, View.VISIBLE)
                    tiles.forEach { v.setViewVisibility(it, View.GONE) }
                    if (p.grid) { v.setViewVisibility(R.id.g_row1, View.GONE); v.setViewVisibility(R.id.g_row2, View.GONE) }
                } else {
                    v.setViewVisibility(m, View.GONE)
                    val vals = if (p.grid) GV else CV; val lbl = if (p.grid) GL else CL; val det = if (p.grid) GD else CD
                    for (i in 0 until 4) {
                        val c = cells.getOrNull(i)
                        val show = c != null && i < p.shown
                        v.setViewVisibility(tiles[i], if (show) View.VISIBLE else if (p.grid) View.INVISIBLE else View.GONE)
                        if (show) {
                            v.setTextViewText(vals[i], c!!.value); v.setTextViewText(lbl[i], c.label)
                            v.setTextViewText(det[i], c.detail); v.setViewVisibility(det[i], if (p.detail && c.detail.isNotBlank()) View.VISIBLE else View.GONE)
                        }
                    }
                    if (p.grid) { v.setViewVisibility(R.id.g_row1, View.VISIBLE); v.setViewVisibility(R.id.g_row2, if (p.shown > 2) View.VISIBLE else View.GONE) }
                }
                mgr.updateAppWidget(id, v)
            }
        }
    }
}
