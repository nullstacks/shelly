package com.shelly.app

import com.shelly.app.data.*
import com.shelly.app.data.agents.GitRepo
import com.shelly.app.data.agents.AgentPane
import com.shelly.app.data.agents.AgentKind
import com.shelly.app.data.agents.TmuxRuntime
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Optional read-only smoke test for a disposable, none-auth SSH endpoint. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemoteSmokeTest {
    @Test fun openSecondShellAndBrowse() {
        val user = System.getenv("SHELLY_TEST_USER")
        val address = System.getenv("SHELLY_TEST_SERVER")
        val pin = System.getenv("SHELLY_TEST_PIN")
        assumeNotNull(user, address, pin)
        val repo = DeviceShellRepository(RuntimeEnvironment.getApplication())
        val host = Host("test", "Test", address!!, 2222, user!!, AuthType.TAILSCALE, os = OsType.UBUNTU)
        val confirm: ConfirmHost = { it.fingerprint == pin }
        repo.upsertHost(host, null)
        (repo.aiStore as LocalShellStore).saveFingerprint("[$address]:2222", pin!!)
        fun elapsed(start: Long) = (System.nanoTime() - start) / 1_000_000
        runBlocking {
            val start = System.nanoTime()
            repo.openTerminal(host.id, confirm).use { first ->
                println("First shell ms " + elapsed(start))
                val again = System.nanoTime()
                repo.openTerminal(host.id, confirm).use {
                    println("Second shell ms " + elapsed(again))
                    first.close()
                    it.send("printf 'ready\\n'\r".toByteArray())
                }
            }
            repo.ssh.connect(host.id, confirm).use { chain ->
                // A stub avoids touching live panes while measuring SSH command round trips.
                val pane = AgentPane("42", "%1", "test", "", false, "/", "", AgentKind.Claude)
                val stub = "tmux() { case \$1 in display-message) echo 1;; *) echo \"\$1\";; esac; }; "
                val reset = TmuxRuntime.unscroll(pane)
                val combined = TmuxRuntime.bringUp(pane)
                val splitStart = System.nanoTime()
                val resetResult = chain.execute(hostShell(stub + reset))
                val selectResult = chain.execute(hostShell(stub + combined.removePrefix(reset)))
                println("Agent split ms " + elapsed(splitStart))
                val combinedStart = System.nanoTime()
                val result = chain.execute(hostShell(stub + combined))
                println("Agent combined ms " + elapsed(combinedStart))
                check(result.exit == 0 && result.output == resetResult.output + "\n" + selectResult.output)
                check(result.output.lines() == listOf("send-keys", "select-window", "select-pane"))
                val git = GitRepo(".") { command, seconds -> chain.execute(command, seconds) }
                println("Git status returned, repository present " + (git.status() != null))
            }
            try {
                repeat(2) {
                    val begin = System.nanoTime()
                    repo.browse(host.id, "", confirm)
                    println("Directory read ms " + elapsed(begin))
                }
            } finally { repo.invalidateConnections() }
        }
    }
}
