"""Standard drink classification for search and lighter alternatives (SPEC §9.12).

Brand categories are each brand's own words (`Drink.category`), so the same drink sits
under "에스프레소", "커피" or "Latte" depending on the brand. This module reads the
drink name (then a few unambiguous categories) and assigns one `DrinkType` from a fixed
list, plus flavours, components, caffeine source and sweetness, so drinks line up across
brands. Rule order is the design, as in `colors.py`: the step that decides the drink's
form (blended, ade, tea + shot) runs before the base it is made from (latte, tea).

Tags are guesses from names, not brand data. Anything the rules get wrong is fixed in
`data/taxonomy_overrides.json`, which always wins. A drink no rule recognises stays
untagged: search still finds it, it just is not offered as an alternative.
"""

from __future__ import annotations

import json
import re
from collections.abc import Iterable, Mapping
from pathlib import Path

from pydantic import TypeAdapter

from sugarcap_scrape.models import (
    CaffeineSource,
    Catalog,
    Component,
    Drink,
    DrinkTaxonomy,
    DrinkType,
    Family,
    Flavor,
    Sweetness,
    Temperature,
)

TYPE_FAMILY: dict[DrinkType, Family] = {
    "americano": "coffee",
    "espresso": "coffee",
    "brewed": "coffee",
    "cold_brew": "coffee",
    "cafe_latte": "coffee",
    "flat_white": "coffee",
    "cappuccino": "coffee",
    "flavored_latte": "coffee",
    "caramel_macchiato": "coffee",
    "mocha": "coffee",
    "sweet_milk_latte": "coffee",
    "cream_coffee": "coffee",
    "cold_brew_latte": "coffee",
    "sparkling_coffee": "coffee",
    "instant_coffee": "coffee",
    "hot_tea": "tea",
    "fruit_tea": "tea",
    "iced_tea": "tea",
    "grain_tea": "tea",
    "milk_tea": "milk_tea",
    "bubble_tea": "milk_tea",
    "chai_latte": "milk_tea",
    "matcha_latte": "milk_tea",
    "tea_latte": "milk_tea",
    "chocolate": "non_coffee_latte",
    "grain_latte": "non_coffee_latte",
    "fruit_latte": "non_coffee_latte",
    "steamed_milk": "non_coffee_latte",
    "coffee_frappe": "blended",
    "non_coffee_frappe": "blended",
    "smoothie": "blended",
    "yogurt_smoothie": "blended",
    "shake": "blended",
    "ade": "ade_soda",
    "refresher": "ade_soda",
    "soda": "ade_soda",
    "fresh_juice": "juice",
    "bottled_juice": "juice",
    "drinking_yogurt": "yogurt",
    "fermented": "yogurt",
    "milk": "milk",
    "flavored_milk": "milk",
    "soy_milk": "milk",
    "energy_drink": "energy",
    "energy_mix": "energy",
    "water": "other",
    "traditional": "other",
    "ginseng": "other",
    "other": "other",
}


def _rx(*words: str) -> re.Pattern[str]:
    return re.compile("|".join(words), re.IGNORECASE)


# Matched against the compact name: lower case, no spaces, no "·".
FLAVOR_RULES: tuple[tuple[Flavor, re.Pattern[str]], ...] = (
    ("vanilla", _rx("바닐라", "vanilla")),
    ("caramel", _rx("카라멜", "캬라멜", "caramel")),
    ("hazelnut", _rx("헤이즐넛", "hazelnut")),
    (
        "chocolate",
        _rx("초코", "초콜릿", "초콜렛", "쇼콜라", "코코아", "모카", "chocolate", "mocha"),
    ),
    ("matcha", _rx("말차", "녹차", "그린티", "matcha", "greentea")),
    ("strawberry", _rx("딸기", "스트로베리", "strawberry")),
    ("grapefruit", _rx("자몽", "그레이프프루트", "grapefruit")),
    ("lemon", _rx("레몬", "lemon", "라임")),
    ("yuzu", _rx("유자", "yuzu")),
    ("peach", _rx("복숭아", "피치", "peach")),
    ("mango", _rx("망고", "mango")),
    ("blueberry", _rx("블루베리", "blueberry")),
    ("grape", _rx("포도", "그레이프(?!프루트)", "grape(?!fruit)", "머스캣")),
    ("apple", _rx("사과", "애플", "apple")),
    ("citron", _rx("한라봉", "감귤", "청귤", "천혜향", "팔삭", "귤")),
    ("orange", _rx("오렌지", "orange")),
    ("mint", _rx("민트", "mint")),
    ("earl_grey", _rx("얼그레이", "earlgrey")),
    ("chamomile", _rx("캐모마일", "카모마일", "chamomile")),
    ("honey", _rx("꿀", "허니", "honey")),
    ("brown_sugar", _rx("흑당", "브라운슈가", "흑설탕", "brownsugar")),
    (
        "sweet_potato",
        _rx(
            "고구마",
        ),
    ),
    (
        "grain",
        _rx("곡물", "미숫가루", "오곡", "흑임자", "인절미", "율무", "보리", "현미", "쌀", "쑥"),
    ),
    ("coconut", _rx("코코넛", "coconut")),
    ("banana", _rx("바나나", "banana")),
    ("plum", _rx("매실", "자두", "플럼")),
    ("cinnamon", _rx("시나몬", "cinnamon")),
    ("pistachio", _rx("피스타치오", "pistachio")),
    ("cherry", _rx("체리", "cherry")),
)

FRUIT_FLAVORS: frozenset[Flavor] = frozenset(
    {
        "strawberry",
        "grapefruit",
        "lemon",
        "yuzu",
        "peach",
        "mango",
        "blueberry",
        "grape",
        "apple",
        "citron",
        "orange",
        "banana",
        "plum",
        "cherry",
    }
)
SYRUP_FLAVORS: frozenset[Flavor] = frozenset(
    {"vanilla", "caramel", "hazelnut", "chocolate", "honey", "brown_sugar", "cinnamon", "pistachio"}
)
DECAF = _rx("디카페인", "decaf", "디카프")
ZERO = _rx("제로", "zero", "슈가프리", "sugarfree", "무설탕", "노슈가", "0kcal", "알룰로스")
# Not 딜라이트 (홀리스 "바닐라 딜라이트" is a menu name, not less sugar).
LESS_SUGAR = _rx(
    "(?<!딜)라이트", "(?<!de)light", "저당", "하프슈가", "덜달", "로우슈가", "스테비아"
)
UNSWEETENED = _rx("무가당", "unsweetened")

# Not 몬스터 alone: 메가 "몬스터 아메리카노" is a cup size, not Monster Energy.
ENERGY = _rx("레드불", "redbull", "몬스터에너지", "핫식스", "에너지")
# 아샷추 (아이스티 + 샷), 아망추 (+ 망고), 아수추 (+ 수박), 아망수추, 하망추, 구망추.
TEA_WITH_SHOT = _rx("샷추", "티샷", "아이스티샷")
TEA_WITH_EXTRA = _rx("(아|하|구)(망|수){1,2}추")
KOMBUCHA = _rx("콤부차", "kombucha")
BLENDED = _rx(
    "프라페",
    "프라푸치노",
    "블렌디드",
    "blended",
    "스무디",
    "smoothie",
    "쉐이크",
    "셰이크",
    "shake",
    "(?<!카푸)치노",
    "칠러",
    "슬러시",
    "슬러쉬",
    "크러시",
    "크러쉬",
    "셔벗",
    "셔벳",
    "빙수",
    "마빙",
    "블라스트",
    "frappe",
    "frappuccino",
)
YOGURT = _rx("요거트", "요구르트", "yogurt")
SHAKE = _rx("쉐이크", "셰이크", "shake")
SMOOTHIE = _rx("스무디", "smoothie")
COFFEE_WORDS = _rx(
    "커피",
    "coffee",
    "에스프레소",
    "espresso",
    "아메리카노",
    "americano",
    "리카노",
    "카페라떼",
    "카페모카",
    "카페오트",
    "콜드브루",
    "coldbrew",
    "모카",
    "mocha",
    "카푸치노",
    "플랫화이트",
    "마끼아또",
    "마키아또",
    "마키아토",
    "마끼야또",
    "슈페너",
    "샷",
    "딥라떼",
    "돌체",
    "자바칩",
    "디카페인",
    "decaf",
    "브레베",
)
# 커피빈 "아이스 블렌디드 (Non-Coffee)" is not coffee.
COFFEE_CATEGORY = _rx(
    "커피", "(?<!non-)coffee", "에스프레소", "espresso", "디카페인", "decaf", "콜드브루"
)
TEA_WORDS = _rx("말차", "녹차", "그린티", "티", "tea", "차이", "홍차")
SPARKLING_COFFEE = _rx(
    "(커피|에스프레소|콜드브루|샷|카노).*(에이드|토닉|소다|스파클링)",
    "(에이드|토닉|소다|스파클링).*(커피|에스프레소|콜드브루)",
    "에스프레소토닉",
)
WATER = _rx("생수(?!박)", "탄산수", "워터$", "water", "삼다수", "에비앙")
REFRESHER = _rx("피지오", "리프레셔", "refresher")
ADE = _rx(
    "에이드",
    "레모네이드",
    "lemonade",
    "ade(?![a-z])",
    "모히또",
    "mojito",
    "소다",
    "soda",
    "스파클링",
    "sparkling",
    "탄산",
    "콕$",
    "(?<!쇼)콜라",
    "피즈",
    "fizz",
    "토닉",
)
JUICE = _rx("주스", "쥬스", "juice", "착즙", "생과일", "클렌즈")
BOTTLED_CATEGORY = _rx("병음료", "완제")
TRADITIONAL = _rx("식혜", "수정과", "화채")
FERMENTED = _rx("야쿠르트", "요쿠르트")
GINSENG = _rx("홍삼", "인삼")
BUBBLE = _rx("버블", "펄", "타피오카", "보바", "bubble", "pearl")
MILK_TEA = _rx("밀크티", "milktea", "로얄밀크")
CHAI = _rx("차이", "chai")
MATCHA_LATTE = _rx("(말차|녹차|그린티|matcha|greentea).*(라떼|라테|latte|밀크)")
# 티 only right before 라떼: "너티 멜로우 콜드브루 라떼" is toffee-nut cold brew.
TEA_LATTE = _rx(
    "(티|tea)(라떼|라테|latte)",
    "(홍차|얼그레이|호지차|루이보스|자스민|우롱|라벤더).*(라떼|라테|latte)",
)
CREAM_COFFEE = _rx("아인슈페너", "슈페너", "비엔나", "einspanner")
NEW_ORLEANS = _rx("뉴올리언스", "neworleans")
COLD_BREW = _rx("콜드브루", "coldbrew", "더치")
MILKY = _rx("라떼", "라테", "latte", "밀크", "돌체", "연유", "오트", "우유", "수아", "크리미")
MOCHA = _rx("모카", "mocha")
CARAMEL_MACCHIATO = _rx("(카라멜|캬라멜|caramel)(마끼아또|마키아또|마키아토|마끼야또|macchiato)")
SWEET_MILK = _rx("돌체", "연유", "스페니쉬", "스패니쉬", "spanish", "dolce", "카페수아", "베트남")
FLAT_WHITE = _rx("플랫화이트", "flatwhite")
CAPPUCCINO = _rx("카푸치노", "cappuccino")
INSTANT = _rx("믹스커피", "달달커피", "다방커피", "옛날커피", "할메가커피", "원조커피")
AMERICANO = _rx("아메리카노", "americano", "리카노", "카노$", "롱블랙", "longblack")
LATTE = _rx(
    "라떼",
    "라테",
    "latte",
    "카페오트",
    "카페소이",
    "브레베",
    "breve",
    "카페오레",
    "코르타도",
    "cortado",
    "지브롤터",
)
# A coffee latte named after something sweet other than a listed flavour.
FLAVORED_EXTRA = _rx("토피넛", "피넛", "달고나", "솔티드", "크림브륄레", "티라미수")
ESPRESSO = _rx(
    "에스프레소",
    "espresso",
    "리스트레토",
    "도피오",
    "콘파냐",
    "아포가토",
    "affogato",
    "더블샷",
    "마끼아또",
    "마키아또",
    "마끼아토",
    "룽고",
    "lungo",
    "사케라또",
)
BREWED = _rx(
    "드립", "브루드", "푸어오버", "pourover", "brewed", "오늘의커피", "필터커피", "데일리커피"
)
CHOCOLATE = _rx("초코", "초콜릿", "초콜렛", "쇼콜라", "코코아", "chocolate")
GRAIN_DRINK = _rx(
    "미숫가루", "고구마", "흑임자", "인절미", "오곡", "쑥", "꿀밤", "군밤", "보늬밤", "밤라떼"
)
STEAMED_MILK = _rx("스팀밀크", "스팀우유", "steamedmilk")
SOY_MILK = _rx("두유", "소이밀크")
MILK = _rx("우유", "밀크$")
ICED_TEA = _rx("아이스티(?!트라)", "icetea", "icedtea")
HOT_FRUIT_TEA = _rx("^따(유자|자몽|레몬)")
FRUIT_TEA_WORDS = _rx("뱅쇼", "모과", "복분자", "오미자", "배도라지")
GRAIN_TEA = _rx(
    "(보리|율무|현미|옥수수|쌍화|대추|생강|헛개|둥굴레|우엉|메밀|결명자)(차|티)",
    "쌍화",
)
TEA_SUFFIX = _rx("차$", "티$", "tea", "차\\(", "티\\(")
HOT_TEA = _rx(
    "티$",
    "tea",
    "차$",
    "홍차",
    "녹차",
    "말차",
    "캐모마일",
    "카모마일",
    "얼그레이",
    "페퍼민트",
    "루이보스",
    "히비스커스",
    "자스민",
    "재스민",
    "우롱",
    "보이차",
    "작설",
    "브렉퍼스트",
    "허브",
    "호지",
    "그린티",
    "민트",
    "머틀",
)

# Categories that name a single kind of drink, for names no rule above recognised.
CATEGORY_TYPES: dict[str, DrinkType] = {
    "티": "hot_tea",
    "tea": "hot_tea",
    "티(티바나)": "hot_tea",
    "blendingtea": "hot_tea",
    "오리지널티": "hot_tea",
    "콜드브루": "cold_brew",
    "coldbrew": "cold_brew",
    "콜드브루커피": "cold_brew",
    "브루드커피": "brewed",
    "푸어오버": "brewed",
}

# Tea leaves (caffeine). Fruit, grain and herbal "teas" (유자차, 생강차, 캐모마일) have none.
LEAF_TEA = _rx(
    "홍차",
    "블랙[가-힣]{0,6}티",
    "블랙퍼스트",
    "녹차",
    "말차",
    "그린티",
    "얼그레이",
    "자스민",
    "재스민",
    "우롱",
    "보이",
    "작설",
    "브렉퍼스트",
    "호지",
    "다즐링",
    "실론",
    "blacktea",
    "greentea",
    "earlgrey",
    "jasmine",
    "oolong",
)
LEAF_TEA_TYPES: frozenset[DrinkType] = frozenset(
    {"iced_tea", "milk_tea", "bubble_tea", "chai_latte", "matcha_latte"}
)
PLANT_MILK = _rx("오트", "oat", "두유", "소이", "soy", "아몬드", "almond")
WHIPPED = _rx("휘핑", "휩", "whip")
CREAM_FOAM = _rx("(?<!아이스)크림", "폼", "foam", "슈페너")
ICE_CREAM = _rx("아이스크림", "젤라또", "소프트")
SYRUP_WORDS = _rx("시럽", "소스", "돌체", "연유", "syrup", "sauce")
CARBONATED = _rx("탄산", "스파클링", "소다", "토닉", "에이드", "sparkling", "soda")

MILK_TYPES: frozenset[DrinkType] = frozenset(
    {
        "cafe_latte",
        "flat_white",
        "cappuccino",
        "flavored_latte",
        "caramel_macchiato",
        "mocha",
        "sweet_milk_latte",
        "cold_brew_latte",
        "milk_tea",
        "bubble_tea",
        "chai_latte",
        "matcha_latte",
        "tea_latte",
        "chocolate",
        "grain_latte",
        "fruit_latte",
        "steamed_milk",
        "shake",
        "milk",
        "flavored_milk",
    }
)
COFFEE_BASE_TYPES: frozenset[DrinkType] = frozenset(
    {"brewed", "cold_brew", "cold_brew_latte", "instant_coffee"}
)
SWEETENED_TYPES: frozenset[DrinkType] = frozenset(
    {"caramel_macchiato", "mocha", "sweet_milk_latte", "flavored_latte"}
)
PLAIN_TYPES: frozenset[DrinkType] = frozenset(
    {"americano", "espresso", "brewed", "cold_brew", "hot_tea", "water"}
)
# Milk drinks with nothing added are unsweetened too (대표님 2026-12-21); their sugar is lactose.
PLAIN_MILK_TYPES: frozenset[DrinkType] = frozenset(
    {"cafe_latte", "flat_white", "cappuccino", "cold_brew_latte", "steamed_milk", "milk"}
)
# Published sugar above these means something sweet went in after all (뱅쇼 50 g as hot_tea).
PLAIN_MAX_SUGAR_G = 5.0
MILK_SUGAR_G_PER_ML = 0.055
# Brands that publish no volume serve about a tall (355 ml).
USUAL_CUP_ML = 355
# Published caffeine this low is a trace (밤 크림 라떼 1 mg), not a shot.
NO_COFFEE_MAX_MG = 3.0

# Pairing (`decaf_of`, `zero_of`): the name without these words and temperature words.
_TEMPERATURE_WORD = re.compile(r"(?:^|\s)(?:아이스|iced|ice|핫|hot)(?=\s|$)", re.IGNORECASE)
_PAREN = re.compile(r"\(.*?\)")


def compact(text: str) -> str:
    return re.sub(r"[\s·ㆍ.]+", "", text).lower()


def flavors_of(name: str) -> tuple[Flavor, ...]:
    text = compact(name)
    return tuple(flavor for flavor, pattern in FLAVOR_RULES if pattern.search(text))


def _first_caffeine(drink: Drink) -> float | None:
    return drink.servings[0].caffeine_mg if drink.servings else None


def _caffeine_free(drink: Drink, text: str) -> bool:
    caffeine = _first_caffeine(drink)
    return caffeine is not None and caffeine <= NO_COFFEE_MAX_MG and not DECAF.search(text)


def _is_coffee(drink: Drink, text: str) -> bool:
    """Coffee is in the cup: a coffee word, a coffee category, or coffee-level caffeine."""
    if _caffeine_free(drink, text):
        return False
    caffeine = _first_caffeine(drink)
    if COFFEE_WORDS.search(text) or COFFEE_CATEGORY.search(compact(drink.category)):
        return True
    return caffeine is not None and caffeine >= 50 and not TEA_WORDS.search(text)


def _blended_type(drink: Drink, text: str) -> DrinkType:
    if YOGURT.search(text):
        return "yogurt_smoothie"
    if SHAKE.search(text):
        return "shake"
    coffee = _is_coffee(drink, text)
    if SMOOTHIE.search(text) and not coffee:
        return "smoothie"
    return "coffee_frappe" if coffee else "non_coffee_frappe"


def _latte_type(drink: Drink, text: str, flavors: tuple[Flavor, ...]) -> DrinkType:
    if not _is_coffee(drink, text):
        if "chocolate" in flavors:
            return "chocolate"
        if "sweet_potato" in flavors or "grain" in flavors:
            return "grain_latte"
        if any(flavor in FRUIT_FLAVORS for flavor in flavors):
            return "fruit_latte"
        if GRAIN_DRINK.search(text):
            return "grain_latte"
        if _caffeine_free(drink, text):
            return "steamed_milk"
    if flavors or FLAVORED_EXTRA.search(text) or SYRUP_WORDS.search(text):
        return "flavored_latte"
    return "cafe_latte"


def _coffee_type(drink: Drink, text: str, flavors: tuple[Flavor, ...]) -> DrinkType | None:
    if CREAM_COFFEE.search(text):
        return "cream_coffee"
    if NEW_ORLEANS.search(text):
        return "cold_brew_latte"
    if COLD_BREW.search(text):
        if MILKY.search(text):
            return "cold_brew_latte"
        return "cream_coffee" if CREAM_FOAM.search(text) else "cold_brew"
    if CARAMEL_MACCHIATO.search(text):
        return "caramel_macchiato"
    if MOCHA.search(text):
        return "mocha"
    if SWEET_MILK.search(text) and _is_coffee(drink, text):
        return "sweet_milk_latte"
    if FLAT_WHITE.search(text):
        return "flat_white"
    if CAPPUCCINO.search(text):
        return "cappuccino"
    if INSTANT.search(text):
        return "instant_coffee"
    if AMERICANO.search(text):
        return "americano"
    if LATTE.search(text):
        return _latte_type(drink, text, flavors)
    if ESPRESSO.search(text):
        return "espresso"
    if BREWED.search(text):
        return "brewed"
    return None


def _sweetened(drink: Drink) -> bool:
    sugar = drink.servings[0].sugar_g if drink.servings else None
    return sugar is not None and sugar > PLAIN_MAX_SUGAR_G


def _tea_type(drink: Drink, text: str, flavors: tuple[Flavor, ...]) -> DrinkType | None:
    """Fruit tea is a fruit preserve tea (유자차); fruit-flavoured leaf tea stays leaf tea."""
    if ICED_TEA.search(text):
        return "iced_tea"
    fruity = any(flavor in FRUIT_FLAVORS for flavor in flavors)
    if fruity and LEAF_TEA.search(text) and TEA_SUFFIX.search(text):
        if drink.temperature == Temperature.HOT:
            return "hot_tea"
        if drink.temperature == Temperature.ICED or _sweetened(drink):
            return "iced_tea"
        return "hot_tea"
    if HOT_FRUIT_TEA.search(text) or FRUIT_TEA_WORDS.search(text):
        return "fruit_tea"
    if TEA_SUFFIX.search(text) and fruity:
        return "fruit_tea"
    if GRAIN_TEA.search(text):
        return "grain_tea"
    if HOT_TEA.search(text):
        return "hot_tea"
    return None


def drink_type(drink: Drink) -> DrinkType | None:
    """The standard type, or None when no rule recognises the name."""
    text = compact(drink.name)
    flavors = flavors_of(drink.name)
    if ENERGY.search(text):
        return "energy_mix" if not re.search("드링크|drink", text) else "energy_drink"
    if TEA_WITH_SHOT.search(text) or TEA_WITH_EXTRA.search(text) or KOMBUCHA.search(text):
        return "iced_tea"
    if BLENDED.search(text):
        return _blended_type(drink, text)
    if SPARKLING_COFFEE.search(text):
        return "sparkling_coffee"
    if TRADITIONAL.search(text):
        return "traditional"
    if WATER.search(text):
        return "water"
    if REFRESHER.search(text):
        return "refresher"
    if ADE.search(text):
        return "ade"
    if JUICE.search(text):
        return "bottled_juice" if BOTTLED_CATEGORY.search(drink.category) else "fresh_juice"
    if YOGURT.search(text):
        return "drinking_yogurt"
    if FERMENTED.search(text):
        return "fermented"
    if GINSENG.search(text):
        return "ginseng"
    if BUBBLE.search(text):
        return "bubble_tea"
    if MILK_TEA.search(text):
        return "milk_tea"
    if CHAI.search(text):
        return "chai_latte"
    if MATCHA_LATTE.search(text):
        return "matcha_latte"
    if TEA_LATTE.search(text):
        return "tea_latte"
    if GRAIN_TEA.search(text) and LATTE.search(text):
        return "grain_latte"
    coffee = _coffee_type(drink, text, flavors)
    if coffee is not None:
        return coffee
    if CHOCOLATE.search(text):
        return "chocolate"
    if GRAIN_DRINK.search(text):
        return "grain_latte"
    if STEAMED_MILK.search(text):
        return "steamed_milk"
    if SOY_MILK.search(text):
        return "soy_milk"
    if MILK.search(text):
        return "flavored_milk" if flavors else "milk"
    tea = _tea_type(drink, text, flavors)
    if tea is not None:
        return tea
    return CATEGORY_TYPES.get(compact(drink.category))


def components_of(
    drink: Drink, kind: DrinkType, flavors: tuple[Flavor, ...]
) -> tuple[Component, ...]:
    text = compact(drink.name)
    family = TYPE_FAMILY[kind]
    found: list[Component] = []
    coffee_in_cup = (
        family == "coffee"
        or kind == "coffee_frappe"
        or TEA_WITH_SHOT.search(text)
        or (family == "blended" and _is_coffee(drink, text))
    )
    if coffee_in_cup and kind not in COFFEE_BASE_TYPES:
        found.append("espresso")
    if kind in COFFEE_BASE_TYPES:
        found.append("coffee_base")
    if kind in LEAF_TEA_TYPES or LEAF_TEA.search(text):
        found.append("tea_base")
    if kind in MILK_TYPES or (family == "blended" and MILKY.search(text)):
        found.append("plant_milk" if PLANT_MILK.search(text) else "milk")
    if (
        kind in SWEETENED_TYPES
        or SYRUP_WORDS.search(text)
        or any(flavor in SYRUP_FLAVORS for flavor in flavors)
    ):
        found.append("syrup_or_sauce")
    if WHIPPED.search(text):
        found.append("whipped_cream")
    if kind == "cream_coffee" or CREAM_FOAM.search(text):
        found.append("cream_foam")
    if BUBBLE.search(text) or kind == "bubble_tea":
        found.append("pearl")
    if family == "blended":
        found.append("ice_blended")
    if family in ("juice", "ade_soda") or any(flavor in FRUIT_FLAVORS for flavor in flavors):
        found.append("fruit_base")
    if (
        family == "ade_soda"
        or (kind in ("sparkling_coffee", "water") and CARBONATED.search(text))
        or (family == "energy" and ADE.search(text))
    ):
        found.append("carbonated")
    if family == "energy":
        found.append("energy_base")
    return tuple(dict.fromkeys(found))


def caffeine_source_of(drink: Drink, components: tuple[Component, ...]) -> CaffeineSource:
    text = compact(drink.name)
    if DECAF.search(text) or DECAF.search(compact(drink.category)):
        # 디카페인 아샷추: the shot is decaf, the tea is not (대표님 2026-12-21).
        return "tea" if TEA_WITH_SHOT.search(text) else "decaf"
    if "energy_base" in components:
        return "energy"
    coffee = "espresso" in components or "coffee_base" in components
    tea = "tea_base" in components
    if coffee and tea:
        return "coffee_and_tea"
    if coffee:
        return "coffee"
    if tea:
        return "tea"
    return "none"


def sweetness_of(drink: Drink, kind: DrinkType, components: tuple[Component, ...]) -> Sweetness:
    text = compact(drink.name)
    if ZERO.search(text):
        return "zero"
    if LESS_SUGAR.search(text):
        return "less_sugar"
    if UNSWEETENED.search(text):
        return "unsweetened"
    if "syrup_or_sauce" in components or "fruit_base" in components:
        return "regular"
    sugar = drink.servings[0].sugar_g if drink.servings else None
    if kind in PLAIN_TYPES and (sugar is None or sugar <= PLAIN_MAX_SUGAR_G):
        return "unsweetened"
    sweet_topping = "cream_foam" in components or ICE_CREAM.search(text)
    if kind in PLAIN_MILK_TYPES and not sweet_topping:
        volume = drink.servings[0].volume_ml
        if sugar is None or sugar <= MILK_SUGAR_G_PER_ML * (volume or USUAL_CUP_ML):
            return "unsweetened"
    return "regular"


def classify(drink: Drink) -> DrinkTaxonomy | None:
    """Tags for one drink from its name and category, without pair links."""
    kind = drink_type(drink)
    if kind is None:
        return None
    flavors = flavors_of(drink.name)
    components = components_of(drink, kind, flavors)
    return DrinkTaxonomy(
        family=TYPE_FAMILY[kind],
        type=kind,
        flavors=flavors,
        components=components,
        caffeine_source=caffeine_source_of(drink, components),
        sweetness=sweetness_of(drink, kind, components),
    )


def _pair_key(name: str, marker: re.Pattern[str]) -> str:
    text = marker.sub(" ", name)
    text = _PAREN.sub(" ", text)
    text = _TEMPERATURE_WORD.sub(" ", text)
    return compact(text)


def _partner(
    drink: Drink, marker: re.Pattern[str], index: Mapping[tuple[str, str], list[Drink]]
) -> str | None:
    """The same brand's drink named like this one without `marker`, same temperature first."""
    if not marker.search(compact(drink.name)):
        return None
    candidates = [
        other
        for other in index.get((drink.brand_id, _pair_key(drink.name, marker)), [])
        if other.id != drink.id and not marker.search(compact(other.name))
    ]
    for wanted in (drink.temperature, "both"):
        for other in candidates:
            if other.temperature == wanted:
                return other.id
    if drink.temperature == "both" and len(candidates) == 1:
        return candidates[0].id
    return None


def link_pairs(drinks: Iterable[Drink]) -> dict[str, tuple[str | None, str | None]]:
    """drink.id -> (decaf_of, zero_of) for drinks whose regular version is on the menu."""
    listed = list(drinks)
    links: dict[str, tuple[str | None, str | None]] = {}
    for marker_index, marker in enumerate((DECAF, ZERO)):
        index: dict[tuple[str, str], list[Drink]] = {}
        for drink in listed:
            index.setdefault((drink.brand_id, _pair_key(drink.name, marker)), []).append(drink)
        for drink in listed:
            partner = _partner(drink, marker, index)
            if partner is None:
                continue
            decaf, zero = links.get(drink.id, (None, None))
            links[drink.id] = (partner, zero) if marker_index == 0 else (decaf, partner)
    return links


OVERRIDES_ADAPTER: TypeAdapter[dict[str, DrinkTaxonomy]] = TypeAdapter(dict[str, DrinkTaxonomy])


OVERRIDES = Path(__file__).resolve().parents[3] / "data" / "taxonomy_overrides.json"


def load_overrides(path: Path) -> dict[str, DrinkTaxonomy]:
    """Reviewed tags by drink id. They replace the rules' tags whole, pair links included."""
    return OVERRIDES_ADAPTER.validate_python(json.loads(path.read_text(encoding="utf-8")))


def apply_taxonomy(
    catalog: Catalog, brand_ids: frozenset[str], overrides: Mapping[str, DrinkTaxonomy]
) -> Catalog:
    """The catalog with every drink of `brand_ids` tagged; other drinks are left as they are."""
    scoped = [drink for drink in catalog.drinks if drink.brand_id in brand_ids]
    links = link_pairs(scoped)
    drinks: list[Drink] = []
    for drink in catalog.drinks:
        if drink.brand_id not in brand_ids:
            drinks.append(drink)
            continue
        tags = overrides.get(drink.id)
        if tags is None:
            tags = classify(drink)
            if tags is not None and drink.id in links:
                decaf_of, zero_of = links[drink.id]
                tags = tags.model_copy(update={"decaf_of": decaf_of, "zero_of": zero_of})
        drinks.append(drink.model_copy(update={"taxonomy": tags}))
    return catalog.model_copy(update={"drinks": tuple(drinks)})


def untagged(catalog: Catalog, brand_ids: frozenset[str]) -> list[Drink]:
    return [
        drink for drink in catalog.drinks if drink.brand_id in brand_ids and drink.taxonomy is None
    ]
