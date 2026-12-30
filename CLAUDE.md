# WayneUI

A simple Android home screen for Wayne, an elderly relative who struggles with tech. Samsung Galaxy
A54, latest One UI, font size and display zoom maxed, Easy mode off. He mostly uses WhatsApp,
calls and texts. The #1 job: he must not miss texts or calls.

## Design rules
- Taps only: no long-press, double-tap or swipe gestures for Wayne. Every tap buzzes and shows a press.
  (Family only: tapping the date 5 times opens Home Screen Configuration.)
- Big: text at least ~20 sp at the 400 dp design width; tiles and rows at least ~72 dp tall.
- Wayne-facing screens are laid out at a 400 dp design width and scaled to the real screen,
  with fontScale fixed at 1 (his system font is maxed). See `DESIGN_WIDTH_DP` in MainActivity.
- Always a way home: the navbar Back and Home buttons return to home (no on-screen "Back to home" buttons).
- Everything Wayne's family might change (tiles, folders, which apps count as "new") is set on
  the phone in Home Screen Configuration (SetupScreen), never hard-coded, since the app is installed as an APK.
- Not wanted: spoken labels, SOS/safety features. (Missed calls do get a Call back button: Adam, 2026-11-28.)

## Where things live
- `Tiles.kt` tile model + JSON (a folder can hold folders: use `allPackages()` for anything about which apps he has), `Prefs.kt` on-phone settings, `Defaults.kt` first-run tiles.
- `data/UnreadListener.kt` turns message and missed-call notifications into home-screen items.
- `data/HomePhoto.kt` the family's background photo behind home (own copy in app files, darkened in HomeScreen's `photoGround`).
- `data/PhoneHelp.kt` phone state + fixes for the Quick Settings page (`ui/HelpScreen.kt`).
- `data/Vpn.kt` the VPN row on Quick Settings: a real switch for Tailscale only, opens any other VPN app.
- `data/WayneAlarms.kt` WayneUI's own alarms (6 slots; one can repeat every X hours through the day) and timer: scheduling, restart handling, home warnings; `data/RingService.kt` + `RingActivity.kt` ring them with a full-screen Stop page over the lock screen (replaces Samsung Clock's swipe screen; medication alarms, so reliability first).
- `data/Updater.kt` installs updates family sends (the `wayne` release in the private AdamsStuff/WayneUI-releases repo, filled by Build APK's "Send to Wayne's phone") while the phone is unused; runs in its own `:update` process.
- `data/ActivityLog.kt` the activity log family shares from Home Screen Configuration (Share log): two weeks, on the phone only. Never log a name, number, message text or alarm name, and never let it throw or block (alarms and messages come first).
- `data/Calls.kt` favorites, recent calls, contacts and calling for the Phone page (`ui/PhoneScreen.kt`: Favorites/Recent/Keypad/Contacts tabs, no scrolling, and the "Call …?" confirm).
- `AppSearch.kt` name matching for All Apps' Search (`ui/FindAppScreen.kt`).
- `ui/`: HomeScreen, PhoneScreen, FolderScreen (+ AllNewScreen), HelpScreen, SetupScreen (Home Screen Configuration), Palette.

## Commands
- Unit tests: `./gradlew :app:testDebugUnitTest`
- APK: GitHub Actions builds one on every push to `main` (see README).

## CI (Dec 2026)
- Repo lives at github.com/AdamsStuff/WayneUI (old atj013 links redirect); use AdamsStuff URLs.
- `runs-on` picks the runner by visibility: `ubuntu-latest` while WayneUI is public (fork PRs must never
  run on the self-hosted runner), `[self-hosted, thebrain]` once it's private. Keep that expression in new jobs.
- APKs are published to the private AdamsStuff/WayneUI-releases repo (secret `RELEASES_TOKEN`, can write). Phones
  update from it with the read-only `UPDATE_KEY` built into the app. Never put `RELEASES_TOKEN` in the app.
- Container images, if any, go to ghcr.io/adamsstuff/<name>.
- Keep Actions usage minimal: no scheduled or extra workflows without asking Adam.

## Rules
- Commit to `main`. No leftover branches or PRs.
- Never commit the release keystore or its passwords.
