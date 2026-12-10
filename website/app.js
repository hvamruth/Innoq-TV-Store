"use strict";

const state = {
  apps: [],
  category: "All",
  query: "",
  sort: "featured"
};

const elements = {
  categories: document.querySelector("#categories"),
  catalogStatus: document.querySelector("#catalog-status"),
  count: document.querySelector("#app-count"),
  detailDialog: document.querySelector("#app-details"),
  detailIcon: document.querySelector("#detail-icon"),
  detailTitle: document.querySelector("#detail-title"),
  detailMeta: document.querySelector("#detail-meta"),
  detailDescription: document.querySelector("#detail-description"),
  detailActions: document.querySelector("#detail-actions"),
  empty: document.querySelector("#empty-state"),
  grid: document.querySelector("#app-grid"),
  search: document.querySelector("#search"),
  sort: document.querySelector("#sort")
};

function resolveStoreUrl(value, baseUrl) {
  try {
    const url = new URL(value, baseUrl);
    const localHttp = url.protocol === "http:" &&
      url.origin === baseUrl.origin &&
      ["localhost", "127.0.0.1", "::1"].includes(url.hostname);
    if ((!localHttp && url.protocol !== "https:") || url.username || url.password) return "";
    return url.toString();
  } catch {
    return "";
  }
}

function normalizeApp(app, catalogUrl) {
  if (!app || typeof app !== "object") return null;
  if (app.innoqHosted !== true || app.tvSupported !== true) return null;

  const minApi = Number.isInteger(app.minApi) ? app.minApi : 21;
  const maxApi = Number.isInteger(app.maxApi) ? app.maxApi : Number.MAX_SAFE_INTEGER;
  if (minApi < 1 || maxApi < 21 || minApi > maxApi) return null;

  const fields = ["id", "name"];
  if (fields.some((key) => typeof app[key] !== "string" || app[key].trim() === "")) return null;

  const rawApkUrl = typeof app.apkUrl === "string" ? app.apkUrl.trim() : "";
  const apkUrl = rawApkUrl ? resolveStoreUrl(rawApkUrl, catalogUrl) : "";
  const sha256 = typeof app.sha256 === "string" ? app.sha256.trim() : "";
  const packageName = typeof app.packageName === "string" ? app.packageName.trim() : "";
  const versionCode = Number.isSafeInteger(app.versionCode) ? app.versionCode : null;
  if (!rawApkUrl ||
      !packageName.match(/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/) ||
      !apkUrl ||
      !/^[a-fA-F0-9]{64}$/.test(sha256) ||
      versionCode === null ||
      versionCode < 1) return null;

  const iconUrl = typeof app.iconUrl === "string" && app.iconUrl.trim()
    ? resolveStoreUrl(app.iconUrl.trim(), catalogUrl)
    : "";
  if (app.iconUrl && !iconUrl) return null;

  return {
    id: app.id,
    name: app.name,
    packageName,
    version: typeof app.version === "string" ? app.version : "",
    versionCode,
    apkUrl,
    sha256: sha256.toLowerCase(),
    developer: typeof app.developer === "string" ? app.developer : "Unknown developer",
    category: typeof app.category === "string" && app.category.trim() ? app.category : "Other",
    description: typeof app.description === "string" && app.description.trim()
      ? app.description
      : "Discover this app for your Android TV.",
    iconUrl
  };
}

function renderCategories() {
  elements.categories.replaceChildren();
  const categories = [
    "All",
    ...[...new Set(state.apps.map((app) => app.category))]
      .sort((a, b) => a.localeCompare(b))
  ];

  for (const category of categories) {
    const button = document.createElement("button");
    button.className = "category-button";
    button.type = "button";
    button.textContent = category;
    button.setAttribute("aria-pressed", String(state.category === category));
    button.addEventListener("click", () => {
      state.category = category;
      renderCategories();
      renderApps();
    });
    elements.categories.append(button);
  }
}

function makeAppIcon(app) {
  const icon = document.createElement("span");
  icon.className = "app-icon";
  icon.setAttribute("aria-hidden", "true");

  if (app.iconUrl) {
    const image = document.createElement("img");
    image.src = app.iconUrl;
    image.alt = "";
    image.loading = "lazy";
    image.addEventListener("error", () => {
      icon.textContent = app.name.slice(0, 1).toUpperCase();
    }, { once: true });
    icon.append(image);
  } else {
    icon.textContent = app.name.slice(0, 1).toUpperCase();
  }
  return icon;
}

function makeDownloadLink(app) {
  const downloadUrl = new URL(app.apkUrl);
  downloadUrl.searchParams.set("versionCode", app.versionCode);
  const link = document.createElement("a");
  link.className = "download-button";
  link.textContent = "Download APK";
  link.href = downloadUrl.toString();
  link.target = "_blank";
  link.rel = "noopener noreferrer";
  link.setAttribute("aria-label", `Download ${app.name} APK from Innoq`);
  link.title = `SHA-256: ${app.sha256}`;
  link.addEventListener("click", (event) => event.stopPropagation());
  return link;
}

function makeAppCard(app) {
  const card = document.createElement("article");
  card.className = "app-card app-card-hosted";
  card.tabIndex = 0;
  card.setAttribute("aria-label", `${app.name}, ${app.category}`);
  card.addEventListener("click", () => showAppDetails(app));
  card.addEventListener("keydown", (event) => {
    if (event.target === card && (event.key === "Enter" || event.key === " ")) {
      event.preventDefault();
      showAppDetails(app);
    }
  });

  const top = document.createElement("div");
  top.className = "app-card-top";
  top.append(makeAppIcon(app));

  const heading = document.createElement("div");
  heading.className = "app-heading";
  const title = document.createElement("h3");
  title.textContent = app.name;
  const category = document.createElement("span");
  category.className = "app-category";
  category.textContent = `${app.category} · ${app.developer}`;
  heading.append(title, category);
  top.append(heading);

  const description = document.createElement("p");
  description.className = "app-description";
  description.textContent = app.description;

  const footer = document.createElement("div");
  footer.className = "app-card-footer";
  const version = document.createElement("span");
  version.className = "app-version";
  version.textContent = `Innoq APK · v${app.version || "unknown"}`;
  footer.append(version, makeDownloadLink(app));

  card.append(top, description, footer);
  return card;
}

function renderApps() {
  const query = state.query.toLocaleLowerCase();
  const visibleApps = state.apps.filter((app) => {
    const matchesCategory = state.category === "All" || app.category === state.category;
    const searchable = `${app.name} ${app.developer} ${app.category} ${app.description}`.toLocaleLowerCase();
    return matchesCategory && searchable.includes(query);
  });

  if (state.sort === "name") visibleApps.sort((a, b) => a.name.localeCompare(b.name));
  if (state.sort === "category") {
    visibleApps.sort((a, b) => a.category.localeCompare(b.category) || a.name.localeCompare(b.name));
  }
  elements.grid.replaceChildren(...visibleApps.map(makeAppCard));
  elements.grid.setAttribute("aria-busy", "false");
  elements.count.textContent = `${visibleApps.length} APK apps`;

  if (state.apps.length === 0) {
    elements.empty.textContent = "There are no APKs in the Innoq collection yet.";
    elements.empty.hidden = false;
  } else if (visibleApps.length === 0) {
    elements.empty.textContent = "No apps match your search. Try another name or category.";
    elements.empty.hidden = false;
  } else {
    elements.empty.hidden = true;
  }
}

function showAppDetails(app) {
  elements.detailTitle.textContent = app.name;
  elements.detailMeta.textContent = `${app.developer} · ${app.category}${app.version ? ` · Version ${app.version}` : ""}`;
  elements.detailDescription.textContent = app.description;
  elements.detailIcon.replaceChildren(makeAppIcon(app));
  elements.detailActions.replaceChildren();

  const download = makeDownloadLink(app);
  download.classList.add("detail-primary");
  elements.detailActions.append(download);
  if (typeof elements.detailDialog.showModal === "function") {
    elements.detailDialog.showModal();
  }
}

elements.detailDialog.addEventListener("click", (event) => {
  if (event.target === elements.detailDialog) elements.detailDialog.close();
});

async function loadCatalog() {
  elements.grid.setAttribute("aria-busy", "true");
  try {
    const url = new URL("./catalog.json", window.location.href);
    const localHttp = url.protocol === "http:" &&
      ["localhost", "127.0.0.1", "::1"].includes(url.hostname);
    if (url.protocol !== "https:" && !localHttp) {
      throw new Error("The Innoq catalog must use HTTPS.");
    }
    if (url.username || url.password) {
      throw new Error("Catalog URLs must not contain credentials.");
    }

    elements.catalogStatus.textContent = "Loading the Innoq APK catalog…";
    const response = await fetch(url.toString(), {
      headers: { Accept: "application/json" },
      cache: "no-cache",
      credentials: url.origin === window.location.origin ? "same-origin" : "omit",
      redirect: "error"
    });
    if (!response.ok) throw new Error(`Catalog server returned HTTP ${response.status}.`);
    const catalog = await response.json();
    if (!catalog || !Array.isArray(catalog.apps)) {
      throw new Error("The catalog must contain an apps array.");
    }

    const normalizedApps = catalog.apps.map((app) => normalizeApp(app, url));
    const rejectedCount = normalizedApps.filter((app) => app === null).length;
    state.apps = normalizedApps.filter((app) => app !== null);
    state.category = "All";
    state.sort = "featured";
    elements.sort.value = "featured";
    renderCategories();
    renderApps();
    const skippedMessage = rejectedCount > 0
      ? ` ${rejectedCount} invalid or unsupported entries were skipped.`
      : "";
    elements.catalogStatus.textContent =
      `Loaded ${state.apps.length} apps from the Innoq APK directory.${skippedMessage}`;
  } catch (error) {
    elements.grid.setAttribute("aria-busy", "false");
    elements.catalogStatus.textContent = `Could not load the catalog: ${error.message}`;
    if (state.apps.length === 0) {
      elements.count.textContent = "Catalog unavailable";
      elements.empty.textContent = "The app collection could not be loaded. Check your connection and try again.";
      elements.empty.hidden = false;
    }
  }
}

elements.search.addEventListener("input", (event) => {
  state.query = event.target.value.trim();
  renderApps();
});

elements.sort.addEventListener("change", (event) => {
  state.sort = event.target.value;
  renderApps();
});

loadCatalog();
