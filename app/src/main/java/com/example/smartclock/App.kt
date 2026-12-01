package com.example.smartclock

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.example.smartclock.alarm.StopwatchController
import com.example.smartclock.alarm.TimerController
import com.example.smartclock.data.AlarmRepository
import com.example.smartclock.data.ClockPrefs
import com.example.smartclock.data.HolidayRepository
import com.example.smartclock.data.Storage

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        ensureInit(this)
    }

    companion object {
        const val CHANNEL_RINGING = "ringing"
        // v2: 조용한(LOW) 채널은 알림이 접혀서 버튼이 안 보이므로 DEFAULT(소리 없음)로 바꿈
        const val CHANNEL_TIMER = "timer_v2"
        const val CHANNEL_STOPWATCH = "stopwatch_v2"
        const val CHANNEL_UPCOMING = "upcoming"

        fun ensureInit(context: Context) {
            val app = context.applicationContext
            // 잠금을 풀기 전(Direct Boot)에도 읽을 수 있는 저장소
            val store = Storage.context(app)
            AlarmRepository.init(store)
            HolidayRepository.init(store)
            ClockPrefs.init(store)
            TimerController.init(store)
            StopwatchController.init(store)
            createChannels(app)
        }

        private fun createChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannels(
                listOf(
                    NotificationChannel(CHANNEL_RINGING, "울리는 알람·타이머", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "알람이나 타이머가 울릴 때 전체 화면으로 표시"
                        setSound(null, null) // 소리는 앱이 직접 재생
                        enableVibration(false)
                        setBypassDnd(true)
                    },
                    NotificationChannel(CHANNEL_TIMER, "진행 중인 타이머", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        setSound(null, null); enableVibration(false); setShowBadge(false)
                    },
                    NotificationChannel(CHANNEL_STOPWATCH, "진행 중인 스톱워치", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        setSound(null, null); enableVibration(false); setShowBadge(false)
                    },
                    NotificationChannel(CHANNEL_UPCOMING, "다가오는 알람", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "울리기 2시간 전에 표시, 미리 끌 수 있음"
                        setSound(null, null); enableVibration(false); setShowBadge(false)
                    },
                )
            )
            nm.deleteNotificationChannel("timer")
            nm.deleteNotificationChannel("stopwatch")
        }
    }
}
