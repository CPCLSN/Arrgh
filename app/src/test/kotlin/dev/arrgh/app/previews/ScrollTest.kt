package dev.arrgh.app.previews

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import dev.arrgh.app.ui.*
import dev.arrgh.app.ui.components.*
import dev.arrgh.app.ui.theme.ArrghTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class ScrollTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun movieDetailScrollsToLastButton() {
        rule.setContent { val l = ImageLoader.Builder(androidx.compose.ui.platform.LocalContext.current).build()
            ArrghTheme(dark = true) { FullScreenDialog("Film", {}) { pad -> MovieDetailBody(FakeMedia.movies[0], l, l, Modifier.padding(pad), {}, {}, {}, {}) } } }
        rule.onNodeWithText("Elimina film…").assertIsNotDisplayed()
        rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        rule.onNodeWithText("Elimina film…").assertIsDisplayed()
    }
    @Test fun seriesDetailScrollsToLastButton() {
        rule.setContent { val l = ImageLoader.Builder(androidx.compose.ui.platform.LocalContext.current).build()
            ArrghTheme(dark = true) { FullScreenDialog("Serie", {}) { pad -> SeriesDetailBody(FakeMedia.series[0], l, l, Modifier.padding(pad), {}, { _, _ -> }, {}, {}, {}) } } }
        rule.onNodeWithText("Elimina serie…").assertIsNotDisplayed()
        rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        rule.onNodeWithText("Elimina serie…").assertIsDisplayed()
    }
}
