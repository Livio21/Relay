# Relay for iPhone

`iosApp` is Relay for iPhones with iOS 16 or later. It shows the same screens as the Android app, from `composeApp`, and
shares its player, library and saved data with the Mac app. What only an iPhone needs is small:

| Place | What it does |
| --- | --- |
| `iosApp/Relay` | The launcher in Swift, the icon, and `RelaySound.swift`, which hands the sound code to Kotlin |
| `composeApp/src/iosMain/.../phone` | Reading songs and their tags, the lock screen, choosing files, vibration, `PhoneRelay` |
| `composeApp/src/iosMain/.../ui` | Phone movement for the cover, clipboard, shaders |
| `composeApp/src/commonMain/.../host` | Shared with the Mac: `LocalRelay`, `LocalLibrary`, `LocalPlayerEngine`, `Saved` |
| `audio/` | Shared with the Mac: the sound code, on miniaudio |

`RelayAppState.features` says which `HostFeature`s a platform has. The shared screens hide the rest, so a feature that comes
to the iPhone later only has to be added to that set and given its actions.

## Where the songs come from

Relay plays the files in its own folder, which the Files app shows under **On My iPhone > Relay**. There are three ways in:

- **Add songs** in Relay's settings copies files chosen from the iPhone or iCloud Drive.
- In the Files app, copy or move songs into the Relay folder.
- With a cable, open the iPhone in the Mac's Finder, then **Files > Relay**, and drag songs there.

Songs in Apple's Music app can't be read as files, so Relay doesn't show them. Settings, likes, playlists, lyrics, plays and the queue are in
`Application Support/Relay/relay.json` inside the app. Removing the app removes the songs in its folder too.

## Not on the iPhone yet

- Looking up song details, writing them into the song file, and fetching lyrics online
- Last.fm, backups, and playing together with other devices
- Sources and downloads
- Equaliser, bass, fades and crossfade
- Importing theme packs, an own background picture
- HDR on the cover
- Songs from Apple's Music app
- OGG and Opus files

Changing the speed also changes the pitch.

## Build

On a Mac with Xcode 26.4, JDK 17 and the Android SDK, open `iosApp/Relay.xcodeproj`, choose a simulator and press Run. Xcode
runs Gradle for the Kotlin part. The version comes from `RELAY_VERSION` in `gradle.properties`.

The `ios-app` workflow builds it on GitHub's Mac, puts one song into the app in Apple's simulator, plays it, leaves the app
and checks that the song went on. Its pictures are in the run's download `relay-ios-check`. It also builds for a real iPhone
without a signature, and packs that as an `.ipa` in the download `relay-iphone`.

## On a real iPhone

iPhones only open apps signed with an Apple account, so a file from GitHub can't be installed the way an APK can.

- **Sideloading:** a sideloading app takes the `.ipa` from `relay-iphone`, signs it with your Apple account and installs it.
  With a free account it stops opening after 7 days, like an app from Xcode, unless the sideloading app renews it.
- **Free Apple account:** connect the iPhone to the Mac, pick your account under **Signing & Capabilities** in Xcode, and
  press Run. The app stops opening after 7 days until it is installed again from Xcode.
- **Apple Developer Program, paid each year:** needed for TestFlight and the App Store, and for an app that keeps opening longer.

If Xcode says the name `dev.relay.music` is taken, change the bundle identifier there to one of your own.

## Not checked

The lock screen's controls, vibration, phone movement and headphones need a real iPhone.
