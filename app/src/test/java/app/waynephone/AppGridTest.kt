package app.waynephone

import org.junit.Assert.assertEquals
import org.junit.Test

class AppGridTest {
    @Test fun everySizeIsOffered() = assertEquals(listOf("2x4", "2x5", "2x6", "3x5", "3x6"), AppGrid.entries.map { it.label })

    @Test fun aPickIsRemembered() = AppGrid.entries.forEach { assertEquals(it, AppGrid.from(it.name)) }

    @Test fun nothingPickedOrDamagedIsTheOriginal() {
        assertEquals(AppGrid.TWO_BY_FOUR, AppGrid.from(null))
        assertEquals(AppGrid.TWO_BY_FOUR, AppGrid.from("junk"))
    }
}
