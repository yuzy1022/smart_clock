package com.example.smartclock.ui

/**
 * 두 자리 시간 칸 편집 규칙 (안드로이드 의존성 없음 → 단위 테스트 가능).
 *
 * - 지우기는 커서 앞 한 글자만 지운다 (52 → 뒤 2만 지우고 1 → 51).
 * - 이미 두 자리인데 더 치면: 커서 뒤 글자를 덮어쓰고(겹쳐 쓰기),
 *   커서가 맨 끝이면 앞 글자를 밀어낸다 (00 에서 1, 5 → 01 → 15).
 */
object TwoDigitEdit {
    data class Result(val text: String, val cursor: Int)

    /**
     * @param newText 입력기가 바꾼 뒤의 글자
     * @param cursor  바꾼 뒤 커서 위치
     * @param insertedLen 새로 들어온 글자 수 (지우기면 0)
     * @param max 최대값. 밀어내기/겹쳐 쓰기 결과가 이를 넘으면 새로 친 숫자만 남긴다
     *            (12시간제 07 에서 1 → 71 이 아니라 1 → 다음에 1 치면 11)
     */
    fun apply(newText: String, cursor: Int, insertedLen: Int = 0, max: Int = 99): Result {
        // 숫자가 아닌 글자는 빼고, 그만큼 커서도 당긴다
        var c = cursor.coerceIn(0, newText.length)
        val sb = StringBuilder()
        newText.forEachIndexed { i, ch ->
            if (ch.isDigit()) sb.append(ch) else if (i < cursor) c--
        }
        var t = sb.toString()
        c = c.coerceIn(0, t.length)
        if (t.length > 2) {
            val extra = t.length - 2
            val removeAfter = minOf(extra, t.length - c)
            t = t.removeRange(c, c + removeAfter) // 겹쳐 쓰기
            val removeFront = extra - removeAfter
            if (removeFront > 0) {               // 맨 끝에서 치면 앞을 밀어내기
                t = t.drop(removeFront)
                c -= removeFront
            }
        }
        val n = t.toIntOrNull() ?: 0
        if (n > max && insertedLen > 0) {
            val end = cursor.coerceIn(0, newText.length)
            val ins = newText.substring((end - insertedLen).coerceAtLeast(0), end).filter(Char::isDigit).takeLast(2)
            if (ins.isNotEmpty() && ins.toInt() <= max) return Result(ins, ins.length)
            val m = "%02d".format(max)
            return Result(m, m.length)
        }
        return Result(t, c.coerceIn(0, t.length))
    }
}
