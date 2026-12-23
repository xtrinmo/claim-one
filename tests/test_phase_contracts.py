from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


class PhaseContracts(unittest.TestCase):
    def test_native_account_directory_and_official_login_handoff(self):
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        core = read("rust-core/src/lib.rs")
        providers = read("app/src/main/java/com/claimone/app/data/ProviderTemplates.kt")
        for tab in ("Free", "Accounts", "Auth", "Devices"):
            self.assertIn(f'"{tab}"', ui)
        for service in ("Steam", "Epic", "Google", "Facebook", "Microsoft", "Discord", "GitHub"):
            self.assertIn(f'ProviderTemplate("{service}"', providers)
        self.assertIn("CustomTabsIntent", ui)
        self.assertIn("ProviderTile", ui)
        self.assertIn("Logged in", ui)
        self.assertIn("logged_in", core)
        self.assertIn("clearTotp", core)
        self.assertIn("Argon2id", core)
        self.assertIn("XChaCha20Poly1305", core)
        self.assertIn("nativeTotp", core)

    def test_equal_width_four_tab_navigation_and_login_anywhere(self):
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        providers = read("app/src/main/java/com/claimone/app/data/ProviderTemplates.kt")
        nav = ui[ui.index("private fun FloatingPillNav"):ui.index("private fun HomeScreen")]
        for tab in ("Free", "Accounts", "Auth", "Devices"):
            self.assertIn(f'"{tab}"', nav)
        self.assertIn("height(72.dp)", nav)
        self.assertIn("Modifier.weight(1f)", nav)
        self.assertIn("Login Anywhere", ui)
        for service in ("Spotify", "Discord", "Google", "Custom"):
            self.assertIn(f'"{service}"', providers)

    def test_optional_vault_and_separately_passworded_export(self):
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        native = read("app/src/main/java/com/claimone/app/security/NativeVault.kt")
        core = read("rust-core/src/lib.rs")
        self.assertIn('getBoolean("vault_lock_enabled", false)', ui)
        self.assertIn("Skip for now", ui)
        self.assertIn("requestExportPassword = true", ui)
        self.assertIn("exportEncryptedBackup(password)", ui)
        self.assertIn("Export password must contain at least 12 characters", core)
        self.assertIn("nativeExportBackup(password)", native)

    def test_smart_notifications_are_scheduled_and_scored(self):
        worker = read("app/src/main/java/com/claimone/app/notifications/SmartDropWorker.kt")
        core = read("rust-core/src/lib.rs")
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        self.assertIn("PeriodicWorkRequestBuilder<SmartDropWorker>(3, TimeUnit.HOURS)", worker)
        for kind in ("new_big_free", "ending_soon", "wishlist_free", "weekly_digest", "backup_reminder"):
            self.assertIn(kind, worker + ui + core)
        self.assertIn("nativeScoreNotifications", core)
        self.assertIn("LocalTime.of(8, 0)", worker)
        self.assertIn("ACTION_CLAIM", worker)

    def test_device_pairing_approval_and_revoke(self):
        pairing = read("app/src/main/java/com/claimone/app/security/DevicePairing.kt")
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        self.assertIn("claimone-pair://approve", pairing)
        self.assertIn("fun approve", pairing)
        self.assertIn("fun revoke", pairing)
        self.assertIn("IntentIntegrator", ui)

    def test_encrypted_backup_and_recovery(self):
        core = read("rust-core/src/lib.rs")
        native = read("app/src/main/java/com/claimone/app/security/NativeVault.kt")
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        self.assertIn("create_recovery_backup", core)
        self.assertIn("nativeCreateRecoveryBackup", native)
        self.assertIn("importEncryptedBackup", native)
        self.assertIn("Encrypted backup", ui)
        self.assertIn("LEGACY_AAD", core)

    def test_public_sources_and_safe_cache(self):
        workflow = read(".github/workflows/public-data.yml")
        script = read("scripts/build_giveaway_cache.py")
        data = read("app/src/main/java/com/claimone/app/data/FreeData.kt")
        for token in ("GAMERPOWER_URL", "EPIC_URL", "STEAM_SEARCH_URL", "GOG_CATALOG_URL", "FREETOGAME_URL", "public_sources.json", "title_platform_key", "resolve_direct_url"):
            self.assertIn(token, script)
        self.assertIn("schedule:", workflow)
        self.assertIn("BuildConfig.PUBLIC_DATA_URL", data)
        self.assertIn("giveaways_cache", data)
        self.assertIn("cacheUpdatedKey", data)
        self.assertIn("fresh.isNotEmpty()", data)

    def test_oled_theme_and_logo_assets(self):
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        manifest = read("app/src/main/AndroidManifest.xml")
        styles = read("app/src/main/res/values/styles.xml")
        self.assertIn("darkColorScheme", ui)
        self.assertIn("#000000", styles)
        self.assertIn("windowLightStatusBar", styles)
        self.assertIn("ic_claimone_splash", ui)
        self.assertIn("@mipmap/ic_launcher", manifest)
        self.assertIn("PullToRefreshBox", ui)
        self.assertIn("includeFontPadding = false", ui)

    def test_android_workflow_has_rust_and_only_arm_splits(self):
        workflow = read(".github/workflows/android.yml")
        gradle = read("app/build.gradle.kts")
        self.assertIn("cargo test", workflow)
        self.assertIn("cargo ndk", workflow)
        self.assertIn(":app:assembleRelease", workflow)
        self.assertIn("upload-artifact", workflow)
        self.assertIn('include("arm64-v8a", "armeabi-v7a")', gradle)
        self.assertNotIn("x86", workflow + gradle)
        self.assertNotIn("cargo tauri", workflow)
        self.assertIn('applicationId = "com.claimone.app"', gradle)
        self.assertIn("dist/claim-one-arm64-v8a.apk", workflow)
        self.assertIn("dist/claim-one-armeabi-v7a.apk", workflow)
        self.assertIn("name: claim-one-apks", workflow)


    def test_persistent_animation_preferences_and_runtime_gates(self):
        source = (ROOT / "app/src/main/java/com/claimone/app/MainActivity.kt").read_text()
        for key in (
            '"anim_master"', '"anim_spring_press"', '"anim_sheet_spring_swipe"',
            '"anim_toast_style"', '"anim_pull_elastic"', '"anim_shimmer"', '"anim_speed"',
        ):
            self.assertIn(key, source)
        self.assertIn('getBoolean("anim_master", true)', source)
        self.assertIn('getString("anim_toast_style", "dynamic")', source)
        self.assertIn('getString("anim_speed", "normal")', source)
        self.assertIn('AnimationPreferences.enabled(AnimationPreferences.springPress)', source)
        self.assertIn('AnimationPreferences.enabled(AnimationPreferences.shimmer)', source)
        self.assertIn('AnimationPreferences.toastStyle == "off"', source)
        self.assertIn('value != SheetValue.Hidden || AnimationPreferences.enabled(AnimationPreferences.sheetSpringSwipe)', source)
        self.assertIn('sheetState = rememberGatedSheetState()', source)
        self.assertNotIn('sheetGesturesEnabled', source)
        self.assertIn('AnimationPreferences.enabled(AnimationPreferences.pullElastic)', source)
        self.assertIn('AnimationPreferences.save(context, "anim_speed", value)', source)

    def test_press_animation_gates_and_toggle_bounce(self):
        source = (ROOT / "app/src/main/java/com/claimone/app/MainActivity.kt").read_text()
        self.assertIn("private fun Modifier.pressScaleVisual(interactionSource: MutableInteractionSource)", source)
        self.assertIn("AnimationPreferences.enabled(AnimationPreferences.springPress)) return this", source)
        self.assertIn("springSpec(700f, 0.72f)", source)
        for usage in (
            "pressScaleVisual(saveSource)",
            "pressScaleVisual(copySource)",
            "pressScaleVisual(loginSource)",
            "pressScaleVisual(claimSource)",
        ):
            self.assertIn(usage, source)
        self.assertIn("bounce.animateTo(1.08f, springSpec(700f, 0.6f))", source)
        self.assertIn("if (AnimationPreferences.master) {", source)
        self.assertGreaterEqual(source.count("pressScaleVisual("), 8)

    def test_universal_login_method_picker_and_platform_config(self):
        config = read("app/src/main/java/com/claimone/app/auth/PlatformConfig.kt")
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        for method in ("OFFICIAL", "WEB", "MANUAL", "QR"):
            self.assertIn(method, config)
            self.assertIn(f"LoginMethod.{method}", ui)
        for platform in ("Steam", "Epic", "GOG", "Xbox", "PlayStation"):
            self.assertIn(f'name = "{platform}"', config)
        self.assertIn("No official OAuth available", config)
        self.assertIn("Not available for $name", config)
        self.assertIn("successUrlPatterns", config)
        self.assertIn("allowedDomains", config)
        self.assertIn("MethodPickerSheet", ui)
        self.assertIn("Choose a login method", ui)
        self.assertIn("Recommended", ui)
        self.assertIn("ManualLinkSheet", ui)
        self.assertIn("Web login handoff", ui)
        self.assertNotIn("Copy password", ui)
        self.assertNotIn("Password (optional)", ui)
        self.assertNotIn("password stays encrypted", ui)

    def test_official_oauth_deep_links_and_encrypted_token_store(self):
        oauth = read("app/src/main/java/com/claimone/app/auth/OAuthManager.kt")
        manifest = read("app/src/main/AndroidManifest.xml")
        store = read("app/src/main/java/com/claimone/app/auth/TokenStore.kt")
        self.assertIn("claimone://auth", oauth)
        self.assertIn("openid.mode", oauth)
        self.assertIn("check_authentication", oauth)
        self.assertIn("code_challenge_method", oauth)
        self.assertIn("S256", oauth)
        self.assertIn("XboxLive.signin offline_access", oauth)
        self.assertIn("CustomTabsIntent", oauth)
        self.assertNotIn("android.webkit.WebView", oauth)
        self.assertNotIn("android.webkit", oauth)
        self.assertIn('android:scheme="claimone"', manifest)
        self.assertIn('android:host="auth"', manifest)
        self.assertIn("AndroidKeyStore", store)
        self.assertIn("AES/GCM/NoPadding", store)
        self.assertIn("refreshToken", store)
        for field in ("platform", "loginMethod", "accountId", "displayName", "avatarUrl", "isSessionActive", "createdAt"):
            self.assertIn(field, store)
        self.assertNotIn('put("password"', store)
        self.assertNotIn("getPassword", store)
        self.assertIn("EPIC_CLIENT_ID", read("app/build.gradle.kts"))
        self.assertIn("MICROSOFT_CLIENT_ID", read("app/build.gradle.kts"))

    def test_offer_counts_are_labeled_realtime_and_exclude_expired(self):
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        data = read("app/src/main/java/com/claimone/app/data/FreeData.kt")
        self.assertIn("var liveClock by remember { mutableLongStateOf(System.currentTimeMillis()) }", ui)
        self.assertIn("val live = items.filterNot { it.isExpired(liveClock) }", ui)
        self.assertIn("if (live.size == items.size) items else live", ui)
        self.assertIn("delay(30_000)", ui)
        self.assertIn("items = activeItems", ui)
        self.assertIn('Text("${items.size} free & high-discount offers"', ui)
        self.assertIn("Icons.Filled.CardGiftcard", ui)
        self.assertIn('"Showing all free & high-discount offers"', ui)
        self.assertIn('"${filtered.size} of ${items.size} offers match"', ui)
        self.assertIn('"Showing all ${items.size} offers"', ui)
        self.assertIn('"Free & high-discount offers"', ui)
        self.assertIn("isDefaultBrowse", ui)
        self.assertIn("cacheUpdatedLabel(cacheUpdatedAt)", ui)
        self.assertIn("Feed updated ${cacheUpdatedLabel(cacheUpdatedAt)}", ui)
        self.assertNotIn('Text("${filtered.size} visible"', ui)
        self.assertNotIn('AnimatedNumber(items.size', ui)
        for platform in ("Steam", "Epic", "GOG", "Xbox", "PlayStation", "Other"):
            self.assertIn(f'"{platform}"', data[data.index("PLATFORM_FILTERS"):data.index("NOTIFICATION_TYPES")])
        self.assertIn('"$score/100"', ui)
        self.assertIn('"account linked" else "accounts linked"', ui)
        self.assertIn('"${it.seconds_left}s"', ui)

    def test_all_offers_listing_filters_sorting_and_offer_fields(self):
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        data = read("app/src/main/java/com/claimone/app/data/FreeData.kt")
        script = read("scripts/build_giveaway_cache.py")
        for field in ("platform_key", "platform_label", "offer_kind", "normal_price", "deal_price",
                      "rating_label", "rating_count", "genres", "developer"):
            self.assertIn(field, data)
        for helper in ("currentPriceValue", "originalPriceLabel", "effectiveDiscountPercent", "matchesDiscountFilter",
                       "platformKey", "platformLabel", "parseEndDateMillis", "endDateMillis"):
            self.assertIn(helper, data)
        self.assertIn("import com.claimone.app.data.originalPriceValue", ui)
        self.assertIn("originalPriceValue() ?: 0.0", ui)
        for kind in ("Free", "90%+", "75%+", "Biggest discount", "Ending soon", "Newest", "Price low to high"):
            self.assertIn(f'"{kind}"', ui)
        self.assertIn('Text("-${item.effectiveDiscountPercent()}%"', ui)
        self.assertIn("TextDecoration.LineThrough", ui)
        self.assertIn("item.currentPriceLabel()", ui)
        self.assertIn("item.originalPriceLabel()", ui)
        self.assertIn("item.expiryLabel()", ui)
        self.assertIn("Limited-time sale · end not published", ui)
        self.assertIn("No fixed end date published", ui)
        self.assertIn("PlatformBadge", ui)
        self.assertIn("platformIcon", ui)
        self.assertIn("ratingBadge", ui)
        self.assertIn("if (item.ratingBadge().isNotBlank()) OfferTag(item.ratingBadge())", ui)
        self.assertIn('val meta = listOf(item.genres.trim(), item.developer.trim())', ui)
        self.assertIn('Text("Load 30 more")', ui)
        self.assertIn('"Showing ${shown.size} of ${filtered.size} matching offers"', ui)
        self.assertNotIn("LaunchedEffect(shown.size, filtered.size)", ui)
        self.assertIn("diskCacheKey(if (retry == 0) source else null)", ui)
        self.assertIn('"Clear filters"', ui)
        self.assertIn('onResetFilters = { search = ""; platform = "All"; offerKind = "All"; sort = "Ending soon" }', ui)
        self.assertIn('if (retryLabel == "Retry") Icons.Filled.Refresh else Icons.Filled.Clear', ui)
        self.assertIn('Text(if (item.currentPriceValue() > 0.0) "Open deal" else "Claim", maxLines = 1, softWrap = false)', ui)
        self.assertIn('Text(if (item.currentPriceValue() > 0.0) "Open deal" else "Claim")', ui)
        self.assertIn('Paid deal: $paidLabel. Claim One only opens the official store page', ui)
        self.assertIn("Showing all free & high-discount offers", ui)
        self.assertIn("feedError", ui)
        self.assertIn("Could not refresh offers", data)
        self.assertIn("lastError", data)
        self.assertNotIn(".take(12)", ui)
        self.assertIn("MIN_DISCOUNT_PERCENT = 75", script)
        self.assertIn("sort_by=Price_ASC", script)
        self.assertIn("order=desc:discount", script)
        self.assertIn("STEAM_MAX_PAGES = 40", script)
        self.assertIn("GOG_MAX_PAGES = 90", script)
        self.assertIn("polite_json", script)
        self.assertIn("offer_kind", script)
        self.assertIn("deal_price", script)

    def test_public_feed_explorer_is_published_with_pages_cache(self):
        page = read("web/feed-explorer.html")
        workflow = read(".github/workflows/public-data.yml")
        self.assertIn("cp web/feed-explorer.html site/index.html", workflow)
        self.assertIn('"web/feed-explorer.html"', workflow)
        for token in (
            "Free &amp; high-discount offers", "./giveaways.json", "Ending soon", "Biggest discount", "Newest", "Price low to high",
            'data-discount="Free"', 'data-discount="90%+"', 'data-discount="75%+"',
            'data-platform="steam"', 'data-platform="epic"', 'data-platform="gog"',
            'data-platform="xbox"', 'data-platform="playstation"', 'data-platform="other"',
            "prefers-reduced-motion", "aria-live", "claim_url", "open_giveaway_url",
            "No fixed end date published", "Limited-time sale · end not published",
            "releases/latest", "Load 30 more",
        ):
            self.assertIn(token, page)
        # Offer data must be rendered through textContent; the only innerHTML use is a static icon.
        self.assertEqual(page.count("innerHTML"), 1)
        self.assertNotIn("http://", page)

    def test_vault_never_asks_for_unset_master_password(self):
        ui = read("app/src/main/java/com/claimone/app/MainActivity.kt")
        gate = ui[ui.index("private fun VaultGate("):ui.index("private fun TopHeader(")]
        self.assertNotIn("Master password", gate)
        self.assertNotIn("PasswordVisualTransformation", gate)
        self.assertNotIn("onCreate", gate)
        self.assertIn("Unlock with device credential", gate)
        self.assertIn("Retry automatic unlock", gate)
        self.assertIn("Retry automatic unlock", ui)
        self.assertIn("Claim One never asks for a separate master password.", gate)

if __name__ == "__main__":
    unittest.main()
