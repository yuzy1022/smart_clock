package com.example.smartclock.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.LocalDate

enum class HolidaySource { BUILT_IN, API, CUSTOM }

data class Holiday(
    val date: LocalDate,
    val name: String,
    val source: HolidaySource,
    /** 사용자가 "이 날은 쉬지 않아요"로 끈 공휴일 */
    val ignored: Boolean,
)

/**
 * 공휴일 = (내장 목록 또는 API로 받은 목록) − 사용자가 끈 날 + 사용자가 직접 추가한 날.
 * API로 받은 연도는 내장 목록 대신 API 목록을 그대로 쓴다.
 */
object HolidayRepository {
    private lateinit var prefs: SharedPreferences

    private var apiHolidays: Map<Int, Map<String, String>> = emptyMap()
    private var custom: Map<String, String> = emptyMap()
    private var ignored: Set<String> = emptySet()

    /** 데이터가 바뀔 때마다 증가 → 화면/알람 다시 계산용 */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.getSharedPreferences("holidays", Context.MODE_PRIVATE)
        reload()
    }

    private fun reload() {
        apiHolidays = runCatching {
            val o = JSONObject(prefs.getString(KEY_API, "{}")!!)
            o.keys().asSequence().associate { year -> year.toInt() to o.getJSONObject(year).toStringMap() }
        }.getOrDefault(emptyMap())
        custom = runCatching { JSONObject(prefs.getString(KEY_CUSTOM, "{}")!!).toStringMap() }
            .getOrDefault(emptyMap())
        ignored = prefs.getStringSet(KEY_IGNORED, emptySet())!!.toSet()
        _version.value++
    }

    private fun JSONObject.toStringMap(): Map<String, String> =
        keys().asSequence().associateWith { getString(it) }

    private fun official(year: Int): Map<String, String> =
        apiHolidays[year] ?: BUILT_IN_HOLIDAYS.filterKeys { it.startsWith("$year-") }

    fun isHoliday(date: LocalDate): Boolean {
        val key = date.toString()
        if (key in custom) return true
        if (key in ignored) return false
        return key in official(date.year)
    }

    fun nameOf(date: LocalDate): String? {
        val key = date.toString()
        custom[key]?.let { return it }
        if (key in ignored) return null
        return official(date.year)[key]
    }

    fun holidaysOf(year: Int): List<Holiday> {
        val src = if (apiHolidays.containsKey(year)) HolidaySource.API else HolidaySource.BUILT_IN
        val list = official(year).map { (k, v) -> Holiday(LocalDate.parse(k), v, src, k in ignored) } +
            custom.filterKeys { it.startsWith("$year-") }
                .map { (k, v) -> Holiday(LocalDate.parse(k), v, HolidaySource.CUSTOM, false) }
        return list.sortedBy { it.date }
    }

    /** 내장 목록이 있는 연도 범위 + API로 받은 연도 */
    fun knownYears(): Set<Int> =
        BUILT_IN_HOLIDAYS.keys.map { it.take(4).toInt() }.toSet() + apiHolidays.keys

    fun setIgnored(date: LocalDate, value: Boolean) {
        val s = ignored.toMutableSet()
        if (value) s += date.toString() else s -= date.toString()
        prefs.edit().putStringSet(KEY_IGNORED, s).apply()
        reload()
    }

    fun addCustom(date: LocalDate, name: String) = addCustom(listOf(date), name)

    /** 여러 날을 한 번에 추가 (예: 12/7~12/10 연차) */
    fun addCustom(dates: Collection<LocalDate>, name: String) {
        val m = custom.toMutableMap()
        val n = name.ifBlank { "개인 휴일" }
        dates.forEach { m[it.toString()] = n }
        prefs.edit().putString(KEY_CUSTOM, JSONObject(m as Map<*, *>).toString()).apply()
        reload()
    }

    fun removeCustom(date: LocalDate) = removeCustom(listOf(date))

    fun removeCustom(dates: Collection<LocalDate>) {
        val m = custom.toMutableMap()
        dates.forEach { m -= it.toString() }
        prefs.edit().putString(KEY_CUSTOM, JSONObject(m as Map<*, *>).toString()).apply()
        reload()
    }

    fun saveApiYear(year: Int, holidays: Map<String, String>) {
        val m = apiHolidays.toMutableMap()
        m[year] = holidays
        val o = JSONObject()
        m.forEach { (y, map) -> o.put(y.toString(), JSONObject(map as Map<*, *>)) }
        prefs.edit().putString(KEY_API, o.toString()).putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
        reload()
    }

    var serviceKey: String
        get() = prefs.getString(KEY_SERVICE, "")!!
        set(v) = prefs.edit().putString(KEY_SERVICE, v.trim()).apply()

    val lastUpdate: Long get() = prefs.getLong(KEY_LAST_UPDATE, 0L)

    private const val KEY_API = "api"
    private const val KEY_CUSTOM = "custom"
    private const val KEY_IGNORED = "ignored"
    private const val KEY_SERVICE = "serviceKey"
    private const val KEY_LAST_UPDATE = "lastUpdate"
}
