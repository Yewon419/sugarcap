package com.sugarcap.app.today

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.idle.IdleCompanions
import com.sugarcap.app.idle.IdleSprite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 오늘 화면(iOS TodayView.swift `stage`·`cupStrip`). 당·카페인 컵 장면을 옆으로 붙여 두고 손가락을 따라 통째로 민다.
 * 놓으면 끈 거리·속도로 가까운 쪽에 붙고, 끝에서는 고무줄처럼 덜 끌린다. 컵을 누르면 기록 시트, 큰 숫자를 누르면 하루 기록.
 * 오른쪽 위 원 버튼은 설정. 캐릭터·얼음 루프·마감은 A2 뒤 단계에서 붙는다.
 */
@Composable
fun TodayScreen(
    totals: DayTotals,
    limits: DailyLimits,
    tracked: List<CupSide>,
    day: DayKey?,
    hasAnyEntry: Boolean,
    todayCount: Int,
    companions: IdleCompanions?,
    notice: String?,
    onNoticeDone: () -> Unit,
    onRecord: () -> Unit,
    onDayLog: () -> Unit,
    onSettings: () -> Unit,
    close: CloseControl,
    onCloseToday: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var picked by remember { mutableStateOf(lastSide(context)) }
    val side = CupSide.visible(picked, tracked)
    val index = tracked.indexOf(side).coerceAtLeast(0)
    // 띠 위치(장 단위). 0 = 첫 장, 1 = 둘째 장. 끄는 동안 손가락을 따르고 놓으면 가까운 장으로 붙는다.
    val position = remember { Animatable(index.toFloat()) }
    val numberFrames = remember { mutableStateMapOf<CupSide, Rect>() }
    // 면마다 지금 그리는 켜진 쪽·구경꾼 그림. 누르기 판정에만 써서 State로 두지 않는다.
    val sprites = remember { HashMap<CupSide, Pair<IdleSprite?, IdleSprite?>>() }
    val currentSide by rememberUpdatedState(side)
    val currentTracked by rememberUpdatedState(tracked)

    LaunchedEffect(index, tracked) {
        if (!position.isRunning) position.snapTo(index.toFloat())
    }

    // 기록할 때만 햅틱 1회(§4.1). 삭제로 줄어들 때는 울리지 않는다.
    var lastCount by remember { mutableStateOf(todayCount) }
    LaunchedEffect(todayCount) {
        if (todayCount > lastCount) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        lastCount = todayCount
    }

    // 안내 한 줄은 3.5초 보여 준 뒤 지운다. 둘 다 있으면 차례로(iOS TodayView `shownNotice`).
    // 첫 실행엔 컵 사진을 읽는 몇 초 동안 숫자(와 안내)가 아직 안 그려진다. 숫자 자리가 잡힌 뒤부터 센다.
    val currentNoticeDone by rememberUpdatedState(onNoticeDone)
    val heroDrawn = numberFrames[side] != null
    LaunchedEffect(notice, heroDrawn) {
        if (notice == null || !heroDrawn) return@LaunchedEffect
        delay(NOTICE_MILLIS)
        currentNoticeDone()
    }

    val widest = widestNumber(tracked.map { Amount.number(it.remaining(totals)) })
    val topInset = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()

    BoxWithConstraints(Modifier.fillMaxSize().background(AppColors.cupWall)) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        val currentWidth by rememberUpdatedState(width)

        fun show(next: CupSide) {
            saveLastSide(context, next)
            picked = next
            val target = currentTracked.indexOf(next).coerceAtLeast(0).toFloat()
            scope.launch {
                position.animateTo(
                    target,
                    if (reduceMotion) tween(250) else spring(dampingRatio = 0.86f, stiffness = STRIP_STIFFNESS),
                )
            }
        }

        fun settle(step: Int) = show(neighbor(currentSide, step, currentTracked))

        fun tap(x: Float, y: Float) {
            // 캐릭터가 숫자 앞에 있으니 캐릭터를 먼저 본다. 빗나가면 컵 누르기로 넘긴다.
            val idle = companions
            val drawn = sprites[currentSide]
            if (idle != null && drawn != null) {
                val slop = with(density) { POKE_SLOP.toPx() }.toDouble()
                val poked = idle.stage(currentSide).poke(
                    idle.library, drawn.first, drawn.second, x.toDouble(), (y - cupSlotTop(height)).toDouble(), slop,
                )
                if (poked) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    return
                }
            }
            if (numberFrames[currentSide]?.contains(Offset(x, y)) == true) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onDayLog()
                return
            }
            // 잔이 있는 칸만 받는다(양옆 32, 위 35%, 아래 170).
            val inset = with(density) { 32.dp.toPx() }
            val bottom = height - with(density) { 170.dp.toPx() }
            if (x in inset..(currentWidth - inset) && y in (height * 0.35f)..bottom) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onRecord()
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(width, height) { detectTapGestures { tap(it.x, it.y) } }
                .pointerInput(width, height) {
                    val velocity = VelocityTracker()
                    var travel = 0f
                    var start = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            velocity.resetTracking()
                            travel = 0f
                            start = currentTracked.indexOf(currentSide).coerceAtLeast(0).toFloat()
                        },
                        onDragEnd = {
                            // 놓은 자리 + 속도로 갈 거리(UIKit 기본 감속 0.998/ms 투영 ≈ 속도 × 0.5초, iOS predictedEndTranslation 대용).
                            val projected = travel + velocity.calculateVelocity().x * 0.5f
                            val step = if (projected < -currentWidth / 3) 1 else if (projected > currentWidth / 3) -1 else 0
                            settle(step)
                        },
                        onDragCancel = { settle(0) },
                    ) { change, dragAmount ->
                        velocity.addPosition(change.uptimeMillis, change.position)
                        travel += dragAmount
                        val sides = currentTracked
                        val pastEdge = (currentSide == sides.first() && travel > 0) || (currentSide == sides.last() && travel < 0)
                        val follow = if (pastEdge) travel * 0.25f else travel
                        scope.launch { position.snapTo(start - follow / currentWidth) }
                    }
                }
                .clearAndSetSemantics {
                    contentDescription = "음료 추가"
                    role = Role.Button
                    onClick { onRecord(); true }
                },
        ) {
            tracked.forEachIndexed { page, cupSide ->
                val step = CupLevel.step(cupSide.remaining(totals), cupSide.limit(limits))
                CupPage(
                    setId = cupSide.defaultCupSetId,
                    step = step,
                    seam = if (page == 0) 1f else (position.value - (page - 1)).coerceIn(0f, 1f),
                    hero = CupHeroModel(
                        side = cupSide,
                        remaining = cupSide.remaining(totals),
                        limit = cupSide.limit(limits),
                        overflow = cupSide.overflow(totals),
                        widest = widest,
                        day = day,
                        notice = notice,
                    ),
                    topInset = topInset,
                    onNumberFrame = { numberFrames[cupSide] = it },
                    idle = companions?.let {
                        CupIdle(
                            companions = it,
                            active = cupSide == side && !position.isRunning && position.value == page.toFloat(),
                            reduceMotion = reduceMotion,
                            guest = if (tracked.size == 1 && it.hasOnlooker) cupSide.other else null,
                            onSprites = { host, guest -> sprites[cupSide] = host to guest },
                        )
                    },
                    modifier = Modifier.offset { IntOffset(((page - position.value) * width).roundToInt(), 0) },
                )
            }
        }

        // 상태 표시줄 글자가 밝은 사진 위에서 묻히지 않게 아주 옅게만 깐다.
        Box(
            Modifier
                .fillMaxWidth()
                .height(with(density) { topInset.toDp() } + 160.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.09f), Color.Transparent))),
        )

        NumberProxy(side, totals, limits, tracked, numberFrames[side], onDayLog, onSwitch = ::show)

        // 안내는 캔버스에 그려서 TalkBack이 못 읽는다. 바뀔 때 읽어 주도록 보이지 않는 칸을 둔다.
        notice?.let { line ->
            Box(
                Modifier.size(1.dp).semantics {
                    contentDescription = line
                    liveRegion = LiveRegionMode.Polite
                },
            )
        }

        // 처음 한 번만: 기록 버튼이 따로 없으니 컵을 누르면 된다고 알려 준다. 첫 기록을 남기면 사라진다.
        if (!hasAnyEntry) {
            Text(
                "컵을 눌러 마신 음료 적기",
                Modifier.statusBarsPadding().padding(start = 24.dp, end = 196.dp, top = 14.dp).clearAndSetSemantics {},
                style = AppFont.style(15.sp, FontWeight.SemiBold, color = AppColors.secondaryLabel),
            )
        }

        // 오른쪽 위 원 버튼(iOS cornerButtons). 보이는 원은 36, 누르는 영역은 44. 스탬프·추이·Pro는 2차.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 12.dp, top = 2.dp)
                .tapTarget()
                .pressScale(onSettings),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(36.dp).background(Color.White.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_nav_settings),
                    contentDescription = "설정",
                    Modifier.size(20.dp),
                    tint = Color.Black.copy(alpha = 0.7f),
                )
            }
        }

        // 마감은 조용한 알약으로 왼쪽 아래에 둔다. 높이는 예전 + 버튼(59) 그대로라 페이지 점 자리가 안 움직인다.
        Box(
            Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 20.dp, bottom = 12.dp).heightIn(min = 59.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            CloseButton(close, onCloseToday)
        }

        // 컵이 하나면(한 면만 기록) 점도 없다.
        if (tracked.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp).clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                for (cupSide in tracked) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .background(Color.Black.copy(alpha = if (cupSide == side) 0.85f else 0.25f), CircleShape),
                    )
                }
            }
        }
    }
}

/** 오늘 화면 왼쪽 아래 마감 자리(iOS TodayView `closeControl`). */
enum class CloseControl {
    /** 마감 가능 시각 전. */
    HIDDEN,
    OPEN,
    /** 오늘 이미 마감했다. 마감한 뒤에도 기록은 계속 된다. */
    CLOSED,
}

@Composable
private fun CloseButton(close: CloseControl, onCloseToday: () -> Unit) {
    when (close) {
        CloseControl.HIDDEN -> Unit
        CloseControl.CLOSED -> Row(
            Modifier
                .background(Color.White.copy(alpha = 0.45f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 9.dp)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(R.drawable.ic_bedtime), contentDescription = null, Modifier.size(14.dp), tint = AppColors.secondaryLabel)
            Text("마감함", style = AppFont.style(13.sp, FontWeight.Medium, color = AppColors.secondaryLabel))
        }
        CloseControl.OPEN -> Row(
            Modifier
                .pressScale(onCloseToday)
                .shadow(8.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.10f))
                .background(Color.White.copy(alpha = 0.72f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                .padding(horizontal = 16.dp, vertical = 11.dp)
                .semantics(mergeDescendants = true) { role = Role.Button },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(R.drawable.ic_bedtime), contentDescription = null, Modifier.size(16.dp), tint = AppColors.label)
            Text("오늘 마감", style = AppFont.style(15.sp, FontWeight.SemiBold, color = AppColors.label))
        }
    }
}

/**
 * 보이스오버·TalkBack용 숫자 요소. 보고 있는 면 숫자 자리에 투명하게 겹친다. 누르면 하루 기록,
 * 사용자 지정 동작으로 당·카페인 컵을 오간다(화면에서는 좌우 넘기기).
 */
@Composable
private fun NumberProxy(
    side: CupSide,
    totals: DayTotals,
    limits: DailyLimits,
    tracked: List<CupSide>,
    frame: Rect?,
    onDayLog: () -> Unit,
    onSwitch: (CupSide) -> Unit,
) {
    if (frame == null) return
    val density = LocalDensity.current
    val unit = side.unit
    val description = "${side.label} 남은 ${Amount.number(side.remaining(totals))} $unit / ${Amount.number(side.limit(limits))} $unit"
    Box(
        Modifier
            .offset { IntOffset(frame.left.roundToInt(), frame.top.roundToInt()) }
            .size(with(density) { frame.width.toDp() }, with(density) { frame.height.toDp() })
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick(label = "오늘 기록 보기") { onDayLog(); true }
                if (tracked.size > 1) {
                    customActions = listOf(
                        CustomAccessibilityAction("${side.other.label} 컵 보기") { onSwitch(side.other); true },
                    )
                }
            },
    )
}

/** 켜진 면 순서에서 step만큼 옆 면. 끝을 넘으면 끝 면. */
private fun neighbor(side: CupSide, step: Int, tracked: List<CupSide>): CupSide {
    val index = tracked.indexOf(side)
    if (index < 0) return tracked.firstOrNull() ?: side
    return tracked[(index + step).coerceIn(0, tracked.lastIndex)]
}

private const val PREFS = "today"
private const val LAST_SIDE_KEY = "lastCupSide"

private fun lastSide(context: Context): CupSide {
    val code = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(LAST_SIDE_KEY, null)
    return CupSide.entries.firstOrNull { it.code == code } ?: CupSide.SUGAR
}

private fun saveLastSide(context: Context, side: CupSide) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(LAST_SIDE_KEY, side.code).apply()
}

private const val NOTICE_MILLIS = 3_500L

/** spring(response 0.45) = (2π / 0.45)². */
private const val STRIP_STIFFNESS = 195f

/** 캐릭터 누르기 손가락 여유(iOS 8pt). */
private val POKE_SLOP = 8.dp
