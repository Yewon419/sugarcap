package com.sugarcap.app.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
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
import com.sugarcap.app.day.Consumption
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.day.DayMath
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.idle.rememberIdleCompanions
import com.sugarcap.app.limits.LimitScreen
import com.sugarcap.app.manual.ManualEntrySheet
import com.sugarcap.app.model.AppSettings
import com.sugarcap.app.model.Entry
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.onboarding.OnboardingScreen
import com.sugarcap.app.settings.MenuInfoBrandScreen
import com.sugarcap.app.settings.MenuInfoDrinkScreen
import com.sugarcap.app.settings.MenuInfoScreen
import com.sugarcap.app.settings.SettingsScreen
import com.sugarcap.app.settlement.FeedingKind
import com.sugarcap.app.settlement.FeedingOpening
import com.sugarcap.app.settlement.FeedingRequest
import com.sugarcap.app.settlement.FeedingScreen
import com.sugarcap.app.settlement.YesterdayGateScreen
import com.sugarcap.app.today.CloseControl
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.DayLogSheet
import com.sugarcap.app.today.DrinkTutorial
import com.sugarcap.app.today.DrinkTutorialStep
import com.sugarcap.app.today.LocalDrinkTutorial
import com.sugarcap.app.today.LocalTrackedSides
import com.sugarcap.app.today.RecordSheet
import com.sugarcap.app.today.TodayScreen
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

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

/** 설정 > 메뉴 상세정보(SPEC §4.4): 브랜드 목록 → 브랜드 메뉴 → 메뉴 상세. */
@Serializable
data object MenuInfoRoute : NavKey

@Serializable
data class MenuInfoBrandRoute(val brandId: String) : NavKey

@Serializable
data class MenuInfoDrinkRoute(val brandId: String, val drinkId: String) : NavKey

/** 띄운 먹이기 한 번(요청 + 여는 방식). [isRehearsal]이면 사용설명서 "하루 마감법"이라 아무것도 저장하지 않는다. */
private data class FeedingPresentation(val request: FeedingRequest, val opening: FeedingOpening, val isRehearsal: Boolean = false)

/** 저장 없이 먹이기 화면에서 한 잔 더 마신 셈 친 요청(iOS TodayView `rehearse`). */
private fun FeedingRequest.rehearsed(entry: Entry): FeedingRequest {
    val drunk = Consumption(sugarG = totals.sugarG, caffeineMg = totals.caffeineMg)
    return FeedingRequest.of(kind, DayMath.totals(listOf(drunk, entry.consumption), limits), limits)
}

@Composable
fun SugarCapApp(model: AppModel = viewModel()) {
    val catalogState by model.catalog.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val entries by model.today.collectAsStateWithLifecycle()
    val day by model.day.collectAsStateWithLifecycle()
    val hasAnyEntry by model.hasAnyEntry.collectAsStateWithLifecycle()
    val failure by model.failure.collectAsStateWithLifecycle()
    val country by model.menuCountry.collectAsStateWithLifecycle()

    val onboardingCompleted by model.onboardingCompleted.collectAsStateWithLifecycle()

    val loaded = settings
    val loadedCountry = country
    // 온보딩은 카탈로그를 쓰지 않는다. 나라를 고르면 카탈로그를 다시 읽으니 그 바깥에 둔다.
    if (!onboardingCompleted && loaded != null && loadedCountry != null) {
        OnboardingScreen(
            country = loadedCountry,
            limits = loaded.limits,
            onCountry = model::chooseOnboardingCountry,
            onFinish = { sugar, caffeine ->
                model.saveOnboardingLimits(sugar, caffeine)
                model.completeOnboarding()
            },
        )
    } else when (val state = catalogState) {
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
            confirmButton = { TextButton(model::clearFailure) { Text(stringResource(R.string.common_ok)) } },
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
    // 첫 기록 안내(iOS TodayView `tutorial`). 연습 음료는 저장하지 않고 오늘 기록 맨 끝(최신)에만 얹는다.
    var tutorial by remember { mutableStateOf<DrinkTutorialStep?>(null) }
    var tutorialEntry by remember { mutableStateOf<Entry?>(null) }
    val tutorialPending by model.drinkTutorialPending.collectAsStateWithLifecycle()
    val hasClosedDay by model.hasClosedDay.collectAsStateWithLifecycle()
    val currentHasClosedDay by rememberUpdatedState(hasClosedDay)
    val shownEntries = tutorialEntry?.let { entries + it } ?: entries
    // 안내 중에는 기록 시트·브랜드 메뉴가 연습 카탈로그를 본다.
    val menuCatalog = if (tutorial != null) DrinkTutorial.catalog else catalog
    val limits = settings.limits
    val totals = DayMath.totals(shownEntries.map { it.consumption }, limits)
    // NavDisplay는 entry 내용을 처음 만든 람다로 계속 그린다. 바뀌는 값은 State로 읽어야 기록 직후 화면이 따라온다.
    val currentTotals by rememberUpdatedState(totals)
    val currentSettings by rememberUpdatedState(settings)
    val currentCount by rememberUpdatedState(shownEntries.size)
    val currentDay by rememberUpdatedState(day)
    val currentHasAnyEntry by rememberUpdatedState(hasAnyEntry)
    val currentCountry by rememberUpdatedState(country)
    val currentCatalog by rememberUpdatedState(catalog)
    val currentMenuCatalog by rememberUpdatedState(menuCatalog)
    val currentTutorial by rememberUpdatedState(tutorial)
    // 대기 캐릭터 자세는 설정·브랜드 화면을 다녀와도 그대로여야 해서 화면 묶음 바깥에서 들고 있다.
    val companions = rememberIdleCompanions()
    // 안내 중(과 안내를 기다리는 동안)에는 대기 캐릭터를 숨긴다(iOS `hidesCharacters`).
    val currentCompanions by rememberUpdatedState(companions.takeIf { tutorial == null && !tutorialPending })
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val introSeen by model.companionIntroSeen.collectAsStateWithLifecycle()
    // 첫 먹이기면 로슈·카인 소개부터(§4.5), 그 뒤로는 마감 진입 모션.
    val opening = when {
        !introSeen -> FeedingOpening.COMPANION_INTRO
        reduceMotion -> FeedingOpening.IMMEDIATE
        else -> FeedingOpening.DUSK
    }
    val affinityLevels by model.affinityLevels.collectAsStateWithLifecycle()
    val levelUps by model.levelUps.collectAsStateWithLifecycle()
    val currentIntroSeen by rememberUpdatedState(introSeen)
    val currentAffinity by rememberUpdatedState(affinityLevels)
    val currentLevelUps by rememberUpdatedState(levelUps)
    // 먹이기는 화면 묶음 위에 덮는다(기록하면 오늘로 돌아가는 `record`가 닫지 않게). 프로세스가 죽으면 저장 없이 사라진다.
    var feeding by remember { mutableStateOf<FeedingPresentation?>(null) }
    val gate by model.gate.collectAsStateWithLifecycle()
    val isTodayClosed by model.isTodayClosed.collectAsStateWithLifecycle()
    val isCloseWindowOpen by model.isCloseWindowOpen.collectAsStateWithLifecycle()
    // 어제 화면·먹이기에 가려져 있으면 안내 한 줄을 띄우지 않는다. 뒤에서 시간이 흘러 못 보고 지나가지 않게.
    val isCovered = feeding != null || gate != null
    val currentCovered by rememberUpdatedState(isCovered)
    val asksReminder by model.asksReminder.collectAsStateWithLifecycle()
    val reminderOn by model.reminderOn.collectAsStateWithLifecycle()
    val currentReminderOn by rememberUpdatedState(reminderOn)
    // 단계 상승 무대는 시트·다른 화면·알림 질문이 떠 있어도 기다린다.
    // 설정 "앱 소개 다시 보기". 완료 플래그는 건드리지 않는다.
    var replaysOnboarding by rememberSaveable { mutableStateOf(false) }
    val currentStageBlocked by rememberUpdatedState(
        isCovered || isRecordOpen || isManualOpen || isDayLogOpen || backStack.size > 1 || asksReminder || replaysOnboarding ||
            tutorial != null || tutorialPending,
    )
    // 하루 알림은 앞으로 며칠치만 날짜별로 예약해 두므로 앱이 앞으로 올 때마다 다시 채운다.
    LifecycleStartEffect(Unit) {
        model.refreshReminder()
        onStopOrDispose {}
    }
    // 설정 스위치로 켰는데 막혀 있으면 기기 설정을 안내한다. 첫 마감 뒤 질문에서 거절하면 조용히 넘어간다.
    var reminderBlocked by remember { mutableStateOf(false) }
    var asksFromSettings by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val isOn = if (granted) model.enableReminder() else false
        if (!granted) model.disableReminder()
        if (!isOn && asksFromSettings) reminderBlocked = true
    }

    /** Android 13부터는 알림 권한부터 묻고, 허락되면 켠다. */
    fun turnOnReminder(fromSettings: Boolean) {
        asksFromSettings = fromSettings
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!model.enableReminder() && fromSettings) {
            reminderBlocked = true
        }
    }
    val close = when {
        isTodayClosed -> CloseControl.CLOSED
        isCloseWindowOpen -> CloseControl.OPEN
        else -> CloseControl.HIDDEN
    }
    val currentClose by rememberUpdatedState(close)
    val currentOpening by rememberUpdatedState(opening)

    fun popToToday() {
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    /** 기록하면 오늘로 돌아간다(§4.2). */
    fun record(entry: Entry) {
        model.record(entry)
        popToToday()
    }

    fun startTutorial() {
        tutorialEntry = null
        popToToday()
        tutorial = DrinkTutorialStep.SLIDE
    }

    // 첫 마감 때 본 그대로: 로슈·카인 소개 → 안내 먹이기. 저장하지 않고 "처음 만난 사이" 무대도 없다(iOS `closeGuide`).
    fun startCloseGuide() {
        popToToday()
        val request = FeedingRequest.of(FeedingKind.CloseToday, totals, limits)
        feeding = FeedingPresentation(request, FeedingOpening.COMPANION_INTRO, isRehearsal = true)
    }

    fun addTutorialEntry(entry: Entry) {
        tutorialEntry = entry
        popToToday()
        tutorial = DrinkTutorialStep.DROP
    }

    /** 하루 기록 시트의 지우기. 연습 음료면 저장소를 건드리지 않고 비운다. */
    fun deleteFromLog(entry: Entry) {
        if (entry.id == tutorialEntry?.id) {
            tutorialEntry = null
            if (tutorial == DrinkTutorialStep.LOG) tutorial = DrinkTutorialStep.CLOSE
            return
        }
        model.delete(entry)
    }

    /** 하루 기록 시트가 닫히면 안내가 끝난다. 첫날 스탬프판은 2차. */
    fun finishTutorial() {
        if (tutorial != DrinkTutorialStep.LOG && tutorial != DrinkTutorialStep.CLOSE) return
        tutorial = null
        tutorialEntry = null
        model.finishDrinkTutorial()
    }

    // 온보딩 직후 첫 오늘 화면이 자리 잡고 0.6초 뒤에 연다. 먹이기·어제 화면에 가려져 있으면 걷힌 뒤에.
    LaunchedEffect(tutorialPending, tutorial == null, isCovered) {
        if (!tutorialPending || tutorial != null || isCovered) return@LaunchedEffect
        delay(TUTORIAL_START_DELAY_MS)
        startTutorial()
    }

    CompositionLocalProvider(LocalDrinkTutorial provides tutorial) {
        NavDisplay(
            backStack = backStack,
            onBack = { backStack.removeAt(backStack.lastIndex) },
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            entryProvider = { key ->
                when (key) {
                    is BrandRoute -> NavEntry(key) {
                        val menu = currentMenuCatalog
                        val brand = menu.brand(key.brandId)
                        if (brand != null) {
                            BrandMenuScreen(
                                brand = brand,
                                catalog = menu,
                                todayTotals = currentTotals,
                                limits = currentSettings.limits,
                                menuQuery = key.menuQuery,
                                onBack = { backStack.removeAt(backStack.lastIndex) },
                                onAdd = {
                                    val entry = it.makeEntry(brand.name, Instant.now())
                                    if (currentTutorial != null) addTutorialEntry(entry) else record(entry)
                                },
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
                            onMenuInfo = { backStack.add(MenuInfoRoute) },
                            reminderOn = currentReminderOn,
                            onReminder = { if (it) turnOnReminder(fromSettings = true) else model.disableReminder() },
                            affinityLevels = currentAffinity,
                            onNickname = model::saveNickname,
                            onReplayOnboarding = { replaysOnboarding = true },
                            onDrinkGuide = ::startTutorial,
                            hasClosedDay = currentHasClosedDay,
                            onCloseGuide = ::startCloseGuide,
                            onBack = { backStack.removeAt(backStack.lastIndex) },
                        )
                    }
                    is MenuInfoRoute -> NavEntry(key) {
                        MenuInfoScreen(
                            catalog = currentCatalog,
                            onBrand = { backStack.add(MenuInfoBrandRoute(it.id)) },
                            onBack = { backStack.removeAt(backStack.lastIndex) },
                        )
                    }
                    is MenuInfoBrandRoute -> NavEntry(key) {
                        val menu = currentCatalog
                        val brand = menu.brand(key.brandId)
                        if (brand != null) {
                            MenuInfoBrandScreen(
                                brand = brand,
                                catalog = menu,
                                onDrink = { backStack.add(MenuInfoDrinkRoute(brand.id, it.id)) },
                                onBack = { backStack.removeAt(backStack.lastIndex) },
                            )
                        }
                    }
                    is MenuInfoDrinkRoute -> NavEntry(key) {
                        val menu = currentCatalog
                        val brand = menu.brand(key.brandId)
                        val drink = menu.drinks(key.brandId).firstOrNull { it.id == key.drinkId }
                        if (brand != null && drink != null) {
                            MenuInfoDrinkScreen(drink = drink, brand = brand, onBack = { backStack.removeAt(backStack.lastIndex) })
                        }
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
                            notice = if (currentCovered) null else notice,
                            onNoticeDone = model::dismissNotice,
                            onRecord = { isRecordOpen = true },
                            onDayLog = { isDayLogOpen = true },
                            onSettings = { backStack.add(SettingsRoute) },
                            close = currentClose,
                            onCloseToday = {
                                val request = FeedingRequest.of(FeedingKind.CloseToday, currentTotals, currentSettings.limits)
                                feeding = FeedingPresentation(request, currentOpening)
                            },
                            introSeen = currentIntroSeen,
                            affinityLevels = currentAffinity,
                            levelUps = currentLevelUps,
                            isCovered = currentStageBlocked,
                            onLevelUpDone = model::finishLevelUp,
                            tutorial = currentTutorial,
                            onTutorial = { tutorial = it },
                        )
                    }
                }
            },
        )
    }

    // 먹이기를 도중에 닫으면(지난 날) 어제 화면이 남아 있어 다시 보인다.
    val shownFeeding = feeding
    val shownGate = gate
    if (shownFeeding != null) {
        key(shownFeeding) {
            // 머리 날짜는 먹이는 그날. 새벽(경계 전) 마감이 달력상 다음 날로 찍히지 않게 하루 경계로 잰다.
            val feedingDay = remember {
                (shownFeeding.request.kind as? FeedingKind.PastDay)?.day
                    ?: day
                    ?: DayKey.at(Instant.now(), settings.dayBoundaryHour, ZoneId.systemDefault())
            }
            FeedingScreen(
                initial = shownFeeding.request,
                day = feedingDay,
                opening = shownFeeding.opening,
                catalog = catalog,
                companions = companions,
                onFeed = if (shownFeeding.isRehearsal) { _ -> emptyList() } else model::feed,
                onAddDrink = if (shownFeeding.isRehearsal) { entry, request -> request.rehearsed(entry) } else model::addDrink,
                onIntroSeen = model::markCompanionIntroSeen,
                onClose = {
                    feeding = null
                    model.feedingClosed()
                },
            )
        }
    } else if (shownGate != null) {
        YesterdayGateScreen(
            gate = shownGate,
            opening = opening,
            onStart = { request, how -> feeding = FeedingPresentation(request, how) },
            onDrank = { model.dismissPastDay(shownGate.day) },
        )
    }

    if (asksReminder) {
        AlertDialog(
            onDismissRequest = model::reminderAsked,
            containerColor = Color.White,
            title = { Text(stringResource(R.string.app_reminder_ask_title), style = AppFont.style(17.sp, FontWeight.SemiBold, color = AppColors.label)) },
            text = {
                Text(
                    stringResource(R.string.app_reminder_ask_body),
                    style = AppFont.style(14.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(lineHeight = 20.sp),
                )
            },
            confirmButton = {
                TextButton({
                    model.reminderAsked()
                    turnOnReminder(fromSettings = false)
                }) { Text(stringResource(R.string.app_reminder_ask_allow), style = AppFont.style(16.sp, FontWeight.SemiBold, color = AppColors.accent)) }
            },
            dismissButton = {
                TextButton(model::reminderAsked) { Text(stringResource(R.string.app_reminder_ask_deny), style = AppFont.style(16.sp, FontWeight.Normal, color = AppColors.accent)) }
            },
        )
    }
    if (reminderBlocked) {
        AlertDialog(
            onDismissRequest = { reminderBlocked = false },
            containerColor = Color.White,
            confirmButton = {
                TextButton({ reminderBlocked = false }) { Text(stringResource(R.string.common_ok), style = AppFont.style(16.sp, FontWeight.SemiBold, color = AppColors.accent)) }
            },
            text = {
                Text(
                    stringResource(R.string.notification_permission_hint),
                    style = AppFont.style(15.sp, FontWeight.Normal, color = AppColors.label).copy(lineHeight = 21.sp),
                )
            },
        )
    }

    if (replaysOnboarding) {
        OnboardingScreen(
            country = country,
            limits = settings.limits,
            onCountry = model::chooseOnboardingCountry,
            onFinish = { sugar, caffeine ->
                model.saveOnboardingLimits(sugar, caffeine)
                replaysOnboarding = false
            },
            onClose = { replaysOnboarding = false },
        )
    }

    CompositionLocalProvider(LocalDrinkTutorial provides tutorial) {
        if (isRecordOpen) {
            RecordSheet(
                catalog = menuCatalog,
                todayTotals = totals,
                limits = limits,
                todayCount = shownEntries.size,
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
                entries = shownEntries.asReversed(),
                limits = limits,
                catalog = catalog,
                zone = model.zone,
                onDismiss = {
                    isDayLogOpen = false
                    finishTutorial()
                },
                onDelete = ::deleteFromLog,
            )
        }
    }
}

/** 온보딩을 마친 첫 오늘 화면이 자리 잡을 틈(iOS 0.6초). */
private const val TUTORIAL_START_DELAY_MS = 600L
