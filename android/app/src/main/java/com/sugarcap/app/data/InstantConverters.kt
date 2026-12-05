package com.sugarcap.app.data

import androidx.room3.ColumnTypeConverter
import java.time.Instant

/** 기록 시각은 epoch 밀리초 정수로 저장한다. 하루 구간 쿼리가 정수 비교로 끝난다. */
object InstantConverters {
    @ColumnTypeConverter
    fun toEpochMilli(instant: Instant): Long = instant.toEpochMilli()

    @ColumnTypeConverter
    fun fromEpochMilli(value: Long): Instant = Instant.ofEpochMilli(value)
}
