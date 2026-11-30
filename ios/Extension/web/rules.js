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
