package com.sugarcap.app.shared

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf
import java.text.BreakIterator

/**
 * 받침에 맞춘 조사(iOS Shared/Nickname.swift `Josa`, SPEC §4.9 2026-10-11 회의 4). 별명 끝 글자로 고른다.
 * 한글은 끝 음절 받침, 홀로 쓴 자음(ㅋ)은 받침 있음, 숫자는 읽는 소리(0 영, 1 일, 3 삼, 6 육, 7 칠, 8 팔)로 본다. 그 밖(영문 등)은 받침 없음.
 */
object Josa {
    fun hasBatchim(word: String): Boolean {
        if (word.isEmpty()) return false
        val last = word.codePointBefore(word.length)
        if (last in 0xAC00..0xD7A3) return (last - 0xAC00) % 28 != 0
        if (last in 0x3131..0x314E) return true
        return last in "013678".map { it.code }
    }

    /** 와/과. */
    fun withGwa(word: String): String = word + if (hasBatchim(word)) "과" else "와"

    /** 가/이. */
    fun withIga(word: String): String = word + if (hasBatchim(word)) "이" else "가"
}

/**
 * 로슈·카인 별명(iOS `Nickname`, 호감도 Lv7부터). 기기 설정(`nickname.roshu|kain`)에 둔다.
 * 정해 두면 화면의 캐릭터 이름(`CupSide.characterName` 등)이 별명으로 바뀐다. 소개 연출의 "로슈!"·"카인!"은 원래 이름 그대로다.
 * 화면이 바로 따라오게 읽은 값을 Compose 상태로 들고 있다. 앱·알림 예약 진입점에서 [load]를 먼저 부른다.
 */
object Nickname {
    const val UNLOCK_LEVEL = 7
    const val MAX_LENGTH = 8

    private val names = mutableStateMapOf<String, String>()

    /** 조사는 한국어 문구에서만 붙인다(iOS `usesJosa`). */
    val usesJosa: Boolean get() = L10n.locale.language == "ko"

    fun key(characterId: String): String = "nickname.$characterId"

    fun load(preferences: SharedPreferences, characterIds: List<String>) {
        for (id in characterIds) {
            val name = clean(preferences.getString(key(id), null).orEmpty())
            if (name == null) names.remove(id) else names[id] = name
        }
    }

    /** 저장된 별명. 없으면 null. */
    fun stored(characterId: String): String? = names[characterId]

    /** 앞뒤 빈칸을 자르고 [MAX_LENGTH]자까지 저장한다. 비우면 원래 이름으로 돌아간다. */
    fun save(preferences: SharedPreferences, text: String, characterId: String) {
        val name = clean(text)
        if (name == null) {
            preferences.edit().remove(key(characterId)).apply()
            names.remove(characterId)
        } else {
            preferences.edit().putString(key(characterId), name).apply()
            names[characterId] = name
        }
    }

    /** 저장할 모양. 글자 수는 iOS `String.prefix`처럼 보이는 글자(이모지 하나 = 한 자)로 센다. 비면 null. */
    fun clean(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val boundaries = BreakIterator.getCharacterInstance()
        boundaries.setText(trimmed)
        var end = 0
        repeat(MAX_LENGTH) {
            val next = boundaries.next()
            if (next == BreakIterator.DONE) return trimmed
            end = next
        }
        return trimmed.substring(0, end)
    }
}
