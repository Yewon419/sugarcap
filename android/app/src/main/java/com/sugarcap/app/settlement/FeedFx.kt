package com.sugarcap.app.settlement

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.today.CupSide
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 모션그래픽 공용 곡선(iOS Motion.swift `Ease`). HTML 프로토타입(GSAP 3)과 같은 식이라 프로토타입 시각·곡선 이름을 옮겨 적으면
 * 같은 움직임이 나온다. GSAP 이름 대응: power2 = 3차, power3 = 4차, power4 = 5차.
 */
internal object Ease {
    fun linear(x: Double): Double = x

    fun power2In(x: Double): Double = x * x * x

    fun power2Out(x: Double): Double = 1 - (1 - x).pow(3)

    fun power3In(x: Double): Double = x.pow(4)

    fun power3Out(x: Double): Double = 1 - (1 - x).pow(4)

    fun power4Out(x: Double): Double = 1 - (1 - x).pow(5)

    fun power2InOut(x: Double): Double = if (x < 0.5) 4 * x * x * x else 1 - (-2 * x + 2).pow(3) / 2

    fun expoInOut(x: Double): Double = when {
        x <= 0 -> 0.0
        x >= 1 -> 1.0
        x < 0.5 -> 2.0.pow(20 * x - 10) / 2
        else -> (2 - 2.0.pow(-20 * x + 10)) / 2
    }

    /** GSAP `back.out(s)`. */
    fun backOut(x: Double, overshoot: Double = 1.70158): Double {
        val p = x - 1
        return 1 + (overshoot + 1) * p * p * p + overshoot * p * p
    }
}

internal object Motion {
    fun clamp01(v: Double): Double = min(1.0, max(0.0, v))

    fun lerp(a: Double, b: Double, k: Double): Double = a + (b - a) * k

    /** 시각 t가 [a, b] 구간에서 얼마나 왔는지 0~1, 곡선을 입혀서. 구간 전이면 0, 뒤면 1. */
    fun seg(t: Double, a: Double, b: Double, ease: (Double) -> Double = Ease::linear): Double {
        if (b <= a) return if (t >= b) 1.0 else 0.0
        return ease(clamp01((t - a) / (b - a)))
    }

    fun decay(t: Double, at: Double, rate: Double): Double = if (t < at) 0.0 else exp(-(t - at) * rate)
}

/** 먹이기 전환 모션그래픽(iOS FeedingFx.swift, 2026-09-26 HTML 프로토타입 `FEED_FX`). 단색 면·또렷한 선만 쓴다. */
sealed interface FeedFx {
    val duration: Double

    /** 화면이 다 덮여 밑 화면을 바꿔도 되는 시각. */
    val swapAt: Double

    /** 마감 진입: 밝은 덮개가 지평선처럼 차오르고 달·별이 뜬 뒤 걷히며 밤 장면이 드러난다. */
    data class Dusk(val title: String) : FeedFx {
        override val duration = 1.8
        override val swapAt = 1.1
    }

    /** 로슈 → 카인: 오른쪽 아래에서 원이 번진 뒤 카인 자리로 오므라든다. */
    data object Turn : FeedFx {
        override val duration = 1.05
        override val swapAt = 0.45
    }

    /** 마무리: 덮개가 내려오고 두 방울이 합쳐져 링과 별로 흩어진다. */
    data object Night : FeedFx {
        override val duration = 2.2
        override val swapAt = 1.35
    }
}

/** 덮개 면 색 = 오늘 화면·요약과 같은 밝은 벽(iOS `Color.wall`). */
private val SKY = AppColors.wall

/** 흰 덮개 위 달·별·링(iOS `Color.nightKicker`). */
internal val NIGHT_MARK = Color(0xFFD4D4D8)

private val STARS = listOf(46f to 150f, 330f to 118f, 262f to 226f, 104f to 292f, 356f to 318f, 30f to 404f, 190f to 96f, 300f to 430f)

/**
 * 전환 한 장면을 시각 [t]에 그린다. 프로토타입 폰(402×874) 비율 좌표를 실제 화면에 맞춘다.
 * 도는 동안 밑 화면을 누르지 못하게 터치를 받아 버린다. 보이스오버·TalkBack에는 숨긴다.
 * @param drops 마무리 전환에 합쳐질 방울(먹인 면 순서).
 */
@Composable
internal fun FeedFxOverlay(fx: FeedFx, t: Double, date: String, drops: List<Pair<CupSide, ImageBitmap?>>) {
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
            .clearAndSetSemantics {},
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sx = size.width / 402f
            val sy = size.height / 874f
            when (fx) {
                is FeedFx.Dusk -> dusk(t, sx, sy)
                FeedFx.Turn -> turn(t, sy)
                FeedFx.Night -> night(t, drops)
            }
        }
        if (fx is FeedFx.Dusk) DuskType(fx.title, t, date)
    }
}

private fun DrawScope.dusk(t: Double, sx: Float, sy: Float) {
    val pt = density
    val rise = Motion.seg(t, 0.0, 0.35, Ease::power3Out)
    val leave = Motion.seg(t, 1.25, 1.8, Ease::power3In)
    val skyHeight = size.height + 140 * pt
    val skyY = ((1 - rise) * skyHeight - leave * skyHeight).toFloat()
    val moonK = Motion.seg(t, 0.15, 1.0, Ease::power3Out)

    // 위아래가 둥근 덮개 한 장(지평선처럼 차오르고 그대로 걷힌다).
    drawRoundRect(SKY, Offset(-60 * pt, -70 * pt + skyY), Size(size.width + 120 * pt, skyHeight), CornerRadius(70 * pt))

    val moon = 64 * sx * pt
    val moonScale = Motion.lerp(0.6, 1.0, moonK).toFloat()
    val moonX = 290 * sx * pt + moon / 2
    val moonY = 190 * sy * pt + (Motion.lerp(300.0, 0.0, moonK) * sy * pt).toFloat() + moon / 2 + skyY
    drawCircle(NIGHT_MARK, moon / 2 * moonScale, Offset(moonX, moonY))

    STARS.forEachIndexed { index, (x, y) ->
        val start = 0.45 + index * 0.05
        val k = Motion.seg(t, start, start + 0.3) { Ease.backOut(it, overshoot = 3.0) }
        if (k > 0) drawCircle(NIGHT_MARK, 3 * pt * k.toFloat(), Offset(x * sx * pt + 3 * pt, y * sy * pt + 3 * pt + skyY))
    }
}

/** 날짜와 줄 단위로 올라오는 큰 제목(iOS `MaskLine`). 큰 글자 설정을 따르지 않는다. */
@Composable
private fun DuskType(title: String, t: Double, date: String) {
    val density = LocalDensity.current
    val rise = Motion.seg(t, 0.0, 0.35, Ease::power3Out)
    val leave = Motion.seg(t, 1.25, 1.8, Ease::power3In)
    val typeOut = Motion.seg(t, 1.15, 1.45, Ease::power3In)
    val small = Motion.seg(t, 0.4, 0.75, Ease::power2Out)
    val reveal = Motion.seg(t, 0.45, 1.0, Ease::power4Out)
    val line = 64.dp
    val dateSize = remember(density) { with(density) { 15.dp.toSp() } }
    val titleSize = remember(density) { with(density) { 56.dp.toSp() } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heightPx = constraints.maxHeight.toFloat()
        val skyHeight = heightPx + with(density) { 140.dp.toPx() }
        val skyY = (1 - rise) * skyHeight - leave * skyHeight
        val y = heightPx * 480f / 874f - with(density) { 40.dp.toPx() } * typeOut + skyY
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .offset { IntOffset(with(density) { 24.dp.roundToPx() }, y.roundToInt()) }
                .width(maxWidth - 48.dp)
                .graphicsLayer { alpha = (1 - typeOut).toFloat() },
        ) {
            Text(
                date,
                Modifier.graphicsLayer {
                    alpha = small.toFloat()
                    translationY = 8.dp.toPx() * (1 - small).toFloat()
                },
                style = AppFont.style(dateSize, FontWeight.SemiBold, color = AppColors.ink.copy(alpha = 0.55f)),
            )
            Box(Modifier.height(line).clipToBounds()) {
                Text(
                    title,
                    Modifier.graphicsLayer { translationY = line.toPx() * 1.08f * (1 - reveal).toFloat() },
                    style = AppFont.style(titleSize, FontWeight.ExtraBold, (-0.02).em, AppColors.ink).copy(lineHeight = titleSize * 1.14f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private fun DrawScope.turn(t: Double, sy: Float) {
    val grow = Motion.seg(t, 0.0, 0.4, Ease::power3Out)
    val shrink = Motion.seg(t, 0.55, 1.05, Ease::expoInOut)
    val radius = (1000 * sy * density * grow * (1 - shrink)).toFloat()
    val center = Offset(size.width / 2, (Motion.lerp(802.0, 662.0, shrink) * sy * density).toFloat())
    if (radius > 0) drawCircle(SKY, radius, center)
}

private fun DrawScope.night(t: Double, drops: List<Pair<CupSide, ImageBitmap?>>) {
    val pt = density
    val skyHeight = size.height + 140 * pt
    val down = Motion.seg(t, 0.0, 0.35, Ease::power3Out)
    val fade = Motion.seg(t, 1.45, 1.95, Ease::power2InOut)
    val center = Offset(size.width / 2, size.height / 2)
    val merge = Motion.seg(t, 0.98, 1.26, Ease::power3In)
    val vanish = Motion.seg(t, 1.22, 1.34, Ease::power2In)
    val ring = Motion.seg(t, 1.22, 1.92, Ease::power2Out)
    val burst = Motion.seg(t, 1.24, 1.94, Ease::power3Out)
    val starsOut = Motion.seg(t, 1.6, 2.2, Ease::power2In)

    // 아래 두 모서리만 둥근 덮개가 위에서 내려온다.
    val top = (-skyHeight * (1 - down) - 70 * pt * down).toFloat()
    val sky = Path().apply {
        addRoundRect(
            RoundRect(
                left = -60 * pt, top = top, right = size.width + 60 * pt, bottom = top + skyHeight,
                bottomLeftCornerRadius = CornerRadius(70 * pt), bottomRightCornerRadius = CornerRadius(70 * pt),
            ),
        )
    }
    drawPath(sky, SKY, alpha = (1 - fade).toFloat())

    for ((side, image) in drops) {
        if (image == null) continue
        val sign = if (side == CupSide.SUGAR) -1.0 else 1.0
        val start = if (side == CupSide.SUGAR) 0.35 else 0.42
        val enter = Motion.seg(t, start, start + 0.55, Ease::power3Out)
        if (enter <= 0) continue
        val spread = Motion.lerp(Motion.lerp(150.0, 46.0, enter), 0.0, merge) * pt
        val x = center.x + sign * spread
        val y = center.y + Motion.lerp(300.0, 0.0, enter) * pt
        val dropSize = 76 * pt * (Motion.lerp(0.4, 1.0, enter) * (1 - vanish)).toFloat()
        if (dropSize <= 0) continue
        drawImage(
            image,
            dstOffset = IntOffset((x - dropSize / 2).roundToInt(), (y - dropSize / 2).roundToInt()),
            dstSize = IntSize(dropSize.roundToInt(), dropSize.roundToInt()),
            alpha = enter.toFloat(),
        )
    }

    if (t >= 1.22) {
        val stroke = 3 * pt
        drawCircle(
            NIGHT_MARK,
            (30 * pt * (1 + 6 * ring)).toFloat() - stroke / 2,
            center,
            alpha = (1 - ring).toFloat(),
            style = Stroke(stroke),
        )
    }
    if (t >= 1.24) {
        for (index in 0 until 14) {
            val angle = index / 14.0 * Math.PI * 2 + 0.3
            val distance = (120 + (index % 4) * 45) * pt
            val x = center.x + cos(angle) * distance * burst
            val y = center.y + sin(angle) * distance * 1.3 * burst
            drawCircle(NIGHT_MARK, (3 * pt * burst).toFloat(), Offset(x.toFloat(), y.toFloat()), alpha = (1 - starsOut).toFloat())
        }
    }
}
