const api = globalThis.browser ?? globalThis.chrome;

function toggle(text, className) {
  const label = document.createElement("label");
  label.className = className;
  const input = document.createElement("input");
  input.type = "checkbox";
  label.append(text, input);
  return { label, input };
}

for (const [site, name] of [["instagram", "Instagram"], ["tiktok", "TikTok"], ["youtube", "YouTube"]]) {
  const section = document.createElement("section");
  const block = toggle(name, "");
  const messages = toggle(api.i18n.getMessage("messages"), "sub");
  section.append(block.label, messages.label);
  document.getElementById("sites").append(section);

  api.storage.local.get(site).then((s) => {
    const mode = s[site] ?? "scroll";
    block.input.checked = mode !== "off";
    messages.input.checked = mode === "all";
    section.classList.toggle("on", block.input.checked);
  });
  section.onchange = () => {
    section.classList.toggle("on", block.input.checked);
    api.storage.local.set({ [site]: !block.input.checked ? "off" : messages.input.checked ? "all" : "scroll" });
  };
}
