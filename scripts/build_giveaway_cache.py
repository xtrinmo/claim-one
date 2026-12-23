#!/usr/bin/env python3
"""Build a public-only, normalized offer feed for Claim One.

The feed contains every active 100% free offer and every 75%+ discounted offer
available from the configured public sources. Offers are expanded per platform,
expired offers are removed, and duplicates are merged per game + platform.
"""

from __future__ import annotations

import concurrent.futures
import html
import http.client
import json
import re
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parents[1]
USER_AGENT = "Mozilla/5.0 (compatible; ClaimOne-public-cache/1.0; +https://github.com/xtrinmo/claim-one)"
GAMERPOWER_URL = "https://www.gamerpower.com/api/giveaways"
EPIC_URL = "https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions?locale=en-US&country=US&allowCountries=US"
FREETOGAME_URL = "https://www.freetogame.com/api/games"
STEAM_SEARCH_URL = "https://store.steampowered.com/search/results/"
GOG_CATALOG_URL = "https://catalog.gog.com/v1/catalog"
MIN_DISCOUNT_PERCENT = 75
STEAM_PAGE_SIZE = 100
STEAM_MAX_PAGES = 40
GOG_PAGE_SIZE = 48
GOG_MAX_PAGES = 90
STORE_MIN_INTERVAL = 1.05
MIDDLEMAN_HOSTS = {"gamerpower.com", "www.gamerpower.com", "freetogame.com", "www.freetogame.com"}
STORE_HOSTS = {
    "store.steampowered.com", "store.epicgames.com", "gog.com", "humblebundle.com",
    "play.google.com", "apps.apple.com", "itch.io", "apps.microsoft.com",
}
TOP_PLATFORMS = {
    "steam": "Steam",
    "epic": "Epic Games Store",
    "gog": "GOG",
    "xbox": "Xbox",
    "playstation": "PlayStation",
}

_source_guard = threading.Lock()
_source_locks: dict[str, threading.Lock] = {}
_source_last_request: dict[str, float] = {}


def fetch(url: str, accept: str = "application/json", timeout: int = 30) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": accept})
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return response.read()


def safe_public_https(url: str) -> bool:
    try:
        parsed = urlparse(url)
        host = (parsed.hostname or "").lower()
        return parsed.scheme == "https" and bool(host) and parsed.username is None and host not in {"localhost", "127.0.0.1", "::1"} and not host.endswith((".local", ".internal"))
    except ValueError:
        return False


def verified_store_url(url: str) -> bool:
    if not safe_public_https(url):
        return False
    parsed = urlparse(url)
    host = (parsed.hostname or "").lower()
    return any(host == store or host.endswith("." + store) for store in STORE_HOSTS)


def resolve_direct_url(url: str, source: str = "") -> str:
    """Follow redirects, returning only recognized storefront URLs."""
    candidate = (url or "").strip()
    if not safe_public_https(candidate):
        return ""
    try:
        request = urllib.request.Request(candidate, headers={"User-Agent": USER_AGENT, "Accept": "text/html,application/xhtml+xml,*/*"})
        with urllib.request.urlopen(request, timeout=12) as response:
            final_url = response.geturl()
        host = (urlparse(final_url).hostname or "").lower()
        if safe_public_https(final_url) and host not in MIDDLEMAN_HOSTS and verified_store_url(final_url):
            return final_url
    except (urllib.error.URLError, TimeoutError, ValueError, OSError, http.client.HTTPException):
        # One unavailable or abruptly closed redirect must not abort the whole feed.
        pass
    return ""


def platform_key_for(text: str) -> str:
    lowered = (text or "").lower()
    if "xbox" in lowered:
        return "xbox"
    if "playstation" in lowered or re.search(r"\bps[345]\b", lowered):
        return "playstation"
    if "steam" in lowered:
        return "steam"
    if "epic" in lowered:
        return "epic"
    if "gog" in lowered:
        return "gog"
    return ""


def other_platform_label(token: str) -> str:
    lowered = token.strip().lower()
    if not lowered:
        return ""
    if "itch" in lowered:
        return "Itch.io"
    if "browser" in lowered or lowered in {"web", "web browser"}:
        return "Web Browser"
    if "android" in lowered:
        return "Android"
    if lowered == "ios" or "iphone" in lowered or "ipad" in lowered:
        return "iOS"
    if "switch" in lowered or "nintendo" in lowered:
        return "Nintendo Switch"
    if "drm" in lowered:
        return "DRM-Free"
    if lowered == "vr":
        return "VR"
    if "mobile" in lowered:
        return "Mobile"
    if "pc" in lowered or "windows" in lowered or "mac" in lowered or "linux" in lowered:
        return "PC"
    return token.strip()


def platform_entries(platforms_value: str) -> list[tuple[str, str]]:
    """Return every platform a multi-platform listing belongs to.

    Known storefronts use one canonical listing each; all remaining platforms
    are grouped under the single ``other`` filter with a descriptive label.
    """
    tokens = [token.strip() for token in re.split(r"[,/;|]", platforms_value or "") if token.strip()]
    keys: list[str] = []
    other_labels: list[str] = []
    pc_seen = False
    for token in tokens:
        key = platform_key_for(token)
        if key:
            if key not in keys:
                keys.append(key)
            continue
        label = other_platform_label(token)
        if not label:
            continue
        if label == "PC":
            pc_seen = True
        elif label not in other_labels:
            other_labels.append(label)
    entries = [(key, TOP_PLATFORMS[key]) for key in keys]
    if entries:
        if other_labels:
            entries.append(("other", " / ".join(other_labels[:2])))
    else:
        label = " / ".join(other_labels[:2]) if other_labels else ("PC" if pc_seen else "Other")
        entries.append(("other", label))
    return entries


def expand_platforms(row: dict) -> list[dict]:
    """Expand one multi-platform offer into separate per-platform listings."""
    if row.get("platform_key") and row.get("platform_label"):
        expanded = dict(row)
        expanded["platforms"] = str(row["platform_label"])
        return [expanded]
    entries = platform_entries(str(row.get("platforms", "")))
    if not entries:
        entries = [("other", "Other")]
    base_id = str(row.get("id", ""))
    result = []
    for key, label in entries:
        expanded = dict(row)
        if len(entries) > 1:
            expanded["id"] = f"{base_id}:{key}"
        expanded["platform_key"] = key
        expanded["platform_label"] = label
        expanded["platforms"] = label
        result.append(expanded)
    return result


def store_platform(store_name: str) -> tuple[str, str]:
    key = platform_key_for(store_name)
    if key:
        return key, TOP_PLATFORMS[key]
    name = store_name.strip() or "Other"
    return "other", name


def offer_kind_for(text: str, fallback: str = "") -> str:
    lowered = (text or "").lower()
    if "free weekend" in lowered:
        return "Free weekend"
    if fallback and "dlc" in lowered:
        return "DLC"
    if fallback and "loot" in lowered:
        return "Loot"
    return fallback


def normalize_gamerpower(rows: list[dict]) -> list[dict]:
    result = []
    for row in rows:
        if not isinstance(row, dict) or row.get("id") is None or not row.get("title"):
            continue
        title = str(row.get("title", ""))
        worth = str(row.get("worth", "N/A"))
        description = str(row.get("description", ""))
        offer_type = str(row.get("type", "Game"))
        base = {
            "id": str(row["id"]), "title": title, "worth": worth,
            "thumbnail": secure_image(row.get("thumbnail", "")), "image": secure_image(row.get("image", "")),
            "description": description, "instructions": str(row.get("instructions", "")),
            "open_giveaway_url": https_url(row.get("open_giveaway_url", "")), "published_date": str(row.get("published_date", "")),
            "type": offer_type, "platforms": str(row.get("platforms", "")),
            "end_date": str(row.get("end_date", "N/A")), "status": str(row.get("status", "Active")),
            "gamerpower_url": https_url(row.get("gamerpower_url", "")), "source": "GamerPower",
            "code": str(row.get("code", "")), "claim_url": "",
            "discount_percent": 100, "normal_price": worth if re.search(r"[0-9]", worth) else "",
            "deal_price": "$0.00",
            "offer_kind": offer_kind_for(f"{title} {offer_type} {description}", "Free giveaway" if "free" in offer_type.lower() else offer_type),
        }
        result.extend(expand_platforms(base))
    return result


def normalize_epic(payload: dict) -> list[dict]:
    try:
        elements = payload["data"]["Catalog"]["searchStore"]["elements"]
    except (KeyError, TypeError):
        return []
    result = []
    for game in elements:
        price = (game.get("price") or {}).get("totalPrice") or {}
        promotions = (game.get("promotions") or {}).get("promotionalOffers") or []
        active_slots = [offer for group in promotions for offer in group.get("promotionalOffers", [])]
        if not active_slots or price.get("discountPrice") != 0:
            continue
        title = str(game.get("title") or "").strip()
        if not title:
            continue
        slug = str(game.get("productSlug") or re.sub(r"[^a-z0-9]+", "-", title.lower()).strip("-"))
        images = game.get("keyImages") or []
        image = next((secure_image(entry.get("url", "")) for entry in images if entry.get("url")), "")
        game_id = str(game.get("id") or slug)
        end_date = next((str(offer.get("endDate", "")) for offer in active_slots if offer.get("endDate")), "N/A")
        original = price.get("originalPrice")
        try:
            original_value = float(original) / 100.0 if original is not None else 0.0
        except (TypeError, ValueError):
            original_value = 0.0
        result.append({
            "id": f"epic:{game_id}", "title": title, "worth": f"${original_value:.2f}" if original_value > 0 else "Free",
            "thumbnail": image, "image": image,
            "description": "Free on the Epic Games Store while the offer is active.", "instructions": "",
            "open_giveaway_url": f"https://store.epicgames.com/p/{urllib.parse.quote(slug, safe='-')}",
            "published_date": "", "type": "Game", "platforms": "Epic Games Store",
            "platform_key": "epic", "platform_label": "Epic Games Store",
            "end_date": end_date, "status": "Active", "gamerpower_url": "", "source": "Epic Games Store",
            "code": "", "claim_url": f"https://store.epicgames.com/p/{urllib.parse.quote(slug, safe='-')}",
            "discount_percent": 100, "normal_price": f"${original_value:.2f}" if original_value > 0 else "",
            "deal_price": "$0.00", "offer_kind": offer_kind_for(title, "Free giveaway"),
        })
    return result


def _store_lock(source: str) -> threading.Lock:
    with _source_guard:
        if source not in _source_locks:
            _source_locks[source] = threading.Lock()
        return _source_locks[source]


def polite_json(url: str, source: str, retries: int = 4) -> object | None:
    """Fetch JSON from a public storefront with per-host spacing and 429 backoff.

    A missing page stops only that source; offers already collected stay valid.
    """
    lock = _store_lock(source)
    last_error: Exception | None = None
    for attempt in range(retries):
        with lock:
            wait = _source_last_request.get(source, 0.0) + STORE_MIN_INTERVAL - time.monotonic()
            if wait > 0:
                time.sleep(wait)
            _source_last_request[source] = time.monotonic()
        try:
            return json.loads(fetch(url))
        except urllib.error.HTTPError as error:
            last_error = error
            if error.code == 429 and attempt < retries - 1:
                time.sleep(15 * (attempt + 1))
                continue
            if 500 <= error.code < 600 and attempt < retries - 1:
                time.sleep(3 * (attempt + 1))
                continue
            break
        except (urllib.error.URLError, TimeoutError, ValueError, OSError, http.client.HTTPException) as error:
            last_error = error
            if attempt < retries - 1:
                time.sleep(3 * (attempt + 1))
                continue
            break
    print(f"{source} source skipped: {last_error}", file=sys.stderr)
    return None


def price_amount(value: object) -> float:
    match = re.search(r"(\d+(?:\.\d{1,2})?)", str(value or ""))
    if not match:
        return 0.0
    try:
        return float(match.group(1))
    except ValueError:
        return 0.0


def strip_tags(value: str) -> str:
    return " ".join(html.unescape(re.sub(r"<[^>]+>", " ", value or "")).split())


def steam_release_iso(text: str) -> str:
    raw = strip_tags(text)
    if not raw:
        return ""
    for fmt in ("%b %d, %Y", "%d %b, %Y", "%b %Y"):
        try:
            return datetime.strptime(raw, fmt).strftime("%Y-%m-%d")
        except ValueError:
            continue
    return ""


def steam_review(text: str) -> tuple[str, int]:
    """Read Steam's review tooltip into a compact label and review count."""
    plain = html.unescape(text or "")
    match = re.search(r"(\d+)%\s+of\s+the\s+([\d,]+)\s+user reviews", plain, re.I)
    if not match:
        return "", 0
    return f"{match.group(1)}% positive", int(match.group(2).replace(",", ""))


def normalize_steam(document: str) -> list[dict]:
    """Parse Steam's own specials search results into claimable deal rows.

    Steam publishes direct app URLs, current and regular prices, the discount
    badge, release date, review summary and artwork in one search response, so
    no aggregator redirect is involved.
    """
    result: list[dict] = []
    blocks = re.split(r'(?=<a\s+href="https://store\.steampowered\.com/app/)', document or "")
    for block in blocks:
        app = re.search(r'/app/(\d+)/', block)
        if not app:
            continue
        closing = block.find("</a>")
        if closing == -1:
            continue
        block = block[: closing + 4]
        title_match = re.search(r'<span class="title">(.*?)</span>', block, re.S)
        title = strip_tags(title_match.group(1)) if title_match else ""
        if not title:
            continue
        discount_match = re.search(r'data-discount="(\d+)"', block)
        final_match = re.search(r'<div class="discount_final_price">(.*?)</div>', block, re.S)
        original_match = re.search(r'<div class="discount_original_price">(.*?)</div>', block, re.S)
        discount = int(discount_match.group(1)) if discount_match else 0
        sale = price_amount(strip_tags(final_match.group(1))) if final_match else 0.0
        original = price_amount(strip_tags(original_match.group(1))) if original_match else 0.0
        if discount < MIN_DISCOUNT_PERCENT and not (sale == 0 and original > 0):
            continue
        if sale == 0 and original > 0:
            discount = 100
        image_match = re.search(r'<img src="([^"]+)"', block)
        image = secure_image(image_match.group(1)) if image_match else ""
        released_match = re.search(r'<div class="search_released[^"]*">(.*?)</div>', block, re.S)
        published = steam_release_iso(released_match.group(1)) if released_match else ""
        review_match = re.search(r'<span class="search_review_summary[^"]*"[^>]*data-tooltip-html="([^"]*)"', block)
        rating_label, rating_count = steam_review(review_match.group(1) if review_match else "")
        app_id = app.group(1)
        direct = f"https://store.steampowered.com/app/{app_id}/"
        result.append({
            "id": f"steam:{app_id}", "title": title,
            "worth": f"${original:.2f}" if original > 0 else "FREE",
            "normal_price": f"${original:.2f}" if original > 0 else "",
            "deal_price": f"${sale:.2f}",
            "thumbnail": image, "image": image,
            "description": f"Steam sale: {discount}% off. Sale pricing and availability can change; confirm on the official Steam page.",
            "instructions": "Open the official Steam page to buy or add the game to your library.",
            "open_giveaway_url": direct, "published_date": published,
            "type": "Game", "platforms": "Steam", "platform_key": "steam", "platform_label": "Steam",
            "end_date": "", "status": "Active", "gamerpower_url": "", "source": "Steam",
            "code": "", "claim_url": direct, "discount_percent": discount,
            "offer_kind": "Free game" if sale == 0 else "Deal",
            "rating_label": rating_label, "rating_count": rating_count,
        })
    return result


def steam_rows() -> list[dict]:
    """Walk Steam's specials search until the price-ordered pages run out."""
    rows: list[dict] = []
    seen: set[str] = set()
    for page in range(STEAM_MAX_PAGES):
        url = (f"{STEAM_SEARCH_URL}?query&start={page * STEAM_PAGE_SIZE}&count={STEAM_PAGE_SIZE}"
               "&dynamic_data=&snr=1_7_7_7000_7&infinite=1&specials=1&cc=US&l=en&sort_by=Price_ASC")
        payload = polite_json(url, "Steam")
        if not isinstance(payload, dict):
            break
        document = str(payload.get("results_html") or "")
        for row in normalize_steam(document):
            if row["id"] not in seen:
                seen.add(row["id"])
                rows.append(row)
        if len(re.findall(r"data-ds-appid=", document)) < STEAM_PAGE_SIZE:
            break
    return rows


def gog_discount(product: dict) -> int:
    price = product.get("price") or {}
    digits = re.sub(r"[^0-9]", "", str(price.get("discount") or ""))
    return int(digits) if digits else 0


def gog_review(product: dict) -> tuple[str, int]:
    """GOG publishes a 0-100 rating that its storefront shows on a /5 scale."""
    try:
        count = int(product.get("reviewsCount") or 0)
        score = int(product.get("reviewsRating") or 0)
    except (TypeError, ValueError):
        return "", 0
    if count <= 0 or score <= 0:
        return "", 0
    return f"{min(score, 100) / 10:.1f}/5", count


def normalize_gog(products: list[dict]) -> list[dict]:
    result: list[dict] = []
    for product in products:
        if not isinstance(product, dict):
            continue
        title = str(product.get("title") or "").strip()
        link = https_url(product.get("storeLink", ""))
        price = product.get("price") or {}
        discount = gog_discount(product)
        if not title or not link or discount < MIN_DISCOUNT_PERCENT:
            continue
        sale = price_amount((price.get("finalMoney") or {}).get("amount", price.get("final")))
        original = price_amount((price.get("baseMoney") or {}).get("amount", price.get("base")))
        if sale == 0:
            discount = 100
        image = secure_image(product.get("coverHorizontal") or product.get("coverVertical") or product.get("logo") or "")
        genres = [str(entry.get("name") or "").strip() for entry in (product.get("genres") or []) if isinstance(entry, dict)]
        developer = next((str(name).strip() for name in (product.get("developers") or []) if str(name).strip()), "")
        rating_label, rating_count = gog_review(product)
        result.append({
            "id": f"gog:{product.get('id') or title}", "title": title,
            "worth": f"${original:.2f}" if original > 0 else "FREE",
            "normal_price": f"${original:.2f}" if original > 0 else "",
            "deal_price": f"${sale:.2f}",
            "thumbnail": image, "image": image,
            "description": f"GOG sale: {discount}% off. DRM-free. Sale pricing and availability can change; confirm on the official GOG page.",
            "instructions": "Open the official GOG page to buy the game.",
            "open_giveaway_url": link, "published_date": str(product.get("releaseDate") or "").replace(".", "-"),
            "type": "Game", "platforms": "GOG", "platform_key": "gog", "platform_label": "GOG",
            "end_date": "", "status": "Active", "gamerpower_url": "", "source": "GOG",
            "code": "", "claim_url": link, "discount_percent": discount,
            "offer_kind": "Free game" if sale == 0 else "Deal",
            "genres": ", ".join(genres[:3]), "developer": developer,
            "rating_label": rating_label, "rating_count": rating_count,
        })
    return result


def gog_rows() -> list[dict]:
    """Walk GOG's catalog ordered by discount until the 75% threshold is crossed."""
    rows: list[dict] = []
    for page in range(1, GOG_MAX_PAGES + 1):
        url = (f"{GOG_CATALOG_URL}?limit={GOG_PAGE_SIZE}&order=desc:discount"
               f"&productType=in:game,pack&page={page}&countryCode=US&locale=en-US&currencyCode=USD")
        payload = polite_json(url, "GOG")
        if not isinstance(payload, dict):
            break
        products = payload.get("products") or []
        if not isinstance(products, list) or not products:
            break
        rows.extend(normalize_gog(products))
        if min(gog_discount(product) for product in products if isinstance(product, dict)) < MIN_DISCOUNT_PERCENT:
            break
        if len(products) < GOG_PAGE_SIZE:
            break
    return rows


def freetogame_rows() -> list[dict]:
    result = []
    for platform in ("pc", "browser"):
        try:
            rows = json.loads(fetch(f"{FREETOGAME_URL}?platform={platform}"))
        except (urllib.error.URLError, TimeoutError, ValueError) as error:
            print(f"FreeToGame {platform} source skipped: {error}", file=sys.stderr)
            continue
        if not isinstance(rows, list):
            continue
        for row in rows:
            if not isinstance(row, dict) or not row.get("id") or not row.get("title"):
                continue
            label = "Web Browser" if platform == "browser" else "PC"
            title = str(row["title"])
            result.append({
                "id": f"freetogame:{row['id']}", "title": title, "worth": "Free to play",
                "thumbnail": secure_image(row.get("thumbnail", "")), "image": secure_image(row.get("thumbnail", "")),
                "description": str(row.get("short_description", "")), "instructions": "",
                "open_giveaway_url": https_url(row.get("game_url", "")), "published_date": str(row.get("release_date", "")),
                "type": "Free to play · " + str(row.get("genre", "Game")), "platforms": label,
                "platform_key": "other", "platform_label": label,
                "end_date": "N/A", "status": "Active", "gamerpower_url": "", "source": "FreeToGame",
                "code": "", "claim_url": "", "discount_percent": 100, "normal_price": "",
                "deal_price": "$0.00", "offer_kind": "Free to play",
                "genres": str(row.get("genre") or "").strip(), "developer": str(row.get("developer") or "").strip(),
            })
    return result


def rss_rows(config_path: Path) -> list[dict]:
    try:
        config = json.loads(config_path.read_text(encoding="utf-8"))
    except FileNotFoundError:
        return []
    result = []
    for feed in config.get("feeds", []):
        name, url = str(feed.get("name", "Public RSS")), str(feed.get("url", "")).strip()
        if not url:
            continue
        if not safe_public_https(url):
            print(f"Rejected non-public HTTPS RSS feed: {name}", file=sys.stderr)
            continue
        try:
            root = ET.fromstring(fetch(url, "application/rss+xml, application/atom+xml, application/xml, text/xml"))
        except (urllib.error.URLError, TimeoutError, ET.ParseError, ValueError) as error:
            print(f"RSS source skipped ({name}): {error}", file=sys.stderr)
            continue
        for entry in root.iter():
            if entry.tag.rsplit("}", 1)[-1].lower() not in {"item", "entry"}:
                continue
            fields = {child.tag.rsplit("}", 1)[-1].lower(): child for child in list(entry)}
            title = " ".join("".join(fields["title"].itertext()).split()) if "title" in fields else ""
            link = ""
            if "link" in fields:
                link = fields["link"].attrib.get("href", "") or "".join(fields["link"].itertext()).strip()
            body = ""
            for key in ("description", "summary", "content", "encoded"):
                if key in fields:
                    body += " " + " ".join("".join(fields[key].itertext()).split())
            text = title + " " + body
            if not title or not link.startswith("https://"):
                continue
            if not any(term in text.lower() for term in ("free", "100% off", "no cost", "coupon", "promo code")):
                continue
            code = ""
            for key in ("code", "coupon", "coupon_code", "promocode"):
                if key in fields:
                    code = "".join(fields[key].itertext()).strip()
                    if code:
                        break
            if not code:
                match = re.search(r"(?:coupon|promo(?:tion)?|discount)\s+code\s*[:#-]?\s*([A-Z0-9-]{4,24})", text, re.I)
                code = match.group(1).upper() if match else ""
            stable = re.sub(r"[^a-zA-Z0-9]", "", link)[-80:] or title
            result.append({
                "id": f"rss:{stable}", "title": title, "worth": "Free", "thumbnail": "", "image": "",
                "description": body[:500], "instructions": "", "open_giveaway_url": link, "published_date": "",
                "type": "Coupon" if code or "coupon" in text.lower() else "Software", "platforms": name,
                "platform_key": "other", "platform_label": name,
                "end_date": "N/A", "status": "Active", "gamerpower_url": "", "source": name,
                "code": code, "claim_url": "", "discount_percent": 100, "normal_price": "",
                "deal_price": "$0.00", "offer_kind": "Coupon" if code else "Free",
            })
    return result


def https_url(value: object) -> str:
    text = str(value or "").strip()
    return text if safe_public_https(text) else ""


def secure_image(value: object) -> str:
    return https_url(value)


def parse_expiry(value: str) -> datetime | None:
    raw = (value or "").strip()
    if not raw or raw.lower() in {"n/a", "never", "unknown"}:
        return None
    try:
        parsed = datetime.fromisoformat(raw.replace("Z", "+00:00"))
        return parsed.replace(tzinfo=timezone.utc) if parsed.tzinfo is None else parsed.astimezone(timezone.utc)
    except ValueError:
        pass
    for fmt in ("%Y-%m-%d %H:%M:%S", "%Y-%m-%d"):
        try:
            return datetime.strptime(raw, fmt).replace(tzinfo=timezone.utc)
        except ValueError:
            continue
    return None


def is_expired(row: dict, now: datetime | None = None) -> bool:
    expiry = parse_expiry(str(row.get("end_date", "")))
    return expiry is not None and expiry <= (now or datetime.now(timezone.utc))


def title_platform_key(row: dict) -> tuple[str, str, str]:
    title = str(row.get("title", "")).lower().strip()
    title = re.sub(r"\s+giveaway\s*$", "", title)
    title = re.sub(r"\s*\((?:epic games?|steam|gog|xbox|playstation|pc|mobile)\)\s*$", "", title)
    title = re.sub(r"[^a-z0-9]+", " ", title).strip()
    platform_key = str(row.get("platform_key", "")).strip().lower()
    platform_label = str(row.get("platform_label", "")).strip()
    if not platform_key:
        platform_label = str(row.get("platforms", "")).strip() or "Other"
        platform_key = platform_key_for(platform_label) or "other"
    return title, platform_key, re.sub(r"[^a-z0-9]+", " ", platform_label.lower()).strip()


def direct_for_gamerpower(rows: list[dict]) -> None:
    pending = [(row, row.get("open_giveaway_url", "")) for row in rows if row.get("open_giveaway_url")]
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        futures = {pool.submit(resolve_direct_url, url, "GamerPower"): row for row, url in pending}
        for future, row in futures.items():
            try:
                row["claim_url"] = future.result()
            except Exception:
                row["claim_url"] = ""



def merge_score(row: dict, priority: dict[str, int]) -> tuple:
    """Prefer the free/cheapest, deepest-discount, claimable copy of a listing."""
    try:
        deal = float(str(row.get("deal_price", "")).replace("$", "") or 0)
    except (TypeError, ValueError):
        deal = 0.0
    try:
        discount = int(row.get("discount_percent", 0) or 0)
    except (TypeError, ValueError):
        discount = 0
    free = 1 if discount >= 100 or deal == 0 else 0
    return (
        free,
        discount,
        bool(row.get("claim_url")),
        bool(row.get("image") or row.get("thumbnail")),
        -priority.get(str(row.get("source", "")), 9),
    )


def merge_offers(groups: dict[str, list[dict]]) -> tuple[list[dict], dict[str, int]]:
    now = datetime.now(timezone.utc)
    source_counts = {source: sum(not is_expired(row, now) for row in rows) for source, rows in groups.items()}
    priority = {"Epic Games Store": 0, "GamerPower": 1, "GOG": 2, "Steam": 3, "FreeToGame": 4}
    unique: dict[tuple[str, str, str], dict] = {}
    for rows in groups.values():
        for raw in rows:
            for row in expand_platforms(raw):
                if is_expired(row, now) or not str(row.get("title", "")).strip():
                    continue
                key = title_platform_key(row)
                if not key[0]:
                    continue
                current = unique.get(key)
                if current is None:
                    unique[key] = row
                    continue
                primary, secondary = (row, current) if merge_score(row, priority) > merge_score(current, priority) else (current, row)
                merged = dict(secondary)
                merged.update({key_name: value for key_name, value in primary.items() if value not in (None, "", "N/A")})
                if not merged.get("claim_url"):
                    merged["claim_url"] = secondary.get("claim_url", "")
                unique[key] = merged
    result = sorted(unique.values(), key=lambda row: (parse_expiry(str(row.get("end_date", ""))) or datetime.max.replace(tzinfo=timezone.utc), -int(row.get("discount_percent", 0) or 0), str(row.get("title", "")).lower()))
    return result, source_counts


def main() -> None:
    output = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "site" / "giveaways.json"
    groups: dict[str, list[dict]] = {"GamerPower": [], "Epic Games Store": [], "Steam": [], "GOG": [], "FreeToGame": [], "RSS": []}
    errors = []
    try:
        rows = json.loads(fetch(GAMERPOWER_URL))
        groups["GamerPower"] = normalize_gamerpower(rows)
        direct_for_gamerpower(groups["GamerPower"])
    except (urllib.error.URLError, TimeoutError, ValueError) as error:
        errors.append(f"GamerPower: {error}")
    try:
        groups["Epic Games Store"] = normalize_epic(json.loads(fetch(EPIC_URL)))
    except (urllib.error.URLError, TimeoutError, ValueError) as error:
        print(f"Epic public API skipped: {error}", file=sys.stderr)
    groups["Steam"] = steam_rows()
    groups["GOG"] = gog_rows()
    groups["FreeToGame"] = freetogame_rows()
    groups["RSS"] = rss_rows(ROOT / "data" / "public_sources.json")
    merged, counts = merge_offers(groups)
    if not merged and errors:
        raise SystemExit("No public data could be built: " + "; ".join(errors))
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(merged, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    print("Source counts: " + ", ".join(f"{name} {counts.get(name, 0)}" for name in ("GamerPower", "Epic Games Store", "Steam", "GOG", "FreeToGame", "RSS")))
    print(f"Total after expiry filtering and title+platform dedupe: {len(merged)}")
    print(f"Wrote {len(merged)} normalized public offers to {output}")


if __name__ == "__main__":
    main()
