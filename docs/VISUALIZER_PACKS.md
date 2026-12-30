# Visualiser packs

A pack is one JSON file of at most 64 KB with looks for the visualisers that Relay draws itself. It holds settings and never code or shaders. A
file with fields that aren't listed here is refused, and numbers outside their range are moved to its nearest end.

```json
{
  "format": 1,
  "id": "someone.rain",
  "name": "Rain",
  "author": "Someone",
  "version": 1,
  "looks": [
    {
      "visualizer": "TUNNEL",
      "name": "Drain",
      "amount": 30,
      "colours": "OWN",
      "own": [330844, 2068392, 14090224],
      "reaction": 120,
      "speed": 80,
      "beat": 100
    }
  ]
}
```

| Field | Values |
|---|---|
| `id` | 3 to 80 small letters, digits, dots and hyphens. The same id replaces the pack that is there. |
| `name`, `author` | At most 40 characters. A pack needs a name. |
| `looks` | 1 to 24. |
| `visualizer` | `FLOW`, `BARS`, `WAVE` (called strings in Relay), `TUNNEL`, `HALO`, `HILLS`, `KALEIDO`, `SPARKS` |
| `amount` | The visualiser's own option. Its range is in `VisualizerChoice`; leave it out for the usual one. |
| `colours` | `THEME`, `COVER`, `NEON`, `EMBER`, `SEA`, `VIOLET`, `MONO`, `OWN` |
| `own` | For `OWN`: three colours from dark to light, each 0xRRGGBB as an ordinary number. |
| `reaction`, `speed` | 20 to 200, in percent. |
| `beat` | 0 to 150, in percent. |

## Adding a pack

From a file, or from an extension repository, both under packs in the visualiser on the whole screen. In a repository's list a pack has the kind
`VISUALIZER_PACK`, no permissions and no Android package. Relay checks its size, its checksum and the list's signature like those of any entry.

**Before a repository lists the first pack:** Relay versions before this one don't know the kind and stop reading the whole list. Put packs in a
repository of their own, or wait until most people have updated.
