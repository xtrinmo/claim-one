# Claim One roadmap

Product promise: **play more, miss nothing, keep accounts safe, one app**. The target gamer hub brings together official platform connections, a unified library and wishlist, free games and deals, authentication tools, and eventually social/statistics features. Integrations must use provider-supported sign-in and APIs; the app must not inspect cookies or automate sensitive provider actions.

## Current foundation — local accounts, offers, and safe handoffs

- [x] Four-tab navigation: Free, Accounts, Auth, Devices. Home, Library, and Profile remain reachable from the hub.
- [x] Public offer feed/cache, search and filters, artwork, coupon copying, direct provider/store handoffs, and manual claim-result confirmation.
- [x] Complete free + high-discount listing: Steam specials and GOG catalog walked to 75%+ (plus 100% free) with direct store links, all GamerPower/Epic/FreeToGame offers, per-platform expansion, dedupe, expiry removal, labeled total/match counts, discount/price/expiry fields, combined platform + discount filters, four sort modes, and explicit **Load 30 more** pagination across the complete result set.
- [x] Feed refinement: Steam release dates and review summaries, GOG genres/developer/rating, FreeToGame genre/developer; rating tags on cards and a richer offer detail dialog; 30-second auto-expiry sweep while the app is open; human-readable cache freshness; cover-image retry that bypasses the disk cache; Clear filters action for empty results; paid deals labeled **Open deal** with a price reminder before leaving the app.
- [x] Public Pages explorer: `web/feed-explorer.html` is copied to `site/index.html` on every deploy, showing live stats, search, discount/platform filters, all four sorts, and manual pagination directly from `giveaways.json` with no third-party scripts.
- [x] Offline/source-error state keeps the last valid cache and shows its count instead of a false zero or partial feed.
- [x] Local encrypted vault using Argon2id and XChaCha20-Poly1305; optional account password fields; local TOTP generation; QR/setup-key entry; Steam Guard remains in Steam.
- [x] Provider directory: Steam, Epic, GOG, Xbox, PlayStation, Ubisoft, EA, Prime Gaming, Spotify, Discord, Google, and Custom. Authentication opens official provider pages in a system Custom Tab.
- [x] Login status is an explicit user confirmation, not browser/session detection. A claim requires a linked matching account, and the user is asked to sign in first when that account is not marked as signed in.
- [x] Optional device authentication; protection is off by default. First-account setup offers protection with a dismissible “Skip for now” path.
- [x] Password-protected encrypted exports and separate recovery exports. No plaintext cloud sync.
- [x] Manual result confirmation only: no checkout submission, CAPTCHA bypass, page/DOM access, cookie access, or inferred ownership.

## Phase 1 — Steam connection and library

- [ ] Add Steam through its official supported sign-in/authorization flow, with clear consent and a visible disconnect action.
- [ ] Import the user's public/authorized owned-game library and profile summary; show data source and last refresh time.
- [ ] Keep library access read-only. Do not collect browser cookies or scrape Steam pages.
- [ ] Test account switching, revoked authorization, private libraries, and offline/cache behavior.

## Phase 2 — Epic free-claim support

- [ ] Evaluate Epic's official authorization and promotion/entitlement interfaces before implementation; document scopes and limitations.
- [ ] Connect an Epic account only through its official flow and let the user confirm the account and each claim.
- [ ] Keep checkout and CAPTCHA interaction on Epic's official page. Do not claim ownership based on a guessed result.
- [ ] Retain public offer discovery when no suitable official account API is available.

## Phase 3 — Unified library, wishlist, and deals

- [ ] Combine authorized Steam and Epic data first, then add other platforms only where official access exists.
- [ ] Deduplicate titles while preserving per-store ownership and source timestamps.
- [ ] Add cross-store price/deal context, wishlist matching, and “already owned” hints without making purchase decisions.
- [ ] Add library filters, search, collection status, and a user-controlled refresh/cache policy.

## Phase 4 — Auth Inbox and Login Anywhere

- [x] Keep local TOTP codes, copy actions, and setup guides in the Auth tab.
- [x] Add a Login Anywhere starter sheet that generates a QR for a public official sign-in URL, supports manual device-code copy, and links to My Codes. It does not contain or validate authentication tokens.
- [ ] Build the Auth Inbox layer with optional, clearly scoped notification/SMS permissions for OTP suggestions and user-controlled disable/clear actions.
- [ ] Complete provider-supported QR/device-code flows only where official provider support exists. Keep the provider's page/app in control; do not invent, proxy, or intercept provider login tokens.
- [ ] Never send OTPs to a server, automatically paste a code into a provider page, or approve a login without the user's explicit action.
- [ ] Separate device pairing (encrypted-backup transfer approval) from provider account login so their QR codes cannot be confused.
- [ ] Add clear permission explanations, revocation instructions, and tests for unrelated messages/notifications and sensitive-data cleanup.

## Phase 5 — Spotify and Discord

- [ ] Add official Spotify and Discord account connections only after reviewing their current OAuth scopes, policies, and platform/API limits.
- [ ] Show the minimum useful account status and integration controls; do not collect private messages, tokens, or unrelated profile data.
- [ ] Provide disconnect and local-data deletion controls and test scope revocation.

## Phase 6 — Friends, stats, and polish

- [ ] Add friends/activity only through provider-authorized APIs and explicit opt-in.
- [ ] Add a private, transparent gamer-stats view with source labels, refresh timestamps, and controls to hide or delete data.
- [ ] Validate account, accessibility, localization, and small-screen layouts across supported devices.

## Safety and verification gates

- Provider authentication remains on official provider pages/apps. Custom Tabs share the selected browser profile, so users must check which account is active.
- Never inspect cookies, page DOM, or hidden browser state; do not bypass CAPTCHA or automate checkout/claim confirmation.
- Keep passwords, TOTP seeds, backup codes, and recovery material local and encrypted. Never add plaintext cloud sync.
- Do not claim a provider connection, library sync, Auth Inbox listener, Login Anywhere flow, or screenshot proof until it is implemented and tested.
- Before a release, run `python3 -m unittest discover -s tests -v`, Rust tests and Android builds in an equipped environment, then validate on a device/emulator. Current Android/Rust build and screenshot checks are still pending in this workspace because the required toolchain/device is unavailable.

## Distribution baseline

- Package ID: `com.claimone.app`.
- Current published baseline: `v0.1.0-beta.6` (debug-signed testing APKs, CI-built by GitHub Actions from `34087e5`, run 51246470689). Published 2026-12-23: https://github.com/xtrinmo/claim-one/releases/tag/v0.1.0-beta.6 with arm64-v8a and armeabi-v7a APKs. 3808 active offers (573 free, 1758 at 90%+ off, 2774 with ratings, 2902 with genres, 765 Steam release dates) deployed to Pages along with the feed explorer at https://xtrinmo.github.io/claim-one/. On-device install/runtime verification is still pending in this workspace.
- CI outputs ABI-specific arm64-v8a and armeabi-v7a APKs only. Do not publish new APKs until build, install, and runtime checks pass.


## Animation preferences

- [x] Persistent Animation settings for the micro-animation master switch, press spring, sheet drag gestures, toast style, pull-to-refresh action, shimmer, and animation speed.
- [x] Preserve the existing haptics preference and locked four-tab navigation.
- [x] Apply gated spring-press feedback to offer Save/Copy/Claim, account Login/Claim, TOTP copy, provider tiles, and add animated toggle bounce to Settings switches.
- [ ] Verify native sheet spring tuning and pull-to-refresh elastic suppression on-device; Compose Material 3 exposes sheet gesture enablement and refresh callbacks here, but not a direct per-component spring/elastic switch through the current screen APIs.
