package com.shelly.app

import com.shelly.app.data.*
import javax.crypto.KeyGenerator
import kotlinx.coroutines.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TailscaleTest {
    private val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val store by lazy { LocalShellStore(RuntimeEnvironment.getApplication()) { aes } }
    private val server = MockWebServer()
    private var now = 1_000_000L
    private val tailnet by lazy { Tailnet(store, TailscaleClient(server.url("/api/v2/"))) { now } }
    private val list = """{"devices":[
        {"nodeId":"n1","name":"studio.tail1.ts.net","addresses":["fd7a:115c::1","100.64.0.5"],"os":"linux","authorized":true,"sshEnabled":true,"connectedToControl":true},
        {"nodeId":"n2","name":"desk.tail1.ts.net","addresses":["100.64.0.6"],"os":"windows","authorized":true,"connectedToControl":false},
        {"nodeId":"n3","name":"pixel.tail1.ts.net","addresses":["100.64.0.7"],"os":"android","authorized":true},
        {"nodeId":"n4","name":"new.tail1.ts.net","addresses":["100.64.0.8"],"os":"linux","authorized":false},
        {"nodeId":"n5","name":"closed.tail1.ts.net","addresses":["100.64.0.9"],"os":"linux","authorized":true,"blocksIncomingConnections":true},
        {"nodeId":"n6","name":"none.tail1.ts.net","addresses":[],"os":"linux","authorized":true}]}"""

    @After fun stop() = server.shutdown()

    @Test fun keepsOnlyDevicesThatCanBeServers() {
        val devices = parseTailnet(list)
        assertEquals(listOf("desk", "studio"), devices.map { it.name })
        val studio = devices.last()
        assertEquals("100.64.0.5", studio.address)
        assertTrue(studio.ssh && studio.online == true)
        assertFalse(devices.first().ssh)
        assertTrue(studio.isSaved(listOf(Host("a", "x", "Studio.tail1.ts.net"))))
        assertFalse(studio.isSaved(listOf(Host("a", "x", "100.64.0.6"))))
        val host = studio.toHost("alex")
        assertEquals("alex@100.64.0.5:22", host.endpoint)
        assertEquals(AuthType.TAILSCALE, host.authType)
        assertThrows(TailscaleError::class.java) { parseTailnet("<html>") }
    }

    @Test fun hidesBrowserSshConsolesButKeepsOfflineServers() {
        val devices = parseTailnet("""{"devices":[
            {"name":"tailscale-ssh-console-a","addresses":["100.64.0.10"],"os":"js","connectedToControl":false},
            {"name":"tailscale-ssh-console-b","addresses":["100.64.0.11"],"os":"JS","connectedToControl":true},
            {"name":"wsl-pc","addresses":["100.64.0.12"],"os":"linux","connectedToControl":false}
        ]}""")
        assertEquals(listOf("wsl-pc"), devices.map { it.name })
    }

    @Test fun connectsThenRefreshesOnlyWhenStale() = runBlocking {
        server.enqueue(MockResponse().setBody(list))
        tailnet.connect(" tskey-api-secret ", TailnetConfig("alex", ""))
        val request = server.takeRequest()
        assertEquals("/api/v2/tailnet/-/devices?fields=all", request.path)
        assertEquals("Bearer tskey-api-secret", request.getHeader("Authorization"))
        assertEquals(2, tailnet.state.value.devices.size)
        assertEquals("alex", tailnet.config().username)
        assertTrue(store.prefs.all.values.none { it.toString().contains("tskey") })
        tailnet.refresh()
        assertEquals(1, server.requestCount)
        now += 61_000
        server.enqueue(MockResponse().setResponseCode(401))
        tailnet.refresh()
        // A failed refresh keeps the last list on screen.
        assertEquals(2, tailnet.state.value.devices.size)
        assertTrue(tailnet.state.value.error.orEmpty().contains("expired"))
        assertTrue(Tailnet(store).state.value.connected)
        tailnet.disconnect()
        assertFalse(tailnet.state.value.connected)
        assertEquals("", store.note(TailscaleKeyNote))
    }

    @Test fun rejectedKeysAreNeverSaved() = runBlocking {
        for ((code, words) in mapOf(401 to "did not accept", 403 to "not allowed", 404 to "not found", 429 to "Too many", 302 to "302", 500 to "500")) {
            server.enqueue(MockResponse().setResponseCode(code).setHeader("Location", "/elsewhere"))
            val failure = runCatching { tailnet.connect("tskey-api-x", TailnetConfig(tailnet = "a/b")) }.exceptionOrNull()
            assertTrue("$code: ${failure?.message}", failure?.message.orEmpty().contains(words))
            assertEquals("/api/v2/tailnet/a%2Fb/devices?fields=all", server.takeRequest().path)
        }
        for (wrong in listOf("", "tskey-auth-x", "tskey-client-x", "tskey-api-\n1"))
            assertTrue(runCatching { tailnet.connect(wrong, TailnetConfig()) }.exceptionOrNull() is TailscaleError)
        assertEquals(6, server.requestCount)
        assertFalse(tailnet.state.value.connected)
        assertFalse(TailscaleKeyNote in store.extras())
    }

    @Test fun backupHoldsTheKeyOnlyWithApiKeys() {
        store.note(TailscaleKeyNote, "tskey-api-secret")
        store.note("tailscale", """{"username":"alex"}""")
        store.saveHosts(listOf(Host("a", "Studio", "100.64.0.5", authType = AuthType.TAILSCALE)))
        val plain = store.prepareBackup(store.export(true, true, false))
        assertFalse("extra.$TailscaleKeyNote" in plain)
        assertTrue("extra.tailscale" in plain)
        val full = store.prepareBackup(store.export(false, false, true))
        store.note(TailscaleKeyNote, "")
        store.applyBackup(full)
        assertEquals("tskey-api-secret", store.note(TailscaleKeyNote))
        assertEquals(AuthType.TAILSCALE, store.hosts().single().authType)
    }

    @Test fun hostsSavedByOlderVersionsStillLoad() {
        store.saveHosts(listOf(Host("a", "Old", "old.test", jumpHostId = "b"), Host("b", "Jump", "jump.test", authType = AuthType.PASSWORD)))
        val saved = store.prefs.getString("hosts", null)!!
        assertEquals("KEY", JSONArray(saved).getJSONObject(0).getString("authType"))
        assertEquals("b", store.hosts().first().jumpHostId)
        val repo = DeviceShellRepository(RuntimeEnvironment.getApplication())
        repo.upsertHost(Host("c", "Studio", "100.64.0.5", authType = AuthType.TAILSCALE), null)
        assertFalse(repo.hasPassword("c"))
    }

    @Test fun findsTheApprovalLink() {
        assertEquals("https://login.tailscale.com/a/1", approvalLink("# To authenticate, visit: https://login.tailscale.com/a/1.\n"))
        for (text in listOf(null, "", "Welcome", "http://plain.test", "https://user:pass@evil.test/")) assertNull(approvalLink(text))
    }

    @Test fun jumpChoicesNeverLoop() {
        val hosts = listOf(Host("a", "a", "a"), Host("b", "b", "b", jumpHostId = "a"), Host("c", "c", "c", jumpHostId = "b"), Host("d", "d", "d"))
        assertEquals(listOf("d"), jumpCandidates(hosts, "a").map { it.id })
        assertEquals(listOf("a", "b", "d"), jumpCandidates(hosts, "c").map { it.id })
        assertEquals(4, jumpCandidates(hosts, "new").size)
    }

    @Test fun savedPasswordIsNotOfferedToAnotherServer() = runBlocking {
        store.saveHosts(listOf(Host("a", "a", "127.0.0.1", 1, authType = AuthType.PASSWORD)), "a", "secret")
        val ssh = SshConnection(store, store::hosts) { true }
        val failure = runCatching { ssh.connectDraft(Host("a", "a", "127.0.0.2", 1, authType = AuthType.PASSWORD), null) { true } }.exceptionOrNull()
        assertEquals("Enter the SSH password.", failure?.message)
    }
}
