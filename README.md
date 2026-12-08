# Car Launcher

Home screen for QF001 / UIS7862S Android head units (made for a 1024x600 screen, scales to others).

- Left sidebar with 5 buttons and an app grid button
- Map card: dark street map, your position, GPS speed, heading and altitude
- Next-turn card while Google Maps or Waze is navigating
- Music card: Spotify (or whatever is playing) with cover, progress and controls
- Radio card: opens your radio app and controls it if the app shares its info
- Settings: sidebar buttons (app, app icon or custom tile, icon, background colour, icon colour),
  accent colour, which apps the cards open, permissions

## 1. Build the APK

Pick one.

**Android Studio (Windows, Mac or Linux)**

1. Install Android Studio and open this folder.
2. Wait for the Gradle sync to finish (first time downloads the Android SDK, a few minutes).
3. Menu **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.
4. The file is `app/build/outputs/apk/debug/app-debug.apk`.

**GitHub (no software to install)**

1. Create a new private repository and upload this folder (keep the `.github` folder).
2. Open the **Actions** tab. The **Build APK** job runs on every upload.
3. When it turns green, the APK is published under **Releases**. The newest build is always at
   `https://github.com/gahramanov/qf001-launcher/releases/latest/download/CarLauncher.apk`.

**Command line** (Android SDK already installed): `./gradlew assembleRelease`
gives `app/build/outputs/apk/release/app-release.apk`.

## 2. Install on the head unit

1. Copy the APK to a USB stick, open it with the unit's file manager and install it
   (allow installing from unknown sources if asked).
2. Press **Home** and choose **Car Launcher**, then **Always**.
   Or open the launcher settings (long-press the app grid button) and tap **Set as home app**,
   or **Head unit > Apply**.
3. Allow **Location** when asked (map and speed).
4. Tap the music card, or **Settings > Permissions > Music and navigation info > Allow**,
   and turn on Car Launcher. This lets it read Spotify and the next turn from Google Maps.

### If the unit fights back

QF units keep their own launcher setting and can switch back to the stock launcher after a restart.
With ADB (XDA users report root ADB over Wi-Fi on port 9876: `adb connect <unit-ip>:9876`):

```
adb shell am broadcast -a com.qf.action.SET_LAUNCHER --es packageName com.gladius.carlauncher
```

If the unit hides the notification access screen:

```
adb shell cmd notification allow_listener com.gladius.carlauncher/com.gladius.carlauncher.NotifListener
```

## 3. Using it

- **Sidebar button:** tap opens the app. Long-press edits the button.
- **App grid button:** tap shows all apps. Long-press opens the launcher settings.
- **Map:** tap opens your navigation app (Google Maps by default).
- **Music card:** shows what is playing; prefers Spotify. Tap the cover to open the app.
- **Radio card:** Open starts the radio app. The arrows skip stations if the radio app supports it.

## Notes

- Map: OpenStreetMap, darkened in the app (no key needed). In Settings > Map you can pick the light
  style, or CARTO Dark Matter with a free key from carto.com/basemaps/apikey.
  Needs internet; areas you have seen are cached on the unit.
- Not included yet: tuning the radio directly through the QF MCU, and car data from the CAN bus.
- Code: Java, no libraries. Package `com.gladius.carlauncher`, min Android 8, target Android 13.
