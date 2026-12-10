package com.example.smartclock.alarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.smartclock.App
import com.example.smartclock.MainActivity
import com.example.smartclock.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class StopwatchState(
    val running: Boolean = false,
    /** 실행 중일 때 시작 기준 (elapsedRealtime − 누적) */
    val base: Long = 0,
    /** 멈췄을 때 누적 시간 */
    val accumulated: Long = 0,
    /** 랩 기록 (누적 시간 기준, 오래된 것부터) */
    val laps: List<Long> = emptyList(),
) {
    fun elapsed(nowElapsed: Long = SystemClock.elapsedRealtime()): Long =
        if (running) nowElapsed - base else accumulated
}

/** 스톱워치: 화면을 나가도 계속 흐르고, 진행 중엔 알림에 표시된다. */
object StopwatchController {
    const val NOTIF_ID = 2002
    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(StopwatchState())
    val state: StateFlow<StopwatchState> = _state.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("stopwatch", Context.MODE_PRIVATE)
        var s = StopwatchState(
            running = prefs.getBoolean("running", false),
            base = prefs.getLong("base", 0),
            accumulated = prefs.getLong("acc", 0),
            laps = prefs.getString("laps", "")!!.split(',').mapNotNull { it.toLongOrNull() },
        )
        // 재부팅하면 elapsedRealtime 이 초기화되므로 실행 중이던 기록은 이어갈 수 없다
        if (s.running && prefs.getInt("boot", -1) != bootCount(context)) s = StopwatchState()
        _state.value = s
    }

    private fun set(context: Context, s: StopwatchState) {
        _state.value = s
        prefs.edit().putBoolean("running", s.running).putLong("base", s.base).putLong("acc", s.accumulated)
            .putString("laps", s.laps.joinToString(",")).putInt("boot", bootCount(context)).apply()
        refreshNotification(context)
        StopwatchService.sync(context, isActive(s))
    }

    fun isActive(s: StopwatchState = _state.value) = s.running || s.accumulated != 0L

    /**
     * 스톱워치 서비스가 1초마다 알림을 직접 다시 그리는 중인지.
     * 알림의 크로노미터가 스스로 세면 실제 초와 조금씩 어긋나서 가끔 2초씩 건너뛰므로,
     * 서비스가 살아 있으면 초가 바뀌는 순간마다 고정된 값으로 다시 그리고 서비스가 없을 때만 스스로 센다.
     */
    @Volatile var serviceTicking = false

    private fun bootCount(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    fun start(context: Context) {
        val s = _state.value
        if (s.running) return
        set(context, s.copy(running = true, base = SystemClock.elapsedRealtime() - s.accumulated))
    }

    fun pause(context: Context) {
        val s = _state.value
        if (!s.running) return
        set(context, s.copy(running = false, accumulated = s.elapsed()))
    }

    fun lap(context: Context) {
        val s = _state.value
        if (!s.running) return
        val t = s.elapsed()
        if (s.laps.isNotEmpty() && t <= s.laps.last()) return // 같은 순간 중복 입력
        set(context, s.copy(laps = s.laps + t))
    }

    /** 랩 하나 삭제: 그 구간 시간은 다음 랩에 합쳐진다 (전체 시간은 그대로). */
    fun deleteLap(context: Context, index: Int) {
        val s = _state.value
        if (index !in s.laps.indices) return
        set(context, s.copy(laps = s.laps.toMutableList().apply { removeAt(index) }))
    }

    /** 측정은 계속하고 랩 기록만 모두 지운다. */
    fun clearLaps(context: Context) {
        val s = _state.value
        if (s.laps.isEmpty()) return
        set(context, s.copy(laps = emptyList()))
    }

    fun reset(context: Context) = set(context, StopwatchState())

    fun refreshNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val n = buildNotification(context)
        if (n == null) nm.cancel(NOTIF_ID)
        else runCatching { nm.notify(NOTIF_ID, n) }
    }

    fun buildNotification(context: Context): android.app.Notification? {
        val s = _state.value
        if (!isActive(s)) return null
        val open = PendingIntent.getActivity(
            context, NOTIF_ID,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_STOPWATCH)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(context, App.CHANNEL_STOPWATCH)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("스톱워치")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        val stop = ClockNotificationView.Button(R.drawable.ic_n_stop, "종료", ControlReceiver.SW_RESET)
        if (s.running) {
            b.setContentText(if (s.laps.isEmpty()) "측정 중" else "랩 ${s.laps.size}")
            ClockNotificationView.apply(
                b, context, base = SystemClock.elapsedRealtime() - s.elapsed(), countDown = false, running = !serviceTicking,
                label = if (s.laps.isEmpty()) "스톱워치" else "스톱워치 · 랩 ${s.laps.size}",
                buttons = listOf(
                    ClockNotificationView.Button(R.drawable.ic_n_flag, "랩", ControlReceiver.SW_LAP),
                    stop,
                    ClockNotificationView.Button(R.drawable.ic_n_pause, "일시정지", ControlReceiver.SW_PAUSE),
                ),
            )
        } else {
            b.setContentText("일시정지 · ${formatStopwatch(s.accumulated)}")
            ClockNotificationView.apply(
                b, context, base = SystemClock.elapsedRealtime() - s.accumulated, countDown = false, running = false,
                label = "스톱워치 · 일시정지",
                buttons = listOf(
                    stop.copy(primary = true),
                    ClockNotificationView.Button(R.drawable.ic_n_play, "재생", ControlReceiver.SW_START),
                ),
            )
        }
        b.setShowWhen(false)
        return b.build()
    }
}

fun formatStopwatch(ms: Long): String {
    val cs = (ms / 10) % 100
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d.%02d".format(h, m, s, cs) else "%02d:%02d.%02d".format(m, s, cs)
}
