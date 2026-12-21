package com.freevault.app.security

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID

object DevicePairing {
    private const val PREFS = "freevault_devices"
    private const val DEVICES = "paired_devices"
    private const val PENDING = "pending_pairing"

    data class Device(val id: String, val name: String, val pairedAt: Long, val thisDevice: Boolean = false)
    data class Request(val code: String, val deviceName: String, val expiresAt: Long) {
        fun qrText(): String = "freevault-pair://approve?code=$code&device=${Base64.encodeToString(deviceName.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)}&expires=$expiresAt"
    }

    fun makeRequest(context: Context, deviceName: String): Request {
        val random = ByteArray(24).also(SecureRandom()::nextBytes)
        val code = Base64.encodeToString(random, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        random.fill(0)
        val request = Request(code, deviceName, System.currentTimeMillis() + 5 * 60_000L)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PENDING, request.qrText()).apply()
        return request
    }

    fun approve(context: Context, qrText: String, approvedBy: String): Device {
        val uri = android.net.Uri.parse(qrText)
        require(uri.scheme == "freevault-pair" && uri.host == "approve") { "This is not a FreeVault pairing QR" }
        val code = uri.getQueryParameter("code") ?: error("Pairing QR is missing its code")
        require(code.length >= 24) { "Pairing code is invalid" }
        val expiry = uri.getQueryParameter("expires")?.toLongOrNull() ?: error("Pairing QR expiry is missing")
        require(expiry > System.currentTimeMillis()) { "Pairing QR expired. Ask the other device for a new code." }
        val encodedName = uri.getQueryParameter("device") ?: error("Device name is missing")
        val name = runCatching { String(Base64.decode(encodedName, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)) }
            .getOrElse { "New device" }
        val device = Device(UUID.randomUUID().toString(), name, System.currentTimeMillis())
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val list = devices(context).toMutableList()
        list.removeAll { it.name == name }
        list.add(device)
        prefs.edit().putString(DEVICES, JSONArray().apply {
            list.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("pairedAt", it.pairedAt)) }
        }.toString()).remove(PENDING).apply()
        return device
    }

    fun devices(context: Context): List<Device> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(DEVICES, "[]") ?: "[]"
        return runCatching {
            val json = JSONArray(raw)
            (0 until json.length()).map { index -> json.getJSONObject(index).let { Device(it.getString("id"), it.getString("name"), it.getLong("pairedAt")) } }
        }.getOrDefault(emptyList())
    }

    fun revoke(context: Context, deviceId: String) {
        val retained = devices(context).filterNot { it.id == deviceId }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(DEVICES, JSONArray().apply {
            retained.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("pairedAt", it.pairedAt)) }
        }.toString()).apply()
    }
}
