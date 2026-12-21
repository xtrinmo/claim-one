# Architecture

## Boundary overview

```text
GitHub Actions (public data only)
  GamerPower API + Epic public catalog API + configured HTTPS RSS
       -> normalize/filter/dedupe -> GitHub Pages giveaways.json
                                      |
                                      v
Android Kotlin app (Compose, WorkManager, DataStore, Custom Tabs)
  download/cache ready JSON; UI filtering and claimed/saved/wishlist state
  notification scheduling, settings, QR scan, file picker, biometric prompt
                  | JNI
                  v
Rust cdylib (rust-core)
  Argon2id + XChaCha20-Poly1305 vault, TOTP, notification scoring/dedupe
```

The native Android app does not load the old browser prototype or Tauri shell. Kotlin owns UI, navigation, network/UI state, cached offer data, local notification preferences, device approval UI, biometric integration, and Android intents. Rust is deliberately limited to vault secret operations, RFC 6238 TOTP, and deterministic notification candidate scoring.

## Data flow

1. `public-data.yml` runs every three hours. `build_giveaway_cache.py` consumes public unauthenticated endpoints and optionally public HTTPS RSS sources from `data/public_sources.json`.
2. The script emits a compact, stable JSON array containing only offer fields. It does not read GitHub secrets or account data.
3. Kotlin downloads that JSON using `PUBLIC_DATA_URL`; if unavailable it falls back to GamerPower. `FreeDataStore` retains the last successful response in DataStore for offline browsing.
4. WorkManager checks every three hours. Kotlin passes offers, claimed IDs, wishlist keywords, enabled platform/type settings, and seen IDs to the Rust scorer. Kotlin applies local quiet hours and persists notification dedupe IDs before posting Android notifications.
5. A notification deep-links to the offer. Its **Claim** action opens the offer URL. A normal in-app claim tap opens a system Custom Tab; no WebView cookie access or checkout automation is used.

## Local storage and secrets

- Offer cache, wishlist terms, claimed/saved IDs, notification preferences, and notification dedupe history use AndroidX DataStore. These contain no credentials.
- Account secrets/notes/TOTP/recovery codes are serialized transiently to JNI, encrypted by Rust, and stored as a versioned authenticated envelope under app-private files. The app disables Android backup for its data directory.
- Master password input is short-lived UI state. Rust wraps it in zeroizing values before KDF/encryption work. The Rust key uses a random salt, XChaCha20 nonce, and fixed AAD.
- Optional biometric unlock wraps the master password with an Android Keystore AES-GCM key that requires biometric authentication. Disabling biometric unlock deletes its local ciphertext and key alias.
- Encrypted recovery export uses a separately generated recovery code. A backup can only be opened with its vault password or recovery code.
- Clipboard TOTP codes are cleared after 30 seconds if the clipboard still contains the copied code.

## Notifications

Rust scores new high-value offers, unclaimed ending-soon offers, and wishlist matches using offer value, time remaining, claimed status, platform, and settings. The Rust response is deduplicated by giveaway ID; Kotlin also persists notified IDs across worker runs. Weekly digest and backup reminder are scheduled by Kotlin. Quiet hours are local 00:00–08:00; only an ending-soon item with less than six hours remaining may break through.

Notifications are user-facing, not claim automation. Clicking **Claim** opens the offer page and leaves any sign-in, CAPTCHA, price confirmation, or checkout steps to the user on the provider's page.

## Device transfer

A device creates a five-minute QR pairing request with a random one-time code and device label. An unlocked phone scans and approves the request; approval is recorded in its local device list. The QR does not contain vault material. Users transfer an encrypted backup file separately and import it with the original vault/recovery password. Device revocation removes the local approval record. There is no relay service or cloud sync in this release.

## Build

`android.yml` runs Rust tests, compiles the JNI library with cargo-ndk for arm64-v8a and armeabi-v7a only (no x86 or universal APK), and builds ABI-split APKs with Gradle. Rust tests include the RFC 6238 SHA-1 known vector, wrong-password vault rejection, and notification-scoring/dedupe coverage. Python tests cover public-data normalization and source URL policy.
