from __future__ import annotations

import httpx
import pytest

from sugarcap_scrape.brands.gb_timhortons import (
    BRAND,
    INFO_URL,
    MENU_URL,
    MenuItem,
    parse_detail,
    parse_menu,
    scrape,
    scrape_item,
)
from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Temperature
from sugarcap_scrape.parse import ParseError

# Trimmed from timhortons.co.uk/menu on 2026-11-28.
MENU = """<div class="menu-items box-grid">
<h5 style="width:100%;">Hot Beverage</h5>
<a class="box vegetarian" href="information/4"><img alt="Latte" /><p>Latte</p></a>
<a class="box vegetarian" href="information/14"><img alt="Espresso" /><p>Espresso</p></a>
<a class="box vegetarian" href="information/364"><img alt="Oat Milk" /><p>Oat Milk</p></a>
</div>
<div class="menu-items box-grid">
<h5 style="width:100%;">Cold Beverage</h5>
<a class="box" href="information/26"><p>Original Iced Capp®</p></a>
<a class="box" href="information/4"><p>Latte</p></a>
<a class="box" href="information/363"><p>Coca-Cola</p></a>
<a class="box" href="information/358"><p>Coca-Cola Zero Sugar</p></a>
</div>
<div class="menu-items box-grid">
<h5 style="width:100%;">Breakfast</h5>
<a class="box" href="information/620"><p>Bacon Roll</p></a>
</div>"""


def _row(label: str, value: str) -> str:
    return (
        f"<tr><th width='50%' style='text-align:left;'>{label}</th>"
        f"<td style='text-align:left;'>{value}</td><td>&nbsp;</td></tr>"
    )


def _detail(name: str, sizes: str, serving: str, sugar: str) -> str:
    return f"""<div class="photo_detail_area"><div class="detail">
<h1>{name}</h1><h5></h5>{sizes}</div></div>
<div class="information_detail"><div class="heading">Nutritional Information</div>
<table style='border-collapse:collapse; width:100%;'>
<tr><th colspan='2'>Nutritional Info</th><th colspan='1'>Reference Intake</th></tr>
{_row("Serving Size", serving)}{_row("Energy", "606kJ/145Kcal")}
{_row("Carbohydrates", "15g")}{_row("of which Sugars", sugar)}{_row("Salt", "0.35g")}
</table></div>"""


# Copied from timhortons.co.uk/information/4 (Latte, Medium is the default page).
LATTE_SIZES = """<span class="change_your_size">Change your size</span>
<div class="sizes">
<div class="s"><a href="https://timhortons.co.uk/information/4/small"  >S</a><br/>Small</div>
<div class="m"><a href="https://timhortons.co.uk/information/4"  class="active"  >M</a>
<br/>Medium</div>
<div class="l"><a href="https://timhortons.co.uk/information/4/large"  >L</a><br/>Large</div>
</div>"""

LATTE = _detail("Latte", LATTE_SIZES, "16 oz", "14g")
ESPRESSO = _detail("Espresso", "", "4 oz", "0g")


def test_brand_contract() -> None:
    assert BRAND.id == "gb-timhortons"
    assert BRAND.name == "Tim Hortons"
    assert BRAND.has_size_choice is True


def test_menu_keeps_beverages_once_without_milk_portions_and_soft_drinks() -> None:
    assert parse_menu(MENU) == [
        MenuItem(4, "Latte", "Hot Beverage", Temperature.HOT),
        MenuItem(14, "Espresso", "Hot Beverage", Temperature.HOT),
        MenuItem(26, "Original Iced Capp®", "Cold Beverage", Temperature.ICED),
    ]


def test_menu_without_beverages_raises() -> None:
    with pytest.raises(ParseError):
        parse_menu('<div class="menu-items"><h5>Bakery</h5><a href="information/1">X</a></div>')


def test_detail_reads_active_size_and_links_to_the_others() -> None:
    detail = parse_detail(LATTE, INFO_URL.format(id=4))
    assert detail.name == "Latte"
    assert detail.size_label == "Medium"
    assert detail.other_sizes == (
        ("Small", "https://timhortons.co.uk/information/4/small"),
        ("Large", "https://timhortons.co.uk/information/4/large"),
    )
    assert detail.sugar_g == 14.0


def test_one_size_product_is_regular() -> None:
    detail = parse_detail(ESPRESSO, INFO_URL.format(id=14))
    assert (detail.size_label, detail.other_sizes) == ("Regular", ())


def test_blank_sugar_is_none_and_unreadable_sugar_raises() -> None:
    assert parse_detail(_detail("Tea", "", "12 oz", ""), "u").sugar_g is None
    with pytest.raises(ParseError):
        parse_detail(_detail("Tea", "", "12 oz", "about 3"), "u")


def test_page_without_nutrition_raises() -> None:
    with pytest.raises(ParseError):
        parse_detail('<div class="detail"><h1>Latte</h1></div>', "u")


@pytest.mark.live
def test_live_latte_has_three_sizes(client: httpx.Client) -> None:
    rows = scrape_item(client, MenuItem(4, "Latte", "Hot Beverage", Temperature.HOT))
    assert [r.size_label for r in rows] == ["Small", "Medium", "Large"]
    assert all(r.sugar_g is not None and r.volume_ml is None for r in rows)


@pytest.mark.live
def test_live_menu_lists_hot_and_cold_drinks(client: httpx.Client) -> None:
    items = parse_menu(fetch_text(client, MENU_URL))
    assert len(items) >= 30
    assert {i.temperature for i in items} == {Temperature.HOT, Temperature.ICED}


@pytest.mark.live
def test_live_scrape(client: httpx.Client) -> None:
    rows = scrape(client)
    assert len({(r.drink_name, r.temperature) for r in rows}) >= 30
    assert len(rows) >= 90
    assert sum(1 for r in rows if r.sugar_g is not None) >= len(rows) * 0.9
    assert all(r.volume_ml is None for r in rows)
    keys = [(r.drink_name, r.temperature, r.size_label) for r in rows]
    assert len(set(keys)) == len(keys)
