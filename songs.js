/* Songs from Audius. No key and no account: the page only gives its name.
   from is the name of a genre, for what is popular in it this month, or the link of a playlist.
   Returns the songs that anyone may stream, in a random order. */
const API = "https://api.audius.co/v1",
  ME = "app_name=Relay";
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
export async function songsFrom(from) {
  let all;
  if (from.startsWith("https://")) {
    const p = [await get("/resolve?url=" + encodeURIComponent(from))].flat()[0];
    all = await get(`/playlists/${p.id}/tracks`);
  } else all = await get(`/tracks/trending?time=month&limit=60&genre=${encodeURIComponent(from)}`);
  const songs = (all || []).filter(allowed).map((t) => ({
      t: t.title,
      n: t.user.name,
      art: [t.artwork?.["480x480"], ...(t.artwork?.mirrors || []).map((m) => m + new URL(t.artwork["480x480"]).pathname)].filter(Boolean),
      link: "https://audius.co" + t.permalink,
      src: `${API}/tracks/${t.id}/stream?${ME}`,
    }));
  for (let i = songs.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [songs[i], songs[j]] = [songs[j], songs[i]];
  }
  return songs;
}
