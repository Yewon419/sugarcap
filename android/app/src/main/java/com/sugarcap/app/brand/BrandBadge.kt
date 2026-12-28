package com.sugarcap.app.brand

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sugarcap.app.catalog.Brand
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.today.DrinkTutorial
import kotlin.math.abs

/**
 * 브랜드 배지(2026-11-10 대표님): 대표색 원 + 그 브랜드가 떠오르는 글자나 모양 하나. iOS SugarCap/Sources/Brand/BrandBadge.swift.
 * 좌표는 시안의 100×100 칸 그대로이고 그릴 때 배지 크기로 늘린다. 표에 없는 브랜드는 회색 원 + 이름 첫 글자.
 */
@Composable
fun BrandBadge(brand: Brand, size: Dp = 40.dp) {
    val design = BrandBadgeDesign.of(brand)
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.size(size)) {
        val unit = this.size.width / 100f
        val disc = Path().apply { addOval(Rect(1f * unit, 1f * unit, 99f * unit, 99f * unit)) }
        drawPath(disc, design.background)
        clipPath(disc) {
            // 모양은 100칸 좌표로 그리고 통째로 늘린다. 글자는 늘리지 않고 크기를 곱해 잰다(번지지 않게).
            for (mark in design.marks) draw(mark, unit, design.ink, design.background, measurer)
        }
        drawPath(disc, Color.Black.copy(alpha = 0.08f), style = Stroke(width = 1.5f * unit))
    }
}

enum class BadgeFace(val family: FontFamily, val weight: FontWeight) {
    ARCHIVO(AppFont.numeral, FontWeight.Normal),
    ANTON(AppFont.anton, FontWeight.Normal),
    PRETENDARD_BOLD(AppFont.pretendard, FontWeight.Bold),
    PRETENDARD_BLACK(AppFont.pretendard, FontWeight.Black),
}

/** 배지 위의 글자·모양 하나. 좌표·크기는 100×100 칸 기준. */
sealed interface BadgeMark {
    data class Text(val string: String, val face: BadgeFace, val size: Float, val dy: Float = 0f, val tracking: Float = 0f) : BadgeMark
    data class Ring(val radius: Float, val width: Float) : BadgeMark
    data class Disc(val x: Float, val y: Float, val radius: Float) : BadgeMark
    data class Rect(val x: Float, val y: Float, val width: Float, val height: Float, val corner: Float) : BadgeMark
    data class Frame(val x: Float, val y: Float, val width: Float, val height: Float, val corner: Float, val lineWidth: Float) : BadgeMark

    /** 꼭짓점 `peaks`개. 가운데 꼭짓점이 맨 위, 양 끝으로 갈수록 높이의 `tipDrop`배만큼 내려오고, 골은 높이의 `valley` 지점. */
    data class Crown(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val peaks: Int = 3,
        val tipDrop: Float = 0.4f,
        val valley: Float = 0.55f,
    ) : BadgeMark

    data object Star : BadgeMark
    data object Bean : BadgeMark
    data object Bottle : BadgeMark
    data object Store : BadgeMark
    data object Compass : BadgeMark
    data object Windmill : BadgeMark
    data object CamaFace : BadgeMark

    /** 안쪽 모양을 배지 글자색 대신 이 색으로 칠한다. */
    data class Tinted(val hex: String, val mark: BadgeMark) : BadgeMark
}

class BrandBadgeDesign(val background: Color, val ink: Color, val marks: List<BadgeMark>) {
    companion object {
        fun of(brand: Brand): BrandBadgeDesign {
            table[brand.id]?.let { return it }
            val initial = brand.name.trim().take(1).uppercase()
            return BrandBadgeDesign(AppColors.gray5, AppColors.secondaryLabel, listOf(BadgeMark.Text(initial, BadgeFace.PRETENDARD_BOLD, 44f)))
        }

        private fun make(background: String, ink: String, marks: List<BadgeMark>) =
            BrandBadgeDesign(color(background) ?: AppColors.gray5, color(ink) ?: Color.White, marks)

        private val starbucks = make("#00A862", "#FFFFFF", listOf(BadgeMark.Ring(36f, 4f), BadgeMark.Star))

        /** 색·모양은 2026-11-10 각 브랜드 앱스토어 아이콘과 맞췄다(iOS 표와 같다). */
        private val table: Map<String, BrandBadgeDesign> = mapOf(
            // 첫 기록 안내의 연습 브랜드.
            DrinkTutorial.BRAND_ID to make("#5B84AA", "#FFFFFF", listOf(BadgeMark.Text("슈", BadgeFace.PRETENDARD_BLACK, 48f, dy = 2f))),
            // 기본 메뉴(세 나라)는 브랜드가 아니라 앱 아이콘이 없다. 먹색 바탕에 이름 글자.
            "basic" to make("#2C2C2E", "#FFFFFF", listOf(BadgeMark.Text("기본", BadgeFace.PRETENDARD_BLACK, 30f, dy = 1f))),
            "starbucks" to starbucks,
            "mega" to make("#FFD200", "#1A1A1A", listOf(BadgeMark.Text("MGC", BadgeFace.ARCHIVO, 30f))),
            "compose" to make(
                "#F6C90E", "#1A1A1A",
                listOf(BadgeMark.Disc(50f, 50f, 31f), BadgeMark.Tinted("#F6C90E", BadgeMark.Compass), BadgeMark.Disc(50f, 50f, 3.5f)),
            ),
            "ediya" to make("#2B44C0", "#FFFFFF", listOf(BadgeMark.Text("EDIYA", BadgeFace.ARCHIVO, 19f, tracking = 0.5f))),
            "paik" to make("#FFD400", "#1B3A8C", listOf(BadgeMark.Text("빽", BadgeFace.PRETENDARD_BLACK, 52f, dy = 2f))),
            "twosome" to make(
                "#E31E2D", "#FFFFFF",
                listOf(
                    BadgeMark.Tinted("#6D6E71", BadgeMark.Rect(0f, 0f, 50f, 50f, 0f)),
                    BadgeMark.Tinted("#6D6E71", BadgeMark.Rect(50f, 50f, 50f, 50f, 0f)),
                    BadgeMark.Tinted("#1A1A1A", BadgeMark.Rect(0f, 40f, 100f, 20f, 0f)),
                    BadgeMark.Text("TWOSOME", BadgeFace.ARCHIVO, 12f, dy = 0.5f, tracking = 0.3f),
                ),
            ),
            "hollys" to make(
                "#FFFFFF", "#D2232A",
                listOf(BadgeMark.Crown(27f, 36f, 46f, 30f), BadgeMark.Disc(27f, 42f, 3.5f), BadgeMark.Disc(73f, 42f, 3.5f)),
            ),
            "theventi" to make(
                "#EEDFF2", "#6A2C91",
                listOf(BadgeMark.Text("the", BadgeFace.PRETENDARD_BOLD, 17f, dy = -13f), BadgeMark.Text("Venti", BadgeFace.ARCHIVO, 23f, dy = 8f)),
            ),
            "gongcha" to make(
                "#3B302C", "#FFFFFF",
                listOf(
                    BadgeMark.Tinted("#C8102E", BadgeMark.Rect(35f, 20f, 30f, 60f, 3f)),
                    BadgeMark.Text("貢", BadgeFace.PRETENDARD_BOLD, 22f, dy = -13f),
                    BadgeMark.Text("茶", BadgeFace.PRETENDARD_BOLD, 22f, dy = 13f),
                ),
            ),
            "cvs" to make("#E9ECF0", "#8E8E93", listOf(BadgeMark.Store)),
            "paulbassett" to make(
                "#111111", "#E8175D",
                listOf(
                    BadgeMark.Crown(20f, 32f, 60f, 30f, peaks = 5, tipDrop = 0.9f, valley = 0.72f),
                    BadgeMark.Disc(20f, 41.5f, 3.2f), BadgeMark.Disc(35f, 34.75f, 3.2f), BadgeMark.Disc(50f, 28f, 3.2f),
                    BadgeMark.Disc(65f, 34.75f, 3.2f), BadgeMark.Disc(80f, 41.5f, 3.2f),
                ),
            ),
            "baskin" to make("#FFFFFF", "#F25C9A", listOf(BadgeMark.Text("BR", BadgeFace.ARCHIVO, 44f))),
            "coffeebean" to make("#5E2C82", "#FFFFFF", listOf(BadgeMark.Bean)),
            "parisbaguette" to make(
                "#0D2F7A", "#FFFFFF",
                listOf(BadgeMark.Frame(27f, 27f, 46f, 46f, 6f, 3f), BadgeMark.Text("B", BadgeFace.ARCHIVO, 40f, dy = 1f)),
            ),
            // 2026-12-20: 파스쿠찌는 한국 앱이 없어(해피오더) 본사 앱 아이콘의 빨간 원·P, 바나프레소는 앱 아이콘(BANA COFFEE)의 와인색.
            "pascucci" to make("#D72533", "#FFFFFF", listOf(BadgeMark.Text("P", BadgeFace.ARCHIVO, 52f, dy = 1f))),
            "banapresso" to make("#802F42", "#F7E4EB", listOf(BadgeMark.Text("BANA", BadgeFace.ARCHIVO, 26f))),
            "bluebottle" to make("#FFFFFF", "#00A6E0", listOf(BadgeMark.Bottle)),
            "amasvin" to make(
                "#1E86C8", "#1A1A1A",
                listOf(
                    BadgeMark.Disc(50f, 64f, 32f),
                    BadgeMark.Tinted("#FFFFFF", BadgeMark.Disc(40f, 60f, 3.5f)),
                    BadgeMark.Tinted("#FFFFFF", BadgeMark.Disc(60f, 60f, 3.5f)),
                    BadgeMark.Tinted("#FFD23F", BadgeMark.Crown(39f, 22f, 22f, 13f)),
                ),
            ),
            "oozy" to make("#1B3D20", "#FFFFFF", listOf(BadgeMark.Text("OOZY", BadgeFace.ANTON, 34f))),
            "us-basic" to make("#2C2C2E", "#FFFFFF", listOf(BadgeMark.Text("Basic", BadgeFace.ARCHIVO, 22f))),
            "tw-basic" to make("#2C2C2E", "#FFFFFF", listOf(BadgeMark.Text("基本", BadgeFace.PRETENDARD_BOLD, 30f, dy = 1f))),
            "us-starbucks" to starbucks,
            "us-dutchbros" to make("#00649F", "#FFFFFF", listOf(BadgeMark.Windmill)),
            "tw-cama" to make("#F5A800", "#1A1A1A", listOf(BadgeMark.Ring(38f, 4f), BadgeMark.CamaFace)),
            "tw-kebuke" to make("#1F1F1F", "#D8B36A", listOf(BadgeMark.Text("可", BadgeFace.PRETENDARD_BOLD, 48f, dy = 2f))),
        )

        private fun color(hex: String): Color? = liquidRgb(hex)?.let { Color(0xFF000000 or it.toLong()) }

        fun tint(hex: String, fallback: Color): Color = color(hex) ?: fallback
    }
}

private fun points(vararg values: Float): Path = Path().apply {
    moveTo(values[0], values[1])
    for (index in 2 until values.size step 2) lineTo(values[index], values[index + 1])
    close()
}

private val starPath: Path = points(
    50f, 33f, 54.7f, 44.5f, 67f, 45.3f, 57.6f, 53.2f, 60.6f, 65.2f,
    50f, 58.6f, 39.4f, 65.2f, 42.4f, 53.2f, 33f, 45.3f, 45.3f, 44.5f,
)

private val bottlePath: Path = Path().apply {
    moveTo(45f, 22f)
    lineTo(55f, 22f)
    lineTo(55f, 34f)
    cubicTo(55f, 38f, 63f, 41f, 63f, 50f)
    lineTo(63f, 74f)
    cubicTo(63f, 77f, 61f, 78f, 59f, 78f)
    lineTo(41f, 78f)
    cubicTo(39f, 78f, 37f, 77f, 37f, 74f)
    lineTo(37f, 50f)
    cubicTo(37f, 41f, 45f, 38f, 45f, 34f)
    close()
}

private fun DrawScope.draw(mark: BadgeMark, unit: Float, ink: Color, background: Color, measurer: TextMeasurer) {
    if (mark is BadgeMark.Text) {
        val style = TextStyle(
            fontFamily = mark.face.family,
            fontWeight = mark.face.weight,
            fontSize = (mark.size * unit).toSp(),
            letterSpacing = (mark.tracking * unit).toSp(),
            color = ink,
        )
        val layout = measurer.measure(mark.string, style)
        val center = Offset(50f * unit, (50f + mark.dy) * unit)
        drawText(layout, topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f))
        return
    }
    if (mark is BadgeMark.Tinted) {
        draw(mark.mark, unit, BrandBadgeDesign.tint(mark.hex, ink), background, measurer)
        return
    }
    scale(unit, pivot = Offset.Zero) { drawShape(mark, ink, background) }
}

/** 100칸 좌표계에서 그린다(바깥에서 배지 크기로 늘린다). */
private fun DrawScope.drawShape(mark: BadgeMark, ink: Color, background: Color) {
    when (mark) {
        is BadgeMark.Disc -> drawCircle(ink, mark.radius, Offset(mark.x, mark.y))
        is BadgeMark.Rect -> drawRoundRect(ink, Offset(mark.x, mark.y), Size(mark.width, mark.height), CornerRadius(mark.corner))
        is BadgeMark.Frame -> drawRoundRect(
            ink, Offset(mark.x, mark.y), Size(mark.width, mark.height), CornerRadius(mark.corner), style = Stroke(mark.lineWidth),
        )
        is BadgeMark.Crown -> {
            val gap = 1f / (mark.peaks - 1)
            val crown = Path().apply {
                moveTo(mark.x, mark.y + mark.height)
                for (index in 0 until mark.peaks) {
                    val t = index * gap
                    lineTo(mark.x + t * mark.width, mark.y + abs(t - 0.5f) * mark.tipDrop * mark.height)
                    if (index < mark.peaks - 1) lineTo(mark.x + (t + gap / 2) * mark.width, mark.y + mark.valley * mark.height)
                }
                lineTo(mark.x + mark.width, mark.y + mark.height)
                close()
            }
            drawPath(crown, ink)
        }
        BadgeMark.Compass -> rotate(45f, Offset(50f, 50f)) { drawPath(points(50f, 26f, 57f, 50f, 50f, 74f, 43f, 50f), ink) }
        BadgeMark.CamaFace -> {
            val head = Path().apply {
                moveTo(31f, 82f)
                cubicTo(28f, 64f, 25f, 46f, 30f, 37f)
                cubicTo(35f, 28f, 48f, 27f, 55f, 33f)
                cubicTo(61f, 28f, 72f, 31f, 72f, 40f)
                cubicTo(72f, 48f, 64f, 50f, 61f, 52f)
                cubicTo(60f, 64f, 61f, 74f, 63f, 82f)
            }
            drawPath(head, ink, style = Stroke(4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val face = Path().apply {
                moveTo(42f, 40f)
                quadraticTo(45f, 43f, 48f, 40f)
                moveTo(50f, 47f)
                quadraticTo(54f, 50f, 58f, 47f)
            }
            drawPath(face, ink, style = Stroke(3f, cap = StrokeCap.Round))
            drawPath(points(43f, 63f, 50f, 67f, 43f, 71f), ink)
            drawPath(points(57f, 63f, 50f, 67f, 57f, 71f), ink)
        }
        BadgeMark.Windmill -> {
            drawPath(points(45f, 48f, 55f, 48f, 60f, 80f, 40f, 80f), ink)
            for (degrees in listOf(45f, -45f)) {
                rotate(degrees, Offset(50f, 44f)) { drawRect(ink, Offset(46f, 18f), Size(8f, 52f)) }
            }
        }
        is BadgeMark.Ring -> drawCircle(ink, mark.radius, Offset(50f, 50f), style = Stroke(mark.width))
        BadgeMark.Star -> drawPath(starPath, ink)
        BadgeMark.Bean -> {
            rotate(25f, Offset(50f, 50f)) { drawOval(ink, Offset(31f, 24f), Size(38f, 52f)) }
            val crease = Path().apply {
                moveTo(44f, 28f)
                cubicTo(58f, 42f, 42f, 58f, 56f, 72f)
            }
            drawPath(crease, background, style = Stroke(4f, cap = StrokeCap.Round))
        }
        BadgeMark.Bottle -> drawPath(bottlePath, ink)
        BadgeMark.Store -> {
            drawPath(points(26f, 40f, 30f, 28f, 70f, 28f, 74f, 40f), ink)
            val scallop = Path().apply {
                moveTo(26f, 40f)
                for (step in 0 until 4) {
                    val x = 26f + step * 12f
                    quadraticTo(x + 6f, 47f, x + 12f, 40f)
                }
            }
            drawPath(scallop, ink, style = Stroke(3f))
            drawRoundRect(ink, Offset(31f, 46f), Size(38f, 26f), CornerRadius(3f), style = Stroke(4f))
            drawRect(ink, Offset(45f, 56f), Size(10f, 16f))
        }
        is BadgeMark.Text, is BadgeMark.Tinted -> error("글자·색 바꿈은 draw()가 먼저 처리한다")
    }
}
