"""Estimated values for brands that publish no nutrition at all (SPEC §2 exception).

블루보틀 and 아마스빈 publish a menu but no sugar or caffeine. Their drinks get the median of the
same drink at brands that do publish, and the serving is marked `estimated` so the app
prefixes "추정". Nothing here touches a brand that publishes its own values.

Reference cups are the smallest size (`SIZE_ORDER`, else the first serving; never a kids
cup) of every drink from a publishing brand, except the convenience store (packaged goods,
not cafe cups) and the estimated brands themselves. A decaf target is matched against decaf
drinks only, any other target against non-decaf only. 공차 sugar is left out: it is published
for the 0% sweetness recipe, not the cup people get by default.

Sugar and caffeine are matched separately; for each, the first level with at least
`MIN_REFERENCES` published values gives the median:
1. the same name, ignoring spaces, accents and temperature words;
2. names containing every word of the query;
3. the same with leading words dropped one at a time ("루이보스 밀크티" -> "밀크티").
No level with enough values leaves that side null (unpublished).

A brand module can replace a drink's query (`LIKE`): a comparable drink for names that do
not say what they are (지브롤터 -> 플랫화이트), or None to leave the drink unestimated.

`fill_gaps` also estimates the blanks a publishing brand left (SPEC §2.1). 대표님 2026-12-04
"최대한 채우는 쪽": the levels above run on the country's own cups, then on `foreign` cups (the
other English-menu countries), then on the cups of the drink's kind (`KIND_WORDS`:
"Americano with milk" -> americano), own country first; for caffeine an unsure kind
(`UNSURE_CAFFEINE_KINDS`: 라떼) only widens when the name names a caffeine source. The median
is taken even when the cups disagree. A caffeine reference whose name has a caffeine source
the drink's name lacks (`CAFFEINE_WORDS`: "바나나 라떼" is not "바나나 카페라떼") is left out. Names
that say they have no sugar (`NO_SUGAR_WORDS`) get no sugar estimate. Widened levels (only
those keeping the drink's kind word) and kinds only take cups whose name ends with the
matched words, and only the cups named just those words when there are enough ("ristretto
espresso" -> espresso, not "shaken espresso with oat milk"). Cups named exactly like the
drink come first in every pool, and so do cups named just the kind or just a widened name
("Espresso" in Australia follows espresso abroad, not shaken espresso at home; "Classic Hot
Chocolate" follows hot chocolate abroad, not white hot chocolate at home). Names are
compared without accents ("caffè" is "caffe"), and "hot chocolate" is one word: it names the
drink, not its temperature. Two name rules come before any cups: no caffeine source and a
caffeine-free word (`CAFFEINE_FREE_WORDS`: 쑥, chamomile) is 0 mg, and a tea with nothing
sweet in its name (`PLAIN_TEA_WORDS` without `SWEET_WORDS`) is 0 g. A drink with several
sizes takes the median per ml times the size's ml when the size and at least
`MIN_REFERENCES` cups know their ml; a size without ml scales caffeine by the drink's own
published sugar against its first size, and takes the plain median when that is unknown or
0; scaling stops at the median of the reference drinks' largest published sizes. Before
that, a size without ml named like a Starbucks size (`SHARED_SIZE_LABELS`) takes the median
of the reference drinks' sizes with the same name when enough publish it (a Zarraffas Grande
follows Starbucks Grandes). A shot size (`SHOTS`: Double) is first scaled by its shots
against the drink's first size. A size whose ml is known first takes the median per ml of
the drink's own other published sizes (a Venti blank follows its Grande, not other drinks).
Only the blank side is filled and named in `estimated_sides`.
"""

from __future__ import annotations

import re
import statistics
import unicodedata
from collections.abc import Callable, Iterator, Mapping, Sequence
from dataclasses import dataclass

from sugarcap_scrape.models import Catalog, Drink, EstimatedSide, Serving

CVS_BRAND = "cvs"
ZERO_SWEETNESS_BRANDS = frozenset({"gongcha"})
MIN_REFERENCES = 2
DECAF = "디카페인"
TEMPERATURE_WORDS = frozenset({"아이스", "핫", "ice", "iced", "hot"})
_BRACKETED = re.compile(r"\(.*?\)|\[.*?\]")
# "Hot" here names the drink, not its temperature: a hot chocolate is not an iced chocolate.
_HOT_CHOCOLATE = re.compile(r"\bhot\s+chocolate\b")
NO_SUGAR_WORDS = (
    "제로", "무가당", "저당", "슈가프리",
    "zero", "sugar free", "sugar-free", "unsweetened", "no sugar",
    "無糖", "零卡",
)  # fmt: skip
# Matched inside space-less keys, so no bare "tea" ("steamer") and multi-word names joined.
CAFFEINE_WORDS = (
    "카페", "커피", "에스프레소", "샷", "아메리카노", "콜드브루", "모카", "초코", "쿠키",
    "밀크티", "홍차", "녹차", "말차", "그린티", "얼그레이", "에너지",
    "coffee", "espresso", "shot", "americano", "coldbrew", "mocha", "chocolate", "cocoa",
    "caffe", "cafe", "dirty", "chai", "matcha", "greentea", "blacktea", "earlgrey",
    "breakfast", "energy",
    "咖啡", "美式", "濃縮", "可可", "巧克力", "抹茶", "紅茶", "綠茶", "烏龍", "青茶",
)  # fmt: skip
CAFFEINE_FREE_WORDS = (
    "캐모마일", "카모마일", "페퍼민트", "루이보스", "히비스커스", "허브", "쑥", "고구마", "곡물",
    "미숫가루", "대추", "생강", "유자", "자몽", "레몬", "딸기", "망고", "블루베리", "요거트",
    "쌍화", "율무", "흑임자", "옥수수", "우베", "바나나", "밤", "현미", "단호박", "팥", "인절미",
    "검은콩", "쉐이크", "감귤", "매실", "ube", "banana",
    "chamomile", "camomile", "peppermint", "rooibos", "hibiscus", "herbal", "fruit", "berry",
    "babyccino", "mango", "strawberry", "smoothie", "shake", "flavouredmilk",
)  # fmt: skip
PLAIN_TEA_WORDS = ("tea", "티")
SWEET_WORDS = (
    "latte", "milk", "chai", "iced", "ice", "lemonade", "frappe", "smoothie", "honey", "syrup",
    "sweet", "bubble", "boba", "punch", "sparkling", "peach",
    "라떼", "밀크", "에이드", "아이스", "꿀", "허니", "스무디", "버블", "프라페", "복숭아", "청",
)  # fmt: skip
# Most specific first: the first one inside a name picks the cups of its kind.
# Kinds that may or may not hold coffee or tea ("바닐라 라떼" does, "고구마 라떼" does not): a
# caffeine estimate widens past the name on them only when the name names a caffeine source.
UNSURE_CAFFEINE_KINDS = (
    "라떼", "프라페", "쉐이크", "스무디", "요거트", "초코", "티", "차",
    "latte", "frappe", "frappuccino", "shake", "smoothie", "chocolate", "tea", "拿鐵", "茶",
)  # fmt: skip
KIND_WORDS = (
    "아메리카노", "콜드브루", "에스프레소", "카푸치노", "마키아또", "밀크티", "모카", "라떼",
    "에이드", "레모네이드", "스무디", "프라페", "쉐이크", "주스", "요거트", "초코", "티", "차",
    "americano", "coldbrew", "espresso", "cappuccino", "capp", "macchiato", "flatwhite", "mocha",
    "frappuccino", "frappe", "latte", "smoothie", "shake", "lemonade", "juice", "refresher",
    "hotchocolate", "chocolate", "tea",
    "拿鐵", "美式", "奶茶", "紅茶", "綠茶", "烏龍", "果汁", "冰沙", "茶",
)  # fmt: skip

# Size labels smallest first. A reference is a drink's smallest cup when all its labels are
# here, else its first listed cup; never a kids cup.
SIZE_ORDER = (
    "short", "small", "single", "solo", "tall", "regular", "medium", "grande", "double",
    "doppio", "large", "venti", "triple", "trenta", "quad",
)  # fmt: skip
KIDS = "kids"
# Size names other brands borrow from Starbucks, so the same name is about the same cup. Small,
# Medium and Large are not: a Tim Hortons Medium is not a Dutch Bros Medium.
SHARED_SIZE_LABELS = frozenset({"short", "tall", "grande", "venti", "trenta"})
# Espresso shots a size label means: a "Double" blank is twice its drink's "Single".
SHOTS: Mapping[str, int] = {
    "single": 1, "solo": 1, "double": 2, "doppio": 2, "triple": 3, "quad": 4,
}  # fmt: skip

# brand id -> {drink name: comparable drink name, or None for "do not estimate"}
Likes = Mapping[str, Mapping[str, str | None]]


@dataclass(frozen=True)
class Reference:
    key: str
    sugar_g: float | None
    caffeine_mg: float | None
    volume_ml: int | None = None
    # Published caffeine by lowercased size label, every size of the drink.
    sizes: tuple[tuple[str, float], ...] = ()


Side = Callable[[Reference], float | None]


@dataclass(frozen=True)
class Estimate:
    sugar_g: float | None
    caffeine_mg: float | None


def words(name: str) -> tuple[str, ...]:
    """Lowercased, unaccented words of a drink name without bracketed notes or temperature
    words ("caffè" is "caffe")."""
    unaccented = "".join(
        char for char in unicodedata.normalize("NFD", name) if not unicodedata.combining(char)
    )
    plain = _HOT_CHOCOLATE.sub(
        "hotchocolate", _BRACKETED.sub(" ", unicodedata.normalize("NFC", unaccented)).lower()
    )
    return tuple(word for word in plain.split() if word not in TEMPERATURE_WORDS)


def _published(serving: Serving, side: EstimatedSide) -> float | None:
    if side in serving.estimated_sides:
        return None
    return serving.sugar_g if side == "sugar" else serving.caffeine_mg


def _base(drink: Drink) -> Serving:
    """The cup a drink is a reference with: its smallest known size (`SIZE_ORDER`)."""
    cups = [serving for serving in drink.servings if serving.size_label.lower() != KIDS]
    if cups and all(serving.size_label.lower() in SIZE_ORDER for serving in cups):
        return min(cups, key=lambda serving: SIZE_ORDER.index(serving.size_label.lower()))
    return (cups or list(drink.servings))[0]


def _sizes(drink: Drink) -> tuple[tuple[str, float], ...]:
    return tuple(
        (serving.size_label.lower(), value)
        for serving in drink.servings
        if (value := _published(serving, "caffeine")) is not None
    )


def references(catalog: Catalog, skip_brands: frozenset[str]) -> list[Reference]:
    """Smallest cups (`_base`) of the publishing brands. Values `fill_gaps` estimated are not
    references."""
    return [
        Reference(
            key="".join(words(drink.name)),
            sugar_g=None if drink.brand_id in ZERO_SWEETNESS_BRANDS else _published(base, "sugar"),
            caffeine_mg=_published(base, "caffeine"),
            volume_ml=base.volume_ml,
            sizes=_sizes(drink),
        )
        for drink in catalog.drinks
        if drink.brand_id not in skip_brands and drink.brand_id != CVS_BRAND
        for base in (_base(drink),)
    ]


@dataclass(frozen=True)
class Level:
    """One candidate reference set. `widened` is the words it matched when it dropped some."""

    references: list[Reference]
    widened: tuple[str, ...] | None


def levels(query: Sequence[str], pool: Sequence[Reference]) -> Iterator[Level]:
    """Candidate reference sets, closest first (see the module docstring)."""
    if not query:
        return
    decaf = DECAF in "".join(query)
    pool = [ref for ref in pool if (DECAF in ref.key) == decaf]
    yield Level([ref for ref in pool if ref.key == "".join(query)], None)
    for start in range(len(query)):
        tail = tuple(query[start:])
        found = [ref for ref in pool if all(word in ref.key for word in tail)]
        yield Level(found, tail if start > 0 else None)


def _median(query: Sequence[str], pool: Sequence[Reference], side: Side) -> float | None:
    for level in levels(query, pool):
        published = [value for value in map(side, level.references) if value is not None]
        if len(published) >= MIN_REFERENCES:
            return round(statistics.median(published), 1)
    return None


def _usable(found: Sequence[Reference], side: Side, extra: Sequence[str]) -> list[Reference] | None:
    kept = [
        ref for ref in found if side(ref) is not None and not any(word in ref.key for word in extra)
    ]
    return kept if len(kept) >= MIN_REFERENCES else None


def _ending(
    found: Sequence[Reference], tail: str, side: Side, extra: Sequence[str]
) -> list[Reference]:
    """Cups ending with `tail`, only those named just `tail` when enough are usable."""
    ending = [ref for ref in found if ref.key.endswith(tail)]
    plain = [ref for ref in ending if ref.key == tail]
    return plain if _usable(plain, side, extra) is not None else ending


def gap_references(
    query: Sequence[str],
    pools: Sequence[Sequence[Reference]],
    side: Side,
    sources: Sequence[str],
    unsure: Sequence[str],
) -> list[Reference]:
    """Cups for one blank side (module doc): name levels in each pool, then the drink's kind
    in each pool. References naming one of `sources` the query does not name are left out, and
    an `unsure` kind does not widen unless the query names one of `sources`."""
    name = "".join(query)
    extra = [word for word in sources if word not in name]
    kind = next((word for word in KIND_WORDS if word in name), None)
    if kind in unsure and not any(word in name for word in sources):
        kind = None
    decaf = DECAF in name
    same = [[ref for ref in pool if (DECAF in ref.key) == decaf] for pool in pools]
    for pool in pools:
        if (kept := _usable([ref for ref in pool if ref.key == name], side, extra)) is not None:
            return kept
    for pool in pools:
        for level in levels(query, pool):
            tail = "".join(level.widened or ())
            if level.widened and (kind is None or kind not in tail):
                continue
            for cups in same if tail else ():
                named = [ref for ref in cups if ref.key == tail]
                if (kept := _usable(named, side, extra)) is not None:
                    return kept
            found = _ending(level.references, tail, side, extra)
            if (kept := _usable(found, side, extra)) is not None:
                return kept
    if kind is None:
        return []
    for match in (str.__eq__, str.endswith):
        for cups in same:
            found = [ref for ref in cups if match(ref.key, kind)]
            if (kept := _usable(found, side, extra)) is not None:
                return kept
    return []


# The cups a blank side is estimated from, or the value a name rule fixes.
GapCups = list[Reference] | float


def gap_value(found: GapCups, side: Side, volume_ml: int | None) -> float | None:
    """Median of `found`, per ml times `volume_ml` when that and enough cups' ml are known and
    `volume_ml` lies within their ml (no stretching a latte's per ml down to an espresso)."""
    if isinstance(found, float):
        return found
    values = [value for value in map(side, found) if value is not None]
    if not values:
        return None
    known = [ref for ref in found if ref.volume_ml and side(ref) is not None]
    sized = [(side(ref) or 0.0) / (ref.volume_ml or 1) for ref in known]
    inside = bool(known) and min(r.volume_ml or 0 for r in known) <= (volume_ml or 0) <= max(
        r.volume_ml or 0 for r in known
    )
    if volume_ml and len(sized) >= MIN_REFERENCES and inside:
        return round(statistics.median(sized) * volume_ml, 1)
    return round(statistics.median(values), 1)


def _sugar(ref: Reference) -> float | None:
    return ref.sugar_g


def _caffeine(ref: Reference) -> float | None:
    return ref.caffeine_mg


def estimate(query: Sequence[str], pool: Sequence[Reference]) -> Estimate:
    return Estimate(
        sugar_g=_median(query, pool, _sugar),
        caffeine_mg=_median(query, pool, _caffeine),
    )


def _query(drink: Drink, like: Mapping[str, str | None]) -> tuple[str, ...]:
    if drink.name not in like:
        return words(drink.name)
    comparable = like[drink.name]
    return words(comparable) if comparable is not None else ()


def fill_estimates(catalog: Catalog, likes: Likes) -> Catalog:
    """`catalog` with every drink of a `likes` brand re-estimated from the publishing brands.

    Always recomputed from scratch, so running it on an already filled catalog is a no-op.
    """
    return fill_estimates_from(catalog, likes, references(catalog, frozenset(likes)))


def fill_estimates_from(catalog: Catalog, likes: Likes, pool: Sequence[Reference]) -> Catalog:
    """Like `fill_estimates`, with reference cups from another catalog (`catalog-global.json`)."""
    drinks: list[Drink] = []
    for drink in catalog.drinks:
        like = likes.get(drink.brand_id)
        if like is None:
            drinks.append(drink)
            continue
        guess = estimate(_query(drink, like), pool)
        known = guess.sugar_g is not None or guess.caffeine_mg is not None
        servings = tuple(
            serving.model_copy(
                update={
                    "sugar_g": guess.sugar_g,
                    "caffeine_mg": guess.caffeine_mg,
                    "estimated": known,
                }
            )
            for serving in drink.servings
        )
        drinks.append(drink.model_copy(update={"servings": servings}))
    return catalog.model_copy(update={"drinks": tuple(drinks)})


def _has(name: str, found: Sequence[str]) -> bool:
    return any(word in name for word in found)


def _gap_cups(name: str, pools: Sequence[Sequence[Reference]]) -> Mapping[EstimatedSide, GapCups]:
    query = words(name)
    lower = name.lower()
    key = "".join(query)
    sugar: GapCups
    if _has(lower, NO_SUGAR_WORDS):
        sugar = []
    elif _has(key, PLAIN_TEA_WORDS) and not _has(lower, SWEET_WORDS):
        sugar = 0.0
    else:
        sugar = gap_references(query, pools, _sugar, (), ())
    caffeine: GapCups
    if _has(key, CAFFEINE_FREE_WORDS) and not _has(key, CAFFEINE_WORDS):
        caffeine = 0.0
    else:
        caffeine = gap_references(query, pools, _caffeine, CAFFEINE_WORDS, UNSURE_CAFFEINE_KINDS)
    return {"sugar": sugar, "caffeine": caffeine}


def gap_estimate(name: str, pool: Sequence[Reference], foreign: Sequence[Reference]) -> Estimate:
    """Estimates for one cup of a publishing brand's drink named `name` (`fill_gaps`)."""
    cups = _gap_cups(name, (pool, foreign))
    return Estimate(
        sugar_g=gap_value(cups["sugar"], _sugar, None),
        caffeine_mg=gap_value(cups["caffeine"], _caffeine, None),
    )


def _own_sizes(drink: Drink, serving: Serving, side: EstimatedSide) -> float | None:
    """Median per ml of the drink's other published sizes times `serving`'s ml, if both known."""
    if serving.volume_ml is None:
        return None
    rates = [
        value / other.volume_ml
        for other in drink.servings
        if other.id != serving.id
        and other.volume_ml
        and (value := _published(other, side)) is not None
    ]
    return round(statistics.median(rates) * serving.volume_ml, 1) if rates else None


def _shots(serving: Serving) -> int | None:
    return SHOTS.get(serving.size_label.lower())


def _largest(ref: Reference) -> float:
    return max((value for _, value in ref.sizes), default=ref.caffeine_mg or 0.0)


def _gap_caffeine(drink: Drink, serving: Serving, found: GapCups) -> float | None:
    """Caffeine for a blank size from `found` (module doc): shots against the first size, else
    the reference drinks' same size label when the ml is unknown, else ml, else the drink's own
    sugar against its first size up to the median of the reference drinks' largest sizes."""
    first = drink.servings[0]
    if len(drink.servings) == 1:
        return gap_value(found, _caffeine, None)
    shots, first_shots = _shots(serving), _shots(first)
    if shots and first_shots:
        guess = gap_value(found, _caffeine, None)
        return None if guess is None else round(guess * shots / first_shots, 1)
    label = serving.size_label.lower()
    if serving.volume_ml is None and label in SHARED_SIZE_LABELS and not isinstance(found, float):
        same = [value for ref in found for size, value in ref.sizes if size == label]
        if len(same) >= MIN_REFERENCES:
            return round(statistics.median(same), 1)
    guess = gap_value(found, _caffeine, serving.volume_ml)
    own_sugar, first_sugar = _published(serving, "sugar"), _published(first, "sugar")
    if guess is None or serving.volume_ml is not None or not own_sugar or not first_sugar:
        return guess
    scaled = guess * own_sugar / first_sugar
    if not isinstance(found, float):
        scaled = min(scaled, statistics.median(_largest(ref) for ref in found))
    return round(scaled, 1)


def fill_gaps(
    catalog: Catalog,
    skip_brands: frozenset[str],
    pool: Sequence[Reference],
    foreign: Sequence[Reference],
) -> Catalog:
    """`catalog` with the blank sugar and caffeine of publishing brands estimated from `pool`,
    then from `foreign` (another country's cups).

    `skip_brands` are the brands estimated as a whole (`fill_estimates`); the convenience store
    is never filled. Earlier gap estimates count as blank, so a rerun recomputes them.
    """
    drinks: list[Drink] = []
    for drink in catalog.drinks:
        if drink.brand_id in skip_brands or drink.brand_id == CVS_BRAND:
            drinks.append(drink)
            continue
        cups: Mapping[EstimatedSide, GapCups] | None = None
        sized = len(drink.servings) > 1
        servings: list[Serving] = []
        for serving in drink.servings:
            sugar = _published(serving, "sugar")
            caffeine = _published(serving, "caffeine")
            if sugar is not None and caffeine is not None:
                servings.append(serving)
                continue
            cups = cups or _gap_cups(drink.name, (pool, foreign))
            volume = serving.volume_ml if sized else None
            sides: list[EstimatedSide] = []
            if sugar is None and (guess := _own_sizes(drink, serving, "sugar")) is not None:
                sugar = guess
                sides.append("sugar")
            elif sugar is None and (guess := gap_value(cups["sugar"], _sugar, volume)) is not None:
                sugar = guess
                sides.append("sugar")
            if caffeine is None and (guess := _own_sizes(drink, serving, "caffeine")) is not None:
                caffeine = guess
                sides.append("caffeine")
            elif (
                caffeine is None
                and (guess := _gap_caffeine(drink, serving, cups["caffeine"])) is not None
            ):
                caffeine = guess
                sides.append("caffeine")
            servings.append(
                serving.model_copy(
                    update={
                        "sugar_g": sugar,
                        "caffeine_mg": caffeine,
                        "estimated": bool(sides),
                        "estimated_sides": tuple(sides),
                    }
                )
            )
        drinks.append(drink.model_copy(update={"servings": tuple(servings)}))
    return catalog.model_copy(update={"drinks": tuple(drinks)})
