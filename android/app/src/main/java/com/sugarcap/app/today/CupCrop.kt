package com.sugarcap.app.today

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.sugarcap.app.R
import kotlin.math.roundToInt

/** 빌드가 SugarCap/Resources에서 가져온 컵 사진(`bundleIosResources`). 이름은 iOS 에셋 이름의 `-`를 `_`로. */
object CupImages {
    private val images: Map<String, Int> = mapOf(
        "cup-strawberry-latte-0" to R.drawable.cup_strawberry_latte_0,
        "cup-strawberry-latte-30" to R.drawable.cup_strawberry_latte_30,
        "cup-strawberry-latte-50" to R.drawable.cup_strawberry_latte_50,
        "cup-strawberry-latte-80" to R.drawable.cup_strawberry_latte_80,
        "cup-strawberry-latte-100" to R.drawable.cup_strawberry_latte_100,
        "cup-iced-americano-0" to R.drawable.cup_iced_americano_0,
        "cup-iced-americano-30" to R.drawable.cup_iced_americano_30,
        "cup-iced-americano-50" to R.drawable.cup_iced_americano_50,
        "cup-iced-americano-80" to R.drawable.cup_iced_americano_80,
        "cup-iced-americano-100" to R.drawable.cup_iced_americano_100,
        "cupwide-strawberry-latte-0" to R.drawable.cupwide_strawberry_latte_0,
        "cupwide-strawberry-latte-30" to R.drawable.cupwide_strawberry_latte_30,
        "cupwide-strawberry-latte-50" to R.drawable.cupwide_strawberry_latte_50,
        "cupwide-strawberry-latte-80" to R.drawable.cupwide_strawberry_latte_80,
        "cupwide-strawberry-latte-100" to R.drawable.cupwide_strawberry_latte_100,
        "cupwide-iced-americano-0" to R.drawable.cupwide_iced_americano_0,
        "cupwide-iced-americano-30" to R.drawable.cupwide_iced_americano_30,
        "cupwide-iced-americano-50" to R.drawable.cupwide_iced_americano_50,
        "cupwide-iced-americano-80" to R.drawable.cupwide_iced_americano_80,
        "cupwide-iced-americano-100" to R.drawable.cupwide_iced_americano_100,
        "rimline-strawberry-latte-0" to R.drawable.rimline_strawberry_latte_0,
        "rimline-strawberry-latte-30" to R.drawable.rimline_strawberry_latte_30,
        "rimline-strawberry-latte-50" to R.drawable.rimline_strawberry_latte_50,
        "rimline-strawberry-latte-80" to R.drawable.rimline_strawberry_latte_80,
        "rimline-strawberry-latte-100" to R.drawable.rimline_strawberry_latte_100,
        "rimline-iced-americano-0" to R.drawable.rimline_iced_americano_0,
        "rimline-iced-americano-30" to R.drawable.rimline_iced_americano_30,
        "rimline-iced-americano-50" to R.drawable.rimline_iced_americano_50,
        "rimline-iced-americano-80" to R.drawable.rimline_iced_americano_80,
        "rimline-iced-americano-100" to R.drawable.rimline_iced_americano_100,
        "cutout-strawberry-latte-0" to R.drawable.cutout_strawberry_latte_0,
        "cutout-strawberry-latte-30" to R.drawable.cutout_strawberry_latte_30,
        "cutout-strawberry-latte-50" to R.drawable.cutout_strawberry_latte_50,
        "cutout-strawberry-latte-80" to R.drawable.cutout_strawberry_latte_80,
        "cutout-strawberry-latte-100" to R.drawable.cutout_strawberry_latte_100,
        "cutout-iced-americano-0" to R.drawable.cutout_iced_americano_0,
        "cutout-iced-americano-30" to R.drawable.cutout_iced_americano_30,
        "cutout-iced-americano-50" to R.drawable.cutout_iced_americano_50,
        "cutout-iced-americano-80" to R.drawable.cutout_iced_americano_80,
        "cutout-iced-americano-100" to R.drawable.cutout_iced_americano_100,
    )

    private fun image(name: String): Int = images[name] ?: error("번들에 없는 컵 사진: $name")

    /** 오늘 화면 컵 장면(배경까지 든 원본 사진). */
    @DrawableRes
    fun photo(setId: String, step: Int): Int = image(CupLevel.assetName(setId, step))

    /** 넘기기 이음매용으로 좌우를 넓힌 사진. */
    @DrawableRes
    fun wide(setId: String, step: Int): Int = image(CupLevel.wideName(setId, step))

    /** 큰 숫자를 끊는 유리 선. */
    @DrawableRes
    fun rimLine(setId: String, step: Int): Int = image(CupLevel.rimLineName(setId, step))

    @DrawableRes
    fun cutout(setId: String, step: Int): Int = image(CupLevel.cutoutName(setId, step))
}

/**
 * 컵 사진을 바닥 기준으로 잔 부분만 잘라 그린다. iOS SugarCap/Sources/Today/CupView.swift `CupCrop`.
 * 원본 937×1666, 잔 영역(x 194~741, y 410~1491) + 가장자리 여유.
 */
@Composable
fun CupCrop(@DrawableRes image: Int, modifier: Modifier = Modifier) {
    val bitmap = ImageBitmap.imageResource(image)
    Canvas(modifier.clipToBounds()) {
        val scale = minOf(size.width / GLASS_WIDTH, size.height / GLASS_HEIGHT)
        val x = (size.width - GLASS_WIDTH * scale) / 2 - GLASS_X * scale
        val y = size.height - (GLASS_Y + GLASS_HEIGHT) * scale
        drawImage(
            bitmap,
            dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
            dstSize = IntSize((CANVAS_WIDTH * scale).roundToInt(), (CANVAS_HEIGHT * scale).roundToInt()),
            filterQuality = FilterQuality.High,
        )
    }
}

private const val CANVAS_WIDTH = 937f
private const val CANVAS_HEIGHT = 1666f
private const val GLASS_X = 186f
private const val GLASS_Y = 400f
private const val GLASS_WIDTH = 564f
private const val GLASS_HEIGHT = 1100f
