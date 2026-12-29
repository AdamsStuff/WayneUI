package app.waynephone

import app.waynephone.data.Vpn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VpnTest {
    @Test fun rowIsForTheOnlyVpnAppUntilFamilyChooses() {
        assertNull(Vpn.pick(null, emptyList()))
        assertEquals("nord", Vpn.pick(null, listOf("nord")))
        assertEquals(Vpn.TAILSCALE, Vpn.pick(null, listOf("nord", Vpn.TAILSCALE)))
        // Two that could each be it: ask family rather than guess.
        assertNull(Vpn.pick(null, listOf("nord", "proton")))
    }

    @Test fun familysChoiceWins() {
        assertEquals("nord", Vpn.pick("nord", listOf(Vpn.TAILSCALE)))
        assertNull(Vpn.pick("", listOf(Vpn.TAILSCALE)))
    }
}
