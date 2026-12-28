package dev.arrgh.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import dev.arrgh.app.net.Movie
import dev.arrgh.app.ui.MovieDetailBody
import dev.arrgh.app.ui.components.AmbientHost
import dev.arrgh.app.ui.components.FullScreenDialog
import dev.arrgh.app.ui.theme.ArrghTheme
import org.json.JSONObject

/** Solo build di debug: apre subito il dettaglio di un film finto nella stessa finestra a tutto schermo dell app (per riprodurre problemi di layout su emulatore). */
class DebugDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val l = ImageLoader.Builder(LocalContext.current).build()
            val m = Movie(1, "Il film di prova con un titolo abbastanza lungo", 2024, "Trama di prova. ".repeat(40), null, false, true, true, 3_000_000_000, "released", 1, JSONObject())
            ArrghTheme(dark = true) { AmbientHost {
                FullScreenDialog(m.title, {}, subtitle = "2024") { pad -> MovieDetailBody(m, l, l, androidx.compose.ui.Modifier.padding(pad), {}, {}, {}, {}) }
            } }
        }
    }
}
