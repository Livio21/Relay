# Blend — research and design note

Status: research spike. No product code was written; the measurements come from
`docs/research/blend/spike.py` and its output in `docs/research/blend/out/`.
The spike is Python and dev-only — it is not part of the app build.
Owner-approved direction, 2026-11-17.

## 1. Scope

**Blend** gives a playlist a scenario: one transition per junction, stored as data,
generated automatically from the tracks, and editable between songs. It is the
shape Spotify shipped in August 2025 — *Mix* in the playlist toolbar, a transition
row between tracks, volume/EQ/effect curves in an editor ([Spotify][1],
[support][2], [review][3]).

It is **not** a mashup. A mashup needs stems, tempo stretch and key shift; Relay
would be re-synthesising audio, not scheduling two players. Tempo-matched overlap
is possible through Media3 `PlaybackParameters(pitch, speed)`, but without stems
two full mixes fighting is not a feature. Mashups are a separate project.

## 2. What Relay already has

| Piece | State |
|---|---|
| Two players at once | `PlaybackService` builds `crossfadePreloader` and ramps both volumes in `updateCrossfade` |
| Timing math | `playback/Crossfade.kt`: stage (preload/overlap), effective length capped by duration, hand-off position |
| Volume composition | `applyVolume()` composes fade × ReplayGain × EQ headroom — never set `player.volume` directly again |
| Gapless queue | one `setMediaItems` list |
| EQ / bass boost | `NativeAudioEffects`, attached to the **main** session only |
| Analysis | none |
| Key/BPM data | none, except whatever tags a file carries (`TBPM`, `TKEY`) |

Two consequences decide the build order:

1. `canCrossfade()` returns false whenever EQ or bass boost is on. Any blend that
   shapes EQ needs effects created **per player** (preloader included) first.
2. There is no feature extraction anywhere in the app, so auto-generation needs a
   new analysis path — the same gap that made `docs/SPOTIFY_PARITY.md` mark automix
   as deferred.

## 3. What a transition is

Five presets, each mapped to what the engine must actually do:

| Preset | Engine | Two players? | Good for |
|---|---|---|---|
| `CUT` | stop, start | no | tempo jump too wide to cover |
| `FADE` | fade out, short gap, fade in | no | tempo drift, unknown metadata |
| `DIP` | fade out, ~1 s silence, fade in | no | tempo jump; covers the seam without overlap |
| `BLEND` | crossfade, equal-power | yes | compatible key and tempo |
| `RISE` | crossfade with rising filter/level | yes | energy lift between compatible tracks |

Parameters per junction: `startMs`, `lengthMs`, outgoing/incoming level, curve
shape (linear / equal-power / log), EQ tilt, and — later — echo. `startMs` is
absolute and snapped to a 4-bar phrase boundary when tempo is trustworthy; a
junction is only valid while its two tracks are the ones that were authored.

## 4. Features

| Feature | Method | Measured on the synthetic corpus | Still open |
|---|---|---|---|
| BPM | spectral flux onset envelope → normalised autocorrelation → log-normal prior around 120 | 12/12 within 2 % | half/double on sparse intros; rubato |
| Key | octave-weighted chroma, full band blended with a bass band (<400 Hz); Krumhansl profiles | 12/12 exact | relative-major confusion, modulation |
| Energy | RMS percentile, comparable across a queue | not scored | perceptual loudness vs RMS |
| Duration | container | exact | — |
| Structure | not implemented | — | intro/outro detection would improve anchors more than tempo tuning |

The key ablation is the useful part: plain chroma scored **9/12**, adding the
bass-weighted chroma scored **12/12**. The low band carries the root; cymbals and
melody pull the full-band chroma around. That is a real algorithmic choice, not a
tuning trick — with a caveat below.

Cost: **≈114 ms of CPU per audio-minute** in Python/numpy, one core. This says the
algorithm is cheap enough to consider; it does not predict Kotlin/device time (a
port is a measured gate, not an assumption).

**The caveat that matters most**: the corpus is synthetic — clean pulses, triads,
no vocals, no compression. It proves the estimators resolve unambiguous signals
and that the pipeline works end to end. It does **not** prove accuracy on real
masters, and the bass-weighted chroma was chosen by looking at this corpus, so it
may be overfitted to it. The first implementation step is a 30-track real corpus
with hand-tapped BPM and reference keys, measured before any UI.

## 5. Tooling and licences

The obvious libraries cannot ship in this app:

| Library | Licence | Verdict |
|---|---|---|
| TarsosDSP | GPLv3 ([repo][7]) | incompatible with PolyForm Noncommercial |
| Essentia | AGPLv3 ([repo][8]) | incompatible |
| Beat This! | MIT, code and weights ([repo][6]) | usable; a transformer, so it needs a model runtime and weights in the APK |
| madmom | BSD code, but its DBN beat tracker is [reported][9] as patent-encumbered for commercial use | avoid; Beat This! exists specifically to skip it |
| librosa | ISC | Python; useful as a reference, not as a dependency |

So the realistic stack is a small in-house DSP path (FFT, onset envelope,
autocorrelation, chroma) — the one measured in the spike — with an MIT model as
the upgrade path if hand-rolled tempo tracking proves too weak on real music.
A radix-2 FFT plus the pipeline above is a few hundred lines of Kotlin and avoids
a dependency decision entirely; if a model is added later, `onnxruntime` or
`tflite` gets named for the analysis feature specifically.

The spike itself is numpy-only and reproducible: `python3 docs/research/blend/spike.py`
regenerates the corpus into the system temp directory and rewrites `out/results.md`.

## 6. Auto-generation

Implemented as pure rules over analysed features, per junction:

| Condition | Preset | Length |
|---|---|---|
| same artist + album, tempo within 10 | `BLEND` | 4 s |
| key compatible, ΔBPM ≤ 3 | `BLEND` | 8 s |
| key compatible, ΔBPM ≤ 6 | `BLEND` | 6 s |
| key compatible, ΔBPM ≤ 10, energy rising | `RISE` | 4 s |
| key compatible, ΔBPM ≤ 10 | `FADE` | 4 s |
| same tempo, energy drop > 0.25 | `DIP` | 6 s |
| ΔBPM ≤ 20 | `DIP` | 6 s |
| otherwise | `CUT` | — |

Key compatibility is Camelot adjacency: same number, ±1 number, or the relative
major/minor ([Mixed In Key][4]).

On the 12-track test list (deliberately scattered): 3 `BLEND`, 2 `DIP`, 6 `CUT`.
A fixed 6 s crossfade everywhere would have put **8 of 11 junctions** across a
>10 BPM gap or a key clash. Bounds validation passes on every junction — no window
overruns a track, no preset outside the enum, no level outside range.

**Ordering matters more than per-pair cleverness.** Reordering the same 12 tracks
greedily by tempo and key distance reduced jarring junctions from **8/11 to 4/11**.
That is the strongest result in the spike: the scenario should plan the arc, not
just decorate a list. A real set planner is dynamic programming or beam search over
junctions with an energy-arc objective — the greedy pass here is a floor, not the
design.

What auto mode should therefore be: conservative (never overlap across a tempo
gap), explainable (the row says why), and reorder-aware.

## 7. The LLM director

The proposal — a prompt, a copy of the data, a generated scenario — is sound *if*
the model chooses from a menu rather than inventing timings.

**Contract.** Input: the user's brief, per-track features, and the candidate
junctions the planner found (each with legal presets, anchor windows and
confidence). Output: one JSON object using our schema — preset from the enum, an
anchor that must be one of the offered windows, levels within bounds, plus a short
rationale and an optional title for the scenario. No free-form timings.

**Why the menu.** [DJustify][5] runs an LLM through reason → propose → verify →
repair with an acoustic checker scoring the rendered transition: renderability
rose from 91 % to 99 %, and the remaining failures were anchors resolved too close
to a track boundary. The model cannot hear; the checker and the validator are what
make it reliable. Our validator is the same code path as a manual edit, so a bad
scenario can never corrupt a playlist — it just gets clamped or rejected.

**What the model is actually good for**: turning "late-night drive, build to track
8, keep the vocals" into an arc, picking among candidates, and writing the
rationale. What it is not good for: choosing millisecond cue points without
analysis, or judging a transition it cannot hear.

**Privacy and architecture.** Sending listening metadata off-device reverses a
documented stance (`docs/SPOTIFY_PARITY.md`: "AI DJ, AI playlists — cloud LLM/TTS
and editorial data; contrary to the no-account design"). It can still fit the
product if it stays optional and boring:

- user's own API key, stored in Android Keystore, never in backups or logs;
- features by default, titles only on an explicit "include track names" toggle;
- one request per blend, result cached with the scenario, no telemetry;
- offline and no key → the deterministic planner, same schema, same editor;
- the reply is untrusted input: size-capped, enum-checked, clamped, and validated
  against the candidate set before it reaches a playlist.

On-device models are device-gated today (recent flagships only), so the cloud path
is the only one that works generally; on-device can be an enhancement, not a
requirement.

## 8. Decisions

1. **Blend v1 is deterministic.** Analysis + planner + editor ship first; the
   prompt box is a layer over the same validator, never the only path.
2. **Effects in v1 are volume, level, curve and duration.** EQ tilt comes with the
   per-player effects refactor; echo needs an `AudioProcessor` and is a later step.
3. **Android first.** Desktop has one miniaudio voice, so it gets cuts and fades;
   overlap needs a second voice in the native bridge.
4. **The document lives with the playlist**, versioned and validated, with a Room
   migration and a backup round-trip — and junctions are dropped, not slid, when
   their neighbours change.
5. **Mashups stay out** until stems exist.

## 9. Open questions

- Real-music accuracy of BPM/key/energy (the gate before UI).
- On-device cost of the analysis port; when to run it (initial import, background,
  on-demand) and where to cache it.
- Half/double tempo and relative-key handling: report confidence, and treat
  ambiguous pairs as "compatible with X or Y" rather than a single key.
- Does reordering belong in Blend v1, or is it a separate "shape this playlist"
  action? Measured gain says it is at least as valuable as the transitions.
- Subjective quality: needs a blind listening test (naive vs planner vs director)
  before claiming it sounds good.
- Update the `docs/SPOTIFY_PARITY.md` rows (automix, AI DJ) when the build starts;
  both currently read "not recommended" for reasons this spike changes.

## Sources

[1]: https://newsroom.spotify.com/2025-08-19/mix-your-favorite-playlists-seamlessly-by-adding-your-own-transitions/ "Spotify — Mix Your Favorite Playlists Seamlessly by Adding Your Own Transitions"
[2]: https://support.spotify.com/tt/article/mixed-playlists/ "Spotify Support — Mixed Playlists"
[3]: https://techcrunch.com/2025/08/19/spotifys-latest-feature-lets-you-add-your-own-transitions-to-playlists/ "TechCrunch — Spotify's latest feature lets you add your own transitions"
[4]: https://mixedinkey.com/book/how-to-use-harmonic-mixing/interview-with-mark-davis/ "Mixed In Key — harmonic mixing and the Camelot Wheel"
[5]: https://arxiv.org/html/2610.33434 "DJustify: Reason-and-Verify DJ Planning for Pop Transitions and Story-Driven Sets"
[6]: https://github.com/CPJKU/beat_this "Beat This! — MIT beat tracker, code and weights"
[7]: https://github.com/jorensix/tarsosdsp "TarsosDSP — GPLv3"
[8]: https://github.com/MTG/essentia "Essentia — AGPLv3"
[9]: https://huggingface.co/cstr/beat-this-GGUF/raw/main/README.md "Beat This! model card — note on the madmom DBN patent (secondary source)"
