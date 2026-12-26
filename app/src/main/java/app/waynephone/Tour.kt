package app.waynephone

/** The page a tour step is shown on: the real one, filled with example messages where it needs some. */
enum class TourPage { HOME_BUSY, HOME_QUIET, HOME_ALERT, CONFIRM_CALL, PHONE, CLOCK, ALARM_RINGING }

/** One stop on the guided tour. [spot] names what is lit up (see Modifier.tourSpot); null lights the whole page. */
data class TourStep(val page: TourPage, val spot: String?, val title: String, val text: String)

/** The guided tour's stops, in order. Steps about something this phone doesn't show are left out. */
object Tour {
    const val NAV_BAR = "navbar"

    fun tileSpot(t: Tile) = "tile-${t.id}"

    /**
     * [isMessages] says whether a package is one of the message apps; [label] names an app.
     * Keep each text to about 130 characters, so the card leaves room for what it describes.
     */
    fun steps(
        tiles: List<Tile>,
        showCalendar: Boolean,
        hasAlarms: Boolean,
        isMessages: (String) -> Boolean,
        label: (String) -> String,
    ): List<TourStep> = buildList {
        val phone = tiles.firstOrNull { it.kind == TileKind.PHONE }
        val messages = tiles.firstOrNull { it.kind != TileKind.PHONE && it.packages.any(isMessages) }
        val settings = tiles.firstOrNull { it.kind == TileKind.SETTINGS }

        add(TourStep(TourPage.HOME_QUIET, null, "Welcome", "This is a tour of your home screen. It takes about three minutes. Nothing here will call or message anyone."))
        add(TourStep(TourPage.HOME_BUSY, "new", "New messages and calls", "They appear here and stay until you open them. Tap one to read it and reply. (These two are examples.)"))
        add(TourStep(TourPage.HOME_BUSY, "call-back", "Calling back", "A missed call has a green phone button. Tap it to call that person back."))
        add(TourStep(TourPage.CONFIRM_CALL, "call-buttons", "It always asks first", "No call starts until you choose here. People on WhatsApp have both buttons. Cancel goes back."))
        if (phone != null) {
            add(TourStep(TourPage.HOME_QUIET, tileSpot(phone), "Making a call", "To call someone, tap ${phone.label}."))
            add(TourStep(TourPage.PHONE, "favorite", "Your favorites", "The people you call most are here. Tap a name to call."))
            add(TourStep(TourPage.PHONE, "phone-tabs", "Everyone else", "Recent lists your latest calls. Keypad is for dialing a number. Contacts has everyone you've saved."))
        }
        if (messages != null) {
            val apps = messages.packages.filter(isMessages).map(label).distinct()
            val text = if (messages.kind == TileKind.FOLDER) "To write to someone, tap ${messages.label}, then choose ${orList(apps)}."
            else "To write to someone, tap ${messages.label}."
            add(TourStep(TourPage.HOME_QUIET, tileSpot(messages), "Writing a message", text))
        }
        if (showCalendar) add(TourStep(TourPage.HOME_QUIET, "events", "Coming up", "Your next appointments and your next alarm are listed here. (These are examples.)"))
        add(TourStep(TourPage.HOME_QUIET, "clock", "Alarms and timer", "The time is a button. Tap it to set an alarm or a timer."))
        add(
            TourStep(
                TourPage.CLOCK, "alarms", "Setting an alarm",
                if (hasAlarms) "Tap an alarm to change it, then tap Save alarm. Nothing changes until you save."
                else "Tap Add alarm, choose the time, then tap Save alarm.",
            ),
        )
        add(TourStep(TourPage.ALARM_RINGING, "stop", "When an alarm rings", "Tap the big Stop button, even if the phone was locked. Snooze rings again in 10 minutes."))
        add(TourStep(TourPage.HOME_ALERT, "alert", "If something is off", "A line appears here if a setting could make you miss a call or message. Tap it to put it right."))
        if (settings != null) add(TourStep(TourPage.HOME_QUIET, tileSpot(settings), "Fixing the phone", "Wi-Fi, the ringer and Restart are under ${settings.label}. Anything yellow there needs attention."))
        add(TourStep(TourPage.HOME_QUIET, NAV_BAR, "Getting back here", "The Home button, in the middle at the very bottom, brings you back here from anywhere on the phone."))
        add(
            TourStep(
                TourPage.HOME_QUIET, null, "That's everything",
                if (settings != null) "To see this again, tap ${settings.label}, then Take the tour." else "You can come back to this tour any time.",
            ),
        )
    }

    /** "WhatsApp", "WhatsApp or Messenger", "WhatsApp, Text messages or Messenger". */
    internal fun orList(names: List<String>): String =
        if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString(", ") + " or " + names.last()
}
