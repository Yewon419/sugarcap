from __future__ import annotations

import httpx
import pytest

from sugarcap_scrape.brands.pascucci import (
    BRAND,
    classify_temperature,
    clean_name,
    is_not_a_drink,
    parse_detail,
    parse_list,
    scrape,
)
from sugarcap_scrape.models import Temperature
from sugarcap_scrape.parse import ParseError

URL = "https://www.pascucci.co.kr/product/productList.asp?typeCode=00100030&productSeq=3593"


def _branch(values: list[tuple[str, str]]) -> str:
    return "".join(
        f'nutriHtml += "\t<li>"\n + "\t\t<p>{v}</p>"\n + "\t\t<span>{label}</span>"\n'
        f' + "\t</li>";\n'
        for v, label in values
    )


def _script(branches: dict[str, list[tuple[str, str]]], fallback: list[tuple[str, str]]) -> str:
    parts = [f'if($(this).val() == "{k}"){{\n{_branch(v)}}}else ' for k, v in branches.items()]
    return (
        '<script>$(function(){ $("#sizeGubun").on("change", function(){ var nutriHtml = "";\n'
        + "".join(parts)
        + f"{{\n{_branch(fallback)}}}\n"
        + '$(".nutri").html(nutriHtml); }); });</script>'
    )


EMPTY = [("-", "총 내용량"), ("-", "당"), ("-", "나트륨")]
REGULAR = [
    ("400<small>g</small>", "총 내용량"),
    ("30<small>g</small>", "당"),
    ("150<small>mg</small>", "나트륨"),
    ("138<small>mg</small>", "카페인"),
]
LARGE = [
    ("540<small>g</small>", "총 내용량"),
    ("37<small>g</small>", "당"),
    ("276<small>mg</small>", "카페인"),
]
SELECT = (
    '<select name="sizeGubun" id="sizeGubun" class="select">'
    '<option value="REGULAR">Regular <!-- (385ml) --></option>'
    '<option value="LARGE">Large <!-- (473ml) --></option></select>'
)


def _parse(html: str) -> list[tuple[str, float | None, float | None]]:
    rows = parse_detail(
        html,
        name="피넛 젤라또 카페라떼",
        name_en="Peanut Gelato Caffe Latte",
        category="커피(ICED)",
        temperature=Temperature.ICED,
        url=URL,
    )
    return [(r.size_label, r.sugar_g, r.caffeine_mg) for r in rows]


def test_brand_contract() -> None:
    assert BRAND.id == "pascucci"
    assert BRAND.has_size_choice is True


def test_sizes_read_from_script_branches() -> None:
    html = SELECT + _script({"LARGE": LARGE, "REGULAR": REGULAR, "EXTRA": EMPTY}, EMPTY)
    assert _parse(html) == [("Regular", 30.0, 138.0), ("Large", 37.0, 276.0)]


def test_one_size_drink_reads_else_branch() -> None:
    html = _script({"LARGE": EMPTY, "REGULAR": EMPTY}, REGULAR)
    assert _parse(html) == [("기본", 30.0, 138.0)]


def test_dash_and_missing_caffeine_are_unpublished() -> None:
    html = SELECT + _script({"REGULAR": [("-", "당")], "LARGE": [("12<small>g</small>", "당")]}, [])
    assert _parse(html) == [("Regular", None, None), ("Large", 12.0, None)]


def test_offered_size_without_branch_fails() -> None:
    with pytest.raises(ParseError):
        _parse(SELECT + _script({"REGULAR": REGULAR}, EMPTY))


@pytest.mark.parametrize(
    ("raw", "category", "name", "temperature"),
    [
        ("카푸치노<br />(HOT ONLY)", "커피(HOT)", "카푸치노", Temperature.HOT),
        (
            "아이스 카라멜 라떼 <br />마끼아또",
            "커피(ICED)",
            "아이스 카라멜 라떼 마끼아또",
            Temperature.ICED,
        ),
        ("아메리카노", "커피(HOT)", "아메리카노", Temperature.HOT),
        ("피넛 젤라또 카페라떼", "커피(ICED)", "피넛 젤라또 카페라떼", Temperature.ICED),
        ("딸기 그라니따", "그라니따", "딸기 그라니따", Temperature.ICED),
        ("복숭아 아이스티", "기타음료", "복숭아 아이스티", Temperature.ICED),
        ("아이스 오미자 ", "기타음료", "아이스 오미자", Temperature.ICED),
        ("얼그레이", "티", "얼그레이", Temperature.BOTH),
    ],
)
def test_name_and_temperature(raw: str, category: str, name: str, temperature: Temperature) -> None:
    assert clean_name(raw) == name
    assert classify_temperature(raw, category) is temperature


def test_concentrate_is_not_a_drink() -> None:
    assert is_not_a_drink("콜드브루 원액")
    assert not is_not_a_drink("콜드브루 아메리카노")


def test_parse_list() -> None:
    html = (
        '<a href="#none" class="product" data-productseq="3682"><figure><figcaption>'
        '<h2>아이스 K오곡 <br>미숫가루 라떼</h2><p class="titleEng">Iced K-Grain Latte</p>'
        "</figcaption></figure></a>"
    )
    assert parse_list(html) == [("3682", "아이스 K오곡 <br/>미숫가루 라떼", "Iced K-Grain Latte")]


@pytest.mark.live
def test_scrape_live(client: httpx.Client) -> None:
    rows = scrape(client)
    assert len(rows) >= 100
    assert {r.brand_id for r in rows} == {BRAND.id}
    keys = [(r.drink_name, r.temperature, r.size_label) for r in rows]
    assert len(keys) == len(set(keys))
    assert len({(r.drink_name, r.temperature) for r in rows}) >= 70
    assert sum(r.sugar_g is not None for r in rows) >= len(rows) * 0.9
    assert {"커피(HOT)", "커피(ICED)", "그라니따", "티"} <= {r.category for r in rows}
    americano = [r for r in rows if r.drink_name == "아메리카노"]
    assert americano
    assert all(r.temperature is Temperature.HOT for r in americano)
    assert all(r.caffeine_mg is not None and r.caffeine_mg > 50 for r in americano)
