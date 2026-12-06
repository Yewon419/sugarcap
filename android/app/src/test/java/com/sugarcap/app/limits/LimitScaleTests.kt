package com.sugarcap.app.limits

import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.shared.TestStrings
import com.sugarcap.app.today.CupSide
import org.junit.Assert.assertEquals
import org.junit.Test

// iOS Limits/LimitCupPicker.swift의 `snap`·끌기 비율·`accessibilityAdjustableAction`·`chips`와 같은 결과를 낸다.
class LimitScaleTests {
    init {
        TestStrings.install()
    }

    @Test
    fun sugarSnapsToNearestPreset() {
        assertEquals(25.0, LimitScale.snap(CupSide.SUGAR, 30.0), 0.0)
        assertEquals(50.0, LimitScale.snap(CupSide.SUGAR, 60.0), 0.0)
        assertEquals(100.0, LimitScale.snap(CupSide.SUGAR, 80.0), 0.0)
    }

    @Test
    fun caffeineSnapsTo25StepsWithin100To600() {
        assertEquals(325.0, LimitScale.snap(CupSide.CAFFEINE, 330.0), 0.0)
        assertEquals(100.0, LimitScale.snap(CupSide.CAFFEINE, 40.0), 0.0)
        assertEquals(600.0, LimitScale.snap(CupSide.CAFFEINE, 720.0), 0.0)
    }

    @Test
    fun fingerHeightMapsToCupInside() {
        // 컵 안쪽 아래 끝(386/400)보다 아래는 최소값, 위 끝(20/400)보다 위는 최대값.
        assertEquals(100.0, LimitScale.value(CupSide.CAFFEINE, 1.0), 0.0)
        assertEquals(600.0, LimitScale.value(CupSide.CAFFEINE, 0.0), 0.0)
        assertEquals(25.0, LimitScale.value(CupSide.SUGAR, 0.99), 0.0)
        assertEquals(100.0, LimitScale.value(CupSide.SUGAR, 0.04), 0.0)
        // 가운데(203/400)는 절반: 카페인 300.
        assertEquals(300.0, LimitScale.value(CupSide.CAFFEINE, 203.0 / 400), 0.0)
    }

    @Test
    fun adviceChipFollowsMenuCountry() {
        val kr = LimitScale.chips(CupSide.CAFFEINE, MenuCountry.KR)
        assertEquals(listOf(null, "식약처 권고"), kr.filter { it.value in listOf(300.0, 400.0) }.map { it.note })
        val tw = LimitScale.chips(CupSide.CAFFEINE, MenuCountry.TW)
        assertEquals(listOf("대만 식약서 권고", null), tw.filter { it.value in listOf(300.0, 400.0) }.map { it.note })
        assertEquals("FDA 권고", LimitScale.chips(CupSide.CAFFEINE, MenuCountry.US).first { it.value == 400.0 }.note)
    }

    @Test
    fun accessibilityStepsBetweenChipsFromNearest() {
        assertEquals(400.0, LimitScale.stepped(CupSide.CAFFEINE, MenuCountry.KR, 325.0, up = true), 0.0)
        assertEquals(200.0, LimitScale.stepped(CupSide.CAFFEINE, MenuCountry.KR, 325.0, up = false), 0.0)
        assertEquals(600.0, LimitScale.stepped(CupSide.CAFFEINE, MenuCountry.KR, 600.0, up = true), 0.0)
        assertEquals(25.0, LimitScale.stepped(CupSide.SUGAR, MenuCountry.KR, 25.0, up = false), 0.0)
    }
}
