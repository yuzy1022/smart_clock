package com.example.smartclock.ui

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.example.smartclock.alarm.AlarmScheduler
import com.example.smartclock.data.Alarm
import com.example.smartclock.data.AlarmRepository
import com.example.smartclock.data.AlarmSound
import com.example.smartclock.data.HolidayRepository
import com.example.smartclock.data.NextAlarm
import com.example.smartclock.data.ClockPrefs
import com.example.smartclock.data.RepeatMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AlarmEditScreen(alarmId: Int?, onBack: () -> Unit, onOpenHolidays: () -> Unit) {
    val context = LocalContext.current
    val original = remember(alarmId) { alarmId?.let { AlarmRepository.get(it) } }
    // 새 알람은 지금 시각으로 시작 (여기서 조금만 고치면 되도록)
    val now = remember { java.time.LocalTime.now() }
    val base = original ?: Alarm(id = -1, hour = now.hour, minute = now.minute, repeatMode = RepeatMode.WEEKLY, days = WEEKDAYS, skipHolidays = true)

    val focusManager = LocalFocusManager.current
    val timeState = rememberTimePickerState(base.hour, base.minute, DateFormat.is24HourFormat(context))
    var mode by remember { mutableStateOf(base.repeatMode) }
    var days by remember { mutableStateOf(base.days) }
    var dates by remember { mutableStateOf(base.dates.filter { !it.isBefore(LocalDate.now()) }.toSet()) }
    var skipHolidays by remember { mutableStateOf(base.skipHolidays) }
    var excluded by remember { mutableStateOf(base.excludedDates.filter { !it.isBefore(LocalDate.now()) }.toSet()) }
    var showExcluded by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf(base.label) }
    var sound by remember { mutableStateOf(base.sound) }
    var vibrate by remember { mutableStateOf(base.vibrate) }
    var deleteAfterRing by remember { mutableStateOf(base.deleteAfterRing) }
    var snooze by remember { mutableStateOf(base.snoozeMinutes) }
    HolidayRepository.version.collectAsState().value

    fun draft() = base.copy(
        hour = timeState.hour, minute = timeState.minute, enabled = true, label = label.trim(),
        repeatMode = mode, days = days, dates = dates, skipHolidays = skipHolidays,
        excludedDates = if (mode == RepeatMode.DATES) emptySet() else excluded,
        sound = sound, vibrate = vibrate, snoozeMinutes = snooze, snoozeUntil = null, skipUntil = null,
        deleteAfterRing = deleteAfterRing && mode != RepeatMode.WEEKLY,
    )
    val preview = NextAlarm.next(draft(), LocalDateTime.now(), HolidayRepository::isHoliday)

    fun save() {
        focusManager.clearFocus()
        if (mode == RepeatMode.WEEKLY && days.isEmpty()) {
            Toast.makeText(context, "요일을 하나 이상 고르세요", Toast.LENGTH_SHORT).show(); return
        }
        if (mode == RepeatMode.DATES && dates.isEmpty()) {
            Toast.makeText(context, "울릴 날짜를 하나 이상 고르세요", Toast.LENGTH_SHORT).show(); return
        }
        val a = draft().let { if (it.id < 0) it.copy(id = AlarmRepository.newId()) else it }
        AlarmRepository.upsert(a)
        AlarmScheduler.schedule(context, a)
        val next = AlarmScheduler.nextTriggerMillis(a)
        Toast.makeText(context, if (next != null) "${formatUntil(next)}에 울려요" else "울릴 날이 없어요", Toast.LENGTH_SHORT).show()
        onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (original == null) "알람 추가" else "알람 편집") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") } },
                actions = {
                    if (original != null) {
                        IconButton(onClick = {
                            AlarmScheduler.cancel(context, original.id)
                            AlarmRepository.delete(original.id)
                            onBack()
                        }) { Icon(Icons.Default.Delete, "삭제") }
                    }
                    TextButton(onClick = ::save) { Text("저장") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                .clearFocusOnTapOutside(focusManager)
                .verticalScroll(rememberScrollState()).padding(bottom = 32.dp),
        ) {
            val typing by ClockPrefs.typeInput.collectAsState()
            if (typing) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 24.dp, bottom = 8.dp)) {
                    AlarmTimeInput(timeState.hour, timeState.minute, timeState.is24hour) { h, m ->
                        timeState.hour = h
                        timeState.minute = m
                    }
                }
            } else {
                TimePicker(timeState, Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
            }
            InputModeToggle(
                typing = typing, dialIcon = Icons.Default.Schedule,
                onToggle = { focusManager.clearFocus(); ClockPrefs.setTypeInput(!typing) },
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
            )

            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text(
                    if (preview != null) "${formatDateTime(context, preview.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())}에 울려요"
                    else "울릴 날이 없어요",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium,
                )
            }

            SectionTitle("반복")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                val options = listOf(RepeatMode.ONCE to "한 번", RepeatMode.WEEKLY to "요일 반복", RepeatMode.DATES to "날짜 지정")
                options.forEachIndexed { i, (m, t) ->
                    SegmentedButton(
                        selected = mode == m, onClick = { mode = m },
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    ) { Text(t) }
                }
            }

            when (mode) {
                RepeatMode.WEEKLY -> {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        KOREAN_DAYS.forEach { (d, name) ->
                            FilterChip(
                                selected = d in days,
                                onClick = { days = if (d in days) days - d else days + d },
                                label = { Text(name) },
                            )
                        }
                    }
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { days = WEEKDAYS }, label = { Text("평일") })
                        AssistChip(onClick = { days = WEEKEND }, label = { Text("주말") })
                        AssistChip(onClick = { days = DayOfWeek.entries.toSet() }, label = { Text("매일") })
                    }
                }
                RepeatMode.DATES -> {
                    Text(
                        "고른 날에만 한 번씩 울려요. 하나씩 또는 기간으로 여러 날을 고를 수 있어요.",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    DatePickerCalendar(
                        selected = dates,
                        onChange = { dates = it },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    if (dates.isNotEmpty()) {
                        FlowRow(
                            Modifier.padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            dates.sorted().forEach { d ->
                                InputChip(
                                    selected = false, onClick = { dates = dates - d },
                                    label = { Text(formatShortDate(d)) },
                                    trailingIcon = { Icon(Icons.Default.Close, "빼기") },
                                )
                            }
                        }
                    }
                }
                RepeatMode.ONCE -> Unit
            }

            if (mode != RepeatMode.DATES) {
                ListItem(
                    leadingContent = { Icon(Icons.Default.EventBusy, null, tint = HolidayRed) },
                    headlineContent = { Text("공휴일에는 울리지 않기") },
                    supportingContent = {
                        Column {
                            Text("대체공휴일·임시공휴일과 직접 추가한 쉬는 날 포함")
                            TextButton(onClick = onOpenHolidays, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                                Text("공휴일 목록 보기·쉬는 날 추가")
                            }
                        }
                    },
                    trailingContent = { Switch(skipHolidays, { skipHolidays = it }) },
                )
                // 공휴일과 별개로, 이 알람만 쉬는 날을 골라 끄기 (여러 날)
                ListItem(
                    modifier = Modifier.clickable { showExcluded = !showExcluded },
                    leadingContent = { Icon(Icons.Default.EventBusy, null) },
                    headlineContent = { Text("울리지 않을 날") },
                    supportingContent = {
                        Text(
                            when {
                                excluded.isEmpty() -> "날짜를 골라 그날만 알람을 꺼요 (여러 날 가능)"
                                excluded.size <= 3 -> excluded.sorted().joinToString(", ") { formatShortDate(it) }
                                else -> "${formatShortDate(excluded.min())} 외 ${excluded.size - 1}일"
                            },
                        )
                    },
                    trailingContent = { Text(if (showExcluded) "닫기" else "고르기", color = MaterialTheme.colorScheme.primary) },
                )
                if (showExcluded) {
                    DatePickerCalendar(
                        selected = excluded,
                        onChange = { excluded = it },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                if (excluded.isNotEmpty()) {
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        excluded.sorted().forEach { d ->
                            InputChip(
                                selected = false, onClick = { excluded = excluded - d },
                                label = { Text(formatShortDate(d)) },
                                trailingIcon = { Icon(Icons.Default.Close, "빼기") },
                            )
                        }
                    }
                }
            }

            if (mode != RepeatMode.WEEKLY) {
                ListItem(
                    leadingContent = { Icon(Icons.Default.DeleteSweep, null) },
                    headlineContent = { Text("울린 후 삭제") },
                    supportingContent = {
                        Text(if (mode == RepeatMode.DATES) "마지막 날짜에 울리고 끄면 목록에서 지워요" else "울리고 끄면 목록에서 지워요")
                    },
                    trailingContent = { Switch(deleteAfterRing, { deleteAfterRing = it }) },
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            OutlinedTextField(
                value = label, onValueChange = { label = it },
                label = { Text("알람 이름") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )

            SoundRow(sound = sound, onChange = { sound = it })

            ListItem(
                leadingContent = { Icon(Icons.Default.Vibration, null) },
                headlineContent = { Text("진동") },
                supportingContent = { if (sound == AlarmSound.Silent && !vibrate) Text("소리·진동이 모두 꺼져 있으면 화면만 켜져요") },
                trailingContent = { Switch(vibrate, { vibrate = it }) },
            )

            ListItem(
                leadingContent = { Icon(Icons.Default.Snooze, null) },
                headlineContent = { Text("다시 알림 간격") },
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30).forEach { m ->
                    FilterChip(selected = snooze == m, onClick = { snooze = m }, label = { Text("${m}분") })
                }
            }

            Button(onClick = ::save, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("저장") }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}
