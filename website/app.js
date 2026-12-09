"use strict";

const state = {
  apps: [],
  category: "All",
  query: "",
  sort: "featured"
};

const elements = {
  categories: document.querySelector("#categories"),
  catalogForm: document.querySelector("#catalog-form"),
  catalogInput: document.querySelector("#catalog-url"),
  catalogStatus: document.querySelector("#catalog-status"),
  catalogSubmit: document.querySelector("#catalog-form button[type='submit']"),
  count: document.querySelector("#app-count"),
  empty: document.querySelector("#empty-state"),
  grid: document.querySelector("#app-grid"),
  search: document.querySelector("#search"),
  sort: document.querySelector("#sort")
};

function isHttpsUrl(value) {
  try {
    const url = new URL(value);
    return url.protocol === "https:" && !url.username && !url.password;
  } catch {
    return false;
  }
}

function isOfficialAptoideSearch(value) {
  try {
    const url = new URL(value);
    return url.protocol === "https:" &&
      url.hostname === "en.aptoide.com" &&
      url.pathname === "/search" &&
      url.searchParams.has("query");
  } catch {
    return false;
  }
}

function normalizeApp(app) {
  if (!app || typeof app !== "object") return null;
  const isStoreSearch = app.storeSearch === true;
  const isNameOnlyEntry = app.innoqHosted === false || app.storeSearch === true;
  if ((!isNameOnlyEntry && app.tvSupported !== true) ||
      (isNameOnlyEntry && app.tvSupported === false)) return null;

  const minApi = Number.isInteger(app.minApi) ? app.minApi : 21;
  const maxApi = Number.isInteger(app.maxApi) ? app.maxApi : 29;
  if (minApi > 29 || maxApi < 21 || minApi > maxApi) return null;

  const fields = ["id", "name"];
  if (fields.some((key) => typeof app[key] !== "string" || app[key].trim() === "")) return null;

  const apkUrl = typeof app.apkUrl === "string" ? app.apkUrl.trim() : "";
  const sha256 = typeof app.sha256 === "string" ? app.sha256.trim() : "";
  const packageName = typeof app.packageName === "string" ? app.packageName.trim() : "";
  const aptoideStoreUrl = typeof app.aptoideStoreUrl === "string"
    ? app.aptoideStoreUrl.trim()
    : "";
  const hasHostedApk = apkUrl !== "" || sha256 !== "" || packageName !== "";
  if (hasHostedApk) {
    if (app.tvSupported !== true) return null;
    if (!packageName.match(/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/)) return null;
    if (!isHttpsUrl(apkUrl) || !/^[a-fA-F0-9]{64}$/.test(sha256)) return null;
  }
  const hasAptoideSearch = !hasHostedApk && isNameOnlyEntry && isStoreSearch &&
    isOfficialAptoideSearch(aptoideStoreUrl);
  if (!hasHostedApk && !hasAptoideSearch) return null;

  if (app.iconUrl && !isHttpsUrl(app.iconUrl)) return null;

  return {
    id: app.id,
    name: app.name,
    packageName,
    version: typeof app.version === "string" ? app.version : "",
    apkUrl: hasHostedApk ? apkUrl : "",
    sha256: hasHostedApk ? sha256.toLowerCase() : "",
    innoqAvailable: hasHostedApk,
    aptoideStoreUrl: hasAptoideSearch ? aptoideStoreUrl : "",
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
  if (app.innoqAvailable) {
    const link = document.createElement("a");
    link.className = "download-button";
    link.textContent = "Download APK";
    link.href = app.apkUrl;
    link.target = "_blank";
    link.rel = "noopener noreferrer";
    link.setAttribute("aria-label", `Download ${app.name} APK from Innoq`);
    link.title = `SHA-256: ${app.sha256}`;
    return link;
  }

  if (app.aptoideStoreUrl) {
    const link = document.createElement("a");
    link.className = "download-button";
    link.textContent = "Open Aptoide";
    link.href = app.aptoideStoreUrl;
    link.target = "_blank";
    link.rel = "noopener noreferrer";
    link.setAttribute("aria-label", `Search for ${app.name} on Aptoide`);
    link.title = "Opens the official Aptoide search";
    return link;
  }

  const button = document.createElement("button");
  button.className = "download-button";
  button.type = "button";
  button.textContent = "No source";
  button.disabled = true;
  return button;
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
  version.textContent = app.innoqAvailable
    ? `Version ${app.version || "unknown"}`
    : app.aptoideStoreUrl
    ? "Search on Aptoide"
    : "No installation source";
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
  const linkedCount = visibleApps.filter((app) => app.innoqAvailable || app.aptoideStoreUrl).length;
  elements.count.textContent = `${visibleApps.length} apps · ${linkedCount} links`;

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

async function loadCatalog(requestedUrl) {
  elements.grid.setAttribute("aria-busy", "true");
  elements.catalogSubmit.disabled = true;
  const enteredUrl = requestedUrl.trim();
  const catalogUrl = enteredUrl || "./catalog.json";
  try {
    const url = new URL(catalogUrl, window.location.href);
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

    const normalizedApps = catalog.apps.map(normalizeApp);
    const rejectedCount = normalizedApps.filter((app) => app === null).length;
    state.apps = normalizedApps.filter((app) => app !== null);
    state.category = "All";
    state.sort = "featured";
    elements.sort.value = "featured";
    let storageWarning = "";
    try {
      if (enteredUrl) {
        window.localStorage.setItem("innoq-catalog-url", enteredUrl);
      } else {
        window.localStorage.removeItem("innoq-catalog-url");
      }
    } catch {
      storageWarning = " This browser could not save the URL.";
    }
    renderCategories();
    renderApps();
    const apkCount = state.apps.filter((app) => app.innoqAvailable).length;
    const aptoideCount = state.apps.filter((app) => app.aptoideStoreUrl).length;
    const skippedMessage = rejectedCount > 0
      ? ` ${rejectedCount} invalid or unsupported entries were skipped.`
      : "";
    elements.catalogStatus.textContent =
      `Loaded ${state.apps.length} entries; ${aptoideCount} link to Aptoide and ${apkCount} have an Innoq APK.${skippedMessage}${storageWarning}`;
  } catch (error) {
    elements.grid.setAttribute("aria-busy", "false");
    elements.catalogStatus.textContent = `Could not load the catalog: ${error.message}`;
    if (state.apps.length === 0) {
      elements.count.textContent = "Catalog unavailable";
      elements.empty.textContent = "Check the catalog URL, HTTPS, and cross-origin CORS settings, then try again.";
      elements.empty.hidden = false;
    }
  } finally {
    elements.catalogSubmit.disabled = false;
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

elements.catalogForm.addEventListener("submit", (event) => {
  event.preventDefault();
  loadCatalog(elements.catalogInput.value);
});

try {
  elements.catalogInput.value = window.localStorage.getItem("innoq-catalog-url") || "";
} catch {
  elements.catalogStatus.textContent = "Enter an HTTPS Innoq APK catalog URL to load installable apps.";
}
loadCatalog(elements.catalogInput.value);
