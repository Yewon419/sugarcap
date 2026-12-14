package com.sugarcap.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.brand.BrandBadge
import com.sugarcap.app.brand.DrinkQuery
import com.sugarcap.app.brand.LiquidBadge
import com.sugarcap.app.brand.displaySize
import com.sugarcap.app.brand.liquid
import com.sugarcap.app.brand.temperatureLabel
import com.sugarcap.app.catalog.Brand
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.catalog.Serving
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.BackButton
import com.sugarcap.app.design.rowPress
import com.sugarcap.app.today.Amount
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.SearchField
import java.text.NumberFormat

/** 기록 화면 브랜드 메뉴(`BrandMenuScreen`)와 같은 값: 이보다 메뉴가 많으면(편의점) 검색부터, 결과는 100개까지. */
private const val SEARCH_FIRST_THRESHOLD = 1000
private const val SEARCH_FIRST_LIMIT = 100

/**
 * 설정 > 메뉴 상세정보(iOS Settings/MenuInfoView.swift, SPEC §4.4, 대표님 2026-12-12).
 * 브랜드 목록 → 메뉴 목록 → 메뉴 상세를 설정 위로 밀어 넣는다. 기록 화면 숫자 옆에서 뺀 "추정" 여부와
 * 브랜드 잔 기준 안내(추정치 안내 포함)를 여기서 본다. 지금 메뉴 국가의 카탈로그만, 순위·정렬·비교는 없다(SPEC §1).
 */
@Composable
fun MenuInfoScreen(catalog: CatalogIndex, onBrand: (Brand) -> Unit, onBack: () -> Unit) {
    MenuInfoPage(stringResource(R.string.settings_menu_info), onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 32.dp),
        ) {
            Section {
                catalog.catalog.brands.forEachIndexed { index, brand ->
                    if (index > 0) RowDivider()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).rowPress { onBrand(brand) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrandBadge(brand, 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(brand.name, Modifier.weight(1f), style = rowText)
                        Text(
                            NumberFormat.getIntegerInstance().format(catalog.drinks(brand.id).size),
                            style = rowText.copy(color = AppColors.secondaryLabel, fontFeatureSettings = AppFont.TABULAR),
                        )
                        Spacer(Modifier.width(6.dp))
                        Chevron()
                    }
                }
            }
        }
    }
}

/** 한 브랜드의 메뉴 목록. 검색은 기록 화면 브랜드 메뉴와 같은 규칙이고, 각주에 브랜드 잔 기준 안내 원문을 그대로 둔다. */
@Composable
fun MenuInfoBrandScreen(brand: Brand, catalog: CatalogIndex, onDrink: (Drink) -> Unit, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val drinks = catalog.drinks(brand.id)
    val isSearchFirst = drinks.size > SEARCH_FIRST_THRESHOLD
    val parsed = DrinkQuery(query)
    val found = if (parsed.isEmpty) drinks else catalog.drinks(brand.id, parsed)
    val shown = when {
        isSearchFirst && parsed.isEmpty -> emptyList()
        isSearchFirst -> found.take(SEARCH_FIRST_LIMIT)
        else -> found
    }
    MenuInfoPage(brand.name, onBack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp)) {
            item {
                SearchField(
                    prompt = if (isSearchFirst) stringResource(R.string.brand_search_product) else stringResource(R.string.brand_search_menu),
                    text = query,
                    onText = { query = it },
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp),
                )
            }
            when {
                isSearchFirst && parsed.isEmpty -> item { Note(stringResource(R.string.brand_search_hint)) }
                shown.isEmpty() -> item { Note(stringResource(R.string.brand_no_match)) }
            }
            itemsIndexed(shown, key = { _, drink -> drink.id }) { index, drink ->
                val shape = RoundedCornerShape(
                    topStart = if (index == 0) 16.dp else 0.dp,
                    topEnd = if (index == 0) 16.dp else 0.dp,
                    bottomStart = if (index == shown.lastIndex) 16.dp else 0.dp,
                    bottomEnd = if (index == shown.lastIndex) 16.dp else 0.dp,
                )
                Column(Modifier.fillMaxWidth().background(Color.White, shape)) {
                    if (index > 0) RowDivider()
                    DrinkRow(drink) {
                        focus.clearFocus()
                        onDrink(drink)
                    }
                }
            }
            if (isSearchFirst && !parsed.isEmpty && found.size > SEARCH_FIRST_LIMIT) {
                item { Note(stringResource(R.string.brand_search_limited, NumberFormat.getIntegerInstance().format(found.size), SEARCH_FIRST_LIMIT)) }
            }
            item {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(brand.servingNote, style = footnote)
                    if (brand.id == CatalogIndex.CONVENIENCE_STORE_ID) Text(stringResource(R.string.settings_source_cvs), style = footnote)
                }
            }
        }
    }
}

/**
 * 메뉴 한 잔의 상세. 사이즈마다 당·카페인과, 값마다 브랜드 공식값인지 추정값인지(`Serving.isEstimated(side)`).
 * 추정은 면 단위라(게시 브랜드는 빈 쪽만 채운다) 값 옆에 붙인다. 값이 없으면 "미공개"이고 꼬리표가 없다.
 */
@Composable
fun MenuInfoDrinkScreen(drink: Drink, brand: Brand, onBack: () -> Unit) {
    MenuInfoPage("", onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Section {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    LiquidBadge(drink.liquid, 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(drink.name, Modifier.semantics { heading() }, style = AppFont.style(20.sp, FontWeight.Bold, color = AppColors.ink))
                        Text(brand.name, style = AppFont.style(13.sp, FontWeight.Normal, color = AppColors.secondaryLabel))
                    }
                }
                drink.nameEn?.takeIf { it.isNotEmpty() && it != drink.name }?.let {
                    RowDivider()
                    InfoRow(stringResource(R.string.menu_info_name_en), it)
                }
                if (drink.category.isNotEmpty()) {
                    RowDivider()
                    InfoRow(stringResource(R.string.menu_info_category), drink.category)
                }
                drink.temperatureLabel?.let {
                    RowDivider()
                    InfoRow(stringResource(R.string.menu_info_temperature), it)
                }
            }
            for (serving in drink.servings) {
                Section(header = sizeTitle(serving)) {
                    InfoRow(CupSide.SUGAR.label, amount(serving.sugarG, CupSide.SUGAR), source(serving.sugarG, serving.isEstimated(CupSide.SUGAR)))
                    if (serving.caffeineVariants.isEmpty()) {
                        RowDivider()
                        InfoRow(
                            CupSide.CAFFEINE.label,
                            amount(serving.caffeineMg, CupSide.CAFFEINE),
                            source(serving.caffeineMg, serving.isEstimated(CupSide.CAFFEINE)),
                        )
                    } else {
                        // 원두에 따라 카페인이 갈리는 잔(더벤티). 변형마다 한 줄.
                        for (variant in serving.caffeineVariants) {
                            RowDivider()
                            InfoRow(
                                "${CupSide.CAFFEINE.label} · ${variant.label}",
                                amount(variant.caffeineMg, CupSide.CAFFEINE),
                                source(variant.caffeineMg, serving.isEstimated(CupSide.CAFFEINE)),
                            )
                        }
                    }
                    serving.caffeineRange?.let {
                        RowDivider()
                        InfoRow(stringResource(R.string.menu_info_caffeine_range), "${it.numbers} ${CupSide.CAFFEINE.unit}")
                    }
                }
            }
            Section(header = stringResource(R.string.menu_info_brand_note)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(brand.servingNote, style = rowText.copy(fontSize = 15.sp))
                    if (brand.id == CatalogIndex.CONVENIENCE_STORE_ID) {
                        Text(stringResource(R.string.settings_source_cvs), style = rowText.copy(fontSize = 15.sp))
                    }
                }
            }
        }
    }
}

/** 설정과 같은 머리(뒤로 + 가운데 제목) 아래 내용. */
@Composable
private fun MenuInfoPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(AppColors.wall).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Box(Modifier.fillMaxWidth()) {
            BackButton(onBack)
            Text(
                title,
                Modifier.align(Alignment.Center).padding(horizontal = 56.dp).semantics { heading() },
                style = AppFont.style(17.sp, FontWeight.SemiBold, color = AppColors.label),
                maxLines = 1,
            )
        }
        content()
    }
}

/** 메뉴 줄: 액체 원 + 이름 + 온도·첫 사이즈. 목록에는 수치를 싣지 않는다. */
@Composable
private fun DrinkRow(drink: Drink, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).rowPress(onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiquidBadge(drink.liquid, 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(drink.name, style = rowText)
            val meta = listOfNotNull(drink.temperatureLabel, drink.servings.firstOrNull()?.let { displaySize(it.sizeLabel) })
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel))
        }
        Spacer(Modifier.width(6.dp))
        Chevron()
    }
}

/** 상세 한 줄: 이름 왼쪽, 값 오른쪽, 값 뒤에 작은 보조 글자(공식/추정). */
@Composable
private fun InfoRow(title: String, value: String, source: String? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = rowText)
        Spacer(Modifier.width(8.dp))
        Text(value, style = rowText.copy(fontFeatureSettings = AppFont.TABULAR))
        source?.let {
            Spacer(Modifier.width(6.dp))
            Text(it, style = AppFont.style(13.sp, FontWeight.Normal, color = AppColors.secondaryLabel))
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), style = AppText.caption)
}

@Composable
private fun Chevron() {
    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, Modifier.size(18.dp), tint = AppColors.tertiaryLabel)
}

private val footnote get() = AppFont.style(13.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(lineHeight = 18.sp)

/** "Tall · 355 ml". 용량을 게시하지 않은 잔은 사이즈 이름만. */
private fun sizeTitle(serving: Serving): String {
    val size = displaySize(serving.sizeLabel)
    val volume = serving.volumeMl ?: return size
    return "$size · ${NumberFormat.getIntegerInstance().format(volume)} ml"
}

@Composable
private fun amount(value: Double?, side: CupSide): String =
    value?.let { "${Amount.number(it)} ${side.unit}" } ?: stringResource(R.string.common_undisclosed)

/** 값이 있을 때만 공식/추정을 붙인다. */
@Composable
private fun source(value: Double?, isEstimated: Boolean): String? = when {
    value == null -> null
    isEstimated -> stringResource(R.string.menu_info_estimate)
    else -> stringResource(R.string.menu_info_official)
}
