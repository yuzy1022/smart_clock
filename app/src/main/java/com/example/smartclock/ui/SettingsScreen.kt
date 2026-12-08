package com.example.smartclock.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import com.example.smartclock.alarm.AlarmScheduler
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import com.example.smartclock.data.ClockPrefs
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.Switch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenHolidays: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("설정") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") } },
            )
        },
    ) { padding ->
        // refresh 를 읽어서 화면 복귀 시 상태를 다시 확인
        @Suppress("UNUSED_VARIABLE") val r = refresh
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            ListItem(
                modifier = Modifier.clickable(onClick = onOpenHolidays),
                leadingContent = { Icon(Icons.Default.EventBusy, null, tint = HolidayRed) },
                headlineContent = { Text("공휴일 관리") },
                supportingContent = { Text("공휴일 목록 확인, 쉬는 날 추가·제외, 최신 공휴일 받기") },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            )
            HorizontalDivider()
            val buttonsDismiss by ClockPrefs.buttonsDismiss.collectAsState()
            ListItem(
                modifier = Modifier.clickable { ClockPrefs.setButtonsDismiss(!buttonsDismiss) },
                leadingContent = { Icon(Icons.AutoMirrored.Filled.VolumeOff, null) },
                headlineContent = { Text("볼륨·전원 버튼으로 끄기") },
                supportingContent = { Text("알람·타이머가 울릴 때 볼륨이나 전원 버튼을 누르면 꺼져요 (잠금 화면 포함)") },
                trailingContent = { Switch(buttonsDismiss, ClockPrefs::setButtonsDismiss) },
            )
            val fadeIn by ClockPrefs.fadeInSeconds.collectAsState()
            ListItem(
                leadingContent = { Icon(Icons.AutoMirrored.Filled.VolumeUp, null) },
                headlineContent = { Text("점점 크게 울리기") },
                supportingContent = {
                    Column {
                        Text("작게 시작해서 시스템 알람 볼륨까지 커져요. 끄면 처음부터 알람 볼륨으로 울려요.")
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0 to "끔", 15 to "15초", 30 to "30초", 60 to "1분").forEach { (sec, label) ->
                                FilterChip(selected = fadeIn == sec, onClick = { ClockPrefs.setFadeInSeconds(sec) }, label = { Text(label) })
                            }
                        }
                    }
                },
            )
            val upcomingLead by ClockPrefs.upcomingLeadMinutes.collectAsState()
            ListItem(
                leadingContent = { Icon(Icons.Default.NotificationsActive, null) },
                headlineContent = { Text("다가오는 알람 알림") },
                supportingContent = {
                    Column {
                        Text("알람이 울리기 이만큼 전부터 알림창에 보여주고, 거기서 미리 끌 수 있어요.")
                        FlowRow(
                            Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(0 to "끔", 30 to "30분 전", 60 to "1시간 전", 120 to "2시간 전", 240 to "4시간 전", 720 to "12시간 전")
                                .forEach { (min, label) ->
                                    FilterChip(
                                        selected = upcomingLead == min,
                                        onClick = {
                                            ClockPrefs.setUpcomingLeadMinutes(min)
                                            AlarmScheduler.rescheduleAll(context) // 이미 있는 알람에도 바로 적용
                                        },
                                        label = { Text(label) },
                                    )
                                }
                        }
                    }
                },
            )
            HorizontalDivider()
            SectionTitle("알람이 제때 울리게 하기")
            PermissionItem("알림 허용", "알람 화면과 타이머 진행 상황을 표시", Permissions.notifications(context)) {
                Permissions.openNotificationSettings(context)
            }
            PermissionItem("정확한 시각에 알람", "절전 중에도 정해진 시각에 울림", Permissions.exactAlarm(context)) {
                Permissions.openExactAlarmSettings(context)
            }
            PermissionItem("전체 화면 알림", "잠금 화면 위로 알람 화면 띄우기", Permissions.fullScreen(context)) {
                Permissions.openFullScreenSettings(context)
            }
            PermissionItem("배터리 최적화 제외", "앱이 꺼져 있어도 알람이 울리도록", Permissions.batteryUnrestricted(context)) {
                Permissions.openBatterySettings(context)
            }

            SectionTitle(if (Permissions.isXiaomi) "샤오미 전용 설정 (꼭 해주세요)" else "샤오미·레드미·포코 폰이라면")
            Text(
                "샤오미 폰은 기본 앱이 아니면 백그라운드 실행을 강하게 막아서, 아래 설정을 하지 않으면 알람이 안 울릴 수 있어요.",
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            ActionItem("자동 시작 허용", "재부팅 후에도 알람을 다시 예약") { Permissions.openXiaomiAutostart(context) }
            ActionItem("기타 권한", "'잠금 화면에 표시'와 '백그라운드에서 팝업 창 표시'를 허용") {
                Permissions.openXiaomiOtherPermissions(context)
            }
            ActionItem("배터리 절약 → 제한 없음", "앱 정보 → 배터리 절약 → '제한 없음' 선택") { Permissions.openAppDetails(context) }
            ActionItem("최근 앱에서 잠그기", "최근 앱 화면에서 이 앱을 길게 눌러 자물쇠를 걸면 정리되지 않아요", null)
        }
    }
}

@Composable
private fun PermissionItem(title: String, desc: String, ok: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            if (ok) Icon(Icons.Default.CheckCircle, "허용됨", tint = Color(0xFF43A047))
            else Icon(Icons.Default.ErrorOutline, "필요", tint = MaterialTheme.colorScheme.error)
        },
        headlineContent = { Text(title) },
        supportingContent = { Text(if (ok) desc else "$desc · 눌러서 허용") },
    )
}

@Composable
private fun ActionItem(title: String, desc: String, onClick: (() -> Unit)?) {
    ListItem(
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        headlineContent = { Text(title) },
        supportingContent = { Text(desc) },
        trailingContent = { if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
    )
}
