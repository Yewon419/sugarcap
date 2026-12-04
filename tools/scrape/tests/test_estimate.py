from __future__ import annotations

import json

from sugarcap_scrape.build import whole_estimated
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


def test_words_keep_hot_chocolate_and_drop_accents() -> None:
    assert words("Classic Hot Chocolate") == ("classic", "hotchocolate")
    assert words("Classic Iced Chocolate") == ("classic", "chocolate")
    assert words("Caffè Latte") == ("caffe", "latte")
    assert words("아이스 카페 라떼") == ("카페", "라떼")


def test_gap_takes_a_widened_name_abroad_before_longer_names_at_home() -> None:
    home = [_ref("pistachiohotchocolate", 30, 14), _ref("whitehotchocolate", 30, 0)]
    abroad = [_ref("hotchocolate", 30, 15), _ref("hotchocolate", 30, 15)]
    assert gap_estimate("Classic Hot Chocolate", home, abroad).caffeine_mg == 15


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


def _gaps(*drinks: Drink, foreign: tuple[Reference, ...] = ()) -> Catalog:
    catalog = _catalog(*drinks)
    blue = frozenset({"blue"})
    return fill_gaps(catalog, blue, references(catalog, blue), foreign)


def _sized(brand: str, name: str, *cups: tuple[int | None, float | None, float | None]) -> Drink:
    drink = _drink(brand, name, None, None)
    servings = tuple(
        drink.servings[0].model_copy(
            update={
                "id": f"{drink.id}:{index}",
                "volume_ml": ml,
                "sugar_g": sugar,
                "caffeine_mg": caffeine,
            }
        )
        for index, (ml, sugar, caffeine) in enumerate(cups)
    )
    return drink.model_copy(update={"servings": servings})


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
        _drink("a", "말차라떼", 30, 60),
        _drink("b", "말차라떼", 20, 70),
        _drink("c", "말차라떼", 1, None),
    )
    gap = next(d for d in filled.drinks if d.brand_id == "c")
    assert gap.servings[0].caffeine_mg == 65
    alone = _gaps(gap, _drink("a", "말차라떼", 30, 60))
    cup = next(d for d in alone.drinks if d.brand_id == "c").servings[0]
    assert (cup.caffeine_mg, cup.estimated, cup.estimated_sides) == (None, False, ())


def test_gap_takes_the_median_even_when_cups_disagree() -> None:
    pool = [_ref("슈크림라떼", 30, 0), _ref("슈크림라떼", 32, 93)]
    assert gap_estimate("슈크림 라떼", pool, []).caffeine_mg == 46.5


def test_gap_widening_keeps_the_kind_and_the_ending() -> None:
    pool = [_ref("카페라떼", 10, 150), _ref("카페라떼", 12, 170), _ref("카페라떼쉐이크", 50, 10)]
    assert gap_estimate("헤이즐넛 카페 라떼", pool, []).caffeine_mg == 160
    americanos = [_ref("americano", 0, 150), _ref("americano", 0, 170), _ref("withmilk", 9, 0)]
    assert gap_estimate("Americano with milk", americanos, []).caffeine_mg == 160


def test_gap_prefers_cups_named_just_the_kind() -> None:
    pool = [
        _ref("espresso", 0, 75),
        _ref("espresso", 0, 75),
        _ref("icedshakenespresso", 10, 255),
        _ref("brownsugarshakenespresso", 12, 255),
    ]
    assert gap_estimate("Ristretto Espresso", pool, []).caffeine_mg == 75


def test_gap_does_not_widen_caffeine_on_an_unsure_kind() -> None:
    pool = [_ref("카페라떼", 10, 150), _ref("카페라떼", 12, 170), _ref("딸기라떼", 40, 0)]
    guess = gap_estimate("토피넛 라떼", pool, [])
    assert (guess.sugar_g, guess.caffeine_mg) == (12, None)
    assert gap_estimate("토피넛 카페 라떼", pool, []).caffeine_mg == 160


def test_gap_name_rules_fix_caffeine_free_drinks_and_plain_tea() -> None:
    for name in ("캐모마일 티", "Peppermint Tea"):
        guess = gap_estimate(name, [], [])
        assert (guess.sugar_g, guess.caffeine_mg) == (0, 0)
    assert gap_estimate("율무 라떼", [], []).caffeine_mg == 0
    assert gap_estimate("Iced Peach Tea", [], []).sugar_g is None
    assert gap_estimate("유자차", [], []).sugar_g is None
    assert gap_estimate("바나나 카페라떼", [], []).caffeine_mg is None


def test_gap_caffeine_skips_references_with_a_caffeine_source_the_name_lacks() -> None:
    pool = [
        _ref("멜론카페라떼", 30, 94),
        _ref("멜론카페라떼", 30, 105),
        _ref("멜론라떼", 30, 0),
    ]
    assert gap_estimate("멜론 라떼", pool, []).caffeine_mg is None
    pool.append(_ref("멜론라떼", 32, 0))
    assert gap_estimate("멜론 라떼", pool, []).caffeine_mg == 0


def test_gap_leaves_sugar_of_no_sugar_names_blank() -> None:
    pool = [_ref("레모네이드", 60, 0), _ref("레모네이드", 62, 0), _ref("레모네이드", 58, 0)]
    assert gap_estimate("제로슈거 레모네이드", pool, []).sugar_g is None
    assert gap_estimate("제로슈거 레모네이드", pool, []).caffeine_mg == 0


def test_estimated_sides_key_is_written_only_when_set() -> None:
    filled = _gaps(
        _drink("a", "라떼", 10, 1), _drink("b", "라떼", 20, 1), _drink("c", "라떼", None, 1)
    )
    servings = [d["servings"][0] for d in json.loads(filled.model_dump_json())["drinks"]]
    assert [s.get("estimated_sides") for s in servings] == [None, None, ["sugar"]]


def _caffeine_of(drinks: Catalog, brand: str) -> list[float | None]:
    drink = next(d for d in drinks.drinks if d.brand_id == brand)
    return [s.caffeine_mg for s in drink.servings]


def test_gap_sizes_scale_by_ml_inside_the_cups_ml() -> None:
    refs = (_sized("a", "카페모카", (300, 30, 90)), _sized("b", "카페모카", (400, 32, 120)))
    filled = _gaps(
        *refs, _sized("c", "카페모카", (300, 30, None), (400, 40, None), (500, 50, None))
    )
    assert _caffeine_of(filled, "c") == [90, 120, 105]


def test_gap_size_follows_its_own_published_sizes_first() -> None:
    refs = (_sized("a", "카페모카", (300, 10, 90)), _sized("b", "카페모카", (400, 12, 120)))
    mocha = _sized(
        "c", "카페모카", (None, 28, 75), (354, 43, 75), (473, 58, 150), (591, None, None)
    )
    filled = _gaps(*refs, mocha)
    venti = next(d for d in filled.drinks if d.brand_id == "c").servings[3]
    assert (venti.sugar_g, venti.caffeine_mg) == (72.1, 156.3)
    assert venti.estimated_sides == ("sugar", "caffeine")


def test_gap_sizes_without_ml_scale_by_sugar_up_to_the_largest_cup() -> None:
    refs = (
        _labeled(_sized("a", "카페모카", (None, 30, 100), (None, 50, 160)), "기본", "Large"),
        _labeled(_sized("b", "카페모카", (None, 30, 120), (None, 50, 180)), "기본", "Large"),
    )
    target = _sized("c", "카페모카", (None, 20, None), (None, 30, None), (None, 40, None))
    filled = _gaps(*refs, _labeled(target, "Small", "Medium", "Venti"))
    assert _caffeine_of(filled, "c") == [110, 165, 170]
    filled = _gaps(*refs, _sized("c", "카페모카", (None, None, None), (None, None, None)))
    assert _caffeine_of(filled, "c") == [110, 110]


def test_gap_falls_back_to_foreign_cups_after_its_own() -> None:
    foreign = (_ref("flatwhite", 1, 130), _ref("flatwhite", 1, 150))
    filled = _gaps(_drink("c", "Flat White", 1, None), foreign=foreign)
    assert _caffeine_of(filled, "c") == [140]
    own = (_drink("a", "Flat White", 1, 100), _drink("b", "Flat White", 1, 100))
    filled = _gaps(*own, _drink("c", "Flat White", 1, None), foreign=foreign)
    assert _caffeine_of(filled, "c") == [100]


def test_gap_caffeine_words_cover_english_and_chinese_names() -> None:
    pool = [_ref("dirtychailatte", 30, 120), _ref("chailatte", 30, 60), _ref("chailatte", 31, 62)]
    assert gap_estimate("Chai Latte", pool, []).caffeine_mg == 61
    pool = [_ref("紅茶拿鐵", 30, 120), _ref("紅茶拿鐵", 30, 130)]
    assert gap_estimate("拿鐵", pool, []).caffeine_mg is None


def _labeled(drink: Drink, *labels: str) -> Drink:
    servings = tuple(
        serving.model_copy(update={"size_label": label})
        for serving, label in zip(drink.servings, labels, strict=True)
    )
    return drink.model_copy(update={"servings": servings})


def test_references_take_the_smallest_cup_never_kids() -> None:
    cups = ((None, 62, 190), (None, 54, 95), (None, 39, 95), (None, 10, 0))
    large_first = _labeled(_sized("a", "Mocha", *cups), "Large", "Medium", "Small", "Kids")
    unknown = _labeled(_sized("b", "Mocha", *cups[:2]), "Standard", "Venti")
    refs = references(_catalog(large_first, unknown), frozenset())
    assert [(ref.sugar_g, ref.caffeine_mg, ref.sizes) for ref in refs] == [
        (39, 95, (("large", 190), ("medium", 95), ("small", 95), ("kids", 0))),
        (62, 190, (("standard", 190), ("venti", 95))),
    ]


def test_gap_same_name_abroad_beats_wider_names_at_home() -> None:
    home = (_ref("vanillashakenespresso", 10, 170), _ref("hazelnutshakenespresso", 10, 170))
    abroad = (_ref("espresso", 0, 75), _ref("espresso", 0, 75))
    for name in ("Espresso", "Espresso Affogato"):
        assert gap_estimate(name, home, abroad).caffeine_mg == 75


def test_gap_shot_sizes_scale_by_shots() -> None:
    refs = (_drink("a", "Espresso", 0, 75), _drink("b", "Espresso", 0, 75))
    shots = _sized("c", "Espresso", (30, 0, None), (60, 0, None), (None, 0, None))
    filled = _gaps(*refs, _labeled(shots, "Single", "Double", "Triple"))
    assert _caffeine_of(filled, "c") == [75, 150, 225]


def test_gap_iced_capp_is_its_own_kind() -> None:
    pool = [_ref("hotchocolate", 30, 15), _ref("hotchocolate", 30, 15)]
    assert gap_estimate("Hazelnut & White Chocolate Iced Capp®", pool, []).caffeine_mg is None


def test_gap_sugar_scaling_stops_at_the_reference_drinks_largest_cup() -> None:
    refs = tuple(
        _labeled(_sized(b, "Mocha", (None, 39, 95), (None, 62, 190)), "Small", "Large")
        for b in "ab"
    )
    sizes = _sized("c", "Mocha", (None, 43, None), (None, 53, None), (None, 66, None))
    assert _caffeine_of(_gaps(*refs, sizes), "c") == [95, 117.1, 145.8]


def test_gap_size_without_ml_follows_the_same_size_of_the_reference_drinks() -> None:
    labels = ("Short", "Tall", "Grande", "Venti")
    refs = (
        _labeled(_sized("a", "Flat White", *((None, 7, c) for c in (125, 125, 190, 250))), *labels),
        _labeled(_sized("b", "Flat White", *((None, 8, c) for c in (130, 130, 195, 195))), *labels),
        _labeled(_sized("d", "Flat White", *((None, 8, c) for c in (130, 130, 195, 195))), *labels),
    )
    cups = ((None, 9.1, None), (None, 12.5, None), (None, 18.2, None), (None, 21.6, None))
    zarraffas = _labeled(_sized("c", "Flat White", *cups), "Short", "Tall", "Grande", "Masai")
    assert _caffeine_of(_gaps(*refs, zarraffas), "c") == [130, 130, 195, 195]


def test_whole_estimated_names_only_brands_valued_as_a_whole() -> None:
    filled = fill_estimates(
        _catalog(
            _drink("a", "라떼", 10, 1), _drink("b", "라떼", 20, 1), _drink("x", "라떼", None, None)
        ),
        {"x": {}},
    )
    gaps = _gaps(*filled.drinks, _drink("c", "라떼", None, 1))
    assert whole_estimated(gaps) == frozenset({"x"})
