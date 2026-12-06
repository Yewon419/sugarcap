package com.sugarcap.app.onboarding

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.Kicker
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.Amount
import com.sugarcap.app.today.AppSheet
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/**
 * 첫 실행 맨 앞 단계(iOS Onboarding/LocaleCheck.swift, 대표님 2026-11-06): 영상을 틀기 전에 메뉴 국가를 고른다.
 * 오른쪽에 같은 크기 국기 방울과 음료 방울이 한 줄로 끝없이 흐르고, 국기를 누르면 그 나라가 된다.
 * 왼쪽에 고른 나라의 코드·카페인 하루 기준·브랜드, 아래에 둥근 다음 버튼. 고르는 즉시 저장된다([onCountry]).
 * 언어는 앱 안에서 바꾸지 않는다(iOS와 같음, 대표님 결정). 언어 단추는 휴대전화 설정으로 안내하는 시트를 띄우고,
 * 거기서 바꾸면 화면이 새 언어로 다시 그려진다.
 */
@Composable
internal fun LocaleCheck(country: MenuCountry, isMoving: Boolean, onCountry: (MenuCountry) -> Unit, onNext: () -> Unit) {
    val density = LocalDensity.current
    val context = LocalContext.current
    var isAskingLanguage by remember { mutableStateOf(false) }
    // 왼쪽 글 폭이 방울 열에 막혀 있어 아주 큰 글자에서는 제목이 열을 넘는다. 이 화면만 글자 상한을 둔다(iOS xxLarge).
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, MAX_FONT_SCALE))) {
        BoxWithConstraints(Modifier.fillMaxSize().background(AppColors.wall)) {
            val leftWidth = min(172.dp, maxWidth - CENTER_INSET - DIAMETER / 2 - 24.dp - 8.dp)
            DropColumn(
                selected = country,
                isMoving = isMoving,
                onPick = onCountry,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = CENTER_INSET - DIAMETER / 2 - 8.dp)
                    .width(DIAMETER + 16.dp)
                    .fillMaxHeight(),
            )
            // 좁은 화면·큰 글자(320dp, 영어·번체)에서는 왼쪽 글이 화면보다 길어진다. 넘칠 때만 스크롤되고,
            // 최소 높이를 화면 높이로 둬서 평소에는 weight 여백이 그대로 위아래를 나눈다.
            BoxWithConstraints(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(start = 24.dp, bottom = 8.dp)
                    .width(leftWidth)
                    .fillMaxHeight(),
            ) {
                Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight)) {
                    LanguageButton { isAskingLanguage = true }
                    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Kicker(stringResource(R.string.common_menu_country))
                        Text(stringResource(R.string.locale_where), style = AppFont.style(30.sp, FontWeight.ExtraBold, (-0.6).sp).copy(lineHeight = 39.sp))
                    }
                    Spacer(Modifier.height(24.dp))
                    Spacer(Modifier.weight(1f))
                    CountryPick(country, onCountry)
                    Spacer(Modifier.height(24.dp))
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.locale_change_later), style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel))
                    Box(
                        Modifier
                            .padding(top = 18.dp)
                            .size(64.dp)
                            .pressScale(onNext)
                            .background(AppColors.ink, CircleShape)
                            .semantics {
                                contentDescription = L10n.text(R.string.common_next)
                                role = Role.Button
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_arrow_forward), contentDescription = null, Modifier.size(26.dp), tint = AppColors.wall)
                    }
                }
            }
        }
    }
    if (isAskingLanguage) {
        LanguageSheet(
            onOpen = {
                isAskingLanguage = false
                openLanguageSettings(context)
            },
            onDismiss = { isAskingLanguage = false },
        )
    }
}

/** 고른 나라. TalkBack에서는 방울 열 대신 여기서 나라를 바꾼다. */
@Composable
private fun CountryPick(country: MenuCountry, onCountry: (MenuCountry) -> Unit) {
    val all = MenuCountry.entries
    val index = all.indexOf(country)
    val codeSize = with(LocalDensity.current) { 64.dp.toSp() }
    Column(
        Modifier.clearAndSetSemantics {
            contentDescription = L10n.text(R.string.common_menu_country)
            stateDescription = country.label
            customActions = listOf(
                CustomAccessibilityAction(L10n.text(R.string.locale_next_country)) { onCountry(all[(index + 1) % all.size]).let { true } },
                CustomAccessibilityAction(L10n.text(R.string.locale_previous_country)) { onCountry(all[(index + all.size - 1) % all.size]).let { true } },
            )
        },
    ) {
        // 테두리만 그린 나라 코드(iOS `OutlineText`). 이 숫자는 글자 크기 설정을 따르지 않는다.
        // iOS `.fixedSize()`처럼 좁은 화면에서도 줄을 바꾸지 않고 열 밖으로 넘겨 그린다.
        Text(
            country.code.uppercase(),
            Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
            softWrap = false,
            style = TextStyle(
                fontFamily = AppFont.numeral,
                fontSize = codeSize,
                color = AppColors.ink,
                drawStyle = Stroke(width = with(LocalDensity.current) { 2.5.dp.toPx() }),
            ),
        )
        Text(country.label, Modifier.padding(top = 10.dp), style = AppFont.style(17.sp, FontWeight.Bold, color = AppColors.ink))
        Text(
            stringResource(R.string.locale_caffeine_daily),
            Modifier.padding(top = 18.dp),
            style = AppFont.style(11.sp, FontWeight.SemiBold, 1.3.sp, AppColors.secondaryLabel),
        )
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                Amount.number(country.caffeineAdviceMg),
                Modifier.alignByBaseline(),
                style = TextStyle(fontFamily = AppFont.numeral, fontSize = 26.sp, color = AppColors.ink),
            )
            Text("mg", Modifier.alignByBaseline(), style = TextStyle(fontFamily = AppFont.numeral, fontSize = 13.sp, color = AppColors.ink))
        }
        Text(
            brands(country),
            Modifier.padding(top = 12.dp),
            style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(lineHeight = 17.sp),
        )
    }
}

/** 지금 앱이 쓰는 언어를 그 언어로 적는다. 읽지 못하는 언어로 떠도 자기 언어 이름은 알아본다. */
private val languageName: String
    get() = when (L10n.locale.language) {
        "ko" -> "한국어"
        "zh" -> "繁體中文"
        else -> "English"
    }

@Composable
private fun LanguageButton(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(top = 4.dp)
            .tapTarget()
            .pressScale(onClick)
            .semantics(mergeDescendants = true) { role = Role.Button },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(languageName, style = AppFont.style(14.sp, FontWeight.Bold, color = AppColors.ink))
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, Modifier.size(13.dp), tint = AppColors.ink)
    }
}

/** 언어는 앱 안에서 바꾸지 않는다. 휴대전화 설정으로 보낸다(iOS `LanguageSheet`). */
@Composable
private fun LanguageSheet(onOpen: () -> Unit, onDismiss: () -> Unit) {
    AppSheet(onDismiss = onDismiss, fullHeight = false) { close ->
        Column(Modifier.padding(horizontal = 24.dp).padding(top = 4.dp, bottom = 16.dp)) {
            Text(
                stringResource(R.string.locale_language_title),
                style = AppFont.style(22.sp, FontWeight.ExtraBold, (-0.4).sp, AppColors.ink).copy(lineHeight = 29.sp),
            )
            Text(
                stringResource(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) R.string.locale_language_path else R.string.locale_language_follows_phone),
                Modifier.padding(top = 10.dp),
                style = AppFont.style(14.sp, FontWeight.Normal, color = AppColors.secondaryLabel),
            )
            Box(
                Modifier
                    .padding(top = 22.dp)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .pressScale({ close(onOpen) })
                    .background(AppColors.ink, CircleShape)
                    .semantics(mergeDescendants = true) { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.locale_open_settings), style = AppText.cta.copy(color = Color.White), maxLines = 1)
            }
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .fillMaxWidth()
                    .tapTarget()
                    .pressScale({ close {} })
                    .semantics(mergeDescendants = true) { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.locale_keep_language), style = AppFont.style(14.sp, FontWeight.Medium, color = AppColors.ink.copy(alpha = 0.72f)))
            }
        }
    }
}

/** Android 13부터는 이 앱의 언어 화면, 그 아래는 앱별 언어가 없어 휴대전화 언어 화면을 연다. */
private fun openLanguageSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null))
    } else {
        Intent(Settings.ACTION_LOCALE_SETTINGS)
    }
    try {
        context.startActivity(intent)
    } catch (error: ActivityNotFoundException) {
        Log.w(TAG, "앱 언어 설정 화면이 없어 휴대전화 언어 설정을 연다", error)
        context.startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS))
    }
}

/** 그 나라 카탈로그의 앞쪽 브랜드(`data/catalog*.json` 표기 그대로). 한국은 셋만 적고 나머지는 "외". */
private fun brands(country: MenuCountry): String = when (country) {
    MenuCountry.KR -> L10n.text(R.string.locale_brands_more, "스타벅스 · 메가MGC커피 · 컴포즈커피")
    MenuCountry.US -> "Starbucks · Dutch Bros"
    MenuCountry.TW -> "cama café · 可不可熟成紅茶"
}

private sealed interface DropItem {
    data class Flag(val country: MenuCountry) : DropItem

    data class Drink(val image: Int) : DropItem
}

private val DROP_ITEMS = listOf(
    DropItem.Flag(MenuCountry.KR),
    DropItem.Drink(R.drawable.drop_matcha),
    DropItem.Flag(MenuCountry.US),
    DropItem.Drink(R.drawable.drop_mango),
    DropItem.Flag(MenuCountry.TW),
    DropItem.Drink(R.drawable.drop_grape),
)

private fun flagImage(country: MenuCountry): Int = when (country) {
    MenuCountry.KR -> R.drawable.flag_kr
    MenuCountry.US -> R.drawable.flag_us
    MenuCountry.TW -> R.drawable.flag_tw
}

private fun seconds(): Double = System.nanoTime() / 1e9

/**
 * 국기 방울과 음료 방울이 같은 크기로 한 줄에 서서 끝없이 위로 흐른다. 끌면 따라오고, 놓으면 손가락 속도 그대로
 * 관성으로 가다가 원래 흐르던 속도로 돌아온다(대표님 2026-11-06 "뚝 멈추면 애플 문법 아님").
 * 칸 번호로 위치를 바로 계산해서 감아 돌릴 필요가 없다. 위치·속도 단위는 dp, dp/초.
 */
@Composable
private fun DropColumn(selected: MenuCountry, isMoving: Boolean, onPick: (MenuCountry) -> Unit, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    var lastSelected by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (selected != lastSelected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        lastSelected = selected
    }
    val drift = if (isMoving) SPEED else 0f
    val currentDrift by rememberUpdatedState(drift)
    var anchorOffset by remember { mutableFloatStateOf(30f) }
    var anchorTime by remember { mutableDoubleStateOf(seconds()) }
    var anchorVelocity by remember { mutableFloatStateOf(drift) }
    var dragOffset by remember { mutableStateOf<Float?>(null) }
    // 동작 줄이기에서는 흐르지 않지만, 던진 관성은 스크롤처럼 끝까지 보여 준다.
    var isFlinging by remember { mutableStateOf(false) }
    var clock by remember { mutableDoubleStateOf(anchorTime) }
    val isRunning = isMoving || isFlinging
    LaunchedEffect(isRunning) {
        if (isRunning) while (true) withFrameNanos { clock = it / 1e9 }
    }
    LaunchedEffect(anchorTime) {
        if (!isFlinging) return@LaunchedEffect
        delay((DECAY * 6 * 1000).toLong())
        isFlinging = false
    }

    // 속도가 손가락 속도에서 흐르는 속도로 지수로 줄어든다: v(t) = drift + (v0 - drift)·e^(-t/τ). 위치는 그 적분.
    fun offset(now: Double): Float {
        dragOffset?.let { return it }
        val dt = maxOf(0.0, now - anchorTime)
        val settle = (DECAY * (1 - exp(-dt / DECAY))).toFloat()
        return anchorOffset + currentDrift * dt.toFloat() + (anchorVelocity - currentDrift) * settle
    }

    val density = LocalDensity.current.density
    BoxWithConstraints(
        modifier
            .clearAndSetSemantics {}
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                var base = 0f
                var moved = 0f
                fun release(velocity: Float) {
                    anchorOffset = dragOffset ?: anchorOffset
                    anchorTime = seconds()
                    // 손가락이 위로 가면(속도 < 0) 열도 위로 흐르는 쪽(+)이다.
                    anchorVelocity = (-velocity / density).coerceIn(-MAX_FLING, MAX_FLING)
                    dragOffset = null
                    isFlinging = true
                }
                detectVerticalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        base = offset(seconds())
                        moved = 0f
                        dragOffset = base
                    },
                    onVerticalDrag = { change, amount ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        moved += amount
                        dragOffset = base - moved / density
                        change.consume()
                    },
                    onDragEnd = { release(tracker.calculateVelocity().y) },
                    onDragCancel = { release(0f) },
                )
            },
    ) {
        val now = if (isRunning || dragOffset != null) clock else anchorTime
        val current = offset(now)
        val time = if (isMoving) clock else 0.0
        val first = floor(current / STEP).toInt() - 1
        val count = ceil(maxHeight.value / STEP).toInt() + 2
        for (slot in first until first + count) {
            val item = DROP_ITEMS[Math.floorMod(slot, DROP_ITEMS.size)]
            val period = 12 + (abs(slot) % 4) * 2.0
            val phase = sin(time * 2 * Math.PI / period + slot * 1.3).toFloat()
            Drop(item, selected, phase, onPick, Modifier.align(Alignment.TopCenter).offset(y = (slot * STEP - current).dp - 2.5.dp * phase))
        }
    }
}

/** 국기 방울은 모양이 살짝 출렁이고(가로세로가 엇갈려 늘었다 줄었다), 음료 방울은 원래 공 그림이라 위아래로만 뜬다. */
@Composable
private fun Drop(item: DropItem, selected: MenuCountry, phase: Float, onPick: (MenuCountry) -> Unit, modifier: Modifier) {
    when (item) {
        is DropItem.Flag -> {
            val isSelected = item.country == selected
            val ink = AppColors.ink
            Box(
                modifier
                    .size(DIAMETER)
                    .drawWithContent {
                        drawContent()
                        // 방울과 3dp 띄운 3dp 먹색 테두리.
                        if (isSelected) drawCircle(ink, radius = size.minDimension / 2 + 4.5.dp.toPx(), style = Stroke(3.dp.toPx()))
                    }
                    .selectable(isSelected, interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        onPick(item.country)
                    },
            ) {
                Image(
                    painterResource(flagImage(item.country)),
                    contentDescription = null,
                    Modifier
                        .size(DIAMETER)
                        .graphicsLayer {
                            scaleX = 1 + 0.018f * phase
                            scaleY = 1 - 0.018f * phase
                        }
                        .clip(CircleShape)
                        .border(1.5.dp, AppColors.ink.copy(alpha = 0.12f), CircleShape),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        is DropItem.Drink -> Image(painterResource(item.image), contentDescription = null, modifier.size(DIAMETER), contentScale = ContentScale.Fit)
    }
}

private const val TAG = "locale"
private const val MAX_FONT_SCALE = 1.35f
private val DIAMETER = 108.dp
private val CENTER_INSET = 126.dp
private const val STEP = 130f
private const val SPEED = 22f

/** 감속 시간상수. iOS UIScrollView 기본 감속(1ms마다 0.998배)과 같다: -1/ln(0.998) ≈ 0.5초. */
private const val DECAY = 0.5
private const val MAX_FLING = 5000f
