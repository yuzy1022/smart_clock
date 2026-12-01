package com.example.smartclock.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.smartclock.App
import android.widget.Toast
import com.example.smartclock.data.AlarmRepository
import com.example.smartclock.ui.formatDateTime
import com.example.smartclock.data.NextAlarm
import java.time.LocalDateTime

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        App.ensureInit(context)
        when (intent.action) {
            ACTION_FIRE_ALARM -> {
                val id = intent.getIntExtra(EXTRA_ALARM_ID, -1)
                val alarm = AlarmRepository.get(id) ?: return
                val snoozed = alarm.snoozeUntil != null
                if (!alarm.enabled && !snoozed) return
                if (AlarmScheduler.isEarlyFire(context, id)) {
                    // 부팅 직후 시계가 틀렸던 동안 잘못 예약된 것 → 울리지 않고 제 시각으로 다시 예약
                    AlarmScheduler.schedule(context, alarm)
                    return
                }
                // 한 번/날짜 지정 알람 정리 후 다음 회차 예약
                val updated = NextAlarm.afterFired(alarm, LocalDateTime.now())
                AlarmRepository.upsert(updated)
                AlarmScheduler.schedule(context, updated)
                startRinging(context, Intent(context, AlarmService::class.java)
                    .setAction(AlarmService.ACTION_RING_ALARM)
                    .putExtra(EXTRA_ALARM_ID, id))
            }
            ACTION_FIRE_TIMER -> TimerController.fire(context)
            ACTION_UPCOMING -> {
                // 다시 계산해서 아직 2시간 안이 아니면(시간 변경 등) 다시 예약만
                val alarm = AlarmRepository.get(intent.getIntExtra(EXTRA_ALARM_ID, -1)) ?: return
                AlarmScheduler.schedule(context, alarm)
            }
            ACTION_SKIP_NEXT -> {
                val alarm = AlarmRepository.get(intent.getIntExtra(EXTRA_ALARM_ID, -1)) ?: return
                val updated = AlarmScheduler.skipNext(context, alarm)
                val next = updated?.let { AlarmScheduler.nextTriggerMillis(it) }
                Toast.makeText(
                    context,
                    if (next != null) "건너뛰었어요. 다음 알람: ${formatDateTime(context, next)}" else "알람을 껐어요",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            AlarmService.ACTION_SNOOZE, AlarmService.ACTION_DISMISS ->
                context.startService(Intent(context, AlarmService::class.java).setAction(intent.action))
        }
    }

    private fun startRinging(context: Context, service: Intent) {
        ContextCompat.startForegroundService(context, service)
    }

    companion object {
        const val ACTION_FIRE_ALARM = "com.example.smartclock.FIRE_ALARM"
        const val ACTION_FIRE_TIMER = "com.example.smartclock.FIRE_TIMER"
        const val ACTION_UPCOMING = "com.example.smartclock.UPCOMING"
        const val ACTION_SKIP_NEXT = "com.example.smartclock.SKIP_NEXT"
        const val EXTRA_ALARM_ID = "alarm_id"
    }
}

/** 재부팅·시간 변경·앱 업데이트 후 알람을 다시 예약 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        App.ensureInit(context)
        // 재부팅 직후 = 꺼져 있던 동안 놓친 알람 확인.
        // 부팅 직후 시계가 잠깐 틀렸다가 네트워크 시간으로 고쳐지는 폰도 있어서, 부팅 10분 안의 시간 변경도 포함
        val boot = intent.action in setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON",
        ) || (intent.action == Intent.ACTION_TIME_CHANGED && android.os.SystemClock.elapsedRealtime() < 10 * 60_000L)
        AlarmScheduler.rescheduleAll(context, afterBoot = boot)
        StopwatchController.refreshNotification(context)
    }
}
