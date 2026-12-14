package com.shelly.app.ui.library

import com.shelly.app.data.storage

// Keep host policy independent of the runbook UI. A locked store requires extra review.
internal fun production(id: String) =
    runCatching { storage.note("prod.$id") == "yes" }.getOrDefault(true)
