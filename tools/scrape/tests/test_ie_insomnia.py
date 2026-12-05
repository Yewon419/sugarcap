from __future__ import annotations

import httpx
import pytest

from sugarcap_scrape.brands.ie_insomnia import BRAND, parse_page, scrape, split_cup
from sugarcap_scrape.models import RawServing, Temperature
from sugarcap_scrape.parse import ParseError

HEADER = (
    "<th>Energy (Kcal)</th><th>Fat (g)</th><th>of which Saturates (g)</th>"
    "<th>Carbohydrates (g)</th><th>of which Sugars (g)</th><th>Fibre (g)</th>"
    "<th>Protein (g)</th><th>Caffeine (mg)</th><th>Salt</th><th>VVG</th>"
)
FOOD_HEADER = HEADER.replace("<th>Caffeine (mg)</th>", "")


def _table(title: str, rows: list[str], header: str = HEADER) -> str:
    """Rows are the page's cells joined by '|'."""
    cells = (row.split("|") for row in rows)
    body = "".join("<tr>" + "".join(f"<td>{c}</td>" for c in row) + "</tr>" for row in cells)
    return f'<table class="nutrition-table"><tr><th>{title}</th>{header}</tr>{body}</table>'


# Rows copied from insomnia.ie/menu/nutritional-information on 2026-11-28.
PAGE = (
    '<div class="new-table-container"><h1>Nutritional Information</h1>'
    '<div class="new-table-container"><h2>Beverages</h2>'
    + _table(
        "Hot Beverages",
        [
            "Americano Small|10|0|0.00|0|0.00|0.00|1.00|112.00|0|",
            "Espresso Double|10|0|0.00|2.00|0.00|0.00|1.00|112.00|0|",
            "Macchiato Single |10|10|0.11|0.53|0.53|0.06|0.2|75.00||",
            "Flat White (8oz)|101|2.1|1.26|10.08|10.08|0.00|7.3|125.00|0|",
            "Latte Small|119|2.6|1.56|12.48|12.48|0.00|9.1|112.00|0.29|",
            "Chun Mee Green Tea||||||||65.00||",
        ],
    )
    + _table(
        "Coffee Over Ice",
        [
            "Iced Dark Mocha Small|200|5|3|30|29.3|1|6|112|0.2|",
            "Iced Dark mocha Large|300|7|4|45|43.4|1|9|125|0.3|",
            "Chai Latte Small|150|3|2|22|21.60|0|5|0.00|0.2|",
        ],
    )
    + _table(
        "ICECAPS - Blended Frappes",
        ["Oreo ICECAP Small - blended frappe|328|328|3.96|54.36|31.57|1.86|6.26|0|0.50|"],
    )
    + _table("Ice-Cream Sundaes", ["Affogato|249|6|6|30|30|0|6|150|0.24|"])
    + "<h2>Patisserie</h2>"
    + _table(
        "Bakery Range", ["Banana Bread|377.00|377.00|1.68|44.06|25.50||4.90|0.32|"], FOOD_HEADER
    )
    + "<h2>Seasonal</h2>"
    + _table(
        "Christmas Menu",
        [
            "Gingerbread Latte Small|177|2.6|1.6|26.5|26.5|0|9.1|112.0|0.3|",
            "Iced Gingerbread Latte Large|300|5|3|35|35|0|12|125.0|0.4|",
        ],
    )
    + _table("Christmas Bakery", ["Mince Pie|260|10.3|4.9|40.4|22.7|1.2|2.7|0|0.2|"])
    + "</div></div>"
)


def _row(rows: list[RawServing], name: str, temp: Temperature, size: str) -> RawServing:
    matches = [
        row
        for row in rows
        if row.drink_name == name and row.temperature is temp and row.size_label == size
    ]
    assert len(matches) == 1, f"{name} {temp} {size}: {len(matches)} rows"
    return matches[0]


def test_brand_contract() -> None:
    assert BRAND.id == "ie-insomnia"
    assert BRAND.has_size_choice is True


def test_split_cup() -> None:
    assert split_cup("Latte Small").name == "Latte"
    assert split_cup("Flat White (8oz)").size == "8oz"
    assert split_cup("Oreo ICECAP Small - blended frappe").name == "Oreo ICECAP - blended frappe"
    assert split_cup("Earl Grey Tea").size is None


def test_sugar_and_caffeine_by_column_name() -> None:
    rows = parse_page(PAGE)
    latte = _row(rows, "Latte", Temperature.HOT, "Small")
    assert (latte.sugar_g, latte.caffeine_mg, latte.volume_ml) == (12.48, 112.0, None)
    assert latte.category == "Hot Beverages"
    assert _row(rows, "Macchiato", Temperature.HOT, "Single").sugar_g == 0.53
    assert _row(rows, "Flat White", Temperature.HOT, "8oz").volume_ml is None


def test_unsized_tea_without_sugar_is_kept() -> None:
    tea = _row(parse_page(PAGE), "Chun Mee Green Tea", Temperature.HOT, "Regular")
    assert (tea.sugar_g, tea.caffeine_mg) == (None, 65.0)


def test_temperature_from_table_or_seasonal_name() -> None:
    rows = parse_page(PAGE)
    assert _row(rows, "Chai Latte", Temperature.ICED, "Small").sugar_g == 21.6
    assert _row(rows, "Oreo ICECAP - blended frappe", Temperature.ICED, "Small").sugar_g == 31.57
    assert _row(rows, "Gingerbread Latte", Temperature.HOT, "Small").sugar_g == 26.5
    assert _row(rows, "Iced Gingerbread Latte", Temperature.ICED, "Large").sugar_g == 35.0


def test_sizes_of_one_drink_share_its_first_spelling() -> None:
    rows = parse_page(PAGE)
    assert _row(rows, "Iced Dark Mocha", Temperature.ICED, "Large").sugar_g == 43.4


def test_food_and_desserts_are_dropped() -> None:
    names = {row.drink_name for row in parse_page(PAGE)}
    assert not names & {"Affogato", "Banana Bread", "Mince Pie"}


def test_unknown_section_raises() -> None:
    with pytest.raises(ParseError):
        parse_page(PAGE.replace("<h2>Patisserie</h2>", "<h2>Lunch</h2>"))


def test_unreadable_sugar_raises() -> None:
    with pytest.raises(ParseError):
        parse_page(PAGE.replace("<td>12.48</td><td>0.00</td>", "<td>12..48</td><td>0.00</td>"))


@pytest.mark.live
def test_live_scrape(client: httpx.Client) -> None:
    rows = scrape(client)
    assert len({(row.drink_name, row.temperature) for row in rows}) >= 30
    latte = [r for r in rows if r.drink_name == "Latte" and r.temperature is Temperature.HOT]
    assert {r.size_label for r in latte} == {"Small", "Medium", "Large"}
    assert all(r.sugar_g is not None and r.caffeine_mg is not None for r in latte)
    assert not any("Bread" in row.drink_name for row in rows)
