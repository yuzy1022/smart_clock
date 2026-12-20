package com.example.smartclock.alarm

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.smartclock.App
import com.example.smartclock.R
import com.example.smartclock.data.AlarmRepository
import com.example.smartclock.data.AlarmSound
import com.example.smartclock.data.ClockPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 지금 울리고 있는 것 (울림 화면이 관찰) */
data class Ringing(
    val isTimer: Boolean,
    val alarmId: Int = -1,
    val label: String = "",
    val snoozeMinutes: Int = 5,
    val startedAt: Long = System.currentTimeMillis(),
)

object RingingState {
    private val _current = MutableStateFlow<Ringing?>(null)
    val current: StateFlow<Ringing?> = _current.asStateFlow()
    internal fun set(r: Ringing?) { _current.value = r }
}

/** 알람·타이머 소리/진동을 내는 포그라운드 서비스 */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var screenLock: PowerManager.WakeLock? = null
    private var buttonReceiver: android.content.BroadcastReceiver? = null
    private var mediaSession: android.media.session.MediaSession? = null
    private var ringStartedAt = 0L
    private var focusRequest: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    /** 10분 동안 아무도 끄지 않으면 자동으로 멈춘다 */
    private val timeout = Runnable { stopRinging(snooze = false) }

    /**
     * 알림창을 열어 둔 채로 울리기 시작하면 시스템이 팝업(헤드업 알림)을 띄우지 않고,
     * 알림창을 닫아도 다시 띄워 주지 않는다. 앱은 알림창이 닫히는 순간을 알 수 없으므로
     * 울리는 동안 화면이 켜져 있고 잠금이 풀려 있으면 몇 초마다 알림을 새 내용으로 다시 올려
     * 알림창을 닫으면 곧 팝업이 다시 뜨게 한다. (잠금 화면·울림 화면이 떠 있을 때는 하지 않음)
     */
    private val realert = object : Runnable {
        override fun run() {
            val r = RingingState.current.value ?: return
            val interactive = getSystemService(PowerManager::class.java).isInteractive
            val locked = getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked
            if (interactive && !locked && !AlarmActivity.visible) {
                runCatching { getSystemService(android.app.NotificationManager::class.java).notify(NOTIF_ID, buildNotification(r)) }
            }
            handler.postDelayed(this, REALERT_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        App.ensureInit(this)
        when (intent?.action) {
            ACTION_RING_ALARM -> {
                val alarm = AlarmRepository.get(intent.getIntExtra(AlarmReceiver.EXTRA_ALARM_ID, -1))
                if (alarm == null) { stopSelfIfIdle(); return START_NOT_STICKY }
                val r = Ringing(false, alarm.id, alarm.label, alarm.snoozeMinutes)
                begin(r, alarm.sound, alarm.vibrate)
            }
            ACTION_RING_TIMER -> begin(Ringing(true, label = "타이머"), ClockPrefs.timerSound.value, ClockPrefs.timerVibrate.value)
            ACTION_SNOOZE -> stopRinging(snooze = true)
            ACTION_DISMISS -> stopRinging(snooze = false)
            else -> stopSelfIfIdle()
        }
        return START_NOT_STICKY
    }

    private fun stopSelfIfIdle() {
        if (RingingState.current.value == null) stopSelf()
    }

    private fun begin(r: Ringing, sound: AlarmSound, vibrate: Boolean) {
        // 다른 것이 울리고 있었다면 그것은 그냥 끈다 (알람이면 다시 알림 처리)
        RingingState.current.value?.let { prev -> if (!prev.isTimer) snoozeAlarm(prev) }
        stopOutputs()

        startForegroundCompat(buildNotification(r))
        RingingState.set(r)

        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmartClock:ringing")
            .apply { acquire(RING_TIMEOUT_MS + 5_000) }

        if (sound != AlarmSound.Silent) playSound(sound)
        if (vibrate) startVibration()
        ringStartedAt = android.os.SystemClock.elapsedRealtime()
        if (ClockPrefs.buttonsDismiss.value) listenHardwareButtons()

        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, RING_TIMEOUT_MS)
        handler.removeCallbacks(realert)
        handler.postDelayed(realert, REALERT_MS)

        // 샤오미에서 "백그라운드에서 팝업 창 표시" 권한이 있으면 바로 화면이 뜬다. 없으면 전체 화면 알림으로 표시.
        runCatching {
            startActivity(Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
        }
    }

    /**
     * 울리는 동안 전원·볼륨 버튼을 누르면 끈다 (잠금 화면·다른 앱 사용 중 모두).
     * - 전원: 화면이 꺼지면(SCREEN_OFF) 끈다. 화면이 시간 초과로 꺼지지 않도록 울리는 동안 화면을 켜 둔다.
     * - 볼륨: 원격 볼륨 미디어 세션으로 버튼을 받고, 그래도 볼륨이 바뀌면(VOLUME_CHANGED) 끈다.
     */
    @Suppress("DEPRECATION")
    private fun listenHardwareButtons() {
        screenLock = getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "SmartClock:ringingScreen",
        ).apply { runCatching { acquire(RING_TIMEOUT_MS + 5_000) } }

        buttonReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // 울리기 시작한 직후의 이벤트(화면 켜짐 처리 등)는 무시
                if (android.os.SystemClock.elapsedRealtime() - ringStartedAt < 800) return
                Log.i(TAG, "버튼으로 끄기: ${i.action}")
                stopRinging(snooze = false)
            }
        }.also {
            val filter = android.content.IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction("android.media.VOLUME_CHANGED_ACTION")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(it, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(it, filter)
            }
        }

        mediaSession = runCatching {
            android.media.session.MediaSession(this, "SmartClockRinging").apply {
                // 콜백이 있어야 볼륨 조절이 VolumeProvider 까지 전달된다
                setCallback(object : android.media.session.MediaSession.Callback() {}, handler)
                setPlaybackToRemote(object : android.media.VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
                    override fun onAdjustVolume(direction: Int) {
                        if (direction != 0) handler.post { stopRinging(snooze = false) }
                    }
                })
                setPlaybackState(
                    android.media.session.PlaybackState.Builder()
                        .setState(android.media.session.PlaybackState.STATE_PLAYING, 0, 1f).build(),
                )
                isActive = true
            }
        }.getOrNull()
    }

    private fun stopHardwareButtons() {
        buttonReceiver?.let { runCatching { unregisterReceiver(it) } }
        buttonReceiver = null
        mediaSession?.runCatching { isActive = false; release() }
        mediaSession = null
        screenLock?.takeIf { it.isHeld }?.release()
        screenLock = null
    }

    private fun stopRinging(snooze: Boolean) {
        if (RingingState.current.value == null && buttonReceiver == null) { stopSelf(); return }
        val r = RingingState.current.value
        if (r != null && !r.isTimer && snooze) snoozeAlarm(r)
        if (r != null && !r.isTimer && !snooze) deleteIfDone(this, r.alarmId)
        stopOutputs()
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(realert)
        RingingState.set(null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** "울린 후 삭제" 알람이 더 울릴 일이 없으면 목록에서 지운다 */
    private fun deleteIfDone(context: Context, id: Int) {
        val alarm = AlarmRepository.get(id) ?: return
        if (alarm.deleteAfterRing && !alarm.enabled) {
            AlarmScheduler.cancel(context, id)
            AlarmRepository.delete(id)
        }
    }

    private fun snoozeAlarm(r: Ringing) {
        val alarm = AlarmRepository.get(r.alarmId) ?: return
        val updated = alarm.copy(snoozeUntil = System.currentTimeMillis() + r.snoozeMinutes * 60_000L)
        AlarmRepository.upsert(updated)
        AlarmScheduler.schedule(this, updated)
    }

    private fun playSound(sound: AlarmSound) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val am = getSystemService(AudioManager::class.java)
        focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build()
            .also { am.requestAudioFocus(it) }

        val candidates = buildList {
            if (sound is AlarmSound.Custom) add(Uri.parse(sound.uri))
            RingtoneManager.getActualDefaultRingtoneUri(this@AlarmService, RingtoneManager.TYPE_ALARM)?.let(::add)
            add(Settings.System.DEFAULT_ALARM_ALERT_URI)
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let(::add)
        }
        for (uri in candidates) {
            try {
                player = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(this@AlarmService, uri)
                    isLooping = true
                    prepare()
                    // 볼륨은 시스템 '알람 볼륨'을 그대로 따른다 (setVolume 은 그 안에서의 비율 0~1)
                    startFadeIn(this)
                    start()
                }
                return
            } catch (e: Exception) {
                Log.w(TAG, "재생 실패: $uri", e)
                player?.release(); player = null
            }
        }
    }

    private val fadeStep = object : Runnable {
        var startedAt = 0L
        var durationMs = 0L
        override fun run() {
            val p = player ?: return
            val t = ((android.os.SystemClock.elapsedRealtime() - startedAt).toFloat() / durationMs).coerceIn(0f, 1f)
            // 귀에 고르게 커지도록 제곱 곡선 (시작 5%)
            val v = 0.05f + 0.95f * t * t
            runCatching { p.setVolume(v, v) }
            if (t < 1f) handler.postDelayed(this, 250)
        }
    }

    /** 점점 크게 울리기 (설정에서 끄면 처음부터 알람 볼륨 그대로) */
    private fun startFadeIn(p: MediaPlayer) {
        handler.removeCallbacks(fadeStep)
        val sec = ClockPrefs.fadeInSeconds.value
        if (sec <= 0) { p.setVolume(1f, 1f); return }
        fadeStep.startedAt = android.os.SystemClock.elapsedRealtime()
        fadeStep.durationMs = sec * 1000L
        p.setVolume(0.05f, 0.05f)
        handler.postDelayed(fadeStep, 250)
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = v
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    private fun stopOutputs() {
        handler.removeCallbacks(fadeStep)
        player?.runCatching { stop(); release() }
        player = null
        vibrator?.cancel()
        vibrator = null
        focusRequest?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focusRequest = null
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        stopHardwareButtons()
    }

    override fun onDestroy() {
        stopOutputs()
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(realert)
        RingingState.set(null)
        super.onDestroy()
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun buildNotification(r: Ringing): Notification {
        val fullScreen = PendingIntent.getActivity(
            this, 1, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun action(a: String, code: Int) = PendingIntent.getBroadcast(
            this, code, Intent(this, AlarmReceiver::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (r.isTimer) "타이머 종료" else r.label.ifBlank { "알람" }
        val timeText = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(r.startedAt))
        // 다시 올릴 때마다 글이 달라야 시스템이 "새 알림"으로 보고 팝업을 다시 띄운다 (펼친 모양에는 안 보이는 글)
        val elapsed = ((System.currentTimeMillis() - r.startedAt) / 1000).coerceAtLeast(0)
        val statusText = if (elapsed < 1) timeText else "$timeText · ${elapsed / 60}분 ${elapsed % 60}초째 울리는 중"
        val snoozeLabel = if (r.isTimer) null else "다시 알림 ${r.snoozeMinutes}분"
        val dismissIntent = action(ACTION_DISMISS, 12)
        val snoozeIntent = if (r.isTimer) null else action(ACTION_SNOOZE, 11)

        // 펼치지 않아도 버튼이 보이는 커스텀 모양 (접힘·펼침·헤드업 모두)
        fun views(layout: Int) = android.widget.RemoteViews(packageName, layout).apply {
            setTextViewText(R.id.r_title, title)
            setTextViewText(R.id.r_text, if (r.isTimer) "$timeText · 시간이 다 됐어요" else timeText)
            if (snoozeIntent != null) {
                setTextViewText(R.id.r_btn_snooze, snoozeLabel)
                val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
                setTextColor(R.id.r_btn_snooze, if (night) 0xFFF2F2F2.toInt() else 0xFF202124.toInt())
                setOnClickPendingIntent(R.id.r_btn_snooze, snoozeIntent)
            } else {
                setViewVisibility(R.id.r_btn_snooze, android.view.View.GONE)
            }
            setOnClickPendingIntent(R.id.r_btn_dismiss, dismissIntent)
        }

        return NotificationCompat.Builder(this, App.CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(title)
            .setContentText(statusText)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views(R.layout.notif_ring))
            .setCustomHeadsUpContentView(views(R.layout.notif_ring_headsup))
            .setCustomBigContentView(views(R.layout.notif_ring_big))
            .build()
    }

    companion object {
        private const val TAG = "AlarmService"
        private const val NOTIF_ID = 1001
        private const val RING_TIMEOUT_MS = 10 * 60_000L
        private const val REALERT_MS = 3_000L

        const val ACTION_RING_ALARM = "com.example.smartclock.RING_ALARM"
        const val ACTION_RING_TIMER = "com.example.smartclock.RING_TIMER"
        const val ACTION_SNOOZE = "com.example.smartclock.SNOOZE"
        const val ACTION_DISMISS = "com.example.smartclock.DISMISS"

        fun isVolumeOrPowerKey(keyCode: Int) = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_MUTE

        fun snooze(context: Context) =
            context.startService(Intent(context, AlarmService::class.java).setAction(ACTION_SNOOZE))

        fun dismiss(context: Context) =
            context.startService(Intent(context, AlarmService::class.java).setAction(ACTION_DISMISS))
    }
}
