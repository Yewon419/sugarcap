package com.sugarcap.app.onboarding

import java.util.Locale

/** 장 시작 시각 목록(iOS Motion.swift `ReelChapters`). 화면을 누르면 다음 장 시작으로 간다. */
data class ReelChapters(val starts: List<Double>, val end: Double) {
    init {
        require(starts.isNotEmpty() && starts == starts.sorted() && starts.last() < end) { "장 시작은 오름차순, 끝보다 앞" }
    }

    fun index(t: Double): Int = starts.indexOfLast { t >= it }.coerceAtLeast(0)

    /** 다음 장 시작. 마지막 장이면 끝. */
    fun next(after: Double): Double {
        val i = index(after)
        return if (i + 1 < starts.size) starts[i + 1] else end
    }

    /** 장 i의 진행 0~1(진행 막대). */
    fun progress(of: Int, t: Double): Double {
        val start = starts[of]
        val stop = if (of + 1 < starts.size) starts[of + 1] else end
        return ((t - start) / (stop - start)).coerceIn(0.0, 1.0)
    }
}

/**
 * 온보딩 영상(iOS Onboarding/OnboardingFilm.swift, 2026-10-28 대표님 확정). 매거진 12쪽을 카메라가 훑는 22초 무음 영상, 8장면.
 * 앱용은 1080×2340으로 렌더했고 화면을 높이로 채운다(좌우가 잘린다). 마지막 빼꼼(로슈·카인)은 영상에 없고 앱이 화면 가장자리에 그린다.
 */
object OnboardingFilm {
    val chapters = ReelChapters(listOf(0.0, 2.6, 5.2, 7.8, 10.4, 13.0, 15.6, 18.2), end = 22.0)
    const val STAGE_WIDTH = 1080.0
    const val STAGE_HEIGHT = 2340.0

    /** 화면 위쪽이 어두운 방(지면 밖)인 구간. 진행 막대·닫기를 흰색으로 바꾼다. */
    fun isTopDark(t: Double): Boolean = t < 2.55 || (t > 18.35 && t < 19.55)

    /** 빼꼼: 끝나기 0.7초 전에 둘이 동시에 0.2초 만에 나온다. */
    val peekStart = chapters.end - 0.7
    const val PEEK_DURATION = 0.2

    /** 한국어·번체 판이 있고 나머지는 영어 판(첫 마감 소개 영상과 같은 규칙). */
    fun videoName(locale: Locale): String = when {
        locale.language == "ko" -> "onboarding-ko.mp4"
        locale.language == "zh" && (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) -> "onboarding-zh.mp4"
        else -> "onboarding-en.mp4"
    }
}
