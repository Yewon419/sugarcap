package com.sugarcap.app.model

import com.sugarcap.app.R
import com.sugarcap.app.shared.L10n

enum class MenuCountry(val code: String) {
    KR("kr"),
    US("us"),
    TW("tw"),
    ;

    /** 번들 에셋 이름(data/catalog.json, catalog-us.json, catalog-tw.json). 한국은 기존 이름 그대로. */
    val catalogResourceName: String
        get() = when (this) {
            KR -> "catalog"
            US -> "catalog-us"
            TW -> "catalog-tw"
        }

    /** 설정 메뉴 국가 줄에 보이는 이름. */
    val label: String
        get() = when (this) {
            KR -> L10n.text(R.string.country_kr)
            US -> L10n.text(R.string.country_us)
            TW -> L10n.text(R.string.country_tw)
        }

    /** 카페인 하루 권고량 칩에 붙는 근거 기관(SPEC §3, 미국·대만은 §9.9). 당 50g은 세 나라 다 WHO. */
    val caffeineAdviceNote: String
        get() = when (this) {
            KR -> L10n.text(R.string.advice_kr)
            US -> L10n.text(R.string.advice_us)
            TW -> L10n.text(R.string.advice_tw)
        }

    /** 카페인 하루 권고량. 한국 식약처·미국 FDA 400mg, 대만 식약서 300mg. */
    val caffeineAdviceMg: Double
        get() = when (this) {
            KR, US -> 400.0
            TW -> 300.0
        }

    companion object {
        /** 사용자가 고른 적이 없으면 기기 지역(ISO 3166 코드)을 따른다. 카탈로그가 없는 지역은 한국이다. */
        fun resolve(storedCode: String?, regionCode: String?): MenuCountry {
            entries.firstOrNull { it.code == storedCode }?.let { return it }
            return when (regionCode?.uppercase()) {
                "US" -> US
                "TW" -> TW
                else -> KR
            }
        }
    }
}
