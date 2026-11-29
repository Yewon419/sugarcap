"""Greggs UK: the article list the menu page loads, one JSON array of every published item.

`greggs.com/menu` fetches `production-digital.greggs.co.uk/api/v1.0/articles/masters`
without sign-in. Each article carries `nutritionalValues` per serving (`Sugar` in g)
and an `articleSize` in g or ml. Greggs sells Regular and Large as separate articles
("Regular Latte" 1000774, "Large Latte" 1000771); they are merged into one drink with
two sizes. A drink without a size word ("Flat White") is one Regular cup. Milk is the
semi-skimmed the recipes name; no caffeine is published.

Kept: the drinks subcategory (`articleCategoryId` 3 "Drinks & Snacks", subcategory 1)
items Greggs files as made at the counter (`articleKmsCategoryId` 1). Dropped: the
pre-packed juices, water and lemonade there (`articleKmsCategoryId` 8), and all food.
`articleSize` becomes `volume_ml` only when Greggs states it in ml.
"""

from __future__ import annotations

import json
import re
from collections.abc import Mapping
from typing import NamedTuple

import httpx

from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Brand, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text

BRAND = Brand(
    id="gb-greggs",
    name="Greggs",
    serving_note="Per cup size as published, semi-skimmed milk",
    has_size_choice=True,
)

ARTICLES_URL = (
    "https://production-digital.greggs.co.uk/api/v1.0/articles/masters"
    "?ExcludeUnpublished=true&ExcludeDuplicates=true&ExcludeHiddenFromMenu=true"
)
PRODUCT_URL = "https://www.greggs.com/menu/product/{slug}-{code}"
CATEGORY = "Drinks & Snacks"
DRINKS = (3, 1)
MADE_AT_COUNTER = 1
SIZES = ("Regular", "Large")
DEFAULT_SIZE = "Regular"

_SIZE_WORD = re.compile(r"^(Regular|Large)\s+(.+)$")
_ICED = re.compile(r"\b(?:iced|frapp|frozen|cooler|cold)", re.IGNORECASE)

type Json = bool | int | float | str | list[Json] | dict[str, Json] | None


class Cup(NamedTuple):
    name: str
    size: str
    code: str
    volume_ml: int | None
    sugar_g: float | None
    source_url: str


def _obj(value: Json, context: str) -> dict[str, Json]:
    if not isinstance(value, dict):
        raise ParseError(f"expected object, got {type(value).__name__} ({context})")
    return value


def _list(value: Json, context: str) -> list[Json]:
    if not isinstance(value, list):
        raise ParseError(f"expected array, got {type(value).__name__} ({context})")
    return value


def _str(item: Mapping[str, Json], key: str, context: str) -> str:
    value = item.get(key)
    if not isinstance(value, str):
        raise ParseError(f"{key}: expected string, got {value!r} ({context})")
    return value


def _int(item: Mapping[str, Json], key: str, context: str) -> int:
    value = item.get(key)
    if isinstance(value, bool) or not isinstance(value, int):
        raise ParseError(f"{key}: expected int, got {value!r} ({context})")
    return value


def _number(value: Json, field: str, context: str) -> float | None:
    if value is None:
        return None
    if isinstance(value, bool) or not isinstance(value, int | float):
        raise ParseError(f"{field}: expected number, got {value!r} ({context})")
    return float(value)


def split_size(article_name: str) -> tuple[str, str]:
    """'Large Latte' -> ('Latte', 'Large'). No size word means the one Regular cup."""
    match = _SIZE_WORD.match(article_name)
    if match is None:
        return article_name, DEFAULT_SIZE
    return match.group(2), match.group(1)


def product_url(article_name: str, code: str) -> str:
    slug = re.sub(r"[^a-z0-9]+", "-", article_name.lower()).strip("-")
    return PRODUCT_URL.format(slug=slug, code=code)


def sugar(article: Mapping[str, Json], context: str) -> float | None:
    for value in _list(article.get("nutritionalValues", []), context):
        row = _obj(value, context)
        if row.get("name") != "Sugar":
            continue
        unit = row.get("unitOfMeasure")
        if unit != "g":
            raise ParseError(f"Sugar: unit {unit!r}, expected 'g' ({context})")
        return _number(row.get("value"), "Sugar", context)
    return None


def volume_ml(article: Mapping[str, Json], context: str) -> int | None:
    size_value = article.get("articleSize")
    if size_value is None:
        return None
    size = _obj(size_value, context)
    if size.get("unitOfMeasure") != "ml":
        return None
    amount = _number(size.get("size"), "articleSize", context)
    return None if amount is None else round(amount)


def is_counter_drink(article: Mapping[str, Json], context: str) -> bool:
    category = (
        _int(article, "articleCategoryId", context),
        _int(article, "articleSubcategoryId", context),
    )
    return category == DRINKS and article.get("articleKmsCategoryId") == MADE_AT_COUNTER


def _sort_order(article: Mapping[str, Json]) -> int:
    value = article.get("sortOrder")
    return value if isinstance(value, int) else 0


def parse_cups(text: str) -> list[Cup]:
    """Every counter-made drink article, in the menu's sort order."""
    articles = [_obj(value, ARTICLES_URL) for value in _list(json.loads(text), ARTICLES_URL)]
    articles.sort(key=_sort_order)
    cups: list[Cup] = []
    for article in articles:
        code = _str(article, "articleCode", ARTICLES_URL)
        article_name = clean_text(_str(article, "articleName", code))
        context = f"{article_name} ({code})"
        if not is_counter_drink(article, context):
            continue
        name, size = split_size(article_name)
        cups.append(
            Cup(
                name=name,
                size=size,
                code=code,
                volume_ml=volume_ml(article, context),
                sugar_g=sugar(article, context),
                source_url=product_url(article_name, code),
            )
        )
    if not cups:
        raise ParseError(f"no counter drinks in {ARTICLES_URL}")
    return cups


def merge_sizes(cups: list[Cup]) -> list[RawServing]:
    """One drink per name, its sizes Regular then Large. A size listed twice is an error."""
    by_name: dict[str, dict[str, Cup]] = {}
    for cup in cups:
        sizes = by_name.setdefault(cup.name, {})
        if cup.size in sizes:
            raise ParseError(
                f"{cup.name}: size {cup.size} twice ({sizes[cup.size].code}, {cup.code})"
            )
        sizes[cup.size] = cup
    rows: list[RawServing] = []
    for name, cups_by_size in by_name.items():
        temperature = Temperature.ICED if _ICED.search(name) else Temperature.HOT
        for size in SIZES:
            sized = cups_by_size.get(size)
            if sized is None:
                continue
            rows.append(
                RawServing(
                    brand_id=BRAND.id,
                    drink_name=name,
                    category=CATEGORY,
                    temperature=temperature,
                    size_label=size,
                    volume_ml=sized.volume_ml,
                    sugar_g=sized.sugar_g,
                    caffeine_mg=None,
                    source_url=sized.source_url,
                )
            )
    return rows


def scrape(client: httpx.Client) -> list[RawServing]:
    return merge_sizes(parse_cups(fetch_text(client, ARTICLES_URL)))
