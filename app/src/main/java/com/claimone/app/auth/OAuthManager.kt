package com.claimone.app.auth

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import com.claimone.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

data class OAuthProfile(
    val platform: String,
    val accountId: String,
    val displayName: String,
    val avatarUrl: String = "",
    val refreshToken: String? = null,
)

/**
 * Official OAuth/OpenID flows launched in Chrome Custom Tabs.
 * No WebView, no cookie access, no password collection.
 */
object OAuthManager {
    private const val REDIRECT_BASE = "claimone://auth"
    private val officialProviders = setOf("Steam", "Epic", "Xbox")

    fun supports(providerName: String): Boolean = officialProviders.any { it.equals(providerName, ignoreCase = true) }

    fun redirectUri(providerName: String): String = "$REDIRECT_BASE/${providerName.lowercase()}"

    private data class Pending(
        val provider: String,
        val state: String?,
        val verifier: String?,
        val tokenEndpoint: String?,
        val clientId: String,
        val redirectUri: String,
    )

    private var pending: Pending? = null

    /** Returns null when the Custom Tab launched, otherwise a user-facing error. */
    fun begin(context: Context, providerName: String): String? {
        val config = platformConfig(providerName) ?: return "Official login not available for $providerName yet"
        if (!supports(config.name)) return "No official OAuth available for ${config.name}"
        val redirect = redirectUri(config.name)
        val url: String = when (config.name) {
            "Steam" -> {
                pending = Pending("Steam", null, null, null, "", redirect)
                Uri.Builder().scheme("https").authority("steamcommunity.com").appendPath("openid").appendPath("login")
                    .appendQueryParameter("openid.ns", "http://specs.openid.net/auth/2.0")
                    .appendQueryParameter("openid.mode", "checkid_setup")
                    .appendQueryParameter("openid.return_to", redirect)
                    .appendQueryParameter("openid.realm", redirect)
                    .appendQueryParameter("openid.identity", "http://specs.openid.net/auth/2.0/identifier_select")
                    .appendQueryParameter("openid.claimed_id", "http://specs.openid.net/auth/2.0/identifier_select")
                    .build().toString()
            }
            "Epic" -> {
                val clientId = BuildConfig.EPIC_CLIENT_ID.trim()
                if (clientId.isBlank()) return "Epic login needs EPIC_CLIENT_ID configured in the build."
                val verifier = randomToken(64)
                val state = randomToken(24)
                pending = Pending("Epic", state, verifier, "https://api.epicgames.dev/epic/oauth/v2/token", clientId, redirect)
                Uri.Builder().scheme("https").authority("www.epicgames.com").appendPath("id").appendPath("authorize")
                    .appendQueryParameter("client_id", clientId)
                    .appendQueryParameter("response_type", "code")
                    .appendQueryParameter("scope", "basic_profile")
                    .appendQueryParameter("redirect_uri", redirect)
                    .appendQueryParameter("state", state)
                    .appendQueryParameter("code_challenge", codeChallenge(verifier))
                    .appendQueryParameter("code_challenge_method", "S256")
                    .build().toString()
            }
            "Xbox" -> {
                val clientId = BuildConfig.MICROSOFT_CLIENT_ID.trim()
                if (clientId.isBlank()) return "Xbox login needs MICROSOFT_CLIENT_ID configured in the build."
                val verifier = randomToken(64)
                val state = randomToken(24)
                pending = Pending("Xbox", state, verifier, "https://login.microsoftonline.com/consumers/oauth2/v2.0/token", clientId, redirect)
                Uri.Builder().scheme("https").authority("login.microsoftonline.com").appendPath("consumers")
                    .appendPath("oauth2").appendPath("v2.0").appendPath("authorize")
                    .appendQueryParameter("client_id", clientId)
                    .appendQueryParameter("response_type", "code")
                    .appendQueryParameter("response_mode", "query")
                    .appendQueryParameter("scope", "XboxLive.signin offline_access openid profile")
                    .appendQueryParameter("redirect_uri", redirect)
                    .appendQueryParameter("state", state)
                    .appendQueryParameter("code_challenge", codeChallenge(verifier))
                    .appendQueryParameter("code_challenge_method", "S256")
                    .build().toString()
            }
            else -> return "Official login not available for ${config.name} yet"
        }
        return try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(url))
            null
        } catch (error: Throwable) {
            pending = null
            "Could not open the official ${config.name} sign-in page: ${error.message ?: "browser unavailable"}"
        }
    }

    /** Opens the platform's official sign-in page in a Custom Tab; never an embedded WebView. */
    fun openOfficialWeb(context: Context, providerName: String): String? {
        val config = platformConfig(providerName) ?: return "No official sign-in page is configured for $providerName"
        if (config.webLoginUrl.isBlank()) return "No official sign-in page is configured for ${config.name}"
        return try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(config.webLoginUrl))
            null
        } catch (error: Throwable) {
            "Could not open the official ${config.name} page: ${error.message ?: "browser unavailable"}"
        }
    }

    suspend fun handleCallback(context: Context, uri: Uri): Result<OAuthProfile> = runCatching {
        val provider = uri.lastPathSegment?.replaceFirstChar { it.uppercase() }
            ?: error("Unknown sign-in response")
        val session = pending?.takeIf { it.provider.equals(provider, ignoreCase = true) }
            ?: error("Sign-in session expired. Go back to Claim One and tap Sign in again.")
        try {
            val error = uri.getQueryParameter("error")
            if (!error.isNullOrBlank()) {
                val description = uri.getQueryParameter("error_description")
                error(description?.takeIf { it.isNotBlank() } ?: if (error == "access_denied") "Sign-in was cancelled" else "Sign-in failed: $error")
            }
            when (session.provider) {
                "Steam" -> withContext(Dispatchers.IO) { completeSteam(context, uri) }
                "Epic", "Xbox" -> withContext(Dispatchers.IO) { completeOAuth(context, session, uri) }
                else -> error("Official login is not available for ${session.provider}")
            }
        } finally {
            pending = null
        }
    }

    private fun completeSteam(context: Context, uri: Uri): OAuthProfile {
        val claimedId = uri.getQueryParameter("openid.claimed_id")
            ?: error("Steam did not return an account ID")
        if (uri.getQueryParameter("openid.mode") != "id_res") error("Steam sign-in was cancelled")
        val steamId = Regex("steamcommunity\\.com/openid/id/(\\d{17})").find(claimedId)?.groupValues?.get(1)
            ?: error("Steam did not return a valid SteamID64")
        val form = uri.queryParameterNames.associateWith { uri.getQueryParameter(it).orEmpty() }.toMutableMap()
        form["openid.mode"] = "check_authentication"
        val verification = httpPostForm("https://steamcommunity.com/openid/login", form)
        if (!verification.lineSequence().any { it.trim().equals("is_valid:true", ignoreCase = true) }) {
            error("Steam could not verify this sign-in response")
        }
        val (displayName, avatarUrl) = fetchSteamProfile(steamId)
        val profile = OAuthProfile("Steam", steamId, displayName.ifBlank { "Steam $steamId" }, avatarUrl, null)
        TokenStore.saveProfile(context, LinkedAccountProfile(profile.platform, LoginMethod.OFFICIAL.key, profile.accountId, profile.displayName, profile.avatarUrl, isSessionActive = true), null)
        return profile
    }

    private fun fetchSteamProfile(steamId: String): Pair<String, String> {
        val xml = runCatching { httpGet("https://steamcommunity.com/profiles/$steamId/?xml=1") }.getOrNull().orEmpty()
        val name = Regex("<steamID>\\s*(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?\\s*</steamID>").find(xml)?.groupValues?.get(1).orEmpty()
        val avatar = Regex("<avatarFull>\\s*(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?\\s*</avatarFull>").find(xml)?.groupValues?.get(1).orEmpty()
        return name.trim() to avatar.trim()
    }

    private fun completeOAuth(context: Context, session: Pending, uri: Uri): OAuthProfile {
        val state = uri.getQueryParameter("state")
        if (state.isNullOrBlank() || state != session.state) error("Sign-in response did not match this request. Please try again.")
        val code = uri.getQueryParameter("code") ?: error("Sign-in was cancelled before it completed")
        val tokenEndpoint = session.tokenEndpoint ?: error("Token endpoint is not configured")
        val form = mapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to session.redirectUri,
            "client_id" to session.clientId,
            "code_verifier" to session.verifier.orEmpty(),
        )
        val json = JSONObject(httpPostForm(tokenEndpoint, form))
        val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
        val claims = json.optString("id_token").takeIf { it.isNotBlank() }?.let { parseJwtPayload(it) } ?: JSONObject()
        val accountId = when (session.provider) {
            "Epic" -> json.optString("account_id").ifBlank { claims.optString("sub") }
            else -> claims.optString("sub").ifBlank { claims.optString("oid") }.ifBlank { json.optString("sub") }
        }.ifBlank { error("${session.provider} did not return an account ID") }
        val displayName = when (session.provider) {
            "Epic" -> json.optString("displayName").ifBlank { claims.optString("preferred_username") }.ifBlank { "Epic $accountId" }
            else -> claims.optString("name").ifBlank { claims.optString("preferred_username") }.ifBlank { "Xbox $accountId" }
        }
        val profile = OAuthProfile(session.provider, accountId, displayName, refreshToken = refreshToken)
        TokenStore.saveProfile(context, LinkedAccountProfile(profile.platform, LoginMethod.OFFICIAL.key, profile.accountId, profile.displayName, profile.avatarUrl, isSessionActive = true), refreshToken)
        return profile
    }

    private fun parseJwtPayload(token: String): JSONObject {
        val payload = token.split('.').getOrNull(1) ?: return JSONObject()
        val decoded = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return runCatching { JSONObject(String(decoded, Charsets.UTF_8)) }.getOrElse { JSONObject() }
    }

    private fun randomToken(bytes: Int): String {
        val buffer = ByteArray(bytes)
        SecureRandom().nextBytes(buffer)
        return Base64.encodeToString(buffer, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun codeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun httpPostForm(url: String, form: Map<String, String>): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("Accept", "application/json, text/plain")
        }
        try {
            connection.outputStream.use { output ->
                output.write(form.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }.toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Sign-in server returned HTTP $code: ${text.take(200)}")
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun httpGet(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/xml, text/xml, text/plain")
        }
        try {
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("HTTP $code")
            return text
        } finally {
            connection.disconnect()
        }
    }
}
