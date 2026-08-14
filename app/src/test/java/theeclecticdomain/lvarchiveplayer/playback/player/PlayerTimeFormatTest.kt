package theeclecticdomain.lvarchiveplayer.playback.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTimeFormatTest {
    @Test
    fun formatTimeReturnsPlaceholderForNegativeTime() {
        assertEquals("--:--", formatTime(-1L))
    }

    @Test
    fun formatTimeFormatsMinutesAndSeconds() {
        assertEquals("0:00", formatTime(0L))
        assertEquals("0:59", formatTime(59_999L))
        assertEquals("1:00", formatTime(60_000L))
        assertEquals("12:34", formatTime(754_000L))
    }

    @Test
    fun formatTimeFormatsHoursMinutesAndSeconds() {
        assertEquals("1:00:00", formatTime(3_600_000L))
        assertEquals("2:03:04", formatTime(7_384_000L))
    }
}
