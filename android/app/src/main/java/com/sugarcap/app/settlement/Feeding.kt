package com.sugarcap.app.settlement

import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.today.CupSide

/** 무엇을 먹이는지(iOS FeedingView.swift `FeedingRequest.Kind`). 오늘 화면이 정산 상태를 보고 고른다(SPEC §4.7). */
sealed interface FeedingKind {
    /** 오늘 마감. 적립은 하루가 바뀐 뒤 최종 값으로 한다. */
    data object CloseToday : FeedingKind

    /** 어제 미마감분 또는 "안 마셨어요". 하루가 끝났으니 바로 적립한다. */
    data class PastDay(val day: DayKey) : FeedingKind
}

/**
 * 먹이기 한 번(iOS `FeedingRequest`). [limits]는 컵 단계를 고르는 데만 쓴다. 적립 계산은 저장소가 따로 한다.
 * 넘긴 양은 캐릭터가 살짝 아쉬워할 뿐 죄책감 문구·감점은 없다(§4.7).
 */
data class FeedingRequest(
    val kind: FeedingKind,
    val sugarLeftG: Double,
    val caffeineLeftMg: Double,
    val limits: DailyLimits,
    val sugarOverG: Double = 0.0,
    val caffeineOverMg: Double = 0.0,
) {
    /** 그날 합계. 정산 화면에서 연 기록 시트의 서빙 패널이 "마시면 남는 양"을 계산할 때 쓴다. */
    val totals: DayTotals
        get() = DayTotals(
            sugarG = limits.sugarG - sugarLeftG + sugarOverG,
            caffeineMg = limits.caffeineMg - caffeineLeftMg + caffeineOverMg,
            leftSugarG = sugarLeftG,
            leftCaffeineMg = caffeineLeftMg,
            overSugarG = sugarOverG,
            overCaffeineMg = caffeineOverMg,
        )

    fun left(side: CupSide): Double = when (side) {
        CupSide.SUGAR -> sugarLeftG
        CupSide.CAFFEINE -> caffeineLeftMg
    }

    fun over(side: CupSide): Double = when (side) {
        CupSide.SUGAR -> sugarOverG
        CupSide.CAFFEINE -> caffeineOverMg
    }

    companion object {
        fun of(kind: FeedingKind, totals: DayTotals, limits: DailyLimits): FeedingRequest = FeedingRequest(
            kind = kind,
            sugarLeftG = totals.leftSugarG,
            caffeineLeftMg = totals.leftCaffeineMg,
            limits = limits,
            sugarOverG = totals.overSugarG,
            caffeineOverMg = totals.overCaffeineMg,
        )
    }
}

/** 먹이기 화면이 어떻게 열리는지(iOS `FeedingOpening`). 첫 마감이면 로슈·카인 소개, 그 뒤로는 마감 진입 모션. */
enum class FeedingOpening {
    /** 로슈·카인 소개 영상 → 첫 먹이기 튜토리얼(덮개 + 큰 안내, 건너뛰기 없음). */
    COMPANION_INTRO,

    /** 밤하늘이 차오르는 마감 진입 모션. */
    DUSK,

    /** 모션 없이 바로(동작 줄이기). */
    IMMEDIATE,

    /** 어제 마감 화면의 건너뛰기. 열자마자 저장하고 요약부터 보인다. */
    SKIPPED,
}

/**
 * 어젯밤 마감을 못 한 날, 앱을 열면 가장 먼저 뜨는 전체 화면의 내용(iOS YesterdayGateView.swift `YesterdayGate`).
 * [Kind.ASK_NO_DRINK]면 남은 양은 하루 기준 그대로다(안 마셨다면 가득 먹인다).
 */
data class YesterdayGate(
    val kind: Kind,
    val day: DayKey,
    val sugarLeftG: Double,
    val caffeineLeftMg: Double,
    val limits: DailyLimits,
    val sugarOverG: Double = 0.0,
    val caffeineOverMg: Double = 0.0,
) {
    enum class Kind {
        /** 어제 앱은 열었지만 마감하지 않았다. */
        FEED,

        /** 어제 앱을 열지 않았다. */
        ASK_NO_DRINK,
    }

    fun left(side: CupSide): Double = when (side) {
        CupSide.SUGAR -> sugarLeftG
        CupSide.CAFFEINE -> caffeineLeftMg
    }

    /** "먹이러 가기"·건너뛰기는 그날 남은 양, "안 마셨어요"는 하루 기준만큼 가득. */
    fun request(asNoDrink: Boolean): FeedingRequest = if (asNoDrink) {
        FeedingRequest(FeedingKind.PastDay(day), limits.sugarG, limits.caffeineMg, limits)
    } else {
        FeedingRequest(FeedingKind.PastDay(day), sugarLeftG, caffeineLeftMg, limits, sugarOverG, caffeineOverMg)
    }

    companion object {
        fun of(prompt: SettlementPlan.Prompt, totals: DayTotals, limits: DailyLimits): YesterdayGate = when (prompt) {
            is SettlementPlan.Prompt.FeedYesterday -> YesterdayGate(
                Kind.FEED, prompt.day, totals.leftSugarG, totals.leftCaffeineMg, limits, totals.overSugarG, totals.overCaffeineMg,
            )
            is SettlementPlan.Prompt.AskNoDrink -> YesterdayGate(Kind.ASK_NO_DRINK, prompt.day, limits.sugarG, limits.caffeineMg, limits)
        }
    }
}
