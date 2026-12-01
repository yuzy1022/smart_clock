package com.example.smartclock.ui

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartclock.alarm.AlarmScheduler
import com.example.smartclock.data.Alarm
import com.example.smartclock.data.AlarmRepository
import com.example.smartclock.data.AlarmSound
import com.example.smartclock.data.HolidayRepository
import com.example.smartclock.data.NextAlarm
import kotlinx.coroutines.delay
import java.time.LocalDateTime

@Composable
fun AlarmListScreen(
    onEdit: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    val alarms by AlarmRepository.alarms.collectAsState()
    val holidayVersion by HolidayRepository.version.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = System.currentTimeMillis() } }
    var deleteTarget by remember { mutableStateOf<Alarm?>(null) }
    var offTarget by remember { mutableStateOf<Alarm?>(null) }
    var permissionsOk by remember { mutableStateOf(true) }
    LaunchedEffect(now) { permissionsOk = Permissions.essentialOk(context) }

    // 공휴일 데이터가 바뀌면 다음 울림 시각 재계산
    val nextTimes = remember(alarms, holidayVersion, now) { alarms.associate { it.id to AlarmScheduler.nextTriggerMillis(it, now) } }
    val soonest = nextTimes.values.filterNotNull().minOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 88.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text(
                    if (soonest == null) "켜진 알람이 없어요" else "${formatUntil(soonest, now)}에 알람이 울려요",
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (soonest != null) {
                    Text(formatDateTime(context, soonest), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (!permissionsOk) {
            item {
                Card(
                    onClick = onOpenSettings,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WarningAmber, null)
                        Spacer(Modifier.width(12.dp))
                        Text("알람이 제때 울리려면 권한 설정이 필요해요. 눌러서 확인하세요.")
                    }
                }
            }
        }
        if (alarms.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    Text("+ 버튼으로 알람을 추가하세요", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(alarms, key = { it.id }) { alarm ->
            AlarmCard(
                alarm = alarm,
                next = nextTimes[alarm.id],
                now = now,
                onClick = { onEdit(alarm.id) },
                onLongClick = { deleteTarget = alarm },
                onToggle = { on ->
                    // 다음에도 또 울리는 알람을 끌 때는 "이번만 끄기 / 완전히 끄기"를 고르게 한다
                    val skipActive = alarm.skipUntil?.isAfter(LocalDateTime.now()) == true
                    if (!on && alarm.enabled && (skipActive || AlarmScheduler.repeats(alarm))) {
                        offTarget = alarm
                        return@AlarmCard
                    }
                    val updated = alarm.copy(enabled = on, snoozeUntil = null, skipUntil = null)
                    if (on && AlarmScheduler.nextTriggerMillis(updated) == null) {
                        Toast.makeText(context, "울릴 날짜가 남아 있지 않아요. 날짜를 다시 골라주세요.", Toast.LENGTH_SHORT).show()
                        onEdit(alarm.id)
                    } else {
                        AlarmRepository.upsert(updated)
                        AlarmScheduler.schedule(context, updated)
                        AlarmScheduler.nextTriggerMillis(updated)?.let {
                            if (on) Toast.makeText(context, "${formatUntil(it)}에 울려요", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
            )
        }
    }

    offTarget?.let { a -> TurnOffDialog(a, onDismiss = { offTarget = null }) }

    deleteTarget?.let { a ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("알람 삭제") },
            text = { Text("${formatTime(context, a.hour, a.minute)} 알람을 삭제할까요?") },
            confirmButton = {
                TextButton(onClick = {
                    AlarmScheduler.cancel(context, a.id)
                    AlarmRepository.delete(a.id)
                    deleteTarget = null
                }) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("취소") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlarmCard(
    alarm: Alarm,
    next: Long?,
    now: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val active = alarm.enabled || alarm.snoozeUntil?.let { it > now } == true
    val dim = if (active) 1f else 0.45f
    val skipped = remember(alarm, now) {
        NextAlarm.skippedHolidays(alarm, LocalDateTime.now(), HolidayRepository::isHoliday)
    }
    Card(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatTime(context, alarm.hour, alarm.minute),
                        fontSize = 34.sp, fontWeight = FontWeight.Light,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = dim),
                    )
                    if (alarm.sound == AlarmSound.Silent) {
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Filled.VolumeOff, "무음", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val sub = listOf(alarm.label, repeatSummary(alarm)).filter { it.isNotBlank() }.joinToString(" · ")
                Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = dim), maxLines = 2, overflow = TextOverflow.Ellipsis)
                val snooze = alarm.snoozeUntil?.takeIf { it > now }
                when {
                    snooze != null -> SmallInfo(Icons.Default.Snooze, "다시 알림 ${formatClock(context, snooze)}")
                    active && next != null -> Text(
                        "다음: ${formatDateTime(context, next)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    )
                }
                alarm.skipUntil?.takeIf { active && it.isAfter(LocalDateTime.now()) }?.let { s ->
                    SmallInfo(Icons.Default.EventBusy, "${formatShortDate(s.toLocalDate())} ${formatTime(context, s.hour, s.minute)} 1회 건너뜀")
                }
                if (active && skipped.isNotEmpty()) {
                    val names = skipped.take(2).joinToString(", ") {
                        val name = if (it in alarm.excludedDates) "제외" else HolidayRepository.nameOf(it) ?: "휴일"
                        "${formatShortDate(it)} $name"
                    }
                    SmallInfo(Icons.Default.EventBusy, "쉬는 날 건너뜀: $names" + if (skipped.size > 2) " 외 ${skipped.size - 2}일" else "")
                }
            }
            Switch(checked = alarm.enabled, onCheckedChange = onToggle)
        }
    }
}

@Composable
private fun SmallInfo(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        Icon(icon, null, Modifier.size(14.dp), tint = HolidayRed)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = HolidayRed)
    }
}

/** 켜진 반복 알람을 끌 때: 이번만 끄기(다음 1회 건너뛰기) / 완전히 끄기 */
@Composable
private fun TurnOffDialog(alarm: Alarm, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val skipActive = alarm.skipUntil?.isAfter(LocalDateTime.now()) == true
    val next = AlarmScheduler.nextTriggerMillis(alarm)
    // 이번만 끄면 그다음 울릴 시각
    val afterSkip = remember(alarm) {
        NextAlarm.skipNext(alarm, LocalDateTime.now(), HolidayRepository::isHoliday)
            .let { AlarmScheduler.nextTriggerMillis(it.copy(snoozeUntil = null)) }
    }

    fun turnOffCompletely() {
        val updated = alarm.copy(enabled = false, snoozeUntil = null, skipUntil = null)
        AlarmRepository.upsert(updated)
        AlarmScheduler.schedule(context, updated)
        Toast.makeText(context, "알람을 껐어요", Toast.LENGTH_SHORT).show()
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${formatTime(context, alarm.hour, alarm.minute)} 알람 끄기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (skipActive) {
                    val s = alarm.skipUntil!!
                    Text("${formatShortDate(s.toLocalDate())} ${formatTime(context, s.hour, s.minute)} 알람은 이미 건너뛰기로 했어요.")
                    ChoiceButton("건너뛰기 취소", "원래대로 다시 울려요") {
                        val updated = alarm.copy(skipUntil = null)
                        AlarmRepository.upsert(updated)
                        AlarmScheduler.schedule(context, updated)
                        AlarmScheduler.nextTriggerMillis(updated)?.let {
                            Toast.makeText(context, "다음 알람: ${formatDateTime(context, it)}", Toast.LENGTH_SHORT).show()
                        }
                        onDismiss()
                    }
                } else {
                    ChoiceButton(
                        "이번만 끄기",
                        buildString {
                            if (next != null) append("${formatDateTime(context, next)} 한 번만 건너뛰고")
                            if (afterSkip != null) append("\n${formatDateTime(context, afterSkip)}부터 다시 울려요")
                        },
                    ) {
                        AlarmScheduler.skipNext(context, alarm)
                        Toast.makeText(
                            context,
                            if (afterSkip != null) "이번만 껐어요. 다음 알람: ${formatDateTime(context, afterSkip)}" else "알람을 껐어요",
                            Toast.LENGTH_SHORT,
                        ).show()
                        onDismiss()
                    }
                }
                ChoiceButton("완전히 끄기", "다시 켤 때까지 울리지 않아요", ::turnOffCompletely)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
private fun ChoiceButton(title: String, description: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (description.isNotBlank()) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
