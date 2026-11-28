from __future__ import annotations

import httpx
import pytest

from sugarcap_scrape.brands.gb_caffenero import (
    BRAND,
    PDF_URL,
    TextLine,
    group_lines,
    parse_guide,
    pdf_lines,
    scrape,
    split_values,
)
from sugarcap_scrape.http import fetch_bytes
from sugarcap_scrape.models import RawServing, Temperature
from sugarcap_scrape.parse import ParseError

HEADER = (
    "KJ Kcal Fat Sat Carb Sugar Fibre Protein Salt KJ Kcal Fat Sat Carb Sugar Fibre Protein Salt"
)


def L(y: float, x: float, text: str) -> TextLine:
    return TextLine(y=y, x=x, text=text)


# Positioned lines copied from the guide issued 29/10/26 and 14/10/2026.
INTRO_PAGE = [
    L(623.1, 303, "Core Beverage Nutritional & Allergen Information"),
    L(600.0, 50, "Within this guide you will find the Allergen and Nutritional information"),
    L(400.0, 388, HEADER),
    L(390.0, 333, "Regular 145 35 1. 2 0.6 3.5 3 0 2.5 0.1 216 51 1.8 1.0 5.1 4.5 0 3.7 0.1"),
    L(385.0, 50, "Cappuccino - Semi Skimmed Milk MILK"),
]
HOT_PAGE = [
    L(677.8, 768, "Adults need around 2000 kcal a day"),
    L(676.2, 346, "Core Beverage Nutritional & Allergen Information"),
    L(660.8, 452, "HOT COFFEE"),
    L(381.6, 49, "CORTADO"),
    L(369.3, 49, "A combination of 2:1 steamed milk to espresso, topped with micro-foam."),
    L(356.3, 578, "NUTRITIONAL INFORMATION"),
    L(343.8, 129, "PRODUCT ALLERGENS DIETARY Per 100ml Per product"),
    L(331.8, 388, HEADER),
    L(
        318.2,
        107,
        "Cortado - Whole Milk MILK Vegetarian 229 55 2.9 1.8 4.1 3.7 0.0 3.0 0.09 298 71 3.8 2.3"
        " 5.4 4.8 0.0 3.8 0.12",
    ),
    L(
        304.5,
        90,
        "Cortado - Semi Skimmed Milk MILK Vegetarian 178 42 1.5 0.8 4.2 3.8 0.0 3.0 0.09 231 55"
        " 1.9 1.1 5.5 4.9 0.0 3.9 0.12",
    ),
    L(298.0, 49, "MOCHA"),
    L(
        284.0,
        49,
        "Our signature espresso with rich chocolate and steamed milk. Nutritional & Allergen"
        " information does not include whipped cream.",
    ),
    L(270.0, 578, "NUTRITIONAL INFORMATION"),
    L(256.0, 101, "PRODUCT ALLERGENS DIETARY SIZE Per 100ml Per product"),
    L(240.1, 388, HEADER),
    L(
        225.5,
        333,
        "Regular 255 61 1.5 0.9 8.2 7.1 0.5 3.2 0.09 702 167 4.2 2.5 22.5 19.6 1.3 8.9 0.25",
    ),
    L(218.8, 64, "Mocha - Semi Skimmed Milk MILK Vegetarian"),
    L(
        210.9,
        333,
        "Grande 262 62 1.6 0.9 8.4 7.4 0.5 3.3 0.09 874 208 5.3 3.1 28.0 24.7 1.7 11.1 0.31",
    ),
    L(
        196.2,
        333,
        "Regular 219 52 0.5 0.2 8.2 7.2 0.5 3.2 0.09 602 143 1.4 0.6 22.7 19.8 1.3 8.9 0.26",
    ),
    L(189.4, 75, "Mocha - Skimmed Milk MILK Vegetarian"),
    L(
        181.5,
        333,
        "Grande 223 53 0.5 0.2 8.5 7.5 0.5 3.3 0.10 746 177 1.7 0.7 28.3 24.9 1.7 11.1 0.32",
    ),
    L(42.8, 46, "Issued: 29/10/26 30 of 47"),
]
WHIPPED_PAGE = [
    L(676.2, 346, "Core Beverage Nutritional & Allergen Information"),
    L(660.8, 452, "HOT COFFEE"),
    L(639.0, 49, "MOCHA"),
    L(
        624.6,
        49,
        "Our signature espresso with rich chocolate and steamed milk topped with whipped cream.",
    ),
    L(609.6, 578, "NUTRITIONAL INFORMATION"),
    L(594.9, 101, "PRODUCT ALLERGENS DIETARY SIZE Per 100ml Per product"),
    L(580.0, 388, HEADER),
    L(
        565.4,
        333,
        "Regular 439 106 7.0 4.3 7.4 6.5 0.4 3.1 0.09 1406 338 22.3 13.7 23.6 20.8 1.3 9.8 0.28",
    ),
    L(558.6, 64, "Mocha - Semi Skimmed Milk MILK Vegetarian"),
    L(
        550.7,
        333,
        "Grande 416 100 6.2 3.8 7.7 6.8 0.4 3.2 0.09 1578 379 23.4 14.4 29.2 25.8 1.7 12.0 0.34",
    ),
    L(348.0, 49, "PISTACHIO LATTE"),
    L(335.7, 49, "Double espresso and steamed milk with Salted Caramel & Pistachio syrup"),
    L(310.6, 578, "NUTRITIONAL INFORMATION"),
    L(298.0, 101, "PRODUCT ALLERGENS DIETARY SIZE Per 100ml Per product"),
    L(286.0, 388, HEADER),
    L(
        272.2,
        58,
        "Pistachio Latte - Semi Skimmed Regular 252 60 1.3 0.7 9.2 8.8 0.1 2.7 0.09 615 146 3.1"
        " 1.8 22.5 21.4 0.3 6.5 0.21",
    ),
    L(265.7, 217, "MILK Vegetarian"),
    L(
        258.9,
        114,
        "Milk Grande 265 63 1.3 0.8 9.8 9.5 0.1 2.7 0.09 882 209 4.5 2.6 32.7 31.6 0.4 9.1 0.30",
    ),
]
ICED_PAGE = [
    L(996.2, 573, "Iced Beverage Nutritional & Allergen Information"),
    L(970.0, 420, "FLAVOURED ICED LATTE"),
    L(840.0, 70, "Pistachio Iced Latte"),
    L(822.4, 381, HEADER),
    L(810.0, 78, "Pistachio Iced Latte - Semi Skimmed"),
    L(
        803.6,
        258,
        "MILK Vegetarian 252 60 1.3 0.7 9.2 8.8 0.1 2.7 0.09 615 146 3.1 1.8 22.5 21.4 0.3 6.5"
        " 0.21",
    ),
    L(797.0, 144, "Milk"),
    L(
        780.0,
        79,
        "Pistachio Iced Latte - Skimmed Milk MILK Vegetarian 219 52 0.4 0.1 9.3 8.9 0.1 2.7 0.09"
        " 535 127 0.9 0.2 22.7 21.6 0.3 6.5 0.21",
    ),
    L(529.7, 375, HEADER),
    L(
        514.6,
        83,
        "Mango & Passionfruit Vegan 281 66 0. 1 0.0 15.6 13.1 0.8 0.3 0.01 687 162 0.2 0.0 38.2"
        " 32.1 2.0 0.6 0.03",
    ),
]
GUIDE = [INTRO_PAGE, HOT_PAGE, WHIPPED_PAGE, ICED_PAGE]


def _sugar(rows: list[RawServing]) -> dict[tuple[str, str], float | None]:
    return {(r.drink_name, r.size_label): r.sugar_g for r in rows}


def test_parse_guide_keeps_first_listed_milk_per_product() -> None:
    assert _sugar(parse_guide(GUIDE)) == {
        ("Cortado", "Regular"): 4.8,
        ("Mocha", "Regular"): 19.6,
        ("Mocha", "Grande"): 24.7,
        ("Mocha with Whipped Cream", "Regular"): 20.8,
        ("Mocha with Whipped Cream", "Grande"): 25.8,
        ("Pistachio Latte", "Regular"): 21.4,
        ("Pistachio Latte", "Grande"): 31.6,
        ("Pistachio Iced Latte", "Regular"): 21.4,
        ("Mango & Passionfruit", "Regular"): 32.1,
    }


def test_parse_guide_categories_temperature_and_nulls() -> None:
    rows = parse_guide(GUIDE)
    by_name = {r.drink_name: r for r in rows}
    assert by_name["Mocha"].category == "Hot Coffee"
    assert by_name["Mocha"].temperature == Temperature.HOT
    assert by_name["Pistachio Iced Latte"].category == "Flavoured Iced Latte"
    assert by_name["Pistachio Iced Latte"].temperature == Temperature.ICED
    assert all(r.caffeine_mg is None and r.volume_ml is None for r in rows)
    assert all(r.source_url == PDF_URL for r in rows)


def test_parse_guide_drops_the_misnamed_almond_product() -> None:
    page = [
        L(676.2, 346, "Core Beverage Nutritional & Allergen Information"),
        L(660.8, 452, "LUXURY FRAPPE"),
        L(580.0, 388, HEADER),
        L(565.0, 60, "Espresso & Caramel Luxury Frappe Crème - Almond Milk Vegan" + " 1" * 18),
        L(
            545.0,
            60,
            "Espresso & Caramel Frappe Crème - Semi Skimmed Milk MILK Vegetarian" + " 1" * 18,
        ),
    ]
    assert [r.drink_name for r in parse_guide([page])] == ["Espresso & Caramel Frappe Crème"]


def test_parse_guide_withholds_sugar_above_carbs() -> None:
    page = [
        L(676.2, 346, "Core Beverage Nutritional & Allergen Information"),
        L(660.8, 452, "HOT COFFEE"),
        L(580.0, 388, HEADER),
        L(565.0, 60, "Latte - Whole Milk MILK Vegetarian 1 1 1 1 1 1 1 1 1 1 1 1 1 2 9 1 1 1"),
    ]
    (row,) = parse_guide([page])
    assert row.sugar_g is None


def test_parse_guide_rejects_wrong_value_count() -> None:
    page = [
        L(676.2, 346, "Core Beverage Nutritional & Allergen Information"),
        L(660.8, 452, "HOT COFFEE"),
        L(580.0, 388, HEADER),
        L(565.0, 60, "Latte - Whole Milk MILK Vegetarian 1 1 1 1 1 1 1 1 1 1 1 1 1 2 1 1"),
    ]
    with pytest.raises(ParseError, match="16 values"):
        parse_guide([page])


def test_parse_guide_rejects_moved_sugar_column() -> None:
    page = [
        L(676.2, 346, "Core Beverage Nutritional & Allergen Information"),
        L(660.8, 452, "HOT COFFEE"),
        L(580.0, 388, HEADER.replace("Carb Sugar", "Sugar Carb")),
    ]
    with pytest.raises(ParseError, match="unexpected value header"):
        parse_guide([page])


def test_parse_guide_without_drink_pages_raises() -> None:
    with pytest.raises(ParseError, match="no drink rows"):
        parse_guide([INTRO_PAGE])


def test_split_values_joins_split_decimal() -> None:
    prefix, values = split_values("Sicilian Lemon Vegan 178 42 0. 0 0.0 10.3")
    assert prefix == "Sicilian Lemon Vegan"
    assert values == ["178", "42", "0.0", "0.0", "10.3"]


def test_group_lines_joins_fragments_by_height() -> None:
    fragments = [(513.3, 349.0, "MILK"), (513.0, 106.0, "Praline Flat White"), (497.4, 111.0, "x")]
    lines = group_lines(fragments)
    assert [line.text for line in lines] == ["Praline Flat White MILK", "x"]


@pytest.mark.live
def test_live_guide_has_value_tables(client: httpx.Client) -> None:
    pages = pdf_lines(fetch_bytes(client, PDF_URL))
    assert len(pages) > 30
    assert any(line.text.startswith("KJ Kcal") for page in pages for line in page)


@pytest.mark.live
def test_live_scrape_structure(client: httpx.Client) -> None:
    rows = scrape(client)
    drinks = {(r.drink_name, r.temperature) for r in rows}
    assert len(drinks) >= 40
    assert all(r.brand_id == BRAND.id and r.caffeine_mg is None for r in rows)
    assert {Temperature.HOT, Temperature.ICED} <= {r.temperature for r in rows}
    assert {"Regular", "Grande"} <= {r.size_label for r in rows}
    assert {"Hot Coffee", "Iced Coffee"} <= {r.category for r in rows}
    assert sum(r.sugar_g is not None for r in rows) / len(rows) > 0.9
    assert "Espresso & Caramel Luxury Frappe Crème" not in {r.drink_name for r in rows}
