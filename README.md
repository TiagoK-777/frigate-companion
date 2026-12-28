# Frigate Companion

**English** | [Português (Brasil)](README.pt-BR.md)

A native, open source Android app for [Frigate NVR](https://frigate.video):
live cameras, events and continuous recording playback, built for the phone.

> **Unofficial project.** Not affiliated with the Frigate project or its maintainers.
> "Frigate" is used only to indicate compatibility.

## Features (v0.1)

- **Cameras**: large cards with a near-live image and "Xs ago" since the last
  update; switch between 1 and 2 columns. The order can be changed by dragging (saved on the
  phone only) and is followed by the live grid. A strip at the top shows the unreviewed alerts
  from the last hour as animated thumbnails; tap one to open it.
- **Live**: go2rtc stream, either direct RTSP (lowest latency) or through the Frigate
  server over WebSocket (MSE), which works over HTTPS and reverse proxies. Without
  go2rtc streams it falls back to a snapshot refreshed every second. With a control
  bar (pause, sound, snapshot, main/sub stream switch, fullscreen),
  pinch to zoom and picture-in-picture.
- **Manual recording**: the record button in the live view records the stream straight to the phone
  and saves it to Movies on its own, even if the server goes offline midway (what was captured up to
  then is kept). It also creates an on-demand event in Frigate, same as its web UI. Leaving the
  screen stops the recording. The **Record** button on alert and detection notifications opens the
  live view already recording.
- **Saved files** (Settings): the photos and videos saved on the phone, by day, with the space they use.
  View them in the app (photo zoom, video player), share or delete one or several at once. After a
  reinstall, older files are only in the gallery, since Android no longer shows them to the app.
- **Two-way audio**: on cameras with a speaker whose go2rtc stream has a backchannel, the
  live view shows a **Talk** button that sends the phone's microphone to the camera over
  WebRTC (same as the Frigate web UI; needs WebRTC working, port 8555). See
  [two-way talk](https://docs.frigate.video/configuration/live/#two-way-talk) in the Frigate docs.
- **Playback**: video on top and a vertical timeline below that merges the recordings, the
  markers colored by object and the event thumbnails at the time they happened. Scroll it
  (or drag the needle) to watch the continuous recording (HLS) from that moment; while the
  finger moves, the video shows Frigate's low-res preview of that instant (motion recordings
  included, not just events). Pinch to change the scale (10 min to 24 h); buttons jump to the
  previous / next event. Controls and the object filter sit in floating buttons;
  the day is picked from a calendar. To download a clip, mark the range on the timeline
  itself (draggable start and end, with the first and last frames previewed) and pick
  "compatible" (re-encoded) or the original file.
- **Review**: Frigate's alerts and detections (0.14+), showing only unreviewed items by
  default, with an unreviewed count on the tab. Opening an item marks it as reviewed; it can
  also be marked (or unmarked) from the list, all at once, or straight from the notification.
  Camera and object filters, infinite scroll and pull to refresh. The event screen downloads
  the clip or the image; the remaining details stay collapsed until you open them.
  From there you can also keep the event forever, delete it or send it to Frigate+ as a false positive.
- **Search**: semantic text search (e.g. "white car") and "find similar" from an
  event. Cameras and objects are one tap away; "More filters" has everything from Frigate's
  Explore page: dates, time of day, zones, recognized names, license plates (LPR), score,
  speed, image / clip / Frigate+ and sorting. Active filters stay visible and can be removed
  with a tap. Requires `semantic_search` enabled in Frigate. Without text,
  it searches by filters only.
- **Notifications**: alerts and detections in real time, with a snapshot, even with the
  app closed. The app keeps Frigate's own WebSocket (`/ws`) open in a foreground
  service, so nothing has to be enabled in Frigate (no MQTT, Web Push or Firebase).
  Filters by camera, object and zone (a camera with marked zones only notifies inside
  them), a weekly hour-by-hour schedule (default and per camera), a per-camera
  cooldown and "pause for a while". **Home / away mode**: register your home Wi-Fi networks and,
  when the phone has been off them for a configurable time (3 min by default), notify at any time or on a separate
  schedule. Android only reveals the Wi-Fi name to apps with location access ("allow all the
  time" for it to work with the app closed); the app doesn't use GPS. Tip: let the app ignore battery optimization so
  Android doesn't drop the connection while the screen is off.
- **Camera and server alerts**: a notification when a camera has no video or Frigate stops
  responding (and when it comes back), after a configurable time (2 min by default), at any hour.
  Optionally, also when the server CPU or memory stays above a limit you choose for 5 min straight.
  Each alert has its own switch. The server one only applies while the phone stays on the network
  where it was connected to Frigate, so leaving home is not a false alarm.
- **Widget and Quick Settings**: home screen widget with the latest image of a camera (tap to
  open its live view, button to refresh; it also refreshes every 30 min and when the app opens).
  A Quick Settings tile pauses notifications (for the pause duration set in the app) or resumes them; long-press it to open the
  notification settings.
- **Server status**: Frigate version (with update notice), uptime, CPU, memory and GPU use,
  detector inference speed and temperature with a recent history chart, storage per disk,
  per-camera fps, connection quality, reconnects and recording usage, and enrichment speeds.
  Refreshes every 10 s while open.
- **PTZ**: pan/tilt, zoom and presets on the live screen for ONVIF cameras.
- **Updates**: checks GitHub Releases once a day (stable or beta channel), notifies, downloads
  the APK, checks its SHA-256 and hands it to the Android installer, which asks for confirmation.
  Can be turned off.
- **App lock** (optional, Settings > Security): asks for the fingerprint or the phone's screen lock (PIN, pattern,
  password) to open the app, right away or after 1, 5 or 15 minutes in the background. While it
  is on, the recent apps preview hides the cameras (Android 13+).
- **Diagnostics**: crashes are saved on the phone with the full stack trace (nothing is sent
  anywhere), alongside Android's history of why the app closed (crash, ANR, low memory,
  force stop). Reports can be copied or shared, and a button opens a GitHub issue with the phone,
  version and logs filled in (server addresses, IPs and emails removed) for you to review and submit.
- **Languages**: English, Spanish and Brazilian Portuguese. Follows the system language by
  default, or pick one in Settings > Language (on Android 13+ also in the system app settings).
- **Backup** (Settings > Backup): export the app settings to a JSON file and import them on
  another phone or after reinstalling. Passwords and the app lock stay on each device.
- **Connection**: http or https, port 5000 (no authentication) or 8971 (username and
  password / JWT). Self-signed certificates (Frigate's default on 8971) can be trusted
  after checking their SHA-256 fingerprint. Optional **local address**: when the phone can
  reach it (home Wi-Fi, or a VPN into the home network), the app uses it instead of the main
  one (e.g. a reverse proxy) and switches back by itself when the network changes. Faster at
  home, and it keeps working if the internet goes down.
  Saved passwords are encrypted with a key from the Android Keystore and never shown again.

## Download

Grab the latest signed APK from [Releases](https://github.com/TiagoK-777/frigate-companion/releases/latest).

## Requirements

- Android 10 (API 29) or newer
- Frigate 0.14 or newer (tested with 0.18.2)
- Recording (`record`) enabled in Frigate for clips and playback

## Building

1. Install [Android Studio](https://developer.android.com/studio). It ships with JDK 21 and the SDK.
2. In the SDK Manager, install **Android SDK Platform 35** and **Build-Tools 35.x**.
3. Open this folder in Android Studio and wait for Gradle to sync.
4. Run it on a device (USB or Wi-Fi debugging) with ▶️.

From the command line (JDK 17 to 23):

```bash
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Architecture

| Layer | Technology |
|---|---|
| UI | Jetpack Compose + Material 3 |
| Video | Media3 / ExoPlayer (RTSP for live, HLS and MP4 for recordings) |
| Network | OkHttp + kotlinx.serialization |
| Images | Coil (events) and a custom loader for live thumbnails |
| Storage | DataStore Preferences |
| DI | Manual (`AppContainer`) |

Frigate endpoints used:

| Purpose | Endpoint |
|---|---|
| Cameras and streams | `GET /api/config` |
| Live thumbnail | `GET /api/{camera}/latest.jpg?h=` |
| Review | `GET /api/review`, `/api/review/summary`, `POST /api/reviews/viewed`, `DELETE /api/review/{id}/viewed` |
| Events | `GET /api/events`, `GET` / `DELETE /api/events/{id}`, `POST` / `DELETE .../retain`, `PUT .../false_positive` |
| Manual recording | `POST /api/events/{camera}/on_demand/create`, `PUT /api/events/{id}/end` |
| Event media | `/api/events/{id}/thumbnail.jpg`, `snapshot.jpg`, `clip.mp4` |
| Continuous recording | `/vod/{camera}/start/{t}/end/{t}/index.m3u8` |
| Live | `rtsp://{host}:8554/{stream}` or WebSocket `/live/mse/api/ws?src={stream}` (go2rtc) |
| Search | `GET /api/events/search` (text or `event_id`), `/api/recognized_license_plates`, `/api/sub_labels` |
| Server status | `GET /api/stats`, `/api/stats/history?keys=detectors,service`, `/api/recordings/storage` |
| PTZ | `GET /api/{camera}/ptz/info` + WebSocket `/ws` (topic `{camera}/ptz`) |
| Notifications | WebSocket `/ws` (topics `reviews`, `events`, for zones, and `stats`, for offline cameras and server usage) + review thumbnail `/clips/review/...` |
| App updates | `api.github.com/repos/TiagoK-777/frigate-companion/releases` (no Frigate token) |
| Login | `POST /api/login` → `frigate_token` cookie |

## Roadmap

Done:

- [x] Event notifications (Frigate WebSocket, no third-party push)
- [x] Live grid with several cameras at once (using the substream)
- [x] Clip download
- [x] Remote access (Tailscale / reverse proxy with HTTPS)
- [x] **Review** tab (alerts / detections) with "mark as reviewed", also from the notification
- [x] Server status (`/api/stats`)
- [x] Home / away mode by Wi-Fi (in the app only, nothing changes on the server)
- [x] Updates from GitHub Releases (stable / beta)
- [x] Translations: English, Spanish and Portuguese
- [x] Pinch to zoom on live and recorded video
- [x] Picture-in-picture for live view
- [x] Preview while scrubbing the timeline and jump to the previous / next event
- [x] Custom camera order on the home screen, also used by the live grid
- [x] App lock with fingerprint / screen lock (optional)
- [x] Two-way audio (go2rtc backchannel)
- [x] Optional local address, switching automatically with the network (home Wi-Fi vs. proxy)
- [x] Home screen widget with a camera snapshot and a Quick Settings tile to pause notifications
- [x] Alerts for a camera or server offline and for high CPU or memory usage
- [x] Event actions: keep forever (`retain`), delete, submit false positive to Frigate+
- [x] Record button in the live view (manual event on Frigate, or a clip saved to the phone)
- [x] Record button on notifications: opens the live view already recording
- [x] Saved files screen: view, share and delete the photos and videos saved on the phone, with the space they use
- [x] Share photos: "View" when a live view or playback snapshot is saved opens it, ready to share
- [x] Encrypted password storage (Android Keystore)
- [x] Settings: export and import the app settings (backup file, without passwords)
- [x] Service: short wake lock while handling alerts and reconnecting (not continuous)

Next (most important first):

- [ ] Camera controls: turn detection, recording, snapshots, audio or the whole camera on and off
- [ ] Favorite cameras on the home screen (stored on the phone only)
- [ ] Frigate exports: list, create and download the ones kept on the server, including timelapses
- [ ] Animated preview (GIF from Frigate) in notifications, Android 12+ (optional, still image on older versions)
- [ ] Several Frigate servers
- [ ] Optional UnifiedPush mode (Frigate Web Push) to save battery
- [ ] Notifications: fetch missed reviews after reconnecting
- [ ] Settings: guided per-manufacturer background settings (Samsung, OPPO, Huawei, vivo) and Do Not Disturb access
- [ ] App icon shortcuts to open a camera directly
- [ ] Birdseye, Frigate's automatic overview of the cameras

## Translating

Translations are welcome. Copy `app/src/main/res/values/strings.xml` (English) to
`app/src/main/res/values-XX/strings.xml`, where `XX` is the language code (for example
`values-fr` or `values-de`), translate the texts, add the language to
`app/src/main/res/xml/locales_config.xml` and to `AppLanguage` in `Language.kt`, and open a
pull request. Keep placeholders such as `%1$s` and `%1$d` as they are.

## License

MIT
