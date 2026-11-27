package com.sugarcap.app.brand

import com.sugarcap.app.catalog.BundledCatalogs
import com.sugarcap.app.catalog.Catalog
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.manual.ManualAmount
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.today.CupSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** 실제 카탈로그의 메뉴로 패널 선택 → 기록 스냅샷까지 검증한다(목 없음). iOS SugarCap/Tests/ServingSelectionTests.swift. */
class ServingSelectionTests {
    private val catalog: Catalog get() = BundledCatalogs.catalog(MenuCountry.KR)
    private val both = CupSide.entries.toList()

    private fun firstDrink(predicate: (Drink) -> Boolean): Drink {
        val drink = catalog.drinks.firstOrNull(predicate)
        assertNotNull("조건에 맞는 메뉴가 카탈로그에 없음", drink)
        return drink!!
    }

    private fun plainDrink(): Drink = firstDrink {
        it.servings[0].sugarG != null && it.servings[0].caffeineMg != null && it.servings[0].caffeineVariants.isEmpty()
    }

    @Test
    fun quantityMultipliesBothValuesIntoTheSnapshot() {
        val drink = plainDrink()
        val serving = drink.servings[0]

        val entry = ServingSelection(drink).copy(quantity = 3).makeEntry(brandName = "브랜드", at = Instant.EPOCH)

        assertEquals(serving.sugarG!! * 3, entry.sugarG!!, 1e-9)
        assertEquals(serving.caffeineMg!! * 3, entry.caffeineMg!!, 1e-9)
        assertEquals(3, entry.quantity)
        assertEquals(serving.id, entry.servingId)
        assertEquals(drink.name, entry.drinkName)
        assertEquals(serving.sizeLabel, entry.sizeLabel)
        assertNull(entry.variantLabel)
    }

    /** 반 잔: 1에서 한 칸 더 내리면 ½, 다시 올리면 1. 값은 절반, 잔 수는 1로 남는다. */
    @Test
    fun halfCupHalvesTheSnapshotAndStepsBackToOne() {
        val drink = plainDrink()
        val serving = drink.servings[0]

        var selection = ServingSelection(drink).steppedUp().steppedDown()
        assertFalse("2에서 내리면 1이어야 함", selection.isHalf)
        selection = selection.steppedDown()
        assertTrue(selection.isHalf)
        assertFalse("반 잔 아래로는 못 내려감", selection.canStepDown)
        selection = selection.steppedDown()
        assertTrue(selection.isHalf)

        val entry = selection.makeEntry(brandName = "브랜드", at = Instant.EPOCH)
        assertTrue(entry.halfCup)
        assertEquals("잔 수 통계는 반 잔도 1잔", 1, entry.quantity)
        assertEquals(serving.sugarG!! / 2, entry.sugarG!!, 1e-9)
        assertEquals(serving.caffeineMg!! / 2, entry.caffeineMg!!, 1e-9)

        selection = selection.steppedUp()
        assertFalse(selection.isHalf)
        assertEquals("반 잔에서 올리면 2가 아니라 1", 1, selection.quantity)
        assertFalse(selection.makeEntry(brandName = "브랜드", at = Instant.now()).halfCup)
    }

    @Test
    fun primarySideSplitsCaffeineDrinksFromSugarDrinks() {
        assertEquals("우유 당이 있는 카페라떼", CupSide.CAFFEINE, CupSide.primary("", 8.0, 75.0))
        assertEquals("카페인이 한 샷 이상이면 단 커피도 카페인", CupSide.CAFFEINE, CupSide.primary("", 43.0, 75.0))
        assertEquals("카페인보다 당이 훨씬 많은 리프레셔", CupSide.SUGAR, CupSide.primary("", 62.0, 73.0))
        assertEquals("바닐라 라떼", CupSide.CAFFEINE, CupSide.primary("", 24.0, 75.0))
        assertEquals("딸기라떼", CupSide.SUGAR, CupSide.primary("", 41.0, 0.0))
        assertEquals("당 없는 차", CupSide.CAFFEINE, CupSide.primary("", 0.0, 25.0))
        assertEquals("카페인이 적은 단 음료", CupSide.SUGAR, CupSide.primary("", 30.0, 30.0))
        assertEquals("카페인 미공개는 당 음료", CupSide.SUGAR, CupSide.primary("", 20.0, null))
        assertEquals(CupSide.SUGAR, CupSide.primary("", null, null))
        assertEquals("흑당은 카페인과 상관없이 당", CupSide.SUGAR, CupSide.primary("흑당 카페라떼", 40.6, 123.87))
    }

    @Test
    fun eachCupShowsItsOwnSideForEveryDrink() {
        assertEquals("카페인 컵에서 연 딸기라떼", CupSide.CAFFEINE, CupSide.shown(CupSide.CAFFEINE, CupSide.SUGAR, both))
        assertEquals("당 컵에서 연 카페라떼", CupSide.SUGAR, CupSide.shown(CupSide.SUGAR, CupSide.CAFFEINE, both))
        assertEquals(CupSide.SUGAR, CupSide.shown(CupSide.SUGAR, CupSide.SUGAR, both))
        assertEquals("하루 기록처럼 컵 밖은 대표 면", CupSide.CAFFEINE, CupSide.shown(null, CupSide.CAFFEINE, both))
    }

    @Test
    fun cupSideDrinksComeFirstInTheirOriginalOrder() {
        val drinks = catalog.drinks.filter { it.brandId == "starbucks" }
        val sugarDrinks = drinks.filter { CupSide.primary(it) == CupSide.SUGAR }
        val sugarFirst = CupSide.leading(drinks, CupSide.SUGAR, both)

        assertTrue(sugarDrinks.isNotEmpty())
        assertTrue(sugarDrinks.size < drinks.size)
        assertEquals(drinks.size, sugarFirst.size)
        assertEquals("같은 면 안에서는 원래 순서", sugarDrinks.map { it.id }, sugarFirst.take(sugarDrinks.size).map { it.id })
        assertEquals("컵 밖은 그대로", drinks.map { it.id }, CupSide.leading(drinks, null, both).map { it.id })
        assertEquals("한 면만 켜면 그대로", drinks.map { it.id }, CupSide.leading(drinks, CupSide.SUGAR, listOf(CupSide.SUGAR)).map { it.id })
    }

    @Test
    fun oneTrackedSideIsAlwaysShown() {
        assertEquals("당만 기록하면 카페라떼도 당", CupSide.SUGAR, CupSide.shown(null, CupSide.CAFFEINE, listOf(CupSide.SUGAR)))
        assertEquals(CupSide.CAFFEINE, CupSide.shown(CupSide.SUGAR, CupSide.SUGAR, listOf(CupSide.CAFFEINE)))
    }

    @Test
    fun trackedSidesNeverEmptyAndVisibleSideFollows() {
        assertEquals(both, CupSide.tracked(sugar = true, caffeine = true))
        assertEquals(listOf(CupSide.SUGAR), CupSide.tracked(sugar = true, caffeine = false))
        assertEquals(listOf(CupSide.CAFFEINE), CupSide.tracked(sugar = false, caffeine = true))
        assertEquals("둘 다 꺼진 값은 빈 화면 대신 둘 다", both, CupSide.tracked(sugar = false, caffeine = false))
        assertEquals("보던 카페인을 끄면 당으로", CupSide.SUGAR, CupSide.visible(CupSide.CAFFEINE, listOf(CupSide.SUGAR)))
        assertEquals(CupSide.CAFFEINE, CupSide.visible(CupSide.CAFFEINE, both))
    }

    @Test
    fun brownSugarCafeLatteIsASugarDrink() {
        val latte = firstDrink { it.brandId == "compose" && it.name == "흑당 카페라떼" }
        assertEquals(CupSide.SUGAR, ServingSelection(latte).primarySide)
    }

    @Test
    fun icedCafeLatteIsACaffeineDrinkAndStaysSoWhenQuantityChanges() {
        val latte = firstDrink { it.brandId == "starbucks" && it.name == "아이스 카페 라떼" }
        val strawberry = firstDrink { it.brandId == "mega" && it.name == "딸기라떼" }

        val selection = ServingSelection(latte)
        assertEquals(CupSide.CAFFEINE, selection.primarySide)
        val nine = selection.copy(quantity = 9)
        assertEquals(CupSide.CAFFEINE, nine.primarySide)
        assertEquals(nine.caffeineMg, nine.amount(CupSide.CAFFEINE))
        assertEquals(CupSide.SUGAR, ServingSelection(strawberry).primarySide)
    }

    @Test
    fun undisclosedValuesStayNullAfterMultiplying() {
        val drink = firstDrink { it.servings[0].caffeineMg == null }
        assertNull("미공개가 0으로 바뀌면 안 됨", ServingSelection(drink).copy(quantity = 2).caffeineMg)
    }

    @Test
    fun caffeineVariantOverridesTheServingValue() {
        val drink = firstDrink { it.servings[0].caffeineVariants.size >= 2 }
        val variants = drink.servings[0].caffeineVariants

        val selection = ServingSelection(drink).withVariant(1)

        assertEquals(variants[1].caffeineMg, selection.caffeineMg)
        assertEquals(variants[1].label, selection.makeEntry(brandName = "더벤티", at = Instant.now()).variantLabel)
    }

    @Test
    fun changingSizeResetsTheVariant() {
        val drink = firstDrink { it.servings.size >= 2 }

        val selection = ServingSelection(drink).withVariant(1).withServing(1)

        assertEquals(0, selection.variantIndex)
        assertEquals(drink.servings[1].id, selection.serving.id)
    }

    @Test
    fun outOfRangeIndicesAreClampedInsteadOfTrapping() {
        val drink = firstDrink { it.servings.size == 1 }
        assertEquals(drink.servings[0].id, ServingSelection(drink).withServing(5).serving.id)
    }

    @Test
    fun searchMatchesKoreanAndEnglishNamesIgnoringCase() {
        val drink = firstDrink { it.nameEn != null }

        assertTrue(drink.matches(""))
        assertTrue(drink.matches(drink.name.take(2)))
        assertTrue(drink.matches(drink.nameEn!!.uppercase()))
        assertFalse(drink.matches("존재하지않는메뉴명zzz"))
    }

    @Test
    fun searchIgnoresSpacesOnBothSides() {
        // 편의점 제품명은 "핫식스 제로"·"핫식스제로"처럼 띄어쓰기가 섞여 있다.
        val drink = firstDrink { it.name.contains(" ") }
        val joined = drink.name.replace(" ", "")
        val spaced = joined.toList().joinToString(" ")

        assertTrue(drink.matches(joined))
        assertTrue(drink.matches(spaced))
        assertTrue("공백만 친 검색어는 빈 검색어와 같다", drink.matches("   "))
    }
}

class ManualAmountTests {
    @Test
    fun blankMeansUnknownNotZero() {
        assertEquals(ManualAmount.Empty, ManualAmount.parse(""))
        assertEquals(ManualAmount.Empty, ManualAmount.parse("   "))
        assertNull(ManualAmount.parse("").number)
    }

    @Test
    fun numbersAreParsed() {
        assertEquals(ManualAmount.Value(30.0), ManualAmount.parse("30"))
        assertEquals(ManualAmount.Value(12.5), ManualAmount.parse(" 12.5 "))
        assertEquals(ManualAmount.Value(0.0), ManualAmount.parse("0"))
    }

    @Test
    fun negativeAndGarbageAreRejected() {
        assertEquals(ManualAmount.Invalid, ManualAmount.parse("-3"))
        assertEquals(ManualAmount.Invalid, ManualAmount.parse("abc"))
        assertEquals(ManualAmount.Invalid, ManualAmount.parse("inf"))
    }

    /** Kotlin 숫자 읽기만 받는 표기. Swift Double(String)은 받지 않아서 iOS와 맞춘다. */
    @Test
    fun kotlinOnlyNumberFormsAreRejected() {
        for (text in listOf("1.5f", "2d", "NaN", "Infinity", "0x1p3")) {
            assertEquals(text, ManualAmount.Invalid, ManualAmount.parse(text))
        }
    }
}
