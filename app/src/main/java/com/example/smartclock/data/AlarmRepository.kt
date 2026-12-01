package com.example.smartclock.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.io.File

/** 알람 목록을 JSON 파일에 저장. 앱 전체에서 하나만 쓴다. */
object AlarmRepository {
    private lateinit var file: File
    private val _alarms = MutableStateFlow<List<Alarm>>(emptyList())
    val alarms: StateFlow<List<Alarm>> = _alarms.asStateFlow()
    private val lock = Any()

    fun init(context: Context) = synchronized(lock) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "alarms.json")
        _alarms.value = load()
    }

    private fun load(): List<Alarm> = runCatching {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        (0 until arr.length()).map { Alarm.fromJson(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun save(list: List<Alarm>) {
        val tmp = File(file.parentFile, "alarms.json.tmp")
        tmp.writeText(JSONArray(list.map { it.toJson() }).toString())
        tmp.renameTo(file)
        _alarms.value = list
    }

    fun get(id: Int): Alarm? = _alarms.value.firstOrNull { it.id == id }

    fun newId(): Int = synchronized(lock) { (_alarms.value.maxOfOrNull { it.id } ?: 0) + 1 }

    fun upsert(alarm: Alarm) = synchronized(lock) {
        val list = _alarms.value.toMutableList()
        val i = list.indexOfFirst { it.id == alarm.id }
        if (i >= 0) list[i] = alarm else list += alarm
        save(list.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id })))
    }

    fun delete(id: Int) = synchronized(lock) {
        save(_alarms.value.filterNot { it.id == id })
    }
}
