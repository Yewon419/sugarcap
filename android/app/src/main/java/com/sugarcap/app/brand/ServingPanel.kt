package com.sugarcap.app.brand

import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.catalog.Brand
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.Kicker
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.Amount
import com.sugarcap.app.today.AppSheet
import com.sugarcap.app.today.CupCrop
import com.sugarcap.app.today.CupImages
import com.sugarcap.app.today.CupLevel
import com.sugarcap.app.today.CoachMark
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.DrinkTutorialStep
import com.sugarcap.app.today.HeaderAction
import com.sugarcap.app.today.LocalDrinkTutorial
import com.sugarcap.app.today.LocalRecordCup
import com.sugarcap.app.today.LocalTrackedSides

/**
 * 영향 미리보기 패널(SPEC §4.2). iOS SugarCap/Sources/Brand/ServingPanel.swift.
 * 사이즈·원두 → "마시면 남는 당/카페인"(지금 → 마신 뒤, 컵 전후 사진) → 수량 + 추가.
 * 사이즈는 사이즈 선택 브랜드만, 원두는 원두 선택지가 있는 메뉴만 나온다.
 */
@Composable
fun ServingPanel(
    drink: Drink,
    brand: Brand,
    todayTotals: DayTotals,
    limits: DailyLimits,
    onDismiss: () -> Unit,
    onAdd: (ServingSelection) -> Unit,
) {
    var selection by remember(drink.id) { mutableStateOf(ServingSelection(drink)) }
    // 첫 기록 안내에서 밝힐 추가 버튼(창 좌표)과 맨 아래 안내 끝. 안내 글을 패널 내용 대신 그 아래 빈 자리에 둔다.
    var addFrame by remember { mutableStateOf(Rect.Zero) }
    var noteBottom by remember { mutableStateOf<Float?>(null) }
    val tutorial = LocalDrinkTutorial.current
    val density = LocalDensity.current
    val coach: (@Composable (close: (then: () -> Unit) -> Unit) -> Unit)? = if (tutorial != null) {
        { close ->
            if (tutorial == DrinkTutorialStep.RECORD) {
                val inset = with(density) { 6.dp.toPx() }
                CoachMark(
                    if (addFrame == Rect.Zero) Rect.Zero else addFrame.inflate(inset),
                    stringResource(R.string.serving_tap_add),
                    onTap = { close { onAdd(selection) } },
                    textTop = noteBottom?.let { it + with(density) { 24.dp.toPx() } },
                )
            }
        }
    } else {
        null
    }
    // 반쯤 펼친 상태로 열면 좁은 화면·큰 글자에서 추가 버튼이 화면 밖에 남고, 안내 중엔 시트를 끌 수도 없다.
    // 내용 높이만큼 열고, 넘치면 위쪽만 스크롤해서 수량·추가 줄은 늘 보이게 둔다.
    AppSheet(onDismiss = onDismiss, fullHeight = true, coach = coach) { close ->
        Column(
            Modifier
                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.Top) {
                    // 고른 메뉴만 천천히 출렁인다(목록 썸네일은 정지, SPEC §9.7).
                    LiquidBadge(drink.liquid, size = 56.dp, isFlowing = true)
                    Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Kicker(kicker(selection))
                        Text(drink.name, style = AppFont.style(24.sp, FontWeight.Bold, (-0.5).sp))
                    }
                    Spacer(Modifier.size(8.dp))
                    Box(Modifier.tapTarget().pressScale({ close {} }), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.common_close), style = AppFont.style(15.sp, FontWeight.Normal))
                    }
                }

                if (drink.servings.size > 1) {
                    Segments(drink.servings.map { it.sizeLabel }, selection.servingIndex) { selection = selection.withServing(it) }
                }
                val variants = selection.serving.caffeineVariants
                if (variants.isNotEmpty()) {
                    Segments(variants.map { it.label }, selection.variantIndex) { selection = selection.withVariant(it) }
                }

                Impact(selection, todayTotals, limits, Modifier.padding(vertical = 20.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                QuantityStepper(selection) { selection = it }
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .onGloballyPositioned { addFrame = it.boundsInWindow() }
                        .pressScale({ close { onAdd(selection) } })
                        .background(AppColors.accent, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.common_add), style = AppText.cta.copy(color = Color.White), maxLines = 1)
                }
            }

            brand.shownServingNote?.let { note ->
                Text(
                    note,
                    Modifier.padding(top = 12.dp).onGloballyPositioned { noteBottom = it.boundsInWindow().bottom },
                    style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel),
                )
            }
            // 안내 글이 들어갈 자리(iOS는 패널이 중간 높이로 떠서 아래가 비어 있다).
            if (tutorial != null) Spacer(Modifier.height(COACH_TEXT_ROOM))
        }
    }
}

private val COACH_TEXT_ROOM = 72.dp

private fun kicker(selection: ServingSelection): String {
    val size = selection.serving.sizeLabel.takeIf { it != "기본" }
    val parts = listOfNotNull(selection.drink.temperatureLabel, size)
    return if (parts.isEmpty()) L10n.text(R.string.common_menu) else parts.joinToString(" · ")
}

@Composable
private fun Segments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selected,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = AppColors.accent,
                    activeContentColor = Color.White,
                    activeBorderColor = AppColors.accent,
                    inactiveContainerColor = Color.Transparent,
                    inactiveContentColor = AppColors.label,
                    inactiveBorderColor = AppColors.separator,
                ),
                icon = {},
                label = { Text(label, style = AppFont.style(13.sp, FontWeight.Medium), maxLines = 1) },
            )
        }
    }
}

/**
 * 마시면 남는 양. 음료의 대표 면(`ServingSelection.primarySide`)으로 보여 준다. 카페라떼는 카페인 컵, 딸기라떼는 당 컵.
 * 카페인 컵에서 연 기록이면 늘 카페인 컵(`CupSide.shown`).
 */
@Composable
private fun Impact(selection: ServingSelection, todayTotals: DayTotals, limits: DailyLimits, modifier: Modifier) {
    val tracked = LocalTrackedSides.current
    val side = CupSide.shown(LocalRecordCup.current, selection.primarySide, tracked)
    val other = side.other
    val limit = side.limit(limits)
    val amount = selection.amount(side)
    val beforeLeft = side.remaining(todayTotals)
    val afterUsed = side.used(todayTotals) + (amount ?: 0.0)
    val afterLeft = maxOf(0.0, limit - afterUsed)
    val afterOver = maxOf(0.0, afterUsed - limit)
    val otherAfter = maxOf(0.0, other.limit(limits) - other.used(todayTotals) - (selection.amount(other) ?: 0.0))
    val note = when {
        amount == null -> stringResource(R.string.serving_undisclosed, side.label)
        afterOver > 0 -> stringResource(R.string.serving_goes_over, Amount.number(afterOver), side.unit)
        selection.serving.isEstimated(side) -> stringResource(R.string.serving_this_cup_estimate, side.label, Amount.number(amount), side.unit)
        else -> stringResource(R.string.serving_this_cup, side.label, Amount.number(amount), side.unit)
    }
    val small = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(textAlign = TextAlign.Center)
    val big = AppFont.style(36.sp, FontWeight.Bold, (-1.2f / 36f).em).copy(fontFeatureSettings = AppFont.TABULAR, color = AppColors.label)

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ImpactCup(side, CupLevel.step(remaining = beforeLeft, limit = limit))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Kicker(stringResource(R.string.serving_left_after, side.label))
            // iOS lineLimit(1) + minimumScaleFactor(0.6). 화살표·단위는 em이라 큰 숫자와 같이 줄어든다.
            // 최소는 iOS 0.6(21.6sp) 대신 아래 설명 글씨(12sp)다. 320dp·글자 1.5배에서 가운데 칸이 약 107dp라 0.6이면 잘린다.
            val figures = buildAnnotatedString {
                append(Amount.number(beforeLeft))
                withStyle(SpanStyle(fontSize = (22f / 36f).em, fontWeight = FontWeight.Medium, color = AppColors.secondaryLabel, letterSpacing = 0.em)) {
                    append(" → ")
                }
                append(Amount.number(afterLeft))
                withStyle(SpanStyle(fontSize = (15f / 36f).em, fontWeight = FontWeight.Medium, letterSpacing = 0.em)) {
                    append(" ${side.unit}")
                }
            }
            BasicText(
                figures,
                style = big,
                maxLines = 1,
                softWrap = false,
                // 줄인 크기가 칸 폭에 딱 맞으면 끝 글자(mg의 g) 잉크가 칸 경계에서 1~2px 잘린다. 오른쪽 컵까지 12dp 틈이 있어 넘겨 그린다.
                overflow = TextOverflow.Visible,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 36.sp),
            )
            Text(keepUnit(note), style = small)
            val range = selection.serving.caffeineRange
            val bound = selection.serving.caffeineMg
            if (range != null && bound != null && CupSide.CAFFEINE in tracked) {
                Text(keepUnit(stringResource(R.string.serving_caffeine_range, range.numbers, Amount.number(bound))), style = small)
            }
            if (other in tracked) {
                val otherAmount = selection.amount(other)
                val line = if (otherAmount != null && selection.serving.isEstimated(other)) {
                    stringResource(
                        R.string.serving_other_estimate_left,
                        other.label, Amount.number(otherAmount), other.unit, Amount.number(otherAfter), other.unit,
                    )
                } else {
                    stringResource(R.string.serving_other_left, other.label, Amount.number(otherAfter), other.unit)
                }
                Text(keepUnit(line), style = small)
            }
        }
        ImpactCup(side, CupLevel.step(remaining = afterLeft, limit = limit))
    }
}

/** 좁은 칸에서 "20 g"가 숫자와 단위로 갈려 줄바꿈되지 않게 사이 공백을 줄바꿈 없는 공백으로 바꾼다. 문구 원본(xcstrings)은 iOS와 함께 쓰므로 여기서만 바꾼다. */
private fun keepUnit(text: String): String = text.replace(Regex("(\\d) (?=m?g(?![A-Za-z]))"), "$1 ")

/** 컵 한 장(패널 좌우). 오늘 화면과 같은 사진을 작게, 바닥 기준으로 자른다. */
@Composable
private fun ImpactCup(side: CupSide, step: Int) {
    Box(
        Modifier
            .size(width = 74.dp, height = 110.dp)
            // iOS는 반투명 시트 위 벽색 카드다. 여기 시트 바탕이 벽색이라 흰 카드로 구분한다.
            .background(Color.White, RoundedCornerShape(14.dp))
            .padding(vertical = 6.dp),
    ) {
        CupCrop(CupImages.cutout(side.defaultCupSetId, step), Modifier.fillMaxSize())
    }
}

/** − 수량 + . 1잔에서 한 칸 더 내리면 반 잔(½)이고, 그 아래로는 내려가지 않는다. */
@Composable
fun QuantityStepper(selection: ServingSelection, onChange: (ServingSelection) -> Unit) {
    val haptic = LocalHapticFeedback.current
    fun change(next: ServingSelection) {
        if (next.cups != selection.cups) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onChange(next)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StepButton(
            R.drawable.ic_remove,
            if (selection.quantity == 1) stringResource(R.string.serving_to_half) else stringResource(R.string.serving_minus_one),
            selection.canStepDown,
        ) { change(selection.steppedDown()) }
        val value = if (selection.isHalf) "½" else "${selection.quantity}"
        Text(
            value,
            Modifier
                .defaultMinSize(minWidth = 18.dp)
                .semantics { contentDescription = if (selection.isHalf) L10n.text(R.string.serving_half) else L10n.plural(R.plurals.serving_cups, selection.quantity, selection.quantity) },
            style = AppFont.style(17.sp, FontWeight.Bold).copy(fontFeatureSettings = AppFont.TABULAR, textAlign = TextAlign.Center),
        )
        StepButton(R.drawable.ic_add, if (selection.isHalf) stringResource(R.string.serving_to_one) else stringResource(R.string.serving_plus_one), selection.canStepUp) {
            change(selection.steppedUp())
        }
    }
}

@Composable
private fun StepButton(icon: Int, label: String, enabled: Boolean, action: () -> Unit) {
    Box(Modifier.tapTarget().pressScale(action, enabled).alpha(if (enabled) 1f else 0.35f), contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp).background(AppColors.tertiaryFill, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = label, Modifier.size(18.dp), tint = AppColors.label)
        }
    }
}
