# WayneUI

A simple Android home screen for Wayne (Samsung Galaxy A54). Big text, taps only, and new
messages and missed calls shown front and center so they don't get lost in the notification drawer.

- **Home:** large clock and date, with the temperature and a one-word forecast beside the clock; a yellow "new" card with the three newest people who messaged or
  called (and "See all" when there are more); the next calendar event; and big tiles.
- **Tiles** open one app or a folder of apps. It starts with Settings, Apps
  (All Apps, plus whatever you add), Phone and Messaging
  (WhatsApp, Text messages, Messenger: the ones installed). The small pencil button in any folder adds, moves and removes apps, and makes folders inside it; change them in Home Screen Configuration.
- **Phone page** (the Phone tile): Favorites (up to 6 people), Recent, Keypad and Contacts, as tabs
  at the bottom. Every call asks "Call Linda?" first.
- **Alarm bar:** always under the clock. "Alarms on" with when the next one rings, or a yellow "Alarms off". Tapping it turns all
  his alarms off, or back on (the ones that were on before), and asks first; a small **Edit Alarms** at the top of "Turn alarms off?" opens the alarms page instead. While an alarm rings, the way to its Stop button takes its place.
- **Nothing new:** the calendar shows the next 3 events.
- **Tap the time** (or **Alarms**, first in All Apps; it can also be added to a folder like any app) for WayneUI's own Alarms and Timer page (up to six alarms, each with any name you type, once a day or every few hours: "Every 4 hours, 8 AM to 8 PM" counts as one and switches on and off as one); a ringing alarm shows a big Stop button over the lock screen.
- **All Apps size:** 2x4 (as it starts), 2x5, 2x6, 3x5 or 3x6 apps on a page, picked under **All Apps size** in Home Screen Configuration.
- **Search** (in All Apps): type part of an app's name and tap it.
- **Quick Settings:** Wi-Fi, internet, ringer, Do Not Disturb and airplane mode in plain words.
  Yellow rows are problems; tapping fixes them, or opens Android's own switch where apps aren't
  allowed to (Wi-Fi, data, airplane mode). Also Restart (opens the power menu when the Quick Settings helper is on, otherwise shows the button steps) and Settings.
  The ringer goes Ring, Vibrate, Silent, then Ring again; without Do not disturb control allowed, it skips Silent.
  With a VPN app on the phone, a VPN row shows if it's on: a tap switches Tailscale on or off, or opens any other VPN app
  (choose it under **VPN** in Home Screen Configuration).
  Do Not Disturb shows as a yellow row when it's on. Wayne opens it from the Settings tile.
- **Settings tag:** when Do Not Disturb, the ringer or volume, Wi-Fi, data or airplane mode will make
  him miss calls or messages, the Settings tile gets a yellow tag that names it ("Ringer is off"), or
  counts them ("2 to check"). Quick Settings marks each one. With no Settings tile, it's a home alert instead.
- **Home alerts:** a line under the clock when WayneUI lost notification access or another permission
  (tapping asks for it again), WhatsApp's or another message app's own notifications are off, or there's
  an alarm problem. A missed alarm
  comes first, and stays until he taps OK on the alarms page. Family picks which in
  Home Screen Configuration.
- **Voicemail** shows with new messages and missed calls.
- **Settings (Home Screen Configuration):** tap the date 5 times quickly. A short menu; each row opens its own page. Change what tiles open, add
  folders, pick which apps count as "new", set the weather, put a photo behind home (**Background photo**). "Switch to Samsung's home
  screen" there opens Android's Home app choice if WayneUI ever misbehaves.

Kotlin + Jetpack Compose, minSdk 31. Built from the plumbing of
[HomeLauncher](https://github.com/AdamsStuff/HomeLauncher).

## Getting the APK

GitHub Actions builds a release APK on every push to `main`. The newest one is always at
https://github.com/AdamsStuff/WayneUI-releases/releases/latest/download/WayneUI.apk (it's also attached to each
run under **Actions → Build APK** as **WayneUI-apk**). Push a tag such as `v1` to also publish it as
a GitHub Release here.

[WayneUI-releases](https://github.com/AdamsStuff/WayneUI-releases) is a private repo with only the APKs, so downloading one
takes a GitHub sign-in with access to it. Two fine-grained tokens, both for that repo only, are repo secrets here:

- `RELEASES_TOKEN` (**Contents: Read and write**): builds publish with it. When it expires, main builds fail at
  **Publish latest** and sending fails, until it's replaced.
- `UPDATE_KEY` (**Contents: Read-only**): built into the app, so phones can update. Someone who takes an APK apart could
  download the APKs with it, nothing else. **Before it expires**, save a new one, run **Build APK**, and send that build.
  A phone still on an expired key can't update itself: install a newer APK on it by hand.

Every APK must be signed with the same key or Android won't install it over the existing copy.
The key goes in repo secrets (**Settings → Secrets and variables → Actions**):

| Secret | Value |
| --- | --- |
| `WAYNE_KEYSTORE_BASE64` | `base64 -w0 wayne-release.jks` |
| `WAYNE_KEYSTORE_PASSWORD` | the keystore password |
| `WAYNE_KEY_ALIAS` | `wayne` |
| `WAYNE_KEY_PASSWORD` | the key password |

Keep a copy of the keystore somewhere safe. If it's lost, the next update means uninstalling,
which wipes Wayne's setup (save it first: Settings, **Save or load setup**).

## Sending an update

WayneUI can update itself, so Wayne never has to download anything. A normal build doesn't reach him; one has to be sent:

1. Merge the fix to `main` and wait for **Build APK** to finish. Try that build on another phone first.
2. **Actions → Build APK → Run workflow**, tick **Send to Wayne's phone**, and run it on `main`. This copies the
   newest APK to the `wayne` release in WayneUI-releases; it doesn't build a new one.

His phone looks there about once an hour. It installs the update while the screen is off, never during a call or within
15 minutes of an alarm or timer, and comes back with its setup, alarms and permissions. An update only goes
forward: to undo one, revert it on `main` and send the new build.

This needs **Updates → Install updates → Allow** in Home Screen Configuration, and Samsung's Auto Blocker left off
(**Settings → Security and privacy → Auto Blocker**). Phones without that permission never look for updates.
**Check now** on the same page updates straight away. WayneUI never shows Android's install question on its own; if
Android insists on one, the Updates page says so.

Google's [developer verification](https://developer.android.com/developer-verification/guides/faq) will block updates
from unregistered developers when it goes worldwide in 2027, so register `app.waynephone` and its signing key before then.

## The activity log

To find out why something was missed, tap the date 5 times, tap **Share log**, then **Share the log**, and send
yourself the file. It has two weeks of alarms (due, rang, stopped, missed), messages and calls (when each came up on home,
when it left and why), crashes, restarts, updates, and changes to permissions, ringer, Do Not Disturb, Wi-Fi, mobile data
and airplane mode. Names, numbers, message text and alarm names are left out ("WhatsApp, person 2"). Nothing is sent by
itself, and the **Keep a log** switch there stops it and deletes it. It only knows what WayneUI saw: a notification that
Android or WhatsApp never delivered isn't in it.

## Automated tests

- `./gradlew :app:testDebugUnitTest`: quick logic tests, run before every APK build.
- **UI tests** (GitHub Actions → **UI tests**, on every push to `main`): on an Android 14 emulator
  shaped like the A54 (1080x2340, three-button navbar), once at normal size and once with display
  zoom and font size maxed (that pass also checks WayneUI installs an update over itself with no prompt). Screen tests (`app/src/androidTest`) tap through home, Quick Settings,
  folders, the clock and timer, Home Screen Configuration, new messages and missed calls (including
  real notifications and Call back), and check that Back and Home always lead home. Then a monkey test
  sends 5,000 random taps, swipes and key presses and checks WayneUI never crashes and Home still
  brings it back. Results (logs, monkey output, a screenshot) are attached to each run. A run takes
  about 25 minutes and doesn't hold up the APK build.

## Setting up Wayne's phone

1. Copy the APK to the phone and open it. Allow "Install unknown apps" for the app you opened it from.
2. Open **WayneUI**. It asks for its permissions (allow them all), then opens Android's notification access page;
   if WayneUI can't be turned on there yet, see step 3. Then tap the date (under the clock) 5 times quickly, until it buzzes. This opens Home Screen Configuration.
3. There, under **Permissions**, for anything not already allowed:
   - **Make Home**, and pick WayneUI.
   - **New message alerts → Turn on**. Android 13+ blocks this for sideloaded apps at first. If it
     says "Restricted setting", open Android's **Settings → Apps → WayneUI**, then the **⋮** menu →
     **Allow restricted settings**, and try **Turn on** again.
   - **Calendar → Allow**.
   - **Phone page → Allow** (recent calls, and ringing straight after "Call …?").
   - **Do not disturb control → Allow** (lets Quick Settings turn Do Not Disturb off, and adds Silent to the ringer).
   - On the **Updates** page: **Install updates → Allow**, so fixes can be sent from afar (see "Sending an update").
     Leave Samsung's **Auto Blocker** off.
   - Optional: **Quick Settings helper → Turn on**, then Installed apps → WayneUI restart button.
     This lets Restart open the power menu (it may also need "Allow restricted settings").
     Without it, Restart shows the side-button steps instead.
4. Under **Weather**, type his town and tap **Find**, then pick it (Open-Meteo, no account needed). Optionally, **Choose app** under it so tapping the weather opens his weather app.
5. Under **Phone page**, tap **Add a person from Contacts** for each favorite.
   Check **Home tiles** and the Messaging folder, and tick the apps under **Message Notifications**.
6. Tap the time on home, add his alarms, and tap **Fix this** on every warning there (such as battery saving).
   In Samsung's battery settings, make sure WayneUI isn't in "Sleeping apps" or "Deep sleeping apps".
7. **Save or load setup → Save to a file**, to Google Drive. After a reset or on a new phone, **Load from a file** brings back
   the tiles, people to call, alarms, background photo and choices; permissions (step 3) are still by hand.

To go back to Samsung's home screen: **Settings → Apps → Choose default apps → Home app**.

## Development

- Unit tests: `./gradlew :app:testDebugUnitTest`
- Release build: `./gradlew :app:assembleRelease` (uses the key from `local.properties`
  `release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword` if set,
  otherwise the debug key)
