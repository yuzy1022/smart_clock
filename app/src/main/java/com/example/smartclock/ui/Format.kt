package com.example.smartclock.ui

import android.content.Context
import android.text.format.DateFormat
import com.example.smartclock.data.Alarm
import com.example.smartclock.data.AlarmSound
import com.example.smartclock.data.RepeatMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val KOREAN_DAYS = listOf(
    DayOfWeek.MONDAY to "월", DayOfWeek.TUESDAY to "화", DayOfWeek.WEDNESDAY to "수",
    DayOfWeek.THURSDAY to "목", DayOfWeek.FRIDAY to "금", DayOfWeek.SATURDAY to "토", DayOfWeek.SUNDAY to "일",
)
val WEEKDAYS = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

fun dayName(d: DayOfWeek) = KOREAN_DAYS.first { it.first == d }.second

private val KO = Locale.KOREAN

fun formatTime(context: Context, hour: Int, minute: Int): String {
    val t = LocalTime.of(hour, minute)
    return if (DateFormat.is24HourFormat(context)) t.format(DateTimeFormatter.ofPattern("HH:mm"))
    else t.format(DateTimeFormatter.ofPattern("a h:mm", KO))
}

fun formatClock(context: Context, millis: Long): String {
    val t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime()
    return formatTime(context, t.hour, t.minute)
}

fun formatDate(d: LocalDate, withYear: Boolean = d.year != LocalDate.now().year): String =
    d.format(DateTimeFormatter.ofPattern(if (withYear) "yyyy년 M월 d일(E)" else "M월 d일(E)", KO))

fun formatShortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("M/d(E)", KO))

fun formatDateTime(context: Context, millis: Long): String {
    val z = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val d = z.toLocalDate()
    val today = LocalDate.now()
    val day = when (d) {
        today -> "오늘"
        today.plusDays(1) -> "내일"
        else -> formatDate(d)
    }
    return "$day ${formatTime(context, z.hour, z.minute)}"
}

/** "3시간 20분 후" */
fun formatUntil(millis: Long, now: Long = System.currentTimeMillis()): String {
    val mins = ((millis - now + 59_999) / 60_000).coerceAtLeast(0)
    val d = mins / (60 * 24)
    val h = (mins / 60) % 24
    val m = mins % 60
    return buildString {
        if (d > 0) append("${d}일 ")
        if (h > 0) append("${h}시간 ")
        if (m > 0 || (d == 0L && h == 0L)) append(if (mins == 0L) "1분 이내 " else "${m}분 ")
        append("후")
    }
}

fun repeatSummary(alarm: Alarm): String = when (alarm.repeatMode) {
    RepeatMode.ONCE -> "한 번"
    RepeatMode.WEEKLY -> when (alarm.days) {
        emptySet<DayOfWeek>() -> "한 번"
        DayOfWeek.entries.toSet() -> "매일"
        WEEKDAYS -> "평일"
        WEEKEND -> "주말"
        else -> KOREAN_DAYS.filter { it.first in alarm.days }.joinToString(" ") { it.second }
    }
    RepeatMode.DATES -> {
        val sorted = alarm.dates.sorted()
        when {
            sorted.isEmpty() -> "남은 날짜 없음"
            sorted.size <= 3 -> sorted.joinToString(", ") { formatShortDate(it) }
            else -> "${formatShortDate(sorted.first())} 외 ${sorted.size - 1}일"
        }
    }
}.let { if (alarm.skipHolidays && alarm.repeatMode != RepeatMode.DATES) "$it · 공휴일 제외" else it }

fun soundTitle(sound: AlarmSound): String = when (sound) {
    AlarmSound.Default -> "기본 알람음"
    AlarmSound.Silent -> "무음"
    is AlarmSound.Custom -> sound.title.ifBlank { "사용자 지정" }
}
