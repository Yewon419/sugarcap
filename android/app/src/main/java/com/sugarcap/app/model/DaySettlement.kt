package com.sugarcap.app.model

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.settlement.AffinityMath
import com.sugarcap.app.settlement.SettlementRecord
import com.sugarcap.app.today.CupSide
import java.time.Instant

/**
 * 하루(경계 시각 기준) 정산 1행(SPEC §2.2). **앱을 연 날마다 만든다.** 행이 없는 날은 "앱을 안 연 날"이고,
 * 가장 이른 행이 설치 날이다(`SettlementPlanner`). iOS SugarCap/Sources/Model/DaySettlement.swift.
 *
 * `…AtClose`는 마감 연출용, 호감도는 `final…`(하루 경계가 지난 뒤의 최종 값)으로만 적립한다.
 */
@Entity(tableName = "settlements")
data class DaySettlement(
    /** `DayKey.rawValue`. */
    @PrimaryKey val day: String,
    val closedAt: Instant? = null,
    val sugarLeftAtCloseG: Double? = null,
    val caffeineLeftAtCloseMg: Double? = null,
    /** 마감 순간 하루 기준을 넘긴 양. "기준 지킨 주" 선물 판정용(SPEC §4.9 결정 4). */
    val sugarOverAtCloseG: Double? = null,
    val caffeineOverAtCloseMg: Double? = null,
    val finalSugarLeftG: Double? = null,
    val finalCaffeineLeftMg: Double? = null,
    /** 적립이 끝났거나(먹이기) 적립 없이 닫혔다("마셨어요"). 다시 묻지 않는다. */
    val finalizedAt: Instant? = null,
) {
    val dayKey: DayKey? get() = DayKey.parse(day)

    val isClosed: Boolean get() = closedAt != null

    val record: SettlementRecord? get() = dayKey?.let { SettlementRecord(it, isClosed, finalizedAt != null) }

    /** 오늘 마감. 연출용 값만 남기고 적립은 하루 경계가 지난 뒤 확정할 때 한다. */
    fun closed(totals: DayTotals, now: Instant): DaySettlement = copy(
        closedAt = now,
        sugarLeftAtCloseG = totals.leftSugarG,
        caffeineLeftAtCloseMg = totals.leftCaffeineMg,
        sugarOverAtCloseG = totals.overSugarG,
        caffeineOverAtCloseMg = totals.overCaffeineMg,
    )

    fun finalized(totals: DayTotals, now: Instant): DaySettlement = copy(
        finalSugarLeftG = totals.leftSugarG,
        finalCaffeineLeftMg = totals.leftCaffeineMg,
        finalizedAt = now,
    )

    /**
     * 마감 뒤에 마신 음료가 있었는지(§4.1 다음 날 안내 "어젯밤 이후 마신 만큼 빠졌어요").
     * [sides](설정 "기록할 것"에서 켠 면) 중 하나라도 줄었으면 참이다.
     */
    fun shrankAfterClose(sides: List<CupSide> = CupSide.entries): Boolean {
        val sugarAtClose = sugarLeftAtCloseG ?: return false
        val caffeineAtClose = caffeineLeftAtCloseMg ?: return false
        val finalSugar = finalSugarLeftG ?: return false
        val finalCaffeine = finalCaffeineLeftMg ?: return false
        return sides.any { side ->
            when (side) {
                CupSide.SUGAR -> finalSugar < sugarAtClose
                CupSide.CAFFEINE -> finalCaffeine < caffeineAtClose
            }
        }
    }
}

/** 캐릭터별 누적 호감도(§2.2). points는 늘기만 한다. 단계는 저장하지 않고 `AffinityMath.level`로 계산한다. */
@Entity(tableName = "affinity")
data class Affinity(
    /** `CupSide.characterId` ("roshu" | "kain"). */
    @PrimaryKey val character: String,
    val points: Int = 0,
) {
    val level: Int get() = AffinityMath.level(points)
}
