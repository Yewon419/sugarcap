"""Starbucks Australia: product pages listed in the Yoast product sitemap, read as HTML.

robots.txt disallows `/wp-json/` and `/?rest_route=`, so the WordPress API is not used.
Each `/product/<slug>/` page carries:

- `h5.product-category`: the menu section ("Coffee & Espresso", "Iced Tea", "Bakery", ...)
- a size picker, one `div.product-description-size-selector--group` per cup with
  `input[data-size="short"]` and its label "Short<br/>(237mL)"
- `table.nutrition-table` with a size and a temperature `select` (the cups on sale) and
  rows `tr[data-size][data-temp]` ("Total Sugar (g)", "Caffeine (mg)")

The table keeps rows for cups that are not on sale (iced drinks carry a stale
`short/cold` block); only sizes in the table's size `select` are read. A few pages
publish one table per state in `data-vic` / `data-nsw` / ... attributes; the state the
page opens on (`button.active[data-state]`) is read.

Cup volume comes from the picker label and the table option ("Tall (354mL)"). Most
Short cups print 237 mL in the picker and 273 mL (or 235 mL) in the table; when the two
disagree the volume is left None. "8 fl oz" is left None too: outside the US a fl oz may be
imperial or US, so it is not converted (2026-11-28). Caffeine printed
as a band ("260-360") is a `CaffeineRange`; the site marks caffeine as approximate.

A few cells are misprints of the site (`MISPRINTS`, checked 2026-12-04 against the other
sizes of the same page): they are read as unpublished, so the catalog estimates them like any
blank. Each entry names the printed text, so a corrected page is read again as published.

Kept: menu sections that sell made-to-order drinks. Cold foam add-ons sold by weight
("Serving Size (130g)") are not cups and are skipped.
"""

from __future__ import annotations

import logging
import re
from dataclasses import dataclass

import httpx
from bs4 import BeautifulSoup, Tag

from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Brand, CaffeineRange, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text

log = logging.getLogger(__name__)

BRAND = Brand(
    id="au-starbucks",
    name="Starbucks",
    serving_note="Per cup size with standard milk, as published",
    has_size_choice=True,
)

SITEMAP_INDEX_URL = "https://www.starbucks.com.au/sitemap_index.xml"
DRINK_CATEGORIES = frozenset(
    {
        "Coffee & Espresso",
        "Cold Brew",
        "Frappuccino® Blended Coffee",
        "Frappuccino® Blended Cream",
        "Iced Beverages",
        "Iced Tea",
        "Protein",
        "Refreshers",
        "Tea & Chocolate",
    }
)
OTHER_CATEGORIES = frozenset(
    {"Bakery", "Lunch", "Snacks", "Sweet Treats", "Whole Bean Coffee", "VIA", ""}
)
TEMPERATURES = {"hot": Temperature.HOT, "cold": Temperature.ICED}
# (page slug, size, temperature, row) -> the misprinted text.
MISPRINTS: dict[tuple[str, str, str, str], str] = {
    # Short 130-180 mg next to Tall 35, Grande 45, Venti 55.
    ("classic-hot-chocolate", "short", "hot", "caffeine"): "130-180",
    # Short 130-180 mg next to Tall 35-45 and Grande/Venti 80-90.
    ("earl-grey-black-tea", "short", "hot", "caffeine"): "130-180",
    # Venti 0 g sugar and 340-475 mg next to Grande 58 g and 150 mg.
    ("white-chocolate-mocha", "venti", "hot", "total sugar"): "0",
    ("white-chocolate-mocha", "venti", "hot", "caffeine"): "340-475",
}

_LOC = re.compile(r"<loc>\s*([^<\s]+)\s*</loc>")
_ML = re.compile(r"\(\s*(\d+)\s*mL\s*\)", re.IGNORECASE)
_WEIGHT = re.compile(r"\(?\s*\d+(?:\.\d+)?\s*g\s*\)?$")
_SIZE_NAME = re.compile(r"^([^(]+?)\s*(?:\(|$)")
_GRAMS = re.compile(r"^(\d+(?:\.\d+)?)\s*(?:g)?$")
_MG = re.compile(r"^(\d+(?:\.\d+)?)\s*(?:mg)?$")
_MG_BAND = re.compile(r"^(\d+(?:\.\d+)?)\s*-\s*(\d+(?:\.\d+)?)\s*(?:mg)?$")


@dataclass(frozen=True)
class Cup:
    key: str
    label: str
    volume_ml: int | None


@dataclass(frozen=True)
class Caffeine:
    mg: float
    band: CaffeineRange | None


def sitemap_locs(xml: str) -> list[str]:
    return _LOC.findall(xml)


def product_sitemaps(index_xml: str) -> list[str]:
    found = [loc for loc in sitemap_locs(index_xml) if "/product-sitemap" in loc]
    if not found:
        raise ParseError(f"no product sitemap in {SITEMAP_INDEX_URL}")
    return found


def product_urls(sitemap_xml: str) -> list[str]:
    found = [loc for loc in sitemap_locs(sitemap_xml) if "/product/" in loc]
    if not found:
        raise ParseError("product sitemap lists no /product/ pages")
    return found


def volume_ml(text: str) -> int | None:
    """'Tall (354mL)' -> 354; 'One Size(8 fl oz)' and 'Solo (1 shot)' -> None."""
    if match := _ML.search(text):
        return int(match.group(1))
    return None


def size_name(text: str, context: str) -> str:
    match = _SIZE_NAME.match(clean_text(text))
    if match is None or not match.group(1).strip():
        raise ParseError(f"size label {text!r} has no name ({context})")
    return match.group(1).strip()


def parse_sugar(text: str, context: str) -> float | None:
    value = clean_text(text)
    if not value:
        return None
    match = _GRAMS.match(value)
    if match is None:
        raise ParseError(f"sugar: unreadable {text!r} ({context})")
    return float(match.group(1))


def parse_caffeine(text: str, context: str) -> Caffeine | None:
    value = clean_text(text)
    if not value:
        return None
    if match := _MG.match(value):
        return Caffeine(mg=float(match.group(1)), band=None)
    if match := _MG_BAND.match(value):
        low, high = float(match.group(1)), float(match.group(2))
        if low > high:
            raise ParseError(f"caffeine: inverted band {text!r} ({context})")
        return Caffeine(mg=high, band=CaffeineRange(min_mg=low, max_mg=high))
    raise ParseError(f"caffeine: unreadable {text!r} ({context})")


def as_published(url: str, size: str, temp: str, row: str, text: str) -> str:
    """`text`, or "" (unpublished) when it is a known misprint of the site (`MISPRINTS`)."""
    slug = url.rstrip("/").rsplit("/", 1)[-1]
    misprint = MISPRINTS.get((slug, size, temp, row))
    return "" if misprint is not None and clean_text(text) == misprint else text


def _active_state(soup: BeautifulSoup) -> str | None:
    button = soup.select_one("button.active[data-state]")
    return None if button is None else str(button.get("data-state"))


def _picker(soup: BeautifulSoup) -> dict[str, str]:
    """Size key -> picker label ("Short (237mL)")."""
    found: dict[str, str] = {}
    for group in soup.select("div.product-description-size-selector--group"):
        radio = group.select_one("input[data-size]")
        label = group.select_one("label span")
        if radio is None or label is None:
            continue
        found[str(radio.get("data-size"))] = clean_text(label.get_text(" "))
    return found


def _options(table: Tag, select_id: str, state: str | None) -> list[tuple[str, str]]:
    found: list[tuple[str, str]] = []
    for option in table.select(f"#{select_id} option"):
        text = clean_text(option.get_text(" "))
        if not text and state is not None:
            text = clean_text(str(option.get(f"data-{state}", "")))
        found.append((str(option.get("value", "")), text))
    return found


def cups(table: Tag, picker: dict[str, str], state: str | None, context: str) -> list[Cup]:
    """Sizes in the table's size list, and in the picker when the page has one.

    The picker names the cup; a size the table lists but the picker does not is a
    leftover row (blank on "Iced Protein Matcha with Pumpkin Protein Foam").
    """
    found: list[Cup] = []
    for key, table_text in _options(table, "product-table-serving-size", state):
        if picker and key not in picker:
            log.warning("au-starbucks: %s %s is not in the size picker, skipped", context, key)
            continue
        picker_text = picker.get(key, "")
        label = size_name(picker_text or table_text, f"{context} {key}")
        volumes = {v for v in (volume_ml(picker_text), volume_ml(table_text)) if v is not None}
        if len(volumes) > 1:
            log.warning(
                "au-starbucks: %s %s volume %r vs %r, left None",
                context,
                key,
                picker_text,
                table_text,
            )
        volume = volumes.pop() if len(volumes) == 1 else None
        found.append(Cup(key=key, label=label, volume_ml=volume))
    if not found:
        raise ParseError(f"no sizes in the nutrition table ({context})")
    return found


def is_weighed(table: Tag, state: str | None) -> bool:
    """Sold by weight ("Serving Size (130g)"), not as a cup."""
    texts = [text for _, text in _options(table, "product-table-serving-size", state)]
    return bool(texts) and all(_WEIGHT.search(text) for text in texts)


type Cell = tuple[str, str]


def nutrition_rows(table: Tag, state: str | None) -> dict[tuple[str, str], list[Cell]]:
    """(size key, temperature key) -> [(row label, value)]."""
    if state is not None and table.get(f"data-{state}"):
        source: Tag | BeautifulSoup = BeautifulSoup(
            f"<table>{table.get(f'data-{state}')}</table>", "html.parser"
        )
    else:
        source = table
    found: dict[tuple[str, str], list[Cell]] = {}
    for tr in source.select("tr[data-size][data-temp]"):
        cells = tr.find_all("td")
        if len(cells) < 2:
            continue
        key = (str(tr.get("data-size")), str(tr.get("data-temp")))
        label = clean_text(cells[0].get_text(" "))
        found.setdefault(key, []).append((label, clean_text(cells[1].get_text(" "))))
    return found


def _one(cells: list[Cell], prefix: str, context: str) -> str:
    values = {value for label, value in cells if label.lower().startswith(prefix)}
    if len(values) > 1:
        raise ParseError(f"{prefix}: conflicting rows {sorted(values)} ({context})")
    return values.pop() if values else ""


def category(soup: BeautifulSoup) -> str:
    tag = soup.select_one("h5.product-category")
    return "" if tag is None else clean_text(tag.get_text(" "))


def product_name(soup: BeautifulSoup, url: str) -> str:
    """The post title in the breadcrumb. The page heading is wrong on at least one page
    ("Iced Matcha with Dragonfruit Cold Foam & Mango Jelly" headed as another drink)."""
    tag = soup.select_one(".breadcrumb_last")
    name = "" if tag is None else clean_text(tag.get_text(" "))
    if not name:
        raise ParseError(f"no product title in the breadcrumb ({url})")
    return name


def parse_product(page: str, url: str) -> list[RawServing]:
    """One row per cup on sale, or [] for a page that is not a made-to-order drink."""
    soup = BeautifulSoup(page, "html.parser")
    section = category(soup)
    if section in OTHER_CATEGORIES:
        return []
    if section not in DRINK_CATEGORIES:
        raise ParseError(f"unknown menu section {section!r} ({url})")
    name = product_name(soup, url)
    context = f"{name} ({url})"
    table = soup.select_one("table.nutrition-table")
    if table is None:
        raise ParseError(f"no nutrition table ({context})")
    state = _active_state(soup)
    if is_weighed(table, state):
        log.info("au-starbucks: %s is sold by weight, skipped", context)
        return []
    sizes = cups(table, _picker(soup), state, context)
    temps = [key for key, _ in _options(table, "product-table-serving-temp", state)]
    unknown = [key for key in temps if key not in TEMPERATURES]
    if unknown or not temps:
        raise ParseError(f"temperatures {temps} ({context})")
    rows = nutrition_rows(table, state)
    servings: list[RawServing] = []
    for temp_key in temps:
        for cup in sizes:
            cells = rows.get((cup.key, temp_key))
            if not cells:
                continue
            where = f"{context} {cup.key}/{temp_key}"
            sugar = as_published(
                url, cup.key, temp_key, "total sugar", _one(cells, "total sugar", where)
            )
            caffeine_text = as_published(
                url, cup.key, temp_key, "caffeine", _one(cells, "caffeine", where)
            )
            caffeine = parse_caffeine(caffeine_text, where)
            servings.append(
                RawServing(
                    brand_id=BRAND.id,
                    drink_name=name,
                    category=section,
                    temperature=TEMPERATURES[temp_key],
                    size_label=cup.label,
                    volume_ml=cup.volume_ml,
                    sugar_g=parse_sugar(sugar, where),
                    caffeine_mg=None if caffeine is None else caffeine.mg,
                    caffeine_range=None if caffeine is None else caffeine.band,
                    source_url=url,
                )
            )
    if not servings:
        raise ParseError(f"no nutrition rows for the cups on sale ({context})")
    return servings


def check_unique(rows: list[RawServing]) -> None:
    """Two pages publishing the same drink, temperature and size would collide in the catalog."""
    seen: dict[tuple[str, Temperature, str], str] = {}
    for row in rows:
        key = (row.drink_name, row.temperature, row.size_label)
        if key in seen:
            raise ParseError(f"{key} published by {seen[key]} and {row.source_url}")
        seen[key] = row.source_url


def scrape(client: httpx.Client) -> list[RawServing]:
    urls: list[str] = []
    for sitemap in product_sitemaps(fetch_text(client, SITEMAP_INDEX_URL)):
        urls.extend(product_urls(fetch_text(client, sitemap)))
    rows: list[RawServing] = []
    for url in dict.fromkeys(urls):
        rows.extend(parse_product(fetch_text(client, url), url))
    check_unique(rows)
    return rows
