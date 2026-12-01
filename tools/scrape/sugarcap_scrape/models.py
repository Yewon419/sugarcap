"""Data models shared by every brand scraper and the catalog builder.

Raw layer (`RawServing`) is what a brand scraper emits: one row per
(drink, temperature, size) exactly as the brand publishes it. No unit
conversion, no size estimation. The builder turns raw rows into the
catalog layer (`Brand` / `Drink` / `Serving`) consumed by the app.
"""

from __future__ import annotations

from enum import StrEnum
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field


class Temperature(StrEnum):
    HOT = "hot"
    ICED = "iced"
    BOTH = "both"


class CaffeineVariant(BaseModel):
    """Caffeine that depends on a bean/option choice (e.g. TheVenti signature vs dark)."""

    model_config = ConfigDict(frozen=True)

    label: str
    caffeine_mg: float = Field(ge=0)


class CaffeineRange(BaseModel):
    """A caffeine band printed instead of a number (Taiwan: "≦100", "101~200", "≥201" mg per cup).

    `max_mg is None` is an open band ("≥201"). The serving's `caffeine_mg` then holds the
    band's upper bound, or the lower bound for an open band, so totals stay on the
    side a daily cap cares about (SPEC §9.9).
    """

    model_config = ConfigDict(frozen=True)

    min_mg: float = Field(ge=0)
    max_mg: float | None = Field(default=None, gt=0)


class RawServing(BaseModel):
    """One published nutrition row from a brand site.

    `sugar_g is None` / `caffeine_mg is None` mean the brand did not publish
    that value for this row; both are carried through to the catalog so the app
    can say "미공개" instead of hiding the drink. When `caffeine_variants` is
    non-empty, `caffeine_mg` is the first variant's value. When `caffeine_range` is set,
    the brand printed a band, not a number; see `CaffeineRange`.
    """

    model_config = ConfigDict(frozen=True)

    brand_id: str
    drink_name: str
    drink_name_en: str | None = None
    category: str
    temperature: Temperature
    size_label: str
    volume_ml: int | None = Field(default=None, ge=0)
    sugar_g: float | None = Field(default=None, ge=0)
    caffeine_mg: float | None = Field(default=None, ge=0)
    caffeine_variants: tuple[CaffeineVariant, ...] = ()
    caffeine_range: CaffeineRange | None = None
    source_url: str


class Brand(BaseModel):
    model_config = ConfigDict(frozen=True)

    id: str
    name: str
    serving_note: str
    has_size_choice: bool


def _is_false(value: bool) -> bool:
    return not value


def _is_empty(value: tuple[str, ...]) -> bool:
    return not value


EstimatedSide = Literal["sugar", "caffeine"]


class Serving(BaseModel):
    """One published cup. A `None` value is a value the brand does not publish.

    `estimated` marks values the brand never published, filled from other brands' cups
    (`estimate.py`). The key is written only when true, so published cups stay as they were.
    `estimated_sides` names the estimated values when a publishing brand left only some blank
    (`estimate.fill_gaps`); without it an estimated cup is estimated on both sides.
    """

    model_config = ConfigDict(frozen=True)

    id: str
    size_label: str
    volume_ml: int | None
    sugar_g: float | None
    caffeine_mg: float | None
    caffeine_variants: tuple[CaffeineVariant, ...] = ()
    caffeine_range: CaffeineRange | None = None
    estimated: bool = Field(default=False, exclude_if=_is_false)
    estimated_sides: tuple[EstimatedSide, ...] = Field(default=(), exclude_if=_is_empty)


class Drink(BaseModel):
    model_config = ConfigDict(frozen=True)

    id: str
    brand_id: str
    name: str
    name_en: str | None
    category: str
    temperature: Temperature
    # Thumbnail liquid colour guessed from the name (`colors.py`), not brand data.
    liquid_color: str = Field(pattern=r"^#[0-9A-F]{6}$")
    servings: tuple[Serving, ...]


class Catalog(BaseModel):
    model_config = ConfigDict(frozen=True)

    schema_version: int
    built_at: str
    brands: tuple[Brand, ...]
    drinks: tuple[Drink, ...]
