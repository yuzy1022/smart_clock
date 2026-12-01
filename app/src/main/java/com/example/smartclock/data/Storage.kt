package com.example.smartclock.data

import android.content.Context
import android.os.UserManager
import java.io.File

/**
 * 저장 위치: 기기 보호 저장소(device-protected storage).
 * 재시작 후 잠금을 한 번도 풀지 않은 상태(Direct Boot)에서도 읽을 수 있어서,
 * 잠금 화면에서도 알람을 예약하고 울릴 수 있다.
 * 예전 버전(일반 저장소)에 있던 데이터는 처음 한 번 옮긴다.
 */
object Storage {
    private val PREF_NAMES = listOf("timer", "stopwatch", "holidays", "clock")
    @Volatile private var dp: Context? = null

    fun context(context: Context): Context {
        dp?.let { return it }
        val app = context.applicationContext
        val d = app.createDeviceProtectedStorageContext()
        if (app.getSystemService(UserManager::class.java).isUserUnlocked) migrate(app, d)
        dp = d
        return d
    }

    private fun migrate(app: Context, d: Context) {
        val meta = d.getSharedPreferences("storage_meta", Context.MODE_PRIVATE)
        if (meta.getBoolean("migrated", false)) return
        runCatching { PREF_NAMES.forEach { d.moveSharedPreferencesFrom(app, it) } }
        runCatching {
            val old = File(app.filesDir, "alarms.json")
            val new = File(d.filesDir, "alarms.json")
            if (old.exists()) {
                if (!new.exists()) old.copyTo(new)
                old.delete()
            }
        }
        meta.edit().putBoolean("migrated", true).apply()
    }
}
