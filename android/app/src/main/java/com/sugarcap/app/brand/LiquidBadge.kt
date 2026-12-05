package com.sugarcap.app.brand

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.design.AppColors
import kotlin.math.PI
import kotlin.math.sin

/**
 * 메뉴 썸네일: 동그란 원 안에 물결 윗면의 액체(SPEC §9.7). iOS SugarCap/Sources/Brand/LiquidBadge.swift.
 * 목록은 정지, 메뉴 패널의 큰 원만 `isFlowing`으로 천천히 출렁인다. 단색 면만 쓴다.
 */
@Composable
fun LiquidBadge(color: Color, size: Dp = 44.dp, isFlowing: Boolean = false) {
    val context = LocalContext.current
    // 개발자 옵션·접근성에서 애니메이션을 끄면 0이다(iOS 동작 줄이기).
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var time by remember { mutableDoubleStateOf(0.0) }
    if (isFlowing && !reduceMotion) {
        LaunchedEffect(Unit) {
            val start = withFrameNanos { it }
            while (true) {
                withFrameNanos { time = (it - start) / 1e9 }
            }
        }
    }
    // 앞 물결과 뒤 물결이 어긋나게 돈다. 한 바퀴 약 4초.
    val front = time * 1.6
    val back = time * 1.1 + 1.9
    Canvas(Modifier.size(size)) {
        val radius = this.size.minDimension / 2
        val circle = Path().apply { addOval(Rect(Offset.Zero, this@Canvas.size)) }
        clipPath(circle) {
            drawRect(AppColors.secondaryFill)
            drawPath(wave(this.size.width, this.size.height, 0.62, 0.045, back), color.copy(alpha = color.alpha * 0.45f))
            drawPath(wave(this.size.width, this.size.height, 0.66, 0.04, front), color)
        }
        // 탄산수처럼 옅은 색도 원이 보이게 테두리를 늘 둔다.
        val border = 1.dp.toPx()
        drawCircle(Color.Black.copy(alpha = 0.08f), radius - border / 2, style = Stroke(border))
    }
}

/** 사각형 아래쪽을 채우는 물결 면. `level`은 바닥에서 윗면까지 높이 비율, `amplitude`는 높이 대비 물결 높이. */
private fun wave(width: Float, height: Float, level: Double, amplitude: Double, phase: Double): Path {
    val surface = height - height * level
    val waveHeight = height * amplitude
    // 원 지름 안에 물결이 한 번 반 들어간다.
    val wavelength = width / 1.5
    return Path().apply {
        moveTo(0f, height)
        var x = 0.0
        while (x <= width) {
            lineTo(x.toFloat(), (surface + waveHeight * sin(x / wavelength * 2 * PI + phase)).toFloat())
            x += 1.0
        }
        lineTo(width, (surface + waveHeight * sin(width / wavelength * 2 * PI + phase)).toFloat())
        lineTo(width, height)
        close()
    }
}

/** 카탈로그에 색이 없을 때(옛 형식 원격 갱신이거나 직접 입력 기록). `colors.py`의 DEFAULT와 같다. */
const val LIQUID_FALLBACK_HEX = "#D9C2A0"

fun liquidFill(hex: String?): Color {
    val rgb = hex?.let(::liquidRgb) ?: liquidRgb(LIQUID_FALLBACK_HEX) ?: error("기본색 형식")
    return Color(0xFF000000 or rgb.toLong())
}

val Drink.liquid: Color get() = liquidFill(liquidColor)
