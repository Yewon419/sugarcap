package com.sugarcap.app.brand

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.catalog.Brand
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.Kicker
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.rowPress
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.CaptionNote
import com.sugarcap.app.today.CoachMark
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.DrinkFigure
import com.sugarcap.app.today.DrinkLine
import com.sugarcap.app.today.DrinkTutorialStep
import com.sugarcap.app.today.LocalDrinkTutorial
import com.sugarcap.app.today.LocalRecordCup
import com.sugarcap.app.today.LocalTrackedSides
import com.sugarcap.app.today.PillButton
import com.sugarcap.app.today.SearchField
import java.text.NumberFormat

private val ALL_CATEGORY: String get() = L10n.text(R.string.brand_all)

/** 이보다 메뉴가 많으면(편의점) 전체 목록·분류 칩 대신 검색부터 보여 준다. 카페 최대는 빽다방 296개. */
private const val SEARCH_FIRST_THRESHOLD = 1000

/** 검색 우선 브랜드에서 한 번에 그리는 결과 수. 넘치면 더 입력하라고 안내한다. */
private const val SEARCH_FIRST_LIMIT = 100

/**
 * 브랜드 메뉴(SPEC §4.2). iOS SugarCap/Sources/Brand/BrandMenuView.swift. 오늘 화면 위로 밀려 들어오고, "추가"하면 오늘로 돌아간다.
 * 소제목(잔 기준 안내) → 큰 브랜드 이름 → 검색 → 분류 칩 → 메뉴 줄. 메뉴를 누르면 영향 미리보기 패널이 뜬다.
 * `menuQuery`는 기록 시트에서 "브랜드 + 메뉴"로 쳐서 들어올 때 검색 칸에 미리 넣는 말이다.
 */
@Composable
fun BrandMenuScreen(
    brand: Brand,
    catalog: CatalogIndex,
    todayTotals: DayTotals,
    limits: DailyLimits,
    menuQuery: String,
    onBack: () -> Unit,
    onAdd: (ServingSelection) -> Unit,
    onManualEntry: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf(menuQuery) }
    // null = 전체. 문구로 저장하면 언어를 바꿔 다시 그릴 때 "전체"가 어느 분류와도 안 맞는다.
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var panelDrink by remember { mutableStateOf<Drink?>(null) }
    // 첫 기록 안내에서 밝힐 맨 위 음료 줄(창 좌표).
    var firstDrinkFrame by remember { mutableStateOf(Rect.Zero) }
    val tutorial = LocalDrinkTutorial.current
    val recordCup = LocalRecordCup.current
    val tracked = LocalTrackedSides.current
    val focus = LocalFocusManager.current
    val drinks = catalog.drinks(brand.id)
    val isSearchFirst = drinks.size > SEARCH_FIRST_THRESHOLD

    fun results(): List<Drink> {
        val parsed = DrinkQuery(query)
        val found = catalog.drinks(brand.id, parsed)
        val inCategory = if (category == null) found else found.filter { it.category == category }
        // 검색 중에는 이름 순위를 그대로 둔다.
        return if (parsed.isEmpty) CupSide.leading(inCategory, recordCup, tracked) else inCategory
    }

    // 브랜드 잔 기준 안내가 짧으면 소제목으로, 길면 메뉴 수로(길면 줄이 넘친다).
    val note = brand.shownServingNote
    val kicker = if (note != null && note.length <= 20) note else menuCount(drinks.size)

    // 안내 중에는 뒤로 가기를 숨기고 막아 안내 밖으로 못 나가게 한다(iOS `navigationBarBackButtonHidden`).
    BackHandler(enabled = tutorial != null) {}
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(AppColors.wall).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Box(
                Modifier.padding(start = 8.dp).tapTarget().then(if (tutorial == null) Modifier.pressScale(onBack) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (tutorial == null) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        contentDescription = stringResource(R.string.common_back),
                        Modifier.size(28.dp).graphicsLayer { scaleX = -1f },
                        tint = AppColors.accent,
                    )
                }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
                item {
                    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 2.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Kicker(kicker)
                        Text(
                            brand.name,
                            Modifier.semantics { heading() },
                            style = AppFont.style(34.sp, FontWeight.Bold, (-0.7).sp),
                        )
                    }
                }
                item {
                    SearchField(
                        prompt = if (isSearchFirst) stringResource(R.string.brand_search_product) else stringResource(R.string.brand_search_menu),
                        text = query,
                        onText = { query = it },
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                    )
                }
                if (isSearchFirst) {
                    if (DrinkQuery(query).isEmpty) {
                        item { CaptionNote(stringResource(R.string.brand_search_hint)) }
                    } else {
                        val found = results()
                        menuList(found.take(SEARCH_FIRST_LIMIT), onManualEntry) { focus.clearFocus(); panelDrink = it }
                        if (found.size > SEARCH_FIRST_LIMIT) {
                            item {
                                val total = NumberFormat.getIntegerInstance().format(found.size)
                                CaptionNote(stringResource(R.string.brand_search_limited, total, SEARCH_FIRST_LIMIT))
                            }
                        }
                    }
                } else {
                    item { Chips(listOf(ALL_CATEGORY) + catalog.categories(brand.id), category ?: ALL_CATEGORY) { category = it.takeUnless { it == ALL_CATEGORY } } }
                    menuList(results(), onManualEntry, onFirstFrame = { firstDrinkFrame = it }) { focus.clearFocus(); panelDrink = it }
                }
            }
        }
        // 첫 기록 안내: 맨 위 음료만 밝힌다.
        val first = if (tutorial == DrinkTutorialStep.RECORD && panelDrink == null) results().firstOrNull() else null
        if (first != null) {
            CoachMark(firstDrinkFrame, stringResource(R.string.brand_tap_drink), onTap = { panelDrink = first })
        }
    }

    panelDrink?.let { drink ->
        ServingPanel(drink, brand, todayTotals, limits, onDismiss = { panelDrink = null }) { selection ->
            // 패널을 먼저 닫고 기록한다. 기록하면 오늘로 돌아간다(§4.2).
            onAdd(selection)
        }
    }
}

private fun LazyListScope.menuList(
    found: List<Drink>,
    onManualEntry: () -> Unit,
    onFirstFrame: (Rect) -> Unit = {},
    onDrink: (Drink) -> Unit,
) {
    if (found.isEmpty()) {
        item {
            Column {
                CaptionNote(stringResource(R.string.brand_no_match))
                PillButton(stringResource(R.string.common_manual_entry), onManualEntry, Modifier.padding(horizontal = 24.dp))
            }
        }
        return
    }
    items(found, key = { it.id }) { drink ->
        val frame = if (drink == found.first()) Modifier.onGloballyPositioned { onFirstFrame(it.boundsInWindow()) } else Modifier
        MenuRow(drink, meta(drink), frame) { onDrink(drink) }
    }
}

/** 메뉴 한 줄. 목록 수치는 첫 serving 기준이다(§4.2). */
@Composable
fun MenuRow(drink: Drink, meta: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val first = drink.servings.firstOrNull()
    DrinkLine(
        title = drink.name,
        meta = meta,
        figure = { alignment ->
            DrinkFigure(
                name = drink.name,
                sugarG = first?.sugarG,
                caffeineMg = first?.let { it.caffeineVariants.firstOrNull()?.caffeineMg ?: it.caffeineMg },
                alignment = alignment,
                caffeineRange = first?.caffeineRange,
                estimated = first?.isEstimated == true,
                estimatedOnly = first?.estimatedOnly,
            )
        },
        liquid = drink.liquid,
        modifier = modifier.rowPress(onClick),
    )
}

/** 온도 · 첫 사이즈. */
private fun meta(drink: Drink): String =
    listOfNotNull(drink.temperatureLabel, drink.servings.firstOrNull()?.let { displaySize(it.sizeLabel) }).filter { it.isNotEmpty() }.joinToString(" · ")

@Composable
private fun Chips(names: List<String>, selected: String, onSelect: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    LazyRow(
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(names, key = { it }) { name ->
            val isOn = name == selected
            Box(
                Modifier
                    .heightIn(min = 32.dp)
                    .background(if (isOn) AppColors.accent else AppColors.tertiaryFill, CircleShape)
                    .pressScale({
                        if (!isOn) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(name)
                    })
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(name, style = AppFont.style(14.sp, FontWeight.Medium, color = if (isOn) Color.White else AppColors.label))
            }
        }
    }
}
