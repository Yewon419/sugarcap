package com.sugarcap.app.data

import android.content.Context
import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.sugarcap.app.model.AppSettings
import com.sugarcap.app.model.Entry

@Database(entities = [Entry::class, AppSettings::class], version = 1, exportSchema = true)
@ColumnTypeConverters(InstantConverters::class)
abstract class SugarCapDatabase : RoomDatabase() {
    abstract fun entries(): EntryDao

    abstract fun settings(): SettingsDao

    companion object {
        const val FILE_NAME = "sugarcap.db"

        // 기기 SQLite(AndroidSQLiteDriver)를 쓴다. 번들 SQLite는 ABI마다 네이티브 라이브러리가 붙는다.
        fun open(context: Context): SugarCapDatabase =
            Room.databaseBuilder(context, SugarCapDatabase::class.java, FILE_NAME)
                .setDriver(AndroidSQLiteDriver())
                .build()
    }
}
