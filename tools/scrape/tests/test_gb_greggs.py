from __future__ import annotations

import json

import httpx
import pytest

from sugarcap_scrape.brands.gb_greggs import (
    ARTICLES_URL,
    BRAND,
    merge_sizes,
    parse_cups,
    scrape,
    split_size,
)
from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Temperature
from sugarcap_scrape.parse import ParseError

type Json = bool | int | float | str | list[Json] | dict[str, Json] | None


def _article(
    code: str,
    name: str,
    *,
    sugar: float | None,
    size: float,
    unit: str,
    kms: int = 1,
    category: tuple[int, int] = (3, 1),
    sort: int = 0,
) -> Json:
    values: list[Json] = [{"name": "Carbohydrates", "value": 13, "unitOfMeasure": "g"}]
    if sugar is not None:
        values.append({"name": "Sugar", "value": sugar, "unitOfMeasure": "g"})
    return {
        "articleCode": code,
        "articleName": name,
        "articleCategoryId": category[0],
        "articleSubcategoryId": category[1],
        "articleKmsCategoryId": kms,
        "articleSize": {"size": size, "unitOfMeasure": unit},
        "nutritionalValues": values,
        "sortOrder": sort,
    }


# Values copied from production-digital.greggs.co.uk/api/v1.0/articles/masters on 2026-11-28.
ARTICLES = json.dumps(
    [
        _article("1000771", "Large Latte", sugar=11, size=380, unit="g", sort=30),
        _article("1000774", "Regular Latte", sugar=11, size=326, unit="g", sort=25),
        _article("1000768", "Regular Americano", sugar=0, size=285, unit="ml", sort=7),
        _article("1000786", "Flat White", sugar=6.1, size=222, unit="ml", sort=80),
        _article("1000996", "Regular Peppermint Tea", sugar=None, size=330, unit="g", sort=105),
        _article("2000098", "Fairtrade Apple Juice", sugar=17, size=150, unit="ml", kms=8),
        _article("2001305", "Caramel Crispy Bar", sugar=29, size=50, unit="g", category=(3, 0)),
    ]
)


def test_brand_contract() -> None:
    assert BRAND.id == "gb-greggs"
    assert BRAND.name == "Greggs"
    assert BRAND.has_size_choice is True


def test_size_word_is_split_off_the_name() -> None:
    assert split_size("Large Hot Chocolate") == ("Hot Chocolate", "Large")
    assert split_size("Regular Latte") == ("Latte", "Regular")
    assert split_size("Flat White") == ("Flat White", "Regular")


def test_regular_and_large_articles_merge_into_one_drink() -> None:
    rows = merge_sizes(parse_cups(ARTICLES))
    assert [(r.drink_name, r.size_label, r.volume_ml, r.sugar_g) for r in rows] == [
        ("Americano", "Regular", 285, 0.0),
        ("Latte", "Regular", None, 11.0),
        ("Latte", "Large", None, 11.0),
        ("Flat White", "Regular", 222, 6.1),
        ("Peppermint Tea", "Regular", None, None),
    ]
    assert all(r.temperature is Temperature.HOT and r.caffeine_mg is None for r in rows)
    assert rows[2].source_url == "https://www.greggs.com/menu/product/large-latte-1000771"


def test_same_size_twice_raises() -> None:
    twice = json.dumps(
        [
            _article("1", "Regular Latte", sugar=11, size=326, unit="g"),
            _article("2", "Regular Latte", sugar=12, size=326, unit="g"),
        ]
    )
    with pytest.raises(ParseError):
        merge_sizes(parse_cups(twice))


def test_sugar_in_another_unit_raises() -> None:
    bad = json.dumps(
        [
            {
                "articleCode": "1",
                "articleName": "Regular Latte",
                "articleCategoryId": 3,
                "articleSubcategoryId": 1,
                "articleKmsCategoryId": 1,
                "nutritionalValues": [{"name": "Sugar", "value": 11, "unitOfMeasure": "mg"}],
            }
        ]
    )
    with pytest.raises(ParseError):
        parse_cups(bad)


def test_no_counter_drinks_raises() -> None:
    food = json.dumps([_article("1", "Steak Bake", sugar=0, size=136, unit="g", category=(2, 0))])
    with pytest.raises(ParseError):
        parse_cups(food)


@pytest.mark.live
def test_live_latte_has_two_sizes(client: httpx.Client) -> None:
    rows = merge_sizes(parse_cups(fetch_text(client, ARTICLES_URL)))
    latte = [r for r in rows if r.drink_name == "Latte"]
    assert [r.size_label for r in latte] == ["Regular", "Large"]
    assert all(r.sugar_g is not None for r in latte)


@pytest.mark.live
def test_live_scrape(client: httpx.Client) -> None:
    rows = scrape(client)
    names = {r.drink_name for r in rows}
    assert len(names) >= 10
    assert {"Americano", "Cappuccino", "Tea", "Hot Chocolate"} <= names
    assert not any("Juice" in name or "Water" in name for name in names)
    assert sum(1 for r in rows if r.sugar_g is not None) >= len(rows) * 0.9
    assert all(r.volume_ml is None or 20 <= r.volume_ml <= 1000 for r in rows)
