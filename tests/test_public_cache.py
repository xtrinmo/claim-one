import http.client
import importlib.util
import unittest
from unittest.mock import patch
from datetime import datetime, timezone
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
            "thumbnail": "http://example.test/cover.jpg",
            "private_token": "must-not-be-copied",
        }])
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["id"], "123")
        self.assertEqual(rows[0]["title"], "Free Game")
        self.assertNotIn("private_token", rows[0])
        self.assertEqual(rows[0]["thumbnail"], "")
        self.assertEqual(rows[0]["source"], "GamerPower")

    def test_epic_normalizer_uses_active_free_promotions_only(self):
        rows = CACHE.normalize_epic({"data": {"Catalog": {"searchStore": {"elements": [
            {"id": "active", "title": "Free Epic Game", "productSlug": "free-epic-game", "price": {"totalPrice": {"discountPrice": 0}}, "promotions": {"promotionalOffers": [{"promotionalOffers": [{"endDate": "2099-01-01T00:00:00Z"}]}]}},
            {"id": "upcoming", "title": "Soon Game", "price": {"totalPrice": {"discountPrice": 0}}, "promotions": {"promotionalOffers": []}},
        ]}}}})
        self.assertEqual([row["id"] for row in rows], ["epic:active"])
        self.assertEqual(rows[0]["source"], "Epic Games Store")
        self.assertEqual(rows[0]["claim_url"], "https://store.epicgames.com/p/free-epic-game")

    def test_cheapshark_includes_free_and_90_percent_deals_with_direct_steam_url(self):
        rows = CACHE.normalize_cheapshark([
            {"dealID": "free", "title": "Free on Steam", "storeID": "1", "salePrice": "0", "normalPrice": "20", "savings": "100", "steamAppID": "123"},
            {"dealID": "deep", "title": "Deep Sale", "storeID": "1", "salePrice": "0.99", "normalPrice": "20", "savings": "95", "steamAppID": "456"},
            {"dealID": "ordinary", "title": "Ordinary Sale", "storeID": "1", "salePrice": "5", "normalPrice": "10", "savings": "50", "steamAppID": "789"},
        ], {"1": "Steam"})
        self.assertEqual([row["title"] for row in rows], ["Free on Steam", "Deep Sale"])
        self.assertEqual(rows[1]["claim_url"], "https://store.steampowered.com/app/456/")

    def test_expired_records_removed_and_duplicates_merge_by_title_platform(self):
        expired = {"id": "old", "title": "Expired Game", "platforms": "Steam", "end_date": "2000-01-01", "source": "GamerPower"}
        epic = {"id": "epic:1", "title": "Graveyard Keeper", "platforms": "Epic PC", "end_date": "N/A", "source": "Epic Games Store", "claim_url": "https://store.epicgames.com/p/graveyard-keeper", "image": "https://cdn.test/game.jpg"}
        gamerpower = {"id": "3901", "title": "Graveyard Keeper (Epic Games) Giveaway", "platforms": "PC, Epic Games Store", "end_date": "N/A", "source": "GamerPower", "description": "A real description"}
        rows, counts = CACHE.merge_offers({"GamerPower": [expired, gamerpower], "Epic Games Store": [epic]})
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["claim_url"], epic["claim_url"])
        self.assertEqual(rows[0]["description"], "A real description")
        self.assertEqual(counts["GamerPower"], 1)

    def test_redirect_disconnect_is_ignored(self):
        with patch.object(CACHE.urllib.request, "urlopen", side_effect=http.client.RemoteDisconnected("closed")):
            self.assertEqual(CACHE.resolve_direct_url("https://gamerpower.com/giveaway"), "")

    def test_redirect_only_accepts_recognized_storefronts(self):
        with patch.object(CACHE.urllib.request, "urlopen") as urlopen:
            urlopen.return_value.__enter__.return_value.geturl.return_value = "https://store.steampowered.com/app/123/"
            self.assertEqual(CACHE.resolve_direct_url("https://gamerpower.com/giveaway"), "https://store.steampowered.com/app/123/")
            urlopen.return_value.__enter__.return_value.geturl.return_value = "https://publisher.example.com/"
            self.assertEqual(CACHE.resolve_direct_url("https://gamerpower.com/giveaway"), "")

    def test_rejects_non_https_and_local_feed_urls(self):
        self.assertFalse(CACHE.safe_public_https("http://example.test/feed.xml"))
        self.assertFalse(CACHE.safe_public_https("https://localhost/feed.xml"))
        self.assertFalse(CACHE.safe_public_https("https://example.local/feed.xml"))
        self.assertTrue(CACHE.safe_public_https("https://example.test/feed.xml"))

    def test_empty_invalid_records_are_dropped(self):
        self.assertEqual(CACHE.normalize_gamerpower([{}, {"id": 1}, {"title": "Missing id"}]), [])


if __name__ == "__main__":
    unittest.main()
