"""Fail when a data/catalog*.json lacks a valid signature (CI gate before catalog-live moves)."""

from __future__ import annotations

import argparse
import logging
import sys
from pathlib import Path

from sugarcap_scrape.signing import verify_catalogs

log = logging.getLogger(__name__)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, required=True, help="repo data/ directory")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO)
    for path in verify_catalogs(args.data):
        log.info("verified %s", path.name)
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
