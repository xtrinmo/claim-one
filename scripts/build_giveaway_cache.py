#!/usr/bin/env python3
"""Build a public-only, normalized offer feed for Claim One."""

from __future__ import annotations

import concurrent.futures
import http.client
import json
import re
import sys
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
CHEAPSHARK_URL = "https://www.cheapshark.com/api/1.0/deals"
FREETOGAME_URL = "https://www.freetogame.com/api/games"
MIDDLEMAN_HOSTS = {"gamerpower.com", "www.gamerpower.com", "cheapshark.com", "www.cheapshark.com", "freetogame.com", "www.freetogame.com"}
STORE_HOSTS = {
    "store.steampowered.com", "store.epicgames.com", "gog.com", "humblebundle.com",
    "play.google.com", "apps.apple.com", "itch.io", "apps.microsoft.com",
}


def fetch(url: str, accept: str = "application/json", timeout: int = 25) -> bytes:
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


def normalize_gamerpower(rows: list[dict]) -> list[dict]:
    result = []
    for row in rows:
        if not isinstance(row, dict) or row.get("id") is None or not row.get("title"):
            continue
        result.append({
            "id": str(row["id"]), "title": str(row.get("title", "")), "worth": str(row.get("worth", "N/A")),
            "thumbnail": secure_image(row.get("thumbnail", "")), "image": secure_image(row.get("image", "")),
            "description": str(row.get("description", "")), "instructions": str(row.get("instructions", "")),
            "open_giveaway_url": https_url(row.get("open_giveaway_url", "")), "published_date": str(row.get("published_date", "")),
            "type": str(row.get("type", "Game")), "platforms": str(row.get("platforms", "")),
            "end_date": str(row.get("end_date", "N/A")), "status": str(row.get("status", "Active")),
            "gamerpower_url": https_url(row.get("gamerpower_url", "")), "source": "GamerPower",
            "code": str(row.get("code", "")), "claim_url": "", "discount_percent": 0, "normal_price": "",
        })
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
        result.append({
            "id": f"epic:{game_id}", "title": title, "worth": "Free", "thumbnail": image, "image": image,
            "description": "Free on the Epic Games Store while the offer is active.", "instructions": "",
            "open_giveaway_url": f"https://store.epicgames.com/p/{urllib.parse.quote(slug, safe='-')}",
            "published_date": "", "type": "Game", "platforms": "Epic PC", "end_date": end_date,
            "status": "Active", "gamerpower_url": "", "source": "Epic Games Store",
            "code": "", "claim_url": f"https://store.epicgames.com/p/{urllib.parse.quote(slug, safe='-')}",
            "discount_percent": 100, "normal_price": str(price.get("originalPrice", "")),
        })
    return result


def normalize_cheapshark(rows: list[dict], store_names: dict[str, str]) -> list[dict]:
    result = []
    for row in rows:
        try:
            sale = float(row.get("salePrice", "-1"))
            normal = float(row.get("normalPrice", "0"))
            savings = float(row.get("savings", "0"))
        except (TypeError, ValueError):
            continue
        if not row.get("title") or not (sale == 0 or savings >= 90):
            continue
        store = store_names.get(str(row.get("storeID", "")), "")
        app_id = str(row.get("steamAppID", "") or "")
        direct = f"https://store.steampowered.com/app/{app_id}/" if store.lower() == "steam" and app_id.isdigit() else ""
        if not direct:
            direct = resolve_direct_url(f"https://www.cheapshark.com/redirect?dealID={urllib.parse.quote(str(row.get('dealID', '')), safe='')}", "CheapShark")
        result.append({
            "id": f"cheapshark:{row.get('dealID', row.get('gameID', row['title']))}", "title": str(row["title"]),
            "worth": f"${normal:.2f}" if normal > 0 else "FREE", "normal_price": f"${normal:.2f}" if normal > 0 else "",
            "thumbnail": secure_image(row.get("thumb", "")), "image": secure_image(row.get("thumb", "")),
            "description": f"{store or 'Store'} offer: ${sale:.2f} (listed regular price ${normal:.2f}). CheapShark savings {savings:.0f}%.",
            "instructions": "Verify the final price on the official store page before claiming.", "open_giveaway_url": "",
            "published_date": "", "type": "Game", "platforms": store or "PC", "end_date": "N/A", "status": "Active",
            "gamerpower_url": "", "source": "CheapShark", "code": "", "claim_url": direct,
            "discount_percent": int(round(savings)), "deal_price": f"${sale:.2f}",
        })
    return result


def cheapshark_rows() -> list[dict]:
    try:
        stores = json.loads(fetch("https://www.cheapshark.com/api/1.0/stores"))
        store_names = {str(item.get("storeID")): str(item.get("storeName", "")) for item in stores if item.get("isActive") == 1}
    except (urllib.error.URLError, TimeoutError, ValueError, TypeError, OSError) as error:
        print(f"CheapShark stores unavailable: {error}", file=sys.stderr)
        store_names = {}

    requests = [
        f"{CHEAPSHARK_URL}?upperPrice=0.01&pageSize=60",
        f"{CHEAPSHARK_URL}?pageNumber=0&pageSize=60&sortBy=Savings&desc=0",
    ]
    deals = []
    for url in requests:
        try:
            payload = json.loads(fetch(url))
            if isinstance(payload, list):
                deals.extend(payload)
        except (urllib.error.URLError, TimeoutError, ValueError, TypeError, OSError) as error:
            print(f"CheapShark deals request skipped: {error}", file=sys.stderr)
    return normalize_cheapshark(deals, store_names)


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
        urls = [str(row.get("game_url", "")) for row in rows if isinstance(row, dict)]
        with concurrent.futures.ThreadPoolExecutor(max_workers=10) as pool:
            resolved = list(pool.map(lambda url: resolve_direct_url(url, "FreeToGame"), urls))
        for row, direct in zip(rows, resolved):
            if not isinstance(row, dict) or not row.get("id") or not row.get("title"):
                continue
            result.append({
                "id": f"freetogame:{row['id']}", "title": str(row["title"]), "worth": "Free to play",
                "thumbnail": secure_image(row.get("thumbnail", "")), "image": secure_image(row.get("thumbnail", "")),
                "description": str(row.get("short_description", "")), "instructions": "",
                "open_giveaway_url": https_url(row.get("game_url", "")), "published_date": str(row.get("release_date", "")),
                "type": "Free to play · " + str(row.get("genre", "Game")), "platforms": str(row.get("platform", platform)),
                "end_date": "N/A", "status": "Active", "gamerpower_url": "", "source": "FreeToGame",
                "code": "", "claim_url": direct, "discount_percent": 0, "normal_price": "",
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
                "end_date": "N/A", "status": "Active", "gamerpower_url": "", "source": name,
                "code": code, "claim_url": "", "discount_percent": 0, "normal_price": "",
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


def title_platform_key(row: dict) -> tuple[str, str]:
    title = str(row.get("title", "")).lower().strip()
    title = re.sub(r"\s+giveaway\s*$", "", title)
    title = re.sub(r"\s*\((?:epic games?|steam|gog|xbox|playstation|pc|mobile)\)\s*$", "", title)
    title = re.sub(r"[^a-z0-9]+", " ", title).strip()
    platform = str(row.get("platforms", "")).lower()
    platform_key = next((name for token, name in (
        ("epic", "epic"), ("steam", "steam"), ("gog", "gog"), ("xbox", "xbox"),
        ("playstation", "playstation"), ("ps4", "playstation"), ("ps5", "playstation"),
        ("nintendo", "nintendo"), ("switch", "nintendo"), ("android", "android"),
        ("ios", "ios"), ("mobile", "mobile"), ("browser", "browser"), ("pc", "pc"),
        ("windows", "pc"),
    ) if token in platform), re.sub(r"[^a-z0-9]+", " ", platform).strip())
    return title, platform_key


def direct_for_gamerpower(rows: list[dict]) -> None:
    pending = [(row, row.get("open_giveaway_url", "")) for row in rows if row.get("open_giveaway_url")]
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        futures = {pool.submit(resolve_direct_url, url, "GamerPower"): row for row, url in pending}
        for future, row in futures.items():
            try:
                row["claim_url"] = future.result()
            except Exception:
                row["claim_url"] = ""


def merge_offers(groups: dict[str, list[dict]]) -> tuple[list[dict], dict[str, int]]:
    now = datetime.now(timezone.utc)
    source_counts = {source: sum(not is_expired(row, now) for row in rows) for source, rows in groups.items()}
    priority = {"Epic Games Store": 0, "GamerPower": 1, "CheapShark": 2, "FreeToGame": 3}
    unique: dict[tuple[str, str], dict] = {}
    for rows in groups.values():
        for row in rows:
            if is_expired(row, now) or not str(row.get("title", "")).strip():
                continue
            key = title_platform_key(row)
            if not key[0]:
                continue
            current = unique.get(key)
            if current is None:
                unique[key] = row
                continue
            current_score = (bool(current.get("claim_url")), bool(current.get("image") or current.get("thumbnail")), -priority.get(current.get("source", ""), 9))
            candidate_score = (bool(row.get("claim_url")), bool(row.get("image") or row.get("thumbnail")), -priority.get(row.get("source", ""), 9))
            primary, secondary = (row, current) if candidate_score > current_score else (current, row)
            merged = dict(secondary)
            merged.update({key_name: value for key_name, value in primary.items() if value not in (None, "", "N/A")})
            if not merged.get("claim_url"):
                merged["claim_url"] = secondary.get("claim_url", "")
            unique[key] = merged
    result = sorted(unique.values(), key=lambda row: (parse_expiry(str(row.get("end_date", ""))) or datetime.max.replace(tzinfo=timezone.utc), row.get("title", "").lower()))
    return result, source_counts


def main() -> None:
    output = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "site" / "giveaways.json"
    groups: dict[str, list[dict]] = {"GamerPower": [], "Epic Games Store": [], "CheapShark": [], "FreeToGame": [], "RSS": []}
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
    groups["CheapShark"] = cheapshark_rows()
    groups["FreeToGame"] = freetogame_rows()
    groups["RSS"] = rss_rows(ROOT / "data" / "public_sources.json")
    for rows in groups.values():
        for row in rows:
            if not row.get("claim_url") and row.get("open_giveaway_url"):
                row["claim_url"] = resolve_direct_url(row["open_giveaway_url"], str(row.get("source", "")))
    merged, counts = merge_offers(groups)
    if not merged and errors:
        raise SystemExit("No public data could be built: " + "; ".join(errors))
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(merged, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    print("Source counts: " + ", ".join(f"{name} {counts.get(name, 0)}" for name in ("GamerPower", "Epic Games Store", "CheapShark", "FreeToGame", "RSS")))
    print(f"Total after expiry filtering and title+platform dedupe: {len(merged)}")
    print(f"Wrote {len(merged)} normalized public offers to {output}")


if __name__ == "__main__":
    main()
