// Each app reads its update manifest from its Cloudflare R2 bucket: the same file
// the app itself checks, so the page follows every release with no copy to
// maintain here. Sources are tried in order; the first that answers wins.
//
// Reading the bucket from the browser needs a CORS rule on it:
//   [{ "AllowedOrigins": ["*"], "AllowedMethods": ["GET", "HEAD"] }]
// Without it, a Render rewrite can serve the same file from this site's own
// origin (Settings → Redirects/Rewrites, action Rewrite):
//   /manifests/feurstagram.json → https://pub-8fc93b….r2.dev/version.json
// If no source answers, the button still downloads `fallbackUrl`, an address that
// always holds the latest APK.
const FEURSTAGRAM_BUCKET = "https://pub-8fc93b304f734838871d16cf8dfe2dc5.r2.dev";
const SPOTIFEUR_BUCKET = "https://pub-3883f87e70a0407889afd7ce59302282.r2.dev";
const SPORT_PERFORMANCE_LAB_BUCKET = "https://pub-a34f62aff3bf47d392d00a82125deea2.r2.dev";

// version.json: { versionCode, versionName, apkUrl, sha256, releaseNotes }
function readVersionJson(bucket) {
  return (data) => ({
    version: data.versionName,
    meta: data.versionCode ? `Build ${data.versionCode}` : "",
    url: data.apkUrl ? new URL(data.apkUrl, `${bucket}/`).href : null,
    sha256: data.sha256,
    notes: data.releaseNotes,
  });
}

const apps = {
  feurstagram: {
    sources: [`${FEURSTAGRAM_BUCKET}/version.json`, "/manifests/feurstagram.json"],
    fallbackUrl: `${FEURSTAGRAM_BUCKET}/feurstagram.apk`,
    read: readVersionJson(FEURSTAGRAM_BUCKET),
  },
  sportperformancelab: {
    sources: [`${SPORT_PERFORMANCE_LAB_BUCKET}/version.json`, "/manifests/sport-performance-lab.json"],
    fallbackUrl: `${SPORT_PERFORMANCE_LAB_BUCKET}/sport-performance-lab.apk`,
    read: readVersionJson(SPORT_PERFORMANCE_LAB_BUCKET),
  },
  spotifeur: {
    sources: [`${SPOTIFEUR_BUCKET}/latest.json`],
    // latest.json: { version, notes, apk: { file | url, size, sha256 } }
    read(data) {
      const apk = data.apk || {};
      const reference = apk.url || apk.file;
      return {
        version: data.version,
        meta: apk.size ? formatSize(apk.size) : "",
        url: reference ? new URL(reference, `${SPOTIFEUR_BUCKET}/`).href : null,
        sha256: apk.sha256,
        notes: data.notes,
      };
    },
  },
};

function formatSize(bytes) {
  return `${(bytes / (1024 * 1024)).toLocaleString("fr-FR", { maximumFractionDigits: 1 })} Mo`;
}

async function fetchFirst(sources) {
  let lastError;
  for (const source of sources) {
    try {
      const response = await fetch(source, { cache: "no-store" });
      if (!response.ok) throw new Error(`${source}: HTTP ${response.status}`);
      return await response.json();
    } catch (error) {
      lastError = error;
    }
  }
  throw lastError;
}

// Minimal Markdown (headings, lists, paragraphs, **bold**, `code`), built with
// DOM nodes only: release notes are never inserted as HTML.
function renderMarkdown(container, text) {
  container.replaceChildren();
  let list = null;
  for (const raw of String(text || "").split("\n")) {
    const line = raw.trim();
    if (!line) {
      list = null;
      continue;
    }
    const heading = /^(#{1,6})\s+(.*)$/.exec(line);
    const bullet = /^[-*]\s+(.*)$/.exec(line);
    if (heading) {
      list = null;
      const level = Math.min(heading[1].length + 3, 6);
      container.append(inline(document.createElement(`h${level}`), heading[2]));
    } else if (bullet) {
      if (!list) {
        list = document.createElement("ul");
        container.append(list);
      }
      list.append(inline(document.createElement("li"), bullet[1]));
    } else {
      list = null;
      container.append(inline(document.createElement("p"), line));
    }
  }
  if (!container.childElementCount) {
    container.append(inline(document.createElement("p"), "Aucune note de version disponible."));
  }
}

function inline(element, text) {
  for (const part of text.split(/(\*\*[^*]+\*\*|`[^`]+`)/)) {
    if (!part) continue;
    if (part.startsWith("**") && part.endsWith("**") && part.length > 4) {
      const strong = document.createElement("strong");
      strong.textContent = part.slice(2, -2);
      element.append(strong);
    } else if (part.startsWith("`") && part.endsWith("`") && part.length > 2) {
      const code = document.createElement("code");
      code.textContent = part.slice(1, -1);
      element.append(code);
    } else {
      element.append(part);
    }
  }
  return element;
}

async function loadApp(section) {
  const app = apps[section.dataset.app];
  const field = (name) => section.querySelector(`[data-field="${name}"]`);
  try {
    const release = app.read(await fetchFirst(app.sources));
    if (!release.version || !release.url || !release.url.startsWith("https://")) {
      throw new Error("Manifeste incomplet");
    }
    field("version").textContent = release.version;
    field("meta").textContent = release.meta || "";
    field("link").href = release.url;
    if (release.sha256) {
      field("sha").textContent = `SHA-256 : ${release.sha256}`;
      field("sha").hidden = false;
    }
    renderMarkdown(field("notes"), release.notes);
  } catch (error) {
    console.error(`${section.dataset.app}: chargement impossible`, error);
    field("meta").textContent = "—";
    if (app.fallbackUrl) {
      field("version").textContent = "Dernière version";
      field("link").href = app.fallbackUrl;
      renderMarkdown(field("notes"), "Les notes de version ne sont pas disponibles pour le moment.");
      return;
    }
    field("version").textContent = "Indisponible";
    field("link").removeAttribute("href");
    field("link").classList.add("disabled");
    field("link").textContent = "Téléchargement indisponible";
    renderMarkdown(field("notes"), "Impossible de charger la version pour le moment.");
  }
}

document.querySelectorAll("[data-app]").forEach(loadApp);
