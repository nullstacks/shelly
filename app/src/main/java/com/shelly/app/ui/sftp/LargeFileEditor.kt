package com.shelly.app.ui.sftp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.shelly.app.ui.theme.ShellPalette

// Replace only the line offsets affected by the edit. The suffix moves by a constant delta.
internal fun IntArray.afterEdit(text: CharSequence, start: Int, removed: Int, added: Int): IntArray {
    val prefix = lineIndex(start) + 1
    val suffix = lineIndex(start + removed) + 1
    var count = 0
    for (i in start until start + added) if (text[i] == '\n') count++
    if (prefix == suffix && count == 0 && removed == added) return this
    val result = IntArray(prefix + count + size - suffix)
    copyInto(result, endIndex = prefix)
    var out = prefix
    for (i in start until start + added) if (text[i] == '\n') result[out++] = i + 1
    for (i in suffix until size) result[out++] = this[i] + added - removed
    return result
}

internal fun useLargeEditor(text: String) = text.length >= 4096 || text.count { it == '\n' } >= 200

/** DynamicLayout reflows edited paragraphs. Only the viewport owns syntax spans. */
internal class LargeFileEditor(context: Context) : EditText(context) {
    private val density = resources.displayMetrics.density
    private val margin = (8 * density).toInt()
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.RIGHT
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
    }
    private var gutter = 0
    private var owner: PreviewPosition? = null
    private val source: Editable get() = editableText
    private var editStart = 0
    private var removed = ""
    private var oldSelection = TextRange.Zero
    private var oldLength = 0
    private var cached: String? = null

    fun snapshot(): TextFieldValue {
        val content = cached ?: source.toString().also { cached = it }
        return TextFieldValue(content, selectionRange())
    }

    private fun publishCursor() {
        val cursor = selectionEnd.coerceIn(0, source.length)
        val line = offsets.lineIndex(cursor)
        owner?.cursorLabel = "Ln ${line + 1}, Col ${cursor - offsets[line] + 1}"
    }
    private var offsets = intArrayOf(0)
    private var syncing = false
    private var changing = false
    private var wrapping: Boolean? = null
    private lateinit var palette: ShellPalette
    private var mode = Syntax.Plain
    private val spans = mutableMapOf<Int, MutableList<ForegroundColorSpan>>()
    private val dirtyLines = mutableSetOf<Int>()
    private var invalidateAll = true
    private var newline = -1
    private var insertingIndent = false
    private var painted = IntRange.EMPTY
    private val blockStarts = arrayListOf(false)
    internal var lastPaintedCharacters = 0
        private set

    init {
        background = null
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        typeface = Typeface.MONOSPACE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setLineSpacing(0f, 1.2f)
        gravity = Gravity.TOP or Gravity.LEFT
        textDirection = TEXT_DIRECTION_LTR
        breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE
        hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
        isVerticalScrollBarEnabled = true
        isSaveEnabled = false
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                if (!syncing && !insertingIndent) {
                    editStart = start
                    oldLength = s.length
                    oldSelection = selectionRange()
                    removed = if (count == 0) "" else android.text.TextUtils.substring(s, start, start + count)
                }
                changing = true
            }

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                if (syncing) return
                val line = offsets.lineIndex(start)
                newline = if (before == 0 && count == 1 && s[start] == '\n') start else -1
                val next = offsets.afterEdit(s, start, before, count)
                if (offsets.size != next.size || offsets.lineIndex(start + before) != line) {
                    invalidateAll = true
                } else dirtyLines.add(line)
                offsets = next
                if (blockStarts.size > line + 1) {
                    val end = offsets.getOrNull(line + 1)?.minus(1) ?: s.length
                    val nextState = nextBlockState(android.text.TextUtils.substring(s, offsets[line], end), mode, blockStarts[line])
                    if (nextState != blockStarts[line + 1] || invalidateAll) {
                        blockStarts.subList(line + 1, blockStarts.size).clear()
                        invalidateAll = true
                    }
                }
                updateGutter()
            }

            override fun afterTextChanged(s: Editable) {
                if (insertingIndent) return
                changing = false
                if (syncing) return
                val pos = owner ?: return
                if (pos.live !== this@LargeFileEditor) return
                val at = newline
                if (at >= 0 && selectionStart == at + 1) {
                    val line = android.text.TextUtils.substring(s, offsets[offsets.lineIndex(at)], at)
                    val pad = pos.undo.indentation(line)
                    if (pad.isNotEmpty()) {
                        insertingIndent = true
                        try { s.insert(at + 1, pad) } finally {
                            insertingIndent = false
                            changing = false
                        }
                    }
                }
                cached = null
                pos.undo.delta(editStart, removed, s.length - oldLength + removed.length, oldSelection)
                pos.edited()
                publishCursor()
            }
        })
    }

    private fun selectionRange() = TextRange(selectionStart.coerceIn(0, source.length),
        selectionEnd.coerceIn(0, source.length))

    override fun onSelectionChanged(start: Int, end: Int) {
        super.onSelectionChanged(start, end)
        val pos = owner ?: return
        if (syncing || changing || start < 0 || end < 0) return
        if (pos.live === this) publishCursor()
    }

    private fun updateGutter() {
        val width = numberPaint.measureText("0") * offsets.size.toString().length.coerceAtLeast(2) + 2 * margin
        if (gutter == width.toInt()) return
        gutter = width.toInt()
        setPadding(gutter + margin, (12 * density).toInt(), margin, (12 * density).toInt())
    }

    private fun replaceDocument(value: TextFieldValue) {
        syncing = true
        try {
            cached = value.text
            offsets = lineStarts(value.text)
            updateGutter()
            blockStarts.clear()
            blockStarts.add(false)
            spans.clear()
            invalidateAll = true
            painted = IntRange.EMPTY
            setText(value.text)
            setSelection(value.selection.start, value.selection.end)
        } finally {
            syncing = false
        }
    }

    fun bind(pos: PreviewPosition, value: TextFieldValue, syntax: Syntax, colors: ShellPalette,
             wrap: Boolean, enabled: Boolean) {
        val initial = owner !== pos
        owner = pos
        if (initial || palette !== colors || mode != syntax) {
            palette = colors
            mode = syntax
            setTextColor(colors.TextHi.toArgb())
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                textCursorDrawable = textCursorDrawable?.mutate()?.apply { setTint(colors.Accent.toArgb()) }
            }
            highlightColor = colors.Accent.copy(alpha = .35f).toArgb()
            invalidateAll = true
            painted = IntRange.EMPTY
            blockStarts.clear()
            blockStarts.add(false)
            invalidate()
        }
        if (isEnabled != enabled) isEnabled = enabled
        if (wrapping != wrap) {
            wrapping = wrap
            setHorizontallyScrolling(!wrap)
            if (wrap) scrollTo(0, scrollY)
        }
        if (pos.live !== this) {
            if (initial || cached != value.text) replaceDocument(value)
            else if (value.selection != selectionRange()) setSelection(value.selection.start, value.selection.end)
            pos.live = this
            publishCursor()
        }
        if (initial) {
            val x = if (wrap) 0 else pos.largeX
            val y = pos.largeY
            post {
                if (isAttachedToWindow && owner === pos) {
                    requestFocus()
                    if (x != 0 || y != 0) scrollTo(x, y)
                }
            }
        }
    }

    override fun onScrollChanged(x: Int, y: Int, oldX: Int, oldY: Int) {
        super.onScrollChanged(x, y, oldX, oldY)
        owner?.let { it.largeX = x; it.largeY = y }
    }

    private fun lineEnd(i: Int) = if (i == offsets.lastIndex) source.length else offsets[i + 1] - 1

    private fun styleViewport(first: Int, last: Int) {
        val moved = first !in painted || last !in painted
        if (!moved && dirtyLines.isEmpty() && !invalidateAll) return
        val buffer = editableText
        val redraw = moved || invalidateAll
        if (redraw) {
            spans.values.forEach { bucket -> bucket.forEach(buffer::removeSpan) }
            spans.clear()
            painted = maxOf(0, first - 8)..minOf(offsets.lastIndex, last + 8)
        } else {
            for (line in dirtyLines) spans.remove(line)?.forEach(buffer::removeSpan)
        }
        val repaint = if (redraw) painted else dirtyLines.filter { it in painted }
        dirtyLines.clear()
        invalidateAll = false
        lastPaintedCharacters = 0
        if (mode == Syntax.Plain) return
        if (mode.block.isNotEmpty()) {
            while (blockStarts.size <= painted.last) {
                val i = blockStarts.lastIndex
                blockStarts.add(nextBlockState(android.text.TextUtils.substring(source, offsets[i], lineEnd(i)), mode, blockStarts[i]))
            }
        }
        // Avoid spending a frame parsing an entire minified document on a single line.
        var spanCount = spans.values.sumOf { it.size }
        for (i in repaint) {
            val start = offsets[i]
            val end = lineEnd(i)
            if (end - start > 8192 || start == end) continue
            lastPaintedCharacters += end - start
            val styled = highlight(android.text.TextUtils.substring(source, start, end), mode, palette, blockStarts.getOrNull(i) == true)
            for (range in styled.spanStyles) {
                val span = ForegroundColorSpan(range.item.color.toArgb())
                buffer.setSpan(span, start + range.start, start + range.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                spans.getOrPut(i) { mutableListOf() }.add(span)
                if (++spanCount >= 768) return
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val lines = layout
        if (lines == null || owner == null) return super.onDraw(canvas)
        val first = lines.getLineForVertical(scrollY)
        val last = lines.getLineForVertical(scrollY + height - totalPaddingTop - totalPaddingBottom)
        styleViewport(offsets.lineIndex(lines.getLineStart(first)), offsets.lineIndex(lines.getLineStart(last)))
        super.onDraw(canvas)
        numberPaint.color = palette.Surface.toArgb()
        canvas.drawRect(scrollX.toFloat(), scrollY.toFloat(), (scrollX + gutter).toFloat(),
            (scrollY + height).toFloat(), numberPaint)
        val active = offsets.lineIndex(selectionEnd.coerceAtLeast(0))
        canvas.save()
        canvas.clipRect(scrollX, scrollY + totalPaddingTop, scrollX + gutter,
            scrollY + height - totalPaddingBottom)
        var number = offsets.lineIndex(lines.getLineStart(first))
        if (offsets[number] < lines.getLineStart(first)) number++
        for (row in first..last) {
            if (number >= offsets.size || offsets[number] != lines.getLineStart(row)) continue
            numberPaint.color = (if (number == active) palette.Accent else palette.Offline).toArgb()
            numberPaint.isFakeBoldText = number == active
            canvas.drawText((number + 1).toString(), (scrollX + gutter - margin).toFloat(),
                (totalPaddingTop + lines.getLineBaseline(row)).toFloat(), numberPaint)
            number++
        }
        canvas.restore()
    }
}
