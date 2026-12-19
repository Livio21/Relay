# Blend spike — measured results

Corpus: 12 synthetic tracks, 360 s of audio, exact ground truth.
Synthesis is a stand-in: it proves the estimators work on unambiguous signals, not that
they are accurate on real masters. That measurement is still open (see BLEND_RESEARCH.md).

## Feature estimation

| Track | True BPM | Est. BPM | BPM | True key | Est. key | Key | Camelot |
|---|---|---|---|---|---|---|---|
| Salt Air | 96 | 95.9 | ok | A minor | A minor | ok | 8A |
| Slow Return | 96 | 95.9 | ok | A minor | A minor | ok | 8A |
| Tape Hiss | 124 | 123.7 | ok | C major | C major | ok | 8B |
| Low Tide | 118 | 117.8 | ok | A minor | A minor | ok | 8A |
| Signal Fires | 124 | 123.7 | ok | G major | G major | ok | 9B |
| Paper Lanterns | 84 | 83.8 | ok | D minor | D minor | ok | 7A |
| Quiet Hours | 80 | 80.2 | ok | F major | F major | ok | 7B |
| Afterglow | 112 | 112.1 | ok | E minor | E minor | ok | 9A |
| Static Bloom | 140 | 140.3 | ok | C major | C major | ok | 8B |
| Low Beam | 88 | 88.2 | ok | A minor | A minor | ok | 8A |
| Drift Compass | 100 | 99.8 | ok | G major | G major | ok | 9B |
| Last Light | 128 | 128.4 | ok | E minor | E minor | ok | 9A |

- BPM within 2%: **12/12**
- Key exact: **12/12**; Camelot-compatible: **12/12** (a relative-key miss would still be mixable, so both are tracked)
- Analysis cost: **0.4 s CPU for 6.0 min of audio** (≈ 61 ms per audio-minute, one core, Python/numpy).

## Plan quality

| # | From | To | Preset | Length | Start | Why |
|---|---|---|---|---|---|---|
| 1 | Salt Air | Slow Return | BLEND | 4.0 s | 20.0 s | same record (Δ0 BPM, 8A→8A, Δenergy +0.00) |
| 2 | Slow Return | Tape Hiss | CUT | 0.0 s | 29.7 s | tempo gap too wide to cover (Δ28 BPM, 8A→8B, Δenergy +0.03) |
| 3 | Tape Hiss | Low Tide | BLEND | 6.0 s | 23.3 s | compatible keys, tempo close (Δ6 BPM, 8B→8A, Δenergy -0.01) |
| 4 | Low Tide | Signal Fires | DIP | 6.0 s | 16.3 s | tempo step; dip instead of overlap (Δ6 BPM, 8A→9B, Δenergy +0.01) |
| 5 | Signal Fires | Paper Lanterns | CUT | 0.0 s | 29.7 s | tempo gap too wide to cover (Δ40 BPM, 9B→7A, Δenergy -0.04) |
| 6 | Paper Lanterns | Quiet Hours | BLEND | 4.0 s | 22.9 s | same record (Δ4 BPM, 7A→7B, Δenergy -0.01) |
| 7 | Quiet Hours | Afterglow | CUT | 0.0 s | 29.7 s | tempo gap too wide to cover (Δ32 BPM, 7B→9A, Δenergy +0.04) |
| 8 | Afterglow | Static Bloom | CUT | 0.0 s | 29.7 s | tempo gap too wide to cover (Δ28 BPM, 9A→8B, Δenergy +0.02) |
| 9 | Static Bloom | Low Beam | CUT | 0.0 s | 29.7 s | tempo gap too wide to cover (Δ52 BPM, 8B→8A, Δenergy -0.05) |
| 10 | Low Beam | Drift Compass | DIP | 6.0 s | 21.8 s | tempo step; dip instead of overlap (Δ12 BPM, 8A→9B, Δenergy +0.01) |
| 11 | Drift Compass | Last Light | CUT | 0.0 s | 29.7 s | tempo gap too wide to cover (Δ29 BPM, 9B→9A, Δenergy +0.02) |

- Presets: **{'BLEND': 3, 'CUT': 6, 'DIP': 2}**
- A fixed 6 s crossfade everywhere would have: **{'BLEND': 11}**
- Junctions with a >10 BPM gap or a key clash: **8** (the planner refuses to overlap those; the naive plan would).

## Ordering

A transition is only as good as its neighbour. Same tracks, re-ordered greedily by
tempo and key distance:

Salt Air → Slow Return → Low Beam → Paper Lanterns → Quiet Hours → Tape Hiss → Signal Fires → Last Light → Low Tide → Afterglow → Drift Compass → Static Bloom

- Jarring junctions (key clash or >10 BPM gap): **8/11 in the given order, 4/11 after ordering**

| # | From | To | Preset | Length | Why |
|---|---|---|---|---|---|
| 1 | Salt Air | Slow Return | BLEND | 4.0 s | same record (Δ0 BPM, 8A→8A, Δenergy +0.00) |
| 2 | Slow Return | Low Beam | FADE | 4.0 s | compatible key, tempo drifting (Δ8 BPM, 8A→8A, Δenergy -0.01) |
| 3 | Low Beam | Paper Lanterns | BLEND | 4.0 s | same record (Δ4 BPM, 8A→7A, Δenergy -0.00) |
| 4 | Paper Lanterns | Quiet Hours | BLEND | 4.0 s | same record (Δ4 BPM, 7A→7B, Δenergy -0.01) |
| 5 | Quiet Hours | Tape Hiss | CUT | 0.0 s | tempo gap too wide to cover (Δ44 BPM, 7B→8B, Δenergy +0.05) |
| 6 | Tape Hiss | Signal Fires | BLEND | 4.0 s | same record (Δ0 BPM, 8B→9B, Δenergy -0.00) |
| 7 | Signal Fires | Last Light | BLEND | 4.0 s | same record (Δ5 BPM, 9B→9A, Δenergy -0.01) |
| 8 | Last Light | Low Tide | DIP | 6.0 s | tempo step; dip instead of overlap (Δ11 BPM, 9A→8A, Δenergy +0.00) |
| 9 | Low Tide | Afterglow | BLEND | 6.0 s | compatible keys, tempo close (Δ6 BPM, 8A→9A, Δenergy +0.00) |
| 10 | Afterglow | Drift Compass | DIP | 6.0 s | tempo step; dip instead of overlap (Δ12 BPM, 9A→9B, Δenergy -0.02) |
| 11 | Drift Compass | Static Bloom | CUT | 0.0 s | tempo gap too wide to cover (Δ41 BPM, 9B→8B, Δenergy +0.04) |

## Key estimator ablation

- Plain chroma: **9/12** exact keys.
- Bass-weighted chroma: **12/12** exact keys.

The low band carries the root; the plain chroma is swayed by cymbals and melody.

## Validation

- Every junction passes bounds checks (preset enum, length, start, levels, no overrun).

## Open

- Real-music accuracy (synthetic corpus is clean; drums and vocals will not be).
- Subjective quality: the plan is plausible by rule, not yet by ear.
- Half/double tempo confusion on sparse material is untested.
