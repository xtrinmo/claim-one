#!/usr/bin/env python3
"""Normalize public giveaway APIs and configured public RSS feeds for the Android client."""

from __future__ import annotations

import json
import re
import sys
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parents[1]
USER_AGENT = "FreeVault-public-cache/1.0"
GAMERPOWER_URL = "https://www.gamerpower.com/api/giveaways"
EPIC_URL = "https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions?locale=en-US&country=US&allowCountries=US"


def fetch(url: str, accept: str = "application/json") -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, "Accept": accept})
    with urllib.request.urlopen(request, timeout=25) as response:
        return response.read()


def safe_public_https(url: str) -> bool:
    try:
        parsed = urlparse(url)
        host = (parsed.hostname or "").lower()
        return parsed.scheme == "https" and bool(host) and parsed.username is None and host not in {"localhost", "127.0.0.1", "::1"} and not host.endswith((".local", ".internal"))
    except ValueError:
        return False


def normalize_gamerpower(rows: list[dict]) -> list[dict]:
    result = []
    for row in rows:
        if not isinstance(row, dict) or row.get("id") is None or not row.get("title"):
            continue
        result.append({
            "id": str(row["id"]), "title": str(row.get("title", "")), "worth": str(row.get("worth", "N/A")),
            "thumbnail": str(row.get("thumbnail", "")), "image": str(row.get("image", "")),
            "description": str(row.get("description", "")), "instructions": str(row.get("instructions", "")),
            "open_giveaway_url": str(row.get("open_giveaway_url", "")), "published_date": str(row.get("published_date", "")),
            "type": str(row.get("type", "Game")), "platforms": str(row.get("platforms", "")),
            "end_date": str(row.get("end_date", "N/A")), "status": str(row.get("status", "Active")),
            "gamerpower_url": str(row.get("gamerpower_url", "")), "source": "GamerPower",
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
        # The endpoint lists active free promotions here (upcoming offers live in a separate field).
        if not active_slots or price.get("discountPrice") != 0:
            continue
        title = str(game.get("title") or "").strip()
        if not title:
            continue
        slug = str(game.get("productSlug") or re.sub(r"[^a-z0-9]+", "-", title.lower()).strip("-"))
        images = game.get("keyImages") or []
        image = next((entry.get("url", "") for entry in images if entry.get("url")), "")
        game_id = str(game.get("id") or slug)
        result.append({
            "id": f"epic:{game_id}", "title": title, "worth": "Free", "thumbnail": image, "image": image,
            "description": "Free on the Epic Games Store while the offer is active.", "instructions": "",
            "open_giveaway_url": f"https://store.epicgames.com/p/{slug}", "published_date": "", "type": "Game",
            "platforms": "Epic PC", "end_date": "N/A", "status": "Active", "gamerpower_url": "", "source": "Epic Games Store",
        })
    return result


def epic_rows() -> list[dict]:
    try:
        return normalize_epic(json.loads(fetch(EPIC_URL)))
    except (urllib.error.URLError, TimeoutError, ValueError) as error:
        print(f"Epic public API skipped: {error}", file=sys.stderr)
        return []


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
            if not title or not link.startswith("https://"):
                continue
            if not any(term in (title + body).lower() for term in ("free", "100% off", "no cost")):
                continue
            stable = re.sub(r"[^a-zA-Z0-9]", "", link)[-80:] or title
            result.append({
                "id": f"rss:{stable}", "title": title, "worth": "Free", "thumbnail": "", "image": "",
                "description": body[:500], "instructions": "", "open_giveaway_url": link, "published_date": "",
                "type": "Software", "platforms": name, "end_date": "N/A", "status": "Active",
                "gamerpower_url": "", "source": name,
            })
    return result


def main() -> None:
    output = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "site" / "giveaways.json"
    errors = []
    try:
        public_rows = normalize_gamerpower(json.loads(fetch(GAMERPOWER_URL)))
    except (urllib.error.URLError, TimeoutError, ValueError) as error:
        public_rows = []
        errors.append(f"GamerPower: {error}")
    public_rows += epic_rows()
    public_rows += rss_rows(ROOT / "data" / "public_sources.json")
    unique = {item["id"]: item for item in public_rows if item.get("id")}
    cleaned = sorted(unique.values(), key=lambda row: (row.get("published_date", ""), row["title"].lower()), reverse=True)
    if not cleaned and errors:
        raise SystemExit("No public data could be built: " + "; ".join(errors))
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(cleaned, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    print(f"Wrote {len(cleaned)} normalized public offers to {output}")


if __name__ == "__main__":
    main()
