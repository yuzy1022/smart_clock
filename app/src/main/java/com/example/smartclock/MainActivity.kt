package com.example.smartclock

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.smartclock.alarm.AlarmScheduler
import com.example.smartclock.data.ClockPrefs
import com.example.smartclock.ui.AlarmEditScreen
import com.example.smartclock.ui.AlarmListScreen
import com.example.smartclock.ui.HolidayScreen
import com.example.smartclock.ui.SettingsScreen
import com.example.smartclock.ui.SmartClockTheme
import com.example.smartclock.ui.StopwatchScreen
import com.example.smartclock.ui.TimerScreen

class MainActivity : ComponentActivity() {
    private val requestedTab = mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        App.ensureInit(this)
        // 앱을 열 때마다 예약 상태를 맞춰 둔다 (공휴일 변경, 시간대 변경 등 대비)
        AlarmScheduler.rescheduleAll(this)
        requestedTab.intValue = intent.getIntExtra(EXTRA_TAB, -1)
        setContent { SmartClockTheme { Root(requestedTab.intValue) { requestedTab.intValue = -1 } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedTab.intValue = intent.getIntExtra(EXTRA_TAB, -1)
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_ALARM = 0
        const val TAB_STOPWATCH = 1
        const val TAB_TIMER = 2
    }
}

/** 화면 상태: 탭 화면 / 알람 편집 / 설정 / 공휴일 */
private sealed interface Screen
private data object Tabs : Screen
private data class Edit(val id: Int?) : Screen
private data object SettingsPage : Screen
private data object HolidaysPage : Screen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Root(requestedTab: Int, onTabConsumed: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(MainActivity.TAB_ALARM) }
    // 간단한 화면 스택 (Saveable 대신 단순 상태: 회전 시 탭으로 돌아감)
    var screen by androidx.compose.runtime.remember { mutableStateOf<Screen>(Tabs) }

    LaunchedEffect(requestedTab) {
        if (requestedTab >= 0) { tab = requestedTab; screen = Tabs; onTabConsumed() }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !ClockPrefs.permissionIntroShown) {
            ClockPrefs.permissionIntroShown = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    when (val s = screen) {
        is Edit -> {
            // 공휴일 화면은 편집 내용을 잃지 않도록 위에 겹쳐서 연다
            var showHolidays by androidx.compose.runtime.remember { mutableStateOf(false) }
            BackHandler { screen = Tabs }
            AlarmEditScreen(alarmId = s.id, onBack = { screen = Tabs }, onOpenHolidays = { showHolidays = true })
            if (showHolidays) {
                Dialog(onDismissRequest = { showHolidays = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Surface { HolidayScreen(onBack = { showHolidays = false }) }
                }
            }
        }
        SettingsPage -> {
            BackHandler { screen = Tabs }
            SettingsScreen(onBack = { screen = Tabs }, onOpenHolidays = { screen = HolidaysPage })
        }
        HolidaysPage -> {
            BackHandler { screen = SettingsPage }
            HolidayScreen(onBack = { screen = SettingsPage })
        }
        Tabs -> Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(listOf("알람", "스톱워치", "타이머")[tab]) },
                    actions = {
                        IconButton(onClick = { screen = SettingsPage }) { Icon(Icons.Default.Settings, "설정") }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Alarm, null) }, label = { Text("알람") })
                    NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.Timer, null) }, label = { Text("스톱워치") })
                    NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Default.HourglassBottom, null) }, label = { Text("타이머") })
                }
            },
            floatingActionButton = {
                if (tab == 0) FloatingActionButton(onClick = { screen = Edit(null) }) { Icon(Icons.Default.Add, "알람 추가") }
            },
        ) { padding ->
            when (tab) {
                0 -> AlarmListScreen(onEdit = { screen = Edit(it) }, onOpenSettings = { screen = SettingsPage }, contentPadding = padding)
                1 -> StopwatchScreen(padding)
                else -> TimerScreen(padding)
            }
        }
    }
}
