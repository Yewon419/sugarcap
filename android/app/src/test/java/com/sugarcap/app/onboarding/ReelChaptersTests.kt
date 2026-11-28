package com.sugarcap.app.onboarding

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

// iOS SugarCap/Tests/MotionTests.swift `ReelChaptersTests`.

class ReelChaptersTests {
    // 로슈·카인 소개와 같은 배치(프로토타입 INTRO_CHAPTERS).
    private val chapters = ReelChapters(listOf(0.0, 2.6, 6.3, 9.9), end = 13.6)

    @Test
    fun tapJumpsToNextChapterStartAndLastGoesToEnd() {
        assertEquals(2.6, chapters.next(0.4), 0.0)
        assertEquals(6.3, chapters.next(2.6), 0.0)
        assertEquals(13.6, chapters.next(12.0), 0.0)
    }

    @Test
    fun progressBarsFillPerChapter() {
        assertEquals(0.5, chapters.progress(0, 1.3), 1e-9)
        assertEquals(0.0, chapters.progress(1, 1.3), 0.0)
        assertEquals(1.0, chapters.progress(3, 20.0), 0.0)
    }

    @Test
    fun onboardingVideoFollowsLanguage() {
        assertEquals("onboarding-ko.mp4", OnboardingFilm.videoName(Locale.KOREA))
        assertEquals("onboarding-zh.mp4", OnboardingFilm.videoName(Locale.TAIWAN))
        assertEquals("onboarding-en.mp4", OnboardingFilm.videoName(Locale.SIMPLIFIED_CHINESE))
        assertEquals("onboarding-en.mp4", OnboardingFilm.videoName(Locale.JAPAN))
    }
}
