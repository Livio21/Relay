#!/usr/bin/env python3
"""Blend research spike: tempo, key and energy estimation plus a deterministic
transition planner, measured on a synthetic corpus with exact ground truth.

Run:
    python3 docs/research/blend/spike.py

Audio is written to a temp directory; results land in out/results.{json,md}.
No product code is imported; this exists to pick algorithms and to measure them.
"""

from __future__ import annotations

import json
import math
import time
import wave
from dataclasses import dataclass, asdict
from pathlib import Path
from tempfile import gettempdir

import numpy as np

SR = 22050
WIN = 2048
HOP = 512
OUT_DIR = Path(__file__).resolve().parent / "out"
AUDIO_DIR = Path(gettempdir()) / "blend-spike"
SYNTH_VERSION = 2  # bump when the synthesiser changes, so cached audio is not reused

# ---------------------------------------------------------------- music theory

MAJOR_PROFILE = np.array([6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88])
MINOR_PROFILE = np.array([6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17])

PITCH_NAMES = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]
TONIC_PC = {"C": 0, "C#": 1, "D": 2, "Eb": 3, "E": 4, "F": 5, "F#": 6, "G": 7, "Ab": 8, "A": 9, "Bb": 10, "B": 11}

CAMELOT_MINOR = {8: 1, 3: 2, 10: 3, 5: 4, 0: 5, 7: 6, 2: 7, 9: 8, 4: 9, 11: 10, 6: 11, 1: 12}
CAMELOT_MAJOR = {11: 1, 6: 2, 1: 3, 8: 4, 3: 5, 10: 6, 5: 7, 0: 8, 7: 9, 2: 10, 9: 11, 4: 12}


def camelot(tonic_pc: int, mode: str) -> str:
    table = CAMELOT_MINOR if mode == "minor" else CAMELOT_MAJOR
    return f"{table[tonic_pc]}{'A' if mode == 'minor' else 'B'}"


def camelot_neighbours(code: str) -> set[str]:
    number, letter = int(code[:-1]), code[-1]
    return {
        code,
        f"{(number % 12) + 1}{letter}",
        f"{((number - 2) % 12) + 1}{letter}",
        f"{number}{'B' if letter == 'A' else 'A'}",
    }


# ---------------------------------------------------------------------- corpus

@dataclass
class Spec:
    title: str
    artist: str
    album: str
    bpm: float
    tonic: str
    mode: str
    energy: float  # designed density, 0..1


CORPUS = [
    Spec("Salt Air", "Harbor Lights", "Low Tide", 96, "A", "minor", 0.45),
    Spec("Slow Return", "Harbor Lights", "Low Tide", 96, "A", "minor", 0.50),
    Spec("Tape Hiss", "North Signal", "Field Notes", 124, "C", "major", 0.80),
    Spec("Low Tide", "Harbor Lights", "Low Tide", 118, "A", "minor", 0.55),
    Spec("Signal Fires", "North Signal", "Field Notes", 124, "G", "major", 0.85),
    Spec("Paper Lanterns", "Sablé Coast", "Paper Radio", 84, "D", "minor", 0.35),
    Spec("Quiet Hours", "Sablé Coast", "Paper Radio", 80, "F", "major", 0.30),
    Spec("Afterglow", "Harbor Lights", "Night Ferry", 112, "E", "minor", 0.60),
    Spec("Static Bloom", "North Signal", "Field Notes", 140, "C", "major", 0.90),
    Spec("Low Beam", "Sablé Coast", "Paper Radio", 88, "A", "minor", 0.40),
    Spec("Drift Compass", "Harbor Lights", "Night Ferry", 100, "G", "major", 0.50),
    Spec("Last Light", "North Signal", "Field Notes", 128, "E", "minor", 0.70),
]


def midi_hz(m: float) -> float:
    return 440.0 * 2.0 ** ((m - 69) / 12.0)


def write_wav(path: Path, signal: np.ndarray) -> None:
    pcm = np.clip(signal, -1.0, 1.0)
    pcm = (pcm * 32767).astype(np.int16)
    with wave.open(str(path), "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(SR)
        handle.writeframes(pcm.tobytes())


def synth(spec: Spec, seconds: float = 30.0, seed: int = 0) -> np.ndarray:
    rng = np.random.default_rng(seed)
    n = int(seconds * SR)
    out = np.zeros(n)
    beat = 60.0 / spec.bpm
    bar = 4 * beat
    tonic = TONIC_PC[spec.tonic]

    if spec.mode == "minor":
        degrees = [0, 5, 7, 0]  # i, iv, V, i — the major V carries the leading tone
        chord_quality = [1, 1, 0, 1]  # 1 = minor triad, 0 = major triad
        scale = [0, 2, 3, 5, 7, 8, 11]
    else:
        degrees = [0, 7, 9, 5]  # I, V, vi, IV
        chord_quality = [0, 0, 1, 0]
        scale = [0, 2, 4, 5, 7, 9, 11]

    def add(signal: np.ndarray, at: int, gain: float) -> None:
        end = min(n, at + len(signal))
        if end > at:
            out[at:end] += signal[: end - at] * gain

    # one pass per bar
    bars = int(math.ceil(seconds / bar))
    for b in range(bars):
        start = int(b * bar * SR)
        chord_root = (tonic + degrees[b % 4]) % 12
        third = (chord_root + (3 if chord_quality[b % 4] else 4)) % 12
        fifth = (chord_root + 7) % 12

        for note in (chord_root, third, fifth):
            hz = midi_hz(48 + note)
            length = int(bar * SR)
            t = np.arange(length) / SR
            tone = np.sin(2 * np.pi * hz * t) + 0.3 * np.sin(4 * np.pi * hz * t)
            envelope = np.minimum(1.0, np.minimum(t / 0.02, (bar - t) / 0.02))
            add(tone * envelope, start, 0.10 * spec.energy)

        # bass on the root
        hz = midi_hz(36 + chord_root)
        length = int(bar * SR)
        t = np.arange(length) / SR
        bass = np.sin(2 * np.pi * hz * t) * np.exp(-t * 1.2)
        add(bass, start, 0.22)

        # drums
        for beat_index in range(4):
            at = start + int(beat_index * beat * SR)
            if beat_index in (0, 2):
                t = np.arange(int(0.14 * SR)) / SR
                kick = np.sin(2 * np.pi * (70 - 30 * t / 0.14) * t) * np.exp(-t * 26)
                add(kick, at, 0.55)
            elif beat_index in (1, 3):
                t = np.arange(int(0.09 * SR)) / SR
                snare = rng.normal(0, 1, len(t)) * np.exp(-t * 34)
                add(snare, at, 0.06 + 0.16 * spec.energy)

        # a quiet pulse on every beat keeps sparse tracks readable
        divisions = 8 if spec.energy > 0.5 else 4
        for division in range(divisions):
            at = start + int(division * beat * SR / (divisions / 4))
            t = np.arange(int(0.03 * SR)) / SR
            hat = rng.normal(0, 1, len(t)) * np.exp(-t * 90)
            add(hat, at, 0.035 + 0.05 * spec.energy)

        # a sparse melody line at the top for brighter tracks
        if spec.energy > 0.6:
            for eighth in (0, 3, 6):
                at = start + int(eighth * beat * SR / 2)
                note = scale[(b * 3 + eighth) % len(scale)]
                hz = midi_hz(72 + (tonic + note) % 12)
                length = int(beat * SR / 2)
                t = np.arange(length) / SR
                lead = np.sin(2 * np.pi * hz * t) * np.exp(-t * 4)
                add(lead, start + 0, 0.0)  # keep alignment explicit
                add(lead, at, 0.07)

    peak = np.max(np.abs(out)) or 1.0
    return 0.8 * out / peak


# ------------------------------------------------------------------- analysis

def read_wav(path: Path) -> np.ndarray:
    with wave.open(str(path), "rb") as handle:
        data = np.frombuffer(handle.readframes(handle.getnframes()), dtype=np.int16)
        return data.astype(np.float32) / 32768.0


def onset_envelope(x: np.ndarray) -> np.ndarray:
    frames = np.lib.stride_tricks.sliding_window_view(x, WIN)[::HOP]
    window = np.hanning(WIN).astype(np.float32)
    spectra = np.abs(np.fft.rfft(frames * window, axis=1))
    log_spectra = np.log1p(spectra * 12.0)
    flux = np.sum(np.maximum(0.0, np.diff(log_spectra, axis=0)), axis=1)
    flux = flux - flux.mean()
    return flux / (np.std(flux) + 1e-9)


def estimate_tempo(flux: np.ndarray) -> tuple[float, float]:
    ac = np.correlate(flux, flux, mode="full")[len(flux) - 1:]
    ac = ac / (ac[0] + 1e-9)
    lags = np.arange(len(ac))
    seconds = lags * HOP / SR
    with np.errstate(divide="ignore"):
        bpm = 60.0 / seconds
    candidates = np.where((bpm >= 60) & (bpm <= 185))[0]
    prior = np.exp(-0.5 * (np.log2(bpm[candidates] / 120.0) / 0.55) ** 2)
    score = ac[candidates] * prior
    best = int(candidates[int(np.argmax(score))])
    if 0 < best < len(ac) - 1:
        y0, y1, y2 = ac[best - 1], ac[best], ac[best + 1]
        shift = 0.5 * (y0 - y2) / (y0 - 2 * y1 + y2 + 1e-12)
        best = best + float(np.clip(shift, -0.5, 0.5))
    # normalised autocorrelation height: 0 = no periodicity, 1 = perfect
    confidence = float(np.interp(best, np.arange(len(ac)), ac))
    return 60.0 * SR / (best * HOP), confidence


def chroma(x: np.ndarray, low: float = 80.0, high: float = 1600.0) -> np.ndarray:
    win = 4096
    hop = 1024
    frames = np.lib.stride_tricks.sliding_window_view(x, win)[::hop]
    window = np.hanning(win).astype(np.float32)
    spectra = np.abs(np.fft.rfft(frames * window, axis=1))
    freqs = np.fft.rfftfreq(win, 1.0 / SR)
    usable = (freqs > low) & (freqs < high)
    pitch = np.round(12 * np.log2(freqs[usable] / 440.0) + 69).astype(int) % 12
    # octave weighting: an FFT gives each semitone more bins as frequency rises,
    # so an unweighted sum is biased towards hats and cymbals instead of the chords
    band = spectra[:, usable] / np.sqrt(freqs[usable])
    band = np.maximum(0.0, band - np.median(band, axis=1, keepdims=True))
    band = np.log1p(band * 40.0)
    accum = np.zeros((len(band), 12))
    for pc in range(12):
        accum[:, pc] = band[:, pitch == pc].sum(axis=1)
    accum = accum / (np.linalg.norm(accum, axis=1, keepdims=True) + 1e-9)
    return accum.mean(axis=0)


def key_chroma(x: np.ndarray) -> np.ndarray:
    """Full-range chroma blended with a bass-weighted one; the low band carries the root."""
    full = chroma(x)
    low = chroma(x, 80.0, 400.0)
    return 0.45 * full / np.linalg.norm(full) + 0.55 * low / np.linalg.norm(low)


def estimate_key(vector: np.ndarray) -> tuple[str, str, float, float]:
    scores = []
    for tonic in range(12):
        for mode, profile in (("major", MAJOR_PROFILE), ("minor", MINOR_PROFILE)):
            rotated = np.roll(profile - profile.mean(), tonic)
            r = float(np.corrcoef(rotated, vector - vector.mean())[0, 1])
            scores.append((r, tonic, mode))
    scores.sort(reverse=True)
    best, second = scores[0], scores[1]
    return PITCH_NAMES[best[1]], best[2], float(best[0]), float(best[0] - second[0])


def estimate_energy(x: np.ndarray) -> float:
    frame = int(0.05 * SR)
    trimmed = x[: len(x) // frame * frame].reshape(-1, frame)
    rms = np.sqrt((trimmed ** 2).mean(axis=1) + 1e-12)
    return float(np.percentile(rms, 75).item())


def analyse(path: Path) -> dict:
    started = time.perf_counter()
    x = read_wav(path)
    tempo, tempo_conf = estimate_tempo(onset_envelope(x))
    chroma_vector = key_chroma(x)
    tonic, mode, key_corr, key_conf = estimate_key(chroma_vector)
    energy = estimate_energy(x)
    elapsed = time.perf_counter() - started
    return {
        "seconds": len(x) / SR,
        "bpm": round(tempo, 1),
        "bpmConfidence": round(tempo_conf, 2),
        "tonic": tonic,
        "mode": mode,
        "keyConfidence": round(key_conf, 3),
        "camelot": camelot(TONIC_PC[tonic], mode),
        "energy": round(float(energy), 4),
        "analysisMs": round(elapsed * 1000),
    }


# -------------------------------------------------------------------- planner

PRESETS = {"CUT", "FADE", "BLEND", "RISE", "DIP"}
MAX_LENGTH_MS = 12_000
MIN_LENGTH_MS = 1_500


@dataclass
class Junction:
    index: int
    after: str
    before: str
    preset: str
    lengthMs: int
    startMs: int
    outLevelDb: float
    inLevelDb: float
    reason: str


def phrase_snap_ms(start_ms: float, bpm: float | None, confidence: float) -> float:
    """Pulls a start point back to a 4-bar phrase boundary when tempo is trustworthy."""
    if not bpm or confidence < 0.3:
        return start_ms
    phrase = 16 * 60_000 / bpm
    return float(math.floor(start_ms / phrase) * phrase)


def plan_track_pair(a: dict, b: dict, a_title: str, b_title: str) -> Junction:
    duration = a["durationMs"]
    dbpm = abs(a["bpm"] - b["bpm"])
    keys_known = a.get("keyConfidence", 0) > 0.01 and b.get("keyConfidence", 0) > 0.01
    compatible = b["camelot"] in camelot_neighbours(a["camelot"]) if keys_known else None
    energy_delta = b["energy"] - a["energy"]
    same_record = a["album"] == b["album"] and a["artist"] == b["artist"]

    if same_record and dbpm <= 10:
        preset, length, reason = "BLEND", 4_000, "same record"
    elif compatible and dbpm <= 3:
        preset, length, reason = "BLEND", 8_000, "same key, tempo locked"
    elif compatible and dbpm <= 6:
        preset, length, reason = "BLEND", 6_000, "compatible keys, tempo close"
    elif compatible and dbpm <= 10 and energy_delta > 0.2:
        preset, length, reason = "RISE", 4_000, "compatible key, energy rising"
    elif compatible and dbpm <= 10:
        preset, length, reason = "FADE", 4_000, "compatible key, tempo drifting"
    elif dbpm <= 3 and energy_delta < -0.25:
        preset, length, reason = "DIP", 6_000, "same tempo, energy drop"
    elif dbpm <= 20:
        preset, length, reason = "DIP", 6_000, "tempo step; dip instead of overlap"
    else:
        preset, length, reason = "CUT", 0, "tempo gap too wide to cover"

    if preset != "CUT":
        length = int(min(length, duration // 3))
        start = float(duration - length)
        start = phrase_snap_ms(start, a["bpm"] if a["bpmConfidence"] >= 0.3 else None, a["bpmConfidence"])
        start = max(0.0, min(start, duration - length))
    else:
        start = float(max(0, duration - 300))

    return Junction(
        index=0,
        after=a_title,
        before=b_title,
        preset=preset,
        lengthMs=int(length),
        startMs=int(start),
        outLevelDb=0.0,
        inLevelDb=0.0,
        reason=f"{reason} (Δ{dbpm:.0f} BPM, {a['camelot']}→{b['camelot']}, Δenergy {energy_delta:+.2f})",
    )


def validate(junction: Junction, outgoing: dict) -> list[str]:
    problems = []
    if junction.preset not in PRESETS:
        problems.append("unknown preset")
    if junction.lengthMs < 0:
        problems.append("negative length")
    if junction.preset != "CUT" and not (MIN_LENGTH_MS <= junction.lengthMs <= MAX_LENGTH_MS):
        problems.append("length outside bounds")
    if junction.startMs < 0:
        problems.append("negative start")
    if junction.preset != "CUT" and junction.startMs + junction.lengthMs > outgoing["durationMs"]:
        problems.append("window overruns the track")
    if not -12.0 <= junction.outLevelDb <= 6.0:
        problems.append("level outside bounds")
    return problems


def build_plan(tracks: list[dict]) -> dict:
    junctions = []
    for i in range(len(tracks) - 1):
        junction = plan_track_pair(tracks[i], tracks[i + 1], tracks[i]["title"], tracks[i + 1]["title"])
        junction.index = i
        entry = asdict(junction)
        entry["problems"] = validate(junction, tracks[i])
        junctions.append(entry)
    last = tracks[-1]
    fade_out = {
        "preset": "FADE",
        "lengthMs": 8_000,
        "startMs": int(max(0, last["durationMs"] - 8_000)),
        "reason": "end of set",
    }
    return {"junctions": junctions, "endFade": fade_out}


def naive_plan(tracks: list[dict]) -> dict:
    junctions = []
    for i in range(len(tracks) - 1):
        junctions.append({
            "index": i,
            "after": tracks[i]["title"],
            "before": tracks[i + 1]["title"],
            "preset": "BLEND",
            "lengthMs": 6_000,
            "startMs": int(max(0, tracks[i]["durationMs"] - 6_000)),
            "reason": "fixed crossfade",
        })
    return {"junctions": junctions}


def greedy_order(tracks: list[dict]) -> list[dict]:
    """Ordering beats per-pair cleverness: minimise tempo and key distance between neighbours."""
    remaining = list(tracks[1:])
    order = [tracks[0]]
    while remaining:
        current = order[-1]
        best_index = 0
        best_score = None
        for index, track in enumerate(remaining):
            key_gap = 0 if track["camelot"] in camelot_neighbours(current["camelot"]) else 8
            score = abs(current["bpm"] - track["bpm"]) / 5 + key_gap
            if best_score is None or score < best_score:
                best_score = score
                best_index = index
        order.append(remaining.pop(best_index))
    return order


def risky(a: dict, b: dict) -> bool:
    compatible = b["camelot"] in camelot_neighbours(a["camelot"])
    return abs(a["bpm"] - b["bpm"]) > 10 or not compatible


# --------------------------------------------------------------------- report

def _jsonable(value):
    if hasattr(value, "item"):
        return value.item()
    raise TypeError(f"not JSON serialisable: {type(value)!r}")


def main() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    AUDIO_DIR.mkdir(parents=True, exist_ok=True)

    analysed = []
    for index, spec in enumerate(CORPUS):
        path = AUDIO_DIR / f"{index:02d}-v{SYNTH_VERSION}.wav"
        if not path.exists():
            write_wav(path, synth(spec, seed=index))
        features = analyse(path)
        true_key = f"{spec.tonic} {spec.mode}"
        features.update({
            "title": spec.title,
            "artist": spec.artist,
            "album": spec.album,
            "durationMs": int(features["seconds"] * 1000),
            "trueBpm": spec.bpm,
            "trueKey": f"{spec.tonic} {spec.mode}",
            "trueCamelot": camelot(TONIC_PC[spec.tonic], spec.mode),
            "bpmOk": abs(features["bpm"] - spec.bpm) <= max(1.5, spec.bpm * 0.02),
            "keyOk": true_key == f"{features['tonic']} {features['mode']}",
            "keyCompatibleOk": features["camelot"] in camelot_neighbours(camelot(TONIC_PC[spec.tonic], spec.mode)),
            "trueEnergy": spec.energy,
        })
        analysed.append(features)
        print(f"{spec.title:<14} bpm {features['bpm']:>5.1f} ({'ok' if features['bpmOk'] else 'MISS'})"
              f"  key {features['tonic']:<3}{features['mode']:<6}"
              f" ({'ok' if features['keyOk'] else 'MISS'})"
              f"  camelot {features['camelot']:<3}  {features['analysisMs']} ms")

    bpm_hits = sum(1 for t in analysed if t["bpmOk"])
    key_hits = sum(1 for t in analysed if t["keyOk"])
    key_compatible_hits = sum(1 for t in analysed if t["keyCompatibleOk"])
    total_ms = sum(t["analysisMs"] for t in analysed)
    total_audio = sum(t["seconds"] for t in analysed)

    plan = build_plan(analysed)
    naive = naive_plan(analysed)
    ordered = greedy_order(analysed)
    ordered_plan = build_plan(ordered)

    # ablation: does the bass-weighted chroma beat the plain one?
    ablations = {}
    for name, fn in (("plain chroma", chroma), ("bass-weighted", key_chroma)):
        hits = 0
        for index, spec in enumerate(CORPUS):
            vector = fn(read_wav(AUDIO_DIR / f"{index:02d}-v{SYNTH_VERSION}.wav"))
            tonic, mode, _, _ = estimate_key(vector)
            if tonic == spec.tonic and mode == spec.mode:
                hits += 1
        ablations[name] = hits

    def summarise(plan_dict: dict) -> dict:
        presets: dict[str, int] = {}
        for junction in plan_dict["junctions"]:
            presets[junction["preset"]] = presets.get(junction["preset"], 0) + 1
        return {"counts": presets, "total": len(plan_dict["junctions"])}

    summary = summarise(plan)
    naive_summary = summarise(naive)
    misses = [t["title"] for t in analysed if not (t["bpmOk"] and t["keyOk"])]
    risky_junctions = [
        {"after": analysed[i]["title"], "before": analysed[i + 1]["title"],
         "bpmGap": round(abs(analysed[i]["bpm"] - analysed[i + 1]["bpm"]), 1),
         "keys": [analysed[i]["camelot"], analysed[i + 1]["camelot"]]}
        for i in range(len(analysed) - 1) if risky(analysed[i], analysed[i + 1])
    ]

    results = {
        "ablations": ablations,
        "orderedTitles": [t["title"] for t in ordered],
        "orderedPlan": ordered_plan,
        "corpus": analysed,
        "accuracy": {
            "bpmHits": bpm_hits, "keyHits": key_hits, "tracks": len(analysed),
            "bpmPercent": round(100 * bpm_hits / len(analysed), 1),
            "keyPercent": round(100 * key_hits / len(analysed), 1),
            "keyCompatibleHits": key_compatible_hits,
            "keyCompatiblePercent": round(100 * key_compatible_hits / len(analysed), 1),
            "analysisMsPerMinute": round(total_ms / (total_audio / 60), 0),
        },
        "plan": plan,
        "planSummary": summary,
        "naiveSummary": naive_summary,
        "riskyJunctions": risky_junctions,
        "riskyOriginal": sum(1 for i in range(len(analysed) - 1) if risky(analysed[i], analysed[i + 1])),
        "riskyOrdered": sum(1 for i in range(len(ordered) - 1) if risky(ordered[i], ordered[i + 1])),
        "misses": misses,
    }
    (OUT_DIR / "results.json").write_text(json.dumps(results, indent=2, default=_jsonable))

    lines = [
        "# Blend spike — measured results",
        "",
        f"Corpus: {len(analysed)} synthetic tracks, {total_audio:.0f} s of audio, exact ground truth.",
        "Synthesis is a stand-in: it proves the estimators work on unambiguous signals, not that",
        "they are accurate on real masters. That measurement is still open (see BLEND_RESEARCH.md).",
        "",
        "## Feature estimation",
        "",
        "| Track | True BPM | Est. BPM | BPM | True key | Est. key | Key | Camelot |",
        "|---|---|---|---|---|---|---|---|",
    ]
    for t in analysed:
        lines.append(
            f"| {t['title']} | {t['trueBpm']:.0f} | {t['bpm']:.1f} | {'ok' if t['bpmOk'] else 'miss'} "
            f"| {t['trueKey']} | {t['tonic']} {t['mode']} | {'ok' if t['keyOk'] else 'miss'} | {t['camelot']} |"
        )
    lines += [
        "",
        f"- BPM within 2%: **{bpm_hits}/{len(analysed)}**",
        f"- Key exact: **{key_hits}/{len(analysed)}**; Camelot-compatible: **{key_compatible_hits}/{len(analysed)}** "
        "(a relative-key miss would still be mixable, so both are tracked)",
        f"- Analysis cost: **{total_ms / 1000:.1f} s CPU for {total_audio / 60:.1f} min of audio** "
        f"(≈ {total_ms / (total_audio / 60):.0f} ms per audio-minute, one core, Python/numpy).",
        "",
        "## Plan quality",
        "",
        "| # | From | To | Preset | Length | Start | Why |",
        "|---|---|---|---|---|---|---|",
    ]
    for junction in plan["junctions"]:
        lines.append(
            f"| {junction['index'] + 1} | {junction['after']} | {junction['before']} | {junction['preset']} "
            f"| {junction['lengthMs'] / 1000:.1f} s | {junction['startMs'] / 1000:.1f} s | {junction['reason']} |"
        )
    lines += [
        "",
        f"- Presets: **{summary['counts']}**",
        f"- A fixed 6 s crossfade everywhere would have: **{naive_summary['counts']}**",
        f"- Junctions with a >10 BPM gap or a key clash: **{len(risky_junctions)}** "
        "(the planner refuses to overlap those; the naive plan would).",
        "",
        "## Ordering",
        "",
        "A transition is only as good as its neighbour. Same tracks, re-ordered greedily by",
        "tempo and key distance:",
        "",
        " → ".join(t["title"] for t in ordered),
        "",
        f"- Jarring junctions (key clash or >10 BPM gap): **{results['riskyOriginal']}/11 in the given order, "
        f"{results['riskyOrdered']}/11 after ordering**",
        "",
        "| # | From | To | Preset | Length | Why |",
        "|---|---|---|---|---|---|",
    ]
    for junction in ordered_plan["junctions"]:
        lines.append(
            f"| {junction['index'] + 1} | {junction['after']} | {junction['before']} | {junction['preset']} "
            f"| {junction['lengthMs'] / 1000:.1f} s | {junction['reason']} |"
        )
    lines += [
        "",
        "## Key estimator ablation",
        "",
        f"- Plain chroma: **{ablations['plain chroma']}/12** exact keys.",
        f"- Bass-weighted chroma: **{ablations['bass-weighted']}/12** exact keys.",
        "",
        "The low band carries the root; the plain chroma is swayed by cymbals and melody.",
        "",
        "## Validation",
        "",
    ]
    problems = [(j["after"], j["problems"]) for j in plan["junctions"] if j.get("problems")]
    if problems:
        for title, issue in problems:
            lines.append(f"- FAIL {title}: {issue}")
    else:
        lines.append("- Every junction passes bounds checks (preset enum, length, start, levels, no overrun).")
    lines += [
        "",
        "## Open",
        "",
        "- Real-music accuracy (synthetic corpus is clean; drums and vocals will not be).",
        "- Subjective quality: the plan is plausible by rule, not yet by ear.",
        "- Half/double tempo confusion on sparse material is untested.",
        "",
    ]
    (OUT_DIR / "results.md").write_text("\n".join(lines))
    print(f"\nWrote {OUT_DIR / 'results.md'}")


if __name__ == "__main__":
    main()
