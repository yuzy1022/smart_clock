package com.example.smartclock.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.smartclock.alarm.AlarmScheduler
import com.example.smartclock.data.HolidayApi
import com.example.smartclock.data.HolidayRepository
import com.example.smartclock.data.HolidaySource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HolidayScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version by HolidayRepository.version.collectAsState()
    var year by rememberSaveable { mutableIntStateOf(LocalDate.now().year) }
    val holidays = remember(version, year) { HolidayRepository.holidaysOf(year) }
    var showAdd by remember { mutableStateOf(false) }
    var showApi by remember { mutableStateOf(false) }

    fun changed() = AlarmScheduler.rescheduleAll(context)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("공휴일 관리") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") } },
                actions = { IconButton(onClick = { showApi = true }) { Icon(Icons.Default.Refresh, "최신 공휴일 받기") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAdd = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("쉬는 날 추가") },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { year-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "이전 해") }
                    Text("${year}년", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { year++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "다음 해") }
                }
                Text(
                    "스위치를 끄면 그날은 쉬는 날로 치지 않아요 (예: 출근하는 공휴일). 직접 추가한 날은 회사 휴무일·연차 등에 쓰세요.",
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (holidays.none { it.source != HolidaySource.CUSTOM }) {
                    Card(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            "${year}년 공휴일 정보가 앱에 없어요. 오른쪽 위 새로고침 버튼으로 최신 공휴일을 받아오세요.",
                            Modifier.padding(16.dp),
                        )
                    }
                }
            }
            items(holidays, key = { "${it.date}-${it.source}" }) { h ->
                val sourceText = when (h.source) {
                    HolidaySource.BUILT_IN -> "기본 제공"
                    HolidaySource.API -> "공공데이터"
                    HolidaySource.CUSTOM -> "직접 추가"
                }
                ListItem(
                    headlineContent = {
                        Text(h.name, textDecoration = if (h.ignored) TextDecoration.LineThrough else null)
                    },
                    supportingContent = { Text("${formatDate(h.date, withYear = false)} · $sourceText") },
                    trailingContent = {
                        if (h.source == HolidaySource.CUSTOM) {
                            IconButton(onClick = { HolidayRepository.removeCustom(h.date); changed() }) {
                                Icon(Icons.Default.Delete, "삭제")
                            }
                        } else {
                            Switch(!h.ignored, { on -> HolidayRepository.setIgnored(h.date, !on); changed() })
                        }
                    },
                )
            }
            item { Spacer(Modifier.size(96.dp)) }
        }
    }

    if (showAdd) {
        val pickerState = rememberDatePickerState()
        var name by remember { mutableStateOf("") }
        var step by remember { mutableIntStateOf(0) }
        if (step == 0) {
            DatePickerDialog(
                onDismissRequest = { showAdd = false },
                confirmButton = { TextButton(onClick = { if (pickerState.selectedDateMillis != null) step = 1 }) { Text("다음") } },
                dismissButton = { TextButton(onClick = { showAdd = false }) { Text("취소") } },
            ) { DatePicker(pickerState) }
        } else {
            val date = Instant.ofEpochMilli(pickerState.selectedDateMillis!!).atZone(ZoneOffset.UTC).toLocalDate()
            AlertDialog(
                onDismissRequest = { showAdd = false },
                title = { Text("${formatDate(date)} 쉬는 날") },
                text = {
                    OutlinedTextField(name, { name = it }, label = { Text("이름 (예: 연차, 회사 창립기념일)") }, singleLine = true)
                },
                confirmButton = {
                    TextButton(onClick = {
                        HolidayRepository.addCustom(date, name)
                        changed()
                        year = date.year
                        showAdd = false
                    }) { Text("추가") }
                },
                dismissButton = { TextButton(onClick = { showAdd = false }) { Text("취소") } },
            )
        }
    }

    if (showApi) ApiDialog(onDismiss = { showApi = false }, onUpdated = { changed() })
}

@Composable
private fun ApiDialog(onDismiss: () -> Unit, onUpdated: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(HolidayRepository.serviceKey) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val last = HolidayRepository.lastUpdate

    AlertDialog(
        onDismissRequest = { if (!loading) onDismiss() },
        title = { Text("최신 공휴일 받기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "앱에는 2026~2030년 공휴일이 들어 있어요. 임시공휴일·선거일처럼 새로 정해진 날을 반영하려면 " +
                        "공공데이터포털(data.go.kr)에서 '한국천문연구원_특일 정보' 활용신청 후 받은 서비스 키를 넣으세요.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(key, { key = it }, label = { Text("서비스 키 (일반 인증키)") }, singleLine = true)
                if (last > 0) {
                    Text(
                        "마지막 업데이트: " + SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(last)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                if (loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            }
        },
        confirmButton = {
            Button(enabled = !loading && key.isNotBlank(), onClick = {
                HolidayRepository.serviceKey = key
                loading = true
                message = null
                scope.launch {
                    val thisYear = LocalDate.now().year
                    val results = mutableListOf<String>()
                    for (y in listOf(thisYear, thisYear + 1)) {
                        try {
                            val data = withContext(Dispatchers.IO) { HolidayApi.fetchYear(HolidayRepository.serviceKey, y) }
                            if (data.isNotEmpty()) {
                                HolidayRepository.saveApiYear(y, data)
                                results += "${y}년 ${data.size}일"
                            } else {
                                results += "${y}년 아직 발표 전"
                            }
                        } catch (e: Exception) {
                            results += "${y}년 실패: ${e.message ?: e.javaClass.simpleName}"
                        }
                    }
                    loading = false
                    message = results.joinToString("\n")
                    onUpdated()
                    if (results.none { it.contains("실패") }) {
                        Toast.makeText(context, "공휴일 업데이트 완료", Toast.LENGTH_SHORT).show()
                    }
                }
            }) { Text("받기") }
        },
        dismissButton = { TextButton(enabled = !loading, onClick = onDismiss) { Text("닫기") } },
    )
}
