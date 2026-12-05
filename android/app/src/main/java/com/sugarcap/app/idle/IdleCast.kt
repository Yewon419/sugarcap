package com.sugarcap.app.idle

import com.sugarcap.app.today.CupSide
import kotlin.math.max

/** 자세 하나의 규칙(iOS Idle/IdleCast.swift `IdlePoseRule`). `art`는 그림 이름(카인 앉기 두 자세는 `sit`을 같이 쓴다). */
data class IdlePoseRule(
    val art: String,
    /** 좌우반전(목업에서 앉은 카인은 오른쪽을 본다). */
    val mirror: Boolean = false,
    val minStep: Int? = null,
    val maxStep: Int? = null,
    /** 커피 속 헤엄은 반쯤 비친다. */
    val opacity: Double = 1.0,
    /** 팔다리가 도는 방향. 0이면 양쪽, 1·-1이면 그쪽으로만. 없는 팔다리는 돌지 않는다. */
    val limbDirection: Map<String, Double> = emptyMap(),
    val reflection: IdleReflection? = null,
    val shadow: IdleShadow? = null,
    val bubbles: IdleBubbles? = null,
    /** 잔 뒤 멀리 물러나 있기. 있으면 누를 수 없고 앱을 다시 켤 때까지 안 바뀐다. */
    val away: IdleAway? = null,
    /** 잔 바로 뒤에 원래 크기로 숨기(빼꼼). 몸은 잔 누끼로 지워지고, 잔 앞 조각(z `cup`)은 잔 위에 그린다. */
    val behindCup: Boolean = false,
) {
    fun allows(step: Int): Boolean {
        if (maxStep != null && step > maxStep) return false
        if (minStep != null && step < minStep) return false
        return true
    }
}

/** 유리 반사 자리. 캐릭터 가운데에서 잔 가운데 쪽으로 거리의 `toward`만큼 당기고 위로 `up`(393×852 화면 pt) 올린다. */
data class IdleReflection(val toward: Double, val up: Double = 0.0, val mirror: Boolean? = null)

/** 반사 모양. 로슈는 몸통만 몸 색 한 가지로(`tint`), 카인은 다리까지 색 그대로. `squeeze`는 가로 눌림. */
data class IdleReflectionLook(val tint: String?, val mirror: Boolean, val squeeze: Double, val opacity: Double)

/** 바닥 그림자. 크기·자리는 그림 폭 비율. `feet`면 접지를 발마다 둔다(로슈 걷기). */
data class IdleShadow(val w: Double, val h: Double, val dx: Double, val dy: Double, val feet: Boolean = false)

/** 잔 뒤 멀리 삐져 있는 자세. 크기는 걷기 그림 키의 `scale`배, 몸 색을 벽 색 쪽으로 `fade`만큼 덮는다(불투명). */
data class IdleAway(val scale: Double, val fade: Double)

/** 숨 쉬듯 나오는 흰 기포 점. `every`초마다 `count`개를 `gap`초 간격으로, `from`(캔버스 픽셀) 자리에서. */
data class IdleBubbles(
    val from: Point,
    val every: Double,
    val count: Int,
    val gap: Double,
    val life: Double,
    val rise: Double,
    val size: Double,
)

data class IdleBubble(val center: Point, val radius: Double, val alpha: Double)

/** 걷기: 오른쪽 끝(from) ↔ 왼쪽 끝(to)을 오가고 끝에서 쉰다(사진 폭 비율). 속도·보폭은 393×852 화면 pt. */
data class IdleGait(val from: Double, val to: Double, val speed: Double, val pause: Double, val stride: Double)

data class RimLine(val back: Double, val front: Double)

/**
 * 잔 세트 하나의 치수(사진 높이·폭 비율, iOS `CupSetGeometry`). 안드로이드는 기본 잔 두 개만 싣는다.
 * 보관함·거래 잔은 2차에서 그 사진과 같이 옮긴다.
 */
data class CupSetGeometry(
    val bottom: Double,
    val rim: Map<Int, RimLine>,
    val liquid: Map<Int, Double>,
    val axis: Map<Int, Double>,
) {
    companion object {
        fun of(setId: String): CupSetGeometry? = when (setId) {
            "strawberry-latte" -> STRAWBERRY_LATTE
            "iced-americano" -> ICED_AMERICANO
            else -> null
        }

        val STRAWBERRY_LATTE = CupSetGeometry(
            bottom = 0.885,
            rim = mapOf(
                0 to RimLine(0.2626, 0.3280), 30 to RimLine(0.2605, 0.3247), 50 to RimLine(0.2614, 0.3247),
                80 to RimLine(0.2581, 0.3235), 100 to RimLine(0.2686, 0.3268),
            ),
            liquid = mapOf(0 to 0.80, 30 to 0.557, 50 to 0.4466, 80 to 0.3511, 100 to 0.3397),
            axis = mapOf(0 to 0.4975, 30 to 0.4973, 50 to 0.4973, 80 to 0.4935, 100 to 0.4944),
        )

        val ICED_AMERICANO = CupSetGeometry(
            bottom = 0.876,
            rim = mapOf(
                0 to RimLine(0.2629, 0.3283), 30 to RimLine(0.2629, 0.3271), 50 to RimLine(0.2641, 0.3259),
                80 to RimLine(0.2629, 0.3271), 100 to RimLine(0.2683, 0.3265),
            ),
            liquid = mapOf(0 to 0.87, 30 to 0.782, 50 to 0.668, 80 to 0.568, 100 to 0.537),
            axis = mapOf(0 to 0.4974, 30 to 0.4974, 50 to 0.4971, 80 to 0.4973, 100 to 0.4953),
        )
    }
}

/** 캐릭터 하나의 대기 자세 설정. 잔 치수(`cup`)는 그 면에 그린 잔 세트 것으로 갈아 끼운다. */
data class IdleCast(
    val character: String,
    val cup: CupSetGeometry,
    val reflectionLook: IdleReflectionLook,
    /** 캔버스 픽셀 → pt 배율 = 사진 높이 × 이 값. */
    val scalePerPhotoHeight: Double,
    /** 눈꺼풀을 눈보다 얼마나 크게 덮을지(눈 크기 비율). */
    val lidPad: Double,
    val gait: IdleGait,
) {
    val bottom: Double get() = cup.bottom

    fun rimLine(step: Int): RimLine = cup.rim[step] ?: cup.rim[100] ?: RimLine(0.27, 0.33)

    fun liquidTop(step: Int): Double = cup.liquid[step] ?: bottom

    fun glassAxis(step: Int): Double = cup.axis[step] ?: 0.497

    companion object {
        /** 로슈. 배율은 목업에서 잰 값의 0.9배. */
        val ROSHU = IdleCast(
            character = "roshu",
            cup = CupSetGeometry.STRAWBERRY_LATTE,
            reflectionLook = IdleReflectionLook(tint = "#D5D7DD", mirror = false, squeeze = 1.0, opacity = 0.42),
            scalePerPhotoHeight = 7.96e-5 * 0.9,
            lidPad = 0.35,
            gait = IdleGait(from = 0.74, to = 0.28, speed = 20.0, pause = 1.6, stride = 10.0),
        )

        /** 카인. 배율은 목업의 앉기·헤엄 크기의 1.3배. 눈이 흰 고리라 눈꺼풀을 거의 키우지 않는다. */
        val KAIN = IdleCast(
            character = "kain",
            cup = CupSetGeometry.ICED_AMERICANO,
            reflectionLook = IdleReflectionLook(tint = null, mirror = true, squeeze = 0.45, opacity = 0.45),
            scalePerPhotoHeight = 0.0818 * 1.3 / 1666,
            lidPad = 0.04,
            gait = IdleGait(from = 0.74, to = 0.28, speed = 14.0, pause = 2.2, stride = 6.0),
        )
    }
}

/** 이 면 캐릭터를 그 면 잔의 치수에 세운다. */
fun CupSide.idleCast(setId: String = defaultCupSetId): IdleCast {
    val cast = when (this) {
        CupSide.SUGAR -> IdleCast.ROSHU
        CupSide.CAFFEINE -> IdleCast.KAIN
    }
    return CupSetGeometry.of(setId)?.let { cast.copy(cup = it) } ?: cast
}

/**
 * 컵 사진 틀(iOS `IdlePhoto`). 사진 칸에 937×1666 사진을 바닥에 붙여 꽉 채운다. 안드로이드 좌표는 px다.
 * `unit`은 393×852 화면 기준으로 잰 pt 값(속도·흔들림 폭)을 이 화면 px로 바꾸는 배율이다.
 */
data class IdlePhoto(val left: Double, val top: Double, val width: Double, val height: Double) {
    val unit: Double get() = height / REFERENCE_HEIGHT_PT

    fun point(nx: Double, ny: Double): Point = Point(left + nx * width, top + ny * height)

    val rect: Box get() = Box(left, top, width, height)

    companion object {
        const val CANVAS_WIDTH = 937.0
        const val CANVAS_HEIGHT = 1666.0

        /** 프로토타입 화면(393×852)의 사진 높이. */
        const val REFERENCE_HEIGHT_PT = 852 * 0.84

        fun slot(width: Double, height: Double): IdlePhoto {
            val scale = max(width / CANVAS_WIDTH, height / CANVAS_HEIGHT)
            val w = CANVAS_WIDTH * scale
            val h = CANVAS_HEIGHT * scale
            return IdlePhoto(left = (width - w) / 2, top = height - h, width = w, height = h)
        }
    }
}
