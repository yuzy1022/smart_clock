package com.example.smartclock.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** "숫자로 입력" ↔ "다이얼로 선택" 전환 버튼 */
@Composable
fun InputModeToggle(typing: Boolean, dialIcon: ImageVector, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onToggle, modifier = modifier) {
        Icon(if (typing) dialIcon else Icons.Default.Keyboard, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (typing) "다이얼로 선택" else "숫자로 입력")
    }
}

/**
 * 두 자리 숫자 입력 칸. 포커스를 받으면 새로 치는 숫자로 바로 덮어쓰고,
 * 두 자리를 다 치면 다음 칸으로 넘어간다. max 를 넘으면 max 로 맞춘다.
 */
@Composable
fun TwoDigitField(
    value: Int,
    max: Int,
    onValue: (Int) -> Unit,
    width: Dp,
    focusRequester: FocusRequester,
    next: FocusRequester?,
) {
    val focusManager = LocalFocusManager.current
    var tfv by remember { mutableStateOf(TextFieldValue("%02d".format(value))) }
    var focused by remember { mutableStateOf(false) }
    // 이번에 칸을 누른 뒤 새로 친 숫자 개수 (두 개 치면 다음 칸으로)
    var typed by remember { mutableIntStateOf(0) }
    // 프리셋 등 바깥에서 값이 바뀐 경우 맞추기
    LaunchedEffect(value) {
        if ((tfv.text.toIntOrNull() ?: 0) != value) tfv = TextFieldValue("%02d".format(value))
    }
    OutlinedTextField(
        value = tfv,
        onValueChange = { nv ->
            if (nv.text == tfv.text) { tfv = nv; return@OutlinedTextField } // 커서 이동만
            val old = tfv
            val insertedLen = nv.text.length - old.text.length + old.selection.length
            if (insertedLen > 0) typed += insertedLen
            val r = TwoDigitEdit.apply(nv.text, nv.selection.end, insertedLen.coerceAtLeast(0), max)
            tfv = TextFieldValue(r.text, TextRange(r.cursor))
            onValue((r.text.toIntOrNull() ?: 0).coerceAtMost(max))
            // 한 자리였던 칸을 두 자리로 채웠거나, 두 자리를 새로 쳤으면 다음 칸으로
            val filled = r.text.length == 2 && insertedLen > 0 &&
                (old.text.length - old.selection.length < 2 || typed >= 2)
            if (filled) {
                if (next != null) next.requestFocus() else focusManager.clearFocus()
            }
        },
        modifier = Modifier.width(width)
            .focusRequester(focusRequester)
            .onFocusChanged {
                if (it.isFocused && !focused) {
                    // 다음 칸으로 넘어올 때는 전체 선택(바로 덮어쓰기). 손으로 누르면 누른 자리에 커서.
                    tfv = TextFieldValue("%02d".format(value), TextRange(0, 2))
                    typed = 0
                } else if (!it.isFocused && focused) {
                    tfv = TextFieldValue("%02d".format(value))
                }
                focused = it.isFocused
            },
        textStyle = TextStyle(fontSize = 36.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.NumberPassword,
            imeAction = if (next != null) ImeAction.Next else ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onNext = { next?.requestFocus() },
            onDone = { focusManager.clearFocus() },
        ),
    )
}

/**
 * 알람 시간 직접 입력 (시·분 두 칸 + 12시간제면 오전/오후).
 * 머티리얼 기본 TimeInput 은 24시간제에서 입력한 숫자가 화면에 안 보이는 문제가 있어 직접 만든다.
 */
@Composable
fun AlarmTimeInput(hour: Int, minute: Int, is24Hour: Boolean, onChange: (hour: Int, minute: Int) -> Unit) {
    val focusManager = LocalFocusManager.current
    val hourFocus = remember { FocusRequester() }
    val minuteFocus = remember { FocusRequester() }
    var pm by remember { mutableStateOf(hour >= 12) }
    // 칸에 보이는 시 (12시간제면 1~12, 0 은 입력 중 임시값)
    var shownHour by remember { mutableStateOf(if (is24Hour) hour else (hour % 12).let { if (it == 0) 12 else it }) }
    var shownMinute by remember { mutableStateOf(minute) }

    fun commit() {
        val h = if (is24Hour) shownHour else (shownHour % 12) + (if (pm) 12 else 0)
        onChange(h, shownMinute)
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TwoDigitField(shownHour, if (is24Hour) 23 else 12, { shownHour = it; commit() }, 96.dp, hourFocus, minuteFocus)
            Text("시", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(":", Modifier.padding(horizontal = 8.dp).padding(bottom = 18.dp), fontSize = 36.sp, fontFamily = FontFamily.Monospace)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TwoDigitField(shownMinute, 59, { shownMinute = it; commit() }, 96.dp, minuteFocus, null)
            Text("분", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!is24Hour) {
            Column(Modifier.padding(start = 12.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected = !pm, onClick = { focusManager.clearFocus(); pm = false; commit() }, label = { Text("오전") })
                FilterChip(selected = pm, onClick = { focusManager.clearFocus(); pm = true; commit() }, label = { Text("오후") })
            }
        }
    }
}

/** 입력 칸 밖(빈 곳)을 누르면 키보드를 닫고 입력을 확정한다 */
fun Modifier.clearFocusOnTapOutside(focusManager: androidx.compose.ui.focus.FocusManager): Modifier =
    pointerInput(Unit) { detectTapGestures(onTap = { focusManager.clearFocus() }) }
