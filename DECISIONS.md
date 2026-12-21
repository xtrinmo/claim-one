# Decisions

- **Native-first Android:** Kotlin + Jetpack Compose is the application and primary UI. Rust is a small JNI library for secret cryptography, TOTP, and notification scoring. Tauri is not part of the Android build.
- **Cloud computes public data only:** CI normalizes unauthenticated public offers and publishes a compact JSON cache. Account secrets, passwords, vault backups, recovery codes, and TOTP seeds are never uploaded, logged, committed, or written to docs.
- **Cache-first resilience:** Android prefers `PUBLIC_DATA_URL`, falls back to the public GamerPower endpoint when the cloud cache is unavailable, and retains the last valid response offline. Images are not downloaded in list views to reduce data and APK/runtime cost.
- **No provider credentials:** Sign-in and security setup stay on provider-owned pages in system Custom Tabs or official apps. FreeVault never embeds a password form or reads browser session cookies.
- **Claim confirmation is intentionally manual:** A tap opens the official offer page and may copy a TOTP code. FreeVault cannot inspect the retailer's live total or reliably detect CAPTCHA/session expiry from a Custom Tab. The app therefore asks the user to verify `$0.00/FREE` and confirm after returning; it never submits checkout or marks success automatically.
- **Steam Guard remains external:** Steam accounts store recovery codes only; Steam Guard codes are generated in Steam.
- **No cloud vault sync:** Pair QR codes contain only a short-lived request token and device label. Users transfer an encrypted backup file separately. Cloud sync is a future design and must use end-to-end encryption if added.
- **Public-only source policy:** GamerPower/Epic public API data and repository-curated HTTPS RSS feeds are allowed. No scraping behind login, private APIs, or non-public feeds. Blank RSS config entries are safer than inventing unsupported endpoints. Generic price-drop alerts remain blocked until a public source exposes a reliable historical/current price pair; free-offer feeds alone cannot establish one.
- **Small APKs:** ABI splits emit device-appropriate APK artifacts, and the UI avoids eagerly downloading offer images.
