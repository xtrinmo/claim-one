package com.claimone.app.data

/** Provider entry points only; authentication remains in the provider's browser page. */
data class ProviderTemplate(
    val name: String,
    val mark: String,
    val loginUrl: String,
    val accountUrl: String,
    val supportsTotp: Boolean,
)

val PROVIDERS = listOf(
    ProviderTemplate("Steam", "S", "https://store.steampowered.com/login/", "https://store.steampowered.com/account/", false),
    ProviderTemplate("Epic", "E", "https://www.epicgames.com/id/login?lang=en-US", "https://www.epicgames.com/account/personal", true),
    ProviderTemplate("Google", "G", "https://accounts.google.com/", "https://myaccount.google.com/security", true),
    ProviderTemplate("Facebook", "f", "https://www.facebook.com/login/", "https://accountscenter.facebook.com/password_and_security/", true),
    ProviderTemplate("Microsoft", "M", "https://login.microsoftonline.com/", "https://account.microsoft.com/security", true),
    ProviderTemplate("Discord", "D", "https://discord.com/login", "https://discord.com/settings/my-account", true),
    ProviderTemplate("GitHub", "GH", "https://github.com/login", "https://github.com/settings/security", true),
    ProviderTemplate("Instagram", "I", "https://www.instagram.com/accounts/login/", "https://accountscenter.instagram.com/password_and_security/", true),
    ProviderTemplate("Threads", "@", "https://www.threads.net/login", "https://accountscenter.instagram.com/password_and_security/", true),
    ProviderTemplate("GOG", "G", "https://login.gog.com/", "https://www.gog.com/account/settings/security", true),
    ProviderTemplate("Ubisoft", "U", "https://www.ubisoft.com/en-us/account/login", "https://account.ubisoft.com/", true),
    ProviderTemplate("EA", "EA", "https://www.ea.com/", "https://myaccount.ea.com/", true),
    ProviderTemplate("Riot", "R", "https://account.riotgames.com/", "https://account.riotgames.com/", true),
    ProviderTemplate("Xbox", "X", "https://login.microsoftonline.com/", "https://account.microsoft.com/security", true),
    ProviderTemplate("PlayStation", "PS", "https://www.playstation.com/", "https://www.playstation.com/acct/security/", true),
    ProviderTemplate("Nintendo", "N", "https://accounts.nintendo.com/", "https://accounts.nintendo.com/", true),
    ProviderTemplate("Prime Gaming", "P", "https://www.amazon.com/ap/signin", "https://gaming.amazon.com/home", false),
    ProviderTemplate("Spotify", "S", "https://accounts.spotify.com/login", "https://www.spotify.com/account/overview/", false),
    ProviderTemplate("Custom", "+", "", "", true),
)

val ACCOUNT_PROVIDERS = listOf("Steam", "Epic", "GOG", "Xbox", "PlayStation", "Ubisoft", "EA", "Prime Gaming", "Spotify", "Discord", "Google", "Custom")
    .mapNotNull { name -> PROVIDERS.firstOrNull { it.name == name } }

fun providerTemplate(name: String): ProviderTemplate? = PROVIDERS.firstOrNull { it.name.equals(name, ignoreCase = true) }
val ACCOUNT_TEMPLATES = PROVIDERS.map { it.name }
val OFFICIAL_SECURITY_URLS = PROVIDERS.associate { it.name to it.accountUrl }
