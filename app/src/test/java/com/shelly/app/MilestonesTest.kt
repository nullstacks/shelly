package com.shelly.app

import com.shelly.app.ui.navigation.record
import com.shelly.app.ui.navigation.runs
import com.shelly.app.data.*
import com.shelly.app.ui.library.*
import com.shelly.app.ui.terminal.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class MilestonesTest {
    @Test
    fun automation() = runBlocking {
        assertEquals("echo " + quote("a'b"), resolve("echo {{value}}", mapOf("value" to "a'b")))
        assertTrue(runCatching { resolve("tail {{n:number}}", mapOf("n" to "no")) }.isFailure)
        assertTrue(runCatching { resolve("echo ' {{a}} '", mapOf("a" to "test")) }.isFailure)
        assertTrue(runCatching { resolve("echo {{a}}", mapOf("a" to "a\nb")) }.isFailure)
        val hosts = List(9) { Host("$it", "local", "localhost") }
        var active = 0
        var max = 0
        val reports = mutableListOf<Report>()
        batch(
            hosts,
            3,
            false,
            { h ->
                active++
                max = maxOf(max, active)
                delay(10)
                active--
                Report(h, "ok", 0, 10)
            },
            { reports.add(it) },
        )
        assertEquals(3, max)
        assertEquals(9, reports.size)
        reports.clear()
        batch(hosts, 1, true, { h -> Report(h, "error", 1, 10) }, { reports.add(it) })
        assertEquals(8, reports.count { it.code == -2 })
    }

    @Test
    fun importAndTunnels() {
        val hosts =
            importConfig(
                "Host bastion\n User dev\nHost internal\n Port 2222\n ProxyJump bastion\n LocalCommand ignored"
            )
        assertEquals(hosts.first().id, hosts.last().jumpHostId)
        assertEquals(2222, hosts.last().port)
        assertTrue(hosts.all { it.startupCommand.isEmpty() })
        assertTrue(
            Forward("db", "a", "Local", 9090, "localhost", 8080).description.contains("127.0.0.1")
        )
        assertTrue(runCatching { certificateInfo("invalid", "none") }.isFailure)
    }

    @Test
    fun privateEdit() {
        val result = com.shelly.app.ui.ai.masked("token=abc sk-123456789000 abc")
        assertFalse(result.contains("token="))
        assertFalse(result.contains("sk-"))
        val hunks = com.shelly.app.ui.ai.patches("a\nb", "A\nB")
        assertEquals("A\nb", com.shelly.app.ui.ai.mergeEdits("a\nb", hunks.take(1)))
    }

    @Test
    fun healthParser() {
        val a = "· CPU counters\ncpu 2 0 3 5 0 0 0 0\n· Interfaces\neth0: 1 0 0 0 0 0 0 0 10"
        val b = a.replace("3 5", "8 10")
        val delta = com.shelly.app.ui.navigation.healthDelta(a, b, 5)
        assertEquals(50f, delta.cpu, 0.1f)
        assertTrue(delta.text.contains("eth0"))
        val next = b.replace("eth0: 1", "eth0: 501").removeSuffix("10") + "1010"
        val rate = com.shelly.app.ui.navigation.healthDelta(b, next, 5).network
        assertEquals(com.shelly.app.ui.navigation.NetworkRate(100, 200), rate)
        assertNull(com.shelly.app.ui.navigation.healthDelta(next, b, 5).network)
        assertTrue(com.shelly.app.ui.navigation.counters("no /proc").isEmpty())
    }

    @Test
    fun healthReadingParts() {
        val busybox = """
· Memory and swap
              total        used        free      shared  buff/cache
Mem:           4096        1024         100           0        3072
Swap:             0           0           0
· Clock
3700.5 1.0
0.5 0.2 0.1 1/9 77
· Physical cores
0
· Services running and failed
· Root disk (KiB)
overlay 1000 400 600 40% /
· CPU counters
cpu 2 0 3 5 0 0 0 0
cpu0 2 0 3 5 0 0 0 0
· Interfaces
lo: 7 0 0 0 0 0 0 0 7
""".trim()
        val health = com.shelly.app.ui.navigation.parseHealth(busybox)
        assertEquals(25f, health.memory!!.percent, 0.01f)
        assertEquals(40f, health.disk!!.percent, 0.01f)
        assertEquals("1h 1m", com.shelly.app.ui.navigation.uptimeText(health.uptime!!))
        assertEquals(listOf("0.5", "0.2", "0.1"), health.load)
        assertEquals(1, health.logicalCores)
        for (missing in listOf(health.physicalCores, health.running, health.hostname))
            assertNull(missing)
        assertTrue(com.shelly.app.ui.navigation.parseHealth("uname: not found").isEmpty)
        val next = busybox.replace("cpu 2 0 3 5", "cpu 2 0 8 10").replace("cpu0 2 0 3 5", "cpu0 2 0 8 10")
        assertEquals(listOf(50f), com.shelly.app.ui.navigation.healthDelta(busybox, next, 5).cores)
        assertTrue(com.shelly.app.ui.navigation.healthDelta(next, busybox, 5).cores.isEmpty())
    }

    @Test
    fun healthHistoryTrimsAndSplits() = with(com.shelly.app.ui.navigation.HistoryLimit) {
        val history = listOf(0L, 5_000L, this + 1_000L).fold(emptyList<com.shelly.app.ui.navigation.HealthSample>()) { list, time ->
            with(com.shelly.app.ui.navigation.HealthSample(time)) { list.record(this) }
        }
        assertEquals(listOf(5_000L, this + 1_000L), history.map { it.time })
        val points = List(100) { com.shelly.app.ui.navigation.ChartPoint(it * 1_000L, 5f) }
        assertEquals(listOf(2, 1), listOf(points[0], points[1], points[90]).runs(15_000L).map { it.size })
    }

    @Test
    fun secureArchive() {
        val clear = "sensitive".toByteArray()
        val encrypted = Archive.seal(clear, "sample-test-phrase")
        assertArrayEquals(clear, Archive.open(encrypted, "sample-test-phrase"))
        assertFalse(allowed("ai.key", true, true, false))
        assertFalse(allowed("history", true, true, true))
        encrypted[40] = (encrypted[40] + 1).toByte()
        assertTrue(runCatching { Archive.open(encrypted, "sample-test-phrase") }.isFailure)
        assertTrue(com.shelly.app.ui.sftp.changes("a", "b").contains("+ 1"))
    }

    @Test
    fun isolatedSessions() {
        val a = TerminalTab("a", "host")
        val b = TerminalTab("b", "host")
        a.status(TerminalStatus(true, false))
        assertTrue(a.run("pwd", CommandSource.AI))
        assertTrue(b.commands.tryReceive().isFailure)
        assertEquals(a.hostId, b.hostId)
        assertNotEquals(a.id, b.id)
        assertTrue(networkError(java.net.SocketException()))
        assertFalse(networkError(Exception("Auth fail")))
        assertTrue(runCatching { muxCommand("bad;name") }.isFailure)
        assertTrue(muxCommand("logs").contains("'logs'"))
    }
}
