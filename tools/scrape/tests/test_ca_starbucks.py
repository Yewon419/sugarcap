from __future__ import annotations

import httpx
import pytest

from sugarcap_scrape.brands.ca_starbucks import (
    BRAND,
    MENU_URL,
    PRODUCT_URL,
    parse_product,
    scrape,
    volume_ml,
)
from sugarcap_scrape.brands.us_starbucks import MenuProduct, parse_menu
from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Temperature
from sugarcap_scrape.parse import ParseError

LATTE = MenuProduct(number=407, form="Hot", name="Caffè Latte", category="Latte")

# Sizes copied from https://www.starbucks.ca/apiproxy/v1/ordering/407/hot (2026-11-28),
# other facts trimmed. The Traveler size is copied from a Coffee Traveller product.
DETAIL = """{"products": [{"name": "Caffè Latte", "formCode": "Hot", "productNumber": 407,
"sizes": [
 {"sizeCode": "Short", "nutrition": {"servingSize": {"displayName": "Serving Size",
  "displayValue": " 236 ml"}, "additionalFacts": [{"id": "totalFat", "value": 3.5},
  {"id": "totalCarbs", "value": 10, "subfacts": [{"id": "dietaryFiber", "value": 0},
  {"id": "sugars", "value": 9}]}, {"id": "caffeine", "value": 75}]}},
 {"sizeCode": "Grande", "nutrition": {"servingSize": {"displayName": "Serving Size",
  "displayValue": " 473 ml"}, "additionalFacts": [{"id": "totalCarbs", "value": 19,
  "subfacts": [{"id": "sugars", "value": null}]}]}},
 {"sizeCode": "Traveler", "nutrition": {"servingSize": {"displayName": "Serving Size",
  "displayValue": " 236 ml"}, "additionalFacts": [{"id": "caffeine", "value": 155}]}}
]}]}"""


def test_brand_contract() -> None:
    assert BRAND.id == "ca-starbucks"
    assert BRAND.name == "Starbucks"
    assert BRAND.has_size_choice is True


def test_ml_is_read_directly_and_fl_oz_is_left_none() -> None:
    assert volume_ml(" 354 ml", "t") == 354
    assert volume_ml("887 ml", "t") == 887
    assert volume_ml("12 fl oz", "t") is None
    with pytest.raises(ParseError):
        volume_ml("1 shot", "t")


def test_product_rows_per_size_with_unpublished_values_left_none() -> None:
    rows = parse_product(DETAIL, LATTE)
    assert [(r.size_label, r.volume_ml, r.sugar_g, r.caffeine_mg) for r in rows] == [
        ("Short", 236, 9.0, 75.0),
        ("Grande", 473, None, None),
    ]
    assert rows[0].brand_id == "ca-starbucks"
    assert rows[0].temperature is Temperature.HOT
    assert rows[0].source_url == "https://www.starbucks.ca/menu/product/407/hot"


def test_non_numeric_nutrition_raises() -> None:
    bad = DETAIL.replace('"value": 75', '"value": "75"')
    with pytest.raises(ParseError):
        parse_product(bad, LATTE)


@pytest.mark.live
def test_live_latte(client: httpx.Client) -> None:
    rows = {
        r.size_label: r
        for r in parse_product(
            fetch_text(client, PRODUCT_URL.format(number=407, form="hot")), LATTE
        )
    }
    assert {"Tall", "Grande", "Venti"} <= rows.keys()
    assert rows["Grande"].volume_ml is not None
    assert rows["Grande"].sugar_g is not None
    assert rows["Grande"].caffeine_mg is not None


@pytest.mark.live
def test_live_menu(client: httpx.Client) -> None:
    products = parse_menu(fetch_text(client, MENU_URL))
    assert len(products) >= 120
    assert {p.form for p in products} == {"Hot", "Iced"}


@pytest.mark.live
def test_live_scrape(client: httpx.Client) -> None:
    rows = scrape(client)
    assert len(rows) >= 400
    assert len({(r.drink_name, r.temperature) for r in rows}) >= 120
    assert sum(1 for r in rows if r.sugar_g is not None) >= len(rows) * 0.9
    assert all(r.volume_ml is not None and 20 <= r.volume_ml <= 1200 for r in rows)
    assert all(r.brand_id == "ca-starbucks" for r in rows)
