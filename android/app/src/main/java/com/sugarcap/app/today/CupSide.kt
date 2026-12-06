package com.sugarcap.app.today

import com.sugarcap.app.R
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.shared.Josa
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.shared.Nickname

/**
 * 컵 한 면. 당은 로슈, 카페인은 카인이 맡는다(SPEC §2.2·§9.3).
 * iOS SugarCap/Sources/Today/CupSide.swift와 RecordParts.swift의 `shown`·`leading`·`primary(of:)`.
 */
enum class CupSide(val code: String) {
    SUGAR("sugar"),
    CAFFEINE("caffeine"),
    ;

    val label: String
        get() = when (this) {
            SUGAR -> L10n.text(R.string.side_sugar)
            CAFFEINE -> L10n.text(R.string.side_caffeine)
        }

    val unit: String
        get() = when (this) {
            SUGAR -> "g"
            CAFFEINE -> "mg"
        }

    /** `Affinity.character` 저장 값(SPEC §2.2 `kain|roshu`). */
    val characterId: String
        get() = when (this) {
            SUGAR -> "roshu"
            CAFFEINE -> "kain"
        }

    /** 원래 캐릭터 이름. 별명 칸에서 별명 없을 때 보인다. */
    val defaultCharacterName: String
        get() = when (this) {
            SUGAR -> L10n.text(R.string.character_roshu)
            CAFFEINE -> L10n.text(R.string.character_kain)
        }

    /** 화면에 쓰는 이름(iOS `characterName`). 별명(Lv7)이 있으면 별명. */
    val characterName: String
        get() = Nickname.stored(characterId) ?: defaultCharacterName

    /** 주격 조사를 붙인 이름("로슈가" · "카인이"). 별명이면 끝 글자 받침으로 고른다. */
    val characterNameWithIga: String
        get() = Nickname.stored(characterId)?.let { if (Nickname.usesJosa) Josa.withIga(it) else it } ?: when (this) {
            SUGAR -> L10n.text(R.string.character_roshu_iga)
            CAFFEINE -> L10n.text(R.string.character_kain_iga)
        }

    /** 공동격 조사를 붙인 이름("로슈와" · "카인과"). 별명이면 끝 글자 받침으로 고른다. */
    val characterNameWithGwa: String
        get() = Nickname.stored(characterId)?.let { if (Nickname.usesJosa) Josa.withGwa(it) else it } ?: when (this) {
            SUGAR -> L10n.text(R.string.character_roshu_gwa)
            CAFFEINE -> L10n.text(R.string.character_kain_gwa)
        }

    /** 기본 잔. 당 컵은 단 음료, 카페인 컵은 커피. */
    val defaultCupSetId: String
        get() = when (this) {
            SUGAR -> "strawberry-latte"
            CAFFEINE -> "iced-americano"
        }

    /** 감소 목표가 하루 기준을 낮출 때 쓰는 반올림 단위(SPEC §9.5). */
    val reductionStep: Double
        get() = when (this) {
            SUGAR -> 5.0
            CAFFEINE -> 25.0
        }

    fun limit(limits: DailyLimits): Double = when (this) {
        SUGAR -> limits.sugarG
        CAFFEINE -> limits.caffeineMg
    }

    fun used(totals: DayTotals): Double = when (this) {
        SUGAR -> totals.sugarG
        CAFFEINE -> totals.caffeineMg
    }

    fun remaining(totals: DayTotals): Double = when (this) {
        SUGAR -> totals.leftSugarG
        CAFFEINE -> totals.leftCaffeineMg
    }

    fun overflow(totals: DayTotals): Double = when (this) {
        SUGAR -> totals.overSugarG
        CAFFEINE -> totals.overCaffeineMg
    }

    val other: CupSide
        get() = when (this) {
            SUGAR -> CAFFEINE
            CAFFEINE -> SUGAR
        }

    companion object {
        /** 이 정도 카페인이면 카페인 음료로 본다. 에스프레소 한 샷 안팎. */
        const val CAFFEINE_DRINK_MIN_MG = 50.0

        /** 카페인 음료라도 당(g)이 카페인(mg)의 이만큼 이상이면 당 음료로 본다. */
        const val SUGAR_PER_CAFFEINE_MIN = 0.75

        /** 설정 "기록할 것"에서 켠 면(순서는 당 → 카페인). 둘 다 꺼졌으면 둘 다(빈 화면 방지). */
        fun tracked(sugar: Boolean, caffeine: Boolean): List<CupSide> {
            val sides = entries.filter { if (it == SUGAR) sugar else caffeine }
            return sides.ifEmpty { entries.toList() }
        }

        /** 보고 있던 면이 꺼졌으면 켜진 첫 면으로 옮긴다. */
        fun visible(side: CupSide, tracked: List<CupSide>): CupSide =
            if (side in tracked) side else tracked.firstOrNull() ?: side

        /**
         * 음료 한 잔이 주로 어느 쪽 음료인지. 카페인이 기준 이상이거나, 당이 0인데 카페인이 있으면 카페인 음료.
         * 카페인이 기준을 넘어도 당이 카페인 mg의 0.75배(g) 이상이면 당 음료다. 이름에 "흑당"이 들어가면 늘 당 음료다.
         */
        fun primary(name: String, sugarG: Double?, caffeineMg: Double?): CupSide {
            if (name.contains("흑당")) return SUGAR
            if (caffeineMg == null || caffeineMg <= 0) return SUGAR
            if (caffeineMg >= CAFFEINE_DRINK_MIN_MG) {
                return if ((sugarG ?: 0.0) >= caffeineMg * SUGAR_PER_CAFFEINE_MIN) SUGAR else CAFFEINE
            }
            return if ((sugarG ?: 0.0) > 0) SUGAR else CAFFEINE
        }

        /** 목록 줄 수치와 같은 첫 잔으로 고른 음료의 대표 면. */
        fun primary(drink: Drink): CupSide {
            val serving = drink.servings.firstOrNull()
            val caffeine = serving?.let { it.caffeineVariants.firstOrNull()?.caffeineMg ?: it.caffeineMg }
            return primary(name = drink.name, sugarG = serving?.sugarG, caffeineMg = caffeine)
        }

        /** 기록 화면에서 크게 보일 면. 한 면만 켰으면 늘 그 면, 아니면 연 컵의 면, 컵 밖이면 음료의 대표 면. */
        fun shown(cup: CupSide?, primary: CupSide, tracked: List<CupSide>): CupSide {
            if (tracked.size == 1) return tracked.first()
            return cup ?: primary
        }

        /** 연 컵 쪽 대표 면 음료를 앞으로, 나머지는 원래 순서대로 뒤로. 컵 밖이거나 한 면만 켰으면 그대로. */
        fun leading(drinks: List<Drink>, cup: CupSide?, tracked: List<CupSide>): List<Drink> {
            if (cup == null || tracked.size <= 1) return drinks
            val (first, rest) = drinks.partition { primary(it) == cup }
            return first + rest
        }
    }
}
