"""Brand scraper registry.

Each brand module exposes `BRAND: Brand` and `scrape(client: httpx.Client) -> list[RawServing]`.
"""

from __future__ import annotations

from collections.abc import Callable

import httpx

from sugarcap_scrape.estimate import Likes
from sugarcap_scrape.models import Brand, RawServing

Scraper = Callable[[httpx.Client], list[RawServing]]


def registry() -> dict[str, tuple[Brand, Scraper]]:
    """Import brand modules lazily so one broken module does not block the others at import."""
    from sugarcap_scrape.brands import (
        amasvin,
        banapresso,
        basic,
        baskin,
        bluebottle,
        coffeebean,
        compose,
        ediya,
        gongcha,
        hollys,
        mega,
        oozy,
        paik,
        parisbaguette,
        pascucci,
        paulbassett,
        starbucks,
        theventi,
        twosome,
    )

    modules = (
        basic,
        starbucks,
        mega,
        compose,
        ediya,
        paik,
        twosome,
        hollys,
        theventi,
        gongcha,
        paulbassett,
        baskin,
        coffeebean,
        parisbaguette,
        pascucci,
        banapresso,
        bluebottle,
        amasvin,
        oozy,
    )
    return {module.BRAND.id: (module.BRAND, module.scrape) for module in modules}


def estimated_likes() -> Likes:
    """Korean brands that publish no nutrition, with their comparable-drink overrides."""
    from sugarcap_scrape.brands import amasvin, basic, bluebottle, oozy

    return {
        basic.BRAND.id: basic.LIKE,
        bluebottle.BRAND.id: bluebottle.LIKE,
        amasvin.BRAND.id: amasvin.LIKE,
        oozy.BRAND.id: oozy.LIKE,
    }


def us_registry() -> dict[str, tuple[Brand, Scraper]]:
    """US brands, built into their own `catalog-us.json` (SPEC §9.9)."""
    from sugarcap_scrape.brands import us_basic, us_dutchbros, us_starbucks

    modules = (us_basic, us_starbucks, us_dutchbros)
    return {module.BRAND.id: (module.BRAND, module.scrape) for module in modules}


def us_estimated_likes() -> Likes:
    """US estimated brands: only Basic (`us_basic.py`)."""
    from sugarcap_scrape.brands import us_basic

    return {us_basic.BRAND.id: us_basic.LIKE}


def tw_registry() -> dict[str, tuple[Brand, Scraper]]:
    """Taiwan brands, built into `catalog-tw.json` (SPEC §9.9)."""
    from sugarcap_scrape.brands import tw_basic, tw_cama, tw_kebuke

    modules = (tw_basic, tw_cama, tw_kebuke)
    return {module.BRAND.id: (module.BRAND, module.scrape) for module in modules}


def tw_estimated_likes() -> Likes:
    """Taiwan estimated brands: only 基本 (`tw_basic.py`)."""
    from sugarcap_scrape.brands import tw_basic

    return {tw_basic.BRAND.id: tw_basic.LIKE}


def global_registry() -> dict[str, tuple[Brand, Scraper]]:
    """Everywhere else: only Basic, built into `catalog-global.json` (SPEC §9.9)."""
    from sugarcap_scrape.brands import global_basic

    return {global_basic.BRAND.id: (global_basic.BRAND, global_basic.scrape)}


def global_estimated_likes() -> Likes:
    """Basic (everywhere else), compared against the Korean catalog (`global_basic.py`)."""
    from sugarcap_scrape.brands import global_basic

    return {global_basic.BRAND.id: global_basic.LIKE}


def ie_registry() -> dict[str, tuple[Brand, Scraper]]:
    """Ireland brands, built into `catalog-ie.json` (SPEC §9.9)."""
    from sugarcap_scrape.brands import ie_basic, ie_insomnia

    modules = (ie_basic, ie_insomnia)
    return {module.BRAND.id: (module.BRAND, module.scrape) for module in modules}


def ca_registry() -> dict[str, tuple[Brand, Scraper]]:
    """Canada brands, built into `catalog-ca.json` (SPEC §9.9)."""
    from sugarcap_scrape.brands import ca_basic, ca_boosterjuice, ca_starbucks

    modules = (ca_basic, ca_starbucks, ca_boosterjuice)
    return {module.BRAND.id: (module.BRAND, module.scrape) for module in modules}


def gb_registry() -> dict[str, tuple[Brand, Scraper]]:
    """United Kingdom brands, built into `catalog-gb.json` (SPEC §9.9)."""
    from sugarcap_scrape.brands import (
        gb_basic,
        gb_caffenero,
        gb_greggs,
        gb_pret,
        gb_timhortons,
    )

    modules = (gb_basic, gb_caffenero, gb_pret, gb_greggs, gb_timhortons)
    return {module.BRAND.id: (module.BRAND, module.scrape) for module in modules}


def au_registry() -> dict[str, tuple[Brand, Scraper]]:
    """Australia brands, built into `catalog-au.json` (SPEC §9.9)."""
    from sugarcap_scrape.brands import au_basic, au_starbucks, au_zarraffas

    modules = (au_basic, au_starbucks, au_zarraffas)
    return {module.BRAND.id: (module.BRAND, module.scrape) for module in modules}


def ie_estimated_likes() -> Likes:
    """Ireland estimated brands: only Basic (`ie_basic.py`), compared against the Korean catalog."""
    from sugarcap_scrape.brands import ie_basic

    return {ie_basic.BRAND.id: ie_basic.LIKE}


def ca_estimated_likes() -> Likes:
    """Canada estimated brands: only Basic (`ca_basic.py`), compared against the Korean catalog."""
    from sugarcap_scrape.brands import ca_basic

    return {ca_basic.BRAND.id: ca_basic.LIKE}


def gb_estimated_likes() -> Likes:
    """UK estimated brands: only Basic (`gb_basic.py`), compared against the Korean catalog."""
    from sugarcap_scrape.brands import gb_basic

    return {gb_basic.BRAND.id: gb_basic.LIKE}


def au_estimated_likes() -> Likes:
    """Australia estimated brands: only Basic (`au_basic.py`), valued from the Korean catalog."""
    from sugarcap_scrape.brands import au_basic

    return {au_basic.BRAND.id: au_basic.LIKE}
