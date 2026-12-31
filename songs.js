/* Songs from Audius. No key and no account: the page only gives its name.
   from is the name of a genre, for what is popular in it this month, or the link of a playlist.
   Returns the songs that anyone may stream. The lists and the covers stay in the browser for a day, so a second visit
   asks for nothing again, and a song its artist takes down is gone the day after. */
const API = "https://api.audius.co/v1",
  ME = "app_name=Relay";
const DAY = 864e5;
let kept = {}; // stays empty where the browser keeps nothing, and the page just asks again
try {
  kept = JSON.parse(localStorage.relaySongs || "{}");
  if (!(Date.now() - kept.since < DAY)) {
    kept = { since: Date.now(), lists: {} };
    globalThis.caches?.delete("relay-covers").catch(() => {});
  }
} catch {
  kept = {};
}
kept.lists ??= {};
async function get(path) {
  const r = await fetch(API + path + (path.includes("?") ? "&" : "?") + ME);
  if (!r.ok) throw Error("Audius answered " + r.status);
  return (await r.json()).data;
}
/* left out: locked, hidden or removed songs, ones kept for chosen apps, explicit ones,
   non-commercial licences, and remixes or covers of someone else's song */
export const allowed = (t) =>
  !t.is_stream_gated &&
  !t.is_unlisted &&
  !t.is_delete &&
  t.is_available !== false &&
  t.is_streamable !== false &&
  t.access?.stream !== false &&
  !t.allowed_api_keys?.length &&
  !/^explicit$/i.test(t.parental_warning_type || "") &&
  !/non.?commercial|\bNC\b/i.test(t.license || "") &&
  !t.remix_of?.tracks?.length &&
  !t.cover_original_song_title;
const asked = {};
export const songsFrom = (from) => (asked[from] ??= kept.lists[from] ? Promise.resolve(kept.lists[from]) : ask(from).catch((e) => (delete asked[from], Promise.reject(e))));
async function ask(from) {
  let all;
  if (from.startsWith("https://")) {
    const p = [await get("/resolve?url=" + encodeURIComponent(from))].flat()[0];
    all = await get(`/playlists/${p.id}/tracks`);
  } else all = await get(`/tracks/trending?time=month&limit=60&genre=${encodeURIComponent(from)}`);
  const songs = (all || []).filter(allowed).map((t) => ({
      t: t.title,
      n: t.user.name,
      art: at(t.artwork, "480x480"),
      tile: at(t.artwork, "150x150"),
      link: "https://audius.co" + t.permalink,
      src: `${API}/tracks/${t.id}/stream?${ME}`,
    }));
  try {
    kept.lists[from] = songs;
    localStorage.relaySongs = JSON.stringify(kept);
  } catch {}
  return songs;
}
/* every address of one size of a cover */
const at = (a, size) => (a?.[size] ? [a[size], ...(a.mirrors || []).map((m) => m + new URL(a[size]).pathname)] : []);
/* a cover, from the browser's own copy if there is one. Tries each address until one works. */
export async function picture(urls) {
  const shelf = await (async () => caches.open("relay-covers"))().catch(() => {});
  for (const url of urls) {
    const r = await shelf?.match(url).catch(() => {});
    if (r) return createImageBitmap(await r.blob()).catch(() => {});
  }
  for (const url of urls)
    try {
      const r = await fetch(url, { signal: AbortSignal.timeout?.(9000) });
      if (!r.ok) continue;
      shelf?.put(url, r.clone()).catch(() => {});
      return await createImageBitmap(await r.blob());
    } catch {}
}
