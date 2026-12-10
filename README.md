# phone-UI

A quiet, black-and-white Android launcher. It replaces the home screen with what you actually need: the time, a handful of apps, your calendar and a few gentle daily logs. There are no icons, no widgets grid and no feeds. Everything is thin type on black, moves smoothly, and stays on the phone.

<p align="center">
  <img src="docs/screenshots/home.png" width="190" alt="Home screen" />
  <img src="docs/screenshots/apps.png" width="190" alt="App list with letter strip" />
  <img src="docs/screenshots/calendar.png" width="190" alt="Calendar" />
  <img src="docs/screenshots/night.png" width="190" alt="Night mode" />
</p>
<p align="center">
  <img src="docs/screenshots/settings.png" width="190" alt="Settings" />
  <img src="docs/screenshots/dashboard.png" width="190" alt="Your days dashboard" />
</p>

## Features

**Home**
- A large thin clock inside a **battery ring**. You can switch it to a thin **battery line** or turn it off. Both styles animate while charging.
- The date, then an optional line under it showing the **next alarm** or the **next calendar event**. Tapping it opens the clock or the event.
- An info line with the **weather** (Open-Meteo, no key), **Bluetooth battery** levels and today's **screen-off time**.
- Up to **7 favorite apps** as plain names. You can align them left, center or right, reorder them by dragging, and scroll them if they don't fit.
- **Gestures:** swipe up opens an app you choose (the browser by default), swipe down opens notifications, and a long-press opens the settings.

**App list** (swipe left)
- An alphabetical list with instant search; press Enter to launch the first match.
- A **letter strip** you can slide your finger along. The letter under your finger is magnified, and the strip hides while the keyboard is open.

**Calendar** (swipe right)
- A month grid (swipe up or down to change month) with event dots.
- The day's agenda, with soft, elastic scrolling.
- Reads the phone's calendar provider, so it shows events from any calendar app.

**Daily logs**
- **Screen off** and **face down** time: put the phone face down and it is timed.
- **Unlocks** and the number of times the screen was turned on.
- An evening **mood question**, from 18:00 and optional. You pick one of 5 levels and can add a word or a sentence.
- **Your days:** a sober dashboard of all of the above, by week or by month. To open it, tap the screen-off time on home, or use *Settings → Daily → Your days*.

**Look & comfort**
- Text size and clock size sliders.
- Text color: white, warm white or dim grey.
- **Focus**: type "focus" in the app search for a quiet session (timed or open-ended).
- **Night mode** on a schedule, in one of nine colors at the brightness you choose; home shows fewer apps. Turning it off mid-night only skips that night. **Deep night** goes further: no animations, a hold before apps open, and at level 3 only calls and messages, Do Not Disturb, and a thought parked for the morning.
- **Low power mode:** off, with battery saver, or always. It stops continuous animations, and home pauses its animations after a few seconds without touch.

Nothing is sent anywhere. The only network requests are the weather lookups.

## Stack

| | |
|---|---|
| Language | Kotlin 2.4 |
| UI | Jetpack Compose (BOM 2026.05), Material 3, custom Canvas drawing |
| Build | Gradle (Kotlin DSL), Android Gradle Plugin 9.5, version catalog |
| Android | minSdk 26 (Android 8.0), target/compile SDK 36 |
| Release | R8 minification and optimization; baseline profiles via `profileinstaller` |
| Storage | `SharedPreferences` (settings, favorites, logs), JSON for mood entries and backups |
| Data sources | `LauncherApps`, `CalendarContract`, `AlarmManager`, `BatteryManager`, `PowerManager`, accelerometer and significant-motion sensors, [Open-Meteo](https://open-meteo.com) |

There are no other third-party libraries.

## Project structure

```
app/src/main/java/com/mnlrc/phoneui/
├── MainActivity.kt          Launcher activity: app list, favorites, intents (clock, calendar, browser…)
├── PhoneUiApp.kt            Application: loads settings, starts the screen/face-down tracker
├── LockService.kt           (disabled) accessibility service for lock and notification gestures
├── data/
│   ├── AppRepository.kt     Installed apps through LauncherApps, with change updates
│   ├── CalendarRepository.kt Events and instances from CalendarContract
│   ├── FaceDown.kt          Screen-off, screen-on, unlock and face-down logging, per day
│   ├── Mood.kt              Daily question and mood journal
│   ├── UiSettings.kt        All display settings, night mode, low power mode
│   ├── Prefs.kt             Favorites and misc preferences
│   ├── Backup.kt            Export and import of the home setup
│   ├── Weather.kt           Open-Meteo lookup and cache
│   └── BluetoothBattery.kt  Battery of connected Bluetooth devices
└── ui/
    ├── LauncherPager.kt     Calendar ← Home → App list pager
    ├── HomeScreen.kt        Clock, info line, favorites, gestures, settings rows
    ├── BatteryRing.kt       Battery ring and battery line (shared animation state)
    ├── UnderClock.kt        Next alarm or next event line
    ├── FavoritesColumn.kt   Home apps: press, drag to reorder, remove
    ├── AppListScreen.kt     Searchable app list
    ├── LetterScrubber.kt    Letter strip with magnifying lens
    ├── CustomCalendarScreen.kt Month grid, agenda, "your day"
    ├── SettingsSheet.kt     Full-screen sheet (shared), settings pages per section, sliders, choices
    ├── Dashboard.kt         "Your days" dashboard
    ├── AppPicker.kt         App chooser (swipe-up app)
    ├── DailyThings.kt       Mood card, journal, screen-off dialog
    └── Glyphs.kt            Hand-drawn icons: weather, mood, face down…
```

## Installation

### Build from source

Requirements: JDK 17+ (the JDK bundled with Android Studio works) and the Android SDK (platform 36).

```bash
git clone git@github.com:mnlrc/custom-phoneUI.git
```

```bash
cd custom-phoneUI
```

```bash
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. It is signed with the debug key, which is fine for personal use. Set up your own signing config before publishing it.

To install it on a phone connected over USB with debugging enabled:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

### Sideload on the phone

1. Copy or download `app-release.apk` to the phone and open it.
2. Allow installs from that source when Android asks. Play Protect may warn about an unknown app; choose to install anyway.
3. Press the home button and choose **phone-UI** as the default home app. You can also set it later in *Settings → Apps → Default apps → Home app*.

### First steps

- Swipe left to reach the app list, then long-press an app to add it to home.
- Long-press empty space on home to open the settings.
- Allow calendar access, and location if you want the weather (or set a city in the weather setting), when prompted.

## License

MIT, see [LICENSE](LICENSE).
