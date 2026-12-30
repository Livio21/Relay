# Relay source API

How to build an Android source extension for Relay. Start from `relay-android-extension-template`; the FMA source in the `relay-extensions` repository is the real-world reference.

The base source API is level 2. API level 3 adds optional host-managed browser sign-in; API level 4 adds host-managed device-code sign-in. Existing level-2 sources keep loading.

## Contract

An extension APK declares in its manifest:

```xml
<meta-data android:name="relay.source.api" android:value="2" /><!-- use 3 for browser sign-in or 4 for device-code sign-in -->
<meta-data android:name="relay.source.id" android:value="your.extension.id" />
<meta-data android:name="relay.source.class" android:value=".YourSourceFactory" />
```

and **extends `BaseRelaySource`** (or uses `RelaySourceFactory` for several sources from one APK). Do not implement the `RelaySource` interface directly: the interface is deliberately free of default methods because Android's desugared interface defaults (`$-CC` companions) do not resolve across the extension APK boundary — `BaseRelaySource` provides the safe no-op implementations instead.

| Method | Required | Purpose |
| --- | --- | --- |
| `getId()`, `getName()` | yes | Stable source identity. ID: `[a-z0-9][a-z0-9._-]{0,127}`. |
| `search(query, page)` | yes | Empty query browses the default view. `title:`/`artist:`/`album:` prefix the field. Pages start at 1; set `hasNextPage` only when the next page exists. |
| `getListings()` | no | Browse shelves shown before a query ("Popular", genres, …). Max 24. |
| `browse(listingId, page)` | with listings | One page of a listing. |
| `resolveStreamUrl(trackId)` | for lazy sources | Called just before playback/download. Return tracks **without** `streamUrl` from `search`/`browse` when stream URLs are short-lived or cost one request per track — this is the normal shape for scraped sites. |
| `resolveArtworkUrl(trackId)` | no | Lazy artwork for a selected track. Never one request per result row. |
| `resolveDownloadUrl(trackId)` | no | Only when downloads use a different endpoint than streaming. |
| `getMediaRequestHeaders()` | no | Headers Relay attaches to your stream/artwork/download requests. |
| `getSettings()` | no | User-editable preferences (max 16): `TEXT`, `TOGGLE`, or `CHOICE`. Relay renders them under the extension's details screen and stores values per extension. This is where users enter their own free service API key when the source needs one. |
| `applySettings(values)` | with settings | Called right after load and on every user edit. Ignore unknown keys. Never embed a default key or secret in the APK — keys come from the user, never from you. |
| `applyQuality(quality)` | no | Receives Relay's audio quality preference (`high`, `medium`, or `low`) before search/browse and before stream/download resolution. Map it to your own tiers; see below. |

## Search in one field

By default Relay calls `search(query, page)` and puts `title:`, `artist:` or `album:` in front of the words when someone searches in one field. A source whose service has separate parameters for these can implement `RelaySourceSearch` and gets the field and the words apart:

```kotlin
class MySource : BaseRelaySource(), RelaySourceSearch {
    override fun find(query: RelaySourceQuery, page: Int): RelaySourcePage = when {
        query.artist != null -> songsByArtist(query.artist, page)
        query.album != null -> songsOnAlbum(query.album, page)
        query.title != null -> songsNamed(query.title, page)
        else -> songsMatching(query.text.orEmpty(), page)
    }
}
```

Exactly one of `text`, `title`, `artist` and `album` is set. An empty search still goes to `search("", page)`. This is additive: it needs no new API level, and sources without it keep working. Versions of Relay before 1.7.0 don't have these classes and can't load a source that implements them, so say in your notes that it needs 1.7.0.

How Relay searches, with or without it:

- All enabled sources are asked side by side, up to four at a time. Relay shows each answer as it comes.
- When the first page is empty, Relay asks again without accents, and after a search in one field once more with plain words, keeping only the songs that fit the field.
- Songs that fit the words better come first. Among equals your order stays, so return your best match first.
- The same song from several sources is shown once, by title, artist and length. Return `durationMs` and `album` when you have them.
- `getListings()` is called for an empty search only.
- Relay asks when the user presses search, not while they type, and keeps an answer for 10 minutes.
- When your service answers that it gets too many requests, throw an error that says `HTTP 429` and, if you know it, the wait, such as "Try again in 45 seconds". Relay then leaves the source alone for that long, or for a minute without a wait.

## Browser accounts (API level 3)

A source that needs the user's own account can let Relay run the OAuth 2.0 authorization-code flow with PKCE. Implement `RelaySourceAccount` on the source (or on a `RelaySourceFactory` when one extension exposes several sources), declare source API `3` in the manifest, return `3` from `RelaySourceFactory.getApiVersion()`, and publish the catalog entry with `"api": {"minimum": 3, "maximum": 3}`.

```kotlin
class TidalSource : BaseRelaySource(), RelaySourceAccount {
    @Volatile private var accessToken: String? = null

    override fun getAccountSpec() = RelaySourceAccountSpec(
        "Tidal",
        "https://login.tidal.com/authorize",
        "https://auth.tidal.com/v1/oauth2/token",
        clientId,              // the user's public TIDAL developer-app client ID
        "user.read collection.read playlists.read playback",
    )

    override fun applyAccessToken(accessToken: String?, expiresAtEpochMs: Long) {
        this.accessToken = accessToken
    }
}
```

- `getAccountSpec()` returns the provider label, authorization URL, token URL, public client ID, and space-separated scopes. Return `null` when this source does not currently use an account. The host requires HTTPS for both endpoints, caps the provider name at 64 chars, the client ID at 512, scopes at 1024, and rejects control characters.
- Relay uses the redirect URI `relay://oauth/callback` (`RelaySourceApi.OAUTH_REDIRECT_URI`). Register that exact URI in the provider's OAuth application.
- Relay owns the flow: authorization URL with `state` + PKCE S256, the browser handoff, code exchange, token refresh, and sign-out. It never forwards a client secret; use a public client. The client ID is configuration, not a secret; never embed a client secret, refresh token, or user token.
- Before a source call, Relay loads a valid access token from its encrypted, no-backup store, refreshes it when needed, and calls `applyAccessToken`. The extension receives only the access token; it must not persist or log it. When the access token is `null`, the user is signed out.
- An extension with an account spec is skipped by global source search until connected. The source details screen makes **SIGN IN WITH <provider>** the primary action and only shows **BROWSE MUSIC** after the token exchange succeeds. Signing out clears the stored tokens and any pending flow.
- The account is extension-wide: implement the interface on the factory for multi-source extensions. An extension may declare at most one account.

## Device-code accounts (API level 4)

For providers that use OAuth 2.0 device authorization instead of a browser redirect, return a device-code spec. Declare source API level 4 in the manifest and factory, and publish catalog range `4–4`.

```kotlin
override fun getAccountSpec() = RelaySourceAccountSpec.deviceCode(
    "Tidal",
    "https://auth.tidal.com/v1/oauth2/device_authorization",
    "https://auth.tidal.com/v1/oauth2/token",
    deviceClientId,
    deviceClientSecret,
    "r_usr w_usr w_sub",
    refreshClientId,          // optional; defaults to deviceClientId
    refreshClientSecret,      // optional; defaults to deviceClientSecret
)
```

- Relay POSTs `client_id` and `scope` to the device-authorization endpoint, opens `verificationUriComplete` in the browser (or `verificationUri`, with the code shown in the source details message; Tidal's bare `link.tidal.com/CODE` form is normalized to HTTPS), polls the token endpoint at the provider's interval, and stores the tokens in the same encrypted no-backup store. While waiting, source details show `OPEN <PROVIDER> AGAIN` and `CANCEL SIGN-IN`; polling resumes when the detail screen is reopened after a process death.
- The client secret and optional separate refresh-client secret are held only in memory and the encrypted pending-sign-in record. Never put them in source settings, logs, databases or backups. Device accounts require source API 4; a device spec on an API-3 source is refused.
- The same HTTPS and field-size validation as browser accounts applies. Provider names are ≤64 chars, client IDs ≤512, secrets ≤1024, and scopes ≤1024; secrets and IDs must not contain whitespace or control characters.
- Device-code accounts do not use a redirect URI or PKCE and may use a confidential client. If a provider requires one, inject its credentials at build time and use only credentials you are entitled to use.

## Host-enforced bounds

Relay validates every response and disables a source that violates them:

- URLs are HTTPS and ≤ 8192 chars, except an extension's own loopback server (`http://127.0.0.1[:port]/...` or `http://localhost[:port]/...`). Track IDs ≤ 512 chars. Titles/artists non-blank, ≤ 1024 chars.
- ≤ 100 tracks per page; ≤ 24 listings; queries arrive ≤ 256 chars.
- Timeouts: 5 s load/listings/artwork, 10 s search/browse/stream/download resolution.
- Media headers pass an allow-list (`User-Agent`, `Referer`, `Origin`, `Cookie`, `Authorization`, `Accept`), ≤ 8 entries, values ≤ 4096 chars, no CR/LF.
- A track with no `streamUrl` **must** resolve through `resolveStreamUrl`, or playback of it fails with a visible error.

Relay has no DRM decryption path. A source that handles DRM must do its own licence/decryption/remuxing and return a playable URL; it can serve the result from its own loopback server. Extensions are personal-use tools; their authors are responsible for what they access. See `relay-extensions/EXTENSION_AUTHORING.md` §1.5.

A response that breaks these bounds disables the source. A timeout, network failure or missing account token is reported in the search screen but leaves the source enabled and retryable.

## Eager vs lazy streams

- **API-backed source, stream URL free in the search response:** set `streamUrl` on each track; skip `resolveStreamUrl`.
- **Scraped source, or short-lived/signed URLs:** return `streamUrl = null` and implement `resolveStreamUrl`. Relay calls it once, just before playback or download, and attaches your media headers to the fetch.

## Audio quality preference

Relay has one **Audio quality** setting with three values: `high`, `medium`, and `low`. It is shared by streaming and downloads. Before search/browse and before each stream or download resolution, Relay calls `applyQuality(quality)` on the source.

`BaseRelaySource` implements this no-op method, so a source with one fixed stream needs no changes. A source with distinct tiers overrides it and maps the preference to its own provider ladder:

- `high` — best available, including lossless.
- `medium` — the provider's middle tier.
- `low` — its smallest, lowest-bandwidth tier.

It is a preference, not a guarantee. Fall back to the nearest tier the source can deliver instead of failing the lookup, and keep the existing default (best available) when you do not override the method. A quality-aware lazy source should keep returning `streamUrl = null` from search so Relay resolves the URL after applying the current preference; URLs returned eagerly in search results are used as returned.

The capability is additive at the base source API — no new manifest API level is required. Sources built against an older API jar still load and keep their existing behaviour.

## Versioning

`RelaySourceApi.VERSION` is the base API level (2); `RelaySourceApi.ACCOUNT_VERSION` is 3 for browser sign-in and `RelaySourceApi.DEVICE_ACCOUNT_VERSION` is 4 for device-code sign-in. A host supports source levels 2 through 4. The manifest value, the factory's `getApiVersion()`, and the repository catalog entry's `api` range must agree on the declared level or Relay refuses to load the source (installed but disabled, with the reason shown).

- Existing sources remain level 2 and load unchanged.
- Browser-account sources declare level 3 and use catalog range `3–3`.
- Device-code-account sources declare level 4 and use catalog range `4–4`; they are refused on an API-3 host.
- Only account sources need an account level; a level-2 source must not implement `RelaySourceAccount`.
- v1 extensions (single-argument `search`) are not loaded by this host — rebuild against the current jar.

## Release checklist (repository owners)

1. Build the APK and note its byte size and `shasum -a 256`.
2. Update the catalog entry: `version`, `api`, `artifactUrl`, `sha256`, `artifactSizeBytes`.
3. Re-sign the catalog: `scripts/sign-index.sh`.
4. Publish the APK at `artifactUrl` and push `index.json` + `index.json.sig`.
