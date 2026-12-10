package com.example.smartclock.alarm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartclock.App
import com.example.smartclock.ui.formatClock
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 잠금 화면 위에 뜨는 알람/타이머 울림 화면 */
class AlarmActivity : ComponentActivity() {
    companion object {
        /** 울림 화면이 보이는 중이면 알림 팝업을 다시 올리지 않는다 */
        @Volatile var visible = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        App.ensureInit(this)
        // 전원 버튼으로 화면을 끄면 시스템이 이 화면(전체 화면 알림)을 다시 띄운다.
        // 울린 지 좀 지났는데 화면이 꺼진 상태로 열렸다면 = 전원 버튼을 누른 것 → 끄고 화면은 켜지 않는다.
        val ringing = RingingState.current.value
        val interactive = getSystemService(android.os.PowerManager::class.java).isInteractive
        if (ringing != null && !interactive && com.example.smartclock.data.ClockPrefs.buttonsDismiss.value &&
            System.currentTimeMillis() - ringing.startedAt > 2500
        ) {
            AlarmService.dismiss(this)
            finish()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { RingingScreen(onFinish = { finish() }) }
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        visible = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // 처음 뜰 때만 화면을 켠다. 계속 켜 두면 전원 버튼으로 끈 직후 이 화면이 다시 화면을 켜 버린다.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            window.decorView.postDelayed({ setTurnScreenOn(false) }, 1000)
        }
    }

    /** 울림 화면이 떠 있을 때 볼륨 버튼 → 끄기 (전원 버튼은 서비스가 화면 꺼짐으로 처리) */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (com.example.smartclock.data.ClockPrefs.buttonsDismiss.value &&
            AlarmService.isVolumeOrPowerKey(event.keyCode) && RingingState.current.value != null
        ) {
            if (event.action == android.view.KeyEvent.ACTION_UP) {
                AlarmService.dismiss(this)
                finish()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Composable
    private fun RingingScreen(onFinish: () -> Unit) {
        val ringing by RingingState.current.collectAsState()
        var seen by remember { mutableLongStateOf(0L) }
        LaunchedEffect(ringing) {
            if (ringing != null) seen = 1 else if (seen == 1L) onFinish()
        }
        // 이미 끝난 상태로 열린 경우 잠깐 기다렸다가 닫는다
        LaunchedEffect(Unit) {
            delay(1500)
            if (RingingState.current.value == null) onFinish()
        }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

        val r = ringing
        val dateText = LocalDateTime.now().format(DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN))
        Box(
            Modifier.fillMaxSize().background(Color(0xFF101418)).systemBarsPadding().padding(24.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(top = 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(dateText, color = Color(0xFFB0BEC5), fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Text(formatClock(this@AlarmActivity, now), color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Light)
                Spacer(Modifier.height(16.dp))
                Text(
                    when {
                        r == null -> ""
                        r.isTimer -> "타이머가 끝났어요"
                        else -> r.label.ifBlank { "알람" }
                    },
                    color = Color.White, fontSize = 24.sp,
                )
            }
            Column(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (r != null && !r.isTimer) {
                    OutlinedButton(
                        onClick = { AlarmService.snooze(this@AlarmActivity) },
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    ) {
                        Icon(Icons.Default.Snooze, null)
                        Spacer(Modifier.size(8.dp))
                        Text("${r.snoozeMinutes}분 뒤 다시 알림", fontSize = 18.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Button(
                        onClick = { AlarmService.dismiss(this@AlarmActivity); onFinish() },
                        modifier = Modifier.size(120.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE57373)),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.AlarmOff, null, Modifier.size(36.dp))
                            Text("끄기", fontSize = 18.sp)
                        }
                    }
                }
            }
        }
    }
}
