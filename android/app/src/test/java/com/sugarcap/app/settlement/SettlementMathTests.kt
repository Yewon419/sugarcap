package com.sugarcap.app.settlement

import com.sugarcap.app.day.DayKey
import com.sugarcap.app.model.DaySettlement
import com.sugarcap.app.shared.TestStrings
import com.sugarcap.app.today.CupSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

// iOS SugarCap/Tests/SettlementTests.swift의 순수 계산 부분. 저장 시나리오는 androidTest SettlementStoreTests.

class AffinityMathTests {
    init {
        TestStrings.install()
    }

    @Test
    fun pointsRangeFromOneToTen() {
        assertEquals(10, AffinityMath.points(left = 50.0, limit = 50.0))
        assertEquals("기준을 넘긴 날도 먹이면 1점", 1, AffinityMath.points(left = 0.0, limit = 50.0))
        // 25/50 × 9 = 4.5 → 5 (반올림)
        assertEquals(6, AffinityMath.points(left = 25.0, limit = 50.0))
        // 20/50 × 9 = 3.6 → 4
        assertEquals(5, AffinityMath.points(left = 20.0, limit = 50.0))
    }

    @Test
    fun pointsClampRatio() {
        assertEquals(10, AffinityMath.points(left = 80.0, limit = 50.0))
        assertEquals(1, AffinityMath.points(left = -5.0, limit = 50.0))
        assertEquals(1, AffinityMath.points(left = 10.0, limit = 0.0))
    }

    @Test
    fun levelThresholds() {
        assertEquals(listOf(0, 20, 40, 110, 180, 250, 320, 390, 460, 530), (1..10).map(AffinityMath::threshold))

        assertEquals(1, AffinityMath.level(0))
        assertEquals(1, AffinityMath.level(19))
        assertEquals(2, AffinityMath.level(20))
        assertEquals(2, AffinityMath.level(39))
        assertEquals(3, AffinityMath.level(40))
        assertEquals(3, AffinityMath.level(109))
        assertEquals(4, AffinityMath.level(110))
        assertEquals(10, AffinityMath.level(530))
        assertEquals("10단계가 끝", 10, AffinityMath.level(99_999))
    }

    @Test
    fun everyLevelHasAStageNameEndingInSai() {
        assertEquals(AffinityMath.MAX_LEVEL, AffinityMath.STAGE_NAMES.size)
        for (level in 1..AffinityMath.MAX_LEVEL) {
            assertTrue("\"~가 됐어요\"에 붙어야 한다", AffinityMath.stageName(level).endsWith("사이"))
        }
        assertEquals(AffinityMath.stageName(1), AffinityMath.stageName(0))
        assertEquals(AffinityMath.stageName(10), AffinityMath.stageName(99))
    }

    @Test
    fun progressToNextStaysInsideTheCurrentStage() {
        assertEquals(0.0, AffinityMath.progressToNext(0), 0.0001)
        assertEquals(0.5, AffinityMath.progressToNext(10), 0.0001)
        assertEquals("단계가 오르면 다시 0부터", 0.0, AffinityMath.progressToNext(20), 0.0001)
        assertEquals(0.5, AffinityMath.progressToNext(30), 0.0001)
        assertEquals("마지막 단계는 가득", 1.0, AffinityMath.progressToNext(530), 0.0001)
    }

    /** 무료는 3단계(40점)에 닿으면 더 오르지 않는다. 이미 그 위면 그 자리에서 멈추고, Pro면 다 쌓인다(2026-10-11). */
    @Test
    fun freeAffinityStopsAtTheFreeLevelCap() {
        assertEquals("40점에서 멈춘다", 5, AffinityMath.credited(points = 10, current = 35, isPro = false))
        assertEquals(0, AffinityMath.credited(points = 10, current = 40, isPro = false))
        assertEquals("이미 위인 기존 사용자는 그대로", 0, AffinityMath.credited(points = 10, current = 400, isPro = false))
        assertEquals(0, AffinityMath.credited(points = 10, current = 150, isPro = false))
        assertEquals(10, AffinityMath.credited(points = 10, current = 400, isPro = true))
    }
}

class CloseWindowTests {
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")

    private fun isOpen(hour: Int, minute: Int = 0): Boolean = CloseWindow.isOpen(
        LocalDateTime.of(2026, 9, 22, hour, minute).atZone(seoul).toInstant(),
        closeFromHour = 20,
        boundaryHour = 4,
        zone = seoul,
    )

    @Test
    fun opensAtCloseHourAndStaysOpenUntilBoundary() {
        assertFalse("마감 가능 시각 전", isOpen(19, 59))
        assertTrue(isOpen(20, 0))
        assertTrue(isOpen(23, 59))
        assertTrue("자정 넘어도 경계 전이면 같은 하루", isOpen(0, 30))
        assertTrue(isOpen(3, 59))
        assertFalse("경계 시각부터는 새 하루", isOpen(4, 0))
        assertFalse(isOpen(12, 0))
    }
}

class SettlementPlannerTests {
    private val today = DayKey(2026, 9, 22)
    private val yesterday = today.shifted(-1)

    private fun record(day: DayKey, closed: Boolean = false, finalized: Boolean = false) = SettlementRecord(day, closed, finalized)

    @Test
    fun firstDayAsksNothing() {
        val plan = SettlementPlanner.plan(today, listOf(record(today)))
        assertEquals("설치 전 날은 묻지 않는다", SettlementPlan(emptyList(), null), plan)
    }

    @Test
    fun closedYesterdayIsFinalizedWithoutPrompt() {
        val plan = SettlementPlanner.plan(today, listOf(record(yesterday, closed = true), record(today)))
        assertEquals(SettlementPlan(listOf(yesterday), null), plan)
    }

    @Test
    fun openedButUnclosedYesterdayOffersFeeding() {
        val plan = SettlementPlanner.plan(today, listOf(record(yesterday), record(today)))
        assertEquals(SettlementPlan.Prompt.FeedYesterday(yesterday), plan.prompt)
        assertEquals(emptyList<DayKey>(), plan.finalize)
    }

    @Test
    fun missingYesterdayAsksNoDrinkWhenInstalledEarlier() {
        val plan = SettlementPlanner.plan(today, listOf(record(today.shifted(-2), closed = true, finalized = true), record(today)))
        assertEquals(SettlementPlan.Prompt.AskNoDrink(yesterday), plan.prompt)
    }

    @Test
    fun answeredYesterdayIsNotAskedAgain() {
        // "마셨어요" = 마감 없이 확정만.
        val plan = SettlementPlanner.plan(today, listOf(record(yesterday, finalized = true), record(today)))
        assertNull(plan.prompt)
        assertEquals(emptyList<DayKey>(), plan.finalize)
    }

    @Test
    fun onlyYesterdayIsOfferedButOlderClosedDaysStillFinalize() {
        val threeDaysAgo = today.shifted(-3)
        val fourDaysAgo = today.shifted(-4)
        val plan = SettlementPlanner.plan(today, listOf(record(fourDaysAgo), record(threeDaysAgo, closed = true), record(today)))
        // 4일 전 미마감은 묻지 않고, 3일 전 마감분은 확정한다. 어제는 앱을 안 열었다.
        assertEquals(listOf(threeDaysAgo), plan.finalize)
        assertEquals(SettlementPlan.Prompt.AskNoDrink(yesterday), plan.prompt)
    }

    @Test
    fun todayIsNeverFinalized() {
        val plan = SettlementPlanner.plan(today, listOf(record(today, closed = true)))
        assertEquals(emptyList<DayKey>(), plan.finalize)
    }
}

class DaySettlementTests {
    @Test
    fun shrankOnlyCountsTrackedSides() {
        val row = DaySettlement(
            day = "2026-09-21",
            sugarLeftAtCloseG = 30.0,
            caffeineLeftAtCloseMg = 250.0,
            finalSugarLeftG = 20.0,
            finalCaffeineLeftMg = 250.0,
        )
        assertTrue(row.shrankAfterClose())
        assertFalse("카페인만 기록하면 당이 줄어든 건 안내하지 않는다", row.shrankAfterClose(listOf(CupSide.CAFFEINE)))
        assertFalse("확정 전에는 모른다", row.copy(finalSugarLeftG = null).shrankAfterClose())
    }

    @Test
    fun rowWithBadDayHasNoRecord() {
        assertNull(DaySettlement(day = "2026-02-30").record)
    }
}
