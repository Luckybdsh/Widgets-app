# Widgets Studio ✨

**AI-powered Android home screen widgets** built from natural-language prompts or reference screenshots. Design, customize, clone, share, and sync interactive HTML/CSS-rendered widgets directly to your Android home screen.

---
<div align="center">
  <a href="https://github.com/Luckybdsh/Widgets-app/releases/download/V1.3/app-debug.apk">
    <img src="app/assets/download-button.svg" alt="Download" width="200"/>
  </a>
</div>

---
## Features

- **AI Widget Generation** — Describe any widget by typing or using voice input (`🎤`), optionally refine it with **Enhance Prompt**, and generate **3 distinct design variants** at once via the Gemini API.
- **Clone Widget from Photo** — Upload any screenshot or reference image to recreate its layout and styling using a 2-pass AI pipeline running in a background foreground service (`WidgetCloneService`) with progress notifications.
- **AI Editing & Live Style Controls** — Iterate on active widgets with natural-language edit prompts, undo changes, set custom background photos, or tweak fonts (`Auto`, `Modern`, `Hand`, `Digital`, `Serif`), visual effects (`Orb`, `Neon`, `Glass`, `Clean`), corner roundness, and a full **opacity stack**: *Background opacity*, *Widget opacity* (whole widget) and *Background photo opacity*, plus **photo blur** and a **shadow / glow** halo — every control updates the preview live while you drag.
- **Interactive 4×4 Tap Zones** — Widgets support AI-mapped hotspots across a 4×4 hit grid for launching **Clock**, **Weather**, **Battery**, **Bluetooth**, **Wi-Fi / Internet**, **Calendar**, **Music**, and **Settings**, as well as toggling the **Flashlight** and **Sound/Vibrate** mode directly from the home screen.
- **Live System Data Rendering** — Renders HTML/CSS layouts to bitmaps with minute-by-minute updates and dynamic placeholders for time, date, analog clock angles, battery level/ETA, connected Bluetooth devices, RAM, storage, and next alarm.
- **Multiple Sizes & One-Tap Sync** — Switch between **Small (2×2)**, **Medium (4×2)**, and **Large (4×4)** previews, resize freely on the home screen, and push updates to matching home screen widgets in one tap.
- **Library, Explore & Cloud Share Codes** — Save designs locally, browse curated templates from `explore.json`, and share single widgets (`WGT-...`) or full library backups (`LIB-...`) using short codes.

---

## Live Data Placeholders

When generating or editing widget HTML, the renderer automatically injects real-time device values:

| Category | Supported Placeholders |
| :--- | :--- |
| **Time & Analog Clock** | `{{TIME}}`, `{{TIME_12}}`, `{{TIME_24}}`, `{{HOUR}}`, `{{HOUR_12}}`, `{{HOUR_24}}`, `{{MINUTE}}`, `{{MIN}}`, `{{AMPM}}`, `{{H1}}`, `{{H2}}`, `{{M1}}`, `{{M2}}`, `{{HOUR_DEG}}`, `{{MIN_DEG}}` |
| **Date & Alarms** | `{{DATE}}`, `{{DAY}}`, `{{DAY_NUM}}`, `{{MONTH}}`, `{{YEAR}}`, `{{NEXT_ALARM}}` |
| **Battery & Bluetooth** | `{{BATTERY}}`, `{{BATTERY_STATUS}}`, `{{CHARGE_ETA}}`, `{{BT_NAME}}`, `{{BT_BATTERY}}` |
| **System Resources** | `{{RAM_USED}}`, `{{RAM_TOTAL}}`, `{{RAM_PCT}}`, `{{STORAGE_FREE}}`, `{{STORAGE_TOTAL}}`, `{{STORAGE_PCT}}` |

---

## Tech Stack

- **Language:** Kotlin (`1.9.24`), Java 17
- **Android SDK:** Min SDK `24` (Android 7.0+) · Compile / Target SDK `34`
- **UI & Rendering:** Material 3 (`1.12.0`), AndroidX, `AppWidgetProvider`, offscreen `WebView` bitmap renderer
- **AI Engine:** Google Gemini API (`gemini-3.8-flash` with fallback to `gemini-3.6-flash` and `gemini-3.5-flash-lite`)
- **Cloud Sharing:** `pastes.dev` API + GitHub-hosted `explore.json`
- **CI/CD:** GitHub Actions (automated debug APK builds on push to `main`)

---

## Project Structure

```text
Widgets-app/
├── .github/workflows/build.yml                 # Automated Gradle APK build workflow
├── explore.json                                # Curated WGT- codes for the Explore tab
├── app/
│   ├── build.gradle                            # SDK config & GEMINI_API_KEY BuildConfig injection
│   └── src/main/
│       ├── AndroidManifest.xml                 # Permissions, MainActivity, Service & Widget Receiver
│       ├── java/com/widgets/app/
│       │   ├── MainActivity.kt                 # Studio, Library, Explore & Settings UI + AI generation
│       │   ├── WidgetConfig.kt                 # Models, SharedPreferences storage & HTML bitmap renderer
│       │   ├── CustomWidgetProvider.kt         # Home screen widget updates, ticks & 4×4 hotspot actions
│       │   ├── WidgetCloneService.kt           # Foreground service for 2-pass photo-to-widget cloning
│       │   └── ExploreWidgets.kt               # Fetches & caches featured widgets from explore.json
│       └── res/
│           ├── layout/                         # activity_main, dialog_edit_widget, widget_layout
│           └── xml/custom_widget_info.xml      # AppWidgetProvider metadata
└── build.gradle / settings.gradle
