package com.sugarcap.app.idle

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 한 시각의 자세 변형(iOS Idle/IdleMotion.swift `IdleFrame`). 전체(dx, dy, rot, flip) · 몸 층(bodyDy, sx, sy)
 * · 팔다리 각도(limbs) · 팔다리 이동(shift). 길이 값은 이미 `IdlePhoto.unit`을 곱한 px다.
 */
data class IdleFrame(
    val dx: Double = 0.0,
    val dy: Double = 0.0,
    val rot: Double = 0.0,
    val flip: Double = 1.0,
    val bodyDy: Double = 0.0,
    val sx: Double = 1.0,
    val sy: Double = 1.0,
    val limbs: Map<String, Double> = emptyMap(),
    val shift: Map<String, Point> = emptyMap(),
    /** 바꿔 끼우는 조각별 값. 0.5 이상이면 보인다. */
    val show: Map<String, Double> = emptyMap(),
    /** 올라선 소품 정육면체의 기울기(도). */
    val cube: Double = 0.0,
) {
    fun shows(part: String): Boolean = (show[part] ?: 0.0) >= 0.5
}

/** 대기 동작 공용 함수. 전부 시각 t(초)의 순수 함수다. */
object IdleMotion {
    const val TAU = PI * 2

    data class WalkState(val x: Double, val facingLeft: Boolean, val moving: Boolean, val phase: Double)

    /** 오른쪽 끝 → 왼쪽 끝 → 쉬기 → 오른쪽 끝 → 쉬기. 두 캐릭터 그림 다 왼쪽을 본다. */
    fun walk(t: Double, gait: IdleGait, photo: IdlePhoto): WalkState {
        val speed = gait.speed * photo.unit
        val dist = (gait.from - gait.to) * photo.width
        val duration = dist / speed
        val cycle = 2 * (duration + gait.pause)
        val v = positiveRemainder(t, cycle)
        val d: Double
        val facingLeft: Boolean
        val moving: Boolean
        when {
            v < duration -> { d = v * speed; facingLeft = true; moving = true }
            v < duration + gait.pause -> { d = dist; facingLeft = true; moving = false }
            v < 2 * duration + gait.pause -> { d = dist - (v - duration - gait.pause) * speed; facingLeft = false; moving = true }
            else -> { d = 0.0; facingLeft = false; moving = false }
        }
        val x = photo.left + gait.from * photo.width - d
        val travelled = if (v < duration) d else dist * 2 - d
        val phase = if (moving) travelled / (gait.stride * photo.unit) else 0.0
        return WalkState(x, facingLeft, moving, phase)
    }

    /** 걷기가 사진 폭 비율 `x` 자리에서 시작하는 시각. 오른쪽 반이면 왼쪽으로, 왼쪽 반이면 오른쪽으로 걸어 나간다. */
    fun walkStart(x: Double, gait: IdleGait, photo: IdlePhoto): Double {
        val speed = gait.speed * photo.unit
        val dist = (gait.from - gait.to) * photo.width
        if (speed <= 0 || dist <= 0) return 0.0
        val d = (gait.from - min(max(x, gait.to), gait.from)) * photo.width
        if (d <= dist / 2) return d / speed
        return dist / speed + gait.pause + (dist - d) / speed
    }

    const val STEP_REACH = 1.5
    const val STEP_LIFT = 1.6
    const val STEP_ROT = 8.0

    data class FootStep(val x: Double, val lift: Double, val rot: Double)

    /** 한 발의 한 주기(u 0~1). 앞 절반은 들어서 앞으로 내딛기, 뒤 절반은 딛고 뒤로 밀리기. x·lift는 화면 pt. */
    fun footStep(u: Double): FootStep {
        if (u < 0.5) {
            val v = u / 0.5
            val arc = sin(PI * v)
            return FootStep(STEP_REACH - 2 * STEP_REACH * smooth(v), STEP_LIFT * arc, STEP_ROT * arc)
        }
        return FootStep(-STEP_REACH + 2 * STEP_REACH * (u - 0.5) / 0.5, 0.0, 0.0)
    }

    /**
     * 눈꺼풀 닫힘 정도(0 열림 ~ 1 닫힘). 4초 칸마다 한 번, 칸 안 1~2.5초 사이에서 깜빡이고 다섯 번에 한 번꼴로 두 번.
     * 시각과 씨앗만으로 정해진다.
     */
    fun blink(t: Double, seed: Long): Double {
        if (t < 0) return 0.0
        val slot = floor(t / 4)
        val start = slot * 4 + 1 + 1.5 * unitHash(slot.toLong() * 2 + 1, seed)
        val isDouble = unitHash(slot.toLong() * 2 + 2, seed) < 0.2
        val d = t - start
        return max(blinkOnce(d), if (isDouble) blinkOnce(d - 0.22) else 0.0)
    }

    private fun blinkOnce(x: Double): Double = when {
        x < 0 -> 0.0
        x < 0.07 -> x / 0.07
        x < 0.17 -> 1 - (x - 0.07) / 0.1
        else -> 0.0
    }

    const val FLINCH_DURATION = 0.36

    /** 눌렀을 때 움찔하는 정도(0 ~ 1). 0.06초 만에 움츠렸다가 0.3초에 걸쳐 풀린다. */
    fun flinch(age: Double): Double {
        if (age < 0 || age >= FLINCH_DURATION) return 0.0
        if (age < 0.06) return age / 0.06
        val release = 1 - (age - 0.06) / (FLINCH_DURATION - 0.06)
        return release * release
    }

    /** splitmix64 → [0, 1). iOS `UInt64` 연산과 같은 비트(부호 없는 밀기는 `ushr`). */
    fun unitHash(value: Long, seed: Long): Double {
        var z = value + seed + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        z = z xor (z ushr 31)
        return (z ushr 11).toDouble() / (1L shl 53).toDouble()
    }

    fun smooth(x: Double): Double {
        val c = x.coerceIn(0.0, 1.0)
        return c * c * (3 - 2 * c)
    }

    /** 0→1→0 한 번(길이 length초). 시작 전·끝난 뒤는 0. */
    fun bump(u: Double, length: Double): Double {
        if (u < 0 || u > length) return 0.0
        val s = sin(PI * u / length)
        return s * s
    }

    fun positiveRemainder(value: Double, modulus: Double): Double {
        val r = value % modulus
        return if (r < 0) r + modulus else r
    }

    /** 자세 정의대로 기준점이 놓일 화면 위 자리. */
    fun place(spec: IdlePoseSpec, cast: IdleCast, step: Int, photo: IdlePhoto, art: IdleArt, scale: Double): Point {
        val place = spec.place
        val x = place.photoX
        val rim = cast.rimLine(step)
        return when (place.y) {
            IdlePlace.Vertical.BOTTOM -> photo.point(x, cast.bottom + place.dy)
            IdlePlace.Vertical.RIM_FRONT -> photo.point(x, rim.front + place.dy)
            IdlePlace.Vertical.RIM_BACK -> photo.point(x, rim.back + place.dy)
            IdlePlace.Vertical.LIQUID -> {
                val top = cast.liquidTop(step)
                val mid = photo.point(x, top + (place.floor - top) * place.depth)
                val half = if (place.centered) art.bbox.height / 2 * scale else 0.0
                Point(mid.x, mid.y + half)
            }
        }
    }

    /** 자세 정의대로 시각 t의 변형. */
    fun frame(spec: IdlePoseSpec, cast: IdleCast, t: Double, photo: IdlePhoto, walkBaseX: Double): IdleFrame {
        val f = when (val motion = spec.motion) {
            is IdleMotionSpec.Walk -> walkFrame(motion.style, t, cast, photo, walkBaseX)
            is IdleMotionSpec.Channels -> channelFrame(motion.channels, t, photo.unit)
        }
        return if (spec.rule.mirror) f.copy(flip = -f.flip) else f
    }

    private fun channelFrame(channels: List<IdleChannel>, t: Double, u: Double): IdleFrame {
        var dx = 0.0
        var dy = 0.0
        var bodyDy = 0.0
        var rot = 0.0
        var sx = 1.0
        var sy = 1.0
        var cube = 0.0
        val limbs = HashMap<String, Double>()
        val show = HashMap<String, Double>()
        val shift = HashMap<String, Point>()
        for (channel in channels) {
            val v = channel.value(t)
            when (val target = channel.target) {
                IdleChannel.Target.Dx -> dx += v * u
                IdleChannel.Target.Dy -> dy += v * u
                IdleChannel.Target.BodyDy -> bodyDy += v * u
                IdleChannel.Target.Rot -> rot += v
                IdleChannel.Target.Sx -> sx += v
                IdleChannel.Target.Sy -> sy += v
                IdleChannel.Target.Cube -> cube += v
                is IdleChannel.Target.Limb -> limbs[target.name] = (limbs[target.name] ?: 0.0) + v
                is IdleChannel.Target.Show -> show[target.name] = (show[target.name] ?: 0.0) + v
                is IdleChannel.Target.Lift -> {
                    val old = shift[target.name] ?: Point.ZERO
                    shift[target.name] = Point(old.x, old.y + v * u)
                }
            }
        }
        return IdleFrame(dx = dx, dy = dy, rot = rot, bodyDy = bodyDy, sx = sx, sy = sy, limbs = limbs, shift = shift, show = show, cube = cube)
    }

    /** 시각 t에 떠 있는 기포들. `base`·`pivot`·`scale`은 그리는 쪽(`IdleSprite`)과 같은 값. */
    fun bubbles(spec: IdlePoseSpec, cast: IdleCast, t: Double, photo: IdlePhoto, base: Point, pivot: Point, scale: Double): List<IdleBubble> {
        val b = spec.rule.bubbles ?: return emptyList()
        val u = photo.unit
        val spread = (b.count - 1) * b.gap
        // Swift `Int(x)`처럼 0 쪽으로 자른다.
        val first = ((t - b.life - spread) / b.every).toInt() - 1
        val last = (t / b.every).toInt() + 1
        val out = ArrayList<IdleBubble>()
        for (k in first..last) {
            for (j in 0 until b.count) {
                val emit = k * b.every + j * b.gap
                val age = t - emit
                if (age < 0 || age >= b.life) continue
                val m = frame(spec, cast, emit, photo, base.x)
                val transform = Affine.translation(-pivot.x, -pivot.y)
                    .then(Affine.scale(m.flip, 1.0))
                    .then(Affine.rotation(m.rot * PI / 180))
                    .then(Affine.translation(base.x + m.dx, base.y + m.dy))
                val start = transform.apply(Point(b.from.x * scale, b.from.y * scale))
                val p = age / b.life
                val wobble = 0.8 * u * sin(TAU * age / 0.7 + j * 1.7)
                val shrink = 1 - 0.22 * j
                val radius = b.size * u * max(0.4, shrink) * (1 + 0.25 * p)
                val alpha = 0.85 * min(1.0, age / 0.1) * min(1.0, (1 - p) / 0.4)
                out += IdleBubble(Point(start.x + wobble, start.y - b.rise * u * p), radius, alpha)
            }
        }
        return out
    }

    private fun walkFrame(style: IdleWalkStyle, t: Double, cast: IdleCast, photo: IdlePhoto, walkBaseX: Double): IdleFrame {
        val u = photo.unit
        val w = walk(t, cast.gait, photo)
        val base = IdleFrame(dx = w.x - walkBaseX, flip = if (w.facingLeft) 1.0 else -1.0)
        return when (style) {
            IdleWalkStyle.STEP -> if (w.moving) {
                // 몸은 흔들지 않고 다리로 걷는다: 한 발씩 들어 앞으로 내딛고, 딛은 발은 뒤로 밀린다.
                val c = positiveRemainder(w.phase / 2, 1.0)
                val limbs = HashMap<String, Double>()
                val shift = HashMap<String, Point>()
                for ((foot, phase) in listOf("foot_back" to c, "foot_front" to positiveRemainder(c + 0.5, 1.0))) {
                    val g = footStep(phase)
                    limbs[foot] = g.rot
                    shift[foot] = Point(g.x * u, -g.lift * u)
                }
                // 팔은 반대쪽 다리와 같이 앞뒤로.
                val swing = kotlin.math.cos(TAU * c)
                limbs["flipper_front"] = 12 * swing
                limbs["flipper_side"] = -8 * swing
                base.copy(limbs = limbs, shift = shift)
            } else {
                base.copy(limbs = mapOf("flipper_side" to 3 * sin(TAU * t / 3.0)))
            }
            // 뒤뚱 걷기: 두 다리가 엉덩이를 축으로 엇갈려 흔들리고, 앞으로 가는 다리는 살짝 든다. 몸은 딛는 쪽으로 기운다.
            IdleWalkStyle.WADDLE -> if (w.moving) {
                val c = positiveRemainder(w.phase / 2, 1.0)
                val k = sin(TAU * c)
                val lift = kotlin.math.cos(TAU * c)
                base.copy(
                    limbs = mapOf("leg_near" to 8 * k, "leg_far" to -8 * k),
                    shift = mapOf(
                        "leg_near" to Point(0.0, -0.7 * max(0.0, lift) * u),
                        "leg_far" to Point(0.0, -0.7 * max(0.0, -lift) * u),
                    ),
                    rot = 1.5 * k,
                )
            } else {
                base
            }
        }
    }
}
