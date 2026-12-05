package com.sugarcap.app.reminder

import com.sugarcap.app.day.DayKey
import com.sugarcap.app.shared.TestStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderPlanTests {
    init {
        TestStrings.install()
    }

    private val zone = ZoneId.of("Asia/Seoul")

    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant()

    @Test
    fun schedulesFourSlotsForSevenDaysFromNow() {
        val alarms = ReminderPlan.alarms(at("2026-11-28T07:00"), zone, fedDay = null)
        assertEquals(7 * 4, alarms.size)
        assertEquals(at("2026-11-28T08:30"), alarms.first().at)
        assertEquals(at("2026-12-04T22:00"), alarms.last().at)
        assertEquals("reminder-2026-11-28-morning", alarms.first().id)
        assertEquals(ReminderSlot.NOT_FED, alarms.last().slot)
        assertEquals("문구 순번은 날짜", LocalDate.of(2026, 12, 4).toEpochDay().toInt(), alarms.last().variant)
    }

    @Test
    fun skipsPassedTimesToday() {
        val alarms = ReminderPlan.alarms(at("2026-11-28T14:00"), zone, fedDay = null)
        val today = alarms.filter { it.id.startsWith("reminder-2026-11-28-") }.map { it.id }
        assertEquals("정각에 지난 시각도 뺀다", listOf("reminder-2026-11-28-close", "reminder-2026-11-28-notFed"), today)
    }

    @Test
    fun skipsNotFedOnTheFedDayOnly() {
        val alarms = ReminderPlan.alarms(at("2026-11-28T21:00"), zone, fedDay = "2026-11-28").map { it.id }
        assertFalse(ReminderPlan.id(DayKey(2026, 11, 28), ReminderSlot.NOT_FED) in alarms)
        assertTrue(ReminderPlan.id(DayKey(2026, 11, 29), ReminderSlot.NOT_FED) in alarms)
    }

    @Test
    fun copyRotatesByDay() {
        val first = ReminderSlot.MORNING.copy(0)
        assertEquals(first, ReminderSlot.MORNING.copy(4))
        assertEquals("음수 순번도 돈다", ReminderSlot.MORNING.copy(3), ReminderSlot.MORNING.copy(-1))
        assertTrue(ReminderSlot.CLOSE.copy(0).body.contains("로슈와 카인에게"))
    }
}
