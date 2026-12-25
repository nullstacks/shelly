package com.shelly.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** Benchmark builds only: fills a new install with sample hosts and a detailed background before the app starts. */
class SeedProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val prefs = context!!.getSharedPreferences("shelly", Context.MODE_PRIVATE)
        if (prefs.contains("hosts")) return true
        val hosts = JSONArray((1..30).map { index ->
            JSONObject().put("id", "sample-$index").put("label", "Server $index").put("address", "host$index.example.org")
                .put("port", 22).put("username", "alex").put("authType", "PASSWORD").put("group", "Samples")
                .put("tags", JSONArray(listOf("staging"))).put("os", listOf("UBUNTU", "DEBIAN", "RASPI")[index % 3])
                .put("lastConnected", "Today").put("lastConnectedAt", System.currentTimeMillis() - index * 3_600_000L)
                .put("startupCommand", "").put("keepAliveSec", 30).put("agentForwarding", false).put("favorite", index < 4)
        })
        val settings = JSONObject().put("appearance", "Dim").put("accent", "Sky").put("background", "contours")
        prefs.edit().putString("hosts", hosts.toString()).putString("settings", settings.toString()).commit()
        return true
    }

    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<String>?) = 0
}
