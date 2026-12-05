package com.sugarcap.app.idle

import android.util.Log
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * 자세 정의 한 개(iOS Idle/IdlePoseBook.swift). 번들 `idle-poses.json`(`design/assets/characters/<캐릭터>/poses.json`).
 * 자세 = 그림 + 놓일 자리 + 움직임 + 해금 단계. 새 자세는 코드를 고치지 않고 poses.json에 더한다.
 */
data class IdlePoseSpec(
    val rule: IdlePoseRule,
    /** 이 자세가 풀리는 사이 단계(SPEC §9.8). 0%일 때 자세는 해금과 상관없이 쓴다. */
    val unlock: Int,
    /** 이 물건을 선물로 받아 열어 봐야 풀리는 자세. */
    val item: String?,
    val place: IdlePlace,
    val pivot: IdlePivot,
    val motion: IdleMotionSpec,
)

/** 회전·반전 중심. 가로는 늘 그림 bbox 가운데. */
enum class IdlePivot(val code: String) {
    /** 그림 발밑(bbox 아래). */
    FEET("feet"),

    /** 그림 속 가장자리 틈(`rimLineY`, 로슈 컵 안). */
    RIM_LINE("rimLine"),

    /** 그림 bbox 가운데(카인 헤엄). */
    CENTER("center"),
}

/** 자세 기준점이 놓일 사진 위 자리. */
data class IdlePlace(
    val x: Horizontal,
    val y: Vertical,
    /** 사진 높이 비율만큼 아래(+)로. */
    val dy: Double = 0.0,
    val floor: Double = 0.0,
    val depth: Double = 0.0,
    /** 그림 가운데가 그 자리에 오게 기준점을 그림 높이 절반만큼 내린다. */
    val centered: Boolean = false,
) {
    sealed interface Horizontal {
        /** 사진 폭 비율. */
        data class Photo(val value: Double) : Horizontal

        /** 잔 가운데로부터 가장자리 폭 단위(가장자리 폭 = 사진 폭의 .477, 가운데 .498). */
        data class Rim(val value: Double) : Horizontal
    }

    @Serializable
    enum class Vertical {
        /** 잔 바닥. */
        @SerialName("bottom")
        BOTTOM,

        /** 앞·뒤 가장자리 선(단계마다 다르다). */
        @SerialName("rimFront")
        RIM_FRONT,

        @SerialName("rimBack")
        RIM_BACK,

        /** 음료 윗면 ~ 잔 안쪽 바닥(`floor`) 사이 `depth` 깊이. */
        @SerialName("liquid")
        LIQUID,
    }

    val photoX: Double
        get() = when (x) {
            is Horizontal.Photo -> x.value
            is Horizontal.Rim -> RIM_MID + x.value * RIM_WIDTH
        }

    companion object {
        const val RIM_MID = 0.498
        const val RIM_WIDTH = 0.477
    }
}

sealed interface IdleMotionSpec {
    /** 시각 t의 파형들을 더한다. */
    data class Channels(val channels: List<IdleChannel>) : IdleMotionSpec

    /** 잔 밑을 오가는 걷기. 다리 이름이 정해져 있다. */
    data class Walk(val style: IdleWalkStyle) : IdleMotionSpec
}

/** 걷기 모양. step = 로슈(발을 들어 내딛는다), waddle = 카인(다리를 엇갈려 흔들고 몸을 기울인다). */
@Serializable
enum class IdleWalkStyle {
    @SerialName("step")
    STEP,

    @SerialName("waddle")
    WADDLE,
}

/**
 * 움직임 한 줄: 대상(`to`)에 `amp × 파형(t)`을 더한다. 길이 대상(dx·dy·bodyDy·lift)은 393×852 화면 pt라
 * 화면 배율(`IdlePhoto.unit`)을 곱한다. sx·sy는 1에, 나머지는 0에 더한다.
 */
data class IdleChannel(val target: Target, val amp: Double, val shape: Shape) {
    sealed interface Target {
        data object Dx : Target
        data object Dy : Target
        data object Rot : Target
        data object BodyDy : Target
        data object Sx : Target
        data object Sy : Target

        /** 소품 정육면체 기울기(도). */
        data object Cube : Target
        data class Limb(val name: String) : Target

        /** 바꿔 끼우는 조각을 켠다(값 0.5 이상). */
        data class Show(val name: String) : Target

        /** 조각 하나만 세로로 옮긴다(pt). */
        data class Lift(val name: String) : Target
    }

    @Serializable
    enum class Rectify {
        /** 양수 쪽만(음수는 0). */
        @SerialName("pos")
        POS,

        /** 음수 쪽만 뒤집어(양수는 0). */
        @SerialName("neg")
        NEG,
    }

    sealed interface Shape {
        /** sin(2π·t/period + phase). */
        data class Wave(val period: Double, val phase: Double, val rectify: Rectify?) : Shape

        /** period마다: rise초 동안 0→1, hold초 유지, fall초 동안 1→0(smoothstep). */
        data class Plateau(val period: Double, val rise: Double, val hold: Double, val fall: Double) : Shape

        /** period 안 at초부터 length초 동안 0→1→0 한 번(sin²). */
        data class Bump(val period: Double, val at: Double, val length: Double) : Shape

        /** period 안 at초부터 length초 동안 0→1→0 한 번(sin 반 주기). */
        data class Arch(val period: Double, val at: Double, val length: Double) : Shape

        /** period 안 at초부터 length초 동안 0→1(smoothstep), 끝나면 1로 있다가 다음 주기에 0. */
        data class Spin(val period: Double, val at: Double, val length: Double) : Shape
    }

    fun value(t: Double): Double = when (shape) {
        is Shape.Wave -> {
            val k = sin(IdleMotion.TAU * t / shape.period + shape.phase)
            when (shape.rectify) {
                null -> amp * k
                Rectify.POS -> amp * max(0.0, k)
                Rectify.NEG -> amp * max(0.0, -k)
            }
        }
        is Shape.Plateau -> {
            val v = IdleMotion.positiveRemainder(t, shape.period)
            val ramp = when {
                v < shape.rise -> v / shape.rise
                v < shape.rise + shape.hold -> 1.0
                else -> 1 - (v - shape.rise - shape.hold) / shape.fall
            }
            amp * IdleMotion.smooth(ramp)
        }
        is Shape.Bump -> amp * IdleMotion.bump(IdleMotion.positiveRemainder(t, shape.period) - shape.at, shape.length)
        is Shape.Arch -> {
            val u = IdleMotion.positiveRemainder(t, shape.period) - shape.at
            if (u < 0 || u > shape.length) 0.0 else amp * sin(PI * u / shape.length)
        }
        is Shape.Spin -> {
            val u = IdleMotion.positiveRemainder(t, shape.period) - shape.at
            amp * IdleMotion.smooth(u / shape.length)
        }
    }
}

/** 캐릭터 하나의 자세 묶음. */
data class IdlePoseSet(val zero: String, val poses: Map<String, IdlePoseSpec>) {
    /** 남은 양 조건과 해금을 다 맞아야 한다. 0%면 `zero`만, 해금과 상관없다. */
    fun allows(pose: String, step: Int, unlockedLevel: Int, items: Set<String> = emptySet()): Boolean {
        if (step == 0) return pose == zero
        val spec = poses[pose] ?: return false
        val owned = spec.item?.let { it in items } ?: true
        return spec.unlock <= unlockedLevel && owned && spec.rule.allows(step)
    }

    /** 앱을 열 때마다 허용된 자세 중 하나를 뽑는다. 0%면 늘 `zero`. `avoiding`은 구경꾼과 겹치는 자세 등. */
    fun pick(step: Int, unlockedLevel: Int, items: Set<String> = emptySet(), avoiding: Set<String> = emptySet(), random: Random = Random): String {
        if (step == 0) return zero
        val pool = poses.keys.sorted().filter { it !in avoiding && allows(it, step, unlockedLevel, items) }
        return if (pool.isEmpty()) zero else pool.random(random)
    }

    /** 잔 뒤 물러난 자세. 앱을 켤 때 처음 뽑을 때만 나온다. */
    val awayPoses: Set<String> get() = poses.filterValues { it.rule.away != null }.keys
}

sealed class IdleBookException(message: String) : Exception(message) {
    data class UnknownZero(val character: String, val pose: String) : IdleBookException("$character 0% 자세 $pose 없음")
    data class BadTarget(val pose: String, val target: String) : IdleBookException("$pose 대상 $target")
    data class BadShape(val pose: String, val shape: String) : IdleBookException("$pose 파형 $shape")
    data class BadPlace(val pose: String) : IdleBookException("$pose 자리")
    data class BadPivot(val pose: String, val pivot: String) : IdleBookException("$pose 기준점 $pivot")
    data class BadBubbles(val pose: String) : IdleBookException("$pose 기포")
    data class BadAway(val pose: String) : IdleBookException("$pose 물러나기")
}

object IdlePoseBook {
    private const val TAG = "idle"
    private val json = Json { ignoreUnknownKeys = true }

    /** 캐릭터 id → 자세 묶음. 읽기 실패는 로그만 남기고 비운다(캐릭터가 안 보인다). */
    fun load(open: (String) -> InputStream?): Map<String, IdlePoseSet> {
        val stream = open("idle-poses.json")
        if (stream == null) {
            Log.e(TAG, "idle-poses.json이 번들에 없음")
            return emptyMap()
        }
        return try {
            decode(stream.use { it.readBytes().decodeToString() })
        } catch (error: SerializationException) {
            Log.e(TAG, "idle-poses.json 읽기 실패: $error")
            emptyMap()
        } catch (error: IllegalArgumentException) {
            Log.e(TAG, "idle-poses.json 읽기 실패: $error")
            emptyMap()
        } catch (error: IdleBookException) {
            Log.e(TAG, "idle-poses.json 읽기 실패: $error")
            emptyMap()
        }
    }

    fun decode(text: String): Map<String, IdlePoseSet> {
        val raw = json.decodeFromString<Map<String, RawSet>>(text)
        return raw.mapValues { (character, set) ->
            if (set.poses[set.zero] == null) throw IdleBookException.UnknownZero(character, set.zero)
            IdlePoseSet(set.zero, set.poses.mapValues { (name, pose) -> pose.spec(name) })
        }
    }

    @Serializable
    internal class RawSet(val zero: String, val poses: Map<String, RawPose>)

    @Serializable
    internal class RawPlace(
        val x: Double? = null,
        val xRim: Double? = null,
        val y: IdlePlace.Vertical,
        val dy: Double? = null,
        val floor: Double? = null,
        val depth: Double? = null,
        val centered: Boolean? = null,
    )

    @Serializable
    internal class RawReflection(val toward: Double, val up: Double? = null, val mirror: Boolean? = null)

    @Serializable
    internal class RawShadow(val w: Double, val h: Double, val dx: Double, val dy: Double, val feet: Boolean? = null)

    @Serializable
    internal class RawAway(val scale: Double, val fade: Double)

    @Serializable
    internal class RawBubbles(
        val from: List<Double>,
        val every: Double,
        val count: Int,
        val gap: Double,
        val life: Double,
        val rise: Double,
        val size: Double,
    )

    @Serializable
    internal class RawChannel(
        val to: String,
        val shape: String,
        val amp: Double,
        val period: Double,
        val phase: Double? = null,
        val rectify: IdleChannel.Rectify? = null,
        val rise: Double? = null,
        val hold: Double? = null,
        val fall: Double? = null,
        val at: Double? = null,
        val length: Double? = null,
    )

    @Serializable
    internal class RawPose(
        val art: String,
        val mirror: Boolean? = null,
        val unlock: Int,
        val item: String? = null,
        val minStep: Int? = null,
        val maxStep: Int? = null,
        val opacity: Double? = null,
        val pivot: String? = null,
        val place: RawPlace,
        val limbDirection: Map<String, Double>? = null,
        val reflection: RawReflection? = null,
        val shadow: RawShadow? = null,
        val bubbles: RawBubbles? = null,
        val away: RawAway? = null,
        val behindCup: Boolean? = null,
        val motion: List<RawChannel>? = null,
        val walk: IdleWalkStyle? = null,
    ) {
        fun spec(name: String): IdlePoseSpec {
            val away = away?.let {
                if (it.scale <= 0 || it.fade < 0 || it.fade >= 1) throw IdleBookException.BadAway(name)
                IdleAway(it.scale, it.fade)
            }
            val bubbles = bubbles?.let { b ->
                if (b.from.size != 2 || b.count <= 0 || b.every <= 0 || b.life <= 0 || b.gap < 0 || (b.count - 1) * b.gap >= b.every) {
                    throw IdleBookException.BadBubbles(name)
                }
                IdleBubbles(Point(b.from[0], b.from[1]), b.every, b.count, b.gap, b.life, b.rise, b.size)
            }
            val rule = IdlePoseRule(
                art = art,
                mirror = mirror ?: false,
                minStep = minStep,
                maxStep = maxStep,
                opacity = opacity ?: 1.0,
                limbDirection = limbDirection.orEmpty(),
                reflection = reflection?.let { IdleReflection(it.toward, it.up ?: 0.0, it.mirror) },
                shadow = shadow?.let { IdleShadow(it.w, it.h, it.dx, it.dy, it.feet ?: false) },
                bubbles = bubbles,
                away = away,
                behindCup = behindCup ?: false,
            )
            val pivotSpec = pivot?.let { code -> IdlePivot.entries.firstOrNull { it.code == code } ?: throw IdleBookException.BadPivot(name, code) }
                ?: IdlePivot.FEET
            val motionSpec = walk?.let { IdleMotionSpec.Walk(it) } ?: IdleMotionSpec.Channels(motion.orEmpty().map { channel(it, name) })
            return IdlePoseSpec(rule, unlock, item, placeSpec(name), pivotSpec, motionSpec)
        }

        private fun placeSpec(name: String): IdlePlace {
            val x = when {
                place.x != null && place.xRim == null -> IdlePlace.Horizontal.Photo(place.x)
                place.x == null && place.xRim != null -> IdlePlace.Horizontal.Rim(place.xRim)
                else -> throw IdleBookException.BadPlace(name)
            }
            if (place.y == IdlePlace.Vertical.LIQUID && (place.floor == null || place.depth == null)) throw IdleBookException.BadPlace(name)
            return IdlePlace(x, place.y, place.dy ?: 0.0, place.floor ?: 0.0, place.depth ?: 0.0, place.centered ?: false)
        }

        private fun channel(raw: RawChannel, pose: String): IdleChannel {
            val target = when (raw.to) {
                "dx" -> IdleChannel.Target.Dx
                "dy" -> IdleChannel.Target.Dy
                "rot" -> IdleChannel.Target.Rot
                "bodyDy" -> IdleChannel.Target.BodyDy
                "sx" -> IdleChannel.Target.Sx
                "sy" -> IdleChannel.Target.Sy
                "cube" -> IdleChannel.Target.Cube
                else -> when {
                    raw.to.startsWith("limb.") && raw.to.length > 5 -> IdleChannel.Target.Limb(raw.to.drop(5))
                    raw.to.startsWith("show.") && raw.to.length > 5 -> IdleChannel.Target.Show(raw.to.drop(5))
                    raw.to.startsWith("lift.") && raw.to.length > 5 -> IdleChannel.Target.Lift(raw.to.drop(5))
                    else -> throw IdleBookException.BadTarget(pose, raw.to)
                }
            }
            val shape = when {
                raw.shape == "wave" -> IdleChannel.Shape.Wave(raw.period, raw.phase ?: 0.0, raw.rectify)
                raw.shape == "plateau" && raw.rise != null && raw.hold != null && raw.fall != null ->
                    IdleChannel.Shape.Plateau(raw.period, raw.rise, raw.hold, raw.fall)
                raw.shape == "bump" && raw.at != null && raw.length != null -> IdleChannel.Shape.Bump(raw.period, raw.at, raw.length)
                raw.shape == "arch" && raw.at != null && raw.length != null -> IdleChannel.Shape.Arch(raw.period, raw.at, raw.length)
                raw.shape == "spin" && raw.at != null && raw.length != null -> IdleChannel.Shape.Spin(raw.period, raw.at, raw.length)
                else -> throw IdleBookException.BadShape(pose, raw.shape)
            }
            return IdleChannel(target, raw.amp, shape)
        }
    }
}
