package com.shelly.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.shelly.app.ui.design.*
import com.shelly.app.ui.theme.ShellyTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class SelectionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var selection: SlidingSelection
    private var chosen by mutableStateOf<String?>("a")
    private var width by mutableStateOf(200.dp)
    private var items by mutableStateOf(listOf("a" to 40.dp, "b" to 90.dp, "c" to 60.dp))

    @OptIn(ExperimentalLayoutApi::class)
    private fun show(direction: LayoutDirection = LayoutDirection.Ltr) = compose.setContent {
        ShellyTheme("Mint", "Dark") {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                selection = rememberSelection(chosen)
                FlowRow(Modifier.width(width).slidingSelection(selection)) {
                    for ((name, size) in items) key(name) { Box(Modifier.size(size, 30.dp).selectionItem(selection, name)) }
                }
            }
        }
    }
    /** With the clock held, Compose hears of a change only when told. */
    private fun change(frames: Int, block: () -> Unit) {
        compose.runOnUiThread { block(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        repeat(frames) { compose.mainClock.advanceTimeByFrame() }
    }
    private fun shown() = compose.runOnIdle { selection.shown }

    @Test fun followsItemsOfAnySize() {
        show()
        assertEquals(Rect(0f, 0f, 40f, 30f), shown())
        compose.runOnIdle { chosen = "b" }
        assertEquals(Rect(40f, 0f, 130f, 30f), shown())
        // A narrower bar wraps. The highlight is already on its item.
        compose.runOnIdle { chosen = "c"; width = 140.dp }
        assertEquals(Rect(0f, 30f, 60f, 60f), shown())
    }

    @Test fun followsRightToLeft() {
        show(LayoutDirection.Rtl)
        assertEquals(Rect(160f, 0f, 200f, 30f), shown())
        compose.runOnIdle { chosen = "b" }
        assertEquals(Rect(70f, 0f, 160f, 30f), shown())
    }

    @Test fun slidesOnlyToANewChoice() {
        compose.mainClock.autoAdvance = false
        show()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(40f, selection.shown!!.width)
        assertEquals(1f, selection.alpha)
        change(3) { items = listOf("a" to 70.dp, "b" to 90.dp, "c" to 30.dp) }
        assertEquals("Moves with its item at once", 70f, selection.shown!!.width)
        change(6) { chosen = "b" }
        assertTrue("Halfway: ${selection.shown}", selection.shown!!.left in 1f..69f)
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(Rect(70f, 0f, 160f, 30f), selection.shown)
    }

    @Test fun fadesInWhereItCannotSlide() {
        show()
        // The chosen item isn't laid out, as when a list has scrolled past it.
        compose.runOnIdle { chosen = "gone" }
        assertNull(shown())
        compose.mainClock.autoAdvance = false
        change(4) { chosen = "c" }
        assertEquals(130f, selection.shown!!.left)
        assertTrue(selection.alpha < 1f)
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(1f, selection.alpha)
    }

    @Test fun waitsForASlowFrame() {
        compose.mainClock.autoAdvance = false
        show()
        compose.mainClock.advanceTimeByFrame()
        change(3) { chosen = "b" }
        // A page that takes half a second to open.
        compose.mainClock.advanceTimeBy(500, ignoreFrameDuration = true)
        val frames = (1..2).map { compose.mainClock.advanceTimeByFrame(); selection.shown!!.left }
        assertTrue("$frames", frames.first() <= 40f)
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(40f, selection.shown!!.left)
    }

    @Test fun isInstantWhenOff() {
        compose.mainClock.autoAdvance = false
        compose.setContent { }
        val still = SlidingSelection().apply { places["a"] = Rect(0f, 0f, 10f, 10f); places["b"] = Rect(10f, 0f, 30f, 10f); choose("a"); choose("b") }
        kotlinx.coroutines.runBlocking(object : androidx.compose.ui.MotionDurationScale { override val scaleFactor = 0f }) { still.slide() }
        assertEquals(Rect(10f, 0f, 30f, 10f), still.shown)
    }
}
