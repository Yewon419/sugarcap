"""Catalog checks that run before `catalog.json` is written.

Four kinds of problem are caught here:

- structure: unknown brand ids, empty drinks, duplicate or unstable ids
- taxonomy: a type outside its family, or a decaf/zero link to a missing or foreign drink
- coverage: a brand that suddenly returns far fewer drinks than it has, which is
  how a silently broken parser shows up
- outliers: a value outside a range no published cup reaches, which is how a
  misread cell (a percentage read as grams, ml read as mg) shows up

Thresholds are deliberately wider than the real menu: the highest published
values today are 138g sugar (빽다방 빽스치노), 680mg caffeine (스타벅스 시그니처
더 블랙 콜드 브루) and 990ml (빽사이즈). A hit means a bug, not a new drink.
The US menu runs closer to the sugar cap: Dutch Bros prints 190g for a large
Caramel Pumpkin Brûlée Shake (2026-10-07).
"""

from __future__ import annotations

from collections import Counter

from sugarcap_scrape.ids import serving_id_parts
from sugarcap_scrape.models import Catalog, Drink
from sugarcap_scrape.taxonomy import TYPE_FAMILY

MAX_SUGAR_G = 200.0
MAX_CAFFEINE_MG = 800.0
MIN_VOLUME_ML = 20
MAX_VOLUME_ML = 1200

# A parser returning fewer drinks than this has lost most of its menu. Set at
# roughly half of what each brand published on 2026-09-16.
MIN_DRINKS_PER_BRAND = {
    "starbucks": 90,
    "mega": 70,
    "compose": 45,
    "ediya": 60,
    "paik": 130,
    "twosome": 35,
    "hollys": 35,
    "theventi": 60,
    # 2026-10-05 nutrition page: 120 drinks.
    "gongcha": 100,
    # 2026-10-31: 폴바셋 96 drinks (155 sizes), 배스킨라빈스 drinks 89 (105 cups).
    "paulbassett": 50,
    "baskin": 45,
    # 2026-10-31: 커피빈 112 drinks, 파리바게뜨 77 drinks.
    "coffeebean": 55,
    "parisbaguette": 35,
    # 2026-12-20: 파스쿠찌 89 drinks (129 sizes), 바나프레소 369 (menu, temperature) drinks.
    "pascucci": 45,
    "banapresso": 180,
    # 2026-10-31: names only (values estimated). 블루보틀 21 from the menu image, 아마스빈 71.
    "bluebottle": 21,
    "amasvin": 35,
    # 2026-11-01: 우지커피 names from archived official menu pages, 125 drinks.
    "oozy": 60,
    # 2026-11-18: 기본 메뉴, a fixed list (`brands/basic.py`). 2026-11-28: 34.
    "basic": 34,
    # K-FIND export of 2026-08-28 gave 17,845 in-scope products.
    "cvs": 9000,
    # 2026-11-18: fixed lists, `brands/us_basic.py` and `brands/tw_basic.py`. 2026-11-28: 21, 11.
    "us-basic": 21,
    "tw-basic": 11,
    # 2026-11-28: fixed list for countries without a catalog, `brands/global_basic.py`.
    "global-basic": 24,
    # 2026-11-28: the same list carried by Ireland, Canada, the UK and Australia.
    "ie-basic": 24,
    "ca-basic": 24,
    "gb-basic": 24,
    "au-basic": 24,
    # 2026-10-07: ordering menu 169 (product, form) pairs; nutritional guide PDF 300 drinks.
    "us-starbucks": 85,
    "us-dutchbros": 150,
    # 2026-10-08: menu page 100 (drink, temperature) pairs / 43 drinks.
    "tw-cama": 50,
    "tw-kebuke": 20,
    # 2026-11-28 first builds: Insomnia 56 drinks; Starbucks CA 172, Booster Juice 45;
    # Caffè Nero 62, Pret 35, Greggs 15, Tim Hortons UK 45; Starbucks AU 146, Zarraffa's 59.
    "ie-insomnia": 34,
    "ca-starbucks": 100,
    "ca-boosterjuice": 27,
    "gb-caffenero": 38,
    "gb-pret": 21,
    "gb-greggs": 9,
    "gb-timhortons": 27,
    "au-starbucks": 88,
    "au-zarraffas": 35,
}


def _check_ids(catalog: Catalog) -> list[str]:
    problems: list[str] = []
    brand_ids = [brand.id for brand in catalog.brands]
    for brand_id, count in Counter(brand_ids).items():
        if count > 1:
            problems.append(f"brand {brand_id}: listed {count} times")
    known = set(brand_ids)

    drink_ids: Counter[str] = Counter()
    serving_ids: Counter[str] = Counter()
    for drink in catalog.drinks:
        drink_ids[drink.id] += 1
        if drink.brand_id not in known:
            problems.append(f"drink {drink.id}: unknown brand {drink.brand_id}")
        if not drink.servings:
            problems.append(f"drink {drink.id}: no servings")
        if drink.name != drink.name.strip() or not drink.name:
            problems.append(f"drink {drink.id}: name {drink.name!r} is empty or unstripped")
        for serving in drink.servings:
            serving_ids[serving.id] += 1
            expected = serving_id_parts(drink.id, serving.size_label)
            if serving.id != expected:
                problems.append(f"serving {serving.id}: id is not {expected} (ids must be stable)")
    for drink_id, count in drink_ids.items():
        if count > 1:
            problems.append(f"drink {drink_id}: listed {count} times")
    for serving_id, count in serving_ids.items():
        if count > 1:
            problems.append(f"serving {serving_id}: listed {count} times")
    return problems


def _check_values(drink: Drink) -> list[str]:
    problems: list[str] = []
    for serving in drink.servings:
        where = f"serving {serving.id}"
        if serving.sugar_g is not None and serving.sugar_g > MAX_SUGAR_G:
            problems.append(f"{where}: sugar {serving.sugar_g}g over {MAX_SUGAR_G}g")
        if serving.caffeine_mg is not None and serving.caffeine_mg > MAX_CAFFEINE_MG:
            problems.append(f"{where}: caffeine {serving.caffeine_mg}mg over {MAX_CAFFEINE_MG}mg")
        if serving.volume_ml is not None and not (
            MIN_VOLUME_ML <= serving.volume_ml <= MAX_VOLUME_ML
        ):
            problems.append(f"{where}: volume {serving.volume_ml}ml outside the cup range")
        band = serving.caffeine_range
        if band is not None:
            bound = band.max_mg if band.max_mg is not None else band.min_mg
            if serving.caffeine_mg != bound:
                problems.append(
                    f"{where}: caffeine {serving.caffeine_mg} is not the band bound {bound}"
                )
            if band.max_mg is not None and band.max_mg <= band.min_mg:
                problems.append(f"{where}: caffeine band {band.min_mg}-{band.max_mg} is empty")
        if serving.caffeine_variants:
            first = serving.caffeine_variants[0].caffeine_mg
            if serving.caffeine_mg != first:
                problems.append(
                    f"{where}: caffeine {serving.caffeine_mg} is not the first variant {first}"
                )
    return problems


def _check_coverage(catalog: Catalog) -> list[str]:
    problems: list[str] = []
    counts = Counter(drink.brand_id for drink in catalog.drinks)
    for brand in catalog.brands:
        minimum = MIN_DRINKS_PER_BRAND.get(brand.id)
        if minimum is None:
            problems.append(f"brand {brand.id}: no minimum drink count configured")
            continue
        if counts[brand.id] < minimum:
            problems.append(f"brand {brand.id}: {counts[brand.id]} drinks, expected >= {minimum}")
        if not brand.has_size_choice:
            multi = [
                drink.id
                for drink in catalog.drinks
                if drink.brand_id == brand.id and len(drink.servings) > 1
            ]
            if multi:
                problems.append(
                    f"brand {brand.id}: has_size_choice is False but {len(multi)} drinks have "
                    f"several servings (e.g. {multi[0]})"
                )
    return problems


def _check_taxonomy(catalog: Catalog) -> list[str]:
    """Tags are consistent and pair links point at the same brand's regular drink.

    Untagged drinks are not a problem: a new menu the rules miss stays searchable.
    """
    problems: list[str] = []
    by_id = {drink.id: drink for drink in catalog.drinks}
    for drink in catalog.drinks:
        tags = drink.taxonomy
        if tags is None:
            continue
        where = f"drink {drink.id}"
        if TYPE_FAMILY[tags.type] != tags.family:
            problems.append(f"{where}: type {tags.type} is not in family {tags.family}")
        if len(set(tags.flavors)) != len(tags.flavors):
            problems.append(f"{where}: repeated flavors {tags.flavors}")
        if len(set(tags.components)) != len(tags.components):
            problems.append(f"{where}: repeated components {tags.components}")
        for link, target_id in (("decaf_of", tags.decaf_of), ("zero_of", tags.zero_of)):
            if target_id is None:
                continue
            target = by_id.get(target_id)
            if target is None:
                problems.append(f"{where}: {link} {target_id} is not in the catalog")
            elif target_id == drink.id:
                problems.append(f"{where}: {link} points at itself")
            elif target.brand_id != drink.brand_id:
                problems.append(f"{where}: {link} {target_id} is another brand")
    return problems


def validate(catalog: Catalog) -> list[str]:
    """Return every problem found in a built catalog. Empty means it is publishable."""
    problems = _check_ids(catalog)
    for drink in catalog.drinks:
        problems.extend(_check_values(drink))
    problems.extend(_check_coverage(catalog))
    problems.extend(_check_taxonomy(catalog))
    return problems
