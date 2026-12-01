package com.example.smartclock.data

import java.time.LocalDate
import java.time.LocalDateTime

/** 다음에 울릴 시각 계산 (안드로이드 의존성 없음 → 단위 테스트 가능). */
object NextAlarm {
    private const val SEARCH_DAYS = 800L

    /**
     * @return 다음 울림 시각. 울릴 날이 없으면 null.
     * 다시 알림(snooze)은 여기서 다루지 않는다.
     */
    fun next(alarm: Alarm, nowReal: LocalDateTime, isHoliday: (LocalDate) -> Boolean): LocalDateTime? {
        if (!alarm.enabled) return null
        // 건너뛰기로 한 울림(skipUntil 시각 포함)까지는 지난 것으로 본다
        val now = alarm.skipUntil?.takeIf { it.isAfter(nowReal) } ?: nowReal
        val today = now.toLocalDate()
        fun at(d: LocalDate) = d.atTime(alarm.hour, alarm.minute)
        fun skipped(d: LocalDate) = d in alarm.excludedDates || (alarm.skipHolidays && isHoliday(d))

        return when (alarm.repeatMode) {
            RepeatMode.DATES ->
                alarm.dates.sorted().map(::at).firstOrNull { it.isAfter(now) }

            RepeatMode.WEEKLY -> {
                if (alarm.days.isEmpty()) return nextOnce(alarm, now, ::skipped)
                (0..SEARCH_DAYS).asSequence()
                    .map { today.plusDays(it) }
                    .firstOrNull { d -> d.dayOfWeek in alarm.days && at(d).isAfter(now) && !skipped(d) }
                    ?.let(::at)
            }

            RepeatMode.ONCE -> nextOnce(alarm, now, ::skipped)
        }
    }

    private fun nextOnce(alarm: Alarm, now: LocalDateTime, skipped: (LocalDate) -> Boolean): LocalDateTime? {
        var d = now.toLocalDate()
        if (!d.atTime(alarm.hour, alarm.minute).isAfter(now)) d = d.plusDays(1)
        repeat(SEARCH_DAYS.toInt()) {
            if (!skipped(d)) return d.atTime(alarm.hour, alarm.minute)
            d = d.plusDays(1)
        }
        return null
    }

    /** 지금부터 다음 울림 전까지, 원래 울렸어야 하지만 공휴일·제외한 날이라 건너뛰는 날들 */
    fun skippedHolidays(alarm: Alarm, now: LocalDateTime, isHoliday: (LocalDate) -> Boolean): List<LocalDate> {
        if (!alarm.enabled || alarm.repeatMode == RepeatMode.DATES) return emptyList()
        if (!alarm.skipHolidays && alarm.excludedDates.isEmpty()) return emptyList()
        fun skipped(d: LocalDate) = d in alarm.excludedDates || (alarm.skipHolidays && isHoliday(d))
        val next = next(alarm, now, isHoliday) ?: return emptyList()
        val result = mutableListOf<LocalDate>()
        var d = now.toLocalDate()
        while (d.isBefore(next.toLocalDate())) {
            val wouldRing = d.atTime(alarm.hour, alarm.minute).isAfter(now) &&
                (alarm.repeatMode == RepeatMode.ONCE || alarm.days.isEmpty() || d.dayOfWeek in alarm.days)
            if (wouldRing && skipped(d)) result += d
            if (alarm.repeatMode == RepeatMode.ONCE && wouldRing && !skipped(d)) break
            d = d.plusDays(1)
        }
        return result
    }

    /**
     * 다음 한 번만 건너뛰기 ("다가오는 알람" 알림의 버튼).
     * 한 번 알람 → 끄기, 날짜 지정 → 그 날짜 빼기, 요일 반복 → 그 회차만 건너뜀.
     */
    fun skipNext(alarm: Alarm, now: LocalDateTime, isHoliday: (LocalDate) -> Boolean): Alarm {
        val n = next(alarm, now, isHoliday) ?: return alarm
        return when {
            alarm.repeatMode == RepeatMode.ONCE || (alarm.repeatMode == RepeatMode.WEEKLY && alarm.days.isEmpty()) ->
                alarm.copy(enabled = false, snoozeUntil = null, skipUntil = null)
            alarm.repeatMode == RepeatMode.DATES -> afterFired(alarm, n).copy(skipUntil = null)
            else -> alarm.copy(snoozeUntil = null, skipUntil = n)
        }
    }

    /** 울린 뒤 알람 상태 정리: 한 번 → 끄기, 날짜 지정 → 지난 날짜 제거 */
    fun afterFired(alarm: Alarm, now: LocalDateTime): Alarm = when (alarm.repeatMode) {
        RepeatMode.ONCE -> alarm.copy(enabled = false, snoozeUntil = null)
        RepeatMode.WEEKLY ->
            if (alarm.days.isEmpty()) alarm.copy(enabled = false, snoozeUntil = null) else alarm.copy(snoozeUntil = null)
        RepeatMode.DATES -> {
            val remaining = alarm.dates.filter { it.atTime(alarm.hour, alarm.minute).isAfter(now) }.toSet()
            alarm.copy(dates = remaining, enabled = remaining.isNotEmpty(), snoozeUntil = null)
        }
    }
}
