package com.sugarcap.app.settlement

import com.sugarcap.app.R
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.CupSide
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// iOS SugarCap/Sources/Settlement/SettlementMath.swift를 옮겼다. 규칙을 바꾸면 양쪽을 같이 바꾼다.

/** 호감도 적립·단계 계산(SPEC §9.5). 순수 함수만 둔다. */
object AffinityMath {
    const val MAX_LEVEL = 10

    /** 무료로 오를 수 있는 마지막 단계(§9.5·§9.8). 닿으면 점수가 더 쌓이지 않는다. */
    const val FREE_LEVEL_CAP = 3

    /** 먹이기 1회 적립 = `1 + round(남은 양 / 하루 기준 × 9)`, 1~10점. 기준을 넘긴 날(남은 0)도 먹이면 1점이다. */
    fun points(left: Double, limit: Double): Int {
        if (limit <= 0) return 1
        val ratio = min(1.0, max(0.0, left / limit))
        // Swift `.rounded()`는 0.5를 0에서 먼 쪽으로 올린다. 양수만 오므로 roundToInt(반올림 위로)와 같다.
        return 1 + (ratio * 9).roundToInt()
    }

    /**
     * 이번 먹이기로 실제 쌓이는 점수. 무료는 [FREE_LEVEL_CAP] 단계에 닿으면 더 오르지 않는다(2026-10-11 대표님, §9.5).
     * 그 단계 첫 점수에서 멈추고, 이미 그 위인 기존 사용자는 그 자리에서 멈춘다. Pro는 그대로 다 쌓인다.
     */
    fun credited(points: Int, current: Int, isPro: Boolean): Int {
        if (isPro) return points
        return max(0, min(points, threshold(FREE_LEVEL_CAP) - current))
    }

    /**
     * Lv n에 필요한 누적 points(2026-10-27 대표님). Lv2 20, Lv3 40은 하루 3점으로도 일주일에 한 단계.
     * 그 뒤는 단계마다 70점, 하루 4~5점이면 2~2.5주: Lv4 110 … Lv10 530.
     */
    fun threshold(level: Int): Int = when {
        level <= 1 -> 0
        level == 2 -> 20
        else -> 40 + 70 * (level - 3)
    }

    /** 화면에 단계 숫자 대신 보이는 이름(2026-09-26, §4.8). 모두 "사이"로 끝나 "~가 됐어요"로 붙는다. */
    val STAGE_NAMES = listOf(
        R.string.stage_01, R.string.stage_02, R.string.stage_03, R.string.stage_04, R.string.stage_05,
        R.string.stage_06, R.string.stage_07, R.string.stage_08, R.string.stage_09, R.string.stage_10,
    )

    fun stageName(level: Int): String = L10n.text(STAGE_NAMES[level.coerceIn(1, MAX_LEVEL) - 1])

    /** 지금 단계 안에서 다음 단계까지 얼마나 왔는지, 0~1. 마지막 단계면 1. */
    fun progressToNext(points: Int): Double {
        val level = level(points)
        if (level >= MAX_LEVEL) return 1.0
        val start = threshold(level)
        val end = threshold(level + 1)
        return (points - start).toDouble() / (end - start)
    }

    fun level(points: Int): Int {
        var level = 1
        while (level < MAX_LEVEL && points >= threshold(level + 1)) level += 1
        return level
    }
}

/**
 * "오늘 마감"을 열 수 있는지(§4.7). 마감 가능 시각부터 하루 경계 전까지다.
 * 설정 선택지가 마감 18~23시, 경계 0~6시라 두 구간은 겹치지 않는다.
 */
object CloseWindow {
    fun isOpen(now: Instant, closeFromHour: Int, boundaryHour: Int, zone: ZoneId): Boolean {
        val hour = now.atZone(zone).hour
        return hour >= closeFromHour || hour < boundaryHour
    }
}

/** 먹이기 한 번의 결과. 캐릭터 하나당 1개. */
data class FeedResult(val side: CupSide, val left: Double, val levelBefore: Int, val levelAfter: Int) {
    val leveledUp: Boolean get() = levelAfter > levelBefore
}

/** 정산 행 하나의 상태. `DaySettlement`에서 뽑아 계획에 넘긴다. */
data class SettlementRecord(val day: DayKey, val isClosed: Boolean, val isFinalized: Boolean)

/** 오늘 첫 실행에 해야 할 정산(§4.7). */
data class SettlementPlan(
    /** 마감했지만 아직 확정 안 된 지난 날. 하루 경계가 지났으니 최종 값으로 적립한다. */
    val finalize: List<DayKey>,
    val prompt: Prompt?,
) {
    sealed interface Prompt {
        val day: DayKey

        /** 어제 앱은 열었지만 마감하지 않았다 → "어제 남은 음료 먹이기". */
        data class FeedYesterday(override val day: DayKey) : Prompt

        /** 어제 앱을 열지 않았다 → "음료를 안 마셨나요?" */
        data class AskNoDrink(override val day: DayKey) : Prompt
    }
}

object SettlementPlanner {
    /**
     * @param records 앱을 연 날마다 1행. 오늘 행도 포함해서 넘긴다. 가장 이른 행이 설치(첫 실행) 날이다. 그 전 날은 묻지 않는다.
     */
    fun plan(today: DayKey, records: List<SettlementRecord>): SettlementPlan {
        val finalize = records
            .filter { it.day < today && it.isClosed && !it.isFinalized }
            .map { it.day }
            .sorted()

        val yesterday = today.shifted(-1)
        val firstDay = records.minOfOrNull { it.day }
        if (firstDay == null || firstDay > yesterday) return SettlementPlan(finalize, null)

        // 바로 어제만 묻는다. 그 이전 날은 제안 없이 넘어간다.
        val record = records.firstOrNull { it.day == yesterday }
        val prompt = when {
            record == null -> SettlementPlan.Prompt.AskNoDrink(yesterday)
            record.isClosed || record.isFinalized -> null
            else -> SettlementPlan.Prompt.FeedYesterday(yesterday)
        }
        return SettlementPlan(finalize, prompt)
    }
}
