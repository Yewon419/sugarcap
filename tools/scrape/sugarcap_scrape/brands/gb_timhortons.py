"""Tim Hortons UK: the menu page lists every product, one HTML page per (product, size).

`timhortons.co.uk/menu` groups `information/{id}` links under `h5` section headings
("Hot Beverage", "Cold Beverage"). A product page shows the default size and links
the others in `div.sizes` (`information/4/small`, `information/4` = Medium,
`information/4/large`); a product sold in one size has no size block. Its nutrition
table gives "Serving Size" ("16 oz") and "of which Sugars" ("14g"). The cup volume is left
None: outside the US an "oz" cup may be imperial or US, so it is not converted (2026-11-28).
Caffeine is only mentioned, never given.

Kept: the two beverage sections. Dropped: milk portions sold as add-ons
("Oat Milk", "Semi-Skimmed Milk") and the soft drinks (Coca-Cola and friends).
"""

from __future__ import annotations

import re
from typing import NamedTuple

import httpx
from bs4 import BeautifulSoup, Tag

from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Brand, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text

BRAND = Brand(
    id="gb-timhortons",
    name="Tim Hortons",
    serving_note="Per cup size, as published",
    has_size_choice=True,
)

BASE_URL = "https://timhortons.co.uk"
MENU_URL = BASE_URL + "/menu"
INFO_URL = BASE_URL + "/information/{id}"
SECTIONS = {"Hot Beverage": Temperature.HOT, "Cold Beverage": Temperature.ICED}
ONE_SIZE = "Regular"
SIZE_ORDER = {"Small": 0, ONE_SIZE: 1, "Medium": 2, "Large": 3}

_NOT_DRINKS = re.compile(
    r"^(?:(?:Semi-Skimmed|Skimmed|Whole|Oat|Coconut|Soya|Almond) Milk"
    r"|Coca-Cola.*|Diet Coke|Fanta.*|Sprite.*|Dr Pepper.*|Pepsi.*|7UP.*)$"
)
_GRAMS = re.compile(r"^(\d+(?:\.\d+)?)\s*g$")
_INFO_ID = re.compile(r"information/(\d+)")


class MenuItem(NamedTuple):
    id: int
    name: str
    category: str
    temperature: Temperature


class Detail(NamedTuple):
    name: str
    size_label: str
    other_sizes: tuple[tuple[str, str], ...]
    sugar_g: float | None


def parse_menu(page: str) -> list[MenuItem]:
    """Every beverage once, in menu order."""
    soup = BeautifulSoup(page, "html.parser")
    items: list[MenuItem] = []
    seen: set[int] = set()
    for group in soup.select("div.menu-items"):
        heading = group.find("h5")
        if not isinstance(heading, Tag):
            continue
        section = clean_text(heading.get_text(" "))
        temperature = SECTIONS.get(section)
        if temperature is None:
            continue
        for link in group.select("a[href]"):
            match = _INFO_ID.search(str(link.get("href", "")))
            if match is None:
                continue
            name = clean_text(link.get_text(" "))
            item_id = int(match.group(1))
            if not name:
                raise ParseError(f"information/{item_id} has no name ({MENU_URL})")
            if item_id in seen or _NOT_DRINKS.match(name):
                continue
            seen.add(item_id)
            items.append(MenuItem(item_id, name, section, temperature))
    if not items:
        raise ParseError(f"no beverage sections on {MENU_URL}")
    return items


def sugar_g(cell: str, context: str) -> float | None:
    value = clean_text(cell)
    if value in {"", "-", "N/A"}:
        return None
    match = _GRAMS.match(value)
    if match is None:
        raise ParseError(f"of which Sugars: unreadable {cell!r} ({context})")
    return float(match.group(1))


def _table(soup: BeautifulSoup, context: str) -> dict[str, str]:
    table = soup.select_one("div.information_detail table")
    if table is None:
        raise ParseError(f"no nutrition table ({context})")
    rows: dict[str, str] = {}
    for tr in table.select("tr"):
        th, td = tr.find("th"), tr.find("td")
        if isinstance(th, Tag) and isinstance(td, Tag):
            rows[clean_text(th.get_text(" "))] = td.get_text(" ")
    return rows


def _sizes(soup: BeautifulSoup, context: str) -> tuple[str, tuple[tuple[str, str], ...]]:
    """(this page's size, the other sizes' (label, url)). One-size products have no block."""
    block = soup.select_one("div.detail div.sizes")
    if block is None:
        return ONE_SIZE, ()
    current: str | None = None
    others: list[tuple[str, str]] = []
    for cell in block.find_all("div", recursive=False):
        link = cell.find("a")
        if not isinstance(link, Tag):
            raise ParseError(f"size cell without a link ({context})")
        code = clean_text(link.get_text(" "))
        label = clean_text(cell.get_text(" ")).removeprefix(code).strip()
        if not label:
            raise ParseError(f"size cell {code!r} without a label ({context})")
        if "active" in (link.get("class") or []):
            current = label
        else:
            others.append((label, str(link.get("href", "")).strip()))
    if current is None:
        raise ParseError(f"no active size ({context})")
    return current, tuple(others)


def parse_detail(page: str, url: str) -> Detail:
    soup = BeautifulSoup(page, "html.parser")
    heading = soup.select_one("div.detail h1")
    if heading is None:
        raise ParseError(f"no product name ({url})")
    name = clean_text(heading.get_text(" "))
    size_label, others = _sizes(soup, url)
    table = _table(soup, url)
    if "of which Sugars" not in table:
        raise ParseError(f"no 'of which Sugars' row ({url})")
    return Detail(
        name=name,
        size_label=size_label,
        other_sizes=others,
        sugar_g=sugar_g(table["of which Sugars"], url),
    )


def _row(item: MenuItem, detail: Detail, url: str) -> RawServing:
    return RawServing(
        brand_id=BRAND.id,
        drink_name=item.name,
        category=item.category,
        temperature=item.temperature,
        size_label=detail.size_label,
        volume_ml=None,
        sugar_g=detail.sugar_g,
        caffeine_mg=None,
        source_url=url,
    )


def scrape_item(client: httpx.Client, item: MenuItem) -> list[RawServing]:
    """Default-size page first, then each linked size, as the site orders them."""
    url = INFO_URL.format(id=item.id)
    first = parse_detail(fetch_text(client, url), url)
    rows = {first.size_label: _row(item, first, url)}
    for label, size_url in first.other_sizes:
        detail = parse_detail(fetch_text(client, size_url), size_url)
        if detail.size_label != label:
            raise ParseError(f"{size_url} shows size {detail.size_label!r}, linked as {label!r}")
        rows[label] = _row(item, detail, size_url)
    order = [label for label, _ in first.other_sizes] + [first.size_label]
    ranked = sorted(order, key=lambda label: SIZE_ORDER.get(label, len(SIZE_ORDER)))
    return [rows[label] for label in ranked]


def scrape(client: httpx.Client) -> list[RawServing]:
    rows: list[RawServing] = []
    for item in parse_menu(fetch_text(client, MENU_URL)):
        rows.extend(scrape_item(client, item))
    return rows
