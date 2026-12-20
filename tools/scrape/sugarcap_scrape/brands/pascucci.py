"""파스쿠찌 scraper (drinks only: the 커피 and 음료 menus).

`/product/productList.asp?typeCode=C` lists a category as `a.product[data-productseq]` with the
Korean name in `figcaption h2`. The detail is an HTML fragment from
`POST /product/ajax/productDetail.asp` (`productSeq=N`). Its visible nutrition list is a
placeholder of "-"; the values sit in the inline script that redraws the list when the
`#sizeGubun` select changes, one `if($(this).val() == "REGULAR"){ ... }` branch per size, each a
run of `<p>value<small>unit</small></p>` + `<span>label</span>` pairs (총 내용량, 당, 카페인, ...).
Only the sizes offered in the select are read; the script also carries empty branches.

Serving size is printed in grams (총 내용량), so `volume_ml` stays empty. Hot and iced are
separate products; the iced one carries "아이스" in its name, 커피(HOT) is hot only and
그라니따 is iced only. Bottled 콜드브루 원액 is a concentrate, not a cup, and is skipped.
"""

from __future__ import annotations

import re

import httpx
from bs4 import BeautifulSoup, Tag

from sugarcap_scrape.http import fetch_text
from sugarcap_scrape.models import Brand, RawServing, Temperature
from sugarcap_scrape.parse import ParseError, clean_text, optional_number

BRAND = Brand(
    id="pascucci",
    name="파스쿠찌",
    serving_note="사이즈별 1잔 기준. 파스쿠찌 공식 제품 영양정보 게시값",
    has_size_choice=True,
)

BASE_URL = "https://www.pascucci.co.kr"
LIST_URL = BASE_URL + "/product/productList.asp"
DETAIL_URL = BASE_URL + "/product/ajax/productDetail.asp"

# (typeCode, category as in the site menu). Cakes, food and goods are not scraped.
CATEGORIES = (
    ("00100010", "이탈리안커피"),
    ("00100020", "커피(HOT)"),
    ("00100030", "커피(ICED)"),
    ("00100040", "콜드브루"),
    ("00200010", "시즌음료"),
    ("00200020", "그라니따"),
    ("00200030", "티"),
    ("00200050", "기타음료"),
)
HOT_ONLY_CATEGORIES = frozenset({"커피(HOT)"})
ICED_ONLY_CATEGORIES = frozenset({"커피(ICED)", "그라니따"})
SINGLE_SIZE_BRANCH = "ELSE"
SINGLE_SIZE_LABEL = "기본"
SUGAR = "당"
CAFFEINE = "카페인"

_NOT_A_DRINK = re.compile(r"원액|진액|농축")
_HOT_ONLY_MARK = re.compile(r"\(\s*HOT\s+ONLY\s*\)", re.IGNORECASE)
_BRANCH = re.compile(
    r'\$\(this\)\.val\(\)\s*==\s*"([A-Z]+)"\s*\)\s*\{(.*?)(?=\}\s*else|\$\("\.nutri"\))', re.S
)
_ELSE_BRANCH = re.compile(r'\}\s*else\s*\{(.*?)\$\("\.nutri"\)', re.S)
_PAIR = re.compile(r"<p>\s*(.*?)\s*</p>.*?<span>\s*(.*?)\s*</span>", re.S)


def clean_name(raw: str) -> str:
    """'아이스 카라멜 라떼 <br />마끼아또' -> '아이스 카라멜 라떼 마끼아또'."""
    text = re.sub(r"<br\s*/?>", " ", raw, flags=re.IGNORECASE)
    text = clean_text(_HOT_ONLY_MARK.sub(" ", BeautifulSoup(text, "html.parser").get_text()))
    if not text:
        raise ParseError(f"empty drink name in {raw!r}")
    return text


def is_not_a_drink(name: str) -> bool:
    """Bottled concentrate (콜드브루 원액) is diluted at home, not a cup; `cvs` skips it too."""
    return _NOT_A_DRINK.search(name) is not None


def classify_temperature(raw_name: str, category: str) -> Temperature:
    name = clean_text(re.sub(r"<br\s*/?>", " ", raw_name, flags=re.IGNORECASE))
    if "아이스" in name.split() or name.endswith("아이스티"):
        return Temperature.ICED
    if _HOT_ONLY_MARK.search(name) or category in HOT_ONLY_CATEGORIES:
        return Temperature.HOT
    if category in ICED_ONLY_CATEGORIES:
        return Temperature.ICED
    return Temperature.BOTH


def parse_list(html: str) -> list[tuple[str, str, str | None]]:
    """(productSeq, raw Korean name, English name) per product, in site order."""
    soup = BeautifulSoup(html, "html.parser")
    products: list[tuple[str, str, str | None]] = []
    for link in soup.select("a.product[data-productseq]"):
        title = link.select_one("figcaption h2")
        if title is None:
            raise ParseError(f"product {link.get('data-productseq')} without figcaption h2")
        english = link.select_one("figcaption .titleEng")
        name_en = clean_text(english.get_text()) if english is not None else ""
        products.append((str(link["data-productseq"]), title.decode_contents(), name_en or None))
    return products


def parse_sizes(html: str) -> list[tuple[str, str]]:
    """(option value, label) of the size select, e.g. ("REGULAR", "Regular").

    A one-size drink (에스프레소 솔로) has no select; its values are in the `else` branch.
    """
    select = BeautifulSoup(html, "html.parser").find("select", id="sizeGubun")
    if not isinstance(select, Tag):
        return [(SINGLE_SIZE_BRANCH, SINGLE_SIZE_LABEL)]
    return [
        (str(option["value"]), clean_text(option.get_text()))
        for option in select.find_all("option")
        if isinstance(option, Tag)
    ]


def parse_branches(html: str) -> dict[str, dict[str, str]]:
    """Per size option value, label -> printed value text ("37g", "-")."""
    found = list(_BRANCH.findall(html))
    fallback = _ELSE_BRANCH.search(html)
    if fallback is not None:
        found.append((SINGLE_SIZE_BRANCH, fallback.group(1)))
    branches: dict[str, dict[str, str]] = {}
    for value, body in found:
        markup = re.sub(r'"\s*\+\s*"', "", body)
        pairs: dict[str, str] = {}
        for printed, label in _PAIR.findall(markup):
            pairs[clean_text(label)] = clean_text(re.sub(r"<[^>]+>", "", printed))
        branches[value] = pairs
    return branches


def parse_detail(
    html: str, *, name: str, name_en: str | None, category: str, temperature: Temperature, url: str
) -> list[RawServing]:
    branches = parse_branches(html)
    rows: list[RawServing] = []
    for value, label in parse_sizes(html):
        if value not in branches:
            raise ParseError(f"{name}: size {value} has no nutrition branch ({url})")
        values = branches[value]
        if SUGAR not in values:
            raise ParseError(f"{name}/{label}: no 당 in {sorted(values)} ({url})")
        rows.append(
            RawServing(
                brand_id=BRAND.id,
                drink_name=name,
                drink_name_en=name_en,
                category=category,
                temperature=temperature,
                size_label=label,
                sugar_g=optional_number(values[SUGAR]),
                caffeine_mg=optional_number(values.get(CAFFEINE)),
                source_url=url,
            )
        )
    if not rows:
        raise ParseError(f"{name}: size select has no options ({url})")
    return rows


def scrape(client: httpx.Client) -> list[RawServing]:
    rows: list[RawServing] = []
    for code, category in CATEGORIES:
        products = parse_list(fetch_text(client, LIST_URL, params={"typeCode": code}))
        if not products:
            raise ParseError(f"category {code}: no products at {LIST_URL}")
        for seq, raw_name, name_en in products:
            if is_not_a_drink(clean_name(raw_name)):
                continue
            html = fetch_text(client, DETAIL_URL, method="POST", data={"productSeq": seq})
            rows.extend(
                parse_detail(
                    html,
                    name=clean_name(raw_name),
                    name_en=name_en,
                    category=category,
                    temperature=classify_temperature(raw_name, category),
                    url=f"{LIST_URL}?typeCode={code}&productSeq={seq}",
                )
            )
    return rows
