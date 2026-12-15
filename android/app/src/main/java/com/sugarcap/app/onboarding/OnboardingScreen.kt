package com.sugarcap.app.onboarding

import android.provider.Settings
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import com.sugarcap.app.R
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.Kicker
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.limits.LimitCupPicker
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.settlement.Ease
import com.sugarcap.app.settlement.Motion
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.CupSide
import kotlin.math.max
import kotlin.math.roundToInt

/** 첫 실행은 메뉴 국가 확인부터, 설정에서 다시 볼 때는 영상부터다. */
private enum class OnboardingStage { LOCALE, REEL, SUGAR, CAFFEINE }

/**
 * 온보딩(iOS Onboarding/OnboardingView.swift, SPEC §4.5). 메뉴 국가 → 온보딩 영상(22초, 8장면) → 하루 기준 두 단계(당 → 카페인).
 * 로슈·카인 소개는 여기가 아니라 첫 마감 때 한다. 계정·페이월 없음. 첫 실행에는 영상 건너뛰기가 없다(대표님 2026-11-06).
 *
 * @param onClose 설정 "앱 소개 다시 보기"에서만 준다. 있으면 위에 "닫기"가 붙고 마지막 버튼은 "완료"다.
 * @param onFinish 고른 하루 기준(당 g, 카페인 mg).
 */
@Composable
fun OnboardingScreen(
    country: MenuCountry,
    limits: DailyLimits,
    onCountry: (MenuCountry) -> Unit,
    onFinish: (Double, Double) -> Unit,
    onClose: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var stage by rememberSaveable {
        mutableStateOf(
            when {
                onClose == null -> OnboardingStage.LOCALE
                // 동작 줄이기면 카메라가 움직이는 영상을 건너뛴다.
                reduceMotion -> OnboardingStage.SUGAR
                else -> OnboardingStage.REEL
            },
        )
    }
    // 끌어 고른 값. 고르기 전에는 설정 값을 보여 준다(나라를 바꾸면 카페인 기준이 그 나라 권고량으로 바뀐다).
    var sugar by rememberSaveable { mutableStateOf<Double?>(null) }
    var caffeine by rememberSaveable { mutableStateOf<Double?>(null) }
    val sugarValue = sugar ?: limits.sugarG
    val caffeineValue = caffeine ?: limits.caffeineMg

    BackHandler(enabled = stage == OnboardingStage.CAFFEINE || onClose != null) {
        if (stage == OnboardingStage.CAFFEINE) stage = OnboardingStage.SUGAR else onClose?.invoke()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(AppColors.wall)
            // 설정에서 다시 볼 때 아래 화면으로 누르기가 새지 않게 막는다.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
    ) {
        AnimatedContent(
            stage,
            transitionSpec = {
                val isLimitStep = initialState == OnboardingStage.SUGAR && targetState == OnboardingStage.CAFFEINE
                val isLimitBack = initialState == OnboardingStage.CAFFEINE && targetState == OnboardingStage.SUGAR
                when {
                    reduceMotion || !(isLimitStep || isLimitBack) -> fadeIn(tween(300)) togetherWith fadeOut(tween(300))
                    isLimitStep -> (slideInHorizontally(tween(300)) { it } + fadeIn(tween(300))) togetherWith
                        (slideOutHorizontally(tween(300)) { -it } + fadeOut(tween(300)))
                    else -> (slideInHorizontally(tween(300)) { -it } + fadeIn(tween(300))) togetherWith
                        (slideOutHorizontally(tween(300)) { it } + fadeOut(tween(300)))
                }
            },
            label = "onboarding",
        ) { shown ->
            when (shown) {
                OnboardingStage.LOCALE -> LocaleCheck(
                    country = country,
                    isMoving = !reduceMotion,
                    onCountry = {
                        caffeine = null
                        onCountry(it)
                    },
                    onNext = {
                        // 손대지 않고 넘어가도 보이던 나라로 굳힌다(한 번 고르면 기기 지역을 더 따르지 않는다).
                        caffeine = null
                        onCountry(country)
                        stage = if (reduceMotion) OnboardingStage.SUGAR else OnboardingStage.REEL
                    },
                )
                OnboardingStage.REEL -> Reel(onDone = { stage = OnboardingStage.SUGAR }, onClose = onClose)
                OnboardingStage.SUGAR, OnboardingStage.CAFFEINE -> {
                    val side = if (shown == OnboardingStage.SUGAR) CupSide.SUGAR else CupSide.CAFFEINE
                    LimitSetup(
                        side = side,
                        value = if (side == CupSide.SUGAR) sugarValue else caffeineValue,
                        country = country,
                        finishLabel = if (onClose == null) stringResource(R.string.onboarding_start) else stringResource(R.string.common_done),
                        onValue = { if (side == CupSide.SUGAR) sugar = it else caffeine = it },
                        onNext = {
                            if (side == CupSide.SUGAR) stage = OnboardingStage.CAFFEINE else onFinish(sugarValue, caffeineValue)
                        },
                        onBack = { stage = OnboardingStage.SUGAR },
                    )
                }
            }
        }
        if (onClose != null && stage != OnboardingStage.REEL) {
            CloseButton(onDark = false, onClose = onClose, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}

/** 위 오른쪽 "닫기"(다시 볼 때만). 영상 위에서 위쪽이 어두운 방이면 흰 글자에 그림자를 깐다. */
@Composable
private fun CloseButton(onDark: Boolean, onClose: () -> Unit, modifier: Modifier) {
    val tint by animateColorAsState(if (onDark) Color.White else AppColors.ink.copy(alpha = 0.72f), tween(250), label = "closeTint")
    Box(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 12.dp, end = 12.dp)
            .tapTarget()
            .pressScale(onClose)
            .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.common_close),
            style = AppFont.style(14.sp, FontWeight.Medium, color = tint).copy(
                shadow = if (onDark) Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 8f) else null,
            ),
        )
    }
}

/** 영상. 화면 전체가 "다음 장" 버튼이다(위 70dp는 진행 막대·닫기 자리). 마지막 장에서 누르거나 끝나면 하루 기준으로. */
@OptIn(UnstableApi::class)
@Composable
private fun Reel(onDone: () -> Unit, onClose: (() -> Unit)?) {
    val context = LocalContext.current
    val currentDone by rememberUpdatedState(onDone)
    val finish = remember {
        var didFinish = false
        {
            if (!didFinish) {
                didFinish = true
                currentDone()
            }
        }
    }
    val name = OnboardingFilm.videoName(L10n.locale)
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri("asset:///$name"))
            volume = 0f
            prepare()
            play()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) finish()
            }

            override fun onPlayerError(error: PlaybackException) {
                // 번들에 영상이 없거나 못 풀면 바로 하루 기준으로 간다. 빌드 설정 문제라 크게 남긴다.
                Log.e(TAG, "온보딩 영상 재생 실패($name): ${error.errorCodeName}", error)
                finish()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { player.play() }
    var t by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(player) {
        while (true) withFrameNanos { t = (player.currentPosition / 1000.0).coerceIn(0.0, OnboardingFilm.chapters.end) }
    }
    val onDark = OnboardingFilm.isTopDark(t)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .semantics { contentDescription = L10n.text(R.string.onboarding_film_description) },
    ) {
        ContentFrame(
            player = player,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            shutter = { Box(Modifier.fillMaxSize().background(Color.Black)) },
        )
        PeekLayer(t)
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = 70.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    val next = OnboardingFilm.chapters.next(t)
                    if (next >= OnboardingFilm.chapters.end) finish() else player.seekTo((next * 1000).roundToInt().toLong())
                }
                .semantics {
                    contentDescription = L10n.text(R.string.onboarding_next_chapter)
                    role = Role.Button
                },
        )
        ReelProgress(t, onDark)
        if (onClose != null) CloseButton(onDark = onDark, onClose = onClose, modifier = Modifier.align(Alignment.TopEnd))
    }
}

@Composable
private fun ReelProgress(t: Double, onDark: Boolean) {
    val tint by animateColorAsState(if (onDark) Color.White else AppColors.ink, tween(250), label = "reelTint")
    val track by animateColorAsState(
        if (onDark) Color.White.copy(alpha = 0.35f) else AppColors.ink.copy(alpha = 0.16f),
        tween(250),
        label = "reelTrack",
    )
    val chapters = OnboardingFilm.chapters
    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp)
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for (index in chapters.starts.indices) {
            val progress = chapters.progress(index, t).toFloat()
            Box(Modifier.weight(1f).height(3.dp).background(track, CircleShape)) {
                if (progress > 0f) Box(Modifier.fillMaxWidth(progress).height(3.dp).background(tint, CircleShape))
            }
        }
    }
}

/**
 * 영상 끝 빼꼼(iOS `OnboardingPeekLayer`). 영상과 같은 화면 채우기(높이 맞춤, 좌우 잘림) 배율을 쓰되,
 * 가로는 무대가 아니라 실제 화면 가장자리에 붙인다. 좌표는 무대(1080×2340) 값.
 */
@Composable
private fun PeekLayer(t: Double) {
    if (t < OnboardingFilm.peekStart) return
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics {}) {
        val density = LocalDensity.current
        val width = constraints.maxWidth.toDouble()
        val height = constraints.maxHeight.toDouble()
        val scale = max(width / OnboardingFilm.STAGE_WIDTH, height / OnboardingFilm.STAGE_HEIGHT)
        val top = (height - OnboardingFilm.STAGE_HEIGHT * scale) / 2
        val k = Motion.seg(t, OnboardingFilm.peekStart, OnboardingFilm.peekStart + OnboardingFilm.PEEK_DURATION, Ease::power2Out)
        val kainWidth = KAIN_HEIGHT * 953 / 1962
        val roshuWidth = ROSHU_HEIGHT * 669 / 1900
        with(density) {
            Image(
                painterResource(R.drawable.onboarding_peek_kain),
                contentDescription = null,
                Modifier
                    .offset { IntOffset(((KAIN_LEFT + Motion.lerp(-260.0, 0.0, k)) * scale).roundToInt(), (top + KAIN_TOP * scale).roundToInt()) }
                    .size((kainWidth * scale).toFloat().toDp(), (KAIN_HEIGHT * scale).toFloat().toDp())
                    .graphicsLayer {
                        rotationZ = 42f
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    },
                contentScale = ContentScale.FillBounds,
            )
            Image(
                painterResource(R.drawable.onboarding_peek_roshu),
                contentDescription = null,
                Modifier
                    .offset {
                        IntOffset((width + (Motion.lerp(95.0, 6.0, k) - roshuWidth) * scale).roundToInt(), (top + ROSHU_TOP * scale).roundToInt())
                    }
                    .size((roshuWidth * scale).toFloat().toDp(), (ROSHU_HEIGHT * scale).toFloat().toDp()),
                contentScale = ContentScale.FillBounds,
            )
        }
    }
}

/** 하루 기준 한 단계(당 또는 카페인). 하루 기준 화면과 같은 컵(`LimitCupPicker`)을 쓴다. */
@Composable
private fun LimitSetup(
    side: CupSide,
    value: Double,
    country: MenuCountry,
    finishLabel: String,
    onValue: (Double) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
) {
    val title = if (side == CupSide.SUGAR) stringResource(R.string.limit_ask_sugar) else stringResource(R.string.limit_ask_caffeine)
    Column(Modifier.fillMaxSize().background(AppColors.wall).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.weight(1f).height(3.dp).background(AppColors.ink, CircleShape))
            Box(
                Modifier
                    .weight(1f)
                    .height(3.dp)
                    .background(if (side == CupSide.CAFFEINE) AppColors.ink else AppColors.ink.copy(alpha = 0.16f), CircleShape),
            )
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
            if (side == CupSide.CAFFEINE) {
                Box(Modifier.tapTarget().pressScale(onBack).semantics { role = Role.Button }, contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.common_previous), style = AppFont.style(14.sp, FontWeight.Medium, color = AppColors.ink.copy(alpha = 0.72f)))
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Kicker(stringResource(R.string.limit_step_of_two, if (side == CupSide.SUGAR) 1 else 2))
                Text(
                    title,
                    Modifier.semantics { heading() },
                    style = AppFont.style(30.sp, FontWeight.ExtraBold, (-0.6).sp).copy(lineHeight = 39.sp),
                )
            }
            LimitCupPicker(side = side, value = value, country = country, onValue = onValue, modifier = Modifier.fillMaxWidth().padding(top = 24.dp))
            Spacer(Modifier.height(16.dp))
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .pressScale(onNext)
                    .background(AppColors.accent, CircleShape)
                    .semantics(mergeDescendants = true) { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (side == CupSide.SUGAR) stringResource(R.string.common_next) else finishLabel, style = AppText.cta.copy(color = Color.White), maxLines = 1)
            }
            // iOS는 "추이 화면에서"다. Android 1차에는 추이가 없어 바꾸는 곳인 설정을 적는다.
            Text(stringResource(R.string.locale_change_later), style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel))
        }
    }
}

private const val TAG = "onboarding"

// 빼꼼 자리(무대 좌표). 9:16판(1920) 위치를 화면 가운데 기준으로 옮긴 값.
private const val KAIN_HEIGHT = 242.0
private const val KAIN_LEFT = -120.0
private const val KAIN_TOP = 790.0
private const val ROSHU_HEIGHT = 217.0
private const val ROSHU_TOP = 1320.0
