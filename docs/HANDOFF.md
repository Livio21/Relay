# Handoff — next work items

Read `docs/PROJECT_GUIDE.md` first, then this. This file is the execution brief for the next agent session. Work top-down; each task is independently shippable. Polish functionality first — visual design comes later.

## Party mode, first version (2027-01-01, not released)

The owner asked for parties where only one person has the song. In this version the sound comes from the host's phone only.

- **`party/Party.kt`** in the shared code holds the guests, added songs, votes and skips. `arranged` gives the queue that the votes ask for and leaves
  the playing song alone. Most votes come first, and equal votes keep their order.
- **`party/PartyServer.kt`** in `androidApp` is a small web server with no library behind it. It listens on the hotspot's or the Wi-Fi's address only,
  never on mobile data. Every path starts with a random code, and sizes, times and the number of guests are limited.
  Guests get titles, artists and small covers, never a file, a folder or a source's address.
- **`assets/party.html`** is the guests' page. It asks for the state every two seconds and stops while it is hidden.
- **`PartyScreen.kt`** is the host's page. `onStartParty` is null on the Mac and the iPhone, so the row is not there.
- **Next:** sound on every device, where the host chooses at the start of a party. That sends songs to guests, which `IMPLEMENTATION_PLAN.md` rules
  out for Play Together, and needs much tighter timing. Also the same visuals on every screen.
- **Limits:** closing Relay ends the party. A plain web page can't keep a guest's screen awake.

**Not checked on a phone:** all of it. Above all whether guests reach the host on real Wi-Fi and on a hotspot, and whether it lasts with the screen off.

## Lagoon player and theme (2026-12-30, not released)

The owner asked for a player like the media player that came with computers around 2001. It is Relay's own drawing, with no logo, icon or name from it.

- **`LagoonPlayer.kt`** draws the whole player as one part, `PlayerPart.LAGOON`, like Pocket. Everything goes through `PlayerFunctions`.
- **The window** shows whatever `SoundPicture` draws for `VisualizerChoice`, so a new visualizer appears there by itself. The arrows step through
  `VisualizerChoice.entries`. `Appearance.withLayout` switches a visualizer on when Lagoon is picked and none was on.
- **The theme** is `relay.theme.lagoon` in `BuiltInThemePacks.kt`: dark blue colours for the other screens, with this player.
- **Left out:** a stop button, the title and menu bar, and the radio, disc and skin pages. Relay has nothing behind them.

**Not checked on a phone:** all of it.

## Mac builds are off for now (2026-12-30)

The owner asked for this, because GitHub often has no free Mac and that failed normal builds and two tries at releasing 1.7.0.

- **`macos-app`** runs only by hand. The comment at its top says how to run it for every push again.
- **`android-release`** makes a release with the APK alone, unless "Also build the Mac app" is ticked. To make that the default again, set the
  `mac` input's `default` to `true`. A release started by pushing a tag never builds the Mac app.

## Opening, HDR and cover stutters (unreleased, 2026-12-30)

- **Opening:** `LibraryUiState.Loading` is what the library is until the settings are read, so no page asks for a folder too early.
  `MainActivity.observeLibraryPersistence` first puts back the queue and the remembered songs, then checks the folder, and `refreshLibrary` waits
  for that. `holdFirstPage` keeps Android's opening picture until there is something to show, for a second at most.
- **`Track.sameInSession`** decides which songs of the queue the player is told about again. Before, a restored queue always differed, because it
  has no date added, and all of it was replaced.
- **Shaders** are read once per process, in `ShaderBrush`, and `prepareShaders` reads the two long ones off the main thread at the start.
- **HDR:** the window keeps its HDR colour mode on every page while HDR is chosen, and `CoverBrightness` asks for headroom in tenths. The light
  fades out in 350 ms and the headroom goes after it.

- **Now playing:** `STANDARD_CONTROLS` holds the new button row. A side with its own shuffle and repeat buttons gets the bigger three-button
  transport; a listener's own layout without them keeps the old one. `roomWithoutPicture` moves the names left when there is no artist picture.

**Not checked on a phone:** all of it. Whether the screen still jumps, and whether a phone uses more power with the HDR window on other pages.

## Eight visualisers with options and packs (unreleased, 2026-12-30)

- **`settings/Visualizers.kt`** holds the choices, a `VisualizerLook` for each (own option, colours, reaction, speed, beat), saved looks and packs.
  The strings are still saved as `WAVE`, their old name.
- **`SoundMemory.kt`** measures every band against how loud the song has been and finds the beats. It hands the last two seconds to the shaders as
  one 64 by 64 grey picture. **`VisualizerShaders.kt`** has the shaders, `VisualizerPicture.kt` draws them. With automatic detail, `DrawingPace`
  makes the picture coarser when the phone can't keep up.
- **`VisualizerPage.kt`** is the visualiser on the whole screen: swipe sideways for the next one, down to leave, tap for the buttons.
- **Packs** hold settings only, never shaders: `docs/VISUALIZER_PACKS.md`. They live in the appearance settings.
- **Older phones:** shaders need Android 13. Below it only flow, bars, strings and halo are offered, in a plainer drawing.

**Not checked on a phone:** all of it, above all how smooth it is, how it follows real songs, and the battery.

## First setup and several music folders (unreleased, 2026-12-30)

- **`SetupScreen.kt`** has the five pages. `setupOpen` in `RelayAppState` shows them over everything; `setupSeen` in the settings keeps them from
  coming back. Whoever already had a folder before the update doesn't get them. The look page changes the real appearance settings.
- **Folders:** the main folder (`storageRootUri`) holds downloads, backups and sync. `extraFolderUris` only add songs. A folder inside another
  one is refused, a song in two folders counts once, and a folder that can't be read keeps its songs' dates and places in playlists.
- **Database:** version 37, two columns in `relay_settings`. Backups leave the folders out, as they are about one phone.

**Not checked on a phone:** all of it, above all the folder picker, a card that is taken out, and the feel of the gestures.

## Lighter source search (unreleased, 2026-12-30)

- **`extension/SourceMemory.kt`** keeps answers for 10 minutes and pauses a source that was asked too often. It lives in memory only, for any app
  that runs extensions. `ExtensionSourceCoordinator` asks through it, and `forget` empties it for one extension after signing in or out.
- **`SourceSearchScreen`** asks only when `asked` changes: the search button, a field button, a listing or browsing. The tabs filter what is there.
- **`StripTabs.scrolls`** is for tabs whose number isn't known, **`StripSearch.onSearch`** adds the search button. Other pages use neither.
- **`metadata/OnlineCovers.kt`** gives every picture on Android an online address and 100 MB in the cache folder. `ArtworkCache` still keeps the
  covers of songs that are played or downloaded. Covers that need a source's own headers don't load in the list yet; no known source sends one.

**Not checked on a phone:** all of it, and real sources over the network.

## Depth add-on (2026-12-30, not released)

The owner compared Depth Anything with Google's subject cutout and chose Depth Anything "as an optional add-on".

- **`depth-add-on/`** is a second app, `<Relay's id>.depth`, with the model and ONNX Runtime. It has one way in, `DepthProvider.call("depth")`, and
  answers only an app signed with the same key. `androidApp/.../extension/DepthAddOn` asks it, checks a picked file and keeps the answers.
- **Why not a source repository:** released Relay versions stop reading a list that holds a kind they don't know, and the loader runs an extension's
  code inside Relay, without native libraries.
- **`ui/CoverDepth.heldDepth`** keeps edges, titles and straight frames still in what the model finds. `DepthFinder` is the shared interface.
- **The model** is fetched by the build and checked against its SHA-256. `-Pdepth.abi=x86_64` builds for an emulator, where Relay hides the add-on.
- **Left to do:** a place to download it from (suggested: beside Relay's APK in each GitHub release, which needs the add-on in `android-release`
  with the same key), and then a download button in place of the file picker. Raise `versionCode` when the model or its answers change.

**Checked on an emulator** with a tiny stand-in model: a wrong file is refused, the add-on installs, Relay starts it and gets an answer, the second
ask uses the kept answer, and removing it goes back to the guess.

**Not checked on a phone:** all of it, above all how long a cover takes and whether the phone lets Relay start the add-on in the background.

## 1.7.0 (2026-12-30)

- **Source search:** `extension/SourceSearch.kt` ranks, joins and retries, for every app. `ExtensionSourceCoordinator` asks the sources side by
  side and hands over each answer as it comes. A page goes on from where each source is (`sourceKey`), since one extension can hold several.
  `SourceSearchScreen` keeps songs that are on screen in place. `RelaySourceSearch` is optional for sources, see `docs/SOURCE_API.md`.
- **Repositories:** `RepositoryLookup` is a look at an address that trusts nothing; only the button on `AddRepositoryScreen` trusts. A link from
  outside the app may only start a look.
- **Shuffle from a picture:** the picture becomes a number in `playback/Shuffle.kt`; each host only picks and reads the file.
- **Fonts:** `RelayTheme` reads font, weight and capitals from the appearance settings, so use `RelayType` and never a font directly.

**Not checked on a phone:** all four, and a real repository and source over the network.

## Library, insights, widget and seek bar (2026-12-29)

The owner asked for the rest of the map in one build, then a release once it has been tried.

- **Shared:** `library/RememberedSongs` (the library between starts), `LibraryView` (`AutoList`, recent lists), `SearchText`,
  `model/Calendar` and `model/Insights`, `CollageScreen`, `ui/Picture` (what gets shared) and `SeekBar`, which every layout draws.
- **`ui/TapsWhenStill`** is the one guard against taps while a page moves. Put it on the moving page, not on buttons.
- **Seeking:** the bar holds the finger's place and seeks once on release. The small player's line never takes a touch.
- **Playback:** `CrossfadeHandover` keeps the fading player until the main one sounds. `StreamAddresses` forgets an address that
  failed, so it is asked for once more. `SavedQueue` is used by the app and by the service, which resumes without the app.
- **Widget:** Glance keeps a widget composed for a while, so its data is read inside `provideContent`. `WidgetAction` presses go
  to the service, and Android allows about ten seconds for one.
- **`TabStrip.kt`:** `StripPage` is the one strip with tabs, search and buttons for every upright page. Sideways and on a computer the
  same controls stand in the page. A page adds `LocalStripRoom` below its last row, and wraps the strip in `WithSongOptions` so that
  the options sheet covers it. Sheets, forms and the collage's size keep their own controls. The title bar stays at the top.
- **`UnderTitle.kt`:** a page that scrolls uses `pageScroll`, a lazy list `underTitle` and `pageRoom`, so its rows go on behind the title.
  A list with something fixed above it goes in `Below`. `HeaderAndList` hands its header to the list, which draws `LocalListHeader` first.
- **Shuffle:** `playback/Shuffle.kt` orders the queue for every app. A changed rule has to reshuffle the queue that is playing, which
  `saveAudioSettings` on Android and `LocalRelay.changeSettings` elsewhere do.
- **About this song:** `model/SongInfo`, filled by `host/SongFileInfo` from the file and, on Android, by `metadata/SongCredits`.
- **Appearance:** five pages in `AppearanceScreen.kt` and `CoverScreen.kt`. Put a new setting on the page where it is used, and don't
  make one depend on a switch on another page.
- **Cover:** wear and materials are numbers in `CoverMaterialShader`; saved numbers must not change. `ui/CoverDepth` splits a cover
  into front and back without a model. A model can replace the guess, see the depth add-on.

**Not checked on a phone:** all of it. Listen for the crossfade, and try the widget after Android has closed Relay.

## Online lyrics and tracking in the shared code (2026-12-29)

The owner asked why the Mac and iPhone apps lag behind. Online lyrics and Last.fm moved from `androidApp` to `composeApp`, and
ListenBrainz came beside Last.fm.

- **`online/OnlineClient`** is the one HTTP client, on ktor: OkHttp on Android, Java's own on the Mac, Darwin on the iPhone.
- **`tracking/`** holds `ListenTracker`, which decides what counts as a listen, and `TrackingService`, one per service. A new
  service needs a `TrackingApi` and an `AccountStore`.
- **Hosts:** Android keeps Room and Keystore behind small stores. The Mac and iPhone share `host/LocalTracking`, with waiting
  plays in `relay.json` and the secret in the Keychain, never in that file.
- **Changed:** a play waits only for services connected at that time. Before, plays also waited for a Last.fm that wasn't connected.
- **Keys:** `writeBuildKeys` reads `LASTFM_API_KEY` and `LASTFM_SHARED_SECRET` from `local.properties` or the environment.
  GitHub's builds had none until now, which is why the tracking page had no button. The owner still has to add the secrets.

**Not checked:** a phone, a Mac or an iPhone, and the real services. LRCLIB and ListenBrainz can't be reached from the build
computer, so their answers are tested from samples.

## Repairs, synced lyrics and the beat (2026-12-29)

The owner picked these from a map of the whole app, in this order. Each is its own commit.

- **Repairs:** the player pauses when headphones go. `FailedSongs` skips a song that can't play, up to ten in a row. Backups may be
  64 MB and writing refuses more. `PlayCounter` in the service counts plays, so the app may be closed. `DownloadQueue` keeps
  downloads in line and `DownloadKeeper` holds the app awake for them.
- **Lyrics:** `LyricsApi` asks LRCLIB first and Lyrics.ovh after it. Times are used only when the song's length fits within 3 seconds.
- **Beat:** `BeatEffects.kt` holds the finder, the flat check and the light's fixed limit. Don't loosen that limit: quick flashes can
  bring on a seizure. `Haptics.canTapBeats` is false on the iPhone and the Mac, so they don't show the switches.
- **Wallpaper:** it reads Relay's own sound, and `RECORD_AUDIO` is gone from the manifest.

**Not checked on a phone:** all of it. LRCLIB was not reached from the build computer either, so its answers are tested from samples.

## Relay for iPhone (2026-12-29)

The owner asked for an iPhone app. `docs/IOS.md` says how it is made and what it lacks.

- **Shared with the Mac:** the player, library, saved data and app state moved from `desktopApp` to `composeApp/.../host`, and the
  sound code to `audio/`. The Mac app keeps its window, menus, file access and JNI bridge.
- **`HostFeature.MUSIC_FOLDER`** is a folder the person picks. The iPhone lacks it, so the screens offer adding songs instead.
- **Swift stays small:** `PhoneRelay` takes a `SoundOutput`, which `RelaySound.swift` fills with the C functions, so Kotlin needs no cinterop.

**Not checked:** a real iPhone. See the end of `docs/IOS.md`.

## 1.6.0 (2026-12-29)

The owner asked for everything on `main` and a release for Android and Mac. The three sections below are what it holds.
`android-release` is started by hand with the version. It builds the Mac app through `macos-app` first, then the APK, and
publishes both in one release. The iPhone app came after it.

**Not checked:** the joined version on a phone.

## Menus, buttons and settings (2026-12-28)

The owner chose touch reaction and buttons first, then the other five steps, to bring the older controls into the design.

- **One reaction:** `RelayReaction` in `ui/RelayControls.kt` draws pressed, pointer over and keyboard focus. `RelayTheme` hands it to
  every `clickable`. Don't pass `indication = null` to a control; only areas that close something by a tap beside it have none.
- **One button:** `TransportAction` takes a `kind`: main, delete, quiet or normal. Labels are still written in capitals in the code,
  because theme packs with symbols look them up; `buttonText` turns them into ordinary text.
- **Tests:** `ControlsScreensTest` presses, points at and tabs to every kind. The small cover on the cassette doesn't tilt under the
  mouse; its test had passed only because the old reaction darkened it.

- **Settings:** `SettingControls.kt` holds `SwitchRow`, `PickerRow`, `TickRow` and `StepSlider`. They have no side padding of their own.
- **Sheet:** `RelaySheet.kt` is the one panel for menus and questions.
- **Lists that can be put in order:** `OrderedRows.kt`, for the queue and playlists.
- **Messages:** `RelayMessages` says a line, with an undo where one is possible, or asks a question. Ask only before deleting files or a
  playlist, removing a source and unpairing.
- **Text:** `RelayField.kt`.

**Left out:** names on hover for desktop icons, choosing a cover picture from the device, undo after going back to a file's own details.

## Relay for Mac (2026-12-28)

The owner asked for a macOS build. `docs/MACOS.md` says how it is made and what it lacks.

- **Shared screens:** `RelayAppState.features` holds what a platform can do, all of it by default, and the screens hide the rest.
  Android passes nothing and shows what it did before.
- **Mac app:** the old launcher listed files by name. It now reads tags and covers, keeps likes, playlists, lyrics, plays,
  settings and the queue, and has a menu bar and keys (space, Escape, Command with P, O, R and the arrows).

- **Desktop view:** columns, a player bar and a full player, chosen by the owner from mockups on 2026-12-28, the bar along the bottom at the owner's wish the same day; see `docs/MACOS.md`.

**Not checked on a Mac:** all of it so far. It was run on Linux with the same code; AAC, Apple Lossless and AIFF are read by
macOS and compile only there.

## Cover tilt and materials (2026-12-28)

The owner asked for a cover that tilts, with a material on it, moved by touch and by the phone.

- **One place:** `TiltingCover` in `CoverTilt.kt` wraps the cover in `CoverAndPicture`, so every layout has it. It only watches
  touches and never takes them, so taps, holds and slides are handled where they were.
- **Shader:** `CoverMaterialShader.kt` holds all five materials. It is drawn twice, first what the material hides, then the light it adds.
- **At rest** no frame loop runs. The cover flattens while pages slide, because it has to arrive flat. The material and the
  visualiser are drawn on the travelling cover too, so nothing appears after it lands.
- **Phone movement:** `PhoneMovement` is the only platform part. Android reads the game rotation sensor (no permission), only while
  the player is in view and the app is in front. `PhoneLevel` makes a new way of holding the phone level after a few seconds.
  The iPhone reads CoreMotion. Desktop has no sensor part; there the mouse tilts the cover.
- **Reduced motion** (the phone's or Relay's) keeps the cover flat. The material stays.
- **Options:** `CoverScreen.kt`, a page of its own behind Settings → appearance. `CoverTurn` holds on, degrees and speed, once for
  touch and once for phone movement. The cover on the page shows each change by moving to its corners once.
- **HDR:** off by default, only offered from Android 15 on a screen with HDR. `CoverBrightness` in `ui/` is called once, in `App.kt`,
  and puts Relay's window in HDR while now playing or the cover page is in front, then back to normal. The brightest light is an
  extra pass laid over the cover, because added light ends at normal white. It follows what the screen allows at that moment.
  Without HDR that pass is not drawn. The visualiser behind the whole player and the wallpaper don't use it.
- **One album:** `Appearance.albumMaterials` maps an album key to a material, the newest 200 are kept. Now playing sets it
  under the cover's held options.
- **Storage:** fields in the appearance JSON with defaults, so there is no new column. The first preview's shine, tilt and phone
  choices are not carried over.
- **Backup in a chosen folder:** after a folder is picked, Relay looks in its backup folders and offers the newest file it can read,
  through the existing restore.
- **Song details in files:** `SongRewriter` writes a copy with the tags, checks it, and only then replaces the song. A song that is
  playing or next is skipped. WAV, raw AAC and WebM cannot take the details.

**Not checked on a device:** smoothness, battery use, the sensor's feel and direction, how the tilt gets along with the slides,
HDR inside Relay (a separate test app showed a brighter shine on the owner's phone), the backup question, and writing details into files in a real music folder.

## 1.5.0 (2026-12-24)

The owner tried the third preview, approved it and asked for finer wheel steps and the release.
The three sections below are what 1.5.0 holds.

- **Wheel steps:** `WheelStep` in `Appearance.kt` holds the size and the angle: 1% every 6 degrees, 2% every 8, 5% every 12.
  Through the song the same number is seconds. Ticks come at most every 45 ms.
- **Fine volume:** a phone has few levels (often 16 or 30), so `FineVolume.kt` picks the level at or above the wanted percent
  and the player plays a little softer. The volume keys or another app end that.
- **Storage:** `wheelStep` is a field of the appearance JSON, so there is no new column. The database is version 36 with
  the same Room identity as in 1.4.0, and a backup written by 1.4.0's code restores.

**Not checked on a device:** the finer steps and ticks, and the volume between the phone's own levels.

## Polish after the second try on a phone (2026-12-24)

Seven points from the owner.

- **Back landed on insights:** a gesture kept an old copy of the back function, which counted sections from where the app
  opened. The older tests opened the app on settings, so they missed it. `SwipeScreensTest` now goes there from now playing
  and tries every settings page, by sliding and by Android's back.
- **Smoothness:** the whole app was reworked twice a second while music played, and several times during a slide. The place in
  the song is now read only by the small parts that show it. `FrameCostTest` counts the parts reworked per frame and fails
  if they climb: a tick went from 835 parts to about 5, a slide from frames of up to 1,738 to about 30 in all.
  Its times are software drawing on a computer and say nothing about blur or Flow on a phone.
- **Release type:** earlier previews were debuggable builds, which Android runs slower. `baseline-prof.txt` asks the phone to
  compile Relay's own code ahead. R8 stays off, since it was never tried on a phone.
- **Cover:** it was faded out on purpose under Flow and "Whole screen". It stays now, and `EdgesTest` checks every layout.
- **Winding:** `TapeWind.kt` eases the speed, `SoundMemory` supplies the sound, and the player is moved while it is silent.
- **Wheel:** `TurnCounter.kt` counts even steps and ignores the centre and the start point.
- **Pocket:** `PocketMenu.kt` holds the menu's state and rows, `PocketPlayer.kt` draws it. It is a player layout like the others
  and lives on now playing only.
- **Cassette:** `CassettePart.kt`. The still parts are drawn once, only the reels move.
- Cassette and Pocket use shading and round corners inside their own drawing, because the owner asked for the materials.
  The rows on Pocket's small screen are under 48dp, since the wheel is what moves through them.

## Polish after the first try on a phone (2026-12-24)

The owner tried the preview and sent fifteen points.

- **Back:** an edge swipe reached Relay both as a drag and as Android's back, so one swipe went back twice.
  `PageFlow` now owns both and one of them wins.
- **Background:** drawn once, outside the moving pages, from the pager's offset. The wide cover is clipped to its page.
- **Travelling names:** one text whose size, weight, spacing and colour are blended during the move.
- **Playback:** edits no longer rebuild the player's list. What was playing is saved by the service and is only
  written after it has been read. Known gap: the started order isn't saved, so after a restart
  turning shuffle off keeps the order as it is.
- **Holding:** one shared hold (`PlayerHold.kt`) for the cover and the five buttons. The sleep timer is in the playback service.
- **Deleting** goes through the folder permission the listener gave. A file that can't be deleted keeps everything.
- **Details:** `SongSearch.kt` makes at most two MusicBrainz queries per song, and `MusicBrainzApi.kt` repeats a busy
  answer for up to a minute. Empty answers are never cached. Details typed by hand start unticked.
  Measured 2026-12-24 on 30 real songs with messy names: 28 found, 0 with the old query. The other two aren't in
  MusicBrainz. About one request in six was answered at the first try, the rest were 503 or dropped.
- **Bars:** both system bars are transparent. Backgrounds and visualisers run behind them, nothing else does.

## Queue under the player, hearts and playlists (2026-12-24)

The owner's design round from the `test` branch, rebuilt on 1.4.0 after three rounds of mockups. `test` itself is unchanged.

- **Owner's choices:** the queue pushes the player up as on `test`; Edit opens 1.4.0's queue page;
  lyrics are 1.4.0's page; the cover is full width; the parallax between sections stays.
- **Where:** `Submenu.kt` (`Pull`, `WithSubmenu`, `frostedTop`), `MetroChrome.kt` (names and menu),
  `LibraryScreens.kt` (`TrackList`, `TrackOptions`), `PlaylistScreens.kt`, `ExtensionsScreens.kt`.
- **Shuffle:** the queue itself is kept in playing order, and the started order is kept beside it.
- **Watch out:** don't build the back action in `RelayAppContent` with an elvis into a `when` that
  makes lambdas. The compiler then loses the place of everything below it, and every open page
  starts anew. `aSongsOptionsStayOpenWhileTheSongPlaysOn` guards this.

**1.4.0 release:** published 2026-12-24 as a pre-release from `58373ef`, `Relay-1.4.0.apk`.

## The new design and the wallpaper fixes (2026-12-23, 1.4.0)

Built from the owner's approved plan and mockups. The rules are in `docs/INTERACTION_SYSTEM.md`;
this is what is where, and what is still open.

- **Wallpaper:** `WallpaperVisuals.kt` (common) holds all the maths: logarithmic bands, decay,
  wave, text colour from the cover. `WallpaperPicture.kt` draws the preview from it and
  `AlbumWallpaperService` the real one. It reads the sound from `LivePlayback.tap`, as the
  player does, and starts and rests with `LivePlayback.sounding`. No microphone permission is involved.
- **Song details:** `DownloadDetails.kt` and `RelayArtwork.kt`. Room v36 (`MIGRATION_35_36`) with
  matching backup and sync fields. Covers: 1200 px, then the original, then
  500 px.
- **Pages:** `PageFlow.kt` is the one strip that pages, names, covers and colour all read.
- **Artist pictures:** `ArtistPictures.kt`, MusicBrainz → Wikidata → Wikimedia Commons, whose
  pictures are freely licensed. The credit is stored with the picture. Off means no lookups.
- **Layouts:** `PlayerFunctions.kt` (what the player does) and `player/` (where things are).
- **Appearance:** `settings/Appearance.kt` is stored as one JSON text in the settings row, so a
  new choice needs no migration; unknown values fall back. `RelayPresentation` and
  `RelayChrome` keep the theme's values and the listener's choices apart, which is why a theme
  change or Reset can't lose either. The preview draws the real screens at a smaller scale.
  The own picture is a shrunk copy in `ThemeAssetStore` under `OWN_PICTURE_PACK`.

**Not checked on a device:** sound reaction, wallpaper on the home screen, the volume wheel,
vibration, turning the phone, the picture picker, speed of the blurred background on older
phones. The MusicBrainz, Wikidata, Commons and Cover Art Archive answers were tested with fixed
samples only, because those sites were out of reach where this was built. iOS sources were
updated but not compiled, which needs a Mac.

**Small things left:** while the player rises, the title briefly passes over the artist line.
Details are kept in Relay's database and not written into the downloaded file. The Keys layout
was rejected by the owner; don't add it.

## Audio quality (2026-12-20)

One host setting, three values: **High / Medium / Low**, shared by streaming and downloads.

- `RelaySettings.audioQuality` defaults to `HIGH` and is shown only where source extensions
  can honour it (`RelayAppState.supportsAudioQuality`, Android). `AudioSettings` uses the
  existing picker sheet. Room v35 adds `relay_settings.audioQuality`; backups round-trip it and
  reject unknown values.
- Source API adds the optional `RelaySourceQuality.applyQuality(String)` hook, implemented as
  a no-op by `BaseRelaySource`. It receives `high`/`medium`/`low` after settings and before
  search/browse and before each lazy stream/download resolution. It is additive at the base
  API — no manifest or catalog level bump. Quality-aware sources must keep `streamUrl = null`
  in search results; eager URLs are used as returned.
- Honouring sources (in `relay-extensions`): **Tidal** orders LOSSLESS/HIGH/LOW by the request;
  **Jamendo** probes FLAC/mp32/mp31 in quality order; **Soulseek** prefers lossless or a matching
  bitrate and no longer exposes its old Preferred format setting. Audius, FMA, ccMixter, and
  Octave have one fixed stream and inherit the no-op. Jamendo's old Preferred quality setting was
  removed too.
- Cached `relay-extension://` resolutions are cleared when the setting changes. The setting is
  not applied to local files, and there is no host transcoding.
- Checks: `:composeApp:desktopTest` 140 / 0, `:androidApp:testDebugUnitTest` 79 / 0, and
  `:androidApp:assembleDebug` pass. All extension modules' `testDebugUnitTest` pass (Tidal 13,
  Jamendo 10, Soulseek 16, Audius 7, Octave 4, FMA 1, ccMixter 1). Published in Relay 1.3.0 and
  extensions 0.3.25 (see the release record below). No device verification was run.

**Relay 1.3.0 and extensions 0.3.25 (2026-12-20):** Host 1.3.0 published as a pre-release at
https://github.com/Livio21/Relay/releases/tag/v1.3.0 (android-release run 50637747021 for
`67b6678`; tag `v1.3.0`). Downloaded `Relay-1.3.0.apk`: versionName **1.3.0**, versionCode
**103000**, SHA-256 `891e26d6afac65161d4a0354ad4dc1b49fc12db9a09308aef1ffe6f40b20c95d` matching
its `.sha256`; size 14,842,283 bytes. `android-ci` run 50637481410 passed on `67b6678`.
Extension CI run 50637447911 passed and published **0.3.25** at tag `relay-25`; the signed
catalog (commit `5696e01`) lists all seven sources at 0.3.25, Tidal API 4–4, others 2–2.
1.3.0 carries the pivot interaction system (`9ed1193`), the shared audio quality preference
(`67b6678`) and the Tidal 0.3.24 rate-limit record. Still pending: device verification (no
adb device attached) of the interaction system, audio quality tiers, Tidal sign-in and
playback.

## Interaction system (2026-12-20)

Owner approved two mockups (`docs/mockups/interaction-system.html` and
`interaction-system-2.png`) and the system is implemented. The rulebook is
**`docs/INTERACTION_SYSTEM.md`**. Read it before adding a screen, tab, sheet or header.

What changed:

- **One depth ladder.** Section → tab → disclosure → page → sheet → dialog. Back peels one
  layer. Pivot section switches are lateral and clear the page stack
  (`RelayNavigationState.replace`); pages push (`pushPage`), tabs/disclosures/sheets change
  in place (`update`). Settings categories stay inline **disclosures**, not pages; system
  back closes the open one without changing the hub. `SettingsSubmenu.REPOSITORIES` is gone
  and an external repository link now opens Sources → Repositories (the old path pointed at
  a settings accordion that no longer exists).
- **Now Playing state is no longer local.** `RelayDestination.playerSheet` (`PlayerSheet`
  LYRICS / OPTIONS), `queueOpen` (now a page) and `lyricsEditorOpen` replace the local
  `drawer` in `ExpandedPlayerSurface`, the dead `lyricsOpen`/`playerOptionsOpen` mixing and
  the unreachable Queue function. Queue is reachable again from its icon and keeps
  reorder/remove/clear. The lyrics sheet now actually loads lyrics (it never did before),
  and EDIT LOCAL opens the editor. Opening a page from a sheet drops the sheet from the
  back entry, so back lands on the plain Now Playing page.
- **Frosted animated hub.** `MetroPageHeading` stays one persistent layer; the title,
  sliver, chevron and back arrow animate in place (`AnimatedContent`: directional
  slide+fade for sibling sections, crossfade for type changes). The blurred current cover
  sits under an ink scrim, so the continued player sheet may slide beneath the hub (the
  old clipping bug was intentional overlap with no frost). Page hubs say the **parent
  section** (`library`, `sources`, `playing`), not `ALBUM`/`ARTIST`.
- **Sheets use one shell.** `RelaySheet` (settings pickers and the shuffle-profile editor)
  matches `MetroPlayerDrawer`: ink scrim, full-width bottom panel, title once as a signal
  kicker, close X, ≥56dp rows, check on the selection, back/scrim/X dismiss. "PLAYER
  OPTIONS" is no longer printed twice. Pickers are no longer centred dialogs.
- **Library has one toolbar row.** `LibraryToolbar`: search, CLEAR, sort (tracks/liked) and
  a single album-layout cycling button (was a separate three-button density row plus a
  count row). Library tab underline now slides (`animateDpAsState`). Added `RelayIcons.Sort`
  and `RelayIcons.Check` (Material paths, no new dependency).
- **Parallax.** `ui/RelayMotion.kt`: pager offset drives the ambient artwork (0.14 of its
  width), Now Playing artwork (0.05) and identity text (0.02) in a lazy `graphicsLayer`
  read. Ambient is scaled 1.3× so the shift has no edge. Reduced motion (MotionDurationScale
  scale factor 0) zeroes the offsets; pivot still swipes. No gyroscope.
- **Settings accordion** lost its one-sided accent rail; the expanded body is a bordered
  panel. Queue page header is now `queue` hero title + count kicker in the page grammar.
- Tests: `RelayDestinationTest` rewritten for the lateral model (pivot replace, page push,
  sheet back, transient update, bounded stack, no back at a section root). New offscreen
  screenshots: `relay-player-sheet`, `relay-queue-page`, `relay-settings-disclosure`,
  `relay-album-page`, `relay-pivot-mid-swipe`. `initialDestination` parameter on
  `RelayAppContent` exists for this.

Checks run 2026-12-20 (JDK 17, Corretto): `:composeApp:desktopTest` 139 tests / 0 failures
(includes the new screenshots), `:androidApp:testDebugUnitTest` 78 / 0,
`:androidApp:assembleDebug` passes. `RelayDestinationTest` is now 10 tests (includes
`backOneLayer`: sheet → disclosure → page, and page-over-disclosure). **Not device-verified**
(no adb device attached): pivot animation on a real phone, frosted hub over real artwork
(screenshot scenes have no artwork), reduced motion, picker sheet and accordion back on the
CPH2649.

Open polish: page push/slide transition (the hub animates; the page still swaps), and
animating the Insights range underline if it should match the library tabs.

## State as of 2026-09-04

Audited 2026-11-16: the v1.0 feature scope is code-complete; the release gate in
`docs/RELEASE_CHECKLIST.md` is still outstanding. Audit cleanup the same day:
removed the unused `model/TrackTags.kt` (plan §5.1.1 says add it when insights
consume it), cleaned leftover Kotlin/JVM configuration from the root
`build.gradle.kts`, folded the changelog's `Unreleased` section into 1.0.0, and
corrected the stale status claims below.

Everything below is DONE, building, tested, and installed on the test device (CPH2649):

- **Source API v2** (`relay-source-api`, VERSION=2): paged `search(query, page)`, `getListings()`/`browse()`, lazy `resolveStreamUrl()`, media headers, schema-driven source settings. Extensions **extend `BaseRelaySource`** — the interface has NO default methods (desugared `$-CC` companions don't resolve across the APK boundary; never add interface defaults to the ABI).
- Extension UX: SOURCES/INSTALLED/AVAILABLE/UPDATES tabs, per-source browse with listing chips + LOAD MORE, one-tap updates, source settings form, INCOMPATIBLE state handling.
- App decomposed: `App.kt` is the nav shell; screens live in `PlayerScreens/LibraryScreens/SettingsScreens/MetadataScreens/PlaylistScreens/QueueScreens/ExtensionsScreens/UiKit.kt`. Android side has `ExtensionSourceCoordinator` and `MetadataRepairCoordinator`.
- Playlists at parity: detail screen with in-playlist search, play/reorder/remove/rename/delete, cross-source entries with display snapshots (never stream URLs), universal ADD TO PLAYLIST picker, create+add in one step.
- Shuffle profiles (`playback/Shuffle.kt`): Fisher–Yates, image-seeded, grouped by ARTIST/ALBUM/TITLE. Host-side only; ExoPlayer shuffle stays off.
- Theme engine: `RelayColors` is snapshot-state; `applyThemePack()` recolors live. Import/apply/remove in Settings → THEME PACKS.
- Navigation: back stack only holds sub-screens (swipes replace); playlist detail, the queue, and the lyrics overlay are sub-screens; OS back = close sub-screens then confirm-exit. **Anything that takes over or covers the screen must live in `RelayDestination`, never in local `remember` state, or back cannot reach it.**
- **Lazy stream resolution** (`extension/ExtensionStreamUri.kt` + `extension/ExtensionStreamResolver.kt`): persisted extension tracks carry a `relay-extension://<extId>/<srcId>/<trackId>` placeholder; `PlaybackService`'s `ResolvingDataSource` rewrites it to a fresh URL + source headers just before load. Playlists queue every track — nothing is skipped for being remote. Resolver LRU is cleared whenever installed extensions or source settings change.
- **Queue screen** (`QueueScreens.kt`): reachable via QUEUE in the expanded player; play-from-index, reorder, remove, clear; PLAY NEXT / QUEUE actions on library rows and extension result rows. Pure edit helpers in `playback/QueueEdits.kt`.
- **Library search & sort** (`LibraryView.kt`): case-insensitive search over title/artist/album, sort TITLE/ARTIST/ALBUM with blanks last, pinned first, hidden excluded.
- **Offline downloads are real** (plan §9 item 1): a downloaded track now plays from storage instead of streaming. `ExtensionStreamResolver` checks `offline_downloads` before touching an extension, and the host swaps in the local URI wherever a queue is built. Settings → STORAGE lists downloads with sizes, per-item DELETE, and DELETE ALL (removes the file through SAF and the row).
- **`RelayAppContent` takes `(state, actions, modifier)`** — the 90-line manual forwarding layer in `RelayApp` is gone and the composable's 88 parameters with it. Adding a feature now touches the state/actions field and its usage, not four signatures.
- **Restored queues keep remote tracks**: `queue_entries` carries the same display snapshot as playlist entries, and `restoreQueueIfAvailable` rebuilds anything missing from the local library as a placeholder track (or its offline copy). Killing the app mid-playlist no longer drops the remote half of the queue.
- **Loudness normalization** (plan §9 item 2, partial): `PlaybackService` reads ReplayGain tags from ID3/Vorbis frames via `onMetadata` and composes fade × gain into one player volume (`applyVolume()` — never set `player.volume` directly again). Attenuates only, never boosts, so nothing clips. Setting lives under Settings → AUDIO → LOUDNESS, default off. Pure logic + tests in `playback/ReplayGain.kt`.
- **Gapless**: verified as working by default — `setQueue` hands ExoPlayer one `setMediaItems` list and nothing in the path defeats it. The only thing that does is a configured fade, which the fade settings now say out loud.
- **Insights view** (plan §9 item 5, partial): sixth pager page showing plays, estimated listening time, and top tracks/artists/albums over 7 days / 30 days / year / all time. `listening_history` rows now carry a display snapshot; older rows are resolved against the library at read time, and anything still unattributable is shown honestly as `Unknown` rather than dropped. Aggregation is pure (`model/Insights.kt`) and tested. Listening time is an estimate — Relay records when a track started, not how long it was heard — and the UI says so.
- **Partial downloads** can no longer masquerade as music: the scanner skips `.part` files, a startup sweep deletes ones left by interrupted transfers, and starting a download clears stale partials for that track.
- **Timed lyrics / karaoke view** (plan §9 item 6): lyrics render as an overlay on the artwork behind a dark gradient — current line bright, next line muted — and follow playback. Plain lyrics still render as plain text; nothing is guessed. Parser and cue lookup are pure (`model/Lyrics.kt`) and tested against the formats real files use (repeated timestamps per line, 1–3 digit fractions, `[offset:]`). The local editor can also insert the live playback timestamp in valid LRC format. No schema change — LRC is stored in the existing `track_lyrics.content`.
- **Landscape is a Cover Flow browser** (`CoverFlowScreens.kt`): rotating the Now Playing page gives full-bleed album covers turning in perspective with mirrored reflections, plus a transport row — no page heading, no docked mini player. Tap a cover to play it. Orientation is derived from `BoxWithConstraints`, so it stays platform-neutral.
- **The player engine adopts the media session's queue** when the activity is recreated (rotation, process restart while the service lives). Media items carry `relay.sourceId`/`relay.trackId` extras so the queue rebuilds exactly instead of showing an empty player.
- **Repository import accepts shorthand**: Settings → SOURCE REPOSITORIES takes `owner/repo` or a GitHub page URL and expands it to the raw `repository.json` (branch honoured from `/tree/<branch>`), with a PASTE button for the clipboard and the resolved URL shown before import. Expansion is a pure tested function (`extension/RepositoryShorthand.kt`); insecure or malformed input is rejected rather than upgraded, and the existing descriptor + signing-key review still gates trust.
- Room DB is at version 34. Migrations also cover local profiles/history provenance, chart specifications, wallpaper choices, download storage limits, and the existing persisted playback state.
- **Album-art live wallpaper** (Phase 4A.3) is build-verified: each `WallpaperService.Engine` owns its own bitmap and coroutine scope; it reads only Relay's validated `cacheDir/relay-artwork` file URIs from the persisted now-playing snapshot. Settings → WALLPAPER opens Android's system preview/picker; Relay never changes wallpaper silently. The preset persists artwork fit, background, title visibility/position/size, ambient-blur/reflection effect, strength, and bars/wave visualization. Sound reactivity is opt-in and needs no permission; the wallpaper asks `LivePlayback.tap` for the bands of Relay's own sound about 30 times a second while it is visible, and does not store/export audio. Visualizers use Canvas so they render consistently across wallpaper preview and active surfaces. Device verification remains: preview + active wallpaper, local embedded/cached art, no-art fallback, title privacy, track switch, effect/visualizer rendering, and app-process recreation.
- **Offline download storage limits** (plan §4.1 "Storage and offline"): Settings → STORAGE exposes a cycling storage limit (UNLIMITED / 1 / 2 / 5 / 10 / 20 GB), AUTO CLEANUP toggle, usage vs limit in the downloads header, and manual EVICT EXCEEDED when over limit with auto cleanup off. Oldest downloads are removed first; enforcement runs after each new download when auto cleanup is on. Settings persist in Room v34 and round-trip through backup.
- Publishing pipeline (user-approved, repo `github.com/Livio21/relay-extensions`): build APK → sha256+size into `index.json` → `scripts/sign-index.sh` → commit+push → `gh release create <tag> app-debug.apk`. Catalog currently serves FMA, ccMixter, Audius, Octave, and Soulseek at 0.3.18 (`relay-18`, all five APKs, same signer). ccMixter's file host 403s without a `Referer` from its own site, so the source declares one via `getMediaRequestHeaders()` — the API returning JSON proves nothing about the media, so always fetch a real file URL before publishing (see `EXTENSION_AUTHORING.md` §1.4).
- Catalog entries may declare an optional HTTPS `supportUrl`. Relay validates it from the signed catalog and renders a host-owned SUPPORT button in extension details; add it to `index.json` and re-sign before publishing.

Build/verify (JDK: `export JAVA_HOME=/Library/Java/JavaVirtualMachines/amazon-corretto-17.jdk/Contents/Home`):

```sh
./gradlew :composeApp:desktopTest :androidApp:testDebugUnitTest :androidApp:assembleDebug
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

## Release track toward v1.0 (added 2026-08-25)

`IMPLEMENTATION_PLAN.md` gained **Phase 10 — First public release** via an owner-approved plan correction; agents may treat that phase as the active contract without further permission.

Owner-approved decisions: code under PolyForm Noncommercial 1.0.0 (`LICENSE`) + docs/assets under CC BY-NC-SA 4.0 (`LICENSE-DOCS`); distribution via GitHub Releases only for v1; branding stays `Relay` / `dev.relay.music`; donations allowed, paywalled forks not.

**Completed (2026-08-25 session):**

- Governance docs: LICENSE, LICENSE-DOCS, THIRD_PARTY_NOTICES, PRIVACY, CHANGELOG, CONTRIBUTING, FORKING, AGENTS.md; README license/donate/download/privacy sections; CI workflow `.github/workflows/android-ci.yml`.
- Audit fixes: launcher icon (adaptive + monochrome + legacy PNGs) and `app_name` resource — **release blocker cleared**; archived tracks excluded from library view (+ test); keyed `libraryView` computation in `App.kt`; queue screen is a lazy LazyColumn; `LocalMusicSource` skips unchanged files via revision cache; ambient artwork strips skip playback ticks; EQ sliders and insight tabs meet 48dp.
- Features: sleep timer (OFF / END OF TRACK / 5–60 min, cycles in player MORE), `.lrc` import/export via SAF pickers, lyric offset nudge (±100 ms over `[offset:]`, pure helpers + tests).
- Refactor stage 1: `SleepTimerController`, `LyricsController` (load/save/fetch + lyrics state), `DownloadsController` (delete/limits/cleanup/eviction) extracted from `MainActivity`; new `platform/UserMessaging.kt` (`DiagnosticsLog` ring buffer + `UserMessenger`) records every notice/failure these controllers produce.
- Release engineering: `RELAY_VERSION` single source in `gradle.properties`; androidApp derives versionName/versionCode (`major*100000+minor*1000+patch*10`); desktop `packageVersion` mirrors it; release signing reads untracked `keystore.properties` and falls back to the debug key so clean clones always build; `docs/RELEASE_CHECKLIST.md` (verification matrix + publish runbook).

**Completed (2026-08-25 session, continued):**

- **Haptics system (T1)**: shared `haptics/Haptics.kt` contract (actions/patterns/intensity + pure resolver, `LocalRelayHaptics`, desktop no-op default); Android `platform/AndroidHaptics.kt` maps patterns onto HapticFeedbackConstants (API-30 gates) with waveform compositions for DOUBLE_CLICK/RISE and amplitude scaling; call sites on TransportAction, library rows (SELECT_TRACK), favorites, queue reorders, insight tabs, throttled seek ticks; Settings → AUDIO → HAPTICS cycles OFF/SUBTLE/MEDIUM/STRONG; **Room migration 33→34** (`relay_settings.hapticIntensity`) + backup archive round-trip.
- **Theme pack schema v2 (T2/T3)**: new validated fields — `chrome.buttonRadiusDp` (-1 inherits), `typography.titleUppercase`/`typeScale` (0.85–1.25), `transportLayout` TEXT_ROW/CENTERED_ICONS/SPACED_BAR (expanded player only; actions unchanged), `showIndexRail`, `haptics.actions` map (fail-closed enums). v1 packs stay valid; old hosts reject v2 fields loudly via `ThemePackReader.requireOnly`. Consumers: button-shaped TransportAction chrome (`relayButtonChrome/Border`), three transport arrangements in `PlayerScreens`, rail toggle, `asThemedTitle()` casing at title render sites, global type scale in RelayType. Tests: ThemePackSchemaTest matrix.
- **Asset backgrounds (T4)**: `extension/ThemeAssetStore` — magic-byte sniffed JPEG/PNG/WebP ≤2 MB ≤2048 px copied into `filesDir/theme-assets/<packId>/`; packs store opaque hash tokens; host resolver injected via `RelayPresentation.assetResolver`; ASSET background now really renders (missing file → safe panel fallback); Settings → THEME PACKS gains BACKGROUND IMAGE per custom pack; REMOVE cleans stored assets; catalog packs still refuse binaries.
- **Showcase packs (T5)**: Zune upgraded (uppercase titles, SPACED_BAR, THUD haptics), new **iPod Classic** built-in (light palette, 6dp rounded panels + 24dp pill buttons, CENTERED_ICONS, rail hidden, TICK select), Material3 demonstrates v2 fields.
- **Wallpaper Editor v2 (T6)**: new full-screen `wallpaper/WallpaperEditorScreen` opened via Settings → WALLPAPER → EDIT COMPOSITION as a `RelayDestination` sub-screen. Real rendered canvas (canvas color, artwork FILL/FIT, live title/artist/album/clock/progress) replaces the old wireframe preview; drag to move (center-snap at 0.02), corner handle to resize, tap to select; always-synced fine-tune steppers (±0.01 X/Y/W/H/op), 3×3 anchor grid, font/align/visibility cycles; element chip rail with layer FRONT/BACK and add/remove keyed by index (fixes label-collision selection); local draft + explicit SAVE/CANCEL with capped undo/redo (25) — no more DB write + service broadcast per gesture. Old dialog-picker element form removed from WallpaperSettings (filters remain form-based for now). Pure math (`moveElementLayoutBy`/`resizeElementLayoutBy`/`snapNormalized`/`formatClock`) unit-tested.

**LAN pairing UX (2026-08-25, owner-requested):** hosts now advertise via NSD (`LanAdvertiser`, `_relay-sync._tcp.` / `_relay-play._tcp.`, registered while a hosted session lives, unregistered on cancel/leave/session-end/onDestroy) and show a QR of `sync/LanPairingLink.encode()` (`generateLanQr`, ZXing). Guests use SCAN NETWORK (`LanBrowser` → tappable host list) or SCAN QR (`ScanContract`) instead of typing HOST:PORT — manual entry still works as fallback. Trust model unchanged: pinned keys + user-compared pairing code remain the security boundary; links carry only mode+address. New androidApp-only deps named per convention: `com.google.zxing:core` / `com.journeyapps:zxing-android-embedded` (both Apache-2.0, added to THIRD_PARTY_NOTICES). Device checks to add: advertise→discover→join round-trip both modes, QR scan joins correct mode, malformed QR rejected with message, advertiser gone after cancel/leave/app death.

**Automated pre-verification pass (2026-08-26, CPH2649 over adb):** fresh debug APK (sha256 `432bd16d…f206439`) installed over the previous build with `adb install -r` — **Room migration 33→34 ran against the device's real database**: app launched, process stable, zero fatal exceptions, installed extensions (Octave/ccMixter/FMA 0.3.16) and library intact; pager navigation, playlists page, extensions page, empty-state, and mini player all render; **the new adaptive launcher icon renders correctly on device**. Stopped when the device locked (owner keyguard). Still needs human hands: Settings → AUDIO HAPTICS row, ADVANCED export, DEVICE SYNC discovery/QR UI, playback/QR/wallpaper/haptics-feel blocks of the matrix. Note: an externally-added `repositories {}` block in the root `build.gradle.kts` broke `FAIL_ON_PROJECT_REPOS` once configuration-cache was invalidated; the block was removed (other root-file additions preserved).

**Haptics root-cause fix (2026-08-26, verified on CPH2649):** three compounding layers, all fixed and device-verified — (1) `android.permission.VIBRATE` was missing, so direct `Vibrator.vibrate()` threw SecurityException that `runCatching` swallowed; (2) raw `createWaveform` amplitudes are quantized by the Oplus HAL onto its weak prebaked TOUCH segment (strength ~1054) regardless of `USAGE_PHYSICAL_EMULATION`; (3) `performHapticFeedback` primitives ignore Relay's amplitude entirely. `AndroidHaptics` now plays **composed native haptic primitives** (`PRIMITIVE_CLICK/THUD/TICK/QUICK_RISE`, scale from the intensity setting) with `USAGE_PHYSICAL_EMULATION`, falling back to predefined `EFFECT_CLICK` family → raw waveforms → view constants. Device-verified via `dumpsys vibrator_manager`: primitives reach the motor as `From [P0]` at **strength 1600** (vs 1054 waveform / 1000 old path). Failures log under `RelayHaptics`. QA-tap lesson: disabled TransportActions (CREATE PLAYLIST with blank name) correctly never vibrate; uiautomator-dump navigation is the reliable way to drive taps.

**Remaining before tag (in order):**

1. Refactor stage 2 is **complete** except the deliberately deferred LAN-sync/play-together controller: extracted so far — sleep timer, lyrics, downloads, extension-install pipeline, Last.fm account flow, and **backup/sync archives (`library/BackupRestoreCoordinator`: storage+stream export, restore-plan preflight, AtomicFile safety snapshot → transactional restore, `.relaysync` write/merge)** — all with identical user messaging routed through `UserMessenger`/diagnostics log. `MainActivity` is ~2,380 lines, down from ~2,680; dialogs and SAF launchers remain in the activity by design.
2. Device verification additions for this session's features: apply each built-in pack (transport variants, rail toggle, uppercase titles, haptic feel per intensity), theme background import → apply → render → remove cleanup, wallpaper editor gestures vs fine-tune sync, SAVE updates the live wallpaper without restarting it, dirty CANCEL discards, undo/redo bounds, extension install/update/uninstall through the coordinator path, Last.fm connect/import/unlink through its controller, backup/sync round-trips through `BackupRestoreCoordinator`.
3. Execute `docs/RELEASE_CHECKLIST.md` §3 device matrix on CPH2649 against that final build; fix fallout; re-run until green.
4. Runbook §4: keystore.properties → assembleRelease → apksigner verify → sha256 → tag → GitHub Release.

Post-v1.0 refactor candidates: extract the LAN-sync/play-together controller (after its device verification), then Settings → Advanced diagnostics-log growth cap review if long sessions need it.

Post-v1.0 candidates, in rough order: filter editing inside the wallpaper editor, chart artwork tiles, theme-pack live preview, visualizer styles as app-update catalog + data-only pack parameters (decision recorded above), desktop sync/extensions parity, Windows/Linux packaging.

**Metro default view (2026-11-16):** first slice implemented. New default palette/type roles (`RelayTheme.kt`), host-owned Material icon set (`RelayIcons.kt`), 48/200 section hub with a 64dp next-section title-only sliver and full-screen section menu (`MetroChrome.kt`), fixed full-width borderless `Fit` hero art with a 16dp top gap (no vertical player scroll; the expanded player is the Now Playing pager page, so horizontal drag moves the view), one five-control media row, full-width queue/lyrics/options drawers with an invisible reserved base; opening grows a panel and translates the whole player up without reflow, crossfades between panels and reserves bottom padding, and a universal `RelayMarqueeText` (`PlayerScreens.kt`/`ui/RelayMarqueeText.kt`), album-first library with tracks/albums/artists/liked modes, 3-up/2-up/list border grid and density picker (`BrowseScreens.kt`/`App.kt`), current-album accent, a small bottom recently-played strip backed by `model/RecentlyPlayed.kt` (+4 tests), and artist sections with 2.5-card rails. The title strip now renders a blurred current-cover background behind a translucent dark scrim and sits above the pager content, so translated player art remains visible behind it. The section menu now uses full-bleed current cover art from the corners, a 30/60/10 art/list/tattoo split, a profile signature (no duplicated section title), a fading list background, a public-domain rose tattoo and tap-outside dismissal; Settings submenu back returns to the Settings root. Offscreen Compose screenshot tests render Now Playing, Library, Insights, Sources, the sections menu and Settings (`composeApp/build/screenshots/`). `:composeApp:desktopTest` (129 tests), `:desktopApp:compileKotlin`, `:androidApp:compileDebugKotlin`, `:androidApp:testDebugUnitTest` and `:androidApp:assembleDebug` pass. An isolated `.dev` debug package was installed on the CPH2649-class device for a hub/section-menu smoke test, then removed; the full device matrix and a real-library Library/player pass are still pending. Remaining: ambient artwork parallax (the page drag itself is native), and the remaining Insights/Sources plus Settings submenu content restyle. The Settings root now uses borderless Metro rows. The shared `CollectionHeader`/`CollectionDetail` now serves album, artist and playlist; the mini has a blurred artwork underlay; the UI uses a bundled Inter variable font (OFL) with the system sans as fallback.

**Theme engine scope (2026-11-16):** `docs/THEME_ENGINE_SCOPE.md` maps what extensive skins would require (semantic light/dark colors, per-role type/shape/artwork, navigation shells, player presentations, home, click wheel, authoring/preview, and a trait-based recipe model); `docs/mockups/theme-directions.html` shows five directions and `docs/mockups/theme-studio.html` shows the recipe editor/Theme Studio. Research only; no theme engine code changed.

**Album/artist browsing (2026-11-16):** shared `LibraryBrowse.kt` groups the visible library into albums and artists; `BrowseScreens.kt` adds the Library TRACKS/ALBUMS/ARTISTS modes plus album and artist detail screens; a new `onPlayTracks` intent queues the album or artist list instead of the whole library. Grouping and destination tests are green; `:composeApp:desktopTest` passes (123 shared tests). A rendered HTML mockup of the four browse states lives at `docs/mockups/album-browse.html` (PNG beside it). Android host wiring is in `MainActivity` and compiles (`:androidApp:compileDebugKotlin`); the new Library grid and touch targets still need a real-library device pass.

Spotify parity research (2026-11-16) lives in `docs/SPOTIFY_PARITY.md`: realistic items (home/mixes/radio, playlist import/share, casting, a Subsonic source, Last.fm-based friend activity/taste, a nearby screen with post-pairing Last.fm enrichment, a paired LAN circle for in-room playback, and a hotspot-first proximity transport) versus non-realistic ones (Spotify catalog, Spotify-style social/cloud, AI DJ, cars). NFC and Quick Share SDK notes are in the doc. It is research, not a commitment or a plan change.

Source-extension platform research (2026-11-17) lives in `docs/SOURCE_CANDIDATES.md`: which music services convert into source extensions under the source API, with live endpoint checks, effort/verdict per platform, and a suggested build order (OpenSubsonic, Jamendo, Bandcamp, Jellyfin, Phish.in, Relisten, JioSaavn, Mixcloud, Internet Archive, SoundCloud). The owner's 2026-12-17 policy decision (recorded in `relay-extensions/EXTENSION_AUTHORING.md` §1 and `docs/SOURCE_CANDIDATES.md`) makes personal-use DRM/account sources eligible: Relay provides the extension surface and signed catalogue but does not audit, endorse, or take responsibility for what an extension accesses; the extension handles any DRM/decryption itself and returns a playable URL (usually loopback). Open decisions remain (HTTP LAN servers, live-radio track kind, per-source download constraints, publication of specific sources). Research only.

**Jamendo lossless source (2026-11-17):** `relay-extensions/jamendo-source` is a new source that plays Jamendo's Creative-Commons catalogue as FLAC (16/44.1) with an `mp32` fallback when an artist has no lossless master. Search/browse use one track-shaped request per page, artwork fetches directly, and the stream URL needs no key or headers. The user's free client ID (devportal.jamendo.com) is a source setting; nothing is embedded. Verified live against the API (search, artwork `200 image/jpeg`, `206 audio/x-flac`, FLAC probe on five sampled tracks), 9 unit tests and `assembleDebug` pass, and the APK is installed as a package on the CPH2649. Not yet in the signed catalog: Relay does not scan sideloaded packages, so publishing needs the index entry, signature and release upload. Jamendo intermittently answers valid requests with `success` and zero rows; chart/browse pages retry once, pagination follows `headers.next`.

**Future direction decision (2026-08-25, owner-approved):** visualizers and "custom shader" effects ship as **standalone app updates** (trusted host-rendered style catalog fed by the existing FFT band pipeline); theme packs may only *select and parameterize* host styles through a future data-only schema section (like wallpaper presets today). Shader/visualizer executable code never ships inside packs — this upholds the plan's no-downloaded-executable-rendering-code rule across platforms.

**Staleness corrections (2026-08-25):** RAINBOW shuffle is **implemented** (`playback/Shuffle.kt`, artwork-hue bucket grouping) despite the old backlog note below; the lyric editor already inserts timestamps (`stampLrcLine`, STAMP button). The offset-nudge UI and `.lrc` import/export both landed in the v1 release track.

## Conventions (do not break)

- No DI framework, constructor params only. No new dependencies without naming the feature that requires them.
- Shared UI is platform-neutral; Android/desktop fulfil `RelayAppActions` intents. New UI state goes in `RelayAppState`, new intents in `RelayAppActions` (with defaults so desktop keeps compiling).
- Every Room entity change needs a migration + DB version bump + backup archive read/write fields (`RelayBackupArchive.kt` — old backups must keep restoring).
- Never persist stream URLs, credentials, or secrets. Extension responses are untrusted bounded input.
- Non-trivial logic gets one small test (`composeApp/src/commonTest` or `androidApp/src/test`; real `org.json` is already a test dep).
- Design system: rectangular, 1dp `RelayColors.Line` borders, `RelayType` styles, text-button `TransportAction`, 48dp touch targets, semantic descriptions on everything actionable.

## Where this sits in IMPLEMENTATION_PLAN.md

Phases 0–6 and 8 are done. Phase 7 is a macOS local-player subset only; desktop Last.fm/persistence, sync, and Windows/Linux packaging are out of scope for v1.0. Phase 9's ordered feature list stands at: **1 downloads/offline ✅** (including storage limits/cleanup), 2 gapless/replay-gain/crossfade ◐ (Media3 gapless, ReplayGain and bounded Android crossfade are implemented; the crossfade still needs a physical-device transition check), 3 equalizer ✅, 4 search ✅ (library + cross-source; no full-text index yet — not needed at this size), 5 profile/insights/charts ◐ (profile/history import/calendar/chart export done; chart artwork tiles remain deferred), 6 timed lyrics + karaoke ✅ (LRC playback sync, the STAMP timestamp-capture editor, ±100 ms offset nudge, and `.lrc` import/export are done; network lyric sources still return plain text only), 7 wallpaper preset editor ◐ (artwork/title/effect/visualizer controls persist; device visual checks remain), 8 data-only themes ✅, 9 spectrum/waveform ◐ (bars/wave wallpaper renderer only), 10 audio-reactive wallpaper ◐ (Android-only, permission-gated), 11 shuffle profiles ✅, 12 multi-device sync ◐ (Android wired/LAN/play-together foundation done; physical two-device checks and desktop parity remain). Phase 4A is implemented: the Glance widget exists and the live-wallpaper renderer/picker is ready for device verification.

**Wired sync baseline** (Phase 9.3) is implemented and build-verified. Settings → DEVICE SYNC creates a checksummed, versioned `.relaysync` file in `Relay/sync/` (or a user-selected destination) and explicitly imports one. The bundle omits queue, device settings, music, stream URLs, credentials, APKs, and artwork caches. Import is transactional and non-destructive: favorites/history/charts are added, exact history duplicates are skipped, playlist name/content collisions become separately preserved `(... SYNC)` playlists, and conflicting flags/metadata/profile values are durable, visible records. For new conflicts, the user can explicitly keep local or apply the validated received flags, metadata, profile, or chart value; old notice-only records remain dismiss-only. Physical two-install round-trip remains required.

**LAN data, selected music, and play-together foundation** are now exposed in Settings → DEVICE SYNC and build-verified on Android. A visible host/join session uses an Android Keystore RSA identity, pinned peer public keys, a user-comparable pairing code, RSA-OAEP session-key wrapping, and sequenced AES-GCM frames. The same secured socket carries the bounded `.relaysync` exchange and an optional selected-music archive. Music transfer has a SHA-256 archive identity, resumes a matching cache partial, displays its prepared size, and still verifies every file before Relay indexes it. Waiting/active sessions have explicit cancel controls; saved peers are listed and can be unpaired; battery-saver and metered-network notices are visible. `PLAY TOGETHER` is foreground-only: the host sends logical local-track identity plus a SHA-256 content digest, timing and pause state; guests match their own local file, apply a clock probe, show drift, and require an explicit `RESYNC` for a visible seek. It never sends audio, stream URLs, source credentials, or extension binaries. The host closes the session after pausing or leaving. Automated tests cover the crypto tamper path, secure loopback pairing/frame exchange, a data-plus-selected-music loopback exchange, and a logical play-together command; physical two-device transfer/pairing/drift checks and desktop parity are still required before Phase 9.3 can pass its gate.

`composeApp/sync/RelayLanProtocol.kt` owns the versioned LAN protocol names and AES-GCM frame context. Android now consumes it, and the desktop adapter must consume it rather than copy protocol strings/AAD construction. The existing desktop player (`desktopApp`) has a native local-audio engine, but no sync identity store, transport, or UI wiring yet.

Do **not** edit IMPLEMENTATION_PLAN.md (agent protocol §9) — record progress here instead.

## Task 1 — Crossfade (the remaining half of plan §9 item 2)

**Implemented, pending physical-device verification.** `PlaybackService` retains one authoritative `MediaSession` player. Only during the final one-second lead window does it create a non-session `ExoPlayer` for the next queue item; it releases that preloader on handoff, skip, pause, errors and service shutdown. The 50 ms existing fade ticker ramps both players during the overlap, while the authoritative player remains the source of notification, queue, scrobble and now-playing state.

The user-facing `Crossfade` setting is persisted and defaults to off. It is capped at four seconds and at half of a short track. Native EQ and bass boost use the existing sequential fade instead: Android's effects are bound to the authoritative audio session and must not process only one half of an overlap. ReplayGain is read by the preloader and carried through handoff.

## Task 2 — Theme effect rendering

**Implemented.** `RelayTheme` renders bounded, host-owned `GRAIN` and `VIGNETTE` Canvas overlays, whole-app `GRAYSCALE` / `DUOTONE` color filters, and a bounded `BLUR` graphics layer. It has no animation loop, package-supplied shader, remote asset, or executable code. Effect state is copied only when a validated pack is applied; the Zune built-in pack now visibly renders its grain and vignette.

## Task 3 — Plan §9 item 5: profile, Last.fm import, calendar, charts

**Implemented, pending device verification.** INSIGHTS now has an editable, backupable local profile; explicit Last.fm history import (at most 1,000 historical scrobbles); provenance/deduplication; an unlink action that either preserves or, after a confirmation, removes only imported Last.fm events; time ranges, totals, rankings, and calendar; and saved reproducible album-chart specs. A saved chart can be rendered on-device as a private text-first PNG and sent through Android's share sheet. It makes no metadata/artwork calls. Artwork tiles remain deferred until the host has a reliable cached-artwork mapping for historical album records; never bulk-fetch while rendering a chart.

## Task 4 — Download storage limits (plan §4.1 "Storage and offline")

**Implemented.** Settings → STORAGE now cycles a download limit, toggles automatic oldest-first cleanup, shows usage against the limit, and exposes manual EVICT EXCEEDED when auto cleanup is off. Enforcement runs after limit/cleanup changes and after each successful download when auto cleanup is enabled. Pure eviction selection is tested in `OfflineDownloadEviction.kt`.

## Backlog after these (rough value order)

- Album/artist browse entities in the source API — additive `BaseRelaySource` methods + host screens; batch ABI churn into one version bump.
- RAINBOW shuffle — **implemented** in `playback/Shuffle.kt` (artwork-hue buckets over cached artwork hues); needs on-device verification with varied artwork, not new extraction work.
- Extension install flow extraction from `MainActivity` (~220 lines welded to activity launchers — careful pass).
- Optional follow-up to the state/actions flattening: group the still-flat `RelayAppState`/`RelayAppActions` fields into nested `LibraryUi`/`PlaybackUi`/`ExtensionUi`-style holders and hand each screen its own group. Lower value than the forwarding-layer removal that already landed — do it only if the flat lists start causing mistakes.
- Media3-native queue edits (`moveMediaItem`/`removeMediaItem`) instead of the whole-queue rebuild in `MainActivity.applyQueueEdit` — only if the re-prepare becomes noticeable.
- Downloads for playlist tracks whose source is uninstalled still fail with a clear message; consider offering "install extension" from that toast.
- Desktop parity: desktop JSON-RPC extensions only handshake; desktop has no extension UI or LAN sync wiring.
- Phase 4A Glance widget — verify all three size buckets and keyguard hosting on device; live wallpaper device checks remain.

**Soulseek source extension published (2026-09-03, owner-authorized):** new `soulseek-source`
module in `relay-extensions` — a direct Soulseek P2P client (server login with the user's own
account from source settings, bounded FileSearch collection, QueueUpload/TransferRequest/F-connection
peer transfers) that serves streams from a loopback-only HTTP server with Range support. Published
as catalog 0.3.18 (`relay-18`, all five APKs, same signer fingerprint, catalog signature verified).
Guidelines now allow account-based and P2P sources (`EXTENSION_AUTHORING.md` §1.1/§1.5/§2/§8;
note in `relay-android-extension-template/README.md`). Extension-side codec/parsing/ranking covered
by `SoulseekSourceTest` (11 tests incl. the shared contract). **Not yet verified on a live network**
(login + search + play + download on device needs the owner's Soulseek account; queued slots > 4 min
fail with a message).

**Soulseek disk spool (2026-11-17):** peer transfers no longer buffer the whole file in memory. A
`TransferBuffer` now spools to a temp file (default `<java.io.tmpdir>/relay-soulseek`, overridable
via the new "Spool folder" source setting) and serves ranges from disk, so hi-res and long FLAC
files stream instead of being rejected. The file cap went from 64 MiB to 2 GiB, stale `.part`
spools older than 24 h are swept on engine start, and `release()` deletes the spool. A writable-dir
failure falls back to the old 64 MiB memory buffer. `SoulseekSourceTest` (11) plus the new
`TransferBufferTest` (5) pass and `assembleDebug` succeeds; device playback of a >64 MiB FLAC still
needs the owner's account and a connected phone.

**Host support for P2P sources (main repo, committed 2026-09-04 in `21e8f07`, green):**
`isValidMediaUrl` accepts `http://127.0.0.1|localhost` only, `network_security_config.xml` permits
cleartext for loopback only and is referenced from the manifest, `RemoteTrackDownloadClient` accepts
loopback origins without relaxing HTTPS elsewhere. New `LoopbackMediaUrlTest` + extended
`RemoteTrackDownloadClientTest`, both covered by the last green
`:composeApp:desktopTest :androidApp:testDebugUnitTest :androidApp:assembleDebug` run. A build
containing this commit enables the published Soulseek extension; live-network login/search/play/
download verification is still pending.

## Device/test notes

- Phone: CPH2649 over adb; `adb install -r`, then test flows manually. FMA extension 0.2.2 installed via the live catalog.
- Manual smoke test for the lazy-resolution path: add an FMA track to a playlist → force-stop Relay → reopen → play the playlist. It must stream without re-searching (the placeholder resolves in the service).
- Soulseek device checks to add: install Soulseek from AVAILABLE, enter account in its settings, search returns ranked audio, a track plays, DOWNLOAD saves a file, denied/queued peers surface a readable message, and force-stop does not strand the loopback port.
- If a new FMA release is needed: bump version in `relay-extensions`, follow the publish pipeline above (tag `fma-vX.Y.Z`). Publishing to GitHub requires the user's OK per action.
- Last.fm needs `LASTFM_API_KEY`/`LASTFM_SHARED_SECRET` in untracked `local.properties`, or in the environment.

**Source UX implementation (2026-11-17):** Phase 1 plus repository browse is implemented: repository-first Sources root (search, local library, installed sources, inline updates with per-source/update-all, repositories, add repository, global search/refresh), a searchable repository browse sub-screen with all/installed/updates/available filters, a source-detail review layout with one primary action and signed-by/access summary, and removal of the duplicate Settings repository form. No tabs. Updates stay user-initiated; automatic checks are not wired yet. The full owner brief remains in `docs/SOURCE_UX_PLAN.md`.

**Source UX plan (2026-11-17, owner-decided):** `docs/SOURCE_UX_PLAN.md` now follows the owner's repository-first model. No bundled/curated/default repository; users add repositories themselves and browse that repository's sources. User-facing terms are **Sources** and **Repositories**. One Sources root with local library, installed sources, repository list and Add repository; one repository browse screen; source detail with install review and inline settings; one repository-management screen (removing the duplicate Settings form). Updates are always user-approved; automatic update *checks* are opt-in and check-only. No source UI code changed yet.

**Text input fix (2026-11-17):** the app uses Compose Foundation `BasicTextField`, not Material `TextField`; most fields went through the custom `MetadataField`. The String-based overload can lose selection when the caller recomposes, and the default cursor brush was invisible on the dark surface. Added `ui/RelayTextField.kt`, which keeps a local `TextFieldValue`, preserves selection, syncs external clears/imports, and draws a Signal cursor. Migrated all editable fields (library/playlist/source/settings/profile/repository forms); the lyrics editor already used `TextFieldValue` and now has a visible cursor. Tests/build pass; an Android typing smoke test was blocked because the phone was locked, so this needs a real typing check.

**Source sign-in groundwork (2026-12-19):** host-managed browser accounts are implemented for Android source extensions. Source API level 3 adds optional `RelaySourceAccount`/`RelaySourceAccountSpec`; the host keeps API level 2 sources loading and accepts catalog source ranges across levels 2–3. Relay runs OAuth 2.0 authorization-code + PKCE S256, handles `relay://oauth/callback` (singleTop), refreshes tokens, and stores access/refresh tokens encrypted under `noBackupFilesDir` (Android Keystore, per-extension files; no DB/settings/backup). Source details now load account metadata with settings, show a disabled `LOADING SOURCE…` primary while loading, use `SIGN IN WITH <provider>` when signed out/failed, `BROWSE MUSIC` when connected, show the error under the action, and offer `SIGN OUT OF <provider>` when connected. Account sources are skipped by global search until connected; playback resolution reloads and applies a fresh token. The sign-out/uninstall/settings-removal paths clear tokens and caches. New tests cover PKCE RFC vector, auth URL, token parsing, account-spec validation, encrypted JSON codec, and level-3 catalog compatibility. `:composeApp:desktopTest :androidApp:testDebugUnitTest :androidApp:assembleDebug` pass (the desktop screenshot tests needed a writable `user.home` for Skiko), and `:fma-source:app:testDebugUnitTest` passes against the updated API jar. Not yet verified end to end with Tidal: the owner's Tidal developer app (named Relay) has redirect `relay://oauth/callback` and scopes including `user.read`, `collection.read`, `playlists.read`, `playback`, `search.read`; its client ID was supplied in the next entry. No Tidal extension existed at that point.

**Tidal source extension (2026-12-19):** `relay-extensions/tidal-source` is an API-3 source that originally implemented `RelaySourceAccount` on the source; it now implements the account on its factory (see the sign-in-button fix below). The owner's public Tidal developer-app client ID is the default `client-id` source setting (editable), and scopes are `user.read playback search.read collection.read`. `RelaySourceAccountSpec` points at `https://login.tidal.com/authorize` and `https://auth.tidal.com/v1/oauth2/token`. The host's OAuth token exchange and refresh now include the `scope` field (as Tidal's auth SDK does); this was added after the initial sign-in groundwork. Search uses `https://api.tidal.com/v1/search/tracks` with country from `https://openapi.tidal.com/v2/users/me` (`user.read`) when available, falling back to the optional `country` setting or the device locale. A blank search or the Favorites listing calls the account's v1 `/users/{id}/favorites/tracks` endpoint. Playback requests v1 `/tracks/{id}/playbackinfo` at `LOSSLESS` then `HIGH` and only returns a URL from an unencrypted `application/vnd.tidal.bts` manifest; preview, encrypted and unsupported manifests become explicit errors. No DRM decryption or player-SDK path is implemented. Static Tidal request headers are the Android-style ones used by the public `hifi-api` reference. It was published by the extension CI as Tidal 0.3.20 (`relay-20`): run 50540537301 (build + publish) succeeded and the catalog update is `c3aa545`; the catalog entry's SHA-256 is `8f0459d969f303951d697abe3c52b2db16f2d32f43c631fb2dc9a54d8058aeda`. The host commit is `1e9d6b0`; its android-ci run 50540534075 passed and uploaded the new `relay-debug-apk` artifact. The template README commit is `6ee7079`. `:tidal-source:app:testDebugUnitTest` (6 tests incl. shared contract) and `:tidal-source:app:assembleDebug` pass; host tests were re-run after the `scope` change. **Still not live-verified**: no Tidal access token has been taken through the API. The allowed-scope screen did not list legacy `r_usr`; whether the v1 search/favorites/playbackinfo endpoints accept tokens with only the new granular scopes is the first thing a sign-in will show. Next gate: install Relay 1.1.0 pre-release and Tidal 0.3.20 from the catalog, complete the browser sign-in, and check search, favorites, lossless playback, sign-out, and error paths on the CPH2649.

**Relay 1.1.0 pre-release (2026-12-19):** `RELAY_VERSION` is 1.1.0 and `CHANGELOG.md` has a 1.1.0 section. The android-release workflow no longer defaults its version input; it now requires MAJOR.MINOR.PATCH, checks that it matches `gradle.properties`, and for workflow_dispatch refuses an existing tag. That guard was added after a manual dispatch using the old default `1.0.0` rebuilt and overwrote the v1.0.0 pre-release's APK assets while tag v1.0.0 still points to `9db55f5`. Release dispatch run 50543014835 succeeded; tag v1.1.0 points at `0d02cf7`. The GitHub pre-release has `Relay-1.1.0.apk` + `.sha256`; I downloaded and verified versionName 1.1.0, versionCode 101000, and sha256 `6a5982ddb674e3f4e4bceb3552b0d49ef6e58a2fc879bd99f6bb8a1ab3d4c6e9`. The signer is still the same `CN=Android Debug` certificate as the v1.0.0 pre-release, not a production-signing key. Android CI 50542731737 passed. Tidal live sign-in remains unverified.

**Source search failure handling and installed-source entry fixes (2026-12-19, after 1.1.0 feedback):**
- Source search timeouts were cancelling the whole query. `AndroidExtensionLoader` used `withTimeout`, whose `TimeoutCancellationException` is a `CancellationException`; the coordinator rethrows those, so the search job died and the screen stayed on `SEARCHING…`. Loader calls now use `sourceCall` (`withTimeoutOrNull`) and throw a transient `ExtensionTimeoutException`; a listings timeout is caught separately so it no longer discards tracks the search already returned.
- Any search/browse failure, including a timeout or network error, was calling `disableExtension` and persisted the source as disabled with the network error as its reason. Host-contract failures now throw `ExtensionContractViolation` and are the only failures MainActivity disables for. Timeouts, network failures and account gates leave the source enabled and are shown in `extensionSourceMessage` (`Free Music Archive: The source took too long to answer.`); contract rejections say `… was disabled: …`. A signed-out account source now says `Sign in to <provider> to search <name>.` instead of silently disappearing.
- An installed source row only opened when the catalog contained its exact installed version — i.e. exactly when no update existed. With an update available the row was not clickable, so settings, sign-in and BROWSE became unreachable. `InstalledExtension.detailCatalogEntry` now prefers the latest trusted row for the source, falling back to the installed snapshot; Sources and its legacy catalog screen use it. Selected detail entries are re-resolved against the current catalog in App.kt, so the screen does not stay on the version just updated.
- The detail screen gates BROWSE on the installed, enabled source rather than on `installed.version == catalog.version`; UPDATE is a separate action below it. The duplicate ENABLE SOURCE (top and bottom) is gone, an enabled source keeps its DISABLE control, and settings reload when the installed version changes. A missing trusted entry now produces an empty settings schema instead of leaving the primary action on `LOADING SOURCE…` forever.
- Count labels say `1 update`, `1 source`, `1 album`, `1 track`.
- Not fixed this pass: `UPDATE ALL` still calls `onInstallExtension` once per update, which opens one dialog per update at once and cannot stage more than the first download. Device verification of these fixes is pending (no adb device was attached); `:composeApp:desktopTest :androidApp:testDebugUnitTest :androidApp:assembleDebug` pass.

**Sources hierarchy (2026-12-19, owner approved the mockup):** installed source rows are now a single tap target again (name, status, chevron) — the inline DISABLE/UPDATE button stack is gone from the list; controls stay only on rows that cannot open details (orphaned/unresolved catalog rows). Source detail is ordered: primary action → source settings and account → update row (`installed → catalog` + UPDATE) → DISABLE/UNINSTALL → collapsible `repository & signature details` (permissions, signer, package, artifact, size, disclaimer). The header shows enabled/disabled + installed version instead of catalog size when installed. Repository browse drops its second in-content back row; the shared top heading is the one back.

**Relay 1.1.1 pre-release (2026-12-19):** The source-search fixes and approved Sources hierarchy are in `309e0ec` (two commits: fix `a1d1b61`, release prep `309e0ec`). `android-release` workflow run 50549603117 succeeded for `main` at that SHA, creating tag `v1.1.1` and the GitHub pre-release `Relay 1.1.1` at https://github.com/Livio21/Relay/releases/tag/v1.1.1. I downloaded both assets and verified `Relay-1.1.1.apk`: SHA-256 `ccb66f18c79e1b91acd7f5af95e317eed1e3e190a5ee73a64053c954daab65b2` matches its `.sha256`; package `dev.relay.music`, versionName `1.1.1`, versionCode `101010`. Signer is still the `CN=Android Debug` certificate (SHA-256 `f76bf298f7cc03314ec83b2f37d8c4896ad9a267e8eede3a65be2a235cf233d3`), not a production key. On-device verification of these fixes is still pending; no adb device was attached. `UPDATE ALL` remains the known unfixed item.

**Tidal sign-in button fix (2026-12-19):** After installing Relay 1.1.1 and Tidal 0.3.20, the Tidal detail screen had no `SIGN IN WITH TIDAL`. Root cause: `AndroidExtensionLoader.loadBlocking` only cast the loaded entry object (the factory) to `RelaySourceAccount`; Tidal implemented the interface on the source returned by the factory, so `LoadedRelaySource.account` stayed null. The host now collects account implementations from the entry and every created source (`relaySourceAccounts`), identity-deduplicates them, and still enforces the one-account rule; `SourceAccountDiscoveryTest` adds 3 tests for source/factory/direct-source discovery. Commit e422180; Android test count 74, `assembleDebug` passes, android-ci run 50550748911 green. To unblock the already-installed 1.1.0/1.1.1 hosts, Tidal now implements `RelaySourceAccount` on `TidalSourceFactory` and forwards spec/token to its single source. Extension commit 29eb968; extension CI run 50550751649 green; catalog commit 2bd4153 has Tidal 0.3.21 (`relay-21/tidal.apk`, sha256 `693447bbc5b5a9af016ef7ef20dc32ea2eab9439e2f414caaa6f63d162454e63`). Next: refresh Sources, update Tidal to 0.3.21, then the sign-in button should appear. Live Tidal sign-in is still not verified; this host fix is not in any app release yet.

**Device-code source accounts (2026-12-20, app 1.2.0):** Tidal's dashboard cannot grant legacy `r_usr`, and every documented Authorization Code endpoint that names a granular scope also requires `r_usr`/`w_usr`; the official API path was blocked. With the owner's personal-use approval the source moved to Tidal's limited-input device-code client. Host support is source API level 4: `RelaySourceApi.DEVICE_ACCOUNT_VERSION = 4`, `RelaySourceAccountSpec.deviceCode(...)` (device authorization URL, token URL, client ID/secret, scopes, optional separate refresh-client ID/secret), and a manifest/factory/catalog range of 4–4. Level 2–4 sources are accepted by the host; the device-code spec is refused on an API-3 source.
- Relay POSTs `client_id` and `scope` to the device-authorization endpoint, opens Tidal's code-prefilled verification page in the browser, polls `urn:ietf:params:oauth:grant-type:device_code` at the provider interval, and stores the resulting tokens in the existing encrypted no-backup account store. `ExtensionAccountStore` keeps the pending device code, URL, spec and client secrets in an encrypted `pending-device` record; `PendingAccountSignIn` remains for browser sign-in. `ExtensionAccountManager` gained begin/await/cancel/prompt helpers; cancellation leaves pending for resume after process death, a success or failure clears it. The host keeps the poll Job per extension, cancels it on removal/sign-out/cancel, resumes it when details open, and calls `deviceSignInPrompt` when reconstructing source-account state.
- Source detail UI adds `SourceAccountStatus.PENDING`: primary `OPEN <PROVIDER> AGAIN`, the waiting message, and a `CANCEL SIGN-IN` action; errors/expiry return to `SIGN IN WITH <PROVIDER>`, connected remains `BROWSE MUSIC` / `SIGN OUT OF <PROVIDER>`. Mockup: `docs/mockups/source-device-signin.png/.html` (agreed after the mockup-only turn).
- Tidal extension: factory API 4, manifest 4, device authorization `https://auth.tidal.com/v1/oauth2/device_authorization`, token URL unchanged, scopes `r_usr w_usr w_sub`. It uses the community limited-input device client with a separate refresh client pair (the same pair split used by hifi-api). The old `Tidal client ID` setting is gone. The four credentials are supplied only through `RELAY_TIDAL_DEVICE_CLIENT_ID/SECRET` and `RELAY_TIDAL_REFRESH_CLIENT_ID/SECRET`: local builds read the environment, the extension CI workflow passes repository secrets into the build and publish jobs, and the extension's README marks the APK personal-use only because it embeds them. The source repo contains no literal client secret.
- Tidal `getAccountSpec()` now returns null when the build has no device credentials, so credential-free fork builds still compile and the contract tests run both configured/unconfigured states. `SourceAccountDiscoveryTest` (3 tests) covers account detection on factory/source, `ExtensionDeviceOAuthClientTest` drives the start + pending + success poll against a loopback HTTP server, and three more OAuth tests cover device response parsing, field validation, and encrypted pending codec round-trip.
- Validation: `:composeApp:desktopTest` (129), `:androidApp:testDebugUnitTest` (78), `:androidApp:assembleDebug` pass; `relay-extensions` full `build` passes (Tidal 7 tests including the shared contract) with the CI credentials in the environment. `:tidal-source:app:testDebugUnitTest` also passes with credentials absent (account spec is null). Still not live-verified. Next gate: publish host 1.2.0 + new Tidal extension, install, sign in, then test search, favorites, playback, sign-out and error/expiry.

**Device-code releases (2026-12-20):** Host app **1.2.0** published as a pre-release at https://github.com/Livio21/Relay/releases/tag/v1.2.0 (release run 50556633813, tag v1.2.0 at `9c9cd2d`, `Relay-1.2.0.apk` sha256 `a4f2f86901a17b30dfa0bc19ce430acd818e51ef11f6f40751a62f0616b35713`, versionCode 102000). The android-ci run for the release commit was 50556122553 and passed. Tidal **0.3.23** is published at `relay-23` with catalog api range **4–4**; its sha256 is `966da4684e80c2563d8bdfd8311efbcb9f394295df69013ce9b25f4d1e0069ae`. The first publish (0.3.22, run 50556124888) carried the correct API-4 manifest but the existing Tidal catalog row stayed api 3–3 because `scripts/update-index.py` only applied metadata to new entries; I fixed it to refresh metadata on existing entries (`eff01c8`), republished 0.3.23 (run 50556467826), and verified the signed catalog. GitHub secrets `RELAY_TIDAL_DEVICE_CLIENT_*` and `RELAY_TIDAL_REFRESH_CLIENT_*` feed the build-time BuildConfig fields; no literal client secret is in the deployment source. Installed **Tidal 0.3.22 is unusable** (manifest 4 vs catalog 3–3); update to **0.3.23** on Relay 1.2.0. Next gate: install 1.2.0 + Tidal 0.3.23, sign in via the device page, then search/favorites/playback/sign-out/expiry. Live Tidal device sign-in has not yet been run; the endpoint and response shape were checked live without approving an account.

**Tidal rate-limit backoff (2026-12-20):** The owner asked about Tidal's request limits after the device-code launch. Research: Tidal publishes no fixed request ceiling; 429 carries `Retry-After` (community clients treat 403 bodies mentioning abuse/suspension as an anti-abuse cooldown and stop sending requests). Implemented `TidalRequestGate` in the Tidal extension (commit `82df498`, extension CI 50636542371, catalog commit `571faa4`): all API calls share an in-memory cooldown; 429 uses `Retry-After` (numeric seconds or HTTP date, else 60s); 403 whose body mentions `abuse`/`suspend` starts a 30-minute cooldown; waits are capped at 24h and an existing longer cooldown is never shortened. The gate fails requests immediately with a message containing the wait; it does not sleep/retry. A rate-limited playback now rethrows instead of immediately trying HIGH, and the empty-search favorites fallback and country lookup rethrow the cooldown instead of swallowing it. The cooldown lives only in the loaded source instance; the host's token-refresh calls are not covered by it.
- Published **Tidal 0.3.24** at `relay-24` (`sha256 76ddeb111f9d66abc9035176b5c742a029754d6dc00c793ac4bb04ea7cf0b4f1`, catalog API 4–4). No host app release is needed; update the extension via Sources. Tests: Tidal 12 (5 new for Retry-After parsing, cooldown state, anti-abuse detection, and no HIGH fallback after a rate-limit), 0 failures; extension CI build/publish green. Live sign-in and download testing remains pending.
