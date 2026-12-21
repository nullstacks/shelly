package com.shelly.app.ui.sftp

import com.shelly.app.data.FileSample
import com.shelly.app.data.RemoteFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EditorEncodingTest {
    private fun preview(bytes: ByteArray, truncated: Boolean = false) = runBlocking {
        loadPreview(RemoteFile("sample.py", false)) { FileSample(bytes, truncated) } as PreviewContent.Text
    }

    @Test fun largePythonRoundTripAndPaste() {
        val source = listOf("\"\"\"雪 🎵", "�\"\"\"", "x = '" + "a".repeat(32000) + "'")
            .plus((4..10000).map { "print($it)" }).joinToString("\r\n")
        val bytes = source.encodeToByteArray()
        val file = preview(bytes)
        assertTrue(file.editable)
        assertEquals(10000, file.lines.size)
        assertArrayEquals(bytes, file.encode(file.source))
        val paste = "if ready:\r\n    pass\n"
        val saved = file.encode(paste + file.source)
        assertArrayEquals(("if ready:\r\n    pass\r\n" + source).encodeToByteArray(), saved)
        assertEquals(10002, preview(saved).lines.size)
    }

    @Test fun malformedAndTruncatedInputsStayReadOnly() {
        val bytes = "print('valid prefix here')".encodeToByteArray()
        assertFalse(preview(bytes + 0xff.toByte()).editable)
        assertFalse(preview(byteArrayOf(), truncated = true).editable)
        assertArrayEquals(bytes, preview(bytes + 0xe2.toByte(), true).source.encodeToByteArray())
    }
}
