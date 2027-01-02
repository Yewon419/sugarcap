package com.sugarcap.app.catalog

import com.sugarcap.app.brand.DrinkQuery
import com.sugarcap.app.today.CupSide
import kotlin.math.abs

/**
 * 더 가벼운 선택 하나(docs/TAXONOMY.md §5). [saved]는 기준 잔보다 덜 먹는 한 잔 값이다.
 * 기준 잔이 그 면에서 추정값이면 null(게시값이 아닌 숫자로 아끼는 양을 보여 주지 않는다).
 */
data class Alternative(val drink: Drink, val serving: Serving, val saved: Double?)

/** TAXONOMY §5 대안 규칙. iOS `Catalog/Alternatives.swift`와 같은 규칙이라 바꾸면 양쪽 코드·테스트를 같이 고친다. */
object Alternatives {
    const val LIMIT = 3

    /** 당은 이만큼(g) 또는 [DROP_RATIO] 이상 낮아야 가볍다고 본다. 카페인은 비율만 본다. */
    const val SUGAR_DROP_G = 5.0
    const val DROP_RATIO = 0.2

    /**
     * 후보 순서: 같은 브랜드 디카페인·제로 짝 → 같은 브랜드 같은 유형 → 같은 브랜드 비슷한 유형(같은 대분류 + 맛 하나 이상 겹침).
     * 같은 브랜드에 하나도 없을 때만 다른 브랜드 같은 유형. 같은 순위 안에서는 같은 온도 → 가벼운 순 → 카탈로그 순서.
     * 기준 음료에 분류가 없거나 그 면이 미공개면 빈 목록.
     */
    fun lighter(than: Serving, of: Drink, side: CupSide, index: CatalogIndex): List<Alternative> {
        val taxonomy = of.taxonomy ?: return emptyList()
        val base = amount(than, side) ?: return emptyList()
        var rows = candidates(index.drinks(of.brandId), than, base, of, side) { tier(it, of, taxonomy) }
        if (rows.isEmpty()) {
            val others = index.drinksOfType(taxonomy.type).filter { it.brandId != of.brandId }
            rows = candidates(others, than, base, of, side) { 3 }
        }
        val showsSaving = !than.isEstimated(side)
        return rows
            .sortedWith(compareBy<Row>({ it.tier }, { it.otherTemperature }, { it.rank }, { it.offset }))
            .take(LIMIT)
            .map { Alternative(it.drink, it.serving, if (showsSaving) base - it.value else null) }
    }

    /** 한 잔 값. 카페인은 원두 변형이 있으면 첫 변형 값이다. */
    fun amount(serving: Serving, side: CupSide): Double? = when (side) {
        CupSide.SUGAR -> serving.sugarG
        CupSide.CAFFEINE -> serving.caffeineVariants.firstOrNull()?.caffeineMg ?: serving.caffeineMg
    }

    /** 후보 음료에서 기준 잔과 견줄 잔: 같은 사이즈 이름 → 용량이 가장 가까운 잔 → 첫 잔. */
    fun matchingServing(base: Serving, drink: Drink): Serving? {
        drink.servings.firstOrNull { it.sizeLabel == base.sizeLabel }?.let { return it }
        base.volumeMl?.let { volume ->
            drink.servings.filter { it.volumeMl != null }.minByOrNull { abs((it.volumeMl ?: 0) - volume) }?.let { return it }
        }
        return drink.servings.firstOrNull()
    }

    private class Row(
        val tier: Int,
        val otherTemperature: Boolean,
        val rank: Double,
        val offset: Int,
        val drink: Drink,
        val serving: Serving,
        val value: Double,
    )

    private fun candidates(
        pool: List<Drink>,
        than: Serving,
        base: Double,
        of: Drink,
        side: CupSide,
        tier: (Drink) -> Int?,
    ): List<Row> = pool.withIndex().mapNotNull { (offset, candidate) ->
        if (candidate.id == of.id) return@mapNotNull null
        val rowTier = tier(candidate) ?: return@mapNotNull null
        val picked = matchingServing(than, candidate) ?: return@mapNotNull null
        val value = amount(picked, side) ?: return@mapNotNull null
        if (picked.isEstimated(side) || !isLighter(value, base, side)) return@mapNotNull null
        Row(rowTier, candidate.temperature != of.temperature, rankValue(value, picked, than), offset, candidate, picked, value)
    }

    private fun tier(candidate: Drink, of: Drink, taxonomy: DrinkTaxonomy): Int? {
        val other = candidate.taxonomy ?: return null
        if (other.decafOf == of.id || other.zeroOf == of.id) return 0
        if (other.type == taxonomy.type) return 1
        if (other.family == taxonomy.family && other.flavors.any { it in taxonomy.flavors }) return 2
        return null
    }

    /** 판정은 한 잔 값끼리. */
    private fun isLighter(value: Double, base: Double, side: CupSide): Boolean {
        if (value >= base) return false
        val drop = base - value
        return (side == CupSide.SUGAR && drop >= SUGAR_DROP_G) || drop / base >= DROP_RATIO
    }

    /** 순위는 둘 다 용량이 있으면 100 ml당 값, 아니면 한 잔 값. */
    private fun rankValue(value: Double, serving: Serving, base: Serving): Double {
        val baseVolume = base.volumeMl ?: return value
        val volume = serving.volumeMl ?: return value
        return if (baseVolume > 0 && volume > 0) value / volume * 100 else value
    }
}

/** 기록 시트 검색 보조(TAXONOMY §3.2). 검색어가 유형 이름과 통째로 같으면 그 유형들을 묶어 보여 준다. 화면 연결은 Phase 4c. iOS `TaxonomyQuery`. */
object TaxonomyQuery {
    /** 표기 묶기(DrinkQuery.normalize)를 거친 값으로 적는다. */
    val typesByWord: Map<String, Set<String>> = mapOf(
        "커피" to setOf(
            "americano", "espresso", "brewed", "cold_brew", "cafe_latte", "flat_white", "cappuccino", "flavored_latte",
            "caramel_macchiato", "mocha", "sweet_milk_latte", "cream_coffee", "cold_brew_latte", "sparkling_coffee",
            "instant_coffee",
        ),
        "아메리카노" to setOf("americano"), "아아" to setOf("americano"), "뜨아" to setOf("americano"),
        "에스프레소" to setOf("espresso"),
        "드립" to setOf("brewed"), "드립커피" to setOf("brewed"), "핸드드립" to setOf("brewed"),
        "콜드브루" to setOf("cold_brew", "cold_brew_latte"),
        "라떼" to setOf("cafe_latte", "flavored_latte", "sweet_milk_latte", "cold_brew_latte"),
        "카페라떼" to setOf("cafe_latte"),
        "플랫화이트" to setOf("flat_white"),
        "카푸치노" to setOf("cappuccino"),
        "마키아또" to setOf("caramel_macchiato"), "카라멜마키아또" to setOf("caramel_macchiato"),
        "모카" to setOf("mocha"),
        "돌체라떼" to setOf("sweet_milk_latte"), "연유라떼" to setOf("sweet_milk_latte"),
        "아인슈페너" to setOf("cream_coffee"),
        "믹스커피" to setOf("instant_coffee"),
        "차" to setOf("hot_tea", "fruit_tea", "iced_tea", "grain_tea"), "티" to setOf("hot_tea", "fruit_tea", "iced_tea", "grain_tea"),
        "아이스티" to setOf("iced_tea"),
        "밀크티" to setOf("milk_tea", "bubble_tea"),
        "버블티" to setOf("bubble_tea"),
        "말차라떼" to setOf("matcha_latte"), "녹차라떼" to setOf("matcha_latte"),
        "초코" to setOf("chocolate"), "초코라떼" to setOf("chocolate"), "핫초코" to setOf("chocolate"),
        "프라페" to setOf("coffee_frappe", "non_coffee_frappe"),
        "스무디" to setOf("smoothie", "yogurt_smoothie"),
        "쉐이크" to setOf("shake"),
        "에이드" to setOf("ade"),
        "주스" to setOf("fresh_juice", "bottled_juice"),
        "요거트" to setOf("yogurt_smoothie", "drinking_yogurt"),
        "우유" to setOf("milk", "flavored_milk"),
        "에너지드링크" to setOf("energy_drink"),
    )

    fun types(text: String): Set<String> = typesByWord[DrinkQuery.normalize(text)].orEmpty()
}

/** 기록 시트 조건 칩. 분류가 없는 메뉴는 어느 칩에도 걸리지 않는다. iOS `TaxonomyFilter`. */
enum class TaxonomyFilter {
    DECAF,
    ZERO,
    NON_COFFEE,
    ;

    fun admits(drink: Drink): Boolean {
        val taxonomy = drink.taxonomy ?: return false
        return when (this) {
            DECAF -> taxonomy.caffeineSource == "decaf"
            ZERO -> taxonomy.sweetness == "zero"
            NON_COFFEE -> taxonomy.family != "coffee" && taxonomy.caffeineSource !in setOf("coffee", "coffee_and_tea")
        }
    }
}
