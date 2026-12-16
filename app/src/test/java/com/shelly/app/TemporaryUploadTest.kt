package com.shelly.app

import com.shelly.app.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.UUID

class TemporaryUploadTest {
    private val plan = TemporaryUploadPlan.create("test", "user@fixture.example:22", "../file with space?.txt",
        UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8"))

    private class Target : TemporaryUploadTarget {
        val events = mutableListOf<String>()
        var exists = false
        var writable = false
        var bytes = 0L
        override fun create(folder: String) {
            events += "create"
            check(!exists)
            exists = true
        }
        override fun makePrivate(folder: String) { events += "private"; writable = true }
        override fun verifyMissing(path: String) { assertTrue(writable); events += "missing" }
        override fun write(path: String, source: InputStream) {
            events += "write"
            val data = ByteArray(4096)
            while (true) {
                val next = source.read(data)
                if (next < 0) break
                bytes += next
            }
        }
        override fun finish(path: String, bytes: Long) {
            assertEquals(this.bytes, bytes)
            events += "verify"
        }
        override fun removeFile(path: String) { events += "remove file" }
        override fun removeFolder(folder: String) { events += "remove folder"; exists = false }
    }

    @Test fun newPrivateFolderAndLiteralPathAreUsedBeforeOpeningDocument() {
        assertTrue(plan.path.startsWith("/tmp/shelly-"))
        assertEquals("file_with_space_.txt", plan.name)
        val fs = Target()
        val counts = mutableListOf<Long>()
        val result = fs.uploadIsolated(plan, {
            assertEquals(listOf("create", "private", "missing"), fs.events)
            ByteArrayInputStream("sample".toByteArray())
        }, TransferProgress { counts += it; true })
        assertEquals(plan.path, result)
        assertEquals(listOf("create", "private", "missing", "write", "verify"), fs.events)
        assertEquals(6L, counts.last())
    }

    @Test fun existingFolderStopsWithoutReadingOrDeletingAnything() {
        val fs = Target().apply { exists = true }
        assertThrows(IllegalStateException::class.java) {
            fs.uploadIsolated(plan, { error("must not read a local file") }, TransferProgress.None)
        }
        assertEquals(listOf("create"), fs.events)
        assertTrue(fs.exists)
    }

    @Test fun canceledUploadRemovesOnlyItsOwnPartialFileAndFolder() {
        val fs = Target()
        assertThrows(InterruptedIOException::class.java) {
            fs.uploadIsolated(plan, { ByteArrayInputStream(ByteArray(90_000)) },
                TransferProgress { it < 65_536L })
        }
        assertEquals(listOf("create", "private", "missing", "write", "remove file", "remove folder"), fs.events)
        assertFalse(fs.exists)
    }
}
