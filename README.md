# Claim One

![Claim One — Every free treasure. One claim.](assets/claim-one-social-preview.png)

**Every free treasure. One claim.** Claim One is a Kotlin/Jetpack Compose Android app with a small Rust JNI core for encrypted local accounts, TOTP, and offer scoring. It discovers public offers, displays store artwork and details, and sends claim taps to official store pages.

## Download

See [GitHub Releases](https://github.com/xtrinmo/claim-one/releases) for direct APK assets. Each pre-release contains only:

- `claim-one-arm64-v8a.apk`
- `claim-one-armeabi-v7a.apk`

These are ABI-split **debug-signed testing APKs**, not Play Store release signatures. Choose the APK matching your device. The Actions artifact is not the recommended download; use the direct APK assets on the Release page.

## Important migration warning

**Migration from FreeVault:** Claim One changes the Android application ID from `com.freevault.app` to `com.claimone.app`. Android installs it as a separate app, so the new installation starts with a fresh local vault and preferences; it does not read or delete the previous app's private data. Keep the old app installed until you export its encrypted backup and import it into Claim One. Claim One can decrypt the previous vault format during backup import and rewrites it in the new format. Uninstalling the old app before exporting removes its private data.

## Build and test

Requirements: JDK 17, Android SDK 35, NDK 27.2.12479018, Rust Android targets, `cargo-ndk`, and Gradle 8.9.

```sh
python3 -m unittest discover -s tests -v
cargo test --manifest-path rust-core/Cargo.toml
(cd rust-core && cargo ndk -t arm64-v8a -t armeabi-v7a -o ../app/src/main/jniLibs build --release)
gradle :app:assembleRelease
```

`.github/workflows/android.yml` repeats these checks and assembles exactly the two requested ARM APK splits. It does not create x86 or universal APKs.

## Public offer pipeline

GitHub Actions builds a public-only cache from first-party storefront feeds plus community freebies: GamerPower, Epic's official free-games catalog, **Steam's own specials search** (direct `store.steampowered.com/app/...` links), **GOG's catalog API** ordered by discount (direct `gog.com` links), FreeToGame, and configured public HTTPS RSS feeds. Steam and GOG are walked page by page with polite per-host throttling and 429 backoff until their offers fall below 75% off; GOG stops as soon as a page crosses the threshold because its results are discount-sorted. Nothing is capped at the first 20/50/100 offers. Steam rows also carry release dates and review summaries, and GOG rows carry genres, developer, and rating, so the app can sort by release date and show richer detail. Multi-platform giveaways are expanded into one listing per platform; expired offers are removed; duplicates are merged per normalized title plus platform. The workflow logs per-source counts and publishes `giveaways.json` plus a static feed explorer to Pages.

The Android app loads the published JSON as the authoritative feed. If the feed cannot be refreshed, it keeps the last valid non-expired cache and shows an offline/source-error banner with the saved count instead of replacing the full feed with a partial source or showing a false zero. It loads HTTPS cover art with Coil memory/disk caching, pages through all matching offers with an explicit **Load 30 more** control, and offers a retry control for failed images. A 30-second clock re-checks end dates while the app stays open, so expired offers disappear without waiting for the next refresh. No account data, credentials, cookies, or vault material enter the public-data workflow.

Public feed: <https://xtrinmo.github.io/claim-one/> · JSON cache: <https://xtrinmo.github.io/claim-one/giveaways.json>

## Product direction

Claim One is being shaped into an all-in-one gamer hub: **play more, miss nothing, keep accounts safe, and use one app**. The intended scope includes Steam, Epic, GOG, Xbox, PlayStation, Ubisoft, EA, Prime Gaming, Spotify, and Discord; a unified library and wishlist; free games and deals; an authenticator; and, later, friends and gaming stats. Home and Library are entry points in the current UI, while full official platform connections and social data remain roadmap work.

## Accounts and claim safety

The account directory supports Steam, Epic, GOG, Xbox, PlayStation, Ubisoft, EA, Prime Gaming, Spotify, Discord, Google, and Custom. Account entries can hold a username/email, optional password, TOTP setup key (except Steam Guard), notes, and the user's own login-status confirmation. Provider sign-in always opens an official provider page. The current Login Anywhere helper can make a QR containing only that public sign-in URL and lets the user copy a provider-issued device code manually; it does not create login tokens, validate codes, or sign in. Claim One does not automate sign-in, read browser cookies, inspect provider pages, or assert that login succeeded. Custom Tabs use the selected browser profile, not separate per-account profiles; verify the provider account shown before continuing.

A claim requires a linked matching account. If the user has not marked that account as signed in, the app offers the official sign-in handoff first. Claiming is still user-initiated: Claim One opens a direct store URL when available and asks the user to confirm the result after returning. Paid deals (75%+ discounts) are labeled **Open deal**, show the discounted and regular price in the confirmation sheet, and only open the official store page; Claim One never purchases anything. It does **not** submit checkout, read store DOM/cookies, bypass CAPTCHA, or mark success by guessing. Stop if the store shows an unexpected price (in particular a non-zero price on a free offer), sign-in expires, CAPTCHA appears, or the offer is unavailable.

Rust uses Argon2id and XChaCha20-Poly1305 for the local encrypted vault and generates TOTP locally. First launch does not require an app password; optional device authentication can be enabled when adding the first account or later in Profile. Steam Guard remains in Steam. No plaintext cloud sync is provided.

Encrypted backup export requires a separate password of at least 12 characters. The password is not stored by the app. During import, Claim One verifies that password and then creates a fresh random local vault key; app lock is turned off for the restored vault so you can enable it again on this device. Recovery exports use their own generated recovery code. Keep backups and their passwords offline and separate.

## Roadmap overview

The phased implementation order is in [ROADMAP.md](ROADMAP.md): Steam connection/library, Epic free-claim support, a unified library and deals, Auth Inbox/Login Anywhere, then Spotify/Discord and the social/statistics layer. The roadmap distinguishes implemented behavior from integrations that still need official provider APIs and user testing.

## UI and assets

The app forces a monochrome OLED palette (#000000 background, dark surfaces, white/gray text) and uses the supplied C1/check logo for adaptive launcher icons, monochrome themed icons, splash, notifications, widget, README, and `assets/claim-one-social-preview.png`. GitHub's social-preview artwork is included in the repository; GitHub may still require setting it in repository settings.
