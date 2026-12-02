package com.sugarcap.app.today

import com.sugarcap.app.day.DayKey
import com.sugarcap.app.shared.TestStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CupFactsTests {
    init {
        TestStrings.install()
    }

    @Test
    fun sameDayGivesSameLineAndNextDayMovesOn() {
        val day = DayKey(2026, 11, 27)
        assertEquals(CupFacts.line(CupSide.SUGAR, day), CupFacts.line(CupSide.SUGAR, DayKey(2026, 11, 27)))
        assertNotEquals(CupFacts.line(CupSide.SUGAR, day), CupFacts.line(CupSide.SUGAR, DayKey(2026, 11, 28)))
    }

    @Test
    fun indexIsDaysSinceEpochModCount() {
        // 1970-01-01은 0번째 줄, 21일 뒤(당 21줄)는 다시 0번째.
        assertEquals(CupFacts.line(CupSide.SUGAR, DayKey(1970, 1, 1)), CupFacts.line(CupSide.SUGAR, DayKey(1970, 1, 22)))
        assertEquals(CupFacts.line(CupSide.CAFFEINE, DayKey(1970, 1, 1)), CupFacts.line(CupSide.CAFFEINE, DayKey(1970, 1, 20)))
        assertEquals("각설탕 한 개는\n3~4 g 정도예요.", CupFacts.line(CupSide.SUGAR, DayKey(1970, 1, 1)))
    }
}
