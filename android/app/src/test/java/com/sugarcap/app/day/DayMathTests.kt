package com.sugarcap.app.day

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

// iOS SugarCap/Tests/DayMathTests.swift. 기기 시간대를 쓰면 CI(UTC)와 로컬(KST)에서 갈리므로 서울로 고정한다.
private val seoul: ZoneId = ZoneId.of("Asia/Seoul")

private fun seoulInstant(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0) =
    LocalDateTime.of(year, month, day, hour, minute).atZone(seoul).toInstant()

class DayKeyTests {
    @Test
    fun boundaryHourSplitsTheDayAtFourAM() {
        // 경계 4시: 03:59는 아직 전날, 04:00부터 당일.
        assertEquals("2026-09-20", DayKey.at(seoulInstant(2026, 9, 21, 3, 59), 4, seoul).rawValue)
        assertEquals("2026-09-21", DayKey.at(seoulInstant(2026, 9, 21, 4, 0), 4, seoul).rawValue)
    }

    @Test
    fun lateNightBeforeMidnightStaysOnTheSameDay() {
        assertEquals("2026-09-21", DayKey.at(seoulInstant(2026, 9, 21, 23, 30), 4, seoul).rawValue)
    }

    @Test
    fun zeroBoundaryMatchesCalendarDate() {
        assertEquals("2026-09-21", DayKey.at(seoulInstant(2026, 9, 21, 0, 1), 0, seoul).rawValue)
    }

    @Test
    fun rawValueIsZeroPadded() {
        assertEquals("2026-01-05", DayKey(2026, 1, 5).rawValue)
    }

    @Test
    fun shiftCrossesMonthAndYearBoundaries() {
        assertEquals("2027-01-01", DayKey(2026, 12, 31).shifted(1).rawValue)
        assertEquals("2026-02-28", DayKey(2026, 3, 1).shifted(-1).rawValue)
    }

    @Test
    fun shiftRoundTripsToItself() {
        val key = DayKey(2026, 9, 21)
        assertEquals(key, key.shifted(7).shifted(-7))
        assertEquals(7, key.days(key.shifted(7)))
    }

    @Test
    fun orderingIsChronological() {
        val keys = listOf(DayKey(2026, 1, 2), DayKey(2025, 12, 31), DayKey(2026, 1, 10)).sorted()
        assertEquals(listOf("2025-12-31", "2026-01-02", "2026-01-10"), keys.map { it.rawValue })
    }

    @Test
    fun rawValueRoundTripsAndRejectsNonDates() {
        assertEquals(DayKey(2026, 1, 5), DayKey.parse("2026-01-05"))
        assertNull(DayKey.parse("2026-13-01"))
        assertNull(DayKey.parse("2026-01"))
        assertNull(DayKey.parse("abc"))
    }

    /** DB 쿼리 구간(Android 전용). 경계 4시면 그날 04:00 이상 다음 날 04:00 미만이고, 양 끝이 `at`과 맞는다. */
    @Test
    fun windowCoversExactlyTheInstantsOfThatDay() {
        val day = DayKey(2026, 9, 21)
        val (start, end) = day.window(4, seoul)

        assertEquals(seoulInstant(2026, 9, 21, 4), start)
        assertEquals(seoulInstant(2026, 9, 22, 4), end)
        assertEquals(day, DayKey.at(start, 4, seoul))
        assertEquals(day, DayKey.at(end.minusMillis(1), 4, seoul))
        assertEquals(day.shifted(1), DayKey.at(end, 4, seoul))
    }

    /** 서머타임이 있는 지역(미국)에서도 구간 끝이 `at`과 어긋나지 않는다. 2026-03-08 02:00에 한 시간이 빠진다. */
    @Test
    fun windowFollowsDaylightSavingShifts() {
        val newYork = ZoneId.of("America/New_York")
        val day = DayKey(2026, 3, 7)
        val (start, end) = day.window(4, newYork)

        assertEquals(day, DayKey.at(start, 4, newYork))
        assertEquals(day, DayKey.at(end.minusMillis(1), 4, newYork))
        assertEquals(day.shifted(1), DayKey.at(end, 4, newYork))
    }
}

class DayTotalsTests {
    private val limits = DailyLimits(sugarG = 50.0, caffeineMg = 400.0)

    @Test
    fun emptyDayLeavesTheFullLimit() {
        val totals = DayMath.totals(emptyList(), limits)

        assertEquals(0.0, totals.sugarG, 0.0)
        assertEquals(50.0, totals.leftSugarG, 0.0)
        assertEquals(400.0, totals.leftCaffeineMg, 0.0)
        assertEquals(0.0, totals.overSugarG, 0.0)
    }

    @Test
    fun missingValuesAddZeroButDoNotDropTheEntry() {
        // SPEC §9.2: 미공개는 0이 아니다. 합계에만 0으로 더하고 행은 남는다.
        val totals = DayMath.totals(
            listOf(Consumption(sugarG = 20.0, caffeineMg = null), Consumption(sugarG = null, caffeineMg = 150.0)),
            limits,
        )

        assertEquals(20.0, totals.sugarG, 0.0)
        assertEquals(150.0, totals.caffeineMg, 0.0)
        assertEquals(30.0, totals.leftSugarG, 0.0)
        assertEquals(250.0, totals.leftCaffeineMg, 0.0)
    }

    @Test
    fun leftIsClampedAtZeroAndOverflowIsReported() {
        val totals = DayMath.totals(listOf(Consumption(sugarG = 62.0, caffeineMg = 410.0)), limits)

        assertEquals(0.0, totals.leftSugarG, 0.0)
        assertEquals(0.0, totals.leftCaffeineMg, 0.0)
        assertEquals(12.0, totals.overSugarG, 1e-9)
        assertEquals(10.0, totals.overCaffeineMg, 1e-9)
    }

    @Test
    fun exactlyAtTheLimitIsNotOverflow() {
        val totals = DayMath.totals(listOf(Consumption(sugarG = 50.0, caffeineMg = 400.0)), limits)

        assertEquals(0.0, totals.leftSugarG, 0.0)
        assertEquals(0.0, totals.overSugarG, 0.0)
        assertEquals(0.0, totals.overCaffeineMg, 0.0)
    }

    @Test
    fun quantityIsNotMultipliedAgain() {
        // 기록 시점에 수량을 곱해 스냅샷한다. 2잔짜리 기록 하나는 이미 곱해진 값 그대로 더해져야 한다.
        val totals = DayMath.totals(listOf(Consumption(sugarG = 11.0 * 2, caffeineMg = 75.0 * 2)), limits)

        assertEquals(22.0, totals.sugarG, 0.0)
        assertEquals(150.0, totals.caffeineMg, 0.0)
    }
}
