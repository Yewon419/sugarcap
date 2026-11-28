"""Insomnia (Ireland): the nutritional information page, read as HTML.

`insomnia.ie/menu/nutritional-information` is one server-rendered page of
`table.nutrition-table`s, each under an `h2` section ("Beverages",
"Patisserie", "Sandwiches", "Seasonal", ...). A table's first header cell is
its title ("Hot Beverages", "Coffee Over Ice", "Christmas Menu"); the other
header cells name the columns, read by name: "of which Sugars (g)" and
"Caffeine (mg)". A row's first cell carries the drink and size together:
"Latte Small", "Espresso Double", "Flat White (8oz)",
"Oreo ICECAP Small - blended frappe". Teas print no size and no sugar.

Drinks only. Kept: every table in "Beverages" except the dessert tables
(sundaes, whipped ice-cream tubs and toppings), and the "Seasonal" tables whose
every row names a cup size (the Christmas drinks; the seasonal bakery and
sandwich tables name none). Other sections are food. A section the parser does
not know raises, so a new one is looked at before it is kept or dropped.

Temperature comes from the table: hot beverages are hot; iced beverages, coffee
over ice, Icecaps and milkshakes are iced. A seasonal table mixes both, so a
name with "Iced" is iced and the rest hot. The page prints one milk per drink
and no cup volume ("8oz" is kept as the size label, not converted).
"""

from __future__ import annotations

import re
from dataclasses import dataclass

import httpx
from bs4 import BeautifulSoup, Tag

from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.ids import serving_id
from sugarcap_scrape.models import Brand, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text

BRAND = Brand(
    id="ie-insomnia",
    name="Insomnia",
    serving_note="Per cup size, as published",
    has_size_choice=True,
)

PAGE_URL = "https://www.insomnia.ie/menu/nutritional-information"
SUGAR = "of which Sugars (g)"
CAFFEINE = "Caffeine (mg)"
SIZE_LABEL = "Regular"

DRINK_SECTION = "Beverages"
SEASONAL_SECTION = "Seasonal"
FOOD_SECTIONS = frozenset({"Patisserie", "Sandwiches", "Overnight Oats", "Açaí Bowls"})
DESSERT_TABLES = frozenset({"Ice-Cream Sundaes", "Whipped Ice-Cream"})
ICED_TABLE_WORDS = ("iced", "over ice", "icecap", "milkshake")

_SIZED = re.compile(
    r"^(?P<name>.+?)\s+(?:(?P<size>Small|Medium|Large|Single|Double)|\((?P<oz>\d+oz)\))"
    r"(?P<suffix>\s+-\s+.+)?$"
)
_NUMBER = re.compile(r"^\d+(?:\.\d+)?$")
_ICED_NAME = re.compile(r"\biced\b", re.IGNORECASE)


@dataclass(frozen=True)
class Cup:
    name: str
    size: str | None


@dataclass(frozen=True)
class Table:
    section: str
    title: str
    columns: tuple[str, ...]
    rows: tuple[tuple[str, ...], ...]


def split_cup(cell: str) -> Cup:
    """'Latte Small' -> ('Latte', 'Small'). A suffix after the size stays in the name."""
    text = clean_text(cell)
    match = _SIZED.match(text)
    if match is None:
        return Cup(name=text, size=None)
    size = match.group("size") or match.group("oz")
    name = clean_text(match.group("name") + (match.group("suffix") or ""))
    return Cup(name=name, size=size)


def number_cell(text: str, *, field: str, context: str) -> float | None:
    """A published number, None for an empty cell. Anything else raises."""
    value = clean_text(text)
    if not value:
        return None
    if _NUMBER.match(value) is None:
        raise ParseError(f"{field}: unreadable {text!r} ({context})")
    return float(value)


def _cells(row: Tag) -> tuple[str, ...]:
    return tuple(clean_text(cell.get_text(" ")) for cell in row.find_all(["th", "td"]))


def read_tables(html: str) -> list[Table]:
    """Every nutrition table with the `h2` section it sits under."""
    soup = BeautifulSoup(html, "html.parser")
    tables: list[Table] = []
    section: str | None = None
    for node in soup.find_all(["h2", "table"]):
        if node.name == "h2":
            section = clean_text(node.get_text(" "))
            continue
        if "nutrition-table" not in (node.get("class") or []):
            continue
        rows = [_cells(row) for row in node.find_all("tr")]
        if section is None or not rows:
            raise ParseError(f"nutrition table outside a section or empty ({PAGE_URL})")
        header = rows[0]
        tables.append(
            Table(
                section=section,
                title=header[0],
                columns=header[1:],
                rows=tuple(row for row in rows[1:] if any(row)),
            )
        )
    if not tables:
        raise ParseError(f"no nutrition tables ({PAGE_URL})")
    return tables


def is_drink_table(table: Table) -> bool:
    """Beverages minus desserts, and seasonal tables whose every row names a cup size."""
    if table.section == DRINK_SECTION:
        return table.title not in DESSERT_TABLES
    if table.section in FOOD_SECTIONS:
        return False
    if table.section == SEASONAL_SECTION:
        sized = [split_cup(row[0]).size is not None for row in table.rows]
        if all(sized):
            return True
        if not any(sized):
            return False
        raise ParseError(f"seasonal table {table.title!r} mixes sized and unsized rows")
    raise ParseError(f"unknown section {table.section!r} (table {table.title!r}, {PAGE_URL})")


def temperature_of(table: Table, name: str) -> Temperature:
    if table.section == SEASONAL_SECTION:
        return Temperature.ICED if _ICED_NAME.search(name) else Temperature.HOT
    title = table.title.lower()
    if any(word in title for word in ICED_TABLE_WORDS):
        return Temperature.ICED
    if "hot" in title:
        return Temperature.HOT
    return Temperature.BOTH


def parse_table(table: Table) -> list[RawServing]:
    if SUGAR not in table.columns:
        raise ParseError(f"no {SUGAR!r} column in {table.title!r}: {table.columns}")
    sugar_at = table.columns.index(SUGAR) + 1
    caffeine_at = table.columns.index(CAFFEINE) + 1 if CAFFEINE in table.columns else None
    rows: list[RawServing] = []
    for cells in table.rows:
        context = f"{table.title}: {cells[0]}"
        if len(cells) != len(table.columns) + 1:
            raise ParseError(f"{len(cells)} cells, header has {len(table.columns) + 1} ({context})")
        cup = split_cup(cells[0])
        caffeine = (
            None
            if caffeine_at is None
            else number_cell(cells[caffeine_at], field=CAFFEINE, context=context)
        )
        rows.append(
            RawServing(
                brand_id=BRAND.id,
                drink_name=cup.name,
                category=table.title,
                temperature=temperature_of(table, cup.name),
                size_label=cup.size or SIZE_LABEL,
                volume_ml=None,
                sugar_g=number_cell(cells[sugar_at], field=SUGAR, context=context),
                caffeine_mg=caffeine,
                source_url=PAGE_URL,
            )
        )
    return rows


def parse_page(html: str) -> list[RawServing]:
    """Every drink cup on the page.

    The page spells a drink's name differently between sizes ("Iced Dark mocha
    Large"); sizes of one drink take the first spelling so they stay one drink.
    """
    spelling: dict[tuple[str, Temperature], str] = {}
    seen: set[str] = set()
    rows: list[RawServing] = []
    for table in read_tables(html):
        if not is_drink_table(table):
            continue
        for row in parse_table(table):
            name = spelling.setdefault((row.drink_name.casefold(), row.temperature), row.drink_name)
            row = row.model_copy(update={"drink_name": name})
            sid = serving_id(row)
            if sid in seen:
                raise ParseError(f"duplicate cup {sid} ({row.category}, {PAGE_URL})")
            seen.add(sid)
            rows.append(row)
    if not rows:
        raise ParseError(f"no drink rows ({PAGE_URL})")
    return rows


def scrape(client: httpx.Client) -> list[RawServing]:
    return parse_page(fetch_text(client, PAGE_URL))
