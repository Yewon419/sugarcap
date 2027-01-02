import XCTest

/// 기록 루프 end-to-end(SPEC §8 Phase 1 게이트). 실제 앱을 띄워 탭으로만 진행한다.
/// 브랜드 메뉴 경로와 직접 입력 경로를 둘 다 지나고, 컵 수치가 줄었는지 본다.
///
/// CI의 시뮬레이터는 매번 새것이라 기록 0건·온보딩 전 상태에서 시작한다고 가정한다.
/// 테스트는 이름순으로 돌아 이 테스트가 먼저다.
final class RecordFlowUITests: XCTestCase {
    @MainActor
    func testRecordingFromBrandMenuAndManualEntryShrinksTheCup() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 기록은 컵을 눌러 연다(record-add = 컵 장면). 캐릭터가 누른 자리에 있으면 움찔만 하므로 자세를 멈춰 둔다.
        app.launchArguments += ["-idleAt", "0"]
        app.launch()
        let ui = Driver(app: app)

        // 새 시뮬레이터라 온보딩이 떠야 한다(§4.5). 언어·메뉴 국가 확인 → 릴(건너뛰기) → 하루 기준 두 단계(당 → 카페인).
        let localeNext = app.buttons["onboarding-locale-next"]
        XCTAssertTrue(localeNext.waitForExistence(timeout: 15), "첫 실행에 언어·메뉴 국가 확인이 없음")
        XCTAssertTrue(app.buttons["locale-language"].exists, "언어 줄이 없음")
        localeNext.tap()
        let skip = app.buttons["onboarding-skip"]
        XCTAssertTrue(skip.waitForExistence(timeout: 10), "확인 다음에 온보딩 영상이 안 열림")
        skip.tap()
        let sugarNext = app.buttons["onboarding-next"]
        XCTAssertTrue(sugarNext.waitForExistence(timeout: 5), "당 하루 기준 단계가 안 열림")
        sugarNext.tap()
        let start = app.buttons["onboarding-start"]
        XCTAssertTrue(start.waitForExistence(timeout: 5), "카페인 하루 기준 단계가 안 열림")
        start.tap()

        // 온보딩을 마치면 첫 기록 안내가 뜬다(DrinkTutorial). 연습 음료는 저장하지 않아 끝나면 컵이 다시 가득 찬다.
        walkDrinkTutorial(app, firstRun: true)

        let summary = ui.element("cup-summary")
        XCTAssertTrue(summary.waitForExistence(timeout: 15))
        XCTAssertTrue(
            summary.label.contains("50 g / 50 g"),
            "기록 0건에서 컵이 가득 차 있지 않음: \(summary.label)"
        )

        // 브랜드 선택은 기록 시트 안에 있다(2026-09-24 디자인).
        app.buttons["record-add"].tap()
        let starbucks = app.buttons["brand-starbucks"]
        XCTAssertTrue(ui.findInRecordSheet(starbucks), "기록 시트에 브랜드가 없음")
        ui.tap(starbucks)

        let firstDrink = app.buttons
            .matching(NSPredicate(format: "identifier BEGINSWITH %@", "drink-"))
            .firstMatch
        XCTAssertTrue(firstDrink.waitForExistence(timeout: 10))
        firstDrink.tap()

        let add = app.buttons["add-entry"]
        XCTAssertTrue(add.waitForExistence(timeout: 5))
        add.tap()

        // 추가하면 오늘 루트로 돌아와야 한다(§4.2).
        XCTAssertTrue(summary.waitForExistence(timeout: 10))

        // 직접 입력: 당 30 g, 카페인 200 mg
        app.buttons["record-add"].tap()
        let manual = app.buttons["manual-entry"]
        XCTAssertTrue(ui.findInRecordSheet(manual), "기록 시트에 직접 입력이 없음")
        ui.tap(manual)
        ui.type("Test drink", into: app.textFields["manual-name"])
        ui.type("30", into: app.textFields["manual-sugar"])
        ui.type("200", into: app.textFields["manual-caffeine"])
        app.buttons["manual-save"].tap()

        XCTAssertTrue(summary.waitForExistence(timeout: 5))
        XCTAssertFalse(
            summary.label.contains("50 g / 50 g"),
            "당 30 g 이상을 기록했는데 컵이 그대로임: \(summary.label)"
        )

        // 기록 2건은 큰 숫자를 누르면 뜨는 하루 기록 시트에 있다(2026-09-26, 기록 시트에서 뺐다).
        summary.tap()
        let rows = app.descendants(matching: .any).matching(identifier: "entry-row")
        XCTAssertTrue(rows.firstMatch.waitForExistence(timeout: 5), "하루 기록 시트에 기록 줄이 안 보임")
        XCTAssertEqual(rows.count, 2)

        // 편집 → 지우기 하면 한 줄이 빠지고 컵이 그만큼 다시 찬다.
        app.buttons["daylog-edit"].tap()
        let delete = app.buttons.matching(identifier: "delete-entry").firstMatch
        XCTAssertTrue(delete.waitForExistence(timeout: 5), "편집에 지우기 버튼이 없음")
        delete.tap()
        let oneLeft = NSPredicate(format: "count == 1")
        expectation(for: oneLeft, evaluatedWith: rows)
        waitForExpectations(timeout: 5)
        app.buttons["daylog-close"].tap()
        XCTAssertTrue(summary.waitForExistence(timeout: 5))
    }
}

extension RecordFlowUITests {
    /// 추이 → 하루 기준 화면을 연다(2026-10-05 설정에서 옮겨 옴). 지금 보는 쪽이 당이어야 한다.
    @MainActor
    private func openSugarLimit(_ app: XCUIApplication) {
        let trends = app.buttons["open-trends"]
        let row = app.buttons["trend-limit"]
        // 실행 직후 추이 탭이 가끔 아무 반응 없이 지나간다(2026-11-14·11-18 CI, 실패 뒤 버튼은 안 잠겨 있었고 녹화에 변화 없음).
        // 원인 미확정이라 한 번 더 누르고, 놓친 순간의 잠금 이유·활성 여부를 로그에 남긴다.
        for attempt in 1...2 where !row.exists {
            let lockAtTap = app.buttons["open-settings"].value as? String ?? ""
            trends.tap()
            if row.waitForExistence(timeout: 10) { break }
            print("추이 탭이 무시됨: 시도 \(attempt), 탭 직전 잠금 '\(lockAtTap)', 지금 enabled \(trends.isEnabled)")
        }
        XCTAssertTrue(row.exists, "추이에 하루 기준 줄이 안 보임:\n\(app.debugDescription)")
        row.tap()
    }

    /// 하루 기준 화면 → 추이 → 오늘로 두 번 뒤로 간다.
    @MainActor
    private func backToToday(_ app: XCUIApplication) {
        app.tapNavigationBack()
        XCTAssertTrue(app.buttons["trend-limit"].waitForExistence(timeout: 5), "추이로 안 돌아옴")
        app.tapNavigationBack()
    }

    /// 추이의 하루 기준 화면에서 당 기준을 바꾸면 오늘 화면 수치의 분모가 바로 바뀐다(§4.4).
    /// 끝나면 기본값 50 g으로 되돌린다. 뒤이은 CI 스크린샷이 기본 상태를 찍어야 한다.
    @MainActor
    func testSugarPresetChangesTodayLimit() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 추이는 첫 선물 전까지 잠긴다(§4.9). 하루 기준 화면은 추이 안에 있어 Debug 인자로 연다.
        app.launchArguments += ["-trendsUnlocked", "YES"]
        app.launch()

        // 단독 실행이면 온보딩부터 뜬다.
        completeOnboardingIfPresented(app)

        let summary = app.descendants(matching: .any)["cup-summary"]
        XCTAssertTrue(summary.waitForExistence(timeout: 15))
        XCTAssertTrue(summary.label.contains("/ 50 g"), "기본 당 기준이 50 g이 아님: \(summary.label)")

        openSugarLimit(app)
        let preset100 = app.buttons["limit-sugar-100"]
        XCTAssertTrue(preset100.waitForExistence(timeout: 5), "당 칩이 안 보임:\n\(app.debugDescription)")
        preset100.tap()

        backToToday(app)
        XCTAssertTrue(summary.waitForExistence(timeout: 5))
        XCTAssertTrue(summary.label.contains("/ 100 g"), "기준 변경이 오늘 화면에 안 반영됨: \(summary.label)")

        // 되돌리기도 확인한다. 확인 없이 탭만 하면 실패해도 통과하고, 스크린샷이 100 g 상태로 찍힌다.
        openSugarLimit(app)
        let preset50 = app.buttons["limit-sugar-50"]
        XCTAssertTrue(preset50.waitForExistence(timeout: 5))
        preset50.tap()
        let restored = NSPredicate(format: "isSelected == true")
        expectation(for: restored, evaluatedWith: preset50)
        waitForExpectations(timeout: 5)

        backToToday(app)
        XCTAssertTrue(summary.waitForExistence(timeout: 5))
        XCTAssertTrue(summary.label.contains("/ 50 g"), "기본값으로 안 돌아옴: \(summary.label)")
    }

    /// 반 잔 기록(2026-11-22 베타 요청): 스테퍼를 1에서 내리면 ½, 추가하면 하루 기록에 "×½" 줄이 생긴다.
    /// 이름이 `testRecording…`보다 앞서면 첫 실행 온보딩을 먼저 지나 버려 그 테스트가 깨진다(이름순 실행).
    @MainActor
    func testStepperHalfCupShowsInDayLog() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launch()
        completeOnboardingIfPresented(app)

        let summary = app.descendants(matching: .any)["cup-summary"]
        XCTAssertTrue(summary.waitForExistence(timeout: 15))
        app.buttons["record-add"].tap()
        let ui = Driver(app: app)
        let starbucks = app.buttons["brand-starbucks"]
        XCTAssertTrue(ui.findInRecordSheet(starbucks), "기록 시트에 브랜드가 없음")
        ui.tap(starbucks)
        let firstDrink = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "drink-")).firstMatch
        XCTAssertTrue(firstDrink.waitForExistence(timeout: 10))
        firstDrink.tap()

        let minus = app.buttons["quantity-minus"]
        let value = app.descendants(matching: .any)["quantity-value"]
        XCTAssertTrue(minus.waitForExistence(timeout: 5), "패널에 수량 빼기가 없음")
        XCTAssertTrue(minus.isEnabled, "1잔에서 반 잔으로 못 내림")
        let oneCup = value.label
        minus.tap()
        XCTAssertNotEqual(value.label, oneCup, "수량 표시가 반 잔으로 안 바뀜")
        XCTAssertFalse(minus.isEnabled, "반 잔 아래로 내려감")
        app.buttons["add-entry"].tap()

        XCTAssertTrue(summary.waitForExistence(timeout: 10))
        summary.tap()
        let half = app.staticTexts.matching(NSPredicate(format: "label ENDSWITH %@", "×½")).firstMatch
        XCTAssertTrue(half.waitForExistence(timeout: 5), "하루 기록에 반 잔 줄이 없음")

        // 편집 중 줄 스테퍼로 잔 수를 바꾼다(2026-11-29). 맨 위 줄이 방금 넣은 반 잔이다. ½ → 2로 올렸다가 ½로 되돌려 뒤 테스트의 기록은 그대로 둔다.
        app.buttons["daylog-edit"].tap()
        let rowPlus = app.buttons.matching(identifier: "quantity-plus").firstMatch
        let rowMinus = app.buttons.matching(identifier: "quantity-minus").firstMatch
        XCTAssertTrue(rowPlus.waitForExistence(timeout: 5), "편집 중 줄에 잔 수 스테퍼가 없음")
        rowPlus.tap()
        rowPlus.tap()
        let two = app.staticTexts.matching(NSPredicate(format: "label ENDSWITH %@", "×2")).firstMatch
        XCTAssertTrue(two.waitForExistence(timeout: 5), "스테퍼로 올려도 줄이 2잔으로 안 바뀜")
        rowMinus.tap()
        rowMinus.tap()
        XCTAssertTrue(half.waitForExistence(timeout: 5), "스테퍼로 내려도 반 잔으로 안 돌아옴")
        XCTAssertFalse(rowMinus.isEnabled, "편집 스테퍼가 반 잔 아래로 내려감")
        app.buttons["daylog-edit"].tap()
        XCTAssertFalse(rowPlus.waitForExistence(timeout: 2), "완료 뒤에도 스테퍼가 남음")
        app.buttons["daylog-close"].tap()
    }

    /// 추천 음료 `+`로 바로 기록하면(즐겨찾기·최근 줄도 같은 길이다) 큰 숫자 위에 한 줄이 뜨고, 유턴 화살표로 그 잔을 지운다(베타 피드백 빌드 654).
    /// 토스트에는 잔 수 스테퍼가 없다. 되돌리기로 지워 뒤 테스트의 기록은 그대로 둔다.
    @MainActor
    func testToastUndoRemovesQuickAddedCup() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 토스트는 4초 뒤 저절로 닫혀 느린 CI가 누르기 전에 사라진다. 되돌리기로 닫을 때까지 붙잡아 둔다.
        app.launchArguments += ["-toastHold", "YES"]
        app.launch()
        completeOnboardingIfPresented(app)

        let summary = app.descendants(matching: .any)["cup-summary"]
        XCTAssertTrue(summary.waitForExistence(timeout: 15))
        let before = summary.label
        app.buttons["record-add"].tap()
        let quickAdd = app.buttons.matching(identifier: "recommend-add").firstMatch
        XCTAssertTrue(quickAdd.waitForExistence(timeout: 10), "기록 시트에 추천 음료가 없음")
        quickAdd.tap()

        let undo = app.buttons["toast-undo"]
        XCTAssertTrue(undo.waitForExistence(timeout: 5), "기록 뒤 되돌리기가 안 뜸")
        let line = app.staticTexts.matching(NSPredicate(format: "label ENDSWITH %@", "기록했어요")).firstMatch
        XCTAssertTrue(line.exists, "되돌리기 줄에 음료 이름 글자가 없음")
        XCTAssertFalse(app.buttons["quantity-plus"].exists, "토스트에 잔 수 스테퍼가 남아 있음")

        undo.tap()
        XCTAssertFalse(undo.waitForExistence(timeout: 2), "되돌리기 뒤에도 토스트가 남음")
        let restored = NSPredicate(format: "label == %@", before)
        expectation(for: restored, evaluatedWith: summary)
        waitForExpectations(timeout: 5)
    }

    /// 설정의 하루 기준 줄에서도 같은 화면이 열리고, 바꾸면 오늘 화면 분모가 바뀐다(대표님 2026-11-21 "설정탭에서 하루 기준 바꿀 수 있게").
    /// 끝나면 50 g으로 되돌린다.
    @MainActor
    func testSettingsLimitRowChangesTodayLimit() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launch()
        completeOnboardingIfPresented(app)

        let summary = app.descendants(matching: .any)["cup-summary"]
        XCTAssertTrue(summary.waitForExistence(timeout: 15))
        let row = app.buttons["settings-limit-sugar"]
        let close = app.buttons["settings-close"]

        app.buttons["open-settings"].tap()
        XCTAssertTrue(row.waitForExistence(timeout: 5), "설정에 당 하루 기준 줄이 없음")
        XCTAssertTrue(row.label.contains("50 g"), "설정 줄이 지금 기준을 안 보여 줌: \(row.label)")
        row.tap()
        let preset100 = app.buttons["limit-sugar-100"]
        XCTAssertTrue(preset100.waitForExistence(timeout: 5), "설정에서 하루 기준 화면이 안 열림")
        preset100.tap()
        app.tapNavigationBack()
        XCTAssertTrue(row.waitForExistence(timeout: 5))
        XCTAssertTrue(row.label.contains("100 g"), "바꾼 기준이 설정 줄에 안 보임: \(row.label)")
        close.tap()
        XCTAssertTrue(summary.waitForExistence(timeout: 5))
        XCTAssertTrue(summary.label.contains("/ 100 g"), "설정에서 바꾼 기준이 오늘 화면에 안 반영됨: \(summary.label)")

        app.buttons["open-settings"].tap()
        XCTAssertTrue(row.waitForExistence(timeout: 5))
        row.tap()
        let preset50 = app.buttons["limit-sugar-50"]
        XCTAssertTrue(preset50.waitForExistence(timeout: 5))
        preset50.tap()
        expectation(for: NSPredicate(format: "isSelected == true"), evaluatedWith: preset50)
        waitForExpectations(timeout: 5)
        app.tapNavigationBack()
        XCTAssertTrue(close.waitForExistence(timeout: 5))
        close.tap()
        XCTAssertTrue(summary.waitForExistence(timeout: 5))
        XCTAssertTrue(summary.label.contains("/ 50 g"), "기본값으로 안 돌아옴: \(summary.label)")

        // 되돌린 값이 저장소에 남았는지 다시 띄워 본다. 자동 저장만 믿으면 100 g이 남아 다음 테스트가 깨졌다(2026-11-22).
        app.terminate()
        app.launch()
        XCTAssertTrue(summary.waitForExistence(timeout: 15))
        XCTAssertTrue(summary.label.contains("/ 50 g"), "다시 켜니 되돌린 기준이 사라짐: \(summary.label)")
    }
}

extension RecordFlowUITests {
    /// 감소 목표를 만들면 하루 기준이 목표 관리로 넘어가고, 그만두면 되돌아온다(§4.3·§9.5).
    /// 감소 목표는 Pro라 목 구매 상태(Debug 전용 인자)로 띄운다.
    @MainActor
    func testStartAndStopSugarReductionGoal() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-mockProOwned", "YES", "-trendsUnlocked", "YES"]
        app.launch()

        completeOnboardingIfPresented(app)
        openSugarLimit(app)

        let startGoal = app.buttons["start-goal-sugar"]
        XCTAssertTrue(startGoal.waitForExistence(timeout: 10))
        startGoal.tap()

        let confirm = app.buttons["goal-start"]
        XCTAssertTrue(confirm.waitForExistence(timeout: 5), "목표 시트가 안 열림")
        confirm.tap()

        // 목표가 도는 동안에는 칩 대신 진행 막대와 그만두기가 보인다.
        let stopGoal = app.buttons["stop-goal"]
        XCTAssertTrue(stopGoal.waitForExistence(timeout: 5), "목표 진행 화면이 안 보임")
        XCTAssertTrue(app.descendants(matching: .any)["goal-progress"].exists, "진행 막대가 안 보임")
        XCTAssertFalse(app.buttons["limit-sugar-25"].exists, "목표 중에는 칩을 만지지 못한다")

        stopGoal.tap()
        // 되돌릴 수 없는 동작이라 확인을 한 번 거친다.
        // iOS 26 confirmationDialog는 같은 식별자를 두 요소로 노출한다. 누를 수 있는 쪽을 고른다.
        let confirmStops = app.buttons.matching(identifier: "confirm-stop-goal")
        XCTAssertTrue(confirmStops.firstMatch.waitForExistence(timeout: 5), "그만두기 확인 창이 안 뜸")
        let confirmStop = try XCTUnwrap(
            confirmStops.allElementsBoundByIndex.first { $0.isHittable },
            "그만두기 확인 버튼을 누를 수 없음:\n\(app.debugDescription)"
        )
        confirmStop.tap()
        XCTAssertTrue(startGoal.waitForExistence(timeout: 5), "그만두면 다시 만들 수 있어야 한다")
        XCTAssertTrue(app.buttons["limit-sugar-25"].waitForExistence(timeout: 5), "칩이 돌아와야 한다")
    }
}

extension RecordFlowUITests {
    /// 무료 사용자가 Pro 기능을 누르면 페이월이 열린다(§6).
    @MainActor
    func testTappingProFeatureOpensPaywall() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-mockPro", "YES", "-trendsUnlocked", "YES"]
        app.launch()

        completeOnboardingIfPresented(app)

        // 오늘 화면의 호감도 버튼은 뺐다(2026-10-06). 하루 기준 화면의 "목표 정하기"(조금씩 줄이기)로 연다.
        openSugarLimit(app)
        let startGoal = app.buttons["start-goal-sugar"]
        XCTAssertTrue(startGoal.waitForExistence(timeout: 10))
        startGoal.tap()

        XCTAssertTrue(
            app.buttons["plan-\(ProductIDs.yearly)"].waitForExistence(timeout: 5),
            "페이월에 상품이 안 보임"
        )
        app.buttons["paywall-close"].tap()
        XCTAssertTrue(startGoal.waitForExistence(timeout: 5), "닫으면 원래 화면으로 돌아와야 한다")
        backToToday(app)
    }
}

extension RecordFlowUITests {
    /// 설정에서 앱 소개를 다시 열고, "닫기"와 마지막 장 "완료" 두 길로 모두 설정에 돌아온다(§4.4).
    @MainActor
    func testReplayOnboardingFromSettings() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 영상이 끝나 당 단계로 저절로 넘어가면 누르려던 "다음 장"이 사라진다. 끝 장면에 멈춰 두고 눌러서 넘긴다.
        app.launchArguments += ["-videoHold", "YES"]
        app.launch()

        completeOnboardingIfPresented(app)
        app.buttons["open-settings"].tap()

        let replay = app.buttons["replay-onboarding"]
        Driver(app: app).tap(replay)

        let close = app.buttons["onboarding-close"]
        XCTAssertTrue(close.waitForExistence(timeout: 5), "앱 소개가 안 열림")
        XCTAssertFalse(app.buttons["onboarding-skip"].exists, "다시 보기에는 건너뛰기 대신 닫기만 있어야 한다")
        close.tap()
        XCTAssertTrue(replay.waitForExistence(timeout: 5), "닫기 후 설정으로 돌아와야 한다")

        Driver(app: app).tap(replay)
        // 영상 8장면은 화면을 누르면 한 장면씩 넘어가고(onboarding-reel-next), 그 뒤 당 단계에서 "다음"(onboarding-next).
        let reelNext = app.buttons["onboarding-reel-next"]
        let next = app.buttons["onboarding-next"]
        let finish = app.buttons["onboarding-start"]
        for _ in 0..<12 where !finish.exists {
            if reelNext.exists {
                reelNext.tap()
            } else {
                XCTAssertTrue(next.waitForExistence(timeout: 5))
                next.tap()
            }
        }
        XCTAssertTrue(finish.waitForExistence(timeout: 5), "마지막 장이 안 열림")
        XCTAssertEqual(finish.label, "완료")
        finish.tap()
        XCTAssertTrue(replay.waitForExistence(timeout: 5), "완료 후 설정으로 돌아와야 한다")
        XCTAssertTrue(app.buttons["settings-close"].exists, "다시 보기는 온보딩 완료 상태를 건드리지 않는다(설정 시트가 그대로 남는다)")
    }

    /// 테스트 카드 「첫날 안내 바로 보기」는 첫날 흐름 그대로: 음료 기록 안내 → 오늘 마감 → 소개 → 안내 먹이기 → 스탬프판. 저장은 없다.
    @MainActor
    func testSettingsTestCardReplaysFirstDayGuide() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-idleAt", "0", "-developerMode", "YES"]
        app.launch()

        completeOnboardingIfPresented(app)
        app.buttons["open-settings"].tap()
        Driver(app: app).tap(app.buttons["test-first-day"])
        walkDrinkTutorial(app, firstRun: true, rehearsal: true)
    }

    /// 설정 사용설명서 「음료 기록법」은 설정을 닫고 첫 기록 안내를 처음부터 다시 보여 준다. 기록은 늘지 않는다.
    @MainActor
    func testSettingsGuideReplaysDrinkTutorial() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-idleAt", "0"]
        app.launch()

        completeOnboardingIfPresented(app)
        app.buttons["open-settings"].tap()
        let ui = Driver(app: app)
        // DisclosureGroup에 식별자를 달면 펼친 안쪽 버튼까지 같은 식별자로 덮여 라벨로 찾는다.
        let guide = app.buttons["사용설명서"]
        ui.tap(guide.waitForExistence(timeout: 5) ? guide : app.staticTexts["사용설명서"])
        let drinkGuide = app.buttons["guide-drink"]
        XCTAssertTrue(drinkGuide.waitForExistence(timeout: 5), "사용설명서를 펼쳐도 음료 기록법이 없음")
        ui.tap(drinkGuide)
        walkDrinkTutorial(app, firstRun: false)
    }

    /// 설정 테스트 카드(Debug·TestFlight)의 "먹이기 바로 보기"는 설정을 닫고 먹이기를 끝까지 보여 주되 오늘을 마감하지 않는다.
    @MainActor
    func testSettingsTestCardRehearsesFeeding() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-developerMode", "YES"]
        app.launch()

        completeOnboardingIfPresented(app)
        app.buttons["open-settings"].tap()
        Driver(app: app).tap(app.buttons["test-feeding"])

        // 첫 먹이기면 로슈·카인 소개 영상부터 뜬다. 건너뛰기를 누르면 바로 먹이기 화면이다.
        let introSkip = app.buttons["intro-skip"]
        if introSkip.waitForExistence(timeout: 5) {
            introSkip.tap()
            XCTAssertTrue(introSkip.waitForNonExistence(timeout: 5), "건너뛰기를 눌러도 소개가 안 닫힘")
        }

        let skip = app.buttons["feeding-skip"]
        XCTAssertTrue(skip.waitForExistence(timeout: 15), "테스트 카드에서 먹이기가 안 열림")
        skip.tap()
        let done = app.buttons["feeding-done"]
        XCTAssertTrue(done.waitForExistence(timeout: 5), "건너뛰기 뒤 요약이 안 뜸")
        done.tap()
        XCTAssertTrue(done.waitForNonExistence(timeout: 5), "완료를 눌러도 먹이기 화면이 안 닫힘")

        XCTAssertTrue(app.buttons["open-settings"].waitForExistence(timeout: 5), "먹이기 뒤 오늘 화면으로 안 돌아옴")
        XCTAssertFalse(app.staticTexts["마감함"].exists, "테스트 먹이기가 오늘을 마감해 버림")
    }

    /// 테스트 카드 "캐릭터 소개 바로 보기"는 첫 마감 한 묶음이다(2026-10-28 대표님): 소개 → 먹이기 → 두 면 "처음 만난 사이" 무대.
    /// 아무것도 저장하지 않는다(오늘 마감 안 됨, 무대도 다시 안 뜸).
    @MainActor
    func testSettingsTestCardIntroRunsThroughFirstMeeting() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 무대는 4초 뒤 저절로 닫혀 느린 CI가 놓친다. 한 장면에 멈춰 두고 눌러서 닫는다(testSkipping…과 같은 이유).
        // 소개 영상도 끝나면 먹이기로 저절로 넘어가 누르려던 건너뛰기가 사라진다. 끝 장면에 멈춰 둔다.
        app.launchArguments += ["-levelUpAt", "2.5", "-developerMode", "YES", "-videoHold", "YES"]
        app.launch()
        completeOnboardingIfPresented(app)

        let summary = app.descendants(matching: .any)["cup-summary"]
        XCTAssertTrue(summary.waitForExistence(timeout: 15))
        app.buttons["open-settings"].tap()
        Driver(app: app).tap(app.buttons["test-intro"])

        let introSkip = app.buttons["intro-skip"]
        XCTAssertTrue(introSkip.waitForExistence(timeout: 10), "캐릭터 소개가 안 뜸")
        introSkip.tap()
        let skip = app.buttons["feeding-skip"]
        XCTAssertTrue(skip.waitForExistence(timeout: 15), "소개 뒤 먹이기로 안 이어짐")
        skip.tap()
        let done = app.buttons["feeding-done"]
        XCTAssertTrue(done.waitForExistence(timeout: 5), "건너뛰기 뒤 요약이 안 뜸")
        done.tap()
        XCTAssertTrue(done.waitForNonExistence(timeout: 5), "완료를 눌러도 먹이기 화면이 안 닫힘")

        let stage = Driver(app: app).element("levelup-stage")
        XCTAssertTrue(summary.waitForExistence(timeout: 5))
        let firstOnSugar = summary.label.hasPrefix("당 남은")
        XCTAssertTrue(stage.waitForExistence(timeout: 10), "먹이기 뒤 첫 만남 무대가 안 뜸")
        XCTAssertTrue(stage.label.contains("처음 만난 사이"), "첫 만남 문구가 아님: \(stage.label)")
        stage.tap()
        XCTAssertTrue(
            summary.waitForLabel(prefix: firstOnSugar ? "카페인 남은" : "당 남은", timeout: 8),
            "다른 컵으로 저절로 안 넘어감: \(summary.label)"
        )
        XCTAssertTrue(stage.waitForExistence(timeout: 10), "넘어간 컵에 두 번째 무대가 안 뜸")
        XCTAssertTrue(stage.label.contains("처음 만난 사이"), "두 번째 무대가 첫 만남이 아님: \(stage.label)")
        stage.tap()
        XCTAssertTrue(stage.waitForNonExistence(timeout: 5), "눌렀는데 두 번째 무대가 안 닫힘")
        XCTAssertFalse(stage.waitForExistence(timeout: 3), "리허설 무대가 또 뜸")
        XCTAssertFalse(app.staticTexts["마감함"].exists, "리허설이 오늘을 마감해 버림")

        // 정리: 당 컵으로 되돌린다. 넘어간 컵이 저장돼 뒤 테스트가 카페인 컵에서 시작한다.
        if summary.label.hasPrefix("카페인 남은") {
            let window = app.windows.firstMatch
            let right = window.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.5))
            let left = window.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.5))
            left.press(forDuration: 0.1, thenDragTo: right, withVelocity: .slow, thenHoldForDuration: 0.6)
        }
        XCTAssertTrue(summary.waitForLabel(prefix: "당 남은", timeout: 8), "당 컵으로 안 돌아옴: \(summary.label)")
    }

    /// 하단 탭은 없다. 추이는 오늘 위로 밀어 넣고, 뒤로 가면 오늘로 돌아온다(2026-10-05).
    @MainActor
    func testTrendsPushesFromCornerAndGoesBack() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 첫 보상 전엔 추이가 잠겨 있다(SPEC §4.9). 여기선 추이 자체를 보니 인자로 푼다.
        app.launchArguments += ["-trendsUnlocked", "YES"]
        app.launch()

        completeOnboardingIfPresented(app)
        app.buttons["open-trends"].tap()
        XCTAssertTrue(app.descendants(matching: .any)["trend-range"].waitForExistence(timeout: 5), "추이가 안 열림")

        // 당↔카페인은 옆으로 밀어 넘긴다(2026-10-06 슬라이드). 녹화 영상으로 움직임을 본다.
        let caffeineDot = app.buttons["trend-side-caffeine"]
        app.swipeLeft()
        XCTAssertTrue(caffeineDot.waitForSelected(), "왼쪽으로 밀어도 카페인으로 안 넘어감")
        app.swipeRight()
        XCTAssertTrue(app.buttons["trend-side-sugar"].waitForSelected(), "오른쪽으로 밀어도 당으로 안 돌아옴")

        app.tapNavigationBack()
        XCTAssertTrue(app.descendants(matching: .any)["cup-summary"].waitForExistence(timeout: 5), "뒤로 가기로 오늘에 안 돌아옴")
    }

    /// 첫 보상 선물(SPEC §4.9): 추이는 잠겨 있다가 로슈가 들고 온 선물을 열면 열린다. 운반 캐릭터는 접근성 요소가
    /// 아니라(컵 장면이 요소 하나) 서 있는 자리(잔 앞 바닥 가운데)를 좌표로 누른다. `-giftAt 3`으로 걸어온 뒤에 세워 둔다.
    /// 누르면 열쇠가 추이 버튼으로 날아가 열고(약 2초) 버튼만 남기고 어두워진다. 그 버튼을 누르면 추이로 간다.
    @MainActor
    func testTrendsLockedUntilFirstGiftIsOpened() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-initialTab", "today", "-screenshotGift", "trends", "-giftAt", "3"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)
        XCTAssertTrue(ui.element("cup-summary").waitForExistence(timeout: 15))

        // 선물 상자가 와 있으면 위 버튼이 다 잠긴다(대표님 2026-11-06). 상자를 열어야 풀린다.
        XCTAssertFalse(app.buttons["open-trends"].isEnabled, "선물 상자가 와 있는데 추이 버튼이 안 잠김")
        XCTAssertFalse(ui.element("trend-range").exists, "잠겼는데 추이가 열림")

        let window = app.windows.firstMatch
        window.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.81)).tap()
        let unlocked = app.buttons["gift-open-trends"]
        XCTAssertTrue(unlocked.waitForExistence(timeout: 8), "선물 상자를 눌렀는데 열쇠가 추이 버튼을 열지 않음")
        unlocked.tap()
        // 첫 등장 연출 동안 글자는 투명했다가 약 4초 뒤 내려온다.
        XCTAssertTrue(ui.element("trend-range").waitForExistence(timeout: 10), "열린 추이 버튼을 눌렀는데 추이가 안 열림")
        // 첫 등장 연출 뒤 안내 4단계(잔 → 넘기기 → 하루 기준 → 기간).
        let next = app.buttons["trend-coach-next"]
        for step in 1 ... 4 {
            XCTAssertTrue(next.waitForExistence(timeout: step == 1 ? 10 : 3), "첫 추이 안내 \(step)단계가 안 뜸")
            next.tap()
        }
        XCTAssertTrue(next.waitForNonExistence(timeout: 3), "안내를 끝냈는데 남아 있음")
        // 빌드 409 대표님: 첫 추이 열림 뒤 월 보기로 안 바뀜. 안내 마지막 단계가 가리킨 그 토글로 바로 바꿔 본다.
        app.segmentedControls["trend-range"].buttons["월"].tap()
        let monthDay = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH 'month-day-'")).firstMatch
        XCTAssertTrue(monthDay.waitForExistence(timeout: 5), "첫 추이 안내 뒤 월 보기로 안 바뀜")
        app.segmentedControls["trend-range"].buttons["주"].tap()
        XCTAssertTrue(monthDay.waitForNonExistence(timeout: 5), "월 보기에서 주 보기로 안 돌아옴")
        app.tapNavigationBack()
        XCTAssertTrue(ui.element("cup-summary").waitForExistence(timeout: 5), "뒤로 가기로 오늘에 안 돌아옴")
        XCTAssertFalse(unlocked.exists, "추이에 다녀왔는데 어둠이 남아 있음")

        app.buttons["open-trends"].tap()
        XCTAssertTrue(ui.element("trend-range").waitForExistence(timeout: 5), "선물을 열었는데 추이가 다시 안 열림")
        XCTAssertFalse(next.waitForExistence(timeout: 6), "두 번째로 연 추이에 안내가 또 뜸")
        app.tapNavigationBack()
        XCTAssertTrue(ui.element("cup-summary").waitForExistence(timeout: 5), "뒤로 가기로 오늘에 안 돌아옴")
    }

    /// 컵 넘기기를 천천히 끌어 플로우 녹화에 남긴다. 캐릭터가 컵과 한 몸으로 밀리는지 영상 프레임으로 본다
    /// (2026-09-29 대표님: 캐릭터가 컵보다 약간 느리게 움직임). 걷기 자세로 고정해 움직이는 중에 넘긴다.
    @MainActor
    func testTodayCupSlideCarriesCharacters() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-initialTab", "today", "-idlePose", "walk", "-idleStep", "100"]
        app.launch()
        completeOnboardingIfPresented(app)

        let summary = app.descendants(matching: .any)["cup-summary"]
        XCTAssertTrue(summary.waitForExistence(timeout: 15))
        let window = app.windows.firstMatch
        let right = window.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.5))
        let left = window.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.5))

        // 느린 CI 러너에선 요소 조회 한 번이 2~5초라 기본 3초 대기 안에 한 번밖에 못 본다(2026-10-28, 넘어간 직후라 옛 값).
        right.press(forDuration: 0.1, thenDragTo: left, withVelocity: .slow, thenHoldForDuration: 0.6)
        XCTAssertTrue(summary.waitForLabel(prefix: "카페인 남은", timeout: 8), "카페인 컵으로 안 넘어감: \(summary.label)")
        sleep(1)
        left.press(forDuration: 0.1, thenDragTo: right, withVelocity: .slow, thenHoldForDuration: 0.6)
        XCTAssertTrue(summary.waitForLabel(prefix: "당 남은", timeout: 8), "당 컵으로 안 돌아옴: \(summary.label)")
    }

    /// 설정 "기록할 것"에서 카페인을 끄면 오늘 화면에 당 컵 하나만 남고 넘겨도 카페인으로 안 간다(2026-10-06 대표님).
    /// 끝나면 다시 켜고 켜진 걸 확인한다(정리 단계도 대기 + assert, CLAUDE.md).
    @MainActor
    func testTurningCaffeineOffLeavesOneCup() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-initialTab", "today", "-idleAt", "0"]
        app.launch()
        completeOnboardingIfPresented(app)

        setTracking(app, caffeine: false)
        let summary = app.descendants(matching: .any)["cup-summary"]
        XCTAssertTrue(summary.waitForLabel(prefix: "당 남은", timeout: 5), "카페인을 끈 뒤 당 컵이 아님: \(summary.label)")
        let window = app.windows.firstMatch
        let right = window.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.5))
        let left = window.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.5))
        right.press(forDuration: 0.1, thenDragTo: left, withVelocity: .fast, thenHoldForDuration: 0.1)
        sleep(1)
        XCTAssertTrue(summary.label.hasPrefix("당 남은"), "카페인을 껐는데 카페인 컵으로 넘어감: \(summary.label)")

        setTracking(app, caffeine: true)
    }

    private func setTracking(_ app: XCUIApplication, caffeine isOn: Bool) {
        app.buttons["open-settings"].tap()
        let toggle = app.switches["track-caffeine"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 5), "설정에 카페인 기록 스위치가 없음")
        let want = isOn ? "1" : "0"
        // CI에서 시트가 다 뜬 뒤 누른 탭이 "System gesture gate timed out"으로 버려진 적이 있다(2026-10-28 녹화 확인).
        // 안 바뀌었으면 한 번 더 누른다. 값은 탭 뒤 약 4.5초에 바뀌고 느린 러너는 조회마다 2초까지 걸려 10초 기다린다(2026-11-09).
        for _ in 0 ..< 2 where toggle.value as? String != want {
            toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
            if toggle.waitForValue(want, timeout: 10) { break }
        }
        XCTAssertTrue(toggle.waitForValue(want, timeout: 10),"카페인 기록 스위치가 \(want)로 안 바뀜: \(String(describing: toggle.value))")
        app.buttons["settings-close"].tap()
        XCTAssertTrue(app.buttons["open-settings"].waitForExistence(timeout: 5), "설정이 안 닫힘")
    }
}

/// UI 테스트 번들은 앱 코드를 불러오지 않는다. 상품 id는 여기에 따로 적는다.
private enum ProductIDs {
    static let yearly = "com.sugarcap.app.pro.yearly"
}

/// List는 화면에 보이는 셀만 접근성 트리에 올린다. 아래로 밀려난 요소는 스크롤해서 꺼낸다.
@MainActor
private struct Driver {
    let app: XCUIApplication

    func element(_ identifier: String) -> XCUIElement {
        app.descendants(matching: .any)[identifier]
    }

    /// `isHittable`은 요소가 일부만 보여도 참이다. 화면 아래 끝에 걸친 버튼은 탭 지점이
    /// 홈 인디케이터 제스처 영역에 떨어져 시스템이 먹는다(실측: 874pt 화면에서 y=851~892 칩).
    /// 그래서 내비게이션 바 아래 ~ 하단 여유 위, 온전히 안쪽에 들어올 때까지 움직인다.
    /// `swipeUp`/`swipeDown`은 관성으로 한 번에 너무 멀리 가서 목표 위아래를 오가다 횟수를 다 썼다
    /// (2026-11-25 설정 "캐릭터 소개 바로 보기"가 제목 막대 밑에 깔린 채 탭됨). 보이는 요소는 남은 거리만큼
    /// 천천히 끌고 멈춰서 놓는다.
    @discardableResult
    func reveal(_ target: XCUIElement, maxSwipes: Int = 8) -> Bool {
        let window = app.windows.firstMatch
        let bounds = window.frame
        let safeTop = bounds.minY + 160
        let safeBottom = bounds.maxY - 120
        let start = window.coordinate(withNormalizedOffset: CGVector(dx: 0.15, dy: 0.5))

        for _ in 0..<maxSwipes {
            guard target.exists else {
                app.swipeUp()
                continue
            }
            let frame = target.frame
            if frame.minY >= safeTop, frame.maxY <= safeBottom, target.isHittable {
                return true
            }
            let distance = (safeTop + safeBottom) / 2 - frame.midY
            let step = max(-300, min(300, distance))
            start.press(
                forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 0, dy: step)),
                withVelocity: .slow, thenHoldForDuration: 0.3
            )
            // 목록 끝이라 더 안 움직이면 홈 인디케이터만 피하면 된다(설정 맨 아래 줄 y=742~758).
            if target.frame == frame {
                return frame.minY >= safeTop && frame.maxY <= bounds.maxY - 60 && target.isHittable
            }
        }
        let frame = target.frame
        return target.exists && frame.minY >= safeTop && frame.maxY <= safeBottom && target.isHittable
    }

    /// 기록 시트는 위쪽이 추천이라 브랜드·최근 음료가 화면 밖이면 아직 만들어지지 않는다(LazyVStack).
    /// 시트가 열린 뒤 천천히 끌어 내려가며 나타날 때까지 찾는다.
    func findInRecordSheet(_ target: XCUIElement, maxDrags: Int = 12) -> Bool {
        guard app.buttons["record-close"].waitForExistence(timeout: 10) else { return false }
        let start = app.windows.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.15, dy: 0.6))
        for _ in 0..<maxDrags {
            if target.waitForExistence(timeout: 1) { return true }
            start.press(
                forDuration: 0.1, thenDragTo: start.withOffset(CGVector(dx: 0, dy: -300)),
                withVelocity: .slow, thenHoldForDuration: 0.3
            )
        }
        return target.waitForExistence(timeout: 1)
    }

    func scrollToTop() {
        for _ in 0..<4 {
            app.swipeDown()
        }
    }

    func tap(_ target: XCUIElement) {
        guard reveal(target) else {
            XCTFail("\(target) 를 화면 안쪽으로 못 가져옴: \(target.frame)")
            return
        }
        target.tap()
    }

    func type(_ text: String, into field: XCUIElement) {
        XCTAssertTrue(
            field.waitForExistence(timeout: 5),
            "\(field) 없음. 현재 화면 계층:\n\(app.debugDescription)"
        )
        field.tap()
        field.typeText(text)
    }

}

extension RecordFlowUITests {
    /// 정산 화면에서 깜빡한 음료를 더 넣으면 남은 양이 그 자리에서 바뀐다(2026-10-02).
    /// 앞 테스트 기록으로 남은 당이 0일 수 있다. 그때는 "넘겼어요" 줄이 바뀌므로 문구 전체가 달라졌는지 본다.
    @MainActor
    func testSettlementAddDrinkUpdatesLeftover() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-screenshotFeeding", "YES"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        let headline = ui.element("feeding-headline")
        XCTAssertTrue(headline.waitForExistence(timeout: 15), "먹이기 화면이 안 열림")
        let before = headline.label

        let add = app.buttons["feeding-add-drink"]
        XCTAssertTrue(add.waitForExistence(timeout: 5), "정산 화면에 음료 추가가 없음")
        add.tap()
        let manual = app.buttons["manual-entry"]
        XCTAssertTrue(manual.waitForExistence(timeout: 5), "음료 추가가 기록 시트를 안 엶")
        manual.tap()
        ui.type("5", into: app.textFields["manual-sugar"])
        app.buttons["manual-save"].tap()

        XCTAssertTrue(add.waitForExistence(timeout: 10), "저장 뒤 정산 화면으로 안 돌아옴")
        let changed = NSPredicate(format: "label != %@", before)
        let result = XCTWaiter().wait(for: [expectation(for: changed, evaluatedWith: headline)], timeout: 5)
        XCTAssertEqual(result, .completed, "음료를 넣었는데 남은 양이 그대로: \(headline.label)")
    }

    /// 건너뛰기는 컵 누르기·방울 끌기 없이 바로 마무리 요약으로 간다(2026-10-02).
    /// 오늘을 마감한 채로 남지만 오늘 화면은 마감 버튼 글자만 바뀌어 뒤 테스트에 영향이 없다.
    @MainActor
    func testSkippingFeedingGoesStraightToSummary() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 단계 상승 무대는 4초 뒤 저절로 닫히는데 CI에선 찾고 누르는 사이에 끝나 버린다(2026-10-28 CI, 누를 자리 없음).
        // 한 장면에 멈춰 두면 눌러야만 닫힌다(누르면 닫히는 길은 그대로).
        app.launchArguments += ["-screenshotFeeding", "YES", "-levelUpAt", "2.5"]
        app.launch()
        completeOnboardingIfPresented(app)

        let skip = app.buttons["feeding-skip"]
        XCTAssertTrue(skip.waitForExistence(timeout: 15), "먹이기 화면에 건너뛰기가 없음")
        XCTAssertTrue(app.buttons["feeding-cup"].exists, "건너뛰기 전에 컵 누르기 단계가 아님")
        skip.tap()

        XCTAssertTrue(app.buttons["feeding-done"].waitForExistence(timeout: 5), "건너뛰기 뒤 요약이 안 뜸")
        XCTAssertFalse(app.buttons["feeding-skip"].exists, "요약에 건너뛰기가 남음")
        app.buttons["feeding-done"].tap()
        XCTAssertTrue(app.buttons["feeding-done"].waitForNonExistence(timeout: 5), "완료를 눌러도 먹이기 화면이 안 닫힘")

        // 첫 마감 알림 질문이 먼저 뜨고, 닫아야 무대가 열린다(2026-10-27 CI, 질문이 무대를 가렸음).
        let noReminder = app.buttons.matching(identifier: "reminder-no")
        // 한 번만 묻는다. 시뮬레이터에서 이미 물었으면 안 뜬다.
        if noReminder.firstMatch.waitForExistence(timeout: 5) {
            noReminder.allElementsBoundByIndex.first { $0.isHittable }?.tap()
            XCTAssertTrue(noReminder.firstMatch.waitForNonExistence(timeout: 5), "알림 질문이 안 닫힘")
        }

        // 마감하면 2주 스탬프판이 먼저 떠서 한 칸 찍고, 닫아야 무대가 열린다(2026-11-05).
        // X는 찍는 연출이 끝나야 켜진다(2026-11-06).
        let stampClose = app.buttons["stamp-close"]
        XCTAssertTrue(stampClose.waitForExistence(timeout: 10), "마감 뒤 스탬프판이 안 뜸")
        let closable = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isEnabled == true"), object: stampClose)
        XCTAssertEqual(XCTWaiter().wait(for: [closable], timeout: 10), .completed, "찍는 연출이 끝났는데 X가 안 켜짐")
        stampClose.tap()
        XCTAssertTrue(stampClose.waitForNonExistence(timeout: 5), "X를 눌러도 스탬프판이 안 닫힘")

        // 첫 먹이기 직후 두 면 모두 "처음 만난 사이" 무대(2026-10-27). 첫 무대가 끝나면 다른 컵으로 저절로 넘어가 이어서 뜬다.
        // 둘 다 보고 닫아 둬야 뒤 테스트·스크린샷에 무대가 안 남는다.
        let ui = Driver(app: app)
        let stage = ui.element("levelup-stage")
        let summary = app.descendants(matching: .any)["cup-summary"]
        // 무대는 0.8초 뒤에 열리니 그 전에 지금 컵을 읽어 둔다.
        XCTAssertTrue(summary.waitForExistence(timeout: 5))
        let firstOnSugar = summary.label.hasPrefix("당 남은")
        XCTAssertTrue(stage.waitForExistence(timeout: 10), "첫 먹이기 뒤 첫 만남 무대가 안 뜸")
        XCTAssertTrue(stage.label.contains("처음 만난 사이"), "첫 만남 문구가 아님: \(stage.label)")
        stage.tap()
        XCTAssertTrue(summary.waitForLabel(prefix: firstOnSugar ? "카페인 남은" : "당 남은", timeout: 5), "다른 컵으로 저절로 안 넘어감: \(summary.label)")
        XCTAssertTrue(stage.waitForExistence(timeout: 10), "넘어간 컵에 두 번째 무대가 안 뜸")
        XCTAssertTrue(stage.label.contains("처음 만난 사이"), "두 번째 무대가 첫 만남이 아님: \(stage.label)")
        stage.tap()
        XCTAssertTrue(stage.waitForNonExistence(timeout: 3), "눌렀는데 두 번째 무대가 안 닫힘")

        // 마감 뒤 연출이 다 끝나면 이용 기록 동의 카드가 한 번 뜬다(2026-11-19). 거절해 둬야 넘기기·뒤 테스트가 안 막힌다.
        // 시뮬레이터에서 이미 답했으면 안 뜬다.
        let decline = app.buttons["consent-decline"]
        if decline.waitForExistence(timeout: 5) {
            decline.tap()
            XCTAssertTrue(decline.waitForNonExistence(timeout: 3), "거절해도 동의 카드가 안 닫힘")
        }

        // 정리: 당 컵으로 되돌린다. 넘어간 컵이 저장돼 뒤 테스트가 카페인 컵에서 시작했다(2026-10-27 CI).
        if summary.label.hasPrefix("카페인 남은") {
            let window = app.windows.firstMatch
            let right = window.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.5))
            let left = window.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.5))
            left.press(forDuration: 0.1, thenDragTo: right, withVelocity: .slow, thenHoldForDuration: 0.6)
        }
        XCTAssertTrue(summary.waitForLabel(prefix: "당 남은", timeout: 5), "당 컵으로 안 돌아옴: \(summary.label)")

        // 건너뛴 먹이기는 적립이 없어 추이 열쇠·병뚜껑 상자가 오지 않는다(첫 보상은 그날이 확정되는 다음 날 적립 뒤).
        // 상자가 없으니 무대가 끝나면 위 버튼이 그대로 눌려야 한다(2026-11-06 CI, 녹화로 확인).
        let enabled = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isEnabled == true"), object: app.buttons["open-settings"])
        XCTAssertEqual(XCTWaiter().wait(for: [enabled], timeout: 5), .completed, "무대가 끝났는데 설정 버튼이 잠겨 있음")
    }

    /// 동의 카드는 전문을 펼치고 접을 수 있고, 거절하면 닫힌다(2026-11-19). 카드는 `-screenshotConsent`로 바로 연다.
    /// 이름을 testSkipping… 뒤에 둔다. 거기서 실제 마감 뒤 카드를 이미 거절해 두어 여기서 거절해도 바뀌는 게 없다.
    @MainActor
    func testTodayConsentCardExpandsAndDeclines() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-screenshotConsent", "summary"]
        app.launch()
        completeOnboardingIfPresented(app)

        let more = app.buttons["consent-more"]
        XCTAssertTrue(more.waitForExistence(timeout: 10), "동의 카드가 안 뜸")
        XCTAssertTrue(app.buttons["consent-accept"].exists, "동의 버튼이 없음")
        XCTAssertFalse(app.staticTexts["제1조 (목적)"].exists, "접힌 카드에 전문이 보임")
        more.tap()
        XCTAssertTrue(app.staticTexts["제1조 (목적)"].waitForExistence(timeout: 3), "전문 보기를 눌러도 전문이 안 펼쳐짐")
        more.tap()
        XCTAssertTrue(app.staticTexts["제1조 (목적)"].waitForNonExistence(timeout: 3), "전문 접기를 눌러도 안 접힘")

        let decline = app.buttons["consent-decline"]
        decline.tap()
        XCTAssertTrue(decline.waitForNonExistence(timeout: 3), "거절해도 동의 카드가 안 닫힘")
    }

    /// 설정 개인정보 묶음에 동의 스위치와 「전문 보기」가 있다. 스위치는 실제 전송이 걸려 있어 누르지 않는다.
    @MainActor
    func testSettingsConsentTextOpens() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launch()
        completeOnboardingIfPresented(app)
        // 오늘 화면이 자리 잡기 전에 누른 설정 탭이 그냥 사라졌다(2026-12-01 main 0bc6b3b 녹화, 잠금 사유 없음).
        // 오늘 화면을 기다렸다 누르고, 설정이 안 열렸으면 한 번 더 누른다.
        XCTAssertTrue(app.descendants(matching: .any)["cup-summary"].waitForExistence(timeout: 15), "오늘 화면이 안 뜸")
        let settingsClose = app.buttons["settings-close"]
        app.buttons["open-settings"].tap()
        if !settingsClose.waitForExistence(timeout: 5) { app.buttons["open-settings"].tap() }
        XCTAssertTrue(settingsClose.waitForExistence(timeout: 5), "설정이 안 열림")
        let ui = Driver(app: app)

        let text = app.buttons["consent-text"]
        ui.reveal(text)
        XCTAssertTrue(app.switches["usage-consent"].exists, "설정에 이용 기록 제공 스위치가 없음")
        ui.tap(text)
        let close = app.buttons["consent-text-close"]
        XCTAssertTrue(close.waitForExistence(timeout: 5), "전문 보기가 안 열림")
        XCTAssertTrue(app.staticTexts["제1조 (목적)"].exists, "전문 화면에 제1조가 없음")
        close.tap()
        XCTAssertTrue(text.waitForExistence(timeout: 5), "닫으면 설정으로 돌아와야 한다")
    }

    /// 설정 > 메뉴 상세정보(SPEC §4.4, 2026-12-12): 브랜드 → 메뉴 → 상세로 들어가 값 옆 "추정"을 보고, 뒤로 한 단씩 돌아온다.
    /// 기록 화면에서는 "추정"이 빠졌고 여기서만 보인다. 이름을 testRecording… 뒤에 오게 둔다.
    @MainActor
    func testSettingsMenuInfoShowsEstimateTag() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launch()
        completeOnboardingIfPresented(app)
        XCTAssertTrue(app.descendants(matching: .any)["cup-summary"].waitForExistence(timeout: 15), "오늘 화면이 안 뜸")
        let settingsClose = app.buttons["settings-close"]
        app.buttons["open-settings"].tap()
        if !settingsClose.waitForExistence(timeout: 5) { app.buttons["open-settings"].tap() }
        XCTAssertTrue(settingsClose.waitForExistence(timeout: 5), "설정이 안 열림")
        let ui = Driver(app: app)

        ui.tap(app.buttons["open-menu-info"])
        let brand = app.buttons["menu-info-brand-bluebottle"]
        // 블루보틀은 브랜드 목록 아래쪽이라 화면 밖 줄은 아직 없다. 스크롤해서 꺼낸 뒤 누른다.
        XCTAssertTrue(ui.reveal(brand), "메뉴 상세정보에 블루보틀이 없음")
        brand.tap()
        let drink = app.buttons["menu-info-drink-bluebottle:뉴올리언스:both"]
        XCTAssertTrue(ui.reveal(drink), "블루보틀 메뉴에 뉴올리언스가 없음")
        drink.tap()

        let estimated = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@ AND label CONTAINS %@", "181 mg", "추정")).firstMatch
        XCTAssertTrue(estimated.waitForExistence(timeout: 5), "뉴올리언스 카페인 줄에 추정 표시가 없음")

        app.navigationBars.buttons.firstMatch.tap()
        XCTAssertTrue(drink.waitForExistence(timeout: 5), "뒤로 가면 블루보틀 메뉴 목록이어야 한다")
        app.navigationBars.buttons.firstMatch.tap()
        XCTAssertTrue(brand.waitForExistence(timeout: 5), "뒤로 가면 브랜드 목록이어야 한다")
    }

    /// 편의점은 메뉴가 수천 개라 검색 우선 화면이다(2026-10-01). 검색 전에는 목록이 없고,
    /// 띄어쓰기를 섞어 쳐도 붙여 쓴 제품명이 나와야 한다. 기록은 남기지 않는다.
    /// 이름을 testRecording… 뒤에 오게 둔다(첫 테스트가 새 시뮬레이터의 온보딩을 확인한다).
    @MainActor
    func testStoreDrinkSearchIgnoresSpaces() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 기록은 컵을 눌러 연다(record-add = 컵 장면). 캐릭터가 누른 자리에 있으면 움찔만 하므로 자세를 멈춰 둔다.
        app.launchArguments += ["-idleAt", "0"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        let add = app.buttons["record-add"]
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap()
        let cvs = app.buttons["brand-cvs"]
        XCTAssertTrue(ui.findInRecordSheet(cvs), "기록 시트에 편의점이 없음")
        ui.tap(cvs)

        let field = app.textFields.matching(NSPredicate(format: "placeholderValue == %@", "제품 이름 검색")).firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 10), "편의점 화면에 검색 칸이 없음")
        let rows = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "drink-cvs:"))
        XCTAssertEqual(rows.count, 0, "검색 전에 편의점 목록이 그려짐")

        ui.type("바나나 맛우유", into: field)
        let banana = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@ AND label CONTAINS %@", "drink-cvs:", "바나나맛우유")
        ).firstMatch
        XCTAssertTrue(banana.waitForExistence(timeout: 10), "띄어 쓴 검색어로 바나나맛우유가 안 나옴")
    }

    /// 기록 시트에서 "브랜드 + 메뉴"로 치면 브랜드 줄이 뜨고, 누르면 그 브랜드 메뉴 검색 칸에 메뉴 말이 들어가 있다.
    @MainActor
    func testSearchingBrandNameOpensBrandMenuWithMenuQuery() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-idleAt", "0"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        let add = app.buttons["record-add"]
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap()
        let field = app.textFields.matching(NSPredicate(format: "placeholderValue == %@", "메뉴 이름으로 찾기")).firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 10), "기록 시트에 검색 칸이 없음")
        ui.type("스타벅스 라떼", into: field)

        let brandRow = app.buttons["search-brand-starbucks"]
        XCTAssertTrue(brandRow.waitForExistence(timeout: 10), "검색 결과에 스타벅스 줄이 없음")
        let scopedHit = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "drink-starbucks:")).firstMatch
        XCTAssertTrue(scopedHit.waitForExistence(timeout: 5), "스타벅스 안 라떼 결과가 없음")
        ui.tap(brandRow)

        let menuField = app.textFields.matching(NSPredicate(format: "placeholderValue == %@", "메뉴 검색")).firstMatch
        XCTAssertTrue(menuField.waitForExistence(timeout: 10), "스타벅스 메뉴 화면이 안 열림")
        XCTAssertEqual(menuField.value as? String, "라떼", "브랜드 메뉴 검색 칸에 메뉴 말이 안 넘어감")
        let menuHit = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "drink-starbucks:")).firstMatch
        XCTAssertTrue(menuHit.waitForExistence(timeout: 5), "스타벅스 메뉴 화면에 라떼 결과가 없음")
    }

    /// 브랜드 카드를 길게 눌러 즐겨찾기하면 격자 맨 앞에 서고, 브랜드 메뉴 제목 옆 별로 해제하면 제자리로 간다.
    @MainActor
    func testStarredBrandMovesToFrontOfRecordSheet() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-idleAt", "0"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        let add = app.buttons["record-add"]
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap()
        let paik = app.buttons["brand-paik"]
        let starbucks = app.buttons["brand-starbucks"]
        XCTAssertTrue(ui.findInRecordSheet(paik), "기록 시트에 빽다방이 없음")
        ui.reveal(paik)
        paik.press(forDuration: 1.0)
        // "즐겨찾기" 글자는 최근 음료 줄의 별과 겹쳐 식별자로 찾는다.
        let star = app.buttons["brand-favorite-menu"].firstMatch
        XCTAssertTrue(star.waitForExistence(timeout: 5), "길게 눌러도 즐겨찾기 메뉴가 안 뜸")
        star.tap()

        XCTAssertTrue(starbucks.waitForExistence(timeout: 5))
        let first = paik.frame
        XCTAssertTrue(first.minY < starbucks.frame.minY || (first.minY == starbucks.frame.minY && first.minX < starbucks.frame.minX),
                      "즐겨찾기한 빽다방이 맨 앞이 아님: \(first) vs \(starbucks.frame)")

        // 정리: 브랜드 메뉴 제목 옆 별로 해제한다. 남기면 뒤 테스트와 CI 스크린샷 격자 순서가 바뀐다.
        ui.tap(paik)
        let header = app.buttons["brand-favorite"]
        XCTAssertTrue(header.waitForExistence(timeout: 10), "브랜드 메뉴에 별이 없음")
        XCTAssertTrue(header.isSelected, "즐겨찾기한 브랜드인데 별이 꺼져 있음")
        header.tap()
        wait(for: [expectation(for: NSPredicate(format: "isSelected == false"), evaluatedWith: header)], timeout: 5)
        app.tapNavigationBack()

        XCTAssertTrue(add.waitForExistence(timeout: 10))
        add.tap()
        XCTAssertTrue(ui.findInRecordSheet(paik), "다시 연 기록 시트에 빽다방이 없음")
        XCTAssertTrue(starbucks.waitForExistence(timeout: 5))
        let back = starbucks.frame
        XCTAssertTrue(back.minY < paik.frame.minY || (back.minY == paik.frame.minY && back.minX < paik.frame.minX),
                      "해제했는데 빽다방이 아직 스타벅스보다 앞: \(paik.frame) vs \(back)")
    }

    /// 최근 마신 음료의 별을 누르면 그 줄이 즐겨찾기 칸으로 올라가며 별이 찬다(베타 피드백 빌드 517 대표님
    /// "즐겨찾기 눌러도 별이 안차네?"). 앞 테스트가 남긴 기록이 최근 음료로 뜬다.
    @MainActor
    func testStarringRecentDrinkFillsItsStar() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-idleAt", "0"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        let add = app.buttons["record-add"]
        XCTAssertTrue(add.waitForExistence(timeout: 15))
        add.tap()
        let off = app.buttons.matching(NSPredicate(format: "label == %@", "즐겨찾기")).firstMatch
        XCTAssertTrue(ui.findInRecordSheet(off), "기록 시트에 최근 음료 별이 없음")
        XCTAssertFalse(app.buttons["즐겨찾기 해제"].exists, "시작부터 즐겨찾기한 음료가 있음")
        ui.tap(off)

        let on = app.buttons["즐겨찾기 해제"].firstMatch
        XCTAssertTrue(on.waitForExistence(timeout: 5), "별을 눌렀는데 즐겨찾기 줄 별이 안 켜짐")
        XCTAssertTrue(on.isSelected, "즐겨찾기 줄 별이 선택 상태가 아님")

        // 정리: 다시 눌러 해제한다. 남기면 CI 스크린샷의 기록 시트가 바뀐다.
        on.tap()
        wait(for: [expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: app.buttons["즐겨찾기 해제"])], timeout: 5)
    }
}

extension RecordFlowUITests {
    /// 설정에서 메뉴 국가를 미국으로 바꾸면 기록 시트 브랜드가 미국 것으로 바뀐다(SPEC §9.9). 끝나면 한국으로 되돌린다.
    @MainActor
    func testSwitchingMenuCountryShowsThatCountrysBrands() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-idleAt", "0"]
        app.launch()
        completeOnboardingIfPresented(app)

        setMenuCountry(app, to: "미국")
        assertRecordSheetShows(app, brand: "brand-us-starbucks", notBrand: "brand-starbucks")

        setMenuCountry(app, to: "한국")
        assertRecordSheetShows(app, brand: "brand-starbucks", notBrand: "brand-us-starbucks")
    }

    private func setMenuCountry(_ app: XCUIApplication, to name: String) {
        let open = app.buttons["open-settings"]
        XCTAssertTrue(open.waitForExistence(timeout: 15), "설정 버튼이 없음")
        open.tap()
        let picker = app.buttons["menu-country"]
        XCTAssertTrue(picker.waitForExistence(timeout: 5), "설정에 메뉴 국가 행이 없음")
        picker.tap()
        let option = app.buttons[name]
        XCTAssertTrue(option.waitForExistence(timeout: 5), "메뉴 국가 선택지에 \(name)이 없음")
        option.tap()
        let chosen = NSPredicate(format: "label CONTAINS %@ OR value CONTAINS %@", name, name)
        XCTAssertEqual(
            XCTWaiter().wait(for: [XCTNSPredicateExpectation(predicate: chosen, object: picker)], timeout: 5), .completed,
            "메뉴 국가가 \(name)로 안 바뀜: \(picker.label) / \(String(describing: picker.value))"
        )
        app.buttons["settings-close"].tap()
        XCTAssertTrue(open.waitForExistence(timeout: 5), "설정이 안 닫힘")
    }

    @MainActor
    private func assertRecordSheetShows(_ app: XCUIApplication, brand: String, notBrand: String) {
        let add = app.buttons["record-add"]
        XCTAssertTrue(add.waitForExistence(timeout: 10), "컵(기록 열기)이 없음")
        add.tap()
        XCTAssertTrue(Driver(app: app).findInRecordSheet(app.buttons[brand]), "기록 시트에 \(brand)가 없음")
        XCTAssertFalse(app.buttons[notBrand].exists, "다른 나라 브랜드 \(notBrand)가 남아 있음")
        app.buttons["record-close"].tap()
        XCTAssertTrue(app.buttons["open-settings"].waitForExistence(timeout: 5), "기록 시트가 안 닫힘")
    }
}

extension RecordFlowUITests {
    /// 단독 실행이면 온보딩부터 뜬다. 언어·메뉴 국가 "다음" → 건너뛰기 → 당 "다음" → 카페인 "시작". 이미 지났으면 아무것도 안 한다.
    @MainActor
    func completeOnboardingIfPresented(_ app: XCUIApplication) {
        let localeNext = app.buttons["onboarding-locale-next"]
        guard localeNext.waitForExistence(timeout: 5) else { return }
        localeNext.tap()
        let skip = app.buttons["onboarding-skip"]
        XCTAssertTrue(skip.waitForExistence(timeout: 10), "확인 다음에 온보딩 영상이 안 열림")
        skip.tap()
        let next = app.buttons["onboarding-next"]
        XCTAssertTrue(next.waitForExistence(timeout: 5), "당 하루 기준 단계가 안 열림")
        next.tap()
        let start = app.buttons["onboarding-start"]
        XCTAssertTrue(start.waitForExistence(timeout: 5), "온보딩 마지막 장이 안 열림")
        start.tap()
        walkDrinkTutorial(app, firstRun: true)
    }

    /// 온보딩 직후 첫 기록 안내를 끝까지 누른다. 단계마다 그 단계 문구가 붙은 구멍 버튼(`coach-target`)이 떠야 한다.
    /// 컵 → 브랜드 → 맨 위 음료 → 추가 → (줄어든 컵) → 큰 숫자 → 편집 → 지우기 → 닫기.
    /// 첫날 안내(`firstRun`)는 끝에 빈 2주 스탬프판이 뜨고 X로 닫는다. 설정에서 다시 본 안내는 스탬프판이 없다.
    /// 테스트 카드 「첫날 안내 바로 보기」(`rehearsal`)는 첫날과 같이 걷되, 앞 테스트가 남긴 도장·마감이 있어 판·마감 상태는 보지 않는다.
    @MainActor
    func walkDrinkTutorial(_ app: XCUIApplication, firstRun: Bool, rehearsal: Bool = false) {
        let summary = app.descendants(matching: .any)["cup-summary"]
        XCTAssertTrue(summary.waitForExistence(timeout: 15), "오늘 화면이 안 뜸")
        // 첫 단계가 뜰 때(컵 넘겨 보이기가 끝나 당 컵에 돌아온 뒤) 읽는다.
        var before = ""
        let steps = [
            "음료를 기록하려면 컵을 탭하세요",
            "마신 음료의 브랜드를 탭하세요",
            "마신 음료를 탭하세요",
            "추가를 탭하면 기록돼요",
            "음료 기록을 수정하려면 여기를 탭하세요",
            "편집을 탭하세요",
            "빨간 동그라미를 탭하면 지워져요",
            "닫기를 탭하세요",
        ]
        for (index, text) in steps.enumerated() {
            let target = app.buttons
                .matching(NSPredicate(format: "identifier == %@ AND label == %@", "coach-target", text))
                .firstMatch
            XCTAssertTrue(target.waitForExistence(timeout: 15), "안내 \(index + 1)단계(\(text))가 안 뜸:\n\(app.debugDescription)")
            if index == 0 { before = summary.label }
            target.tap()
            if index == 3 {
                // 연습 음료(당 20 g)만큼 컵이 줄어든 채로 돌아온다.
                let dropped = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label != %@", before), object: summary)
                XCTAssertEqual(XCTWaiter().wait(for: [dropped], timeout: 10), .completed, "연습 음료를 넣었는데 컵이 안 줄었음: \(summary.label)")
            }
        }
        if firstRun {
            // 첫날은 이어서 "오늘 마감" 버튼만 밝힌다(정오라 마감 시간 전이어도 뜬다).
            let closeDay = app.buttons
                .matching(NSPredicate(format: "identifier == %@ AND label == %@", "coach-target", "오늘 마감을 탭하세요"))
                .firstMatch
            XCTAssertTrue(closeDay.waitForExistence(timeout: 10), "첫날 기록 안내 뒤 오늘 마감 안내가 안 뜸")
            closeDay.tap()
        }
        XCTAssertTrue(app.buttons["coach-target"].waitForNonExistence(timeout: 5), "닫기 뒤에도 안내가 남아 있음")
        // 연습 음료는 저장하지 않는다. 지웠으니 컵은 안내 전 그대로.
        XCTAssertEqual(summary.label, before, "안내가 끝났는데 컵이 안내 전과 다름")

        let stampClose = app.buttons["stamp-close"]
        if firstRun {
            // 오늘 마감 → 로슈·카인 소개 → 안내 먹이기(저장 없음) → 빈 스탬프판.
            let introSkip = app.buttons["intro-skip"]
            XCTAssertTrue(introSkip.waitForExistence(timeout: 10), "첫날 기록 안내 뒤 캐릭터 소개가 안 뜸")
            introSkip.tap()
            let feedingSkip = app.buttons["feeding-skip"]
            XCTAssertTrue(feedingSkip.waitForExistence(timeout: 15), "소개 뒤 안내 먹이기로 안 이어짐")
            feedingSkip.tap()
            let done = app.buttons["feeding-done"]
            XCTAssertTrue(done.waitForExistence(timeout: 5), "건너뛰기 뒤 요약이 안 뜸")
            done.tap()
            XCTAssertTrue(done.waitForNonExistence(timeout: 5), "완료를 눌러도 먹이기 화면이 안 닫힘")
            XCTAssertTrue(stampClose.waitForExistence(timeout: 5), "첫날 안내 끝에 스탬프판이 안 뜸")
            if !rehearsal {
                let count = app.descendants(matching: .any)["stamp-count"]
                XCTAssertEqual(count.label, "0 / 14", "첫날 스탬프판이 비어 있지 않음")
            }
            stampClose.tap()
            XCTAssertTrue(stampClose.waitForNonExistence(timeout: 5), "X를 눌러도 스탬프판이 안 닫힘")
            if !rehearsal {
                XCTAssertFalse(app.staticTexts["마감함"].exists, "첫날 안내 먹이기가 오늘을 마감해 버림")
            }
        } else {
            XCTAssertFalse(stampClose.waitForExistence(timeout: 2), "다시 본 안내 끝에 스탬프판이 뜸")
        }
    }
}

private extension XCUIApplication {
    /// 테스트 프로세스가 시작한 시각. 모든 테스트가 같은 값을 넘겨 앱 시계가 정오에서 이어 간다(`AppClock.uiTestStart`).
    static let clockStart = Date().timeIntervalSince1970

    /// 첫 실행 건너뛰기(온보딩 영상·캐릭터 소개·첫 먹이기)는 앱에서 뺐다(대표님 2026-11-06). 테스트만 Debug 인자로 다시 띄운다.
    static func withTestSkips() -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments += ["-uiTestSkip", "YES", "-uiClockStart", String(clockStart)]
        return app
    }

    /// 뒤로 가기. 시스템 알림 배너(시뮬레이터 "Ready for Apple Intelligence")가 위 막대를 덮으면 배너가 눌려 설정 앱이 열렸다
    /// (2026-12-01 main c9c08b2). 배너가 사라질 때까지 기다렸다 누르고, 그래도 앱이 밀려났으면 앞으로 불러 다시 누른다.
    @MainActor
    func tapNavigationBack() {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let banner = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", "Apple Intelligence")).firstMatch
        if banner.exists { _ = banner.waitForNonExistence(timeout: 10) }
        navigationBars.buttons.element(boundBy: 0).tap()
        if XCUIApplication(bundleIdentifier: "com.apple.Preferences").wait(for: .runningForeground, timeout: 2) {
            activate()
            navigationBars.buttons.element(boundBy: 0).tap()
        }
    }
}

private extension XCUIElement {
    /// 넘김 애니메이션이 끝나 선택 표시가 바뀔 때까지 기다린다.
    func waitForSelected(timeout: TimeInterval = 3) -> Bool {
        let expectation = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isSelected == true"), object: self)
        return XCTWaiter().wait(for: [expectation], timeout: timeout) == .completed
    }

    /// 스위치 값("0"·"1")이 바뀔 때까지 기다린다.
    func waitForValue(_ value: String, timeout: TimeInterval = 3) -> Bool {
        let expectation = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == %@", value), object: self)
        return XCTWaiter().wait(for: [expectation], timeout: timeout) == .completed
    }

    /// 라벨이 바뀔 때까지 기다린다. 끌기 직후 바로 읽으면 제자리로 붙는 중이라 옛 라벨이 읽힌다.
    func waitForLabel(prefix: String, timeout: TimeInterval = 3) -> Bool {
        let expectation = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label BEGINSWITH %@", prefix), object: self)
        return XCTWaiter().wait(for: [expectation], timeout: timeout) == .completed
    }
}

extension RecordFlowUITests {
    /// 무료 사용자가 두 번째 마음을 받으면 카드에 결제 유도 줄이 붙고, 누르면 선물 페이월이 열린다(§4.9).
    @MainActor
    func testSecondHeartOffersPro() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += [
            "-mockPro", "YES", "-trendsUnlocked", "YES", "-initialTab", "today",
            "-screenshotGift", "weekKept", "-screenshotGiftCard", "YES", "-screenshotHearts", "1",
        ]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        let offer = app.buttons["gift-pro"]
        XCTAssertTrue(offer.waitForExistence(timeout: 15), "두 번째 마음인데 결제 유도 줄이 없음")
        offer.tap()
        XCTAssertTrue(app.buttons["plan-\(ProductIDs.yearly)"].waitForExistence(timeout: 5), "결제 유도 줄을 눌렀는데 페이월이 안 열림")
        app.buttons["paywall-close"].tap()
        XCTAssertTrue(ui.element("cup-summary").waitForExistence(timeout: 5), "페이월을 닫았는데 오늘로 안 돌아옴")
        XCTAssertTrue(ui.element("gift-card").waitForNonExistence(timeout: 3), "페이월에서 돌아왔는데 카드가 남아 있음")
    }

    /// 단계 상승 무대(SPEC §4.9 결정 4): 오늘 화면에 뜨고, 아무 데나 누르면 닫히고 오늘 화면이 다시 눌린다.
    @MainActor
    func testStageEventOnLevelUpCanBeSkipped() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 무대는 실행 직후 시작해 약 4초면 끝난다. 온보딩 확인(5초)을 기다리는 사이 사라지지 않게 장면을 멈춰 둔다.
        app.launchArguments += ["-trendsUnlocked", "YES", "-initialTab", "today", "-screenshotLevelUp", "5", "-levelUpAt", "2.2"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        let stage = ui.element("levelup-stage")
        XCTAssertTrue(stage.waitForExistence(timeout: 15), "단계 상승 무대가 안 뜸")
        XCTAssertTrue(stage.label.contains("됐어요"), "무대 문구가 없음: \(stage.label)")
        stage.tap()
        XCTAssertTrue(stage.waitForNonExistence(timeout: 3), "눌렀는데 무대가 안 닫힘")
        // 숫자 요소는 컵 장면 위에 겹친 보이스오버용이라 누르기를 안 받는다(2026-10-13). 컵 장면이 눌리는지 본다.
        XCTAssertTrue(ui.element("record-add").isHittable, "무대가 닫혔는데 오늘 화면이 안 눌림")
    }

    /// 단계 상승 무대는 건너뛸 수 없다(대표님 2026-11-06): 마지막 무대는 세 줄이 다 뜬 뒤 멈춰 서서 누르기를 기다린다.
    /// 예전 무대 길이(약 4초)를 넘겨도 남아 있고, 닫힐 수 있게 된 뒤 누르면 닫힌다.
    @MainActor
    func testStageEventOnLevelUpWaitsForTapAfterPlaying() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-trendsUnlocked", "YES", "-initialTab", "today", "-screenshotLevelUp", "5"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        let stage = ui.element("levelup-stage")
        XCTAssertTrue(stage.waitForExistence(timeout: 15), "단계 상승 무대가 안 뜸")
        let closable = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == '닫기 가능'"), object: stage)
        XCTAssertEqual(XCTWaiter().wait(for: [closable], timeout: 10), .completed, "연출이 끝났는데 닫을 수 없음")
        sleep(2)
        XCTAssertTrue(stage.exists, "누르기 전에 무대가 저절로 닫힘")
        stage.tap()
        XCTAssertTrue(stage.waitForNonExistence(timeout: 3), "눌렀는데 무대가 안 닫힘")
        XCTAssertTrue(ui.element("record-add").isHittable, "무대가 닫혔는데 오늘 화면이 안 눌림")
    }

    /// 거래 제안(SPEC §4.10): 로슈가 든 상자를 누르면 무대가 뜬다. 첫 거래엔 "다음에"가 없다.
    /// 두 번째부터(`-screenshotTradeRepeat`) "다음에"면 닫히고 상자를 들고 나간다.
    /// 다시 왔을 때 "바꾸기"면 당 면 잔이 초코 프라페로 바뀐다(보관함에서 확인하고 기본 잔으로 되돌린다).
    /// 잔액·다음 제안 시각은 저장소 테스트(`TradeTests`)가 본다. 여기 제안은 Debug `-screenshotTrade`라 저장되지 않는다.
    @MainActor
    func testTradeOfferRefuseThenAccept() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        // 운반 캐릭터는 들어와 선 시각(-giftAt), 무대는 버튼이 다 떠오른 시각(-giftRevealAt)에 멈춰 둔다.
        // 기본 상품은 튜토리얼 상품(카인의 카페라떼)이라 프라페로 고정한다.
        app.launchArguments += [
            "-trendsUnlocked", "YES", "-initialTab", "today", "-screenshotTrade", "offer", "-screenshotTradeItem",
            "choco-frappe", "-giftAt", "3", "-giftRevealAt", "2",
        ]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)
        XCTAssertTrue(ui.element("cup-summary").waitForExistence(timeout: 15))

        let box = app.windows.firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.81))
        let card = ui.element("trade-card")
        box.tap()
        XCTAssertTrue(card.waitForExistence(timeout: 5), "거래 상자를 눌렀는데 무대가 안 뜸")
        XCTAssertTrue(ui.element("trade-item").label.contains("초코 프라페"), "상품 이름이 없음: \(ui.element("trade-item").label)")
        XCTAssertTrue(ui.element("trade-question").label.contains("2개"), "첫 거래 가격이 2가 아님: \(ui.element("trade-question").label)")
        let refuse = app.buttons["trade-refuse"]
        // 첫 거래(바꾼 적 없음)는 거절할 수 없다(대표님 2026-10-31).
        XCTAssertTrue(app.buttons["trade-accept"].waitForExistence(timeout: 3), "바꾸기 버튼이 없음")
        XCTAssertFalse(refuse.exists, "첫 거래인데 다음에 버튼이 있음")

        // 그 뒤 제안은 거절할 수 있다. 바꾼 적이 있는 것처럼 다시 띄운다.
        app.terminate()
        app.launchArguments += ["-screenshotTradeRepeat", "YES"]
        app.launch()
        XCTAssertTrue(ui.element("cup-summary").waitForExistence(timeout: 15))
        box.tap()
        XCTAssertTrue(card.waitForExistence(timeout: 5), "두 번째 거래 상자를 눌렀는데 무대가 안 뜸")
        XCTAssertTrue(refuse.waitForExistence(timeout: 3), "다음에 버튼이 없음")
        refuse.tap()
        XCTAssertTrue(card.waitForNonExistence(timeout: 3), "다음에를 눌렀는데 무대가 남음")
        // 나가고 나면 상자가 없다. 같은 자리를 눌러도 무대가 다시 뜨지 않는다.
        sleep(2)
        box.tap()
        XCTAssertFalse(card.waitForExistence(timeout: 2), "거절했는데 상자가 남아 무대가 또 뜸")

        app.terminate()
        app.launch()
        XCTAssertTrue(ui.element("cup-summary").waitForExistence(timeout: 15))
        box.tap()
        XCTAssertTrue(card.waitForExistence(timeout: 5), "다시 온 거래 상자를 눌렀는데 무대가 안 뜸")
        let accept = app.buttons["trade-accept"]
        XCTAssertTrue(accept.waitForExistence(timeout: 3), "바꾸기 버튼이 없음")
        accept.tap()
        XCTAssertTrue(card.waitForNonExistence(timeout: 3), "바꾸기를 눌렀는데 무대가 남음")
        // 방울이 잔에 떨어지는 적용 연출(약 2.4초) 동안은 버튼이 잠긴다(대표님 2026-11-06).
        let settingsEnabled = XCTNSPredicateExpectation(
            predicate: NSPredicate(format: "isEnabled == true"), object: app.buttons["open-settings"]
        )
        // 느린 러너에서는 한 번 확인에 3~5초가 걸려 6초 안에 두 번밖에 못 봤다(2026-11-25 PR #22 재실행).
        XCTAssertEqual(XCTWaiter().wait(for: [settingsEnabled], timeout: 15), .completed, "적용 연출이 끝났는데 설정 버튼이 잠겨 있음: \(String(describing: app.buttons["open-settings"].value))")

        app.buttons["open-settings"].tap()
        let inventory = ui.element("open-inventory")
        XCTAssertTrue(inventory.waitForExistence(timeout: 5), "설정에 보관함이 없음")
        ui.reveal(inventory)
        inventory.tap()
        let frappe = ui.element("inventory-cup-choco-frappe")
        XCTAssertTrue(frappe.waitForExistence(timeout: 5), "바꿨는데 보관함에 프라페 잔이 없음")
        XCTAssertTrue(frappe.isSelected, "바꿨는데 당 면 잔이 프라페가 아님")
        // 뒤 테스트·스크린샷이 기본 잔으로 찍히게 되돌린다.
        let latte = ui.element("inventory-cup-strawberry-latte")
        latte.tap()
        XCTAssertTrue(latte.waitForSelected(), "기본 잔으로 안 돌아감")
        app.tapNavigationBack()
        app.buttons["settings-close"].tap()
        XCTAssertTrue(app.buttons["open-settings"].waitForExistence(timeout: 5), "설정이 안 닫힘")
    }
}

extension RecordFlowUITests {
    /// 첫 교환 직후 컵 스킨 안내(대표님 2026-11-28): 맺음말 → 설정 버튼 → 설정 보관함 줄 → 보관함 컵 스킨 칸을 실제 화면으로 따라간다.
    /// 끝나면 사용설명서 「컵 스킨 바꾸는 법」으로 다시 본다(맺음말 없이 설정 버튼부터).
    @MainActor
    func testTradeCupSkinGuideWalksToCollection() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-initialTab", "today", "-idleAt", "0", "-screenshotCupSkinGuide", "trade"]
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)
        let next = app.buttons["cup-skin-coach-next"]
        let message = ui.element("cup-skin-coach-message")

        func expectMessage(_ text: String, _ failure: String) {
            let shown = XCTNSPredicateExpectation(predicate: NSPredicate(format: "label CONTAINS %@", text), object: message)
            XCTAssertEqual(XCTWaiter().wait(for: [shown], timeout: 10), .completed, "\(failure): \(message.label)")
        }

        func walkFromSettingsButton() {
            expectMessage("설정에서", "설정 버튼 단계가 안 뜸")
            next.tap()
            XCTAssertTrue(app.buttons["settings-close"].waitForExistence(timeout: 5), "안내에서 넘겼는데 설정이 안 열림")
            expectMessage("보관함에", "설정 보관함 줄 단계가 안 뜸")
            next.tap()
            XCTAssertTrue(ui.element("inventory-cup-strawberry-latte").waitForExistence(timeout: 5), "안내에서 넘겼는데 보관함이 안 열림")
            expectMessage("누르면", "보관함 컵 스킨 단계가 안 뜸")
            next.tap()
            XCTAssertTrue(next.waitForNonExistence(timeout: 5), "확인을 눌렀는데 안내가 남음")
            app.tapNavigationBack()
            app.buttons["settings-close"].tap()
            XCTAssertTrue(app.buttons["open-settings"].waitForExistence(timeout: 5), "설정이 안 닫힘")
        }

        XCTAssertTrue(next.waitForExistence(timeout: 15), "교환 뒤 컵 스킨 안내가 안 뜸")
        expectMessage("친구들과 교환", "첫 단계가 교환 맺음말이 아님")
        next.tap()
        walkFromSettingsButton()
        // 한 번 본 뒤에는 오늘 화면에 다시 안 뜬다.
        XCTAssertFalse(next.waitForExistence(timeout: 3), "다 본 안내가 다시 뜸")

        app.buttons["open-settings"].tap()
        let guide = app.buttons["사용설명서"]
        ui.tap(guide.waitForExistence(timeout: 5) ? guide : app.staticTexts["사용설명서"])
        let cupSkinGuide = app.buttons["guide-cup-skin"]
        XCTAssertTrue(cupSkinGuide.waitForExistence(timeout: 5), "사용설명서를 펼쳐도 컵 스킨 바꾸는 법이 없음")
        ui.tap(cupSkinGuide)
        XCTAssertTrue(next.waitForExistence(timeout: 15), "사용설명서에서 눌렀는데 안내가 안 뜸")
        walkFromSettingsButton()
    }
}

extension RecordFlowUITests {
    /// 하루 기준 단계 따로 한 번(`TrendLimitCoach`): 첫 등장 없이 추이를 열면 그 단계만 뜨고, 넘긴 뒤 다시 열면 안 뜬다.
    @MainActor
    func testTrendLimitCoachShowsOnceOnLaterVisit() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launchArguments += ["-trendsUnlocked", "YES", "-trendLimitCoach", "reset"]
        app.launch()
        completeOnboardingIfPresented(app)

        let next = app.buttons["trend-coach-next"]
        let message = app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "하루 기준은 여기서")).firstMatch
        app.buttons["open-trends"].tap()
        XCTAssertTrue(next.waitForExistence(timeout: 10), "하루 기준 안내가 안 뜸")
        XCTAssertTrue(message.exists, "하루 기준 단계가 아님")
        XCTAssertTrue(app.staticTexts["1 / 1"].exists, "하루 기준 단계만 떠야 함")
        next.tap()
        XCTAssertTrue(next.waitForNonExistence(timeout: 5), "확인을 눌렀는데 안내가 남음")

        app.tapNavigationBack()
        XCTAssertTrue(app.buttons["open-trends"].waitForExistence(timeout: 5), "뒤로 가기로 오늘에 안 돌아옴")
        app.terminate()

        app.launchArguments = app.launchArguments.map { $0 == "reset" ? "on" : $0 }
        app.launch()
        app.buttons["open-trends"].tap()
        XCTAssertTrue(app.descendants(matching: .any)["trend-range"].waitForExistence(timeout: 5), "추이가 안 열림")
        XCTAssertFalse(next.waitForExistence(timeout: 3), "본 하루 기준 안내가 다시 뜸")
        app.tapNavigationBack()
        XCTAssertTrue(app.buttons["open-trends"].waitForExistence(timeout: 5), "뒤로 가기로 오늘에 안 돌아옴")
    }
}

extension RecordFlowUITests {
    /// 사용설명서 「위젯 다는 법」(`WidgetGuide`): 누르면 다는 순서 시트가 뜨고 확인으로 닫힌다.
    /// 세 번째 마감 뒤 자동으로 뜨는 길은 CI 스크린샷 `widget-guide`(데모 기록 위)로 본다.
    @MainActor
    func testWidgetGuideOpensFromManual() throws {
        continueAfterFailure = false
        let app = XCUIApplication.withTestSkips()
        app.launch()
        completeOnboardingIfPresented(app)
        let ui = Driver(app: app)

        app.buttons["open-settings"].tap()
        let guide = app.buttons["사용설명서"]
        ui.tap(guide.waitForExistence(timeout: 5) ? guide : app.staticTexts["사용설명서"])
        let widgetGuide = app.buttons["guide-widget"]
        XCTAssertTrue(widgetGuide.waitForExistence(timeout: 5), "사용설명서를 펼쳐도 위젯 다는 법이 없음")
        ui.tap(widgetGuide)

        let next = app.buttons["widget-guide-next"]
        XCTAssertTrue(next.waitForExistence(timeout: 10), "위젯 다는 법 시트가 안 뜸")
        let counter = app.staticTexts["widget-guide-page"]
        XCTAssertEqual(counter.label, "1 / 6", "첫 장이 위젯 종류가 아님")
        for page in 2...6 {
            next.tap()
            let label = "\(page) / 6"
            let moved = NSPredicate { _, _ in counter.label == label }
            wait(for: [XCTNSPredicateExpectation(predicate: moved, object: nil)], timeout: 5)
        }
        next.tap()
        XCTAssertTrue(next.waitForNonExistence(timeout: 5), "마지막 장 확인을 눌렀는데 시트가 남음")
        XCTAssertTrue(app.buttons["open-settings"].waitForExistence(timeout: 5), "오늘 화면으로 안 돌아옴")
    }
}
