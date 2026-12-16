# Zero-Trust Cast

Shows your phone's screen on a TV, through the TV's own web browser, over
your home network only. Part of the [Zero-Trust apps](https://zerotrust.bz).
On the phone it is called **ZT Cast**; in stores and on release pages,
**Zero-Trust Cast**.

It runs on **Android 10 and later**. English and Hebrew.

> **This is an early test build.** It sends the picture only, with no
> sound, and the stream is **not encrypted yet**: anyone on the same
> Wi-Fi who opens the address could watch. Use it only on a home network
> you trust. Encryption and sound come in the next steps.

## How it works

1. Pick a picture quality (720p, 1080p, or 1080p at 60 frames a second)
   and tap **Start**. Android asks once whether ZT Cast may capture the
   screen.
2. The app shows an address such as `192.168.1.20:8080`.
3. Open the web browser on the TV and type that address. The phone's
   screen appears, full screen.

While casting, the app shows how many TVs are watching, the delay from
phone to TV, and how smooth the picture is. A notification stops the cast
at any time.

No TV app, no Google Cast and no Miracast are needed: the TV only needs a
web browser that plays video (any recent LG, Samsung, Sony, Android TV or
Fire TV does).

## Privacy

- **Nothing leaves your home network.** The phone runs a small web server
  that answers only on its Wi-Fi address, and only to requests made to
  that exact address. There is no server of ours, no account, no ads, no
  analytics and no crash reports.
- **The TV page is served by the phone** and fetches nothing from anywhere
  else.
- **Not encrypted yet** (see above).
- Android shows its own screen-capture sign while casting, and the app's
  notification has a Stop button.

The permissions the app asks for, and why:

| Permission | Why |
|---|---|
| Internet | The TV fetches the page and the picture from the phone, on the home network. |
| Network state | To find the phone's address on that network. |
| Foreground service (media projection), notifications | Capturing the screen runs as a service with a notification that stops it. |
| Wake lock | Keeps the Wi-Fi awake while casting. |

Every build checks the finished APK: it fails if the APK asks for any
other permission, or if a library brings tracker code in.

## How it is built

Flutter, on the shared
[Zero-Trust core](https://github.com/EdoSag/Zero-Trust-Core) for the look,
the languages and the settings screen, with the screen capture in Kotlin.
Cast uses the core's no-account mode.

| Path | What is there |
|---|---|
| `lib/` | The app's screens and settings, and the bridge to the Kotlin side (`lib/app/cast.dart`). |
| `android/app/src/main/kotlin/.../capture/` | Capturing the screen (`CastService.kt`) and encoding it as H.264 (`ScreenEncoder.kt`). |
| `android/app/src/main/kotlin/.../stream/` | Turning the video into fragmented MP4 (`Fmp4Writer.kt`) and the small web and WebSocket server the TV connects to (`StreamServer.kt`). |
| `android/app/src/main/assets/tv/index.html` | The page the TV opens. Plain ES5 JavaScript with Media Source Extensions, so older TV browsers run it too. |
| `test/` and `android/app/src/test/` | Tests for the screens, the status from the phone, the permissions, the video framing and the server's checks. |

## Build from source

Flutter 3.47.9.

```
flutter pub get
flutter analyze
flutter test test/
flutter build apk --release --target-platform android-arm64
(cd android && ./gradlew :app:testReleaseUnitTest)
```

Every pull request runs the analyzer and the tests, builds the APK and
attaches it to its checks page, signed with a throwaway key. A push to any
branch but `main` publishes its APK as the `test-build` pre-release. A
push to `main` publishes the signed APK as a GitHub release. Signing needs
the repository secrets named at the top of
`.github/workflows/android-apk.yml`.

## Branches and releases

Work happens on the `Dev` branch: a fix or feature branch goes into `Dev`
by pull request, and a release is a pull request from `Dev` into `main`.

## License

Copyright (C) 2026 Edo Sagron (https://zerotrust.bz)

Zero-Trust is open source under the [GNU Affero General Public License v3.0](LICENSE)
(AGPL-3.0-only), the same licence Signal uses.

- You may use, study, change and share the code, including in your own projects.
- If you share a changed version, or run it for other people over a network, you must
  publish your full source code under the same licence.
- This program comes with no warranty; see the licence for details.

Third-party libraries keep their own licences; the app lists them under
Settings > Open-source licences.

### Name and logo

The AGPL covers the code, not the brand. "Zero-Trust", "ZT", the app names and icons are
reserved. If you publish a fork, give it a different name and icon so nobody mistakes it
for an official Zero-Trust app.

### Contributing

Pull requests are welcome. By sending one you agree that your contribution is licensed
under the AGPL-3.0 and that the copyright holder may also license it under other terms,
including commercially. This keeps the project able to offer paid plans and other licences.
