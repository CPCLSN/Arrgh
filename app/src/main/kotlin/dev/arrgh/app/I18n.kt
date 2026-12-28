package dev.arrgh.app

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes

/** Application: tiene il contesto per tradurre anche fuori dalla composizione (messaggi, notifiche, widget). */
class ArrghApplication : Application() {
    override fun onCreate() { super.onCreate(); appContext = applicationContext }
}

private lateinit var appContext: Context

/** Solo per i test unitari (senza contesto Android). */
internal var trFallback: ((Int, Array<out Any?>) -> String)? = null

/** Testo localizzato (italiano/inglese secondo la lingua dell'app); `%1$s` ecc. si riempiono con [args]. */
fun tr(@StringRes id: Int, vararg args: Any?): String =
    if (::appContext.isInitialized) appContext.getString(id, *args) else (trFallback ?: error("tr() senza contesto"))(id, args)

/** Lingua corrente dell'app (date e numeri); nei test senza contesto resta l'italiano. */
fun appLocale(): java.util.Locale =
    if (::appContext.isInitialized) appContext.resources.configuration.locales[0] else java.util.Locale.ITALIAN
