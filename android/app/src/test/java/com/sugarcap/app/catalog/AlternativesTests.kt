package com.sugarcap.app.catalog

import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.today.CupSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** TAXONOMY §5 대안 규칙. iOS SugarCap/Tests/AlternativesTests.swift와 같은 사례다. */
class AlternativesTests {
    private val fixtureIndex: CatalogIndex by lazy { CatalogIndex(CatalogStore.load(FIXTURE)) }
    private val index: CatalogIndex get() = BundledCatalogs.index(MenuCountry.KR)

    private fun lighter(servingId: String, side: CupSide, index: CatalogIndex): List<Alternative> {
        val serving = requireNotNull(index.serving(servingId)) { servingId }
        val drink = requireNotNull(index.drink(servingId)) { servingId }
        return Alternatives.lighter(serving, drink, side, index)
    }

    @Test
    fun taxonomyDecodesWithMissingListsAndPairs() {
        val oat = requireNotNull(fixtureIndex.drink("a:oat-latte:iced:tall")?.taxonomy)
        assertEquals(emptyList<String>(), oat.flavors)
        assertEquals(emptyList<String>(), oat.components)
        assertNull(oat.decafOf)
        assertEquals("a:latte:hot", fixtureIndex.drink("a:decaf-latte:hot:tall")?.taxonomy?.decafOf)
        assertNull(fixtureIndex.drink("d:mystery:both:기본")?.taxonomy)
        assertEquals(
            listOf("a:latte:hot", "a:decaf-latte:hot", "a:oat-latte:iced", "a:light-latte:hot", "a:guess-latte:hot", "b:latte:hot", "c:latte:hot"),
            fixtureIndex.drinksOfType("cafe_latte").map { it.id },
        )
    }

    @Test
    fun sugarKeepsFiveGramsOrTwentyPercentAndSameTemperatureFirst() {
        // 오트 -5 g(경계 포함), 라이트 -3.5 g이지만 27%. 디카페인은 당이 같고 추정 라떼는 빠진다. 바닐라는 맛이 안 겹친다.
        val found = lighter("a:latte:hot:tall", CupSide.SUGAR, fixtureIndex)
        assertEquals(listOf("a:light-latte:hot:tall", "a:oat-latte:iced:tall"), found.map { it.serving.id })
        assertEquals(listOf(3.5, 5.0), found.map { it.saved })
    }

    @Test
    fun caffeineNeedsTwentyPercentAndPairsComeFirst() {
        // 라이트 -14 mg은 19%라 빠진다. 다른 브랜드(b)는 같은 브랜드에 후보가 있어서 안 본다.
        val found = lighter("a:latte:hot:tall", CupSide.CAFFEINE, fixtureIndex)
        assertEquals(listOf("a:decaf-latte:hot:tall"), found.map { it.serving.id })
        assertEquals(65.0, found.first().saved)
    }

    @Test
    fun candidateCupFallsBackToNearestVolume() {
        // Grande(473 ml)는 후보에 같은 사이즈가 없어 가장 가까운 Tall과 견준다. 디카페인 짝은 -4 g이지만 24%라 들어오고 맨 앞이다.
        val found = lighter("a:latte:hot:grande", CupSide.SUGAR, fixtureIndex)
        assertEquals(listOf("a:decaf-latte:hot:tall", "a:light-latte:hot:tall", "a:oat-latte:iced:tall"), found.map { it.serving.id })
    }

    @Test
    fun otherBrandsOnlyWhenTheBrandHasNothing() {
        assertEquals(listOf("a:mocha:hot:tall"), lighter("b:mocha:hot:regular", CupSide.SUGAR, fixtureIndex).map { it.serving.id })
        assertEquals(emptyList<Alternative>(), lighter("b:mocha:hot:regular", CupSide.CAFFEINE, fixtureIndex))
        assertEquals(emptyList<Alternative>(), lighter("b:latte:hot:regular", CupSide.SUGAR, fixtureIndex))
    }

    @Test
    fun estimatedBaseShowsAlternativesWithoutSaving() {
        // 용량 미공개 기준이라 순위는 한 잔 값. 같은 온도 먼저, 같은 값이면 카탈로그 순서.
        val found = lighter("c:latte:hot:기본", CupSide.SUGAR, fixtureIndex)
        assertEquals(listOf("b:latte:hot:regular", "a:light-latte:hot:tall", "a:latte:hot:tall"), found.map { it.serving.id })
        assertEquals(listOf(null, null, null), found.map { it.saved })
    }

    @Test
    fun unclassifiedOrUnpublishedBaseHasNoAlternatives() {
        assertEquals(emptyList<Alternative>(), lighter("d:mystery:both:기본", CupSide.SUGAR, fixtureIndex))
        assertEquals(emptyList<Alternative>(), lighter("d:mystery:both:기본", CupSide.CAFFEINE, fixtureIndex))
    }

    @Test
    fun filters() {
        fun ids(filter: TaxonomyFilter) = fixtureIndex.catalog.drinks.filter(filter::admits).map { it.id }
        assertEquals(listOf("a:decaf-latte:hot"), ids(TaxonomyFilter.DECAF))
        assertEquals(listOf("a:yuja-tea:hot"), ids(TaxonomyFilter.ZERO))
        assertEquals(listOf("a:yuja-tea:hot"), ids(TaxonomyFilter.NON_COFFEE))
    }

    @Test
    fun queryWordsMapToTypes() {
        assertEquals(setOf("cafe_latte"), TaxonomyQuery.types("카페 라테"))
        assertEquals(setOf("americano"), TaxonomyQuery.types("아아"))
        assertEquals(setOf("cold_brew", "cold_brew_latte"), TaxonomyQuery.types("콜드브류"))
        assertEquals(emptySet<String>(), TaxonomyQuery.types("바닐라"))
        val known = index.catalog.drinks.mapNotNull { it.taxonomy?.type }.toSet()
        for ((word, types) in TaxonomyQuery.typesByWord) {
            assertTrue("${word}에 카탈로그에 없는 유형: ${types - known}", known.containsAll(types))
        }
    }

    @Test
    fun realCatalog() {
        // 제로 짝이 맨 앞(2026-12-30 카탈로그).
        assertEquals("mega:제로-복숭아-아이스티:iced", lighter("mega:복숭아아이스티:iced:기본", CupSide.SUGAR, index).firstOrNull()?.drink?.id)

        val latte = lighter("starbucks:카페-라떼:both:tall", CupSide.SUGAR, index)
        assertFalse(latte.isEmpty())
        for (alternative in latte) {
            assertEquals("starbucks", alternative.drink.brandId)
            val saved = requireNotNull(alternative.saved)
            assertTrue(alternative.serving.id, saved >= Alternatives.SUGAR_DROP_G || saved / 13 >= Alternatives.DROP_RATIO)
        }

        // 통째 추정 브랜드는 대안은 주되 아끼는 양은 없다.
        val basic = lighter("basic:바닐라라떼:both:기본", CupSide.SUGAR, index)
        assertFalse(basic.isEmpty())
        assertTrue(basic.all { it.saved == null && !it.serving.isEstimated(CupSide.SUGAR) })

        // 분류한 카페 메뉴 첫 잔의 81%(2026-12-30)가 당 대안을 받는다. 크게 떨어지면 분류나 규칙이 깨진 것이다.
        val classified = index.catalog.drinks.filter { it.taxonomy != null }
        val covered = classified.count { drink ->
            drink.servings.firstOrNull()?.let { Alternatives.lighter(it, drink, CupSide.SUGAR, index).isNotEmpty() } == true
        }
        assertTrue("$covered / ${classified.size}", covered.toDouble() / classified.size > 0.75)
    }

    private companion object {
        /** 규칙 경계를 보려고 만든 작은 카탈로그. a 브랜드 라떼 tall(355 ml) 당 13 g·카페인 75 mg이 기준이다. */
        val FIXTURE = """
    {"schema_version": 3, "built_at": "2026-12-30T00:00:00Z",
     "brands": [
      {"id": "a", "name": "A", "serving_note": "", "has_size_choice": true},
      {"id": "b", "name": "B", "serving_note": "", "has_size_choice": true},
      {"id": "c", "name": "C", "serving_note": "", "has_size_choice": false},
      {"id": "d", "name": "D", "serving_note": "", "has_size_choice": false}],
     "drinks": [
      {"id": "a:latte:hot", "brand_id": "a", "name": "라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 13, "caffeine_mg": 75, "caffeine_variants": []},
        {"id": "a:latte:hot:grande", "size_label": "Grande", "volume_ml": 473, "sugar_g": 17, "caffeine_mg": 150, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "components": ["espresso", "milk"], "caffeine_source": "coffee", "sweetness": "unsweetened"}},
      {"id": "a:decaf-latte:hot", "brand_id": "a", "name": "디카페인 라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:decaf-latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 13, "caffeine_mg": 10, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "flavors": [], "components": [], "caffeine_source": "decaf", "sweetness": "unsweetened", "decaf_of": "a:latte:hot"}},
      {"id": "a:oat-latte:iced", "brand_id": "a", "name": "오트 라떼", "category": "커피", "temperature": "iced", "servings": [
        {"id": "a:oat-latte:iced:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 8, "caffeine_mg": 75, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "a:light-latte:hot", "brand_id": "a", "name": "라이트 라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:light-latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 9.5, "caffeine_mg": 61, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "less_sugar"}},
      {"id": "a:vanilla-latte:hot", "brand_id": "a", "name": "바닐라 라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:vanilla-latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 5, "caffeine_mg": 75, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "flavored_latte", "flavors": ["vanilla"], "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "a:guess-latte:hot", "brand_id": "a", "name": "추정 라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:guess-latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 1, "caffeine_mg": 75, "caffeine_variants": [], "estimated": true, "estimated_sides": ["sugar"]}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "a:mocha:hot", "brand_id": "a", "name": "모카", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:mocha:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 20, "caffeine_mg": 100, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "mocha", "flavors": ["chocolate"], "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "a:yuja-tea:hot", "brand_id": "a", "name": "제로 유자차", "category": "티", "temperature": "hot", "servings": [
        {"id": "a:yuja-tea:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 0, "caffeine_mg": 0, "caffeine_variants": []}],
       "taxonomy": {"family": "tea", "type": "fruit_tea", "flavors": ["yuzu"], "caffeine_source": "none", "sweetness": "zero"}},
      {"id": "b:latte:hot", "brand_id": "b", "name": "라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "b:latte:hot:regular", "size_label": "Regular", "volume_ml": 355, "sugar_g": 2, "caffeine_mg": 20, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "unsweetened"}},
      {"id": "b:mocha:hot", "brand_id": "b", "name": "모카", "category": "커피", "temperature": "hot", "servings": [
        {"id": "b:mocha:hot:regular", "size_label": "Regular", "volume_ml": 355, "sugar_g": 30, "caffeine_mg": 100, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "mocha", "flavors": ["chocolate"], "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "c:latte:hot", "brand_id": "c", "name": "라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "c:latte:hot:기본", "size_label": "기본", "volume_ml": null, "sugar_g": 20, "caffeine_mg": 150, "caffeine_variants": [], "estimated": true}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "d:mystery:both", "brand_id": "d", "name": "미스터리", "category": "기타", "temperature": "both", "servings": [
        {"id": "d:mystery:both:기본", "size_label": "기본", "volume_ml": null, "sugar_g": 40, "caffeine_mg": null, "caffeine_variants": []}]}]}
        """.trimIndent()
    }
}
