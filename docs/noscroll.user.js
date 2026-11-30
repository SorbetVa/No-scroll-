// ==UserScript==
// @name         NoScroll
// @description  Bloque les reels, Shorts et flux TikTok sur le web.
// @version      0.2.0
// @updateURL    https://raw.githubusercontent.com/SorbetVa/No-scroll-/main/docs/noscroll.user.js
// @downloadURL  https://raw.githubusercontent.com/SorbetVa/No-scroll-/main/docs/noscroll.user.js
// @license      GPL-3.0-or-later
// @match        *://*.instagram.com/*
// @match        *://*.tiktok.com/*
// @match        *://*.youtube.com/*
// @run-at       document-start
// @noframes
// @grant        none
// ==/UserScript==
(function () {
  // RÉGLAGES : "off" = rien, "scroll" = bloquer le scroll, "all" = bloquer aussi les vidéos reçues.
  const MODES = { instagram: "all", tiktok: "all", youtube: "all" };

  const scope = { browser: { storage: { local: { get: async () => MODES }, onChanged: { addListener() {} } } } };
  const sheet = new CSSStyleSheet();
  sheet.replaceSync("#noscroll-veil { position: fixed; inset: 0; z-index: 2147483647; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 24px; background: #000; color: #fff; font: 22px system-ui; touch-action: none; }\n#noscroll-veil button { padding: 14px 28px; border: 0; border-radius: 26px; background: #fff; color: #000; font: 600 17px system-ui; }\nhtml.noscroll-blocked, html.noscroll-blocked body { overflow: hidden !important; }\n/* Accès aux flux masqués */\nhtml:not([data-noscroll=\"off\"]) a[href^=\"/reels/\"],\nhtml:not([data-noscroll=\"off\"]) ytm-reel-shelf-renderer,\nhtml:not([data-noscroll=\"off\"]) ytm-shorts-lockup-view-model,\nhtml:not([data-noscroll=\"off\"]) ytd-reel-shelf-renderer,\nhtml:not([data-noscroll=\"off\"]) ytd-rich-shelf-renderer[is-shorts],\nhtml:not([data-noscroll=\"off\"]) .pivot-shorts,\nhtml[data-noscroll=\"all\"] a[href^=\"/shorts/\"] { display: none !important; }");
  document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];

  (function (globalThis) {
// Règles pures, testées par ios/tests/rules.test.js.
(function (root) {
  function site(host) {
    return ["instagram", "tiktok", "youtube"].find((s) => host === s + ".com" || host.endsWith("." + s + ".com"));
  }

  // Type de page : "feed" (défilement sans fin), "video:<id>" (une vidéo courte précise) ou "other".
  function kind(s, path) {
    let m;
    if (s === "instagram") {
      if ((m = path.match(/^\/(?:[\w.]+\/)?reel\/([^/]+)/))) return "video:" + m[1];
      if (/^\/reels(\/|$)/.test(path)) return "feed";
    } else if (s === "youtube") {
      if ((m = path.match(/^\/shorts\/([^/]+)/))) return "video:" + m[1];
      if (/^\/shorts\/?$/.test(path)) return "feed";
    } else if (s === "tiktok") {
      if ((m = path.match(/^\/@[^/]+\/video\/(\d+)/))) return "video:" + m[1];
      if (/^\/(?:[a-z]{2}(?:-[A-Za-z]{2,4})?\/?)?$/.test(path)) return "feed";
      if (/^\/(?:[a-z]{2}(?:-[A-Za-z]{2,4})?\/)?(foryou|following|friends|explore|live)(\/|$)/.test(path)) return "feed";
    }
    return "other";
  }

  function isConversation(s, path) {
    return (s === "instagram" && path.startsWith("/direct/")) || (s === "tiktok" && path.startsWith("/messages"));
  }

  // Suit la navigation d'un onglet. Une vidéo reçue = ouverte depuis les messages ou par un lien direct.
  function createTracker(s) {
    let previous = null;
    let received = null;
    return function blocked(path, mode) {
      if (path !== previous) {
        const k = kind(s, path);
        const cameFromMessage = previous === null || isConversation(s, previous);
        if (k.startsWith("video:") && cameFromMessage) received = k;
        else if (k !== received) received = null;
        previous = path;
      }
      if (mode === "off") return false;
      const k = kind(s, path);
      if (k === "other") return false;
      return !(mode === "scroll" && k === received);
    };
  }

  root.NoScrollRules = { site, kind, createTracker };
})(globalThis);
globalThis.NoScrollTexts = {
  "en": [
    "Scrolling blocked",
    "Leave"
  ],
  "fr": [
    "Scroll bloqué",
    "Quitter"
  ],
  "es": [
    "Scroll bloqueado",
    "Salir"
  ],
  "de": [
    "Scrollen blockiert",
    "Verlassen"
  ],
  "it": [
    "Scroll bloccato",
    "Esci"
  ],
  "pt": [
    "Scroll bloqueado",
    "Sair"
  ],
  "ar": [
    "التمرير محظور",
    "خروج"
  ],
  "ja": [
    "スクロールをブロックしました",
    "閉じる"
  ]
};
  })(scope);
  const { NoScrollRules, NoScrollTexts } = scope;
  (function (globalThis) {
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
  })(scope);
})();
