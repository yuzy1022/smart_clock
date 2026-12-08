package com.example.smartclock.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.smartclock.MainActivity
import com.example.smartclock.data.Alarm
import com.example.smartclock.data.AlarmRepository
import com.example.smartclock.data.HolidayRepository
import com.example.smartclock.data.NextAlarm
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** AlarmManager.setAlarmClock 으로 정확한 시각에 깨운다 (Doze 중에도 울림, 상태바에 알람 아이콘 표시). */
object AlarmScheduler {
    private const val TAG = "AlarmScheduler"
    const val TIMER_REQUEST_CODE = 1_000_000
    private const val UPCOMING_REQUEST_BASE = 500_000

    /** 다음 울림 시각 (다시 알림 포함). epoch millis */
    fun nextTriggerMillis(alarm: Alarm, nowMillis: Long = System.currentTimeMillis()): Long? {
        alarm.snoozeUntil?.let { if (it > nowMillis) return it }
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), ZoneId.systemDefault())
        return NextAlarm.next(alarm, now, HolidayRepository::isHoliday)
            ?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
    }

    /**
     * 다음 한 번만 건너뛰기 (다가오는 알람 알림·목록의 "이번만 끄기").
     * 다시 알림 중이면 다시 알림만 취소. 더 울릴 일이 없고 "울린 후 삭제"면 지운다.
     * @return 저장된 알람 (지웠으면 null)
     */
    fun skipNext(context: Context, alarm: Alarm): Alarm? {
        val snoozing = alarm.snoozeUntil?.let { it > System.currentTimeMillis() } == true
        val updated = if (snoozing) alarm.copy(snoozeUntil = null)
        else NextAlarm.skipNext(alarm, LocalDateTime.now(), HolidayRepository::isHoliday)
        if (!updated.enabled && updated.deleteAfterRing) {
            cancel(context, updated.id)
            AlarmRepository.delete(updated.id)
            return null
        }
        AlarmRepository.upsert(updated)
        schedule(context, updated)
        return updated
    }

    /** 이번 1회만 끄고 나서도 다음에 또 울리는 알람인지 (요일 반복, 남은 날짜 2개 이상) */
    fun repeats(alarm: Alarm): Boolean =
        alarm.repeatMode == com.example.smartclock.data.RepeatMode.WEEKLY && alarm.days.isNotEmpty() ||
            alarm.repeatMode == com.example.smartclock.data.RepeatMode.DATES && alarm.dates.size > 1

    /** 휴대폰이 꺼져 있던 동안 지나간 알람은, 이 시간 안이면 켜지자마자 울린다 */
    private const val MISSED_WINDOW_MS = 30 * 60_000L

    /** 예약해 둔 다음 울림 시각 (재부팅 후 놓친 알람 확인용) */
    private fun scheduled(context: Context) =
        com.example.smartclock.data.Storage.context(context).getSharedPreferences("scheduled", Context.MODE_PRIVATE)

    /**
     * @param afterBoot 재부팅 직후면, 꺼져 있던 동안 놓친 알람(30분 이내)을 바로 울린다
     */
    fun rescheduleAll(context: Context, afterBoot: Boolean = false) {
        val now = System.currentTimeMillis()
        val store = scheduled(context)
        AlarmRepository.alarms.value.forEach { alarm ->
            val was = store.getLong(alarm.id.toString(), 0L)
            if (afterBoot && was in (now - MISSED_WINDOW_MS)..now) {
                Log.i(TAG, "꺼져 있는 동안 놓친 알람 ${alarm.id} → 지금 울림")
                // 리시버가 울리고 나서 다음 회차를 예약한다
                context.sendBroadcast(
                    Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE_ALARM)
                        .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarm.id),
                )
            } else {
                schedule(context, alarm)
                // 부팅 직후 시계가 잠깐 틀린 경우(과거 날짜) 계산이 어긋나므로, 원래 예약 시각을 지켜 둔다
                if (afterBoot && was > now && store.getLong(alarm.id.toString(), 0L) < was) {
                    store.edit().putLong(alarm.id.toString(), was).apply()
                }
            }
        }
        TimerController.restoreSchedule(context)
    }

    /**
     * 시계가 잘못돼 있던 동안 예약된 알람이 너무 일찍 울리려는 것인지.
     * (예약해 둔 시각보다 1분 넘게 이르면 울리지 않고 다시 예약)
     */
    fun isEarlyFire(context: Context, id: Int): Boolean {
        val expected = scheduled(context).getLong(id.toString(), 0L)
        return expected > 0 && System.currentTimeMillis() < expected - 60_000L
    }

    fun schedule(context: Context, alarm: Alarm) {
        val at = nextTriggerMillis(alarm)
        if (at == null) {
            cancel(context, alarm.id)
        } else {
            setExact(context, at, firePendingIntent(context, alarm.id))
            scheduleUpcoming(context, alarm, at)
            scheduled(context).edit().putLong(alarm.id.toString(), at).apply()
        }
    }

    fun cancel(context: Context, id: Int) {
        scheduled(context).edit().remove(id.toString()).apply()
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(firePendingIntent(context, id))
        am.cancel(upcomingPendingIntent(context, id))
        UpcomingNotification.cancel(context, id)
    }

    /** 울리기 전(설정한 시간)에 "다가오는 알람" 알림. 이미 그 시간 안이면 바로 표시 */
    private fun scheduleUpcoming(context: Context, alarm: Alarm, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = upcomingPendingIntent(context, alarm.id)
        am.cancel(pi)
        val lead = UpcomingNotification.leadMs
        if (lead <= 0) { // 설정에서 끔
            UpcomingNotification.cancel(context, alarm.id)
            return
        }
        val showAt = at - lead
        if (showAt <= System.currentTimeMillis()) {
            UpcomingNotification.show(context, alarm, at)
        } else {
            UpcomingNotification.cancel(context, alarm.id)
            // 몇 분 늦어도 괜찮으므로 정확한 알람(상태바 아이콘)은 쓰지 않는다
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, showAt, pi)
        }
    }

    private fun upcomingPendingIntent(context: Context, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, UPCOMING_REQUEST_BASE + id,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_UPCOMING)
                .putExtra(AlarmReceiver.EXTRA_ALARM_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun setExact(context: Context, atMillis: Long, operation: PendingIntent) {
        val am = context.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, operation)
            } else {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, show), operation)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "정확한 알람 권한 없음, 근사 알람으로 대체", e)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, operation)
        }
    }

    private fun firePendingIntent(context: Context, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, id,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE_ALARM)
                .putExtra(AlarmReceiver.EXTRA_ALARM_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun timerPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, TIMER_REQUEST_CODE,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE_TIMER),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
