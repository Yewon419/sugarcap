from __future__ import annotations

import json
from pathlib import Path

from sugarcap_scrape.build import tag_cafes
from sugarcap_scrape.diff import diff_catalogs, diff_dirs, render_markdown
from sugarcap_scrape.models import Catalog, Drink

DATA = Path(__file__).resolve().parents[3] / "data"


def _taiwan() -> Catalog:
    return Catalog.model_validate(
        json.loads((DATA / "catalog-tw.json").read_text(encoding="utf-8"))
    )


def _published(catalog: Catalog) -> Drink:
    return next(d for d in catalog.drinks if not d.servings[0].estimated and d.servings[0].sugar_g)


def _estimated(catalog: Catalog) -> Drink:
    return next(d for d in catalog.drinks if d.servings[0].estimated)


def test_same_catalog_has_no_changes() -> None:
    old = _taiwan()
    new = old.model_copy(update={"built_at": "later"})
    assert diff_catalogs("catalog-tw.json", old, new).is_empty()
    assert render_markdown([diff_catalogs("catalog-tw.json", old, new)]) == "카탈로그 변경 없음.\n"


def test_added_removed_and_changed_drinks() -> None:
    old = _taiwan()
    kept, guessed = _published(old), _estimated(old)
    gone = next(d for d in old.drinks if d.id not in {kept.id, guessed.id})
    cup = kept.servings[0]
    sweeter = kept.model_copy(
        update={"servings": (cup.model_copy(update={"sugar_g": (cup.sugar_g or 0) + 5}),)}
    )
    guess = guessed.servings[0]
    regussed = guessed.model_copy(
        update={"servings": (guess.model_copy(update={"sugar_g": (guess.sugar_g or 0) + 1}),)}
    )
    fresh = kept.model_copy(update={"id": kept.id + "-new", "name": kept.name + " 新"})
    drinks = [
        {kept.id: sweeter, guessed.id: regussed}.get(d.id, d) for d in old.drinks if d.id != gone.id
    ]
    new = old.model_copy(update={"drinks": (*drinks, fresh)})

    diff = diff_catalogs("catalog-tw.json", old, new)
    by_brand = {b.brand_id: b for b in diff.brands}
    assert [d.id for d in by_brand[gone.brand_id].removed] == [gone.id]
    assert [d.id for d in by_brand[fresh.brand_id].added] == [fresh.id]
    changed = by_brand[kept.brand_id].changed
    assert any(c.serving_id == cup.id and c.field == "sugar_g" for c in changed)
    assert by_brand[guessed.brand_id].estimated_changed >= 1
    assert all(c.serving_id != guess.id for b in diff.brands for c in b.changed)
    report = render_markdown([diff])
    assert "새 메뉴 1개" in report and "빠진 메뉴 1개" in report and "추정값 변경" in report


def test_missing_file_counts_every_drink(tmp_path: Path) -> None:
    (tmp_path / "old").mkdir()
    (tmp_path / "new").mkdir()
    (tmp_path / "new" / "catalog-tw.json").write_text(
        (DATA / "catalog-tw.json").read_text(encoding="utf-8"), encoding="utf-8"
    )
    [diff] = diff_dirs(tmp_path / "old", tmp_path / "new")
    assert diff.old_drinks == 0
    assert diff.new_drinks == len(_taiwan().drinks)
    assert sum(len(b.added) for b in diff.brands) == diff.new_drinks


def test_untagged_new_drink_of_a_tagged_brand_is_listed() -> None:
    old = Catalog.model_validate(json.loads((DATA / "catalog.json").read_text(encoding="utf-8")))
    tagged = tag_cafes(old)
    kept = next(d for d in tagged.drinks if d.taxonomy is not None)
    fresh = kept.model_copy(
        update={"id": kept.id + "-new", "name": "사하라 오아시스", "taxonomy": None}
    )
    new = tagged.model_copy(update={"drinks": (*tagged.drinks, fresh)})

    diff = diff_catalogs("catalog.json", tagged, new)
    [brand] = diff.brands
    assert [d.id for d in brand.untagged_added] == [fresh.id]
    assert "분류 못 한 새 메뉴 1개" in render_markdown([diff])


def test_untagged_brand_reports_no_untagged_section() -> None:
    old = _taiwan()
    kept = _published(old)
    fresh = kept.model_copy(update={"id": kept.id + "-new", "name": kept.name + " 新"})
    new = old.model_copy(update={"drinks": (*old.drinks, fresh)})
    assert all(not b.untagged_added for b in diff_catalogs("tw", old, new).brands)
