"""Compare two sets of catalogs and write what changed as a Markdown report.

Usage:
    python -m sugarcap_scrape.diff --old <dir> --new <dir> [--out report.md]

Every `catalog*.json` present in either directory is compared by file name. Drinks are matched
by id, cups by serving id (`ids.py`), so a renamed drink shows up as one removed and one added.
Published value changes are listed one by one. Estimated values (`estimate.py`) move together
whenever a reference cup changes, so they are only counted per brand. New drinks of a tagged
brand that `taxonomy.py` could not tag are listed again for `data/taxonomy_overrides.json`.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Literal

from pydantic import BaseModel, ConfigDict

from sugarcap_scrape.models import Catalog, Drink, Serving, Temperature

Field = Literal["sugar_g", "caffeine_mg", "volume_ml"]
FIELDS: tuple[Field, ...] = ("sugar_g", "caffeine_mg", "volume_ml")
FIELD_LABELS: dict[Field, str] = {
    "sugar_g": "당(g)",
    "caffeine_mg": "카페인(mg)",
    "volume_ml": "용량(ml)",
}
# Rows listed per brand and section before the rest is folded into a count (PR body limit).
MAX_ROWS = 40


class DrinkRef(BaseModel):
    model_config = ConfigDict(frozen=True)

    id: str
    name: str


class CupRef(BaseModel):
    model_config = ConfigDict(frozen=True)

    id: str
    drink_name: str
    size_label: str


class ValueChange(BaseModel):
    model_config = ConfigDict(frozen=True)

    serving_id: str
    drink_name: str
    size_label: str
    field: Field
    old: float | None
    new: float | None


class BrandDiff(BaseModel):
    model_config = ConfigDict(frozen=True)

    brand_id: str
    brand_name: str
    added: tuple[DrinkRef, ...]
    untagged_added: tuple[DrinkRef, ...]
    removed: tuple[DrinkRef, ...]
    cups_added: tuple[CupRef, ...]
    cups_removed: tuple[CupRef, ...]
    changed: tuple[ValueChange, ...]
    estimated_changed: int

    def is_empty(self) -> bool:
        return not (
            self.added
            or self.removed
            or self.cups_added
            or self.cups_removed
            or self.changed
            or self.estimated_changed
        )


class CatalogDiff(BaseModel):
    model_config = ConfigDict(frozen=True)

    name: str
    old_built_at: str | None
    new_built_at: str | None
    old_drinks: int
    new_drinks: int
    brands_added: tuple[str, ...]
    brands_removed: tuple[str, ...]
    brands: tuple[BrandDiff, ...]

    def is_empty(self) -> bool:
        return not (self.brands_added or self.brands_removed or self.brands)


def is_estimated(serving: Serving, field: Field) -> bool:
    if not serving.estimated or field == "volume_ml":
        return False
    if not serving.estimated_sides:
        return True
    side = "sugar" if field == "sugar_g" else "caffeine"
    return side in serving.estimated_sides


def _value(serving: Serving, field: Field) -> float | None:
    value = getattr(serving, field)
    return None if value is None else float(value)


def display_name(drink: Drink) -> str:
    """Name with HOT/ICED, since one menu name is often two drinks."""
    if drink.temperature == Temperature.BOTH:
        return drink.name
    return f"{drink.name} ({drink.temperature.value.upper()})"


def _cup(drink: Drink, serving: Serving) -> CupRef:
    return CupRef(id=serving.id, drink_name=display_name(drink), size_label=serving.size_label)


def diff_brand(brand_id: str, brand_name: str, old: list[Drink], new: list[Drink]) -> BrandDiff:
    old_by_id = {drink.id: drink for drink in old}
    new_by_id = {drink.id: drink for drink in new}
    added = tuple(DrinkRef(id=d.id, name=d.name) for d in new if d.id not in old_by_id)
    removed = tuple(DrinkRef(id=d.id, name=d.name) for d in old if d.id not in new_by_id)
    tagged = any(drink.taxonomy is not None for drink in new)
    untagged_added = tuple(ref for ref in added if tagged and new_by_id[ref.id].taxonomy is None)
    cups_added: list[CupRef] = []
    cups_removed: list[CupRef] = []
    changed: list[ValueChange] = []
    estimated_changed = 0
    for drink in new:
        before = old_by_id.get(drink.id)
        if before is None:
            continue
        old_cups = {serving.id: serving for serving in before.servings}
        new_cups = {serving.id: serving for serving in drink.servings}
        cups_added.extend(_cup(drink, s) for s in drink.servings if s.id not in old_cups)
        cups_removed.extend(_cup(before, s) for s in before.servings if s.id not in new_cups)
        for serving in drink.servings:
            previous = old_cups.get(serving.id)
            if previous is None:
                continue
            for field in FIELDS:
                was, now = _value(previous, field), _value(serving, field)
                if was == now:
                    continue
                if is_estimated(previous, field) and is_estimated(serving, field):
                    estimated_changed += 1
                    continue
                changed.append(
                    ValueChange(
                        serving_id=serving.id,
                        drink_name=display_name(drink),
                        size_label=serving.size_label,
                        field=field,
                        old=was,
                        new=now,
                    )
                )
    return BrandDiff(
        brand_id=brand_id,
        brand_name=brand_name,
        added=added,
        untagged_added=untagged_added,
        removed=removed,
        cups_added=tuple(cups_added),
        cups_removed=tuple(cups_removed),
        changed=tuple(changed),
        estimated_changed=estimated_changed,
    )


def diff_catalogs(name: str, old: Catalog | None, new: Catalog | None) -> CatalogDiff:
    old_brands = {b.id: b.name for b in old.brands} if old is not None else {}
    new_brands = {b.id: b.name for b in new.brands} if new is not None else {}
    old_drinks = list(old.drinks) if old is not None else []
    new_drinks = list(new.drinks) if new is not None else []
    names = {**old_brands, **new_brands}
    brands = [
        diff_brand(
            brand_id,
            names[brand_id],
            [d for d in old_drinks if d.brand_id == brand_id],
            [d for d in new_drinks if d.brand_id == brand_id],
        )
        for brand_id in names
    ]
    return CatalogDiff(
        name=name,
        old_built_at=old.built_at if old is not None else None,
        new_built_at=new.built_at if new is not None else None,
        old_drinks=len(old_drinks),
        new_drinks=len(new_drinks),
        brands_added=tuple(b for b in new_brands if b not in old_brands),
        brands_removed=tuple(b for b in old_brands if b not in new_brands),
        brands=tuple(brand for brand in brands if not brand.is_empty()),
    )


def _number(value: float | None) -> str:
    if value is None:
        return "미공개"
    return f"{value:g}"


def _folded(lines: list[str], total: int) -> list[str]:
    if total > MAX_ROWS:
        lines.append(f"- … 외 {total - MAX_ROWS}건")
    return lines


def _brand_section(brand: BrandDiff) -> list[str]:
    lines = [f"#### {brand.brand_name} (`{brand.brand_id}`)"]
    if brand.added:
        lines.append(f"새 메뉴 {len(brand.added)}개")
        lines.extend(f"- {d.name} `{d.id}`" for d in brand.added[:MAX_ROWS])
        _folded(lines, len(brand.added))
    if brand.untagged_added:
        lines.append(
            f"분류 못 한 새 메뉴 {len(brand.untagged_added)}개 (`data/taxonomy_overrides.json`)"
        )
        lines.extend(f"- {d.name} `{d.id}`" for d in brand.untagged_added[:MAX_ROWS])
        _folded(lines, len(brand.untagged_added))
    if brand.removed:
        lines.append(
            f"빠진 메뉴 {len(brand.removed)}개 (즐겨찾기에 있던 사용자는 그 항목이 사라짐)"
        )
        lines.extend(f"- {d.name} `{d.id}`" for d in brand.removed[:MAX_ROWS])
        _folded(lines, len(brand.removed))
    if brand.cups_added:
        lines.append(f"새 사이즈 {len(brand.cups_added)}개")
        lines.extend(f"- {c.drink_name} {c.size_label}" for c in brand.cups_added[:MAX_ROWS])
        _folded(lines, len(brand.cups_added))
    if brand.cups_removed:
        lines.append(f"빠진 사이즈 {len(brand.cups_removed)}개")
        lines.extend(f"- {c.drink_name} {c.size_label}" for c in brand.cups_removed[:MAX_ROWS])
        _folded(lines, len(brand.cups_removed))
    if brand.changed:
        lines.append(f"공개값 변경 {len(brand.changed)}건")
        lines.append("| 메뉴 | 사이즈 | 항목 | 전 | 후 |")
        lines.append("|---|---|---|---|---|")
        lines.extend(
            f"| {c.drink_name} | {c.size_label} | {FIELD_LABELS[c.field]} "
            f"| {_number(c.old)} | {_number(c.new)} |"
            for c in brand.changed[:MAX_ROWS]
        )
        _folded(lines, len(brand.changed))
    if brand.estimated_changed:
        lines.append(f"추정값 변경 {brand.estimated_changed}건 (참고 컵이 바뀌어 같이 움직인 값)")
    return lines


def render_markdown(diffs: list[CatalogDiff]) -> str:
    changed = [diff for diff in diffs if not diff.is_empty()]
    if not changed:
        return "카탈로그 변경 없음.\n"
    lines: list[str] = []
    for diff in changed:
        lines.append(f"### `{diff.name}` 메뉴 {diff.old_drinks} → {diff.new_drinks}")
        lines.append(f"빌드 {diff.old_built_at or '없음'} → {diff.new_built_at or '없음'}")
        if diff.brands_added:
            lines.append("새 브랜드: " + ", ".join(f"`{b}`" for b in diff.brands_added))
        if diff.brands_removed:
            lines.append("빠진 브랜드: " + ", ".join(f"`{b}`" for b in diff.brands_removed))
        for brand in diff.brands:
            lines.append("")
            lines.extend(_brand_section(brand))
        lines.append("")
    return "\n".join(lines)


def _load(path: Path) -> Catalog | None:
    if not path.exists():
        return None
    return Catalog.model_validate(json.loads(path.read_text(encoding="utf-8")))


def diff_dirs(old: Path, new: Path) -> list[CatalogDiff]:
    names = sorted(
        {p.name for p in old.glob("catalog*.json")} | {p.name for p in new.glob("catalog*.json")}
    )
    return [diff_catalogs(name, _load(old / name), _load(new / name)) for name in names]


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--old", type=Path, required=True, help="directory of the old catalogs")
    parser.add_argument("--new", type=Path, required=True, help="directory of the new catalogs")
    parser.add_argument("--out", type=Path, default=None, help="Markdown file (default: stdout)")
    args = parser.parse_args(argv)
    report = render_markdown(diff_dirs(args.old, args.new))
    if args.out is None:
        sys.stdout.write(report)
    else:
        args.out.write_text(report, encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
