package dev.arrgh.app.previews

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import dev.arrgh.app.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Icona per Google Play: 512x512 a tutto campo (senza maschera), dai due livelli dell'icona adattiva. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class StoreIconTest {
    @Test fun icon512() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val d = ResourcesCompat.getDrawable(ctx.resources, R.mipmap.ic_launcher, null) as AdaptiveIconDrawable
        val b = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        listOf(d.background, d.foreground).forEach { l -> l.setBounds(0, 0, 512, 512); l.draw(c) }
        val dir = File(System.getProperty("previews.dir") ?: "build/design-previews").apply { mkdirs() }
        File(dir, "store-icon-512.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
