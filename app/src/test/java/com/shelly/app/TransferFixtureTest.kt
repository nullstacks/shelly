package com.shelly.app

import com.shelly.app.data.*
import javax.crypto.KeyGenerator
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TransferFixtureTest {
    @Test
    fun passwordTransfers() {
        val folder = System.getenv("SHELLY_TRANSFER_FIXTURE")
        Assume.assumeNotNull(folder)
        val fixture = java.io.File(folder!!)
        val pin = fixture.resolve("pin").readText().trim()
        val context = RuntimeEnvironment.getApplication()
        val repo = DeviceShellRepository(context)
        val store = repo.aiStore as LocalShellStore
        val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        LocalShellStore::class.java.getDeclaredField("encryptionKey").apply {
            isAccessible = true
            set(store, { aes })
        }
        runBlocking {
            val h = Host("qa", "Fixture", "127.0.0.1", 39472, "agent", AuthType.PASSWORD)
            val trust: ConfirmHost = { it.fingerprint == pin }
            repo.upsertHost(h, "shelly11")
            repo.ssh.connect(h.id, trust).use { shell ->
                try {
                    // Start with an already trusted host. Tabs share SSH, never their PTYs.
                    val first = repo.openTerminal(h.id, trust) as SshTerminal
                    first.use {
                        val second = repo.openTerminal(h.id, trust) as SshTerminal
                        second.use {
                            val transport = first.withSftp { session }
                            assertSame(transport, second.withSftp { session })
                            first.close()
                            assertSame(transport, second.withSftp { session })
                            val initial = repo.browse(h.id, "/", trust)
                            assertEquals(initial, repo.browse(h.id, "/", trust))
                            assertNotNull(repo.snapshots.folder(h.id, "/"))
                            repo.upsertHost(h, "shelly11")
                            assertNull(repo.snapshots.folder(h.id, "/"))
                            (repo.openTerminal(h.id, trust) as SshTerminal).use { third ->
                                assertNotSame(transport, third.withSftp { session })
                            }
                            assertTrue(transport.isConnected)
                        }
                    }
                    assertFalse(repo.host(h.id)!!.online)
                    repeat(2) {
                        val port = shell.session.setPortForwardingL("127.0.0.1", 0, "127.0.0.1", h.port)
                        java.net.Socket("127.0.0.1", port).use {
                            it.soTimeout = 5000
                            assertTrue(it.getInputStream().bufferedReader().readLine().startsWith("SSH-"))
                        }
                        shell.session.delPortForwardingL("127.0.0.1", port)
                    }
                    val data = ByteArray(512 * 1024) { (it * 31).toByte() }
                    val prefix = "/" + java.util.UUID.randomUUID()
                    (1..3).map { index -> async(Dispatchers.IO) {
                        val path = "$prefix-$index"
                        var paused = false
                        repo.upload(h.id, "/", path, { data.inputStream() }, trust) {
                            if (!paused && index == 1) {
                                paused = true
                                Thread.sleep(250)
                            }
                            true
                        }.getOrThrow()
                        if (index == 1) assertTrue(paused)
                        val sink = java.io.ByteArrayOutputStream()
                        repo.download(h.id, path, { sink }, trust)
                        assertArrayEquals(data, sink.toByteArray())
                        val original = repo.readSample(h.id, path, 64, trust)
                        repo.writeFile(h.id, "/", path, byteArrayOf(1), original.version, trust)
                        val conflict = runCatching {
                            repo.writeFile(h.id, "/", path, data, original.version, trust)
                        }.exceptionOrNull()
                        assertTrue(conflict is RemoteFileChangedException)
                        repo.delete(h.id, "/", path, trust)
                    } }.awaitAll()
                    val cancelled = runCatching {
                        repo.upload(h.id, "/", prefix, { data.inputStream() }, trust) { false }.getOrThrow()
                    }
                    assertTrue(cancelled.isFailure)
                    assertFalse(repo.browse(h.id, "/", trust).files.any { "/" + it.name == prefix })
                    val old = repo.sftp(h.id, trust) { session }
                    repo.upsertHost(h, "incorrect")
                    assertTrue(runCatching { repo.browse(h.id, "/", trust) }.isFailure)
                    repo.upsertHost(h, "shelly11")
                    assertNotSame(old, repo.sftp(h.id, trust) { session })
                    repo.forgetHost(repo.knownHosts.value.single().endpoint)
                    var prompted = false
                    assertTrue(runCatching {
                        repo.browse(h.id, "/") { prompted = true; false }
                    }.isFailure)
                    assertTrue(prompted)
                    repo.browse(h.id, "/", trust)
                    repo.importKey("Fixture", fixture.resolve("user").readBytes(), "")
                    val key = repo.keys.value.single()
                    store.note("cert." + key.id, fixture.resolve("user-cert.pub").readText().trim())
                    val certHost = h.copy(id = "cert", authType = AuthType.KEY, keyId = key.id)
                    repo.upsertHost(certHost, null)
                    repo.ssh.connect(certHost.id, trust).use {
                        assertEquals("ok", it.execute("printf ok").output)
                    }
                    val failure = runCatching { repo.readSample(h.id, "/stall", 10, trust) }.exceptionOrNull()
                    assertTrue(failure.toString(), failure is java.net.SocketTimeoutException)
                    assertEquals("ok", shell.execute("printf ok").output)
                } finally {
                    repo.fileConnections.invalidate()
                }
            }
        }
    }
}
