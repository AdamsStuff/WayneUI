package app.waynephone

import app.waynephone.ui.TapGuard
import org.junit.Assert.assertEquals
import org.junit.Test

class TapGuardTest {
    @Test fun aHoldStartsFromNow() {
        assertEquals(1_500L, TapGuard.later(until = 0L, now = 1_000L, ms = 500L))
        assertEquals(1_500L, TapGuard.later(until = 900L, now = 1_000L, ms = 500L))
    }

    @Test fun aShortHoldNeverCutsALongerOneShort() {
        assertEquals(2_000L, TapGuard.later(until = 2_000L, now = 1_100L, ms = 500L))
        assertEquals(2_100L, TapGuard.later(until = 2_000L, now = 1_100L, ms = 1_000L))
    }
}
