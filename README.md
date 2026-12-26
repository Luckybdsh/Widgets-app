##Widgets AI
​Widgets AI is a native Android widget studio that lets you design custom Home Screen widgets using AI prompts or clone any widget photo into a live, working Android widget—complete with real Google Fonts, custom typography effects, and live clock/date/battery updates.

##​Features
​✨ AI Design Generator: Describe any widget style (e.g., cyberpunk neon clock, minimalist StandBy clock, pastel quote card) to generate 3 distinct visual options before applying.
​📷 Photo-to-Widget Cloner: Upload a screenshot or photo of any widget and let Gemini Vision recreate its exact background, layout, colors, glow, and typography as a live widget.
​🎨 Universal Canvas & Typography Engine:
​Dynamic Google Fonts downloading & caching with weight support (400–900).
​Full control over giant edge-to-edge typography, negative letter-spacing (overlapping digits), rotation, outline strokes, additive/screen blending, and LED/neon glow.
​True background rendering (solid, gradient, transparent, or photo) plus custom vector shapes (circle, rect, line).
​✏️ Live Studio Editor: Tap the ✏️ button on the in-app preview to fine-tune fonts, visual presets (Orb, Neon, Glass, Clean), transparency, and corner roundness—while keeping your actual Home Screen widget completely clean.
​⏱️ Live Updates: Automatically refreshes live time, date, and battery percentage every minute.
​##Tech Stack
​Language: Kotlin (Android SDK)
​Rendering: Native Android Canvas, Paint, & RemoteViews
​AI Engine: Google Gemini API (gemini-3.5-flash-lite)
​Typography: Dynamic Google Fonts CSS2 & .ttf downloader
​CI/CD: GitHub Actions (Java 17 + Gradle) for automated cloud .apk builds

​##Building the APK (GitHub Actions)
​You do not need Android Studio installed locally to build this app:
​1. Fork or push this repository to GitHub.
​2. Go to Settings → Secrets and variables → Actions and add a new repository secret:
​Name: GEMINI_API_KEY
​Value: Your Google AI Studio API key
​3. Open the Actions tab and wait for the latest workflow run to turn green (✅).
​4. Scroll to the bottom of the completed run and download Widgets-App-APK.
​5. Install the .apk on your Android device, open Widgets AI, design or clone a widget, and add Widgets AI from your phone's native Widget Drawer.

##​Project Structure
app/src/main/
├── AndroidManifest.xml
├── java/com/widgets/app/
│   ├── MainActivity.kt           # Studio UI, AI generation, photo cloning & editor sheet
│   ├── WidgetConfig.kt           # Universal Canvas renderer, font downloader & preferences
│   └── CustomWidgetProvider.kt   # Home Screen AppWidgetProvider & minute-tick scheduler
└── res/
    ├── layout/
    │   ├── activity_main.xml     # Main dark-mode studio layout
    │   ├── dialog_edit_widget.xml# Bottom-sheet style editor
    │   └── widget_layout.xml     # Clean Home Screen widget canvas
    └── xml/
        └── custom_widget_info.xml# AppWidget provider metadata
