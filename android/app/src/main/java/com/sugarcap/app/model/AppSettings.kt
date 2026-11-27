package com.sugarcap.app.model

import androidx.room3.Entity
import androidx.room3.PrimaryKey
import com.sugarcap.app.day.DailyLimits
import com.sugarcap.app.today.CupSide

/**
 * 사용자 설정. 행이 하나만 존재한다(id = [SINGLE_ROW_ID], `SettingsDao.current`가 보장).
 * 기본값 근거는 SPEC §3(식약처 400mg, WHO 50g)과 §9.1(하루 경계 새벽 4시). iOS SugarCap/Sources/Model/AppSettings.swift.
 */
@Entity(tableName = "settings")
data class AppSettings(
    @PrimaryKey val id: Int = SINGLE_ROW_ID,
    val sugarLimitG: Double = DailyLimits.DEFAULT.sugarG,
    val caffeineLimitMg: Double = DailyLimits.DEFAULT.caffeineMg,
    /** 하루가 바뀌는 시각. 기본 새벽 4시(SPEC §9.1). */
    val dayBoundaryHour: Int = 4,
    /** "오늘 마감"을 열 수 있는 시각. 기본 저녁 8시(SPEC §4.7). */
    val closeFromHour: Int = 20,
    /** 기록할 것. 끈 쪽도 값은 계속 저장하고 화면에서만 숨긴다. 둘 다 끄지는 못한다(설정 화면이 막는다). */
    val tracksSugar: Boolean = true,
    val tracksCaffeine: Boolean = true,
    /** 메뉴 국가(`MenuCountry.code`). null이면 기기 지역을 따른다(SPEC §9.9). */
    val menuCountryCode: String? = null,
) {
    /** 화면에 보일 면. 둘 다 꺼진 값이 들어와도 빈 화면이 되지 않게 둘 다 보인다. */
    val trackedSides: List<CupSide> get() = CupSide.tracked(sugar = tracksSugar, caffeine = tracksCaffeine)

    fun tracks(side: CupSide): Boolean = side in trackedSides

    fun withTracks(isOn: Boolean, side: CupSide): AppSettings = when (side) {
        CupSide.SUGAR -> copy(tracksSugar = isOn)
        CupSide.CAFFEINE -> copy(tracksCaffeine = isOn)
    }

    /** @param regionCode 기기 지역 ISO 3166 코드(`Locale.getCountry()`). */
    fun menuCountry(regionCode: String?): MenuCountry = MenuCountry.resolve(storedCode = menuCountryCode, regionCode = regionCode)

    val limits: DailyLimits get() = DailyLimits(sugarG = sugarLimitG, caffeineMg = caffeineLimitMg)

    /** 하루 기준 화면에서 고를 때와 감소 목표가 주마다 낮출 때(SPEC §9.5) 쓴다. */
    fun withLimit(value: Double, side: CupSide): AppSettings = when (side) {
        CupSide.SUGAR -> copy(sugarLimitG = value)
        CupSide.CAFFEINE -> copy(caffeineLimitMg = value)
    }

    companion object {
        const val SINGLE_ROW_ID = 1

        /**
         * 처음 만드는 행. 카페인 기본값은 기기 지역 나라의 권고량(대만 300, 그 외 400, 대표님 2026-10-08).
         * 나중에 메뉴 국가를 바꿔도 따라 바뀌지 않는다.
         */
        fun initial(regionCode: String?): AppSettings =
            AppSettings(caffeineLimitMg = MenuCountry.resolve(storedCode = null, regionCode = regionCode).caffeineAdviceMg)
    }
}
