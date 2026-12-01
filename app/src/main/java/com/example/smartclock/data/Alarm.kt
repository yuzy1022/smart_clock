package com.example.smartclock.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

enum class RepeatMode { ONCE, WEEKLY, DATES }

/** 알람음 선택. 무음은 별도 값으로 두어 한 번에 바로 고를 수 있게 한다. */
sealed class AlarmSound {
    data object Default : AlarmSound()
    data object Silent : AlarmSound()
    data class Custom(val uri: String, val title: String) : AlarmSound()

    fun toJson(): JSONObject = JSONObject().apply {
        when (this@AlarmSound) {
            Default -> put("kind", "default")
            Silent -> put("kind", "silent")
            is Custom -> {
                put("kind", "custom"); put("uri", uri); put("title", title)
            }
        }
    }

    companion object {
        fun fromJson(o: JSONObject?): AlarmSound = when (o?.optString("kind")) {
            "silent" -> Silent
            "custom" -> Custom(o.optString("uri"), o.optString("title"))
            else -> Default
        }
    }
}

data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true,
    val label: String = "",
    val repeatMode: RepeatMode = RepeatMode.ONCE,
    /** 요일 반복일 때 울릴 요일 */
    val days: Set<DayOfWeek> = emptySet(),
    /** 날짜 지정일 때 울릴 날짜들 (그날 하루만) */
    val dates: Set<LocalDate> = emptySet(),
    /** 공휴일(대체·임시공휴일, 직접 추가한 휴일 포함)에는 울리지 않음 */
    val skipHolidays: Boolean = false,
    /** 이 알람만 울리지 않을 날 (공휴일 설정과 별개, 여러 날 가능) */
    val excludedDates: Set<LocalDate> = emptySet(),
    val sound: AlarmSound = AlarmSound.Default,
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 5,
    /** 다시 알림 예정 시각 (epoch millis). 없으면 null */
    val snoozeUntil: Long? = null,
    /** 이 시각까지의 울림은 건너뜀 ("다가오는 알람"에서 이번만 건너뛰기). 없으면 null */
    val skipUntil: LocalDateTime? = null,
    /** 마지막으로 울리고 나면(한 번·날짜 지정) 목록에서 자동으로 지움 */
    val deleteAfterRing: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("hour", hour)
        put("minute", minute)
        put("enabled", enabled)
        put("label", label)
        put("repeatMode", repeatMode.name)
        put("days", JSONArray(days.map { it.value }))
        put("dates", JSONArray(dates.sorted().map { it.toString() }))
        put("skipHolidays", skipHolidays)
        put("excludedDates", JSONArray(excludedDates.sorted().map { it.toString() }))
        put("sound", sound.toJson())
        put("vibrate", vibrate)
        put("snoozeMinutes", snoozeMinutes)
        snoozeUntil?.let { put("snoozeUntil", it) }
        skipUntil?.let { put("skipUntil", it.toString()) }
        put("deleteAfterRing", deleteAfterRing)
    }

    companion object {
        fun fromJson(o: JSONObject): Alarm {
            val daysArr = o.optJSONArray("days") ?: JSONArray()
            val datesArr = o.optJSONArray("dates") ?: JSONArray()
            return Alarm(
                id = o.getInt("id"),
                hour = o.getInt("hour"),
                minute = o.getInt("minute"),
                enabled = o.optBoolean("enabled", true),
                label = o.optString("label", ""),
                repeatMode = runCatching { RepeatMode.valueOf(o.optString("repeatMode")) }
                    .getOrDefault(RepeatMode.ONCE),
                days = (0 until daysArr.length()).map { DayOfWeek.of(daysArr.getInt(it)) }.toSet(),
                dates = (0 until datesArr.length()).mapNotNull {
                    runCatching { LocalDate.parse(datesArr.getString(it)) }.getOrNull()
                }.toSet(),
                skipHolidays = o.optBoolean("skipHolidays", false),
                excludedDates = (o.optJSONArray("excludedDates") ?: JSONArray()).let { a ->
                    (0 until a.length()).mapNotNull { runCatching { LocalDate.parse(a.getString(it)) }.getOrNull() }.toSet()
                },
                sound = AlarmSound.fromJson(o.optJSONObject("sound")),
                vibrate = o.optBoolean("vibrate", true),
                snoozeMinutes = o.optInt("snoozeMinutes", 5),
                snoozeUntil = if (o.has("snoozeUntil")) o.getLong("snoozeUntil") else null,
                deleteAfterRing = o.optBoolean("deleteAfterRing", false),
                skipUntil = if (o.has("skipUntil")) runCatching { LocalDateTime.parse(o.getString("skipUntil")) }.getOrNull() else null,
            )
        }
    }
}
