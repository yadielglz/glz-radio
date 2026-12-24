import "./styles.css";
import { icons } from "./js/icons.js";
import { DIALS, MODES, applyAppearance, migrateAppearance, readAppearance, syncThemeColor } from "./js/themes.js";
import { loadStationCatalog, parseNumericFreq, slugifyStation, stationCity } from "./js/catalog.js";
import { TunerDial } from "./js/dial.js";

const $ = (selector) => document.querySelector(selector);
const FALLBACK_LOGO = "/assets/app-icon.png";
const RETRY_DELAYS_MS = [2000, 4000, 8000, 15000, 30000];
const BANDS = ["FM", "AM", "Satellite"];
const FADE_MS = 20000;

function readJson(key, fallback) {
  try {
    return JSON.parse(localStorage.getItem(key)) ?? fallback;
  } catch {
    return fallback;
  }
}
const save = (key, value) => {
  try {
    localStorage.setItem(key, typeof value === "string" ? value : JSON.stringify(value));
  } catch {
    // Private mode or full storage: keep going without persistence.
  }
};
const asList = (value) => (Array.isArray(value) ? value : []);

migrateAppearance();
const savedVolume = Number(localStorage.getItem("glz-volume") ?? 0.9);

const state = {
  stations: [],
  source: "",
  updatedAt: 0,
  selected: null,
  band: "FM",
  playing: false,
  wantPlay: false,
  status: "",
  filter: "All",
  city: "",
  query: "",
  appearance: readAppearance(),
  favorites: new Set(asList(readJson("glz-favorites", []))),
  presets: Array.from({ length: 6 }, (_, i) => asList(readJson("glz-presets", []))[i] ?? null),
  recent: asList(readJson("glz-recent", [])),
  volume: savedVolume >= 0 && savedVolume <= 1 ? savedVolume : 0.9,
  muted: localStorage.getItem("glz-muted") === "true",
  fade: 1,
  sleepEnd: 0,
  sleepTick: 0,
  retries: 0,
  retryTimer: 0,
  health: {}
};

const audio = new Audio();
audio.preload = "none";

/* ---------- Helpers ---------- */

const escapeHtml = (value) => String(value ?? "").replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
const bandLabel = (band) => (band === "Satellite" ? "Online" : band);
const freqNumber = (station) =>
  station.band === "Satellite" ? "" : String(station.frequency).replace(/^(FM|AM)\s*/i, "");
// Browsers refuse plain-HTTP audio on an HTTPS page. The Android app can still play it.
const appOnly = (station) => location.protocol === "https:" && station.stream.startsWith("http:");
const byName = (name) => state.stations.find((s) => s.name === name);
const byDial = (a, b) =>
  BANDS.indexOf(a.band) - BANDS.indexOf(b.band) ||
  parseNumericFreq(a.frequency) - parseNumericFreq(b.frequency) ||
  a.name.localeCompare(b.name);

function toast(message) {
  const el = $("#toast");
  el.textContent = message;
  el.classList.add("show");
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => el.classList.remove("show"), 2600);
}

// Error events do not bubble, so catch broken logos on the way down.
document.addEventListener("error", (e) => {
  if (e.target instanceof HTMLImageElement && !e.target.src.endsWith(FALLBACK_LOGO)) e.target.src = FALLBACK_LOGO;
}, true);

document.querySelectorAll("[data-icon]").forEach((el) => { el.innerHTML = icons[el.dataset.icon]; });

/* ---------- Tuner ---------- */

const dial = new TunerDial({
  window: $("#tape-window"),
  tape: $("#tape"),
  onPreview({ near, value }) {
    if (value) $("#freq-num").textContent = value;
    $("#now-name").textContent = near?.name ?? "";
    $("#now-meta").textContent = near ? describe(near) : "";
  },
  onTune: (station) => tune(station)
});

const taglineOf = (s) => (s.tagline && slugifyStation(s.tagline) !== s.slug ? s.tagline : "");
const describe = (s) => [taglineOf(s), s.callSign, stationCity(s)].filter(Boolean).join(" · ");
const describeShort = (s) => [taglineOf(s) || s.callSign, stationCity(s)].filter(Boolean).join(" · ");

function showBand(band) {
  state.band = band;
  dial.setBand(band, state.stations.filter((s) => s.band === band));
  renderBands();
}

function renderBands() {
  $("#bands").innerHTML = BANDS.filter((b) => state.stations.some((s) => s.band === b))
    .map((b) => `<button type="button" data-band="${b}" aria-pressed="${b === state.band}">${bandLabel(b)}</button>`)
    .join("");
}

function renderNow() {
  const station = state.selected;
  document.body.classList.toggle("playing", state.playing);
  for (const id of ["#play", "#bar-play"]) {
    // While connecting, the button already offers to cancel.
    $(id).innerHTML = state.wantPlay ? icons.pause : icons.play;
    $(id).setAttribute("aria-label", state.wantPlay ? "Pause" : "Play");
    $(id).disabled = !station;
  }
  if (!station) return;

  const online = station.band === "Satellite";
  $("#freq").classList.toggle("online", online);
  $("#freq-num").textContent = online ? "Online" : freqNumber(station);
  $("#freq-band").textContent = online ? "" : station.band;
  $("#now-name").textContent = station.name;
  $("#now-meta").textContent = describe(station);
  if ($("#art").dataset.logo !== station.logo) {
    $("#art").dataset.logo = station.logo;
    $("#art").src = station.logo;
  }
  $("#bar-freq").textContent = online ? "" : freqNumber(station);
  $("#bar-name").textContent = station.name;

  const saved = state.favorites.has(station.name);
  $("#fav").innerHTML = `${saved ? icons.heartFilled : icons.heartEmpty}<span>${saved ? "Saved" : "Save"}</span>`;
  $("#fav").setAttribute("aria-pressed", String(saved));
  document.title = `${station.name} · Glz Radio`;
}

function setStatus(message) {
  state.status = message;
  $("#status").textContent = message;
  $("#bar-status").textContent = message;
}

function renderPresets() {
  $("#presets").innerHTML = state.presets.map((name, i) => {
    const station = name && byName(name);
    const on = station && station.name === state.selected?.name;
    return station
      ? `<button type="button" data-preset="${i}" aria-pressed="${Boolean(on)}" title="Hold to change">
          <small>${i + 1}</small><b>${escapeHtml(freqNumber(station) || station.name)}</b><span>${escapeHtml(freqNumber(station) ? station.name : "Online")}</span></button>`
      : `<button type="button" class="empty" data-preset="${i}" aria-label="Preset ${i + 1}, empty. Save the current station">
          <small>${i + 1}</small><b>+</b><span>Set</span></button>`;
  }).join("");
}

function renderRecent() {
  const list = state.recent.map(byName).filter((s) => s && s.name !== state.selected?.name).slice(0, 6);
  $("#recent").hidden = !list.length;
  $("#recent-row").innerHTML = list.map((s) =>
    `<button type="button" data-station="${escapeHtml(s.name)}"><img src="${escapeHtml(s.logo)}" alt="" loading="lazy"><span>${escapeHtml(s.name)}</span></button>`
  ).join("");
}

/* ---------- Station guide ---------- */

function visibleStations() {
  const words = state.query.trim().toLowerCase().split(/\s+/).filter(Boolean);
  return state.stations.filter((s) => {
    if (state.filter === "Saved" && !state.favorites.has(s.name)) return false;
    if (BANDS.includes(state.filter) && s.band !== state.filter) return false;
    if (state.city && stationCity(s) !== state.city) return false;
    const text = `${s.name} ${s.frequency} ${bandLabel(s.band)} ${s.callSign} ${s.tagline} ${s.location}`.toLowerCase();
    return words.every((w) => text.includes(w));
  });
}

function stationRow(s) {
  const on = s.name === state.selected?.name;
  const saved = state.favorites.has(s.name);
  const health = state.health[s.name];
  const note = appOnly(s) ? "Android app only" : health && !health.ok ? health.label : "";
  return `<li class="station${on ? " on" : ""}">
    <button type="button" class="tune" data-station="${escapeHtml(s.name)}"${on ? ' aria-current="true"' : ""}>
      <span class="num">${escapeHtml(freqNumber(s)) || '<i aria-hidden="true"></i>'}</span>
      <img src="${escapeHtml(s.logo)}" alt="" loading="lazy">
      <span class="text"><b>${escapeHtml(s.name)}</b><small>${note ? `<em>${escapeHtml(note)}</em>` : escapeHtml(describeShort(s))}</small></span>
    </button>
    <button type="button" class="heart" data-favorite="${escapeHtml(s.name)}" aria-pressed="${saved}" aria-label="Save ${escapeHtml(s.name)}">${saved ? icons.heartFilled : icons.heartEmpty}</button>
  </li>`;
}

function renderStations() {
  const list = visibleStations();
  const focused = document.activeElement?.closest?.("#stations button")?.dataset;
  if (!list.length) {
    const message = !state.stations.length
      ? "Loading stations…"
      : state.filter === "Saved" && !state.favorites.size
        ? "Nothing saved yet. Tap the heart on any station to keep it here."
        : "No stations match. Try another name, or clear the filters.";
    $("#stations").innerHTML = `<p class="none">${message}</p>`;
    return;
  }
  $("#stations").innerHTML = BANDS.map((band) => {
    const rows = list.filter((s) => s.band === band);
    return rows.length
      ? `<section><h3>${bandLabel(band)}</h3><ul>${rows.map(stationRow).join("")}</ul></section>`
      : "";
  }).join("");
  // Rebuilding the list must not drop keyboard focus.
  if (focused) {
    const key = focused.station ? "station" : "favorite";
    [...document.querySelectorAll(`#stations [data-${key}]`)].find((el) => el.dataset[key] === focused[key])?.focus({ preventScroll: true });
  }
}

function renderFilters() {
  const options = ["All", "Saved", ...BANDS];
  $("#filters").innerHTML = options.map((f) =>
    `<button type="button" data-filter="${f}" aria-pressed="${state.filter === f}">${bandLabel(f)}</button>`
  ).join("");
  const cities = [...new Set(state.stations.map(stationCity))].sort((a, b) => a.localeCompare(b));
  if (!cities.includes(state.city)) state.city = "";
  $("#city").innerHTML = `<option value="">All cities</option>${cities.map((c) => `<option>${escapeHtml(c)}</option>`).join("")}`;
  $("#city").value = state.city;
}

/* ---------- Playback ---------- */

function applyVolume() {
  audio.volume = state.muted ? 0 : state.volume * state.fade;
  const level = state.muted ? 0 : Math.round(state.volume * 100);
  $("#volume").value = String(level);
  $("#volume").style.setProperty("--level", `${level}%`);
  $("#mute").innerHTML = level ? icons.volume : icons.muted;
  $("#mute").setAttribute("aria-label", level ? "Mute" : "Unmute");
  save("glz-volume", String(state.volume));
  save("glz-muted", String(state.muted));
}

function cue(station) {
  state.selected = station;
  if (station.band !== state.band || !dial.stops.length) {
    dial.current = station;
    showBand(station.band);
  } else {
    dial.select(station);
  }
  renderNow();
  renderPresets();
  renderRecent();
  renderStations();
}

function tune(station) {
  const same = station.name === state.selected?.name;
  if (same && state.wantPlay) {
    dial.select(station);
    renderNow();
    return;
  }
  if (!same) release();
  state.retries = 0;
  state.recent = [station.name, ...state.recent.filter((n) => n !== station.name)].slice(0, 8);
  save("glz-recent", state.recent);
  cue(station);
  const url = new URL(location.href);
  url.searchParams.set("station", station.slug);
  history.replaceState({}, "", url);
  play();
}

/** Drop the connection. Live radio should resume live, not from an old buffer. */
function release() {
  clearTimeout(state.retryTimer);
  audio.pause();
  audio.removeAttribute("src");
  audio.load();
  state.playing = false;
}

async function play() {
  const station = state.selected;
  if (!station) return;
  clearTimeout(state.retryTimer);
  if (appOnly(station)) {
    state.wantPlay = false;
    renderNow();
    setStatus("This station only plays in the Android app");
    return;
  }
  state.wantPlay = true;
  state.fade = 1;
  applyVolume();
  setStatus(state.retries ? "Reconnecting…" : "Connecting…");
  renderNow();
  updateMediaSession();
  audio.src = station.stream;
  try {
    await audio.play();
  } catch (err) {
    if (err?.name === "AbortError" || station !== state.selected) return;
    if (err?.name === "NotAllowedError") {
      stop("Press play to listen");
      return;
    }
    retry();
  }
}

function stop(message = "Paused") {
  state.wantPlay = false;
  state.retries = 0;
  release();
  renderNow();
  setStatus(message);
  if ("mediaSession" in navigator) navigator.mediaSession.playbackState = "paused";
}

function retry() {
  if (!state.wantPlay) return;
  release();
  state.health[state.selected.name] = { ok: false, label: "Not responding" };
  renderStations();
  if (!navigator.onLine) {
    setStatus("You're offline. Will reconnect.");
    return;
  }
  const delay = RETRY_DELAYS_MS[Math.min(state.retries, RETRY_DELAYS_MS.length - 1)];
  state.retries += 1;
  setStatus(`No signal. Trying again in ${delay / 1000}s`);
  state.retryTimer = setTimeout(play, delay);
}

const toggle = () => (state.wantPlay ? stop() : play());

function step(direction) {
  // Stay in the list the listener is looking at, and skip what this browser can't play.
  const visible = visibleStations().filter((s) => !appOnly(s));
  const list = visible.length ? visible : state.stations.filter((s) => !appOnly(s));
  if (!list.length) return;
  const at = list.findIndex((s) => s.name === state.selected?.name);
  tune(list[at < 0 ? 0 : (at + direction + list.length) % list.length]);
}

audio.addEventListener("playing", () => {
  state.playing = true;
  state.retries = 0;
  delete state.health[state.selected.name];
  renderNow();
  renderStations();
  setStatus("Live");
  if ("mediaSession" in navigator) navigator.mediaSession.playbackState = "playing";
});
audio.addEventListener("waiting", () => { if (state.wantPlay) setStatus("Buffering…"); });
audio.addEventListener("ended", retry);
audio.addEventListener("error", () => {
  // play() rejects for a failed start; this covers a stream that drops mid-way.
  if (state.playing) retry();
});
audio.addEventListener("pause", () => {
  // The browser or a headset paused us, not our own controls.
  if (state.playing && state.wantPlay && !audio.ended && !audio.error) stop();
});

function updateMediaSession() {
  if (!("mediaSession" in navigator)) return;
  const s = state.selected;
  navigator.mediaSession.metadata = new MediaMetadata({
    title: s.name,
    artist: s.band === "Satellite" ? describe(s) : s.frequency,
    album: "Glz Radio",
    artwork: [{ src: new URL(s.logo, location.href).href }]
  });
}
if ("mediaSession" in navigator) {
  const actions = { play, pause: () => stop(), stop: () => stop(), previoustrack: () => step(-1), nexttrack: () => step(1) };
  for (const [name, handler] of Object.entries(actions)) navigator.mediaSession.setActionHandler(name, handler);
}

/* ---------- Favorites, presets, sharing ---------- */

function toggleFavorite(name) {
  if (!state.favorites.delete(name)) state.favorites.add(name);
  save("glz-favorites", [...state.favorites]);
  renderStations();
  renderNow();
}

function setPreset(slot, name) {
  // One station, one key.
  if (name) state.presets = state.presets.map((n) => (n === name ? null : n));
  state.presets[slot] = name;
  save("glz-presets", state.presets);
  renderPresets();
}

function pressPreset(slot) {
  const station = byName(state.presets[slot]);
  if (station) tune(station);
  else if (state.selected) {
    setPreset(slot, state.selected.name);
    toast(`${state.selected.name} saved to ${slot + 1}`);
  }
}

function editPreset(slot) {
  const held = state.presets[slot];
  const current = state.selected?.name;
  if (!held) return pressPreset(slot);
  $("#preset-title").textContent = `Preset ${slot + 1}`;
  $("#preset-copy").textContent = `Set to ${held}.`;
  $("#preset-choices").innerHTML = `
    ${current && current !== held ? `<button data-set="${slot}">Replace with ${escapeHtml(current)}</button>` : ""}
    <button data-clear="${slot}">Clear</button>`;
  $("#preset-dialog").showModal();
}

async function shareStation() {
  const s = state.selected;
  if (!s) return;
  const url = `${location.origin}/?station=${encodeURIComponent(s.slug)}`;
  try {
    if (navigator.share) await navigator.share({ title: `${s.name} on Glz Radio`, url });
    else {
      await navigator.clipboard.writeText(url);
      toast("Link copied");
    }
  } catch (err) {
    if (err?.name !== "AbortError") toast("Couldn't share the link");
  }
}

/* ---------- Sleep timer ---------- */

function renderSleep() {
  const left = Math.ceil((state.sleepEnd - Date.now()) / 60000);
  const on = state.sleepEnd > 0;
  $("#sleep").innerHTML = `${icons.moon}<span>${on ? `${left} min` : "Sleep"}</span>`;
  $("#sleep").setAttribute("aria-label", on ? `Sleep timer, ${left} minutes left` : "Sleep timer");
  $("#sleep").classList.toggle("on", on);
}

function setSleep(minutes) {
  clearInterval(state.sleepTick);
  state.fade = 1;
  state.sleepEnd = minutes ? Date.now() + minutes * 60000 : 0;
  applyVolume();
  renderSleep();
  if (!minutes) return;
  state.sleepTick = setInterval(() => {
    const left = state.sleepEnd - Date.now();
    if (left <= 0) {
      setSleep(0);
      stop("Stopped by sleep timer");
      return;
    }
    if (left < FADE_MS) {
      state.fade = left / FADE_MS;
      applyVolume();
    }
    renderSleep();
  }, 1000);
}

/* ---------- Settings ---------- */

function renderSettings() {
  $("#modes").innerHTML = MODES.map((m) =>
    `<button type="button" data-mode-choice="${m}" aria-pressed="${state.appearance.mode === m}">${m}</button>`).join("");
  $("#dials").innerHTML = Object.entries(DIALS).map(([name, color]) =>
    `<button type="button" data-dial-choice="${name}" aria-pressed="${state.appearance.dial === name}" style="--swatch:${color}"><i></i>${name}</button>`).join("");
  const when = state.updatedAt ? new Date(state.updatedAt).toLocaleString([], { dateStyle: "medium", timeStyle: "short" }) : "";
  $("#source").textContent = `${state.stations.length} stations. ${
    state.source === "GlzHub" ? `Synced with GlzHub ${when}.`
      : state.source === "Saved from GlzHub" ? `GlzHub not reached. Using the copy from ${when}.`
        : "GlzHub not reached. Using the bundled list."}`;
}

async function checkStreams() {
  const button = $("#check");
  button.disabled = true;
  button.textContent = "Checking…";
  const queue = [...state.stations];
  await Promise.all(Array.from({ length: 5 }, async () => {
    for (let s = queue.shift(); s; s = queue.shift()) state.health[s.name] = await probe(s);
  }));
  button.disabled = false;
  button.textContent = "Check streams";
  $("#health").hidden = false;
  $("#health").innerHTML = state.stations.map((s) => {
    const h = state.health[s.name];
    return `<li class="${h?.ok ? "ok" : "bad"}"><span>${escapeHtml(s.name)}</span><b>${escapeHtml(h?.label ?? "")}</b></li>`;
  }).join("");
  renderStations();
}

async function probe(station) {
  if (appOnly(station)) return { ok: false, label: "Android app only" };
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 6000);
  try {
    // Opaque response: this proves the server answers, not that audio decodes.
    await fetch(station.stream, { mode: "no-cors", cache: "no-store", signal: controller.signal });
    return { ok: true, label: "Responding" };
  } catch {
    return { ok: false, label: "Not responding" };
  } finally {
    clearTimeout(timer);
    controller.abort();
  }
}

/* ---------- Weather and clock ---------- */

const WEATHER = [[0, "Clear"], [2, "Partly cloudy"], [3, "Cloudy"], [48, "Fog"], [67, "Rain"], [77, "Snow"], [82, "Showers"], [86, "Snow"], [99, "Thunderstorms"]];

async function loadWeather(ask = false) {
  let spot = readJson("glz-weather-spot", null) ?? { lat: 18.47, lon: -66.11, place: "San Juan" };
  if (ask) {
    try {
      const { coords } = await new Promise((ok, no) =>
        navigator.geolocation.getCurrentPosition(ok, no, { timeout: 8000, maximumAge: 600000 }));
      // Two decimals is plenty for weather and avoids storing an exact position.
      spot = { lat: Number(coords.latitude.toFixed(2)), lon: Number(coords.longitude.toFixed(2)), place: "Here" };
      save("glz-weather-spot", spot);
      toast("Weather now uses your location");
    } catch {
      toast("Location isn't available");
      return;
    }
  }
  try {
    const query = new URLSearchParams({
      latitude: spot.lat, longitude: spot.lon, current: "temperature_2m,weather_code", temperature_unit: "fahrenheit", timezone: "auto"
    });
    const response = await fetch(`https://api.open-meteo.com/v1/forecast?${query}`);
    if (!response.ok) throw new Error("weather");
    const { current } = await response.json();
    const sky = WEATHER.find(([max]) => current.weather_code <= max)?.[1] ?? "";
    $("#weather").textContent = `${spot.place} ${Math.round(current.temperature_2m)}° ${sky}`;
  } catch {
    // Weather is a garnish: when it is unavailable, show nothing.
  }
}

function tickClock() {
  $("#clock").textContent = new Date().toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });
}

/* ---------- Catalog ---------- */

function applyCatalog({ stations, source, updatedAt }) {
  state.stations = [...stations].sort(byDial);
  state.source = source;
  state.updatedAt = updatedAt;
  renderFilters();
  renderSettings();

  const old = state.selected;
  if (old) {
    const match = byName(old.name) ?? state.stations.find((s) => s.stream === old.stream || s.slug === old.slug);
    const next = match ?? (state.wantPlay ? old : state.stations[0]);
    if (next) {
      dial.stops = [];
      cue(next);
      if (state.wantPlay && next.stream !== old.stream) play();
    }
    return;
  }
  if (!state.stations.length) {
    $("#now-name").textContent = "No stations";
    setStatus("Couldn't load the station list");
    renderStations();
    return;
  }
  const wanted = slugifyStation(new URLSearchParams(location.search).get("station"));
  const linked = wanted && state.stations.find((s) => s.slug === wanted);
  cue(linked || state.recent.map(byName).find(Boolean) || state.stations.find((s) => !appOnly(s)) || state.stations[0]);
  setStatus("Press play to listen");
}

async function sync(announce) {
  $("#sync").disabled = true;
  const result = await loadStationCatalog(announce ? undefined : applyCatalog);
  applyCatalog(result);
  $("#sync").disabled = false;
  if (announce) toast(result.source === "GlzHub" ? `Synced ${result.stations.length} stations` : "GlzHub not reached");
}

/* ---------- Events ---------- */

$("#play").addEventListener("click", toggle);
$("#bar-play").addEventListener("click", toggle);
$("#prev").addEventListener("click", () => step(-1));
$("#next").addEventListener("click", () => step(1));
$("#bar-prev").addEventListener("click", () => step(-1));
$("#bar-next").addEventListener("click", () => step(1));
$("#share").innerHTML = `${icons.share}<span>Share</span>`;
$("#share").addEventListener("click", shareStation);
$("#fav").addEventListener("click", () => state.selected && toggleFavorite(state.selected.name));
$("#bar-info").addEventListener("click", () => {
  scrollTo({ top: 0, behavior: matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" });
  $("#play").focus({ preventScroll: true });
});

$("#volume").addEventListener("input", (e) => {
  state.volume = Number(e.target.value) / 100;
  state.muted = false;
  applyVolume();
});
$("#mute").addEventListener("click", toggleMute);
function toggleMute() {
  state.muted = !state.muted && state.volume > 0;
  if (!state.muted && state.volume === 0) state.volume = 0.7;
  applyVolume();
}

$("#bands").addEventListener("click", (e) => {
  const band = e.target.closest("[data-band]")?.dataset.band;
  if (!band) return;
  showBand(band);
  $(`#bands [data-band="${band}"]`).focus();
});

$("#guide").addEventListener("click", (e) => {
  const favorite = e.target.closest("[data-favorite]");
  if (favorite) return toggleFavorite(favorite.dataset.favorite);
  const station = byName(e.target.closest("[data-station]")?.dataset.station);
  if (station) return tune(station);
  const filter = e.target.closest("[data-filter]")?.dataset.filter;
  if (filter) {
    state.filter = filter;
    renderFilters();
    renderStations();
    $(`#filters [data-filter="${filter}"]`).focus();
  }
});
$("#search").addEventListener("input", (e) => {
  state.query = e.target.value;
  renderStations();
});
$("#city").addEventListener("change", (e) => {
  state.city = e.target.value;
  renderStations();
});

// Presets: press to tune, hold or right-click to change.
let holdTimer = 0;
let held = false;
const slotOf = (e) => {
  const key = e.target.closest("[data-preset]");
  return key ? Number(key.dataset.preset) : -1;
};
$("#presets").addEventListener("pointerdown", (e) => {
  const slot = slotOf(e);
  held = false;
  if (slot < 0 || e.button) return;
  holdTimer = setTimeout(() => { held = true; editPreset(slot); }, 550);
});
for (const type of ["pointerup", "pointerleave", "pointercancel"]) {
  $("#presets").addEventListener(type, () => clearTimeout(holdTimer));
}
$("#presets").addEventListener("click", (e) => {
  const slot = slotOf(e);
  if (slot >= 0 && !held) pressPreset(slot);
  held = false;
});
$("#presets").addEventListener("contextmenu", (e) => {
  e.preventDefault();
  clearTimeout(holdTimer);
  if (!held && slotOf(e) >= 0) editPreset(slotOf(e));
});
$("#preset-choices").addEventListener("click", (e) => {
  const { set, clear } = e.target.dataset;
  if (set) setPreset(Number(set), state.selected.name);
  if (clear) setPreset(Number(clear), null);
});

$("#sleep").addEventListener("click", () => {
  $("#sleep-choices").innerHTML =
    [15, 30, 45, 60, 90].map((m) => `<button data-minutes="${m}">${m} min</button>`).join("") +
    (state.sleepEnd ? `<button data-minutes="0">Turn off</button>` : "");
  $("#sleep-dialog").showModal();
});
$("#sleep-choices").addEventListener("click", (e) => {
  if (e.target.dataset.minutes) setSleep(Number(e.target.dataset.minutes));
});

$("#open-settings").addEventListener("click", () => {
  renderSettings();
  $("#settings-dialog").showModal();
});
$("#settings-dialog").addEventListener("click", (e) => {
  const mode = e.target.closest("[data-mode-choice]")?.dataset.modeChoice;
  const color = e.target.closest("[data-dial-choice]")?.dataset.dialChoice;
  if (!mode && !color) return;
  if (mode) state.appearance.mode = mode;
  if (color) state.appearance.dial = color;
  applyAppearance(state.appearance);
  renderSettings();
  $(mode ? `[data-mode-choice="${mode}"]` : `[data-dial-choice="${color}"]`).focus();
});
$("#use-location").addEventListener("click", () => loadWeather(true));
$("#sync").addEventListener("click", () => sync(true));
$("#check").addEventListener("click", checkStreams);
document.querySelectorAll("dialog").forEach((d) =>
  d.addEventListener("click", (e) => { if (e.target === d) d.close(); }));

document.addEventListener("keydown", (e) => {
  if (e.ctrlKey || e.metaKey || e.altKey || document.querySelector("dialog[open]")) return;
  const el = document.activeElement;
  if (el === $("#search") && e.key === "Escape") {
    el.value = state.query = "";
    renderStations();
    el.blur();
    return;
  }
  if (el?.matches("input, select")) return;
  const keys = {
    "/": () => $("#search").focus(),
    ArrowLeft: () => step(-1),
    ArrowRight: () => step(1),
    m: toggleMute,
    M: toggleMute
  };
  // Focused buttons keep their own Space.
  if (!el?.matches("button, a")) keys[" "] = toggle;
  // Leave up/down alone unless the tuner is in view, so the guide still scrolls.
  if (!document.body.classList.contains("scrolled")) {
    const nudge = (by) => () => {
      state.muted = false;
      state.volume = Math.min(1, Math.max(0, Math.round((state.volume + by) * 20) / 20));
      applyVolume();
    };
    keys.ArrowUp = nudge(0.05);
    keys.ArrowDown = nudge(-0.05);
  }
  if (/^[1-6]$/.test(e.key)) keys[e.key] = () => pressPreset(Number(e.key) - 1);
  if (!keys[e.key]) return;
  e.preventDefault();
  keys[e.key]();
});

window.addEventListener("online", () => {
  if (state.wantPlay && !state.playing) play();
});
matchMedia("(prefers-color-scheme: dark)").addEventListener("change", syncThemeColor);

// The bar stands in for the tuner once its controls scroll away.
new IntersectionObserver(([entry]) => {
  const away = !entry.isIntersecting && entry.boundingClientRect.top < 0;
  document.body.classList.toggle("scrolled", away);
  $("#bar").inert = !away;
}).observe($("#play"));

applyAppearance(state.appearance);
applyVolume();
renderNow();
renderPresets();
renderFilters();
renderSleep();
tickClock();
setInterval(tickClock, 5000);
loadWeather();
sync(false);

if ("serviceWorker" in navigator && import.meta.env.PROD) {
  window.addEventListener("load", () => navigator.serviceWorker.register("/service-worker.js"));
}
