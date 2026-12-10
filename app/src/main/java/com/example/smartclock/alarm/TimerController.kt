package com.example.smartclock.alarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.app.NotificationCompat
import com.example.smartclock.App
import com.example.smartclock.MainActivity
import com.example.smartclock.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TimerStatus { IDLE, RUNNING, PAUSED }

data class TimerState(
    val status: TimerStatus = TimerStatus.IDLE,
    /** 처음 설정한 길이 */
    val totalMs: Long = 0,
    /** RUNNING: 끝나는 시각 (wall clock, epoch millis) */
    val endAt: Long = 0,
    /** PAUSED: 남은 시간 */
    val remainingMs: Long = 0,
    /** 마지막으로 쓴 길이 (다음에 바로 다시 시작할 수 있게) */
    val lastDurationMs: Long = 5 * 60_000L,
) {
    fun remaining(now: Long = System.currentTimeMillis()): Long = when (status) {
        TimerStatus.RUNNING -> (endAt - now).coerceAtLeast(0)
        TimerStatus.PAUSED -> remainingMs
        TimerStatus.IDLE -> 0
    }
}

/** 타이머: 앱이 꺼져 있어도 AlarmManager 로 끝나는 시각에 울린다. */
object TimerController {
    const val NOTIF_ID = 2001
    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(TimerState())
    val state: StateFlow<TimerState> = _state.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("timer", Context.MODE_PRIVATE)
        _state.value = TimerState(
            status = runCatching { TimerStatus.valueOf(prefs.getString("status", "IDLE")!!) }.getOrDefault(TimerStatus.IDLE),
            totalMs = prefs.getLong("total", 0),
            endAt = prefs.getLong("endAt", 0),
            remainingMs = prefs.getLong("remaining", 0),
            lastDurationMs = prefs.getLong("last", 5 * 60_000L),
        )
    }

    private fun set(context: Context, s: TimerState) {
        _state.value = s
        prefs.edit()
            .putString("status", s.status.name).putLong("total", s.totalMs).putLong("endAt", s.endAt)
            .putLong("remaining", s.remainingMs).putLong("last", s.lastDurationMs).apply()
        updateNotification(context, s)
        TimerService.sync(context, s.status != TimerStatus.IDLE)
    }

    fun start(context: Context, durationMs: Long) {
        if (durationMs <= 0) return
        val s = TimerState(TimerStatus.RUNNING, durationMs, System.currentTimeMillis() + durationMs, 0, durationMs)
        set(context, s)
        AlarmScheduler.setExact(context, s.endAt, AlarmScheduler.timerPendingIntent(context))
    }

    fun pause(context: Context) {
        val s = _state.value
        if (s.status != TimerStatus.RUNNING) return
        cancelAlarm(context)
        set(context, s.copy(status = TimerStatus.PAUSED, remainingMs = s.remaining()))
    }

    fun resume(context: Context) {
        val s = _state.value
        if (s.status != TimerStatus.PAUSED) return
        val ns = s.copy(status = TimerStatus.RUNNING, endAt = System.currentTimeMillis() + s.remainingMs)
        set(context, ns)
        AlarmScheduler.setExact(context, ns.endAt, AlarmScheduler.timerPendingIntent(context))
    }

    fun addTime(context: Context, ms: Long) {
        val s = _state.value
        when (s.status) {
            TimerStatus.RUNNING -> {
                val ns = s.copy(endAt = s.endAt + ms, totalMs = s.totalMs + ms)
                set(context, ns)
                AlarmScheduler.setExact(context, ns.endAt, AlarmScheduler.timerPendingIntent(context))
            }
            TimerStatus.PAUSED -> set(context, s.copy(remainingMs = s.remainingMs + ms, totalMs = s.totalMs + ms))
            TimerStatus.IDLE -> Unit
        }
    }

    fun cancel(context: Context) {
        cancelAlarm(context)
        set(context, _state.value.copy(status = TimerStatus.IDLE, endAt = 0, remainingMs = 0))
    }

    /**
     * 끝나는 시각에 울린다. AlarmManager 리시버와 TimerService(예비) 둘 다 부르므로
     * 아직 진행 중일 때만 울려서 두 번 울리지 않게 한다.
     */
    fun fire(context: Context) {
        if (_state.value.status != TimerStatus.RUNNING) return
        onFinished(context)
        androidx.core.content.ContextCompat.startForegroundService(
            context, Intent(context, AlarmService::class.java).setAction(AlarmService.ACTION_RING_TIMER),
        )
    }

    fun onFinished(context: Context) {
        set(context, _state.value.copy(status = TimerStatus.IDLE, endAt = 0, remainingMs = 0))
    }

    /** 재부팅 후: 진행 중이면 다시 예약, 이미 지났으면 정리 */
    fun restoreSchedule(context: Context) {
        val s = _state.value
        if (s.status == TimerStatus.PAUSED) {
            updateNotification(context, s)
            TimerService.sync(context, true)
            return
        }
        if (s.status != TimerStatus.RUNNING) return
        if (s.endAt <= System.currentTimeMillis()) {
            // 꺼져 있는 동안 끝났으면: 30분 이내면 지금 울리고, 오래 지났으면 조용히 정리
            if (System.currentTimeMillis() - s.endAt < 30 * 60_000L) fire(context) else onFinished(context)
        } else {
            AlarmScheduler.setExact(context, s.endAt, AlarmScheduler.timerPendingIntent(context))
            updateNotification(context, s)
            TimerService.sync(context, true)
        }
    }

    private fun cancelAlarm(context: Context) {
        context.getSystemService(android.app.AlarmManager::class.java).cancel(AlarmScheduler.timerPendingIntent(context))
    }

    fun refreshNotification(context: Context) = updateNotification(context, _state.value)

    private fun updateNotification(context: Context, s: TimerState) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val n = buildNotification(context, s)
        if (n == null) nm.cancel(NOTIF_ID)
        else runCatching { nm.notify(NOTIF_ID, n) } // 알림 권한이 없으면 무시
    }

    /**
     * 타이머 서비스가 1초마다 알림을 직접 다시 그리는 중인지.
     * 알림의 크로노미터가 스스로 초를 세면 자기만의 1초 간격으로 돌아서 실제 초와 조금씩 어긋나고,
     * 가끔 숫자가 안 바뀌다가 2초가 한 번에 줄어든다. 그래서 서비스가 살아 있으면
     * 초가 바뀌는 순간마다 고정된 값으로 다시 그리고, 서비스가 없을 때만 크로노미터가 스스로 센다.
     */
    @Volatile var serviceTicking = false

    fun buildNotification(context: Context, s: TimerState): android.app.Notification? {
        if (s.status == TimerStatus.IDLE) return null
        val open = PendingIntent.getActivity(
            context, NOTIF_ID,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TIMER)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(context, App.CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("타이머")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        val stop = ClockNotificationView.Button(R.drawable.ic_n_stop, "종료", ControlReceiver.TM_CANCEL)
        val remaining = s.remaining()
        // 남은 시간 카운트다운 (elapsedRealtime 기준으로 환산).
        // 크로노미터는 초를 버림하므로 +999ms 해서 앱 화면처럼 올림으로 보이게 한다 (마지막 1초 = 00:01)
        val base = android.os.SystemClock.elapsedRealtime() + remaining + 999
        if (s.status == TimerStatus.RUNNING && remaining <= 0) {
            // 끝난 순간: 울림이 시작될 때까지 00:00 에 멈춰 둔다 (마이너스로 내려가지 않게)
            b.setContentText("종료")
            ClockNotificationView.apply(
                b, context, android.os.SystemClock.elapsedRealtime(), countDown = true, running = false, label = "타이머 · 종료",
                buttons = listOf(stop),
            )
        } else if (s.status == TimerStatus.RUNNING) {
            b.setContentText("진행 중")
            ClockNotificationView.apply(
                b, context, base, countDown = true, running = !serviceTicking, label = "타이머",
                buttons = listOf(stop, ClockNotificationView.Button(R.drawable.ic_n_pause, "일시정지", ControlReceiver.TM_PAUSE)),
            )
        } else {
            b.setContentText("일시정지 · ${formatDuration(remaining)} 남음")
            ClockNotificationView.apply(
                b, context, base, countDown = true, running = false, label = "타이머 · 일시정지",
                buttons = listOf(stop.copy(primary = true), ClockNotificationView.Button(R.drawable.ic_n_play, "재생", ControlReceiver.TM_RESUME)),
            )
        }
        b.setShowWhen(false)
        return b.build()
    }
}

fun formatDuration(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
