package com.shelly.app.data

import kotlin.math.roundToInt

internal const val MinTerminalFont = 8f
internal const val MaxTerminalFont = 32f
internal const val DefaultTerminalFont = 14f

/** The WebView, both text-size controls and the saved setting share whole-number sizes. */
internal fun terminalFontSize(size: Float): Float =
    if (size.isFinite()) size.coerceIn(MinTerminalFont, MaxTerminalFont).roundToInt().toFloat()
    else DefaultTerminalFont
