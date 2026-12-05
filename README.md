# WiFi Opt

An Android app for getting the best out of **your own** WiFi.

| Tab | What it does |
| --- | --- |
| **Signals** | Live meter (WiFi, 4G, 5G over the last 2 minutes), every mobile cell the phone hears (RSRP/RSRQ/SINR, band, channel), Bluetooth LE devices and GPS satellites. |
| **Map > Street map** | Real-map (OpenStreetMap) heat map of coverage: each reading is pinned to your GPS position. Tap *Record here*, or turn on *Auto* and walk (a reading every 5/10/25/50 m when GPS is within ±25 m). WiFi / 4G / 5G layers, filter by WiFi network, tap a reading for details, a list of weak areas, and export to GeoJSON (Google Earth, QGIS) or CSV, and import those files back (duplicates skipped). Opens zoomed to fit everything you have mapped; *Show all* zooms back out. Readings are kept between visits and app updates. Stored only on the phone. |
| **Map > Floor plan** | Indoor heatmap: tap where you stand on a floor-plan grid; each tap records WiFi, 4G and 5G. Switch layers to see strong/weak areas. Stored only on the phone. |
| **Security** | Nearby networks ranked from least to most secure (Open, WEP, WPA/TKIP, WPS, WPA2, WPA3), with what it means and how to fix your own. |
| **Optimise** | Health score and a prioritised list of fixes for your WiFi, mobile signal and phone settings, with buttons that open the right settings screen. |
| **WiFi > Networks** | Lists nearby networks with signal (dBm), band (2.4 / 5 / 6 GHz), channel, channel width, WiFi standard and security. |
| **WiFi > Channels** | Scores how crowded each channel is (weighted by signal strength, ignoring your own network) and recommends the best 2.4 GHz (1/6/11) and 5 GHz channel, plus tips. |
| **WiFi > Speed** | Measures latency to your router (WiFi only), internet latency, jitter, download and upload (Cloudflare's public speed-test endpoints) and explains whether WiFi or your provider is the bottleneck. |
| **WiFi > My WiFi** | Shows your connection details, opens your router's admin page (you sign in with your own password) with a checklist of recommended changes, and lets you suggest preferred networks to Android. |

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

---

# West Hockey (second app in this repo: `hockey/`)

An unofficial Android app for the [West Hockey League](https://west.englandhockey.co.uk/competitions). It reads the public England Hockey league pages and saves them on the phone, so they also open offline.

| Where | What it does |
| --- | --- |
| **My team** tab | Your team's position, points, form (last 5), current streak, next match (with the opponent's position and form), last result, season record (home / away, goals, clean sheets, biggest win), home ground with directions, kit colours, top scorers and appearances, and every fixture and result. Teams you follow are listed underneath. |
| **Leagues** tab | Every West division, grouped Men / Women and by tier, with search and favourites. "Search all teams" reads every table once so you can find a team by name. Divisions the app misses can be added by pasting their link. |
| **Division** page | Tabs for League table, Form table (last 3/5/6/8/10 games), Fixtures, Results, Top scorers, Appearances and any other stats tables (cards etc.). Tap a match for head-to-head, add to calendar, directions and share. |
| **Team** page | The same detail as My team for any team, plus *Set as my team* and *Follow* (bell). |
| **Notifications** | Checks every 1–12 hours (Settings) and notifies new results for your team and followed teams, plus an optional match-day reminder. The first check of a division only records existing results, so old games are not announced. |

How the data is read: division links come from the West competitions page (west.englandhockey.co.uk/competitions, which fills itself in with JavaScript); each division's `/table`, `/fixtures` and `/stats` pages are parsed by meaning (headers such as *Pts*, rows with two team links, scores like *3 – 1*) rather than fixed layouts. If a page fills itself in with JavaScript, the app renders it in an invisible WebView and reads the result. If the table page can't be read, the table is worked out from the results. Kit colours are read from the team/club page when listed; otherwise you can set them (badge colours are otherwise made up). Each screen has an open-in-browser button to check against the website.

Build: `./gradlew :hockey:assembleDebug` → `hockey/build/outputs/apk/debug/hockey-debug.apk`. CI uploads it as the `WestHockey-debug-apk` artifact, and on `main` publishes it as the `west-hockey-latest` release.

## Signing

Both apps are signed with the fixed debug key in `keystore/debug.keystore`, so each new release installs over the previous one and keeps its saved data. It is a debug key, committed on purpose for sideloaded personal builds; it is not for Play Store releases.
