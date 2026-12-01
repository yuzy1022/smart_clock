package com.example.smartclock.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartclock.alarm.StopwatchController
import com.example.smartclock.alarm.formatStopwatch

@Composable
fun StopwatchScreen(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val s by StopwatchController.state.collectAsState()
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(s.running) {
        while (s.running) withFrameMillis { nowElapsed = SystemClock.elapsedRealtime() }
    }
    val elapsed = s.elapsed(nowElapsed)

    // 랩 행 (최신이 위). 각 행이 자기 값만 들고 있어야 빠르게 연속으로 눌러도 안전하다.
    val rows = remember(s.laps) {
        val splits = s.laps.mapIndexed { i, t -> t - (if (i == 0) 0 else s.laps[i - 1]) }
        val best = splits.takeIf { it.size >= 2 }?.min()
        val worst = splits.takeIf { it.size >= 2 }?.max()
        s.laps.indices.reversed().map { i ->
            LapRow(i, s.laps[i], splits[i], isBest = splits[i] == best, isWorst = splits[i] == worst)
        }
    }
    val listState = rememberLazyListState()
    var lastCount by remember { mutableIntStateOf(rows.size) }
    LaunchedEffect(rows.size) {
        // 새 랩은 맨 위에 추가되므로 목록도 맨 위로
        if (rows.size > lastCount) listState.scrollToItem(0)
        lastCount = rows.size
    }
    var deleteTarget by remember { mutableStateOf<LapRow?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            formatStopwatch(elapsed),
            Modifier.padding(top = 56.dp, bottom = 8.dp),
            fontSize = 60.sp, fontWeight = FontWeight.Light, fontFamily = FontFamily.Monospace,
        )
        if (s.laps.isNotEmpty()) {
            Text(
                "현재 랩 ${formatStopwatch(elapsed - s.laps.last())}",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace,
            )
        }
        Row(
            Modifier.padding(vertical = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = { if (s.running) StopwatchController.lap(context) else StopwatchController.reset(context) },
                enabled = s.running || elapsed > 0,
                modifier = Modifier.size(64.dp),
            ) { Icon(if (s.running) Icons.Default.Flag else Icons.Default.Refresh, if (s.running) "랩" else "초기화") }
            FilledIconButton(
                onClick = { if (s.running) StopwatchController.pause(context) else StopwatchController.start(context) },
                modifier = Modifier.size(88.dp), shape = CircleShape,
            ) {
                Icon(
                    if (s.running) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (s.running) "일시정지" else "시작", Modifier.size(40.dp),
                )
            }
            // 대칭용 자리
            androidx.compose.foundation.layout.Spacer(Modifier.size(64.dp))
        }
        if (rows.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("랩", Modifier.weight(0.6f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("구간", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("전체", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { confirmClear = true }) { Text("전체 삭제") }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
        LazyColumn(Modifier.fillMaxWidth(), state = listState) {
            items(rows, key = { it.total }) { row ->
                val color = when {
                    row.isBest -> SaturdayBlue
                    row.isWorst -> HolidayRed
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Row(
                    Modifier.fillMaxWidth().height(48.dp).padding(start = 24.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("%02d".format(row.index + 1), Modifier.weight(0.6f), color = color)
                    Text(formatStopwatch(row.split), Modifier.weight(1f), color = color, fontFamily = FontFamily.Monospace)
                    Text(formatStopwatch(row.total), Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                    IconButton(onClick = { deleteTarget = row }) {
                        Icon(Icons.Default.Close, "랩 ${row.index + 1} 삭제", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    deleteTarget?.let { row ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("랩 ${row.index + 1} 삭제") },
            text = { Text("이 랩을 지울까요? 구간 시간은 다음 랩에 합쳐져요.") },
            confirmButton = {
                TextButton(onClick = {
                    // 그 사이 목록이 바뀌었을 수 있으니 값으로 다시 찾는다
                    val idx = StopwatchController.state.value.laps.indexOf(row.total)
                    if (idx >= 0) StopwatchController.deleteLap(context, idx)
                    deleteTarget = null
                }) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("취소") } },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("랩 전체 삭제") },
            text = { Text("랩 기록 ${rows.size}개를 모두 지울까요? 스톱워치 시간은 그대로예요.") },
            confirmButton = {
                TextButton(onClick = { StopwatchController.clearLaps(context); confirmClear = false }) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } },
        )
    }
}

private data class LapRow(val index: Int, val total: Long, val split: Long, val isBest: Boolean, val isWorst: Boolean)
