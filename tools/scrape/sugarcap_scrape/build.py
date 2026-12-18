"""Build a country catalog from every registered brand scraper.

Usage:
    python -m sugarcap_scrape.build --out ../../data/catalog.json --kfind .raw/<가공식품DB>.xlsx
    python -m sugarcap_scrape.build --out ... [--only starbucks,mega] [--kfind ...]
    python -m sugarcap_scrape.build --out ../../data/catalog.json
        --merge ../../data/catalog.json --only paulbassett,baskin
    python -m sugarcap_scrape.build --country us --out ../../data/catalog-us.json
    python -m sugarcap_scrape.build --country tw --out ../../data/catalog-tw.json
    python -m sugarcap_scrape.build --country gb --out ../../data/catalog-gb.json  (also ie, ca, au)
        --reference ../../data/catalog.json
        --neighbor ../../data/catalog-us.json --neighbor ../../data/catalog-au.json ...
    python -m sugarcap_scrape.build --country global --out ../../data/catalog-global.json
        --reference ../../data/catalog.json

`--kfind` is the hand-downloaded K-FIND 가공식품 xlsx behind the `cvs` brand
(see `brands/cvs.py`). A full Korean build requires it so the brand cannot drop out.

Korean catalogs then get `estimate.py` values for the brands that publish none, and every
country but `global` gets its publishing brands' blanks estimated from its own cups, then from
the published cups of each `--neighbor` catalog (the other English-menu countries).
`--country global` (countries without a catalog) has only estimated drinks; their reference
cups come from the Korean catalog given as `--reference`.

Korean cafe drinks (every brand but `cvs`) are tagged by `taxonomy.py` before validation,
with the reviewed tags of `data/taxonomy_overrides.json` taking precedence.

`--merge` re-scrapes only the `--only` brands and swaps them into an existing catalog,
leaving every other brand's drinks untouched. Used when an unrelated brand site broke
and a full rebuild cannot pass. The merged catalog is validated like a full build.
"""

from __future__ import annotations

import argparse
import json
import logging
import sys
from collections import defaultdict
from datetime import UTC, datetime
from pathlib import Path

from sugarcap_scrape.brands import (
    Scraper,
    au_estimated_likes,
    au_registry,
    ca_estimated_likes,
    ca_registry,
    cvs,
    estimated_likes,
    gb_estimated_likes,
    gb_registry,
    global_estimated_likes,
    global_registry,
    ie_estimated_likes,
    ie_registry,
    registry,
    tw_estimated_likes,
    tw_registry,
    us_estimated_likes,
    us_registry,
)
from sugarcap_scrape.colors import liquid_color
from sugarcap_scrape.estimate import fill_estimates, fill_estimates_from, fill_gaps, references
from sugarcap_scrape.http import make_client
from sugarcap_scrape.ids import drink_id, serving_id, slugify
from sugarcap_scrape.models import Brand, Catalog, Drink, RawServing, Serving
from sugarcap_scrape.taxonomy import OVERRIDES, apply_taxonomy, load_overrides
from sugarcap_scrape.validate import validate

# 2: `caffeine_range` on servings (Taiwan caffeine bands, SPEC §9.9).
# 3: `estimated` on servings (brands that publish nothing, SPEC §2).
SCHEMA_VERSION = 3
# Countries whose Basic is the English list valued from the Korean catalog (`--reference`).
ENGLISH_BASIC = ("ie", "ca", "gb", "au", "global")
log = logging.getLogger(__name__)


def drink_key(row: RawServing) -> tuple[str, str, str]:
    return (row.brand_id, slugify(row.drink_name), row.temperature.value)


def group_rows(rows: list[RawServing]) -> list[Drink]:
    """Group raw rows into drinks with one serving per published size."""
    grouped: dict[tuple[str, str, str], list[RawServing]] = defaultdict(list)
    for row in rows:
        grouped[drink_key(row)].append(row)

    drinks: list[Drink] = []
    for (brand_id, _drink_slug, temperature), group in sorted(grouped.items()):
        head = group[0]
        seen: set[str] = set()
        servings: list[Serving] = []
        for row in group:
            sid = serving_id(row)
            if sid in seen:
                raise ValueError(f"duplicate serving id {sid} from {row.source_url}")
            seen.add(sid)
            servings.append(
                Serving(
                    id=sid,
                    size_label=row.size_label,
                    volume_ml=row.volume_ml,
                    sugar_g=row.sugar_g,
                    caffeine_mg=row.caffeine_mg,
                    caffeine_variants=row.caffeine_variants,
                    caffeine_range=row.caffeine_range,
                )
            )
        drinks.append(
            Drink(
                id=drink_id(brand_id, head.drink_name, temperature),
                brand_id=brand_id,
                name=head.drink_name,
                name_en=head.drink_name_en,
                category=head.category,
                temperature=head.temperature,
                liquid_color=liquid_color(head.drink_name, head.category),
                servings=tuple(servings),
            )
        )
    return drinks


def summarize(brand: Brand, rows: list[RawServing]) -> str:
    sugar_missing = sum(1 for row in rows if row.sugar_g is None)
    caffeine_missing = sum(1 for row in rows if row.caffeine_mg is None)
    return (
        f"{brand.id:10s} rows={len(rows):4d} sugar_missing={sugar_missing:4d} "
        f"caffeine_missing={caffeine_missing:4d}"
    )


def _add_brand(
    brand: Brand, rows: list[RawServing], brands: list[Brand], all_rows: list[RawServing]
) -> None:
    if not rows:
        raise RuntimeError(f"{brand.id}: scraper returned zero rows")
    if all(row.caffeine_mg is None for row in rows):
        log.info("%s: no caffeine published for any of %d rows", brand.id, len(rows))
    else:
        for row in rows:
            if row.caffeine_mg is None:
                log.info("%s: no caffeine published for %s", brand.id, row.drink_name)
    print(summarize(brand, rows), file=sys.stderr)
    brands.append(brand)
    all_rows.extend(rows)


def build(
    scrapers: dict[str, tuple[Brand, Scraper]], only: set[str] | None, kfind: Path | None
) -> Catalog:
    brands: list[Brand] = []
    all_rows: list[RawServing] = []
    with make_client() as client:
        for brand_id, (brand, scrape) in scrapers.items():
            if only is not None and brand_id not in only:
                continue
            log.info("scraping %s", brand_id)
            _add_brand(brand, scrape(client), brands, all_rows)
    if kfind is not None and (only is None or cvs.BRAND.id in only):
        log.info("reading %s for %s", kfind, cvs.BRAND.id)
        _add_brand(cvs.BRAND, cvs.scrape(kfind), brands, all_rows)
    return Catalog(
        schema_version=SCHEMA_VERSION,
        built_at=datetime.now(UTC).isoformat(timespec="seconds"),
        brands=tuple(brands),
        drinks=tuple(group_rows(all_rows)),
    )


def merge_catalog(base: Catalog, update: Catalog) -> Catalog:
    """`base` with every brand of `update` replaced (or appended) by `update`'s version."""
    replaced = {brand.id for brand in update.brands}
    fresh = {brand.id: brand for brand in update.brands}
    brands = [fresh.pop(brand.id, brand) for brand in base.brands]
    brands.extend(brand for brand in update.brands if brand.id in fresh)
    kept = [drink for drink in base.drinks if drink.brand_id not in replaced]
    return Catalog(
        schema_version=max(base.schema_version, update.schema_version),
        built_at=update.built_at,
        brands=tuple(brands),
        drinks=(*kept, *update.drinks),
    )


def in_registry_order(catalog: Catalog, registered: list[str]) -> Catalog:
    """Brands in registry order; an unregistered one (`cvs`) stays right after the brand before it.

    A full build already comes out this way; a merge appends new brands at the end, but the
    app's brand grid follows this order (기본 메뉴 is registered first).
    """
    rank = {brand_id: float(index) for index, brand_id in enumerate(registered)}
    keys: dict[str, float] = {}
    previous = -1.0
    for brand in catalog.brands:
        previous = rank.get(brand.id, previous + 0.001)
        keys[brand.id] = previous
    brands = sorted(catalog.brands, key=lambda brand: keys[brand.id])
    return catalog.model_copy(update={"brands": tuple(brands)})


def whole_estimated(catalog: Catalog) -> frozenset[str]:
    """Brands of `catalog` valued by `fill_estimates` (no published side to reference)."""
    return frozenset(
        drink.brand_id
        for drink in catalog.drinks
        if any(serving.estimated and not serving.estimated_sides for serving in drink.servings)
    )


def tag_cafes(catalog: Catalog) -> Catalog:
    """Korean `catalog` with every cafe drink tagged (the convenience store is left out)."""
    cafes = frozenset(brand.id for brand in catalog.brands if brand.id != cvs.BRAND.id)
    return apply_taxonomy(catalog, cafes, load_overrides(OVERRIDES))


def write_catalog(catalog: Catalog, out: Path) -> None:
    out.parent.mkdir(parents=True, exist_ok=True)
    payload = catalog.model_dump(mode="json")
    out.write_text(json.dumps(payload, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument(
        "--country", choices=("kr", "us", "tw", "ie", "ca", "gb", "au", "global"), default="kr"
    )
    parser.add_argument("--only", type=str, default=None, help="comma-separated brand ids")
    parser.add_argument("--kfind", type=Path, default=None, help="K-FIND 가공식품 DB xlsx")
    parser.add_argument(
        "--merge", type=Path, default=None, help="existing catalog to swap --only brands into"
    )
    parser.add_argument(
        "--reference", type=Path, default=None, help="Korean catalog for --country global"
    )
    parser.add_argument(
        "--neighbor",
        type=Path,
        action="append",
        default=[],
        help="another country's catalog whose published cups fill blanks its own cups cannot",
    )
    parser.add_argument("-v", "--verbose", action="store_true")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.DEBUG if args.verbose else logging.INFO)
    only = set(args.only.split(",")) if args.only else None
    if args.merge is not None and only is None:
        parser.error("--merge needs --only")
    if args.country == "kr" and only is None and args.kfind is None:
        parser.error(f"a full build needs --kfind for the {cvs.BRAND.id} brand")
    if args.country != "kr" and args.kfind is not None:
        parser.error("--kfind is the Korean convenience-store source")
    if (args.country in ENGLISH_BASIC) != (args.reference is not None):
        parser.error(f"--reference goes with --country {'|'.join(ENGLISH_BASIC)}, and only there")
    scrapers = {
        "kr": registry,
        "us": us_registry,
        "tw": tw_registry,
        "ie": ie_registry,
        "ca": ca_registry,
        "gb": gb_registry,
        "au": au_registry,
        "global": global_registry,
    }[args.country]()
    catalog = build(scrapers, only, args.kfind)
    if args.merge is not None:
        base = Catalog.model_validate(json.loads(args.merge.read_text(encoding="utf-8")))
        catalog = in_registry_order(merge_catalog(base, catalog), list(scrapers))
    likes = {
        "kr": estimated_likes,
        "us": us_estimated_likes,
        "tw": tw_estimated_likes,
        "ie": ie_estimated_likes,
        "ca": ca_estimated_likes,
        "gb": gb_estimated_likes,
        "au": au_estimated_likes,
        "global": global_estimated_likes,
    }[args.country]()
    if args.reference is None:
        catalog = fill_estimates(catalog, likes)
    else:
        korean = Catalog.model_validate(json.loads(args.reference.read_text(encoding="utf-8")))
        pool = references(korean, frozenset(estimated_likes()))
        catalog = fill_estimates_from(catalog, likes, pool)
    if args.country == "global" and args.neighbor:
        parser.error("--neighbor fills a publishing country's blanks, not --country global")
    if args.country != "global":
        foreign = [
            ref
            for path in args.neighbor
            for neighbor in [Catalog.model_validate(json.loads(path.read_text(encoding="utf-8")))]
            for ref in references(neighbor, whole_estimated(neighbor))
        ]
        catalog = fill_gaps(
            catalog, frozenset(likes), references(catalog, frozenset(likes)), foreign
        )
    if args.country == "kr":
        catalog = tag_cafes(catalog)
    problems = validate(catalog) if only is None or args.merge is not None else []
    if problems:
        for problem in problems:
            print(f"INVALID {problem}", file=sys.stderr)
        print(f"{len(problems)} problems, {args.out} not written", file=sys.stderr)
        return 1
    write_catalog(catalog, args.out)
    print(
        f"wrote {args.out} drinks={len(catalog.drinks)} brands={len(catalog.brands)}",
        file=sys.stderr,
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
