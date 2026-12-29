package com.shelly.app

import com.shelly.app.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Needs tools/tailscale_fixture.py running and SHELLY_TAILSCALE_FIXTURE set. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TailscaleLoginTest {
    private lateinit var repo: DeviceShellRepository
    private val trust: ConfirmHost = { true }
    private fun host(user: String) = Host("ts", "Studio", "127.0.0.1", 39473, user, AuthType.TAILSCALE)

    @Before fun start() {
        Assume.assumeNotNull(System.getenv("SHELLY_TAILSCALE_FIXTURE"))
        repo = DeviceShellRepository(RuntimeEnvironment.getApplication())
    }

    @Test fun signsInWithoutASecret() = runBlocking {
        repo.upsertHost(host("agent"), null)
        repo.ssh.connect("ts", trust).use { assertEquals("ok", it.execute("printf ok").output) }
    }

    @Test fun unsavedDetailsCanBeTested() = runBlocking {
        repo.testHost(host("agent"), null, trust)
        assertTrue(repo.hosts.value.isEmpty())
    }

    @Test fun jumpsThroughATailscaleHost() = runBlocking {
        // The fixture refuses forwarding, so reaching the refusal proves the first hop signed in.
        repo.upsertHost(host("agent"), null)
        val failure = runCatching { repo.testHost(host("agent").copy(id = "next", jumpHostId = "ts"), null, trust) }.exceptionOrNull()
        assertNotNull(failure)
        assertFalse(failure!!.message.orEmpty().contains("did not let"))
    }

    @Test fun waitsForApprovalInTheBrowser() = runBlocking {
        val login = async { repo.testHost(host("check"), null, trust) }
        val shown = withTimeout(10_000) { TailscaleApprovals.active.first { it.isNotEmpty() } }.single()
        assertEquals("https://login.tailscale.com/a/test123", shown.url)
        assertEquals("login.tailscale.com", shown.domain)
        withTimeout(30_000) { login.await() }
        assertTrue(TailscaleApprovals.active.value.isEmpty())
    }

    @Test fun refusalExplainsWhatToCheck() = runBlocking {
        val failure = runCatching { repo.testHost(host("denied"), null, trust) }.exceptionOrNull()
        assertTrue(failure?.message, failure?.message.orEmpty().contains("tailscale set --ssh"))
    }

    @Test fun cancelingEndsTheWaitAtOnce() = runBlocking {
        for (fromDialog in listOf(true, false)) {
            val login = async(SupervisorJob()) { repo.testHost(host("hold"), null, trust) }
            val shown = withTimeout(10_000) { TailscaleApprovals.active.first { it.isNotEmpty() } }.single()
            if (fromDialog) shown.cancel() else login.cancel()
            val failure = withTimeout(3_000) { runCatching { login.await() }.exceptionOrNull() }
            if (fromDialog) assertEquals("Sign-in was canceled.", failure?.message)
            else assertTrue(failure is CancellationException)
            withTimeout(3_000) { TailscaleApprovals.active.first { it.isEmpty() } }
        }
    }
}
