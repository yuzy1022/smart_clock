package com.example.smartclock.alarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.smartclock.App
import com.example.smartclock.MainActivity
import com.example.smartclock.R
import com.example.smartclock.data.Alarm
import com.example.smartclock.data.RepeatMode
import com.example.smartclock.ui.formatDateTime

/** 울리기 전(설정한 시간)부터 알림창에 보여 주는 "다가오는 알람" (여기서 미리 끌 수 있음) */
object UpcomingNotification {
    /** 울리기 얼마 전부터 보여줄지 (설정에서 변경, 0 = 안 보여줌) */
    val leadMs: Long get() = com.example.smartclock.data.ClockPrefs.upcomingLeadMinutes.value * 60_000L
    private const val NOTIF_BASE = 100_000

    fun show(context: Context, alarm: Alarm, at: Long) {
        val snoozing = alarm.snoozeUntil?.let { it > System.currentTimeMillis() } == true
        // 한 번만 울리는 알람이면 "끄기", 다음에도 울리는 알람이면 "이번만 건너뛰기"
        val repeats = alarm.repeatMode == RepeatMode.WEEKLY && alarm.days.isNotEmpty() ||
            alarm.repeatMode == RepeatMode.DATES && alarm.dates.size > 1
        val actionLabel = when {
            snoozing -> "다시 알림 끄기"
            repeats -> "이번만 건너뛰기"
            else -> "지금 끄기"
        }
        val time = formatDateTime(context, at)
        val text = buildString {
            append(if (snoozing) "다시 알림 · $time" else time)
            if (alarm.label.isNotBlank()) append(" · ${alarm.label}")
        }
        val open = PendingIntent.getActivity(
            context, NOTIF_BASE + alarm.id,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_ALARM)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, App.CHANNEL_UPCOMING)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("다가오는 알람")
            .setContentText(text)
            .setContentIntent(open)
            .setShowWhen(false)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, actionLabel, skipPendingIntent(context, alarm.id))
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(NOTIF_BASE + alarm.id, n) }
    }

    fun cancel(context: Context, alarmId: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIF_BASE + alarmId)
    }

    private fun skipPendingIntent(context: Context, id: Int): PendingIntent = PendingIntent.getBroadcast(
        context, NOTIF_BASE + id,
        Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_SKIP_NEXT)
            .putExtra(AlarmReceiver.EXTRA_ALARM_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
