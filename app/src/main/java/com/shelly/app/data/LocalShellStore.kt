package com.shelly.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal interface AiStore {
    fun aiConfig(): AiConfig
    fun hasAiKey(): Boolean
    fun aiKey(endpoint: String): String
    /** A null replacement keeps the current key for the same endpoint only. */
    fun saveAi(config: AiConfig, replacement: String?)
}

internal class LocalShellStore(
    context: Context,
    private val encryptionKey: () -> SecretKey = ::androidKey,
) : AiStore {
    internal val chats = ChatStore({ java.io.File(context.noBackupFilesDir, "chats") }, ::seal, ::unseal)
    internal val prefs = context.getSharedPreferences("shelly", Context.MODE_PRIVATE)

    /**
     * Decrypted notes, so screens that read a note while composing don't pay a Keystore decryption each time.
     * API tokens are never cached; they are read only when a request is made.
     */
    private val notes = object : android.util.LruCache<String, String>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: String) = 64 + 2 * (key.length + value.length)
    }
    private var extraKeys: MutableSet<String>? = null
    internal var invalidateConnections: () -> Unit = {}

    private fun cacheNote(key: String, value: String) {
        if (!key.startsWith("token.") && value.length <= 32_768) notes.put(key, value)
    }

    fun note(key:String):String {
        notes.get(key)?.let { return it }
        val encrypted = prefs.getString("extra.$key", null) ?: return ""
        val value = decrypt("extra.$key")?.decodeToString().orEmpty()
        synchronized(this) {
            if (prefs.getString("extra.$key", null) == encrypted) cacheNote(key, value)
        }
        return value
    }
    @Synchronized fun note(key:String,value:String) {
        val k="extra.$key"
        notes.remove(key)
        save(if(value.isEmpty()) prefs.edit().remove(k) else prefs.edit().putString(k,encrypt(k,value.toByteArray())))
        extraKeys?.let { if (value.isEmpty()) it.remove(key) else it.add(key) }
        cacheNote(key, value)
        if (key.startsWith("auth.") || key.startsWith("proxy.") || key.startsWith("cert.")) invalidateConnections()
    }

    /** Drops cached notes after preferences change underneath the store, as a restore does. */
    @Synchronized internal fun forgetNotes() { notes.evictAll(); extraKeys = null; invalidateConnections() }
    @Synchronized fun extras(): List<String> {
        val keys = extraKeys ?: prefs.all.keys.asSequence().filter { it.startsWith("extra.") }
            .map { it.removePrefix("extra.") }.toMutableSet().also { extraKeys = it }
        return keys.toList()
    }
    private val pins = MutableStateFlow(readKnownHosts())
    val knownHosts = pins.asStateFlow()

    override fun aiConfig() = AiConfig(
        enabled = prefs.getBoolean("ai.enabled", false),
        endpoint = prefs.getString("ai.endpoint", null) ?: AiConfig().endpoint,
        model = prefs.getString("ai.model", null).orEmpty(),
        instructions = prefs.getString("ai.instructions", null).orEmpty(),
        stream = prefs.getBoolean("ai.stream", true),
        showRun = prefs.getBoolean("ai.showRun", false),
        autoAttach = prefs.getBoolean("ai.autoAttach", true),
        agent = prefs.getBoolean("ai.agent", false),
    )

    override fun hasAiKey() = prefs.contains("ai.key")

    @Synchronized
    override fun aiKey(endpoint: String): String {
        val saved = aiConfig()
        if (!saved.enabled || saved.endpoint != endpoint) return ""
        val bytes = decrypt("ai.key") ?: return ""
        return try { bytes.decodeToString() } finally { bytes.fill(0) }
    }

    @Synchronized
    override fun saveAi(config: AiConfig, replacement: String?) {
        val edit = prefs.edit().putBoolean("ai.enabled", config.enabled)
            .putString("ai.endpoint", config.endpoint).putString("ai.model", config.model)
            .putString("ai.instructions", config.instructions).putBoolean("ai.stream", config.stream)
            .putBoolean("ai.showRun", config.showRun)
            .putBoolean("ai.autoAttach", config.autoAttach)
            .putBoolean("ai.agent", config.agent)
        if (!replacement.isNullOrBlank()) {
            val bytes = replacement.encodeToByteArray()
            try { edit.putString("ai.key", encrypt("ai.key", bytes)) } finally { bytes.fill(0) }
        } else if (replacement != null || config.endpoint != aiConfig().endpoint) {
            edit.remove("ai.key")
        }
        save(edit)
    }

    fun hosts(): List<Host> = readList("hosts") { json ->
        Host(
            id = json.getString("id"),
            label = json.getString("label"),
            address = json.getString("address"),
            port = json.getInt("port"),
            username = json.getString("username"),
            authType = AuthType.valueOf(json.getString("authType")),
            keyId = json.optionalString("keyId"),
            group = json.getString("group"),
            tags = json.getJSONArray("tags").let { tags -> List(tags.length()) { tags.getString(it) } },
            os = OsType.valueOf(json.getString("os")),
            detectedOs = OsType.entries.find { it.name == json.optString("detectedOs") && it != OsType.AUTO },
            lastConnected = json.optionalString("lastConnected"),
            lastConnectedAt = json.optLong("lastConnectedAt"),
            jumpHostId = json.optionalString("jumpHostId"),
            startupCommand = json.getString("startupCommand"),
            keepAliveSec = json.getInt("keepAliveSec"),
            agentForwarding = json.getBoolean("agentForwarding"),
            favorite = json.optBoolean("favorite", false),
        )
    }

    fun keys(): List<SshKey> = readList("keys") { json ->
        SshKey(
            json.getString("id"), json.getString("name"), json.getString("type"), json.getInt("bits"),
            json.getString("fingerprint"), json.getString("createdAt"), json.getBoolean("hasPassphrase"),
            json.getString("publicKey"),
        )
    }

    fun settings(): AppSettings {
        val json = JSONObject(prefs.getString("settings", "{}")!!)
        return AppSettings(
            biometric = json.optBoolean("biometric", false),
            strictHostKeys = json.optBoolean("strictHostKeys", true),
            keepAwake = json.optBoolean("keepAwake", true),
            haptics = json.optBoolean("haptics", false),
            fontSize = terminalFontSize(json.optDouble("fontSize", DefaultTerminalFont.toDouble()).toFloat()),
            scheme = json.optString("scheme", "Midnight"),
            fontId = json.optString("fontId", "system"),
            backgroundSessions = json.optBoolean("backgroundSessions", true),
            recordHistory = json.optBoolean("recordHistory", true),
            accent = json.optString("accent", "Sky"),
            appearance = json.optString("appearance", "System"),
            appMotion = AppMotion.entries.find { it.name == json.optString("appMotion") } ?: AppMotion.Smooth,
            reduceTransparency = json.optBoolean("reduceTransparency", false),
            workspace = WorkspaceSettings.decode(json.optJSONObject("workspace")),
            background = AppBackground.from(json.optString("background")),
            backgroundIntensity = json.optInt("backgroundIntensity", AppBackground.InitialIntensity).coerceIn(10, 100),
            backgroundColor = BackgroundColor.from(json.optString("backgroundColor")),
            patternSize = PatternSize.from(json.optString("patternSize")),
        )
    }

    fun saveSettings(settings: AppSettings) {
        val editor = prefs.edit().putString("settings", JSONObject()
        .put("biometric", settings.biometric).put("strictHostKeys", settings.strictHostKeys)
        .put("keepAwake", settings.keepAwake).put("haptics", settings.haptics)
        .put("fontSize", terminalFontSize(settings.fontSize).toDouble()).put("scheme", settings.scheme)
        .put("fontId", settings.fontId).put("backgroundSessions", settings.backgroundSessions)
        .put("recordHistory", settings.recordHistory).put("accent", settings.accent)
        .put("reduceTransparency", settings.reduceTransparency)
        .put("appearance", settings.appearance)
        .put("appMotion", settings.appMotion.name)
        .put("background", settings.background.id)
        .put("backgroundIntensity", settings.backgroundIntensity)
        .put("backgroundColor", settings.backgroundColor.id).put("patternSize", settings.patternSize.id)
        .put("workspace", settings.workspace.encode()).toString())
        val previous = settings()
        if (previous.biometric != settings.biometric || previous.strictHostKeys != settings.strictHostKeys) {
            save(editor)
            invalidateConnections()
        } else editor.apply()
    }

    fun saveHosts(hosts: List<Host>, credentialId: String? = null, password: String? = null, removePassword: Boolean = false) {
        val json = JSONArray(hosts.map { h ->
            JSONObject().put("id", h.id).put("label", h.label).put("address", h.address).put("port", h.port)
                .put("username", h.username).put("authType", h.authType.name).put("keyId", h.keyId)
                .put("group", h.group).put("tags", JSONArray(h.tags)).put("os", h.os.name).put("detectedOs", h.detectedOs?.name)
                .put("lastConnected", h.lastConnected).put("lastConnectedAt", h.lastConnectedAt).put("jumpHostId", h.jumpHostId)
                .put("startupCommand", h.startupCommand).put("keepAliveSec", h.keepAliveSec)
                .put("agentForwarding", h.agentForwarding).put("favorite", h.favorite)
        })
        val editor = prefs.edit().putString("hosts", json.toString())
        if (credentialId != null) {
            val entry = "password:$credentialId"
            if (removePassword) editor.remove(entry)
            else if (password != null) {
                val bytes = password.toByteArray()
                try { editor.putString(entry, encrypt(entry, bytes)) } finally { bytes.fill(0) }
            }
        }
        if (credentialId == null) editor.apply() else {
            save(editor)
            invalidateConnections()
        }
    }

    fun saveKeys(keys: List<SshKey>, id: String, material: ByteArray? = null, passphrase: ByteArray? = null) {
        val json = JSONArray(keys.map { k ->
            JSONObject().put("id", k.id).put("name", k.name).put("type", k.type).put("bits", k.bits)
                .put("fingerprint", k.fingerprint).put("createdAt", k.createdAt)
                .put("hasPassphrase", k.hasPassphrase).put("publicKey", k.publicKey)
        })
        val editor = prefs.edit().putString("keys", json.toString())
        val keyEntry = "key:$id"
        val passEntry = "passphrase:$id"
        if (material == null) editor.remove(keyEntry).remove(passEntry)
        else {
            editor.putString(keyEntry, encrypt(keyEntry, material))
            if (passphrase != null) editor.putString(passEntry, encrypt(passEntry, passphrase))
        }
        save(editor)
        invalidateConnections()
    }

    fun hasPassword(id: String) = prefs.contains("password:$id")
    fun password(id: String) = decrypt("password:$id")
    fun privateKey(id: String) = decrypt("key:$id")
    fun passphrase(id: String) = decrypt("passphrase:$id")

    fun snippets(): List<Snippet> {
        val bytes = decrypt("snippets") ?: return emptyList()
        try {
            val array = JSONArray(bytes.toString(Charsets.UTF_8))
            return List(array.length()) { index ->
                val row = array.getJSONObject(index)
                Snippet(row.getString("id"), row.getString("title"), row.getString("command"),row.optString("folder"),row.optString("tags"),row.optBoolean("favorite"))
            }
        } finally {
            bytes.fill(0)
        }
    }

    fun saveSnippets(snippets: List<Snippet>) {
        val bytes = JSONArray(snippets.map {
            JSONObject().put("id", it.id).put("title", it.title).put("command", it.command).put("folder",it.folder).put("tags",it.tags).put("favorite",it.favorite)
        }).toString().toByteArray()
        try {
            save(prefs.edit().putString("snippets", encrypt("snippets", bytes)))
        } finally {
            bytes.fill(0)
        }
    }

    fun history(): List<CommandRecord> {
        val bytes = decrypt("history") ?: return emptyList()
        try {
            val array = JSONArray(bytes.toString(Charsets.UTF_8))
            return List(array.length()) { index ->
                val row = array.getJSONObject(index)
                CommandRecord(
                    row.getString("id"), row.getString("hostId"), row.getString("hostLabel"), row.getString("command"),
                    row.getLong("at"), runCatching { CommandSource.valueOf(row.getString("source")) }.getOrDefault(CommandSource.TYPED),
                )
            }
        } finally {
            bytes.fill(0)
        }
    }

    fun saveHistory(history: List<CommandRecord>) {
        val bytes = JSONArray(history.map {
            JSONObject().put("id", it.id).put("hostId", it.hostId).put("hostLabel", it.hostLabel)
                .put("command", it.command).put("at", it.at).put("source", it.source.name)
        }).toString().toByteArray()
        try {
            save(prefs.edit().putString("history", encrypt("history", bytes)))
        } finally {
            bytes.fill(0)
        }
    }

    fun fingerprint(endpoint: String): String? = prefs.getString("host-key:$endpoint", null)

    @Synchronized
    fun saveFingerprint(endpoint: String, fingerprint: String) {
        save(prefs.edit().putString("host-key:$endpoint", fingerprint))
        invalidateConnections()
        pins.value = (pins.value.filterNot { it.endpoint == endpoint } + KnownHost(endpoint, fingerprint))
            .sortedBy(KnownHost::endpoint)
    }

    @Synchronized
    fun forgetHost(endpoint: String) {
        save(prefs.edit().remove("host-key:$endpoint"))
        invalidateConnections()
        pins.value = pins.value.filterNot { it.endpoint == endpoint }
    }

    private fun readKnownHosts(): List<KnownHost> {
        // Index both namespaces with the same startup snapshot.
        val keys = mutableSetOf<String>()
        val hosts = mutableListOf<KnownHost>()
        for ((key, value) in prefs.all) {
            if (key.startsWith("extra.")) keys.add(key.removePrefix("extra."))
            if (key.startsWith("host-key:") && value is String)
                hosts.add(KnownHost(key.removePrefix("host-key:"), value))
        }
        extraKeys = keys
        return hosts.sortedBy(KnownHost::endpoint)
    }

    private fun <T> readList(name: String, read: (JSONObject) -> T): List<T> {
        val array = JSONArray(prefs.getString(name, "[]"))
        return List(array.length()) { read(array.getJSONObject(it)) }
    }

    private fun JSONObject.optionalString(name: String) = if (isNull(name)) null else getString(name)

    private fun save(editor: android.content.SharedPreferences.Editor) {
        check(editor.commit()) { "Could not save Shelly data on this device." }
    }

    internal fun encrypt(entry: String, plaintext: ByteArray): String = Base64.encodeToString(seal(entry, plaintext), Base64.NO_WRAP)

    private fun seal(entry: String, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        cipher.updateAAD(entry.toByteArray())
        return cipher.iv + cipher.doFinal(plaintext)
    }

    internal fun decrypt(entry: String): ByteArray? {
        val value = prefs.getString(entry, null) ?: return null
        return unseal(entry, Base64.decode(value, Base64.NO_WRAP))
    }

    private fun unseal(entry: String, bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(entry.toByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12)
    }
}


@Volatile private var cachedKey: SecretKey? = null

/** The key handle is cached: loading AndroidKeyStore is a binder call, and every encrypt and decrypt needs it. */
@Synchronized
private fun androidKey(): SecretKey {
    cachedKey?.let { return it }
    return loadAndroidKey().also { cachedKey = it }
}

private fun loadAndroidKey(): SecretKey {
    val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val alias = "shelly-credentials"
    (keystore.getKey(alias, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
    return generator.generateKey()
}
