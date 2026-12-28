"""바나프레소 scraper (the site now titles itself 바나커피; products still say 바나프레소).

`/menu` embeds the whole menu as JSON in `<script id="menuData">`: `cats` (division code `dv`
and Korean name `ko`) and `items` (`id`, `nm`, `en`, `dv`, `it`). `it` is the temperature the
menu is sold in: 1 HOT, 2 ICE, 3 both. Desserts, set menus and MD goods are not drinks.

`/api/home/menu/detail/<id>` returns the nutrition: `has` (false when not registered yet),
`cap` ("ICE 591ml, HOT 500ml") and `nut`, rows of name `n`, HOT value `h` and ICE value `i`.
Single-temperature menus fill both columns with different numbers, so only the column of the
temperature the menu is sold in is read, the same one the site shows. One cup size per menu;
the larger 빅바나 cups are separate menus.
"""

from __future__ import annotations

import json
import re

import httpx
from bs4 import BeautifulSoup
from pydantic import BaseModel, ConfigDict

from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Brand, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text, optional_number

BRAND = Brand(
    id="banapresso",
    name="바나프레소",
    serving_note="1잔 기준(메뉴별 컵 용량). 바나프레소 공식 영양 정보 게시값",
    has_size_choice=False,
)

BASE_URL = "https://www.banapresso.com"
MENU_URL = BASE_URL + "/menu"
DETAIL_URL = BASE_URL + "/api/home/menu/detail/"
NON_DRINK_DIVISIONS = frozenset({"DESSERT", "SET MENU", "MD"})
SIZE_LABEL = "기본"
SUGAR = "당류"
CAFFEINE = "카페인"

_TEMPERATURES: dict[int, tuple[Temperature, ...]] = {
    1: (Temperature.HOT,),
    2: (Temperature.ICED,),
    3: (Temperature.HOT, Temperature.ICED),
}
_CAP = re.compile(r"(HOT|ICE)\s*(\d+)\s*ml", re.IGNORECASE)


class MenuItem(BaseModel):
    model_config = ConfigDict(frozen=True)

    id: int
    name: str
    name_en: str
    category: str
    temperatures: tuple[Temperature, ...]


class NutritionRow(BaseModel):
    model_config = ConfigDict(frozen=True)

    name: str
    hot: str
    ice: str


class Detail(BaseModel):
    model_config = ConfigDict(frozen=True)

    registered: bool
    capacity: str
    rows: tuple[NutritionRow, ...]


def parse_menu(html: str) -> list[MenuItem]:
    """Drink menus from the `menuData` JSON, in site order."""
    script = BeautifulSoup(html, "html.parser").find("script", id="menuData")
    if script is None:
        raise ParseError(f"no <script id=menuData> at {MENU_URL}")
    data = json.loads(script.get_text())
    categories = {str(cat["dv"]): clean_text(str(cat["ko"])) for cat in data["cats"]}
    items: list[MenuItem] = []
    for raw in data["items"]:
        division = str(raw["dv"])
        if division in NON_DRINK_DIVISIONS:
            continue
        if division not in categories:
            raise ParseError(f"menu {raw['id']}: unknown division {division!r}")
        sold_in = int(raw["it"])
        if sold_in not in _TEMPERATURES:
            raise ParseError(f"menu {raw['id']} {raw['nm']!r}: unknown temperature code {sold_in}")
        items.append(
            MenuItem(
                id=int(raw["id"]),
                name=clean_text(str(raw["nm"])),
                name_en=clean_text(str(raw["en"])),
                category=categories[division],
                temperatures=_TEMPERATURES[sold_in],
            )
        )
    if not items:
        raise ParseError(f"no drink menus in menuData at {MENU_URL}")
    return items


def parse_detail(text: str, *, menu_id: int) -> Detail:
    data = json.loads(text)
    if not data.get("success", False):
        raise ParseError(f"menu {menu_id}: detail API answered {text[:300]!r}")
    return Detail(
        registered=bool(data.get("has", False)),
        capacity=str(data.get("cap") or ""),
        rows=tuple(
            NutritionRow(name=clean_text(str(row["n"])), hot=str(row["h"]), ice=str(row["i"]))
            for row in data.get("nut") or []
        ),
    )


def volume_for(capacity: str, temperature: Temperature) -> int | None:
    """Cup volume in ml for the temperature from `cap`, e.g. "ICE 650ml, HOT 500ml"."""
    wanted = "HOT" if temperature is Temperature.HOT else "ICE"
    for label, ml in _CAP.findall(capacity):
        if label.upper() == wanted:
            return int(ml)
    return None


def value_for(detail: Detail, name: str, temperature: Temperature) -> float | None:
    for row in detail.rows:
        if row.name == name:
            return optional_number(row.hot if temperature is Temperature.HOT else row.ice)
    return None


def rows_for(item: MenuItem, detail: Detail) -> list[RawServing]:
    """One serving per temperature. An unregistered menu keeps its rows with no values."""
    return [
        RawServing(
            brand_id=BRAND.id,
            drink_name=item.name,
            drink_name_en=item.name_en or None,
            category=item.category,
            temperature=temperature,
            size_label=SIZE_LABEL,
            volume_ml=volume_for(detail.capacity, temperature),
            sugar_g=value_for(detail, SUGAR, temperature) if detail.registered else None,
            caffeine_mg=value_for(detail, CAFFEINE, temperature) if detail.registered else None,
            source_url=f"{MENU_URL}?m={item.id}",
        )
        for temperature in item.temperatures
    ]


def scrape(client: httpx.Client) -> list[RawServing]:
    rows: list[RawServing] = []
    for item in parse_menu(fetch_text(client, MENU_URL)):
        detail = parse_detail(fetch_text(client, f"{DETAIL_URL}{item.id}"), menu_id=item.id)
        rows.extend(rows_for(item, detail))
    return rows
