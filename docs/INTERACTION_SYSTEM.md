# Relay interaction system — the pivot

_Defined 2026-12-20 from the approved mockups in
[`mockups/interaction-system-2.html`](mockups/interaction-system-2.html)._
This is the rulebook for navigation, layers, motion and parallax. New screens follow it
rather than inventing another header, tab strip or modal.

The reference is the Zune/Metro pivot: horizontal sections with a large lowercase title
and the next section's title at the edge; a light, airy hierarchy; content that moves at
different depths; no imitation of Zune branding or exact proprietary transitions.

## 1. The depth ladder

From the outside in:

| Layer | What it is | Examples | How it closes |
| --- | --- | --- | --- |
| **Section** | a pivot page | `library`, `playing`, `playlists`, `insights`, `sources`, `settings` | lateral only: swipe, the next-title sliver, the section menu |
| **Tab** | a view of the current section | library `tracks / albums / artists / liked`, insights ranges | in place; the underline slides |
| **Disclosure** | an inline expansion in its own section | settings categories (`playback`, `storage`, …) | in place; system back closes it |
| **Page** | a pushed screen with its own back entry | album, artist, playlist, queue, source, repository, metadata review, lyrics editor, wallpaper editor | back arrow or system back pops one page |
| **Sheet** | temporary content over the page | Now Playing `lyrics` / `options`, value pickers, shuffle-profile editor | its X, a tap on the scrim, or system back |
| **Dialog** | confirmation only — destructive or irreversible | delete / replace confirmations | cancel or confirm |

**Back peels one layer.** A sheet closes before its page; a disclosure closes inside its
section. At a section root there is no back history: Android's back asks to exit. Settings
categories are deliberately **not** pages — opening one never changes the hub type, never
adds a back entry, and setting `back` after it lands on the settings root.

**The pivot is lateral.** Switching section (swipe, sliver, section menu, a cross-section
jump such as `shuffle settings`) replaces the destination with a clean page stack. It never
walks back through sections.

Everything that takes over or covers the screen is in `RelayDestination`: the Now Playing
sheet, the queue page, the lyrics editor and the settings disclosure. Local `remember`
state may only hold things that are not part of navigation (form drafts, a search query).
That is what makes system back correct.

## 2. Navigation state

`RelayNavigationState` holds the destination and a page back stack only. Three transitions:

- `replace(next)` — lateral pivot move; clears the page stack.
- `pushPage(next)` — page entry; the sheet that opened it is dropped from the back entry,
  so backing out of the queue or editor lands on the plain Now Playing page.
- `update(next)` — a tab, disclosure or sheet changes in place without a back entry.

`RelayDestination.pageOpen` is the single test for "this is a page": the hub shows the
back arrow and the pager stops swiping. `hasTransientLayer` covers the sheet and the
settings disclosure; those do not change the hub type but still own system back.
`pageIdentity()` lists the fields that create a back entry (view, review track, playlist,
album/artist keys, extensions submenu ids, queue, lyrics editor, wallpaper editor).
`extensionsTab`, `settingsSubmenu` and `playerSheet` are deliberately not in it.

`canGoBack` is true only when a page is on the stack or a transient layer is open — not
merely because the current section is not Now Playing.

## 3. One hub, three behaviours

The hub is a single persistent layer outside the `HorizontalPager`, above all page content.

- **Section hub** — giant lowercase title, orange chevron, and a 64 dp sliver of the next
  section's title. The title opens the section menu; the sliver goes to the next section.
  Only the title peeks, never the next section's content.
- **Page hub** — back arrow plus the **parent section** title (an album page says
  `library`, a source page says `sources`, a queue page says `playing`). The item's own
  name is the content's hero title, never a second header.
- **Frosted** — the strip carries the current cover blurred (26 dp) under an ink scrim.
  Content that passes beneath it (the continued Now Playing sheet, scrolled lists) is
  still felt through the strip but never legible through the title.
- **Animated in place** — the title, sliver, chevron and back arrow are one animated
  `AnimatedContent`: a direction-aware slide + fade when a sibling section changes, a
  crossfade when the hub changes type (section ↔ page; page ↔ page with another title).
  No screen swaps its own header in.

The Now Playing player is a **continued sheet**: it runs under the frosted hub. It must not
be clipped to a box below the header. Opening `lyrics` or `options` pushes the player up
by the sheet's height while the hub stays on top.

## 4. Sheets and dialogs

There is one sheet shell (`MetroPlayerDrawer` and `RelaySheet`): the page dims (ink scrim),
a full-width panel rises from the bottom, the title is printed **once** in the header as
an orange kicker and the close X sits at the right. Choice rows are ≥ 56 dp, selected
values are signal orange with a check. System back, the X and a scrim tap close it. The
sheet's content crossfades between its tabs (lyrics / options).

Value pickers and the shuffle-profile editor use that shell, not a centred box. Modal
dialogs remain only for confirmations.

## 5. Section chrome

- **Library**: pivot tabs with one sliding underline; below them exactly one toolbar row —
  search field, `CLEAR` when the query is non-empty, sort (track/liked views) and the
  album layout button (3-up → 2-up → list). No separate density row and no result-count row.
  The current album keeps its 2 dp signal outline.
- **Settings**: inline disclosures. Their header row turns signal orange with a down
  chevron; the expanded body is a bordered panel directly below that row. No one-sided
  accent border. No page-type hub.
- **Now Playing**: the five/six transport actions stay about the transport; queue is a
  page, not a third drawer. Lyrics and options are the two sheets. The queue page owns
  reorder/remove/clear and repeats the queue states as one page.
- **All other pages** keep the shared `CollectionHeader` grammar: back hub, hero title,
  primary action at the top, then content.

## 6. Motion

| Move | Motion |
| --- | --- |
| Pivot swipe | the pager follows the finger and snaps; layers inside Now Playing ease with the offset (see §7) |
| Hub title, sibling section | slide ~6 % of the width + fade, 220 ms in / 180 ms out in the swipe direction |
| Hub type change | 180 ms crossfade (section ↔ page) |
| Tab underline | `animateDpAsState` — the 2 dp signal underline slides between equal-width tabs |
| Page push | content swaps in the same page; the hub animates to page type (page-slide polish is a follow-up) |
| Sheet | slide up from the bottom + fade (player sheet also translates the player by its height) |
| Dialog | crossfade only; confirmations only |

All durations are short enough that a second input never waits for the first. Compose's
animator scale is respected. "Remove animations" (motion duration scale 0) turns
parallax off entirely; the pivot still swipes.

## 7. Parallax

One input drives everything: the horizontal pager offset
`(pagerState.currentPage - page) + pagerState.currentPageOffsetFraction`
(0 at rest, ±1 for a full page of travel). No gyroscope, no looping animation, no
per-frame allocations.

| Layer | Lag, as a fraction of its own width |
| --- | --- |
| ambient artwork (theme `ARTWORK_BLEED` / asset background) | 0.14 |
| Now Playing artwork | 0.05 |
| Now Playing identity text | 0.02 |

Each layer is translated **with** the swipe direction (`translationX = offset × width ×
factor`) inside a `graphicsLayer` block; the state is read lazily in the draw phase, so
scrolling does not recompose the page. The ambient layer is scaled 1.3× so the shift never
exposes an edge. At rest everything is at 0. Parallax never moves UI controls' hit targets
(the artwork and the identity block are not clickable), and it is disabled at reduced
motion.

## 8. Surfaces

Show every state of these when a change touches them:

- Hub: section at rest, page with back, mid-swipe between two sections, sheet open.
- Sheet: lyric sheet, options sheet, a picker, the profile editor.
- Disclosure: closed, open, after back.
- Library: each tab, empty query / search query, each album layout.
- Page: album, artist, playlist, queue, source detail, repository, review, editors.

Offscreen Compose screenshots (`composeApp/src/desktopTest/...DefaultViewScreenshotTest.kt`)
render all of these into `composeApp/build/screenshots/` on every desktop test run.

## 9. Implementation map

| Area | Files |
| --- | --- |
| depth ladder, destinations, back logic | `App.kt` (`RelayDestination`, `RelayNavigationState`, `navigation.navigateTo/goBack`), `RelayDestinationTest.kt` |
| hub, frosted strip, animated title | `MetroChrome.kt` (`MetroPageHeading`) |
| sheet state, continued player, lyrics editor | `App.kt`, `PlayerScreens.kt` (`PlayerSurface`, `ExpandedPlayerSurface`, `MetroPlayerDrawer`) |
| picker / editor sheets | `SettingsScreens.kt` (`RelaySheet`, `ValuePickerDialog`, `ShuffleProfileEditorDialog`) |
| settings disclosures | `SettingsScreens.kt` (`SettingsAccordion`) |
| library chrome | `App.kt`, `LibraryScreens.kt` (`LibraryToolbar`), `BrowseScreens.kt` (`LibraryBrowseModes`) |
| parallax + reduced motion | `ui/RelayMotion.kt`, `ui/RelayTheme.kt`, `PlayerScreens.kt`, `App.kt` |
| queue page | `QueueScreens.kt` |

## 10. Not doing

- No Windows Phone/Zune logos, marks, audio cues or exact proprietary transitions.
- No gyroscope. No continuous ambient animation.
- No pack-supplied UI code or assets beyond the bounded theme schema.
- No page slide transition yet; the hub animates, the page swaps. That is the next polish
  once device performance is measured.
