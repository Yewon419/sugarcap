package com.sugarcap.app.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Update
import com.sugarcap.app.model.AppSettings
import kotlinx.coroutines.flow.Flow

// 행은 id = AppSettings.SINGLE_ROW_ID(1) 하나뿐이다.
@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun find(): AppSettings?

    @Query("SELECT * FROM settings WHERE id = 1")
    fun observe(): Flow<AppSettings?>

    /** 이미 있으면 그대로 둔다. 두 곳에서 동시에 만들어도 행은 하나다. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(settings: AppSettings)

    @Update
    suspend fun update(settings: AppSettings)
}

/** 없으면 기본값으로 만들어 넣는다. 설정 화면이 없는 A1에서도 기본값이 필요하다. */
suspend fun SettingsDao.current(regionCode: String?): AppSettings {
    find()?.let { return it }
    insertIfAbsent(AppSettings.initial(regionCode))
    return find() ?: error("설정 행을 넣었는데 읽히지 않음")
}
