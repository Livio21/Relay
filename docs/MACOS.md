# Relay for Mac

`desktopApp` is Relay for Apple silicon Macs with macOS 11 or later. It shows the same screens as the Android app, from
`composeApp`, so a change there reaches both. The player, the library and the saved data are shared with the iPhone app.
What only a computer needs is in `desktopApp`:

| File | What it does |
| --- | --- |
| `Main.kt` | The window, the menu bar, and `RelayAppState` and `RelayAppActions` for the shared screens |
| `ComputerDevice.kt` | The files, tags and folders of a computer |
| `NativeAudio.kt`, `cpp/relay_audio_jni.c` | Hands the shared sound code to Kotlin |

And shared with the iPhone app, see `docs/IOS.md`:

| Place | What it does |
| --- | --- |
| `composeApp/.../host/LocalRelay.kt` | Joins the library, the player and what is saved |
| `composeApp/.../host/LocalLibrary.kt` | Reads the songs, tags and covers in the music folder |
| `composeApp/.../host/LocalPlayerEngine.kt` | The queue, repeat, and going on to the next song |
| `composeApp/.../host/Saved.kt` | Settings, likes, playlists, lyrics, plays and the queue, on the Mac in `~/Library/Application Support/Relay/relay.json` |
| `audio/relay_audio.c` | The sound: miniaudio for MP3, FLAC and WAV, Apple's own code for AAC, Apple Lossless and AIFF |

`RelayAppState.features` says which `HostFeature`s a platform has. The shared screens hide the rest, so a feature that comes
to the Mac later only has to be added to that set and given its actions.

## The desktop view

A window of at least 900 by 560 shows the desktop view, a smaller one the phone's screens. All of it is in `composeApp`:

| File | What it does |
| --- | --- |
| `DesktopWindow.kt` | What the host and the screens tell each other: the small player, menu commands, the window's own buttons |
| `DesktopView.kt` | The player bar along the bottom, the panels for lyrics and queue, the full player its cover grows into, the small player |
| `DesktopColumns.kt` | Artists, albums and songs, choosing several songs, the right click menu, dragging into the queue |

`RelayAppState.window` turns it on; Android leaves it null. The Standard, Wheel, Cassette and Pocket layouts and the cover's
tilt and material are the same code as on the phone.

Keys: Space plays and pauses, Return plays the chosen songs, Q adds them to the queue, L likes them, Escape goes back. The
rest are in the menu bar.

Right click opens the options for songs, albums, artists, playlist songs and the queue. The arrow keys walk through them.
Details you edit are kept in Relay's own file and leave the song file as it is. Deleting asks first and moves the file to the Trash.

## Not on the Mac yet

- Looking up song details and writing them into the song file
- Backups, and playing together with other devices
- Sources and downloads
- Equaliser, bass, fades and crossfade
- Importing theme packs, an own background picture
- Media keys and the Now Playing panel of macOS
- OGG and Opus files

Changing the speed also changes the pitch.

## Build

On a Mac with JDK 17 and the Android SDK:

```bash
./gradlew :desktopApp:run          # try it
./gradlew :desktopApp:test
./gradlew :desktopApp:packageDmg   # desktopApp/build/compose/binaries/main/dmg
```

The `macos-app` workflow does the same on GitHub's Mac, but only when started by hand: since Dec 30, 2026 pushes no longer start it,
because GitHub often has no free Mac. `android-release` puts that dmg in the release beside the APK when "Also build the Mac app" is ticked. The app has no Apple certificate, so macOS stops it the first time:
open it once, then choose **System Settings > Privacy & Security > Open Anyway**.

On Linux `:desktopApp:run` and `:desktopApp:test` work too, for development. `RELAY_HOME` moves the saved files, and
`RELAY_AUDIO_NULL=1` plays to nowhere on a computer without speakers.
