package com.sugarcap.app.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.brand.displaySize
import com.sugarcap.app.brand.liquid
import com.sugarcap.app.brand.liquidFill
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayMath
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.model.Entry
import com.sugarcap.app.shared.L10n
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * 하루 기록 시트(SPEC §4.2). iOS SugarCap/Sources/Today/DayLogSheet.swift. 오늘 화면 큰 숫자를 누르면 열린다.
 * 합계(당·카페인, 하루 기준 대비) → 기록 줄. "편집"을 누르면 줄 앞에 지우기 버튼이 나온다.
 * 지난날 보기·음료 추가는 2차(추이·먹이기)와 함께 붙인다.
 */
@Composable
fun DayLogSheet(
    /** 그날 기록, 최신순. */
    entries: List<Entry>,
    limits: DailyLimits,
    /** 기록 줄 썸네일 색을 찾는 데만 쓴다. */
    catalog: CatalogIndex,
    zone: ZoneId,
    onDismiss: () -> Unit,
    onDelete: (Entry) -> Unit,
) {
    var isEditing by rememberSaveable { mutableStateOf(false) }
    // 첫 기록 안내에서 밝힐 자리(창 좌표): 편집 버튼 → 맨 위 줄 지우기 → 닫기. 안내 글은 합계 숫자 대신 기록 줄 끝 아래 빈 자리에 둔다.
    val tutorial = LocalDrinkTutorial.current
    var editFrame by remember { mutableStateOf(Rect.Zero) }
    var deleteFrame by remember { mutableStateOf(Rect.Zero) }
    var closeFrame by remember { mutableStateOf(Rect.Zero) }
    var listEnd by remember { mutableStateOf<Float?>(null) }
    val density = LocalDensity.current
    LaunchedEffect(entries.isEmpty()) { if (entries.isEmpty()) isEditing = false }
    val totals = DayMath.totals(entries.map { it.consumption }, limits)
    val tracked = LocalTrackedSides.current
    val title = if (entries.isEmpty()) stringResource(R.string.day_log_title) else pluralStringResource(R.plurals.day_log_title_count, entries.size, stringResource(R.string.day_log_title), entries.size)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(L10n.locale).withZone(zone)

    val coach: (@Composable (close: (then: () -> Unit) -> Unit) -> Unit)? = if (tutorial != null) {
        { close ->
            val textTop = listEnd?.let { it + with(density) { 16.dp.toPx() } }
            val first = entries.firstOrNull()
            when {
                tutorial == DrinkTutorialStep.LOG && !isEditing ->
                    CoachMark(editFrame, stringResource(R.string.day_log_tap_edit), onTap = { isEditing = true }, textTop = textTop)
                tutorial == DrinkTutorialStep.LOG && first != null ->
                    CoachMark(deleteFrame, stringResource(R.string.day_log_tap_red), onTap = { onDelete(first) }, radius = 22.dp, textTop = textTop)
                tutorial == DrinkTutorialStep.CLOSE ->
                    CoachMark(closeFrame, stringResource(R.string.day_log_tap_close), onTap = { close {} }, textTop = textTop)
            }
        }
    } else {
        null
    }

    AppSheet(onDismiss = onDismiss, fullHeight = true, coach = coach) { close ->
        Column(Modifier.fillMaxHeight()) {
            SheetHeader(title) {
                if (entries.isNotEmpty()) {
                    HeaderAction(
                        if (isEditing) stringResource(R.string.common_done) else stringResource(R.string.common_edit),
                        { isEditing = !isEditing },
                        modifier = Modifier.onGloballyPositioned { editFrame = it.boundsInWindow() },
                    )
                }
                HeaderAction(stringResource(R.string.common_close), { close {} }, modifier = Modifier.onGloballyPositioned { closeFrame = it.boundsInWindow() })
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 40.dp)) {
                item(key = "figures") {
                    Column {
                        FlowRow(
                            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            // 끈 면(설정 "기록할 것")은 합계도 숨긴다.
                            for (side in CupSide.entries) if (side in tracked) Figure(totals, side, limits)
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = AppColors.separator)
                    }
                }
                if (entries.isEmpty()) {
                    item(key = "empty") {
                        CaptionNote(stringResource(R.string.day_log_empty), Modifier.padding(top = 8.dp))
                    }
                } else {
                    items(entries, key = { it.id }) { entry ->
                        Row(Modifier.animateItem(fadeInSpec = tween(220), fadeOutSpec = tween(220), placementSpec = tween(220))) {
                            val onFrame: ((Rect) -> Unit)? = if (entry == entries.first()) ({ deleteFrame = it }) else null
                            EntryRow(entry, catalog, time, isEditing, onFrame) { onDelete(entry) }
                        }
                    }
                    if (isEditing) {
                        item(key = "edit-note") {
                            CaptionNote(stringResource(R.string.day_log_refill), Modifier.padding(top = 6.dp).animateItem())
                        }
                    }
                }
                if (tutorial != null) {
                    item(key = "end") {
                        DisposableEffect(Unit) { onDispose { listEnd = null } }
                        Spacer(Modifier.fillMaxWidth().onGloballyPositioned { listEnd = it.positionInWindow().y })
                    }
                }
            }
        }
    }
}

@Composable
private fun Figure(totals: DayTotals, side: CupSide, limits: DailyLimits) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                Amount.number(side.used(totals)),
                Modifier.alignByBaseline(),
                style = AppFont.style(40.sp, FontWeight.Bold, (-1.6).sp).copy(fontFeatureSettings = AppFont.TABULAR),
            )
            Text(
                side.unit,
                Modifier.padding(start = 3.dp).alignByBaseline().alpha(0.85f),
                style = AppFont.style(17.sp, FontWeight.Medium),
            )
        }
        Text(
            stringResource(R.string.day_log_side_limit, side.label, Amount.number(side.limit(limits)), side.unit),
            style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel),
        )
    }
}

@Composable
private fun EntryRow(
    entry: Entry,
    catalog: CatalogIndex,
    time: DateTimeFormatter,
    isEditing: Boolean,
    onDeleteFrame: ((Rect) -> Unit)?,
    onDelete: () -> Unit,
) {
    val name = when {
        entry.halfCup -> "${entry.drinkName} ×½"
        entry.quantity > 1 -> "${entry.drinkName} ×${entry.quantity}"
        else -> entry.drinkName
    }
    val size = listOfNotNull(displaySize(entry.sizeLabel), entry.variantLabel).filter { it.isNotEmpty() }.joinToString(" ")
    val meta = listOf(time.format(entry.loggedAt), entry.brandName, size).filter { it.isNotEmpty() }.joinToString(" · ")
    // 직접 입력 기록(servingId 없음)이나 카탈로그에서 빠진 메뉴는 기본색 원.
    val liquid = entry.servingId?.let(catalog::drink)?.liquid ?: liquidFill(null)
    DrinkLine(
        title = name,
        meta = meta,
        figure = { alignment ->
            DrinkFigure(
                entry.drinkName, entry.sugarG, entry.caffeineMg, alignment,
                estimated = entry.estimated, estimatedOnly = entry.estimatedOnlySide,
            )
        },
        liquid = liquid,
        leading = {
            AnimatedVisibility(
                isEditing,
                enter = scaleIn(tween(180), initialScale = 0.6f) + fadeIn(tween(180)),
                exit = scaleOut(tween(180), targetScale = 0.6f) + fadeOut(tween(180)),
            ) {
                Box(
                    Modifier
                        .then(if (onDeleteFrame != null) Modifier.onGloballyPositioned { onDeleteFrame(it.boundsInWindow()) } else Modifier)
                        .tapTarget()
                        .pressScale(onDelete),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(24.dp).background(AppColors.destructive, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.day_log_delete, name), Modifier.size(16.dp), tint = Color.White)
                    }
                }
            }
        },
    )
}
