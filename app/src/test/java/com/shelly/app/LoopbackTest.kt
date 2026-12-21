package com.shelly.app

import com.shelly.app.data.*
import com.shelly.app.ui.navigation.probe
import java.io.File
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
class LoopbackTest {
    @Test
    fun certificateAndFiles() {
        org.junit.Assume.assumeTrue(System.getenv("SHELLY_FIXTURE") != null)
        val dir = System.getenv("SHELLY_FIXTURE")!!
        val context = RuntimeEnvironment.getApplication()
        val repo = DeviceShellRepository(context)
        val store = repo.aiStore as LocalShellStore
        val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        LocalShellStore::class.java.getDeclaredField("encryptionKey").apply {
            isAccessible = true
            set(store, { aes })
        }
        runBlocking {
            repo.importKey("Fixture", File(dir, "user").readBytes(), "")
            val key = repo.keys.value.single()
            val cert = File(dir, "user-cert.pub").readText().trim()
            assertTrue(certificateInfo(cert, key.publicKey).contains("agent"))
            store.note("cert." + key.id, cert)
            val pin =
                sshFingerprint(
                    java.util.Base64.getDecoder()
                        .decode(File(dir, "host.pub").readText().split(" ")[1])
                )
            val h = Host("local", "Local", "127.0.0.1", 39471, "agent", keyId = key.id)
            repo.upsertHost(h, null)
            store.note("token.local", "demo-secret")
            store.saveAi(AiConfig(enabled = true), "api-demo")
            store.saveHosts(listOf(h), h.id, "test-password")
            val workspace = WorkspaceSettings(hidden = setOf(Feature.Monitor), parallel = false)
            store.saveSettings(AppSettings(workspace = workspace, background = AppBackground.CircuitPattern, backgroundIntensity = 66))
            val layout = ShortcutLayout.defaults("F4 Ctrl").place(
                Shortcut("custom:logs","Logs",KeyKind.Insert,"tail ",KeyArea.Menu),KeyArea.Menu,0)
            store.note(ShortcutNote,layout.encode())
            val basic = store.prepareBackup(store.export(false, false, false))
            assertFalse(
                basic.keys.any {
                    it.startsWith("key:") ||
                        it.startsWith("password:") ||
                        it.startsWith("extra.token.") ||
                        it == "ai.key"
                }
            )
            val full = store.prepareBackup(store.export(true, true, true))
            store.saveSettings(AppSettings())
            store.note(ShortcutNote,"")
            store.applyBackup(basic)
            assertEquals(layout,store.shortcuts())
            assertEquals(workspace, store.settings().workspace)
            assertEquals(AppBackground.CircuitPattern, store.settings().background)
            assertEquals(66, store.settings().backgroundIntensity)
            assertNull(store.hosts().single().keyId)
            assertTrue(store.keys().isEmpty())
            assertFalse(store.hasPassword(h.id))
            assertFalse(store.hasAiKey())
            store.applyBackup(full)
            assertEquals(key.id, store.hosts().single().keyId)
            assertEquals("demo-secret", store.note("token.local"))
            assertTrue(store.hasPassword(h.id))
            assertTrue(store.hasAiKey())
            val trust: ConfirmHost = { it.fingerprint == pin }
            // Exercise an interactive PTY as well as the independent exec channel used by runbooks.
            repo.openTerminal(h.id, trust).use { terminal ->
                withTimeout(8000) {
                    while (repo.host(h.id)?.detectedOs == null) kotlinx.coroutines.delay(50)
                }
                assertEquals(repo.host(h.id)?.displayOs, store.hosts().single().detectedOs)
                terminal.resize(80, 30, 800, 500)
                terminal.send("printf 'shelly-%s-test\\n' interactive; exit\r".toByteArray())
                val transcript = withTimeout(10000) {
                    runInterruptible(Dispatchers.IO) { terminal.input.bufferedReader().readText() }
                }
                assertTrue(transcript.contains("shelly-interactive-test"))
            }
            repo.updateSettings(repo.settings.value.copy(recordHistory = true))
            repo.recordCommands(h.id, listOf("first", " private", "", "second"), CommandSource.PASTE)
            assertEquals(listOf("second", "first"), store.history().map { it.command })
            val session = repo.sftp(h.id, trust) { this.session }
            assertSame(session, repo.sftp(h.id, trust) { this.session })
            val link = File(dir, "folder-link")
            java.nio.file.Files.createSymbolicLink(link.toPath(), File(dir).toPath())
            val entry = repo.browse(h.id, dir, trust).files.single { it.name == link.name }
            assertTrue(entry.permissions.startsWith("l"))
            assertFalse(entry.isDir)
            assertTrue(repo.resolveLink(h.id, link.path, entry, trust).isDir)
            link.delete()
            store.note("proxy." + h.id, "")
            assertNotSame(session, repo.sftp(h.id, trust) { this.session })
            val command = com.shelly.app.ui.library.resolve("printf '%s' {{word}}",mapOf("word" to "a'b"))
            assertEquals("a'b",repo.execute(h.id,command).output)
            val path = File(dir, "test-" + java.util.UUID.randomUUID()).path
            repo.upload(h.id, dir, path, { "first".byteInputStream() }, trust).getOrThrow()
            try {
                val original = repo.readSample(h.id, path, 100, trust)
                assertEquals("first", original.bytes.decodeToString())
                repo.writeFile(h.id, dir, path, "second".toByteArray(), original.version, trust)
                assertTrue(
                    runCatching {
                            repo.writeFile(h.id, dir, path, byteArrayOf(), original.version, trust)
                        }
                        .exceptionOrNull() is RemoteFileChangedException
                )
                assertTrue(repo.execute(h.id, probe).output.contains("· CPU counters"))
                repo.ssh.connect(h.id, trust).use {
                    repeat(2) { _ -> assertEquals("ok", it.execute("printf ok").output) }
                    val local = it.session.setPortForwardingL("127.0.0.1", 0, "127.0.0.1", 39471)
                    java.net.Socket("127.0.0.1", local).use { s ->
                        s.soTimeout = 5000
                        assertTrue(
                            s.getInputStream().bufferedReader().readLine().startsWith("SSH-")
                        )
                    }
                    assertFalse(it.disconnected.isCompleted)
                    it.session.disconnect()
                    withTimeout(5000) { it.disconnected.await() }
                }
            } finally {
                repo.delete(h.id, dir, path, trust)
                repo.fileConnections.invalidate()
            }
        }
    }
}
