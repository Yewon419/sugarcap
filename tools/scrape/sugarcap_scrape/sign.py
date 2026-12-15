"""Sign every data/catalog*.json with the local private key (never committed, never in CI).

Run after any catalog change, then commit the .sig files with the catalogs.
"""

from __future__ import annotations

import argparse
import logging
import sys
from pathlib import Path

from sugarcap_scrape.signing import load_private_key, sign_catalogs, verify_catalogs

log = logging.getLogger(__name__)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--key", type=Path, required=True, help="Ed25519 private key (PEM)")
    parser.add_argument("--data", type=Path, required=True, help="repo data/ directory")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO)
    written = sign_catalogs(args.data, load_private_key(args.key))
    verify_catalogs(args.data)
    for path in written:
        log.info("signed %s", path.name)
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
