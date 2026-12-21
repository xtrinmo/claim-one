# Claim One release checklist

## Phase 1 — Accounts and authenticator

- Compose provider directory with Steam, Epic, Google, Facebook, Microsoft, Discord, and GitHub first; searchable list covers the other configured providers.
- Provider taps launch official sign-in in a system Custom Tab. On return, users save a label, notes, TOTP QR/key, recovery codes, and their own Logged in / Not yet status. Passwords and browser cookies are never read.
- Multiple accounts per provider are supported. Account cards show status, live TOTP/timer/copy, open account, claim with the selected account, edit, and delete. Steam Guard stays in Steam.
- **Session limit:** Android Custom Tabs use the chosen browser profile, not separate per-account profiles. The user must verify the account displayed by the store before continuing.

## Phase 2 — Public offers and claims

- CI source adapters cover GamerPower, Epic official active free promotions, CheapShark zero-cost and 90%+ deals, FreeToGame, and configured public HTTPS RSS.
- The cache removes known-expired items, retains cover/description/instructions/worth/source/type/expiry/code, resolves public redirects to official store URLs where possible, and merges duplicates by normalized title+platform. Source counts and post-dedupe total appear in the workflow log.
- UI provides Ending soon, Free games, DLC, Loot, Coupons, Deals, Free to play, platform/search/sort filters, image covers, offer detail, public coupon copy, and direct claim links when available.
- Aggregator/middleman destinations are not used for claims. If a direct store page cannot be verified/resolved, the offer stays informational instead of guessing.
- **Claim safety:** The app opens the official store page after a user tap and then asks for manual confirmation. It does not automate “Place Order,” inspect the store page/cookies, bypass CAPTCHA, or infer ownership. Store-owned/in-library states are not read by the app.

## Phase 3 — OLED visual quality

- Forced OLED black system/app surfaces, white/gray text and controls, monochrome forms, dialogs, nav, cards, and widget. Cover artwork keeps its original color.
- Supplied Claim One C1/check logo is used for adaptive/round and monochrome launchers, splash, notifications, widget, README, and a social-preview image. GitHub may require a manual repository-settings action to apply the preview.
- Typography disables platform font padding, uses larger line-height values, and avoids fixed text-height clipping. Pull-to-refresh, retryable empty states, skeletons, offline cache, and debug image-failure logs are included.

## Phase 4 — Build and distribution

- Package/application ID: `com.claimone.app`. This is a separate Android app from the earlier package. Previous private data is left in the old installation; encrypted backup import supports the previous vault AAD and re-encrypts after import.
- GitHub Actions runs Rust and Python tests, builds the native library for only arm64 and armv7, and assembles ABI-split APKs. Release assets are named `claim-one-arm64-v8a.apk` and `claim-one-armeabi-v7a.apk`.
- These builds are debug-signed testing APKs, not Play Store release signatures.

## Remaining limits / evidence

- RSS source URL entries are intentionally blank pending stable public feeds; RSS is configurable but currently contributes no records.
- CheapShark redirects can be blocked; those records are not given guessed aggregator claim URLs. CheapShark Steam app IDs can map to direct Steam store URLs.
- Full claim-result verification inside a store library is unavailable without page access/automation and is intentionally not claimed as implemented.
- Screenshot proof is expected from the emulator screenshot workflow; do not report screenshots as captured unless the run uploads them.
- CI/build status and source counts are recorded after the GitHub workflow completes.
