(function () {
  const api = globalThis.browser ?? globalThis.chrome;
  const site = NoScrollRules.site(location.hostname);
  if (!site) return;
  const blocked = NoScrollRules.createTracker(site);
  let mode = "scroll";
  let veil = null;
  const [title, quit] = NoScrollTexts[(navigator.language || "en").slice(0, 2)] ?? NoScrollTexts.en;

  function setVeil(on) {
    if (on && !veil) {
      veil = document.createElement("div");
      veil.id = "noscroll-veil";
      const text = document.createElement("p");
      text.textContent = title;
      const leave = document.createElement("button");
      leave.textContent = quit;
      leave.onclick = () => (history.length > 1 ? history.back() : location.assign(site === "tiktok" ? "/messages" : "/"));
      veil.append(text, leave);
      document.documentElement.append(veil);
    } else if (!on && veil) {
      veil.remove();
      veil = null;
    }
    document.documentElement.classList.toggle("noscroll-blocked", on);
    if (on) document.querySelectorAll("video").forEach((v) => v.pause());
  }

  function tick() {
    document.documentElement.dataset.noscroll = mode;
    setVeil(blocked(location.pathname, mode));
  }

  api.storage.local.get(site).then((s) => { mode = s[site] ?? "scroll"; tick(); });
  api.storage.onChanged.addListener((c) => { if (c[site]) { mode = c[site].newValue; tick(); } });
  // Ces sites changent de page sans rechargement.
  setInterval(tick, 300);
})();
