**English** | [Tiếng Việt](README.vi.md)

<img src="docs/icon.png" width="96" alt="Daybound app icon">

# Daybound — countdown to the days that matter, on Android

Daybound helps you track the dates that matter: birthdays, paydays, trips, holidays, and bill due dates. Each event has its own colour, icon, and pattern, shown right on your home screen with widgets in any size.

Runs on phones and tablets with **Android 8.0 or later**. No account, no ads, no internet required—your data stays on your device. The APK is around 0.5 MB and runs smoothly even on 2 GB RAM devices.

| Home screen widget | Event list | Event editor | Settings |
| :---: | :---: | :---: | :---: |
| ![List widget on the home screen](docs/screenshots/en/1-widget.jpg) | ![Event list](docs/screenshots/en/2-list.jpg) | ![Event editor and widget preview](docs/screenshots/en/3-editor.jpg) | ![Appearance settings](docs/screenshots/en/4-settings.jpg) |

## Download and install

1. Open the [latest release](../../releases/latest) page on your phone.
2. Under **Assets**, tap the `.apk` file to download it. The "Source code" entries are source archives, not installers.
3. Open the downloaded file. If Android asks, allow installing apps from this source.
4. Installing a new version over an older one keeps all your events and widgets.

## Add a widget to the home screen

1. Long-press an empty space on your home screen → **Widgets** → **Daybound**.
2. Pick a widget size (from 2×1 to 4×4) and drag it onto the screen.
3. Choose events and a layout: single card, featured, split, grid, list, progress ring, or minimal. **Automatic** picks one based on the widget size.
4. Resize the widget to show more or fewer events. Tap any item to open that event.

## Features

| Feature | Where in the app |
| --- | --- |
| Count in days, weeks, months, years, or hours, minutes, seconds | Edit → Format |
| Repeat hourly, daily, weekly, monthly, yearly, or every N units | Edit → Repeat |
| Multiple target dates in one event | Edit → Extra dates |
| 13 palettes, 9 gradient styles (diagonal, vertical, horizontal, radial, solid, three-colour, mesh, aurora, sweep), colour harmony, text colour, RGB/HEX | Edit → Colour |
| Built-in icons or **your own photo**, photo background, 18 patterns (including Lunar New Year, Christmas, birthday, Mid-Autumn) | Edit → Icon, Photo frame, Pattern |
| OLED black, Gray, or Frosted glass app themes, 6 accent colours, glass blur slider, preview before applying | Settings → Appearance |
| 14 app icons in a preview grid, including Stamp and Eclipse | Settings → App icon |
| Vietnamese, English, or follow system language | Settings → Language |
| Widget background: event colour, dark, gray, light, match system, frosted glass (3 glass styles), or custom colour; opacity, border, and 5 number fonts per widget | Widget settings |
| Reminders when due and multiple advance reminders | Edit → Notifications, Remind me |
| Skip specific weekdays or holidays from the day count | Edit → Counter adjustments |
| After the date: count up, stay at 0, hide, or archive | Edit → After the date |
| Import events from Android Calendar, file, or QR code image | ＋ button → Import events |
| Full backup and restore (with photos), share a single event | Settings → Import and backup |
| Search, sort, duplicate, and archive events | Home screen and ••• menu |

## How days are counted

- All-day events count calendar days in the device's time zone. From 07/12 to 10/12 is 3 days.
- Monthly repeats keep the original day of the month: 31/01 → 28/02 → 31/03. A 29/02 event lands on the last day of February in non-leap years.
- Widgets update on Android's schedule without opening the app.

## Permissions

- **Notifications:** asked only when you turn on reminders for an event.
- **Exact alarms:** optional, for on-time reminders. Battery-saving modes may still delay them slightly.
- **Calendar:** asked only when importing from your calendar. Read-only; the app never edits your calendar.
- Photos and backup files go through Android's system file picker. The app does not request Internet permission.

## What's new

| Version | Changes |
| --- | --- |
| 0.1.3 | Dawn set redesigned: a glowing ring with the countdown in the centre on a blue-black sky, fully inside every widget, card and share image. More compact Dawn home: a shorter top card and Upcoming as rows. List widgets get a small ring per row and a glowing horizon. |
| 0.1.2 | New optional Dawn set (Settings → Appearance → Dawn set): one tap switches the app, widgets, numerals, frames and share image to blue, red-orange and cream. New Stamp and Eclipse icons. The list widget no longer cuts off units. |
| 0.1.1 | New app icon: the ring of days glows blue to red to cream on black. |
| 0.1.0 | First public release: countdown widgets in 8 sizes and 7 layouts, 13 palettes, gradients and patterns, repeating events, reminders, QR sharing, backup and restore, English and Vietnamese. |

## Building from source

Written in Kotlin with native Android Views, using only ZXing for QR codes. Requires JDK 21 and Android SDK 36 (min SDK 26).

```bash
./gradlew assembleDebug testDebugUnitTest lintDebug
```

## License

Copyright (c) 2026 dohoang2004. All rights reserved. See [LICENSE](LICENSE) for usage terms and [NOTICE](NOTICE) for third-party notices.
