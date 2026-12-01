"""Caffeine printed on the packs of 편의점 drinks (SPEC §2 편의점, 2026-12-01 대표님).

K-FIND has no caffeine column, so `cvs.py` alone leaves every pack "미공개". Korean law makes
only 고카페인 liquids (0.15 mg/mL or more) print "총카페인 함량 N mg"; other packs print a
number only when the maker chooses to. `cvs_caffeine.jsonl` holds the numbers a maker
published for one product and pack size (label text on its own page or store, a press
release, a 식약처 page), one JSON object per line with the source. Nothing here is
estimated: a product without a published number stays None.

A per-100ml number becomes the pack's number with the pack's own ml, the same single
conversion `cvs.py` makes for sugar. Names match by `slugify`, the key the build groups
drinks by, so a label names the catalog drink even when K-FIND spells one of its packs
differently (코카·콜라 / 코카-콜라).
"""

from __future__ import annotations

import json
from collections.abc import Iterable, Mapping
from pathlib import Path
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

from sugarcap_scrape.ids import slugify
from sugarcap_scrape.models import RawServing
from sugarcap_scrape.parse import ParseError

LABELS = Path(__file__).with_name("cvs_caffeine.jsonl")


class LabelCaffeine(BaseModel):
    """One published caffeine number for a 편의점 product and pack size."""

    model_config = ConfigDict(frozen=True, extra="forbid")

    name: str
    size_label: str
    caffeine_mg: float = Field(ge=0)
    basis: Literal["package", "per100ml"]
    quote: str
    url: str
    source_type: Literal["maker", "maker_store", "press", "mfds", "marketplace"]


def read_labels(path: Path) -> list[LabelCaffeine]:
    """Parse `path`; raises `ParseError` naming the line that is not a valid label."""
    labels: list[LabelCaffeine] = []
    for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
        if not line.strip():
            continue
        try:
            labels.append(LabelCaffeine.model_validate(json.loads(line)))
        except ValueError as exc:
            raise ParseError(f"{path.name}:{number}: {exc}") from exc
    return labels


def pack_caffeine(labels: Iterable[LabelCaffeine]) -> Mapping[tuple[str, str], float]:
    """(name slug, size label) -> caffeine of the whole pack. Raises `ParseError` on conflicts."""
    found: dict[tuple[str, str], float] = {}
    for label in labels:
        if label.basis == "package":
            value = label.caffeine_mg
        else:
            if not label.size_label.endswith("ml"):
                raise ParseError(f"{label.name} {label.size_label}: per-100ml caffeine on a g pack")
            value = round(label.caffeine_mg * float(label.size_label[:-2]) / 100.0, 1)
        key = (slugify(label.name), label.size_label)
        if key in found and found[key] != value:
            raise ParseError(f"{label.name} {label.size_label}: {found[key]} mg and {value} mg")
        found[key] = value
    return found


def with_caffeine(
    servings: Iterable[RawServing], caffeine: Mapping[tuple[str, str], float]
) -> list[RawServing]:
    """`servings` with the published pack caffeine filled in where `caffeine` has the pack."""
    return [
        serving.model_copy(update={"caffeine_mg": value})
        if (value := caffeine.get((slugify(serving.drink_name), serving.size_label))) is not None
        else serving
        for serving in servings
    ]
