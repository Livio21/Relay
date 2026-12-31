/* the privacy page's list of the songs whose covers the front page shows */
import { songsFrom } from "./songs.js";
const all = await Promise.all(["Ambient", "Electronic", "Folk", "Rock"].map((from) => songsFrom(from).catch(() => [])));
const items = all.flat().filter((t) => t.tile.length).map((t) => {
  const li = document.createElement("li"),
    a = document.createElement("a");
  a.href = t.link;
  a.textContent = t.t;
  li.append(a, " by " + t.n);
  return li;
});
if (items.length) document.querySelector("#covers").replaceChildren(...items);
