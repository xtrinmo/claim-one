package com.claimone.app.auth

import com.claimone.app.data.ACCOUNT_PROVIDERS
import com.claimone.app.data.providerTemplate

enum class LoginMethod(val key: String, val title: String, val subtitle: String) {
    OFFICIAL("oauth", "Official Login", "Sign in on the official provider page with OAuth/OpenID"),
    WEB("web", "Web Login", "Open the official sign-in page in your browser"),
    MANUAL("manual", "Manual ID / Username", "Link a public profile without a session or token"),
    QR("qr", "QR / Code Login", "Scan or enter a provider-issued code"),
}

/**
 * One entry per platform. Adding a platform only needs a new entry in PLATFORM_CONFIGS.
 * Web login is a Custom Tab handoff: Claim One never reads browser cookies or page content.
 */
data class PlatformConfig(
    val name: String,
    val mark: String,
    val oauthUrl: String,
    val webLoginUrl: String,
    val successUrlPatterns: List<String>,
    val allowedDomains: List<String>,
    val manualIdLabel: String,
    val supportedMethods: Set<LoginMethod>,
    val unavailableReasons: Map<LoginMethod, String> = emptyMap(),
) {
    fun recommendedMethod(): LoginMethod = when {
        LoginMethod.OFFICIAL in supportedMethods -> LoginMethod.OFFICIAL
        LoginMethod.WEB in supportedMethods -> LoginMethod.WEB
        else -> LoginMethod.MANUAL
    }

    fun unavailableReason(method: LoginMethod): String? {
        if (method in supportedMethods) return null
        return unavailableReasons[method] ?: "Not available for $name"
    }
}

private val noQr = mapOf(LoginMethod.QR to "QR / code login is not officially available for this platform yet")
private val noOfficial = mapOf(LoginMethod.OFFICIAL to "No official OAuth available")

private val coreConfigs = listOf(
    PlatformConfig(
        name = "Steam", mark = "S",
        oauthUrl = "https://steamcommunity.com/openid/login",
        webLoginUrl = "https://steamcommunity.com/login/home/",
        successUrlPatterns = listOf("steamcommunity.com/account", "steamcommunity.com/id/", "steamcommunity.com/profiles/"),
        allowedDomains = listOf("steamcommunity.com", "steampowered.com", "help.steampowered.com"),
        manualIdLabel = "SteamID64, profile URL, or vanity name",
        supportedMethods = setOf(LoginMethod.OFFICIAL, LoginMethod.WEB, LoginMethod.MANUAL),
        unavailableReasons = noQr,
    ),
    PlatformConfig(
        name = "Epic", mark = "E",
        oauthUrl = "https://www.epicgames.com/id/authorize",
        webLoginUrl = "https://www.epicgames.com/id/login",
        successUrlPatterns = listOf("epicgames.com/account", "epicgames.com/id/"),
        allowedDomains = listOf("epicgames.com", "www.epicgames.com"),
        manualIdLabel = "Epic display name or account ID",
        supportedMethods = setOf(LoginMethod.OFFICIAL, LoginMethod.WEB, LoginMethod.MANUAL),
        unavailableReasons = noQr,
    ),
    PlatformConfig(
        name = "GOG", mark = "G",
        oauthUrl = "",
        webLoginUrl = "https://login.gog.com/",
        successUrlPatterns = listOf("gog.com/account", "gog.com/en/account"),
        allowedDomains = listOf("gog.com", "login.gog.com", "www.gog.com"),
        manualIdLabel = "GOG username",
        supportedMethods = setOf(LoginMethod.WEB, LoginMethod.MANUAL),
        unavailableReasons = noOfficial + noQr,
    ),
    PlatformConfig(
        name = "Xbox", mark = "X",
        oauthUrl = "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize",
        webLoginUrl = "https://login.live.com/",
        successUrlPatterns = listOf("account.microsoft.com", "xbox.com/", "login.live.com/"),
        allowedDomains = listOf("login.live.com", "login.microsoftonline.com", "account.microsoft.com", "xbox.com", "microsoft.com"),
        manualIdLabel = "Xbox Gamertag",
        supportedMethods = setOf(LoginMethod.OFFICIAL, LoginMethod.WEB, LoginMethod.MANUAL),
        unavailableReasons = noQr,
    ),
    PlatformConfig(
        name = "PlayStation", mark = "PS",
        oauthUrl = "",
        webLoginUrl = "https://www.playstation.com/",
        successUrlPatterns = listOf("playstation.com/", "my.playstation.com/", "account.sony.com/"),
        allowedDomains = listOf("playstation.com", "www.playstation.com", "account.sony.com", "sony.com"),
        manualIdLabel = "PSN ID",
        supportedMethods = setOf(LoginMethod.WEB, LoginMethod.MANUAL),
        unavailableReasons = noOfficial + noQr,
    ),
)

private val otherConfigs = ACCOUNT_PROVIDERS.filter { provider -> coreConfigs.none { it.name.equals(provider.name, true) } }.map { provider ->
    val template = providerTemplate(provider.name)
    PlatformConfig(
        name = provider.name, mark = provider.mark,
        oauthUrl = "",
        webLoginUrl = template?.loginUrl.orEmpty(),
        successUrlPatterns = listOfNotNull(template?.accountUrl?.substringAfter("://", "")?.substringBefore("/")),
        allowedDomains = listOfNotNull(template?.loginUrl?.let { android.net.Uri.parse(it).host }, template?.accountUrl?.let { android.net.Uri.parse(it).host }),
        manualIdLabel = "${provider.name} username or account ID",
        supportedMethods = if (provider.loginUrl.isNotBlank()) setOf(LoginMethod.WEB, LoginMethod.MANUAL) else setOf(LoginMethod.MANUAL),
        unavailableReasons = noOfficial + noQr + if (provider.loginUrl.isBlank()) {
            mapOf(LoginMethod.WEB to "No official sign-in URL is configured for ${provider.name}")
        } else {
            emptyMap<LoginMethod, String>()
        },
    )
}

val PLATFORM_CONFIGS: List<PlatformConfig> = coreConfigs + otherConfigs

fun platformConfig(name: String): PlatformConfig? = PLATFORM_CONFIGS.firstOrNull { it.name.equals(name, ignoreCase = true) }
