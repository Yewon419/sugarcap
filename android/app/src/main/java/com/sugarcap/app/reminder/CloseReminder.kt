package com.sugarcap.app.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.util.Log
import com.sugarcap.app.R
import com.sugarcap.app.app.AppPreferences
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.shared.ContextLookup
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.shared.Nickname
import com.sugarcap.app.today.CupSide
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * 하루 알림 시각(iOS `ReminderSlot`). 저녁 8시는 마감이 열리는 시각과 같다.
 * [code]는 iOS 요청 id에 쓰던 이름 그대로다.
 */
enum class ReminderSlot(val code: String, val hour: Int, val minute: Int) {
    MORNING("morning", 8, 30),
    AFTERNOON("afternoon", 14, 0),
    CLOSE("close", 20, 0),
    NOT_FED("notFed", 22, 0),
    ;

    /** 날마다 문구를 돌려 쓴다([variant]는 날짜 순번). 이름은 부르는 순간의 별명을 쓴다. */
    fun copy(variant: Int): ReminderCopy {
        val lines = copies()
        return lines[Math.floorMod(variant, lines.size)]
    }

    private fun copies(): List<ReminderCopy> = when (this) {
        MORNING -> listOf(
            line(R.string.reminder_morning_1_title, R.string.reminder_morning_1_body),
            line(R.string.reminder_morning_2_title, R.string.reminder_morning_2_body),
            line(R.string.reminder_morning_3_title, R.string.reminder_morning_3_body),
            line(R.string.reminder_morning_4_title, R.string.reminder_morning_4_body),
        )
        AFTERNOON -> listOf(
            line(R.string.reminder_afternoon_1_title, R.string.reminder_afternoon_1_body),
            line(R.string.reminder_afternoon_2_title, R.string.reminder_afternoon_2_body),
            line(R.string.reminder_afternoon_3_title, R.string.reminder_afternoon_3_body),
            line(R.string.reminder_afternoon_4_title, R.string.reminder_afternoon_4_body),
        )
        CLOSE -> listOf(
            ReminderCopy(
                L10n.text(R.string.reminder_close_1_title),
                L10n.text(R.string.reminder_close_1_body, CupSide.SUGAR.characterNameWithGwa, CupSide.CAFFEINE.characterName),
            ),
            line(R.string.reminder_close_2_title, R.string.reminder_close_2_body),
            line(R.string.reminder_close_3_title, R.string.reminder_close_3_body),
        )
        NOT_FED -> listOf(
            line(R.string.reminder_not_fed_1_title, R.string.reminder_not_fed_1_body),
            ReminderCopy(
                L10n.text(R.string.reminder_not_fed_2_title, CupSide.SUGAR.characterNameWithGwa, CupSide.CAFFEINE.characterNameWithIga),
                L10n.text(R.string.reminder_not_fed_2_body),
            ),
            line(R.string.reminder_not_fed_3_title, R.string.reminder_not_fed_3_body),
        )
    }

    private fun line(title: Int, body: Int) = ReminderCopy(L10n.text(title), L10n.text(body))

    companion object {
        fun of(code: String): ReminderSlot? = entries.firstOrNull { it.code == code }
    }
}

data class ReminderCopy(val title: String, val body: String)

/**
 * 예약할 알림 하나. [id]는 날짜·시각마다 하나라 다시 예약하거나 지울 때 이 값으로 찾는다.
 * 문구는 울릴 때 [ReminderSlot.copy]([variant])로 만든다. 예약 뒤 앱 언어·별명을 바꿔도 울리는 순간의 값이 들어간다.
 */
data class ReminderAlarm(val id: String, val at: Instant, val slot: ReminderSlot, val variant: Int)

/** 무엇을 언제 예약할지(시각의 순수 함수). */
object ReminderPlan {
    const val HORIZON_DAYS = 7

    fun id(day: DayKey, slot: ReminderSlot): String = "reminder-${day.rawValue}-${slot.code}"

    /** 오늘(달력 날짜)부터 [HORIZON_DAYS]일, 아직 안 지난 시각만. 이미 먹인 날([fedDay], `DayKey.rawValue`)의 밤 10시는 뺀다. */
    fun alarms(now: Instant, zone: ZoneId, fedDay: String?): List<ReminderAlarm> {
        val today = now.atZone(zone).toLocalDate()
        return (0 until HORIZON_DAYS).flatMap { offset ->
            val date = today.plusDays(offset.toLong())
            val day = DayKey.of(date)
            ReminderSlot.entries.mapNotNull { slot ->
                if (slot == ReminderSlot.NOT_FED && day.rawValue == fedDay) return@mapNotNull null
                val at = date.atTime(LocalTime.of(slot.hour, slot.minute)).atZone(zone).toInstant()
                if (!at.isAfter(now)) return@mapNotNull null
                ReminderAlarm(id(day, slot), at, slot, date.toEpochDay().toInt())
            }
        }
    }
}

/**
 * 하루 알림 네 개(iOS Settings/CloseReminder.swift). 기기 안에서만 예약하는 로컬 알림이다(서버 없음).
 * 밤 10시는 먹인 날 울리면 안 되므로 앞으로 [ReminderPlan.HORIZON_DAYS]일치를 날짜별로 예약해 두고 먹이면 그날 것만 지운다.
 * 앱이 앞으로 올 때·기기를 다시 켰을 때·시간대가 바뀌었을 때 다시 예약한다. 그 기간 넘게 앱을 안 열면 알림도 멈춘다(iOS와 같음).
 * 정확한 시각 권한을 따로 받지 않는 부정확 알람이라 절전 중에는 늦게 울릴 수 있다(대표님 2026-11-28).
 * 권한(Android 13+ 알림 권한)은 화면이 묻고, 허락된 뒤에 [enable]을 부른다.
 */
object CloseReminder {
    /** iOS와 같은 저장 키. */
    const val ENABLED_KEY = "closeReminderEnabled"

    /** 첫 마감 뒤 한 번만 묻는다. 답과 상관없이 물었으면 참. */
    const val ASKED_KEY = "closeReminderAsked"

    /** 마지막으로 오늘 마감(먹이기)을 한 날(`DayKey.rawValue`). 그날 밤 10시 알림을 다시 예약하지 않는다. */
    private const val FED_DAY_KEY = "reminderFedDay"

    /** 지금 걸어 둔 알람 id. AlarmManager는 걸린 알람을 알려 주지 않아서 직접 적어 둔다. */
    private const val SCHEDULED_KEY = "reminderScheduled"

    const val CHANNEL_ID = "reminders"
    const val ACTION_FIRE = "com.sugarcap.app.REMINDER"
    const val EXTRA_SLOT = "slot"
    const val EXTRA_VARIANT = "variant"
    private const val TAG = "SugarCapReminder"

    fun isEnabled(context: Context): Boolean = AppPreferences.of(context).getBoolean(ENABLED_KEY, false)

    fun canNotify(context: Context): Boolean = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    /** 켠다. 기기에서 알림이 막혀 있으면 켜지 않고 거짓. */
    fun enable(context: Context): Boolean {
        val preferences = AppPreferences.of(context)
        if (!canNotify(context)) {
            preferences.edit().putBoolean(ENABLED_KEY, false).apply()
            return false
        }
        preferences.edit().putBoolean(ENABLED_KEY, true).apply()
        schedule(context, Instant.now())
        return true
    }

    fun disable(context: Context) {
        AppPreferences.of(context).edit().putBoolean(ENABLED_KEY, false).apply()
        cancelScheduled(context)
    }

    /** 켜져 있으면 다시 예약한다. 기기 설정에서 알림을 막아 버렸으면 앱 쪽 스위치도 끈다. 켜져 있는지 돌려준다. */
    fun refresh(context: Context): Boolean {
        if (!isEnabled(context)) return false
        if (!canNotify(context)) {
            disable(context)
            return false
        }
        schedule(context, Instant.now())
        return true
    }

    /** 오늘 마감(먹이기)을 했다. 그날 밤 10시 "아직 안 먹였어요"를 지운다. */
    fun markFed(context: Context, day: DayKey) {
        val preferences = AppPreferences.of(context)
        val id = ReminderPlan.id(day, ReminderSlot.NOT_FED)
        cancel(context, id)
        val scheduled = preferences.getStringSet(SCHEDULED_KEY, emptySet()).orEmpty() - id
        preferences.edit().putString(FED_DAY_KEY, day.rawValue).putStringSet(SCHEDULED_KEY, scheduled).apply()
    }

    private fun schedule(context: Context, now: Instant) {
        cancelScheduled(context)
        ensureChannel(context)
        val preferences = AppPreferences.of(context)
        val alarms = ReminderPlan.alarms(now, ZoneId.systemDefault(), preferences.getString(FED_DAY_KEY, null))
        val manager = context.getSystemService(AlarmManager::class.java)
        for (alarm in alarms) {
            val intent = fireIntent(context, alarm.id)
                .putExtra(EXTRA_SLOT, alarm.slot.code)
                .putExtra(EXTRA_VARIANT, alarm.variant)
            val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.at.toEpochMilli(), pending)
        }
        preferences.edit().putStringSet(SCHEDULED_KEY, alarms.map { it.id }.toSet()).apply()
        Log.i(TAG, "알림 ${alarms.size}개 예약")
    }

    private fun cancelScheduled(context: Context) {
        val preferences = AppPreferences.of(context)
        preferences.getStringSet(SCHEDULED_KEY, emptySet()).orEmpty().forEach { cancel(context, it) }
        preferences.edit().remove(SCHEDULED_KEY).apply()
    }

    private fun cancel(context: Context, id: String) {
        val pending = PendingIntent.getBroadcast(
            context, 0, fireIntent(context, id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        ) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pending)
        pending.cancel()
    }

    /** 알람마다 data URI가 달라서 같은 receiver로 가도 PendingIntent가 따로 잡힌다(extras는 구분에 안 쓰인다). */
    private fun fireIntent(context: Context, id: String): Intent =
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE).setData(Uri.parse("sugarcap://reminder/$id"))

    /** 울리는 순간의 앱 언어·별명으로 문구를 만든다. 앱이 꺼져 있어도 receiver에서 불린다. */
    fun copy(context: Context, slot: ReminderSlot, variant: Int): ReminderCopy {
        L10n.install(ContextLookup(context))
        Nickname.load(AppPreferences.of(context), CupSide.entries.map { it.characterId })
        return slot.copy(variant)
    }

    /** 전용 알림음(iOS와 같은 0.7초 얼음 소리). 채널 소리는 처음 만들 때 굳는다. */
    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) {
            // 채널은 처음 만들 때 이름이 굳는다. 앱 언어를 바꾸면 이름·설명만 다시 넣는다(소리·중요도는 사용자 설정이 남는다).
            existing.name = context.getString(R.string.reminder_channel_name)
            existing.description = context.getString(R.string.reminder_channel_description)
            manager.createNotificationChannel(existing)
            return
        }
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.reminder_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = context.getString(R.string.reminder_channel_description)
        val sound = Uri.Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(context.packageName)
            .appendPath("raw")
            .appendPath(context.resources.getResourceEntryName(R.raw.notification_ice))
            .build()
        channel.setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
        manager.createNotificationChannel(channel)
    }
}
