package com.example.smartclock.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import com.example.smartclock.data.Holiday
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
    // 직접 추가한 날 중 이름이 같고 이어진 날은 한 줄로 (예: 12/7~12/10 연차)
    val rows = remember(holidays) { groupRows(holidays) }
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
            items(rows, key = { "${it.first.date}-${it.first.source}" }) { row ->
                val h = row.first
                val sourceText = when (h.source) {
                    HolidaySource.BUILT_IN -> "기본 제공"
                    HolidaySource.API -> "공공데이터"
                    HolidaySource.CUSTOM -> "직접 추가"
                }
                val dateText = if (row.dates.size == 1) formatDate(h.date, withYear = false)
                else "${formatDate(row.dates.first(), withYear = false)} ~ ${formatDate(row.dates.last(), withYear = false)} · ${row.dates.size}일"
                ListItem(
                    headlineContent = {
                        Text(h.name, textDecoration = if (h.ignored) TextDecoration.LineThrough else null)
                    },
                    supportingContent = { Text("$dateText · $sourceText") },
                    trailingContent = {
                        if (h.source == HolidaySource.CUSTOM) {
                            IconButton(onClick = { HolidayRepository.removeCustom(row.dates); changed() }) {
                                Icon(Icons.Default.Delete, if (row.dates.size == 1) "삭제" else "${row.dates.size}일 모두 삭제")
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
        var picked by remember { mutableStateOf(emptySet<LocalDate>()) }
        var name by remember { mutableStateOf("") }
        var step by remember { mutableIntStateOf(0) }
        if (step == 0) {
            AlertDialog(
                onDismissRequest = { showAdd = false },
                title = { Text("쉬는 날 고르기") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        DatePickerCalendar(
                            selected = picked,
                            onChange = { picked = it },
                            // 지난 날도 기록할 수 있게 작년 1월부터
                            minDate = LocalDate.now().withDayOfYear(1).minusYears(1),
                        )
                        if (picked.isNotEmpty()) {
                            Text(
                                "${picked.size}일 선택: ${summarizeDates(picked)}",
                                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                },
                confirmButton = { TextButton(enabled = picked.isNotEmpty(), onClick = { step = 1 }) { Text("다음") } },
                dismissButton = { TextButton(onClick = { showAdd = false }) { Text("취소") } },
            )
        } else {
            AlertDialog(
                onDismissRequest = { showAdd = false },
                title = { Text("쉬는 날 ${picked.size}일") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(summarizeDates(picked), style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(name, { name = it }, label = { Text("이름 (예: 연차, 여름휴가)") }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        HolidayRepository.addCustom(picked, name)
                        changed()
                        year = picked.min().year
                        showAdd = false
                        Toast.makeText(context, "쉬는 날 ${picked.size}일을 추가했어요", Toast.LENGTH_SHORT).show()
                    }) { Text("추가") }
                },
                dismissButton = { TextButton(onClick = { step = 0 }) { Text("날짜 다시 고르기") } },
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

/** 목록 한 줄: 공휴일 하나, 또는 이름이 같고 이어진 직접 추가한 날 여러 개 */
private data class HolidayRow(val first: Holiday, val dates: List<LocalDate>)

private fun groupRows(holidays: List<Holiday>): List<HolidayRow> {
    val rows = mutableListOf<HolidayRow>()
    for (h in holidays) {
        val last = rows.lastOrNull()
        if (h.source == HolidaySource.CUSTOM && last != null && last.first.source == HolidaySource.CUSTOM &&
            last.first.name == h.name && last.dates.last().plusDays(1) == h.date
        ) {
            rows[rows.size - 1] = last.copy(dates = last.dates + h.date)
        } else {
            rows += HolidayRow(h, listOf(h.date))
        }
    }
    return rows
}

/** 고른 날짜 요약: 이어진 날은 "12/7(월)~12/10(목)"처럼 묶는다 */
private fun summarizeDates(dates: Set<LocalDate>): String {
    val sorted = dates.sorted()
    val parts = mutableListOf<String>()
    var i = 0
    while (i < sorted.size) {
        var j = i
        while (j + 1 < sorted.size && sorted[j].plusDays(1) == sorted[j + 1]) j++
        parts += if (i == j) formatShortDate(sorted[i]) else "${formatShortDate(sorted[i])}~${formatShortDate(sorted[j])}"
        i = j + 1
    }
    return parts.joinToString(", ")
}
