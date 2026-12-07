package com.example.smartclock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartclock.data.HolidayRepository
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** 여러 날짜를 고를 수 있는 달력. 공휴일은 빨간색으로 표시된다. */
@Composable
fun MonthCalendar(
    selected: Set<LocalDate>,
    onToggle: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    minDate: LocalDate = LocalDate.now(),
    initialMonth: YearMonth = selected.minOrNull()?.let(YearMonth::from) ?: YearMonth.now(),
    /** 기간 고르기에서 시작일만 누른 상태 (테두리로 표시) */
    pending: LocalDate? = null,
) {
    HolidayRepository.version.collectAsState().value // 공휴일 변경 시 다시 그리기
    var month by remember { mutableStateOf(initialMonth) }
    val today = LocalDate.now()

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { month = month.minusMonths(1) }, enabled = month > YearMonth.from(minDate)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "이전 달")
            }
            Text(
                "${month.year}년 ${month.monthValue}월",
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(onClick = { month = month.plusMonths(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "다음 달")
            }
        }
        // 일요일 시작
        val header = listOf("일", "월", "화", "수", "목", "금", "토")
        Row(Modifier.fillMaxWidth()) {
            header.forEachIndexed { i, h ->
                Text(
                    h, Modifier.weight(1f), fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = when (i) { 0 -> HolidayRed; 6 -> SaturdayBlue; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                )
            }
        }
        val first = month.atDay(1)
        val offset = first.dayOfWeek.value % 7 // 일=0
        val cells = offset + month.lengthOfMonth()
        val rows = (cells + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val dayNum = r * 7 + c - offset + 1
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        if (dayNum in 1..month.lengthOfMonth()) {
                            val d = month.atDay(dayNum)
                            DayCell(d, d in selected, d == today || d == pending, !d.isBefore(minDate), d == pending) { onToggle(d) }
                        }
                    }
                }
            }
        }
        // 이 달의 공휴일 이름
        val names = (1..month.lengthOfMonth()).mapNotNull { n ->
            val d = month.atDay(n)
            HolidayRepository.nameOf(d)?.let { "${n}일 $it" }
        }
        if (names.isNotEmpty()) {
            Text(
                names.joinToString(" · "), color = HolidayRed, fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp),
            )
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate, selected: Boolean, isToday: Boolean, enabled: Boolean, isPending: Boolean = false, onClick: () -> Unit,
) {
    val holiday = HolidayRepository.isHoliday(date)
    val baseColor = when {
        holiday || date.dayOfWeek == DayOfWeek.SUNDAY -> HolidayRed
        date.dayOfWeek == DayOfWeek.SATURDAY -> SaturdayBlue
        else -> MaterialTheme.colorScheme.onSurface
    }
    val textColor = when {
        isPending -> MaterialTheme.colorScheme.onPrimaryContainer
        selected -> MaterialTheme.colorScheme.onPrimary
        !enabled -> baseColor.copy(alpha = 0.3f)
        else -> baseColor
    }
    var m = Modifier.padding(3.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape)
    if (isPending) m = m.background(MaterialTheme.colorScheme.primaryContainer).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
    else if (selected) m = m.background(MaterialTheme.colorScheme.primary)
    else if (isToday) m = m.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
    if (enabled) m = m.clickable(onClick = onClick)
    // 화면 읽기(TalkBack)용 설명: "12월 7일 월요일, 선택됨"
    val desc = buildString {
        append("${date.monthValue}월 ${date.dayOfMonth}일 ${dayName(date.dayOfWeek)}요일")
        HolidayRepository.nameOf(date)?.let { append(", $it") }
        if (isPending) append(", 시작일") else if (selected) append(", 선택됨")
    }
    m = m.semantics(mergeDescendants = true) { contentDescription = desc }
    Box(m, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                date.dayOfMonth.toString(), color = textColor,
                fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Normal,
            )
            if (holiday) {
                Box(
                    Modifier.padding(top = 1.dp).clip(CircleShape)
                        .background(if (selected) Color.White else HolidayRed)
                        .padding(2.dp)
                )
            }
        }
    }
}

/**
 * 날짜 여러 개 고르기: "하나씩 고르기"(누를 때마다 넣고 빼기)와
 * "기간으로 고르기"(시작일·끝나는 날을 누르면 그 사이 날짜를 모두 넣기). 두 방법으로 고른 날은 합쳐진다.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DatePickerCalendar(
    selected: Set<LocalDate>,
    onChange: (Set<LocalDate>) -> Unit,
    modifier: Modifier = Modifier,
    minDate: LocalDate = LocalDate.now(),
) {
    var rangeMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<LocalDate?>(null) }

    Column(modifier) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            listOf(false to "하나씩 고르기", true to "기간으로 고르기").forEachIndexed { i, (range, label) ->
                SegmentedButton(
                    selected = rangeMode == range,
                    onClick = { rangeMode = range; pending = null },
                    shape = SegmentedButtonDefaults.itemShape(i, 2),
                ) { Text(label) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    !rangeMode -> "날짜를 누를 때마다 넣고 빼요"
                    pending == null -> "시작일을 누르세요"
                    else -> "끝나는 날을 누르세요 (시작 ${formatShortDate(pending!!)})"
                },
                Modifier.weight(1f), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (selected.isNotEmpty()) {
                androidx.compose.material3.TextButton(onClick = { onChange(emptySet()); pending = null }) { Text("모두 지우기") }
            }
        }
        MonthCalendar(
            selected = selected,
            pending = pending,
            minDate = minDate,
            onToggle = { d ->
                if (!rangeMode) {
                    onChange(if (d in selected) selected - d else selected + d)
                } else {
                    val start = pending
                    if (start == null) {
                        pending = d
                    } else {
                        val (a, b) = if (d.isBefore(start)) d to start else start to d
                        val range = generateSequence(a) { it.plusDays(1) }.takeWhile { !it.isAfter(b) }.take(366).toSet()
                        // 이미 전부 골라져 있던 기간이면 빼고, 아니면 넣는다
                        onChange(if (selected.containsAll(range)) selected - range else selected + range)
                        pending = null
                    }
                }
            },
        )
    }
}
