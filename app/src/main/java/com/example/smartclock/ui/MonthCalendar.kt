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
                            DayCell(d, d in selected, d == today, !d.isBefore(minDate)) { onToggle(d) }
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
private fun DayCell(date: LocalDate, selected: Boolean, isToday: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val holiday = HolidayRepository.isHoliday(date)
    val baseColor = when {
        holiday || date.dayOfWeek == DayOfWeek.SUNDAY -> HolidayRed
        date.dayOfWeek == DayOfWeek.SATURDAY -> SaturdayBlue
        else -> MaterialTheme.colorScheme.onSurface
    }
    val textColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        !enabled -> baseColor.copy(alpha = 0.3f)
        else -> baseColor
    }
    var m = Modifier.padding(3.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape)
    if (selected) m = m.background(MaterialTheme.colorScheme.primary)
    else if (isToday) m = m.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
    if (enabled) m = m.clickable(onClick = onClick)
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
