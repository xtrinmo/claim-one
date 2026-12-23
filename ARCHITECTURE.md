# Claim One architecture

## Boundary overview

```text
GitHub Actions — public data only
  GamerPower + Epic public catalog + Steam specials + GOG catalog + FreeToGame + configured HTTPS RSS
      -> normalize, expiry-filter, resolve public redirects, deduplicate
      -> GitHub Pages giveaways.json + web/feed-explorer.html (site/index.html)
                              |
                              v
Android app (Kotlin, Compose, WorkManager, DataStore, Custom Tabs, Coil)
  screens, account metadata, local cache, provider handoff, user-driven claims
                 | JNI
                 v
Rust cdylib (claimone_core)
  Argon2id + XChaCha20-Poly1305 vault, TOTP, notification scoring
```

Kotlin owns navigation, forms, offer/network state, image loading, notifications, QR scanning, and Android intents. Rust owns encrypted account records, TOTP generation, and deterministic offer scoring. The app ID and JNI symbols use `com.claimone.app`.

## Offer pipeline

1. `.github/workflows/public-data.yml` runs every three hours or on source-pipeline changes. It fetches public, unauthenticated endpoints only.
2. The cache normalizes GamerPower (all returned platforms/types), Epic's official free-game promotions, Steam's specials search page (price-ordered walk, including release date and review summary), GOG's catalog API ordered by discount (including genres, developer, rating), FreeToGame games, and configured RSS. Steam and GOG requests share a per-host rate limiter with 429 backoff; GOG stops at the first page whose discount crosses below 75%, Steam stops on a short page or when the bounded page budget is reached. Multi-platform records expand into one listing per platform; expired offers are dropped; duplicates merge by normalized title plus platform label.
3. Steam, GOG, and Epic rows carry direct first-party store URLs. GamerPower redirects are followed in CI and only accepted when the final URL is a recognized storefront; other links stay informational. Aggregator pages are never treated as owned/claimed state.
4. CI prints each source count and the total after expiry filtering and deduplication. The output remains a stable JSON array for Android. The Pages deploy also copies `web/feed-explorer.html` to `site/index.html`; that static page reads `./giveaways.json` at runtime for stats, search, discount/platform filters, all four sorts, and manual 30-offer pagination. It renders every feed value through `textContent` and uses no third-party scripts.
5. The app downloads Pages JSON as the authoritative feed and replaces DataStore only with a valid non-empty result. On failures it retains the last valid non-expired cache and displays the offline/source-error banner with the saved count; it does not silently swap in a smaller partial source. Without a cache, the screen shows a retryable error state.
6. Cover URLs must be HTTPS. Coil provides memory/disk caching; failed images get a title-initial placeholder and a retry control that bypasses the disk cache. Debug builds log image failures and offer-source counts.
7. While the app stays open, a 30-second clock re-evaluates end dates so newly expired offers leave the list without waiting for a refresh. The Free screen shows the cache freshness (`Feed updated …`), labeled total/match counts, and a manual **Load 30 more** control for the full result set.

The published feed keeps the GamerPower/Epic field names and adds `claim_url`, `code`, `discount_percent`, `normal_price`, `deal_price`, `platform_key`, `platform_label`, `offer_kind`, `rating_label`, `rating_count`, `genres`, and `developer`. `Giveaway` models default missing fields so older cache records remain readable. Offer end dates are parsed from ISO instants, offset timestamps, `YYYY-MM-DD` dates (end of local day), and `YYYY-MM-DD HH:MM:SS` values.

## Account and provider flow

`ProviderTemplates.kt` is the single provider directory: display name/mark, official login URL, official account/security URL, and TOTP support. The first providers are Steam, Epic, Google, Facebook, Microsoft, Discord, and GitHub. URL endpoints were checked against the public providers; provider-side bot protection or a 403 does not make an official route invalid, and sign-in is still performed only by the provider.

The Add Account grid opens a provider login in a system Custom Tab. Returning to the app opens a local save form for username/email label, notes, TOTP QR/key, recovery codes, and the user's explicit Logged in / Not yet choice. No password is collected and no browser cookie/session is read. Multiple account records per provider are supported. Custom Tabs share the selected browser's normal profile; Claim One cannot guarantee account-specific browser sessions, so the user must verify which store account is signed in.

## Claim flow and safety

A claim tap opens a direct store destination in a Custom Tab when the feed has one, associates the chosen account as the user's selection, and presents a visible waiting state. Returning to the app leads to explicit confirmation; only the user can declare the store showed a successful free claim. Claim One does not automate checkout/order buttons, inspect page DOM, read cookies, bypass CAPTCHA, or infer success from a browser return. A missing direct URL is reported instead of falling back to an aggregator claim page.

This intentionally differs from browser-extension claim orchestration: Android Custom Tabs do not expose page content or independent per-account cookie stores, and Android background execution is not an always-running browser worker. The public reference extension demonstrates a per-store adapter architecture, explicit list/claim state, and store canaries; Claim One uses those architectural lessons without copying its code, claiming automation, or private session access.

## Local storage and secrets

- Offer cache, refresh time, wishlist, claimed/saved IDs, and notification settings use AndroidX DataStore; these have no credentials.
- Account secrets/notes/TOTP/recovery codes remain encrypted in app-private storage using Rust Argon2id + XChaCha20-Poly1305. The package ID changed to `com.claimone.app`; see the README migration warning. Previous encrypted backups can be imported and are rewritten using the current AAD.
- Biometric unlock uses a local Android Keystore AES-GCM wrapper. Android app backup is disabled.
- Clipboard TOTP codes are cleared after 30 seconds if still present.

## Visual system

A forced dark Material 3 color scheme uses black `#000000` canvas/system bars, `#0A0A0A`/`#111111` surfaces, `#262626` borders, white/gray text, and white primary controls. Status/navigation system bars are black with light glyphs. Adaptive icons use a transparent white logo foreground over a black background, with a monochrome themed-icon layer and notification silhouette. Text defaults disable font padding and use explicit line-height tokens to avoid descender clipping.

## Build

`android.yml` runs Python contract/data tests and Rust tests, builds the JNI library only for `aarch64-linux-android` and `armv7-linux-androideabi`, then assembles only `arm64-v8a` and `armeabi-v7a` split APKs. CI's APKs use the debug key for testing, not Play Store distribution.
