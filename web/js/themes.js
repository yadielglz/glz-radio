// The tuner face is one flat colour. Everything else is neutral.
export const DIALS = {
  Teal: "#14b5b1",
  Amber: "#f5a524",
  Cyan: "#4cc3f0",
  Lime: "#a5d23c",
  Coral: "#ff8a7a"
};

export const MODES = ["Auto", "Light", "Dark"];

// Settings saved by releases before the tuner redesign.
export function migrateAppearance() {
  const oldTheme = localStorage.getItem("glz-theme");
  const oldAccent = localStorage.getItem("glz-accent");
  if (oldTheme && !localStorage.getItem("glz-mode")) {
    localStorage.setItem("glz-mode", oldTheme === "Signal Light" ? "light" : "dark");
  }
  if (oldAccent in DIALS && !localStorage.getItem("glz-dial")) localStorage.setItem("glz-dial", oldAccent);
  localStorage.removeItem("glz-theme");
  localStorage.removeItem("glz-accent");
}

export function readAppearance() {
  const mode = localStorage.getItem("glz-mode");
  const dial = localStorage.getItem("glz-dial");
  return {
    mode: mode === "light" ? "Light" : mode === "dark" ? "Dark" : "Auto",
    dial: dial in DIALS ? dial : "Teal"
  };
}

export function applyAppearance({ mode, dial }) {
  const root = document.documentElement;
  if (mode === "Auto") delete root.dataset.mode;
  else root.dataset.mode = mode.toLowerCase();
  root.dataset.dial = dial;
  localStorage.setItem("glz-mode", mode.toLowerCase());
  localStorage.setItem("glz-dial", dial);
  syncThemeColor();
}

export function syncThemeColor() {
  const color = getComputedStyle(document.querySelector("#face")).backgroundColor;
  document.querySelector('meta[name="theme-color"]').content = color;
}
