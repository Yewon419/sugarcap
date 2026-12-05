package com.sugarcap.app.app

import android.app.Application
import android.database.SQLException
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sugarcap.app.R
import com.sugarcap.app.catalog.CatalogException
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.catalog.CatalogStore
import com.sugarcap.app.data.SugarCapDatabase
import com.sugarcap.app.data.current
import com.sugarcap.app.data.observeDay
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.model.AppSettings
import com.sugarcap.app.model.Entry
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.reminder.CloseReminder
import com.sugarcap.app.settlement.AffinityMath
import com.sugarcap.app.settlement.CloseWindow
import com.sugarcap.app.settlement.FeedResult
import com.sugarcap.app.settlement.FeedingKind
import com.sugarcap.app.settlement.FeedingRequest
import com.sugarcap.app.settlement.LevelUpCue
import com.sugarcap.app.settlement.LevelUpQueue
import com.sugarcap.app.settlement.SettlementPlan
import com.sugarcap.app.settlement.SettlementPlanner
import com.sugarcap.app.settlement.SettlementStore
import com.sugarcap.app.settlement.YesterdayGate
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.shared.Nickname
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.DrinkTutorial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

sealed interface CatalogState {
    data object Loading : CatalogState

    data class Ready(val index: CatalogIndex) : CatalogState

    data class Failed(val message: String) : CatalogState
}

/** 앱 상태: 설정 한 행, 메뉴 국가 카탈로그, 오늘(하루 경계 기준) 기록. 화면은 이것만 본다. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppModel(application: Application) : AndroidViewModel(application) {
    private val database = SugarCapDatabase.open(application)
    private val regionCode: String = Locale.getDefault().country

    val zone: ZoneId get() = ZoneId.systemDefault()

    private val _failure = MutableStateFlow<String?>(null)
    private val settingsLock = Mutex()
    private val settlementLock = Mutex()
    private val preferences = AppPreferences.of(application)

    /** 저장 실패 안내. 화면이 보여 준 뒤 [clearFailure]로 지운다. */
    val failure: StateFlow<String?> = _failure.asStateFlow()

    val settings: StateFlow<AppSettings?> = database.settings().observe()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 고른 메뉴 국가. 고른 적이 없으면 기기 지역. */
    val menuCountry: StateFlow<MenuCountry?> = settings.filterNotNull()
        .map { it.menuCountry(regionCode) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val catalog: StateFlow<CatalogState> = menuCountry.filterNotNull()
        .map(::loadCatalog)
        .stateIn(viewModelScope, SharingStarted.Eagerly, CatalogState.Loading)

    /** 경계 시각(기본 새벽 4시)을 넘기면 앱을 켜 둔 채로도 오늘이 바뀐다. 1분마다 날짜만 다시 잰다. */
    private val minutes = flow {
        while (true) {
            emit(Instant.now())
            delay(60_000)
        }
    }

    /** 오늘(하루 경계 기준)과 그 경계 시각. */
    private val dayAndBoundary = settings.filterNotNull()
        .map { it.dayBoundaryHour }
        .distinctUntilChanged()
        .flatMapLatest { boundary -> minutes.map { DayKey.at(it, boundary, zone) to boundary } }
        .distinctUntilChanged()
        .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    /** 오늘 화면 날짜 머리기사에 쓴다. */
    val day: StateFlow<DayKey?> = dayAndBoundary.map { it.first }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 오늘 기록, 기록 시각 순. */
    val today: StateFlow<List<Entry>> = dayAndBoundary
        .flatMapLatest { (day, boundary) -> database.entries().observeDay(day, boundary, zone) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 한 잔이라도 기록한 적이 있는지(오늘만이 아니라 전체). 처음 켰을 때는 아직 모르니 있다고 본다. */
    val hasAnyEntry: StateFlow<Boolean> = database.entries().observeAny()
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** 한 번이라도 마감했는지(iOS 설정 `settlements.contains(where: \.isClosed)`). 처음 켰을 때는 모르니 안 했다고 본다. */
    val hasClosedDay: StateFlow<Boolean> = database.settlements().observeAnyClosed()
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _prompt = MutableStateFlow<SettlementPlan.Prompt?>(null)

    /** 앱을 열면 먼저 물을 어제 일(어제 먹이기 · "안 마셨나요?"). */
    val prompt: StateFlow<SettlementPlan.Prompt?> = _prompt.asStateFlow()

    private val _gate = MutableStateFlow<YesterdayGate?>(null)

    /** 앱을 열면 먼저 띄우는 어제 화면. [prompt]에 그날 남은 양을 붙였다. */
    val gate: StateFlow<YesterdayGate?> = _gate.asStateFlow()

    /** 오늘을 마감했는지("마감함"). */
    val isTodayClosed: StateFlow<Boolean> = day.filterNotNull()
        .flatMapLatest { database.settlements().observe(it.rawValue) }
        .map { it?.isClosed == true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** "오늘 마감"을 열어 둘 시각인지(이른 마감 방지). 1분마다 다시 잰다. */
    val isCloseWindowOpen: StateFlow<Boolean> = combine(settings.filterNotNull(), minutes) { settings, now ->
        CloseWindow.isOpen(now, settings.closeFromHour, settings.dayBoundaryHour, zone)
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** 이번에 확정·적립한 결과. 안내 한 줄을 띄운 뒤 지운다. */
    private val creditNotice = MutableStateFlow<List<FeedResult>?>(null)

    /** "어젯밤 이후 마신 만큼 빠졌어요"를 지운 날(어제 rawValue). 앱을 다시 열어도 또 띄우지 않는다. */
    private val dismissedShrankDay = MutableStateFlow(preferences.getString(KEY_DISMISSED_SHRANK_DAY, "") ?: "")

    private val yesterdayRow = day.filterNotNull()
        .flatMapLatest { database.settlements().observe(it.shifted(-1).rawValue) }

    /**
     * 큰 숫자 라벨 위에 잠깐 뜨는 안내 한 줄(iOS TodayView `noticeLine`). 반영 알림이 먼저.
     * 단계가 오른 건 여기 말고 무대 연출로 알린다(SPEC §4.9 결정 4).
     */
    val notice: StateFlow<String?> = combine(day, settings, yesterdayRow, creditNotice, dismissedShrankDay) { day, settings, row, credited, dismissed ->
        when {
            credited != null -> L10n.text(R.string.app_fed_reflected)
            day == null || settings == null -> null
            row?.shrankAfterClose(settings.trackedSides) == true && dismissed != day.shifted(-1).rawValue -> L10n.text(R.string.app_dropped_since_last_night)
            else -> null
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 면마다 지금 사이 단계(호감도). 행이 없으면 처음 단계. 대기 자세 해금·연타 하트에 쓴다. */
    val affinityLevels: StateFlow<Map<CupSide, Int>> = database.affinity().observeAll()
        .map { rows ->
            CupSide.entries.associateWith { side ->
                rows.firstOrNull { it.character == side.characterId }?.level ?: AffinityMath.level(0)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, CupSide.entries.associateWith { AffinityMath.level(0) })

    private val _companionIntroSeen = MutableStateFlow(preferences.getBoolean(KEY_COMPANION_INTRO_SEEN, false))

    /** 로슈·카인 소개(첫 마감 때 한 번)를 봤는지. 보기 전에는 오늘 화면에 대기 캐릭터가 안 나온다. 기기 단위라 기기 설정에 둔다. */
    val companionIntroSeen: StateFlow<Boolean> = _companionIntroSeen.asStateFlow()

    private val _levelUps = MutableStateFlow(readLevelUps())

    /** 아직 안 본 단계 상승 무대(넣은 순서). 오늘 화면이 하나씩 띄우고 [finishLevelUp]으로 뺀다. */
    val levelUps: StateFlow<List<LevelUpCue>> = _levelUps.asStateFlow()

    private val _onboardingCompleted = MutableStateFlow(preferences.getBoolean(KEY_ONBOARDING_COMPLETED, false))

    /** 첫 실행 온보딩을 마쳤는지. 기기 단위 플래그라 기기 설정에 둔다(iOS `OnboardingView.completedKey`). */
    val onboardingCompleted: StateFlow<Boolean> = _onboardingCompleted.asStateFlow()

    private val _drinkTutorialPending = MutableStateFlow(preferences.getBoolean(DrinkTutorial.PENDING_KEY, false))

    /** 첫 기록 안내를 아직 끝까지 안 봤다. 온보딩을 마치면 켜고 안내를 끝내면 끈다(중간에 앱을 닫으면 다음에 처음부터). */
    val drinkTutorialPending: StateFlow<Boolean> = _drinkTutorialPending.asStateFlow()

    private val _reminderOn = MutableStateFlow(CloseReminder.isEnabled(application))

    /** 하루 알림 스위치(설정). */
    val reminderOn: StateFlow<Boolean> = _reminderOn.asStateFlow()

    private val _asksReminder = MutableStateFlow(false)

    /** 첫 먹이기를 마치고 먹이기 화면이 닫히면 한 번 알림을 묻는다(iOS `askReminderAfterFirstFeed`). */
    val asksReminder: StateFlow<Boolean> = _asksReminder.asStateFlow()

    /** 이번에 띄운 먹이기에서 실제로 먹였는지. 화면이 닫힐 때 알림 질문을 정한다. */
    private var didFeed = false

    init {
        Nickname.load(preferences, CupSide.entries.map { it.characterId })
        // 설정 화면을 열기 전에도 기본값 행이 있어야 한다.
        viewModelScope.launch { database.settings().current(regionCode) }
        // 오늘이 바뀔 때마다(앱을 켤 때 포함) 정산한다.
        viewModelScope.launch { dayAndBoundary.collect { (day, _) -> refreshSettlement(day) } }
    }

    /**
     * 오늘 행을 만들고(앱을 연 날 표시), 마감한 지난 날을 확정·적립하고, 어제에 대해 물을 것을 고른다
     * (iOS TodayView `refreshSettlement`). 선물·감소 목표·통계 묶음은 2차라 뺐다.
     */
    private suspend fun refreshSettlement(today: DayKey) = settlementLock.withLock {
        try {
            val settings = database.settings().current(regionCode)
            SettlementStore.row(database, today)
            val plan = SettlementPlanner.plan(today, SettlementStore.records(database))
            val credited = plan.finalize.flatMap { day ->
                SettlementStore.finalize(
                    database, day, settings.limits, settings.dayBoundaryHour, zone, settings.trackedSides, IS_PRO, Instant.now(),
                )
            }
            _prompt.value = plan.prompt
            _gate.value = plan.prompt?.let { prompt ->
                val totals = SettlementStore.dayTotals(database, prompt.day, settings.limits, settings.dayBoundaryHour, zone)
                YesterdayGate.of(prompt, totals, settings.limits)
            }
            if (credited.isNotEmpty()) creditNotice.value = credited
            enqueueLevelUps(LevelUpQueue.raised(credited, ::newCueId))
        } catch (error: SQLException) {
            Log.e(TAG, "정산 실패(${today.rawValue}): $error", error)
            _failure.value = L10n.text(R.string.app_settle_failed)
        }
    }

    /**
     * 먹이기를 저장한다(iOS TodayView `feed`). 오늘 마감은 연출용 값만 남기고, 지난 날은 마감·확정·적립을 한 번에 한다.
     * 실패하면 [SQLException]을 그대로 던진다. 먹이기 화면이 안내를 띄우고 다시 누를 수 있게 둔다.
     */
    suspend fun feed(request: FeedingRequest): List<FeedResult> = settlementLock.withLock {
        val settings = database.settings().current(regionCode)
        val now = Instant.now()
        when (val kind = request.kind) {
            FeedingKind.CloseToday -> {
                val today = DayKey.at(now, settings.dayBoundaryHour, zone)
                val totals = SettlementStore.dayTotals(database, today, settings.limits, settings.dayBoundaryHour, zone)
                SettlementStore.close(database, today, totals, now)
                CloseReminder.markFed(getApplication(), today)
                didFeed = true
                enqueueLevelUps(LevelUpQueue.firstMeetings(settings.trackedSides, stagedSides(), ::newCueId))
                emptyList()
            }
            is FeedingKind.PastDay -> {
                val results = SettlementStore.feedPastDay(
                    database, kind.day, settings.limits, settings.dayBoundaryHour, zone, settings.trackedSides, IS_PRO, now,
                )
                _prompt.value = null
                _gate.value = null
                didFeed = true
                enqueueLevelUps(LevelUpQueue.raised(results, ::newCueId))
                enqueueLevelUps(LevelUpQueue.firstMeetings(settings.trackedSides, stagedSides(), ::newCueId))
                results
            }
        }
    }

    fun markCompanionIntroSeen() {
        preferences.edit().putBoolean(KEY_COMPANION_INTRO_SEEN, true).apply()
        _companionIntroSeen.value = true
    }

    /** 먹이기 화면이 닫혔다. 처음 먹였고 알림을 물은 적도 켠 적도 없으면 묻는다. */
    fun feedingClosed() {
        if (!didFeed) return
        didFeed = false
        if (preferences.getBoolean(CloseReminder.ASKED_KEY, false) || _reminderOn.value) return
        preferences.edit().putBoolean(CloseReminder.ASKED_KEY, true).apply()
        _asksReminder.value = true
    }

    fun reminderAsked() {
        _asksReminder.value = false
    }

    /** 앱이 앞으로 올 때마다. 앞으로 며칠치만 날짜별로 예약해 두므로 다시 채운다. */
    fun refreshReminder() {
        _reminderOn.value = CloseReminder.refresh(getApplication())
    }

    /** 알림 권한이 정해진 뒤에 부른다. 켜졌는지 돌려준다. */
    fun enableReminder(): Boolean {
        val isOn = CloseReminder.enable(getApplication())
        _reminderOn.value = isOn
        return isOn
    }

    fun disableReminder() {
        CloseReminder.disable(getApplication())
        _reminderOn.value = false
    }

    /** 알림 문구는 예약할 때 굳으니 별명을 바꾸면 다시 예약한다(꺼져 있으면 아무것도 안 함). */
    fun saveNickname(side: CupSide, text: String) {
        Nickname.save(preferences, text, side.characterId)
        refreshReminder()
    }

    /** 본 무대를 줄에서 뺀다. */
    fun finishLevelUp(id: String) {
        val next = _levelUps.value.filter { it.id != id }
        preferences.edit().putString(KEY_LEVEL_UPS, LevelUpQueue.encode(next)).apply()
        _levelUps.value = next
    }

    /** 무대를 줄에 넣고, 그 면은 무대를 받은 적 있는 면으로 적는다(첫 만남은 한 번만). */
    private fun enqueueLevelUps(cues: List<LevelUpCue>) {
        if (cues.isEmpty()) return
        val next = _levelUps.value + cues
        val staged = stagedSides() + cues.map { it.side }
        preferences.edit()
            .putString(KEY_LEVEL_UPS, LevelUpQueue.encode(next))
            .putStringSet(KEY_LEVEL_UP_STAGED, staged.map { it.code }.toSet())
            .apply()
        _levelUps.value = next
    }

    private fun stagedSides(): Set<CupSide> {
        val codes = preferences.getStringSet(KEY_LEVEL_UP_STAGED, emptySet()).orEmpty()
        return CupSide.entries.filter { it.code in codes }.toSet()
    }

    private fun readLevelUps(): List<LevelUpCue> {
        val text = preferences.getString(KEY_LEVEL_UPS, "").orEmpty()
        if (text.isEmpty()) return emptyList()
        val cues = LevelUpQueue.decode(text)
        if (cues.size != text.split(",").size) Log.e(TAG, "단계 상승 줄 일부를 읽지 못함: $text")
        return cues
    }

    private fun newCueId(): String = UUID.randomUUID().toString()

    /** 정산 화면에서 음료를 더 기록하고 그날 남은 양으로 요청을 다시 만든다. 실패하면 [SQLException]. */
    suspend fun addDrink(entry: Entry, request: FeedingRequest): FeedingRequest {
        database.entries().insert(entry)
        val settings = database.settings().current(regionCode)
        val day = when (val kind = request.kind) {
            FeedingKind.CloseToday -> DayKey.at(Instant.now(), settings.dayBoundaryHour, zone)
            is FeedingKind.PastDay -> kind.day
        }
        val totals = SettlementStore.dayTotals(database, day, settings.limits, settings.dayBoundaryHour, zone)
        return FeedingRequest.of(request.kind, totals, settings.limits)
    }

    /** "마셨어요": 적립 없이 그날을 닫고 다시 묻지 않는다. */
    fun dismissPastDay(day: DayKey) {
        viewModelScope.launch {
            settlementLock.withLock {
                try {
                    SettlementStore.dismissPastDay(database, day, Instant.now())
                    _prompt.value = null
                    _gate.value = null
                } catch (error: SQLException) {
                    Log.e(TAG, "어제 닫기 실패(${day.rawValue}): $error", error)
                    _failure.value = L10n.text(R.string.common_save_failed_retry)
                }
            }
        }
    }

    /** 안내 한 줄을 지운다. 반영 알림이 떠 있으면 그것만, 아니면 어제 빠짐 안내를 그날 동안 지운다. */
    fun dismissNotice() {
        if (creditNotice.value != null) {
            creditNotice.value = null
            return
        }
        val yesterday = day.value?.shifted(-1)?.rawValue ?: return
        preferences.edit().putString(KEY_DISMISSED_SHRANK_DAY, yesterday).apply()
        dismissedShrankDay.value = yesterday
    }

    private suspend fun loadCatalog(country: MenuCountry): CatalogState = withContext(Dispatchers.IO) {
        try {
            val assets = getApplication<Application>().assets
            val catalog = CatalogStore.loadBundled(country) { name ->
                try {
                    assets.open(name)
                } catch (_: FileNotFoundException) {
                    null
                }
            }
            CatalogState.Ready(CatalogIndex(catalog))
        } catch (error: CatalogException) {
            Log.e(TAG, "카탈로그 읽기 실패(${country.code}): ${error.message}", error)
            CatalogState.Failed(L10n.text(R.string.catalog_load_failed))
        }
    }

    fun record(entry: Entry) = write(L10n.text(R.string.app_action_save_entry), entry) { database.entries().insert(it) }

    fun delete(entry: Entry) = write(L10n.text(R.string.app_action_delete_entry), entry) { database.entries().delete(it) }

    /** 마지막 남은 면은 끌 수 없다(둘 다 끄면 기록할 게 없다). 화면이 스위치를 막지만 여기서도 무시한다. */
    fun setTracks(side: CupSide, isOn: Boolean) = updateSettings("기록할 것 ${side.code} $isOn") { settings ->
        if (!isOn && !settings.tracks(side.other)) {
            Log.w(TAG, "마지막 남은 기록 면을 끄려 함(${side.code}), 무시")
            settings
        } else {
            settings.withTracks(isOn, side)
        }
    }

    fun setLimit(side: CupSide, value: Double) = updateSettings("하루 기준 ${side.code} $value") { it.withLimit(value, side) }

    /** 카탈로그가 이 값을 따라 바뀐다. 지난 기록은 그대로다. */
    fun setMenuCountry(country: MenuCountry) = updateSettings("메뉴 국가 ${country.code}") { it.copy(menuCountryCode = country.code) }

    /** 온보딩에서 고른 나라. 카페인 하루 기준도 그 나라 권고량으로 맞춘다(iOS `OnboardingView.setCountry`, 대표님 2026-11-06). */
    fun chooseOnboardingCountry(country: MenuCountry) = updateSettings("온보딩 메뉴 국가 ${country.code}") {
        it.copy(menuCountryCode = country.code, caffeineLimitMg = country.caffeineAdviceMg)
    }

    /** 온보딩 하루 기준 두 단계에서 고른 값. */
    fun saveOnboardingLimits(sugarG: Double, caffeineMg: Double) = updateSettings("온보딩 하루 기준 $sugarG $caffeineMg") {
        it.withLimit(sugarG, CupSide.SUGAR).withLimit(caffeineMg, CupSide.CAFFEINE)
    }

    /** 설정 "앱 소개 다시 보기"는 이걸 부르지 않는다. 첫 기록 안내는 첫 온보딩 뒤에만 저절로 뜬다. */
    fun completeOnboarding() {
        preferences.edit().putBoolean(KEY_ONBOARDING_COMPLETED, true).putBoolean(DrinkTutorial.PENDING_KEY, true).apply()
        _drinkTutorialPending.value = true
        _onboardingCompleted.value = true
    }

    fun finishDrinkTutorial() {
        preferences.edit().putBoolean(DrinkTutorial.PENDING_KEY, false).apply()
        _drinkTutorialPending.value = false
    }

    fun clearFailure() {
        _failure.value = null
    }

    /** 실패하면 기록 id와 함께 남기고 사용자에게 알린다(조용히 삼키지 않는다). */
    private fun write(action: String, entry: Entry, block: suspend (Entry) -> Unit) {
        viewModelScope.launch {
            try {
                block(entry)
            } catch (error: SQLException) {
                Log.e(TAG, "$action 실패(${entry.id}): $error", error)
                _failure.value = L10n.text(R.string.app_action_failed, action)
            }
        }
    }

    /** 끌어서 기준을 고를 때처럼 연달아 와도 들어온 순서대로 쓴다. */
    private fun updateSettings(action: String, transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            settingsLock.withLock {
                try {
                    val dao = database.settings()
                    val current = dao.current(regionCode)
                    val next = transform(current)
                    if (next != current) dao.update(next)
                } catch (error: SQLException) {
                    Log.e(TAG, "설정 저장 실패($action): $error", error)
                    _failure.value = L10n.text(R.string.app_settings_save_failed)
                }
            }
        }
    }

    override fun onCleared() {
        database.close()
    }

    private companion object {
        const val TAG = "SugarCap"
        const val KEY_DISMISSED_SHRANK_DAY = "dismissedShrankNoticeDay"

        /** iOS `CompanionIntro.seenKey`와 같은 이름. */
        const val KEY_COMPANION_INTRO_SEEN = "companionIntroSeen"

        /** iOS `OnboardingView.completedKey`와 같은 이름. */
        const val KEY_ONBOARDING_COMPLETED = "onboardingCompleted"
        const val KEY_LEVEL_UPS = "levelUpQueue"
        const val KEY_LEVEL_UP_STAGED = "levelUpStagedSides"

        /** 2026년은 전부 무료다(SPEC §9.11, iOS `LaunchPricing.everythingFree`). 호감도가 무료 단계 제한 없이 쌓인다. */
        const val IS_PRO = true
    }
}
