package dev.arrgh.app.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Icona dell'app scelta dall'utente: la schermata di avvio e' un alias di MainActivity, ne resta attivo uno solo. */
enum class AppIcon(internal val alias: String) {
    DEFAULT("dev.arrgh.app.IconDefault"), PLAIN("dev.arrgh.app.IconPlain");

    companion object {
        private fun cn(ctx: Context, a: AppIcon) = ComponentName(ctx.packageName, a.alias)
        fun current(ctx: Context): AppIcon =
            if (ctx.packageManager.getComponentEnabledSetting(cn(ctx, PLAIN)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) PLAIN else DEFAULT

        /** Attiva l'alias scelto e disattiva l'altro senza chiudere l'app (il lanciatore aggiorna l'icona dopo qualche istante). */
        fun set(ctx: Context, icon: AppIcon) {
            val pm = ctx.packageManager
            // prima si abilita il nuovo, poi si disabilita il vecchio: l'app resta sempre avviabile
            pm.setComponentEnabledSetting(cn(ctx, icon), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(cn(ctx, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
