package dev.arrgh.app.previews

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.arrgh.app.ui.theme.ArrghTheme
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.io.File

/** Rende un composable in un'Activity Robolectric (grafica nativa) e salva il PNG in design-previews/. */
fun snap(name: String, dark: Boolean = true, fontScale: Float = 1f, content: @Composable () -> Unit) {
    val ctrl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    val act = ctrl.get()
    act.setContent {
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
            ArrghTheme(dark = dark) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
        }
    }
    repeat(3) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(30) }
    val v = act.window.decorView
    val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
    v.draw(Canvas(b))
    val dir = File(System.getProperty("previews.dir") ?: "build/design-previews").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    ctrl.pause().stop().destroy()
}

/** Come in MainActivity: solo il tema, senza Surface di fondo (per scoprire testo che ricade sul colore predefinito). */
fun snapBare(name: String, content: @Composable () -> Unit) {
    val ctrl = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    val act = ctrl.get()
    act.setContent { ArrghTheme(dark = true) { content() } }
    repeat(3) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(30) }
    val v = act.window.decorView
    val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
    v.draw(Canvas(b))
    val dir = File(System.getProperty("previews.dir") ?: "build/design-previews").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    ctrl.pause().stop().destroy()
}

/** Entrambi i temi. */
fun snapBoth(name: String, content: @Composable () -> Unit) {
    snap("$name-scuro", dark = true, content = content)
    snap("$name-chiaro", dark = false, content = content)
}
