import importlib.util
import unittest
from pathlib import Path


SCRIPT = Path(__file__).resolve().parents[1] / "scripts" / "build_giveaway_cache.py"
SPEC = importlib.util.spec_from_file_location("giveaway_cache", SCRIPT)
CACHE = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(CACHE)


class PublicCacheTests(unittest.TestCase):
    def test_normalizes_public_giveaway_fields_without_secrets(self):
        rows = CACHE.normalize_gamerpower([{
            "id": 123,
            "title": "Free Game",
            "worth": "$19.99",
            "platforms": "Epic Games",
            "open_giveaway_url": "https://example.test/claim",
            "private_token": "must-not-be-copied",
        }])
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["id"], "123")
        self.assertEqual(rows[0]["title"], "Free Game")
        self.assertNotIn("private_token", rows[0])
        self.assertEqual(rows[0]["source"], "GamerPower")

    def test_epic_normalizer_uses_active_free_promotions_only(self):
        rows = CACHE.normalize_epic({"data": {"Catalog": {"searchStore": {"elements": [
            {"id": "active", "title": "Free Epic Game", "productSlug": "free-epic-game", "price": {"totalPrice": {"discountPrice": 0}}, "promotions": {"promotionalOffers": [{"promotionalOffers": [{"discountSetting": {"discountPercentage": 0}}]}]}},
            {"id": "upcoming", "title": "Soon Game", "price": {"totalPrice": {"discountPrice": 0}}, "promotions": {"promotionalOffers": []}},
        ]}}}})
        self.assertEqual([row["id"] for row in rows], ["epic:active"])
        self.assertEqual(rows[0]["source"], "Epic Games Store")

    def test_rejects_non_https_and_local_feed_urls(self):
        self.assertFalse(CACHE.safe_public_https("http://example.test/feed.xml"))
        self.assertFalse(CACHE.safe_public_https("https://localhost/feed.xml"))
        self.assertFalse(CACHE.safe_public_https("https://example.local/feed.xml"))
        self.assertTrue(CACHE.safe_public_https("https://example.test/feed.xml"))

    def test_empty_invalid_records_are_dropped(self):
        self.assertEqual(CACHE.normalize_gamerpower([{}, {"id": 1}, {"title": "Missing id"}]), [])


if __name__ == "__main__":
    unittest.main()
