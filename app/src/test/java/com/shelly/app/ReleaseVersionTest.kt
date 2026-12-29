package com.shelly.app

import com.shelly.app.ui.settings.updateMessage
import org.junit.Assert.*
import org.junit.Test

class ReleaseVersionTest {
    @Test fun comparesNumericComponents() {
        assertEquals("Shelly 0.10.0 is available.", updateMessage("0.9.9", "v0.10.0"))
        assertEquals("Shelly is up to date.", updateMessage("0.32.0", "v0.32.0"))
        assertEquals("Latest public release is 0.31.9.", updateMessage("0.32.0", "0.31.9"))
        assertEquals("Shelly 0.32.0 is available.", updateMessage("0.32.0-preview.11", "v0.32.0"))
    }

    @Test fun rejectsUnrecognizedTags() {
        for (tag in listOf("", "v1", "v1.0.0-beta", "https://example.org", "v1.x.0"))
            assertTrue(runCatching { updateMessage("1.0.0", tag) }.isFailure)
    }
}
