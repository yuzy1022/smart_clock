package com.example.smartclock.alarm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.smartclock.App

/** 스톱워치·타이머 알림의 버튼(일시정지/재생/랩/종료/+1분) 처리 */
class ControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        App.ensureInit(context)
        when (intent.action) {
            SW_START -> StopwatchController.start(context)
            SW_PAUSE -> StopwatchController.pause(context)
            SW_LAP -> StopwatchController.lap(context)
            SW_RESET -> StopwatchController.reset(context)
            TM_PAUSE -> TimerController.pause(context)
            TM_RESUME -> TimerController.resume(context)
            TM_ADD_MINUTE -> TimerController.addTime(context, 60_000)
            TM_CANCEL -> TimerController.cancel(context)
        }
    }

    companion object {
        const val SW_START = "com.example.smartclock.SW_START"
        const val SW_PAUSE = "com.example.smartclock.SW_PAUSE"
        const val SW_LAP = "com.example.smartclock.SW_LAP"
        const val SW_RESET = "com.example.smartclock.SW_RESET"
        const val TM_PAUSE = "com.example.smartclock.TM_PAUSE"
        const val TM_RESUME = "com.example.smartclock.TM_RESUME"
        const val TM_ADD_MINUTE = "com.example.smartclock.TM_ADD_MINUTE"
        const val TM_CANCEL = "com.example.smartclock.TM_CANCEL"

        private val ACTIONS = listOf(SW_START, SW_PAUSE, SW_LAP, SW_RESET, TM_PAUSE, TM_RESUME, TM_ADD_MINUTE, TM_CANCEL)

        fun pending(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context, 3000 + ACTIONS.indexOf(action),
            Intent(context, ControlReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
