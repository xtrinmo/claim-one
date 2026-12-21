from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


class PhaseContracts(unittest.TestCase):
    def test_phase_1_native_free_accounts_auth(self):
        ui = read("app/src/main/java/com/freevault/app/MainActivity.kt")
        core = read("rust-core/src/lib.rs")
        data = read("app/src/main/java/com/freevault/app/data/FreeData.kt")
        for tab in ("Free", "Accounts", "Auth", "Devices"):
            self.assertIn(f'"{tab}"', ui)
        for service in ("Google", "Facebook", "Instagram", "Threads", "Steam", "Epic", "GOG", "Ubisoft", "EA", "Riot", "Xbox", "PlayStation", "Nintendo", "Discord", "GitHub"):
            self.assertIn(f'"{service}"', data)
            self.assertIn(service.lower(), core.lower())
        self.assertIn("Argon2id", core)
        self.assertIn("XChaCha20Poly1305", core)
        self.assertIn("nativeTotp", core)
        self.assertIn("CustomTabsIntent", ui)

    def test_phase_2_notifications_are_scheduled_and_scored(self):
        worker = read("app/src/main/java/com/freevault/app/notifications/SmartDropWorker.kt")
        core = read("rust-core/src/lib.rs")
        ui = read("app/src/main/java/com/freevault/app/MainActivity.kt")
        self.assertIn("PeriodicWorkRequestBuilder<SmartDropWorker>(3, TimeUnit.HOURS)", worker)
        for kind in ("new_big_free", "ending_soon", "wishlist_free", "weekly_digest", "backup_reminder"):
            self.assertIn(kind, worker + ui + core)
        self.assertIn("nativeScoreNotifications", core)
        self.assertIn("LocalTime.of(8, 0)", worker)
        self.assertIn("ACTION_CLAIM", worker)

    def test_phase_3_pairing_approval_and_revoke(self):
        pairing = read("app/src/main/java/com/freevault/app/security/DevicePairing.kt")
        ui = read("app/src/main/java/com/freevault/app/MainActivity.kt")
        self.assertIn("freevault-pair://approve", pairing)
        self.assertIn("fun approve", pairing)
        self.assertIn("fun revoke", pairing)
        self.assertIn("IntentIntegrator", ui)

    def test_phase_4_encrypted_backup_and_recovery(self):
        core = read("rust-core/src/lib.rs")
        native = read("app/src/main/java/com/freevault/app/security/NativeVault.kt")
        ui = read("app/src/main/java/com/freevault/app/MainActivity.kt")
        self.assertIn("create_recovery_backup", core)
        self.assertIn("nativeCreateRecoveryBackup", native)
        self.assertIn("importEncryptedBackup", native)
        self.assertIn("Encrypted backup", ui)

    def test_phase_5_public_cloud_cache_and_wishlist(self):
        workflow = read(".github/workflows/public-data.yml")
        script = read("scripts/build_giveaway_cache.py")
        data = read("app/src/main/java/com/freevault/app/data/FreeData.kt")
        self.assertIn("schedule:", workflow)
        self.assertIn("GAMERPOWER_URL", script)
        self.assertIn("EPIC_URL", script)
        self.assertIn("public_sources.json", script)
        self.assertIn("BuildConfig.PUBLIC_DATA_URL", data)
        self.assertIn("giveaways_cache", data)

    def test_phase_6_quality_features(self):
        ui = read("app/src/main/java/com/freevault/app/MainActivity.kt")
        widget = read("app/src/main/java/com/freevault/app/widget/FreeDropWidgetProvider.kt")
        data = read("app/src/main/java/com/freevault/app/data/FreeData.kt")
        self.assertIn("UniversalSearchDialog", ui)
        self.assertIn("VaultHealthCard", ui)
        self.assertIn("বাংলা", ui)
        self.assertIn("FreeDropWidgetProvider", widget)
        self.assertIn("claimed library", ui.lower())
        self.assertIn("cachedGiveaways", data)
        self.assertIn("SkeletonCard", ui)
        self.assertIn("haptic(context)", ui)

    def test_android_workflow_has_rust_and_apk_jobs_not_tauri(self):
        workflow = read(".github/workflows/android.yml")
        self.assertIn("cargo test", workflow)
        self.assertIn("cargo ndk", workflow)
        self.assertIn(":app:assembleRelease", workflow)
        self.assertIn("upload-artifact", workflow)
        self.assertNotIn("cargo tauri", workflow)


if __name__ == "__main__":
    unittest.main()
