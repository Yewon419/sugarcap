package com.sugarcap.app.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Update
import com.sugarcap.app.model.Affinity
import com.sugarcap.app.model.DaySettlement
import kotlinx.coroutines.flow.Flow

@Dao
interface SettlementDao {
    @Query("SELECT * FROM settlements WHERE day = :day")
    suspend fun find(day: String): DaySettlement?

    @Query("SELECT * FROM settlements WHERE day = :day")
    fun observe(day: String): Flow<DaySettlement?>

    @Query("SELECT * FROM settlements")
    suspend fun all(): List<DaySettlement>

    /** 한 번이라도 마감한 날이 있는지. 설정 사용설명서 "하루 마감법"을 보일 때 쓴다. */
    @Query("SELECT EXISTS(SELECT 1 FROM settlements WHERE closedAt IS NOT NULL)")
    fun observeAnyClosed(): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(row: DaySettlement)

    @Update
    suspend fun update(row: DaySettlement)
}

@Dao
interface AffinityDao {
    @Query("SELECT * FROM affinity WHERE character = :character")
    suspend fun find(character: String): Affinity?

    @Query("SELECT * FROM affinity")
    fun observeAll(): Flow<List<Affinity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(row: Affinity)

    @Update
    suspend fun update(row: Affinity)
}
