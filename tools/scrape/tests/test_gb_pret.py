from __future__ import annotations

import json

import httpx
import pytest

from sugarcap_scrape.brands.gb_pret import (
    BRAND,
    CATEGORY_URL,
    Category,
    parse_category,
    scrape,
    unique_drinks,
)
from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Temperature
from sugarcap_scrape.parse import ParseError

type Json = bool | int | float | str | list[Json] | dict[str, Json] | None

HOT = Category(slug="hot-drinks", temperature=Temperature.HOT)
COLD = Category(slug="cold-drinks", temperature=Temperature.ICED)


def _product(sku: str, name: str, kind: str, sugar: str | None, description: str) -> Json:
    rows: list[Json] = [{"key": "Carbohydrates", "label": "Carbohydrates (g)", "perServing": "12"}]
    if sugar is not None:
        rows.append({"key": "Sugars", "label": "of which sugars (g)", "perServing": sugar})
    return {
        "sku": sku,
        "name": name,
        "type": kind,
        "description": description,
        "nutritions": rows,
    }


def _page(*subcategories: tuple[str, str, list[Json]]) -> str:
    props = {
        "props": {
            "pageProps": {
                "selectedCategory": {
                    "subcategories": [
                        {"slug": slug, "name": name, "products": products}
                        for slug, name, products in subcategories
                    ]
                }
            }
        }
    }
    links = "".join(
        f'<a href="/en-GB/products/{p["sku"]}/x-{p["sku"].lower()}?category=x">'
        for _, _, products in subcategories
        for p in products
        if isinstance(p, dict) and isinstance(p["sku"], str)
    )
    return (
        f'<html>{links}<script id="__NEXT_DATA__" type="application/json">'
        f"{json.dumps(props)}</script></html>"
    )


# Field values copied from pret.co.uk/en-GB/products/categories/{hot,cold}-drinks on 2026-11-28.
CAPPUCCINO = _product(
    "UK006555",
    "Cappuccino",
    "barista_beverage",
    "11.5",
    "Pret's signature organic espresso ... chocolate powder. Served as a 12oz drink.\n\nAll our",
)
FLAT_WHITE = _product(
    "UK006647",
    "Flat White ",
    "barista_beverage",
    "10",
    "Served as an 8oz drink\r\n\r\nAll our Barista prepared drinks are also available decaf",
)
CARAMEL_FRAPPE = _product("UK000602", "Caramel Frappé", "food", "33.6", "Made with milk, ...")
SMOOTHIE = _product("UK008511", "Berries & Banana Smoothie", "barista_beverage", "43.8", "")
APPLE_JUICE = _product("UK005781", "Apple Juice", "food", "28.2", "Crammed full of apples.")
COKE = _product("UK000823", "Coke Can", "food", "35", "")


def test_brand_contract() -> None:
    assert BRAND.id == "gb-pret"
    assert BRAND.name == "Pret"
    assert BRAND.has_size_choice is False


def test_hot_page_keeps_every_drink_with_its_published_values() -> None:
    page = _page(
        ("coffee", "Coffee", [CAPPUCCINO, FLAT_WHITE]),
        (
            "tea-and-other-hot-drinks",
            "Tea and other hot drinks",
            [_product("UK003465", "Peppermint Tea", "barista_beverage", None, "")],
        ),
    )
    rows = parse_category(page, HOT)
    assert [(r.drink_name, r.category, r.volume_ml, r.sugar_g) for r in rows] == [
        ("Cappuccino", "Coffee", None, 11.5),
        ("Flat White", "Coffee", None, 10.0),
        ("Peppermint Tea", "Tea and other hot drinks", None, None),
    ]
    assert all(r.temperature is Temperature.HOT and r.caffeine_mg is None for r in rows)
    assert all(r.size_label == "Regular" for r in rows)
    assert rows[0].source_url == "https://www.pret.co.uk/en-GB/products/UK006555/x-uk006555"


def test_cold_page_drops_bottled_drinks() -> None:
    page = _page(
        ("iced-coffee", "Iced coffee", [CARAMEL_FRAPPE]),
        ("juices-and-smoothies", "Juices and smoothies", [APPLE_JUICE, SMOOTHIE]),
        ("water-and-soft-drinks", "Water and soft drinks", [COKE]),
    )
    rows = parse_category(page, COLD)
    assert [r.drink_name for r in rows] == ["Caramel Frappé", "Berries & Banana Smoothie"]
    assert all(r.temperature is Temperature.ICED for r in rows)


def test_unreadable_sugar_raises() -> None:
    page = _page(("coffee", "Coffee", [_product("UK1", "Latte", "barista_beverage", "n/a", "")]))
    with pytest.raises(ParseError):
        parse_category(page, HOT)


def test_page_without_drinks_raises() -> None:
    with pytest.raises(ParseError):
        parse_category(_page(("water-and-soft-drinks", "Water", [COKE])), COLD)
    with pytest.raises(ParseError):
        parse_category("<html></html>", HOT)


def test_drink_listed_twice_is_kept_once() -> None:
    page = _page(("coffee", "Coffee", [CAPPUCCINO]), ("all", "All", [CAPPUCCINO]))
    assert len(unique_drinks(parse_category(page, HOT))) == 1


@pytest.mark.live
def test_live_hot_page_has_the_core_coffees(client: httpx.Client) -> None:
    rows = parse_category(fetch_text(client, CATEGORY_URL.format(slug=HOT.slug)), HOT)
    names = {r.drink_name for r in rows}
    assert {"Latte", "Cappuccino", "Americano", "Flat White"} <= names
    latte = next(r for r in rows if r.drink_name == "Latte")
    assert latte.sugar_g is not None


@pytest.mark.live
def test_live_scrape(client: httpx.Client) -> None:
    rows = scrape(client)
    assert len(rows) >= 25
    assert {r.temperature for r in rows} == {Temperature.HOT, Temperature.ICED}
    assert sum(1 for r in rows if r.sugar_g is not None) >= len(rows) * 0.9
    assert not any("Coke" in r.drink_name or "Water" in r.drink_name for r in rows)
    assert len({(r.drink_name, r.temperature) for r in rows}) == len(rows)
