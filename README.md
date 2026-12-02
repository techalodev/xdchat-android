# xdChat for Android

The Android client of **xdChat**, a social network with a feed, short videos, live streams, stories,
end-to-end encrypted private messages, groups and channels, gifts and Sparks.

Download the latest APK from [Releases](../../releases) (64-bit ARM phones, Android 9+).
Installed apps update themselves from inside the app.

## Build

Requirements: JDK 17+, Android SDK (compileSdk 37).

```
./gradlew :app:assembleRelease
```

The APK is in `app/build/outputs/apk/release/`. Without your own signing key
(`~/.xdchat/keystore.properties` with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`)
the release build is signed with the debug key, so it installs next to nothing and can't update the official app.

## Layout

- `core` — models, API client, WebSocket, end-to-end encryption, shared Compose UI
- `app` — the app: screens, navigation, calls, camera and editors, notifications

The app talks to the official server (`api.techaloxd.fun`); the server is not part of this repository.

## License

[GPL-3.0](LICENSE). Forks must stay open under the same license.
