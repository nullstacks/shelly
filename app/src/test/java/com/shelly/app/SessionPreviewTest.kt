package com.shelly.app

import com.shelly.app.ui.terminal.*
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionPreviewTest {
    @Test fun excerptIsBoundedAndControlSequencesAreNotRendered() {
        val row = "z".repeat(100)
        val excerpt = safeSessionPreview("OK\u0007\u202e\n" + (row + "\n").repeat(6))
        assertEquals("OK", excerpt.lineSequence().first())
        assertEquals(7, excerpt.lines().size)
        assertEquals(row, excerpt.lineSequence().last())
        assertEquals("", safeSessionPreview("x".repeat(SessionPreviewMaxChars + 1)))
        assertEquals(("x\n").repeat(6) + "x", safeSessionPreview(("x\n").repeat(10)))
    }

    @Test fun excerptsArePerSessionAndClearedWhenTheSessionDisconnects() {
        val a = TerminalTab("first")
        val b = TerminalTab("second")
        val connected = TerminalStatus(connected = true, connecting = false)
        a.status(connected)
        b.status(connected)
        a.preview("one")
        b.preview("two")
        assertEquals("one", a.lastScreenPreview.value)
        assertEquals("two", b.lastScreenPreview.value)
        a.status(TerminalStatus(connecting = false))
        assertEquals("", a.lastScreenPreview.value)
        assertEquals("two", b.lastScreenPreview.value)
        b.clearPreview()
        assertEquals("", b.lastScreenPreview.value)
    }
}
