package com.sugarcap.app.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.sugarcap.app.model.Affinity
import com.sugarcap.app.model.AppSettings
import com.sugarcap.app.model.DaySettlement
import com.sugarcap.app.model.Entry

// 2: 정산 행·호감도 표 추가(A2c). 새 표만 생겨 자동 마이그레이션으로 된다.
// 3: 기록에 한 면 추정(`estimatedOnly`) 열. null 허용 열 추가라 자동 마이그레이션으로 된다.
@Database(
    entities = [Entry::class, AppSettings::class, DaySettlement::class, Affinity::class],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
@ColumnTypeConverters(InstantConverters::class)
abstract class SugarCapDatabase : RoomDatabase() {
    abstract fun entries(): EntryDao

    abstract fun settings(): SettingsDao

    abstract fun settlements(): SettlementDao

    abstract fun affinity(): AffinityDao

    companion object {
        const val FILE_NAME = "sugarcap.db"

        // 기기 SQLite(AndroidSQLiteDriver)를 쓴다. 번들 SQLite는 ABI마다 네이티브 라이브러리가 붙는다.
        fun open(context: Context): SugarCapDatabase =
            Room.databaseBuilder(context, SugarCapDatabase::class.java, FILE_NAME)
                .setDriver(AndroidSQLiteDriver())
                .build()
    }
}
