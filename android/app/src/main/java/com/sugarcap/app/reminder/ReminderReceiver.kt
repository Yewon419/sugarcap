package com.sugarcap.app.reminder

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.sugarcap.app.MainActivity
import com.sugarcap.app.R

/** 예약한 시각에 알림을 띄운다. 문구는 이때 그 순간의 앱 언어로 만든다(iOS는 예약할 때 굳는다). 누르면 앱을 연다. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != CloseReminder.ACTION_FIRE) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val slot = intent.getStringExtra(CloseReminder.EXTRA_SLOT)?.let(ReminderSlot::of)
        if (slot == null || !intent.hasExtra(CloseReminder.EXTRA_VARIANT)) {
            Log.e(TAG, "알림 종류 없음: ${intent.data}")
            return
        }
        val copy = CloseReminder.copy(context, slot, intent.getIntExtra(CloseReminder.EXTRA_VARIANT, 0))
        CloseReminder.ensureChannel(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, CloseReminder.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(copy.title)
            .setContentText(copy.body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(intent.data.toString().hashCode(), notification)
    }

    private companion object {
        const val TAG = "SugarCapReminder"
    }
}

/** 기기를 다시 켜면 걸어 둔 알람이 지워지고, 시간대가 바뀌면 시각이 어긋나서 다시 예약한다. */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED -> CloseReminder.refresh(context)
        }
    }
}
