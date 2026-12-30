**English** | [Tiếng Việt](README.vi.md)

<img src="docs/icon.png" width="96" alt="Daybound app icon">

# Daybound: a countdown to the days that matter, for Android

Daybound counts down to the days you care about (birthdays, holidays, trips, exams) and reminds you of what has to be done before them. Every day opens with a scene of its own, and the Timeline widget shows where your upcoming days sit along one fine axis.

Runs on **Android 8.0 or later**. No ads, no subscription, no sign-up. Your data stays on your phone; the automatic backup (which you can turn off) goes straight to your own Google account. The APK is about 2.0 MB.

| Night | Day | A day's page | Tasks |
| :---: | :---: | :---: | :---: |
| ![Home screen, Night](docs/screenshots/en/trang-chu-dem.jpg) | ![Home screen, Day](docs/screenshots/en/trang-chu-ngay.jpg) | ![A day's page](docs/screenshots/en/sua-su-kien.jpg) | ![Tasks page](docs/screenshots/en/viec.jpg) |

![Timeline widgets (Night, Day, Rain, Liquid glass), Legacy and To-do list widgets](docs/screenshots/en/widget.jpg)

Screenshots come from an emulator with sample data.

## Download and install

1. Open the [latest release](../../releases/latest) on your phone.
2. Under **Assets**, tap the `.apk` file. The "Source code" entries are source archives, not installers.
3. Open the downloaded file. If Android asks, allow installing apps from this source.
4. A new version installs over the old one and keeps your events and widgets. Don't uninstall first: that deletes your data.

## How to use it

Four tabs sit at the bottom: **Events**, **Tasks**, **Widget** and **Settings**. The **+** button next to them adds whatever the open page is about.

### 1. Add an event

| The + button | Type one sentence | A day's page |
| :---: | :---: | :---: |
| ![Menu of the plus button](docs/screenshots/en/nut-them.jpg) | ![Type one sentence](docs/screenshots/en/go-mot-cau.jpg) | ![A day's page](docs/screenshots/en/sua-su-kien.jpg) |

- **Type one sentence:** "meeting tomorrow 9am", "flight to Hanoi 28/12 6pm". Daybound finds the name, the date and the time. Dates are written day first.
- **From notes:** paste a list from Google Keep, Docs or Samsung Notes. Every line becomes a task with its own deadline.
- **Import from calendar**, **From a file or QR image:** bring in events you already have.
- **Add event:** the month calendar sits right on the page with a scene matching the occasion; tap **Add details** for repeats, lunar dates and early reminders.

On the home screen, tap an event to open its own page; hold it to share, write tasks or archive it. Swipe left for quick buttons.

### 2. Tasks

| The Tasks page | Writing a task |
| :---: | :---: |
| ![Tasks sorted by deadline](docs/screenshots/en/viec.jpg) | ![The app reads the date and the time](docs/screenshots/en/viec-go.jpg) |

Open **Tasks**, tap **+** and type. A task needs no event.

| You type | Daybound reads |
| --- | --- |
| call the client 19:00 | today at 19:00, or tomorrow if that has passed |
| send the report tomorrow 8:30 | tomorrow, 08:30 |
| book tickets 26/12 8am | 26 December, 08:00 |
| tidy the desk | today, no time |

- The two buttons above the text show the date and time it understood. Tap them to pick by hand.
- The **Note** line is optional. Press Enter to make the task and start the next one.
- Your phone reminds you at that time. The notification has a **Done** button.
- Tap to tick a task off. **Swipe it left** for Delete, Set time and Options. Hold it to edit it, add a note, or change its date and time.
- For things to prepare before a particular day, tap **Tasks for an event**.
- For reminders on the exact minute, allow exact alarms when the list offers it. The system's alarm icon shows in the status bar for the last 90 minutes.

### 3. Widgets

<img src="docs/screenshots/en/trang-widget.jpg" alt="Widget page" width="280">

1. **Widget** tab → **Add to home screen**, or long-press your home screen → **Widgets** → **Daybound**.
2. Sizes from 2×1 to 5×5 (Timeline widgets in Night, Day and Rain), Legacy widgets, plus a **To-do list** widget you can tick right on the home screen.
3. Tap a widget on the **Widget** tab to change its background, layout and events; distant dates automatically switch to weeks, months or years.
4. **Liquid glass:** one switch in **Settings** for both the app and widgets (or tune per widget). Text and numbers stay sharp.

### 4. Settings and everything else

| Settings | Explore | A moving stamp to share |
| :---: | :---: | :---: |
| ![Settings](docs/screenshots/en/cai-dat.jpg) | ![Explore](docs/screenshots/en/kham-pha.jpg) | <img src="docs/screenshots/en/tem.gif" alt="Animated countdown stamp" width="260"> |

**Settings → Explore** lists what the app can do; tap a line to go there. Worth a try:

- **Weather:** the forecast for the day of the event, from Open-Meteo, twice a day (off by default).
- **Morning summary:** events, tasks and weather of the day in one silent notification.
- **Workdays only:** leaves out weekends and Vietnamese public holidays.
- **Round numbers:** tells you when it has been 100 days or a year.
- **Study plan:** spreads the chapters over the days before an exam and tells you when you fall behind.
- **Annual leave:** how many days are left, with a reminder before they expire.
- **Share:** stamp picture, animated GIF, Story, QR code.
- **Calendar sync:** both ways with the calendar on your phone.
- **Data:** one file with all events, tasks and photos. Save one before you change phones.

The app speaks English and Vietnamese. A new install follows the language of your phone; change it in **Settings → General → Language**.

## How days are counted

- All-day events count calendar days in the time zone of your phone. From 07/12 to 10/12 is 3 days.
- Monthly repeats keep the original day: 31/01 → 28/02 → 31/03. A 29/02 event falls on the last day of February in other years.
- Widgets update without opening the app.

## Permissions

The app asks only when you use a feature that needs it. If you say no, everything else still works.

| Permission | What for |
| --- | --- |
| Notifications | Reminders for events and tasks |
| Exact alarms | Reminders on the exact minute. Without it they may come a few minutes late |
| Calendar | Importing events and two-way sync |
| Approximate location | Weather. You can pick a city instead |
| Network | Weather (when you turn it on): sends a location rounded to about 11 km. New version notice (can be turned off): asks GitHub once a week and sends nothing about you |

The automatic backup is sent by Android to the Google account on your phone, encrypted, and never passes through a Daybound server. Turn it off in **Settings → Data**; the next backup then replaces the old copy with an empty one.

## What's new

**0.3.0**

- **A scene for every day:** the home screen and each day's page now open with artwork matching what you are waiting for — Lunar New Year, birthdays, exams, trips, weddings — or your own photo. Tapping any event (in the app, on a widget, or from a notification) opens its dedicated page with checklist, notes, place and sharing.
- **Timeline widgets:** the scene widgets are redesigned across every size from 2×1 to 5×5 (neutral black Night, clean white Day, and Rain). A fine timeline shows where upcoming days sit relative to today, bold numbers stay crisp, and distant dates automatically switch to weeks, months or years. Task and Legacy widgets stay as they were.
- **Cleaner and smoother:** Tasks are grouped by day, New day puts the calendar right on the page, and Settings trims down to what matters with one Light control (Automatic / Night / Day) and one Liquid glass switch for both the app and widgets. Touch interactions — hold-to-delete, expanding search, completing tasks, opening a day — move smoothly with your hand.
- **Looking back fits right in:** your stamps of past days now share the same sky and backdrop as the rest of the app.
- **Fixes & performance:** switching between Night and Day happens smoothly in place, rotating the phone while typing a task keeps your draft, single-row widgets size cleanly, and widgets skip redrawing when nothing has changed.

**0.2.7**

![Looking back: every day that came is a stamp](docs/screenshots/en/nhin-lai.jpg)

- **Looking back**: every day you waited for and that came becomes a stamp, with a picture of its own for weddings, exams, trips and birthdays. Tap one to see it large and share it. The pictures were made with Google Gemini.
- **Events of several days**: on the second day of a trip from 1 to 5 January the app still counts "3 days" to the last one, on the home screen and on widgets. Quick add understands "Da Lat 1/1 - 5/1", and calendar sync and `.ics` files keep the last day.
- Fixed: renaming a meeting or a trip in Daybound no longer cuts its end time short in the Calendar app. Trips synced by an older version get all their days back at the first sync.
- Fixed: restoring a backup on a new phone asks for the notification permission; reminders used to stay silent.

**0.2.6**

![Lunar New Year on the widgets: peach blossom by night and in the rain, yellow apricot by day](docs/screenshots/en/tet.jpg)

- **Lunar New Year on the widgets**: from a week before it to a week after, a branch of peach blossom (Night, Rain) or yellow apricot (Day) opens a little more every day. A widget that counts to the new year shows its buds a month ahead.
- **Tasks that repeat** daily, weekly, monthly or yearly. Type it the way you say it: "take medicine every day 8:00", "send the report every friday". Tick one and the next is there. Events understand it too: "team meeting every friday 9:00".
- **Reminders your way**: pick the hour for all-day events, set your own lead time (10 days, 45 minutes), and "In 10 minutes" or "In 1 hour" right on the notification.
- **Ages and anniversaries**: "turns 60", "8 years", once you enter the year it began.
- **Pin** one event to the top of the home screen.
- A home screen with few events offers **the next three days of the year**, one tap each.
- **Search** finds tasks and their notes too.

**0.2.5**

- Smooth widget settings and event editing: previews melt instead of flashing, rows fold in and out, the page no longer jumps.
- A **pattern colour** for each event, on Legacy and classic backgrounds and in shared pictures.

**0.2.4**

- Choices open in a sheet of clear glass that floats over the page and shows the result first. A new colour picker with 32 colours and two sliders.
- The app, its four pages and the widgets share one look: the same sky, the same thin numbers, six text sizes.
- Calmer settings: one control per line, one name for each thing. Annual leave, Archived and the quick add tile moved to **Explore features**.
- Swipe a line and three round buttons grow with your finger; you can still read which line it is.
- Swiping out of the widget settings no longer loses your changes.

**0.2.3**

- A new install follows the language of your phone: English or Vietnamese. If you already use Daybound, yours stays as it is.

**0.2.2**

- Automatic backup: change phones or reinstall and your events and photos come back.
- Month view with lunar dates: the **…** button on the Events page.
- Count the first day, for "our 100th day together": **After the day → Count the first day too**.
- The **Exam** button has the date of Vietnam's 2027 high school graduation exam (planned), grade 10 entry and a study plan.
- Pick a widget size by its picture: the **+** button on the Widget page.
- A notice when a new version is out. A welcome for new users. The Rain background no longer uses battery while untouched.

**0.2.1**

- Much lighter on memory: about 31 MB in the background on a Find X5 Pro (0.2.0 used 53 MB).
- Icons on widgets stand in the lower right corner; swipe a task left for quick actions.
- Fixed words cut off at large text sizes, hard-to-read spots on the Day background, and two settings that showed the wrong state.

**0.2.0**

- Tasks of their own, with times, notes and reminders on time; a To-do list widget.
- Every widget redrawn: each shape is a landscape that changes as the day gets closer.
- Liquid glass in four steps; the Legacy background with its own icons and patterns.
- Tabs at the bottom, settings that open in place, an Explore features page.
- Type one sentence, import from notes, moving stamps.
- Opens and responds more smoothly and uses less memory.

| Version | Changes |
| --- | --- |
| 0.1.3 | Dawn set redesigned: a glowing ring with the countdown in the centre on a blue-black sky, fully inside every widget, card and share image. More compact Dawn home: a shorter top card and Upcoming as rows. List widgets get a small ring per row and a glowing horizon. |
| 0.1.2 | New optional Dawn set (Settings → Appearance → Dawn set): one tap switches the app, widgets, numerals, frames and share image to blue, red-orange and cream. New Stamp and Eclipse icons. The list widget no longer cuts off units. |
| 0.1.1 | New app icon: the ring of days glows blue to red to cream on black. |
| 0.1.0 | First public release: countdown widgets in 8 sizes and 7 layouts, 13 palettes, gradients and patterns, repeating events, reminders, QR sharing, backup and restore, English and Vietnamese. |

## Building from source

Kotlin with native Android Views; the date logic lives in the `shared` module. Requires JDK 21 and Android SDK 36, runs from Android 8.0 (API 26).

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

## License

Copyright (c) 2026 dohoang2004. All rights reserved. See [LICENSE](LICENSE) for usage terms and [NOTICE](NOTICE) for third-party notices.
