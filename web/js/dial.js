import { parseNumericFreq } from "./catalog.js";

// Pixels per unit, and the drawn range, for each band's scale.
const SCALES = {
  FM: { from: 87, to: 109, px: 120, major: 1, minor: 0.2, lo: 88, hi: 108, label: (v) => v },
  AM: { from: 480, to: 1760, px: 1.35, major: 100, minor: 20, lo: 530, hi: 1710, label: (v) => v }
};
const ONLINE_STEP = 170;

/** A frequency tape that slides under a fixed needle. Drag, wheel or arrow to tune. */
export class TunerDial {
  constructor({ window: view, tape, onPreview, onTune }) {
    Object.assign(this, { view, tape, onPreview, onTune });
    this.band = "FM";
    this.stops = [];
    this.offset = 0;
    this.current = null;
    this.bindDrag();
    new ResizeObserver(() => this.place()).observe(view);
  }

  setBand(band, stations) {
    this.band = band;
    const scale = SCALES[band];
    this.stops = stations
      .map((station, i) => ({
        station,
        x: scale ? (parseNumericFreq(station.frequency) - scale.from) * scale.px : (i + 1) * ONLINE_STEP
      }))
      .sort((a, b) => a.x - b.x);
    this.width = scale ? (scale.to - scale.from) * scale.px : (stations.length + 1) * ONLINE_STEP;
    this.tape.replaceChildren();
    this.tape.style.width = `${this.width}px`;
    this.tape.classList.toggle("no-scale", !scale);

    if (scale) {
      this.tape.style.setProperty("--minor", `${scale.minor * scale.px}px`);
      this.tape.style.setProperty("--major", `${scale.major * scale.px}px`);
      this.tape.style.setProperty("--shift", `${(Math.ceil(scale.from / scale.major) * scale.major - scale.from) * scale.px}px`);
      for (let v = Math.ceil(scale.lo / scale.major) * scale.major; v <= scale.hi; v += scale.major) {
        this.add("mark", (v - scale.from) * scale.px, scale.label(v));
      }
    }
    for (const stop of this.stops) {
      stop.el = this.add("stop", stop.x, stop.station.name);
      stop.el.dataset.station = stop.station.name;
    }
    // Labels may only grow into the space their neighbours leave.
    this.stops.forEach((stop, i) => {
      const gap = Math.min(stop.x - (this.stops[i - 1]?.x ?? -Infinity), (this.stops[i + 1]?.x ?? Infinity) - stop.x);
      stop.el.style.maxWidth = `${Math.max(36, Math.min(160, gap - 8))}px`;
    });
    this.view.setAttribute("aria-valuemax", String(Math.max(0, this.stops.length - 1)));
    this.select(this.current, false);
  }

  add(className, x, text) {
    const el = document.createElement("span");
    el.className = className;
    el.style.left = `${x}px`;
    el.textContent = text;
    this.tape.append(el);
    return el;
  }

  select(station, animate = true) {
    this.current = station;
    const index = this.stops.findIndex((s) => s.station.name === station?.name);
    this.stops.forEach((s, i) => s.el.classList.toggle("on", i === index));
    this.view.setAttribute("aria-valuenow", String(Math.max(0, index)));
    this.view.setAttribute("aria-valuetext", station ? `${station.frequency}, ${station.name}` : "No station");
    if (index >= 0) this.offset = this.stops[index].x;
    else if (this.stops.length) this.offset = this.stops[0].x;
    this.place(animate);
  }

  place(animate = false) {
    this.tape.classList.toggle("glide", animate);
    this.tape.style.transform = `translate3d(${this.view.clientWidth / 2 - this.offset}px,0,0)`;
  }

  nearest() {
    return this.stops.reduce((best, s) =>
      !best || Math.abs(s.x - this.offset) < Math.abs(best.x - this.offset) ? s : best, null);
  }

  preview() {
    const scale = SCALES[this.band];
    const near = this.nearest();
    this.stops.forEach((s) => s.el.classList.toggle("on", s === near));
    this.onPreview({
      near: near?.station,
      value: scale ? (scale.from + this.offset / scale.px).toFixed(this.band === "FM" ? 1 : 0) : null
    });
  }

  bindDrag() {
    let startX = 0;
    let startOffset = 0;
    let moved = false;
    let pointer = null;

    this.view.addEventListener("pointerdown", (e) => {
      if (e.button || !this.stops.length) return;
      pointer = e.pointerId;
      startX = e.clientX;
      startOffset = this.offset;
      moved = false;
    });
    this.view.addEventListener("pointermove", (e) => {
      if (e.pointerId !== pointer) return;
      const dx = e.clientX - startX;
      if (!moved && Math.abs(dx) < 6) return;
      if (!moved) {
        moved = true;
        this.view.setPointerCapture(pointer);
        this.view.classList.add("dragging");
      }
      const first = this.stops[0].x - 60;
      const last = this.stops[this.stops.length - 1].x + 60;
      this.offset = Math.min(last, Math.max(first, startOffset - dx));
      this.place();
      this.preview();
    });
    const end = (e) => {
      if (e.pointerId !== pointer) return;
      pointer = null;
      this.view.classList.remove("dragging");
      if (moved) {
        const cancelled = e.type === "pointercancel";
        this.settle(cancelled ? this.current : this.nearest()?.station);
      } else if (e.type === "pointerup") {
        const hit = document.elementFromPoint(e.clientX, e.clientY)?.closest(".stop");
        const stop = this.stops.find((s) => s.el === hit) ?? this.closestTo(e.clientX);
        if (stop) this.settle(stop.station);
      }
    };
    this.view.addEventListener("pointerup", end);
    this.view.addEventListener("pointercancel", end);
  }

  /** The stop nearest a tap, if the tap was reasonably close to one. */
  closestTo(clientX) {
    const rect = this.view.getBoundingClientRect();
    const x = clientX - rect.left - rect.width / 2 + this.offset;
    const stop = this.stops.reduce((best, s) => (!best || Math.abs(s.x - x) < Math.abs(best.x - x) ? s : best), null);
    return stop && Math.abs(stop.x - x) < 40 ? stop : null;
  }

  settle(station) {
    if (station) this.onTune(station);
  }
}
