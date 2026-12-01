package com.example.smartclock

import com.example.smartclock.data.Alarm
import com.example.smartclock.data.BUILT_IN_HOLIDAYS
import com.example.smartclock.data.NextAlarm
import com.example.smartclock.data.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalDateTime

class NextAlarmTest {
    private val weekdays = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)
    private val isHoliday: (LocalDate) -> Boolean = { it.toString() in BUILT_IN_HOLIDAYS }
    private fun weekly(skip: Boolean) =
        Alarm(1, 7, 0, repeatMode = RepeatMode.WEEKLY, days = weekdays, skipHolidays = skip)

    @Test fun weekdayAlarmSkipsChristmas() {
        // 2026-12-24(목) 08:00 → 25일(금)은 성탄절 → 28일(월)
        val now = LocalDateTime.of(2026, 12, 24, 8, 0)
        assertEquals(LocalDateTime.of(2026, 12, 28, 7, 0), NextAlarm.next(weekly(true), now, isHoliday))
        assertEquals(LocalDateTime.of(2026, 12, 25, 7, 0), NextAlarm.next(weekly(false), now, isHoliday))
        assertEquals(listOf(LocalDate.of(2026, 12, 25)), NextAlarm.skippedHolidays(weekly(true), now, isHoliday))
    }

    @Test fun skipsSeollalAndChuseokBlocks() {
        // 2027 설: 2/6~8 + 대체 2/9 → 2/5(금) 이후 다음은 2/10(수)
        val now = LocalDateTime.of(2027, 2, 5, 8, 0)
        assertEquals(LocalDateTime.of(2027, 2, 10, 7, 0), NextAlarm.next(weekly(true), now, isHoliday))
        // 2028 추석 10/2~4 + 개천절 겹침 대체 10/5 → 9/29(금) 이후 다음은 10/6(금)
        val now2 = LocalDateTime.of(2028, 9, 29, 8, 0)
        assertEquals(LocalDateTime.of(2028, 10, 6, 7, 0), NextAlarm.next(weekly(true), now2, isHoliday))
    }

    @Test fun newHolidays2026() {
        assertTrue(isHoliday(LocalDate.of(2026, 5, 1)))  // 노동절
        assertTrue(isHoliday(LocalDate.of(2026, 7, 17))) // 제헌절
        assertTrue(isHoliday(LocalDate.of(2026, 6, 3)))  // 지방선거
        assertTrue(isHoliday(LocalDate.of(2027, 7, 19))) // 제헌절 대체
        assertFalse(isHoliday(LocalDate.of(2026, 12, 24)))
    }

    @Test fun specificDatesRingOnlyThoseDays() {
        val a = Alarm(2, 9, 30, repeatMode = RepeatMode.DATES,
            dates = setOf(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 10)))
        val now = LocalDateTime.of(2026, 12, 3, 10, 0) // 3일은 이미 지남
        assertEquals(LocalDateTime.of(2026, 12, 10, 9, 30), NextAlarm.next(a, now, isHoliday))
        val after = NextAlarm.afterFired(a, LocalDateTime.of(2026, 12, 10, 9, 30, 1))
        assertFalse(after.enabled)
        assertTrue(after.dates.isEmpty())
        assertNull(NextAlarm.next(after.copy(enabled = true), now.plusDays(8), isHoliday))
    }

    @Test fun onceAlarmTodayOrTomorrow() {
        val a = Alarm(3, 7, 0)
        assertEquals(LocalDateTime.of(2026, 11, 26, 7, 0), NextAlarm.next(a, LocalDateTime.of(2026, 11, 26, 6, 0), isHoliday))
        assertEquals(LocalDateTime.of(2026, 11, 27, 7, 0), NextAlarm.next(a, LocalDateTime.of(2026, 11, 26, 7, 0), isHoliday))
        // 공휴일 제외 켠 한 번 알람: 12/24 저녁 → 성탄절 건너뛰고 26일
        val skip = a.copy(skipHolidays = true)
        assertEquals(LocalDateTime.of(2026, 12, 26, 7, 0), NextAlarm.next(skip, LocalDateTime.of(2026, 12, 24, 20, 0), isHoliday))
        assertFalse(NextAlarm.afterFired(a, LocalDateTime.now()).enabled)
    }

    @Test fun skipNextOccurrenceOnly() {
        // 2026-11-26(목) 06:00 → 오늘 07:00 건너뛰기 → 27일(금) 07:00, 그 다음은 30일(월)
        val now = LocalDateTime.of(2026, 11, 26, 6, 0)
        val skipped = NextAlarm.skipNext(weekly(true), now, isHoliday)
        assertTrue(skipped.enabled)
        assertEquals(LocalDateTime.of(2026, 11, 27, 7, 0), NextAlarm.next(skipped, now, isHoliday))
        // 건너뛴 시각이 지나면 평소대로
        val later = LocalDateTime.of(2026, 11, 27, 8, 0)
        assertEquals(LocalDateTime.of(2026, 11, 30, 7, 0), NextAlarm.next(skipped, later, isHoliday))

        // 한 번 알람은 꺼지고, 날짜 지정은 그 날짜만 빠진다
        assertFalse(NextAlarm.skipNext(Alarm(2, 7, 0), now, isHoliday).enabled)
        val dates = Alarm(3, 7, 0, repeatMode = RepeatMode.DATES,
            dates = setOf(LocalDate.of(2026, 11, 26), LocalDate.of(2026, 12, 3)))
        val d2 = NextAlarm.skipNext(dates, now, isHoliday)
        assertEquals(setOf(LocalDate.of(2026, 12, 3)), d2.dates)
        assertEquals(LocalDateTime.of(2026, 12, 3, 7, 0), NextAlarm.next(d2, now, isHoliday))
    }

    @Test fun excludedDatesAreSkippedSeparatelyFromHolidays() {
        // 2026-11-30(월) 08:00, 평일 알람, 공휴일 설정은 끔 → 12/1(화)·12/2(수)를 제외 → 12/3(목)
        val now = LocalDateTime.of(2026, 11, 30, 8, 0)
        val a = weekly(false).copy(excludedDates = setOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2)))
        assertEquals(LocalDateTime.of(2026, 12, 3, 7, 0), NextAlarm.next(a, now, isHoliday))
        assertEquals(listOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2)), NextAlarm.skippedHolidays(a, now, isHoliday))
        // 공휴일 끄기와 함께 써도 둘 다 적용: 12/24(목) 제외 + 12/25(금) 성탄절 → 12/28(월)
        val b = weekly(true).copy(excludedDates = setOf(LocalDate.of(2026, 12, 24)))
        assertEquals(LocalDateTime.of(2026, 12, 28, 7, 0), NextAlarm.next(b, LocalDateTime.of(2026, 12, 23, 8, 0), isHoliday))
    }
}
