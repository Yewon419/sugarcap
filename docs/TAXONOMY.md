# 음료 분류안

> 2026-12-17 대표님 승인(SPEC §9.12). 남은 미결은 §7-6뿐이다. 필드는 구현할 때 `data/SCHEMA.md`에 넣는다(그 전까지 카탈로그·앱은 그대로).
> 쓰임: 기록 탭 검색 개편, "더 가벼운 대안" 추천, 기록 기반 맞춤 추천. 세 기능이 같은 분류를 바닥으로 쓴다.

## 1. 왜 필요한가

- `Drink.category`는 브랜드 자체 분류명이고 표준화하지 않는다(SCHEMA). 스타벅스 "에스프레소"와 메가 "커피"와 폴바셋 "Latte"가 서로 겹치는지 데이터만으로는 모른다.
- 대안 추천은 "같은 종류인데 당·카페인이 더 낮은 것"이라 종류가 같다는 연결이 먼저 있어야 한다.
- 실측(한국 `catalog.json`, origin/main 2026-12-17):

  | 항목 | 값 |
  |---|---|
  | 전체 drink | 19,334 (카페 18개 브랜드 중 `cvs` 제외 2,091 / `cvs` 17,243) |
  | 카페 메뉴 중 이름 키워드 규칙으로 유형이 잡히는 비율 | 약 88% (미분류 244개: 아샷추·한방차·식혜·레드불 부스트·생수 등) |
  | 같은 브랜드·같은 온도의 디카페인 짝 | 166쌍 |
  | 같은 유형 안 당(첫 사이즈) 편차 | 바닐라라떼 15.2~46.0g(21개), 카라멜마키아또 18~42g(17개), 초코류 5~117g(116개), 자몽 0~71g(67개) |
  | `cvs` 탄산음료 중 제로류 | 1,619개 중 275개 |
  | 카페 메뉴 당 미공개 | 52개 |

  편차가 이 정도라 같은 유형 안에서만 골라도 대안이 충분히 나온다.

## 2. 원칙

1. **기존 필드·ID는 그대로.** `category`, `drink.id`, `serving.id`를 바꾸지 않는다. 분류는 `Drink`에 선택 키 `taxonomy`로 붙인다. schema_version은 3을 유지한다(새 키만 더하는 변경이고, 4로 올리면 이미 깔린 앱이 원격 카탈로그를 버린다, SPEC §9.12). 태그가 없는 drink는 키가 없고, 앱은 키가 없으면 분류 기능만 숨긴다.
2. **분류는 drink 단위.** 사이즈(serving)는 이미 drink 아래에 있으므로 따로 분류하지 않는다. 온도는 기존 `temperature`를 그대로 쓴다.
3. **트리 하나가 아니라 여러 축.** 대분류·유형은 하나만, 맛·구성은 여러 개. "바닐라 오트 콜드브루" 같은 조합을 트리로 다 나누면 유형이 폭발한다.
4. **빌드는 결정론.** 빌드할 때 LLM을 부르지 않는다. 태그는 리포 안 파일로 고정하고 빌더는 그 파일과 규칙만 읽는다.
5. **사람이 마지막.** 규칙 → LLM 일괄 제안 → 사람 검수 순서. 검수한 값이 항상 이긴다.

## 3. 축

### 3.1 `family` (대분류, 하나)

| 값 | 표시명 | 예 |
|---|---|---|
| `coffee` | 커피 | 아메리카노, 라떼, 콜드브루, 아인슈페너 |
| `tea` | 티 | 얼그레이, 캐모마일, 유자차, 아이스티 |
| `milk_tea` | 밀크티·티라떼 | 밀크티, 차이라떼, 말차라떼, 버블티 |
| `non_coffee_latte` | 논커피 라떼 | 초코, 고구마, 곡물, 딸기라떼, 스팀 밀크 |
| `blended` | 블렌디드 | 프라페, 프라푸치노, 스무디, 쉐이크, 빙수류 음료 |
| `ade_soda` | 에이드·탄산 | 에이드, 피지오, 리프레셔, 모히또(논알콜), 탄산음료 |
| `juice` | 주스 | 생과일주스, 병주스, 과·채주스 |
| `yogurt` | 요거트·발효 | 요거트 스무디 제외 마시는 요거트, 발효유 |
| `milk` | 우유·두유 | 우유, 가공우유, 두유 |
| `energy` | 에너지 | 에너지드링크, 레드불 부스트 |
| `other` | 기타 | 생수, 탄산수, 식혜, 수정과, 홍삼 |

- 커피가 들어간 블렌디드(모카 프라푸치노)는 `blended`. 커피 여부는 `components`의 `espresso`·`coffee_base`로 따로 안다.
- 아샷추(아이스티+샷)는 `tea` + `components`에 `espresso`. 카페인 출처가 둘이라는 건 구성으로 표현한다.

### 3.2 `type` (표준 유형, 하나)

`family` 아래 고정 목록. 검색 묶음과 대안 후보의 1차 단위다. 초안 목록:

- **coffee**: `americano` 아메리카노 · `espresso` 에스프레소 · `brewed` 드립·브루드 · `cold_brew` 콜드브루 · `cafe_latte` 카페라떼 · `flat_white` 플랫화이트 · `cappuccino` 카푸치노 · `flavored_latte` 향 라떼(바닐라·헤이즐넛·카라멜 등, 맛은 `flavors`) · `caramel_macchiato` 카라멜마키아또 · `mocha` 모카 · `sweet_milk_latte` 돌체·연유라떼 · `cream_coffee` 아인슈페너·크림커피 · `cold_brew_latte` 콜드브루 라떼 · `sparkling_coffee` 커피 에이드·에어로카노 · `instant_coffee` 믹스·달달커피
- **tea**: `hot_tea` 잎차·허브티 · `fruit_tea` 과일청 차(유자·자몽·레몬) · `iced_tea` 아이스티 · `grain_tea` 곡물·한방차(보리·율무·쌍화)
- **milk_tea**: `milk_tea` 밀크티 · `bubble_tea` 버블티 · `chai_latte` 차이라떼 · `matcha_latte` 말차·녹차라떼 · `tea_latte` 그 밖의 티라떼(얼그레이 등)
- **non_coffee_latte**: `chocolate` 초코 · `grain_latte` 고구마·곡물·흑임자 · `fruit_latte` 딸기 등 과일라떼 · `steamed_milk` 스팀 밀크
- **blended**: `coffee_frappe` 커피 프라페 · `non_coffee_frappe` 논커피 프라페 · `smoothie` 과일 스무디 · `yogurt_smoothie` 요거트 스무디 · `shake` 쉐이크
- **ade_soda**: `ade` 에이드 · `refresher` 리프레셔·피지오 · `soda` 탄산음료(`cvs`)
- **juice**: `fresh_juice` 생과일주스 · `bottled_juice` 병·팩 주스
- **yogurt**: `drinking_yogurt` 드링킹 요거트 · `fermented` 발효유·유산균음료
- **milk**: `milk` 우유 · `flavored_milk` 가공우유 · `soy_milk` 두유
- **energy**: `energy_drink` 에너지드링크 · `energy_mix` 에너지 베이스 제조음료
- **other**: `water` 생수·탄산수 · `traditional` 식혜·수정과 · `ginseng` 인삼·홍삼 · `other` 기타

40개 남짓. 향 라떼는 쪼개지 않는다(§7-1 확정).

### 3.3 `flavors` (맛, 여러 개)

고정 목록: `vanilla` `caramel` `hazelnut` `chocolate` `matcha` `strawberry` `grapefruit` `lemon` `yuzu` `peach` `mango` `blueberry` `grape` `apple` `citron`(한라봉·감귤) `mint` `earl_grey` `chamomile` `honey` `brown_sugar` `sweet_potato` `grain` `coconut` `banana` `plum`(매실·자두) … 목록에 없는 맛은 태그 없이 둔다(자유 문자열 금지). 대안 추천의 2순위 기준이다.

### 3.4 `components` (구성, 여러 개)

`espresso` `coffee_base`(드립·콜드브루·인스턴트) `tea_base` `milk` `plant_milk`(오트·두유·아몬드) `syrup_or_sauce` `whipped_cream` `cream_foam`(크림·콜드폼·요거폼) `pearl`(타피오카·젤리) `ice_blended` `fruit_base`(청·퓨레·생과일) `carbonated` `energy_base`

"시럽 빼면 몇 g 줄어든다" 같은 개인 옵션 값은 브랜드가 게시하지 않아서 이번 분류 범위 밖이다. 구성 태그는 "이 음료에 시럽이 들어간다"까지만 말한다.

### 3.5 `caffeine_source` (하나)

`coffee` · `tea` · `coffee_and_tea` · `energy` · `decaf` · `none`. `caffeine_mg`가 null인 메뉴(주스·에이드 다수)에서 "카페인이 없을 것 같다"와 "미공개"를 구분하는 데 쓴다. 화면에는 숫자 대신 이 값을 숫자처럼 보이게 쓰지 않는다(미공개는 계속 미공개로 표시).

### 3.6 `sweetness` (하나)

`regular` · `less_sugar`(저당·라이트) · `zero`(제로·슈가프리·알룰로스) · `unsweetened`(무가당·블랙). 이름 키워드가 근거다. `cvs` 제로 탄산 275개가 여기로 묶인다.

## 4. 관계

그래프 DB는 두지 않는다. 관계는 위 태그에서 계산하거나, 꼭 저장해야 하는 것만 `Drink`에 id로 적는다.

| 관계 | 저장 | 만드는 법 |
|---|---|---|
| 같은 유형 | 계산 | `type` 일치 |
| 비슷한 유형 | 계산 | `family` 일치 + `flavors` 하나 이상 겹침 |
| 디카페인 짝 | 저장 `decaf_of: drink.id` | 같은 브랜드·같은 온도에서 이름의 "디카페인/decaf"만 다른 쌍. 규칙으로 166쌍, 나머지는 검수 |
| 제로 짝 | 저장 `zero_of: drink.id` | `cvs`·카페에서 이름의 "제로/라이트"만 다른 쌍 |
| 사이즈 | 이미 있음 | `servings` |
| 다른 나라 같은 메뉴 | 계산 | 해외 카탈로그에도 같은 `type`을 달면 자동으로 이어진다(2단계, §7) |

## 5. 대안 추천 규칙 (분류를 검증하기 위한 초안)

분류가 이 규칙을 받칠 수 있는지 보려고 적는다. 화면 설계는 별도 승인.

- 대상: 기록하려는(또는 기록한) serving 하나. 비교 기준은 그 음료의 당(카페인 면이면 카페인).
- 후보 순서:
  1. 같은 브랜드 디카페인·제로 짝
  2. 같은 브랜드, 같은 `type`
  3. 같은 브랜드, 비슷한 유형
  4. 다른 브랜드, 같은 `type` (같은 브랜드에 후보가 없을 때만)
- 거르기: 비교 값이 null인 후보 제외. 기준보다 **5g 이상 또는 20% 이상** 낮을 때만(카페인 면은 같은 비율 20%). 같은 온도를 먼저.
- 용량: 둘 다 `volume_ml`이 있으면 100ml당 값으로 순위를 매기고, 화면에는 한 잔 값과 아끼는 양을 보여 준다. 한쪽이라도 null이면 한 잔 값끼리 비교.
- 추정값(`estimated`) 메뉴는 후보에서 뺀다. 아끼는 양을 게시값이 아닌 숫자로 보여 주지 않기 위해서다. 기록하려는 음료 쪽이 추정값이면 대안은 보여 주되 아끼는 양은 표시하지 않는다.

## 6. 만드는 법과 검증

1. **규칙 태깅** (`tools/scrape/sugarcap_scrape/taxonomy.py`): 이름·`category` 키워드 → `family`·`type`·`flavors`·`components`·`sweetness`. `cvs`는 K-FIND 대표식품명 → `family` 대응표가 대부분을 정한다(`탄산음료`→`ade_soda/soda`, `가공우유`→`milk/flavored_milk` 등).
2. **LLM 일괄 제안**: 규칙으로 못 잡은 것(카페 약 244개 + `cvs` 일부)만 한 번 돌려 제안 파일을 만든다. 빌드 때는 부르지 않는다.
3. **검수 파일** `data/taxonomy_overrides.json`: drink.id → 태그. 사람이 확인한 값. 규칙·제안보다 우선.
4. **`validate.py` 추가 검사**: 카페 메뉴는 전부 `family`·`type`이 있다, 값은 고정 목록 안, `decaf_of`·`zero_of` 대상이 존재하고 같은 브랜드다, 브랜드별 미분류 비율 보고.
5. **앱 양쪽**: 분류를 읽는 검색·대안 규칙은 iOS와 Android(`brand/DrinkSearch.kt`, `catalog/CatalogIndex.kt`)에 같이 넣고 같은 테스트 사례를 쓴다.
6. **신메뉴**: 주간 카탈로그 갱신(`feat/catalog-diff`)으로 새 메뉴가 들어오면 규칙이 먼저 태그를 달고, 못 단 메뉴는 diff 보고서에 "미분류"로 올린다. 미분류 메뉴는 앱에서 검색엔 나오고 대안 후보에서만 빠진다(빌드를 막지 않는다).

## 7. 미결 (대표님 결정)

1. ~~`type` 세분도~~ **확정(대표님 2026-12-17): 향 라떼는 `flavored_latte` 한 유형으로 묶는다.** 바닐라·헤이즐넛 등은 `flavors`로만 구분한다.
2. ~~범위~~ **확정(대표님 2026-12-17): 한국 카페 메뉴(`cvs` 제외 2,091개) 먼저.** `cvs` 태깅 시점은 따로 정한다.
3. ~~해외 카탈로그 태깅 시점~~ **확정(대표님 2026-12-17): 한국 카페 다음 단계.** 같은 `type`을 달면 나라끼리 이어진다(§4).
4. ~~대안 임계값·추정값~~ **확정(대표님 2026-12-17): 5g 또는 20%, 추정값 메뉴는 후보에서 제외**(§5).
5. ~~유형 표시명~~ **확정(대표님 2026-12-17): §3의 한국어 이름을 그대로 쓴다.** 영어·대만 표시명은 해외 태깅 때 정한다.
6. LLM 제안 단계에 쓸 모델·예상 비용은 미확인. 규칙 태깅을 구현한 뒤 미분류 건수를 다시 세서 같이 올린다(크레딧·비용은 실행 전 승인).
