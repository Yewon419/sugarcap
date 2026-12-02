package com.sugarcap.app.shared

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class L10nTests {
    @Test
    fun appLocaleKeepsDeviceRegionOnlyForTheSameLanguage() {
        val en = Locale.forLanguageTag("en")
        val zhHant = Locale.forLanguageTag("zh-Hant")
        val ko = Locale.forLanguageTag("ko-KR")
        assertEquals("en-GB", L10n.appLocale(en, Locale.forLanguageTag("en-GB")).toLanguageTag())
        assertEquals("zh-Hant-HK", L10n.appLocale(zhHant, Locale.forLanguageTag("zh-HK")).toLanguageTag())
        // 지원 밖 언어(일본어) 기기는 기본 문구(한국어)를 따른다.
        assertEquals("ko-KR", L10n.appLocale(ko, Locale.forLanguageTag("ja-JP")).toLanguageTag())
        assertEquals("en", L10n.appLocale(en, Locale.forLanguageTag("en")).toLanguageTag())
    }

    @Test
    fun defaultStringsAreKorean() {
        TestStrings.install()
        assertEquals("ko", L10n.locale.language)
        assertTrue(Nickname.usesJosa)
    }
}
