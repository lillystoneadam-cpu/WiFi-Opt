# WiFi Opt

An Android app for getting the best out of **your own** WiFi.

| Tab | What it does |
| --- | --- |
| **Scan** | Lists nearby networks with signal (dBm), band (2.4 / 5 / 6 GHz), channel, channel width, WiFi standard and security. |
| **Channels** | Scores how crowded each channel is (weighted by signal strength, ignoring your own network) and recommends the best 2.4 GHz (1/6/11) and 5 GHz channel, plus tips. |
| **Speed** | Measures latency to your router (WiFi only), internet latency, jitter, download and upload (Cloudflare's public speed-test endpoints) and explains whether WiFi or your provider is the bottleneck. |
| **My WiFi** | Shows your connection details, opens your router's admin page (you sign in with your own password) with a checklist of recommended changes, and lets you suggest preferred networks to Android. |

### What it can't do
Android apps cannot change settings on a router. Router changes (channel, width, security) are made on the router's admin page, by its owner. The app only tells you what to change and opens that page.

## Build

Requirements: JDK 17+ and the Android SDK (platform 34). Easiest is Android Studio: *File > Open* this folder, then *Build > Build APK(s)*.

Command line:

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

On GitHub, the included workflow (`.github/workflows/build-apk.yml`) builds the APK on every push and attaches it to the run as `WifiOpt-debug-apk`.

## Install on a phone
1. Copy `app-debug.apk` to the phone (or download it there).
2. Open it. Android will ask you to allow installs from that app (Files / Chrome). Allow it.
3. Open WiFi Opt and grant Location / Nearby devices when asked. Keep Location turned on while scanning.

Requires Android 8.0 or newer.
