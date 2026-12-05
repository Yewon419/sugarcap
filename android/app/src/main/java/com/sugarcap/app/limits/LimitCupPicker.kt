package com.sugarcap.app.limits

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.Amount
import com.sugarcap.app.today.CupSide
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** 당 하루 기준 프리셋(§3·§9.1). 사용자가 고를 수 있는 값은 이 셋뿐이다. */
object SugarPreset {
    val values: List<Double> = listOf(25.0, 50.0, 100.0)
}

data class LimitChip(val value: Double, val note: String?)

object LimitScale {
    fun max(side: CupSide): Double = if (side == CupSide.SUGAR) 100.0 else 600.0

    fun min(side: CupSide): Double = if (side == CupSide.SUGAR) 25.0 else 100.0

    /** 권고 기관 칩은 나라마다 자리가 다르다(한국·미국 400, 대만 300). */
    fun chips(side: CupSide, country: MenuCountry): List<LimitChip> {
        if (side == CupSide.SUGAR) {
            return listOf(
                LimitChip(25.0, L10n.text(R.string.limit_reduce_more)),
                LimitChip(50.0, L10n.text(R.string.limit_who)),
                LimitChip(100.0, L10n.text(R.string.limit_generous)),
            )
        }
        val advice = country.caffeineAdviceMg
        return listOf(
            LimitChip(200.0, L10n.text(R.string.limit_light)),
            LimitChip(300.0, if (advice == 300.0) country.caffeineAdviceNote else null),
            LimitChip(400.0, if (advice == 400.0) country.caffeineAdviceNote else null),
            LimitChip(600.0, L10n.text(R.string.limit_max)),
        )
    }

    /** 끌어서 정한 값. 당은 프리셋 셋 중 가까운 것에 붙고(§4.4), 카페인은 25 단위로 100~600. */
    fun snap(side: CupSide, raw: Double): Double = when (side) {
        CupSide.SUGAR -> SugarPreset.values.minBy { abs(it - raw) }
        CupSide.CAFFEINE -> ((raw / 25).roundToInt() * 25.0).coerceIn(100.0, 600.0)
    }

    /** 손가락 높이(컵 높이 대비 0 = 위, 1 = 아래)를 값으로. 컵 안쪽은 400 격자에서 20~386. */
    fun value(side: CupSide, fingerY: Double): Double {
        val ratio = ((386.0 / 400 - fingerY) / ((386.0 - 20) / 400)).coerceIn(0.0, 1.0)
        return snap(side, maxOf(min(side), ratio * max(side)))
    }

    /** TalkBack 조절: 칩 값 사이를 한 칸씩 오간다. 끌어서 칩 사이 값이면 가장 가까운 칩에서 출발한다. */
    fun stepped(side: CupSide, country: MenuCountry, value: Double, up: Boolean): Double {
        val values = chips(side, country).map { it.value }
        val nearest = values.indices.minBy { abs(values[it] - value) }
        return values[(nearest + if (up) 1 else -1).coerceIn(0, values.lastIndex)]
    }
}

/**
 * 하루 기준 컵(iOS Limits/LimitCupPicker.swift). 컵 선 안의 액체가 고른 양만큼 차고, 위아래로 끌거나 칩을 눌러 정한다.
 * 하루 기준 화면이 쓰고, 온보딩 하루 기준 단계도 같이 쓴다.
 */
@Composable
fun LimitCupPicker(side: CupSide, value: Double, country: MenuCountry, onValue: (Double) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val maxValue = LimitScale.max(side)
    val currentValue by rememberUpdatedState(value)
    val currentOnValue by rememberUpdatedState(onValue)
    var isDragging by remember { mutableStateOf(false) }
    val level = remember(side) { Animatable((value / maxValue).toFloat()) }
    var time by remember { mutableFloatStateOf(0f) }
    val scale by animateFloatAsState(if (isDragging) 1.02f else 1f, tween(120), label = "cupScale")

    var lastValue by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (value != lastValue) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        lastValue = value
        val target = (value / maxValue).toFloat()
        if (reduceMotion) level.snapTo(target) else level.animateTo(target, spring(dampingRatio = 0.62f, stiffness = LEVEL_STIFFNESS))
    }
    if (!reduceMotion) {
        LaunchedEffect(Unit) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { time = (it - start) / 1e9f }
        }
    }

    fun pick(y: Float, height: Int) {
        val next = LimitScale.value(side, (y / height).toDouble())
        if (next != currentValue) currentOnValue(next)
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Box(
                Modifier
                    .size(230.dp, 307.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .pointerInput(side) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            isDragging = true
                            pick(down.position.y, size.height)
                            drag(down.id) { change ->
                                pick(change.position.y, size.height)
                                change.consume()
                            }
                            isDragging = false
                        }
                    }
                    .clearAndSetSemantics {
                        contentDescription = L10n.text(R.string.limit_side_daily, side.label)
                        stateDescription = "${Amount.number(value)} ${side.unit}"
                        progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), LimitScale.min(side).toFloat()..maxValue.toFloat())
                        setProgress { target ->
                            onValue(LimitScale.stepped(side, country, value, up = target > value))
                            true
                        }
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val sx = size.width / 300
                    val sy = size.height / 400
                    val agitation = if (isDragging) 1f else 0f
                    val baseY = (386 - 366 * level.value) * sy
                    val amp = (5 + 10 * agitation) * sy
                    val wave = Path().apply {
                        moveTo(0f, size.height)
                        lineTo(0f, baseY)
                        var x = 0f
                        while (x <= 300f) {
                            lineTo(x * sx, baseY + amp * sin(x * 0.035f + time * 3.2f) + amp * 0.4f * sin(x * 0.08f - time * 4.1f))
                            x += 10f
                        }
                        lineTo(size.width, size.height)
                        close()
                    }
                    val colors = if (side == CupSide.SUGAR) SUGAR_LIQUID else CAFFEINE_LIQUID
                    clipPath(innerPath(sx, sy)) {
                        drawPath(wave, Brush.verticalGradient(colors, 0f, size.height))
                    }
                    drawPath(
                        outlinePath(sx, sy),
                        AppColors.ink,
                        style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                Column(
                    Modifier.align(Alignment.TopCenter).padding(top = 64.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 속이 빈 외곽선 숫자(iOS OutlineText). 액체가 글자 안으로 비친다.
                    Text(
                        Amount.number(value),
                        style = TextStyle(
                            fontFamily = AppFont.numeral,
                            fontSize = fixedSp(70.dp),
                            color = AppColors.ink,
                            drawStyle = Stroke(with(LocalDensity.current) { 1.25.dp.toPx() }, join = StrokeJoin.Round),
                        ),
                    )
                    Text(
                        side.unit,
                        style = AppFont.style(fixedSp(15.dp), FontWeight.SemiBold, fixedSp(5.dp), AppColors.ink),
                    )
                }
            }
            Text(
                stringResource(R.string.limit_drag_hint),
                Modifier.align(Alignment.BottomCenter).offset(y = 30.dp),
                style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel),
            )
        }
        ChipRow(side, value, country, onValue, Modifier.padding(horizontal = 20.dp).padding(top = 36.dp))
    }
}

@Composable
private fun ChipRow(side: CupSide, value: Double, country: MenuCountry, onValue: (Double) -> Unit, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (chip in LimitScale.chips(side, country)) {
            val isOn = chip.value == value
            val shape = RoundedCornerShape(20.dp)
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 64.dp)
                    .pressScale({ onValue(chip.value) })
                    .then(
                        if (isOn) {
                            Modifier.background(AppColors.ink, shape)
                        } else {
                            Modifier.background(Color.White.copy(alpha = 0.72f), shape).border(1.5.dp, AppColors.ink.copy(alpha = 0.12f), shape)
                        },
                    )
                    .semantics { selected = isOn }
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                val ink = if (isOn) Color.White else AppColors.ink
                // 숫자와 단위를 한 덩어리로 줄인다. 폭 320dp 기기는 iOS 최소 폭(375pt)보다 좁아 "600 mg"이 칸을 넘친다.
                BasicText(
                    buildAnnotatedString {
                        append(Amount.number(chip.value))
                        withStyle(SpanStyle(fontSize = 0.55.em, letterSpacing = 0.em)) { append("\u2009${side.unit}") }
                    },
                    style = TextStyle(fontFamily = AppFont.numeral, fontSize = fixedSp(20.dp), letterSpacing = (-0.025).em, color = ink),
                    maxLines = 1,
                    softWrap = false,
                    autoSize = TextAutoSize.StepBased(minFontSize = fixedSp(14.dp), maxFontSize = fixedSp(20.dp), stepSize = fixedSp(0.5.dp)),
                )
                chip.note?.let { note ->
                    // iOS는 한 줄에 0.8배까지 줄인다. 좁은 기기에서 긴 기관 이름(대만 식약서 권고)이 잘리지 않게 두 줄까지 둔다.
                    BasicText(
                        note,
                        style = AppFont.style(fixedSp(11.dp), FontWeight.Normal, color = if (isOn) Color.White.copy(alpha = 0.72f) else AppColors.secondaryLabel)
                            .copy(textAlign = TextAlign.Center, lineHeight = 1.2.em),
                        maxLines = 2,
                        autoSize = TextAutoSize.StepBased(minFontSize = fixedSp(8.8.dp), maxFontSize = fixedSp(11.dp), stepSize = fixedSp(0.2.dp)),
                    )
                }
            }
        }
    }
}

/** 글자 크기 설정을 따르지 않는 크기(iOS `fixedSize`). 컵·칩 안 숫자는 자리가 정해져 있다. */
@Composable
private fun fixedSp(size: Dp): TextUnit = with(LocalDensity.current) { size.toSp() }

/** 300×400 격자의 컵 안쪽(액체가 차는 곳). */
private fun innerPath(sx: Float, sy: Float) = Path().apply {
    moveTo(30 * sx, 16 * sy)
    lineTo(66 * sx, 368 * sy)
    quadraticTo(69 * sx, 384 * sy, 86 * sx, 384 * sy)
    lineTo(214 * sx, 384 * sy)
    quadraticTo(231 * sx, 384 * sy, 234 * sx, 368 * sy)
    lineTo(270 * sx, 16 * sy)
    close()
}

/** 컵 선(위는 열려 있다). */
private fun outlinePath(sx: Float, sy: Float) = Path().apply {
    moveTo(22 * sx, 10 * sy)
    lineTo(58 * sx, 372 * sy)
    quadraticTo(62 * sx, 392 * sy, 82 * sx, 392 * sy)
    lineTo(218 * sx, 392 * sy)
    quadraticTo(238 * sx, 392 * sy, 242 * sx, 372 * sy)
    lineTo(278 * sx, 10 * sy)
}

private val SUGAR_LIQUID = listOf(Color(0xFFF6C1CC), Color(0xFFDF7690))
private val CAFFEINE_LIQUID = listOf(Color(0xFFE2AE76), Color(0xFF8A4A1C))

/** spring(response 0.5) = (2π / 0.5)². */
private const val LEVEL_STIFFNESS = 157.9f
