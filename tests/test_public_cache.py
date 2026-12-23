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

    @staticmethod
    def steam_row(app_id: str, title: str, discount: int, original: str, final: str) -> str:
        return f"""<a href="https://store.steampowered.com/app/{app_id}/{title.replace(' ', '_')}/?snr=1_7_7_2300_150_1"
            data-ds-appid="{app_id}" data-ds-itemkey="App_{app_id}" class="search_result_row">
            <div class="search_capsule"><img src="https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/{app_id}/capsule.jpg"></div>
            <div class="responsive_search_name_combined"><div class="search_name"><span class="title">{title}</span></div></div>
            <div class="discount_block search_discount_block" data-discount="{discount}">
                <div class="discount_pct">-{discount}%</div>
                <div class="discount_prices"><div class="discount_original_price">{original}</div><div class="discount_final_price">{final}</div></div>
            </div></a>"""

    def test_steam_parser_keeps_75_percent_and_free_offers_with_direct_urls(self):
        document = "".join([
            self.steam_row("10", "Shallow Sale", 35, "$59.99", "$38.99"),
            self.steam_row("11", "Quarter Price", 75, "$19.99", "$5.00"),
            self.steam_row("12", "Free Steam Game", 100, "$9.99", "$0.00"),
        ])
        rows = CACHE.normalize_steam(document)
        self.assertEqual([row["title"] for row in rows], ["Quarter Price", "Free Steam Game"])
        self.assertEqual(rows[0]["platform_key"], "steam")
        self.assertEqual(rows[0]["platform_label"], "Steam")
        self.assertEqual(rows[0]["discount_percent"], 75)
        self.assertEqual(rows[0]["normal_price"], "$19.99")
        self.assertEqual(rows[0]["deal_price"], "$5.00")
        self.assertEqual(rows[0]["claim_url"], "https://store.steampowered.com/app/11/")
        self.assertEqual(rows[0]["open_giveaway_url"], "https://store.steampowered.com/app/11/")
        self.assertEqual(rows[1]["discount_percent"], 100)
        self.assertEqual(rows[1]["offer_kind"], "Free game")
        self.assertTrue(rows[1]["image"].startswith("https://shared.akamai.steamstatic.com/"))

    def test_steam_rows_walk_pages_until_a_short_page(self):
        def doc(start: int, count: int) -> dict:
            return {"results_html": "".join(self.steam_row(str(start + i), f"Game {start + i}", 80, "$20.00", "$4.00") for i in range(count))}
        calls = []
        def fake(url, source):
            calls.append(url)
            page = len(calls)
            return doc(page * 1000, 100 if page < 3 else 7)
        with patch.object(CACHE, "polite_json", side_effect=fake):
            rows = CACHE.steam_rows()
        self.assertEqual(len(calls), 3)
        self.assertEqual(len(rows), 207)
        self.assertTrue(all("sort_by=Price_ASC" in url for url in calls))
        self.assertTrue(all("start=" in url for url in calls))

    def test_gog_parser_keeps_75_percent_and_builds_direct_store_links(self):
        products = [
            {"id": "1", "title": "Deep GOG Game", "storeLink": "https://www.gog.com/en/game/deep", "coverHorizontal": "https://images.gog-statics.com/deep.png",
             "price": {"discount": "-90%", "finalMoney": {"amount": "1.99"}, "baseMoney": {"amount": "19.99"}}, "releaseDate": "2020.01.02",
             "genres": [{"name": "Action"}, {"name": "Adventure"}, {"name": "Stealth"}, {"name": "Extra"}],
             "developers": ["Asobo Studio"], "reviewsRating": 45, "reviewsCount": 2043},
            {"id": "2", "title": "Shallow GOG Game", "storeLink": "https://www.gog.com/en/game/shallow",
             "price": {"discount": "-74%", "finalMoney": {"amount": "5.20"}, "baseMoney": {"amount": "19.99"}}},
            {"id": "3", "title": "Free GOG Game", "storeLink": "https://www.gog.com/en/game/free",
             "price": {"discount": "-100%", "finalMoney": {"amount": "0.00"}, "baseMoney": {"amount": "9.99"}}},
        ]
        rows = CACHE.normalize_gog(products)
        self.assertEqual([row["title"] for row in rows], ["Deep GOG Game", "Free GOG Game"])
        self.assertEqual(rows[0]["platform_key"], "gog")
        self.assertEqual(rows[0]["discount_percent"], 90)
        self.assertEqual(rows[0]["claim_url"], "https://www.gog.com/en/game/deep")
        self.assertEqual(rows[0]["deal_price"], "$1.99")
        self.assertEqual(rows[0]["normal_price"], "$19.99")
        self.assertEqual(rows[0]["genres"], "Action, Adventure, Stealth")
        self.assertEqual(rows[0]["developer"], "Asobo Studio")
        self.assertEqual(rows[0]["rating_label"], "4.5/5")
        self.assertEqual(rows[0]["rating_count"], 2043)
        self.assertEqual(rows[0]["published_date"], "2020-01-02")
        self.assertEqual(rows[1]["discount_percent"], 100)
        self.assertEqual(rows[1]["offer_kind"], "Free game")
        self.assertEqual(rows[1]["rating_label"], "")
        self.assertEqual(rows[1]["rating_count"], 0)

    def test_steam_parser_reads_release_date_and_review_summary(self):
        document = """<a href="https://store.steampowered.com/app/42/Test_Game/" data-ds-appid="42" class="search_result_row">
            <div class="search_capsule"><img src="https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/42/capsule.jpg"></div>
            <span class="title">Test Game</span>
            <div class="search_released responsive_secondrow">Sep 17, 2015</div>
            <div class="search_reviewscore responsive_secondrow"><span class="search_review_summary positive" data-tooltip-html="Mostly Positive&lt;br&gt;73% of the 10,840 user reviews for this game are positive.&lt;br&gt;&lt;br&gt;More"></span></div>
            <div class="discount_block search_discount_block" data-discount="80"><div class="discount_original_price">$29.99</div><div class="discount_final_price">$5.99</div></div></a>"""
        rows = CACHE.normalize_steam(document)
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["title"], "Test Game")
        self.assertEqual(rows[0]["published_date"], "2015-09-17")
        self.assertEqual(rows[0]["rating_label"], "73% positive")
        self.assertEqual(rows[0]["rating_count"], 10840)
        self.assertEqual(CACHE.steam_release_iso("Coming soon"), "")
        self.assertEqual(CACHE.steam_release_iso("Q4 2026"), "")
        self.assertEqual(CACHE.steam_review("No reviews yet"), ("", 0))
        self.assertEqual(CACHE.steam_review("Very Positive&lt;br&gt;94% of the 1,234 user reviews"), ("94% positive", 1234))

    def test_gog_rows_stop_after_crossing_the_discount_threshold(self):
        def products(page: int, deep: int, shallow: int) -> list[dict]:
            rows = []
            for index in range(deep):
                rows.append({"id": f"{page}-{index}", "title": f"Game {page}-{index}", "storeLink": f"https://www.gog.com/en/game/g{page}{index}",
                             "price": {"discount": "-90%", "finalMoney": {"amount": "1.00"}, "baseMoney": {"amount": "10.00"}}})
            for index in range(shallow):
                rows.append({"id": f"{page}-s{index}", "title": f"Shallow {page}-{index}", "storeLink": f"https://www.gog.com/en/game/s{page}{index}",
                             "price": {"discount": "-70%", "finalMoney": {"amount": "3.00"}, "baseMoney": {"amount": "10.00"}}})
            return rows
        calls = []
        def fake(url, source):
            calls.append(url)
            if len(calls) == 1:
                return {"products": products(len(calls), CACHE.GOG_PAGE_SIZE, 0)}
            return {"products": products(len(calls), CACHE.GOG_PAGE_SIZE - 1, 1)}
        with patch.object(CACHE, "polite_json", side_effect=fake):
            rows = CACHE.gog_rows()
        self.assertEqual(len(calls), 2)
        self.assertEqual(len(rows), CACHE.GOG_PAGE_SIZE * 2 - 1)
        self.assertTrue(all("order=desc:discount" in url for url in calls))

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

    def test_multi_platform_offer_expands_and_dedupes_per_platform(self):
        rows = CACHE.normalize_gamerpower([{
            "id": 77, "title": "Shared Game", "worth": "$19.99", "platforms": "PC, Steam, Playstation 5, Xbox Series X|S, Android, iOS",
            "open_giveaway_url": "https://example.test/claim", "end_date": "2099-01-01 00:00:00", "type": "Game",
        }])
        keys = sorted(row["platform_key"] for row in rows)
        self.assertEqual(keys, ["other", "playstation", "steam", "xbox"])
        self.assertEqual(len({row["id"] for row in rows}), 4)
        self.assertTrue(all(row["discount_percent"] == 100 for row in rows))
        gog = {"id": "sale", "title": "Same Game", "platforms": "Steam", "source": "Steam", "platform_key": "steam", "platform_label": "Steam", "discount_percent": 90, "end_date": "N/A"}
        epic = {"id": "epic:1", "title": "Same Game", "platforms": "Epic", "source": "Epic Games Store", "platform_key": "epic", "platform_label": "Epic Games Store", "discount_percent": 100, "end_date": "N/A"}
        merged, _ = CACHE.merge_offers({"Steam": [gog], "Epic Games Store": [epic]})
        self.assertEqual(sorted(row["platform_key"] for row in merged), ["epic", "steam"])

    def test_empty_invalid_records_are_dropped(self):
        self.assertEqual(CACHE.normalize_gamerpower([{}, {"id": 1}, {"title": "Missing id"}]), [])


if __name__ == "__main__":
    unittest.main()
