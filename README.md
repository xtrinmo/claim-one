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

GitHub Actions builds a public-only cache from GamerPower, Epic's official free-games catalog, CheapShark zero-cost and 90%-or-more deals, FreeToGame, and configured public HTTPS RSS feeds. It removes offers whose published expiry has passed, follows public redirects to direct store pages where the endpoint permits, deduplicates on normalized title plus platform, logs per-source counts, and publishes `giveaways.json` to Pages. Aggregator URLs are not used as claim destinations. If a direct store URL cannot be resolved, the offer remains informational and Claim One will not claim through the source page.

The Android app loads the published JSON first and falls back to GamerPower when Pages is unavailable. It preserves the last valid non-empty cache, logs source/image failures in debug builds, and loads HTTPS cover art with Coil memory/disk caching and a monochrome retry placeholder. No account data, credentials, cookies, or vault material enter the public-data workflow.

Pages cache: <https://xtrinmo.github.io/claim-one/giveaways.json>

## Accounts and claim safety

The account directory puts Steam, Epic, Google, Facebook, Microsoft, Discord, and GitHub first. Provider sign-in opens the provider's official page in a system Custom Tab; after returning, you enter the account label, notes, TOTP QR/key, and whether you consider that account logged in. That status is your confirmation, not session inspection. Custom Tabs use the chosen browser's session and do not provide per-account browser-profile isolation; verify the selected store account before claiming. Claim One never receives provider passwords or browser cookies.

Claiming is user-initiated. Claim One opens a direct store URL when available, shows a waiting state, and asks you to confirm the result after returning. It does **not** click “Place Order,” read store DOM/cookies, bypass CAPTCHA, or mark success by guessing. Stop if the store shows a non-zero price, sign-in expires, CAPTCHA appears, or the offer is unavailable. This keeps the final checkout decision visible to you.

Rust uses Argon2id and XChaCha20-Poly1305 for the on-device vault, and generates TOTP locally. Steam Guard stays in Steam. There is no plaintext cloud sync.

## UI and assets

The app forces a monochrome OLED palette (#000000 background, dark surfaces, white/gray text) and uses the supplied C1/check logo for adaptive launcher icons, monochrome themed icons, splash, notifications, widget, README, and `assets/claim-one-social-preview.png`. GitHub's social-preview artwork is included in the repository; GitHub may still require setting it in repository settings.
