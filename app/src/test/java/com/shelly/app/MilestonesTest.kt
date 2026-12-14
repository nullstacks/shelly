package com.shelly.app
import com.shelly.app.data.*
import com.shelly.app.ui.terminal.*
import org.junit.Test
import org.junit.Assert.*
class MilestonesTest {
    @Test fun isolatedSessions(){
        val a=TerminalTab("a","host")
        val b=TerminalTab("b","host")
        a.status(TerminalStatus(true,false))
        assertTrue(a.run("pwd",CommandSource.AI))
        assertTrue(b.commands.tryReceive().isFailure)
        assertEquals(a.hostId,b.hostId)
        assertNotEquals(a.id,b.id)
        assertTrue(networkError(java.net.SocketException()))
        assertFalse(networkError(Exception("Auth fail")))
        assertTrue(runCatching{muxCommand("bad;name")}.isFailure)
        assertTrue(muxCommand("logs").contains("'logs'"))
    }
}
