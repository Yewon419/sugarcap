# Google Play 제출 자료 (A3-2 초안)

패키지 `com.sugarcap.app`, 조직 계정(윈드가든, SPEC §9.11). 판매 지역 한국·미국·대만.
이 파일은 초안이다. Play Console에 붙여 넣기 전에 대표님이 문구를 한 번 읽는다.
iOS 제출 자료(`docs/STORE.md`)를 바탕으로 하되, Android 1차 범위(SPEC §9.11)에 없는 기능(추이·위젯·Pro·하루 시작 시각 변경)은 뺐고 Android에만 있는 사실(인터넷 미사용)을 넣었다.

Play 규정은 2026-12-05 Play Console 고객센터에서 확인했다. 출처는 각 절에 적는다.

## 0. Android 판 사실 (문구·양식의 근거)

| 항목 | 값 | 근거 |
|---|---|---|
| 권한 | 앱이 선언: `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`. 라이브러리가 병합: `ACCESS_NETWORK_STATE`·`WAKE_LOCK`(`androidx.media3:media3-exoplayer`, 온보딩 영상 재생), `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`(`androidx.core`, 앱 내부 전용). 넷 다 설치 때 묻지 않는 일반 권한이고 Play 상세 페이지 권한 목록에는 보인다. **`INTERNET` 없음** | `android/app/src/main/AndroidManifest.xml`, 릴리스 빌드 `manifest-merger-release-report.txt`(2026-12-08) |
| 네트워크 | 쓰지 않는다. 카탈로그는 APK에 들어 있고 원격 갱신·이용 기록 전송(iOS의 TelemetryDeck)이 없다 | 같은 파일, 소스에 HTTP 호출 없음 |
| 저장 | 기기 안 Room DB. `allowBackup="true"`라 사용자가 켠 Android 백업에는 포함된다 | Manifest |
| 알림 | 기록 알림(오전 8:30·오후 2시)·마감 알림(밤 8시)·먹이기 알림(밤 10시). 첫 마감 뒤 한 번 묻고 설정에서 끈다. 정확한 알람 권한은 쓰지 않는다(`setAndAllowWhileIdle`) | `reminder/CloseReminder.kt` |
| 카탈로그 | 한국: 카페 16곳 2,057종 + 편의점 17,243종 + 기본 메뉴 34종(추정치). 미국: Starbucks 167·Dutch Bros 300(+기본 21). 대만: cama café 113·可不可熟成紅茶 41(+기본 11) | `data/catalog*.json` 2026-12-06 집계 |
| 추정치 | 영양 정보를 공개하지 않는 아마스빈·블루보틀·우지커피와 기본 메뉴는 추정치다. 공개하는 브랜드의 빈 칸도 추정으로 채운다(한국 9곳 255잔, 미국 Starbucks 4잔, 대만 cama 1잔). 앱은 숫자 옆에 표시하지 않고, 설정 > 메뉴 상세정보에서 면마다 "공식"/"추정"을 보여 준다. 근거가 없는 칸은 "미공개"로 남는다 | SPEC §2.1, `catalog/CatalogModels.kt` |
| 하루 기준 기본값 | 당 50 g(WHO), 카페인 400 mg(한국·미국), 대만 300 mg | `model/AppSettings.kt` |
| 개인정보처리방침 링크 | 설정 > 개인정보 > 개인정보처리방침. 화면 언어의 방침 주소를 브라우저로 연다 | `settings/SettingsScreen.kt` |

## 1. 기본 정보

| 항목 | 한국어 | English (US) | 中文（繁體） | 제한 |
|---|---|---|---|---|
| 앱 이름 | 슈가캡 | SugarCap | SugarCap | 30자 |
| 간단한 설명 | 아래 §2 | 아래 §2 | 아래 §2 | 80자 |
| 자세한 설명 | 아래 §3 | 아래 §3 | 아래 §3 | 4,000자 |

- 글자 수 제한은 전각·반각 구분 없이 같다(https://support.google.com/googleplay/android-developer/answer/9859152).
- 카테고리: 건강/운동. 태그는 Console 목록에서 고른다.
- 가격: 무료. 인앱 상품·광고 없음.
- 기본 언어: 한국어(ko-KR). 영어(en-US)·번체 중국어(zh-TW)를 번역으로 추가한다.
- 연락처 이메일: windgarden05@gmail.com(iOS 방침과 같은 주소). 조직 계정은 이메일·전화가 공개된다. 공개 개발자 전화는 조직 계정 필수 항목이라 숨길 수 없다("Google displays your legal name, D-U-N-S number, legal address, developer email address, and developer phone number", answer/13628312, 2026-12-08 확인). 검증용 조직 전화·내부 연락 전화는 공개되지 않고 공개 번호와 달라도 된다. 공개 번호는 2026-12-11 대표님이 정했다. 리포가 공개라 번호는 여기 적지 않고 Play Console에만 입력한다(SPEC §9.11).
- 웹사이트: https://sugarcap.vercel.app/

## 2. 간단한 설명 (80자)

```
음료 줄이기는 즐거워야 하니까. 건강 관리를 트렌디하게, 당신을 위한 음료 기록 앱 슈가캡.
```
```
Cutting back should be fun. SugarCap, the drink tracker made for you.
```
```
每喝一杯，杯子就少一點。輕鬆記錄每天的糖和咖啡因。
```

## 3. 자세한 설명 (4,000자)

### 한국어

```
음료 줄이기는 즐거워야 하니까.
건강 관리를 트렌디하게, 당신을 위한 음료 기록 앱 슈가캡.

■ 마실수록 줄어드는 컵
하루 기준만큼 채워진 컵에서 시작해 마실 때마다 컵이 줄어듭니다. 그날 남은 허용량을 한눈에 확인할 수 있습니다.

■ 메뉴 선택만으로 기록
스타벅스, 메가MGC커피, 컴포즈커피, 빽다방, 이디야커피, 투썸플레이스 등 카페 16곳 메뉴 2,000여 개와 편의점 음료 1만 7천여 개가 들어 있습니다. 수치는 각 브랜드가 공개한 공식 영양 정보를 따르고, 공개되지 않은 값은 비슷한 메뉴로 추정했고, 메뉴마다 공식값인지 추정값인지는 설정 > 메뉴 상세정보에서 볼 수 있습니다. 메뉴에 없는 음료는 직접 입력할 수 있습니다.

■ 남긴 만큼 친구들에게
하루를 마감하면 남긴 당은 로슈가, 남긴 카페인은 카인이 먹습니다. 많이 남겨줄수록 두 친구와 가까워집니다. 많이 마신 날에도 혼내지 않습니다.

■ 하루 기준은 직접
기본값은 당 50 g(WHO 권고), 카페인 400 mg(식약처 권고)이며 설정에서 바꿀 수 있습니다. 당이나 카페인 중 하나만 기록할 수도 있습니다.

■ 잊지 않게 알림
기록할 때와 하루를 마감할 때를 알려 드립니다. 설정에서 언제든 끌 수 있습니다.

■ 가입 없이, 인터넷 없이
가입할 것이 없고 앱은 인터넷을 쓰지 않습니다. 기록은 이 기기에 저장되며 개발자에게 전송되지 않습니다.

앱의 수치는 참고용이며 의학적 조언이 아닙니다.
```

### English (US)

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
The menu follows your device region and can be changed in Settings.

■ You set the daily limit
Defaults are 50 g of sugar (WHO daily advice) and 400 mg of caffeine (FDA guidance for healthy adults). Change them in Settings, or track only sugar or only caffeine.

■ Reminders
Get a nudge to log your drinks and to close the day. Turn them off anytime in Settings.

■ No account, no internet
There's nothing to sign up for, and the app doesn't use the internet. Your entries are stored on this device and are never sent to us.

Values in the app are for reference only and are not medical advice.
```

### 中文（繁體）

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
菜單依裝置地區顯示，也可以在設定中更改。

■ 每日上限由你決定
預設為糖 50 g（WHO 每日建議）與咖啡因 300 mg（台灣食藥署建議），可在設定中修改，也可以只記錄糖或只記錄咖啡因。

■ 提醒
提醒你記錄飲料和結算今天，可隨時在設定中關閉。

■ 不用帳號，不用網路
不需要註冊，App 也不使用網路。你的記錄儲存在這台裝置上，不會傳送給我們。

App 中的數值僅供參考，並非醫療建議。
```

iOS 설명과 다른 점:
- 추이·위젯·Pro·하루 시작 시각 변경 문단을 뺐다(Android 1차 범위 밖).
- iOS의 "모든 수치는 공식 영양 정보"·"We never make numbers up"은 "공개되지 않은 값은 추정해 표시"로 바꿨다. 기본 메뉴(한국 34·미국 21·대만 11종)와 미공개 브랜드는 추정치이고, 공개 브랜드의 빈 칸도 추정으로 채우기 때문이다(§0 추정치, 2026-12-06 대표님 "짧게"). 2026-12-12부터 앱 화면의 추정 표시는 설정 > 메뉴 상세정보로 옮겼다(꼬리표 "추정"·"Est."·"估計").
- 알림 문단과 "인터넷을 쓰지 않음"을 넣었다. iOS는 메뉴 파일 내려받기·선택 동의 전송이 있어 이 문장을 쓸 수 없다.
- 끝에 "의학적 조언이 아님"을 넣었다(건강 앱 신고·심사 대비, iOS 방침 §7과 같은 문장).

## 4. 데이터 보안 양식

"수집"은 앱이 데이터를 기기 밖으로 전송하는 것이고, 기기 안에서만 처리하는 것은 수집이 아니다(https://support.google.com/googleplay/android-developer/answer/10787469). Android 판은 `INTERNET` 권한이 없어 전송 자체를 할 수 없다.

| 질문 | 답 |
|---|---|
| 앱이 필수 사용자 데이터 유형을 수집하거나 공유하나요? | **아니요** |
| (이후 데이터 유형 문항) | 해당 없음 |

- 수집이 없어도 양식 제출과 개인정보처리방침 링크는 필수다(같은 문서).
- Android 자동 백업(`allowBackup`)을 수집으로 신고해야 하는지는 공식 문서에 언급이 없다. 앱이 보내는 것이 아니라 OS가 사용자 Google 계정으로 백업하는 것이라 "아니요"로 둔다. 확실히 하려면 `allowBackup="false"`로 바꾸는 방법이 있지만 기기 교체 때 기록이 따라가지 않게 된다(대표님 결정 사항, 이번 범위 밖).
- 나중에 iOS처럼 이용 기록 전송을 붙이면 이 양식을 iOS §6과 같은 항목으로 다시 낸다.

## 5. 앱 콘텐츠 신고

| 신고 | 답 | 근거 |
|---|---|---|
| 개인정보처리방침 | https://sugarcap.vercel.app/privacy/ (영어 `/en/privacy/`, 번체 `/zh-Hant/privacy/`). 등록정보와 같은 주소 | answer/10144311 |
| 광고 | 광고 없음 | |
| 앱 액세스 | 모든 기능이 제한 없이 이용 가능(로그인 없음) | answer/9859455 |
| 콘텐츠 등급 | §7 | answer/9898843 |
| 타겟층 | §8 | answer/9867159 |
| 데이터 보안 | §4 | |
| 건강 앱 | **건강·피트니스 > 영양 및 체중 관리(Nutrition and Weight Management)** 하나. 의료 항목은 해당 없음 | answer/14738291. 모든 앱이 제출해야 한다 |
| 금융 기능 | 금융 기능 없음 | answer/13849271. 모든 앱이 제출해야 한다 |
| 정부 앱 | 아니요 | answer/9514050 |
| 계정 삭제 | 해당 없음(계정 생성 없음) | answer/13327111 |
| 포그라운드 서비스·정확한 알람 | 해당 없음(권한 없음) | |

## 6. 개인정보처리방침 문제 (해결)

Play는 방침 링크를 **스토어 등록정보와 앱 안 둘 다**에 요구한다(https://support.google.com/googleplay/android-developer/answer/9859455).

1. **앱 안 링크가 없다.** 해결: 설정에 "개인정보" 섹션과 방침 링크를 넣었다(언어별 주소는 `privacy_policy_url` 문자열).
2. **지금 방침은 iOS 기준이다.** TelemetryDeck 선택 동의(§2), 메뉴 파일 내려받기·App Store 버전 확인(§4), Apple 결제(§5)를 설명한다. Android 판은 셋 다 하지 않는다. 사실보다 많이 적은 쪽이라 거짓은 아니지만, "Android 앱은 인터넷을 쓰지 않고 2·4·5절이 해당하지 않는다"는 문단을 3개 언어판에 넣는 게 데이터 보안 답(수집 없음)과 맞다. `site/` 3개 언어판에 8절 "Android 앱"을 넣었다(변경·문의는 9·10절로). 2026-12-05 배포.

## 7. 콘텐츠 등급(IARC) 설문

설문 항목 전체 목록은 공식 문서에 없어 Console에서 실제 문항을 보며 답한다. 예상 답:

- 카테고리: 그 외 모든 앱 유형(게임·소셜·뉴스 아님).
- 폭력·성적 콘텐츠·욕설·도박·공포: 없음.
- 약물·술·담배: 없음. 카페인 음료가 이 문항에 드는지는 공식 안내를 찾지 못했다. 카페인은 규제 약물이 아니고 술·담배 언급이 없어 "아니요"로 답한다. 문항에 "카페인" 같은 예시가 있으면 그때 다시 본다.
- 사용자 간 소통·사용자 생성 콘텐츠 공유: 없음.
- 위치 공유: 없음.
- 디지털 상품 구매: 없음.

예상 등급: 전체이용가(IARC 3+, 한국 GRAC 전체이용가, 미국 ESRB Everyone).

## 8. 타겟층과 콘텐츠

- 연령대: **만 18세 이상**(대표님 결정 2026-12-05). 카페인 기준(성인 권고량)과 iOS 방침 §6 "아동을 대상으로 하지 않음"과 맞는다. 13~17세를 넣으면 청소년 카페인 권고(성인보다 낮음)와 기본값 400 mg이 어긋난다.
- 위험: 로슈·카인 같은 캐릭터 그림은 Play가 "아동에게 어필할 수 있는 요소"의 예로 든다("youthful animation or young characters in the graphic assets", answer/9867159). Play가 아동 대상으로 볼 경우 반려될 수 있다. 스크린샷·그래픽 이미지(A3-3)는 컵·기록 화면을 앞에 두고 캐릭터는 먹이기 장면 한 장 정도로 둔다.
- "의도치 않게 아동에게 어필할 수 있나요?" 문항: 아니요.

## 9. 출시 절차 메모

- 조직 계정은 테스터 12명·14일 비공개 테스트 의무가 없다. 규정이 "2023-11-13 이후 만든 개인 계정"에만 적혀 있다(answer/14151465). 그래도 내부 테스트 트랙에 먼저 올려 대표님 기기에서 설치를 확인한 뒤 프로덕션으로 올린다(SPEC §9.11 A3).
- 업로드는 AAB(`android/app/build/outputs/bundle/release/app-release.aab`, 업로드 키 서명). Play App Signing 등록은 첫 업로드 때 Console이 안내한다.
- 그래픽 사양(answer/9866151): 앱 아이콘 512×512 32비트 PNG(1MB 이하), 그래픽 이미지 1024×500 JPEG 또는 24비트 PNG(알파 없음), 휴대전화 스크린샷 2~8장(PNG·JPEG, 장당 8MB, 변 320~3,840px, 긴 변이 짧은 변의 2.3배 이하, 9:16 세로). 에뮬레이터 1080×2400(20:9)은 2.22배라 제한 안이다.

## 10. 제출 전 체크리스트

- [ ] D-U-N-S 발급 → Play 조직 계정 가입(대표님)
- [x] 앱 안 개인정보처리방침 링크(§6-1)
- [x] 방침에 Android 문단 추가·배포(§6-2)
- [x] 스크린샷·그래픽 이미지(A3-3, 2026-12-05): 한국어 휴대전화 스크린샷 3장(iOS 한국어 01·02·03과 같은 제목, 03은 Android에 있는 두 컵만) + 그래픽 이미지 1024×500. 파일은 리포 밖 `Downloads\슈가캡_플레이스크린샷\`, 합성 스크립트 `C:\tmp\work\play_shots\`. iOS 05·06(주간·월간 통계)은 Android에 화면이 없어 뺐다. 2026-12-07: 한국어 03 부제를 "편의점 음료 1만 7천여 개"로 바로잡음(실제 17,243개). 영어·번체 세트 추가(`en\`·`zh-TW\`, 01~03 + 그래픽 이미지, 합성 스크립트 `make_intl.py`). 03 부제 수치는 en "467 drinks"(Starbucks 167 + Dutch Bros 300), zh "154 款"(cama 113 + 可不可 41). en·zh 01 캡처 왼쪽 아래에 로슈 대기 캐릭터가 작게 보인다(§8)
- [x] 앱 아이콘 512×512(같은 폴더 `icon-512.png`)
- [x] 런처 아이콘: iOS `AppIcon.appiconset` 1024 원본으로 적응형 아이콘(`mipmap-anydpi/ic_launcher.xml`)을 만들고 Manifest `android:icon`에 걸었다
- [ ] 등록정보 3개 언어 입력(§1~3)
- [ ] 데이터 보안·앱 콘텐츠 신고(§4~8)
- [ ] 내부 테스트 → 프로덕션
