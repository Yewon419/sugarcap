package com.sugarcap.app.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.sugarcap.app.R
import com.sugarcap.app.brand.BrandMenuScreen
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.day.DayMath
import com.sugarcap.app.day.DayTotals
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.Kicker
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.manual.ManualEntrySheet
import com.sugarcap.app.model.AppSettings
import com.sugarcap.app.model.Entry
import com.sugarcap.app.today.Amount
import com.sugarcap.app.today.DayLogSheet
import com.sugarcap.app.today.LocalTrackedSides
import com.sugarcap.app.today.RecordSheet
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data object TodayRoute : NavKey

/** 브랜드 메뉴로 가는 길. `menuQuery`는 기록 시트에서 "브랜드 + 메뉴"로 쳤을 때 이어 찾을 말이다. */
@Serializable
data class BrandRoute(val brandId: String, val menuQuery: String = "") : NavKey

@Composable
fun SugarCapApp(model: AppModel = viewModel()) {
    val catalogState by model.catalog.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val entries by model.today.collectAsStateWithLifecycle()
    val failure by model.failure.collectAsStateWithLifecycle()

    val loaded = settings
    when (val state = catalogState) {
        CatalogState.Loading -> Box(Modifier.fillMaxSize().background(AppColors.wall))
        is CatalogState.Failed -> Box(Modifier.fillMaxSize().background(AppColors.wall), contentAlignment = Alignment.Center) {
            Text(state.message, Modifier.padding(24.dp), style = AppText.caption)
        }
        is CatalogState.Ready -> if (loaded != null) {
            CompositionLocalProvider(LocalTrackedSides provides loaded.trackedSides) {
                Record(state.index, loaded, entries, model)
            }
        }
    }

    failure?.let { message ->
        AlertDialog(
            onDismissRequest = model::clearFailure,
            confirmButton = { TextButton(model::clearFailure) { Text("확인") } },
            text = { Text(message) },
        )
    }
}

/** 오늘 화면 + 기록 흐름(기록 시트 → 브랜드 메뉴·검색 패널·직접 입력, 하루 기록). */
@Composable
private fun Record(catalog: CatalogIndex, settings: AppSettings, entries: List<Entry>, model: AppModel) {
    val backStack = rememberNavBackStack(TodayRoute)
    var isRecordOpen by rememberSaveable { mutableStateOf(false) }
    var isManualOpen by rememberSaveable { mutableStateOf(false) }
    var isDayLogOpen by rememberSaveable { mutableStateOf(false) }
    val limits = settings.limits
    val totals = DayMath.totals(entries.map { it.consumption }, limits)
    // NavDisplay는 entry 내용을 처음 만든 람다로 계속 그린다. 바뀌는 값은 State로 읽어야 기록 직후 화면이 따라온다.
    val currentTotals by rememberUpdatedState(totals)
    val currentSettings by rememberUpdatedState(settings)
    val currentCount by rememberUpdatedState(entries.size)

    /** 기록하면 오늘로 돌아간다(§4.2). */
    fun record(entry: Entry) {
        model.record(entry)
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeAt(backStack.lastIndex) },
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
        entryProvider = { key ->
            when (key) {
                is BrandRoute -> NavEntry(key) {
                    val brand = catalog.brand(key.brandId)
                    if (brand != null) {
                        BrandMenuScreen(
                            brand = brand,
                            catalog = catalog,
                            todayTotals = currentTotals,
                            limits = currentSettings.limits,
                            menuQuery = key.menuQuery,
                            onBack = { backStack.removeAt(backStack.lastIndex) },
                            onAdd = { record(it.makeEntry(brand.name, Instant.now())) },
                            onManualEntry = { isManualOpen = true },
                        )
                    }
                }
                else -> NavEntry(key) {
                    TodayPlaceholder(currentTotals, currentSettings, currentCount, onRecord = { isRecordOpen = true }, onDayLog = { isDayLogOpen = true })
                }
            }
        },
    )

    if (isRecordOpen) {
        RecordSheet(
            catalog = catalog,
            todayTotals = totals,
            limits = limits,
            todayCount = entries.size,
            onDismiss = { isRecordOpen = false },
            onBrand = { brandId, menuQuery -> backStack.add(BrandRoute(brandId, menuQuery)) },
            onManualEntry = { isManualOpen = true },
            onAdd = { selection, brand -> record(selection.makeEntry(brand.name, Instant.now())) },
            onTodayLog = { isDayLogOpen = true },
        )
    }
    if (isManualOpen) {
        ManualEntrySheet(onDismiss = { isManualOpen = false }, onSave = ::record)
    }
    if (isDayLogOpen) {
        DayLogSheet(
            entries = entries.asReversed(),
            limits = limits,
            catalog = catalog,
            zone = model.zone,
            onDismiss = { isDayLogOpen = false },
            onDelete = model::delete,
        )
    }
}

/**
 * 임시 오늘 화면(A1b). 컵 사진·큰 숫자·넘기기는 A1c에서 이 자리를 바꾼다.
 * 남은 양을 누르면 하루 기록, `+`는 기록 시트.
 */
@Composable
private fun TodayPlaceholder(totals: DayTotals, settings: AppSettings, count: Int, onRecord: () -> Unit, onDayLog: () -> Unit) {
    Box(Modifier.fillMaxSize().background(AppColors.wall).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(
            Modifier.align(Alignment.Center).pressScale(onDayLog).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Kicker(if (count > 0) "오늘 · ${count}잔" else "오늘")
            for (side in settings.trackedSides) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        Amount.number(side.remaining(totals)),
                        Modifier.alignByBaseline(),
                        style = AppFont.style(56.sp, FontWeight.Bold, (-1.5).sp).copy(fontFeatureSettings = AppFont.TABULAR),
                    )
                    Text(
                        "${side.unit} 남은 ${side.label}",
                        Modifier.padding(start = 6.dp).alignByBaseline(),
                        style = AppFont.style(15.sp, FontWeight.Medium, color = AppColors.secondaryLabel),
                    )
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
                .size(64.dp)
                .pressScale(onRecord)
                .background(AppColors.accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = "기록", Modifier.size(28.dp), tint = Color.White)
        }
    }
}
