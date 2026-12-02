package com.sugarcap.app.settlement

import android.database.SQLException
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.sugarcap.app.R
import com.sugarcap.app.brand.BrandMenuScreen
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.CoachDim
import com.sugarcap.app.design.CoachHole
import com.sugarcap.app.design.coachCupRect
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.idle.IdleCompanions
import com.sugarcap.app.manual.ManualEntrySheet
import com.sugarcap.app.model.Entry
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.Amount
import com.sugarcap.app.today.CupLevel
import com.sugarcap.app.today.CupPhoto
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.LocalRecordCup
import com.sugarcap.app.today.LocalTrackedSides
import com.sugarcap.app.today.RecordSheet
import com.sugarcap.app.today.heroColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** 한 면 안 단계(iOS FeedingView `Stage`). searching = 먹일 게 없는 날(남은 0) 컵을 누른 뒤 방울이 나올 때까지. */
private enum class Stage { ASK, SEARCHING, DROPPED, EATEN }

/** 빈 컵 털기 박자: 눌러도 안 나옴 → 갸웃 → 컵을 톡톡 세 번(세 번째에 작은 방울). */
private enum class SearchBeat { EMPTIED, PUZZLED, PATTING }

/** 정산 중 기록 시트에서 연 브랜드 메뉴. */
private data class FeedingBrand(val brandId: String, val menuQuery: String)

/**
 * 먹이기(iOS FeedingView). 밤 장면에서 켠 면(당 = 로슈, 카페인 = 카인)을 차례로 먹인다.
 *  1) 캐릭터가 컵에 붙어 조른다. 컵에 누르라는 링
 *  2) 컵을 누르면 흔들리며 빈 컵이 되고 남은 양 방울이 나온다
 *  3) 방울을 캐릭터에게 끌어다 놓으면(또는 방울을 누르면) 먹는다
 *  4) 마지막 면을 먹이고 마무리로 넘어가는 순간에만 저장한다. 중간에 닫으면 남기지 않는다.
 * 동작 줄이기면 흔들기·전환·튀기를 빼고 결과만 바꾼다. 하드웨어 뒤로는 저장 없이 닫는다.
 * 첫 마감([FeedingOpening.COMPANION_INTRO])은 소개 영상 뒤 튜토리얼로 연다. 컵·캐릭터만 밝게 두고 할 일을 크게 쓴다. 건너뛰기는 없다.
 *
 * @param onIntroSeen 소개 영상이 끝난 순간 한 번. 다시 안 보이게 남긴다.
 * @param onFeed 마감·적립을 저장하고 이번에 적립한 결과를 돌려준다. 실패하면 [SQLException].
 * @param onAddDrink 그날 몫으로 음료를 더 기록하고 남은 양을 다시 계산한 요청을 돌려준다. 실패하면 [SQLException].
 */
@Composable
fun FeedingScreen(
    initial: FeedingRequest,
    day: DayKey,
    opening: FeedingOpening,
    catalog: CatalogIndex,
    companions: IdleCompanions?,
    onFeed: suspend (FeedingRequest) -> List<FeedResult>,
    onAddDrink: suspend (Entry, FeedingRequest) -> FeedingRequest,
    onIntroSeen: () -> Unit,
    onClose: () -> Unit,
) {
    val sides = LocalTrackedSides.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val title = if (initial.kind == FeedingKind.CloseToday) stringResource(R.string.app_close_today) else stringResource(R.string.feeding_close_yesterday)

    var request by remember { mutableStateOf(initial) }
    var stepIndex by remember { mutableIntStateOf(0) }
    var isDone by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf(Stage.ASK) }
    var beat by remember { mutableStateOf(SearchBeat.EMPTIED) }
    var errorText by remember { mutableStateOf<String?>(null) }
    // 마감 진입 모션은 처음에 비워 두고(밑의 오늘 화면이 보인다) 덮개가 다 덮은 순간 켠다.
    var isSceneVisible by remember { mutableStateOf(opening == FeedingOpening.IMMEDIATE) }
    var fx by remember { mutableStateOf<FeedFx?>(if (opening == FeedingOpening.DUSK) FeedFx.Dusk(title) else null) }
    var fxRun by remember { mutableIntStateOf(0) }
    var fxTime by remember { mutableDoubleStateOf(0.0) }
    var isSaving by remember { mutableStateOf(false) }
    var skipWidth by remember { mutableIntStateOf(0) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var isOverCharacter by remember { mutableStateOf(false) }
    var isDropEaten by remember { mutableStateOf(false) }
    var characterFrame by remember { mutableStateOf(Rect.Zero) }
    var isCupHintShown by remember { mutableStateOf(false) }
    var isRecordOpen by remember { mutableStateOf(false) }
    var brand by remember { mutableStateOf<FeedingBrand?>(null) }
    var isManualOpen by remember { mutableStateOf(false) }
    var isIntroPlaying by remember { mutableStateOf(opening == FeedingOpening.COMPANION_INTRO) }
    val isTutorial = opening == FeedingOpening.COMPANION_INTRO
    // 컵과 캐릭터가 같이 떠는 가로 이동(dp). 누를 때 흔들림과 톡톡 떨림이 같은 값을 쓴다.
    val cupX = remember { Animatable(0f) }

    val stepAt = stepIndex.coerceIn(0, max(0, sides.lastIndex))
    val side = sides.getOrElse(stepAt) { CupSide.SUGAR }
    val isLastSide = stepAt >= sides.lastIndex
    // 튜토리얼 덮개를 깔 단계. 컵 누르기 → (빈 컵 털기) → 방울 주기. 먹고 나면 걷는다.
    val isCoaching = isTutorial && !isDone && stage != Stage.EATEN
    val date = remember(day) { dateText(day) }
    val drops = mapOf(
        CupSide.SUGAR to ImageBitmap.imageResource(R.drawable.drop_sugar),
        CupSide.CAFFEINE to ImageBitmap.imageResource(R.drawable.drop_caffeine),
    )

    // 밤 장면은 어두워서 상태 표시줄·내비게이션 바 아이콘을 밝게. 요약·전환 덮개·브랜드 메뉴는 밝은 벽이라 어둡게.
    val activity = LocalActivity.current
    val lightBars = (isDone || fx != null || !isSceneVisible || brand != null) && !isIntroPlaying
    LaunchedEffect(lightBars) {
        activity?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.setAppearanceLightStatusBars(lightBars)
            controller.setAppearanceLightNavigationBars(lightBars)
        }
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.setAppearanceLightStatusBars(true)
                controller.setAppearanceLightNavigationBars(true)
            }
        }
    }

    suspend fun save() {
        if (isDone || isSaving) return
        isSaving = true
        try {
            onFeed(request)
            isDone = true
        } catch (error: SQLException) {
            Log.e(TAG, "먹이기 저장 실패(${request.kind}): $error", error)
            errorText = L10n.text(R.string.common_save_failed_retry)
        } finally {
            isSaving = false
        }
    }

    fun finishIntro() {
        onIntroSeen()
        isIntroPlaying = false
        isSceneVisible = true
    }

    fun resetDrop() {
        isDropEaten = false
        isOverCharacter = false
        dragOffset = Offset.Zero
    }

    /** 전환이 화면을 다 덮은 순간 밑 화면을 바꾼다. */
    fun swap(next: FeedFx) {
        when (next) {
            is FeedFx.Dusk -> isSceneVisible = true
            FeedFx.Turn -> {
                stepIndex = stepAt + 1
                stage = Stage.ASK
                beat = SearchBeat.EMPTIED
                resetDrop()
            }
            FeedFx.Night -> scope.launch { save() }
        }
    }

    fun shake(spec: List<Pair<Int, Float>>) {
        scope.launch {
            cupX.snapTo(0f)
            cupX.animateTo(
                0f,
                keyframes {
                    durationMillis = spec.last().first
                    for ((ms, value) in spec.dropLast(1)) value at ms using FastOutSlowInEasing
                },
            )
        }
    }

    fun searchEmptyCup() {
        val current = side
        scope.launch {
            suspend fun wait(seconds: Double): Boolean {
                delay((seconds * 1000).toLong())
                return stage == Stage.SEARCHING && side == current
            }
            if (!wait(0.65)) return@launch
            beat = SearchBeat.PUZZLED
            if (!wait(0.4)) return@launch
            beat = SearchBeat.PATTING
            var last = 0.0
            for (at in FeedingMotion.PAT_TIMES) {
                if (!wait(at - last)) return@launch
                last = at
                shake(CUP_TAP)
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            stage = Stage.DROPPED
        }
    }

    fun tapCup() {
        if (stage != Stage.ASK) return
        if (!reduceMotion) {
            shake(CUP_SHAKE)
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        }
        isCupHintShown = false
        if (request.left(side) <= 0 && !reduceMotion) {
            beat = SearchBeat.EMPTIED
            stage = Stage.SEARCHING
            searchEmptyCup()
        } else {
            stage = Stage.DROPPED
        }
    }

    fun feedDrop() {
        if (stage != Stage.DROPPED || isDropEaten) return
        isDropEaten = true
        isOverCharacter = false
        scope.launch {
            delay(if (reduceMotion) 0 else 180)
            stage = Stage.EATEN
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    }

    fun nextStep() {
        if (stage != Stage.EATEN || fx != null) return
        val next = if (isLastSide) FeedFx.Night else FeedFx.Turn
        if (reduceMotion) {
            swap(next)
        } else {
            fxRun += 1
            fx = next
        }
    }

    /** 전환이 도는 동안은 받지 않는다(연타하면 전환이 처음부터 다시 돈다). */
    fun advance() {
        if (fx != null) return
        when (stage) {
            Stage.ASK -> tapCup()
            Stage.DROPPED -> feedDrop()
            Stage.EATEN -> nextStep()
            Stage.SEARCHING -> Unit
        }
    }

    /** 컵 누르기·방울 끌기를 건너뛰고 바로 저장한다. 적립은 끝까지 먹였을 때와 같다. */
    fun skip() {
        if (isDone) return
        fx = null
        stage = Stage.ASK
        resetDrop()
        scope.launch { save() }
    }

    fun loggedAt(): Instant = when (val kind = request.kind) {
        FeedingKind.CloseToday -> Instant.now()
        // 지난 날 정산이면 그날 23:59로 적어 그날 몫에 들어가게 한다(하루 경계는 0~23시라 늘 그날 안이다).
        is FeedingKind.PastDay -> LocalDate.of(kind.day.year, kind.day.month, kind.day.day).atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant()
    }

    fun addDrink(entry: Entry) {
        scope.launch {
            try {
                request = onAddDrink(entry, request)
                errorText = null
            } catch (error: SQLException) {
                Log.e(TAG, "정산 중 음료 추가 실패(${request.kind}, ${entry.id}): $error", error)
                errorText = L10n.text(R.string.feeding_drink_save_failed)
            }
        }
    }

    LaunchedEffect(Unit) {
        if (opening == FeedingOpening.SKIPPED) {
            save()
            isSceneVisible = true
        }
    }

    // 전환 한 번을 처음부터 끝까지 튼다. 다 덮은 시각에 밑 화면을 바꾸고, 끝나면 걷는다.
    LaunchedEffect(fx, fxRun) {
        val current = fx ?: return@LaunchedEffect
        val start = withFrameNanos { it }
        var swapped = false
        while (true) {
            val t = (withFrameNanos { it } - start) / 1e9
            fxTime = min(t, current.duration)
            if (!swapped && t >= current.swapAt) {
                swapped = true
                swap(current)
            }
            if (t >= current.duration) {
                fx = null
                break
            }
        }
    }

    // "컵을 눌러 주세요."는 컵 차례에서 2초 동안 아무것도 안 하면 뜬다.
    LaunchedEffect(stepAt, stage) {
        isCupHintShown = false
        if (stage != Stage.ASK) return@LaunchedEffect
        delay(2_000)
        isCupHintShown = true
    }

    BackHandler(enabled = brand == null) { onClose() }

    Box(Modifier.fillMaxSize()) {
        if (isSceneVisible) {
            if (isDone) {
                FeedingSummary(request, title, date, reduceMotion, onClose)
            } else {
                Box(Modifier.fillMaxSize()) {
                    val left = request.left(side)
                    val over = request.over(side)
                    val limit = side.limit(request.limits)
                    val cupStart = CupLevel.step(left, limit)
                    val density = LocalDensity.current.density
                    BoxWithConstraints(Modifier.fillMaxSize().background(AppColors.cupWall)) {
                        val width = constraints.maxWidth.toFloat()
                        val height = constraints.maxHeight.toFloat()
                        val sx = width / 402f
                        val sy = height / 874f

                        CupPhoto(
                            side.defaultCupSetId,
                            if (stage == Stage.ASK) cupStart else 0,
                            Modifier.fillMaxSize().graphicsLayer { translationX = cupX.value * density },
                        )
                        NightScrim()

                        if (companions != null) {
                            key(side) {
                                FeedingCharacter(
                                    companions = companions,
                                    side = side,
                                    mood = mood(stage, beat, left, over, isOverCharacter),
                                    bubble = bubble(stage, beat, side, left),
                                    reduceMotion = reduceMotion,
                                    shakeX = { cupX.value * density },
                                    onTarget = { characterFrame = it },
                                )
                            }
                        }

                        if (stage == Stage.ASK) {
                            CupButton(
                                label = L10n.text(R.string.feeding_tap_side_cup, side.label),
                                reduceMotion = reduceMotion,
                                offset = IntOffset((70 * sx).roundToInt(), (250 * sy).roundToInt()),
                                width = ((width - 140 * sx) / density).dp,
                                height = (440 * sy / density).dp,
                                ringDy = (440 * sy * 0.08f / density).dp,
                                onTap = ::tapCup,
                            )
                        }

                        // 튜토리얼 덮개: 컵(누를 차례에만)과 캐릭터 자리만 밝게 두고 나머지를 어둡게. 제목·방울은 덮개 위라 밝게 남는다.
                        val coachAlpha by animateFloatAsState(if (isCoaching) 1f else 0f, tween(300), label = "coach")
                        if (isTutorial && coachAlpha > 0f) {
                            val holes = buildList {
                                if (stage == Stage.ASK || stage == Stage.SEARCHING) add(CoachHole(coachCupRect(width, height, side, cupStart), 28 * density))
                                if (characterFrame != Rect.Zero) add(CoachHole(characterFrame.inflate(14 * density), 24 * density))
                            }
                            CoachDim(
                                holes,
                                "${side.code}-${if (stage == Stage.DROPPED) "drop" else "cup"}",
                                Modifier.fillMaxSize().graphicsLayer { alpha = coachAlpha },
                            )
                        }

                        Column(Modifier.statusBarsPadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Headline(
                                kind = request.kind,
                                date = date,
                                skipWidth = skipWidth,
                                side = side,
                                sides = sides,
                                stepAt = stepAt,
                                stage = stage,
                                beat = beat,
                                left = left,
                                over = over,
                                isLastSide = isLastSide,
                                isCupHintShown = isCupHintShown,
                                isCoaching = isCoaching,
                                errorText = errorText,
                            )
                            AnimatedVisibility(stepAt == 0 && stage == Stage.ASK && !isCoaching, enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
                                AddDrinkButton(Modifier.padding(horizontal = 24.dp)) { isRecordOpen = true }
                            }
                        }

                        if (stage == Stage.DROPPED || stage == Stage.EATEN) {
                            // 먹일 게 없는 날의 작은 방울은 컵 입구 바로 아래에 뜬다(이름표 없음).
                            val dropY = if (left <= 0) 372 * sy else 400 * sy + 60 * density
                            Drop(
                                side = side,
                                image = drops.getValue(side),
                                left = left,
                                limit = limit,
                                center = Offset(width / 2, dropY),
                                rise = 76 * sy,
                                isMoving = !reduceMotion && stage == Stage.DROPPED,
                                isGone = isDropEaten || stage == Stage.EATEN,
                                dragOffset = dragOffset,
                                onDrag = { offset, finger ->
                                    if (stage == Stage.DROPPED) {
                                        dragOffset = offset
                                        isOverCharacter = characterFrame.inflate(36 * density).contains(finger)
                                    }
                                },
                                onRelease = { moved, finger ->
                                    if (stage == Stage.DROPPED) {
                                        if (moved < 8 * density || characterFrame.inflate(36 * density).contains(finger)) {
                                            feedDrop()
                                        } else {
                                            isOverCharacter = false
                                            scope.launch {
                                                val back = Animatable(dragOffset, Offset.VectorConverter)
                                                back.animateTo(Offset.Zero, spring(dampingRatio = 0.62f, stiffness = SNAP_BACK_STIFFNESS)) { dragOffset = value }
                                            }
                                        }
                                    }
                                },
                                onFeed = ::feedDrop,
                            )
                        }

                        // 한 손 진행: 오른쪽 아래를 누를 때마다 다음 동작. 먹인 뒤에는 화면 어디를 눌러도 다음으로.
                        // 같은 동작이 컵·방울·화살표에도 있어 TalkBack에서는 숨긴다.
                        val isEaten = stage == Stage.EATEN
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .size(((width * if (isEaten) 1f else 0.5f) / density).dp, ((height * if (isEaten) 1f else 0.3f) / density).dp)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = ::advance)
                                .clearAndSetSemantics {},
                        )

                        Foot(stage, arrowLabel(stage, isLastSide, sides, stepAt), Modifier.align(Alignment.BottomCenter), ::advance)

                        // 첫 먹이기(튜토리얼)에는 건너뛰기가 없다. 둘째 날부터는 그대로.
                        if (!isTutorial) {
                            Text(
                                stringResource(R.string.common_skip),
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .statusBarsPadding()
                                    .onSizeChanged { skipWidth = it.width }
                                    .padding(end = 16.dp)
                                    .tapTarget()
                                    .pressScale(::skip)
                                    .padding(horizontal = 4.dp, vertical = 12.dp),
                                style = AppFont.style(15.sp, FontWeight.Normal, color = Color.White),
                            )
                        }
                    }
                }
            }
        }
        // 마무리 저장을 기다리는 동안(건너뛰기로 열었을 때) 밑 화면을 누르지 못하게 막는다.
        if (!isSceneVisible && fx == null) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } })
        }
        fx?.let { current ->
            FeedFxOverlay(current, fxTime, date, sides.map { it to drops[it] })
        }
        if (isIntroPlaying) CompanionIntroScreen(::finishIntro)
    }

    CompositionLocalProvider(LocalRecordCup provides side) {
        if (isRecordOpen) {
            RecordSheet(
                catalog = catalog,
                todayTotals = request.totals,
                limits = request.limits,
                todayCount = 0,
                onDismiss = { isRecordOpen = false },
                onBrand = { brandId, menuQuery -> brand = FeedingBrand(brandId, menuQuery) },
                onManualEntry = { isManualOpen = true },
                onAdd = { selection, picked -> addDrink(selection.makeEntry(picked.name, loggedAt())) },
                onTodayLog = {},
            )
        }
        brand?.let { route ->
            val picked = catalog.brand(route.brandId)
            if (picked != null) {
                BackHandler { brand = null }
                Box(Modifier.fillMaxSize().background(AppColors.wall)) {
                    BrandMenuScreen(
                        brand = picked,
                        catalog = catalog,
                        todayTotals = request.totals,
                        limits = request.limits,
                        menuQuery = route.menuQuery,
                        onBack = { brand = null },
                        onAdd = {
                            addDrink(it.makeEntry(picked.name, loggedAt()))
                            brand = null
                        },
                        onManualEntry = { isManualOpen = true },
                    )
                }
            }
        }
        if (isManualOpen) {
            ManualEntrySheet(
                onDismiss = { isManualOpen = false },
                onSave = {
                    addDrink(it.copy(loggedAt = loggedAt()))
                    brand = null
                },
            )
        }
    }
}

private fun mood(stage: Stage, beat: SearchBeat, left: Double, over: Double, isOverCharacter: Boolean): FeedingMood = when (stage) {
    Stage.ASK -> if (over > 0) FeedingMood.SULKING else FeedingMood.ASKING
    Stage.SEARCHING -> when (beat) {
        SearchBeat.EMPTIED -> FeedingMood.EMPTIED
        SearchBeat.PUZZLED -> FeedingMood.PUZZLED
        SearchBeat.PATTING -> FeedingMood.PATTING
    }
    Stage.DROPPED -> if (isOverCharacter) FeedingMood.READY else FeedingMood.WAITING
    Stage.EATEN -> if (left <= 0) FeedingMood.SAVORING else FeedingMood.EATEN
}

private fun bubble(stage: Stage, beat: SearchBeat, side: CupSide, left: Double): String = when (stage) {
    Stage.ASK -> L10n.text(R.string.feeding_bubble_please)
    Stage.SEARCHING -> when (beat) {
        SearchBeat.EMPTIED -> L10n.text(R.string.feeding_bubble_please)
        SearchBeat.PUZZLED -> L10n.text(R.string.feeding_bubble_huh)
        SearchBeat.PATTING -> L10n.text(R.string.feeding_bubble_tap)
    }
    Stage.DROPPED -> L10n.text(R.string.feeding_bubble_here)
    Stage.EATEN -> if (left <= 0) L10n.text(R.string.feeding_bubble_thanks) else L10n.text(R.string.feeding_bubble_amount, Amount.number(left), side.unit)
}

private fun arrowLabel(stage: Stage, isLastSide: Boolean, sides: List<CupSide>, stepAt: Int): String {
    if (stage != Stage.EATEN) return L10n.text(R.string.common_next)
    return if (isLastSide) L10n.text(R.string.feeding_finish) else L10n.text(R.string.feeding_next_character, sides[stepAt + 1].characterName)
}

/** "11월 28일 토요일". 순서·꼴은 기기 언어를 따른다. */
private fun dateText(day: DayKey): String {
    val locale = Locale.getDefault()
    val pattern = DateFormat.getBestDateTimePattern(locale, "MMMMdEEEE")
    return LocalDate.of(day.year, day.month, day.day).format(DateTimeFormatter.ofPattern(pattern, locale))
}

/** 글자 크기 설정을 따르지 않는 크기(iOS `pretendardFixed`). */
@Composable
private fun Dp.fixed(): TextUnit = with(LocalDensity.current) { this@fixed.toSp() }

/** 밤 장면 덮개. 어둡게 칠하지 않고 옅은 검정 그라데이션만 깐다. */
@Composable
private fun NightScrim() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.55f),
                0.34f to Color.Black.copy(alpha = 0.18f),
                0.58f to Color.Black.copy(alpha = 0.08f),
                1f to Color.Black.copy(alpha = 0.5f),
            ),
        ),
    )
}

/** 컵 누르기 영역과 그 가운데 퍼지는 흰 링. */
@Composable
private fun CupButton(label: String, reduceMotion: Boolean, offset: IntOffset, width: Dp, height: Dp, ringDy: Dp, onTap: () -> Unit) {
    Box(
        Modifier
            .offset { offset }
            .size(width, height)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap)
            .semantics {
                contentDescription = label
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        val ring = Modifier.offset(y = ringDy).size(92.dp)
        if (reduceMotion) {
            Box(ring.border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape))
        } else {
            val pulse = rememberInfiniteTransition(label = "cupPulse")
            val k by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)), RepeatMode.Restart), label = "k")
            Box(
                ring
                    .graphicsLayer {
                        val scale = 0.6f + 0.9f * k
                        scaleX = scale
                        scaleY = scale
                        alpha = 0.9f * (1 - k)
                    }
                    .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
            )
        }
    }
}

@Composable
private fun Headline(
    kind: FeedingKind,
    date: String,
    skipWidth: Int,
    side: CupSide,
    sides: List<CupSide>,
    stepAt: Int,
    stage: Stage,
    beat: SearchBeat,
    left: Double,
    over: Double,
    isLastSide: Boolean,
    isCupHintShown: Boolean,
    isCoaching: Boolean,
    errorText: String?,
) {
    val density = LocalDensity.current.density
    val shadow = Shadow(Color.Black.copy(alpha = 0.28f), Offset(0f, density), 10 * density)
    val caption: String? = when (stage) {
        Stage.ASK -> if (over > 0) stringResource(R.string.feeding_went_over, Amount.number(over), side.unit) else null
        Stage.SEARCHING -> if (beat == SearchBeat.PATTING) stringResource(R.string.feeding_cup_empty_shaking, side.characterNameWithIga) else stringResource(R.string.feeding_cup_empty)
        Stage.DROPPED -> if (left <= 0) stringResource(R.string.feeding_last_drop, side.characterName) else stringResource(R.string.feeding_drag_drop, side.characterName)
        // 다음 차례는 글로 알리지 않는다. 전환이 대신 넘긴다.
        Stage.EATEN -> if (isLastSide && sides.size > 1) stringResource(R.string.feeding_both_ate) else stringResource(R.string.feeding_ate_all, side.characterNameWithIga)
    }
    // 첫 먹이기 튜토리얼: 할 일과 캐릭터 이름을 크게, 큰 숫자 자리에. 방울 단계는 원래 안내를 키워 쓴다.
    val coach: String? = if (!isCoaching) {
        null
    } else {
        when (stage) {
            Stage.ASK -> stringResource(R.string.feeding_tap_cup_give, side.label, side.characterName)
            Stage.DROPPED -> caption
            Stage.SEARCHING, Stage.EATEN -> null
        }
    }
    val smallCaption = if (stage == Stage.DROPPED && coach != null) null else caption
    val kindText = if (kind == FeedingKind.CloseToday) stringResource(R.string.app_close_today) else stringResource(R.string.feeding_yesterday_left)
    val number = Amount.number(if (stage == Stage.EATEN) 0.0 else left)

    Column(Modifier.padding(horizontal = 24.dp)) {
        Text(
            date,
            // 큰 글자에서 오른쪽 위 건너뛰기와 겹치지 않게 그 너비만큼 비운다.
            Modifier.padding(top = 8.dp, end = (skipWidth / density - 24f).coerceAtLeast(0f).dp),
            style = AppFont.style(11.sp, FontWeight.Medium, 1.5.sp, Color.White.copy(alpha = 0.7f)).copy(shadow = shadow),
        )
        Text(
            if (sides.size > 1) "$kindText · ${stepAt + 1}/${sides.size}" else kindText,
            Modifier.padding(top = 28.dp),
            style = AppFont.style(11.sp, FontWeight.SemiBold, 1.3.sp, NIGHT_MARK).copy(shadow = shadow),
        )
        if (coach == null) Row(Modifier.semantics(mergeDescendants = true) {}) {
            Text(
                heroDigits(number, (-5.8).dp.fixed()),
                Modifier.alignByBaseline(),
                style = AppFont.style(96.dp.fixed(), FontWeight.Bold, color = Color.White).copy(fontFeatureSettings = AppFont.TABULAR, shadow = shadow),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                side.unit,
                Modifier.alignByBaseline().padding(start = 2.dp),
                style = AppFont.style(30.dp.fixed(), FontWeight.Medium, color = Color.White.copy(alpha = 0.85f)).copy(shadow = shadow),
            )
        }
        if (coach == null) {
            Text(
                if (smallCaption != null) stringResource(R.string.feeding_left_caption, side.label, smallCaption) else stringResource(R.string.feeding_left, side.label),
                Modifier.padding(top = 8.dp),
                style = AppFont.style(13.sp, FontWeight.Normal, 0.3.sp, Color.White.copy(alpha = 0.78f)).copy(lineHeight = 20.sp, shadow = shadow),
            )
        }
        if (coach != null) {
            Text(
                coach,
                Modifier.padding(top = 14.dp),
                style = AppFont.style(24.sp, FontWeight.Bold, color = Color.White).copy(lineHeight = 34.sp, shadow = shadow),
            )
        } else if (stage == Stage.ASK) {
            // 자리는 늘 잡아 둬서 안내가 떠도 아래가 밀리지 않는다. TalkBack은 컵 버튼 이름이 같은 안내를 한다.
            val alpha by animateFloatAsState(if (isCupHintShown) 1f else 0f, tween(300), label = "hint")
            Text(
                stringResource(R.string.feeding_tap_cup),
                Modifier.padding(top = 4.dp).graphicsLayer { this.alpha = alpha }.clearAndSetSemantics {},
                style = AppFont.style(13.sp, FontWeight.Normal, 0.3.sp, Color.White.copy(alpha = 0.78f)).copy(shadow = shadow),
            )
        }
        if (errorText != null) {
            Text(
                errorText,
                Modifier.padding(top = 10.dp),
                style = AppFont.style(13.sp, FontWeight.SemiBold, color = Color(0xFFFF9E9E)).copy(shadow = shadow),
            )
        }
    }
}

/** 주인공 숫자: 마지막 글자 앞까지 자간을 좁힌다(iOS `heroDigits`). */
private fun heroDigits(number: String, tracking: TextUnit): AnnotatedString = buildAnnotatedString {
    if (number.isEmpty()) return@buildAnnotatedString
    withStyle(SpanStyle(letterSpacing = tracking)) { append(number.dropLast(1)) }
    append(number.last())
}

/** 밤 장면 위 흰 단색 칸. 그림자·유리 없음. */
@Composable
private fun AddDrinkButton(modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .heightIn(min = 44.dp)
            .pressScale(onClick)
            .background(Color.White, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp)
            .semantics(mergeDescendants = true) { role = Role.Button },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(18.dp), tint = AppColors.accent)
        Text(stringResource(R.string.common_add_drink), style = AppFont.style(14.sp, FontWeight.Bold, color = AppColors.accent))
    }
}

/**
 * 방울. 남은 비율만큼 크되 너무 작아지지 않게. 기준을 넘긴 날(0)도 먹이면 1점이니 방울은 준다.
 * 먹일 게 없는 날은 이름표 없는 작은 방울(22dp)이 컵 입구에서 톡 튀어나온다. 누르는 영역은 44dp.
 * @param center 방울 가운데 자리(화면 px). @param rise 컵 입구에서 방울 자리까지 내려오는 거리(px).
 */
@Composable
private fun Drop(
    side: CupSide,
    image: ImageBitmap,
    left: Double,
    limit: Double,
    center: Offset,
    rise: Float,
    isMoving: Boolean,
    isGone: Boolean,
    dragOffset: Offset,
    onDrag: (offset: Offset, finger: Offset) -> Unit,
    onRelease: (moved: Float, finger: Offset) -> Unit,
    onFeed: () -> Unit,
) {
    val isCrumb = left <= 0
    val ratio = if (limit > 0) min(1.0, left / limit) else 0.0
    val size = if (isCrumb) 22.dp else (58 + 30 * ratio).dp
    val density = LocalDensity.current.density

    // 솟아 나오기(한 번): 0.2초 뒤 스프링으로 커지며 올라온다. 작은 방울은 위로 톡 튀었다 떨어진다.
    val emerge = remember { Animatable(if (isMoving) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!isMoving) return@LaunchedEffect
        if (isCrumb) {
            emerge.animateTo(1f, tween(600, easing = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)))
        } else {
            delay(200)
            emerge.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = EMERGE_STIFFNESS))
        }
    }
    val bob = rememberInfiniteTransition(label = "dropBob")
    val lift by bob.animateFloat(
        0f,
        if (isCrumb) -3f else -8f,
        infiniteRepeatable(tween(if (isCrumb) 1600 else 1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "lift",
    )
    val gone by animateFloatAsState(if (isGone) 1f else 0f, tween(180, easing = CubicBezierEasing(0.42f, 0f, 1f, 1f)), label = "gone")
    var origin by remember { mutableStateOf(Offset.Zero) }
    val currentOffset by rememberUpdatedState(dragOffset)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val label = if (isCrumb) {
        stringResource(R.string.feeding_give_last_drop, side.characterName)
    } else {
        stringResource(R.string.feeding_give_amount, side.label, Amount.number(left), side.unit, side.characterName)
    }

    Column(
        Modifier
            .layoutCentered(center)
            .onGloballyPositioned { origin = it.positionInRoot() }
            .graphicsLayer {
                val k = emerge.value
                val bobY = if (isMoving) lift * density else 0f
                if (isCrumb) {
                    val popScale = min(1f, 0.3f + k * 3)
                    scaleX = popScale * (1 - 0.7f * gone)
                    scaleY = popScale * (1 - 0.7f * gone)
                    translationY = -rise * (1 - k) - rise * 1.6f * sin(PI * k).toFloat() + bobY
                } else {
                    scaleX = (0.2f + 0.8f * k) * (1 - 0.7f * gone)
                    scaleY = (0.1f + 0.9f * k) * (1 - 0.7f * gone)
                    translationY = 60 * density * (1 - k) + bobY
                }
                translationX += dragOffset.x
                translationY += dragOffset.y
                alpha = (if (isCrumb) 1f else k.coerceIn(0f, 1f)) * (1 - gone)
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val from = currentOffset
                    var total = Offset.Zero
                    var finger = origin + from + down.position
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        total += change.positionChange()
                        finger = origin + from + down.position + total
                        if (!change.pressed) break
                        change.consume()
                        currentOnDrag(from + total, finger)
                    }
                    currentOnRelease(total.getDistance(), finger)
                }
            }
            .padding(if (isCrumb) 11.dp else 0.dp)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { onFeed(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(image, contentDescription = null, Modifier.size(size))
        if (!isCrumb) {
            Text(
                "${Amount.number(left)} ${side.unit}",
                Modifier
                    .background(Color.Black.copy(alpha = 0.26f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                style = AppFont.style(13.sp, FontWeight.Bold, color = Color.White).copy(fontFeatureSettings = AppFont.TABULAR),
            )
        }
    }
}

/** 가운데가 [center](부모 px)에 오도록 놓는다. */
private fun Modifier.layoutCentered(center: Offset): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place((center.x - placeable.width / 2f).roundToInt(), (center.y - placeable.height / 2f).roundToInt())
        }
    },
)

/** 오른쪽 아래 흰 화살표 하나로 컵 누르기 → 먹이기 → 다음 면(마지막이면 마무리)을 넘긴다. */
@Composable
private fun Foot(stage: Stage, label: String, modifier: Modifier, onAdvance: () -> Unit) {
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 8.dp).heightIn(min = 56.dp)) {
        AnimatedVisibility(stage != Stage.SEARCHING, Modifier.align(Alignment.CenterEnd), enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
            Box(
                Modifier
                    .size(56.dp)
                    .pressScale(onAdvance)
                    .semantics {
                        contentDescription = label
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_arrow_forward), contentDescription = null, Modifier.size(28.dp), tint = Color.White)
            }
        }
    }
}

// MARK: 마무리 요약

/**
 * 밤하늘·캐릭터 없이 면 색 판(iOS `summary`). 위에 날짜·제목, 가운데를 판이 나눠 채우고 판마다 먹은 양을 큰 Anton 숫자로.
 * 당은 왼쪽, 카페인은 오른쪽 정렬(오늘 화면 큰 숫자와 같은 쪽). 이번 주 진행 7칸은 2차라 없다.
 */
@Composable
private fun FeedingSummary(request: FeedingRequest, title: String, date: String, reduceMotion: Boolean, onClose: () -> Unit) {
    val sides = LocalTrackedSides.current
    val density = LocalDensity.current.density
    var isConfetti by remember { mutableStateOf(false) }
    var closeWidth by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        delay(400)
        isConfetti = true
    }
    Box(Modifier.fillMaxSize().background(AppColors.wall)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 32.dp).entrance(0, 12.dp, reduceMotion),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    date,
                    // 큰 글자에서 오른쪽 위 닫기와 겹치지 않게 그 너비만큼 비운다.
                    Modifier.padding(end = (closeWidth / density - 24f).coerceAtLeast(0f).dp),
                    style = AppFont.style(13.sp, FontWeight.SemiBold, color = AppColors.ink.copy(alpha = 0.55f)),
                )
                Text(title, style = AppFont.style(34.sp, FontWeight.Bold, (-0.02).em, AppColors.ink))
                Text(
                    if (request.kind == FeedingKind.CloseToday) stringResource(R.string.feeding_affinity_tomorrow) else stringResource(R.string.feeding_affinity_now),
                    style = AppFont.style(14.sp, FontWeight.Normal, color = AppColors.ink.copy(alpha = 0.55f)),
                )
            }
            Column(Modifier.fillMaxWidth().weight(1f)) {
                sides.forEachIndexed { index, side ->
                    SummaryPanel(request, side, isConfetti && !reduceMotion, Modifier.weight(1f).entrance(60 + 50 * index, 16.dp, reduceMotion))
                }
            }
            Box(
                Modifier
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .pressScale(onClose)
                    .background(AppColors.accent, CircleShape)
                    .semantics(mergeDescendants = true) { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.common_done), style = AppText.cta.copy(color = Color.White), maxLines = 1)
            }
        }
        Text(
            stringResource(R.string.common_close),
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .onSizeChanged { closeWidth = it.width }
                .padding(end = 16.dp)
                .tapTarget()
                .pressScale(onClose)
                .padding(horizontal = 4.dp, vertical = 12.dp),
            style = AppFont.style(15.sp, FontWeight.Normal, color = AppColors.ink.copy(alpha = 0.55f)),
        )
    }
}

/** 면 색 판 한 장: 위에 "로슈가 먹은 당"(+ 넘긴 양), 아래에 먹은 양. 기준 안에서 끝낸 판에만 작은 폭죽 한 번. */
@Composable
private fun SummaryPanel(request: FeedingRequest, side: CupSide, isConfetti: Boolean, modifier: Modifier) {
    val over = request.over(side)
    val isStart = side == CupSide.SUGAR
    val align = if (isStart) Alignment.Start else Alignment.End
    Column(
        modifier
            .fillMaxWidth()
            .background(heroColor(side))
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = align,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.feeding_ate_side, side.characterNameWithIga, side.label), style = AppFont.style(13.sp, FontWeight.SemiBold, color = Color.White))
        if (over > 0) {
            Text(stringResource(R.string.feeding_went_over, Amount.number(over), side.unit), style = AppFont.style(13.sp, FontWeight.Normal, color = Color.White.copy(alpha = 0.8f)))
        }
        Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
        Box(contentAlignment = Alignment.Center) {
            SummaryAmount(Amount.number(request.left(side)), side.unit)
            if (isConfetti && over == 0.0) ConfettiBurst(Modifier.matchParentSize())
        }
    }
}

/** 먹은 양 Anton 120 + 단위. 폭이나 높이가 모자라면 0.4배까지 줄인다(iOS `minimumScaleFactor`). */
@Composable
private fun SummaryAmount(number: String, unit: String) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val unitStyle = AppFont.style(22.sp, FontWeight.SemiBold, color = Color.White)
    BoxWithConstraints {
        val maxWidth = constraints.maxWidth
        val maxHeight = constraints.maxHeight
        val unitWidth = measurer.measure(unit, unitStyle).size.width + with(density) { 6.dp.roundToPx() }
        val scale = remember(number, maxWidth, maxHeight, unitWidth) {
            SUMMARY_SCALES.firstOrNull { scale ->
                val style = TextStyle(fontFamily = AppFont.anton, fontSize = with(density) { (120 * scale).dp.toSp() })
                val size = measurer.measure(number, style).size
                size.width + unitWidth <= maxWidth && size.height <= maxHeight
            } ?: SUMMARY_SCALES.last()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                number,
                Modifier.alignBy(LastBaseline),
                style = TextStyle(fontFamily = AppFont.anton, fontSize = (120 * scale).dp.fixed(), color = Color.White),
                maxLines = 1,
                softWrap = false,
            )
            Text(unit, Modifier.alignBy(LastBaseline), style = unitStyle, maxLines = 1)
        }
    }
}

/** 요약 등장: 살짝 올라오며 나타난다(0.3초, 강한 감속). 동작 줄이기면 제자리에서 나타나기만. */
@Composable
private fun Modifier.entrance(delayMillis: Int, distance: Dp, reduceMotion: Boolean): Modifier {
    val k = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMillis.toLong())
        k.animateTo(1f, tween(300, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)))
    }
    val density = LocalDensity.current.density
    return graphicsLayer {
        alpha = k.value
        translationY = if (reduceMotion) 0f else distance.value * density * (1 - k.value)
    }
}

/** 작은 폭죽 한 번(iOS `ConfettiBurst(size: .small)`): 12조각, 0.75초. 조각마다 고정 값이라 매번 같은 모양으로 터진다. */
@Composable
private fun ConfettiBurst(modifier: Modifier) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(750, easing = LinearEasing)) }
    Canvas(modifier.clearAndSetSemantics {}) {
        val p = progress.value.toDouble()
        val spread = 1 - (1 - p) * (1 - p)
        val fade = if (p < 0.7) 1f else max(0.0, (1 - p) / 0.3).toFloat()
        val pt = density
        for (index in 0 until CONFETTI_COUNT) {
            val a = confettiUnit(index, 1)
            val b = confettiUnit(index, 2)
            val c = confettiUnit(index, 3)
            val angle = (index.toDouble() / CONFETTI_COUNT + a * 0.12) * 2 * PI
            val speed = 20 + b * 22
            val x = cos(angle) * speed * spread
            val y = sin(angle) * speed * spread + 26 * p * p
            val spin = (c - 0.5) * 540 * p
            val color = CONFETTI_COLORS[index % CONFETTI_COLORS.size]
            val at = Offset(center.x + (x * pt).toFloat(), center.y + (y * pt).toFloat())
            if (index % 3 == 0) {
                drawCircle(color, 2 * pt, at, alpha = fade)
            } else {
                rotate(spin.toFloat(), at) {
                    drawRect(color, Offset(at.x - 2 * pt, at.y - 3 * pt), Size(4 * pt, 6 * pt), alpha = fade)
                }
            }
        }
    }
}

private fun confettiUnit(index: Int, salt: Int): Double = ((index * 7919 + salt * 104_729 + 13) % 997) / 997.0

private const val TAG = "SugarCap"

/** 컵을 누르면 짧게 떤다(dp, 끝 시각 ms). 돌리지 않고 옆으로만. */
private val CUP_SHAKE = listOf(50 to -3f, 120 to 2.4f, 190 to -1.4f, 260 to 0.6f, 340 to 0f)

/** 캐릭터가 빈 컵을 톡톡 칠 때마다 작게 떤다. */
private val CUP_TAP = listOf(50 to 1.2f, 130 to -0.6f, 230 to 0f)

/** spring(response 0.55) = (2π / 0.55)². */
private const val EMERGE_STIFFNESS = 130f

/** spring(response 0.38) = (2π / 0.38)². */
private const val SNAP_BACK_STIFFNESS = 273f

private val SUMMARY_SCALES = listOf(1f, 0.9f, 0.8f, 0.7f, 0.6f, 0.5f, 0.4f)

private const val CONFETTI_COUNT = 12

private val CONFETTI_COLORS = listOf(
    Color(0xFFE3C29F),
    Color(0xFFF56B87),
    Color(0xFF54ADF2),
    Color(0xFF66CC85),
    Color(0xFFFCC938),
    AppColors.ink,
)
