package com.example.smartclock.ui

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.smartclock.data.AlarmSound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 알람음 줄: 이름을 누르면 목록이 열리고, 오른쪽 스피커 버튼 한 번으로 바로 무음 ↔ 소리 전환.
 */
@Composable
fun SoundRow(sound: AlarmSound, onChange: (AlarmSound) -> Unit, title: String = "알람음") {
    var showPicker by remember { mutableStateOf(false) }
    // 무음을 껐을 때 되돌아갈 소리
    var lastAudible by remember { mutableStateOf(if (sound == AlarmSound.Silent) AlarmSound.Default else sound) }
    if (sound != AlarmSound.Silent && sound != lastAudible) lastAudible = sound

    ListItem(
        modifier = Modifier.clickable { showPicker = true },
        leadingContent = { Icon(Icons.Default.MusicNote, null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(soundTitle(sound)) },
        trailingContent = {
            val silent = sound == AlarmSound.Silent
            FilledTonalIconToggleButton(
                checked = silent,
                onCheckedChange = { onChange(if (it) AlarmSound.Silent else lastAudible) },
            ) {
                Icon(if (silent) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, if (silent) "무음 해제" else "무음으로")
            }
        },
    )
    if (showPicker) {
        SoundPickerDialog(sound, onDismiss = { showPicker = false }, onSelect = { onChange(it); showPicker = false })
    }
}

private data class SoundEntry(val sound: AlarmSound, val title: String)

private fun loadSounds(context: Context, type: Int): List<SoundEntry> = runCatching {
    val rm = RingtoneManager(context).apply { setType(type) }
    val c = rm.cursor
    val list = mutableListOf<SoundEntry>()
    while (c.moveToNext()) {
        val title = c.getString(RingtoneManager.TITLE_COLUMN_INDEX)
        val uri = rm.getRingtoneUri(c.position)
        list += SoundEntry(AlarmSound.Custom(uri.toString(), title), title)
    }
    list
}.getOrDefault(emptyList())

@Composable
fun SoundPickerDialog(current: AlarmSound, onDismiss: () -> Unit, onSelect: (AlarmSound) -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(current) }
    var showRingtones by rememberSaveable { mutableStateOf(false) }
    val alarmSounds by produceState(emptyList<SoundEntry>()) {
        value = withContext(Dispatchers.IO) { loadSounds(context, RingtoneManager.TYPE_ALARM) }
    }
    val ringtones by produceState(emptyList<SoundEntry>(), showRingtones) {
        if (showRingtones) value = withContext(Dispatchers.IO) { loadSounds(context, RingtoneManager.TYPE_RINGTONE) }
    }

    // 미리 듣기
    val preview = remember { mutableStateOf<Ringtone?>(null) }
    fun play(sound: AlarmSound) {
        preview.value?.stop()
        val uri: Uri? = when (sound) {
            AlarmSound.Silent -> null
            AlarmSound.Default -> RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            is AlarmSound.Custom -> Uri.parse(sound.uri)
        }
        preview.value = uri?.let { u ->
            RingtoneManager.getRingtone(context, u)?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                play()
            }
        }
    }
    DisposableEffect(Unit) { onDispose { preview.value?.stop() } }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "내 파일"
            val s = AlarmSound.Custom(uri.toString(), name.substringBeforeLast('.'))
            selected = s
            play(s)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("알람음 선택") },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item {
                    SoundOption("무음 (진동만)", selected == AlarmSound.Silent, Icons.AutoMirrored.Filled.VolumeOff) {
                        selected = AlarmSound.Silent; play(AlarmSound.Silent)
                    }
                }
                item {
                    SoundOption("기본 알람음", selected == AlarmSound.Default) {
                        selected = AlarmSound.Default; play(AlarmSound.Default)
                    }
                }
                item {
                    SoundOption("내 파일에서 선택…", false, Icons.Default.FolderOpen) {
                        filePicker.launch(arrayOf("audio/*"))
                    }
                }
                (selected as? AlarmSound.Custom)?.let { c ->
                    if (alarmSounds.none { it.sound == c } && ringtones.none { it.sound == c }) {
                        item { SoundOption(c.title, true) { play(c) } }
                    }
                }
                item { SectionHeader("알람음") }
                items(alarmSounds) { e ->
                    SoundOption(e.title, selected == e.sound) { selected = e.sound; play(e.sound) }
                }
                item {
                    HorizontalDivider()
                    if (!showRingtones) {
                        TextButton(onClick = { showRingtones = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("벨소리 목록도 보기")
                        }
                    } else {
                        SectionHeader("벨소리")
                    }
                }
                items(ringtones) { e ->
                    SoundOption(e.title, selected == e.sound) { selected = e.sound; play(e.sound) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSelect(selected) }) { Text("확인") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun SoundOption(
    title: String,
    checked: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        RadioButton(selected = checked, onClick = onClick)
        Spacer(Modifier.width(4.dp))
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
        }
        Column { Text(title) }
    }
}
