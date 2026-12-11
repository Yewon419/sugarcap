import Foundation

/// 주간 변화율(SPEC §9.10 10, 동의서 제2조 4호). 끝난 주의 하루 평균이 기준 주보다 몇 % 달라졌는지, 켠 면마다 한 건.
/// 하루 묶음처럼 설치 ID 없이 보낸다. 다만 처음 돌 때 지난 기록 전체를 소급한다(대표님 2026-12-08).
enum WeeklyChange {
    static let eventType = "weekly_change"
    /// 이 주(월요일 `DayKey.rawValue`)까지 다 처리했다.
    static let watermarkKey = "usageWeeklyWatermark"
    /// 기준 주와 보내는 주 모두 기록한 날이 이만큼은 돼야 한다.
    static let minimumDays = 3

    struct Change: Equatable {
        let side: CupSide
        /// 그 주 월요일. 보내지 않는다(시각은 `IngestSignal`이 주 단위로 내린다).
        let week: DayKey
        let weekIndex: Int
        let changePct: Int
        let baselineBand: Int
        let recordedDays: Int

        var parameters: [String: String] {
            [
                "side": side.rawValue,
                "weekIndex": String(weekIndex),
                "changePct": String(changePct),
                "baselineBand": String(baselineBand),
                "recordedDays": String(recordedDays),
            ]
        }
    }

    struct Plan: Equatable {
        let changes: [Change]
        let watermark: DayKey
    }

    private struct Week {
        let start: DayKey
        var days = 0
        var sugarG = 0.0
        var caffeineMg = 0.0

        func average(_ side: CupSide) -> Double {
            switch side {
            case .sugar: sugarG / Double(days)
            case .caffeine: caffeineMg / Double(days)
            }
        }
    }

    /// 기록한 날 = 기록이 있거나 마감한 날(`TableCup.recorded`와 같은 기준). 안 적은 날은 0으로 세지 않고 뺀다.
    /// `closedDays` = 마감한 날(0잔 마감 포함). 이번 주와 그 뒤는 아직 안 끝났으니 보지 않는다.
    static func plan(
        entries: [Entry], closedDays: Set<DayKey>, sides: [CupSide], today: DayKey, watermark: DayKey?,
        boundaryHour: Int, calendar: Calendar
    ) -> Plan {
        let thisWeek = today.weekStart(calendar: calendar)
        let lastFinished = thisWeek.shifted(by: -7, calendar: calendar)

        var totals: [DayKey: (sugarG: Double, caffeineMg: Double)] = [:]
        for day in closedDays {
            totals[day] = (sugarG: 0, caffeineMg: 0)
        }
        for entry in entries {
            let day = entry.dayKey(boundaryHour: boundaryHour, calendar: calendar)
            let current = totals[day] ?? (sugarG: 0, caffeineMg: 0)
            totals[day] = (sugarG: current.sugarG + (entry.sugarG ?? 0), caffeineMg: current.caffeineMg + (entry.caffeineMg ?? 0))
        }

        var weeks: [DayKey: Week] = [:]
        for (day, total) in totals where day < thisWeek {
            let start = day.weekStart(calendar: calendar)
            var week = weeks[start] ?? Week(start: start)
            week.days += 1
            week.sugarG += total.sugarG
            week.caffeineMg += total.caffeineMg
            weeks[start] = week
        }

        let full = weeks.values.filter { $0.days >= minimumDays }.sorted { $0.start < $1.start }
        var changes: [Change] = []
        if let baseline = full.first {
            for week in full.dropFirst() where watermark.map({ week.start > $0 }) ?? true {
                for side in sides {
                    let base = baseline.average(side)
                    guard base > 0 else { continue }
                    let percent = (week.average(side) - base) / base * 100
                    changes.append(
                        Change(
                            side: side, week: week.start,
                            weekIndex: baseline.start.days(until: week.start, calendar: calendar) / 7,
                            changePct: Int((percent / 5).rounded()) * 5,
                            baselineBand: DayBundle.band(base, width: bandWidth(side)),
                            recordedDays: week.days))
                }
            }
        }
        return Plan(changes: changes, watermark: watermark.map { max($0, lastFinished) } ?? lastFinished)
    }

    private static func bandWidth(_ side: CupSide) -> Int {
        switch side {
        case .sugar: 25
        case .caffeine: 100
        }
    }
}

extension UsageReporter {
    /// 개정판(주간 변화율)에 동의한 사람만. 아니면 이벤트도 워터마크도 만들지 않아, 다시 동의하면 처음부터 소급한다.
    func recordWeeklyChanges(
        entries: [Entry], closedDays: Set<DayKey>, sides: [CupSide], today: DayKey, boundaryHour: Int,
        calendar: Calendar
    ) throws {
        guard UsageConsent.grantedCurrentRevision(in: defaults) else { return }
        let watermark = defaults.string(forKey: WeeklyChange.watermarkKey).flatMap(DayKey.init(rawValue:))
        let plan = WeeklyChange.plan(
            entries: entries, closedDays: closedDays, sides: sides, today: today, watermark: watermark,
            boundaryHour: boundaryHour, calendar: calendar)
        for change in plan.changes {
            try record(type: WeeklyChange.eventType, scope: .anonymousWeek, parameters: change.parameters)
        }
        defaults.set(plan.watermark.rawValue, forKey: WeeklyChange.watermarkKey)
    }
}
