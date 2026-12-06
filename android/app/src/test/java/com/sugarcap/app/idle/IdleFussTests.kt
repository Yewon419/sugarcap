package com.sugarcap.app.idle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// iOS SugarCap/Tests/IdleFussTests.swift.
class IdleFussTests {
    private fun tenths() = (0 until 10).map { it * 0.1 }

    @Test
    fun heartChanceStartsAtFivePercentOnLevelThreeAndGrows() {
        assertEquals(0.0, IdleFussMath.heartChance(2), 0.0)
        assertEquals(0.05, IdleFussMath.heartChance(3), 1e-9)
        assertEquals(0.4, IdleFussMath.heartChance(10), 1e-9)
        assertEquals(IdleFuss.HEART, IdleFussMath.pick(canDodge = false, canStare = true, level = 3, heartRoll = 0.04, otherRoll = 0.0))
        assertEquals(IdleFuss.SHIVER, IdleFussMath.pick(canDodge = false, canStare = true, level = 3, heartRoll = 0.06, otherRoll = 0.0))
        assertEquals(IdleFuss.STARE, IdleFussMath.pick(canDodge = false, canStare = true, level = 2, heartRoll = 0.0, otherRoll = 0.99))
    }

    @Test
    fun dodgeOnlyWhenThereIsSomewhereToGo() {
        val picks = tenths().map { IdleFussMath.pick(canDodge = false, canStare = true, level = 1, heartRoll = 1.0, otherRoll = it) }.toSet()
        assertEquals(setOf(IdleFuss.SHIVER, IdleFuss.STARE), picks)
        assertEquals(IdleFuss.DODGE, IdleFussMath.pick(canDodge = true, canStare = true, level = 1, heartRoll = 1.0, otherRoll = 0.5))
    }

    @Test
    fun kainSkipsStareWhereStandingFrontWouldLookWrong() {
        assertTrue(IdleFussMath.canStare("kain", "swim"))
        assertFalse(IdleFussMath.canStare("kain", "lie-left"))
        assertFalse(IdleFussMath.canStare("kain", "bean-balance-left"))
        assertFalse(IdleFussMath.canStare("kain", "bean-balance-right"))
        assertTrue(IdleFussMath.canStare("kain", "rim-sit"))
        assertFalse(IdleFussMath.canStare("roshu", "in-cup"))
        assertFalse(IdleFussMath.canStare("roshu", "hug-strawberry"))
        assertFalse(IdleFussMath.canStare("roshu", "hug-strawberry-left"))
        assertTrue(IdleFussMath.canStare("roshu", "watch"))
        assertEquals("stand", IdleFussMath.frontArt("roshu", "watch"))
        assertEquals("stand", IdleFussMath.frontArt("roshu", "walk"))
        assertNull(IdleFussMath.frontArt("roshu", "wave"))
        assertEquals("rim-stand", IdleFussMath.frontArt("kain", "sit"))
        assertNull(IdleFussMath.frontArt("kain", "rim-stand"))
        assertFalse("잔 속 헤엄은 안 눌린다", IdleFussMath.canPoke("kain", "swim"))
        assertFalse(IdleFussMath.canPoke("kain", "swim-front"))
        assertTrue(IdleFussMath.canPoke("kain", "sit"))
        assertTrue(IdleFussMath.canPoke("roshu", "in-cup"))
        val picks = tenths().map { IdleFussMath.pick(canDodge = false, canStare = false, level = 1, heartRoll = 1.0, otherRoll = it) }.toSet()
        assertEquals(setOf(IdleFuss.SHIVER), picks)
    }

    @Test
    fun fifthQuickTapStartsAFussAndSlowTapsDoNot() {
        var quick = IdleFussState()
        for (i in 0 until PokeMath.COMBO_COUNT) {
            quick = quick.poked(now = i * 0.3, t = i * 0.3, candidate = IdleFuss.SHIVER)
            assertEquals(if (i == PokeMath.COMBO_COUNT - 1) IdleFuss.SHIVER else null, quick.fuss)
        }
        var slow = IdleFussState()
        for (i in 0 until 8) slow = slow.poked(now = i.toDouble(), t = i.toDouble(), candidate = IdleFuss.SHIVER)
        assertNull(slow.fuss)
    }

    @Test
    fun stareHoldsTheClockThenResumesWithoutJumping() {
        var stare = IdleStare().begin(2.0)
        assertEquals(2.0, stare.time(2.5), 1e-9)
        assertTrue(stare.isStaring(3.0))
        val end = 2 + IdleFussMath.STARE_LENGTH
        assertEquals(2.0, stare.time(end), 1e-9)
        assertEquals(3.0, stare.time(end + 1), 1e-9)
        stare = stare.begin(10.0)
        assertEquals(10 - IdleFussMath.STARE_LENGTH, stare.time(10.5), 1e-9)
    }

    @Test
    fun shiverAndHeartSettle() {
        assertEquals(0.0, IdleFussMath.shiver(IdleFussMath.SHIVER_LENGTH), 0.0)
        assertNull(IdleFussMath.heart(IdleFussMath.HEART_LENGTH))
        assertEquals(1.0, IdleFussMath.heart(0.3)?.alpha ?: 0.0, 1e-9)
    }
}
