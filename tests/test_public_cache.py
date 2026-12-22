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

    def test_cheapshark_includes_75_percent_threshold_and_other_store_platforms(self):
        rows = CACHE.normalize_cheapshark([
            {"dealID": "d75", "title": "Quarter Price", "storeID": "7", "salePrice": "5", "normalPrice": "20", "savings": "75"},
            {"dealID": "d74", "title": "Too Small", "storeID": "7", "salePrice": "5.2", "normalPrice": "20", "savings": "74"},
            {"dealID": "d95", "title": "Deep GOG Deal", "storeID": "7", "salePrice": "1", "normalPrice": "20", "savings": "95"},
            {"dealID": "dfree", "title": "Free Fanatical", "storeID": "15", "salePrice": "0", "normalPrice": "10", "savings": "100"},
        ], {"7": "GOG", "15": "Fanatical"})
        self.assertEqual([row["title"] for row in rows], ["Quarter Price", "Deep GOG Deal", "Free Fanatical"])
        self.assertEqual(rows[0]["platform_key"], "gog")
        self.assertEqual(rows[0]["platform_label"], "GOG")
        self.assertEqual(rows[0]["discount_percent"], 75)
        self.assertEqual(rows[2]["platform_key"], "other")
        self.assertEqual(rows[2]["platform_label"], "Fanatical")
        self.assertTrue(rows[2]["claim_url"].startswith("https://www.cheapshark.com/redirect?dealID="))
        self.assertEqual(rows[2]["offer_kind"], "Free game")

    def test_multi_platform_offer_expands_and_dedupes_per_platform(self):
        rows = CACHE.normalize_gamerpower([{
            "id": 77, "title": "Shared Game", "worth": "$19.99", "platforms": "PC, Steam, Playstation 5, Xbox Series X|S, Android, iOS",
            "open_giveaway_url": "https://example.test/claim", "end_date": "2099-01-01 00:00:00", "type": "Game",
        }])
        keys = sorted(row["platform_key"] for row in rows)
        self.assertEqual(keys, ["other", "playstation", "steam", "xbox"])
        self.assertEqual(len({row["id"] for row in rows}), 4)
        self.assertTrue(all(row["discount_percent"] == 100 for row in rows))
        gog = {"id": "sale", "title": "Same Game", "platforms": "Steam", "source": "CheapShark", "platform_key": "steam", "platform_label": "Steam", "discount_percent": 90, "end_date": "N/A"}
        epic = {"id": "epic:1", "title": "Same Game", "platforms": "Epic", "source": "Epic Games Store", "platform_key": "epic", "platform_label": "Epic Games Store", "discount_percent": 100, "end_date": "N/A"}
        merged, _ = CACHE.merge_offers({"CheapShark": [gog], "Epic Games Store": [epic]})
        self.assertEqual(sorted(row["platform_key"] for row in merged), ["epic", "steam"])

    def test_cheapshark_paginates_every_store_until_below_threshold(self):
        stores = [{"storeID": "1", "storeName": "Steam", "isActive": 1}, {"storeID": "7", "storeName": "GOG", "isActive": 1}, {"storeID": "99", "storeName": "Dead", "isActive": 0}]
        def make_row(page, index, savings):
            return {"dealID": f"{page}-{index}", "title": f"Game {page}-{index}", "storeID": "1", "salePrice": "1", "normalPrice": "20", "savings": str(savings), "thumb": ""}
        calls = []
        def fake_request(url):
            calls.append(url)
            if url == CACHE.CHEAPSHARK_STORES_URL:
                return stores
            if "storeID=1" in url and "pageNumber=0" in url:
                return [make_row(0, i, 80) for i in range(CACHE.CHEAPSHARK_PAGE_SIZE)]
            if "storeID=1" in url and "pageNumber=1" in url:
                return [make_row(1, 0, 70)]
            if "storeID=7" in url and "pageNumber=0" in url:
                return [make_row(7, 0, 90)]
            return []
        with patch.object(CACHE, "cheapshark_request", side_effect=fake_request):
            rows = CACHE.cheapshark_rows()
        self.assertTrue(any("storeID=1" in url and "pageNumber=0" in url for url in calls))
        self.assertTrue(any("storeID=1" in url and "pageNumber=1" in url for url in calls))
        self.assertTrue(any("storeID=7" in url for url in calls))
        self.assertFalse(any("storeID=99" in url for url in calls))
        self.assertEqual(len(rows), CACHE.CHEAPSHARK_PAGE_SIZE + 1)

    def test_empty_invalid_records_are_dropped(self):
        self.assertEqual(CACHE.normalize_gamerpower([{}, {"id": 1}, {"title": "Missing id"}]), [])


if __name__ == "__main__":
    unittest.main()
