# 슈가캡 (SugarCap) — 리포 규칙

SSOT = `SPEC.md`. 세션 시작 시 SPEC §0·§8·§9부터 읽는다.

## 구조
- `tools/scrape/` — 카탈로그 수집 파이프라인(Python 3.13). 패키지 `sugarcap_scrape`, 브랜드 파서는 `brands/<id>.py`.
- `data/catalog.json` — 앱이 번들·원격 갱신하는 산출물. 손으로 고치지 않는다. 파이프라인으로만 생성.
- iOS 앱은 Phase 1에서 `SugarCap/` 아래 XcodeGen 프로젝트로 추가.
- Android 앱은 `android/`(Kotlin + Compose, SPEC §9.11). 카탈로그는 빌드가 `data/`에서 에셋으로 가져가고 JVM 테스트도 `data/`를 직접 읽는다. 명령: `android/`에서 `./gradlew test assembleDebug`. 한글 경로에서 Gradle이 깨지므로 영문 경로 클론에서 돌린다. 검색 규칙(`brand/DrinkSearch.kt`, `catalog/CatalogIndex.kt`)은 iOS를 옮긴 것이라 바꾸면 양쪽 코드·테스트를 같이 고친다.

## 파이프라인 명령 (전부 `tools/scrape/`에서, venv는 리포 루트 `.venv`)
```
..\..\.venv\Scripts\python -m ruff format . && ..\..\.venv\Scripts\python -m ruff check .
..\..\.venv\Scripts\python -m mypy
..\..\.venv\Scripts\python -m pytest -q            # live 테스트 포함(실사이트 호출)
..\..\.venv\Scripts\python -m sugarcap_scrape.build --out ..\..\data\catalog.json --kfind .raw\kfind_20260828.xlsx
..\..\.venv\Scripts\python -m sugarcap_scrape.build --out ..\..\data\catalog.json --merge ..\..\data\catalog.json --only paulbassett,baskin   # 지정 브랜드만 갈아 끼움
..\..\.venv\Scripts\python -m sugarcap_scrape.build --country us --out ..\..\data\catalog-us.json
..\..\.venv\Scripts\python -m sugarcap_scrape.build --country tw --out ..\..\data\catalog-tw.json
..\..\.venv\Scripts\python -m sugarcap_scrape.build --country global --out ..\..\data\catalog-global.json --reference ..\..\data\catalog.json   # 한국 카탈로그를 바꾸면 같이 다시 돌린다
..\..\.venv\Scripts\python -m sugarcap_scrape.build --country gb --out ..\..\data\catalog-gb.json --merge ..\..\data\catalog-gb.json --only gb-basic --reference ..\..\data\catalog.json   # ie·ca·au도 같다. 한국 카탈로그를 바꾸면 Basic만 다시 매긴다
..\..\.venv\Scripts\python -m sugarcap_scrape.refresh --data ..\..\data --report report.md   # 전 나라 브랜드를 하나씩 merge(편의점 제외), 깨진 브랜드는 실패 목록에 남기고 계속. 서명은 따로
..\..\.venv\Scripts\python -m sugarcap_scrape.retag --catalog ..\..\data\catalog.json   # 분류 규칙·data\taxonomy_overrides.json을 고친 뒤 태그만 다시 매김(한국 빌드는 자동으로 태깅). 그 뒤 서명
..\..\.venv\Scripts\python -m sugarcap_scrape.diff --old <옛 data 폴더> --new ..\..\data   # 새 메뉴·빠진 메뉴·공개값 변경 보고서(Markdown)
..\..\.venv\Scripts\python -m sugarcap_scrape.weekly --repo <이 작업 전용 checkout> --key <개인키>   # refresh + 서명 + catalog/weekly-* PR. 작업 스케줄러 「SugarCap catalog weekly」가 월 06:00에 PROJECT\sugarcap-weekly(전용 worktree)에서 돌린다
# 영어권(us·gb·au·ie·ca) 빌드는 나머지 네 카탈로그를 --neighbor로 하나씩 준다. 빠뜨리면 다른 나라 근거로 채운 빈칸이 지워진다(SPEC §2)
..\..\.venv\Scripts\python -m sugarcap_scrape.sign --key ..\..\..\_keys\슈가캡\catalog-signing-ed25519.pem --data ..\..\data   # 카탈로그를 바꾸면 반드시. .sig를 카탈로그와 같이 커밋(SPEC §2.3)
```
- 카탈로그 서명 개인키는 `PROJECT\_keys\슈가캡\catalog-signing-ed25519.pem`에만 있다. 리포·CI·문서에 넣지 않는다. 서명을 빠뜨리면 `test_signing.py`·`Catalog signature` 워크플로가 실패하고 `promote-catalog`가 catalog-live를 옮기지 않는다.
게이트: ruff·mypy 0 에러 + pytest 통과 전에 "완료" 금지.

## 데이터 규칙 (SPEC §2, 스키마 계약은 `data/SCHEMA.md`)
- 브랜드가 공개한 값만 기록한다. **ml 환산·사이즈 추정 금지.** 예외는 편의점(`cvs`)의 100ml(g)당 값 × 포장 총내용량, 그리고 fl oz로 게시된 용량의 ml 단위 환산(미국, SPEC §9.9)뿐이다.
- 당류·카페인 미공개는 둘 다 `None`으로 남긴다. **행을 드롭하지 않는다**(SPEC §9.2). 당 기록이 본체라 논커피 메뉴를 카페인 결측으로 버리면 안 된다.
- 카탈로그 ID(`brand:drink-slug:temp:size-slug`) 정의는 `sugarcap_scrape/ids.py` 한 곳. 바꾸면 기존 기록의 참조가 끊기니 SPEC에 마이그레이션 절을 먼저 쓴다.
- 빌더는 쓰기 전에 `validate.py`를 돌리고 실패 시 파일을 쓰지 않는다. 새 브랜드를 추가하면 `MIN_DRINKS_PER_BRAND`에도 등록한다.
- 파서는 네트워크(`http.fetch_text`)와 파싱(순수 함수)을 분리한다. 테스트는 실호출(`@pytest.mark.live`) 우선, 목 금지.

## 홍보 문구
- 슈가캡 한줄소개·홍보 문구는 "음료 줄이기는 즐거워야 하니까. 건강 관리를 트렌디하게, 당신을 위한 음료 기록 앱 슈가캡."을 쓴다. "마실 때마다 줄어드는 컵"류는 한줄소개로 쓰지 않는다(대표님 2026-12-14).

## 함정
- Windows 콘솔 한글: 파이썬 실행 시 `PYTHONIOENCODING=utf-8`. 소스 치환에 PowerShell Get/Set-Content 왕복 금지(모지바케).
- 브랜드별 함정은 SPEC §2 표. 이디야 `drink.html` 추천 팝업 값은 플레이스홀더, 메가 카페인 단위 오타("g"), 더벤티 원두별 카페인 2값, 컴포즈 당류 결측, 투썸은 `mo.` 도메인.
- 투썸 상세 페이지는 온도 탭 블록을 두 번 렌더한다. 중복 제거를 빼면 serving이 2배로 만들어져 빌더가 duplicate id로 죽는다.
- 더벤티 상세는 표 헤더(`라지(600ml) 점보(960ml)`)가 아니라 **설명문의 "기준치 : X(Nml) 사이즈 기준"**이 수치의 기준 사이즈다. 헤더 첫 사이즈를 쓰면 아인슈페너류가 틀린다.
- 편의점 출처 K-FIND 엑셀은 사이트가 활용정보 양식(소속·기관유형·목적)을 받은 뒤에 내려준다. 빌더가 받지 않고 사람이 받아 `tools/scrape/.raw/`에 둔다. 서버 연결이 자주 끊겨서 curl은 `-4`와 재시도가 필요했다(2026-10-01). 엑셀 읽기 약 1분.
- K-FIND `데이터생성일자`는 출시일이 아니라 일괄 적재일이다(2019-06-30·2021-06-30 다수). 날짜로 자르면 스테디셀러가 빠진다.
- live 테스트는 실사이트를 전수 호출해 느리다(투썸 약 3분, 더벤티 약 1분). 전체 빌드는 약 12분.
- GitHub 러너(미국 데이터센터 IP)에서는 컴포즈(`Access denied (country US)`)·투썸 403·할리스 타임아웃·더벤티·배스킨·아마스빈·Insomnia(IE)가 막힌다(2026-12-17, 같은 날 로컬 정상). 수집은 CI로 옮기지 않는다. `catalog-weekly.yml`은 수동 점검용.
- UI 테스트는 정리 단계(설정 되돌리기 등)도 대기 + assert로 확인한다. 탭만 하고 넘어가면 실패해도 통과하고, 뒤이은 CI 스크린샷이 오염된 상태로 찍힌다(Phase 2b, 당 기준 100 g이 남은 사례).
- UIKit 외형 설정(`UISegmentedControl.appearance()` 등)을 `App.init`에서 부르면 에셋 `AccentColor`가 안 붙고 앱 전체가 시스템 파랑이 된다(2026-09-26). 첫 화면 `onAppear`에서 부른다. 루트에 `.tint(Color("AccentColor"))`도 걸려 있다.
- UI 테스트는 이름순으로 돌고, 첫 실행(온보딩) 테스트 `testRecording…`이 맨 앞이어야 한다. 새 테스트 이름이 그보다 앞서면(`testOpen…` 등) 온보딩을 먼저 끝내 첫 테스트가 "첫 실행에 온보딩이 없음"으로 죽는다(2026-10-05).
- iOS 26 `confirmationDialog` 안 버튼의 식별자는 두 요소로 잡힌다. UI 테스트에서 `matching(identifier:)` 중 `isHittable`인 것을 골라 누른다. 실패하면 상태(감소 목표 등)가 남아 뒤 테스트까지 연쇄 실패한다.
- 색·레이아웃 변경은 CI 스크린샷을 눈으로 확인한 뒤에 끝낸다. 빌드·테스트 녹색은 색이 틀어진 걸 못 잡는다.
- 모션그래픽(온보딩 릴·로슈카인 소개·먹이기 전환)에는 에어브러시류를 쓰지 않는다: 글로우 box-shadow, 방사형·부드러운 그라데이션 번쩍임, 그라데이션 하늘. 단색 면·또렷한 선만(대표님 2026-09-26 "구려져"). 큰 한글 제목 자간은 -0.02em보다 좁히지 않는다(좁히면 받침·느낌표가 붙는다).
- 축하 연출에 뒤에서 도는 빛살(쐐기 면 회전)을 쓰지 않는다(대표님 2026-11-19 얼리버드 무대 "촌스러움"). 화려함은 무대 크기·방울 동선·폭죽으로 낸다.
- 로슈(당 쪽) 대표색은 흰색이다(대표님 2026-10-27). 로슈의 마음·병뚜껑 선물도 흰색으로 칠하고, 흰 바탕에서 묻히지 않게 흰 테두리 바깥에 옅은 먹색 선을 한 겹 둔다. 당 쪽 배경·접시 사진도 흰색·무채색 계열로 뽑는다. 앱은 `Color.roshuWhite` + 먹색 외곽선(선물 공개·거래 꼬리표 병뚜껑·연타 하트). `sugarPink`는 온보딩 릴·페이월에만 남긴다(대표님 결정). 추이 당 막대(#D23B55)·기준 컵 분홍은 아직 검토 안 함.
- 여러 글자가 든 줄(HStack·VStack)에 `accessibilityIdentifier`를 달면 안쪽 글자마다 같은 식별자가 붙는다. UI 테스트가 줄 수를 5배로 셌다(2026-09-26 하루 기록 시트). 줄에는 `.accessibilityElement(children: .contain)`을 먼저 건다.
- 시각 레퍼런스(스크린샷)를 받으면 대상 부분을 원본 해상도로 잘라 보고 모양·위치·세기를 수치로 잰 뒤 만든다. 축소본만 보고 물리 계산으로 먼저 가면 엇나간다(2026-09-29 로슈 컵 반사: 레퍼런스는 몸통만 있는 옅은 윤곽이었는데 볼록 유리 계산·좌우반전·얼굴까지 넣었다가 되돌림). 로슈 그림자는 대표님 허락으로 에어브러시(부드러운 방사형) 예외.
- 모션그래픽을 시각 t의 순수 함수로 옮길 때 `.position(x: a + b * lerp(...) * sin(.pi * k), ...)`처럼 한 줄에 몰면 "unable to type-check this expression in reasonable time"으로 빌드가 죽는다. 중간값을 `let x: Double = ...`로 쪼개고 `Double.pi`를 쓴다.
- Swift 소스를 셸 heredoc + Python 치환으로 고치면 `\n`·`\(`의 역슬래시가 한 겹 벗겨져 문자열 안에 실제 줄바꿈이 들어간다(2026-10-05 UI 테스트 "unterminated string literal"로 CI 실패). 역슬래시가 든 Swift 문자열은 Edit 도구로 고친다.
- 매 프레임 다시 그리는 뷰(`TimelineView` + `Canvas`, 대기 자세)는 넘기는 중·화면 밖이면 멈춘다. 넘길 때 그리면 컵보다 늦게 따라오고(대표님 2026-09-29), 탭 뒤에서 계속 그리면 UI 테스트가 요소를 못 찾고 타임아웃 난다. 워크플로는 `cancel-in-progress`라 푸시 빌드가 끝난 뒤에 TestFlight를 dispatch한다.
- 카인 동작에 한 바퀴(360도) 이상 도는 회전을 넣지 않는다. 반응·연타·대기 자세·매달리기 전부(대표님 2026-10-06 "절대 넣지 마"). 갸웃처럼 기울였다 돌아오는 건 괜찮다. 유일한 예외는 커피 속 헤엄(swim)의 한 바퀴다(같은 날 대표님이 직접 요청). 다른 동작으로 넓히지 않는다.
- Dutch Bros 영양 PDF는 섹션마다 열 구성이 다르고(프로틴은 카페인 앞에 3열, Myst는 뒤에 2열), 시즌 쪽은 넓은 헤더 아래 12열 행이 섞인다. 열은 헤더 이름으로 찾고, 행 값 수가 헤더와 다르면 기본 12열로 읽는다. 원본 자체가 한 칸 밀린 행(포화지방 > 총지방, 당 > 총탄수, 2026-10-07 Pumpkin Pie Spice Breve 6행)은 당·카페인을 null로 둔다. 같은 음료가 두 섹션에 실리면 첫 번째만 남긴다.
- `colors.py`에 영어 키워드를 넣으면 K-FIND 편의점 제품 중 영문명(`Mango Ice Ade`, `…Blueberry`)의 색이 바뀌어 `test_colors` 회귀가 깨진다. 한국 카탈로그를 다시 빌드하지 않을 거면 그런 단어는 넣지 않는다(`mango`·`blueberry`·`ginger` 보류, `berry`는 `(?<!blue)berry`).
- 영어판(SPEC §9.9): 사용자 문구의 SSOT는 `SugarCap/Resources/Localizable.xcstrings`(원문 ko, 번역 en). 새 문구를 넣으면 en도 같이 넣는다. 키 목록은 CI `localizations` 산출물로 받는다(개발 PC에 Xcode 없음). 시뮬레이터 기본 언어가 영어라 테스트는 스킴 `language: ko`, 스크린샷은 `-AppleLanguages (ko)`로 고정돼 있다. 영어 화면은 `en-*` 스크린샷으로 본다.
- 스크린샷 단계는 UI 테스트가 남긴 SwiftData를 그대로 쓴다. 테스트가 설정을 "원래 값"으로 되돌려도 저장된 값이 생겨 기기 지역 기본값을 덮는다(2026-10-07 메뉴 국가: en_US인데 한국으로 찍힘). 지역·기본값에 기대는 화면은 Debug 전용 `-screenshot…` 인자로 고정한다(`-screenshotMenuCountry us`).
- 대만판(SPEC §9.9 ④): 대만 파서·테스트는 전각 문장부호(`：` `（` `】`)를 그대로 다뤄 ruff RUF001~003을 `pyproject.toml` per-file-ignores로 끈다(`brands/tw_*.py`, `tests/test_tw_*.py`). 다른 파일로 넓히지 않는다.
- `colors.py`에 한자 키워드를 넣을 때도 영어와 같은 함정이 있다. K-FIND에 한자 이름 제품(`宾格瑞草莓牛奶`, `柚子風味乳酸菌飮料`)이 있어 `草莓`·`莓`·`柚`는 넣지 않았다(2026-10-08).
- 可不可(`tw-kebuke`)는 카페인 줄이 【中杯】【大杯】 뒤에 한 번만 나오는 음료가 있다. 그 줄은 마지막 잔이 아니라 음료 전체 값이다(`rows_of`). Cama(`tw-cama`)는 음료 단위 구간보다 `其他資訊`의 사이즈별 값이 우선이고, "최고값·全糖 기준" 안내문이 바뀌면 파서가 거부한다.
- 대만 카페인 구간(`≤100` `101~200` `≥201`)은 schema v2 `caffeine_range`로 싣고, 합계는 상한(열린 구간은 하한)으로 센다. 기록 스냅샷에는 구간을 남기지 않는다.
- 푸시 직후 `gh run list --limit 1`은 같은 커밋의 Dependency Graph 실행(`event: dynamic`, 수 초)을 잡을 수 있다. iOS CI는 `gh run list --workflow iOS`로 고른다(2026-10-08, 엉뚱한 실행을 기다렸다가 아티팩트 없음).
- 스토어 문구(`docs/STORE.md`)를 ASC에 넣기 전에 숫자·브랜드 목록을 현재 카탈로그와 대조한다. 한국어 초안이 감성커피(없음)·8곳 1,300여 개로 남아 있었다(2026-10-09, 실제 9곳 1,455종 + 편의점 17,243종).
- `GeometryReader` 안 `onAppear`에서 읽은 크기·`frame(in: .global)`은 첫 레이아웃 값이라 최종 자리와 다를 수 있다. 다른 레이어로 좌표를 넘길 때는 그 시점 값을 저장하지 말고 `onGeometryChange`로 받은 현재 자리로 매 프레임 계산한다(2026-10-10 선물 열쇠가 화면 왼쪽 위에서 출발, CI 두 바퀴 소모).
- 뷰 `body` 안 인자에 `조건 ? nil : 메서드이름`처럼 옵셔널 클로저 삼항식을 바로 넣으면 컴파일러가 "failed to produce diagnostic for expression"으로 body 전체를 못 푼다(2026-10-12 TrendsView 하루 기록 시트, CI 한 바퀴 소모). `let x: ((T) -> Void)? = ...`로 타입을 적어 따로 뺀다.
- `.padding(.horizontal, -w)`로 넘치게 한 뷰에 `.mask`를 걸면 마스크 칸이 패딩 뒤 크기(원래 칸 폭)라 넘친 부분이 통째로 가려진다(2026-10-24 냅킨 날개가 안 보여 두 장 사이 흰 띠, 빌드 267에 실림). 넓힌 `frame(width:)`에서 마스크를 건 뒤 바깥 `frame`으로 칸 폭을 알린다. 넘기기·겹침 연출은 slide-* 스크린샷으로 실제로 겹쳐 보이는지 확인하고 끝낸다.
- 캐릭터 자세 원화는 캔버스마다 캐릭터 크기가 다르고 앱은 캐릭터당 배율 하나라, 새 자세를 넣으면 `export_ios.py`의 `ART_NORM`에 그 그림 배율도 넣는다(기준 로슈 wave·카인 swim, 작게 그려진 딸기 안기는 키워서 맞춤, 2026-10-24 대표님). 크기는 물건을 색으로 거른 몸 실루엣 면적의 제곱근으로 잰다. `meta.json`의 눈 박스는 대표님이 손으로 찍은 값이라 오차가 커서 크기 기준으로 쓰지 않는다.
- 이 폴더는 여러 세션이 같은 작업 트리를 쓴다. 푸시 직전에 `git log origin/main..main`으로 내 커밋만 앞서 있는지 본다. 남의 로컬 커밋이 섞여 있으면 푸시하지 말고 먼저 묻는다(2026-10-24 다른 세션의 Trade Phase 2를 확인 없이 같이 올림).
- 오늘 화면 사진 칸(`CupView` 안 `CupHero` 등)의 로컬 좌표는 화면 좌표가 아니다(칸 높이 84%, 바닥에서 4% 올림). 안전 영역·상단 버튼과 비교할 때는 `proxy.frame(in: .global).minY`를 더해 화면 좌표로 본다(2026-10-24 머리기사가 자리 부족 판정으로 통째로 숨음).
- SwiftData `ModelContext`는 `ModelContainer`를 붙잡지 않는다. `try ModelContainer(...).mainContext`처럼 컨테이너를 바로 버리면 그 컨텍스트로 저장·조회할 때 테스트 프로세스가 죽는다(2026-10-27 GiftTests가 30초 멈춘 뒤 "Restarting after unexpected exit", CI 한 바퀴 소모). 컨테이너를 `let`으로 받아 둔 뒤 `.mainContext`를 쓴다. 기대값이 바뀐 테스트는 그 규칙을 쓰는 다른 단언(같은 파일 전체)도 같이 고친다.
- CI UI 테스트가 연달아 실패하면 다시 돌리기 전에 원인부터 확정한다(2026-10-28 대표님 "기다리면서 시간 쏟는것보다 원인을 확실히"). 순서: ① 실패 줄(`RecordFlowUITests.swift:N: error`)만 뽑는다. 소스 인용 줄과 섞인다. ② 같은 테스트의 `t =` 단계 간격을 초록 실행과 비교해 느림(러너)인지 논리인지 가른다. ③ `test-results` 산출물의 xcresult `Data/`는 zstd 조각이다. 풀면 앱 로그 원문과 실패 테스트 녹화 mp4가 나온다(`pip install zstandard --target` 임시 폴더). 녹화 프레임으로 화면을 직접 본다.
- 화면 문구는 제목·숫자·단위만 쓴다. 계산 방식 설명("~으로 셌어요", "기록 없는 날은 빠져요"), 숫자를 문장으로 되풀이하는 머리줄("~에 가장 많이 먹었어요"), 각주를 넣지 않는다. 기준값이 필요하면 "하루 기준 50 g"처럼 명사구 한 줄(대표님 2026-10-28 월 통계 "쓸데없는 말 다 빼"). 시안 HTML도 같은 규칙. 예외는 주 축하 화면의 "로슈가/카인이 선물을 챙겨 왔어요." 한 줄뿐이다(대표님 2026-12-10, SPEC §4.9 결정 8). 못 지킨 주 요약에는 넣지 않는다.
- 비스듬한 유리 가장자리 뒤에서 반쪽만 내미는 자세(`behindCup` 빼꼼)는 몸을 유리 기울기만큼 같이 기울인다. 똑바로 세우면 잘리는 세로선이 가장자리와 어긋나 얼굴·눈이 유리 뒤에 숨는다(2026-10-28 로슈 잔 왼쪽 가장자리 약 4.9° → 몸 -5°, 밀어내기 31pt). 수치는 `design/proto/characters.html`(리포 루트에서 `py -m http.server`)로 먼저 맞추고 CI에 올린다.
- 새 잔 세트(거래 상품) 단계 사진은 수면을 잔 높이 기준으로 고정해 뽑는다: 30% = 1/4, 50% = 절반, 80% = 3/4, 100% = 입구 바로 아래(대표님 2026-10-29, 말차·망고·청포도·아인슈페너부터 기준). 아메리카노 원본은 80%가 이미 잔의 약 87%라 100%와 거의 구분이 안 된다. 편집 프롬프트에 "수위는 원본과 같게"만 쓰면 모델이 높이를 안 따라오니 "잔 바닥에서 잔 전체 높이의 N 지점까지만 차 있고 위쪽은 텅 빈 유리잔"처럼 숫자로 쓴다. 수면이 아메리카노와 달라지므로 그 잔의 `CupSetGeometry.liquid`는 사진에서 따로 재서 넣는다(`.icedAmericano` 재사용 금지). 기존 4잔은 그대로 둔다.
- TestFlight `gh workflow run iOS`는 디스패치 직전에 `gh run list --workflow iOS`로 진행 중인 실행이 없는지 본다. 같은 `concurrency` 그룹이라 디스패치가 큐에 들어가는 순간 다른 세션의 푸시 빌드에 취소가 걸리고, 디스패치를 바로 취소해도 되돌릴 수 없다(2026-10-29 다른 세션 스크린샷 빌드를 날려 재실행). 수정 후 다른 커밋을 기다린다면 그 빌드의 마지막 단계 녹색까지 기다린 뒤 디스패치한다. `simctl` 스크린샷은 실행 4초 뒤 찍어서 느린 러너에서는 흰 실행 화면만 찍힐 수 있다. 한 장만 비었으면 코드보다 타이밍을 먼저 의심한다.
- 오늘 화면 큰 숫자(`CupHero`)는 잔 뒤에 선다. 유리는 비치니 유리 선(`rimline-*`)만 숫자를 끊고, 입구 위로 솟거나 입구를 채운 불투명 토핑(과일·잎·크림·시럽)은 숫자를 통째로 가린다(`topping-*`, 대표님 베타 피드백 2026-10-31 빌드 362 "망고랑 이파리 글자 위에", "크림이 글자 위로"). 새 잔 세트를 넣을 때 수면·토핑이 사진 높이 0.33(숫자 바닥)보다 위로 오는 단계가 있으면 `design/assets/cups/make_hero_toppings.py`의 `SETS`에 넣고, 흰 크림 윗면은 색으로 못 잡으니 `SURFACE`에 잰 값을 적는다(크림이 입구 위로 넘친 단계는 입구 타원 가운데가 아니라 뒤 가장자리 값. 윗면 아래 유리 너머 띠도 숫자 바닥까지 덮어야 한다, 빌드 372 프라페 100%. 크림 윗면이 입구 안쪽으로 한 겹 작게 들어간 단계는 입구와 크림 사이 유리 띠로 숫자가 비쳐야 하니 `SURFACE` 대신 `WARM_SURFACE`로 미색 윗면을 색으로 잡는다, 대표님 2026-11-03 아인슈페너 100%). 결과는 원본 사진 위에 겹쳐 보고, 오늘 화면 100%·80% 스크린샷으로 숫자가 토핑 뒤에 숨는지 확인한다. 누끼(`cutout-*`)는 입구에서 토핑을 잘라 먹은 세트가 있어(망고) 누끼만 믿지 않는다. 그 단계에 대기 영상(`CupIdle/*-idle.mp4`)이 있으면 화면에 보이는 건 사진이 아니라 영상이라, 영상 속 토핑이 사진보다 높으면 `VIDEO_STEPS`에 넣어 전 프레임 색 단서를 합친다(빌드 418 글라스 소다 오렌지, 2026-11-06). 시스템 파이썬 3.12(cv2)로 돌린다.
- 사진이 상단 막대 밑까지 깔리는 스크롤 화면은 iOS 26+ 위 가장자리 효과를 끈다(`scrollEdgeEffectHidden(true, for: .top)`, 배포 대상 17이라 `#available` 분기). 빌드 356 월 추이에서 실기기(iOS 27)에 막대 높이 그대로 불투명 흰 띠가 생겼고 모양이 문서의 `hard` 스타일과 같아 이 효과로 보고 껐다(2026-10-31, 실기기 확인 전 추정. 확인되면 이 괄호를 지운다). CI 시뮬레이터(iOS 26)는 옅은 흐림이라 스크린샷으로 못 잡는다. 툴바 배경 `.hidden`만으로는 안 사라진다.
- 베타 피드백 반영은 "가장 최근 빌드"가 아니라 마지막으로 처리한 피드백 이후 전 빌드를 조회한다(ASC API `apps/6814832068/betaFeedbackScreenshotSubmissions?include=build&sort=-createdDate`, 크래시는 `betaFeedbackCrashSubmissions`). 빌드 356의 "상단 하얀 바 제거"가 362 작업 때 빠져 이틀 남아 있었다(2026-10-31). 건마다 스크린샷을 받아 원본 해상도로 보고, 처리한 건은 커밋 메시지에 빌드 번호와 함께 적는다.
- 크림이 입구 위로 높이 솟는 음료는 Seedream 편집이 잔을 바꾼다(넓고 낮게, 각진 잔). 프롬프트가 길수록 심하고 짧게 "컵 안의 음료만 ~로 바꿔줘"가 덜하다. 그래도 수 % 어긋나니 배율 맞추기로 끝내지 말고 잔 안쪽만 아메리카노 잔 옆선에 행마다 옮겨 붙이고 잔 밖은 아메리카노 원본 픽셀을 쓴다. 걸쭉한 불투명 음료(프라페)는 "3/4까지만"을 숫자로 써도 가득 채우거나 잔을 바꾼다. 100% 음료를 눌러 담고 크림을 줄여 얹는 픽셀 합성은 대표님이 "너무 이상함"으로 버렸다. 대신 아메리카노 잔에 음료를 대강 채운 참조를 주고 "실제 카페 메뉴 사진처럼 다시 그려줘, 잔·높이 그대로, 빈 유리는 깨끗"("크림" 단어 없이)으로 받으면 잔과 수위가 유지된다. 단 30%처럼 낮으면 이것도 55~60%로 올리니 생성본 음료를 행마다 옆선에 맞춰 내려 담는다(`regen/make_frappe_v3.py`, 2026-10-31 프라페 v3). 생성본은 아메리카노 같은 단계 원본과 외곽선을 겹쳐 보고(입구 높이·옆선) 받는다.
- 2026-10-31 컴포즈가 `딥라떼`·클라우드 라떼 아이스를 414ml·591ml 상세 페이지 두 개(같은 제목)로 올려 한국 전체 재빌드가 duplicate serving id로 죽었다. 2026-11-01 컴포즈를 `has_size_choice=True`로 바꾸고 페이지가 여럿인 음료만 컵용량을 사이즈 이름으로 붙였다(`compose.label_sizes`, 한 장짜리는 `기본` 그대로라 기존 기록 id 유지). 2026-10-31 메가·더벤티 live 테스트도 사이트 값 변동으로 실패(236≠204.2, 222≠92), Cama는 ParseError.
- TestFlight 디스패치 전에 같은 커밋이 이미 올라갔는지도 본다: `gh run list --workflow iOS --event workflow_dispatch --limit 3 --json headSha,conclusion`. 다른 세션이 같은 커밋(3229646, 빌드 391)을 먼저 올렸는데 `--limit 4` 목록에 안 보여서 중복 디스패치했다가 취소했다(2026-11-04).
- `design/assets/cups/*.py`(cv2) mypy는 리포 `.venv`에 cv2·numpy가 없어 `import-not-found`만 나오고 진짜 오류를 못 본다. `..\..\..\.venv\Scripts\python -m mypy --strict --python-executable <시스템 3.12 python.exe> <파일>`로 돌린다(2026-11-04 `make_condense.py`의 `findTransformECC` 타입 오류가 망고 커밋 때 그냥 지나갔다).
- `git push`도 TestFlight 디스패치와 같은 `ios-main` concurrency 그룹을 탄다. 푸시 직전에도 `gh run list --workflow iOS`로 진행 중인 실행을 보고, 있으면 끝날 때까지 기다리거나 먼저 묻는다(2026-10-31 브랜드 추가 푸시가 다른 세션의 1시간 돌던 Trade 빌드를 취소. 그 커밋은 새 실행에 포함돼 검증은 이어졌다).
- `gh workflow run iOS`는 SHA를 못 박고 디스패치 순간의 `main` HEAD를 올린다. 점검(진행 중 실행·같은 커밋 디스패치 여부·`git fetch` 후 HEAD)과 디스패치를 한 명령 안에서 잇고, 디스패치 직후 `headSha`가 의도한 커밋인지 본다. 2026-11-05 점검과 디스패치를 따로 부른 사이 다른 세션이 6f72a2b를 먼저 올리고(빌드 403) 112f936(미검증)을 푸시해, 엉뚱한 커밋을 디스패치했다가 취소했다.
- 시뮬레이터에서 `AppTransaction.shared`를 부르면 "Sign in to Apple Account" 시스템 창이 떠 그 뒤 CI 스크린샷 전부를 덮는다(2026-11-06, 얼리버드 판정이 들어간 뒤 두 실행 내내 덮였는데 녹색이라 못 봤다). 앱 영수증·StoreKit 계정이 필요한 호출은 `#if DEBUG`에서 부르지 않고 `-screenshot…`류 인자로 정한다. 스크린샷을 받으면 몇 장만이라도 열어 시스템 창이 덮였는지 먼저 본다.
- iOS 26 툴바 항목은 기본으로 공용 유리 배경을 쓴다. 자체 배경이 있는 컨트롤(주/월 토글 등)은 테두리가 두 겹으로 보인다. `ToolbarItem{}.sharedBackgroundVisibility(.hidden)`로 끄는데, 배포 대상 17이라 `ToolbarContentBuilder` 안에서는 `#available`을 못 쓰니 ViewModifier에서 `.toolbar`째 분기한다(2026-11-06 빌드 407 대표님 "주 월 스위치 언제 고쳐줄거임").
- 생성 잔 세트(유리 소다·원두)의 유리 선은 아메리카노 것을 복사하면 안 맞는다(잔이 조금 크고 입구 타원이 더 열림). 단계마다 `regen/align_glass_rim.py`로 그 사진에 맞추고 `--preview` 겹침으로 확인한다. 사진을 다시 뽑으면 이 스크립트와 `make_hero_toppings.py`를 다시 돌리고, 그 사진을 시작·끝 프레임으로 쓴 대기 영상은 더 이상 안 맞는다(2026-11-06).
- 오늘 화면 `.task(id: today)`는 추이·설정을 밀어 넣었다 돌아올 때마다 다시 돈다. 거기서 부르는 Debug `-screenshot…` 주입은 한 실행에 한 번만 하게 막는다. 선물 상자처럼 화면을 잠그는 상태를 새로 만들면, 테스트 전제(상자가 언제 오나)를 코드로 확인하고 정리 단계를 쓴다. 건너뛴 첫 먹이기는 적립이 없어 상자가 안 온다(2026-11-06, CI 두 바퀴를 타이밍 탓으로 돌렸다가 녹화로 확인).
- 참조 사진으로 뽑은 생성 잔도 잔 크기가 참조와 몇 % 다르다. 유리 선만 맞추면 다른 잔과 나란히 볼 때 크기가 어긋나 보인다(2026-11-06 대표님 "여전히 다른데"). 자르기 전에 사진을 참조 누끼 윤곽에 맞춘다(`make_glass_set.py` `FIT`). 세로는 입구 바깥 꼭대기를 직접 재고, 가로는 윤곽을 겹쳐 눈으로 정한다. 기울기 자동 맞춤은 잔 속 내용물에 끌려 쓸 수 없었다(아메리카노끼리 맞춰도 0.97). 대기 영상은 원본에 같은 배율을 건다(`fit_glass_soda_idle.py`).
- XcodeGen은 `entitlements:`의 파일을 `xcodegen generate` 때마다 `properties`로 다시 쓴다. `path`만 두면 빈 dict로 덮인다. 그래서 빌드 453까지 CI의 entitlements 파일이 비어 앱·위젯 모두 App Group 없이 나갔다(리포의 파일 내용은 무시됐다). 앱은 앱 전용 저장소로 조용히 물러나 멀쩡해 보였고, 위젯만 빈 저장소를 봤다(빈 선반·기본 잔·가득 찬 잔, 2026-11-14 대표님 실기기). CI 시뮬레이터에도 App Group이 없었던 게 같은 원인이다. App Store Connect 업로드 검증은 이걸 못 잡는다. entitlements를 바꿀 때는 `project.yml`의 `properties`를 고친다. 무서명 아카이브라 TestFlight 잡의 "아카이브에 entitlements 넣기" 단계도 있어야 한다(빼 보니 App Group이 빠졌다, 2026-11-18). 업로드 전에 로컬 export에서 App Group을 확인해 없으면 멈춘다. 공용 저장소로 옮기는 코드는 `GroupMigration`. SwiftData `ModelConfiguration`의 `groupContainer` 기본값은 `.automatic`이라 App Group이 붙으면 공용 위치를 가리킨다. 앱 전용 위치가 필요하면 `.none`을 적는다(2026-11-15 옛 위치를 기본값으로 잡아 옛 위치와 새 위치가 같은 파일이 됐고, 실행마다 기록이 지워져 CI UI 테스트·스크린샷이 빈 상태로 찍혔다).
- CI 시뮬레이터에 시스템 알림 배너("Ready for Apple Intelligence")가 아무 때나 내려와 위 막대를 덮는다. 그때 뒤로 가기를 누르면 배너가 눌려 설정 앱이 열린다(2026-12-01 c9c08b2 녹화). 뒤로 가기는 `app.tapNavigationBack()`으로 누른다. 저절로 끝나는 영상(온보딩 릴·캐릭터 소개)의 버튼을 누르는 테스트는 `-videoHold YES`로 끝 장면에 멈춰 둔다. 느린 러너는 탭 한 번에 앱이 쉴 때까지 수 초를 기다려서, 그 사이 영상이 끝나 버튼이 사라진다.
