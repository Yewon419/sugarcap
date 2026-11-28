package com.sugarcap.app.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.sugarcap.app.idle.IdlePhoto
import com.sugarcap.app.idle.idleCast
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.cupSlotTop
import kotlinx.coroutines.delay
import kotlin.math.max

/** 덮개에 뚫을 자리 하나(이 덮개가 놓인 칸 px). */
data class CoachHole(val rect: Rect, val radius: Float)

/**
 * 튜토리얼 덮개(iOS CoachDim.swift). 화면을 낮추고 [holes]만 밝게 남긴다. 구멍 가장자리는 부드럽게 번진다.
 * iOS는 구멍을 흐림 필터로 번지게 하지만, API 28 아래에서 흐림이 고르게 안 먹어 구멍을 조금씩 넓혀 가며 여러 겹 지워 번짐을 흉내 낸다.
 * 누르기는 그대로 아래로 간다.
 *
 * @param revealKey 단계 하나 = 키 하나. 바뀔 때마다 덮개 없이 화면을 0.6초 보여 준 뒤 어두워진다(iOS `CoachReveal`).
 */
@Composable
fun CoachDim(holes: List<CoachHole>, revealKey: String, modifier: Modifier = Modifier) {
    val reveal = rememberCoachReveal(revealKey)
    val feather = FEATHER_DP * LocalDensity.current.density
    Canvas(
        modifier
            .graphicsLayer {
                alpha = reveal.value
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .clearAndSetSemantics {},
    ) {
        drawRect(Color.Black.copy(alpha = DIM))
        for (hole in holes) {
            // 바깥 겹부터 안쪽 겹으로. k겹째까지 지운 자리의 남은 어둠이 1 - smoothstep(k / N)이 되게 겹마다 지우는 세기를 정한다.
            var remaining = 1f
            for (layer in 0 until LAYERS) {
                val next = 1 - smoothstep((layer + 1f) / LAYERS)
                val erase = if (remaining <= 0f) 1f else 1 - next / remaining
                remaining = next
                // iOS는 구멍을 번짐 폭의 절반만큼 넓혀 뚫고 흐린다. 그 테두리를 가운데로 번짐 폭만큼 안팎으로 겹을 편다.
                val grow = feather * 0.5f + feather * (1 - 2f * layer / (LAYERS - 1))
                val rect = hole.rect.inflate(grow)
                if (rect.width <= 0f || rect.height <= 0f) continue
                val corner = max(0f, hole.radius + grow)
                drawRoundRect(
                    Color.Black.copy(alpha = erase.coerceIn(0f, 1f)),
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width, rect.height),
                    cornerRadius = CornerRadius(corner, corner),
                    blendMode = BlendMode.DstOut,
                )
            }
        }
    }
}

/** 단계(키)가 바뀔 때마다 0에서 0.6초 쉬었다가 0.35초에 1로 오르는 불투명도(iOS `CoachReveal`). 덮개와 안내 글이 같이 쓴다. */
@Composable
fun rememberCoachReveal(key: String): Animatable<Float, AnimationVector1D> {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(key) {
        reveal.snapTo(0f)
        delay(REVEAL_PAUSE_MS)
        reveal.animateTo(1f, tween(REVEAL_MS, easing = FastOutSlowInEasing))
    }
    return reveal
}

/**
 * 컵 사진 속 잔 자리(이 화면 px). 컵 사진과 같은 틀(화면 높이 84%, 바닥에서 4% 띄움)에 잔 치수를 얹어 잰다(iOS `CoachDim.cupRect`).
 */
fun coachCupRect(width: Float, height: Float, side: CupSide, step: Int): Rect {
    val slotTop = cupSlotTop(height)
    val photo = IdlePhoto.slot(width.toDouble(), height * PHOTO_HEIGHT_RATIO)
    val cast = side.idleCast()
    val axis = cast.glassAxis(step)
    val top = photo.point(axis - 0.31, cast.rimLine(step).back - 0.03)
    val bottom = photo.point(axis + 0.31, cast.bottom + 0.025)
    return Rect(top.x.toFloat(), slotTop + top.y.toFloat(), bottom.x.toFloat(), slotTop + bottom.y.toFloat())
}

private fun smoothstep(x: Float): Float {
    val k = x.coerceIn(0f, 1f)
    return k * k * (3 - 2 * k)
}

private const val DIM = 0.74f
private const val FEATHER_DP = 26f
// 12겹은 테두리가 계단처럼 보였다. 겹 사이가 3px 안쪽이 되게 촘촘히 깐다.
private const val LAYERS = 52
private const val REVEAL_PAUSE_MS = 600L
private const val REVEAL_MS = 350

/** 컵 사진 칸 높이 비율(iOS CupView `heightRatio`). */
private const val PHOTO_HEIGHT_RATIO = 0.84
