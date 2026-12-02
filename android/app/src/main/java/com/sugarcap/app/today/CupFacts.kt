package com.sugarcap.app.today

import com.sugarcap.app.R
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.shared.L10n
import java.time.LocalDate

/**
 * 오늘 화면 날짜 아래 회색 한 줄(iOS Today/CupFacts.swift). 쓸데없는 잡지식·찔리는 숫자·웃고 넘길 말을 섞는다.
 * 하루에 하나, 면마다 따로 고른다. 고르는 칸은 1970-01-01부터 센 날 수(iOS는 그날 정오 시각 ÷ 86400, 같은 값).
 */
object CupFacts {
    fun line(side: CupSide, day: DayKey): String {
        val lines = if (side == CupSide.SUGAR) SUGAR else CAFFEINE
        val ordinal = LocalDate.of(day.year, day.month, day.day).toEpochDay()
        return L10n.text(lines[Math.floorMod(ordinal, lines.size.toLong()).toInt()])
    }

    private val SUGAR = listOf(
        R.string.fact_sugar_01,
        R.string.fact_sugar_02,
        R.string.fact_sugar_03,
        R.string.fact_sugar_04,
        R.string.fact_sugar_05,
        R.string.fact_sugar_06,
        R.string.fact_sugar_07,
        R.string.fact_sugar_08,
        R.string.fact_sugar_09,
        R.string.fact_sugar_10,
        R.string.fact_sugar_11,
        R.string.fact_sugar_12,
        R.string.fact_sugar_13,
        R.string.fact_sugar_14,
        R.string.fact_sugar_15,
        R.string.fact_sugar_16,
        R.string.fact_sugar_17,
        R.string.fact_sugar_18,
        R.string.fact_sugar_19,
        R.string.fact_sugar_20,
        R.string.fact_sugar_21,
    )

    private val CAFFEINE = listOf(
        R.string.fact_caffeine_01,
        R.string.fact_caffeine_02,
        R.string.fact_caffeine_03,
        R.string.fact_caffeine_04,
        R.string.fact_caffeine_05,
        R.string.fact_caffeine_06,
        R.string.fact_caffeine_07,
        R.string.fact_caffeine_08,
        R.string.fact_caffeine_09,
        R.string.fact_caffeine_10,
        R.string.fact_caffeine_11,
        R.string.fact_caffeine_12,
        R.string.fact_caffeine_13,
        R.string.fact_caffeine_14,
        R.string.fact_caffeine_15,
        R.string.fact_caffeine_16,
        R.string.fact_caffeine_17,
        R.string.fact_caffeine_18,
        R.string.fact_caffeine_19,
    )
}
