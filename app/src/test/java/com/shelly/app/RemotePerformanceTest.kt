package com.shelly.app

import com.shelly.app.data.*
import com.shelly.app.data.agents.*
import com.shelly.app.ui.agents.foldersToRefresh
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

class RemotePerformanceTest {
    @Test fun aNewRouteWakesPendingRetries() = runBlocking {
        val routes = MutableStateFlow(1L)
        val retry = async(start = CoroutineStart.UNDISPATCHED) { NetworkRecovery.waitForRetry(60_000, routes) }
        assertFalse(retry.isCompleted)
        routes.value++
        withTimeout(2_000) { retry.await() }
    }

    @Test fun snapshotsAreBoundedAndExpireWithoutExtendingOnRead() {
        var clock = 0L
        val cache = RemoteSnapshots { clock }
        val generation = cache.generation
        val dir = RemoteDirectory("/tmp", emptyList())
        repeat(17) { cache.rememberFolder(generation, "a", "/$it", dir.copy(path = "/$it")) }
        assertNull(cache.folder("a", "/0"))
        assertNull(cache.folder("b", "/16"))
        clock = 29_999
        assertNotNull(cache.folder("a", "/16"))
        clock++
        assertNull(cache.folder("a", "/16"))
        val file = RemoteFile("example", false)
        val sample = FileSample(byteArrayOf(1), false)
        cache.rememberText(generation, "a", "/example", file, sample)
        assertSame(sample, cache.preview("a", "/example", file))
        assertNull(cache.preview("a", "/example", file.copy(modifiedAt = 9)))
        cache.rememberText(generation, "a", "/example", file, FileSample(ByteArray(131073), false))
        assertNull(cache.preview("a", "/example", file))
        val history = RemoteSnapshots.History(emptyList(), listOf(com.shelly.app.data.agents.Branch("main", false)))
        cache.rememberHistory(generation, "a", "/", "main", history)
        assertNull(cache.history("a", "/", "dev"))
        cache.clear()
        cache.rememberFolder(generation, "a", "/tmp", dir)
        assertNull(cache.folder("a", "/tmp"))
        assertNull(cache.history("a", "/", "main"))
    }

    @Test fun onlyAffectedFoldersRefreshIncludingRenameSource() {
        val initial = GitStatus("/p", "main", null, 0, 0, emptyList())
        val paths = listOf("/p/src", "/p/src/api", "/p/docs", "/p/old")
        val rename = ChangedFile("src/api/setup.kt", ChangeArea.Staged, 'R', from = "old/setup.kt")
        val next = initial.copy(files = listOf(rename))
        assertEquals(listOf("/p", "/p/src", "/p/src/api", "/p/old"), foldersToRefresh("/p", paths, initial, next))
        assertTrue(foldersToRefresh("/p", paths, next, next).isEmpty())
        assertEquals(listOf("/p") + paths, foldersToRefresh("/p", paths, next, next.copy(branch = "new")))
    }

    @Test fun invalidationRetiresConnectionsWithoutClosingExistingOwners() {
        val pool = TerminalConnections()
        val chain = ConnectionChain()
        val first = pool.attach("a", chain, true)
        val second = requireNotNull(pool.borrow("a"))
        assertNull(pool.borrow("b"))
        pool.invalidate()
        assertNull(pool.borrow("a"))
        first.close()
        first.close()
        assertFalse(chain.disconnected.isCompleted)
        second.close()
        assertTrue(chain.disconnected.isCompleted)
    }
}
