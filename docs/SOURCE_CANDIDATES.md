# Source candidates — which music platforms convert into Relay extensions

Research, 2026-11-17. Nothing here is implemented or committed to a plan;
it is a map of what is technically reachable under the source API.

**Policy note (owner decision, 2026-12-17).** Extensions are personal,
noncommercial tools. Relay supplies the extension mechanism and the signed
catalogue; it does not audit, review, endorse, or take responsibility for what
an extension connects to, how it obtains audio, or how it uses an account. The
extension author and the user are responsible for the terms and laws that
apply to them.

An extension may use a documented API, the provider's own app/mobile endpoints,
a scraped page, the user's own account, or a DRM-protected path. Official
status and Terms-of-Service language are not selection gates. What still
matters is technical: the source has to produce audio Relay can play, it must
not embed a secret or ship an account, and it has to stay maintainable. Relay
has no decryption path; if the provider's audio is DRM-protected or SDK-only,
the extension must handle decryption/remuxing itself, normally by serving a
loopback stream. See `relay-extensions/EXTENSION_AUTHORING.md` §1.5 and [TERMS.md](../TERMS.md).

## The bar

From `relay-extensions/EXTENSION_AUTHORING.md` §1, minus the sourcing gate:

1. Access is anonymous, the user's own key, the user's own account, or P2P.
   No embedded secret, no shipped account. DRM/account handling is the
   extension's job, not Relay's.
2. One request returns tracks, or per-track work fits `resolveStreamUrl`
   inside the 10 s budget. Album/item-shaped APIs need a lazy resolve step.
3. Everything HTTPS. Loopback `http://127.0.0.1` (or `localhost`) is the only
   exception, when the extension serves or transforms the audio itself.
4. The media URL really fetches (`200`/`206`, `audio/*`) with only
   `User-Agent`, `Referer`, `Origin`, `Cookie`, `Authorization`, `Accept`.
   If the extension decrypts/remuxes, verify its loopback URL instead.
5. Stable track ids: playlists, history and downloads are keyed on
   `(sourceId, trackId)`.

Everything below except the DRM/personal-use rows was checked on 2026-11-17;
"verified" means a live request returned the stated result. Those rows record
the 2026-12-17 policy change and the known access shape, not a verified
end-to-end path. Provider behaviour changes — re-verify before building.
Effort: S ≈ a day, M ≈ two to four days, L ≈ a week or more.

## Verdict board

| Platform | Catalog | Access | Search shape | Stream | Effort | Verdict |
| --- | --- | --- | --- | --- | --- | --- |
| **Bandcamp** | Huge independent catalog | no auth; JSON search API + track page | track rows with `search_filter:"t"` | signed `mp3-128` CDN, ~24 h expiry | M | **Build** |
| **Jamendo** | Large Creative-Commons catalog | free `client_id` in settings | track-shaped | direct FLAC (`audio/x-flac`), Range | S | **Built** (`jamendo-source`) |
| **OpenSubsonic** (Navidrome, Airsonic, Gonic, Nextcloud Music, Ampache 8) | user's own library | server URL + user/password or API key | `search3` songs | `/rest/stream` Range/transcode | S | **Build first** |
| **Jellyfin** | user's own library | server URL + API key or MediaBrowser token | `/Items` audio | `/Audio/{id}/stream` Range (static) | S | **Build** |
| **Relisten** (Live Music Archive) | ~230 artists / ~79k shows | none | artists→shows→tracks | direct archive.org MP3, Range | M | **Build** |
| **Phish.in** | Phish live catalog | none | `/api/v2/tracks` + search | direct MP3, Range | S | **Build** |
| **JioSaavn** | Large Indian catalog | none (web API) | track-shaped | 320 kbps MP4/AAC, signed URL | M | **Build** (geo) |
| **Mixcloud** | DJ shows/mixes | none | show-shaped | 64 kbps m4a, signed | M | **Build** (shows) |
| **Internet Archive** | 78 rpm, netlabels, LMA | none | item-shaped | direct file, Range | M | **Build** (browse) |
| **Soulseek** | peer-shared files, incl. FLAC | user's own Soulseek account | search-only (no catalog) | peer transfer via loopback, Range | — | **Built** (`soulseek-source`, disk-spooled) |
| **SoundCloud** | Huge UGC catalog | user's own app credentials (Artist Pro) | track-shaped | HLS/progressive + Bearer | M | Maybe |
| **Plex** | user's own library | token from plex.tv | track-shaped `/hubs/search` | direct play via query token | M | Maybe |
| **Deezer** | Major catalog | ARL cookie (unofficial) | track-shaped | 30 s preview official; full via ARL | L | Maybe |
| **Audiomack** | Afrobeats/hip-hop | signed API key | track-shaped | S3 signed, ~10 s TTL | M | Maybe (weak) |
| **Funkwhale** | federated | OAuth, or Subsonic | list endpoint | `listen_url` | M | Maybe (use Subsonic) |
| **Koel** | user's own library | email+password → Bearer | `/api/search/songs` | signed play URL | M | Maybe |
| **Openverse** | CC aggregator | anonymous (20/min) | track-shaped | provider URLs, many previews | M | Maybe |
| **Wikimedia Commons** | PD/CC audio | none | file-shaped | `upload.wikimedia.org` | S | Maybe (niche) |
| **Radio Paradise** | curated radio | none | now-playing/block API | AAC/FLAC ice | S | Later (needs `isLive`) |
| **Radio Browser** | 50k+ stations | none | station-shaped | MP3/AAC, 67% HTTPS | M | Later (needs `isLive`) |
| **SomaFM** | curated channels | none | channel-shaped | MP3/AAC ice | S | Skip (radio model) |
| **NTS / WFMU** | live + archives | none | show/playlist-shaped | ice; archives fragile | L | Skip |
| **YouTube Music** | largest catalog | InnerTube | track-shaped | PO token + signature decipher | L | No (today) |
| **NetEase** | CN catalog | cookie | track-shaped | endpoints return null | — | No |
| **Tidal** | Major catalog, lossless | user's own Tidal account (limited-input device code) | track-shaped | legacy `playbackinfo` BTS return; unencrypted only, no DRM path yet | L | **Published 0.3.24; live-test pending** |
| **Spotify / Apple / Qobuz / Amazon** | major | user's account + provider DRM | — | encrypted; extension-side handling | — | **Maybe (personal)** |
| **WebDAV** | user's files | Basic | no tag search | direct GET | L | No |
| **TuneIn / iHeart** | radio | partner | station | streams | — | No |
| **Musopen / Uppbeat / Pixabay** | niche | no API | — | — | — | No |

**Personal-use / DRM sources.** The old DRM exclusion is gone, but these services are still
harder than the build-first list: full audio is not a plain provider URL. An extension has to
authenticate as the user, obtain the provider's licence/stream through its DRM or player-SDK
path, and decrypt/remux or proxy it to a loopback URL Relay can play. That is a client and a
maintenance burden, not a policy problem. Tidal is the current request. Its developer app exposes
`playback`, `user.read`, `collection.read`, `playlists.read` and related scopes; the docs say full
playback is SDK/DRM-only. Tidal's `playback` scope was not usable: every documented
Authorization Code endpoint that names it also requires legacy `r_usr`, which the Third Party
developer dashboard does not allow. The source therefore uses Tidal's limited-input device-code
client (the same family of community credentials used by open-source Tidal clients) with legacy
`r_usr w_usr w_sub` scopes. The host now supports device-code accounts at source API level 4:
it opens the provider's verification page, polls, encrypts pending state, and exposes a waiting /
reopen / cancel source-detail state. `relay-extensions/tidal-source` is now an API-4 extension. It
searches via the legacy v1 `/search/tracks` endpoint, makes an empty search list the account's
favorites, and resolves playback through v1 `/tracks/{id}/playbackinfo` (LOSSLESS, then HIGH),
accepting only an unencrypted BTS manifest. It reports previews, encrypted, and unsupported
manifests as errors; there is no DRM decryption or player-SDK path yet. The device-client
credentials are injected from the extension repository's GitHub Actions secrets at build time
(not stored in the app source), and the built APK is personal-use only. Device-code sign-in has
not yet been tested live. Tidal 0.3.24 adds an in-memory request gate for HTTP 429 and anti-abuse 403 cooldowns and stops the lower-quality fallback once rate-limited.

## Build-first: the recipes that actually work

### 1. OpenSubsonic — one extension, many servers

`GET {base}/rest/search3.view?query=&songCount=100&songOffset=0` returns
`subsonic-response.searchResult3.song[]`; artwork from `getCoverArt.view`,
streams from `stream.view?id=…&format=raw`. Auth is `u` + `t` + `s`
(`md5(password + salt)`) in the query string, so it survives Relay's header
allow-list; OpenSubsonic's API-key extension avoids the password hash
entirely. Empty `query` returns everything — good for browse listings
(`getRandomSongs`, `getAlbumList2?type=newest`, `getStarred2`).

Verified on `demo.navidrome.org` (0.64.2): 100-song pages, `Range` → `206`
with `accept-ranges: bytes`, cover art `image/jpeg`.

Gotchas: errors are HTTP `200` with `status:"failed"` — parse the body, not
the status code. Most servers default to `http://` on a LAN; Relay's
HTTPS-only rule rejects that, and self-signed certs need a host-side
network-security change. **That is the one host change worth making for this
source.**

### 2. Bandcamp — the biggest catalog that works today

Two calls, no auth:

```
POST https://bandcamp.com/api/bcsearch_public_api/1/autocomplete_elastic
     {"search_text":"ambient","search_filter":"t","full_page":false,"fan_id":null}
→ auto.results[]: type "t", id, name, band_name, album_name (often null),
  item_url_path, img
```

`search_filter` is the switch: omitting it (or "track"/"tracks") returns
bands and albums only; **"t" returns 50 tracks**. Each row has no duration
and no stream URL, so return `durationMs = null` (allowed) and fetch the
track page in `resolveStreamUrl`.

The track page carries a `data-audiourl` JSON value with the signed
`bandcamp.com/stream_redirect?...` URL that 302s to `t4.bcbits.com` with
`ts`+`token` (about a day). Verified: `200 audio/mpeg`, 6.4 MB, 128 kbps,
plays without cookies. The HTML search page is behind a bot challenge; the
JSON endpoint is not. 128 kbps only; purchases/downloads are not part of
streaming.

### 3. Jamendo — built as `jamendo-source`

Implemented 2026-11-17 and verified live: search returns 50 track rows in
one call, the album artwork fetches as `image/jpeg`, and every sampled track
served `206 audio/x-flac` (16/44.1). The stream URL is
`https://prod-1.storage.jamendo.com/?trackid=<id>&format=flac&from=relay`,
needs no key, no cookie and no `Referer`, and supports Range.

Design choices that mattered:

- **FLAC is lazy and probed.** Not every artist publishes a FLAC master, so
  the source sends a one-byte ranged request for the lossless URL and falls
  back to `mp32` only when that probe fails. Never hand Relay an unprobed URL.
- **Jamendo is flaky about empties.** A valid request occasionally returns
  `status:success` with zero rows from one backend (roughly 1 in 5 in
  testing). Chart/browse pages retry once; searches do not, because an empty
  search is legitimate.
- **Pagination comes from `headers.next`**, not from counting rows.
- **The client ID is the user's.** Free registration at
  devportal.jamendo.com; pasted into the source settings. Never embed it.

Terms still say credit with a per-track backlink and no offline caching;
those are product decisions, not blockers. 35k requests/month on the free
plan.

`GET https://api.jamendo.com/v3.0/tracks/?client_id=…&format=json&search=…`
→ `results[]` with `id`, `name`, `duration` (seconds), `artist_name`,
`album_name`, `image`, `audio`, `audiodownload`, `license_ccurl`.

### 4. Jellyfin — second server, distinct auth

`GET /Items?searchTerm=…&IncludeItemTypes=Audio&Recursive=true&Limit=100&StartIndex=…`
with `Authorization: MediaBrowser Token="…", Client="relay", …`, or
`?ApiKey=…` (v12+). Stream `/Audio/{id}/stream?static=true` → `206` with
Range; transcode `.mp3` loses Range. Cover art hangs off `AlbumId` — audio
items often have no `ImageTags`.

Verified on `demo.jellyfin.org` (12.4.0). API-key-in-query is the practical
path because Relay cannot send `X-Emby-Token`.

### 5. Relisten — band-sanctioned live recordings, track-shaped

`GET https://api.relisten.net/api/v2/artists` → 230 artists / 78,678 shows.
`/artists/{slug}/shows/{date}` → `sources[].sets[].tracks[]` with `title`,
`duration` (seconds), `mp3_url` on archive.org (Range works). Search:
`/api/v2/search?q=…` returns artists/shows/songs.

Design: browse by artist/year/show; a flat search maps to matching shows,
then the first track. Cache aggressively; the API is a small volunteer
service.

### 6. Phish.in — smallest clean win

`GET https://phish.in/api/v2/tracks?per_page=…` and
`/api/v2/search/{term}` → `{id,title,duration(ms),mp3_url,show_cover_art_urls}`.
`api.phish.in` no longer resolves; use `phish.in/api/v2`. Direct MP3 with
`accept-ranges: bytes`.

### 7. JioSaavn — biggest non-English win, most brittle

`GET https://www.jiosaavn.com/api.php?__call=search.getResults&q=…&ctx=web6dot0&api_version=4&_format=json&_marker=0`
→ `results[]` with `encrypted_media_url`; `song.generateAuthToken` turns it
into a signed `saavncdn.com/…_320.mp4` link (DES-encrypted token, a few
hours' validity). Verified `206` `audio/mp4` at 160 and 320 kbps.

Design: lazy resolve, per-play token generation, filter to rows with a
playable URL, and expect the catalogue to shrink outside India (`cc=in`).

### 8. Mixcloud — shows, not songs

`api.mixcloud.com` returns metadata but no stream URL. The web player's
GraphQL returns `streamInfo.url`/`hlsUrl` that are base64+XOR-wrapped
(yt-dlp has the key) → `dl.mixcloud.com/…m4a?sig=…` or an HLS manifest,
64 kbps. That is a show: one long item with a poster, no track boundaries.

Design: model each show as one track (title + `audio_length`), hide
seek-per-track expectations, and resolve at play time. Build only if
long-form DJ sets are wanted.

### 9. Internet Archive — a browse source, not a search source

`advancedsearch.php` / `scrape` return **items** (a show, an album, a 78).
`metadata/{id}` lists files with `length`, `track`, and frequently no
title/artist tags. Files stream from `archive.org/download/{id}/{file}` with
Range (302 to a node).

Best use: browse `collection:netlabels` (80k items) or an artist's LMA
shows, then resolve the item's tracks. For live concerts, Relisten is the
better front end.

### 10. SoundCloud — possible only with the user's own app credentials

Anonymous API calls return `401`/`429`. Official access needs an OAuth app
(developer account requires Artist Pro), token refresh hourly, a stream cap
of 1,500 per 24 h, and `Authorization` on media requests. Streams come as
HLS or progressive MP3/Ogg.

Design: settings for the user's own client id (+ secret if the flow needs
one), lazy stream resolution at play time, and accept that most users
cannot set this up. Do not embed a client id or token.

## What breaks, and the design rule that follows

- **Signed, expiring media URLs** (Bandcamp, JioSaavn, Mixcloud, Audiomack,
  SoundCloud): never store `streamUrl` from search; return `null` and
  implement `resolveStreamUrl`.
- **Auth that must ride in the URL** (Subsonic, Jellyfin, Plex): build the
  query string per request; Relay attaches headers only where the provider
  accepts them.
- **DRM/SDK-only playback** (Tidal, Spotify, Apple Music, and similar): the
  provider may hand out only a manifest or an SDK-gated stream, not a direct
  audio URL. The extension authenticates as the user, handles the licence and
  decryption, and serves Relay a playable loopback stream. Relay holds no
  licences and decrypts nothing.
- **Bot protection on HTML** (Bandcamp search, Musopen): use the JSON
  endpoint the app uses, or don't build it. A 3 KB challenge page is not a
  parseable result.
- **Item-shaped APIs** (Internet Archive, Funkwhale albums): search listings
  and browse; a flat query would need one request per row and blows the 10 s
  budget.
- **Self-hosted defaults are HTTP** — the biggest practical blocker for the
  server sources. Relay only accepts loopback cleartext; Subsonic/Jellyfin
  users overwhelmingly run `http://192.168.x.x`.
- **Quotas and rate limits** (Jamendo 35k/month, SoundCloud 1,500
  streams/day, Openverse 20/min anonymous): page size 20–100, no artwork
  storms, cache.
- **Radio has no track semantics** (endless ICY stream, no duration, no
  seek, no download). Needs a host-side `isLive`/nullable-duration kind
  before it is worth a source; Radio Paradise's block API is the closest
  thing to real tracks.

## Before writing Kotlin

```sh
# 1. search returns rows, page 2 differs
curl -s "<search url page 1>" | head -c 400
# 2. a real result's media resolves and plays with only the headers you plan
curl -s -o /dev/null -w '%{http_code} %{content_type}\n' -L \
  -A "<your UA>" -H "Referer: <page>" "<media url>"
# 3. Range works (seeking and downloads)
curl -s -o /dev/null -w '%{http_code} %{content_type}\n' -H 'Range: bytes=0-1023' "<media url>"
```

A source that lists tracks but cannot play them is not done
(`EXTENSION_AUTHORING.md` §10).

## Suggested order

| Order | Source | Why | Effort |
| --- | --- | --- | --- |
| 1 | OpenSubsonic | Own libraries, one client, official docs, Range + transcode | S |
| 2 | Jamendo | **Built** — free key, CC catalog, verified FLAC, lazy fallback | S |
| 3 | Bandcamp | Largest reachable catalog, no auth, verified stream | M |
| 4 | Jellyfin | Second-biggest self-host story; cheap once Subsonic exists | S |
| 5 | Phish.in | Proves the live-concert path with one clean API | S |
| 6 | Relisten | Same path, 79k shows, needs artist/show browse | M |
| 7 | JioSaavn | Large non-English catalog; token + geo handling | M |
| 8 | Mixcloud | Long-form sets; show-shaped, 64 kbps | M |
| 9 | Internet Archive | Breadth for public-domain/netlabel music; browse-shaped | M |
| 10 | SoundCloud | Only if user-supplied app credentials are acceptable | M |

## Open decisions for the owner

1. Do self-hosted sources get a host change for `http://` LAN servers and
   user-installed CAs? Without it, Subsonic/Jellyfin/Plex cover few real
   setups.
2. Is a live-radio track kind (`durationMs = null`, no seek/download) worth
   adding for Radio Paradise / Radio Browser, or is radio out of scope?
3. Jamendo and Bandcamp stream free copies while their terms forbid offline
   copies: keep DOWNLOAD enabled for those sources, or hide it per source?
4. SoundCloud: ship with user-app credentials only, or leave it out?
5. Catalog publication: the 2026-12-17 policy does not exclude a source by
   its access method; publishing any specific source remains an owner
   decision, with no implied audit or endorsement.
