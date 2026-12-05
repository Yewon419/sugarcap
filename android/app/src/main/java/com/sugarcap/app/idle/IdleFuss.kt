package com.sugarcap.app.idle

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 캐릭터를 연달아 누를 때 세는 연타(iOS Affinity/PokeMath.swift의 연타 부분). 호감도 화면(A2c)도 같은 판정을 쓴다.
 * 시각은 초(단조 시계).
 */
object PokeMath {
    /** 이 간격 안에 다시 누르면 연타로 이어 센다. */
    const val COMBO_WINDOW = 0.6

    /** 연타가 이 횟수에 닿으면 특이한 반응. */
    const val COMBO_COUNT = 5

    /** 이번 누름까지 이어진 연타 횟수. 간격이 벌어졌거나 직전에 특이한 반응이 나왔으면 1부터 다시. */
    fun combo(previous: Int, lastTap: Double?, now: Double): Int {
        if (lastTap == null || now - lastTap > COMBO_WINDOW || previous >= COMBO_COUNT) return 1
        return previous + 1
    }
}

/** 오늘 화면에서 캐릭터를 연달아 너무 많이 누르면 나오는 반응(iOS Idle/IdleFuss.swift). */
enum class IdleFuss {
    /** 좌우로 부르르 떤다. */
    SHIVER,

    /** 부르르 떨고 다른 대기 자세로 옮긴다. 구경꾼은 안 나온다. */
    DODGE,

    /** 잠깐 멈춰 이쪽을 본다(숨·깜빡임까지 멈춤). 얼굴이 앞을 안 보는 그림은 그동안 정면 그림으로 바뀐다. */
    STARE,

    /** 머리 위로 하트가 떠오른다. 호감도 Lv3부터. */
    HEART,
}

data class FussHeart(val scale: Double, val rise: Double, val alpha: Double)

object IdleFussMath {
    /** 하트가 나오기 시작하는 호감도 단계. */
    const val FOND_LEVEL = 3
    const val SHIVER_LENGTH = 0.5
    const val STARE_LENGTH = 1.8
    const val HEART_LENGTH = 1.3

    /** 부르르 떠는 폭(그림 폭 대비). */
    const val SHIVER_WIDTH = 0.05

    /** 멈춰 보기 동안 바꿔 끼울 정면 그림. 카인은 옆모습이라 `rim-stand`, 로슈는 `watch`·`walk`만 `stand`. */
    fun frontArt(character: String, art: String): String? = when (character) {
        "kain" -> if (art == "rim-stand") null else "rim-stand"
        "roshu" -> if (art in listOf("watch", "walk")) "stand" else null
        else -> null
    }

    /** 정면으로 서면 어색해 멈춰 보기를 안 뽑는 자세. */
    fun canStare(character: String, pose: String): Boolean = when (character) {
        "kain" -> pose !in listOf(
            "lie-left", "lie-right", "bean-balance-left", "bean-balance-right", "cinnamon-stick-left", "cinnamon-stick-right",
        )
        "roshu" -> pose !in listOf("hug-strawberry", "hug-strawberry-left", "in-cup")
        else -> true
    }

    /** 눌러도 반응하지 않는 자세: 카인 음료 속 헤엄. 그 자리를 누르면 컵을 누른 것으로 넘긴다. */
    fun canPoke(character: String, pose: String): Boolean = !(character == "kain" && pose in listOf("swim", "swim-front"))

    /** 하트 확률. Lv3 5%에서 한 단계마다 5%p씩, Lv10 40%. */
    fun heartChance(level: Int): Double = if (level < FOND_LEVEL) 0.0 else 0.05 * (level - FOND_LEVEL + 1)

    /** 반응 하나를 고른다. 먼저 `heartRoll`(0 ~ 1)로 하트를 보고, 아니면 나머지를 `otherRoll`(0 ~ 1)로 똑같은 몫씩. */
    fun pick(canDodge: Boolean, canStare: Boolean, level: Int, heartRoll: Double, otherRoll: Double): IdleFuss {
        if (heartRoll < heartChance(level)) return IdleFuss.HEART
        val others = IdleFuss.entries.filter {
            it == IdleFuss.SHIVER || (it == IdleFuss.DODGE && canDodge) || (it == IdleFuss.STARE && canStare)
        }
        val index = (otherRoll * others.size).toInt().coerceIn(0, others.size - 1)
        return others[index]
    }

    fun length(fuss: IdleFuss): Double = when (fuss) {
        IdleFuss.SHIVER, IdleFuss.DODGE -> SHIVER_LENGTH
        IdleFuss.STARE -> STARE_LENGTH
        IdleFuss.HEART -> HEART_LENGTH
    }

    /** 부르르: 가로 밀림(-1 ~ 1). 초당 12번 떨며 끝으로 갈수록 잦아든다. */
    fun shiver(age: Double): Double {
        if (age < 0 || age >= SHIVER_LENGTH) return 0.0
        val fade = 1 - age / SHIVER_LENGTH
        return sin(2 * PI * 12 * age) * fade
    }

    /** 하트: 크기(0 ~ 약 1.1), 떠오른 높이(하트 크기 대비), 불투명도. 끝났으면 null. */
    fun heart(age: Double): FussHeart? {
        if (age < 0 || age >= HEART_LENGTH) return null
        val pop = min(1.0, age / 0.22)
        val p = pop - 1
        val overshoot = 1.70158
        val scale = 1 + (overshoot + 1) * p * p * p + overshoot * p * p
        val rise = 0.6 * (1 - (1 - age / HEART_LENGTH).pow(3))
        val fadeFrom = HEART_LENGTH * 0.65
        val alpha = if (age < fadeFrom) 1.0 else 1 - (age - fadeFrom) / (HEART_LENGTH - fadeFrom)
        return FussHeart(scale, rise, alpha)
    }
}

/** 멈춰 보기 동안 대기 자세 시계를 세우고, 끝나면 멈춘 만큼 늦춰 이어 간다(튀지 않게). 시각은 자세를 뽑은 뒤 초. */
data class IdleStare(
    /** 지난 멈춤들로 밀린 시간. */
    val lag: Double = 0.0,
    /** 마지막 멈춤을 시작한 시각. */
    val from: Double? = null,
) {
    fun isStaring(t: Double): Boolean = from != null && t >= from && t < from + IdleFussMath.STARE_LENGTH

    /** 자세 움직임에 쓸 시각. */
    fun time(t: Double): Double {
        if (from == null || t < from) return t - lag
        return if (t < from + IdleFussMath.STARE_LENGTH) from - lag else t - lag - IdleFussMath.STARE_LENGTH
    }

    /** t에 멈추기 시작한다. 이미 멈춰 있으면 그대로 둔다. */
    fun begin(t: Double): IdleStare {
        if (isStaring(t)) return this
        val extra = if (from != null && t >= from + IdleFussMath.STARE_LENGTH) IdleFussMath.STARE_LENGTH else 0.0
        return IdleStare(lag + extra, t)
    }
}

/** 캐릭터 하나의 연타 세기와 지금 반응. 시각은 자세를 뽑은 뒤 초, `lastTap`은 단조 시계 초. */
data class IdleFussState(
    val combo: Int = 0,
    val lastTap: Double? = null,
    val fuss: IdleFuss? = null,
    val startedAt: Double? = null,
    val stare: IdleStare = IdleStare(),
) {
    fun isActive(t: Double): Boolean {
        val fuss = fuss ?: return false
        val startedAt = startedAt ?: return false
        return t >= startedAt && t < startedAt + IdleFussMath.length(fuss)
    }

    /** 누름 하나를 센다. 연타가 `PokeMath.COMBO_COUNT`에 닿고 반응 중이 아니면 `candidate`를 시작한다. */
    fun poked(now: Double, t: Double, candidate: IdleFuss): IdleFussState {
        val counted = copy(combo = PokeMath.combo(combo, lastTap, now), lastTap = now)
        if (counted.combo < PokeMath.COMBO_COUNT || isActive(t)) return counted
        return counted.copy(
            fuss = candidate,
            startedAt = t,
            stare = if (candidate == IdleFuss.STARE) stare.begin(t) else stare,
        )
    }

    /** 부르르 밀림(-1 ~ 1). */
    fun jitter(t: Double): Double {
        if (fuss != IdleFuss.SHIVER && fuss != IdleFuss.DODGE) return 0.0
        val startedAt = startedAt ?: return 0.0
        return IdleFussMath.shiver(t - startedAt)
    }

    fun heart(t: Double): FussHeart? {
        if (fuss != IdleFuss.HEART) return null
        val startedAt = startedAt ?: return null
        return IdleFussMath.heart(t - startedAt)
    }
}
