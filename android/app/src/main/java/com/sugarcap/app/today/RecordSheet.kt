package com.sugarcap.app.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.brand.BrandBadge
import com.sugarcap.app.brand.DrinkQuery
import com.sugarcap.app.brand.MenuRow
import com.sugarcap.app.brand.ServingPanel
import com.sugarcap.app.brand.ServingSelection
import com.sugarcap.app.brand.displaySize
import com.sugarcap.app.brand.menuCount
import com.sugarcap.app.brand.temperatureLabel
import com.sugarcap.app.catalog.Brand
import com.sugarcap.app.catalog.BrandMatch
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.pressScale

/** 기록 시트 검색에서 한 브랜드 안 메뉴를 몇 개까지 그리나. */
private const val SCOPED_LIMIT = 60

/**
 * 기록 시트(SPEC §4.2). iOS SugarCap/Sources/Today/RecordSheet.swift. `+` 버튼이 연다.
 * 검색 먼저 → 브랜드 격자(+ 직접 입력). 즐겨찾기·최근 음료 칸은 2차 출시 범위라 아직 없다.
 * 보기·지우기는 하루 기록 시트에서 한다. 오늘 기록이 있으면 제목이 그 시트로 가는 버튼이 된다.
 */
@Composable
fun RecordSheet(
    catalog: CatalogIndex,
    todayTotals: DayTotals,
    limits: DailyLimits,
    todayCount: Int,
    onDismiss: () -> Unit,
    onBrand: (brandId: String, menuQuery: String) -> Unit,
    onManualEntry: () -> Unit,
    onAdd: (ServingSelection, Brand) -> Unit,
    onTodayLog: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var panelDrink by remember { mutableStateOf<Drink?>(null) }
    // 첫 기록 안내에서 밝힐 첫 브랜드 칸(창 좌표).
    var firstBrandFrame by remember { mutableStateOf(Rect.Zero) }
    // 큰 글자에서는 칸이 한 줄에 하나라 첫 칸 바로 아래에 다른 칸이 온다. 안내 글은 격자 아래에 둔다.
    var gridBottom by remember { mutableStateOf<Float?>(null) }
    val tutorial = LocalDrinkTutorial.current
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    LaunchedEffect(query.isBlank()) { listState.scrollToItem(0) }

    // 첫 기록 안내: 연습용 브랜드 칸만 밝힌다.
    val firstBrand = catalog.catalog.brands.firstOrNull()
    val coach: (@Composable (close: (then: () -> Unit) -> Unit) -> Unit)? = if (tutorial != null && firstBrand != null) {
        { close ->
            if (tutorial == DrinkTutorialStep.RECORD) {
                CoachMark(
                    firstBrandFrame,
                    stringResource(R.string.record_tap_brand),
                    onTap = { close { onBrand(firstBrand.id, "") } },
                    textTop = gridBottom?.let { it + with(density) { 24.dp.toPx() } },
                )
            }
        }
    } else {
        null
    }
    AppSheet(onDismiss = onDismiss, fullHeight = true, coach = coach) { close ->
        Column(Modifier.fillMaxHeight().imePadding()) {
            val closeAction: @Composable RowScope.() -> Unit = {
                HeaderAction(stringResource(R.string.common_close), { close {} })
            }
            if (todayCount > 0) {
                SheetHeader(pluralStringResource(R.plurals.day_log_title_count, todayCount, stringResource(R.string.day_log_title), todayCount), onTitle = { close(onTodayLog) }, actions = closeAction)
            } else {
                SheetHeader(stringResource(R.string.record_title), actions = closeAction)
            }
            SearchField(
                prompt = stringResource(R.string.record_search_hint),
                text = query,
                onText = { query = it },
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
                prominent = true,
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = listState, contentPadding = PaddingValues(bottom = 40.dp)) {
                if (query.isBlank()) {
                    brandGrid(
                        catalog,
                        onBrand = { close { onBrand(it, "") } },
                        onManualEntry = { close(onManualEntry) },
                        onFirstFrame = { firstBrandFrame = it },
                        onGridBottom = { gridBottom = it },
                    )
                } else {
                    searchResults(
                        catalog,
                        query,
                        onBrand = { match -> close { onBrand(match.brand.id, match.menuQuery) } },
                        onDrink = { focus.clearFocus(); panelDrink = it },
                        onManualEntry = { close(onManualEntry) },
                    )
                }
            }
        }

        panelDrink?.let { drink ->
            val brand = catalog.brand(drink.brandId) ?: return@let
            ServingPanel(drink, catalog.shownServingNote(brand.id), todayTotals, limits, onDismiss = { panelDrink = null }) { selection ->
                close { onAdd(selection, brand) }
            }
        }
    }
}

private fun LazyListScope.brandGrid(
    catalog: CatalogIndex,
    onBrand: (String) -> Unit,
    onManualEntry: () -> Unit,
    onFirstFrame: (Rect) -> Unit,
    onGridBottom: (Float) -> Unit,
) {
    item { SectionKicker(stringResource(R.string.common_brand), topPadding = 6.dp) }
    val cards: List<Brand?> = catalog.catalog.brands + listOf(null)
    // 큰 글자에서는 한 줄에 하나.
    item(key = "grid") {
        val columns = if (isLargeText()) 1 else 2
        Column(
            Modifier.padding(horizontal = 20.dp).onGloballyPositioned { onGridBottom(it.boundsInWindow().bottom) },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (row in cards.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (brand in row) {
                        val isFirst = brand != null && brand == cards.first()
                        Box(Modifier.weight(1f).then(if (isFirst) Modifier.onGloballyPositioned { onFirstFrame(it.boundsInWindow()) } else Modifier)) {
                            if (brand == null) {
                                BrandCard(stringResource(R.string.record_manual_plus), stringResource(R.string.record_manual_note), brand = null, onClick = onManualEntry)
                            } else {
                                BrandCard(brand.name, menuCount(catalog.drinks(brand.id).size), brand) { onBrand(brand.id) }
                            }
                        }
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 브랜드 카드: 왼쪽 배지 + 이름·메뉴 수. 직접 입력 칸은 배지 없이 점선. */
@Composable
private fun BrandCard(name: String, detail: String, brand: Brand?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val surface = if (brand == null) {
        Modifier.drawBehind {
            drawRoundRect(
                AppColors.separator,
                cornerRadius = CornerRadius(16.dp.toPx()),
                style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
            )
        }
    } else {
        Modifier.background(Color.White.copy(alpha = 0.72f), shape).border(1.dp, Color.White.copy(alpha = 0.95f), shape)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 86.dp)
            .pressScale(onClick)
            .then(surface)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (brand != null) BrandBadge(brand)
        Column(Modifier.weight(1f).heightIn(min = 58.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                name,
                style = AppFont.style(17.sp, FontWeight.SemiBold, (-0.3).sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                detail,
                Modifier.padding(top = 6.dp),
                style = AppFont.style(11.sp, FontWeight.Normal, 0.5.sp, AppColors.secondaryLabel),
            )
        }
    }
}

/**
 * 검색어가 브랜드 이름에 걸리면 브랜드 줄을 먼저 띄운다. 누르면 그 브랜드 메뉴로 가서 이어 찾는다.
 * "브랜드 + 메뉴"로 치면 아래 결과도 그 브랜드 메뉴에서 찾는다(이름에 브랜드가 든 메뉴는 거의 없다).
 */
private fun LazyListScope.searchResults(
    catalog: CatalogIndex,
    query: String,
    onBrand: (BrandMatch) -> Unit,
    onDrink: (Drink) -> Unit,
    onManualEntry: () -> Unit,
) {
    val brands = catalog.brandMatches(query)
    val scoped = brands.filter { it.menuQuery.isNotEmpty() }
    if (brands.isNotEmpty()) {
        item { SectionKicker(stringResource(R.string.common_brand), topPadding = 6.dp) }
        items(brands, key = { "brand-${it.id}" }) { BrandRow(it, catalog, onBrand) }
    }
    if (scoped.isEmpty()) {
        val hits = catalog.search(query)
        if (hits.isNotEmpty()) {
            item { SectionKicker(stringResource(R.string.record_found_in_brands, catalog.catalog.brands.size), topPadding = if (brands.isEmpty()) 6.dp else 30.dp) }
            items(hits, key = { it.id }) { drink -> MenuRow(drink, meta(catalog, drink)) { onDrink(drink) } }
        } else if (brands.isEmpty()) {
            item {
                Column {
                    CaptionNote(stringResource(R.string.record_no_menu, query), Modifier.padding(top = 10.dp))
                    PillButton(stringResource(R.string.common_manual_entry), onManualEntry, Modifier.padding(horizontal = 24.dp))
                }
            }
        }
    } else {
        for (match in scoped) {
            val hits = catalog.drinks(match.brand.id, DrinkQuery(match.menuQuery)).take(SCOPED_LIMIT)
            if (hits.isEmpty()) continue
            item { SectionKicker(stringResource(R.string.record_found_in_brand, match.brand.name)) }
            items(hits, key = { "${match.id}-${it.id}" }) { drink -> MenuRow(drink, meta(catalog, drink)) { onDrink(drink) } }
        }
    }
}

/** 브랜드 · 온도 · 첫 사이즈. */
private fun meta(catalog: CatalogIndex, drink: Drink): String =
    listOfNotNull(catalog.brand(drink.brandId)?.name, drink.temperatureLabel, drink.servings.firstOrNull()?.let { displaySize(it.sizeLabel) })
        .filter { it.isNotEmpty() }
        .joinToString(" · ")

@Composable
private fun BrandRow(match: BrandMatch, catalog: CatalogIndex, onBrand: (BrandMatch) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
            .fillMaxWidth()
            .pressScale({ onBrand(match) })
            .background(Color.White.copy(alpha = 0.72f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.95f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BrandBadge(match.brand)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(match.brand.name, style = AppFont.style(17.sp, FontWeight.SemiBold, (-0.3).sp))
            Text(
                menuCount(catalog.drinks(match.brand.id).size),
                style = AppFont.style(11.sp, FontWeight.Normal, 0.5.sp, AppColors.secondaryLabel),
            )
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, Modifier.size(20.dp), tint = AppColors.tertiaryLabel)
    }
}
