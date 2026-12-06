package com.sugarcap.app.manual

/** 직접 입력 칸의 숫자. 빈칸은 0이 아니라 "모름"이다. iOS SugarCap/Sources/Manual/ManualEntrySheet.swift. */
sealed interface ManualAmount {
    data object Empty : ManualAmount

    data class Value(override val number: Double) : ManualAmount

    data object Invalid : ManualAmount

    val number: Double? get() = (this as? Value)?.number

    companion object {
        // Kotlin toDoubleOrNull은 "1.5f"·"0x1p3"·"NaN"도 받는다. Swift Double(String)에 맞춰 십진수만 받는다.
        private val decimal = Regex("""[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?""")

        fun parse(text: String): ManualAmount {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return Empty
            val number = trimmed.takeIf(decimal::matches)?.toDouble() ?: return Invalid
            return if (number.isFinite() && number >= 0) Value(number) else Invalid
        }
    }
}
