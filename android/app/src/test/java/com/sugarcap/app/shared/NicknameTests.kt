package com.sugarcap.app.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// iOS SugarCap/Tests/GiftTests.swift `testJosaFollowsTheLastSyllable`·`testNicknameTrimsLimitsAndClears`.

class NicknameTests {
    @Test
    fun josaFollowsTheLastSyllable() {
        assertEquals("토토와", Josa.withGwa("토토"))
        assertEquals("몽실과", Josa.withGwa("몽실"))
        assertEquals("몽실이", Josa.withIga("몽실"))
        assertEquals("코코가", Josa.withIga("코코"))
        assertEquals("ㅋ이", Josa.withIga("ㅋ"))
        assertEquals("R2와", Josa.withGwa("R2"))
        assertEquals("No7과", Josa.withGwa("No7"))
        assertEquals("Coco와", Josa.withGwa("Coco"))
    }

    @Test
    fun nicknameTrimsLimitsAndClears() {
        assertEquals("앞뒤 빈칸을 자르고 8자까지", "몽실몽실몽실몽실", Nickname.clean("  몽실몽실몽실몽실몽실 "))
        assertNull("비우면 원래 이름", Nickname.clean("   "))
        assertEquals("짧으면 그대로", "토토", Nickname.clean("토토"))
    }

    @Test
    fun nicknameCountsVisibleCharacters() {
        // 이모지 하나(서로게이트 둘)를 한 자로 센다. 반으로 잘리지 않는다.
        assertEquals("🐱🐱🐱🐱🐱🐱🐱🐱", Nickname.clean("🐱🐱🐱🐱🐱🐱🐱🐱🐱"))
    }
}
