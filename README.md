# Relay

Android-first music player built with Kotlin Multiplatform and Compose Multiplatform.

Relay plays local libraries and remote sources through signed extensions,
scrobbles to Last.fm, repairs metadata with MusicBrainz, renders timed lyrics,
syncs between your own devices, and stays a local-first listening utility.
The playing screen comes in five layouts (Standard, Wheel, Cassette, Pocket and Lagoon)
with visualisers and a sleep timer. Songs and albums can be deleted from the
phone, after a question that says how many files go.

Start with [the project guide](docs/PROJECT_GUIDE.md) for the module map, runtime flow, and safe places to make changes. The ordered implementation work is in [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md). AI agents should read [AGENTS.md](AGENTS.md) first.

## Download

Releases are published on the GitHub Releases page with SHA-256 checksums.

- **Android:** download the signed APK and open it on the device; the system
  installer handles the rest.
- **Mac (Apple silicon, macOS 11 or later):** download the dmg from the newest
  release that has one, because not every release does, and drag Relay to
  Applications. It has no Apple certificate, so macOS stops it the first time:
  open it once, then choose System Settings > Privacy & Security > Open Anyway.
  [docs/MACOS.md](docs/MACOS.md) lists what the Mac app lacks.

For a locally built debug APK:

```sh
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

## Contributing

Contributions are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) for setup,
test commands, and review expectations. Forking guidance lives in
[FORKING.md](FORKING.md).

## Donations

Relay is free software for noncommercial use. If you want to support
development, donations are accepted and appreciated — they never unlock
features. Everything in Relay is available to everyone on equal terms.
Donation link: <https://github.com/Livio21> (Sponsors page).

Relay ships no music and no accounts; extensions are third-party and
installed by you. See [TERMS.md](TERMS.md) for the usage policy.

## License

Split licensing:

- **Source code** — [PolyForm Noncommercial 1.0.0](LICENSE). Free to use,
  study, modify, and share for any noncommercial purpose, including accepting
  donations for your own work. Commercial use requires explicit permission.
- **Documentation, theme packs, artwork** —
  [CC BY-NC-SA 4.0](LICENSE-DOCS) (credit required, noncommercial,
  share-alike).
- Third-party dependencies keep their own licenses; see
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Forks must keep the license notices intact. Paywalling features of Relay or
of a fork violates the license; donations-based support does not.

## Prerequisites

- JDK 17
- Android SDK Platform 36 and Android SDK Build-Tools

## Build

```sh
./gradlew tasks
./gradlew :composeApp:allTests
./gradlew :androidApp:assembleDebug
./gradlew :desktopApp:packageDmg
```

Install the debug APK with:

```sh
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

## Last.fm and ListenBrainz

Both work on Android, the Mac and the iPhone, one beside the other. ListenBrainz needs no key in the app: paste your user token from your ListenBrainz settings page into Settings, tracking.

Last.fm needs a key in the build. Since December 2026 a new key needs a paid Last.fm Pro account; older keys go on sending plays, but only a Pro key can read history, which importing older plays needs. Create a Last.fm API application, then add its credentials to the untracked `local.properties` file:

```properties
LASTFM_API_KEY=your_api_key
LASTFM_SHARED_SECRET=your_shared_secret
```

For GitHub's builds, save the same two names as repository secrets. A build without them works, and its tracking page says why Last.fm can't connect.

Use `CONNECT LAST.FM` in Relay, approve access in the browser, then select `FINISH CONNECTION` in the app. The session key and the token are encrypted with Android Keystore, and kept in the Keychain on the Mac and the iPhone. Plays wait on the device until the service accepts them.

## Privacy

Relay has no telemetry and no accounts. See [PRIVACY.md](PRIVACY.md) for
exactly what leaves the device and when.
