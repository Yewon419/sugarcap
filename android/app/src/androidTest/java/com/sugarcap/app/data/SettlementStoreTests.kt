package com.sugarcap.app.data

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.day.DayMath
import com.sugarcap.app.model.Entry
import com.sugarcap.app.settlement.AffinityMath
import com.sugarcap.app.settlement.FeedResult
import com.sugarcap.app.settlement.SettlementPlanner
import com.sugarcap.app.settlement.SettlementRecord
import com.sugarcap.app.settlement.SettlementStore
import com.sugarcap.app.today.CupSide
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 하루 경계 전후 정산 시나리오(iOS SettlementTests.swift `SettlementScenarioTests`, SPEC §8 Phase 2 게이트).
 * 기기 SQLite(인메모리)에 실제로 쓴다. 경계 4시, 당 기준 50 g, 카페인 기준 400 mg.
 */
@RunWith(AndroidJUnit4::class)
class SettlementStoreTests {
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")
    private val limits = DailyLimits.DEFAULT
    private val boundaryHour = 4
    private lateinit var db: SugarCapDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SugarCapDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .build()
    }

    @After
    fun close() {
        db.close()
    }

    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0): Instant =
        LocalDateTime.of(2026, month, day, hour, minute).atZone(seoul).toInstant()

    private suspend fun log(sugar: Double, caffeine: Double?, loggedAt: Instant) {
        db.entries().insert(
            Entry(
                servingId = null,
                quantity = 1,
                loggedAt = loggedAt,
                sugarG = sugar,
                caffeineMg = caffeine,
                drinkName = "테스트",
                brandName = "직접 입력",
                sizeLabel = "",
            ),
        )
    }

    private suspend fun points(side: CupSide): Int = db.affinity().find(side.characterId)?.points ?: 0

    private suspend fun finalize(day: DayKey, now: Instant, sides: List<CupSide> = CupSide.entries, isPro: Boolean = true) =
        SettlementStore.finalize(db, day, limits, boundaryHour, seoul, sides, isPro, now)

    private suspend fun feedPastDay(day: DayKey, now: Instant, sides: List<CupSide> = CupSide.entries, isPro: Boolean = true) =
        SettlementStore.feedPastDay(db, day, limits, boundaryHour, seoul, sides, isPro, now)

    @Test
    fun drinkAfterCloseBeforeBoundaryShrinksTheFinalValue() = runBlocking {
        val day = DayKey(2026, 9, 21)
        log(sugar = 20.0, caffeine = 150.0, loggedAt = at(9, 21, 14))

        // 23:00 마감: 남은 당 30, 카페인 250.
        val (start, end) = day.window(boundaryHour, seoul)
        val atClose = DayMath.totals(db.entries().between(start, end).map { it.consumption }, limits)
        SettlementStore.close(db, day, atClose, at(9, 21, 23))
        assertEquals(30.0, db.settlements().find(day.rawValue)?.sugarLeftAtCloseG)

        // 마감 뒤 01:30(달력상 다음 날, 경계 전) 당 10 g → 21일 몫. 04:05(경계 뒤) 기록은 22일 몫이라 빠지지 않는다.
        log(sugar = 10.0, caffeine = null, loggedAt = at(9, 22, 1, 30))
        log(sugar = 40.0, caffeine = 300.0, loggedAt = at(9, 22, 4, 5))

        // 22일 04:10 첫 실행 → 계획은 21일 확정.
        val now = at(9, 22, 4, 10)
        val today = DayKey.at(now, boundaryHour, seoul)
        SettlementStore.row(db, today)
        val plan = SettlementPlanner.plan(today, SettlementStore.records(db))
        assertEquals(listOf(day), plan.finalize)
        assertNull(plan.prompt)

        val results = finalize(day, now)
        val row = db.settlements().find(day.rawValue)!!

        assertEquals("마감 뒤 경계 전 기록은 그날 몫으로 빠진다", 20.0, row.finalSugarLeftG)
        assertEquals("카페인 미공개 기록은 카인 컵을 줄이지 않는다", 250.0, row.finalCaffeineLeftMg)
        assertTrue(row.shrankAfterClose())
        assertFalse("카페인만 기록하면 당이 줄어든 건 안내하지 않는다", row.shrankAfterClose(listOf(CupSide.CAFFEINE)))
        // 당 20/50 → 1 + round(3.6) = 5, 카페인 250/400 → 1 + round(5.625) = 7
        assertEquals(5, points(CupSide.SUGAR))
        assertEquals(7, points(CupSide.CAFFEINE))
        assertEquals(listOf(CupSide.SUGAR, CupSide.CAFFEINE), results.map { it.side })

        // 다시 확정해도 두 번 적립되지 않는다.
        finalize(day, now)
        assertEquals(5, points(CupSide.SUGAR))
    }

    /** 설정에서 카페인을 끄면 로슈만 적립하고, 카페인 남은 값은 행에 그대로 남긴다(2026-10-06). */
    @Test
    fun onlyTrackedSidesAreCredited() = runBlocking {
        val yesterday = DayKey(2026, 9, 21)
        log(sugar = 30.0, caffeine = 100.0, loggedAt = at(9, 21, 15))

        val results = feedPastDay(yesterday, at(9, 22, 9), sides = listOf(CupSide.SUGAR))

        assertEquals(listOf(CupSide.SUGAR), results.map { it.side })
        assertEquals("끈 카인은 적립하지 않는다", 0, points(CupSide.CAFFEINE))
        assertTrue(points(CupSide.SUGAR) > 0)
        assertEquals("끈 면도 남은 값은 남긴다", 300.0, db.settlements().find(yesterday.rawValue)?.finalCaffeineLeftMg)
    }

    @Test
    fun feedingUnclosedYesterdayCreditsFinalValueOnce() = runBlocking {
        val yesterday = DayKey(2026, 9, 21)
        log(sugar = 60.0, caffeine = 100.0, loggedAt = at(9, 21, 15))

        val results = feedPastDay(yesterday, at(9, 22, 9))

        // 당 초과 → 1점, 카페인 300/400 → 1 + round(6.75) = 8
        assertEquals(1, points(CupSide.SUGAR))
        assertEquals(8, points(CupSide.CAFFEINE))
        assertEquals(0.0, results.first { it.side == CupSide.SUGAR }.left, 0.0)
        assertEquals(listOf(SettlementRecord(yesterday, isClosed = true, isFinalized = true)), SettlementStore.records(db))
    }

    @Test
    fun noDrinkAnswerFeedsFullCups() = runBlocking {
        feedPastDay(DayKey(2026, 9, 21), at(9, 22, 9))
        assertEquals(10, points(CupSide.SUGAR))
        assertEquals(10, points(CupSide.CAFFEINE))
    }

    @Test
    fun drankAnswerClosesWithoutCredit() = runBlocking {
        val yesterday = DayKey(2026, 9, 21)
        val today = yesterday.shifted(1)
        SettlementStore.dismissPastDay(db, yesterday, at(9, 22, 9))
        SettlementStore.row(db, today)

        assertEquals(0, points(CupSide.SUGAR))
        assertNull("마셨어요 뒤에는 다시 묻지 않는다", SettlementPlanner.plan(today, SettlementStore.records(db)).prompt)
    }

    @Test
    fun levelUpIsReported() = runBlocking {
        // 2일 연속 가득 → 20점 → Lv2.
        var last: List<FeedResult> = emptyList()
        for (offset in 0 until 2) last = feedPastDay(DayKey(2026, 9, 10 + offset), Instant.now())
        assertEquals(20, points(CupSide.SUGAR))
        val sugar = last.first { it.side == CupSide.SUGAR }
        assertTrue(sugar.leveledUp)
        assertEquals(2, sugar.levelAfter)
    }

    @Test
    fun freeAffinityStopsAtTheFreeLevelCap() = runBlocking {
        for (offset in 0 until 10) {
            feedPastDay(DayKey(2026, 9, 1 + offset), Instant.now(), sides = listOf(CupSide.SUGAR), isPro = false)
        }
        assertEquals(AffinityMath.threshold(AffinityMath.FREE_LEVEL_CAP), points(CupSide.SUGAR))
        assertEquals(3, AffinityMath.level(points(CupSide.SUGAR)))

        val pro = feedPastDay(DayKey(2026, 9, 20), Instant.now(), sides = listOf(CupSide.SUGAR), isPro = true)
        assertEquals(50, points(CupSide.SUGAR))
        assertFalse(pro.first().leveledUp)
    }
}
