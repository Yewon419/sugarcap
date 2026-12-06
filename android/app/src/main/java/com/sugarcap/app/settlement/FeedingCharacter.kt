package com.sugarcap.app.settlement

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.idle.IdleCompanions
import com.sugarcap.app.idle.IdleFrame
import com.sugarcap.app.idle.IdleMotion
import com.sugarcap.app.idle.IdlePainter
import com.sugarcap.app.idle.IdlePhoto
import com.sugarcap.app.idle.IdleSprite
import com.sugarcap.app.idle.Point
import com.sugarcap.app.idle.idleCast
import com.sugarcap.app.today.CupSide
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 먹이기 장면 캐릭터의 기분(iOS FeedingCharacter.swift `Mood`). emptied·puzzled·patting·savoring = 먹일 게 없는 날(남은 0)
 * 빈 컵 털기: 눌러도 안 나옴 → 갸웃 → 컵을 톡톡 세 번 → 작은 방울을 눈 감고 아껴 먹기.
 */
enum class FeedingMood { ASKING, SULKING, WAITING, READY, EATEN, EMPTIED, PUZZLED, PATTING, SAVORING }

/** 리그 동작 조각(iOS RigPainter.swift `RigMotion`). 전부 시각의 순수 함수다. */
internal object RigMotion {
    fun bump(t: Double, a: Double, length: Double): Double {
        if (t < a || t > a + length) return 0.0
        return sin(PI * (t - a) / length)
    }

    fun smooth(x: Double): Double {
        val v = min(1.0, max(0.0, x))
        return v * v * (3 - 2 * v)
    }

    fun remainder(t: Double, period: Double): Double = IdleMotion.positiveRemainder(t, period)

    /** `at`부터 통통 두 번(0.34초 간격). 뜬 높이, 눌림(뜨기 직전·착지), 공중 정도(0~1). */
    data class Hops(val lift: Double, val squash: Double, val air: Double)

    fun hops(t: Double, at: Double, height: Double): Hops {
        var lift = 0.0
        var squash = 0.0
        var air = 0.0
        for (start in listOf(at, at + 0.34)) {
            val k = bump(t, start, 0.28)
            lift += height * k
            air += k
            squash += bump(t, start - 0.06, 0.08) + bump(t, start + 0.28, 0.1)
        }
        return Hops(lift, squash, air)
    }
}

/** 한 프레임 자세. 몸 전체 눌림과 눈 감기(깜빡임과 큰 쪽을 쓴다)를 같이 든다. */
data class FeedingPose(val frame: IdleFrame, val squash: Double, val eyesClosed: Double)

/**
 * 먹이기 캐릭터 동작(iOS `FeedingCharacter.pose`). 로슈 = 컵 왼쪽에 매달려 까치발(watch 그림),
 * 카인 = 컵 오른쪽 아래 바닥에서 옆모습으로 발 동동(walk 그림). 방울을 받으면 통통 두 번 뛰고 숨 쉬며 깜빡인다.
 */
object FeedingMotion {
    /** 톡톡 치는 시각(patting이 된 뒤 초). 방울은 세 번째에 나온다(먹이기 화면이 같은 박자로 컵을 떤다). */
    val PAT_TIMES = listOf(0.3, 0.7, 1.1)

    /** 로슈 까치발 최대 높이(393pt 기준). 넘기면 몸과 다리가 떨어져 보인다. 오늘 화면 watch와 같은 값. */
    private const val TIPTOE = 2.2

    /** 손으로 고쳐 가며 쓰는 자세 값. 끝에 [IdleFrame]으로 굳힌다. */
    private class Pose {
        var dx = 0.0
        var dy = 0.0
        var rot = 0.0
        var bodyDy = 0.0
        var sx = 1.0
        var sy = 1.0
        val limbs = HashMap<String, Double>()
        var squash = 0.0
        var eyesClosed = 0.0

        /** 발밑 기준으로 부풀었다 가라앉는 숨. */
        fun breathe(t: Double, period: Double, amount: Double) {
            val k = sin(2 * PI * t / period)
            sy *= 1 + amount * k
            sx *= 1 - amount * 0.5 * k
        }

        fun done(): FeedingPose = FeedingPose(
            IdleFrame(dx = dx, dy = dy, rot = rot, bodyDy = bodyDy, sx = sx, sy = sy, limbs = limbs.toMap()),
            squash,
            eyesClosed,
        )
    }

    private fun ramp(t: Double, a: Double, b: Double): Double = RigMotion.smooth((t - a) / (b - a))

    /** 아껴 먹기: 한 번 콩 → 눈 감고 좌우로 살랑 → 눈 뜨고 숨쉬기. */
    private fun savor(p: Pose, since: Double, hop: Double, sway: Double, period: Double) {
        p.dy = -hop * RigMotion.bump(since, 0.05, 0.28)
        p.squash = RigMotion.bump(since, -0.01, 0.08) + RigMotion.bump(since, 0.33, 0.1)
        val closed = ramp(since, 0.4, 0.5) * (1 - ramp(since, 1.35, 1.45))
        p.eyesClosed = closed
        p.rot += sway * sin(2 * PI * (since - 0.45) / 0.8) * closed
        p.breathe(since, period, 0.014)
    }

    /** t = 화면을 연 뒤 초, since = 지금 기분이 된 뒤 초, unit = 393×852 기준 pt → px 배율. */
    fun pose(side: CupSide, mood: FeedingMood, t: Double, since: Double, unit: Double): FeedingPose =
        if (side == CupSide.SUGAR) roshu(mood, t, since, unit) else kain(mood, t, since, unit)

    private fun roshu(mood: FeedingMood, t: Double, since: Double, unit: Double): FeedingPose {
        val p = Pose()
        when (mood) {
            FeedingMood.ASKING -> {
                val v = RigMotion.remainder(t, 1.3)
                val k = RigMotion.bump(v, 0.0, 0.28) + RigMotion.bump(v, 0.36, 0.28)
                p.bodyDy = -TIPTOE * k * unit
                p.limbs["arm"] = 14 * k
                p.sy = 1 + 0.02 * k
            }
            FeedingMood.SULKING -> {
                // 기준을 넘긴 날: 천천히 한 번씩만.
                val k = RigMotion.bump(RigMotion.remainder(t, 2.6), 0.0, 0.5)
                p.bodyDy = -TIPTOE * k * unit
                p.limbs["arm"] = 6 * k
            }
            FeedingMood.WAITING -> {
                // 방울이 나오면 까치발을 든 채 동동.
                val up = RigMotion.smooth(since / 0.25)
                val w = abs(sin(2 * PI * since / 0.7))
                p.bodyDy = -TIPTOE * (0.7 * up + 0.3 * w) * unit
                p.limbs["arm"] = 12 * up + 5 * w
            }
            FeedingMood.READY -> {
                p.bodyDy = -TIPTOE * unit
                p.limbs["arm"] = 20.0
                p.sy = 1.03
            }
            FeedingMood.EATEN -> {
                val hop = RigMotion.hops(since, at = 0.05, height = 16 * unit)
                p.dy = -hop.lift
                p.squash = hop.squash
                p.limbs["arm"] = 20 * (1 - RigMotion.smooth((since - 0.7) / 0.3))
                p.breathe(since, 1.7, 0.016)
            }
            FeedingMood.EMPTIED -> {
                // 누르는 순간 기대하며 까치발 → 아무것도 안 나오자 내려앉는다.
                val up = ramp(since, 0.0, 0.22) * (1 - ramp(since, 0.45, 0.65))
                p.bodyDy = -TIPTOE * up * unit
                p.limbs["arm"] = 14 * up
            }
            FeedingMood.PUZZLED -> {
                // 갸웃: 컵에서 몸을 떼며 바깥으로 기운다.
                p.rot = -9 * ramp(since, 0.0, 0.28)
                p.squash = 0.75 * RigMotion.bump(since, -0.02, 0.12)
            }
            FeedingMood.PATTING -> {
                // 팔이 작아서 몸으로 읽히게: 치기 전 뒤로 빠졌다가 칠 때 컵 쪽으로 쏠린다.
                var arm = 0.0
                var lean = 0.0
                var wind = 0.0
                var dip = 0.0
                for (a in PAT_TIMES) {
                    arm += ramp(since, a - 0.24, a - 0.05) * (1 - ramp(since, a - 0.02, a + 0.03))
                    wind += RigMotion.bump(since, a - 0.24, 0.22)
                    lean += RigMotion.bump(since, a - 0.03, 0.17)
                    dip += RigMotion.bump(since, a, 0.12)
                }
                p.limbs["arm"] = 34 * arm
                p.rot = -9 * (1 - ramp(since, 0.0, 0.18)) + 6 * lean - 4 * wind
                p.bodyDy = 1.4 * dip * unit
            }
            FeedingMood.SAVORING -> {
                p.limbs["arm"] = 20 * (1 - ramp(since, 0.3, 0.6))
                savor(p, since, hop = 9 * unit, sway = 4.0, period = 1.8)
            }
        }
        return p.done()
    }

    /** 카인 · 컵 옆 바닥에 옆으로 서서 발 동동. 발밑을 축으로 아주 느리게 흔들린다. 다리는 walk 그림의 앞(near)·뒤(far). */
    private fun kain(mood: FeedingMood, t: Double, since: Double, unit: Double): FeedingPose {
        val p = Pose()
        p.rot = 0.8 * sin(2 * PI * t / 3.6)
        when (mood) {
            FeedingMood.ASKING -> {
                // 오른발로 톡톡(0.55초마다), 톡 할 때 몸이 살짝 내려앉는다.
                val v = RigMotion.remainder(t, 0.55)
                p.limbs["leg_near"] = -16 * RigMotion.bump(v, 0.0, 0.2)
                p.bodyDy = RigMotion.bump(v, 0.14, 0.12) * unit
            }
            FeedingMood.SULKING -> {
                val v = RigMotion.remainder(t, 1.4)
                p.limbs["leg_near"] = -10 * RigMotion.bump(v, 0.0, 0.3)
                p.rot -= 3
            }
            FeedingMood.WAITING -> {
                // 두 발 번갈아 동동.
                val k = sin(PI * since / 0.36)
                p.limbs["leg_near"] = -12 * max(0.0, k)
                p.limbs["leg_far"] = 12 * max(0.0, -k)
                p.bodyDy = -0.8 * abs(k) * unit
            }
            FeedingMood.READY -> {
                p.bodyDy = -1.5 * unit
                p.sy = 1.03
            }
            FeedingMood.EATEN -> {
                val hop = RigMotion.hops(since, at = 0.05, height = 14 * unit)
                p.dy = -hop.lift
                p.squash = hop.squash
                p.limbs["leg_far"] = 12 * hop.air
                p.limbs["leg_near"] = -12 * hop.air
                p.breathe(since, 1.9, 0.012)
            }
            FeedingMood.EMPTIED -> {
                val up = ramp(since, 0.0, 0.22) * (1 - ramp(since, 0.45, 0.65))
                p.bodyDy = -1.8 * up * unit
                p.sy = 1 + 0.03 * up
            }
            FeedingMood.PUZZLED -> {
                // 갸웃: 발밑 축으로 고개를 젖힌다.
                p.rot += 13 * ramp(since, 0.0, 0.28)
            }
            FeedingMood.PATTING -> {
                // 쿵쿵: 오른발을 들었다가 가장자리를 쿵. 디딜 때 몸이 눌린다.
                var lift = 0.0
                var squash = 0.0
                for (a in PAT_TIMES) {
                    lift += ramp(since, a - 0.24, a - 0.05) * (1 - ramp(since, a - 0.02, a + 0.02))
                    squash += RigMotion.bump(since, a, 0.12)
                }
                p.rot += 13 * (1 - ramp(since, 0.0, 0.18))
                p.limbs["leg_near"] = -24 * lift
                p.bodyDy = -1.2 * lift * unit
                p.squash = 0.875 * squash
            }
            FeedingMood.SAVORING -> savor(p, since, hop = 8 * unit, sway = 5.0, period = 1.9)
        }
        return p.done()
    }
}

/** 사진 칸 높이 비율·바닥 띄움(iOS CupView `heightRatio`·`liftRatio`). */
private const val HEIGHT_RATIO = 0.84
private const val LIFT_RATIO = 0.04

/**
 * 먹이기 장면 캐릭터 한 명(iOS `FeedingCharacter`). 화면 전체에 깔아 컵 사진 틀(높이 84%, 바닥 4% 띄움)과 같은 좌표를 쓴다.
 * 말풍선은 컵 쪽(로슈 = 머리 오른쪽, 카인 = 머리 왼쪽)에 붙인다.
 * @param shakeX 컵과 같이 떨리는 가로 이동(px).
 * @param onTarget 방울을 끌어다 놓을 몸 둘레(화면 px).
 */
@Composable
internal fun FeedingCharacter(
    companions: IdleCompanions,
    side: CupSide,
    mood: FeedingMood,
    bubble: String,
    reduceMotion: Boolean,
    shakeX: () -> Float,
    onTarget: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toDouble()
        val height = constraints.maxHeight.toDouble()
        val slotHeight = height * HEIGHT_RATIO
        val pose = if (side == CupSide.SUGAR) "watch" else "walk"
        val sprite = remember(companions, side, width, height) {
            IdleSprite.of(companions.library, side, pose, step = 100, width = width, height = slotHeight)
        } ?: return@BoxWithConstraints
        val cast = side.idleCast()
        val photo = IdlePhoto.slot(width, slotHeight)
        val slotTop = height * (1 - HEIGHT_RATIO - LIFT_RATIO)
        val anchor = photo.point(if (side == CupSide.SUGAR) 0.25 else 0.746, cast.bottom - 0.005)
        val base = Point(anchor.x, anchor.y + slotTop)
        val bodyWidth = sprite.art.bbox.width * sprite.scale
        val bodyHeight = sprite.art.bbox.height * sprite.scale
        val unit = slotHeight / IdlePhoto.REFERENCE_HEIGHT_PT
        val currentTarget by rememberUpdatedState(onTarget)

        LaunchedEffect(sprite) { companions.pieces.load(sprite) }
        LaunchedEffect(base, bodyWidth, bodyHeight) {
            currentTarget(Rect((base.x - bodyWidth / 2).toFloat(), (base.y - bodyHeight).toFloat(), (base.x + bodyWidth / 2).toFloat(), base.y.toFloat()))
        }

        val start = remember { System.nanoTime() }
        val moodSince = remember(mood) { System.nanoTime() }
        var clock by remember { mutableLongStateOf(System.nanoTime()) }
        LaunchedEffect(reduceMotion) {
            if (reduceMotion) return@LaunchedEffect
            while (true) withFrameNanos { clock = it }
        }
        val density = LocalDensity.current.density
        val painter = remember(density) { IdlePainter({ companions.pieces[it] }, null, density) }

        Canvas(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            val now = clock
            val t = if (reduceMotion) 0.0 else (now - start) / 1e9
            val since = if (reduceMotion) 10.0 else max(0.0, (now - moodSince) / 1e9)
            val rig = FeedingMotion.pose(side, mood, t, since, unit)
            val idleBlink = if (reduceMotion) 0.0 else IdleMotion.blink(t, if (side == CupSide.SUGAR) 11L else 12L)
            val blink = max(idleBlink, rig.eyesClosed)
            val shaken = rig.frame.copy(dx = rig.frame.dx + shakeX())
            drawIntoCanvas { painter.drawRig(it.nativeCanvas, sprite, base, shaken, rig.squash, blink) }
        }

        // 말풍선: 컵 쪽 가장자리를 (머리 옆 22pt, 머리 위 2pt)에 붙이고 세로 가운데를 맞춘다.
        val isLeft = side == CupSide.SUGAR
        val bubbleX = base.x + (if (isLeft) 22 else -22) * density
        val bubbleY = base.y - bodyHeight - 2 * density
        NightBubble(
            bubble,
            Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val x = if (isLeft) bubbleX else bubbleX - placeable.width
                    placeable.place((x + shakeX()).roundToInt(), (bubbleY - placeable.height / 2).roundToInt())
                }
            },
        )
    }
}

/** 밤 장면 말풍선(iOS `NightBubble`). 옅은 흰 바탕·흰 윤곽의 한 줄. */
@Composable
internal fun NightBubble(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = 28.dp)
            .background(Color.White.copy(alpha = 0.14f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppFont.style(12.sp, FontWeight.SemiBold, 0.3.sp, Color.White), maxLines = 1, softWrap = false)
    }
}
