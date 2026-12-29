package com.shelly.app.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.json.JSONArray
import org.json.JSONObject

internal object Archive {
    private val magic = "SHELLY01".toByteArray()

    fun seal(data: ByteArray, password: String): ByteArray {
        require(password.length >= 12) { "Use at least 12 characters" }
        val header = magic + ByteArray(28).also { SecureRandom().nextBytes(it) }
        return header + crypt(password, header, data, Cipher.ENCRYPT_MODE)
    }

    fun open(data: ByteArray, password: String): ByteArray {
        require(data.size in 52..16777216 && data.take(8) == magic.toList()) {
            "Invalid backup format"
        }
        return crypt(
            password,
            data.copyOfRange(0, 36),
            data.copyOfRange(36, data.size),
            Cipher.DECRYPT_MODE,
        )
    }

    private fun crypt(password: String, h: ByteArray, data: ByteArray, mode: Int): ByteArray {
        val key = ByteArray(32)
        val chars = password.toCharArray()
        try {
            val kdf = Argon2BytesGenerator()
            kdf.init(
                Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                    .withSalt(h.copyOfRange(8, 24))
                    .withMemoryAsKB(32768)
                    .withIterations(3)
                    .withParallelism(1)
                    .build()
            )
            kdf.generateBytes(chars, key)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, h, 24, 12))
            c.updateAAD(h)
            return c.doFinal(data)
        } finally {
            key.fill(0)
            chars.fill(' ')
        }
    }
}

internal fun protectedField(k: String) =
    k == "snippets" ||
        k == "ai.key" ||
        listOf("password:", "key:", "passphrase:", "extra.").any { k.startsWith(it) }

internal fun allowed(k: String, passwords: Boolean, keys: Boolean, api: Boolean): Boolean =
    when {
        k.startsWith("password:") -> passwords
        k.startsWith("key:") || k.startsWith("passphrase:") || k == "keys" -> keys
        k == "ai.key" || k.startsWith("extra.token.") -> api
        k.startsWith("extra.") ->
            listOf(
                    "sessions",
                    "retry",
                    "keys",
                    "tunnels",
                    "profiles",
                    "follow.",
                    "mosh.",
                    "tailscale",
                    "env.",
                    "proxy.",
                    "provider.",
                    "expiry",
                    "context",
                    "runbooks",
                    "favorites.",
                    "policy.",
                    "cert.",
                    "auth.",
                    "identity.",
                    "prod.",
                    "snippet.",
                )
                .any { k.substring(6).startsWith(it) }
        else ->
            k in
                listOf(
                    "hosts",
                    "settings",
                    "snippets",
                    "ai.enabled",
                    "ai.endpoint",
                    "ai.model",
                    "ai.instructions",
                    "ai.stream",
                    "ai.showRun",
                    "ai.autoAttach",
                )
    }

internal fun LocalShellStore.export(passwords: Boolean, keys: Boolean, api: Boolean): ByteArray {
    val root = JSONObject()
    for ((k, v) in prefs.all) if (allowed(k, passwords, keys, api)) {
        root.put(k, if (protectedField(k)) Base64.encodeToString(decrypt(k), Base64.NO_WRAP) else v)
    }
    if (!keys && root.has("hosts")) {
        val hosts = JSONArray(root.getString("hosts"))
        repeat(hosts.length()) { hosts.getJSONObject(it).remove("keyId") }
        root.put("hosts", hosts.toString())
    }
    return root.toString().toByteArray().also {
        require(it.size < 16777000) { "Backup exceeds 16 MiB" }
    }
}

internal fun LocalShellStore.prepareBackup(raw: ByteArray): Map<String, Any> {
    val json = JSONObject(raw.decodeToString())
    val result = mutableMapOf<String, Any>()
    for (k in json.keys()) {
        require(allowed(k, true, true, true))
        val v = json.get(k)
        result[k] =
            when {
                protectedField(k) -> {
                    val plain = Base64.decode(v as String, Base64.NO_WRAP)
                    try {
                        if (k == "extra.$ShortcutNote" || k == "extra.$AgentShortcutNote") ShortcutLayout.decode(plain.decodeToString())
                        if (k == "snippets") JSONArray(plain.decodeToString())
                        encrypt(k, plain)
                    } finally {
                        plain.fill(0)
                    }
                }
                k in listOf("hosts", "keys") -> {
                    val entries = JSONArray(v as String)
                    val ids = mutableSetOf<String>()
                    repeat(entries.length()) {
                        val entry = entries.getJSONObject(it)
                        require(ids.add(entry.getString("id")))
                        if (k == "hosts") {
                            entry.getString("address")
                            entry.getString("username")
                            require(entry.getInt("port") in 1..65535)
                            AuthType.valueOf(entry.getString("authType"))
                            OsType.valueOf(entry.getString("os"))
                            entry.getString("label")
                            entry.getString("group")
                            entry.getJSONArray("tags")
                            entry.getInt("keepAliveSec")
                            entry.getBoolean("agentForwarding")
                            entry.getString("startupCommand")
                            if (!entry.isNull("keyId"))
                                require(json.has("key:" + entry.getString("keyId")))
                        } else require(json.has("key:" + entry.getString("id")))
                    }
                    v
                }
                k == "settings" ->
                    JSONObject(v as String).put("biometric", settings().biometric).toString()
                k in setOf("ai.enabled", "ai.stream", "ai.showRun", "ai.autoAttach") -> v as Boolean
                else -> v as String
            }
    }
    return result
}

@Synchronized
internal fun LocalShellStore.applyBackup(data: Map<String, Any>) {
    val old = prefs.all.toMap()
    fun commit(values: Map<String, *>): Boolean {
        forgetNotes()
        val edit = prefs.edit()
        prefs.all.keys.filter { allowed(it, true, true, true) }.forEach { edit.remove(it) }
        values.forEach { (k, v) ->
            when (v) {
                is Boolean -> edit.putBoolean(k, v)
                is String -> edit.putString(k, v)
            }
        }
        return edit.commit()
    }
    try {
        check(commit(data))
        hosts()
        keys()
        snippets()
        settings()
        aiConfig()
    } catch (e: Exception) {
        check(commit(old))
        throw e
    }
}
