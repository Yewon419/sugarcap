"""Re-tag the cafe drinks of an existing Korean catalog without scraping again.

Usage:
    python -m sugarcap_scrape.retag --catalog ../../data/catalog.json

Run after editing `taxonomy.py` rules or `data/taxonomy_overrides.json`. Only the `taxonomy`
keys change; the catalog is validated like a build and left unwritten when it fails.
Drinks the rules could not tag are listed on stderr. Sign the catalog afterwards.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from sugarcap_scrape.brands import cvs
from sugarcap_scrape.build import tag_cafes, write_catalog
from sugarcap_scrape.models import Catalog
from sugarcap_scrape.validate import validate


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--catalog", type=Path, required=True, help="Korean catalog.json")
    args = parser.parse_args(argv)
    catalog = tag_cafes(
        Catalog.model_validate(json.loads(args.catalog.read_text(encoding="utf-8")))
    )
    problems = validate(catalog)
    if problems:
        for problem in problems:
            print(f"INVALID {problem}", file=sys.stderr)
        print(f"{len(problems)} problems, {args.catalog} not written", file=sys.stderr)
        return 1
    write_catalog(catalog, args.catalog)
    cafes = [drink for drink in catalog.drinks if drink.brand_id != cvs.BRAND.id]
    missing = [drink for drink in cafes if drink.taxonomy is None]
    for drink in missing:
        print(f"UNTAGGED {drink.id} [{drink.category}]", file=sys.stderr)
    print(f"wrote {args.catalog} cafe drinks={len(cafes)} untagged={len(missing)}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
