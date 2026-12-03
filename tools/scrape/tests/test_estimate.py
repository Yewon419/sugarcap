from __future__ import annotations

import json

from sugarcap_scrape.estimate import (
    Reference,
    estimate,
    fill_estimates,
    fill_gaps,
    gap_estimate,
    references,
    words,
)
from sugarcap_scrape.models import Brand, Catalog, Drink, Serving, Temperature


def _drink(brand: str, name: str, sugar: float | None, caffeine: float | None) -> Drink:
    return Drink(
        id=f"{brand}:{name}:both",
        brand_id=brand,
        name=name,
        name_en=None,
        category="c",
        temperature=Temperature.BOTH,
        liquid_color="#000000",
        servings=(
            Serving(
                id=f"{brand}:{name}:both:기본",
                size_label="기본",
                volume_ml=None,
                sugar_g=sugar,
                caffeine_mg=caffeine,
            ),
        ),
    )


def _brand(brand_id: str) -> Brand:
    return Brand(id=brand_id, name=brand_id, serving_note="", has_size_choice=False)


def _catalog(*drinks: Drink) -> Catalog:
    ids = dict.fromkeys(drink.brand_id for drink in drinks)
    return Catalog(
        schema_version=3,
        built_at="2026-10-31T00:00:00+00:00",
        brands=tuple(_brand(brand_id) for brand_id in ids),
        drinks=drinks,
    )


def _ref(key: str, sugar: float | None, caffeine: float | None = None) -> Reference:
    return Reference(key=key, sugar_g=sugar, caffeine_mg=caffeine)


def test_words_drop_temperature_and_notes() -> None:
    assert words("아이스 바닐라 라떼 (ICE)") == ("바닐라", "라떼")
    assert words("HOT Latte") == ("latte",)


def test_same_name_wins_over_wider_matches() -> None:
    pool = [_ref("카페라떼", 10, 150), _ref("카페라떼", 12, 170), _ref("바닐라카페라떼", 30, 150)]
    assert estimate(("카페", "라떼"), pool).sugar_g == 11


def test_leading_words_are_dropped_until_enough_cups() -> None:
    pool = [_ref("밀크티", 20), _ref("흑당밀크티", 30), _ref("타로", 99)]
    assert estimate(("루이보스", "밀크티"), pool).sugar_g == 25


def test_one_cup_is_not_enough() -> None:
    assert estimate(("사하라",), [_ref("사하라", 40)]).sugar_g is None


def test_sides_fall_back_separately() -> None:
    pool = [
        _ref("얼그레이밀크티", None, 160),
        _ref("얼그레이밀크티", None, 170),
        _ref("밀크티", 20, 50),
        _ref("밀크티", 30, 50),
    ]
    guess = estimate(("얼그레이", "밀크티"), pool)
    assert (guess.sugar_g, guess.caffeine_mg) == (25, 165)


def test_decaf_cups_only_estimate_decaf() -> None:
    pool = [
        _ref("아메리카노", 0, 150),
        _ref("아메리카노", 0, 170),
        _ref("디카페인아메리카노", 0, 5),
        _ref("디카페인아메리카노", 0, 9),
    ]
    assert estimate(("아메리카노",), pool).caffeine_mg == 160
    assert estimate(("디카페인", "아메리카노"), pool).caffeine_mg == 7
    # dropping "디카페인" must not reach the regular cups
    assert estimate(("디카페인", "콜드브루", "아메리카노"), pool).caffeine_mg == 7


def test_fill_only_touches_listed_brands_and_skips_cvs() -> None:
    catalog = _catalog(
        _drink("a", "카페라떼", 10, 150),
        _drink("b", "카페라떼", 20, 170),
        _drink("cvs", "카페라떼", 90, 900),
        _drink("blue", "카페라떼", None, None),
        _drink("blue", "지브롤터", None, None),
        _drink("blue", "플로트", None, None),
    )
    likes = {"blue": {"지브롤터": "카페라떼", "플로트": None}}
    filled = fill_estimates(catalog, likes)
    cups = {(d.brand_id, d.name): d.servings[0] for d in filled.drinks}
    assert (cups["blue", "카페라떼"].sugar_g, cups["blue", "카페라떼"].caffeine_mg) == (15, 160)
    assert cups["blue", "카페라떼"].estimated is True
    assert cups["blue", "지브롤터"].sugar_g == 15
    assert (cups["blue", "플로트"].sugar_g, cups["blue", "플로트"].estimated) == (None, False)
    assert cups["a", "카페라떼"].estimated is False
    assert fill_estimates(filled, likes) == filled


def test_estimated_key_is_written_only_when_true() -> None:
    filled = fill_estimates(
        _catalog(
            _drink("a", "라떼", 10, 1), _drink("b", "라떼", 20, 1), _drink("x", "라떼", None, None)
        ),
        {"x": {}},
    )
    servings = [d["servings"][0] for d in json.loads(filled.model_dump_json())["drinks"]]
    assert ["estimated" in s for s in servings] == [False, False, True]


def _gaps(*drinks: Drink) -> Catalog:
    catalog = _catalog(*drinks)
    return fill_gaps(catalog, frozenset({"blue"}), references(catalog, frozenset({"blue"})))


def test_gap_fills_only_the_blank_side_and_names_it() -> None:
    filled = _gaps(
        _drink("a", "딸기라떼", 30, 0),
        _drink("b", "딸기라떼", 40, 0),
        _drink("c", "딸기라떼", 50, None),
        _drink("cvs", "딸기라떼", None, None),
        _drink("blue", "딸기라떼", None, None),
    )
    cups = {d.brand_id: d.servings[0] for d in filled.drinks}
    assert (cups["c"].sugar_g, cups["c"].caffeine_mg) == (50, 0)
    assert (cups["c"].estimated, cups["c"].estimated_sides) == (True, ("caffeine",))
    assert (cups["a"].estimated, cups["a"].estimated_sides) == (False, ())
    assert cups["cvs"].caffeine_mg is None
    assert cups["blue"].caffeine_mg is None
    assert _gaps(*filled.drinks) == filled


def test_gap_estimates_are_not_references_and_vanish_when_unsupported() -> None:
    filled = _gaps(
        _drink("a", "쑥라떼", 30, 0), _drink("b", "쑥라떼", 20, 0), _drink("c", "쑥라떼", 1, None)
    )
    gap = next(d for d in filled.drinks if d.brand_id == "c")
    alone = _gaps(gap, _drink("a", "쑥라떼", 30, 0))
    cup = next(d for d in alone.drinks if d.brand_id == "c").servings[0]
    assert (cup.caffeine_mg, cup.estimated, cup.estimated_sides) == (None, False, ())


def test_gap_one_word_widening_needs_agreeing_cups() -> None:
    lattes = [_ref("카페라떼", 10, 150), _ref("바닐라라떼", 30, 80), _ref("딸기라떼", 40, 0)]
    assert gap_estimate("쑥 라떼", lattes).caffeine_mg is None
    juices = [_ref("오렌지주스", 30, 0), _ref("사과주스", 25, 0), _ref("포도주스", 28, 0)]
    assert gap_estimate("멜론 주스", juices).caffeine_mg == 0


def test_gap_leaves_a_side_blank_when_its_cups_disagree() -> None:
    pool = [_ref("흑임자크림라떼", 30, 0), _ref("흑임자버터크림라떼", 32, 93)]
    assert gap_estimate("흑임자 라떼", pool).caffeine_mg is None
    assert gap_estimate("흑임자 라떼", pool).sugar_g == 31


def test_gap_caffeine_skips_references_with_a_caffeine_source_the_name_lacks() -> None:
    pool = [
        _ref("바나나카페라떼", 30, 94),
        _ref("바나나카페라떼", 30, 105),
        _ref("바나나라떼", 30, 0),
    ]
    assert gap_estimate("바나나 라떼", pool).caffeine_mg is None
    pool.append(_ref("바나나라떼", 32, 0))
    assert gap_estimate("바나나 라떼", pool).caffeine_mg == 0


def test_gap_leaves_sugar_of_no_sugar_names_blank() -> None:
    pool = [_ref("레모네이드", 60, 0), _ref("레모네이드", 62, 0), _ref("레모네이드", 58, 0)]
    assert gap_estimate("제로슈거 레모네이드", pool).sugar_g is None
    assert gap_estimate("제로슈거 레모네이드", pool).caffeine_mg == 0


def test_estimated_sides_key_is_written_only_when_set() -> None:
    filled = _gaps(
        _drink("a", "라떼", 10, 1), _drink("b", "라떼", 20, 1), _drink("c", "라떼", None, 1)
    )
    servings = [d["servings"][0] for d in json.loads(filled.model_dump_json())["drinks"]]
    assert [s.get("estimated_sides") for s in servings] == [None, None, ["sugar"]]


def test_gap_fills_a_drink_with_sizes_only_with_zero() -> None:
    small = _drink("c", "카페모카", 30, None)
    large = small.servings[0].model_copy(update={"id": "c:카페모카:both:L", "sugar_g": 40})
    sized = small.model_copy(update={"servings": (small.servings[0], large)})
    filled = _gaps(_drink("a", "카페모카", 30, 95), _drink("b", "카페모카", 32, 100), sized)
    assert [s.caffeine_mg for s in filled.drinks[2].servings] == [None, None]
    tea = _drink("c", "레몬에이드", None, None)
    two = tea.model_copy(update={"servings": (tea.servings[0], tea.servings[0])})
    filled = _gaps(_drink("a", "레몬에이드", 30, 0), _drink("b", "레몬에이드", 32, 0), two)
    assert [s.caffeine_mg for s in filled.drinks[2].servings] == [0, 0]
    assert [s.sugar_g for s in filled.drinks[2].servings] == [None, None]


def test_gap_caffeine_words_cover_english_and_chinese_names() -> None:
    pool = [_ref("dirtychailatte", 30, 120), _ref("chailatte", 30, 60), _ref("chailatte", 31, 62)]
    assert gap_estimate("Chai Latte", pool).caffeine_mg == 61
    pool = [_ref("紅茶拿鐵", 30, 120), _ref("紅茶拿鐵", 30, 130)]
    assert gap_estimate("拿鐵", pool).caffeine_mg is None
