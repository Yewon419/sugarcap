"""Basic (Australia): the English everyday cafe list of `global_basic.py` under its own brand id.

Added 2026-11-28 (SPEC §9.9) so drinks the local brands do not cover, and caffeine where they
publish none, can still be logged. Values come from the Korean catalog like `global-basic`.
"""

from __future__ import annotations

import httpx

from sugarcap_scrape.brands import global_basic
from sugarcap_scrape.models import Brand, RawServing

BRAND = Brand(
    id="au-basic",
    name="Basic",
    serving_note=global_basic.BRAND.serving_note,
    has_size_choice=False,
)

LIKE = global_basic.LIKE


def scrape(_client: httpx.Client) -> list[RawServing]:
    return global_basic.rows(BRAND)
