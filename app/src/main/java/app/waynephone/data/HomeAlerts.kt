package app.waynephone.data

/** The page (or prompt) a home alert opens. */
enum class AlertOpens { CLOCK, NEED, SETTINGS }

data class HomeAlert(val text: String, val opens: AlertOpens)

/**
 * Home's alert lines, most serious first; only the first shows in full, and a tap opens that one.
 * A missed alarm may be a missed tablet, so it comes ahead of everything.
 */
fun homeAlerts(missed: List<String>, needs: List<Need>, alarmsMayNotRing: Boolean, phone: List<String>): List<HomeAlert> =
    missed.map { HomeAlert("Missed: $it", AlertOpens.CLOCK) } +
        needs.map { HomeAlert(it.alert, AlertOpens.NEED) } +
        (if (alarmsMayNotRing) listOf(HomeAlert("Alarms may not ring", AlertOpens.CLOCK)) else emptyList()) +
        phone.map { HomeAlert(it, AlertOpens.SETTINGS) }
