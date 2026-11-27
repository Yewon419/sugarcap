package com.sugarcap.app.app

import android.app.Application
import android.database.SQLException
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import com.sugarcap.app.today.CupSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    init {
        // 설정 화면을 열기 전에도 기본값 행이 있어야 한다.
        viewModelScope.launch { database.settings().current(regionCode) }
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
            CatalogState.Failed("메뉴 목록을 읽지 못했어요. 앱을 다시 설치해 주세요.")
        }
    }

    fun record(entry: Entry) = write("기록 저장", entry) { database.entries().insert(it) }

    fun delete(entry: Entry) = write("기록 삭제", entry) { database.entries().delete(it) }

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
                _failure.value = "${action}에 실패했어요. 다시 시도해 주세요."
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
                    _failure.value = "설정을 저장하지 못했어요."
                }
            }
        }
    }

    override fun onCleared() {
        database.close()
    }

    private companion object {
        const val TAG = "SugarCap"
    }
}
