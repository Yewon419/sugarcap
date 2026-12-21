from __future__ import annotations

import json
from pathlib import Path

import pytest

from sugarcap_scrape import retag
from sugarcap_scrape.brands import registry
from sugarcap_scrape.ids import serving_id_parts
from sugarcap_scrape.models import (
    Brand,
    CaffeineSource,
    Catalog,
    Component,
    Drink,
    DrinkTaxonomy,
    DrinkType,
    Flavor,
    Serving,
    Sweetness,
    Temperature,
)
from sugarcap_scrape.taxonomy import (
    TYPE_FAMILY,
    apply_taxonomy,
    classify,
    link_pairs,
    load_overrides,
    untagged,
)
from sugarcap_scrape.validate import validate

DATA = Path(__file__).resolve().parents[3] / "data"
CATALOG = DATA / "catalog.json"
OVERRIDES = DATA / "taxonomy_overrides.json"
CAFE_BRANDS = frozenset(brand_id for brand_id in registry() if brand_id != "cvs")
BRAND = Brand(id="mega", name="메가MGC커피", serving_note="", has_size_choice=False)


def _drink(
    name: str,
    *,
    category: str = "음료",
    caffeine: float | None = None,
    temperature: Temperature = Temperature.ICED,
    brand_id: str = BRAND.id,
    sugar: float | None = 10.0,
    volume: int | None = None,
) -> Drink:
    drink_id = f"{brand_id}:{name}:{temperature.value}"
    return Drink(
        id=drink_id,
        brand_id=brand_id,
        name=name,
        name_en=None,
        category=category,
        temperature=temperature,
        liquid_color="#C49A6C",
        servings=(
            Serving(
                id=serving_id_parts(drink_id, "기본"),
                size_label="기본",
                volume_ml=volume,
                sugar_g=sugar,
                caffeine_mg=caffeine,
            ),
        ),
    )


def _catalog(*drinks: Drink) -> Catalog:
    brands = {drink.brand_id for drink in drinks}
    return Catalog(
        schema_version=3,
        built_at="2026-12-17T00:00:00+00:00",
        brands=tuple(
            Brand(id=brand_id, name=brand_id, serving_note="", has_size_choice=False)
            for brand_id in sorted(brands)
        ),
        drinks=drinks,
    )


def _tags(drink: Drink) -> DrinkTaxonomy:
    tags = classify(drink)
    assert tags is not None, drink.name
    return tags


@pytest.mark.parametrize(
    ("name", "category", "caffeine", "expected"),
    [
        # The cup's form decides before what it is made of.
        ("모카 프라푸치노", "프라푸치노", 95.0, "coffee_frappe"),
        ("딸기 요거트 스무디", "스무디", None, "yogurt_smoothie"),
        ("말차 프라페", "프라페", 60.0, "non_coffee_frappe"),
        ("후레쉬 망고 아이스 블렌디드", "아이스 블렌디드 (Non-Coffee)", None, "non_coffee_frappe"),
        ("산딸기연유블라스트", "음료", None, "non_coffee_frappe"),
        # Iced tea with a shot or a syrup, written short.
        ("아샷추", "음료", 74.0, "iced_tea"),
        ("아.샷.추", "음료", 74.0, "iced_tea"),
        ("빽사이즈 아망추", "음료", 20.0, "iced_tea"),
        # 티 before 라떼 only when it is the word 티: 너티 is toffee nut.
        ("너티 멜로우 콜드브루 라떼", "커피", 150.0, "cold_brew_latte"),
        ("얼그레이 티 라떼", "티", 30.0, "tea_latte"),
        ("말차 라떼", "티", 60.0, "matcha_latte"),
        # Coffee lattes: one flavoured type, plain stays plain.
        ("바닐라 라떼", "커피", 150.0, "flavored_latte"),
        ("토피넛 라떼", "커피", 150.0, "flavored_latte"),
        ("카페 라떼", "커피", 150.0, "cafe_latte"),
        ("카페오트", "Latte", 150.0, "cafe_latte"),
        # Without coffee a latte is named by what is in it.
        ("딸기 연유 라떼", "음료", None, "fruit_latte"),
        ("연유 라떼", "커피", 150.0, "sweet_milk_latte"),
        ("고구마라떼", "음료", None, "grain_latte"),
        ("쌍화라떼", "음료", None, "grain_latte"),
        ("쑥 라떼", "음료", None, "grain_latte"),
        ("리얼초코 라떼", "음료", 10.0, "chocolate"),
        # 쇼콜라 is not cola, 생수박 is not water, 몬스터 아메리카노 is a cup size.
        ("카페 아다지오 딥쇼콜라라떼", "라떼류", 10.0, "chocolate"),
        ("생수박 과일 화채", "음료", None, "traditional"),
        ("몬스터 아메리카노", "커피", 300.0, "americano"),
        ("청포도 레드불 부스트", "신메뉴", 80.0, "energy_mix"),
        # Spellings of the same drink.
        ("아이스 디카페인카라멜 마키아토", "Decaf", 10.0, "caramel_macchiato"),
        ("캬라멜마끼아또", "커피", 150.0, "caramel_macchiato"),
        ("헛개리카노", "커피", 200.0, "americano"),
        ("룽고", "Coffee", 150.0, "espresso"),
        ("레모네이드", "음료", None, "ade"),
        ("유자 V 피지오", "스타벅스 피지오", None, "refresher"),
        ("ABC 클렌즈 190ML", "스타벅스 주스(병음료)", None, "bottled_juice"),
        ("따유자", "에이드/TEA", None, "fruit_tea"),
        ("캐모마일", "티", 0.0, "hot_tea"),
        # Published caffeine 0 means no coffee in the cup, whatever the category says.
        ("달고나 라떼", "커피", 0.0, "steamed_milk"),
        ("꿀밤라떼", "커피", 0.0, "grain_latte"),
        ("밤 크림 라떼", "음료", 1.0, "steamed_milk"),
        ("토피넛라떼", "음료", 49.3, "flavored_latte"),
        # 블랙 alone is black coffee, 딜라이트 is a menu name.
        ("블랙 치즈폼 라떼", "커피", 150.0, "cafe_latte"),
        ("크리미 콜드브루", "콜드브루", 150.0, "cold_brew_latte"),
        ("바닐라크림 콜드브루", "콜드브루", 150.0, "cream_coffee"),
        # Fruit tea is a fruit preserve tea; fruit-flavoured leaf tea stays leaf tea.
        ("청귤생강차", "티", 0.0, "fruit_tea"),
        ("뱅쇼", "티", 0.0, "fruit_tea"),
        ("피치 블랙티", "티", 30.0, "iced_tea"),
        ("저당 꿀배 XO야쿠르트", "에이드&주스", None, "fermented"),
        # A category that names one kind of drink, when the name says nothing.
        ("싱글 오리진", "푸어 오버", 150.0, "brewed"),
    ],
)
def test_type(name: str, category: str, caffeine: float | None, expected: DrinkType) -> None:
    tags = _tags(_drink(name, category=category, caffeine=caffeine))
    assert tags.type == expected
    assert tags.family == TYPE_FAMILY[expected]


def test_a_name_no_rule_knows_stays_untagged() -> None:
    assert classify(_drink("사하라", category="과일주스/생과일")) is None


@pytest.mark.parametrize(
    ("name", "expected"),
    [
        ("자몽 허니 블랙티", ("grapefruit", "honey")),
        ("청포도에이드", ("grape",)),
        ("그레이프프루트 에이드", ("grapefruit",)),
        ("브라운슈가 밀크티", ("brown_sugar",)),
        ("카페모카", ("chocolate",)),
    ],
)
def test_flavors(name: str, expected: tuple[Flavor, ...]) -> None:
    assert _tags(_drink(name, caffeine=100.0)).flavors == expected


@pytest.mark.parametrize(
    ("name", "category", "caffeine", "source", "components"),
    [
        ("아샷추", "음료", 74.0, "coffee_and_tea", ("espresso", "tea_base")),
        ("고흥 유자차", "티", 0.0, "none", ("fruit_base",)),
        ("자스민티", "티", 75.0, "tea", ("tea_base",)),
        ("디카페인 바닐라라떼", "디카페인", 10.0, "decaf", ("espresso", "milk", "syrup_or_sauce")),
        (
            "바닐라빈 오트 콜드브루",
            "커피",
            150.0,
            "coffee",
            ("coffee_base", "plant_milk", "syrup_or_sauce"),
        ),
        ("흑당 버블티", "밀크티", 50.0, "tea", ("tea_base", "milk", "syrup_or_sauce", "pearl")),
        ("레드불 에이드", "음료", 80.0, "energy", ("carbonated", "energy_base")),
        ("에스프레소 쉐이크", "쉐이크", 202.0, "coffee", ("espresso", "milk", "ice_blended")),
        ("디카페인 아샷추", "음료", 40.0, "tea", ("espresso", "tea_base")),
        ("저당 블랙 오리지널 티", "티", 106.0, "tea", ("tea_base",)),
        ("블랙퍼스트", "티", 28.0, "tea", ("tea_base",)),
    ],
)
def test_components_and_caffeine_source(
    name: str,
    category: str,
    caffeine: float,
    source: CaffeineSource,
    components: tuple[Component, ...],
) -> None:
    tags = _tags(_drink(name, category=category, caffeine=caffeine))
    assert tags.caffeine_source == source
    assert tags.components == components


@pytest.mark.parametrize(
    ("name", "sugar", "volume", "expected"),
    [
        ("제로 복숭아 아이스티", 0.0, None, "zero"),
        ("알룰로스 바닐라 라떼", 9.0, None, "zero"),
        ("저당 우롱 밀크티", 8.0, None, "less_sugar"),
        ("콜드브루 딜라이트", 23.0, None, "regular"),
        ("아메리카노", 0.0, None, "unsweetened"),
        ("아메리카노", None, None, "unsweetened"),
        ("바닐라 아메리카노", 10.0, None, "regular"),
        ("캐모마일", 0.0, None, "unsweetened"),
        # Nothing added to the milk: its sugar is lactose, up to 5.5 g per 100 ml.
        ("카페 라떼", 15.0, 355, "unsweetened"),
        ("카페 라떼", 30.0, 355, "regular"),
        ("카페 라떼", 32.0, None, "regular"),
        ("아이스크림카페라떼", 26.0, 660, "regular"),
        ("생크림 카페라떼", 30.5, 660, "regular"),
        ("우유", 10.0, 200, "unsweetened"),
        # A plain-looking name with sugar published above 5 g had something sweet in it.
        ("제주 비자림 콜드브루", 20.0, None, "regular"),
    ],
)
def test_sweetness(name: str, sugar: float | None, volume: int | None, expected: Sweetness) -> None:
    drink = _drink(name, category="커피", caffeine=100.0, sugar=sugar, volume=volume)
    assert _tags(drink).sweetness == expected


def test_decaf_pairs_ignore_temperature_words_and_spacing() -> None:
    regular = _drink("아이스 카라멜 마키아토", caffeine=150.0)
    decaf = _drink("아이스 디카페인카라멜 마키아토", caffeine=10.0)
    hot = _drink("카라멜 마키아토", caffeine=150.0, temperature=Temperature.HOT)
    links = link_pairs([regular, decaf, hot])
    assert links == {decaf.id: (regular.id, None)}


def test_a_both_temperature_regular_drink_pairs_with_an_iced_decaf() -> None:
    regular = _drink("카페라떼", caffeine=150.0, temperature=Temperature.BOTH)
    decaf = _drink("디카페인 카페라떼", caffeine=10.0)
    assert link_pairs([regular, decaf]) == {decaf.id: (regular.id, None)}


def test_ice_cream_is_not_a_temperature_word() -> None:
    latte = _drink("카페라떼", caffeine=150.0)
    decaf = _drink("디카페인 아이스크림 카페라떼", caffeine=10.0)
    assert link_pairs([latte, decaf]) == {}


def test_pairs_stay_inside_a_brand() -> None:
    other = _drink("복숭아 아이스티", brand_id="paik")
    zero = _drink("제로 복숭아 아이스티")
    assert link_pairs([other, zero]) == {}


def test_overrides_win_and_other_brands_are_left_alone() -> None:
    cafe = _drink("사하라", category="과일주스/생과일")
    stranger = _drink("바닐라 라떼", caffeine=150.0, brand_id="cvs")
    reviewed = DrinkTaxonomy(
        family="juice", type="fresh_juice", caffeine_source="none", sweetness="regular"
    )
    tagged = apply_taxonomy(_catalog(cafe, stranger), frozenset({BRAND.id}), {cafe.id: reviewed})
    assert tagged.drinks[0].taxonomy == reviewed
    assert tagged.drinks[1] == stranger


def test_untagged_drinks_keep_their_json() -> None:
    drink = _drink("사하라")
    assert "taxonomy" not in json.loads(drink.model_dump_json())
    tags = DrinkTaxonomy(
        family="coffee", type="americano", caffeine_source="coffee", sweetness="regular"
    )
    written = json.loads(drink.model_copy(update={"taxonomy": tags}).model_dump_json())
    assert written["taxonomy"] == {
        "family": "coffee",
        "type": "americano",
        "caffeine_source": "coffee",
        "sweetness": "regular",
    }


def test_validate_reports_broken_tags() -> None:
    drink = _drink("아메리카노", caffeine=150.0)
    wrong_family = DrinkTaxonomy(
        family="tea", type="americano", caffeine_source="coffee", sweetness="unsweetened"
    )
    dangling = DrinkTaxonomy(
        family="coffee",
        type="americano",
        caffeine_source="decaf",
        sweetness="unsweetened",
        decaf_of="mega:없는메뉴:iced",
    )
    foreign = dangling.model_copy(update={"decaf_of": "paik:아메리카노:iced"})
    stranger = _drink("아메리카노", caffeine=150.0, brand_id="paik")
    problems = [
        problem
        for tags in (wrong_family, dangling, foreign)
        for problem in validate(_catalog(drink.model_copy(update={"taxonomy": tags}), stranger))
        if problem.startswith(f"drink {drink.id}")
    ]
    assert problems == [
        f"drink {drink.id}: type americano is not in family tea",
        f"drink {drink.id}: decaf_of mega:없는메뉴:iced is not in the catalog",
        f"drink {drink.id}: decaf_of paik:아메리카노:iced is another brand",
    ]


@pytest.fixture(scope="module")
def tagged_catalog() -> Catalog:
    catalog = Catalog.model_validate(json.loads(CATALOG.read_text(encoding="utf-8")))
    return apply_taxonomy(catalog, CAFE_BRANDS, load_overrides(OVERRIDES))


def test_the_committed_overrides_name_real_drinks(tagged_catalog: Catalog) -> None:
    ids = {drink.id for drink in tagged_catalog.drinks}
    assert set(load_overrides(OVERRIDES)) <= ids


def test_most_cafe_drinks_are_tagged(tagged_catalog: Catalog) -> None:
    scope = [drink for drink in tagged_catalog.drinks if drink.brand_id in CAFE_BRANDS]
    missing = untagged(tagged_catalog, CAFE_BRANDS)
    # 2026-12-17: 2,044 of 2,091 (97.8%).
    assert len(missing) / len(scope) < 0.05, [drink.id for drink in missing]


def test_decaf_drinks_find_their_regular_cup(tagged_catalog: Catalog) -> None:
    linked = [
        drink
        for drink in tagged_catalog.drinks
        if drink.taxonomy is not None and drink.taxonomy.decaf_of is not None
    ]
    # 2026-12-17: 175.
    assert len(linked) >= 150


def test_the_tagged_catalog_is_valid_and_convenience_stores_are_untouched(
    tagged_catalog: Catalog,
) -> None:
    assert validate(tagged_catalog) == []
    assert all(drink.taxonomy is None for drink in tagged_catalog.drinks if drink.brand_id == "cvs")


def test_retag_rewrites_only_taxonomy(tmp_path: Path) -> None:
    out = tmp_path / "catalog.json"
    out.write_text(CATALOG.read_text(encoding="utf-8"), encoding="utf-8")
    assert retag.main(["--catalog", str(out)]) == 0

    before = json.loads(CATALOG.read_text(encoding="utf-8"))
    after = json.loads(out.read_text(encoding="utf-8"))
    for drink in after["drinks"]:
        drink.pop("taxonomy", None)
    for drink in before["drinks"]:
        drink.pop("taxonomy", None)
    assert after == before
    tagged = Catalog.model_validate(json.loads(out.read_text(encoding="utf-8")))
    assert all(d.taxonomy is None for d in tagged.drinks if d.brand_id == "cvs")
    assert sum(d.taxonomy is not None for d in tagged.drinks) > 1900
