"""Re-scrape every country's brands into `data/`, one brand at a time, and report what changed.

Usage:
    python -m sugarcap_scrape.refresh --data ../../data --report report.md

Each brand is swapped in with `build --merge --only <brand>`, so a broken site keeps its old
drinks and is listed under failures instead of stopping the run. Countries go in dependency
order: Korea first (global and the English Basic menus are valued from it), then the rest.
English-menu countries get the other four as `--neighbor`; those are the files as they stand
at that moment, so a neighbor refreshed later in the same run is one week behind.

The convenience store (`cvs`) is not re-read: its K-FIND workbook is downloaded by hand.
Catalogs are not signed here (the key is local only); run `sugarcap_scrape.sign` afterwards.
Exit code 1 when any brand failed; the catalogs of the other brands are written either way.
"""

from __future__ import annotations

import argparse
import logging
import shutil
import sys
import tempfile
from collections.abc import Callable
from pathlib import Path

from pydantic import BaseModel, ConfigDict

from sugarcap_scrape import build
from sugarcap_scrape.brands import (
    Scraper,
    au_registry,
    ca_registry,
    gb_registry,
    global_registry,
    ie_registry,
    registry,
    tw_registry,
    us_registry,
)
from sugarcap_scrape.diff import CatalogDiff, diff_dirs, render_markdown
from sugarcap_scrape.models import Brand

log = logging.getLogger(__name__)

Registry = Callable[[], dict[str, tuple[Brand, Scraper]]]
# Order matters: global and the English Basic menus read the Korean catalog (`--reference`).
COUNTRIES: tuple[tuple[str, Registry], ...] = (
    ("kr", registry),
    ("global", global_registry),
    ("us", us_registry),
    ("tw", tw_registry),
    ("gb", gb_registry),
    ("ie", ie_registry),
    ("ca", ca_registry),
    ("au", au_registry),
)
NEIGHBORS = ("us", "gb", "ie", "ca", "au")


class Failure(BaseModel):
    model_config = ConfigDict(frozen=True)

    country: str
    brand_id: str
    reason: str


def catalog_path(data: Path, country: str) -> Path:
    return data / ("catalog.json" if country == "kr" else f"catalog-{country}.json")


def brand_argv(data: Path, country: str, brand_id: str) -> list[str]:
    out = str(catalog_path(data, country))
    argv = ["--country", country, "--out", out, "--merge", out, "--only", brand_id]
    if country in build.ENGLISH_BASIC:
        argv += ["--reference", str(catalog_path(data, "kr"))]
    if country in NEIGHBORS:
        for other in NEIGHBORS:
            if other != country:
                argv += ["--neighbor", str(catalog_path(data, other))]
    return argv


def refresh_brand(data: Path, country: str, brand_id: str) -> Failure | None:
    argv = brand_argv(data, country, brand_id)
    try:
        code = build.main(argv)
    except Exception as error:
        log.exception("%s %s failed: build %s", country, brand_id, " ".join(argv))
        return Failure(
            country=country, brand_id=brand_id, reason=f"{type(error).__name__}: {error}"
        )
    if code != 0:
        log.error("%s %s failed validation (exit %d)", country, brand_id, code)
        return Failure(
            country=country, brand_id=brand_id, reason=f"validation failed (exit {code})"
        )
    return None


def refresh(data: Path) -> list[Failure]:
    failures: list[Failure] = []
    for country, brands in COUNTRIES:
        for brand_id in brands():
            log.info("refreshing %s %s", country, brand_id)
            failure = refresh_brand(data, country, brand_id)
            if failure is not None:
                failures.append(failure)
    return failures


def render_failures(failures: list[Failure]) -> str:
    if not failures:
        return ""
    lines = [f"### 수집 실패 {len(failures)}개 (이전 메뉴 그대로 둠)"]
    lines.extend(f"- `{f.country}` `{f.brand_id}`: {f.reason}" for f in failures)
    return "\n".join(lines) + "\n\n"


def refresh_and_diff(data: Path) -> tuple[list[Failure], list[CatalogDiff]]:
    """`refresh` plus what it changed in every catalog."""
    with tempfile.TemporaryDirectory() as snapshot:
        before = Path(snapshot)
        for path in data.glob("catalog*.json"):
            shutil.copy2(path, before / path.name)
        failures = refresh(data)
        return failures, diff_dirs(before, data)


def render_report(failures: list[Failure], diffs: list[CatalogDiff]) -> str:
    return render_failures(failures) + render_markdown(diffs)


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, required=True, help="repo data/ directory")
    parser.add_argument("--report", type=Path, required=True, help="Markdown report to write")
    args = parser.parse_args(argv)
    logging.basicConfig(level=logging.INFO)
    failures, diffs = refresh_and_diff(args.data)
    args.report.write_text(render_report(failures, diffs), encoding="utf-8")
    log.info("wrote %s, %d brands failed", args.report, len(failures))
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
