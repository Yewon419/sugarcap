"""Zarraffa's Coffee: the Squarespace menu lists, then one product page per drink.

robots.txt disallows `/api/` and `?format=json`, so both are avoided. The store
collection is filtered by category in the plain page URL (`/products?category=Hot+Drinks`,
`Cold Drinks`); the other categories are food, beans and merchandise.

Each product page has a `div.nutrition-info` table: a header row naming the cups
("Short 8oz", "Tall 14oz", "Single 30mL") and one value per cup in the "Sugars (g)" row.
Caffeine is not published. Teas publish energy only, so their sugar is None.
"Iced Flavoured Milk" prints four tables, one per fudge flavour, without naming them;
its sugar is left None because no table can be tied to a flavour.

Cup volume is read only when printed in mL. An "oz" cup is left None: outside the US it may
be imperial or US, so it is not converted (2026-11-28).
"Less than 1 g" is counted as its bound, 1 g. Temperature comes from the menu list.
"""

from __future__ import annotations

import logging
import re
from dataclasses import dataclass

import httpx
from bs4 import BeautifulSoup, Tag

from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Brand, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text

log = logging.getLogger(__name__)

BRAND = Brand(
    id="au-zarraffas",
    name="Zarraffa's Coffee",
    serving_note="Per cup size with standard milk, as published",
    has_size_choice=True,
)

BASE_URL = "https://zarraffas.com"
MENU_LISTS = {
    "Hot Drinks": f"{BASE_URL}/products?category=Hot+Drinks",
    "Cold Drinks": f"{BASE_URL}/products?category=Cold+Drinks",
}
LIST_TEMPERATURES = {"Hot Drinks": Temperature.HOT, "Cold Drinks": Temperature.ICED}

_PRODUCT_LINK = re.compile(r"^/products/([a-z0-9-]+)$")
_CUP = re.compile(
    r"^(?P<name>[A-Za-z][A-Za-z ]*?)\s*\(?\s*(?P<amount>\d+(?:\.\d+)?)\s*(?P<unit>oz|ml)\s*\)?$",
    re.IGNORECASE,
)
_GRAMS = re.compile(r"^(\d+(?:\.\d+)?)\s*(?:g)?$")
_LESS_THAN = re.compile(r"^less than\s+(\d+(?:\.\d+)?)\s*g$", re.IGNORECASE)


@dataclass(frozen=True)
class MenuItem:
    slug: str
    category: str
    temperature: Temperature


@dataclass(frozen=True)
class Cup:
    label: str
    volume_ml: int | None


def product_slugs(page: str) -> list[str]:
    """Product slugs in list order from one store collection page."""
    soup = BeautifulSoup(page, "html.parser")
    slugs: list[str] = []
    for link in soup.select("a.ProductList-item-link"):
        match = _PRODUCT_LINK.match(str(link.get("href", "")))
        if match is None:
            raise ParseError(f"unexpected product link {link.get('href')!r}")
        slugs.append(match.group(1))
    if not slugs:
        raise ParseError("no products in the collection page")
    return list(dict.fromkeys(slugs))


def menu_items(lists: dict[str, list[str]]) -> list[MenuItem]:
    """A drink listed under both hot and cold menus is `both`."""
    seen: dict[str, list[str]] = {}
    for category, slugs in lists.items():
        for slug in slugs:
            seen.setdefault(slug, []).append(category)
    return [
        MenuItem(
            slug=slug,
            category=" / ".join(categories),
            temperature=(
                LIST_TEMPERATURES[categories[0]] if len(categories) == 1 else Temperature.BOTH
            ),
        )
        for slug, categories in seen.items()
    ]


def parse_cup(text: str, context: str) -> Cup:
    """'Short 8oz' -> Short with no volume, 'Single 30mL' -> Single 30 mL."""
    match = _CUP.match(clean_text(text))
    if match is None:
        raise ParseError(f"cup header {text!r} has no size and volume ({context})")
    amount = float(match.group("amount"))
    volume = None if match.group("unit").lower() == "oz" else round(amount)
    return Cup(label=match.group("name").strip(), volume_ml=volume)


def parse_sugar(text: str, context: str) -> float | None:
    value = clean_text(text)
    if not value:
        return None
    if match := _GRAMS.match(value):
        return float(match.group(1))
    if match := _LESS_THAN.match(value):
        return float(match.group(1))
    raise ParseError(f"sugar: unreadable {text!r} ({context})")


def _cells(tr: Tag) -> list[str]:
    return [clean_text(cell.get_text(" ")) for cell in tr.find_all(["th", "td"])]


@dataclass(frozen=True)
class Table:
    cups: tuple[Cup, ...]
    sugar: tuple[float | None, ...]


def parse_table(table: Tag, context: str) -> Table:
    rows = [_cells(tr) for tr in table.select("tr")]
    header = next((row for row in rows if row and row[0].lower().startswith("nutritional")), None)
    if header is None:
        raise ParseError(f"nutrition table without a cup header ({context})")
    cups = tuple(parse_cup(text, context) for text in header[1:])
    if not cups:
        raise ParseError(f"nutrition table names no cups ({context})")
    sugar_rows = [row for row in rows if row and "sugars" in row[0].lower()]
    if len(sugar_rows) > 1:
        raise ParseError(f"{len(sugar_rows)} sugar rows ({context})")
    if not sugar_rows:
        return Table(cups=cups, sugar=tuple(None for _ in cups))
    values = sugar_rows[0][1:]
    if len(values) != len(cups):
        raise ParseError(f"sugar row {sugar_rows[0]} does not match cups {header} ({context})")
    return Table(cups=cups, sugar=tuple(parse_sugar(v, context) for v in values))


def parse_product(page: str, item: MenuItem) -> list[RawServing]:
    url = f"{BASE_URL}/products/{item.slug}"
    soup = BeautifulSoup(page, "html.parser")
    title = soup.select_one("h1.ProductItem-details-title")
    name = "" if title is None else clean_text(title.get_text(" "))
    if not name:
        raise ParseError(f"no product title ({url})")
    context = f"{name} ({url})"
    tables = [parse_table(t, context) for t in soup.select("div.nutrition-info table")]
    if not tables:
        raise ParseError(f"no nutrition table ({context})")
    cups = tables[0].cups
    if any(table.cups != cups for table in tables):
        raise ParseError(f"nutrition tables name different cups ({context})")
    sugar = tables[0].sugar
    if any(table.sugar != sugar for table in tables):
        log.warning(
            "au-zarraffas: %s has %d unlabelled tables, sugar left None", context, len(tables)
        )
        sugar = tuple(None for _ in cups)
    return [
        RawServing(
            brand_id=BRAND.id,
            drink_name=name,
            category=item.category,
            temperature=item.temperature,
            size_label=cup.label,
            volume_ml=cup.volume_ml,
            sugar_g=grams,
            caffeine_mg=None,
            source_url=url,
        )
        for cup, grams in zip(cups, sugar, strict=True)
    ]


def scrape(client: httpx.Client) -> list[RawServing]:
    lists = {
        category: product_slugs(fetch_text(client, url)) for category, url in MENU_LISTS.items()
    }
    rows: list[RawServing] = []
    for item in menu_items(lists):
        rows.extend(parse_product(fetch_text(client, f"{BASE_URL}/products/{item.slug}"), item))
    return rows
