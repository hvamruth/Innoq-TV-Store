"use strict";

const state = {
  apps: [],
  category: "All",
  query: "",
  sort: "featured"
};

const elements = {
  categories: document.querySelector("#categories"),
  count: document.querySelector("#app-count"),
  empty: document.querySelector("#empty-state"),
  grid: document.querySelector("#app-grid"),
  search: document.querySelector("#search"),
  playSearch: document.querySelector("#play-store-search"),
  aptoideSearch: document.querySelector("#aptoide-search"),
  sort: document.querySelector("#sort")
};

function updateStoreSearchLinks() {
  const query = state.query || "Android TV apps";
  const playUrl = new URL("https://play.google.com/store/search");
  playUrl.search = new URLSearchParams({ q: query, c: "apps" }).toString();
  const aptoideUrl = new URL("https://en.aptoide.com/search");
  aptoideUrl.search = new URLSearchParams({ query }).toString();
  elements.playSearch.href = playUrl.toString();
  elements.aptoideSearch.href = aptoideUrl.toString();
}

function isHttpsUrl(value) {
  try {
    return new URL(value, window.location.href).protocol === "https:";
  } catch {
    return false;
  }
}

function normalizeApp(app) {
  if (!app || typeof app !== "object") return null;
  if (app.tvSupported !== true) return null;

  const minApi = Number.isInteger(app.minApi) ? app.minApi : 21;
  const maxApi = Number.isInteger(app.maxApi) ? app.maxApi : 29;
  if (minApi > 29 || maxApi < 21 || minApi > maxApi) return null;

  const fields = ["id", "name"];
  if (fields.some((key) => typeof app[key] !== "string" || app[key].trim() === "")) return null;

  const apkUrl = typeof app.apkUrl === "string" ? app.apkUrl.trim() : "";
  const sha256 = typeof app.sha256 === "string" ? app.sha256.trim() : "";
  const packageName = typeof app.packageName === "string" ? app.packageName.trim() : "";
  const hasHostedApk = apkUrl !== "" || sha256 !== "" || packageName !== "";
  if (hasHostedApk) {
    if (!packageName.match(/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/)) return null;
    if (!isHttpsUrl(apkUrl) || !/^[a-fA-F0-9]{64}$/.test(sha256)) return null;
  }

  const sourceStore = app.sourceStore;
  const storeUrl = typeof app.storeUrl === "string" ? app.storeUrl.trim() : "";
  let validStoreUrl = false;
  if (storeUrl && sourceStore) {
    try {
      const url = new URL(storeUrl);
      validStoreUrl = url.protocol === "https:" &&
        ((sourceStore === "google_play" &&
          url.hostname === "play.google.com" &&
          url.pathname === "/store/apps/details") ||
         (sourceStore === "aptoide" &&
          url.hostname === "en.aptoide.com" &&
          url.pathname === "/search"));
    } catch {
      return null;
    }
    if (!validStoreUrl) return null;
  }

  if (!hasHostedApk && !validStoreUrl) return null;

  if (app.iconUrl && !isHttpsUrl(app.iconUrl)) return null;

  return {
    id: app.id,
    name: app.name,
    packageName,
    version: typeof app.version === "string" ? app.version : "",
    apkUrl: hasHostedApk ? apkUrl : "",
    sha256: hasHostedApk ? sha256.toLowerCase() : "",
    sourceStore: validStoreUrl ? sourceStore : "",
    storeUrl: validStoreUrl ? storeUrl : "",
    developer: typeof app.developer === "string" ? app.developer : "Unknown developer",
    category: typeof app.category === "string" && app.category.trim() ? app.category : "Other",
    description: typeof app.description === "string" && app.description.trim()
      ? app.description
      : "Discover this app for your Android TV.",
    iconUrl: typeof app.iconUrl === "string" ? app.iconUrl : ""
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
  const link = document.createElement("a");
  link.className = "download-button";
  const isStoreListing = app.storeUrl !== "";
  link.textContent = isStoreListing ? `View on ${app.sourceStore === "google_play" ? "Google Play" : "Aptoide"}` : "Download APK";
  link.href = isStoreListing ? app.storeUrl : app.apkUrl;
  link.target = "_blank";
  link.rel = "noopener noreferrer";
  link.setAttribute("aria-label", isStoreListing
    ? `View ${app.name} on ${app.sourceStore === "google_play" ? "Google Play" : "Aptoide"}`
    : `Download ${app.name} APK`);
  link.title = isStoreListing ? "Opens the original app store" : `SHA-256: ${app.sha256}`;
  return link;
}

function makeAppCard(app) {
  const card = document.createElement("article");
  card.className = "app-card";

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
  version.textContent = app.storeUrl
    ? `Open in ${app.sourceStore === "google_play" ? "Google Play" : "Aptoide"}`
    : `Version ${app.version}`;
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
  elements.count.textContent = `${visibleApps.length} ${visibleApps.length === 1 ? "app" : "apps"}`;

  if (state.apps.length === 0) {
    elements.empty.textContent = "There are no TV apps in this store yet. Check back soon.";
    elements.empty.hidden = false;
  } else if (visibleApps.length === 0) {
    elements.empty.textContent = "No apps match your search. Try another name or category.";
    elements.empty.hidden = false;
  } else {
    elements.empty.hidden = true;
  }
}

async function loadCatalog() {
  elements.grid.setAttribute("aria-busy", "true");
  try {
    const response = await fetch("./catalog.json", {
      headers: { Accept: "application/json" },
      cache: "no-cache",
      credentials: "same-origin",
      redirect: "error"
    });
    if (!response.ok) throw new Error(`Catalog server returned HTTP ${response.status}.`);
    const catalog = await response.json();
    if (!catalog || !Array.isArray(catalog.apps)) {
      throw new Error("The catalog must contain an apps array.");
    }

    state.apps = catalog.apps.map(normalizeApp).filter(Boolean);
    state.category = "All";
    renderCategories();
    renderApps();
  } catch (error) {
    elements.grid.setAttribute("aria-busy", "false");
    elements.count.textContent = "Store unavailable";
    elements.empty.textContent = `Could not load the app catalog: ${error.message} Check the catalog.json file and reload the page.`;
    elements.empty.hidden = false;
  }
}

elements.search.addEventListener("input", (event) => {
  state.query = event.target.value.trim();
  updateStoreSearchLinks();
  renderApps();
});

elements.sort.addEventListener("change", (event) => {
  state.sort = event.target.value;
  renderApps();
});

updateStoreSearchLinks();
loadCatalog();
