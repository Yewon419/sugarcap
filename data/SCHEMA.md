# catalog.json 스키마 (schema_version 3)

> 이 파일은 `data/catalog.json`의 계약서다. 앱이 번들·원격으로 읽는 유일한 데이터 형식.
> 손으로 고치지 않는다. `tools/scrape/`의 파이프라인만 이 파일을 만든다.
> 스펙 본문은 `SPEC.md` §2. 여기는 필드 단위 정의와 불변식만 적는다.

## 생성

```
cd tools\scrape
..\..\.venv\Scripts\python -m sugarcap_scrape.build --out ..\..\data\catalog.json --kfind .raw\kfind_20260828.xlsx
```

`--kfind`는 편의점(`cvs`) 출처인 식약처 K-FIND 가공식품 엑셀이다. 사람이 내려받아 gitignore된
`tools/scrape/.raw/`에 둔다(SPEC §2 편의점 절). 전체 빌드는 이 인자 없이 실행되지 않는다.

미국 카탈로그 `data/catalog-us.json`(SPEC §9.9)은 같은 스키마로 따로 만든다. `--kfind`는 받지 않는다.

```
..\..\.venv\Scripts\python -m sugarcap_scrape.build --country us --out ..\..\data\catalog-us.json
```

대만 카탈로그 `data/catalog-tw.json`(SPEC §9.9 ④)도 같은 방식이다. `caffeine_range`는 대만과 한국 `paulbassett`(디카페인 `10mg이하`)·`baskin`(`5~6` 같은 범위), 호주 `au-starbucks`(`260-360` 같은 구간)가 쓴다.

```
..\..\.venv\Scripts\python -m sugarcap_scrape.build --country tw --out ..\..\data\catalog-tw.json
```

아일랜드·캐나다·영국·호주 카탈로그 `data/catalog-{ie,ca,gb,au}.json`(2026-11-28, SPEC §9.9)도 같은 방식이다. 추정 브랜드는 맨 앞 영어 기본 메뉴(`ie-basic` `ca-basic` `gb-basic` `au-basic`, `global-basic`과 같은 목록·값)뿐이라 `--reference`가 필요하다.

```
..\..\.venv\Scripts\python -m sugarcap_scrape.build --country gb --out ..\..\data\catalog-gb.json --reference ..\..\data\catalog.json --neighbor ..\..\data\catalog-us.json --neighbor ..\..\data\catalog-au.json --neighbor ..\..\data\catalog-ie.json --neighbor ..\..\data\catalog-ca.json
```

영어권 다섯 나라(us·gb·au·ie·ca)는 공개 브랜드 빈칸의 근거로 나머지 네 카탈로그를 `--neighbor`로 하나씩 준다(미국 빌드도 같다). 빠뜨리면 다른 나라 근거로 채운 칸이 빈칸으로 돌아간다(SPEC §2).

그 밖의 지역 카탈로그 `data/catalog-global.json`(2026-11-28)은 `global-basic` 한 브랜드뿐이고, 값은 한국 카탈로그를 근거로 매긴다.

```
..\..\.venv\Scripts\python -m sugarcap_scrape.build --country global --out ..\..\data\catalog-global.json --reference ..\..\data\catalog.json
```

빌더는 쓰기 전에 `sugarcap_scrape.validate.validate()`를 돌린다. 문제가 하나라도 있으면
`INVALID ...`를 찍고 **파일을 쓰지 않은 채 exit 1**. `--only`로 일부 브랜드만 돌릴 때는
카탈로그가 불완전하므로 검증을 건너뛴다(그 산출물은 커밋하지 않는다).

## 최상위

| 필드 | 타입 | 설명 |
|---|---|---|
| `schema_version` | int | 현재 3(`estimated` 추가, 2는 `caffeine_range`). 앱이 읽을 수 있는 버전인지 먼저 확인한다(앱은 1...3). 깨는 변경 시 +1. 한국 카탈로그는 2026-10-31 추정 브랜드 추가로 3, 미국·대만은 2026-11-18 기본 메뉴(`us-basic`·`tw-basic`) 병합으로 3, 그 밖의 지역은 처음부터 3 |
| `built_at` | string | 수집 시각, UTC ISO 8601(초 단위). 설정 화면의 "데이터 갱신 날짜" |
| `brands` | Brand[] | 등록 순서 |
| `drinks` | Drink[] | `(brand_id, 이름 slug, temperature)` 사전순 |

## Brand

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | string | `starbucks` `mega` `compose` `ediya` `paik` `twosome` `hollys` `theventi` `gongcha` `paulbassett` `baskin` `coffeebean` `parisbaguette` `bluebottle` `amasvin` `oozy` `cvs`. 미국·대만·아일랜드·캐나다·영국·호주는 국가 접두어: `us-starbucks` `us-dutchbros`, `tw-cama` `tw-kebuke`, `ie-insomnia`, `ca-starbucks` `ca-boosterjuice`, `gb-caffenero` `gb-pret` `gb-greggs` `gb-timhortons`, `au-starbucks` `au-zarraffas` |
| `name` | string | 그 나라 표시명(한국 = 한국어, 미국·아일랜드·캐나다·영국·호주 = 영어, 대만 = 브랜드 표기) |
| `serving_note` | string | 이 브랜드 수치가 어느 잔 기준인지 한 줄. 상세 화면에 그대로 노출 |
| `has_size_choice` | bool | true면 사이즈 선택 UI를 켠다. 현재 `compose`, `ediya`, `twosome`, `gongcha`, `paulbassett`, `baskin`, `cvs`와 미국·대만 브랜드, 2026-11-28 네 나라 브랜드 중 `gb-pret`을 뺀 전부가 true |

`has_size_choice`가 false인 브랜드의 drink는 serving이 정확히 1개다(검증이 강제).

## Drink

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | string | `{brand_id}:{이름 slug}:{temperature}` |
| `brand_id` | string | Brand.id 참조 |
| `name` | string | 브랜드 표기 그대로(앞뒤 공백 없음) |
| `name_en` | string \| null | 브랜드가 영문명을 주는 경우만 |
| `category` | string | 브랜드의 자체 분류명. 표준화하지 않는다. `cvs`는 K-FIND 대표식품명(`액상커피` `탄산음료` ...) |
| `temperature` | `"hot"` \| `"iced"` \| `"both"` | `both`는 브랜드가 온도를 구분해 게시하지 않았다는 뜻 |
| `liquid_color` | string | 목록 썸네일 액체 색 `#RRGGBB`(대문자). 브랜드 데이터가 아니라 이름·분류 키워드로 고른 표시용 값(`sugarcap_scrape/colors.py`, SPEC §9.7). 항상 있다 |
| `servings` | Serving[] | 최소 1개 |
| `taxonomy` | DrinkTaxonomy \| 없음 | 2026-12-17 선택 키(schema_version은 3 유지, 두 앱 디코더는 모르는 키를 무시한다). 한국 카탈로그의 카페 브랜드(`cvs` 제외)만, 규칙(`sugarcap_scrape/taxonomy.py`)이나 검수값(`data/taxonomy_overrides.json`)으로 붙인 표준 분류. 분류하지 못한 메뉴는 키가 없다. 값 목록과 뜻은 `docs/TAXONOMY.md`, 결정은 SPEC §9.12 |

### DrinkTaxonomy

| 필드 | 타입 | 설명 |
|---|---|---|
| `family` | string | 대분류 11개(`coffee` `tea` `blended` ...). `type`에서 정해진다 |
| `type` | string | 표준 유형(`americano` `flavored_latte` `fruit_tea` ...) |
| `flavors` | string[] \| 없음 | 맛(`vanilla` `strawberry` ...). 비면 키가 없다 |
| `components` | string[] \| 없음 | 구성(`espresso` `milk` `syrup_or_sauce` ...). 비면 키가 없다 |
| `caffeine_source` | string | `coffee` `tea` `coffee_and_tea` `energy` `decaf` `none` |
| `sweetness` | string | `regular` `less_sugar` `zero` `unsweetened` |
| `decaf_of` | string \| 없음 | 이 메뉴가 디카페인 버전일 때 원래 메뉴의 `drink.id`(같은 브랜드) |
| `zero_of` | string \| 없음 | 이 메뉴가 제로 버전일 때 원래 메뉴의 `drink.id`(같은 브랜드) |

태그만 다시 매길 때(규칙·검수값 수정 뒤)는 다시 긁지 않고 `python -m sugarcap_scrape.retag --catalog ..\..\data\catalog.json`, 그 뒤 서명한다.

## Serving

| 필드 | 타입 | 설명 |
|---|---|---|
| `id` | string | `{drink.id}:{사이즈 slug}` |
| `size_label` | string | 브랜드 표기 그대로(`Tall` `레귤러` `라지` `L` `EX` `기본`...). `cvs`는 총내용량(`250ml` `150g`) |
| `volume_ml` | int \| null | 브랜드가 게시한 컵용량. **추정 금지**, 미게시는 null. `cvs`에서 g 표기 제품은 null. 단위 환산만 허용: fl oz 게시(`us-starbucks`)는 × 29.5735 반올림 정수(SPEC §9.9). `us-dutchbros`는 용량 미게시라 전부 null. **미국 밖 oz·fl oz 게시는 환산하지 않고 null**(imperial인지 US인지 불명, 2026-11-28): `ie-insomnia` `gb-pret` `gb-timhortons` `au-zarraffas`(mL 게시 잔은 값 있음)·`au-starbucks` Magic·`ca-boosterjuice` 샷. `au-starbucks` Short는 선택 칸과 영양표의 mL가 다르면 null. `gb-greggs`는 ml로 게시한 1회분 내용량만(g 게시는 null) |
| `sugar_g` | float \| null | null = 브랜드 미공개. `baskin`이 범위(`38~63`)로 게시한 값은 상한, `-`(사이트 정의 "해당없음")는 0. `parisbaguette`의 `100g당` 게시값은 1잔이 아니라 null. `cvs`는 100ml(g)당 값 × 총내용량, 소수 1자리 |
| `caffeine_mg` | float \| null | null = 브랜드 미공개. `gb-*` 넷과 `au-zarraffas`는 항상 null(카페인 미게시). 변형이 있으면 첫 변형 값과 같다. `parisbaguette`는 박스마다 다른 게시값 중 최댓값. `cvs`는 항상 null(출처에 카페인 없음) |
| `caffeine_variants` | CaffeineVariant[] | 원두 선택에 따라 카페인이 갈리는 경우만. 없으면 `[]` |
| `caffeine_range` | CaffeineRange \| 없음 | v2. 브랜드가 카페인을 정확한 값이 아니라 구간으로만 게시한 경우(대만 표시 규정의 `≤100` `101~200` `≥201`, 폴바셋 `10mg이하`, 배스킨라빈스 `5~6`, Starbucks AU `260-360`). 정확한 값이면 키가 없거나 null |
| `estimated` | bool \| 없음 | v3. 참이면 `sugar_g`·`caffeine_mg`는 브랜드 게시값이 아니라 다른 카페 같은 메뉴의 중앙값(SPEC §2 예외, `bluebottle`·`amasvin`·`oozy`·`basic`·`us-basic`·`tw-basic`·`global-basic`·`ie-basic`·`ca-basic`·`gb-basic`·`au-basic`(기본 메뉴)만). 앱은 설정 > 메뉴 상세정보에서만 추정 여부를 보여 준다(2026-12-12, 그 전엔 숫자 앞에 "추정"). 거짓이면 키가 없다

### CaffeineRange

| 필드 | 타입 | 설명 |
|---|---|---|
| `min_mg` | float | 구간 하한(`≤100`은 0) |
| `max_mg` | float \| null | 구간 상한. 열린 구간(`≥201`)은 null |

`caffeine_mg`는 구간의 상한(열린 구간이면 하한)이다. 합계는 이 값으로 세고, 화면은 구간을 그대로 보여 준다.

### CaffeineVariant

| 필드 | 타입 | 설명 |
|---|---|---|
| `label` | string | 브랜드 표기(`시그니처` `다크`) |
| `caffeine_mg` | float | 해당 선택의 카페인 |

현재 더벤티만 사용한다(11 servings).

## 불변식 (`validate.py`가 강제)

1. `brand.id`, `drink.id`, `serving.id`는 전부 유일하다.
2. 모든 `drink.brand_id`는 `brands`에 존재한다.
3. `serving.id == f"{drink.id}:{slugify(size_label)}"` — **id 규칙을 바꾸면 사용자 기록의 참조가 끊긴다.** 바꿔야 하면 SPEC에 마이그레이션 절을 먼저 쓴다(`tools/scrape/sugarcap_scrape/ids.py`가 유일한 정의 지점).
4. `drink.name`은 비어 있지 않고 앞뒤 공백이 없다.
5. 브랜드별 drink 수가 `MIN_DRINKS_PER_BRAND` 이상이다. 파서가 조용히 망가지면 여기서 걸린다.
6. 이상치: `sugar_g <= 200`, `caffeine_mg <= 800`, `20 <= volume_ml <= 1200`. 실제 최대치(138g / 680mg / 990ml)보다 넉넉하다 — 걸리면 신메뉴가 아니라 파싱 버그다. 미국은 당이 상한에 가깝다(Dutch Bros 셰이크 라지 190g, 2026-10-07).
7. `caffeine_variants`가 있으면 `caffeine_mg`는 첫 변형의 값이다.
8. `caffeine_range`가 있으면 구간이 비어 있지 않고(`min_mg <= max_mg`), `caffeine_mg == (max_mg ?? min_mg)`다.
9. `taxonomy`가 있으면 `family`가 `type`의 대분류와 같고, `flavors`·`components`에 중복이 없고, `decaf_of`·`zero_of`는 자기 자신이 아닌 같은 브랜드의 존재하는 `drink.id`다.

## null 값 처리 (앱 규칙)

- `sugar_g == null`, `caffeine_mg == null`은 **"브랜드 미공개"**다. 0이 아니다.
- 합계에는 0으로 더하되, 해당 음료 표시에는 "미공개"를 남긴다. 사용자가 모르고 계산이 틀렸다고 생각하지 않게.
- 주스·에이드·스무디는 카페인을 게시하지 않는 브랜드가 많다. 당 기록이 이 앱의 본체이므로 이런 행을 버리지 않는다.
- 기록(`Entry`)은 기록 시점 값을 스냅샷한다. 카탈로그가 갱신돼도 과거 기록은 변하지 않는다(SPEC §2.2).
