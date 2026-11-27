package com.sugarcap.app.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.sugarcap.app.brand.BrandMenuScreen
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.day.DayMath
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppText
import com.sugarcap.app.idle.rememberIdleCompanions
import com.sugarcap.app.limits.LimitScreen
import com.sugarcap.app.manual.ManualEntrySheet
import com.sugarcap.app.model.AppSettings
import com.sugarcap.app.model.Entry
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.settings.SettingsScreen
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.DayLogSheet
import com.sugarcap.app.today.LocalTrackedSides
import com.sugarcap.app.today.RecordSheet
import com.sugarcap.app.today.TodayScreen
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data object TodayRoute : NavKey

/** 브랜드 메뉴로 가는 길. `menuQuery`는 기록 시트에서 "브랜드 + 메뉴"로 쳤을 때 이어 찾을 말이다. */
@Serializable
data class BrandRoute(val brandId: String, val menuQuery: String = "") : NavKey

@Serializable
data object SettingsRoute : NavKey

/** 하루 기준 화면. `side`는 `CupSide.code`. */
@Serializable
data class LimitRoute(val side: String) : NavKey

@Composable
fun SugarCapApp(model: AppModel = viewModel()) {
    val catalogState by model.catalog.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val entries by model.today.collectAsStateWithLifecycle()
    val day by model.day.collectAsStateWithLifecycle()
    val hasAnyEntry by model.hasAnyEntry.collectAsStateWithLifecycle()
    val failure by model.failure.collectAsStateWithLifecycle()
    val country by model.menuCountry.collectAsStateWithLifecycle()

    val loaded = settings
    val loadedCountry = country
    when (val state = catalogState) {
        CatalogState.Loading -> Box(Modifier.fillMaxSize().background(AppColors.wall))
        is CatalogState.Failed -> Box(Modifier.fillMaxSize().background(AppColors.wall), contentAlignment = Alignment.Center) {
            Text(state.message, Modifier.padding(24.dp), style = AppText.caption)
        }
        is CatalogState.Ready -> if (loaded != null && loadedCountry != null) {
            CompositionLocalProvider(LocalTrackedSides provides loaded.trackedSides) {
                Record(state.index, loaded, loadedCountry, entries, day, hasAnyEntry, model)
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

/** 오늘 화면 + 기록 흐름(기록 시트 → 브랜드 메뉴·검색 패널·직접 입력, 하루 기록) + 설정(→ 하루 기준). */
@Composable
private fun Record(
    catalog: CatalogIndex,
    settings: AppSettings,
    country: MenuCountry,
    entries: List<Entry>,
    day: DayKey?,
    hasAnyEntry: Boolean,
    model: AppModel,
) {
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
    val currentDay by rememberUpdatedState(day)
    val currentHasAnyEntry by rememberUpdatedState(hasAnyEntry)
    val currentCountry by rememberUpdatedState(country)
    val currentCatalog by rememberUpdatedState(catalog)
    // 대기 캐릭터 자세는 설정·브랜드 화면을 다녀와도 그대로여야 해서 화면 묶음 바깥에서 들고 있다.
    val companions = rememberIdleCompanions()
    val currentCompanions by rememberUpdatedState(companions)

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
                is SettingsRoute -> NavEntry(key) {
                    SettingsScreen(
                        settings = currentSettings,
                        country = currentCountry,
                        catalog = currentCatalog.catalog,
                        onTracks = model::setTracks,
                        onLimit = { backStack.add(LimitRoute(it.code)) },
                        onMenuCountry = model::setMenuCountry,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                    )
                }
                is LimitRoute -> NavEntry(key) {
                    val side = CupSide.entries.first { it.code == key.side }
                    LimitScreen(
                        side = side,
                        initial = side.limit(currentSettings.limits),
                        country = currentCountry,
                        onLimit = { model.setLimit(side, it) },
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                    )
                }
                else -> NavEntry(key) {
                    val notice by model.notice.collectAsStateWithLifecycle()
                    TodayScreen(
                        totals = currentTotals,
                        limits = currentSettings.limits,
                        tracked = currentSettings.trackedSides,
                        day = currentDay,
                        hasAnyEntry = currentHasAnyEntry,
                        todayCount = currentCount,
                        companions = currentCompanions,
                        notice = notice,
                        onNoticeDone = model::dismissNotice,
                        onRecord = { isRecordOpen = true },
                        onDayLog = { isDayLogOpen = true },
                        onSettings = { backStack.add(SettingsRoute) },
                    )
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
