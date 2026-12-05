package com.sugarcap.app.data

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Update
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.model.Entry
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.ZoneId

@Dao
interface EntryDao {
    @Insert
    suspend fun insert(entry: Entry)

    @Update
    suspend fun update(entry: Entry)

    @Delete
    suspend fun delete(entry: Entry)

    /** [start, end) 구간의 기록, 기록 시각 순. */
    @Query("SELECT * FROM entries WHERE loggedAt >= :start AND loggedAt < :end ORDER BY loggedAt")
    fun observeBetween(start: Instant, end: Instant): Flow<List<Entry>>

    @Query("SELECT * FROM entries WHERE loggedAt >= :start AND loggedAt < :end ORDER BY loggedAt")
    suspend fun between(start: Instant, end: Instant): List<Entry>

    /** 한 잔이라도 기록한 적이 있는지. 오늘 화면 첫 안내("컵을 눌러…")를 지울 때 쓴다. */
    @Query("SELECT EXISTS(SELECT 1 FROM entries)")
    fun observeAny(): Flow<Boolean>
}

/** 하루 경계 기준 그날의 기록. 구간은 `DayKey.window`가 정확히 맞춘다. */
fun EntryDao.observeDay(day: DayKey, boundaryHour: Int, zone: ZoneId): Flow<List<Entry>> {
    val (start, end) = day.window(boundaryHour, zone)
    return observeBetween(start, end)
}
