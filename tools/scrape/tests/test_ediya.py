from __future__ import annotations

import pytest

from sugarcap_scrape.brands import ediya
from sugarcap_scrape.http import make_client


def test_amount_in_the_expected_unit_is_read() -> None:
    assert ediya.published_amount("(36g)", "g") == 36.0
    assert ediya.published_amount("(202mg)", "mg") == 202.0


def test_amount_in_another_unit_is_unpublished() -> None:
    assert ediya.published_amount("(486kcal)", "g") is None
    assert ediya.published_amount("(77kcal)", "mg") is None
    assert ediya.published_amount("(3g)", "mg") is None


def test_blank_amount_is_unpublished() -> None:
    assert ediya.published_amount(None, "g") is None


@pytest.mark.live
def test_live_rows_stay_within_cup_limits() -> None:
    with make_client() as client:
        rows = ediya.scrape(client)
    assert len(rows) > 100
    assert all(row.sugar_g is None or row.sugar_g <= 200 for row in rows)
