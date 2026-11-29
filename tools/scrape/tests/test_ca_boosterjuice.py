from __future__ import annotations

import httpx
import pytest

from sugarcap_scrape.brands.ca_boosterjuice import (
    BRAND,
    HOME_URL,
    guide_url,
    parse_columns,
    parse_guide,
    pdf_pages,
    scrape,
)
from sugarcap_scrape.http import fetch_bytes, fetch_text
from sugarcap_scrape.models import Temperature
from sugarcap_scrape.parse import ParseError

URL = "https://cdn.shopify.com/s/files/1/0673/9371/6482/files/2026-09-NutritionGuide-ENG.pdf?v=1"

# pypdf text of the September 2026 guide header, as extracted (kerning split included).
HEADER = """NUTRITION GUIDE
Serving Size
Updated: September 2026
Calories (kcal)
T otal Fat (g)
Saturated Fat (g)
Trans Fat (g)Protein (g)
Carbohydrate (g)
Fibre (g)Sugar (g)
Cholesterol (mg)
Sodium (mg)
Potassium (mg)
Calcium (mg)
Iron (mg)
Caffeine (mg)
"""

SMOOTHIE_PAGE = (
    HEADER
    + """SMOOTHIES
CLASSICS
Tropical T ornado (R) 710 ml 440 1.0 0.5 0.0 4.0 104 3 83 0 35 700 150 0.75 0
Tropical T ornado (S) 355 mL 220 0.5 0.3 0.0 2.0 52 1 41 0 15 350 75 0.40 0
SUPERFOOD
Matcha Monsoon (R) 710 mL 400 7.0 2.5 0.0 16.0 67 2 50 10 310 650 800 0.75 60
BOOSTER MIX\u2019RS
Game, Set, Matcha 475 mL 190 6.0 0.5 0.0 5.0 30 3 13 0 140 150 350 1.00 25
 (R): Regular Size   |   (S) Snack Size
"""
)

JUICE_PAGE = (
    HEADER
    + """FRESH JUICES
Apple (S) 475 mL 230 1.0 0.0 0.0 0 54 1 48 0 25 450 30 0.30 0
Apple (L) 710 mL 340 2.0 0.0 0.0 1 81 1 72 0 35 700 50 0.40 0
SHOTS
Lemon, Ginger, Turmeric
& Coconut Water 2 oz 15 0.0 0.0 0.0 0 4 0 1 0 10 100 10 0.00 0
(S) Small Size   |   (L): Large Size
"""
)

FOOD_PAGE = (
    HEADER
    + """BOWLS
The Busy Bee Açai Bowl 1 item 630 22.0 6.0 0.0 12 97 12 56 0 50 550 175 3.00 1
GRILLED FRESH
PANINIS
Blueberry BBQ Steak 1 item 460 1 7.0 7.0 0.3 25 55 3 14 35 1130 450 30 4.00 0
All wrap nutrition information is based on whole wheat tortilla shells.
"""
)


def test_brand_contract() -> None:
    assert BRAND.id == "ca-boosterjuice"
    assert BRAND.name == "Booster Juice"
    assert BRAND.has_size_choice is True


def test_guide_link_is_read_from_the_footer() -> None:
    html = f'<a\n  href="{URL}"\n  class="link">Nutrition</a>'
    assert guide_url(html) == URL
    with pytest.raises(ParseError):
        guide_url("<a href='/pages/menu'>Menu</a>")


def test_columns_split_from_run_together_header() -> None:
    columns = parse_columns(HEADER)
    assert len(columns) == 14
    assert columns[4:8] == ("Protein (g)", "Carbohydrate (g)", "Fibre (g)", "Sugar (g)")
    assert columns[-1] == "Caffeine (mg)"


def test_guide_rows() -> None:
    rows = parse_guide([SMOOTHIE_PAGE, JUICE_PAGE, FOOD_PAGE], URL)
    assert [
        (r.category, r.drink_name, r.size_label, r.volume_ml, r.sugar_g, r.caffeine_mg)
        for r in rows
    ] == [
        ("Classics", "Tropical Tornado", "Regular", 710, 83.0, 0.0),
        ("Classics", "Tropical Tornado", "Snack", 355, 41.0, 0.0),
        ("Superfood", "Matcha Monsoon", "Regular", 710, 50.0, 60.0),
        ("Booster Mix\u2019rs", "Game, Set, Matcha", "475 mL", 475, 13.0, 25.0),
        ("Fresh Juices", "Apple", "Small", 475, 48.0, 0.0),
        ("Fresh Juices", "Apple", "Large", 710, 72.0, 0.0),
        ("Shots", "Lemon, Ginger, Turmeric & Coconut Water", "2 oz", None, 1.0, 0.0),
    ]
    assert {r.temperature for r in rows} == {Temperature.BOTH}
    assert {r.source_url for r in rows} == {URL}


def test_short_row_raises() -> None:
    page = SMOOTHIE_PAGE.replace("67 2 50 10", "67 2 50")
    with pytest.raises(ParseError):
        parse_guide([page], URL)


def test_size_letter_missing_from_legend_raises() -> None:
    page = SMOOTHIE_PAGE.replace("Tropical T ornado (S)", "Tropical T ornado (X)")
    with pytest.raises(ParseError):
        parse_guide([page], URL)


@pytest.mark.live
def test_live_guide(client: httpx.Client) -> None:
    url = guide_url(fetch_text(client, HOME_URL))
    rows = parse_guide(pdf_pages(fetch_bytes(client, url)), url)
    assert len({r.drink_name for r in rows}) >= 35
    assert len(rows) >= 55
    assert {"Classics", "Fresh Juices", "Shots"} <= {r.category for r in rows}
    sunshine = [r for r in rows if r.drink_name == "Strawberry Sunshine"]
    assert sunshine
    assert all(r.sugar_g is not None for r in sunshine)


@pytest.mark.live
def test_live_scrape(client: httpx.Client) -> None:
    rows = scrape(client)
    assert len(rows) >= 55
    assert all(r.brand_id == "ca-boosterjuice" for r in rows)
    assert all(r.volume_ml is None or 20 <= r.volume_ml <= 1200 for r in rows)
