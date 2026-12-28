package dev.arrgh.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.fragment.app.FragmentActivity
import dev.arrgh.app.ui.Incoming
import dev.arrgh.app.ui.ArrghApp

class MainActivity : FragmentActivity() {
    private val incoming = mutableStateOf<Incoming?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge() // barre di sistema trasparenti, icone chiare/scure secondo il tema
        super.onCreate(savedInstanceState)
        // niente screenshot e anteprima nascosta nei recenti
        // (solo debug: il file files/debug_screens, messo con adb run-as sull'emulatore, permette gli screenshot di sviluppo)
        if (!(BuildConfig.DEBUG && java.io.File(filesDir, "debug_screens").exists()))
            window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        // un intent gia' gestito (rotazione, ripristino dai recenti) non va riproposto
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) incoming.value = Incoming.from(intent)
        setContent { ArrghApp(this, incoming.value) { incoming.value = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Incoming.from(intent)?.let { incoming.value = it } // resta in attesa finche' l'app e' sbloccata
    }
}
