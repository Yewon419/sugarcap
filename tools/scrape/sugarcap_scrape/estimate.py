"""Estimated values for brands that publish no nutrition at all (SPEC §2 exception).

블루보틀 and 아마스빈 publish a menu but no sugar or caffeine. Their drinks get the median of
the same drink at brands that do publish, and the serving is marked `estimated` so the app
prefixes "추정". Nothing here touches a brand that publishes its own values.

Reference cups are the first serving of every drink from a publishing brand, except the
convenience store (packaged goods, not cafe cups) and the estimated brands themselves. A
decaf target is matched against decaf drinks only, any other target against non-decaf only.
공차 sugar is left out: it is published for the 0% sweetness recipe, not the cup people get
by default.

Sugar and caffeine are matched separately; for each, the first level with at least
`MIN_REFERENCES` published values gives the median:
1. the same name, ignoring spaces and temperature words;
2. names containing every word of the query;
3. the same with leading words dropped one at a time ("루이보스 밀크티" -> "밀크티").
No level with enough values leaves that side null (unpublished).

A brand module can replace a drink's query (`LIKE`): a comparable drink for names that do
not say what they are (지브롤터 -> 플랫화이트), or None to leave the drink unestimated.

`fill_gaps` also estimates the blanks a publishing brand left (SPEC §2.1, 2026-12-01), with
stricter matching: the first level with values must agree within `GAP_SPREAD`, or the side
stays blank (a 0 mg and a 93 mg 흑임자 latte say nothing about a third one),
and widening down to one word ("쑥 라떼" -> "라떼") also needs `GAP_MIN_ONE_WORD` cups.
A caffeine reference whose name has a caffeine source the drink's name lacks
(`CAFFEINE_WORDS`: "바나나 라떼" is not "바나나 카페라떼") is left out. Names that say they have
no sugar (`NO_SUGAR_WORDS`) get no sugar estimate.
Only the blank side is filled and named in `estimated_sides`.
"""

from __future__ import annotations

import re
import statistics
from collections.abc import Callable, Iterator, Mapping, Sequence
from dataclasses import dataclass

from sugarcap_scrape.models import Catalog, Drink, EstimatedSide, Serving

CVS_BRAND = "cvs"
ZERO_SWEETNESS_BRANDS = frozenset({"gongcha"})
MIN_REFERENCES = 2
DECAF = "디카페인"
TEMPERATURE_WORDS = frozenset({"아이스", "핫", "ice", "iced", "hot"})
_BRACKETED = re.compile(r"\(.*?\)|\[.*?\]")
GAP_MIN_ONE_WORD = 3
GAP_SPREAD: Mapping[EstimatedSide, float] = {"sugar": 10.0, "caffeine": 20.0}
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

# brand id -> {drink name: comparable drink name, or None for "do not estimate"}
Likes = Mapping[str, Mapping[str, str | None]]


@dataclass(frozen=True)
class Reference:
    key: str
    sugar_g: float | None
    caffeine_mg: float | None


Side = Callable[[Reference], float | None]


@dataclass(frozen=True)
class Estimate:
    sugar_g: float | None
    caffeine_mg: float | None


def words(name: str) -> tuple[str, ...]:
    """Lowercased words of a drink name without bracketed notes or temperature words."""
    plain = _BRACKETED.sub(" ", name).lower()
    return tuple(word for word in plain.split() if word not in TEMPERATURE_WORDS)


def _published(serving: Serving, side: EstimatedSide) -> float | None:
    if side in serving.estimated_sides:
        return None
    return serving.sugar_g if side == "sugar" else serving.caffeine_mg


def references(catalog: Catalog, skip_brands: frozenset[str]) -> list[Reference]:
    """First cups of the publishing brands. Values `fill_gaps` estimated are not references."""
    return [
        Reference(
            key="".join(words(drink.name)),
            sugar_g=None
            if drink.brand_id in ZERO_SWEETNESS_BRANDS
            else _published(drink.servings[0], "sugar"),
            caffeine_mg=_published(drink.servings[0], "caffeine"),
        )
        for drink in catalog.drinks
        if drink.brand_id not in skip_brands and drink.brand_id != CVS_BRAND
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


def _gap_median(
    query: Sequence[str],
    pool: Sequence[Reference],
    side: Side,
    spread: float,
    sources: Sequence[str],
) -> float | None:
    """`_median` for a publishing brand's blank (module doc). References naming one of
    `sources` that the query does not name are left out; the cups used must agree."""
    name = "".join(query)
    extra = [word for word in sources if word not in name]
    for level in levels(query, pool):
        found = [ref for ref in level.references if not any(word in ref.key for word in extra)]
        published = [value for value in map(side, found) if value is not None]
        if len(published) < MIN_REFERENCES:
            continue
        one_word = level.widened is not None and len(level.widened) == 1
        if (one_word and len(published) < GAP_MIN_ONE_WORD) or max(published) - min(
            published
        ) > spread:
            return None
        return round(statistics.median(published), 1)
    return None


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


def gap_estimate(name: str, pool: Sequence[Reference]) -> Estimate:
    """Estimates for a publishing brand's drink named `name` (`fill_gaps`)."""
    query = words(name)
    no_sugar = any(word in name.lower() for word in NO_SUGAR_WORDS)
    return Estimate(
        sugar_g=None if no_sugar else _gap_median(query, pool, _sugar, GAP_SPREAD["sugar"], ()),
        caffeine_mg=_gap_median(query, pool, _caffeine, GAP_SPREAD["caffeine"], CAFFEINE_WORDS),
    )


def _fits(value: float | None, sized: bool) -> bool:
    """A reference is one cup of another brand, so only 0 holds for every size of a drink."""
    return value is not None and (value == 0 or not sized)


def fill_gaps(catalog: Catalog, skip_brands: frozenset[str], pool: Sequence[Reference]) -> Catalog:
    """`catalog` with the blank sugar and caffeine of publishing brands estimated from `pool`.

    `skip_brands` are the brands estimated as a whole (`fill_estimates`); the convenience store
    is never filled. Earlier gap estimates count as blank, so a rerun recomputes them.
    """
    drinks: list[Drink] = []
    for drink in catalog.drinks:
        if drink.brand_id in skip_brands or drink.brand_id == CVS_BRAND:
            drinks.append(drink)
            continue
        guess: Estimate | None = None
        servings: list[Serving] = []
        for serving in drink.servings:
            sugar = _published(serving, "sugar")
            caffeine = _published(serving, "caffeine")
            if sugar is not None and caffeine is not None:
                servings.append(serving)
                continue
            guess = guess or gap_estimate(drink.name, pool)
            sized = len(drink.servings) > 1
            sides: list[EstimatedSide] = []
            if sugar is None and _fits(guess.sugar_g, sized):
                sugar = guess.sugar_g
                sides.append("sugar")
            if caffeine is None and _fits(guess.caffeine_mg, sized):
                caffeine = guess.caffeine_mg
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
