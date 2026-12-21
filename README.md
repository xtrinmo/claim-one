# FreeVault Android

FreeVault is a native Android app built primarily with Kotlin and Jetpack Compose. It discovers public free game/loot offers, keeps an encrypted local account vault, generates TOTP codes, and opens claims only after a user taps. There is no Tauri runtime or embedded provider-login UI in the Android app.

## Build and test

A release APK is built in GitHub Actions for arm64-v8a and armeabi-v7a. The workflow compiles the Rust JNI core, runs its vault/TOTP/scoring and Python data tests, then assembles per-ABI APKs. The release variant enables R8 shrinking and ABI splits. CI artifacts use the SDK's debug signing key for sideload/testing and are not Play Store release signatures. Download the `freevault-android-apk` artifact from the **Android APK** workflow run.

For a local Android build, install JDK 17, Android SDK 35, NDK 27.2.12479018, Rust targets for Android, `cargo-ndk`, and Gradle 8.9:

```sh
cargo test --manifest-path rust-core/Cargo.toml
cargo ndk -t arm64-v8a -t armeabi-v7a \
  -o app/src/main/jniLibs build --release --manifest-path rust-core/Cargo.toml
gradle :app:assembleDebug
gradle :app:assembleRelease
```

## Public data cache

`.github/workflows/public-data.yml` runs every three hours, fetches public GamerPower and Epic Games Store data, normalizes it with `scripts/build_giveaway_cache.py`, and publishes `giveaways.json` to GitHub Pages. Public HTTPS RSS feeds can be curated in `data/public_sources.json`; the phone only downloads the normalized JSON. No account data, vault data, passwords, TOTP seeds, or recovery codes are used by this workflow.

Enable GitHub Pages with **GitHub Actions** as the source. The Android workflow derives the conventional `https://OWNER.github.io/REPOSITORY/giveaways.json` URL from `GITHUB_REPOSITORY`. If the repository uses a custom Pages URL, define the non-secret Actions variable `PUBLIC_DATA_URL`. Local builds without that variable fall back to the public GamerPower API. Giveaways are cached on-device for offline browsing.

## Security model

- Vault encryption and TOTP generation run in Rust over JNI: Argon2id (64 MiB, 3 iterations) + XChaCha20-Poly1305, encrypted at rest, 2-minute idle lock, and zeroizing Rust secret buffers.
- Android biometric unlock uses an Android Keystore AES-GCM key requiring biometric authentication; the master password is wrapped locally, never stored as plaintext.
- Provider credentials are never requested. Google, Meta, Steam, and other security pages open in the system browser/app.
- Claiming is user-initiated. FreeVault opens the official page in a Custom Tab, copies an available TOTP code when requested, and asks the user to confirm a **$0.00/FREE** result after returning. It does not automate checkout, bypass CAPTCHA, inspect browser cookies, or mark a claim successful without confirmation.
- Export and recovery files are encrypted. There is no plaintext cloud sync and no secrets in CI, repository data, or documentation.

## App areas

**Free** includes search, Epic/Steam/GOG/Android filters, sort, save/claimed state, a claimed library, and worth-saved totals. **Accounts** includes Google, Facebook, Instagram, Threads, Steam, Epic, GOG, Ubisoft, EA, Riot, Xbox, PlayStation, Nintendo, Discord, and GitHub templates. **Auth** displays supported TOTP codes. **Devices** includes QR pairing approval, a local device list/revoke action, passkey guidance, and encrypted-backup transfer. **More** contains smart-notification settings, wishlist keywords, backup/recovery, and language preferences.

Optional encrypted sync is not enabled. Pairing approvals are local to the approving phone; encrypted backup export/import is the transfer mechanism in this release.
