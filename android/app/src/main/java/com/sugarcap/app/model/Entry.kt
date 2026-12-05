package com.sugarcap.app.model

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.sugarcap.app.day.Consumption
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.today.CupSide
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/**
 * 음료 기록 한 건. **기록 시점 값을 스냅샷한다.** 카탈로그가 갱신돼도 과거 기록은 변하지 않는다
 * (SPEC §2.2, data/SCHEMA.md). iOS SugarCap/Sources/Model/Entry.swift.
 */
@Entity(tableName = "entries", indices = [Index("loggedAt")])
data class Entry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    /** 카탈로그 serving 참조. 직접 입력은 카탈로그에 없으므로 null이다. */
    val servingId: String?,
    /** 원두 선택(더벤티). 선택지가 없으면 null. */
    val variantLabel: String? = null,
    val quantity: Int,
    /** 반 잔. 이때 quantity는 1이고 당·카페인은 이미 절반이다. 잔 수 통계는 1잔으로 센다. */
    val halfCup: Boolean = false,
    val loggedAt: Instant,
    /** **수량이 이미 곱해진 총량이다.** null은 0이 아니라 "브랜드 미공개"다. */
    val sugarG: Double?,
    val caffeineMg: Double?,
    /** 비공개 브랜드의 추정치로 기록했는지(`Serving.isEstimated`). */
    val estimated: Boolean = false,
    /** 한 면만 추정이면 그 면의 `CupSide.code`(`Serving.estimatedOnly`). null은 추정이 없거나 두 면 다 추정. */
    val estimatedOnly: String? = null,
    /** 표시용 스냅샷. 카탈로그를 다시 조회하지 않고도 기록 리스트를 그릴 수 있어야 한다. */
    val drinkName: String,
    val brandName: String,
    val sizeLabel: String,
) {
    val consumption: Consumption get() = Consumption(sugarG = sugarG, caffeineMg = caffeineMg)

    val estimatedOnlySide: CupSide? get() = estimatedOnly?.let { code -> CupSide.entries.firstOrNull { it.code == code } }

    fun dayKey(boundaryHour: Int, zone: ZoneId): DayKey = DayKey.at(loggedAt, boundaryHour, zone)
}
