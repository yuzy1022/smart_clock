package com.example.smartclock.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** 타이머 소리 등 앱 전체 설정 */
object ClockPrefs {
    private lateinit var prefs: SharedPreferences
    private val _timerSound = MutableStateFlow<AlarmSound>(AlarmSound.Default)
    val timerSound: StateFlow<AlarmSound> = _timerSound.asStateFlow()
    private val _timerVibrate = MutableStateFlow(true)
    val timerVibrate: StateFlow<Boolean> = _timerVibrate.asStateFlow()
    /** 시간 설정을 숫자 입력으로 할지 (마지막에 쓴 방식 기억) */
    /** 점점 크게 울리기: 처음엔 작게 시작해 이 시간(초)에 걸쳐 시스템 알람 볼륨까지 커짐. 0 = 끔 */
    private val _fadeInSeconds = MutableStateFlow(30)
    val fadeInSeconds: StateFlow<Int> = _fadeInSeconds.asStateFlow()

    /** "다가오는 알람" 알림을 울리기 몇 분 전에 보여줄지. 0 = 안 보여줌 */
    private val _upcomingLeadMinutes = MutableStateFlow(120)
    val upcomingLeadMinutes: StateFlow<Int> = _upcomingLeadMinutes.asStateFlow()

    /** 울릴 때 볼륨·전원 버튼으로 끄기 */
    private val _buttonsDismiss = MutableStateFlow(true)
    val buttonsDismiss: StateFlow<Boolean> = _buttonsDismiss.asStateFlow()
    private val _typeInput = MutableStateFlow(false)
    val typeInput: StateFlow<Boolean> = _typeInput.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("clock", Context.MODE_PRIVATE)
        _timerSound.value = runCatching { AlarmSound.fromJson(JSONObject(prefs.getString("timerSound", "{}")!!)) }
            .getOrDefault(AlarmSound.Default)
        _timerVibrate.value = prefs.getBoolean("timerVibrate", true)
        _typeInput.value = prefs.getBoolean("typeInput", false)
        _buttonsDismiss.value = prefs.getBoolean("buttonsDismiss", true)
        _fadeInSeconds.value = prefs.getInt("fadeInSeconds", 30)
        _upcomingLeadMinutes.value = prefs.getInt("upcomingLeadMinutes", 120)
    }

    fun setUpcomingLeadMinutes(v: Int) {
        prefs.edit().putInt("upcomingLeadMinutes", v).apply()
        _upcomingLeadMinutes.value = v
    }

    fun setFadeInSeconds(v: Int) {
        prefs.edit().putInt("fadeInSeconds", v).apply()
        _fadeInSeconds.value = v
    }

    fun setButtonsDismiss(v: Boolean) {
        prefs.edit().putBoolean("buttonsDismiss", v).apply()
        _buttonsDismiss.value = v
    }

    fun setTypeInput(v: Boolean) {
        prefs.edit().putBoolean("typeInput", v).apply()
        _typeInput.value = v
    }

    fun setTimerSound(sound: AlarmSound) {
        prefs.edit().putString("timerSound", sound.toJson().toString()).apply()
        _timerSound.value = sound
    }

    fun setTimerVibrate(v: Boolean) {
        prefs.edit().putBoolean("timerVibrate", v).apply()
        _timerVibrate.value = v
    }

    var permissionIntroShown: Boolean
        get() = prefs.getBoolean("permIntro", false)
        set(v) = prefs.edit().putBoolean("permIntro", v).apply()
}
