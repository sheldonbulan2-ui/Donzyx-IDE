(() => {
  const toastEl = document.getElementById("toast");
  let toastTimer = null;

  function showToast(msg) {
    if (!toastEl) return;
    toastEl.textContent = msg;
    toastEl.classList.add("show");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toastEl.classList.remove("show"), 2200);
  }

  // Runtime theme switching (Dark / OLED / Light)
  const savedTheme = localStorage.getItem("donzyx-theme") || "dark";
  applyTheme(savedTheme);

  function applyTheme(mode) {
    document.documentElement.setAttribute("data-theme", mode);
    localStorage.setItem("donzyx-theme", mode);
    document.querySelectorAll("[data-theme-btn]").forEach((btn) => {
      btn.classList.toggle("active", btn.getAttribute("data-theme-btn") === mode);
    });
  }

  document.querySelectorAll("[data-theme-btn]").forEach((btn) => {
    btn.addEventListener("click", () => applyTheme(btn.getAttribute("data-theme-btn")));
  });

  // Copy buttons
  document.querySelectorAll("[data-copy]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const target = document.querySelector(btn.getAttribute("data-copy"));
      if (!target) return;
      try {
        await navigator.clipboard.writeText(target.textContent.trim());
        showToast("Copied to clipboard");
      } catch {
        showToast("Select and copy manually");
      }
    });
  });

  // Live manifest viewer
  const viewer = document.getElementById("manifest-viewer");
  const pathLabel = document.getElementById("manifest-path");
  const rawLink = document.getElementById("manifest-raw");

  async function loadManifest(name) {
    const url = `manifests/${name}`;
    if (pathLabel) pathLabel.textContent = url;
    if (rawLink) rawLink.href = url;
    if (viewer) viewer.textContent = `Loading ${url}...`;
    try {
      const res = await fetch(url);
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const json = await res.json();
      if (viewer) viewer.textContent = JSON.stringify(json, null, 2);
    } catch (err) {
      if (viewer) viewer.textContent = `Could not load ${url}: ${err.message}`;
    }
  }

  document.querySelectorAll(".tab-btn[data-manifest]").forEach((btn) => {
    btn.addEventListener("click", () => {
      document.querySelectorAll(".tab-btn[data-manifest]").forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      loadManifest(btn.getAttribute("data-manifest"));
    });
  });

  loadManifest("updates_manifest.json");
})();
