package com.sugarcap.app.brand

import com.sugarcap.app.R
import com.sugarcap.app.catalog.CaffeineVariant
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.catalog.Serving
import com.sugarcap.app.model.Entry
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.CupSide
import java.text.NumberFormat
import java.time.Instant

/**
 * 브랜드 메뉴 하단 패널의 선택 상태. iOS SugarCap/Sources/Brand/ServingSelection.swift.
 * Swift는 값 타입을 고쳐 쓰지만 여기서는 바꾼 사본을 돌려준다(Compose 상태로 그대로 쓴다).
 */
data class ServingSelection(
    val drink: Drink,
    val servingIndex: Int = 0,
    val variantIndex: Int = 0,
    val quantity: Int = 1,
    /** 반 잔. 수량 1에서 한 칸 더 내리면 켜진다(½ → 1 → 2 …). 켜져 있는 동안 quantity는 1이다. */
    val isHalf: Boolean = false,
) {
    /** 사이즈를 바꾸면 원두 선택은 첫 번째로 돌아간다. 사이즈마다 원두 선택지가 다를 수 있다. */
    fun withServing(index: Int): ServingSelection = copy(servingIndex = index, variantIndex = 0)

    fun withVariant(index: Int): ServingSelection = copy(variantIndex = index)

    /** 카탈로그 검증이 drink마다 serving 1개 이상을 보장하므로 범위만 맞추면 된다. */
    val serving: Serving get() = drink.servings[servingIndex.coerceIn(0, drink.servings.size - 1)]

    val variant: CaffeineVariant?
        get() {
            val variants = serving.caffeineVariants
            if (variants.isEmpty()) return null
            return variants[variantIndex.coerceIn(0, variants.size - 1)]
        }

    /** 한 잔에 곱할 값. 반 잔이면 0.5. */
    val cups: Double get() = if (isHalf) 0.5 else quantity.toDouble()

    val canStepDown: Boolean get() = !isHalf
    val canStepUp: Boolean get() = quantity < MAX_QUANTITY

    fun steppedDown(): ServingSelection = if (quantity > 1) copy(quantity = quantity - 1) else copy(isHalf = true)

    fun steppedUp(): ServingSelection = when {
        isHalf -> copy(isHalf = false)
        quantity < MAX_QUANTITY -> copy(quantity = quantity + 1)
        else -> this
    }

    /** 수량을 곱한 총량. 기록에는 이 값을 스냅샷한다. */
    val sugarG: Double? get() = serving.sugarG?.let { it * cups }

    /** 원두 선택이 있으면 그 값, 없으면 serving 값. */
    val caffeineMg: Double? get() = (variant?.caffeineMg ?: serving.caffeineMg)?.let { it * cups }

    fun amount(side: CupSide): Double? = when (side) {
        CupSide.SUGAR -> sugarG
        CupSide.CAFFEINE -> caffeineMg
    }

    /** 한 잔 값으로 가른다. 수량을 곱해서 가르면 잔 수를 바꿀 때 패널이 당↔카페인으로 뒤집힌다. */
    val primarySide: CupSide
        get() = CupSide.primary(name = drink.name, sugarG = serving.sugarG, caffeineMg = variant?.caffeineMg ?: serving.caffeineMg)

    fun makeEntry(brandName: String, at: Instant): Entry = Entry(
        servingId = serving.id,
        variantLabel = variant?.label,
        quantity = quantity,
        halfCup = isHalf,
        loggedAt = at,
        sugarG = sugarG,
        caffeineMg = caffeineMg,
        estimated = serving.isEstimated,
        estimatedOnly = serving.estimatedOnly?.code,
        drinkName = drink.name,
        brandName = brandName,
        sizeLabel = serving.sizeLabel,
    )

    companion object {
        const val MAX_QUANTITY = 99
    }
}

/** 브랜드 메뉴 수. 천 단위 구분을 살린다. */
fun menuCount(count: Int): String = L10n.text(R.string.serving_menu_count, NumberFormat.getIntegerInstance().format(count))

/** 사이즈 선택이 없는 한국 카탈로그의 "기본"은 데이터 값이라, 화면에 찍을 때만 언어에 맞춘다(iOS `Serving.displaySize`). */
fun displaySize(label: String): String = if (label == "기본") L10n.text(R.string.common_default) else label

/** 목록 행의 온도 표기. `BOTH`는 브랜드가 온도를 구분하지 않았다는 뜻이라 비워 둔다. */
val Drink.temperatureLabel: String?
    get() = when (temperature) {
        Drink.Temperature.HOT -> "HOT"
        Drink.Temperature.ICED -> "ICED"
        Drink.Temperature.BOTH -> null
    }

fun Drink.matches(query: String): Boolean {
    val parsed = DrinkQuery(query)
    return parsed.isEmpty || parsed.rank(searchNames, temperature) != null
}
