package com.sugarcap.app.settlement

import androidx.room3.withWriteTransaction
import com.sugarcap.app.data.SugarCapDatabase
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.day.DayMath
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.model.Affinity
import com.sugarcap.app.model.DaySettlement
import com.sugarcap.app.today.CupSide
import java.time.Instant
import java.time.ZoneId

/**
 * 정산 행·호감도 행을 읽고 쓴다(SPEC §4.7, iOS SettlementStore.swift). 계산은 [AffinityMath]·[DaySettlement]의 순수 함수에 맡긴다.
 * 행과 호감도를 함께 바꾸는 일은 한 트랜잭션으로 묶는다. 중간에 죽어도 두 번 적립되거나 적립이 빠지지 않는다.
 */
object SettlementStore {
    /** 그날 행. 없으면 만든다(앱을 연 날 표시). */
    suspend fun row(database: SugarCapDatabase, day: DayKey): DaySettlement {
        val dao = database.settlements()
        dao.find(day.rawValue)?.let { return it }
        dao.insertIfAbsent(DaySettlement(day.rawValue))
        return dao.find(day.rawValue) ?: error("정산 행을 넣었는데 읽히지 않음(${day.rawValue})")
    }

    suspend fun records(database: SugarCapDatabase): List<SettlementRecord> = database.settlements().all().mapNotNull { it.record }

    /** 오늘 마감. 연출용 값만 남기고 적립은 하루 경계가 지난 뒤 [finalize]에서 한다. */
    suspend fun close(database: SugarCapDatabase, day: DayKey, totals: DayTotals, now: Instant) {
        database.withWriteTransaction { database.settlements().update(row(database, day).closed(totals, now)) }
    }

    /**
     * 하루가 끝난 날을 최종 값으로 확정하고 적립한다. 이미 확정된 행은 건드리지 않는다.
     * 적립은 [sides](설정 "기록할 것"에서 켠 면)의 캐릭터만 한다. 남은 값은 두 면 다 행에 남긴다.
     */
    suspend fun finalize(
        database: SugarCapDatabase,
        day: DayKey,
        limits: DailyLimits,
        boundaryHour: Int,
        zone: ZoneId,
        sides: List<CupSide>,
        isPro: Boolean,
        now: Instant,
    ): List<FeedResult> = database.withWriteTransaction { finalizeInTransaction(database, day, limits, boundaryHour, zone, sides, isPro, now) }

    /** 어제 미마감 → 먹이기. 하루가 이미 끝났으니 마감과 확정을 한 번에 한다. */
    suspend fun feedPastDay(
        database: SugarCapDatabase,
        day: DayKey,
        limits: DailyLimits,
        boundaryHour: Int,
        zone: ZoneId,
        sides: List<CupSide>,
        isPro: Boolean,
        now: Instant,
    ): List<FeedResult> = database.withWriteTransaction {
        val totals = dayTotals(database, day, limits, boundaryHour, zone)
        database.settlements().update(row(database, day).closed(totals, now))
        finalizeInTransaction(database, day, limits, boundaryHour, zone, sides, isPro, now)
    }

    /** "마셨어요": 적립 없이 닫고 다시 묻지 않는다(§4.7). */
    suspend fun dismissPastDay(database: SugarCapDatabase, day: DayKey, now: Instant) {
        database.withWriteTransaction { database.settlements().update(row(database, day).copy(finalizedAt = now)) }
    }

    private suspend fun finalizeInTransaction(
        database: SugarCapDatabase,
        day: DayKey,
        limits: DailyLimits,
        boundaryHour: Int,
        zone: ZoneId,
        sides: List<CupSide>,
        isPro: Boolean,
        now: Instant,
    ): List<FeedResult> {
        val row = row(database, day)
        if (row.finalizedAt != null) return emptyList()
        val totals = dayTotals(database, day, limits, boundaryHour, zone)
        database.settlements().update(row.finalized(totals, now))
        return sides.map { side -> credit(database, side, side.remaining(totals), side.limit(limits), isPro) }
    }

    /** 그날(하루 경계 기준) 기록 합계. */
    suspend fun dayTotals(database: SugarCapDatabase, day: DayKey, limits: DailyLimits, boundaryHour: Int, zone: ZoneId): DayTotals {
        val (start, end) = day.window(boundaryHour, zone)
        return DayMath.totals(database.entries().between(start, end).map { it.consumption }, limits)
    }

    private suspend fun credit(database: SugarCapDatabase, side: CupSide, left: Double, limit: Double, isPro: Boolean): FeedResult {
        val affinity = affinity(database, side)
        val earned = AffinityMath.credited(AffinityMath.points(left, limit), affinity.points, isPro)
        val next = affinity.copy(points = affinity.points + earned)
        database.affinity().update(next)
        return FeedResult(side, left, affinity.level, next.level)
    }

    suspend fun affinity(database: SugarCapDatabase, side: CupSide): Affinity {
        val dao = database.affinity()
        dao.find(side.characterId)?.let { return it }
        dao.insertIfAbsent(Affinity(side.characterId))
        return dao.find(side.characterId) ?: error("호감도 행을 넣었는데 읽히지 않음(${side.characterId})")
    }
}
