(function () {
  const api = globalThis.browser ?? globalThis.chrome;
  const site = NoScrollRules.site(location.hostname);
  if (!site) return;
  const blocked = NoScrollRules.createTracker(site);
  let mode = "all";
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

  api.storage.local.get(site).then((s) => { mode = s[site] ?? "all"; tick(); });
  api.storage.onChanged.addListener((c) => { if (c[site]) { mode = c[site].newValue ?? "all"; tick(); } });
  // Ces sites changent de page sans rechargement.
  setInterval(tick, 100);
  addEventListener("popstate", tick);
  // Un lien vers une vidéo bloquée ne s'ouvre pas : rien ne s'affiche, même un instant.
  addEventListener("click", (e) => {
    const a = e.target.closest?.("a[href]");
    if (!a || mode === "off") return;
    const url = new URL(a.href, location.href);
    if (NoScrollRules.site(url.hostname) !== site) return;
    const k = NoScrollRules.kind(site, url.pathname);
    if (k === "feed" || (mode === "all" && k !== "other")) {
      e.preventDefault();
      e.stopImmediatePropagation();
    }
  }, true);
})();
