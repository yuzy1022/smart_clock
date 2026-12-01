package com.example.smartclock

import com.example.smartclock.ui.TwoDigitEdit
import org.junit.Assert.assertEquals
import org.junit.Test

class TwoDigitEditTest {
    private fun edit(text: String, cursor: Int) = TwoDigitEdit.apply(text, cursor).text

    @Test fun backspaceRemovesOnlyOneDigit() {
        // 52 에서 2만 지우고 1 → 51
        assertEquals("5", edit("5", 1))
        assertEquals("51", edit("51", 2))
        // 40 에서 4만 지우고 3 → 30
        assertEquals("0", edit("0", 0))
        assertEquals("30", edit("30", 1))
    }

    @Test fun typingIntoFullFieldShiftsOrOverwrites() {
        // 커서가 끝: 00 → 1 → 01 → 5 → 15 (밀어내기)
        assertEquals("01", edit("001", 3))
        assertEquals("15", edit("015", 3))
        // 커서가 맨 앞: 00 → 1 → 10 → 5 → 15 (겹쳐 쓰기)
        assertEquals("10", edit("100", 1))
        assertEquals("15", edit("150", 2))
        // 커서가 가운데: 00 → 1 → 01 → 5 → 15
        assertEquals("01", edit("010", 2))
        assertEquals("15", edit("015", 3))
    }

    @Test fun nonDigitsAreDropped() {
        assertEquals("12", edit("1a2", 3))
    }

    @Test fun overMaxKeepsOnlyNewDigit() {
        // 12시간제(최대 12): 07 끝에서 1 → 71 은 넘치므로 1 → 이어서 1 → 11
        assertEquals("1", TwoDigitEdit.apply("071", 3, 1, 12).text)
        assertEquals("11", TwoDigitEdit.apply("11", 2, 1, 12).text)
        // 24시간제(최대 23): 00 에서 15 → 01 → 15
        assertEquals("01", TwoDigitEdit.apply("001", 3, 1, 23).text)
        assertEquals("15", TwoDigitEdit.apply("015", 3, 1, 23).text)
        // 2 다음 9 → 29 는 넘치므로 9 만 남김, 한꺼번에 99 가 들어오면 최대값
        assertEquals("9", TwoDigitEdit.apply("29", 2, 1, 23).text)
        assertEquals("23", TwoDigitEdit.apply("99", 2, 2, 23).text)
    }
}
