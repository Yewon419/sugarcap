package com.sugarcap.app.today

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.idle.IdleCompanions
import com.sugarcap.app.idle.IdleFrame
import com.sugarcap.app.idle.IdleMotion
import com.sugarcap.app.idle.IdlePainter
import com.sugarcap.app.idle.IdleSprite
import com.sugarcap.app.idle.Point
import com.sugarcap.app.settlement.AffinityMath
import com.sugarcap.app.settlement.Ease
import com.sugarcap.app.settlement.LevelUpCue
import com.sugarcap.app.settlement.Motion
import com.sugarcap.app.shared.L10n
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 단계 상승 무대 연출의 시간표(iOS LevelUpStage.swift `LevelUpTimeline`, SPEC §4.9 결정 4). `t` = 시작 뒤 초.
 * 화면이 어두워지고 → 위에서 연극 조명이 "딱" 떨어지고(깜빡 한 번) → 캐릭터가 폴짝 뛰며 팡파레 조각 두 발 →
 * 왼쪽에 세 줄 → 조명이 꺼지고 어둠이 걷힌다. 전부 `t`의 순수 함수다.
 */
object LevelUpTimeline {
    const val DIM_START = 0.4
    const val DIM_LENGTH = 0.3
    const val LIGHT_ON = DIM_START + 0.45
    const val JUMP = LIGHT_ON + 0.35
    const val BURST = JUMP + 0.3

    /** 오른쪽 발 쪽 두 번째 발. */
    const val SECOND_BURST = 0.12
    const val TEXT_IN = BURST + 0.15
    const val LIGHT_OFF = TEXT_IN + 2.0
    const val END = LIGHT_OFF + 0.35
    const val DIM = 0.66

    /** 점프 높이(캐릭터 키 대비). */
    const val JUMP_RATIO = 0.37

    /** 동작 줄이기: 움직임 없이 어둠·조명·글자만 0.3초에 켜졌다가 꺼진다. */
    const val CALM_HOLD = 2.6
    const val CALM_END = CALM_HOLD + 0.3

    fun duration(calm: Boolean): Double = if (calm) CALM_END else END

    /** 마지막 무대가 누르기를 기다리며 멈추는 시각. 세 줄이 다 보이고 조명이 아직 켜진 때. */
    fun holdAt(calm: Boolean): Double = if (calm) CALM_HOLD - 0.01 else LIGHT_OFF - 0.15

    /** 어둠의 진하기(0~1). */
    fun darkness(t: Double, calm: Boolean): Double {
        if (calm) return Motion.seg(t, 0.0, 0.3) * (1 - Motion.seg(t, CALM_HOLD, CALM_END))
        val fadeIn = Motion.seg(t, DIM_START, DIM_START + DIM_LENGTH, Ease::power2Out)
        val fadeOut = Motion.seg(t, LIGHT_OFF + 0.05, END)
        return fadeIn * (1 - fadeOut)
    }

    /** 조명 불투명도. 켜질 때 한 번 깜빡이고, 끝에 "딱" 꺼진다(서서히 밝아지지 않는다). */
    fun light(t: Double, calm: Boolean): Double {
        if (calm) return darkness(t, true)
        if (t < LIGHT_ON || t >= LIGHT_OFF) return 0.0
        if (t >= LIGHT_ON + 0.07 && t < LIGHT_ON + 0.13) return 0.25
        return 1.0
    }

    /** 글자: 불투명도, 위에서 내려오는 거리(pt). */
    data class TextState(val opacity: Double, val dy: Double)

    fun text(t: Double, calm: Boolean): TextState {
        if (calm) return TextState(darkness(t, true), 0.0)
        val k = Motion.seg(t, TEXT_IN, TEXT_IN + 0.35, Ease::power3Out)
        val gone = Motion.seg(t, LIGHT_OFF - 0.1, LIGHT_OFF + 0.1)
        return TextState(k * (1 - gone), -16 * (1 - k))
    }

    /** 뜬 정도(0~1, 키 × [JUMP_RATIO]), 리그 눌림(1 = 세로 8% 줄음). */
    data class Hop(val lift: Double, val squash: Double)

    /** 폴짝: 눌림 → 점프 → 착지 눌림 → 제자리. 회전 없음. */
    fun hop(t: Double): Hop {
        val u = t - JUMP
        if (u < 0) return Hop(0.0, 0.0)
        if (u < 0.1) return Hop(0.0, 1.25 * Motion.seg(u, 0.0, 0.1))
        if (u < 0.36) {
            val k = Motion.seg(u, 0.1, 0.36, Ease::power2Out)
            return Hop(k, Motion.lerp(1.25, -0.75, k))
        }
        if (u < 0.58) {
            val k = Motion.seg(u, 0.36, 0.58, Ease::power2In)
            return Hop(1 - k, Motion.lerp(-0.75, 0.0, k))
        }
        if (u < 0.66) return Hop(0.0, 1.5 * Motion.seg(u, 0.58, 0.66))
        val k = Motion.seg(u, 0.66, 0.84) { Ease.backOut(it, overshoot = 2.0) }
        return Hop(0.0, 1.5 * (1 - k))
    }

    /** 팡파레 조각 하나(번호로 정해져 매 프레임 같다). 속도·크기는 pt. */
    class Bit(index: Int) {
        val isLeft = index % 2 == 0
        val kind = index % 4
        val vx: Double
        val vy: Double
        val spin: Double
        val width: Double
        val height: Double

        init {
            val lean = if (isLeft) -0.35 else 0.35
            val angle = -PI / 2 + lean + (noise(index, 1) - 0.5) * 0.9
            val speed = 260 + noise(index, 2) * 170
            vx = cos(angle) * speed
            vy = sin(angle) * speed
            spin = (noise(index, 3) - 0.5) * 1100
            when (kind) {
                0 -> {
                    width = 6.0
                    height = 6.0
                }
                1 -> {
                    width = 3.0
                    height = 13.0
                }
                else -> {
                    width = (5 + index % 3).toDouble()
                    height = 8.0
                }
            }
        }
    }

    val BITS: List<Bit> = List(40) { Bit(it) }

    /** 조각 색: 그 면 상자 색 + 흰색. */
    fun fanfareColors(side: CupSide): List<Color> = when (side) {
        CupSide.SUGAR -> listOf(Color(0xFFF6E56A), Color(0xFF5DA9F0), Color.White, Color(0xFFF2A7B8), Color(0xFFF2CF3F))
        CupSide.CAFFEINE -> listOf(Color(0xFF8FCB96), Color(0xFFEDE8C9), Color.White, Color(0xFF5FA868), Color(0xFFF2CF3F))
    }

    /** 0 ..< 1 고정 난수(번호·채널마다 같은 값, iOS와 같은 splitmix). */
    internal fun noise(i: Int, channel: Int): Double {
        var x = (i * 6271 + channel * 92_821).toULong() + 0x9E3779B97F4A7C15uL
        x = (x xor (x shr 30)) * 0xBF58476D1CE4E5B9uL
        x = (x xor (x shr 27)) * 0x94D049BB133111EBuL
        x = x xor (x shr 31)
        return (x % 10_000uL).toDouble() / 10_000
    }
}

/** 진행 중인 단계 상승 무대(오늘 화면이 들고 있는다). [startedAt]은 `System.nanoTime`. */
data class LevelUpShow(val cue: LevelUpCue, val startedAt: Long, val holds: Boolean)

/**
 * 무대에 선 캐릭터의 자리·배율(iOS `LevelUpFigure`). 잔 앞 바닥 가운데에 정면 그림으로 선다. 좌표는 사진 칸 px.
 * 역광: 몸 전체를 어둡게 덮고 조명 쪽 가장자리 띠만 밝힌다. 빛 받은 쪽에 희미한 글로우를 더한다.
 */
class LevelUpFigure private constructor(val sprite: IdleSprite, private val lightFrom: Point) {
    val base: Point get() = sprite.base
    val height: Double get() = sprite.art.bbox.height * sprite.scale
    private val width: Double get() = sprite.art.bbox.width * sprite.scale

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cut = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(contact(0.8), contact(0.45), contact(0.0)),
            floatArrayOf(0f, 0.4f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private class Pose(val at: Point, val frame: IdleFrame, val squash: Double, val rise: Double, val light: Double, val ux: Double, val uy: Double)

    private fun pose(t: Double, calm: Boolean): Pose {
        val hop = if (calm) LevelUpTimeline.Hop(0.0, 0.0) else LevelUpTimeline.hop(t)
        val lift = hop.lift * height * LevelUpTimeline.JUMP_RATIO
        val k = sin(2 * PI * t / BREATHE_PERIOD)
        val frame = IdleFrame(sx = 1 - BREATHE_AMOUNT * 0.5 * k, sy = 1 + BREATHE_AMOUNT * k)
        // 빛 방향: 몸 가운데에서 조명 꼭짓점 쪽 단위 벡터.
        val cx = base.x
        val cy = base.y - lift - height * 0.55
        val vx = lightFrom.x - cx
        val vy = lightFrom.y - cy
        val length = max(1.0, sqrt(vx * vx + vy * vy))
        return Pose(Point(base.x, base.y - lift), frame, hop.squash, hop.lift, LevelUpTimeline.light(t, calm), vx / length, vy / length)
    }

    fun draw(canvas: android.graphics.Canvas, painter: IdlePainter, t: Double, blink: Double, calm: Boolean) {
        val p = pose(t, calm)
        drawShadow(canvas, p.rise)
        val figure = { painter.drawRig(canvas, sprite, p.at, p.frame, p.squash, blink) }
        if (p.light <= 0) {
            figure()
            return
        }
        val reach = (height * 2).toFloat()
        val cx = p.at.x.toFloat()
        val cy = (p.at.y - height * 0.55).toFloat()
        // 몸 전체가 암부.
        canvas.saveLayer(null, null)
        figure()
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        fill.color = argb(SHADE_OPACITY * p.light, 38, 32, 58)
        canvas.drawRect(cx - reach, cy - reach, cx + reach, cy + reach, fill)
        canvas.restore()
        // 조명 쪽 가장자리 띠만 명부: 실루엣에서 조명 반대쪽으로 민 실루엣을 뺀다. 경계는 또렷하게.
        canvas.saveLayer(null, null)
        figure()
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        fill.color = argb(RIM_OPACITY * p.light, 255, 248, 226)
        canvas.drawRect(cx - reach, cy - reach, cx + reach, cy + reach, fill)
        canvas.saveLayer(null, cut)
        canvas.translate((-p.ux * height * RIM_WIDTH).toFloat(), (-p.uy * height * RIM_WIDTH).toFloat())
        figure()
        canvas.restore()
        canvas.restore()
        fill.xfermode = null
    }

    /** 글로우 실루엣(조명 색, 빛 쪽으로 조금 민다). 흐림·더하기·투명도는 이걸 담은 층이 준다. */
    fun drawGlow(canvas: android.graphics.Canvas, painter: IdlePainter, t: Double, blink: Double, calm: Boolean) {
        val p = pose(t, calm)
        if (p.light <= 0) return
        val reach = (height * 2).toFloat()
        canvas.save()
        canvas.translate((p.ux * height * GLOW_SHIFT).toFloat(), (p.uy * height * GLOW_SHIFT).toFloat())
        canvas.saveLayer(null, null)
        painter.drawRig(canvas, sprite, p.at, p.frame, p.squash, blink)
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        fill.color = argb(1.0, 255, 248, 226)
        val cx = base.x.toFloat()
        val cy = base.y.toFloat()
        canvas.drawRect(cx - reach, cy - reach * 1.5f, cx + reach, cy + reach * 0.5f, fill)
        fill.xfermode = null
        canvas.restore()
        canvas.restore()
    }

    fun glowOpacity(t: Double, calm: Boolean): Float = (GLOW_OPACITY * LevelUpTimeline.light(t, calm)).toFloat()

    val glowBlur: Float get() = (height * GLOW_BLUR).toFloat()

    /** 접지 그늘. 뛰면 작고 옅어진다. [rise] = 뜬 정도 0~1. */
    private fun drawShadow(canvas: android.graphics.Canvas, rise: Double) {
        val strength = 1 - 0.45 * min(1.0, max(0.0, rise))
        canvas.save()
        canvas.translate(base.x.toFloat(), base.y.toFloat())
        canvas.scale((width * 0.7 * strength / 2).toFloat(), (width * 0.09 * strength / 2).toFloat())
        shadow.alpha = (strength * 255).toInt().coerceIn(0, 255)
        canvas.drawOval(-1f, -1f, 1f, 1f, shadow)
        canvas.restore()
    }

    companion object {
        /**
         * @param width·height 사진 칸 크기(px). @param density dp당 px.
         * 조명 꼭짓점(오버레이: 화면 오른쪽 위 밖)을 사진 칸 좌표로 어림한다. 칸 위쪽이 화면보다 아래라 그만큼 더 위.
         */
        fun of(companions: IdleCompanions, side: CupSide, width: Double, height: Double, density: Float): LevelUpFigure? {
            val sprite = IdleSprite.standing(companions.library, side, width, height) ?: return null
            return LevelUpFigure(sprite, Point(width + 30 * density, -40 * density - height * 0.14))
        }

        private const val BREATHE_PERIOD = 3.4
        private const val BREATHE_AMOUNT = 0.012
        private const val SHADE_OPACITY = 0.5
        private const val RIM_OPACITY = 0.9

        /** 역광 테두리 두께(캐릭터 키 대비). */
        private const val RIM_WIDTH = 0.1
        private const val GLOW_OPACITY = 0.55
        private const val GLOW_BLUR = 0.07
        private const val GLOW_SHIFT = 0.035

        private fun contact(alpha: Double): Int = argb(alpha, 70, 56, 60)

        private fun argb(alpha: Double, r: Int, g: Int, b: Int): Int =
            android.graphics.Color.argb((alpha * 255).toInt().coerceIn(0, 255), r, g, b)
    }
}

/** 무대 시각(초). 프레임마다 흐르고 [hold]에서 멈춘다. */
@Composable
private fun stageTime(show: LevelUpShow, hold: Double): Double {
    val time by produceState((System.nanoTime() - show.startedAt) / 1e9, show) {
        while (value < hold) withFrameNanos { value = min((it - show.startedAt) / 1e9, hold) }
    }
    return time
}

/**
 * 무대에 선 캐릭터([CupPage] 사진 칸 안). 연출 동안 대기 자세 대신 이게 캐릭터다. 어둠·조명·글자는 [LevelUpStageOverlay].
 * 글로우는 흐림이 되는 API 31부터만 더한다(흐림 없이 더하면 또렷한 겹그림이 된다).
 */
@Composable
fun LevelUpStageLayer(show: LevelUpShow, companions: IdleCompanions, reduceMotion: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val width = constraints.maxWidth.toDouble()
        val height = constraints.maxHeight.toDouble()
        val density = LocalDensity.current.density
        val figure = remember(companions, show.cue.side, width, height, density) {
            LevelUpFigure.of(companions, show.cue.side, width, height, density)
        } ?: return@BoxWithConstraints
        LaunchedEffect(figure) { companions.pieces.load(figure.sprite) }
        val seed = remember(show.cue.id) { Random.nextLong() }
        val painter = remember(density) { IdlePainter({ companions.pieces[it] }, null, density) }
        val t = stageTime(show, Double.POSITIVE_INFINITY)
        val blink = IdleMotion.blink(t, seed)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Canvas(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = figure.glowOpacity(t, reduceMotion)
                    renderEffect = BlurEffect(figure.glowBlur, figure.glowBlur, TileMode.Decal)
                    blendMode = BlendMode.Plus
                },
            ) {
                drawIntoCanvas { figure.drawGlow(it.nativeCanvas, painter, t, blink, reduceMotion) }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            drawIntoCanvas { figure.draw(it.nativeCanvas, painter, t, blink, reduceMotion) }
        }
    }
}

/**
 * 어둠(조명 모양 구멍) + 조명 + 팡파레 + 세 줄(iOS `LevelUpStageOverlay`). 화면 전체를 덮는다. 건너뛸 수 없다:
 * 마지막 무대만 세 줄이 다 뜬 뒤(`holdAt`) 멈춰 서고, 그때부터 아무 데나 누르면 닫힌다. 캐릭터는 어둠 아래 사진 칸에 있다.
 *
 * @param foot 무대 캐릭터 발끝(이 화면 px). @param figureHeight 캐릭터 키(px).
 */
@Composable
fun LevelUpStageOverlay(show: LevelUpShow, foot: Offset, figureHeight: Float, reduceMotion: Boolean, onFinish: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val hold = if (show.holds) LevelUpTimeline.holdAt(reduceMotion) else Double.POSITIVE_INFINITY
    val t = stageTime(show, hold)
    val isClosable = show.holds && t >= hold
    val currentFinish by rememberUpdatedState(onFinish)
    val line = levelUpLine(show.cue)
    val colors = remember(show.cue.side) { LevelUpTimeline.fanfareColors(show.cue.side) }

    // 팡파레가 터질 때 성공 햅틱 한 번.
    LaunchedEffect(show) {
        if (reduceMotion) return@LaunchedEffect
        val wait = LevelUpTimeline.BURST - (System.nanoTime() - show.startedAt) / 1e9
        if (wait > 0) delay((wait * 1000).toLong())
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(show) { detectTapGestures { if (show.holds && (System.nanoTime() - show.startedAt) / 1e9 >= hold) currentFinish() } }
            .clearAndSetSemantics {
                contentDescription = line.replace("\n", " ")
                role = Role.Button
                stateDescription = if (isClosable) L10n.text(R.string.level_up_can_close) else L10n.text(R.string.level_up_playing)
                onClick(label = if (isClosable) L10n.text(R.string.common_close) else null) {
                    if (isClosable) currentFinish()
                    true
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val h = figureHeight
            val pool = Rect(foot.x - h * 0.95f, foot.y - h * 0.2f, foot.x + h * 0.95f, foot.y + h * 0.2f)
            val poolPath = Path().apply { addOval(pool) }
            // 화면 오른쪽 위 밖(꼭짓점)에서 발밑 타원까지 비스듬히. 왼쪽 글자와 겹치지 않는다.
            val apexX = size.width + 30 * density
            val apexY = -40 * density
            val cone = Path().apply {
                moveTo(apexX - 14 * density, apexY)
                lineTo(apexX + 14 * density, apexY)
                lineTo(pool.right, foot.y)
                lineTo(pool.left, foot.y)
                close()
            }
            val dark = LevelUpTimeline.darkness(t, reduceMotion)
            if (dark > 0) {
                val all = Path().apply { addRect(Rect(Offset.Zero, size)) }
                val shade = Path.combine(PathOperation.Difference, Path.combine(PathOperation.Difference, all, cone), poolPath)
                drawPath(shade, Color.Black.copy(alpha = (LevelUpTimeline.DIM * dark).toFloat()))
            }
            val light = LevelUpTimeline.light(t, reduceMotion)
            if (light > 0) {
                drawPath(cone, BEAM.copy(alpha = (0.16 * light).toFloat()))
                drawPath(poolPath, BEAM.copy(alpha = (0.30 * light).toFloat()))
            }
            if (!reduceMotion) drawFanfare(t, foot, h.toDouble(), density, colors)
        }
        val text = LevelUpTimeline.text(t, reduceMotion)
        Column(
            Modifier
                .padding(start = 24.dp, top = 196.dp)
                .offset(y = text.dy.dp)
                .width(250.dp)
                .graphicsLayer { alpha = text.opacity.toFloat() },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.stage_suffix), style = AppFont.style(11.sp, FontWeight.SemiBold, 1.3.sp, Color.White.copy(alpha = 0.7f)))
            Text(line, style = AppFont.style(28.sp, FontWeight.Bold, (-0.5).sp, Color.White).copy(lineHeight = 40.sp))
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFanfare(t: Double, foot: Offset, height: Double, density: Float, colors: List<Color>) {
    if (colors.isEmpty()) return
    for ((i, bit) in LevelUpTimeline.BITS.withIndex()) {
        val since = t - LevelUpTimeline.BURST - if (bit.isLeft) 0.0 else LevelUpTimeline.SECOND_BURST
        if (since <= 0 || since >= 1.5) continue
        val side = if (bit.isLeft) -1 else 1
        val ox = foot.x + side * height * 0.75
        val oy = foot.y - 6.0 * density
        val drag = 1 - 0.25 * since
        val x = ox + bit.vx * density * since * drag
        val y = oy + bit.vy * density * since + 0.5 * 560 * density * since * since
        val alpha = if (since < 1.15) 1f else max(0.0, 1 - (since - 1.15) / 0.35).toFloat()
        val w = (bit.width * density).toFloat()
        val h = (bit.height * density).toFloat()
        val color = colors[i % colors.size]
        translate(x.toFloat(), y.toFloat()) {
            rotate((bit.spin * since).toFloat(), pivot = Offset.Zero) {
                if (bit.kind == 0) {
                    drawOval(color, Offset(-w / 2, -h / 2), Size(w, h), alpha)
                } else {
                    drawRoundRect(color, Offset(-w / 2, -h / 2), Size(w, h), CornerRadius(density, density), alpha = alpha)
                }
            }
        }
    }
}

/** "로슈와\n처음 만난 사이가\n됐어요!" */
fun levelUpLine(cue: LevelUpCue): String =
    L10n.text(R.string.level_up_line, cue.side.characterNameWithGwa, AffinityMath.stageName(cue.level))

/** 조명 색. */
private val BEAM = Color(0xFFFFF8E2)
