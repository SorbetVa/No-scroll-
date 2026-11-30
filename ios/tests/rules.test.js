const test = require("node:test");
const assert = require("node:assert");
require("../Extension/web/rules.js");
const { site, kind, createTracker } = globalThis.NoScrollRules;

test("sites", () => {
  assert.equal(site("m.youtube.com"), "youtube");
  assert.equal(site("notinstagram.com"), undefined);
});
test("types de page", () => {
  for (const [s, p, k] of [
    ["instagram", "/reels/", "feed"], ["instagram", "/reels/AbC/", "feed"], ["instagram", "/reel/AbC/", "video:AbC"],
    ["instagram", "/jules/reel/AbC/", "video:AbC"], ["instagram", "/", "other"], ["instagram", "/direct/inbox/", "other"],
    ["youtube", "/shorts/xyz", "video:xyz"], ["youtube", "/watch", "other"],
    ["tiktok", "/", "feed"], ["tiktok", "/fr/", "feed"], ["tiktok", "/foryou", "feed"], ["tiktok", "/@a/video/12", "video:12"],
    ["tiktok", "/@a", "other"], ["tiktok", "/messages", "other"],
  ]) assert.equal(kind(s, p), k, s + p);
});
test("vidéo reçue : visible, mais pas la suivante", () => {
  const b = createTracker("instagram");
  assert.equal(b("/direct/t/1/", "scroll"), false);
  assert.equal(b("/reel/A/", "scroll"), false);
  assert.equal(b("/reel/A/", "scroll"), false);
  assert.equal(b("/reel/B/", "scroll"), true);
});
test("vidéo reçue bloquée en mode all", () => {
  const b = createTracker("instagram");
  b("/direct/t/1/", "all");
  assert.equal(b("/reel/A/", "all"), true);
});
test("lien direct permis, flux et off", () => {
  assert.equal(createTracker("youtube")("/shorts/a", "scroll"), false);
  const b = createTracker("youtube");
  b("/", "scroll");
  assert.equal(b("/shorts/a", "scroll"), true);
  assert.equal(b("/shorts/a", "off"), false);
  assert.equal(createTracker("tiktok")("/", "scroll"), true);
});
