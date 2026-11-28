"""Booster Juice (Canada): the nutrition guide PDF linked from the site footer, read as text.

The guide URL carries the edition ("2026-09-NutritionGuide-ENG.pdf?v=..."), so the
current link is read from the home page. Each page repeats a header block (one
column name per line, "Calories (kcal)" to "Caffeine (mg)"), then group titles in
capitals and rows like

    Strawberry Sunshine (R) 710 mL 410 1.0 0.5 0.0 4.0 97 3 76 0 50 700 125 1.25 0

The size letter is spelled out by the page's legend line ("(R): Regular Size |
(S) Snack Size"); a row without a letter has one size and is labelled with its
printed serving size. Volumes are kept only when printed in mL; shots are
printed in oz and keep `volume_ml` None.

Kept: smoothies, Mix'rs, fresh juices and shots. Dropped: bowls, booster balls
and bars, paninis and wraps (food, served "1 item"). The guide does not say hot
or iced, so every drink is `both`.
"""

from __future__ import annotations

import io
import re
from typing import NamedTuple

import httpx
from pypdf import PdfReader

from sugarcap_scrape.http import fetch_bytes, fetch_text
from sugarcap_scrape.models import Brand, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text

BRAND = Brand(
    id="ca-boosterjuice",
    name="Booster Juice",
    serving_note="Per cup size, as published",
    has_size_choice=True,
)

HOME_URL = "https://boosterjuice.com/en-ca"
PAGE_TITLE = "NUTRITION GUIDE"
FIRST_COLUMN = "Calories (kcal)"
LAST_COLUMN = "Caffeine (mg)"
SUGAR = "Sugar (g)"
CARBS = "Carbohydrate (g)"
CAFFEINE = "Caffeine (mg)"
DRINK_GROUPS = frozenset({"SMOOTHIES", "BOOSTER MIX\u2019RS", "FRESH JUICES", "SHOTS"})
FOOD_GROUPS = frozenset(
    {"BOWLS", "BOOSTER BALLS", "BOOSTER BARS", "GRILLED FRESH", "PANINIS", "WRAPS"}
)
FOOD_UNIT = "item"

_GUIDE_LINK = re.compile(
    r"href=\"((?:https:)?//cdn\.shopify\.com/[^\"]*NutritionGuide-ENG\.pdf[^\"]*)\""
)
_COLUMN = re.compile(r"[A-Z][A-Za-z ]*?\s?\((?:kcal|g|mg)\)")
_ROW = re.compile(
    r"^(?P<name>.+?)(?: \((?P<letter>[A-Z])\))? (?P<amount>\d+(?:\.\d+)?) (?P<unit>mL|ml|oz|item)"
    r"(?P<values>(?: \d+(?:\.\d+)?)+)$"
)
_LEGEND = re.compile(r"\((?P<letter>[A-Z])\):? (?P<name>[A-Za-z]+) Size")
_ML_UNITS = frozenset({"mL", "ml"})


class Row(NamedTuple):
    name: str
    letter: str | None
    serving: str
    volume_ml: int | None
    is_food: bool
    values: tuple[float, ...]


def guide_url(home_html: str) -> str:
    """The current English guide link in the home page footer."""
    links = set(_GUIDE_LINK.findall(home_html))
    if len(links) != 1:
        raise ParseError(f"expected one nutrition guide link in {HOME_URL}, got {sorted(links)}")
    link = links.pop().replace("&amp;", "&")
    return f"https:{link}" if link.startswith("//") else link


def fix_kerning(line: str) -> str:
    """pypdf splits a capital T from its word ("T otal", "Tropical T ornado")."""
    return re.sub(r"\bT (?=[a-z])", "T", line)


def parse_columns(block: str) -> tuple[str, ...]:
    """Column names from the header block, which pypdf sometimes runs together on one line."""
    columns = tuple(clean_text(name) for name in _COLUMN.findall(fix_kerning(block)))
    missing = [name for name in (SUGAR, CARBS, CAFFEINE) if name not in columns]
    if missing:
        raise ParseError(f"guide header lacks {missing}: {columns}")
    return columns


def parse_row(line: str) -> Row | None:
    match = _ROW.match(line)
    if match is None:
        return None
    unit = match.group("unit")
    amount = match.group("amount")
    return Row(
        name=clean_text(match.group("name")),
        letter=match.group("letter"),
        serving=f"{amount} {unit}",
        volume_ml=round(float(amount)) if unit in _ML_UNITS else None,
        is_food=unit == FOOD_UNIT,
        values=tuple(float(token) for token in match.group("values").split()),
    )


def display_category(title: str) -> str:
    return " ".join(word.capitalize() for word in title.split())


def _is_title(line: str) -> bool:
    return bool(line) and line == line.upper() and any(ch.isalpha() for ch in line)


def parse_page(
    page: str, columns: tuple[str, ...], group: str | None, source_url: str
) -> tuple[list[RawServing], str | None]:
    """Drink rows of one guide page. Returns the rows and the group still open at its end."""
    legend = {m.group("letter"): m.group("name") for m in _LEGEND.finditer(page)}
    lines = [clean_text(fix_kerning(line)) for line in page.splitlines()]
    body = lines[lines.index(LAST_COLUMN) + 1 :] if LAST_COLUMN in lines else lines
    rows: list[RawServing] = []
    category: str | None = None
    pending = ""
    for line in body:
        if not line or _LEGEND.search(line) is not None:
            continue
        if _is_title(line):
            if line in DRINK_GROUPS or line in FOOD_GROUPS:
                group, category = line, None
            else:
                category = line
            continue
        row = parse_row(clean_text(f"{pending} {line}"))
        if row is None:
            if group in FOOD_GROUPS:
                continue
            pending = clean_text(f"{pending} {line}")
            continue
        pending = ""
        if group is None:
            raise ParseError(f"row before any group title: {line!r}")
        if group in FOOD_GROUPS:
            continue
        context = f"{group} > {category}: {row.name}"
        if row.is_food:
            raise ParseError(f"'1 item' row in a drink group ({context})")
        rows.append(_serving(row, columns, legend, category or group, source_url, context))
    if pending:
        raise ParseError(f"unread text at page end: {pending!r}")
    return rows, group


def _serving(
    row: Row,
    columns: tuple[str, ...],
    legend: dict[str, str],
    category: str,
    source_url: str,
    context: str,
) -> RawServing:
    if len(row.values) != len(columns):
        raise ParseError(f"{len(row.values)} values, header has {len(columns)} ({context})")
    values = dict(zip(columns, row.values, strict=True))
    if values[SUGAR] > values[CARBS]:
        raise ParseError(f"sugar above carbohydrate, shifted row? ({context}): {row.values}")
    if row.letter is None:
        label = row.serving
    elif row.letter in legend:
        label = legend[row.letter]
    else:
        raise ParseError(f"size ({row.letter}) not in page legend {legend} ({context})")
    return RawServing(
        brand_id=BRAND.id,
        drink_name=row.name,
        category=display_category(category),
        temperature=Temperature.BOTH,
        size_label=label,
        volume_ml=row.volume_ml,
        sugar_g=values[SUGAR],
        caffeine_mg=values[CAFFEINE],
        source_url=source_url,
    )


def parse_guide(pages: list[str], source_url: str) -> list[RawServing]:
    rows: list[RawServing] = []
    group: str | None = None
    for page in pages:
        if PAGE_TITLE not in page:
            raise ParseError(f"page without '{PAGE_TITLE}' in {source_url}")
        start = page.index(FIRST_COLUMN)
        end = page.index(LAST_COLUMN) + len(LAST_COLUMN)
        columns = parse_columns(page[start:end])
        page_rows, group = parse_page(page, columns, group, source_url)
        rows.extend(page_rows)
    if not rows:
        raise ParseError(f"no drink rows in {source_url}")
    return rows


def pdf_pages(content: bytes) -> list[str]:
    return [page.extract_text() for page in PdfReader(io.BytesIO(content)).pages]


def scrape(client: httpx.Client) -> list[RawServing]:
    url = guide_url(fetch_text(client, HOME_URL))
    return parse_guide(pdf_pages(fetch_bytes(client, url)), url)
