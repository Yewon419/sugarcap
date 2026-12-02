package com.sugarcap.app.today

import com.sugarcap.app.shared.TestStrings
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

// iOS SugarCap/Tests/CupLevelTests.swift의 로직 테스트. 에셋 존재 검사는 A1c에서 에셋을 붙일 때 옮긴다.
class CupLevelTests {
    @Test
    fun fiveStepBands() {
        // 더 적은 쪽 사진. 0 초과~50% 미만 → 30, 50~80% 미만 → 50, 80~100% 미만 → 80.
        assertEquals(listOf(0, 30, 50, 80, 100), CupLevel.steps)
        assertEquals("50 중 23 남으면 46%라 50이 아니라 30", 30, CupLevel.step(remaining = 23.0, limit = 50.0))
        assertEquals(30, CupLevel.step(remainingRatio = 0.499))
        assertEquals(50, CupLevel.step(remainingRatio = 0.50))
        assertEquals(50, CupLevel.step(remainingRatio = 0.799))
        assertEquals(80, CupLevel.step(remainingRatio = 0.80))
        assertEquals(80, CupLevel.step(remainingRatio = 0.95))
    }

    @Test
    fun exactStepValuesMapToThemselves() {
        for (step in CupLevel.steps.filter { it in 1..99 }) {
            assertEquals("$step% 가 자기 단계로 가지 않음", step, CupLevel.step(remainingRatio = step / 100.0))
        }
    }

    @Test
    fun fullSceneOnlyWhenNothingWasConsumed() {
        assertEquals(100, CupLevel.step(remainingRatio = 1.0))
        assertEquals(80, CupLevel.step(remainingRatio = 0.999))
    }

    @Test
    fun emptySceneOnlyAtExactlyZero() {
        assertEquals(0, CupLevel.step(remainingRatio = 0.0))
        // 남은 양이 조금이라도 있으면 첫 단계까지는 보인다.
        assertEquals(30, CupLevel.step(remainingRatio = 0.001))
    }

    @Test
    fun remainingAndLimitAreConvertedToARatio() {
        assertEquals(50, CupLevel.step(remaining = 32.5, limit = 50.0))
        assertEquals(0, CupLevel.step(remaining = 0.0, limit = 400.0))
        assertEquals(100, CupLevel.step(remaining = 400.0, limit = 400.0))
    }

    @Test
    fun nonPositiveLimitDoesNotDivideByZero() {
        assertEquals(0, CupLevel.step(remaining = 10.0, limit = 0.0))
    }

    @Test
    fun assetNamesMatchTheIosAssetCatalog() {
        assertEquals("cup-iced-americano-30", CupLevel.assetName("iced-americano", 30))
        assertEquals("cupwide-strawberry-latte-0", CupLevel.wideName("strawberry-latte", 0))
        assertEquals("rimline-iced-americano-100", CupLevel.rimLineName("iced-americano", 100))
        assertEquals("cutout-iced-americano-50", CupLevel.cutoutName("iced-americano", 50))
        assertEquals("topping-strawberry-latte-80", CupLevel.toppingName("strawberry-latte", 80))
    }
}

class AmountTests {
    init {
        TestStrings.install()
    }

    @Test
    fun missingValueReadsAsUndisclosedNotZero() {
        assertEquals("미공개", Amount.text(null, "g"))
    }

    @Test
    fun wholeNumbersDropTheDecimal() {
        assertEquals("18", Amount.number(18.0, Locale.KOREA))
        assertEquals("18 g", Amount.text(18.0, "g", Locale.KOREA))
    }

    @Test
    fun fractionsKeepOneDecimal() {
        assertEquals("12.3", Amount.number(12.34, Locale.KOREA))
    }
}
