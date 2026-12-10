package com.example.smartclock.alarm

import android.app.Service
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.PowerManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.smartclock.App

/**
 * 타이머가 진행 중이거나 일시정지된 동안 유지되는 포그라운드 서비스.
 * - 샤오미 등에서 백그라운드 앱이 정리되어 AlarmManager 알림이 안 오거나 늦는 경우에 대비해,
 *   끝나는 시각에 여기서도 직접 울린다 (먼저 온 쪽만 울림).
 * - 끝나는 순간 알림의 카운트다운을 00:00 으로 멈춰 마이너스로 내려가지 않게 한다.
 * - 일시정지 중에도 유지해서, 일시정지/재생할 때 알림이 사라졌다 다시 생기지 않게 한다.
 */
class TimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val freeze = Runnable { TimerController.refreshNotification(this) }
    private val check = Runnable { checkFinished() }

    /** 남은 시간의 초가 바뀌는 순간(조금 뒤)마다 알림을 다시 그린다. 화면이 꺼져 있으면 쉰다. */
    private val tick = object : Runnable {
        override fun run() {
            val s = TimerController.state.value
            if (s.status != TimerStatus.RUNNING) return
            val left = s.endAt - System.currentTimeMillis()
            if (left <= 0) return // 끝나는 처리는 freeze/check 가 한다
            if (!getSystemService(PowerManager::class.java).isInteractive) return // 화면이 켜지면 다시 시작
            TimerController.refreshNotification(this@TimerService)
            handler.postDelayed(this, left % 1000 + TICK_LAG_MS)
        }
    }
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            handler.removeCallbacks(tick)
            handler.post(tick)
        }
    }
    private var screenOnRegistered = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        App.ensureInit(this)
        val s = TimerController.state.value
        // 처음 올리는 알림부터 고정 값으로 (이어서 tick 이 1초마다 다시 그림)
        TimerController.serviceTicking = s.status == TimerStatus.RUNNING
        val n = TimerController.buildNotification(this, s)
        if (s.status == TimerStatus.IDLE || n == null) {
            TimerController.serviceTicking = false
            stopSelf(); return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(TimerController.NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(TimerController.NOTIF_ID, n)
            }
        } catch (e: Exception) {
            Log.w(TAG, "포그라운드 시작 실패 (AlarmManager 로만 동작)", e)
            TimerController.serviceTicking = false
            TimerController.refreshNotification(this)
            stopSelf(); return START_NOT_STICKY
        }
        handler.removeCallbacks(check)
        handler.removeCallbacks(freeze)
        handler.removeCallbacks(tick)
        if (s.status == TimerStatus.RUNNING) {
            val left = (s.endAt - System.currentTimeMillis()).coerceAtLeast(0)
            handler.postDelayed(freeze, left)
            handler.postDelayed(check, left + GRACE_MS)
            if (!screenOnRegistered) {
                ContextCompat.registerReceiver(
                    this, screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                screenOnRegistered = true
            }
            TimerController.serviceTicking = true
            handler.post(tick)
        }
        return START_STICKY
    }

    private fun checkFinished() {
        val s = TimerController.state.value
        if (s.status != TimerStatus.RUNNING) return
        val left = s.endAt - System.currentTimeMillis()
        if (left > 0) {
            // +1분 등으로 늘어난 경우
            handler.postDelayed(freeze, left)
            handler.postDelayed(check, left + GRACE_MS)
        } else {
            Log.i(TAG, "AlarmManager 가 아직 안 와서 직접 울림")
            TimerController.fire(this)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(check)
        handler.removeCallbacks(freeze)
        handler.removeCallbacks(tick)
        if (screenOnRegistered) runCatching { unregisterReceiver(screenOn) }
        screenOnRegistered = false
        // 이제 알림을 다시 그려 줄 쪽이 없으니 크로노미터가 스스로 세게 한다
        TimerController.serviceTicking = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        // 시스템이 서비스를 정리한 경우 등: 아직 타이머가 있으면 알림만 다시 표시
        TimerController.refreshNotification(this)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TimerService"
        /** AlarmManager 가 정상이면 그쪽이 먼저 울리도록 아주 조금만 늦게 확인 */
        private const val GRACE_MS = 300L
        /** 초가 바뀐 직후에 그리도록 아주 조금 늦게 */
        private const val TICK_LAG_MS = 20L

        /** 타이머가 있으면(진행·일시정지) 서비스 유지, 없으면 종료 */
        fun sync(context: Context, active: Boolean) {
            val i = Intent(context, TimerService::class.java)
            if (active) {
                runCatching { ContextCompat.startForegroundService(context, i) }
                    .onFailure { Log.w(TAG, "서비스 시작 실패", it) }
            } else {
                context.stopService(i)
            }
        }
    }
}
