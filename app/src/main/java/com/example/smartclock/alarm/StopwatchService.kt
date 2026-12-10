package com.example.smartclock.alarm

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.smartclock.App

/**
 * 스톱워치가 진행 중이거나 일시정지된 동안 유지되는 포그라운드 서비스.
 * 진행 중에는 초가 바뀌는 순간마다 알림을 다시 그려서, 알림의 시간이 실제 초에 맞춰 1초씩 올라가게 한다.
 * (화면이 꺼져 있으면 쉬고, 켜지면 바로 다시 그림)
 */
class StopwatchService : Service() {
    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            val s = StopwatchController.state.value
            if (!s.running) return
            if (!getSystemService(PowerManager::class.java).isInteractive) return // 화면이 켜지면 다시 시작
            StopwatchController.refreshNotification(this@StopwatchService)
            val elapsed = s.elapsed(SystemClock.elapsedRealtime())
            handler.postDelayed(this, 1000 - elapsed % 1000 + TICK_LAG_MS)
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
        val s = StopwatchController.state.value
        StopwatchController.serviceTicking = s.running
        val n = StopwatchController.buildNotification(this)
        if (n == null) {
            StopwatchController.serviceTicking = false
            stopSelf(); return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(StopwatchController.NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(StopwatchController.NOTIF_ID, n)
            }
        } catch (e: Exception) {
            Log.w(TAG, "포그라운드 시작 실패 (알림이 스스로 시간을 셈)", e)
            StopwatchController.serviceTicking = false
            StopwatchController.refreshNotification(this)
            stopSelf(); return START_NOT_STICKY
        }
        handler.removeCallbacks(tick)
        if (s.running) {
            if (!screenOnRegistered) {
                ContextCompat.registerReceiver(
                    this, screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                screenOnRegistered = true
            }
            handler.post(tick)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (screenOnRegistered) runCatching { unregisterReceiver(screenOn) }
        screenOnRegistered = false
        // 이제 알림을 다시 그려 줄 쪽이 없으니 크로노미터가 스스로 세게 한다
        StopwatchController.serviceTicking = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        StopwatchController.refreshNotification(this)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "StopwatchService"
        /** 초가 바뀐 직후에 그리도록 아주 조금 늦게 */
        private const val TICK_LAG_MS = 20L

        /** 스톱워치가 있으면(진행·일시정지) 서비스 유지, 없으면 종료 */
        fun sync(context: Context, active: Boolean) {
            val i = Intent(context, StopwatchService::class.java)
            if (active) {
                runCatching { ContextCompat.startForegroundService(context, i) }
                    .onFailure { Log.w(TAG, "서비스 시작 실패", it) }
            } else {
                context.stopService(i)
            }
        }
    }
}
