package com.sugarcap.app.day

import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

// iOS SugarCap/Sources/Day/DayMath.swift를 옮겼다. 규칙을 바꾸면 양쪽을 같이 바꾼다.

/**
 * 하루 경계 시각(기본 새벽 4시) 기준의 하루 키.
 *
 * 경계 시각은 설정에서 바뀔 수 있으므로 기록에 저장하지 않고 매번 계산한다.
 * 저장해 두면 사용자가 경계를 바꾼 순간 과거 기록의 날짜가 어긋난다.
 */
data class DayKey(val year: Int, val month: Int, val day: Int) : Comparable<DayKey> {
    val rawValue: String get() = String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day)

    override fun toString(): String = rawValue

    private val date: LocalDate get() = LocalDate.of(year, month, day)

    /** 달력 날짜로 옮긴다. java.time은 날짜 단위로 셈해서 서머타임이 하루를 건너뛰지 않는다. */
    fun shifted(by: Int): DayKey = of(date.plusDays(by.toLong()))

    fun days(until: DayKey): Int = ChronoUnit.DAYS.between(date, until.date).toInt()

    /**
     * 이 날로 묶이는 기록 시각 구간 [start, end). `at`이 고정 시간만큼 당긴 뒤 날짜를 읽으므로
     * 그날 자정과 다음 날 자정에 경계 시간을 더한 두 시각 사이가 정확히 이 날이다.
     */
    fun window(boundaryHour: Int, zone: ZoneId): Pair<Instant, Instant> {
        val offset = Duration.ofHours(boundaryHour.toLong())
        val start = date.atStartOfDay(zone).toInstant().plus(offset)
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().plus(offset)
        return start to end
    }

    override fun compareTo(other: DayKey): Int = compareValuesBy(this, other, DayKey::year, DayKey::month, DayKey::day)

    companion object {
        fun of(date: LocalDate): DayKey = DayKey(date.year, date.monthValue, date.dayOfMonth)

        /** 경계 시각만큼 뒤로 민 뒤 달력 날짜를 읽는다. 경계가 4시면 03:59는 전날, 04:00은 당일이다. */
        fun at(instant: Instant, boundaryHour: Int, zone: ZoneId): DayKey =
            of(instant.minus(Duration.ofHours(boundaryHour.toLong())).atZone(zone).toLocalDate())

        /** `rawValue`("YYYY-MM-DD")를 되읽는다. 달력에 없는 날짜도 null이다. */
        fun parse(rawValue: String): DayKey? {
            val parts = rawValue.split("-").mapNotNull(String::toIntOrNull)
            if (parts.size != 3) return null
            return try {
                of(LocalDate.of(parts[0], parts[1], parts[2]))
            } catch (_: DateTimeException) {
                null
            }
        }
    }
}

/** 하루 기준(SPEC §3). 무료 사용자도 설정에서 바꿀 수 있다. */
data class DailyLimits(val sugarG: Double, val caffeineMg: Double) {
    companion object {
        val DEFAULT = DailyLimits(sugarG = 50.0, caffeineMg = 400.0)
    }
}

/**
 * 기록 한 건이 하루 합계에 더하는 양. **이미 수량이 곱해진 총량이다.** 합계에서 다시 곱하면 이중 계산이다.
 * null은 0이 아니라 "브랜드 미공개"다. 합계에는 0으로 더하되 표시는 "미공개"로 남긴다(SPEC §9.2).
 */
data class Consumption(val sugarG: Double?, val caffeineMg: Double?)

/** 하루치 합계와 남은 양. 컵 높이(§4.1)와 먹이기 적립(§4.7)이 이 값을 읽는다. */
data class DayTotals(
    val sugarG: Double,
    val caffeineMg: Double,
    val leftSugarG: Double,
    val leftCaffeineMg: Double,
    val overSugarG: Double,
    val overCaffeineMg: Double,
)

object DayMath {
    /** 남은 양 = `max(0, 하루 기준 − 그날 합계)`, 넘긴 양 = `max(0, 합계 − 기준)` (SPEC §2.2). */
    fun totals(consumptions: List<Consumption>, limits: DailyLimits): DayTotals {
        var sugar = 0.0
        var caffeine = 0.0
        for (item in consumptions) {
            sugar += item.sugarG ?: 0.0
            caffeine += item.caffeineMg ?: 0.0
        }
        return DayTotals(
            sugarG = sugar,
            caffeineMg = caffeine,
            leftSugarG = maxOf(0.0, limits.sugarG - sugar),
            leftCaffeineMg = maxOf(0.0, limits.caffeineMg - caffeine),
            overSugarG = maxOf(0.0, sugar - limits.sugarG),
            overCaffeineMg = maxOf(0.0, caffeine - limits.caffeineMg),
        )
    }
}
