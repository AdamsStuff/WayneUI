package app.waynephone.data

/** The page (or prompt) a home alert opens. */
enum class AlertOpens { CLOCK, NEED, SETTINGS }

data class HomeAlert(val text: String, val opens: AlertOpens)

/**
 * What needs attention on home, most serious first. Phone settings show as a tag on the Settings tile
 * ([settingsTag]); the rest is a line under the clock, where the first shows in full and a tap opens that one.
 * A missed alarm may be a missed tablet, so it comes ahead of everything.
 */
fun homeAlerts(missed: List<String>, needs: List<Need>, alarmsMayNotRing: Boolean, phone: List<String>): List<HomeAlert> =
    missed.map { HomeAlert("Missed: $it", AlertOpens.CLOCK) } +
        needs.map { HomeAlert(it.alert, AlertOpens.NEED) } +
        (if (alarmsMayNotRing) listOf(HomeAlert("Alarms may not ring", AlertOpens.CLOCK)) else emptyList()) +
        phone.map { HomeAlert(it, AlertOpens.SETTINGS) }

/**
 * The yellow tag on the Settings tile: the one setting that's off in a few words, or how many there are.
 * Quick Settings, which the tile opens, marks each one. Null when all is well.
 */
fun settingsTag(alerts: List<HomeAlert>): String? {
    val settings = alerts.filter { it.opens == AlertOpens.SETTINGS }
    return when (settings.size) {
        0 -> null
        1 -> tagWords(settings.first().text)
        else -> "${settings.size} to check"
    }
}

/** An alert line from [PhoneStatus.alerts] cut to the ~15 letters that fit across half the screen at 20 sp. */
internal fun tagWords(line: String): String = when (line) {
    "Airplane mode is on" -> "Airplane mode"
    "Do Not Disturb is on" -> "Do Not Disturb"
    "Ringer is on vibrate" -> "Vibrate only"
    "Ringer volume is all the way down" -> "Volume is off"
    "Ringer volume is low" -> "Volume is low"
    "Message sound is off" -> "Messages silent"
    "Message sound is low" -> "Messages quiet"
    "Mobile data is off" -> "Mobile data off"
    else -> line // "Ringer is off", "Wi-Fi is off"
}
