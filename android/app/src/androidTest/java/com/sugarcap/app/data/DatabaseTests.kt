package com.sugarcap.app.data

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.model.AppSettings
import com.sugarcap.app.model.Entry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.time.ZoneId

/** 기기 SQLite에 실제로 쓰고 읽는다(목 없음). 앱과 같은 드라이버를 쓴다. */
@RunWith(AndroidJUnit4::class)
class DatabaseTests {
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")
    private lateinit var db: SugarCapDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SugarCapDatabase::class.java)
            .setDriver(AndroidSQLiteDriver())
            .build()
    }

    @After
    fun close() {
        db.close()
    }

    private fun entry(name: String, hour: Int, minute: Int = 0, day: Int = 21) = Entry(
        servingId = "s-$name",
        quantity = 1,
        loggedAt = LocalDateTime.of(2026, 9, day, hour, minute).atZone(seoul).toInstant(),
        sugarG = 10.0,
        caffeineMg = null,
        drinkName = name,
        brandName = "브랜드",
        sizeLabel = "Tall",
    )

    @Test
    fun dayQueryFollowsTheFourAmBoundary() = runBlocking {
        val dao = db.entries()
        listOf(
            entry("전날 새벽", 3, 59),
            entry("당일 시작", 4, 0),
            entry("당일 밤", 23, 30),
            entry("다음 날 새벽", 3, 59, day = 22),
            entry("다음 날", 4, 0, day = 22),
        ).forEach { dao.insert(it) }

        val names = dao.observeDay(DayKey(2026, 9, 21), 4, seoul).first().map { it.drinkName }

        assertEquals(listOf("당일 시작", "당일 밤", "다음 날 새벽"), names)
    }

    @Test
    fun snapshotRoundTripsIncludingUndisclosedValues() = runBlocking {
        val original = entry("라떼", 9).copy(variantLabel = "디카페인", halfCup = true, estimated = true)
        db.entries().insert(original)

        val (start, end) = DayKey(2026, 9, 21).window(4, seoul)
        val stored = db.entries().between(start, end).single()

        assertEquals(original, stored)
        assertNull("미공개가 0으로 바뀌면 안 됨", stored.caffeineMg)
    }

    @Test
    fun editAndDeleteChangeTheDay() = runBlocking {
        val dao = db.entries()
        val first = entry("아메리카노", 9)
        val second = entry("딸기라떼", 15)
        dao.insert(first)
        dao.insert(second)

        dao.update(first.copy(sugarG = 0.0, quantity = 2))
        dao.delete(second)

        val day = dao.observeDay(DayKey(2026, 9, 21), 4, seoul).first()
        assertEquals(listOf(first.id), day.map { it.id })
        assertEquals(2, day.single().quantity)
        assertEquals(0.0, day.single().sugarG!!, 0.0)
    }

    @Test
    fun settingsRowIsCreatedOnceWithTheRegionDefault() = runBlocking {
        val dao = db.settings()

        val created = dao.current(regionCode = "TW")
        assertEquals("대만은 카페인 300mg", 300.0, created.caffeineLimitMg, 0.0)
        assertEquals(50.0, created.sugarLimitG, 0.0)
        assertEquals(4, created.dayBoundaryHour)

        // 이미 있으면 지역이 바뀌어도 그대로다.
        assertEquals(created, dao.current(regionCode = "KR"))

        dao.update(created.copy(tracksCaffeine = false, menuCountryCode = "us"))
        val stored = dao.observe().first()
        assertEquals(AppSettings.SINGLE_ROW_ID, stored?.id)
        assertEquals(false, stored?.tracksCaffeine)
        assertEquals("us", stored?.menuCountryCode)
    }
}
