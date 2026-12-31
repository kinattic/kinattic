package app.fittrack.app

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitTheme
import app.fittrack.ui.ReorderableFeed
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.staysAtBottom
import app.fittrack.ui.staysAtTop
import app.fittrack.ui.staysInViewWithin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Buttons that expand or collapse something stay in view while scrolling, on every kind of page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class StaysInViewTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun show(content: @Composable () -> Unit) {
        compose.runOnUiThread { compose.activity.setContent { FitTheme(content = content) } }
        compose.waitForIdle()
    }

    private fun scroll() {
        compose.onNode(hasScrollAction()).performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.7f - 1200f, durationMillis = 3000) }
        compose.waitForIdle()
    }

    private fun shown(text: String) = compose.onNodeWithText(text).assertIsDisplayed()

    @Test fun aListOverSeveralCards() {
        show {
            var all by remember { mutableStateOf(false) }
            ReorderableFeed(rememberFeedState("test"), Modifier.fillMaxSize()) {
                fixed { Text("Page") }
                section("list") {
                    item { SectionTitle("Workouts") }
                    items((1..if (all) 40 else 5).toList(), key = { "$it" }) { FitCard { Text("Card $it", Modifier.height(80.dp)) } }
                    toggle(if (all) "Fewer" else "All 40", all) { all = !all }
                }
                section("after") { items((1..20).toList(), key = { "$it" }) { FitCard { Text("After $it", Modifier.height(80.dp)) } } }
            }
        }
        shown("All 40").performClick()
        shown("Fewer")
        scroll(); scroll()
        shot("held-toggle")
        compose.onAllNodesWithText("Workouts").assertCountEquals(0)
        shown("Fewer").performClick()
        compose.waitForIdle()
        shown("Workouts"); shown("Card 1"); shown("All 40")
    }

    /** "Show all" is not held at the bottom: it shows only at the end of its list (user, Dec 28). */
    @Test fun showAllOnlyAtTheEndOfTheList() {
        show {
            ReorderableFeed(rememberFeedState("test"), Modifier.fillMaxSize()) {
                fixed { Text("Page") }
                section("list") {
                    item { SectionTitle("Workouts") }
                    items((1..12).toList(), key = { "$it" }) { FitCard { Text("Card $it", Modifier.height(120.dp)) } }
                    toggle("All 40", false) { }
                }
                section("after") { items((1..20).toList(), key = { "$it" }) { FitCard { Text("After $it", Modifier.height(80.dp)) } } }
            }
        }
        shown("Card 2")
        compose.onAllNodesWithText("All 40").assertCountEquals(0)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("All 40"))
        compose.waitForIdle()
        shown("All 40")
    }

    @Test fun aHeaderOnAScrollingPage() {
        show {
            var open by remember { mutableStateOf(true) }
            val inView = rememberInViewState()
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                FitCard(Modifier.staysInViewWithin(inView)) {
                    Row(Modifier.staysAtTop(inView).fillMaxWidth()) {
                        Text("Title")
                        TextButton(onClick = { if (open) inView.collapse { open = false } else open = true }) { Text(if (open) "Hide" else "Show") }
                    }
                    if (open) repeat(60) { Text("Line $it", Modifier.height(40.dp)) }
                }
                repeat(30) { Text("Below $it", Modifier.height(60.dp)) }
            }
        }
        scroll()
        shot("held-header")
        shown("Title"); shown("Hide").performClick()
        compose.waitForIdle()
        shown("Title"); shown("Show"); shown("Below 0")
    }

    @Test fun aButtonBelowALongCard() {
        show {
            var all by remember { mutableStateOf(true) }
            val inView = rememberInViewState()
            ReorderableFeed(rememberFeedState("test"), Modifier.fillMaxSize()) {
                fixed { Text("Page") }
                card("long") {
                    FitCard(Modifier.staysInViewWithin(inView)) {
                        repeat(if (all) 60 else 3) { Text("Line $it", Modifier.height(40.dp)) }
                        TextButton(onClick = { if (all) inView.collapse { all = false } else all = true }, modifier = Modifier.staysAtBottom(inView)) { Text(if (all) "Fewer" else "More") }
                    }
                }
                section("after") { items((1..30).toList(), key = { "$it" }) { Text("After $it", Modifier.height(60.dp)) } }
            }
        }
        shown("Fewer")
        scroll()
        shot("held-button")
        shown("Fewer").performClick()
        compose.waitForIdle()
        shown("Line 0"); shown("More"); shown("After 1")
    }

    private fun shot(name: String) {
        val dir = System.getProperty("fittrack.screenshots")?.let(::File) ?: return
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
