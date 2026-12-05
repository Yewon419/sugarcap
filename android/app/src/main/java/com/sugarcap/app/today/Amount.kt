package com.sugarcap.app.today

import com.sugarcap.app.R
import com.sugarcap.app.shared.L10n
import java.text.NumberFormat
import java.util.Locale

object Amount {
    val UNDISCLOSED: String get() = L10n.text(R.string.common_undisclosed)

    /** null은 "브랜드 미공개"다. 0으로 적지 않는다(SPEC §9.2). */
    fun text(value: Double?, unit: String, locale: Locale = Locale.getDefault()): String =
        if (value == null) UNDISCLOSED else "${number(value, locale)} $unit"

    /** 소수 0~1자리, 기기 언어의 숫자 표기(iOS `.number.precision(.fractionLength(0...1))`). */
    fun number(value: Double, locale: Locale = Locale.getDefault()): String {
        val format = NumberFormat.getNumberInstance(locale)
        format.minimumFractionDigits = 0
        format.maximumFractionDigits = 1
        return format.format(value)
    }
}
