from __future__ import annotations

import httpx
import pytest

from sugarcap_scrape.brands.au_starbucks import (
    BRAND,
    SITEMAP_INDEX_URL,
    check_unique,
    parse_caffeine,
    parse_product,
    product_sitemaps,
    product_urls,
    scrape,
    volume_ml,
)
from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import CaffeineRange, RawServing, Temperature
from sugarcap_scrape.parse import ParseError

URL = "https://www.starbucks.com.au/product/caffe-latte/"


def _picker(*cups: tuple[str, str, str]) -> str:
    return "".join(
        f"""<div class="product-description-size-selector--group">
<input class="product-description-size-selector--input" type="radio"
 name="product_description_size" data-size="{key}" data-value="519"/>
<label class="product-description-size-selector--label">
<div class="product-description-size-selector--icon"><?xml version="1.0" encoding="utf-8"?>
<svg id="cup-{key}"></svg></div>
<span id="product-description-{span}-size-label">{text}</span></label></div>"""
        for key, span, text in cups
    )


def _rows(
    size: str, temp: str, sugar: str, caffeine: str, caffeine_label: str = "Caffeine (mg)"
) -> str:
    return f"""<tr class="level-1" data-size="{size}" data-temp="{temp}">
<td><strong>Total Carbohydrates (g)</strong></td><td><strong>20</strong></td></tr>
<tr class="level-2" data-size="{size}" data-temp="{temp}">
<td>Total Sugar (g)</td><td>{sugar}</td></tr>
<tr class="level-1" data-size="{size}" data-temp="{temp}">
<td><strong>{caffeine_label}</strong></td><td><strong>{caffeine}</strong></td></tr>"""


def _page(
    title: str,
    section: str,
    picker: str,
    temps: str,
    sizes: str,
    rows: str,
    table_attrs: str = "",
    extra: str = "",
) -> str:
    return f"""<html><body>{extra}
<p id="product-breadcrumbs" class="breadcrumbs"><span><a href="/menu/">Menu</a>
<span class="breadcrumb_last" aria-current="page">{title}</span></span></p>
<h5 class="product-category">{section} </h5><h1 class="product-title">{title}</h1>
<div class="product-description-size-selector">{picker}</div>
<table class="nutrition-table " {table_attrs}>
<tr class="level-1 setting "><td><strong>Served Hot / Iced</strong></td>
<td class="select-parent" id="product-table-serving-temp"><select>{temps}</select></td></tr>
<tr class="level-1 setting "><td><strong>Serving Size</strong></td>
<td class="select-parent" id="product-table-serving-size">
<select class="">{sizes}</select></td></tr>
<!-- SHORT SIZE + TEMPS -->{rows}</table><p>* Caffeine is an approximate value.</p></body></html>"""


FOUR_CUPS = _picker(
    ("short", "small", "Short<br/>(237mL)"),
    ("tall", "tall", "Tall<br/>(354mL)"),
    ("grande", "grande", "Grande<br/>(473mL)"),
    ("venti", "venti", "Venti<br/>(591mL)"),
)
FOUR_SIZES = (
    '<option value="short">Small (273mL)</option><option value="tall">Tall (354mL)</option>'
    '<option value="grande">Grande (473mL)</option><option value="venti">Venti (591mL)</option>'
)
THREE_CUPS = _picker(
    ("tall", "tall", "Tall<br/>(354mL)"),
    ("grande", "grande", "Grande<br/>(473mL)"),
    ("venti", "venti", "Venti<br/>(591mL)"),
)
THREE_SIZES = (
    '<option value="tall">Tall (354mL)</option><option value="grande">Grande (473mL)</option>'
    '<option value="venti">Venti (591mL)</option>'
)
HOT_AND_ICED = '<option value="hot">Hot</option><option value="cold">Iced</option>'
ICED = '<option value="cold">Iced</option>'

# Values copied from starbucks.com.au/product/caffe-latte on 2026-11-28.
LATTE = _page(
    "Caffè Latte",
    "Coffee &amp; Espresso",
    FOUR_CUPS,
    HOT_AND_ICED,
    FOUR_SIZES,
    _rows("short", "hot", "9", "75")
    + _rows("tall", "hot", "10", "75")
    + _rows("grande", "hot", "19", "150")
    + _rows("venti", "hot", "24", "150"),
)

# /product/aerocano: a stale short/cold block that the size list does not sell.
AEROCANO = _page(
    "Aerocano",
    "Cold Brew",
    THREE_CUPS,
    ICED,
    THREE_SIZES,
    _rows("grande", "cold", "0", "255")
    + _rows("short", "cold", "26", "75")
    + _rows("tall", "cold", "0", "170")
    + _rows("venti", "cold", "0", "340"),
)

# /product/brewed-coffee caffeine bands; /product/iced-shaken-green-tea-lemonade "Caffeine (g)".
BREWED = _page(
    "Brewed Coffee",
    "Coffee &amp; Espresso",
    FOUR_CUPS,
    '<option value="hot">Hot</option>',
    FOUR_SIZES,
    _rows("tall", "hot", "0", "195-270") + _rows("grande", "hot", "0", "260-360"),
)
LEMONADE = _page(
    "Iced Shaken Green Tea Lemonade",
    "Iced Tea",
    THREE_CUPS,
    ICED,
    THREE_SIZES,
    _rows("tall", "cold", "19", "25")
    + _rows("grande", "cold", "27", "25", caffeine_label="Caffeine (g)")
    + _rows("venti", "cold", "35", "30"),
)


def _state_table(sugar: str) -> str:
    return _rows("short", "hot", sugar, "75").replace('"', "&quot;")


# /product/latte-with-protein-boosted-milk: one table per state, opened on VIC.
PROTEIN = _page(
    "Latte with Protein Boosted Milk",
    "Protein",
    _picker(("short", "small", "Short<br/>(237mL)")),
    '<option value="hot">Hot</option>',
    '<option value="short" data-vic="Short (235mL)" data-wa="Short (235mL)"></option>',
    "",
    table_attrs=f'data-vic="{_state_table("8.4")}" data-wa="{_state_table("7.4")}"',
    extra=(
        '<button class="small button outline active" data-state="vic">VIC</button>'
        '<button class="small button outline" data-state="wa">WA</button>'
    ),
)

# /product/caramel-protein-cold-foam: an add-on sold by weight.
FOAM = _page(
    "Caramel Protein Cold Foam",
    "Protein",
    _picker(("short", "small", "Serving Size<br/>130g")),
    ICED,
    '<option value="short">Serving Size (130g)</option>',
    _rows("short", "cold", "14.5", "0"),
)

MAGIC = _page(
    "Magic",
    "Coffee &amp; Espresso",
    _picker(("short", "small", "One Magic<br/>(8 fl oz)")),
    '<option value="hot">Hot</option>',
    '<option value="short">One Size(8 fl oz)</option>',
    _rows("short", "hot", "7", "225"),
)


def _by_size(rows: list[RawServing]) -> dict[str, RawServing]:
    return {row.size_label: row for row in rows}


def test_brand_contract() -> None:
    assert BRAND.id == "au-starbucks"
    assert BRAND.name == "Starbucks"
    assert BRAND.has_size_choice is True


def test_sizes_come_from_explicit_labels_and_conflicting_volume_is_left_none() -> None:
    rows = _by_size(parse_product(LATTE, URL))
    assert list(rows) == ["Short", "Tall", "Grande", "Venti"]
    assert (rows["Short"].volume_ml, rows["Short"].sugar_g, rows["Short"].caffeine_mg) == (
        None,
        9.0,
        75.0,
    )
    assert (rows["Grande"].volume_ml, rows["Grande"].sugar_g, rows["Grande"].caffeine_mg) == (
        473,
        19.0,
        150.0,
    )
    assert {row.temperature for row in rows.values()} == {Temperature.HOT}
    assert rows["Tall"].category == "Coffee & Espresso"
    assert rows["Tall"].source_url == URL


def test_rows_for_sizes_not_on_sale_are_ignored() -> None:
    rows = _by_size(parse_product(AEROCANO, URL))
    assert list(rows) == ["Tall", "Grande", "Venti"]
    assert rows["Tall"].temperature is Temperature.ICED
    assert rows["Venti"].caffeine_mg == 340.0


def test_caffeine_bands_and_the_g_label_typo() -> None:
    brewed = _by_size(parse_product(BREWED, URL))
    assert brewed["Grande"].caffeine_mg == 360.0
    assert brewed["Grande"].caffeine_range == CaffeineRange(min_mg=260, max_mg=360)
    lemonade = _by_size(parse_product(LEMONADE, URL))
    assert lemonade["Grande"].caffeine_mg == 25.0
    assert lemonade["Grande"].caffeine_range is None


def test_state_tables_read_the_state_the_page_opens_on() -> None:
    rows = parse_product(PROTEIN, URL)
    assert [(r.size_label, r.volume_ml, r.sugar_g) for r in rows] == [("Short", None, 8.4)]


def test_add_ons_sold_by_weight_and_food_are_skipped() -> None:
    assert parse_product(FOAM, URL) == []
    food = _page("Banana Bread", "Bakery", "", "", "", "")
    assert parse_product(food, URL) == []


def test_fl_oz_cup_volume_is_left_none() -> None:
    assert [(r.size_label, r.volume_ml) for r in parse_product(MAGIC, URL)] == [("One Magic", None)]
    assert volume_ml("Solo (1 shot)") is None


def test_unknown_section_and_unreadable_values_raise() -> None:
    with pytest.raises(ParseError):
        parse_product(LATTE.replace("Coffee &amp; Espresso", "Merch"), URL)
    with pytest.raises(ParseError):
        parse_product(LATTE.replace("<td>19</td>", "<td>about 19</td>"), URL)
    with pytest.raises(ParseError):
        parse_caffeine("~75", "t")


def test_name_is_the_post_title_not_the_heading() -> None:
    page = LATTE.replace(
        '<h1 class="product-title">Caffè Latte</h1>',
        '<h1 class="product-title">Iced Dragonfruit Mango Jelly Latte</h1>',
    )
    assert {row.drink_name for row in parse_product(page, URL)} == {"Caffè Latte"}


def test_known_misprints_are_read_as_unpublished_until_the_page_changes() -> None:
    page = LATTE.replace(_rows("short", "hot", "9", "75"), _rows("short", "hot", "21", "130-180"))
    hot_chocolate = "https://www.starbucks.com.au/product/classic-hot-chocolate/"
    short = _by_size(parse_product(page, hot_chocolate))["Short"]
    assert (short.sugar_g, short.caffeine_mg, short.caffeine_range) == (21.0, None, None)
    assert _by_size(parse_product(page, URL))["Short"].caffeine_mg == 180.0
    assert _by_size(parse_product(LATTE, hot_chocolate))["Short"].caffeine_mg == 75.0


def test_same_cup_on_two_pages_raises() -> None:
    rows = parse_product(LATTE, URL)
    with pytest.raises(ParseError):
        check_unique(rows + parse_product(LATTE, "https://www.starbucks.com.au/product/other/"))


def test_sitemaps() -> None:
    index = (
        "<sitemapindex><sitemap><loc>https://www.starbucks.com.au/page-sitemap.xml</loc></sitemap>"
        "<sitemap><loc>https://www.starbucks.com.au/product-sitemap.xml</loc></sitemap>"
        "</sitemapindex>"
    )
    assert product_sitemaps(index) == ["https://www.starbucks.com.au/product-sitemap.xml"]
    urls = "<urlset><url><loc>https://www.starbucks.com.au/product/americano/</loc></url></urlset>"
    assert product_urls(urls) == ["https://www.starbucks.com.au/product/americano/"]


@pytest.mark.live
def test_live_latte_structure(client: httpx.Client) -> None:
    rows = _by_size(parse_product(fetch_text(client, URL), URL))
    assert set(rows) == {"Short", "Tall", "Grande", "Venti"}
    assert rows["Grande"].volume_ml == 473
    assert all(row.sugar_g is not None and row.caffeine_mg is not None for row in rows.values())


@pytest.mark.live
def test_live_sitemap_lists_products(client: httpx.Client) -> None:
    urls: list[str] = []
    for sitemap in product_sitemaps(fetch_text(client, SITEMAP_INDEX_URL)):
        urls.extend(product_urls(fetch_text(client, sitemap)))
    assert len(urls) >= 150


@pytest.mark.live
def test_live_scrape(client: httpx.Client) -> None:
    rows = scrape(client)
    drinks = {(row.drink_name, row.temperature) for row in rows}
    assert len(drinks) >= 90
    assert {row.temperature for row in rows} == {Temperature.HOT, Temperature.ICED}
    assert sum(1 for row in rows if row.sugar_g is not None) >= len(rows) * 0.9
    assert sum(1 for row in rows if row.caffeine_mg is not None) >= len(rows) * 0.9
    assert all(row.volume_ml is None or 20 <= row.volume_ml <= 1200 for row in rows)
