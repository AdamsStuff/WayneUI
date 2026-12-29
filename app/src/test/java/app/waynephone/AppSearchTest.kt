package app.waynephone

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSearchTest {
    private val apps = listOf(
        Findable("calendar", listOf("Calendar")),
        Findable("maps", listOf("Google Maps")),
        Findable("sms", listOf("Messages", "Text messages")),
        Findable("messenger", listOf("Messenger")),
        Findable("cafe", listOf("My Café")),
        Findable("whatsapp", listOf("WhatsApp")),
        Findable("tmobile", listOf("T-Mobile")),
    )

    private fun find(typed: String) = AppSearch.find(apps, typed)

    @Test fun nothingTypedFindsNothing() {
        assertEquals(emptyList<String>(), find(""))
        assertEquals(emptyList<String>(), find("  "))
        assertEquals(emptyList<String>(), find("-"))
    }

    @Test fun startOfTheNameComesFirst() {
        assertEquals(listOf("sms", "messenger", "cafe", "maps", "tmobile"), find("m"))
        assertEquals(listOf("calendar", "cafe"), find("ca"))
    }

    @Test fun eitherNameFindsIt() {
        assertEquals(listOf("sms"), find("text"))
        assertEquals(listOf("sms", "messenger"), find("Mess"))
    }

    @Test fun capitalsAccentsSpacesAndHyphensDontMatter() {
        assertEquals(listOf("whatsapp"), find("whats app "))
        assertEquals(listOf("whatsapp"), find("WHATSAPP"))
        assertEquals(listOf("cafe"), find("cafe"))
        assertEquals(listOf("tmobile"), find("tmobile"))
        assertEquals(listOf("tmobile"), find("t mobile"))
    }

    @Test fun noMatch() = assertEquals(emptyList<String>(), find("xyz"))
}
