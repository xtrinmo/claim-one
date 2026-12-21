# Roadmap and phase evidence

The phases are implemented in order in the native Android tree. Each phase is checked in CI; the local Termux workspace does not have Rust, JDK, Gradle, or Android SDK binaries installed, so a release APK can only be confirmed by the GitHub Actions run.

## Phase 1 — Free, Accounts, Auth

**Implementation:** Compose Free/Accounts/Auth tabs; GamerPower cloud JSON with direct API fallback; filters, universal search, sort, saved/claimed state; 15 account templates; Rust encrypted vault and TOTP; biometric unlock; official provider navigation; Steam Guard external/recovery-code-only.

**Evidence:** `rust-core` has the RFC 6238 known-vector and wrong-password tests; Android native methods live in `NativeVault.kt`; `app/build.gradle.kts` compiles native JNI libraries. CI runs `cargo test` and Gradle release assembly.

## Phase 2 — Smart Notifications

**Implementation:** 3-hour WorkManager checks; Rust value/ending/wishlist/claimed/platform scoring; new-big-free, ending-soon, and wishlist types; Kotlin weekly digest and backup reminder; quiet hours; per-type/platform switches; persisted ID dedupe; deep link and notification Claim action.

**Evidence:** Rust scorer test covers claimed/platform filtering and duplicate IDs. Worker and settings are in `SmartDropWorker.kt` and `MainActivity.kt`.

## Phase 3 — Device Pairing

**Implementation:** 5-minute QR request, scan/approve flow, local device list/revoke, and Google/Meta passkey guidance. Pairing never puts vault data in the QR.

**Transfer boundary:** After approval, transfer uses Phase 4's encrypted export/import file. There is no remote relay, cross-device revocation service, or cloud sync backend in this release; the device list is local to the approving phone.

## Phase 4 — Backup and Recovery

**Implementation:** encrypted JSON export/import; separate random recovery code that encrypts a recovery export; reminders; no plaintext or automatic cloud backup.

**Evidence:** Rust backup methods reuse the authenticated vault envelope and decrypt before accepting imports. CI Rust tests cover vault password rejection.

## Phase 5 — Wishlist and More Sources

**Implementation:** local wishlist keyword matches; cloud data pipeline includes GamerPower and Epic's public free-games API. Additional Fab/Play Store/course/software RSS sources are read from `data/public_sources.json` and processed in CI, never parsed on-device. Claimed history and total worth are displayed from local state.

**Blocked subfeatures:** The checked-in RSS URLs are blank, so those four extra source categories do not emit offers until a public, stable HTTPS feed is selected. The current public offers are already free and do not provide reliable historical paid-price data; a generic price-drop alert cannot be computed without a source exposing old/new prices. No private API or guessed feed is used.

## Phase 6 — Quality

**Implementation:** universal search across offers/accounts, home-screen widget, DataStore offline cache, vault health score, claimed library/value total, English/Bangla preference and key translated navigation/home labels, first-run onboarding, skeleton cards, and haptic feedback.

**Blocked subfeature:** Bangla currently translates the navigation and primary home labels; the rest of the copy remains English. A complete translation catalog is still needed for full bilingual coverage.

**Validation status:** Python syntax checks and all 11 source/data contract tests pass locally; the live cloud preprocessing script also ran successfully against the public endpoints. Rust/Android compilation and APK artifact generation could not be run here: `cargo test --manifest-path rust-core/Cargo.toml` returned `cargo: command not found` (exit 127), and `gradle --no-daemon :app:assembleRelease` returned `gradle: command not found` (exit 127). This workspace is not a Git repository (`git rev-parse --show-toplevel` returned “not a git repository”), so I could not dispatch GitHub Actions from this session. Push these files into the intended GitHub repository to obtain the CI Rust/Gradle result and APK artifact.
