"""Pret A Manger UK: two category pages, read from the JSON the page embeds.

`/en-GB/products/categories/hot-drinks` and `.../cold-drinks` are Next.js pages whose
`__NEXT_DATA__` holds every product of the category, grouped by subcategory, with the
nutrition table the product page shows (`nutritions[]`, `perServing` per row). That
table is the default variant: semi-skimmed milk, caffeinated, unless the recipe uses
another milk (the matcha lattes are made with a coconut drink). Pret publishes no
caffeine.

Kept: every hot drink, the iced and frappé subcategories, and drinks Pret types as
`barista_beverage` elsewhere on the cold page (smoothies blended in the shop). Dropped:
bottled juices, water and soft drinks. Pret sells one cup per drink; the volume is
printed only in some descriptions ("Served as a 12oz drink") and is left None: outside the
US an "oz" cup may be imperial or US, so it is not converted (2026-11-28).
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
    id="gb-pret",
    name="Pret",
    serving_note="One cup as served, semi-skimmed milk unless the recipe says otherwise",
    has_size_choice=False,
)

BASE_URL = "https://www.pret.co.uk"
CATEGORY_URL = BASE_URL + "/en-GB/products/categories/{slug}"
PRODUCT_URL = BASE_URL + "/en-GB/products/{sku}/{slug}"
CATEGORIES = {"hot-drinks": Temperature.HOT, "cold-drinks": Temperature.ICED}
MADE_IN_SHOP_SUBCATEGORIES = frozenset({"iced-favourites", "iced-coffee"})
MADE_IN_SHOP_TYPE = "barista_beverage"
SIZE_LABEL = "Regular"

_NEXT_DATA = re.compile(r'<script id="__NEXT_DATA__"[^>]*>(.*?)</script>', re.DOTALL)

type Json = bool | int | float | str | list[Json] | dict[str, Json] | None


class Category(NamedTuple):
    slug: str
    temperature: Temperature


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


def next_data(page: str, context: str) -> dict[str, Json]:
    match = _NEXT_DATA.search(page)
    if match is None:
        raise ParseError(f"no __NEXT_DATA__ script ({context})")
    payload = _obj(json.loads(match.group(1)), context)
    return _obj(_obj(payload.get("props"), context).get("pageProps"), context)


def sugar_per_serving(product: Mapping[str, Json], context: str) -> float | None:
    for row_value in _list(product.get("nutritions", []), context):
        row = _obj(row_value, context)
        if row.get("key") != "Sugars":
            continue
        value = row.get("perServing")
        if value is None or (isinstance(value, str) and not value.strip()):
            return None
        if not isinstance(value, str):
            raise ParseError(f"Sugars perServing: expected string, got {value!r} ({context})")
        try:
            return float(value)
        except ValueError as exc:
            raise ParseError(f"Sugars perServing: unreadable {value!r} ({context})") from exc
    return None


def product_slugs(page: str) -> dict[str, str]:
    """sku -> URL slug, from the product links the category page renders."""
    return dict(re.findall(r'href="/en-GB/products/(UK\d+)/([a-z0-9-]+)', page))


def _keep(subcategory: str, product: Mapping[str, Json], temperature: Temperature) -> bool:
    if temperature is Temperature.HOT or subcategory in MADE_IN_SHOP_SUBCATEGORIES:
        return True
    return product.get("type") == MADE_IN_SHOP_TYPE


def parse_category(page: str, category: Category) -> list[RawServing]:
    """One row per drink of one category page, in the page's subcategory order."""
    url = CATEGORY_URL.format(slug=category.slug)
    props = next_data(page, url)
    selected = _obj(props.get("selectedCategory"), url)
    slugs = product_slugs(page)
    rows: list[RawServing] = []
    for sub_value in _list(selected.get("subcategories"), url):
        sub = _obj(sub_value, url)
        sub_slug = _str(sub, "slug", url)
        sub_name = clean_text(_str(sub, "name", url))
        for product_value in _list(sub.get("products", []), f"{url} > {sub_slug}"):
            product = _obj(product_value, sub_slug)
            sku = _str(product, "sku", sub_slug)
            name = clean_text(_str(product, "name", sku))
            if not _keep(sub_slug, product, category.temperature):
                continue
            context = f"{name} ({sku})"
            slug = slugs.get(sku)
            rows.append(
                RawServing(
                    brand_id=BRAND.id,
                    drink_name=name,
                    category=sub_name,
                    temperature=category.temperature,
                    size_label=SIZE_LABEL,
                    volume_ml=None,
                    sugar_g=sugar_per_serving(product, context),
                    caffeine_mg=None,
                    source_url=url if slug is None else PRODUCT_URL.format(sku=sku, slug=slug),
                )
            )
    if not rows:
        raise ParseError(f"no drinks on {url}")
    return rows


def unique_drinks(rows: list[RawServing]) -> list[RawServing]:
    """A drink listed under two subcategories keeps its first listing."""
    seen: set[tuple[str, Temperature]] = set()
    kept: list[RawServing] = []
    for row in rows:
        key = (row.drink_name, row.temperature)
        if key in seen:
            continue
        seen.add(key)
        kept.append(row)
    return kept


def scrape(client: httpx.Client) -> list[RawServing]:
    rows: list[RawServing] = []
    for slug, temperature in CATEGORIES.items():
        page = fetch_text(client, CATEGORY_URL.format(slug=slug))
        rows.extend(parse_category(page, Category(slug=slug, temperature=temperature)))
    return unique_drinks(rows)
