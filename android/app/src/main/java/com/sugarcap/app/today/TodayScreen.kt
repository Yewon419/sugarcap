package com.sugarcap.app.today

import android.content.Context
import android.provider.Settings
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import com.sugarcap.app.design.coachCupRect
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.idle.IdleCompanions
import com.sugarcap.app.idle.IdleSprite
import com.sugarcap.app.settlement.AffinityMath
import com.sugarcap.app.settlement.LevelUpCue
import com.sugarcap.app.shared.L10n
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 오늘 화면(iOS TodayView.swift `stage`·`cupStrip`). 당·카페인 컵 장면을 옆으로 붙여 두고 손가락을 따라 통째로 민다.
 * 놓으면 끈 거리·속도로 가까운 쪽에 붙고, 끝에서는 고무줄처럼 덜 끌린다. 컵을 누르면 기록 시트, 큰 숫자를 누르면 하루 기록.
 * 오른쪽 위 원 버튼은 설정. 왼쪽 아래는 마감.
 * 대기 캐릭터는 첫 마감에서 로슈·카인을 소개한 뒤에만 보인다. 사이 단계가 오르면 그 면으로 넘겨 단계 상승 무대를 연다
 * (둘 다 올랐으면 로슈 먼저, 끝나면 카인 면으로 넘겨 이어 본다). 마지막 무대만 멈춰 서서 누르기를 기다린다.
 *
 * @param isCovered 먹이기·어제 화면·시트가 덮고 있다. 그동안은 무대를 열지 않는다.
 * @param onLevelUpDone 무대 하나를 다 봤다(줄에서 뺀다).
 * @param tutorial 첫 기록 안내 단계. 이 화면은 컵 넘겨 보이기·컵·줄어든 컵·큰 숫자 단계의 덮개를 띄우고, 저절로 넘어가는 단계를 [onTutorial]로 넘긴다.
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
    introSeen: Boolean,
    affinityLevels: Map<CupSide, Int>,
    levelUps: List<LevelUpCue>,
    isCovered: Boolean,
    onLevelUpDone: (String) -> Unit,
    tutorial: DrinkTutorialStep?,
    onTutorial: (DrinkTutorialStep) -> Unit,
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
    var levelUp by remember { mutableStateOf<LevelUpShow?>(null) }
    val currentLevelUps by rememberUpdatedState(levelUps)
    fun level(of: CupSide): Int = affinityLevels[of] ?: AffinityMath.level(0)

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
    // 첫 안내 글은 큰 글자에서 여러 줄로 자란다. 머리기사가 피하는 윗줄 바닥(+50)을 그 아래(간격 8)까지 내린다.
    var hintHeight by remember { mutableIntStateOf(0) }
    val hintDensity = LocalDensity.current.density
    val mastheadInset = if (hasAnyEntry) topInset else max(topInset, topInset + (HINT_TOP + 8 - 50) * hintDensity + hintHeight)

    // 덮개 구멍은 창 좌표라 이 화면이 창 어디에 놓였는지 잰다.
    var origin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().background(AppColors.cupWall).onGloballyPositioned { origin = it.positionInWindow() }) {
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

        /** 안 본 무대가 있는 첫 면(당 먼저)의 가장 오래된 무대. */
        fun nextLevelUp(exclude: String? = null): LevelUpCue? {
            val waiting = currentLevelUps.filter { it.id != exclude && it.side in currentTracked }
            val first = CupSide.entries.firstOrNull { side -> waiting.any { it.side == side } } ?: return null
            return waiting.first { it.side == first }
        }

        fun finishLevelUp(id: String) {
            if (levelUp?.cue?.id != id) return
            onLevelUpDone(id)
            levelUp = null
            // 둘이 같이 올랐으면 다른 컵으로 저절로 넘겨 이어 보여 준다.
            nextLevelUp(exclude = id)?.let { if (it.side != currentSide) show(it.side) }
        }

        // 무대를 열어도 되는 때의 다음 무대. 화면이 자리 잡고 잠깐 뒤에 연다. 다른 면 차례면 그 면으로 넘긴 뒤에 연다.
        val cueId = if (levelUp == null && !isCovered) nextLevelUp()?.id else null
        LaunchedEffect(cueId) {
            if (cueId == null) return@LaunchedEffect
            delay(LEVEL_UP_DELAY_MS)
            val cue = nextLevelUp()?.takeIf { it.id == cueId } ?: return@LaunchedEffect
            if (cue.side != currentSide) {
                show(cue.side)
                delay(LEVEL_UP_SWITCH_MS)
                if (nextLevelUp()?.id != cueId) return@LaunchedEffect
            }
            val holds = currentLevelUps.none { it.id != cue.id && it.side in currentTracked }
            levelUp = LevelUpShow(cue, System.nanoTime(), holds)
        }
        // 이어 볼 무대가 있으면 끝까지 돌고 닫는다. 마지막 무대는 멈춰 서서 누르기를 기다린다.
        LaunchedEffect(levelUp) {
            val shown = levelUp ?: return@LaunchedEffect
            if (shown.holds) return@LaunchedEffect
            delay((LevelUpTimeline.duration(reduceMotion) * 1000).toLong())
            finishLevelUp(shown.cue.id)
        }

        // 저절로 넘어가는 안내 단계. 컵 넘겨 보이기는 당에서 시작해 카페인을 잠깐 보이고 돌아온다(동작 줄이기면 `show`가 짧게 넘긴다).
        val currentTutorial by rememberUpdatedState(tutorial)
        val currentOnTutorial by rememberUpdatedState(onTutorial)
        LaunchedEffect(tutorial) {
            when (tutorial) {
                DrinkTutorialStep.SLIDE -> {
                    if (CupSide.SUGAR in currentTracked && CupSide.CAFFEINE in currentTracked) {
                        // 숫자는 컵 사진이 온 뒤에 그려진다. 두 컵이 다 보일 때 넘긴다(느린 기기에서 빈 장만 넘어가지 않게).
                        snapshotFlow { currentTracked.all { numberFrames[it] != null } }.first { it }
                        show(CupSide.SUGAR)
                        delay(1_000)
                        show(CupSide.CAFFEINE)
                        delay(1_600)
                        show(CupSide.SUGAR)
                        delay(900)
                    }
                    if (currentTutorial == DrinkTutorialStep.SLIDE) currentOnTutorial(DrinkTutorialStep.CUP)
                }
                DrinkTutorialStep.DROP -> {
                    delay(2_200)
                    if (currentTutorial == DrinkTutorialStep.DROP) currentOnTutorial(DrinkTutorialStep.NUMBER)
                }
                else -> Unit
            }
        }

        fun tap(x: Float, y: Float) {
            // 캐릭터가 숫자 앞에 있으니 캐릭터를 먼저 본다. 빗나가면 컵 누르기로 넘긴다.
            val idle = companions
            val drawn = sprites[currentSide]
            if (idle != null && drawn != null) {
                val slop = with(density) { POKE_SLOP.toPx() }.toDouble()
                val poked = idle.stage(currentSide).poke(
                    idle.library, drawn.first, drawn.second, x.toDouble(), (y - cupSlotTop(height)).toDouble(), slop,
                    hostLevel = level(currentSide),
                    guestLevel = level(currentSide.other),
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
                    contentDescription = L10n.text(R.string.common_add_drink)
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
                    topInset = mastheadInset,
                    onNumberFrame = { numberFrames[cupSide] = it },
                    // 첫 마감에서 로슈·카인을 소개하기 전에는 대기 캐릭터·구경꾼도 안 보인다. 무대 중이면 무대에 선 캐릭터가 그 캐릭터다.
                    idle = companions?.takeIf { introSeen }?.let {
                        CupIdle(
                            companions = it,
                            active = cupSide == side && !position.isRunning && position.value == page.toFloat(),
                            reduceMotion = reduceMotion,
                            guest = if (tracked.size == 1 && it.hasOnlooker) cupSide.other else null,
                            unlockedLevel = level(cupSide),
                            onSprites = { host, guest -> sprites[cupSide] = host to guest },
                        )
                    },
                    modifier = Modifier.offset { IntOffset(((page - position.value) * width).roundToInt(), 0) },
                    stage = levelUp?.takeIf { it.cue.side == cupSide }?.let { shown ->
                        companions?.let { { LevelUpStageLayer(shown, it, reduceMotion) } }
                    },
                    // 컵 누르기·줄어든 컵 안내 글이 잔 위 숫자 자리에 오므로 그 두 단계 동안 숫자를 숨긴다(iOS와 같음).
                    hidesHero = tutorial == DrinkTutorialStep.CUP || tutorial == DrinkTutorialStep.DROP,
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
                stringResource(R.string.today_tap_cup_hint),
                Modifier
                    .statusBarsPadding()
                    .padding(start = 24.dp, end = 196.dp, top = HINT_TOP.dp)
                    .onSizeChanged { hintHeight = it.height }
                    .clearAndSetSemantics {},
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
                    contentDescription = stringResource(R.string.common_settings),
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

        when (tutorial) {
            // 넘기는 동안 누르기·끌기만 막는다.
            DrinkTutorialStep.SLIDE -> Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures {} }.clearAndSetSemantics {})
            DrinkTutorialStep.CUP, DrinkTutorialStep.DROP -> {
                val cup = coachCupRect(width, height, side, CupLevel.step(side.remaining(totals), side.limit(limits))).translate(origin)
                if (tutorial == DrinkTutorialStep.CUP) {
                    CoachMark(cup, stringResource(R.string.today_tutorial_tap_cup), radius = 28.dp, onTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onTutorial(DrinkTutorialStep.RECORD)
                        onRecord()
                    })
                } else {
                    CoachMark(cup, stringResource(R.string.today_tutorial_cup_dropped), radius = 28.dp, onTap = null)
                }
            }
            DrinkTutorialStep.NUMBER -> {
                val frame = numberFrames[side]?.let {
                    val dx = with(density) { 12.dp.toPx() }
                    val dy = with(density) { 8.dp.toPx() }
                    Rect(it.left - dx, it.top - dy, it.right + dx, it.bottom + dy).translate(origin)
                }
                CoachMark(frame ?: Rect.Zero, stringResource(R.string.today_tutorial_tap_here), onTap = {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onTutorial(DrinkTutorialStep.LOG)
                    onDayLog()
                })
            }
            else -> Unit
        }

        levelUp?.let { shown ->
            val figure = companions?.let { remember(it, shown.cue.side, width, height) { LevelUpFigure.of(it, shown.cue.side, width.toDouble(), height * SLOT_RATIO.toDouble(), density.density) } }
            val slotTop = cupSlotTop(height)
            val foot = figure?.let { Offset(it.base.x.toFloat(), slotTop + it.base.y.toFloat()) } ?: Offset(width / 2, height * 0.8f)
            // 건너뛸 수 없다. 뒤로도 닫힐 수 있는 때(누르기와 같은 때)에만 닫는다.
            BackHandler {
                if (shown.holds && (System.nanoTime() - shown.startedAt) / 1e9 >= LevelUpTimeline.holdAt(reduceMotion)) finishLevelUp(shown.cue.id)
            }
            LevelUpStageOverlay(shown, foot, figure?.height?.toFloat() ?: with(density) { 90.dp.toPx() }, reduceMotion) { finishLevelUp(shown.cue.id) }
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
            Text(stringResource(R.string.app_closed_badge), style = AppFont.style(13.sp, FontWeight.Medium, color = AppColors.secondaryLabel))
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
            Text(stringResource(R.string.app_close_today), style = AppFont.style(15.sp, FontWeight.SemiBold, color = AppColors.label))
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
    val description = stringResource(R.string.today_cup_description, side.label, Amount.number(side.remaining(totals)), unit, Amount.number(side.limit(limits)), unit)
    Box(
        Modifier
            .offset { IntOffset(frame.left.roundToInt(), frame.top.roundToInt()) }
            .size(with(density) { frame.width.toDp() }, with(density) { frame.height.toDp() })
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick(label = L10n.text(R.string.today_view_day_log)) { onDayLog(); true }
                if (tracked.size > 1) {
                    customActions = listOf(
                        CustomAccessibilityAction(L10n.text(R.string.today_view_side_cup, side.other.label)) { onSwitch(side.other); true },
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

/** 첫 안내 글 윗여백(dp). 상태 표시줄 아래부터 잰다. */
private const val HINT_TOP = 14
private const val LEVEL_UP_DELAY_MS = 800L
private const val LEVEL_UP_SWITCH_MS = 600L

/** 컵 사진 칸 높이 비율(iOS CupView `heightRatio`). */
private const val SLOT_RATIO = 0.84f

/** spring(response 0.45) = (2π / 0.45)². */
private const val STRIP_STIFFNESS = 195f

/** 캐릭터 누르기 손가락 여유(iOS 8pt). */
private val POKE_SLOP = 8.dp
