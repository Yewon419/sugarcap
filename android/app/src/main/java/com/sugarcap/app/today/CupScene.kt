package com.sugarcap.app.today

import android.graphics.BitmapFactory
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.idle.IdleCharacterLayer
import com.sugarcap.app.idle.IdleCompanions
import com.sugarcap.app.idle.IdleSprite
import com.sugarcap.app.shared.L10n
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 사진 칸 안 사진 자리(px). 원본 937×1666을 칸에 꽉 채우고(aspect fill) 바닥에 붙인다. iOS IdleCast.swift `IdlePhoto`.
 */
data class PhotoRect(val left: Float, val top: Float, val width: Float, val height: Float) {
    companion object {
        private const val CANVAS_WIDTH = 937f
        private const val CANVAS_HEIGHT = 1666f

        fun inSlot(width: Float, height: Float): PhotoRect {
            val scale = max(width / CANVAS_WIDTH, height / CANVAS_HEIGHT)
            val photoWidth = CANVAS_WIDTH * scale
            val photoHeight = CANVAS_HEIGHT * scale
            return PhotoRect((width - photoWidth) / 2, height - photoHeight, photoWidth, photoHeight)
        }
    }
}

/** 큰 숫자에 쓰는 값. 컵 장면 한 장마다 하나. */
data class CupHeroModel(
    val side: CupSide,
    val remaining: Double,
    val limit: Double,
    val overflow: Double,
    /** 켜진 면 숫자 중 가장 넓은 것. 두 면 숫자 크기를 맞춘다. */
    val widest: String,
    /** 날짜 머리기사의 날. null이면 그리지 않는다. */
    val day: DayKey?,
    /** 큰 숫자 라벨 위에 잠깐 뜨는 안내 한 줄. 떠 있는 동안 상식 줄을 접는다. */
    val notice: String?,
)

/**
 * 컵 장면 한 장(iOS CupView.swift). 원본 사진을 화면 높이 84%로 바닥에 붙이고 4%만큼 올린다. 위 14%·아래 4%는
 * 벽 색으로 녹인다. 넘기기 띠에서는 좌우를 넓힌 사진(`cupwide-*`)을 밑에 깔고 왼쪽 날개를 [seam]만큼 드러낸다
 * (0 = 왼쪽 장을 보는 중, 1 = 이 장을 보는 중). 단계가 바뀌면 0.35초 크로스페이드.
 *
 * @param topInset 상태 표시줄 높이(px). 첫 안내 글이 길면 그만큼 더 내려온다. 머리기사가 그 아래 버튼 줄과 겹치면 숨긴다.
 * @param onNumberFrame 숫자 칸(라벨 위 조금 ~ 숫자 바닥)의 화면 자리(px). 누르면 하루 기록이 열린다.
 * @param idle 사진 칸 안 대기 캐릭터. 그림 정보를 다 읽기 전이면 null.
 * @param stage 단계 상승 무대에 선 캐릭터(사진 칸 안). 있으면 대기 캐릭터 대신 이게 캐릭터다.
 * @param hidesHero 큰 숫자(와 머리기사)를 숨긴다. 첫 기록 안내 글이 그 자리에 올 때. 자리는 계속 잰다.
 */
@Composable
fun CupPage(
    setId: String,
    step: Int,
    seam: Float,
    hero: CupHeroModel,
    topInset: Float,
    onNumberFrame: (Rect) -> Unit,
    idle: CupIdle?,
    modifier: Modifier = Modifier,
    stage: (@Composable () -> Unit)? = null,
    hidesHero: Boolean = false,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val width = constraints.maxWidth.toFloat()
        val fullHeight = constraints.maxHeight.toFloat()
        val slotHeight = fullHeight * HEIGHT_RATIO
        val lift = fullHeight * LIFT_RATIO
        val slotTop = fullHeight - lift - slotHeight
        val photo = PhotoRect.inSlot(width, slotHeight)
        val wing = WING_RATIO * photo.width
        val images = rememberCupImages(setId, step)
        // 캐릭터 테두리를 두를 큰 숫자 자리(사진 칸 px).
        var halo by remember { mutableStateOf<Rect?>(null) }
        with(density) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(0, -lift.roundToInt()) }
                    .requiredSize((width + 2 * wing).toDp(), slotHeight.toDp())
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // 위아래 녹임은 사진에만 건다. 숫자는 녹이지 않는다.
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent, 0.14f to Color.Black, 0.96f to Color.Black, 1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                        // 왼쪽 날개 폭만큼 투명 → 불투명. 0이면 이 장 왼쪽 끝부터, 1이면 왼쪽 날개 끝부터 드러난다.
                        val start = wing * (1 - seam)
                        drawRect(
                            Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = start, endX = start + wing),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                Crossfade(images, animationSpec = tween(350, easing = FastOutSlowInEasing), label = "cup-step") { shown ->
                    if (shown != null) {
                        Box(Modifier.fillMaxSize()) {
                            PhotoLayer(shown, photo, wing)
                            // 대기 루프(얼음 영상). 원래 사진 자리에 겹친다(넓힌 사진 날개만큼 오른쪽).
                            CupIdleOverlay(shown.setId, shown.step, wing + photo.left, photo.top, photo.width)
                        }
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(0, -lift.roundToInt()) }
                    .requiredSize(width.toDp(), slotHeight.toDp())
                    .clipToBounds(),
            ) {
                // 유리 선이 오기 전에는 숫자를 그리지 않는다(끊기지 않은 숫자가 한 번 비치지 않게).
                images?.let {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (hidesHero) 0f else 1f }) {
                        CupHero(
                            hero = hero,
                            rim = it.rim,
                            photo = photo,
                            slotTop = slotTop,
                            topInset = topInset,
                            onNumberFrame = {
                                halo = it.translate(0f, -slotTop)
                                onNumberFrame(it)
                            },
                        )
                    }
                    // 숫자 위에 둔다. 캐릭터가 숫자 앞을 지나간다(iOS도 같은 순서).
                    stage?.invoke()
                    if (stage == null) idle?.let { idle ->
                        IdleCharacterLayer(
                            companions = idle.companions,
                            side = hero.side,
                            step = step,
                            active = idle.active,
                            reduceMotion = idle.reduceMotion,
                            guest = idle.guest,
                            halo = halo,
                            cutout = it.cutout,
                            width = width,
                            height = slotHeight,
                            unlockedLevel = idle.unlockedLevel,
                            onSprites = idle.onSprites,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 숫자·캐릭터 없이 컵 사진만(iOS CupView, 먹이기·어제 마감 화면 바탕). 틀은 [CupPage]와 같다:
 * 화면 높이 84%로 바닥에 붙여 4% 올리고 위아래를 벽 색으로 녹인다. 단계가 바뀌면 0.35초 크로스페이드.
 */
@Composable
fun CupPhoto(setId: String, step: Int, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = constraints.maxWidth.toFloat()
        val fullHeight = constraints.maxHeight.toFloat()
        val slotHeight = fullHeight * HEIGHT_RATIO
        val lift = fullHeight * LIFT_RATIO
        val photo = PhotoRect.inSlot(width, slotHeight)
        val images = rememberCupImages(setId, step)
        with(LocalDensity.current) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(0, -lift.roundToInt()) }
                    .requiredSize(width.toDp(), slotHeight.toDp())
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent, 0.14f to Color.Black, 0.96f to Color.Black, 1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                Crossfade(images, animationSpec = tween(350, easing = FastOutSlowInEasing), label = "cup-photo") { shown ->
                    if (shown != null) {
                        Box(Modifier.fillMaxSize()) {
                            Canvas(Modifier.fillMaxSize()) {
                                drawImage(
                                    shown.main,
                                    dstOffset = IntOffset(photo.left.roundToInt(), photo.top.roundToInt()),
                                    dstSize = IntSize(photo.width.roundToInt(), photo.height.roundToInt()),
                                    filterQuality = FilterQuality.High,
                                )
                            }
                            CupIdleOverlay(shown.setId, shown.step, photo.left, photo.top, photo.width)
                        }
                    }
                }
            }
        }
    }
}

/**
 * 컵 장면 한 장의 대기 캐릭터 설정. [active]가 아니면 멈춘다(옆 장이거나 넘기는 중).
 * @param guest 한 면만 켰을 때 구경하는 꺼진 쪽.
 * @param unlockedLevel 이 면 캐릭터의 사이 단계(풀린 자세).
 * @param onSprites 지금 그리는 켜진 쪽·구경꾼 그림(누르기 판정용).
 */
class CupIdle(
    val companions: IdleCompanions,
    val active: Boolean,
    val reduceMotion: Boolean,
    val guest: CupSide?,
    val unlockedLevel: Int,
    val onSprites: (IdleSprite?, IdleSprite?) -> Unit,
)

/** 사진 칸 위끝(장면 맨 위에서, px). 오늘 화면이 누른 자리를 사진 칸 좌표로 바꿀 때 쓴다. */
fun cupSlotTop(height: Float): Float = height * (1 - HEIGHT_RATIO - LIFT_RATIO)

/** 한 단계의 사진 네 장(넓힌 사진·원래 사진·유리 선·누끼). 크로스페이드 중에도 제 단계의 대기 루프를 겹치게 세트·단계를 같이 든다. */
private class CupStepImages(
    val setId: String,
    val step: Int,
    val wide: ImageBitmap,
    val main: ImageBitmap,
    val rim: ImageBitmap,
    val cutout: ImageBitmap,
)

/**
 * 단계 사진을 IO 스레드에서 읽는다. 사진 한 장이 937×1666(넓힌 사진은 1537×1666)이라 메인 스레드에서 읽으면
 * 기록 직후 숫자 롤이 0.25초쯤 멈췄다. 새 단계를 다 읽을 때까지는 앞 단계를 그대로 보여 준다(처음엔 null).
 */
@Composable
private fun rememberCupImages(setId: String, step: Int): CupStepImages? {
    val resources = LocalContext.current.resources
    val images by produceState<CupStepImages?>(null, setId, step) {
        value = withContext(Dispatchers.IO) {
            fun load(@DrawableRes id: Int): ImageBitmap {
                val bitmap = BitmapFactory.decodeResource(resources, id) ?: error("컵 사진을 읽지 못함: ${resources.getResourceName(id)}")
                bitmap.prepareToDraw()
                return bitmap.asImageBitmap()
            }
            CupStepImages(
                setId = setId,
                step = step,
                wide = load(CupImages.wide(setId, step)),
                main = load(CupImages.photo(setId, step)),
                rim = load(CupImages.rimLine(setId, step)),
                cutout = load(CupImages.cutout(setId, step)),
            )
        }
    }
    return images
}

/** 넓힌 사진 위에 원래 사진. 원래 사진 좌우 끝 3%를 녹여 이음매를 감춘다. */
@Composable
private fun PhotoLayer(images: CupStepImages, photo: PhotoRect, wing: Float) {
    val wide = images.wide
    val main = images.main
    Canvas(Modifier.fillMaxSize()) {
        val left = size.width / 2 - photo.width / 2
        drawImage(
            wide,
            dstOffset = IntOffset((left - wing).roundToInt(), photo.top.roundToInt()),
            dstSize = IntSize((photo.width + 2 * wing).roundToInt(), photo.height.roundToInt()),
            filterQuality = FilterQuality.High,
        )
        val bounds = Rect(left, photo.top, left + photo.width, photo.top + photo.height)
        drawContext.canvas.saveLayer(bounds, Paint())
        drawImage(
            main,
            dstOffset = IntOffset(left.roundToInt(), photo.top.roundToInt()),
            dstSize = IntSize(photo.width.roundToInt(), photo.height.roundToInt()),
            filterQuality = FilterQuality.High,
        )
        drawRect(
            Brush.horizontalGradient(
                0f to Color.Transparent, 0.03f to Color.Black, 0.97f to Color.Black, 1f to Color.Transparent,
                startX = bounds.left, endX = bounds.right,
            ),
            topLeft = bounds.topLeft,
            size = bounds.size,
            blendMode = BlendMode.DstIn,
        )
        drawContext.canvas.restore()
    }
}

/**
 * 오늘 화면 큰 숫자(iOS CupHero.swift). 바닥을 잔 앞쪽 입구 선에 맞춰 잔 뒤에 세우고, 유리 선(`rimline-*`)만 숫자를 끊는다.
 * 자리는 Anton 글자 비율과 사진 비율로 직접 계산한다. 당은 왼쪽, 카페인은 오른쪽 정렬.
 */
@Composable
private fun CupHero(
    hero: CupHeroModel,
    rim: ImageBitmap,
    photo: PhotoRect,
    slotTop: Float,
    topInset: Float,
    onNumberFrame: (Rect) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val digits = Amount.number(hero.remaining)
    val roll = rememberNumberRoll(digits)
    // 안내가 사라지는 동안에도 글자를 그려야 해서 마지막 안내를 들고 있는다.
    var lastNotice by remember { mutableStateOf(hero.notice) }
    if (hero.notice != null) lastNotice = hero.notice
    val noticeShown by animateFloatAsState(
        if (hero.notice != null) 1f else 0f,
        tween(300, easing = NOTICE_EASING),
        label = "notice",
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val shownHero = hero.copy(notice = lastNotice)
        val layout = remember(shownHero, digits, constraints, density, topInset, slotTop, photo) {
            HeroLayout.of(shownHero, digits, constraints.maxWidth.toFloat(), photo, slotTop, topInset, measurer, density)
        }
        val rising = hero.notice != null
        LaunchedEffect(layout.numberFrame) { onNumberFrame(layout.numberFrame.translate(0f, slotTop)) }
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawImage(
                        rim,
                        dstOffset = IntOffset(photo.left.roundToInt(), photo.top.roundToInt()),
                        dstSize = IntSize(photo.width.roundToInt(), photo.height.roundToInt()),
                        blendMode = BlendMode.DstOut,
                    )
                },
        ) {
            layout.draw(this, roll.previous?.let { measurer.measure(it, layout.digitStyle) }, roll.progress.value, noticeShown, rising)
        }
    }
}

/**
 * 숫자가 바뀌면 옛 숫자는 위로 사라지고 새 숫자가 아래에서 올라온다(iOS `.numericText()` + spring 0.4초).
 * 바뀐 그 구성에서 바로 0부터 시작해야 새 숫자가 한 프레임 먼저 다 보이지 않는다. 그래서 State가 아닌 필드로 둔다.
 */
private class NumberRoll(var current: String) {
    var previous: String? = null
    var progress = Animatable(1f)
}

@Composable
private fun rememberNumberRoll(text: String): NumberRoll {
    val roll = remember { NumberRoll(text) }
    if (text != roll.current) {
        roll.previous = roll.current
        roll.current = text
    }
    roll.progress = remember(roll.current) { if (roll.previous == null) roll.progress else Animatable(0f) }
    LaunchedEffect(roll.current) {
        roll.progress.animateTo(1f, spring(dampingRatio = 0.825f, stiffness = NUMBER_STIFFNESS))
        roll.previous = null
    }
    return roll
}

/** 큰 숫자 한 장의 글자 배치(px, 사진 칸 좌표). */
private class HeroLayout(
    val side: CupSide,
    val digitStyle: TextStyle,
    val digits: TextLayoutResult,
    val unit: TextLayoutResult,
    val limit: TextLayoutResult,
    val label: TextLayoutResult,
    val over: TextLayoutResult?,
    val weekday: TextLayoutResult?,
    val date: TextLayoutResult?,
    /** 날짜 아래 상식 한 줄([CupFacts]). 머리기사 자리가 넉넉할 때만. */
    val fact: TextLayoutResult?,
    val notice: TextLayoutResult?,
    val width: Float,
    val pad: Float,
    val baseline: Float,
    val cap: Float,
    val rise: Float,
    val unitGap: Float,
    val limitGap: Float,
    val labelGap: Float,
    val labelSpacing: Float,
    val unitSpacing: Float,
    val mastheadTop: Float,
    val dateGap: Float,
    val factGap: Float,
    val noticeGap: Float,
    val dotSize: Float,
    val dotSpacing: Float,
    val noticeRise: Float,
    /** 안내 한 줄이 머리기사(상식 줄을 접은 뒤)에 닿는다. 작은 화면·큰 글자에서 그렇다. 안내가 떠 있는 동안 머리기사를 흐린다. */
    val noticeCollides: Boolean,
    val ruleGap: Float,
    val ruleWidth: Float,
    val ruleHeight: Float,
    val numberFrame: Rect,
) {
    private val color = heroColor(side)
    private val leading = side == CupSide.SUGAR

    /** 정렬 쪽 끝에서 [itemWidth]짜리를 놓을 x. */
    private fun x(itemWidth: Float): Float = if (leading) pad else width - pad - itemWidth

    /**
     * @param noticeShown 안내 한 줄이 드러난 정도(0~1). 그만큼 상식 줄이 접히고 선이 따라 올라간다(iOS 0.3초).
     * @param rising 안내가 나타나는 중. 나타날 때만 아래에서 6 올라오고, 사라질 때는 흐려지기만 한다.
     */
    fun draw(scope: DrawScope, previous: TextLayoutResult?, progress: Float, noticeShown: Float, rising: Boolean) = with(scope) {
        val masthead = if (noticeCollides) 1 - noticeShown else 1f
        weekday?.let { drawText(it, color = color, topLeft = Offset(x(it.size.width.toFloat()), mastheadTop), alpha = masthead) }
        date?.let { date ->
            val dateTop = mastheadTop + (weekday?.size?.height ?: 0) + dateGap
            drawText(date, color = AppColors.ink, topLeft = Offset(x(date.size.width.toFloat()), dateTop), alpha = masthead)
            var bottom = dateTop + date.size.height
            fact?.let {
                val factTop = bottom + factGap
                val open = 1 - noticeShown
                drawText(it, color = AppColors.ink.copy(alpha = 0.55f), topLeft = Offset(x(it.size.width.toFloat()), factTop), alpha = open * masthead)
                bottom += (factGap + it.size.height) * open
            }
            drawRect(
                AppColors.ink.copy(alpha = 0.5f),
                topLeft = Offset(x(ruleWidth), bottom + ruleGap),
                size = Size(ruleWidth, ruleHeight),
                alpha = masthead,
            )
        }

        val labelBottom = baseline - cap - labelGap
        val overWidth = over?.let { labelSpacing + it.size.width } ?: 0f
        val labelX = x(label.size.width + overWidth)
        drawText(label, color = color, topLeft = Offset(labelX, labelBottom - label.size.height))
        notice?.takeIf { noticeShown > 0 }?.let {
            val rowWidth = dotSize + dotSpacing + it.size.width
            val rowX = x(rowWidth)
            val rise = if (rising) noticeRise * (1 - noticeShown) else 0f
            val textTop = labelBottom - label.size.height - noticeGap - it.size.height + rise
            drawCircle(color, radius = dotSize / 2, center = Offset(rowX + dotSize / 2, textTop + it.size.height / 2), alpha = noticeShown)
            drawText(it, color = AppColors.secondaryLabel, topLeft = Offset(rowX + dotSize + dotSpacing, textTop), alpha = noticeShown)
        }
        over?.let {
            drawText(it, color = AppColors.secondaryLabel, topLeft = Offset(labelX + label.size.width + labelSpacing, labelBottom - it.size.height))
        }

        val shift = 0.3f * cap
        val shown = progress.coerceIn(0f, 1f)
        val digitsWidth = previous?.let { it.size.width + (digits.size.width - it.size.width) * shown } ?: digits.size.width.toFloat()
        val rowLeft = if (leading) pad else width - pad - digits.size.width
        drawText(digits, color = color, topLeft = Offset(rowLeft, baseline - digits.firstBaseline + shift * (1 - progress)), alpha = shown)
        previous?.let {
            val left = if (leading) pad else width - pad - it.size.width
            drawText(it, color = color, topLeft = Offset(left, baseline - it.firstBaseline - shift * progress), alpha = 1 - shown)
        }

        if (leading) {
            val unitX = pad + digitsWidth + unitSpacing
            val raised = baseline - rise
            drawText(unit, color = color, topLeft = Offset(unitX, raised - unit.firstBaseline))
            drawText(limit, color = AppColors.secondaryLabel, topLeft = Offset(unitX + unit.size.width + unitSpacing, raised - limit.firstBaseline))
        } else {
            // 단위 대문자 윗변을 숫자 바닥 바로 아래(unitGap)에, 기준은 단위 글자 칸 바로 아래에.
            val unitTop = baseline + unitGap + cap * UNIT_SCALE - unit.firstBaseline
            drawText(unit, color = color, topLeft = Offset(x(unit.size.width.toFloat()), unitTop))
            val limitTop = unitTop + unit.size.height + limitGap
            drawText(limit, color = AppColors.secondaryLabel, topLeft = Offset(x(limit.size.width.toFloat()), limitTop))
        }
    }

    companion object {
        fun of(
            hero: CupHeroModel,
            digitsText: String,
            width: Float,
            photo: PhotoRect,
            slotTop: Float,
            topInset: Float,
            measurer: TextMeasurer,
            density: Density,
        ): HeroLayout = with(density) {
            val side = hero.side
            val size = heroSize(width.toDp().value, hero.widest).let { it * density.density }
            val cap = size * CAP_RATIO
            val baseline = photo.top + BASELINE_RATIO * photo.height
            val capTop = baseline - cap
            val photoRise = baseline - (photo.top + UNIT_BASELINE_RATIO * photo.height)
            val rise = min(photoRise, (1 - UNIT_SCALE) * CAP_RATIO * size)
            val pad = 24 * density.density
            val labelGap = LABEL_GAP * density.density

            // 숫자·단위·머리기사는 큰 글자 설정을 따르지 않는다(iOS `fixedSize`). 라벨·기준은 따른다.
            val digitStyle = TextStyle(fontFamily = AppFont.anton, fontSize = size.toSp())
            val digits = measurer.measure(digitsText, digitStyle)
            val unit = measurer.measure(side.unit, digitStyle.copy(fontSize = (size * UNIT_SCALE).toSp()))
            val limit = measurer.measure(
                "/${Amount.number(hero.limit)} ${side.unit}",
                AppFont.style(13.sp, FontWeight.Normal, 0.3.sp),
            )
            val label = measurer.measure(L10n.text(R.string.today_left, side.label), AppFont.style(11.sp, FontWeight.SemiBold, 1.3.sp))
            val over = if (hero.overflow > 0) {
                measurer.measure(L10n.text(R.string.today_over, Amount.number(hero.overflow), side.unit), AppFont.style(11.sp, FontWeight.Medium))
            } else {
                null
            }

            // 머리기사는 라벨 위에 붙여 두고, 버튼 줄(상태 표시줄 + 50) 아래에 들어가는 만큼만 그린다.
            // 상식 줄까지 들어가면 다 그리고, 요일·날짜·선만 들어가면 상식을 접고, 그것도 안 되면 머리기사를 숨긴다.
            val mastheadBottom = capTop - labelGap - LABEL_HEIGHT * density.density - MASTHEAD_GAP * density.density
            val buttonsBottom = topInset + MASTHEAD_INSET * density.density
            val fullFits = mastheadBottom - MASTHEAD_HEIGHT * density.density + slotTop >= buttonsBottom
            val shortFits = mastheadBottom - MASTHEAD_SHORT_HEIGHT * density.density + slotTop >= buttonsBottom
            val mastheadTop = mastheadBottom - (if (fullFits) MASTHEAD_HEIGHT else MASTHEAD_SHORT_HEIGHT) * density.density
            val day = hero.day?.takeIf { shortFits }
            val weekday = day?.let {
                measurer.measure(
                    weekdayText(it),
                    AppFont.style((12 * density.density).toSp(), FontWeight.SemiBold, (1.3f * density.density).toSp()),
                )
            }
            val date = day?.let {
                measurer.measure(
                    monthDayText(it),
                    AppFont.style((28 * density.density).toSp(), FontWeight.ExtraBold, (-0.4f * density.density).toSp()),
                )
            }

            val fact = day?.takeIf { fullFits }?.let {
                factText(CupFacts.line(side, it), side, min(FACT_MAX_WIDTH * density.density, width - 2 * pad), measurer, density)
            }
            val dotSize = NOTICE_DOT * density.density
            val dotSpacing = 6 * density.density
            val notice = hero.notice?.let {
                measurer.measure(
                    it,
                    AppFont.style(12.sp, FontWeight.Medium),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    constraints = Constraints(maxWidth = max(0f, width - 2 * pad - dotSize - dotSpacing).roundToInt()),
                )
            }

            // 상식 줄을 접은 머리기사 바닥(선 아래끝)과 안내 줄 위끝을 비교한다.
            val dateGap = 2 * density.density
            val ruleGap = 11 * density.density
            val ruleHeight = 1 * density.density
            val noticeGap = 8 * density.density
            val noticeCollides = if (notice != null && date != null) {
                val foldedBottom = mastheadTop + (weekday?.size?.height ?: 0) + dateGap + date.size.height + ruleGap + ruleHeight
                val noticeTop = capTop - labelGap - label.size.height - noticeGap - notice.size.height
                noticeTop < foldedBottom
            } else {
                false
            }

            val unitSpacing = 6 * density.density
            val rowWidth = if (side == CupSide.SUGAR) {
                digits.size.width + unitSpacing + unit.size.width + unitSpacing + limit.size.width
            } else {
                maxOf(digits.size.width, unit.size.width, limit.size.width).toFloat()
            }
            val rowLeft = if (side == CupSide.SUGAR) pad else width - pad - rowWidth
            val frameTop = capTop - labelGap - 20 * density.density
            HeroLayout(
                side = side,
                digitStyle = digitStyle,
                digits = digits,
                unit = unit,
                limit = limit,
                label = label,
                over = over,
                weekday = weekday,
                date = date,
                fact = fact,
                notice = notice,
                width = width,
                pad = pad,
                baseline = baseline,
                cap = cap,
                rise = rise,
                unitGap = 0.15f * cap,
                limitGap = 2 * density.density,
                labelGap = labelGap,
                labelSpacing = 8 * density.density,
                unitSpacing = unitSpacing,
                mastheadTop = mastheadTop,
                dateGap = dateGap,
                factGap = 6 * density.density,
                noticeGap = noticeGap,
                dotSize = dotSize,
                dotSpacing = dotSpacing,
                noticeRise = NOTICE_RISE * density.density,
                noticeCollides = noticeCollides,
                ruleGap = ruleGap,
                ruleWidth = 132 * density.density,
                ruleHeight = ruleHeight,
                numberFrame = Rect(rowLeft, frameTop, rowLeft + rowWidth, baseline),
            )
        }
    }
}

/**
 * 상식 한 줄. 큰 글자 설정을 따르지 않는 12.5 글자, 두 줄까지. 넘치면 85%까지 줄여 보고(iOS `minimumScaleFactor`),
 * 그래도 넘치면 말줄임. 당은 왼쪽, 카페인은 오른쪽 정렬.
 */
private fun factText(text: String, side: CupSide, maxWidth: Float, measurer: TextMeasurer, density: Density): TextLayoutResult = with(density) {
    val align = if (side == CupSide.SUGAR) TextAlign.Start else TextAlign.End
    val constraints = Constraints(maxWidth = max(0f, maxWidth).roundToInt())
    fun measure(scale: Float): TextLayoutResult = measurer.measure(
        text,
        AppFont.style((FACT_SIZE * scale * density.density).toSp(), FontWeight.Normal).copy(
            lineHeight = ((FACT_SIZE * FACT_LINE_RATIO * scale + FACT_LINE_SPACING) * density.density).toSp(),
            textAlign = align,
        ),
        overflow = TextOverflow.Ellipsis,
        maxLines = 2,
        constraints = constraints,
    )
    return FACT_SCALES.asSequence().map(::measure).firstOrNull { !it.hasVisualOverflow } ?: measure(FACT_SCALES.last())
}

private fun weekdayText(day: DayKey): String {
    val locale = L10n.locale
    return LocalDate.of(day.year, day.month, day.day).format(DateTimeFormatter.ofPattern("EEEE", locale))
}

/** "11월 27일" / "November 27". 순서·꼴은 앱 문구 언어를 따른다. */
private fun monthDayText(day: DayKey): String {
    val locale = L10n.locale
    val pattern = DateFormat.getBestDateTimePattern(locale, "MMMMd")
    return LocalDate.of(day.year, day.month, day.day).format(DateTimeFormatter.ofPattern(pattern, locale))
}

/** 당 = 회청색, 카페인 = 진갈색(iOS `CupHero.color`). */
fun heroColor(side: CupSide): Color = when (side) {
    CupSide.SUGAR -> Color(0xFF698394)
    CupSide.CAFFEINE -> Color(0xFF4A3226)
}

/**
 * 숫자 크기(dp). 두 자리 "50"이 화면 폭의 약 32%. 자리가 늘면 숫자 폭이 화면 폭 42%를 넘지 않게 줄인다.
 * 쉼표·점은 Anton 쉼표 폭으로 센다.
 */
fun heroSize(width: Float, widest: String): Float {
    val ems = widest.sumOf { (if (it.isDigit()) DIGIT_ADVANCE else COMMA_ADVANCE).toDouble() }.toFloat()
    val base = width * 0.32f
    if (ems <= 0f) return base
    return min(base, width * 0.42f / ems)
}

/** 켜진 면 숫자 중 가장 넓은 것(숫자 크기가 가장 작아지는 것). */
fun widestNumber(numbers: List<String>): String = numbers.minByOrNull { heroSize(100f, it) } ?: ""

private const val HEIGHT_RATIO = 0.84f
private const val LIFT_RATIO = 0.04f

/** 넓힌 사진의 한쪽 날개 폭(원래 사진 937px 대비). 넘길 때 옆 장과 겹치며 투명도가 바뀌는 폭이다. */
private const val WING_RATIO = 300f / 937f

/** 숫자 바닥(사진 비율). 잔 앞쪽 입구 선(0.318~0.328)보다 살짝 아래. */
private const val BASELINE_RATIO = 0.328f

/** Anton 글자 비율(unitsPerEm 2048): 숫자 폭 1012, 쉼표 484, 대문자 높이 1760. */
private const val DIGIT_ADVANCE = 1012f / 2048f
private const val COMMA_ADVANCE = 484f / 2048f
private const val CAP_RATIO = 1760f / 2048f
private const val UNIT_SCALE = 0.3f

/** 단위·기준의 바닥(사진 비율). 뒤쪽 입구 위끝(0.254)보다 위라 유리 선에 안 끊긴다. */
private const val UNIT_BASELINE_RATIO = 0.243f
private const val LABEL_GAP = 4f
private const val LABEL_HEIGHT = 16f
private const val MASTHEAD_INSET = 50f
private const val MASTHEAD_GAP = 10f

/** 상식 한 줄까지 있는 머리기사 높이. */
private const val MASTHEAD_HEIGHT = 104f

/** 요일·날짜·선만 있는 머리기사 높이. */
private const val MASTHEAD_SHORT_HEIGHT = 64f

private const val FACT_SIZE = 12.5f
private const val FACT_MAX_WIDTH = 260f

/** Pretendard 한 줄 높이(ascent 0.952 + descent 0.24) ≈ 1.2em. iOS `lineSpacing(3)`은 그 위에 3을 더한다. */
private const val FACT_LINE_RATIO = 1.2f
private const val FACT_LINE_SPACING = 3f
private val FACT_SCALES = listOf(1f, 0.95f, 0.9f, 0.85f)

/** 안내 한 줄 점 지름과 나타날 때 올라오는 거리(dp). */
private const val NOTICE_DOT = 5f
private const val NOTICE_RISE = 6f

/** iOS `.timingCurve(0.23, 1, 0.32, 1)`. */
private val NOTICE_EASING = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/** spring(response 0.4) = (2π / 0.4)². */
private const val NUMBER_STIFFNESS = 246.7f
