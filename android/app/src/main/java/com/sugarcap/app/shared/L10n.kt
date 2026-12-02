package com.sugarcap.app.shared

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.sugarcap.app.R
import java.util.Locale

/**
 * 화면 밖(모델·알림 문구)에서 쓰는 번역 문구(iOS `String(localized:)`). 화면 안은 `stringResource`를 쓴다.
 * 문구 원본은 iOS xcstrings이고 `res/values*`는 `tools/l10n/android_strings.py`가 만든다.
 * 앱·알림 예약 진입점에서 [install]을 먼저 부른다. JVM 테스트는 `values/strings.xml`을 읽는 조회기를 넣는다.
 */
object L10n {
    interface Lookup {
        fun text(@StringRes id: Int, args: Array<out Any>): String

        fun plural(@PluralsRes id: Int, count: Int, args: Array<out Any>): String
    }

    private var lookup: Lookup? = null

    fun install(lookup: Lookup) {
        this.lookup = lookup
    }

    fun text(@StringRes id: Int, vararg args: Any): String = current().text(id, args)

    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String = current().plural(id, count, args)

    /**
     * 문구가 실제로 나오는 언어(iOS `Bundle.main.preferredLocalizations.first`). 날짜·글꼴·조사가 이걸 따른다.
     * 기기 언어가 지원 밖이면 기본 문구(한국어)가 나오므로 기기 언어가 아니라 리소스 쪽 값을 본다.
     */
    val locale: Locale
        get() = appLocale(Locale.forLanguageTag(text(R.string.app_language)), Locale.getDefault())

    /** 기기와 언어가 같으면 기기 지역(en-GB의 날짜 순서 등)을 살린다. */
    fun appLocale(app: Locale, device: Locale): Locale =
        if (device.language != app.language || device.country.isEmpty()) {
            app
        } else {
            Locale.Builder().setLocale(app).setRegion(device.country).build()
        }

    private fun current(): Lookup = checkNotNull(lookup) { "L10n.install을 먼저 불러야 한다" }
}

/** 앱 리소스에서 읽는다. 인자 없는 문구는 서식을 거치지 않는다("10%" 같은 글자 %가 그대로 나오게). */
class ContextLookup(context: Context) : L10n.Lookup {
    private val app = context.applicationContext

    override fun text(id: Int, args: Array<out Any>): String =
        if (args.isEmpty()) app.getString(id) else app.getString(id, *args)

    override fun plural(id: Int, count: Int, args: Array<out Any>): String =
        app.resources.getQuantityString(id, count, *args)
}
