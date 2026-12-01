package com.example.smartclock.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.smartclock.alarm.TimerController
import com.example.smartclock.alarm.TimerStatus
import com.example.smartclock.alarm.formatDuration
import com.example.smartclock.data.ClockPrefs
import kotlinx.coroutines.delay

@Composable
fun TimerScreen(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val state by TimerController.state.collectAsState()
    val sound by ClockPrefs.timerSound.collectAsState()
    val vibrate by ClockPrefs.timerVibrate.collectAsState()

    val focusManager = LocalFocusManager.current
    Column(
        Modifier.fillMaxSize().padding(contentPadding)
            .clearFocusOnTapOutside(focusManager)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.status == TimerStatus.IDLE) {
            TimerSetup(initialMs = state.lastDurationMs) { ms -> TimerController.start(context, ms) }
        } else {
            TimerRunning()
        }
        HorizontalDivider(Modifier.padding(top = 16.dp))
        SoundRow(sound = sound, onChange = ClockPrefs::setTimerSound, title = "타이머 소리")
        ListItem(
            leadingContent = { Icon(Icons.Default.Vibration, null) },
            headlineContent = { Text("진동") },
            trailingContent = { Switch(vibrate, ClockPrefs::setTimerVibrate) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimerSetup(initialMs: Long, onStart: (Long) -> Unit) {
    val initSec = (initialMs / 1000).toInt()
    var h by rememberSaveable { mutableIntStateOf(initSec / 3600) }
    var m by rememberSaveable { mutableIntStateOf((initSec % 3600) / 60) }
    var s by rememberSaveable { mutableIntStateOf(initSec % 60) }
    var wheelKey by rememberSaveable { mutableIntStateOf(0) } // 프리셋 선택 시 휠 다시 맞추기
    val typing by ClockPrefs.typeInput.collectAsState()
    val focus = remember { List(3) { FocusRequester() } }
    var focusTarget by remember { mutableIntStateOf(-1) }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(typing, focusTarget) {
        if (typing && focusTarget >= 0) {
            runCatching { focus[focusTarget].requestFocus() }
            focusTarget = -1
        }
    }

    // 숫자 칸과 콜론을 같은 높이의 상자 가운데에 두어 기준선을 맞춘다 (단위는 아래 줄에 따로)
    Row(
        Modifier.padding(top = 32.dp).height((WHEEL_ITEM_DP * WHEEL_VISIBLE).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (typing) {
            TwoDigitField(h, 23, { h = it }, CELL_WIDTH, focus[0], focus[1])
            Colon()
            TwoDigitField(m, 59, { m = it }, CELL_WIDTH, focus[1], focus[2])
            Colon()
            TwoDigitField(s, 59, { s = it }, CELL_WIDTH, focus[2], null)
        } else {
            androidx.compose.runtime.key(wheelKey) {
                // 휠의 가운데 숫자를 누르면 바로 숫자 입력으로
                fun tapTo(i: Int) { focusTarget = i; ClockPrefs.setTypeInput(true) }
                Wheel(24, h, onTapCenter = { tapTo(0) }) { h = it }
                Colon()
                Wheel(60, m, onTapCenter = { tapTo(1) }) { m = it }
                Colon()
                Wheel(60, s, onTapCenter = { tapTo(2) }) { s = it }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        listOf("시간", "분", "초").forEachIndexed { i, unit ->
            if (i > 0) Spacer(Modifier.width(COLON_WIDTH))
            Text(
                unit, Modifier.width(CELL_WIDTH), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
            )
        }
    }
    InputModeToggle(
        typing = typing, dialIcon = Icons.Default.UnfoldMore,
        onToggle = {
            if (typing) { focusManager.clearFocus(); wheelKey++ } // 휠을 입력한 값에 맞춤
            ClockPrefs.setTypeInput(!typing)
        },
    )
    FlowRow(
        Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        listOf(1, 3, 5, 10, 15, 30, 60).forEach { min ->
            AssistChip(
                onClick = { focusManager.clearFocus(); h = min / 60; m = min % 60; s = 0; wheelKey++ },
                label = { Text(if (min >= 60) "${min / 60}시간" else "${min}분") },
            )
        }
    }
    val total = (h * 3600L + m * 60L + s) * 1000L
    FilledIconButton(
        onClick = { focusManager.clearFocus(); onStart(total) }, enabled = total > 0,
        modifier = Modifier.size(88.dp), shape = CircleShape,
    ) { Icon(Icons.Default.PlayArrow, "시작", Modifier.size(40.dp)) }
}

private const val WHEEL_ITEM_DP = 52
private const val WHEEL_VISIBLE = 3
private val CELL_WIDTH = 88.dp
private val COLON_WIDTH = 20.dp
private val DIGIT_SIZE = 40.sp

@Composable
private fun Colon() {
    Box(Modifier.width(COLON_WIDTH).height(WHEEL_ITEM_DP.dp), contentAlignment = Alignment.Center) {
        Text(":", fontSize = DIGIT_SIZE, fontFamily = FontFamily.Monospace)
    }
}

/** 숫자 휠 (위아래로 스크롤해서 고르기) */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Wheel(count: Int, value: Int, onTapCenter: () -> Unit, onValue: (Int) -> Unit) {
    // 무한 회전 느낌을 위해 여러 번 반복
    val repeats = 200
    val start = count * (repeats / 2) + value
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = start - 1)
    val fling = rememberSnapFlingBehavior(listState)
    val center by remember { derivedStateOf { (listState.firstVisibleItemIndex + (if (listState.firstVisibleItemScrollOffset > 0) 1 else 0) + 1) % count } }
    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) onValue(center)
    }
    Box(Modifier.height((WHEEL_ITEM_DP * WHEEL_VISIBLE).dp).width(CELL_WIDTH)) {
        LazyColumn(state = listState, flingBehavior = fling, horizontalAlignment = Alignment.CenterHorizontally) {
            items(count * repeats) { i ->
                val v = i % count
                val selected = v == center
                Box(
                    Modifier.height(WHEEL_ITEM_DP.dp).fillMaxWidth()
                        .alpha(if (selected) 1f else 0.35f)
                        .clickable(enabled = selected && !listState.isScrollInProgress, onClickLabel = "숫자로 입력") { onTapCenter() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "%02d".format(v), fontSize = if (selected) DIGIT_SIZE else 28.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerRunning() {
    val context = LocalContext.current
    val state by TimerController.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.status) {
        while (state.status == TimerStatus.RUNNING) { now = System.currentTimeMillis(); delay(100) }
    }
    val remaining = state.remaining(now)
    val progress = if (state.totalMs > 0) remaining.toFloat() / state.totalMs else 0f

    Box(Modifier.padding(top = 40.dp).size(260.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { progress }, modifier = Modifier.fillMaxSize(), strokeWidth = 8.dp,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatDuration(remaining), fontSize = 52.sp, fontWeight = FontWeight.Light, fontFamily = FontFamily.Monospace)
            Text(
                if (state.status == TimerStatus.PAUSED) "일시정지됨" else "전체 ${formatDuration(state.totalMs)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Row(
        Modifier.padding(top = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(onClick = { TimerController.cancel(context) }, modifier = Modifier.size(64.dp)) {
            Icon(Icons.Default.Close, "취소")
        }
        FilledIconButton(
            onClick = {
                if (state.status == TimerStatus.RUNNING) TimerController.pause(context) else TimerController.resume(context)
            },
            modifier = Modifier.size(88.dp), shape = CircleShape,
        ) {
            Icon(
                if (state.status == TimerStatus.RUNNING) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (state.status == TimerStatus.RUNNING) "일시정지" else "계속", Modifier.size(40.dp),
            )
        }
        OutlinedButton(onClick = { TimerController.addTime(context, 60_000) }, modifier = Modifier.height(64.dp)) {
            Text("+1분")
        }
    }
    Spacer(Modifier.height(8.dp))
}
