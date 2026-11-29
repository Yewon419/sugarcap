from __future__ import annotations

import httpx
import pytest

from sugarcap_scrape.brands.au_zarraffas import (
    BRAND,
    MENU_LISTS,
    MenuItem,
    menu_items,
    parse_cup,
    parse_product,
    product_slugs,
    scrape,
)
from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import RawServing, Temperature
from sugarcap_scrape.parse import ParseError

LATTE_ITEM = MenuItem(slug="caffe-latte", category="Hot Drinks", temperature=Temperature.HOT)


def _table(header: list[str], sugar: list[str] | None) -> str:
    head = "".join(f"<th>{cell}</th>" for cell in header)
    blank = "".join("<td>&nbsp;</td>" for _ in header)
    energy = "".join(f"<td>{n} kJ</td>" for n in range(len(header) - 1))
    rows = f"<tr><td><strong>Energy (kJ)</strong></td>{energy}</tr>"
    rows += "<tr><td><strong>Carbohydrates (g)</strong></td>" + "<td>11.3 g</td>" * (
        len(header) - 1
    )
    rows += "</tr>"
    if sugar is not None:
        values = "".join(f"<td>{value}</td>" for value in sugar)
        rows += f"<tr><td><strong>&ndash; Sugars (g)</strong></td>{values}</tr>"
    return (
        '<div class="nutrition-info"><table class=”nutrition-info-table”>'
        f"<tr>{head}</tr><tr>{blank}</tr>{rows}</table></div>"
    )


def _page(title: str, *tables: str) -> str:
    return (
        f'<html><body><h1 class="ProductItem-details-title">{title}</h1>'
        f'<section class="ProductItem-additional">{"".join(tables)}'
        "<strong>Milk:</strong> Available with full cream, lite, soy, lactose free, oat and "
        "almond milk.</section></body></html>"
    )


HOT_HEADER = ["Nutritional Information", "Short 8oz", "Tall 12oz", "Grande 16oz", "Masai 20oz"]
COLD_HEADER = ["Nutritional Info", "Tall 14oz", "Grande 16oz", "Masai 20oz", "Jumbo 24oz"]

# Values copied from zarraffas.com/products/* on 2026-11-28.
LATTE = _page("Caffe Latte", _table(HOT_HEADER, ["10.1 g", "13.4 g", "18.0 g", "22.6 g"]))
ICED_AMERICANO = _page("Iced Americano", _table(COLD_HEADER, ["Less than 1 g"] * 4))
FUSION = _page(
    "Creme Caramelised White Chocolate Fusion",
    _table(COLD_HEADER, ["61.9 g", "78.8 g", "93.4 g", "118g"]),
)
EARL_GREY = _page(
    "Earl Grey Tea",
    _table(
        ["Nutritional Information", "Short (8oz)", "Tall (12oz)", "Grande (16oz)", "Masai (20oz)"],
        None,
    ),
)
ESPRESSO = _page(
    "Espresso", _table(["Nutritional Information", "Single 30mL", "Double 60mL"], ["0 g", "0 g"])
)
FLAVOURED_MILK = _page(
    "Iced Flavoured Milk",
    _table(COLD_HEADER, ["28.1 g", "41.1 g", "52.4 g", "61.8 g"]),
    _table(COLD_HEADER, ["48.3 g", "60.3 g", "70.8 g", "79.1 g"]),
)


def _cups(rows: list[RawServing]) -> list[tuple[str, int | None, float | None]]:
    return [(row.size_label, row.volume_ml, row.sugar_g) for row in rows]


def test_brand_contract() -> None:
    assert BRAND.id == "au-zarraffas"
    assert BRAND.name == "Zarraffa's Coffee"
    assert BRAND.has_size_choice is True


def test_sugar_per_cup_with_oz_volume_left_none_and_no_caffeine() -> None:
    rows = parse_product(LATTE, LATTE_ITEM)
    assert _cups(rows) == [
        ("Short", None, 10.1),
        ("Tall", None, 13.4),
        ("Grande", None, 18.0),
        ("Masai", None, 22.6),
    ]
    assert all(row.caffeine_mg is None for row in rows)
    assert rows[0].temperature is Temperature.HOT
    assert rows[0].source_url == "https://zarraffas.com/products/caffe-latte"


def test_value_notations() -> None:
    cold = MenuItem(slug="iced-americano", category="Cold Drinks", temperature=Temperature.ICED)
    assert {row.sugar_g for row in parse_product(ICED_AMERICANO, cold)} == {1.0}
    assert _cups(parse_product(FUSION, cold))[-1] == ("Jumbo", None, 118.0)
    assert _cups(parse_product(ESPRESSO, LATTE_ITEM)) == [("Single", 30, 0.0), ("Double", 60, 0.0)]


def test_unpublished_sugar_keeps_the_drink() -> None:
    rows = parse_product(EARL_GREY, LATTE_ITEM)
    assert _cups(rows) == [
        ("Short", None, None),
        ("Tall", None, None),
        ("Grande", None, None),
        ("Masai", None, None),
    ]


def test_unlabelled_flavour_tables_leave_sugar_none() -> None:
    rows = parse_product(FLAVOURED_MILK, LATTE_ITEM)
    assert [row.size_label for row in rows] == ["Tall", "Grande", "Masai", "Jumbo"]
    assert all(row.sugar_g is None for row in rows)


def test_malformed_tables_raise() -> None:
    with pytest.raises(ParseError):
        parse_product(LATTE.replace("13.4 g", "approx 13"), LATTE_ITEM)
    with pytest.raises(ParseError):
        parse_product(LATTE.replace("<td>22.6 g</td>", ""), LATTE_ITEM)
    with pytest.raises(ParseError):
        parse_cup("Regular", "t")


def test_menu_lists() -> None:
    page = (
        '<a href="/products/iced-latte" class="ProductList-item-link"></a>'
        '<a href="/products/iced-mocha" class="ProductList-item-link"></a>'
    )
    assert product_slugs(page) == ["iced-latte", "iced-mocha"]
    items = menu_items({"Hot Drinks": ["latte"], "Cold Drinks": ["iced-latte", "latte"]})
    assert [(i.slug, i.temperature) for i in items] == [
        ("latte", Temperature.BOTH),
        ("iced-latte", Temperature.ICED),
    ]


@pytest.mark.live
def test_live_menu_lists_have_drinks(client: httpx.Client) -> None:
    hot = product_slugs(fetch_text(client, MENU_LISTS["Hot Drinks"]))
    cold = product_slugs(fetch_text(client, MENU_LISTS["Cold Drinks"]))
    assert "caffe-latte" in hot
    assert len(hot) >= 15
    assert len(cold) >= 15


@pytest.mark.live
def test_live_scrape(client: httpx.Client) -> None:
    rows = scrape(client)
    assert len({(row.drink_name, row.temperature) for row in rows}) >= 40
    latte = [row for row in rows if row.drink_name == "Caffe Latte"]
    assert [row.size_label for row in latte] == ["Short", "Tall", "Grande", "Masai"]
    assert all(row.sugar_g is not None for row in latte)
    assert sum(1 for row in rows if row.sugar_g is not None) >= len(rows) * 0.8
    assert all(row.caffeine_mg is None for row in rows)
    assert all(row.volume_ml is None or 20 <= row.volume_ml <= 1200 for row in rows)
