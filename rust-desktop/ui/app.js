"use strict";

const T = window.__TAURI__;
const invoke = T.core.invoke;
const listen = T.event.listen;

const $ = (id) => document.getElementById(id);
const els = {
  query: $("query"), searchForm: $("searchForm"), searchBtn: $("searchBtn"), clearBtn: $("clearBtn"),
  quality: $("quality"), folderBtn: $("folderBtn"), folderLabel: $("folderLabel"), openFolder: $("openFolder"),
  results: $("results"), emptyResults: $("emptyResults"), resultsTitle: $("resultsTitle"), resultsCount: $("resultsCount"),
  selectAll: $("selectAll"), selectAllWrap: $("selectAllWrap"), dlSelected: $("dlSelected"),
  subfolder: $("subfolder"), subfolderWrap: $("subfolderWrap"), error: $("error"),
  downloads: $("downloads"), emptyDownloads: $("emptyDownloads"), dlCount: $("dlCount"),
  clearFinished: $("clearFinished"), status: $("status"), prep: $("prep"), prepText: $("prepText"),
  engine: $("engine"),
};

let settings = { folder: "", quality: "320", subfolder: true };
let current = null;               // last SearchResult
const resultCards = new Map();    // track id -> { el, track }
const jobs = new Map();           // job id -> { el, trackId, state, path }
const trackJob = new Map();       // track id -> latest job id

// ------------------------------------------------------------------ helpers
const fmtDur = (s) => {
  if (!s) return "";
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
  const pad = (n) => String(n).padStart(2, "0");
  return h ? `${h}:${pad(m)}:${pad(sec)}` : `${m}:${pad(sec)}`;
};
const fileName = (t) => (t.source === "spotify" && t.artist ? `${t.artist} - ${t.title}` : t.title);
const setStatus = (msg) => (els.status.textContent = msg);
const isFinished = (s) => ["done", "existed", "failed", "cancelled"].includes(s);

async function saveSettings() {
  await invoke("set_settings", { settings });
}

function showFolder() {
  const f = settings.folder;
  els.folderLabel.textContent = f.length > 42 ? "…" + f.slice(-40) : f;
  els.folderBtn.title = `Saving to: ${settings.folder}\nClick to change`;
}

// ------------------------------------------------------------------ search
async function doSearch() {
  const q = els.query.value.trim();
  if (!q || els.searchBtn.disabled) return;
  els.searchBtn.disabled = true;
  els.searchBtn.textContent = "Searching…";
  els.error.classList.add("hidden");
  setStatus(`Looking up “${q}”…`);
  try {
    const result = await invoke("search", { query: q });
    renderResults(result);
    setStatus(`Found ${result.tracks.length} songs`);
  } catch (e) {
    els.error.textContent = "⚠ " + e;
    els.error.classList.remove("hidden");
    setStatus("Search failed");
  } finally {
    els.searchBtn.disabled = false;
    els.searchBtn.textContent = "Search";
  }
}

function renderResults(result) {
  current = result;
  resultCards.clear();
  els.results.querySelectorAll(".card").forEach((c) => c.remove());
  els.emptyResults.classList.toggle("hidden", result.tracks.length > 0);
  if (!result.tracks.length) {
    els.emptyResults.querySelector("h3").textContent = "No results";
    els.emptyResults.querySelector("p").textContent = "Try different words or another link.";
  }
  els.resultsTitle.textContent = result.title;
  els.resultsTitle.title = result.title;
  els.resultsCount.textContent = `${result.tracks.length} songs`;
  els.selectAll.checked = false;
  els.selectAllWrap.classList.toggle("hidden", result.tracks.length < 2);
  els.subfolderWrap.classList.toggle("hidden", !result.collection);

  const tpl = $("resultTpl");
  const frag = document.createDocumentFragment();
  for (const t of result.tracks) {
    const el = tpl.content.firstElementChild.cloneNode(true);
    const thumb = el.querySelector(".thumb");
    if (t.source === "spotify") thumb.classList.add("sp", "square");
    const img = el.querySelector("img");
    if (t.thumbnail) { img.src = t.thumbnail; img.onerror = () => img.removeAttribute("src"); }
    el.querySelector(".t-title").textContent = t.title;
    el.querySelector(".t-title").title = t.title;
    const badge = el.querySelector(".badge");
    badge.textContent = t.source === "spotify" ? "SPOTIFY" : "YOUTUBE";
    badge.classList.add(t.source === "spotify" ? "sp" : "yt");
    el.querySelector(".meta").textContent = [t.artist, fmtDur(t.duration)].filter(Boolean).join("  •  ");
    const cb = el.querySelector("input");
    cb.addEventListener("change", () => { el.classList.toggle("selected", cb.checked); updateSelected(); });
    el.addEventListener("click", (ev) => {
      if (ev.target.closest("button, label")) return;
      cb.checked = !cb.checked; cb.dispatchEvent(new Event("change"));
    });
    el.querySelector(".row-dl").addEventListener("click", () => startDownload([t]));
    resultCards.set(t.id, { el, track: t });
    // reflect an earlier download of the same track (e.g. re-rendered list)
    frag.appendChild(el);
  }
  els.results.appendChild(frag);
  els.results.scrollTop = 0;
  updateSelected();
}

function updateSelected() {
  const n = [...resultCards.values()].filter((c) => c.el.querySelector("input").checked).length;
  els.dlSelected.disabled = n === 0;
  els.dlSelected.textContent = n ? `Download selected (${n})` : "Download selected";
}

function setRowState(trackId, text, enabled, saved = false) {
  const c = resultCards.get(trackId);
  if (!c) return;
  const b = c.el.querySelector(".row-dl");
  b.textContent = text;
  b.disabled = !enabled;
  b.classList.toggle("saved", saved);
}

// ------------------------------------------------------------------ downloads
async function startDownload(tracks) {
  if (!tracks.length) return;
  tracks.forEach((t) => setRowState(t.id, "Queued", false));
  try {
    await invoke("download", { tracks, collection: current?.collection ?? null });
  } catch (e) {
    setStatus("⚠ " + e);
  }
}

function onDlEvent(ev) {
  let job = jobs.get(ev.id);
  if (!job && ev.track) {
    const el = $("dlTpl").content.firstElementChild.cloneNode(true);
    const t = ev.track;
    const thumb = el.querySelector(".thumb");
    if (t.source === "spotify") thumb.classList.add("sp");
    const img = el.querySelector("img");
    if (t.thumbnail) { img.src = t.thumbnail; img.onerror = () => img.removeAttribute("src"); }
    el.querySelector(".t-title").textContent = fileName(t);
    el.querySelector(".t-title").title = fileName(t);
    job = { el, track: t, trackId: t.id, state: "queued", path: null };
    el.querySelector(".action").addEventListener("click", (e) => { e.stopPropagation(); onAction(ev.id); });
    el.addEventListener("click", () => { if (job.path) invoke("reveal", { path: job.path }); });
    jobs.set(ev.id, job);
    trackJob.set(t.id, ev.id);
    els.downloads.prepend(el);
    els.emptyDownloads.classList.add("hidden");
  }
  if (!job) return;
  job.state = ev.state;
  if (ev.path) job.path = ev.path;

  const bar = job.el.querySelector(".bar");
  const fill = bar.querySelector("i");
  const status = job.el.querySelector(".t-status");
  const action = job.el.querySelector(".action");
  bar.className = "bar";
  status.className = "t-status";
  status.textContent = ev.status;
  status.title = ev.status;

  switch (ev.state) {
    case "queued":
      bar.classList.add("indeterminate", "queued");
      setRowState(job.trackId, "Queued", false);
      break;
    case "running":
      if (ev.progress >= 0) { fill.style.width = `${ev.progress}%`; setRowState(job.trackId, `${Math.round(ev.progress)}%`, false); }
      else { bar.classList.add("indeterminate"); fill.style.width = ""; setRowState(job.trackId, "Working…", false); }
      break;
    case "done":
    case "existed":
      fill.style.width = "100%";
      status.classList.add("ok");
      action.textContent = "📂"; action.title = "Show in folder";
      job.el.classList.add("ok");
      setRowState(job.trackId, "✓ Saved", false, true);
      setStatus(`Saved ${fileName(job.track)}.mp3`);
      break;
    case "failed":
      bar.classList.add("failed");
      status.classList.add("bad");
      action.textContent = "↻"; action.title = "Retry";
      setRowState(job.trackId, "↻ Retry", true);
      break;
    case "cancelled":
      bar.classList.add("cancelled");
      action.textContent = "↻"; action.title = "Retry";
      setRowState(job.trackId, "↓ MP3", true);
      break;
  }
  updateDlCount();
}

function onAction(id) {
  const job = jobs.get(id);
  if (!job) return;
  if (job.state === "done" || job.state === "existed") {
    invoke("reveal", { path: job.path });
  } else if (job.state === "failed" || job.state === "cancelled") {
    job.el.remove();
    jobs.delete(id);
    startDownload([job.track]);
  } else {
    invoke("cancel", { id });
    job.el.querySelector(".t-status").textContent = "Cancelling…";
  }
}

function updateDlCount() {
  const all = [...jobs.values()];
  const active = all.filter((j) => !isFinished(j.state)).length;
  const done = all.filter((j) => j.state === "done" || j.state === "existed").length;
  els.dlCount.textContent = [active && `${active} active`, done && `${done} done`].filter(Boolean).join(" · ");
}

// ------------------------------------------------------------------ wiring
els.searchForm.addEventListener("submit", (e) => { e.preventDefault(); doSearch(); });
els.query.addEventListener("input", () => els.clearBtn.classList.toggle("hidden", !els.query.value));
els.clearBtn.addEventListener("click", () => { els.query.value = ""; els.clearBtn.classList.add("hidden"); els.query.focus(); });

els.selectAll.addEventListener("change", () => {
  for (const c of resultCards.values()) {
    const cb = c.el.querySelector("input");
    cb.checked = els.selectAll.checked;
    c.el.classList.toggle("selected", cb.checked);
  }
  updateSelected();
});

els.dlSelected.addEventListener("click", () => {
  const picked = [];
  for (const c of resultCards.values()) {
    const cb = c.el.querySelector("input");
    if (cb.checked && !c.el.querySelector(".row-dl").disabled) picked.push(c.track);
    cb.checked = false;
    c.el.classList.remove("selected");
  }
  els.selectAll.checked = false;
  updateSelected();
  startDownload(picked);
});

els.clearFinished.addEventListener("click", () => {
  for (const [id, j] of jobs) if (isFinished(j.state)) { j.el.remove(); jobs.delete(id); }
  els.emptyDownloads.classList.toggle("hidden", jobs.size > 0);
  updateDlCount();
});

els.quality.addEventListener("change", () => { settings.quality = els.quality.value; saveSettings(); });
els.subfolder.addEventListener("change", () => { settings.subfolder = els.subfolder.checked; saveSettings(); });
els.folderBtn.addEventListener("click", async () => {
  const f = await invoke("pick_folder", { current: settings.folder });
  if (f) { settings.folder = f; showFolder(); saveSettings(); }
});
els.openFolder.addEventListener("click", () => invoke("open_folder", { path: settings.folder }));

document.addEventListener("keydown", (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "l") { e.preventDefault(); els.query.focus(); els.query.select(); }
});

// ------------------------------------------------------------------ start
(async function init() {
  await listen("dl", (e) => onDlEvent(e.payload));
  await listen("engine-status", (e) => {
    const msg = e.payload;
    els.prep.classList.toggle("hidden", !msg);
    if (msg) els.prepText.textContent = `${msg} (first start can take a moment)`;
  });

  settings = await invoke("get_settings");
  els.quality.value = settings.quality;
  els.subfolder.checked = settings.subfolder;
  showFolder();
  els.query.focus();

  invoke("engine_info").then((v) => {
    els.prep.classList.add("hidden");
    els.engine.textContent = `always MP3 · engine ${v}`;
  });

  initUpdates();
})();

// ------------------------------------------------------------------ app updates
async function initUpdates() {
  const bar = $("updateBar"), text = $("updateText"), progress = $("updateProgress");
  const now = $("updateNow"), later = $("updateLater");
  const show = (msg, bad = false) => {
    text.textContent = msg;
    text.classList.toggle("bad", bad);
    bar.classList.remove("hidden");
  };

  await listen("update-progress", (e) => {
    progress.firstElementChild.style.width = `${e.payload}%`;
    text.textContent = `Downloading update… ${e.payload}%`;
  });
  later.addEventListener("click", () => bar.classList.add("hidden"));
  now.addEventListener("click", async () => {
    now.disabled = true; later.disabled = true;
    progress.classList.remove("hidden");
    show("Downloading update…");
    try {
      // On success the installer starts and this app closes.
      await invoke("install_update");
    } catch (err) {
      progress.classList.add("hidden");
      show(`Update failed: ${err}`, true);
      now.textContent = "Try again";
      now.disabled = false; later.disabled = false;
    }
  });

  try {
    const info = await invoke("check_update");
    if (info) show(`MusicDownloader ${info.version} is available. You have ${info.current}.`);
  } catch {
    // Offline or GitHub unreachable: stay quiet, the app works without updates.
  }
}
