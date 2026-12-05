"""Starbucks Canada: the same ordering API as the US site, on starbucks.ca.

The menu tree and product JSON have the US shape, so the menu walk is shared with
`us_starbucks`. Canada prints cup volume in ml (" 354 ml"), read as is; a value
printed in fl oz is left None, as for every country outside the US (2026-11-28).

Kept: made-to-order beverages (`Hot`, `Iced`). Dropped: bottled drinks
(`Packaged`), food, whole bean, and the Coffee Traveller box, which is not a
single cup.
"""

from __future__ import annotations

import json
import logging
import re
from collections.abc import Mapping, Sequence

import httpx

from sugarcap_scrape.brands.us_starbucks import (
    EXCLUDED_SIZES,
    FORMS,
    MenuProduct,
    parse_menu,
)
from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Brand, RawServing
from sugarcap_scrape.parse import ParseError

log = logging.getLogger(__name__)

BRAND = Brand(
    id="ca-starbucks",
    name="Starbucks",
    serving_note="Per cup size, as published",
    has_size_choice=True,
)

MENU_URL = "https://www.starbucks.ca/apiproxy/v1/ordering/menu"
PRODUCT_URL = "https://www.starbucks.ca/apiproxy/v1/ordering/{number}/{form}"
SOURCE_URL = "https://www.starbucks.ca/menu/product/{number}/{form}"

_ML = re.compile(r"^(\d+(?:\.\d+)?)\s*ml$", re.IGNORECASE)
_FL_OZ = re.compile(r"^\d+(?:\.\d+)?\s*fl\.?\s*oz$", re.IGNORECASE)

type Json = bool | int | float | str | list[Json] | dict[str, Json] | None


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


def _number(value: Json, field: str, context: str) -> float | None:
    if value is None:
        return None
    if isinstance(value, bool) or not isinstance(value, int | float):
        raise ParseError(f"{field}: expected number, got {value!r} ({context})")
    return float(value)


def _fact_value(facts: Sequence[Json], fact_id: str, context: str) -> float | None:
    for fact_value in facts:
        fact = _obj(fact_value, context)
        if fact.get("id") == fact_id:
            return _number(fact.get("value"), fact_id, context)
    return None


def _sugar(facts: Sequence[Json], context: str) -> float | None:
    for fact_value in facts:
        fact = _obj(fact_value, context)
        if fact.get("id") == "totalCarbs":
            return _fact_value(_list(fact.get("subfacts", []), context), "sugars", context)
    return None


def volume_ml(serving_size: str, context: str) -> int | None:
    """' 354 ml' -> 354; '12 fl oz' -> None. Any other format raises."""
    match = _ML.match(serving_size.strip())
    if match is not None:
        return round(float(match.group(1)))
    if _FL_OZ.match(serving_size.strip()) is None:
        raise ParseError(f"servingSize: neither ml nor fl oz: {serving_size!r} ({context})")
    return None


def parse_product(text: str, product: MenuProduct) -> list[RawServing]:
    """One row per published size of one (product, form)."""
    context = f"{product.name} ({product.number}/{product.form})"
    payload = _obj(json.loads(text), context)
    entries = _list(payload.get("products"), context)
    if len(entries) != 1:
        raise ParseError(f"expected one product, got {len(entries)} ({context})")
    rows: list[RawServing] = []
    for size_value in _list(_obj(entries[0], context).get("sizes"), context):
        size = _obj(size_value, context)
        label = _str(size, "sizeCode", context)
        if label in EXCLUDED_SIZES:
            continue
        where = f"{context} {label}"
        nutrition = _obj(size.get("nutrition") or {}, where)
        facts = _list(nutrition.get("additionalFacts", []), where)
        serving = nutrition.get("servingSize")
        display = _obj(serving, where).get("displayValue") if serving is not None else None
        rows.append(
            RawServing(
                brand_id=BRAND.id,
                drink_name=product.name,
                category=product.category,
                temperature=FORMS[product.form],
                size_label=label,
                volume_ml=volume_ml(display, where) if isinstance(display, str) else None,
                sugar_g=_sugar(facts, where),
                caffeine_mg=_fact_value(facts, "caffeine", where),
                source_url=SOURCE_URL.format(number=product.number, form=product.form.lower()),
            )
        )
    if not rows:
        log.warning("ca-starbucks: %s has no cup sizes", context)
    return rows


def scrape(client: httpx.Client) -> list[RawServing]:
    products = parse_menu(fetch_text(client, MENU_URL))
    rows: list[RawServing] = []
    for product in products:
        url = PRODUCT_URL.format(number=product.number, form=product.form.lower())
        rows.extend(parse_product(fetch_text(client, url), product))
    return rows
