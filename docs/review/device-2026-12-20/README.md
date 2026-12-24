# Relay UI review — device screenshots (2026-12-20)

## Interactive annotator

Open **http://127.0.0.1:8791/annotate.html** while the annotator server is running (it is running now).

- Click a screenshot to drop a pin and type a comment; click another spot to move the draft pin.
- Pins are numbered per screenshot; the comment list filters to the current screenshot. Edit or delete from the list, click a pin to find its comment.
- Comments save automatically to `feedback.json` in this folder (and to this browser's localStorage as an offline copy). The agent can read that file directly.
- `←` / `→` change screenshot, keys `1`–`23` jump to a screen, `⌘↩` submits the composer.
- "Copy feedback" copies a Markdown summary if you'd rather paste it into chat.

Restart it later with:

```sh
cd "docs/review/device-2026-12-20"
python3 annotate_server.py     # → http://127.0.0.1:8791/annotate.html
```

Captured from the connected CPH2649 (Android 16), app build from the current working tree.
Full resolution 1440×3168 each.

- **review.pdf** — one screenshot per page; annotate/circle directly in Preview or any PDF app.
- **contact-sheet.png** — all 23 numbered thumbnails on one image.
- **index.html** — clickable gallery with the full-size images.

Reply with the number(s), circle on the PDF/PNG, or describe the element.

| # | File | Screen |
|---|---|---|
| 01 | [01-library-tracks.png](01-library-tracks.png) | Library — Tracks |
| 02 | [02-library-albums-3up.png](02-library-albums-3up.png) | Library — Albums, 3-up |
| 03 | [03-library-albums-2up.png](03-library-albums-2up.png) | Library — Albums, 2-up |
| 04 | [04-library-albums-list.png](04-library-albums-list.png) | Library — Albums, list |
| 05 | [05-album-detail.png](05-album-detail.png) | Album detail |
| 06 | [06-track-options.png](06-track-options.png) | Track options menu |
| 07 | [07-section-menu.png](07-section-menu.png) | Section menu (pulldown/click) |
| 08 | [08-playlists.png](08-playlists.png) | Playlists |
| 09 | [09-insights.png](09-insights.png) | Insights |
| 10 | [10-sources.png](10-sources.png) | Sources |
| 11 | [11-source-detail-tidal.png](11-source-detail-tidal.png) | Source detail — Tidal |
| 12 | [12-repository-browse.png](12-repository-browse.png) | Repository browser |
| 13 | [13-settings.png](13-settings.png) | Settings |
| 14 | [14-settings-playback-open.png](14-settings-playback-open.png) | Settings — Playback disclosure |
| 15 | [15-settings-audio-open.png](15-settings-audio-open.png) | Settings — Audio disclosure |
| 16 | [16-picker-quality-sheet.png](16-picker-quality-sheet.png) | Audio quality picker sheet |
| 17 | [17-now-playing.png](17-now-playing.png) | Now Playing |
| 18 | [18-now-playing-options-sheet.png](18-now-playing-options-sheet.png) | Now Playing — options sheet |
| 19 | [19-now-playing-queue-sheet.png](19-now-playing-queue-sheet.png) | Now Playing — queue sheet |
| 20 | [20-queue-edit.png](20-queue-edit.png) | Now Playing — queue EDIT |
| 21 | [21-lyrics-sheet.png](21-lyrics-sheet.png) | Now Playing — lyrics sheet |
| 22 | [22-library-artists.png](22-library-artists.png) | Library — Artists |
| 23 | [23-library-liked.png](23-library-liked.png) | Library — Liked |
