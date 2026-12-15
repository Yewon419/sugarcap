# App Store 제출 자료 (Phase 4 초안)

앱 레코드: `슈가캡`, Bundle ID `com.sugarcap.app`, ASC 앱 ID `6814832068`.
이 파일은 초안이다. 확정 전에는 App Store Connect에 그대로 붙여 넣지 말고 대표님이 문구를 한 번 읽는다.
한국어(§1~5)는 2026-10-09 대표님 지시로 ASC API 입력 완료(카페 9곳·편의점 수치로 고친 뒤). 스크린샷·심사 정보는 아직.
2026-11-03 한국 먼저 출시(대표님). §3·§4·§8을 출시 무료 기간 기준(Pro·구매 문구 삭제)과 현재 카탈로그(카페 16곳 2,057종, 편의점 17,243종)로 고쳤다. ASC 반영 전.

## 1. 기본 정보

| 항목 | 값 | 제한 |
|---|---|---|
| 이름 | 슈가캡 | 30자 |
| 부제 | 오늘 마신 당과 카페인 | 30자 |
| 기본 언어 | 한국어 | |
| 카테고리 | 건강 및 피트니스 (2차: 음식 및 음료) | |
| 연령 등급 | 4+ | |
| 가격 | 무료. 출시 무료 기간(SPEC §6, 2026-11-03 대표님)에는 Pro 기능까지 전부 열려 있고 인앱 상품은 심사에 넣지 않는다 | |

영문 병기(`SugarCap`) 여부는 SPEC §9-2로 남아 있다. 이름 칸에 병기하면 30자 안에 들어가지만
검색 노출과 브랜드 인상이 갈리므로 대표님 결정이 필요하다.

## 2. 키워드 (100자, 쉼표 구분, 공백 없이)

```
당,설탕,당류,카페인,커피,음료,기록,다이어트,건강,줄이기,스타벅스,메가커피,컴포즈,이디야,투썸
```

앱 이름과 부제에 이미 들어간 단어는 키워드에 다시 넣지 않아도 검색에 잡힌다.
브랜드명은 상표라 심사에서 걸릴 수 있다. 걸리면 브랜드명을 빼고 일반 단어로 채운다.

## 3. 프로모션 텍스트 (170자, 심사 없이 수정 가능)

ASC 1.1.5 ko에 들어간 값(2026-12-14 대표님 선택). 얼리버드가 끝나면(2027-02-28) 뒤 문장을 뺀다.

```
음료 줄이기는 즐거워야 하니까. 건강 관리를 트렌디하게, 당신을 위한 음료 기록 앱 슈가캡. 2027년 2월 28일까지 시작하시는 분들께는 얼리버드 한정 특별 컵 스킨을 드립니다.
```

## 4. 설명 (4,000자)

```
음료 줄이기는 즐거워야 하니까.
건강 관리를 트렌디하게, 당신을 위한 음료 기록 앱 슈가캡.

■ 마실수록 줄어드는 컵
하루 기준만큼 채워진 컵에서 시작해 마실 때마다 컵이 줄어듭니다. 그날 남은 허용량을 한눈에 확인할 수 있습니다.

■ 메뉴 선택만으로 기록
스타벅스, 메가MGC커피, 컴포즈커피, 빽다방, 이디야커피, 투썸플레이스 등 카페 16곳 메뉴 2,000여 개와 편의점 음료 1만 7천여 개가 들어 있습니다. 수치는 각 브랜드가 공개한 공식 영양 정보를 따르고, 공개되지 않은 값은 비슷한 메뉴로 추정했고, 메뉴마다 공식값인지 추정값인지는 설정 > 메뉴 상세정보에서 볼 수 있습니다. 메뉴에 없는 음료는 직접 입력할 수 있습니다.

■ 컵 곁의 두 친구
하루를 마감하면 그날 남긴 당과 카페인을 친구들에게 줄 수 있습니다. 음료를 많이 남겨줄수록 가까워질 수 있습니다.

■ 단계적인 감량
하루 기준은 직접 설정할 수 있으며(기본 당 50 g, 카페인 400 mg), 몇 주에 걸쳐 단계적으로 낮출 수도 있습니다. 감소 추이는 주간·월간 통계와 홈 화면 위젯에서 확인할 수 있습니다.
```

자동 갱신 구독을 팔면 설명에 갱신·해지 안내와 약관·개인정보 링크가 있어야 심사에서 걸리지 않는다. 출시 무료 기간에는 구매가 없어 빼 두었다. 유료로 바꿀 때 "구입 정보"·이용약관 줄을 다시 넣는다(2026-11-03 이전 판은 git 이력).

## 5. 지원·정책 URL

| 항목 | 값 | 상태 |
|---|---|---|
| 지원 URL | https://sugarcap.vercel.app/ | 배포됨(2026-09-24). `site/index.html` |
| 마케팅 URL | (선택) | |
| 개인정보처리방침 URL | https://sugarcap.vercel.app/privacy/ | 배포됨(2026-09-24). `site/privacy/index.html` |

`site/`는 Vercel 프로젝트 `sugarcap`(팀 yewon419s-projects)에 정적 배포한다. 갱신은 `site/`에서
`npx vercel --prod --yes`. git 자동 배포는 안 걸려 있다. 카탈로그 원격 갱신(SPEC §2.3)도 같은 호스팅을 쓴다.

## 6. 앱 개인정보(App Privacy) 문항

1.1.3부터 선택 동의(SPEC §9.10, `docs/CONSENT.md`)를 한 이용자의 이용 기록을 TelemetryDeck으로 보낸다. 문항에는 이렇게 답한다.

| 질문 | 답 |
|---|---|
| 이 앱이 데이터를 수집합니까? | **예** |
| 건강 및 피트니스 > 건강 | 사용자와 연결 안 됨 · 추적 안 함 · 목적: 분석 |
| 사용 데이터 > 제품 상호작용 | 사용자와 연결 안 됨 · 추적 안 함 · 목적: 분석 |
| 검색 기록 > 검색 기록 | 사용자와 연결 안 됨 · 추적 안 함 · 목적: 분석 |
| 식별자 > 기기 ID | 사용자와 연결 안 됨 · 추적 안 함 · 목적: 분석 |
| 추적(App Tracking Transparency) | 하지 않음 → `NSUserTrackingUsageDescription` 불필요 |

근거:
- 건강: 음료 기록(메뉴·잔 수·요일·시간대)이 Apple의 "기타 사용자 제공 건강 데이터"에 드는지 문서가 단정하지 않아 보수적으로 신고한다(SPEC §9.10). 주간 당·카페인 변화율(`weekly_change`, 동의서 개정판)도 같은 칸에 든다. 식별값 없이 보내 "연결 안 됨"은 그대로라 문항 답은 바뀌지 않는다.
- 제품 상호작용: 온보딩 완료·기록 경로·마감·페이월 결과 같은 퍼널 이벤트.
- 검색 기록: 결과가 0개였던 검색어(`search_failed`, 20자까지, 전화번호·이메일로 보이는 글은 거름). Apple 정의 "Information about searches performed in the app"(App Privacy Details, Browsing History 아래 Search History, 2026-11-25 확인)에 그대로 든다.
- 기기 ID: 설치 때 만든 무작위 값을 해시해 보낸다. TelemetryDeck 안내(https://telemetrydeck.com/docs/articles/apple-app-privacy, 2024-02-27 수정)가 사용자 식별값을 따로 넣지 않는 기본 설정을 "식별자 > 기기 ID · 연결 안 됨 · 추적 안 함 · 분석"으로 답하라고 한다.
- 연결 안 됨 조건: 이름·연락처·계정이 없고, 음료 기록에는 식별값을 붙이지 않으며, 받은 뒤 다른 데이터와 결합하지 않는다.
- SDK는 넣지 않았다. 앱이 `nom.telemetrydeck.com`으로 직접 보낸다(`Sources/Usage/UsageReporter.swift`). 그래도 받는 곳이 제3자라 위 신고 대상이다.
- 동의하지 않은 이용자는 아무것도 보내지 않지만, Apple 신고는 선택 수집도 수집으로 본다.
- 개인정보처리방침(`site/privacy/` 3개 언어판) §2와 내용이 같아야 한다. 한쪽을 바꾸면 다른 쪽도 바꾼다.

## 7. 연령 등급 문항

전 항목 "없음"으로 답하면 4+가 나온다. 술·담배·약물 묘사 없음, 의학·치료 정보 없음, 사용자 생성 콘텐츠 없음,
웹 브라우징 없음, 도박 없음.

주의: 앱이 의학적 조언을 한다고 읽히면 심사와 등급이 달라진다. 화면 문구는 "권고 기준"만 적고
진단·치료·효능을 말하지 않는다.

## 8. 심사 정보

- 데모 계정: 불필요(로그인 없음).
- 연락처: 대표님 이름·전화·이메일.
- 심사 메모(초안):
  ```
  계정과 서버가 없는 로컬 기록 앱입니다. 모든 기능은 로그인 없이 바로 쓸 수 있습니다.
  카페 메뉴의 당·카페인 수치는 각 브랜드가 공식 홈페이지에 공개한 값을 그대로 옮긴 것이며,
  브랜드가 공개하지 않은 값은 비슷한 메뉴로 추정했습니다. 어느 값이 추정인지는 설정 > 메뉴 상세정보에서 확인할 수 있습니다.
  앱 내 구입은 없습니다. 모든 기능이 무료로 열려 있습니다.
  ```

## 9. 스크린샷

CI(`Store screenshots` 워크플로, 수동 실행 `gh workflow run "Store screenshots" --ref main`)가 6.9인치 시뮬레이터로 찍어 `store-screenshots` 아티팩트로 올린다. 2026-10-13까지는 `iOS` 워크플로가 푸시마다 찍었다.
데모 기록이 들어간 상태로 찍히며, 그 데이터는 Debug 빌드 전용 코드(`DemoData`)라 출시 빌드에는 없다.

| 파일 | 화면 |
|---|---|
| `01-today.png` | 오늘 화면(컵이 절반쯤 줄어든 상태) |
| `02-trends.png` | 추이 |
| `03-feeding.png` | 오늘 마감·먹이기 |
| `04-paywall.png` | 슈가캡 Pro. 출시 무료 기간에는 올리지 않는다 |

App Store는 6.9인치 세트 하나면 나머지 크기를 자동으로 채운다.
문구를 얹은 마케팅용 이미지가 필요하면 이 원본 위에 따로 만든다.

## 10. 제출 전 체크리스트

- [x] 인앱 구매 상품 2개 등록 + "제출 준비 중" 상태 (`com.sugarcap.app.pro.yearly` ASC 6815455990, `com.sugarcap.app.pro.lifetime` ASC 6815458455). 2026-09-24 가격(₩9,900 / ₩29,000, 기준 KRW)·판매 지역 175개·한국어 현지화·심사용 스크린샷(페이월)·심사 메모까지 채움. **"심사에 추가"는 아직 안 누름** — 첫 구독·첫 비소모성 상품은 새 앱 버전과 함께 제출해야 하므로 1.0 제출 때 같이 누른다. **2026-10-31 가격 변경**(ASC API, 조회로 확인): 연간 ₩20,000·$19.99(175개 지역, 한국 가격 환산 + 미국 수동), 평생 ₩30,000·$29.99(기준 KOR, 미국 수동). 연간에 7일 무료 체험(FREE_TRIAL·ONE_WEEK) 175개 지역 등록. 심사용 페이월 스크린샷은 옛 가격 화면이라 제출 전에 바꿔야 한다.
- [x] 구독 그룹 `SugarCap Pro`(ID 22409029) + 한국어 표시 이름 "슈가캡 Pro" (2026-09-24)
- [ ] 샌드박스 계정으로 구매·복원 확인 (SPEC §8 Phase 3 게이트)
- [x] 개인정보처리방침 URL 열림 확인 (2026-09-24, 200)
- [x] 지원 URL 열림 확인 (2026-09-24, 200)
- [ ] 스크린샷 5장 업로드
- [ ] 앱 개인정보 문항 제출(1.1.3 심사 전 §6대로 "예"로 다시 제출)
- [ ] 연령 등급 문항 제출
- [ ] 수출 규정: `ITSAppUsesNonExemptEncryption = false` (이미 Info.plist에 있음)
- [ ] KIPRIS 상표 확인 (SPEC §9-1, 아직 미확인)
- [x] 빌드 버전 정리: `MARKETING_VERSION` 1.0 (2026-09-24, `docs/RELEASE.md` 버전 절). 빌드 번호는 CI `run_number`, 심사 후보 1.0 (59)

## 11. 영어(미국) 현지화 (SPEC §9.9 ③ 초안)

ASC에서 "English (U.S.)" 현지화를 추가하고 아래를 넣는다. **2026-10-09 ASC API로 입력 완료**(이름·부제·개인정보 URL·키워드·프로모션·설명·지원 URL, 다시 읽어 확인). 스크린샷·심사 메모는 아직. 한국어 현지화는 그대로 둔다.
앱은 기기 지역이 미국이면 미국 메뉴(Starbucks·Dutch Bros, `data/catalog-us.json` 467종)를 연다.
글자 수는 스크립트로 셌다(부제 30/30, 키워드 100/100, 프로모션 166/170).

| 항목 | 값 |
|---|---|
| 이름 | SugarCap |
| 부제 | Sugar and caffeine, by the cup |
| 개인정보처리방침 URL | https://sugarcap.vercel.app/en/privacy/ (`site/en/privacy/index.html`, 2026-10-08 배포, 200 확인). 앱 페이월 링크도 화면 언어가 한국어가 아니면 이 주소 |
| 지원 URL | https://sugarcap.vercel.app/ (한국어 페이지. 영어 지원 페이지는 미정) |
| 가격 | 연간 $19.99(7일 무료 체험), 평생 $29.99(대표님 2026-10-31, 전엔 연간 $9.99). ASC API로 미국만 수동 지정, 기준 지역은 KOR 그대로, 다른 나라는 자동 환산. 조회로 반영 확인 |

키워드:
```
sugar,caffeine,coffee,drink,tracker,log,diet,cut back,limit,starbucks,dutch bros,latte,energy,health
```
브랜드명은 한국어 키워드와 같은 이유로 심사에서 걸릴 수 있다. 걸리면 빼고 일반 단어로 채운다.

ASC 1.1.5 en-US·en-GB·en-AU·en-CA에 들어간 값(2026-12-15 대표님 선택). 얼리버드가 끝나면(2027-02-28) 뒤 문장을 뺀다.

프로모션 텍스트:
```
Cutting back should be fun. Healthy, made trendy. SugarCap, the drink tracker made for you. Start by Feb 28, 2027 for an early bird exclusive cup skin.
```

설명:
```
Cutting back should be fun.
Healthy, made trendy. SugarCap, the drink tracker made for you.

■ A cup that empties as you drink
Your day starts with a cup filled to your daily limit. Every drink you log takes its share out of the cup.
You see how much you have left, not just a number.

■ Feed what's left at night
When you close the day, Roshu eats the sugar you have left and Kain eats the caffeine.
The less you drink, the more they eat, and the closer you become. No scolding on the days you drink more.

■ 460+ cafe drinks
Starbucks and Dutch Bros, by cup size.
Pick a brand and a drink, and the sugar and caffeine go straight in.
Values follow each brand's published nutrition info. Anything a brand doesn't publish is estimated from similar drinks; Settings > Menu details shows which values are estimates.
Sizes published only in fluid ounces are shown in milliliters.
For drinks that aren't on the menu, use manual entry.

■ You set the daily limit
Defaults are 50 g of sugar (WHO daily advice) and 400 mg of caffeine (FDA guidance for healthy adults).
Change them in Trends, and move the time your day starts in Settings, for example to 4 AM, to fit your life.

■ Trends
See how much you left each day of the week, cup by cup.

■ SugarCap Pro
- Monthly trends
- Cut-back goal: lowers your daily limit a little at a time over several weeks. Keep to it 5 or more days in a week and next week's limit goes down. Weeks you miss keep the same limit.
- Widget

■ No account, no server
There's nothing to sign up for. Your entries are stored on this device. Usage data is shared only if you agree, and you can turn it off anytime in Settings.

Purchase information
- SugarCap Pro Yearly: auto-renewing subscription. It renews automatically unless canceled at least 24 hours before the end of the current period. Manage or cancel it in your App Store account settings.
- SugarCap Pro Lifetime: a one-time, non-consumable purchase.

Terms of Use: https://www.apple.com/legal/internet-services/itunes/dev/stdeula/
Privacy Policy: https://sugarcap.vercel.app/en/privacy/
```

심사 메모(영어):
```
SugarCap is a local logging app with no account and no server. Every feature works without signing in.
Sugar and caffeine values for cafe drinks are copied from what each brand publishes on its official website or nutrition guide. Values a brand does not publish are estimated from similar drinks. You can see which values are official and which are estimated in Settings > Menu details.
In-app purchase is SugarCap Pro only (yearly subscription or lifetime). Logging and closing the day are fully available without it.
The menu follows the device region (United States: Starbucks and Dutch Bros; elsewhere: Korean cafes) and can be changed in Settings > Menu country.
```

앱 개인정보 문항(§6)은 나라와 상관없이 하나라 그대로다. 연령 등급(§7)도 같다.

스크린샷: CI `store-screenshots` 아티팩트의 `en-US/` 폴더(01-today·02-trends·03-feeding·04-paywall). 영어·미국 지역·미국 메뉴로, 데모 기록은 미국 Starbucks 값(`DemoData`)이다.

## 12. 번체 중국어(대만) 현지화 (SPEC §9.9 ④ 초안)

ASC에서 "Chinese (Traditional)" 현지화를 추가하고 아래를 넣는다. **2026-10-09 ASC API로 입력 완료**(이름·부제·개인정보 URL·키워드·프로모션·설명·지원 URL, 다시 읽어 확인). 스크린샷·심사 메모는 아직. 한국어·영어 현지화는 그대로 둔다.
앱은 기기 지역이 대만이면 대만 메뉴(cama café·可不可熟成紅茶, `data/catalog-tw.json` 143종)를 연다.
글자 수는 스크립트로 셌다(부제 14/30, 키워드 54/100, 프로모션 71/170, 설명 872/4,000).

| 항목 | 값 |
|---|---|
| 이름 | SugarCap |
| 부제 | 每一杯的糖和咖啡因，一目了然 |
| 개인정보처리방침 URL | https://sugarcap.vercel.app/zh-Hant/privacy/ (`site/zh-Hant/privacy/index.html`). 앱 페이월 링크도 화면 언어가 번체면 이 주소 |
| 지원 URL | https://sugarcap.vercel.app/ (한국어 페이지. 번체 지원 페이지는 미정) |
| 가격 | 연간 NT$390(7일 무료 체험), 평생 NT$690. 한국 가격(₩20,000·₩30,000)의 ASC 자동 환산을 그대로 둔다(2026-10-31 조회, 전엔 NT$190·NT$590). 수동 지정은 대표님 결정 |

키워드:
```
糖,咖啡因,飲料,手搖飲,記錄,減糖,控糖,咖啡,奶茶,拿鐵,紅茶,健康,追蹤,每日,上限,cama,可不可
```
브랜드명은 한국어·영어 키워드와 같은 이유로 심사에서 걸릴 수 있다. 걸리면 빼고 일반 단어로 채운다.

프로모션 텍스트:
```
每天一杯糖和咖啡因，每喝一杯就少一點。晚上把剩下的餵給羅秀和卡因。收錄 cama café 與可不可熟成紅茶 140 多款飲料，點兩下就記好。
```

설명:
```
SugarCap 是幫你減少糖和咖啡因的飲料記錄 App。

■ 喝一杯，杯子就少一點
每天從一杯裝滿每日上限的杯子開始。每記錄一杯飲料，就從杯子裡扣掉那一份。
你看到的是還剩多少，而不只是一個數字。

■ 晚上把剩下的餵掉
結算今天時，羅秀吃掉剩下的糖，卡因吃掉剩下的咖啡因。
喝得越少，牠們吃得越多，也跟你越親近。喝多的日子也不會被責備。

■ 140 多款連鎖飲料
cama café 與可不可熟成紅茶，依杯型分開。
選品牌和飲料，糖和咖啡因就直接記上。
數值依照各品牌公開的營養資訊。品牌沒公開的，以相近飲料估算，可在「設定 > 菜單詳細資訊」查看哪些是估計值。
cama café 公開的是全糖時的最高值；咖啡因只以區間（≤100、101–200、≥201 mg）公開的飲料，會顯示區間，並以區間上限計算。
菜單上沒有的飲料，可以手動輸入。

■ 每日上限由你決定
預設為糖 50 g（WHO 每日建議）與咖啡因 300 mg（台灣食藥署建議）。
在「趨勢」中修改上限，也可以在「設定」把一天的開始時間移到例如凌晨 4 點，配合你的作息。

■ 趨勢
一杯一杯地看這週每天剩下多少。

■ SugarCap Pro
- 每月趨勢
- 減量目標：花幾週時間一點一點降低每日上限。一週內守住 5 天以上，下週的上限就會降低；沒守住的週維持原上限。
- 小工具

■ 不用帳號，沒有伺服器
不需要註冊。你的記錄儲存在這台裝置上。只有在你同意時才會提供使用紀錄，也可以隨時在設定中關閉。

購買資訊
- SugarCap Pro 年訂閱：自動續訂。除非在目前期間結束前至少 24 小時取消，否則會自動續訂。可在 App Store 帳號設定中管理或取消。
- SugarCap Pro 永久版：一次性購買（非消耗性項目）。

使用條款：https://www.apple.com/legal/internet-services/itunes/dev/stdeula/
隱私權政策：https://sugarcap.vercel.app/zh-Hant/privacy/
```

심사 메모는 영어판(§11) 문장에 대만 줄을 더해 바꿔 넣는다:
```
SugarCap is a local logging app with no account and no server. Every feature works without signing in.
Sugar and caffeine values for cafe drinks are copied from what each brand publishes on its official website or nutrition guide. Values a brand does not publish are estimated from similar drinks. You can see which values are official and which are estimated in Settings > Menu details.
In Taiwan, chains may publish caffeine as a range (<=100, 101-200, >=201 mg) under the local labeling rule. The app shows the range and counts its upper bound.
In-app purchase is SugarCap Pro only (yearly subscription or lifetime). Logging and closing the day are fully available without it.
The menu follows the device region (United States: Starbucks and Dutch Bros; Taiwan: cama café and KEBUKE; elsewhere: Korean cafes) and can be changed in Settings > Menu country.
```

스크린샷: CI `store-screenshots` 아티팩트의 `zh-Hant/` 폴더(01-today·02-trends·03-feeding·04-paywall). 번체·대만 지역·대만 메뉴로, 데모 기록은 cama café 실값(`DemoData`)이다.
