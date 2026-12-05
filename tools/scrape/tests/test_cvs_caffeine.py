from __future__ import annotations

import json
from pathlib import Path

import pytest

from sugarcap_scrape.brands.cvs_caffeine import (
    LABELS,
    LabelCaffeine,
    pack_caffeine,
    read_labels,
    with_caffeine,
)
from sugarcap_scrape.ids import slugify
from sugarcap_scrape.models import RawServing, Temperature
from sugarcap_scrape.parse import ParseError

CATALOG = Path(__file__).resolve().parents[3] / "data" / "catalog.json"


def _label(name: str, size: str, mg: float, basis: str = "package") -> LabelCaffeine:
    return LabelCaffeine.model_validate(
        {
            "name": name,
            "size_label": size,
            "caffeine_mg": mg,
            "basis": basis,
            "quote": f"총 카페인 함량 {mg}mg",
            "url": "https://example.com/p",
            "source_type": "maker",
        }
    )


def _pack(name: str, size: str) -> RawServing:
    return RawServing(
        brand_id="cvs",
        drink_name=name,
        category="액상커피",
        temperature=Temperature.BOTH,
        size_label=size,
        volume_ml=int(size[:-2]),
        sugar_g=1.0,
        source_url="kfind.xlsx#P1",
    )


def test_per_100ml_caffeine_becomes_the_packs() -> None:
    cold = _label("콜드브루", "500ml", 30, "per100ml")
    found = pack_caffeine([cold, _label("라떼", "250ml", 74)])
    assert found == {("콜드브루", "500ml"): 150, ("라떼", "250ml"): 74}


def test_conflicting_labels_for_one_pack_raise() -> None:
    with pytest.raises(ParseError, match="콜드브루 500ml"):
        per_100 = _label("콜드브루", "500ml", 20, "per100ml")
        pack_caffeine([_label("콜드브루", "500ml", 150), per_100])
    assert pack_caffeine([_label("콜드브루", "500ml", 150), _label("콜드브루", "500ml", 150)])


def test_only_the_labelled_pack_gets_caffeine() -> None:
    packs = [_pack("라떼", "250ml"), _pack("라떼", "500ml"), _pack("콜드브루", "500ml")]
    filled = with_caffeine(packs, {("라떼", "250ml"): 74})
    assert [p.caffeine_mg for p in filled] == [74, None, None]


def test_a_label_matches_packs_spelled_differently_in_one_drink() -> None:
    caffeine = pack_caffeine([_label("코카·콜라 제로", "350ml", 0)])
    filled = with_caffeine([_pack("코카-콜라 제로", "350ml")], caffeine)
    assert [p.caffeine_mg for p in filled] == [0]


def test_label_file_lines_are_valid_and_each_matches_a_catalog_pack() -> None:
    labels = read_labels(LABELS)
    caffeine = pack_caffeine(labels)
    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))
    packs = {
        (slugify(drink["name"]), serving["size_label"]): serving["caffeine_mg"]
        for drink in catalog["drinks"]
        if drink["brand_id"] == "cvs"
        for serving in drink["servings"]
    }
    assert {key: packs.get(key, "missing") for key in caffeine} == dict(caffeine)
