"""Caffè Nero (UK): the beverage nutritional and allergen guide PDF, read by position.

Plain text extraction separates a table's labels from its values, so text is
read with positions and regrouped into lines by height. Each drink page opens
with a "... Beverage Nutritional & Allergen Information" title whose next line
is the section (HOT COFFEE, FRAPPE, ...). Each product table has a header

    KJ Kcal Fat Sat Carb Sugar Fibre Protein Salt KJ Kcal Fat Sat Carb Sugar Fibre Protein Salt

(per 100ml, then per product) and rows ending in 18 values. A row names its
product and milk ("Latte - Semi Skimmed Milk"), its allergens in capitals and
its diet. In tables with sizes the label sits between the two size rows; long
labels wrap onto lines just above and below their row. Label lines are given
to the nearest row of their table. Sugar is read per product. The guide
publishes no cup volume and no caffeine.

No drink default milk is stated, so each product keeps its first listed
variant (semi-skimmed for most, whole milk for cortado, black for americano).

Dropped: "Espresso & Caramel Luxury Frappe Crème", a product the guide creates only by
misnaming the Almond row of "Espresso & Caramel Frappe Crème" (owner, 2026-11-28).
"""

from __future__ import annotations

import io
import logging
import re
from dataclasses import dataclass, replace

import httpx
from pypdf import PageObject, PdfReader

from sugarcap_scrape.http import fetch_bytes
from sugarcap_scrape.ids import serving_id
from sugarcap_scrape.models import Brand, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text

log = logging.getLogger(__name__)

BRAND = Brand(
    id="gb-caffenero",
    name="Caffè Nero",
    serving_note=(
        "Per cup size as published, first listed milk (semi-skimmed for most drinks, "
        "whole milk for cortado)"
    ),
    has_size_choice=True,
)

PDF_URL = (
    "https://caffenerowebsite.blob.core.windows.net/production/data/menus/"
    "caffenero_nutrition_allergens-en_GB.pdf"
)

TITLE = "Beverage Nutritional & Allergen Information"
INTRO = "Within this guide"
HEADER_START = "KJ Kcal"
VALUE_COUNT = 18
CARB_INDEX = 13
SUGAR_INDEX = 14
NOT_LABELS = ("NUTRITIONAL INFORMATION", "PRODUCT ALLERGENS", "Per 100ml", "Issued:")
MAX_LABEL_GAP = 12.0
TIE_GAP = 1.5
LINE_GAP = 1.5
SIZES = frozenset({"Regular", "Grande", "Single", "Double"})
DIETS = frozenset({"Vegan", "Vegetarian"})
FIRST_SIZES = frozenset({"Regular", "Single"})
UNSIZED_LABEL = "Regular"
MISNAMED_PRODUCTS = frozenset({"Espresso & Caramel Luxury Frappe Crème"})
WHIPPED = "whipped cream"
ICED_SECTIONS = frozenset(
    {
        "ICED COFFEE",
        "FRAPPE",
        "FLAVOURED ICED LATTE",
        "LUXURY FRAPPE",
        "MILKSHAKES",
        "BOOSTERS & OVER ICE",
    }
)

_NUMBER = re.compile(r"^\d+(?:\.\d+)?$")
_SPLIT_DECIMAL = re.compile(r"(\d)\. (\d)")
_VARIANT_DASH = re.compile(r"\s+-\s*|\s*-\s+")
_ALLERGEN = re.compile(r"^[A-Z]{2,},?$")
_ICED = re.compile(r"\b(?:Iced|Frappe|Frappé)\b", re.IGNORECASE)


@dataclass(frozen=True)
class TextLine:
    y: float
    x: float
    text: str


@dataclass(frozen=True)
class GuideRow:
    section: str
    table: tuple[int, int]
    whipped: bool
    product: str
    variant: str | None
    size: str | None
    sugar_g: float
    carb_g: float


@dataclass(frozen=True)
class _ValueRow:
    line: TextLine
    table: int
    prefix: str
    values: list[str]


def group_lines(fragments: list[tuple[float, float, str]]) -> list[TextLine]:
    """Positioned fragments (y, x, text) into lines, top to bottom, fragments joined by x."""
    rows: list[list[tuple[float, float, str]]] = []
    for fragment in sorted(fragments, key=lambda f: (-f[0], f[1])):
        if rows and abs(rows[-1][0][0] - fragment[0]) <= LINE_GAP:
            rows[-1].append(fragment)
        else:
            rows.append([fragment])
    lines: list[TextLine] = []
    for row in rows:
        row.sort(key=lambda f: f[1])
        lines.append(
            TextLine(y=row[0][0], x=row[0][1], text=clean_text(" ".join(f[2] for f in row)))
        )
    return lines


def split_values(text: str) -> tuple[str, list[str]]:
    """(prefix, trailing numbers). A decimal split by a space ("0. 1") is joined."""
    tokens = _SPLIT_DECIMAL.sub(r"\1.\2", text).split()
    tail = 0
    while tail < len(tokens) and _NUMBER.match(tokens[-1 - tail]):
        tail += 1
    return " ".join(tokens[: len(tokens) - tail]), tokens[len(tokens) - tail :]


def check_header(text: str, page: int) -> None:
    tokens = text.split()
    if tokens[4:6] != ["Carb", "Sugar"] or tokens[13:15] != ["Carb", "Sugar"]:
        raise ParseError(f"page {page}: unexpected value header {text!r}")


def label_name(pieces: list[TextLine]) -> tuple[str, str | None]:
    """(product, variant) from a row's label pieces, dropping size, allergens and diet."""
    words: list[str] = []
    for piece in sorted(pieces, key=lambda p: (-p.y, p.x)):
        for word in piece.text.split():
            if word not in SIZES and word not in DIETS and _ALLERGEN.match(word) is None:
                words.append(word)
    parts = _VARIANT_DASH.split(clean_text(" ".join(words)), maxsplit=1)
    product = parts[0].strip()
    if not product:
        raise ParseError(f"no product name in {[p.text for p in pieces]}")
    return product, clean_text(parts[1]) if len(parts) > 1 else None


def _size_of(prefix: str) -> str | None:
    sizes = [word for word in prefix.split() if word in SIZES]
    return sizes[0] if sizes else None


def _is_whipped(description: str) -> bool:
    text = description.lower()
    return WHIPPED in text and f"does not include {WHIPPED}" not in text


def parse_page(page: int, lines: list[TextLine]) -> list[GuideRow]:
    """Drink rows of one guide page; [] for pages without a drink title."""
    titles = [i for i, line in enumerate(lines) if TITLE in line.text]
    if not titles or any(INTRO in line.text for line in lines):
        return []
    if titles[0] + 1 >= len(lines):
        raise ParseError(f"page {page}: no section line after the title")
    section = lines[titles[0] + 1].text
    values: list[_ValueRow] = []
    labels: list[tuple[int, TextLine]] = []
    whipped: list[bool] = []
    recent: list[str] = []
    for line in lines[titles[0] + 2 :]:
        if line.text.startswith(HEADER_START):
            check_header(line.text, page)
            whipped.append(_is_whipped(" ".join(recent)))
            recent = []
            continue
        prefix, numbers = split_values(line.text)
        if len(numbers) == VALUE_COUNT:
            if not whipped:
                raise ParseError(f"page {page}: values before any header: {line.text!r}")
            values.append(
                _ValueRow(line=line, table=len(whipped) - 1, prefix=prefix, values=numbers)
            )
            recent = []
        elif len(numbers) >= 8:
            raise ParseError(f"page {page}: {len(numbers)} values, expected 18: {line.text!r}")
        else:
            recent.append(line.text)
            if whipped and not any(mark in line.text for mark in NOT_LABELS):
                labels.append((len(whipped) - 1, line))
    pieces: list[list[TextLine]] = [
        [TextLine(y=row.line.y, x=row.line.x, text=row.prefix)] for row in values
    ]
    for label_table, label in labels:
        gaps = [
            (abs(row.line.y - label.y), index)
            for index, row in enumerate(values)
            if row.table == label_table
        ]
        if not gaps:
            continue
        nearest = min(gap for gap, _ in gaps)
        if nearest > MAX_LABEL_GAP:
            continue
        for gap, index in gaps:
            if gap - nearest <= TIE_GAP:
                pieces[index].append(label)
    # The rows of one sized drink (Regular + Grande) share a label printed between them.
    groups: list[list[int]] = []
    for index, row in enumerate(values):
        size = _size_of(row.prefix)
        previous = values[index - 1] if index else None
        if (
            previous is None
            or previous.table != row.table
            or size is None
            or size in FIRST_SIZES
            or _size_of(previous.prefix) is None
        ):
            groups.append([index])
        else:
            groups[-1].append(index)
    rows: list[GuideRow] = []
    for group in groups:
        shared: list[TextLine] = []
        for index in group:
            shared.extend(piece for piece in pieces[index] if piece not in shared)
        product, variant = label_name(shared)
        for index in group:
            row = values[index]
            rows.append(
                GuideRow(
                    section=section,
                    table=(page, row.table),
                    whipped=whipped[row.table],
                    product=product,
                    variant=variant,
                    size=_size_of(row.prefix),
                    sugar_g=float(row.values[SUGAR_INDEX]),
                    carb_g=float(row.values[CARB_INDEX]),
                )
            )
    return rows


def name_whipped_tables(rows: list[GuideRow]) -> list[GuideRow]:
    """A product printed in two tables, with and without whipped cream, is two drinks."""
    tables: dict[str, set[tuple[int, int]]] = {}
    for row in rows:
        tables.setdefault(row.product, set()).add(row.table)
    return [
        replace(row, product=f"{row.product} with Whipped Cream")
        if row.whipped and len(tables[row.product]) > 1
        else row
        for row in rows
    ]


def first_variant_rows(rows: list[GuideRow]) -> list[GuideRow]:
    """Per product, the rows of the variant listed first."""
    first: dict[str, str | None] = {}
    for row in rows:
        first.setdefault(row.product, row.variant)
    return [row for row in rows if first[row.product] == row.variant]


def display_section(section: str) -> str:
    return " ".join(word.capitalize() for word in section.split())


def temperature_of(product: str, section: str) -> Temperature:
    if section in ICED_SECTIONS or _ICED.search(product) is not None:
        return Temperature.ICED
    return Temperature.HOT


def parse_guide(pages: list[list[TextLine]]) -> list[RawServing]:
    """Every drink serving in the guide's positioned lines (one list per page)."""
    rows = [
        row
        for number, lines in enumerate(pages, start=1)
        for row in parse_page(number, lines)
        if row.product not in MISNAMED_PRODUCTS
    ]
    if not rows:
        raise ParseError(f"no drink rows in {PDF_URL}")
    servings: list[RawServing] = []
    for row in first_variant_rows(name_whipped_tables(rows)):
        sugar: float | None = row.sugar_g
        if row.sugar_g > row.carb_g:
            log.warning("gb-caffenero: %s: sugar above carb, withheld", row)
            sugar = None
        servings.append(
            RawServing(
                brand_id=BRAND.id,
                drink_name=row.product,
                category=display_section(row.section),
                temperature=temperature_of(row.product, row.section),
                size_label=row.size or UNSIZED_LABEL,
                volume_ml=None,
                sugar_g=sugar,
                caffeine_mg=None,
                source_url=PDF_URL,
            )
        )
    return drop_repeats(servings)


def drop_repeats(rows: list[RawServing]) -> list[RawServing]:
    """Keep the first of rows printed twice. Differing sugar raises."""
    kept: dict[str, RawServing] = {}
    for row in rows:
        key = serving_id(row)
        first = kept.get(key)
        if first is None:
            kept[key] = row
        elif first.sugar_g != row.sugar_g:
            raise ParseError(f"{key}: printed twice with different values ({first} / {row})")
    return list(kept.values())


def page_fragments(page: PageObject) -> list[tuple[float, float, str]]:
    fragments: list[tuple[float, float, str]] = []

    def visit(
        text: str,
        cm: list[float],
        tm: list[float],
        font: object,
        size: float,
    ) -> None:
        if text.strip():
            x = tm[4] * cm[0] + tm[5] * cm[2] + cm[4]
            y = tm[4] * cm[1] + tm[5] * cm[3] + cm[5]
            fragments.append((y, x, text.strip()))

    page.extract_text(visitor_text=visit)
    return fragments


def pdf_lines(content: bytes) -> list[list[TextLine]]:
    reader = PdfReader(io.BytesIO(content))
    return [group_lines(page_fragments(page)) for page in reader.pages]


def scrape(client: httpx.Client) -> list[RawServing]:
    return parse_guide(pdf_lines(fetch_bytes(client, PDF_URL)))
