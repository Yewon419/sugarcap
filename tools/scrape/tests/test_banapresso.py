from __future__ import annotations

import json

import httpx
import pytest

from sugarcap_scrape.brands.banapresso import (
    BRAND,
    parse_detail,
    parse_menu,
    rows_for,
    scrape,
    volume_for,
)
from sugarcap_scrape.models import Temperature
from sugarcap_scrape.parse import ParseError


def _menu_page(items: list[dict[str, object]]) -> str:
    data = {
        "cats": [
            {"dv": "COFFEE", "ko": "커피"},
            {"dv": "TEA & ADE", "ko": "티·에이드"},
            {"dv": "DESSERT", "ko": "디저트"},
        ],
        "items": items,
    }
    return f'<html><script type="application/json" id="menuData">{json.dumps(data)}</script></html>'


def _item(menu_id: int, name: str, division: str, sold_in: int) -> dict[str, object]:
    return {"id": menu_id, "nm": name, "en": f"en {name}", "dv": division, "it": sold_in}


def _detail(*, has: bool, cap: str, nut: list[tuple[str, str, str]]) -> str:
    rows = [{"n": n, "h": h, "i": i, "u": "g"} for n, h, i in nut]
    return json.dumps({"success": True, "has": has, "cap": cap, "nut": rows})


def test_brand_contract() -> None:
    assert BRAND.id == "banapresso"
    assert BRAND.has_size_choice is False


def test_parse_menu_skips_non_drinks_and_maps_temperature() -> None:
    items = parse_menu(
        _menu_page(
            [
                _item(5, "아메리카노", "COFFEE", 3),
                _item(51, "에스프레소", "COFFEE", 1),
                _item(23, "레몬에이드", "TEA & ADE", 2),
                _item(306, "소금빵", "DESSERT", 0),
            ]
        )
    )
    assert [(i.id, i.category, i.temperatures) for i in items] == [
        (5, "커피", (Temperature.HOT, Temperature.ICED)),
        (51, "커피", (Temperature.HOT,)),
        (23, "티·에이드", (Temperature.ICED,)),
    ]


def test_parse_menu_rejects_unknown_temperature() -> None:
    with pytest.raises(ParseError):
        parse_menu(_menu_page([_item(9, "카페라떼", "COFFEE", 0)]))


def test_volume_for_reads_temperature_cup() -> None:
    assert volume_for("ICE 650ml, HOT 500ml", Temperature.HOT) == 500
    assert volume_for("ICE 650ml, HOT 500ml", Temperature.ICED) == 650
    assert volume_for("HOT 60ml", Temperature.ICED) is None
    assert volume_for("", Temperature.HOT) is None


def test_single_temperature_reads_only_its_column() -> None:
    """ICE-only menus fill the HOT column too, with a different number the site never shows."""
    [item] = parse_menu(_menu_page([_item(23, "레몬에이드", "TEA & ADE", 2)]))
    detail = parse_detail(
        _detail(has=True, cap="ICE 591ml", nut=[("당류", "23.82", "32.78")]), menu_id=23
    )
    [row] = rows_for(item, detail)
    assert row.temperature is Temperature.ICED
    assert row.sugar_g == 32.78
    assert row.caffeine_mg is None
    assert row.volume_ml == 591
    assert row.size_label == "기본"
    assert row.drink_name_en == "en 레몬에이드"


def test_both_temperatures_give_two_rows() -> None:
    [item] = parse_menu(_menu_page([_item(5, "아메리카노", "COFFEE", 3)]))
    detail = parse_detail(
        _detail(
            has=True,
            cap="ICE 650ml, HOT 500ml",
            nut=[("당류", "0", "0"), ("카페인", "203.4", "203.4")],
        ),
        menu_id=5,
    )
    rows = rows_for(item, detail)
    assert [(r.temperature, r.volume_ml, r.sugar_g, r.caffeine_mg) for r in rows] == [
        (Temperature.HOT, 500, 0.0, 203.4),
        (Temperature.ICED, 650, 0.0, 203.4),
    ]


def test_unregistered_menu_keeps_rows_without_values() -> None:
    [item] = parse_menu(_menu_page([_item(1183, "꿀생강차", "TEA & ADE", 3)]))
    detail = parse_detail(_detail(has=False, cap="", nut=[]), menu_id=1183)
    rows = rows_for(item, detail)
    assert len(rows) == 2
    assert all(r.sugar_g is None and r.caffeine_mg is None for r in rows)


def test_parse_detail_rejects_failed_answer() -> None:
    with pytest.raises(ParseError):
        parse_detail(json.dumps({"success": False}), menu_id=1)


@pytest.mark.live
def test_scrape_live(client: httpx.Client) -> None:
    rows = scrape(client)
    assert len(rows) >= 250
    assert {r.brand_id for r in rows} == {BRAND.id}
    keys = [(r.drink_name, r.temperature) for r in rows]
    assert len(keys) == len(set(keys))
    assert sum(r.sugar_g is not None for r in rows) >= len(rows) * 0.9
    assert sum(r.volume_ml is not None for r in rows) >= len(rows) * 0.8
    assert {"커피", "디카페인", "라떼", "티·에이드"} <= {r.category for r in rows}
    americano = [r for r in rows if r.drink_name == "아메리카노"]
    assert {r.temperature for r in americano} == {Temperature.HOT, Temperature.ICED}
    assert all(r.caffeine_mg is not None and r.caffeine_mg > 50 for r in americano)
