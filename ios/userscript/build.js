// Produit docs/noscroll.user.js à partir du code de l'extension Safari.
const fs = require("node:fs");
const path = require("node:path");
const web = (f) => fs.readFileSync(path.join(__dirname, "../Extension/web", f), "utf8").trim();
const out = `// ==UserScript==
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
  sheet.replaceSync(${JSON.stringify(web("content.css"))});
  document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];

  (function (globalThis) {
${web("rules.js")}
${web("texts.js")}
  })(scope);
  const { NoScrollRules, NoScrollTexts } = scope;
  (function (globalThis) {
${web("content.js")}
  })(scope);
})();
`;
fs.writeFileSync(path.join(__dirname, "../../docs/noscroll.user.js"), out);
