import Foundation
import OSLog

/// 퍼널 이벤트 이름·값(SPEC §9.10 1~8). 화면은 `UsageReporter.shared?.log(...)` 한 줄만 부른다.
struct UsageEventDraft: Equatable, Sendable {
    let type: String
    let parameters: [String: String]
}

/// 기록 시트에서 음료를 고른 길.
enum EntryPath: String, Sendable {
    case search
    case brandMenu
    case favorite
    case recent
    /// 기록 시트의 추천·더 가벼운 선택.
    case recommend
    case manual
    /// Large 위젯 선반(앱을 열지 않고 기록).
    case widget
}

/// 기록 시트를 연 화면. 정산 화면에서 넣은 잔은 깜빡한 음료다.
enum EntryPlace: String, Sendable {
    case today
    case feeding
    case dayLog
    case widget
}

/// 하루를 닫은 방식. `drank`는 어젯밤 화면의 "마셨어요"(적립 없이 닫음).
enum DayCloseKind: String, Sendable {
    case closeToday
    case pastDay
    case drank
}

/// 페이월을 연 곳. 잠긴 기능에서 왔으면 그 기능 이름이다.
enum PaywallOrigin: String, Sendable {
    case trialAfterTrade
    case proButton
    case settings
    case testCard
    case monthlyTrends
    case reductionGoal
    case gifts

    init(_ feature: ProFeature) {
        switch feature {
        case .monthlyTrends: self = .monthlyTrends
        case .reductionGoal: self = .reductionGoal
        case .gifts: self = .gifts
        }
    }
}

/// 페이월을 닫을 때의 결과.
enum PaywallResult: String, Sendable {
    case closed
    case trialStarted
    case purchased
    case restored
}

/// 마감 알림을 정한 곳과 결과. `notNow`는 앱 안 질문에서 "괜찮아요"(iOS 권한 창 없음).
enum ReminderPlace: String, Sendable {
    case prompt
    case settings
}

enum ReminderResult: String, Sendable {
    case granted
    case denied
    case notNow
    case turnedOff
}

enum UsageEvents {
    static func entryLogged(path: EntryPath, place: EntryPlace, brandID: String?) -> UsageEventDraft {
        var parameters = ["path": path.rawValue, "place": place.rawValue]
        if let brandID { parameters["brandID"] = brandID }
        return UsageEventDraft(type: "entry_logged", parameters: parameters)
    }

    static func firstEntryLogged(daysSinceInstall: Int) -> UsageEventDraft {
        UsageEventDraft(type: "first_entry_logged", parameters: ["daysSinceInstall": String(daysSinceInstall)])
    }

    static func onboardingCompleted(reelSkipped: Bool, limits: DailyLimits) -> UsageEventDraft {
        UsageEventDraft(
            type: "onboarding_completed",
            parameters: [
                "reelSkipped": String(reelSkipped),
                "sugarLimitBand": String(DayBundle.band(limits.sugarG, width: 25)),
                "caffeineLimitBand": String(DayBundle.band(limits.caffeineMg, width: 100)),
            ])
    }

    static func dayClosed(_ kind: DayCloseKind) -> UsageEventDraft {
        UsageEventDraft(type: "day_closed", parameters: ["kind": kind.rawValue])
    }

    /// 페이월 한 번 = 이벤트 하나. 닫힐 때 마지막으로 고른 요금제와 결과를 같이 보낸다.
    static func paywallShown(origin: PaywallOrigin, planID: String, result: PaywallResult) -> UsageEventDraft {
        let plan = planID.split(separator: ".").last.map(String.init) ?? planID
        return UsageEventDraft(
            type: "paywall_shown", parameters: ["origin": origin.rawValue, "plan": plan, "result": result.rawValue])
    }

    /// 기준은 음료 통계와 같은 구간(당 25 g, 카페인 100 mg)으로만 보낸다.
    static func goalStarted(side: CupSide, weeks: Int, startLimit: Double, target: Double) -> UsageEventDraft {
        UsageEventDraft(
            type: "goal_started",
            parameters: [
                "side": side.rawValue, "weeks": String(weeks),
                "startLimitBand": String(DayBundle.band(startLimit, width: bandWidth(side))),
                "targetBand": String(DayBundle.band(target, width: bandWidth(side))),
            ])
    }

    static func goalStopped(side: CupSide, achievedWeeks: Int, evaluatedWeeks: Int) -> UsageEventDraft {
        UsageEventDraft(
            type: "goal_stopped",
            parameters: [
                "side": side.rawValue, "achievedWeeks": String(achievedWeeks),
                "evaluatedWeeks": String(evaluatedWeeks),
            ])
    }

    static func goalReached(side: CupSide, weeks: Int) -> UsageEventDraft {
        UsageEventDraft(type: "goal_reached", parameters: ["side": side.rawValue, "weeks": String(weeks)])
    }

    static func reminderAnswered(place: ReminderPlace, result: ReminderResult) -> UsageEventDraft {
        UsageEventDraft(type: "reminder_answered", parameters: ["place": place.rawValue, "result": result.rawValue])
    }

    static func widgetState(count: Int) -> UsageEventDraft {
        UsageEventDraft(type: "widget_state", parameters: ["installed": String(count > 0), "count": String(count)])
    }

    private static func bandWidth(_ side: CupSide) -> Int {
        switch side {
        case .sugar: 25
        case .caffeine: 100
        }
    }

    static func tradeOffer(itemID: String, accepted: Bool) -> UsageEventDraft {
        UsageEventDraft(type: "trade_offer", parameters: ["itemID": itemID, "accepted": String(accepted)])
    }

    /// 결과가 0개였던 검색어(SPEC §9.10). 브랜드 메뉴 안에서 찾았으면 그 브랜드를 같이 보낸다.
    /// 보낼 수 없는 글(`searchText`가 거른 것)이면 nil.
    static func searchFailed(query: String, place: EntryPlace, brandID: String?, thenManual: Bool) -> UsageEventDraft? {
        guard let text = searchText(query) else { return nil }
        var parameters = [
            "query": text, "place": place.rawValue, "scope": brandID == nil ? "all" : "brand",
            "thenManual": String(thenManual),
        ]
        if let brandID { parameters["brandID"] = brandID }
        return UsageEventDraft(type: "search_failed", parameters: parameters)
    }

    /// 공백을 한 칸으로 줄이고 20자까지만. 글자가 없거나, 숫자가 7개 이상(전화번호 등)이거나, `@`(이메일)가 있으면 보내지 않는다.
    static func searchText(_ raw: String) -> String? {
        let text = raw.split(whereSeparator: \.isWhitespace).joined(separator: " ")
        guard text.contains(where: \.isLetter), !text.contains("@"), text.filter(\.isNumber).count < 7 else { return nil }
        return String(text.prefix(20))
    }
}

extension UsageReporter {
    /// 가장 이른 정산 행(앱을 처음 연 날)과 그때의 하루 경계 시각. "첫 기록이 설치 후 며칠째"에 쓴다.
    static let installDayKey = "usageInstallDay"
    static let installBoundaryKey = "usageInstallBoundaryHour"
    static let firstEntryKey = "usageFirstEntryLogged"

    private static let eventLogger = Logger(subsystem: "com.sugarcap.app", category: "usage")

    /// 퍼널 이벤트 하나. 실패해도 화면 동작은 그대로 두고 로그만 남긴다.
    func log(_ draft: UsageEventDraft) {
        do {
            try record(type: draft.type, scope: .install, parameters: draft.parameters)
        } catch {
            Self.eventLogger.error("\(draft.type, privacy: .public) 기록 실패: \(String(describing: error), privacy: .public)")
        }
    }

    /// 음료 기록 한 건. 이 설치에서 처음이면 `first_entry_logged`도 남긴다.
    func logEntry(path: EntryPath, place: EntryPlace, brandID: String?, now: Date) {
        log(UsageEvents.entryLogged(path: path, place: place, brandID: brandID))
        guard !defaults.bool(forKey: Self.firstEntryKey) else { return }
        defaults.set(true, forKey: Self.firstEntryKey)
        let installDay = defaults.string(forKey: Self.installDayKey).flatMap(DayKey.init(rawValue:))
        let boundary = defaults.object(forKey: Self.installBoundaryKey) as? Int ?? 4
        let today = DayKey(at: now, boundaryHour: boundary)
        log(UsageEvents.firstEntryLogged(daysSinceInstall: installDay.map { max(0, $0.days(until: today)) } ?? 0))
    }

    func noteInstallDay(records: [SettlementRecord], boundaryHour: Int) {
        guard let earliest = records.map(\.day).min() else { return }
        defaults.set(earliest.rawValue, forKey: Self.installDayKey)
        defaults.set(boundaryHour, forKey: Self.installBoundaryKey)
    }

    /// 이 기능 전부터 쓰던 설치는 이미 기록이 있으니 첫 기록을 보내지 않는다. 새 설치의 첫 잔은 `logEntry`가 저장 전에 표시한다.
    func noteExistingEntries(count: Int) {
        guard count > 0 else { return }
        defaults.set(true, forKey: Self.firstEntryKey)
    }
}
