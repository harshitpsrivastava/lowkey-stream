import {
  APP_VERSION,
  SEARCH_PLATFORMS,
  PLAYLIST_MOOD_PRESETS,
  THEME_ORDER,
  THEME_PRESETS,
  userPlaylistColors,
  PLAYLIST_THUMB_STYLES,
  spotubeTrackColors,
  baseGlobalTracks,
  baseGlobalPlaylists,
  regionalPresetCatalog
} from "./src/config.js?v=120";
import {
  escapeHtml,
  formatDuration,
  formatBytes,
  hashStringSeed,
  safeExternalUrl,
  isTrackPreviewOnly,
  interleaveSearchBuckets,
  deriveCollageSearchQuery as deriveCollageQueryPure,
  extractUniqueCollageUrls,
  scheduleIdleTask,
  fetchJsonWithTimeout,
  safeStorageSet,
  resolveGreetingSlotForHour,
  hasLocalPythonBackend,
  isSingleMusicTrack,
  nextRepeatMode,
  buildClientSearchRecommendationPlaylist,
  parseRemoteWebVersion,
  compareVersionNumbers,
  parseGitHubLatestApkRelease,
  cleanDisplaySongName,
  AUDIO_SOUND_PROFILES,
  getAudioSoundProfile,
  mapAudioVolumeToGain,
  cleanMovieOrAlbumName,
  extractAlbumOrMovieFromTitle,
  isSameSongVariant,
  interleaveSearchMixTail
} from "./src/utils.js?v=120";
import {
  fetchAudiusJson,
  searchAudiusTracks,
  searchAudiusPlaylists,
  fetchAudiusPlaylistTracks,
  searchArchiveTracks,
  searchJamendoTracks as searchJamendoTracksRaw,
  searchBridgeTracks as searchBridgeTracksRaw,
  searchOpenRadioStations,
  searchMusicBrainzTracks,
  searchYoutubeViaPublicMirrors
} from "./src/providers.js?v=120";

function buildRegionScopedPlaylists(preset, selectedStyles, eraId) {
  const eraDisplay = eraId === "90s" ? "90s" : (eraId === "2000s" ? "2000s" : (eraId === "modern" ? "Latest" : ""));
  const eraSeed = eraId === "90s" ? "90s" : (eraId === "2000s" ? "2000s" : (eraId === "modern" ? "latest" : ""));
  const eraBadge = eraId === "90s" ? "90s Classics" : (eraId === "2000s" ? "2000s Nostalgia" : (eraId === "modern" ? "Latest Modern" : ""));
  const applyEra = (pl) => {
    const baseName = pl.name.replace(/^(90s|2000s|latest|modern)\s+/i, "").trim();
    const baseQuery = pl.query.replace(/\b(90s|2000s|latest|modern)\b/gi, "").replace(/\s+/g, " ").trim();
    const name = eraDisplay ? `${eraDisplay} ${baseName}` : pl.name;
    const query = eraSeed ? `${eraSeed} ${baseQuery}` : baseQuery;
    const art = eraDisplay && !pl.art.startsWith(eraDisplay.toUpperCase())
      ? `${eraDisplay.toUpperCase()} ${pl.art}`.slice(0, 18)
      : pl.art;
    const count = eraBadge ? `${preset.label} · ${eraBadge}` : pl.count;
    return { ...pl, name, query, art, count };
  };

  if (preset === regionalPresetCatalog.global) {
    return preset.playlists.map(applyEra);
  }

  const activeStyles = selectedStyles.length ? selectedStyles : preset.defaultStyles;
  const matching = preset.playlists.filter((pl) => !pl.style || activeStyles.includes(pl.style));
  const result = matching.map(applyEra);
  const usedNames = new Set(result.map((pl) => pl.name.toLowerCase()));
  const variants = [
    { tag: "Classics", hint: "hits classics" },
    { tag: "Lofi Chill", hint: "lofi chill" },
    { tag: "Romance", hint: "romantic acoustic" },
    { tag: "After Hours", hint: "slow night" },
    { tag: "Unplugged", hint: "unplugged" },
    { tag: "Favorites", hint: "top songs" }
  ];
  const palette = ["art-earth", "art-pink", "art-blue", "art-orange", "art-lime", "art-purple"];
  let vIdx = 0;
  while (result.length < 6 && activeStyles.length && vIdx < variants.length * activeStyles.length) {
    const style = activeStyles[vIdx % activeStyles.length];
    const variant = variants[Math.floor(vIdx / activeStyles.length) % variants.length];
    const seedPrefix = eraDisplay ? `${eraDisplay} ` : "";
    const candidateName = `${seedPrefix}${style} ${variant.tag}`.trim();
    vIdx += 1;
    if (usedNames.has(candidateName.toLowerCase())) continue;
    usedNames.add(candidateName.toLowerCase());
    result.push({
      style,
      name: candidateName,
      count: eraBadge ? `${preset.label} · ${eraBadge}` : `${preset.label} · ${style}`,
      color: palette[result.length % palette.length],
      art: `${eraDisplay ? eraDisplay.toUpperCase() + " " : ""}${style.toUpperCase()}`.slice(0, 18),
      query: `${eraSeed ? eraSeed + " " : ""}${style.toLowerCase()} ${variant.hint}`.trim()
    });
  }
  return result.slice(0, 6);
}

const tracks = [...baseGlobalTracks];
const playlists = [...baseGlobalPlaylists];

const userPlaylistStorageKey = "lowkey-user-playlists";
const hiddenPlaylistStorageKey = "lowkey-hidden-playlists-v1";
const hiddenPlaylistNames = new Set();
try {
  const hiddenRaw = localStorage.getItem(hiddenPlaylistStorageKey);
  const parsedHidden = hiddenRaw ? JSON.parse(hiddenRaw) : [];
  if (Array.isArray(parsedHidden)) {
    for (const item of parsedHidden) {
      const normalized = String(item || "").trim().toLowerCase();
      if (normalized) hiddenPlaylistNames.add(normalized);
    }
  }
} catch {
  // Ignore invalid hidden playlist state.
}
if (hiddenPlaylistNames.size) {
  for (let i = playlists.length - 1; i >= 0; i -= 1) {
    if (hiddenPlaylistNames.has(playlists[i].name.toLowerCase())) {
      playlists.splice(i, 1);
    }
  }
}
function saveHiddenPlaylistNames() {
  try {
    localStorage.setItem(hiddenPlaylistStorageKey, JSON.stringify([...hiddenPlaylistNames]));
  } catch {
    // Ignore storage write errors.
  }
}
const PROFILE_NAME_KEY = "lowkey-profile-name-v1";
const PROFILE_PROMPTED_KEY = "lowkey-profile-prompted-v1";
const DEFAULT_PROFILE_NAME = "Jamie";

function resolvePlaylistThumbStyle(playlist, fallbackIndex = 0) {
  const chosen = playlist?.thumbStyle;
  if (chosen && chosen !== "auto" && PLAYLIST_THUMB_STYLES.includes(chosen)) return chosen;
  const seed = hashStringSeed(`${playlist?.name || ""}:${playlist?.art || ""}`) + fallbackIndex;
  return PLAYLIST_THUMB_STYLES[seed % PLAYLIST_THUMB_STYLES.length];
}

function buildFunkyThumbSvg(style, seedInput = "") {
  const seed = hashStringSeed(seedInput);
  const palettes = [
    ["#ff6b6b", "#ffd166", "#06d6a0"],
    ["#a855f7", "#ec4899", "#facc15"],
    ["#38bdf8", "#818cf8", "#c9ef77"],
    ["#f97316", "#f43f5e", "#fde047"],
    ["#14b8a6", "#a3e635", "#3b82f6"],
    ["#e879f9", "#fb7185", "#fbbf24"]
  ];
  const [c1, c2, c3] = palettes[seed % palettes.length];
  if (style === "vinyl") {
    return `<svg class="card-art-svg" viewBox="0 0 180 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
      <defs><linearGradient id="gv-${seed}" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="${c1}"/><stop offset="100%" stop-color="${c2}"/></linearGradient></defs>
      <circle cx="122" cy="48" r="56" fill="#121417" stroke="rgba(255,255,255,.2)" stroke-width="2"/>
      <circle cx="122" cy="48" r="42" fill="none" stroke="rgba(255,255,255,.16)" stroke-width="1.5" stroke-dasharray="14 6"/>
      <circle cx="122" cy="48" r="28" fill="none" stroke="${c3}" stroke-width="2" opacity=".75"/>
      <circle cx="122" cy="48" r="16" fill="url(#gv-${seed})"/>
      <circle cx="122" cy="48" r="5" fill="#121417"/>
      <path d="M-10 92 Q 36 52 78 88 T 170 72 L 190 130 L -10 130 Z" fill="${c3}" opacity=".26"/>
    </svg>`;
  }
  if (style === "cassette") {
    return `<svg class="card-art-svg" viewBox="0 0 180 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
      <rect x="28" y="18" width="124" height="76" rx="10" fill="rgba(16,18,22,.78)" stroke="${c2}" stroke-width="2"/>
      <rect x="38" y="27" width="104" height="32" rx="5" fill="${c1}" opacity=".85"/>
      <circle cx="64" cy="43" r="10" fill="#121417" stroke="#fff" stroke-width="2"/>
      <circle cx="116" cy="43" r="10" fill="#121417" stroke="#fff" stroke-width="2"/>
      <rect x="78" y="38" width="24" height="10" rx="2" fill="${c3}"/>
      <path d="M52 94 L62 74 H118 L128 94 Z" fill="rgba(255,255,255,.16)"/>
    </svg>`;
  }
  if (style === "equalizer") {
    return `<svg class="card-art-svg" viewBox="0 0 180 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
      <circle cx="136" cy="28" r="32" fill="${c2}" opacity=".35"/>
      <rect x="22" y="42" width="13" height="58" rx="6.5" fill="${c1}"/>
      <rect x="44" y="22" width="13" height="78" rx="6.5" fill="${c2}"/>
      <rect x="66" y="48" width="13" height="52" rx="6.5" fill="${c3}"/>
      <rect x="88" y="16" width="13" height="84" rx="6.5" fill="#ffffff" opacity=".88"/>
      <rect x="110" y="34" width="13" height="66" rx="6.5" fill="${c1}"/>
      <rect x="132" y="54" width="13" height="46" rx="6.5" fill="${c3}"/>
      <rect x="154" y="28" width="13" height="72" rx="6.5" fill="${c2}"/>
    </svg>`;
  }
  if (style === "disco") {
    return `<svg class="card-art-svg" viewBox="0 0 180 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
      <circle cx="96" cy="48" r="36" fill="${c2}" opacity=".9"/>
      <path d="M56 54 H136 M58 64 H134 M64 74 H128" stroke="#14161a" stroke-width="4" opacity=".65"/>
      <path d="M18 32 L24 20 L30 32 L42 38 L30 44 L24 56 L18 44 L6 38 Z" fill="${c3}"/>
      <circle cx="152" cy="26" r="6" fill="#fff" opacity=".85"/>
      <path d="M0 90 Q 45 70 90 90 T 180 86 L 180 124 L 0 124 Z" fill="${c1}" opacity=".5"/>
    </svg>`;
  }
  if (style === "bolt") {
    return `<svg class="card-art-svg" viewBox="0 0 180 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
      <circle cx="122" cy="52" r="46" fill="none" stroke="${c3}" stroke-width="3" opacity=".45"/>
      <circle cx="122" cy="52" r="30" fill="${c1}" opacity=".35"/>
      <polygon points="104,12 72,64 98,64 86,106 130,48 102,48" fill="${c2}" stroke="#fff" stroke-width="2" stroke-linejoin="round"/>
      <circle cx="38" cy="28" r="10" fill="${c3}" opacity=".85"/>
    </svg>`;
  }
  return `<svg class="card-art-svg" viewBox="0 0 180 120" preserveAspectRatio="xMidYMid slice" aria-hidden="true">
    <polygon points="18,92 64,20 110,92" fill="${c2}" opacity=".82"/>
    <circle cx="128" cy="42" r="28" fill="${c1}" opacity=".85"/>
    <path d="M14 26 Q 36 10 58 26 T 102 26" fill="none" stroke="${c3}" stroke-width="4" stroke-linecap="round"/>
    <circle cx="144" cy="84" r="10" fill="${c3}"/>
  </svg>`;
}

const PLAYLIST_COLLAGE_STORAGE_KEY = "lowkey-playlist-collages-v1";
const playlistCollageCache = new Map();
const playlistCollageInFlight = new Map();
const playlistCollagePending = new Map();
let playlistCollageWorkers = 0;

function loadStoredCollageCache() {
  try {
    const raw = localStorage.getItem(PLAYLIST_COLLAGE_STORAGE_KEY);
    if (!raw) return;
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object") return;
    for (const [key, entry] of Object.entries(parsed)) {
      const covers = Array.isArray(entry?.covers)
        ? entry.covers.filter((url) => typeof url === "string" && /^https?:\/\//i.test(url)).slice(0, 4)
        : [];
      if (covers.length) {
        playlistCollageCache.set(key, {
          query: String(entry.query || ""),
          covers,
          updatedAt: Number(entry.updatedAt) || Date.now()
        });
      }
    }
  } catch {
    // Ignore storage read errors and start with an empty collage cache.
  }
}

function saveStoredCollageCache() {
  try {
    const entries = [...playlistCollageCache.entries()]
      .sort((a, b) => (b[1]?.updatedAt || 0) - (a[1]?.updatedAt || 0))
      .slice(0, 45);
    const serialized = Object.fromEntries(entries);
    safeStorageSet(PLAYLIST_COLLAGE_STORAGE_KEY, JSON.stringify(serialized), ["lowkey-playback-snapshot"]);
  } catch {
    // Ignore storage quota errors.
  }
}

loadStoredCollageCache();

function deriveCollageSearchQuery(playlist) {
  const locCfg = typeof locationConfig === "object" && locationConfig ? locationConfig : null;
  return deriveCollageQueryPure(playlist, locCfg, regionalPresetCatalog);
}

function getPlaylistCollageKey(playlist) {
  const idPart = String(playlist?.id || playlist?.name || "playlist").trim().toLowerCase();
  const moodPart = String(playlist?.mood || "auto").trim().toLowerCase();
  const queryPart = deriveCollageSearchQuery(playlist).toLowerCase();
  return `${idPart}::${moodPart}::${queryPart}`;
}

function getCachedCollageUrls(playlist) {
  if (Array.isArray(playlist?.coverImages) && playlist.coverImages.length) {
    const valid = playlist.coverImages.filter((url) => typeof url === "string" && /^https?:\/\//i.test(url)).slice(0, 4);
    if (valid.length >= 4) return valid;
  }
  const key = getPlaylistCollageKey(playlist);
  const cached = playlistCollageCache.get(key);
  if (cached?.covers?.length) return cached.covers;
  return Array.isArray(playlist?.coverImages) ? playlist.coverImages.slice(0, 4) : [];
}

function buildCollageTilesHtml(covers, mini = false) {
  const valid = Array.isArray(covers) ? covers.filter((url) => typeof url === "string" && /^https?:\/\//i.test(url)).slice(0, 4) : [];
  if (!valid.length) {
    return mini
      ? '<span class="playlist-thumb-collage" aria-hidden="true"></span>'
      : '<span class="card-art-collage" aria-hidden="true"></span>';
  }
  const tiles = Array.from({ length: 4 }, (_, idx) => valid[idx % valid.length]);
  if (mini) {
    return `<span class="playlist-thumb-collage is-ready" aria-hidden="true">${tiles
      .map((url) => `<img src="${escapeHtml(url)}" alt="" loading="lazy" referrerpolicy="no-referrer" onerror="this.style.opacity='0'" />`)
      .join("")}</span>`;
  }
  return `<span class="card-art-collage is-ready" aria-hidden="true">${tiles
    .map((url) => `<span class="card-art-collage-tile"><img src="${escapeHtml(url)}" alt="" loading="eager" referrerpolicy="no-referrer" onload="this.classList.add('is-loaded')" onerror="this.style.opacity='0'" /></span>`)
    .join("")}</span>`;
}

function patchRenderedCollageArt(collageKey, covers) {
  if (!collageKey || !covers?.length) return;
  document.querySelectorAll(".card-art[data-collage-key], .playlist-thumb[data-collage-key]").forEach((node) => {
    if (node.dataset.collageKey !== collageKey) return;
    const isMini = node.classList.contains("playlist-thumb");
    const existing = node.querySelector(isMini ? ".playlist-thumb-collage" : ".card-art-collage");
    if (!existing) return;
    const wrapper = document.createElement("div");
    wrapper.innerHTML = buildCollageTilesHtml(covers, isMini);
    if (wrapper.firstElementChild) {
      existing.replaceWith(wrapper.firstElementChild);
    }
  });
}

async function fetchCollageCoversForQuery(query, signal) {
  const cleanQuery = String(query || "").trim();
  if (!cleanQuery) return [];
  const primaryList = [];
  if (typeof isPlatformEnabled !== "function" || isPlatformEnabled("youtube")) {
    const ytTracks = await searchYoutubePublic(cleanQuery, 8, signal, { embeddableOnly: true }).catch((err) => {
      if (err?.name === "AbortError") throw err;
      return [];
    });
    if (Array.isArray(ytTracks)) primaryList.push(...ytTracks);
  }
  let covers = extractUniqueCollageUrls(primaryList, 4);
  if (covers.length < 4 && typeof searchAudiusTracks === "function") {
    const audiusTracks = await searchAudiusTracks(cleanQuery, 12, signal).catch((err) => {
      if (err?.name === "AbortError") throw err;
      return [];
    });
    if (Array.isArray(audiusTracks)) primaryList.push(...audiusTracks);
    covers = extractUniqueCollageUrls(primaryList, 4);
  }
  return covers;
}

async function resolvePlaylistCollage(playlist, { signal, force = false } = {}) {
  if (!playlist) return [];
  const collageKey = getPlaylistCollageKey(playlist);
  if (!force) {
    const existing = getCachedCollageUrls(playlist);
    if (existing.length >= 4) return existing;
    if (playlistCollageInFlight.has(collageKey)) return playlistCollageInFlight.get(collageKey);
  }
  const searchQuery = deriveCollageSearchQuery(playlist);
  const promise = (async () => {
    try {
      const covers = await fetchCollageCoversForQuery(searchQuery, signal);
      if (covers.length) {
        playlistCollageCache.set(collageKey, { query: searchQuery, covers, updatedAt: Date.now() });
        saveStoredCollageCache();
        if (playlist.userCreated) {
          const target = playlists.find((item) => item.userCreated && item.name.toLowerCase() === String(playlist.name || "").toLowerCase());
          if (target) {
            target.coverImages = covers;
            target.query = target.query || searchQuery;
            saveUserPlaylists();
          }
        } else {
          playlist.coverImages = covers;
        }
        patchRenderedCollageArt(collageKey, covers);
      }
      return covers;
    } finally {
      playlistCollageInFlight.delete(collageKey);
    }
  })();
  playlistCollageInFlight.set(collageKey, promise);
  return promise;
}

function pumpPlaylistCollageQueue() {
  while (playlistCollageWorkers < 3 && playlistCollagePending.size > 0) {
    const nextEntry = playlistCollagePending.entries().next().value;
    if (!nextEntry) break;
    const [collageKey, playlist] = nextEntry;
    playlistCollagePending.delete(collageKey);
    playlistCollageWorkers++;
    void resolvePlaylistCollage(playlist).finally(() => {
      playlistCollageWorkers--;
      pumpPlaylistCollageQueue();
    });
  }
}

const pendingCollagePlaylists = new Map();
let collageIntersectionObserver = null;

function getCollageObserver() {
  if (collageIntersectionObserver || typeof IntersectionObserver !== "function") return collageIntersectionObserver;
  collageIntersectionObserver = new IntersectionObserver((entries) => {
    for (const entry of entries) {
      if (!entry.isIntersecting) continue;
      const el = entry.target;
      collageIntersectionObserver.unobserve(el);
      const key = el.dataset.collageKey;
      el.removeAttribute("data-collage-pending");
      const playlist = pendingCollagePlaylists.get(key);
      if (playlist) {
        schedulePlaylistCollageResolution(playlist);
      }
    }
  }, { rootMargin: "180px" });
  return collageIntersectionObserver;
}

function observePendingCollages(root = document) {
  const observer = getCollageObserver();
  const nodes = root.querySelectorAll(".card-art[data-collage-pending='1']");
  nodes.forEach((node) => {
    if (!observer) {
      const playlist = pendingCollagePlaylists.get(node.dataset.collageKey);
      if (playlist) schedulePlaylistCollageResolution(playlist);
      node.removeAttribute("data-collage-pending");
      return;
    }
    const pageView = node.closest(".page-view");
    if (pageView && pageView.hidden) return;
    observer.observe(node);
  });
}

function schedulePlaylistCollageResolution(playlist) {
  if (!playlist) return;
  const collageKey = getPlaylistCollageKey(playlist);
  if (getCachedCollageUrls(playlist).length >= 4) return;
  if (playlistCollageInFlight.has(collageKey) || playlistCollagePending.has(collageKey)) return;
  playlistCollagePending.set(collageKey, playlist);
  pumpPlaylistCollageQueue();
}

function updatePlaylistCollageFromTracks(playlistMeta, tracksList) {
  if (!playlistMeta || !Array.isArray(tracksList) || !tracksList.length) return;
  const covers = extractUniqueCollageUrls(tracksList, 4);
  if (!covers.length) return;
  const collageKey = getPlaylistCollageKey(playlistMeta);
  const query = deriveCollageSearchQuery(playlistMeta);
  playlistMeta.coverImages = covers;
  if (playlistMeta.userCreated) {
    const target = playlists.find((item) => item.userCreated && item.name.toLowerCase() === String(playlistMeta.name || "").toLowerCase());
    if (target) {
      target.coverImages = covers;
      saveUserPlaylists();
    }
  }
  playlistCollageCache.set(collageKey, { query, covers, updatedAt: Date.now() });
  saveStoredCollageCache();
  patchRenderedCollageArt(collageKey, covers);
}

function buildPlaylistArtHtml(playlist, index = 0, { skipFetch = false } = {}) {
  const style = resolvePlaylistThumbStyle(playlist, index);
  const svg = buildFunkyThumbSvg(style, `${playlist?.name || ""}:${index}`);
  const badgeText = playlist?.art || playlist?.badge || (PLAYLIST_MOOD_PRESETS[playlist?.mood]?.badge) || "PLAYLIST";
  const colorClass = escapeHtml(playlist?.color || userPlaylistColors[index % userPlaylistColors.length]);
  const collageKey = getPlaylistCollageKey(playlist);
  const covers = getCachedCollageUrls(playlist);
  let pendingAttr = "";
  if (!skipFetch && covers.length < 4) {
    pendingCollagePlaylists.set(collageKey, playlist);
    pendingAttr = ' data-collage-pending="1"';
  }
  return `<span class="card-art ${colorClass}" data-collage-key="${escapeHtml(collageKey)}"${pendingAttr}>${svg}${buildCollageTilesHtml(covers, false)}<span class="card-art-scrim" aria-hidden="true"></span><span class="card-art-label">${escapeHtml(badgeText)}</span></span>`;
}

function loadUserPlaylists() {
  try {
    const stored = localStorage.getItem(userPlaylistStorageKey);
    if (!stored) return [];
    const parsed = JSON.parse(stored);
    if (!Array.isArray(parsed)) throw new TypeError("Saved playlists must be a list.");
    const seen = new Set(playlists.map((playlist) => playlist.name.toLowerCase()));
    const valid = [];
    for (const entry of parsed) {
      const name = typeof entry === "string" ? entry.trim() : String(entry?.name || "").trim();
      if (!name || name.length > 32) continue;
      const normalized = name.toLowerCase();
      if (seen.has(normalized)) continue;
      seen.add(normalized);
      const thumbStyle = typeof entry === "object" && PLAYLIST_THUMB_STYLES.includes(entry?.thumbStyle)
        ? entry.thumbStyle
        : "auto";
      const color = typeof entry === "object" && userPlaylistColors.includes(entry?.color)
        ? entry.color
        : userPlaylistColors[valid.length % userPlaylistColors.length];
      const mood = typeof entry === "object" && PLAYLIST_MOOD_PRESETS[entry?.mood]
        ? entry.mood
        : "auto";
      const query = typeof entry === "object" && typeof entry?.query === "string"
        ? entry.query.trim()
        : "";
      const coverImages = typeof entry === "object" && Array.isArray(entry?.coverImages)
        ? entry.coverImages.filter((url) => typeof url === "string" && /^https?:\/\//i.test(url)).slice(0, 4)
        : [];
      valid.push({ name, thumbStyle, color, mood, query, coverImages });
    }
    return valid;
  } catch (error) {
    console.error("Lowkey could not load saved playlists:", error);
    return [];
  }
}

playlists.push(...loadUserPlaylists().map((item, index) => ({
  name: item.name,
  count: "0 songs",
  color: item.color || userPlaylistColors[index % userPlaylistColors.length],
  thumbStyle: item.thumbStyle || "auto",
  mood: item.mood || "auto",
  query: item.query || "",
  coverImages: item.coverImages || [],
  art: item.mood && item.mood !== "auto"
    ? (PLAYLIST_MOOD_PRESETS[item.mood]?.badge || "MADE BY YOU")
    : "MADE BY YOU",
  userCreated: true
})));

let currentTrack = 0;
const localTracks = [];
const offlineTracks = [];
const downloadingTrackKeys = new Set();
const streamTracks = [];
let musicFolderHandle = null;
let musicFolderDatabase;
let currentSource = "demo";
let currentLocalIndex = -1;
let currentStreamIndex = -1;
let currentYoutubeIndex = -1;
let spotubeQueue = [];
let currentSpotubeIndex = -1;
let activeSpotubeContext = null;
let spotubeHomePlaylists = [];
let recommendedHomeState = {
  hasHistory: false,
  availableGenres: [],
  availableMoods: [],
  profile: { topGenres: [], topMoods: [], recentQueries: [], totalEvents: 0 },
  prefs: { customTitle: "", selectedGenres: [], selectedMoods: [], extraKeywords: [], blockedQueries: [], excludedTrackKeys: [], pinnedTracks: [] },
  playlists: []
};
const playlistTrackCache = new Map();
let searchDebounceTimer = null;
let searchAbortController = null;
let searchMixAbortController = null;
let searchMixGeneration = 0;
let homePlaylistAbortController = null;
let activeHomePlaylistKey = null;
let homePanelTracks = [];
let lastSearchTracks = [];
let lastSearchPlaylists = [];
let lastSearchYoutubeTracks = [];
let draggedQueueIndex = -1;
let youtubeCropMode = true;
let youtubeVideoEnabled = false;
let activeYoutubeItem = null;
let youtubeFallbackAttempts = 0;
const blockedYoutubeVideoIds = new Set();
let youtubePlayer = null;
let youtubePlayerReady = false;
let youtubeInitialVideoId = null;
let youtubePlayerApiPromise = null;
let playbackFrame = null;
let lastProgressUpdate = 0;
let youtubePendingVideo = null;
let youtubePendingPause = false;
let youtubeRequestId = 0;
let playbackIntentToken = 0;
let playing = false;
let shuffleEnabled = false;
let repeatMode = "off";
let toastTimer;
const playlistGrids = [
  document.querySelector("#home-playlist-grid"),
  document.querySelector("#library-playlist-grid")
];
const trackList = document.querySelector("#track-list");
const sidebarPlaylists = document.querySelector("#sidebar-playlists");
const dialog = document.querySelector("#playlist-dialog");
const form = document.querySelector("#playlist-form");
const playlistPreviewWrap = document.querySelector("#playlist-art-preview");
const playlistMoodPicker = document.querySelector("#playlist-mood-picker");
const playlistDialogCloseBtn = document.querySelector("#playlist-dialog-close");
const homeGreetingEl = document.querySelector("#home-greeting");
const homeGreetingEyebrow = document.querySelector("#home-greeting-eyebrow");
const homeGreetingHeading = document.querySelector("#home-greeting-heading");
const homeGreetingSubtitle = document.querySelector("#home-greeting-subtitle");
const homeDateLabel = document.querySelector("#home-date-label");
const profileSettingsSection = document.querySelector("#profile-settings-section");
const profileSettingsAvatar = document.querySelector("#profile-settings-avatar");
const profileConnectionState = document.querySelector("#profile-connection-state");
const profileSettingsForm = document.querySelector("#profile-settings-form");
const profileNameInput = document.querySelector("#profile-name-input");
const profileOpenPopupBtn = document.querySelector("#profile-open-popup");
const profileStatus = document.querySelector("#profile-status");
const profileDialog = document.querySelector("#profile-dialog");
const profileDialogForm = document.querySelector("#profile-dialog-form");
const profileDialogInput = document.querySelector("#profile-dialog-input");
const profileDialogClose = document.querySelector("#profile-dialog-close");
const profileDialogSkip = document.querySelector("#profile-dialog-skip");
const sidebarProfileBtn = document.querySelector(".profile-button");
const searchInput = document.querySelector("#search-input");
const installButton = document.querySelector("#install-app");
const themeToggle = document.querySelector("#theme-toggle");
const themeSettingValue = document.querySelector("#theme-setting-value");
const themeSwatchGrid = document.querySelector("#theme-swatch-grid");
const expandedPlayer = document.querySelector("#expanded-player");
const youtubePlayerContainer = document.querySelector("#youtube-player-container");
const youtubeOpenFallbackLink = document.querySelector("#youtube-open-fallback");
const youtubePlayerStatus = document.querySelector("#youtube-player-status");
const expandedBackdropImage = document.querySelector("#expanded-backdrop-image");
const expandedModePill = document.querySelector("#expanded-mode-pill");
const expandedCover = document.querySelector("#expanded-cover");
const expandPlayerButton = document.querySelector(".fullscreen-button");
const expandedQueueToggle = document.querySelector("#expanded-queue-toggle");
const expandedQueueToggleCount = document.querySelector("#expanded-queue-toggle-count");
const expandedQueueClose = document.querySelector("#expanded-queue-close");
const expandedVideoToggle = document.querySelector("#expanded-video-toggle");
const youtubePlayerShell = document.querySelector("#youtube-player-shell");
const youtubeShellPoster = document.querySelector("#youtube-shell-poster");
const youtubeShellPosterImg = document.querySelector("#youtube-shell-poster-img");
const youtubeDockClickSurface = document.querySelector("#youtube-dock-click-surface");
const youtubeShellExpand = document.querySelector("#youtube-shell-expand");
const youtubeShellClose = document.querySelector("#youtube-shell-close");
const youtubeShellError = document.querySelector("#youtube-shell-error");
const youtubeShellErrorText = document.querySelector("#youtube-shell-error-text");
const youtubeShellFallback = document.querySelector("#youtube-shell-fallback");
const youtubeApiKeyForm = document.querySelector("#youtube-api-key-form");
const youtubeApiKeyInput = document.querySelector("#youtube-api-key-input");
const youtubeApiKeyClear = document.querySelector("#youtube-api-key-clear");
const youtubeBrowserTip = document.querySelector("#youtube-browser-tip");
const searchYoutubeWrap = document.querySelector("#search-youtube-wrap");
const searchYoutubeStatus = document.querySelector("#search-youtube-status");
const searchYoutubeResults = document.querySelector("#search-youtube-results");
const searchYoutubeExternal = document.querySelector("#search-youtube-external");
const appShellEl = document.querySelector(".app-shell");
const mobileNavEl = document.querySelector(".mobile-nav");
const rightsDialog = document.querySelector("#rights-dialog");
const rightsDetails = document.querySelector("#rights-details");
const localFileInput = document.querySelector("#local-file-input");
const localDirectoryInput = document.querySelector("#local-directory-input");
const localTrackList = document.querySelector("#local-track-list");
const linkedAudioList = document.querySelector("#linked-audio-list");
const artistStreamForm = document.querySelector("#artist-stream-form");
const localAudio = document.querySelector("#local-audio");
const youtubeConnectButton = document.querySelector("#youtube-connect-button");
const youtubeDisconnectButton = document.querySelector("#youtube-disconnect-button");
const youtubeStatus = document.querySelector("#youtube-status");
const youtubeChannelHelp = document.querySelector("#youtube-channel-help");
const youtubeConnectionState = document.querySelector("#youtube-connection-state");
const youtubeLibrary = document.querySelector("#youtube-library");
const youtubePlaylistList = document.querySelector("#youtube-playlist-list");
const youtubePlaylistTracks = document.querySelector("#youtube-playlist-tracks");
const youtubeHomeSection = document.querySelector("#youtube-home-section");
const youtubeHomeRecommendations = document.querySelector("#youtube-home-recommendations");
const youtubeHomeStatus = document.querySelector("#youtube-home-status");
const headerSearchEl = document.querySelector("#header-search");
const clearSearchButton = document.querySelector("#clear-search-button");
const voiceSearchButton = document.querySelector("#voice-search-button");
const searchPlatformFilter = document.querySelector("#search-platform-filter");
const mobileSearchPlatformFilter = document.querySelector("#mobile-search-platform-filter");
const youtubeEmbedFilterPill = document.querySelector("#youtube-embed-filter-pill");
const previewFilterPill = document.querySelector("#preview-filter-pill");
const searchEmptyPrompt = document.querySelector("#search-empty-prompt");
const searchQuickChips = document.querySelector("#search-quick-chips");
const RECENT_SEARCHES_KEY = "lowkey-recent-searches-v1";
const searchResultsSection = document.querySelector("#search-results-section");
const searchResultsHeading = document.querySelector("#search-results-heading");
const searchResultsStatus = document.querySelector("#search-results-status");
const searchPlaylistResults = document.querySelector("#search-playlist-results");
const searchTrackResults = document.querySelector("#search-track-results");
const searchClearAllButton = document.querySelector("#search-clear-all");
const ENABLED_PLATFORMS_STORAGE_KEY = "lowkey-enabled-platforms-v1";
const fossToggleGrid = document.querySelector("#foss-toggle-grid");
const fossEnableAllBtn = document.querySelector("#foss-enable-all");
const fossConnectionState = document.querySelector("#foss-connection-state");
const allSearchPlatformIds = SEARCH_PLATFORMS.map((p) => p.id);
const allowedSearchPlatforms = ["all", ...allSearchPlatformIds];
const enabledPlatformIds = new Set(allSearchPlatformIds);
let activeSearchPlatform = "all";
let youtubeEmbeddableOnly = true;
let showPreviewResults = false;
let lastYoutubeFilteredBlockedCount = 0;
try {
  const savedEnabled = localStorage.getItem(ENABLED_PLATFORMS_STORAGE_KEY);
  if (savedEnabled) {
    const parsed = JSON.parse(savedEnabled);
    if (Array.isArray(parsed)) {
      enabledPlatformIds.clear();
      for (const id of parsed) {
        if (allSearchPlatformIds.includes(id)) enabledPlatformIds.add(id);
      }
    }
  }
  const savedPlatform = localStorage.getItem("lowkey-search-platform");
  if (savedPlatform && allowedSearchPlatforms.includes(savedPlatform)) {
    activeSearchPlatform = savedPlatform;
  }
  const savedEmbedOnly = localStorage.getItem("lowkey-yt-embeddable-only");
  if (savedEmbedOnly === "false" || savedEmbedOnly === "0") {
    youtubeEmbeddableOnly = false;
  }
  const savedPreview = localStorage.getItem("lowkey-show-preview-results");
  if (savedPreview) {
    showPreviewResults = false;
  }
} catch {}
function isPlatformEnabled(id) {
  return enabledPlatformIds.has(id);
}
function saveEnabledPlatforms() {
  try {
    localStorage.setItem(ENABLED_PLATFORMS_STORAGE_KEY, JSON.stringify([...enabledPlatformIds]));
  } catch {}
}
function syncYoutubeEmbedFilterUi() {
  if (youtubeEmbedFilterPill) {
    const showYtFilter = isPlatformEnabled("youtube") && (activeSearchPlatform === "all" || activeSearchPlatform === "youtube");
    youtubeEmbedFilterPill.hidden = !showYtFilter;
    youtubeEmbedFilterPill.classList.toggle("is-active", youtubeEmbeddableOnly);
    youtubeEmbedFilterPill.setAttribute("aria-pressed", String(youtubeEmbeddableOnly));
  }
  if (previewFilterPill) {
    previewFilterPill.hidden = true;
    previewFilterPill.classList.toggle("is-active", false);
    previewFilterPill.setAttribute("aria-pressed", "false");
  }
}
syncYoutubeEmbedFilterUi();
const localSearchInput = document.querySelector("#local-search-input");
const localSearchClear = document.querySelector("#local-search-clear");
const homePlaylistPanel = document.querySelector("#home-playlist-panel");
const homePlaylistEyebrow = document.querySelector("#home-playlist-eyebrow");
const homePlaylistTitle = document.querySelector("#home-playlist-title");
const homePlaylistStatus = document.querySelector("#home-playlist-status");
const homePlaylistTracks = document.querySelector("#home-playlist-tracks");
const homePlaylistCover = document.querySelector("#home-playlist-cover");
const homePlaylistAddQueueButton = document.querySelector("#home-playlist-add-queue");
const homePlaylistEditButton = document.querySelector("#home-playlist-edit");
const homePlaylistEditBar = document.querySelector("#home-playlist-edit-bar");
const homePlaylistEditName = document.querySelector("#home-playlist-edit-name");
const homePlaylistEditSource = document.querySelector("#home-playlist-edit-source");
const homePlaylistEditSave = document.querySelector("#home-playlist-edit-save");
const homePlaylistEditCancel = document.querySelector("#home-playlist-edit-cancel");
const homePlaylistPlayAllButton = document.querySelector("#home-playlist-play-all");
const homePlaylistCloseButton = document.querySelector("#home-playlist-close");
const featuredMeta = document.querySelector("#featured-meta");
const featuredArtCaption = document.querySelector(".featured .art-caption");
const featuredLabel = document.querySelector(".featured .feature-label");
const featuredTitle = document.querySelector(".featured .feature-info h2");
const featuredSubtitle = document.querySelector(".featured .feature-info p");
const featuredPlayButton = document.querySelector(".feature-play");
const recommendedEyebrow = document.querySelector("#recommended-for-you-section .eyebrow");
const homeMoodSection = document.querySelector("#home-playlist-grid")?.closest(".playlist-section");
const homeMoodEyebrow = homeMoodSection?.querySelector(".eyebrow");
const homeMoodHeading = homeMoodSection?.querySelector("h2");
const spotubeHomeEyebrow = document.querySelector("#spotube-home-section .eyebrow");
const spotubeHomePlaylistsContainer = document.querySelector("#spotube-home-playlists");
const spotubeHomeStatus = document.querySelector("#spotube-home-status");
const refreshSpotubeHomeButton = document.querySelector("#refresh-spotube-home");
const recommendedHomePlaylistsContainer = document.querySelector("#recommended-home-playlists");
const recommendedHomeStatus = document.querySelector("#recommended-home-status");
const refreshRecommendedHomeButton = document.querySelector("#refresh-recommended-home");
const customizeMixButton = document.querySelector("#customize-mix-button");
const customizeMixDialog = document.querySelector("#customize-mix-dialog");
const customizeMixForm = document.querySelector("#customize-mix-form");
const customizeMixClose = document.querySelector("#customize-mix-close");
const customizeMixTitleInput = document.querySelector("#customize-mix-title-input");
const customizeLocationSummary = document.querySelector("#customize-location-summary");
const customizeRegionalWrap = document.querySelector("#customize-regional-wrap");
const customizeRegionalChips = document.querySelector("#customize-regional-chips");
const customizeEraChips = document.querySelector("#customize-era-chips");
const customizeGenreChips = document.querySelector("#customize-genre-chips");
const customizeMoodChips = document.querySelector("#customize-mood-chips");
const customizeKeywordInput = document.querySelector("#customize-keyword-input");
const customizeKeywordAddBtn = document.querySelector("#customize-keyword-add-btn");
const customizeKeywordsList = document.querySelector("#customize-keywords-list");
const customizeClearHistoryBtn = document.querySelector("#customize-clear-history");
const settingsClearHistoryBtn = document.querySelector("#settings-clear-history");
const locationSelect = document.querySelector("#location-select");
const settingsEraSelect = document.querySelector("#settings-era-select");
const settingsRegionalStylesWrap = document.querySelector("#settings-regional-styles-wrap");
const settingsRegionalChips = document.querySelector("#settings-regional-chips");
const locationConnectionState = document.querySelector("#location-connection-state");
const locationStatus = document.querySelector("#location-status");
const locationCustomizeMixButton = document.querySelector("#location-customize-mix-button");
const discoverRegionEyebrow = document.querySelector("#discover-region-eyebrow");
const discoverRegionSubtitle = document.querySelector("#discover-region-subtitle");
const libraryRegionEyebrow = document.querySelector("#library-region-eyebrow");
const libraryRegionSubtitle = document.querySelector("#library-region-subtitle");

const locationConfigKey = "lowkey-location-prefs";
function loadLocationConfig() {
  try {
    const raw = localStorage.getItem(locationConfigKey);
    if (!raw) return { location: "global", regionalStyles: [], eraStyle: "all" };
    const parsed = JSON.parse(raw);
    const loc = parsed?.location && regionalPresetCatalog[parsed.location] ? parsed.location : "global";
    const styles = Array.isArray(parsed?.regionalStyles) ? parsed.regionalStyles.filter((s) => typeof s === "string") : [];
    const era = ["all", "90s", "2000s", "modern"].includes(parsed?.eraStyle) ? parsed.eraStyle : "all";
    return { location: loc, regionalStyles: styles, eraStyle: era };
  } catch {
    return { location: "global", regionalStyles: [], eraStyle: "all" };
  }
}
const locationConfig = loadLocationConfig();
function saveLocationConfig() {
  try {
    localStorage.setItem(locationConfigKey, JSON.stringify(locationConfig));
  } catch (error) {
    console.error("Lowkey could not save location preferences:", error);
  }
}
const spotubeProviderSelect = document.querySelector("#spotube-provider-select");
const spotubeBridgeForm = document.querySelector("#spotube-bridge-form");
const spotubeBridgeUrlInput = document.querySelector("#spotube-bridge-url");
const spotubeJamendoForm = document.querySelector("#spotube-jamendo-form");
const spotubeJamendoInput = document.querySelector("#spotube-jamendo-input");
const spotubeJamendoClear = document.querySelector("#spotube-jamendo-clear");
const spotubeConnectionState = document.querySelector("#spotube-connection-state");
const spotubeStatus = document.querySelector("#spotube-status");
const offlineTrackList = document.querySelector("#offline-track-list");
const offlineCountPill = document.querySelector("#offline-count-pill");
const expandedDownloadButton = document.querySelector("#expanded-download-button");
const expandedRightsButton = document.querySelector("#expanded-rights-button");
const expandedQueuePanel = document.querySelector("#expanded-queue-panel");
const expandedQueueCount = document.querySelector("#expanded-queue-count");
const expandedQueueClearButton = document.querySelector("#expanded-queue-clear");
const expandedQueueList = document.querySelector("#expanded-queue-list");
const playerBar = document.querySelector(".player-bar");
const youtubeClientId = "592288554366-vgnlnto3k0kioq3c3chk6a7l7h5sdg83.apps.googleusercontent.com";
const youtubeApiKeyStorageKey = "lowkey-youtube-api-key";
let youtubeApiKey = "";
try {
  youtubeApiKey = (localStorage.getItem(youtubeApiKeyStorageKey) || "").trim();
} catch {
  youtubeApiKey = "";
}
let youtubeAccessToken = null;
let youtubeTokenClient = null;
let youtubePlaylists = [];
let youtubeItems = [];
let youtubeCurrentPlaylist = null;
let youtubeRecommendedPlaylists = [];
const youtubeVideoMetadata = new Map();
let youtubeCreditsRequestId = 0;
try {
  localStorage.removeItem("lowkey-youtube-client-id");
} catch (error) {
  console.error("Lowkey could not remove the obsolete per-user YouTube Client ID:", error);
}
let installPrompt;

function renderThemeSwatches(activeId) {
  if (!themeSwatchGrid) return;
  if (!themeSwatchGrid.childElementCount) {
    themeSwatchGrid.innerHTML = THEME_ORDER.map((id) => {
      const preset = THEME_PRESETS[id];
      return `
        <button class="theme-swatch-card" type="button" data-theme-choice="${escapeHtml(preset.id)}" aria-pressed="false">
          <span class="theme-swatch-dots" aria-hidden="true">
            <i style="background:${escapeHtml(preset.swatches[0])}"></i>
            <i style="background:${escapeHtml(preset.swatches[1])}"></i>
            <i style="background:${escapeHtml(preset.swatches[2])}"></i>
          </span>
          <span class="theme-swatch-copy">
            <strong>${escapeHtml(preset.label)}</strong>
            <small>${preset.mode === "light" ? "Light" : "Dark"}</small>
          </span>
        </button>`;
    }).join("");
  }
  themeSwatchGrid.querySelectorAll("[data-theme-choice]").forEach((btn) => {
    const selected = btn.dataset.themeChoice === activeId;
    btn.classList.toggle("is-active", selected);
    btn.setAttribute("aria-pressed", String(selected));
  });
}

function saveAndApplyTheme(themeId, { announce = false } = {}) {
  const preset = THEME_PRESETS[themeId] || THEME_PRESETS.dark;
  applyTheme(preset.id);
  try {
    localStorage.setItem("lowkey-theme", preset.id);
  } catch (error) {
    console.error("Lowkey could not save the theme preference:", error);
  }
  if (announce) {
    showToast(`Theme: ${preset.label}`);
  }
}

function applyTheme(theme) {
  const preset = THEME_PRESETS[theme] || THEME_PRESETS.dark;
  const idx = THEME_ORDER.indexOf(preset.id);
  const nextPreset = THEME_PRESETS[THEME_ORDER[(idx + 1) % THEME_ORDER.length]];
  document.body.dataset.theme = preset.id;
  document.body.dataset.themeMode = preset.mode;
  if (themeSettingValue) themeSettingValue.textContent = preset.label;
  renderThemeSwatches(preset.id);
  if (themeToggle) {
    themeToggle.setAttribute("aria-label", `Switch theme (${preset.label} → ${nextPreset.label})`);
    themeToggle.title = `Theme: ${preset.label} (click for ${nextPreset.label})`;
    const icon = themeToggle.querySelector(".theme-toggle-icon");
    if (icon) icon.textContent = preset.mode === "light" ? "☾" : "☼";
  }
  const metaTheme = document.querySelector('meta[name="theme-color"]');
  if (metaTheme) metaTheme.content = preset.themeColor;
}

let savedTheme = "dark";
try {
  savedTheme = localStorage.getItem("lowkey-theme") || "dark";
} catch (error) {
  console.error("Lowkey could not read the saved theme preference:", error);
}
applyTheme(savedTheme);

themeToggle?.addEventListener("click", () => {
  const currentId = THEME_PRESETS[document.body.dataset.theme] ? document.body.dataset.theme : "dark";
  const nextId = THEME_ORDER[(THEME_ORDER.indexOf(currentId) + 1) % THEME_ORDER.length];
  saveAndApplyTheme(nextId, { announce: true });
});

themeSwatchGrid?.addEventListener("click", (event) => {
  const card = event.target.closest("[data-theme-choice]");
  if (!card) return;
  saveAndApplyTheme(card.dataset.themeChoice);
});

function getLocalSearchFilter() {
  return localSearchInput?.value || "";
}

let activeDeletePlaylistName = "";
let suppressNextPlaylistClickFor = "";

function buildPlaylistCardsHtml(visible) {
  return visible.length
    ? visible.map((playlist, index) => {
      const deleteReady = activeDeletePlaylistName === playlist.name;
      return `
      <div class="playlist-card${deleteReady ? " is-delete-ready" : ""}" role="button" tabindex="0" data-playlist="${escapeHtml(playlist.name)}">
        <button class="card-delete-btn" type="button" data-delete-playlist="${escapeHtml(playlist.name)}" aria-label="Delete playlist ${escapeHtml(playlist.name)}" title="Delete playlist"><span class="card-delete-cross" aria-hidden="true">×</span><span>Delete</span></button>
        ${buildPlaylistArtHtml(playlist, index)}
        <span class="card-copy"><strong>${escapeHtml(playlist.name)}</strong><small>${escapeHtml(playlist.count)}</small></span>
        <span class="card-play" aria-label="Play ${escapeHtml(playlist.name)}">▶</span>
      </div>`;
    }).join("")
    : '<div class="empty-state">No playlists match that search.</div>';
}

function renderPlaylists(filter = "") {
  const query = filter.trim().toLowerCase();
  const visible = playlists.filter((playlist) => playlist.name.toLowerCase().includes(query));
  const homeVisible = locationConfig.location !== "global"
    ? visible.filter((playlist) => !playlist.userCreated)
    : visible;
  const homeGrid = playlistGrids[0];
  const libraryGrid = playlistGrids[1];
  if (homeGrid) homeGrid.innerHTML = buildPlaylistCardsHtml(homeVisible);
  if (libraryGrid) libraryGrid.innerHTML = buildPlaylistCardsHtml(visible);
  sidebarPlaylists.innerHTML = playlists.map((playlist, index) => {
    const thumbStyle = resolvePlaylistThumbStyle(playlist, index);
    const collageKey = getPlaylistCollageKey(playlist);
    const covers = getCachedCollageUrls(playlist);
    const deleteReady = activeDeletePlaylistName === playlist.name;
    return `<div class="playlist-link-item${deleteReady ? " is-delete-ready" : ""}" data-playlist-sidebar="${escapeHtml(playlist.name)}"><a class="playlist-link" href="#library" data-playlist="${escapeHtml(playlist.name)}"><span class="playlist-thumb ${escapeHtml(playlist.color)}" data-collage-key="${escapeHtml(collageKey)}">${buildFunkyThumbSvg(thumbStyle, playlist.name)}${buildCollageTilesHtml(covers, true)}</span><span>${escapeHtml(playlist.name)}</span></a><button class="playlist-link-delete" type="button" data-delete-playlist="${escapeHtml(playlist.name)}" aria-label="Delete playlist ${escapeHtml(playlist.name)}" title="Delete playlist">×</button></div>`;
  }).join("");
  observePendingCollages();
}

function renderTracks(filter = "") {
  if (!trackList) return;
  const query = filter.trim().toLowerCase();
  const visible = tracks.map((track, index) => ({ ...track, index })).filter((track) =>
    `${track.title} ${track.artist} ${track.album}`.toLowerCase().includes(query)
  );
  trackList.innerHTML = visible.length
    ? visible.map((track, row) => {
      const savedOffline = Boolean(findOfflineTrack(track));
      const isDownloading = downloadingTrackKeys.has(offlineTrackKey(track));
      return `
      <div class="track-row${currentSource === "demo" && track.index === currentTrack ? " is-playing" : ""}" role="listitem" data-index="${track.index}" data-position="${row + 1}">
        <span class="track-number">${currentSource === "demo" && track.index === currentTrack && playing ? "♫" : String(row + 1).padStart(2, "0")}</span>
        <span class="track-cover" style="background:${track.color}">${track.symbol}</span>
        <span class="track-title"><strong>${escapeHtml(track.title)}</strong><small>${escapeHtml(track.artist)}</small></span>
        <span class="track-album">${escapeHtml(track.album)}</span>
        <span class="track-duration">${track.duration}</span>
        <button class="track-like" type="button" aria-label="Like ${escapeHtml(track.title)}">♡</button>
        <button class="track-action-btn track-queue-add" type="button" data-discover-queue="${track.index}" aria-label="Add ${escapeHtml(track.title)} to queue" title="Add to queue">＋</button>
        <button class="track-action-btn track-download${savedOffline ? " is-saved" : ""}" type="button" data-discover-download="${track.index}" ${isDownloading ? "disabled" : ""} aria-label="${savedOffline ? "Saved offline" : "Download for offline"}: ${escapeHtml(track.title)}" title="${savedOffline ? "Saved in Local → Offline downloads" : "Save for offline listening"}">${isDownloading ? "…" : (savedOffline ? "✓" : "↓")}</button>
        <button class="track-details" type="button" aria-label="Credits and rights for ${escapeHtml(track.title)}" title="Credits and rights">i</button>
      </div>`;
    }).join("")
    : '<div class="empty-state">No tracks found. Try another search.</div>';
}

function isAudioFile(fileName, mimeType = "") {
  return mimeType.startsWith("audio/") || /\.(mp3|m4a|aac|wav|ogg|oga|flac|opus|aiff|aif|weba)$/i.test(fileName);
}

function openMusicFolderDatabase() {
  if (musicFolderDatabase) return musicFolderDatabase;
  musicFolderDatabase = new Promise((resolve, reject) => {
    const request = indexedDB.open("lowkey-local-library", 2);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains("folders")) {
        db.createObjectStore("folders", { keyPath: "id" });
      }
      if (!db.objectStoreNames.contains("offlineTracks")) {
        db.createObjectStore("offlineTracks", { keyPath: "offlineId" });
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error("Could not open the local music library."));
  });
  return musicFolderDatabase;
}

function offlineTrackKey(track) {
  if (!track) return "";
  if (track.offlineId) return track.offlineId;
  if (track.id && track.provider) return `${track.provider}:${track.id}`;
  return `${(track.title || "").trim().toLowerCase()}::${(track.artist || "").trim().toLowerCase()}`;
}

function findOfflineTrack(track) {
  if (!track) return null;
  const key = offlineTrackKey(track);
  return offlineTracks.find((item) => item.offlineId === key || (
    item.title?.toLowerCase() === track.title?.toLowerCase()
    && item.artist?.toLowerCase() === track.artist?.toLowerCase()
  )) || null;
}

function renderOfflineTracks(filter = getLocalSearchFilter()) {
  const query = filter.trim().toLowerCase();
  const visible = offlineTracks
    .map((track, index) => ({ ...track, index }))
    .filter((track) => `${track.title} ${track.artist} ${track.album || ""}`.toLowerCase().includes(query));

  if (offlineCountPill) {
    offlineCountPill.textContent = `${offlineTracks.length} saved`;
  }
  if (!offlineTrackList) return;
  if (!offlineTracks.length) {
    offlineTrackList.innerHTML = '<div class="empty-state">No offline downloads yet. Click ↓ on any track or in the full player to save it here.</div>';
    return;
  }
  if (!visible.length) {
    offlineTrackList.innerHTML = '<div class="empty-state">No offline downloads match that search.</div>';
    return;
  }

  const activeSpotubeTrack = currentSource === "spotube" ? spotubeQueue[currentSpotubeIndex] : null;
  offlineTrackList.innerHTML = visible.map((track) => {
    const active = currentSource === "spotube" && isSameSpotubeTrack(activeSpotubeTrack, track);
    return `
      <div class="local-track-row offline-track-row${active ? " is-playing" : ""}" role="listitem" data-offline-index="${track.index}">
        <span class="local-track-icon" aria-hidden="true">${active && playing ? "♫" : "↓"}</span>
        <span class="local-track-copy"><strong>${escapeHtml(track.title)}</strong><small>${escapeHtml(track.artist)} · ${formatBytes(track.sizeBytes)} · Offline</small></span>
        <span class="local-track-duration">${escapeHtml(track.duration || formatDuration(track.durationSeconds))}</span>
        <button class="local-track-play" type="button" aria-label="${active && playing ? "Pause" : "Play"} ${escapeHtml(track.title)}">${playbackButtonIconHtml(active && playing)}</button>
        <button class="track-action-btn" type="button" data-offline-queue="${track.index}" aria-label="Add ${escapeHtml(track.title)} to queue" title="Add to queue">＋</button>
        <button class="track-action-btn" type="button" data-offline-export="${track.index}" aria-label="Export ${escapeHtml(track.title)} audio file" title="Save file to device">⤓</button>
        <button class="local-track-remove" type="button" data-offline-remove="${track.index}" aria-label="Delete ${escapeHtml(track.title)} from offline downloads" title="Remove offline download">×</button>
      </div>`;
  }).join("");
}

async function loadOfflineTracks() {
  if (!window.indexedDB) return;
  try {
    const database = await openMusicFolderDatabase();
    const records = await new Promise((resolve, reject) => {
      const request = database.transaction("offlineTracks", "readonly")
        .objectStore("offlineTracks")
        .getAll();
      request.onsuccess = () => resolve(Array.isArray(request.result) ? request.result : []);
      request.onerror = () => reject(request.error || new Error("Could not load offline downloads."));
    });
    for (const existing of offlineTracks) {
      if (existing.objectUrl) URL.revokeObjectURL(existing.objectUrl);
    }
    offlineTracks.length = 0;
    records
      .sort((a, b) => (b.savedAt || 0) - (a.savedAt || 0))
      .forEach((record) => {
        if (!(record?.blob instanceof Blob)) return;
        const objectUrl = URL.createObjectURL(record.blob);
        offlineTracks.push({
          ...record,
          objectUrl,
          streamUrl: objectUrl,
          streamKind: "Offline"
        });
      });
    renderOfflineTracks();
    renderTracks();
    refreshDownloadButtonsUi();
  } catch (error) {
    console.error("Lowkey could not restore offline downloads:", error);
  }
}

function refreshDownloadButtonsUi() {
  renderTracks();
  if (lastSearchTracks.length) renderSpotubeTrackRows(searchTrackResults, lastSearchTracks, "search");
  if (homePanelTracks.length) renderHomePanelTracks();
  renderExpandedQueue();
  syncExpandedPlayerActions();
}

async function saveTrackOffline(track) {
  if (!track) return null;
  if (track.videoId || track.kind === "youtube" || (currentSource === "youtube" && track === getCurrentActiveTrack())) {
    showToast("YouTube videos cannot be downloaded for offline audio playback.");
    return null;
  }

  let resolvedTrack = track;
  if (!resolvedTrack.streamUrl && !resolvedTrack.objectUrl && !resolvedTrack.file) {
    resolvedTrack = await ensureDiscoverTrackResolved(track);
    if (!resolvedTrack?.streamUrl) {
      showToast("No downloadable stream found for this track.");
      return null;
    }
  }

  const existing = findOfflineTrack(resolvedTrack);
  if (existing) {
    showToast(`“${resolvedTrack.title}” is already saved in Local → Offline downloads.`);
    return existing;
  }

  const key = offlineTrackKey(resolvedTrack);
  if (downloadingTrackKeys.has(key)) return null;
  downloadingTrackKeys.add(key);
  refreshDownloadButtonsUi();
  showToast(`Downloading “${resolvedTrack.title}” for offline playback…`);

  try {
    let blob;
    if (resolvedTrack.file instanceof Blob) {
      blob = resolvedTrack.file;
    } else {
      const downloadUrl = resolvedTrack.objectUrl || safeExternalUrl(resolvedTrack.streamUrl, true);
      if (!downloadUrl) throw new Error("This track has no downloadable audio URL.");
      const signal = typeof AbortSignal !== "undefined" && typeof AbortSignal.timeout === "function"
        ? AbortSignal.timeout(45000)
        : undefined;
      const response = await fetch(downloadUrl, { signal });
      if (!response.ok) throw new Error(`Download failed (HTTP ${response.status}).`);
      blob = await response.blob();
      if (!blob || blob.size === 0) throw new Error("Downloaded audio file was empty.");
    }

    const record = {
      offlineId: key,
      id: resolvedTrack.id || key,
      title: resolvedTrack.title || "Untitled track",
      artist: resolvedTrack.artist || "Unknown artist",
      album: resolvedTrack.album || "Offline download",
      duration: resolvedTrack.duration || formatDuration(resolvedTrack.durationSeconds),
      durationSeconds: Number.isFinite(resolvedTrack.durationSeconds) ? resolvedTrack.durationSeconds : NaN,
      artworkUrl: safeExternalUrl(resolvedTrack.artworkUrl) || null,
      color: resolvedTrack.color || spotubeTrackColors[offlineTracks.length % spotubeTrackColors.length],
      provider: resolvedTrack.provider || "Spotube Offline",
      sourceUrl: safeExternalUrl(resolvedTrack.sourceUrl) || null,
      licenseName: resolvedTrack.licenseName || "Saved for offline playback",
      rightsHolder: resolvedTrack.rightsHolder || resolvedTrack.artist || null,
      mimeType: blob.type || "audio/mpeg",
      sizeBytes: blob.size,
      savedAt: Date.now(),
      blob
    };

    const database = await openMusicFolderDatabase();
    await new Promise((resolve, reject) => {
      const transaction = database.transaction("offlineTracks", "readwrite");
      transaction.objectStore("offlineTracks").put(record);
      transaction.oncomplete = resolve;
      transaction.onerror = () => reject(transaction.error || new Error("Could not save track offline."));
      transaction.onabort = () => reject(transaction.error || new Error("Saving offline track was cancelled."));
    });

    const objectUrl = URL.createObjectURL(blob);
    const savedItem = {
      ...record,
      objectUrl,
      streamUrl: objectUrl,
      streamKind: "Offline"
    };
    offlineTracks.unshift(savedItem);
    renderOfflineTracks();
    showToast(`Saved “${savedItem.title}” to Local → Offline downloads.`);
    return savedItem;
  } catch (error) {
    console.error("Lowkey could not save track offline:", error);
    showToast(error.message || "Could not download this track for offline listening.");
    return null;
  } finally {
    downloadingTrackKeys.delete(key);
    refreshDownloadButtonsUi();
  }
}

async function deleteOfflineTrack(offlineId) {
  const idx = offlineTracks.findIndex((item) => item.offlineId === offlineId);
  if (idx < 0) return;
  const [removed] = offlineTracks.splice(idx, 1);
  if (currentSource === "spotube" && isSameSpotubeTrack(spotubeQueue[currentSpotubeIndex], removed)) {
    localAudio.pause();
    localAudio.removeAttribute("src");
    localAudio.load();
    if (spotubeQueue === offlineTracks) {
      if (offlineTracks.length) {
        const nextIdx = Math.min(idx, offlineTracks.length - 1);
        playSpotubeTrack(offlineTracks, nextIdx, { type: "offline" });
      } else {
        currentSpotubeIndex = -1;
        setTrack(0);
      }
    } else {
      updatePlayButton(false);
    }
  } else if (currentSource === "spotube" && spotubeQueue === offlineTracks && idx < currentSpotubeIndex) {
    currentSpotubeIndex -= 1;
  }
  if (removed?.objectUrl) URL.revokeObjectURL(removed.objectUrl);
  try {
    const database = await openMusicFolderDatabase();
    await new Promise((resolve, reject) => {
      const transaction = database.transaction("offlineTracks", "readwrite");
      transaction.objectStore("offlineTracks").delete(offlineId);
      transaction.oncomplete = resolve;
      transaction.onerror = () => reject(transaction.error || new Error("Could not delete offline download."));
    });
  } catch (error) {
    console.error("Lowkey could not remove offline track from IndexedDB:", error);
  }
  renderOfflineTracks();
  refreshDownloadButtonsUi();
  showToast(`Removed “${removed.title}” from offline downloads.`);
}

function exportOfflineTrack(track) {
  if (!track?.objectUrl) return;
  const ext = track.mimeType?.includes("mp4") || track.mimeType?.includes("m4a") || track.mimeType?.includes("aac")
    ? "m4a"
    : track.mimeType?.includes("ogg")
      ? "ogg"
      : track.mimeType?.includes("wav")
        ? "wav"
        : "mp3";
  const safeName = `${track.artist || "Lowkey"} - ${track.title || "track"}`.replace(/[<>:"/\\|?*]+/g, "_");
  const anchor = document.createElement("a");
  anchor.href = track.objectUrl;
  anchor.download = `${safeName}.${ext}`;
  document.body.append(anchor);
  anchor.click();
  anchor.remove();
}

async function storeMusicFolder(handle) {
  const database = await openMusicFolderDatabase();
  await new Promise((resolve, reject) => {
    const transaction = database.transaction("folders", "readwrite");
    transaction.objectStore("folders").put({ id: "selected-music-folder", handle });
    transaction.oncomplete = resolve;
    transaction.onerror = () => reject(transaction.error || new Error("Could not save the selected folder."));
    transaction.onabort = () => reject(transaction.error || new Error("Saving the selected folder was cancelled."));
  });
}

async function loadMusicFolder() {
  const database = await openMusicFolderDatabase();
  return new Promise((resolve, reject) => {
    const request = database.transaction("folders", "readonly")
      .objectStore("folders")
      .get("selected-music-folder");
    request.onsuccess = () => resolve(request.result?.handle || null);
    request.onerror = () => reject(request.error || new Error("Could not restore the selected folder."));
  });
}

function updateFolderControls(handle, status, displayName = handle?.name) {
  document.querySelector("#local-folder-name").textContent = displayName || "Choose a music folder";
  document.querySelector("#local-folder-status").textContent = status;
  document.querySelector("#import-local-button").disabled = !handle;
  document.querySelector("#scan-folder-button").disabled = !handle;
}

function clearLocalTracks() {
  if (currentSource === "local" && currentLocalIndex >= 0) {
    localAudio.pause();
    localAudio.removeAttribute("src");
    localAudio.load();
    currentSource = "demo";
    currentLocalIndex = -1;
    currentStreamIndex = -1;
    setTrack(0);
    updatePlayButton(false);
  }
  for (const track of localTracks) URL.revokeObjectURL(track.url);
  localTracks.length = 0;
}

async function* walkAudioFiles(directoryHandle, parentPath = "") {
  for await (const entry of directoryHandle.values()) {
    const relativePath = parentPath ? `${parentPath}/${entry.name}` : entry.name;
    if (entry.kind === "directory") {
      yield* walkAudioFiles(entry, relativePath);
    } else if (entry.kind === "file" && isAudioFile(entry.name)) {
      const file = await entry.getFile();
      yield { file, handle: entry, path: relativePath };
    }
  }
}

async function scanMusicFolder() {
  if (!musicFolderHandle) return;
  const permission = await musicFolderHandle.queryPermission({ mode: "readwrite" });
  if (permission !== "granted") {
    updateFolderControls(musicFolderHandle, "Folder access needs to be reconnected. Choose the folder again to grant access.");
    showToast("Choose the music folder again to reconnect it.");
    return;
  }

  updateFolderControls(musicFolderHandle, `Scanning “${musicFolderHandle.name}”…`);
  try {
    const foundTracks = [];
    for await (const result of walkAudioFiles(musicFolderHandle)) foundTracks.push(result);
    clearLocalTracks();
    const colors = ["linear-gradient(140deg,#d9ba84,#6c8165 58%,#2b463d)", "linear-gradient(150deg,#abc8d0,#698d9c 47%,#394d63)", "linear-gradient(135deg,#d88e87,#e9b69a 45%,#68735a)", "linear-gradient(140deg,#71749e,#aaa5ba 48%,#54475f)"];
    foundTracks.forEach(({ file, handle, path }, index) => {
      localTracks.push({
        file,
        handle,
        path,
        url: URL.createObjectURL(file),
        title: file.name.replace(/\.[^.]+$/, "") || file.name,
        duration: NaN,
        color: colors[index % colors.length]
      });
    });
    renderLocalTracks();
    const count = foundTracks.length;
    updateFolderControls(musicFolderHandle, `${count} ${count === 1 ? "audio file" : "audio files"} found in “${musicFolderHandle.name}”. Imported music is copied into this folder.`);
  } catch (error) {
    console.error("Lowkey could not scan the selected music folder:", error);
    updateFolderControls(musicFolderHandle, "Could not scan this folder. Check access and try again.");
    showToast("Couldn't scan this folder. Please reconnect it and try again.");
  }
}

async function chooseMusicFolder() {
  if (!window.showDirectoryPicker) {
    localDirectoryInput.click();
    return;
  }
  try {
    musicFolderHandle = await window.showDirectoryPicker({ id: "lowkey-music-folder", mode: "readwrite" });
    await storeMusicFolder(musicFolderHandle);
    await scanMusicFolder();
  } catch (error) {
    if (error.name === "AbortError") return;
    console.error("Lowkey could not open the selected music folder:", error);
    showToast("Couldn't open that folder. Try choosing it again.");
  }
}

async function restoreMusicFolder() {
  if (!window.showDirectoryPicker || !window.indexedDB) {
    updateFolderControls(null, "This browser can play files you select, but persistent folder access and importing into folders aren't supported here. Try a Chromium browser over HTTPS.");
    return;
  }
  try {
    musicFolderHandle = await loadMusicFolder();
    if (!musicFolderHandle) return;
    const permission = await musicFolderHandle.queryPermission({ mode: "readwrite" });
    if (permission === "granted") {
      await scanMusicFolder();
    } else {
      updateFolderControls(musicFolderHandle, `Saved folder: “${musicFolderHandle.name}”. Choose it again to grant access and scan its music.`);
    }
  } catch (error) {
    console.error("Lowkey could not restore the music folder:", error);
    updateFolderControls(null, "Couldn't restore the saved folder. Choose it again to continue.");
  }
}

function addSessionFiles(files) {
  const acceptedFiles = files.filter((file) => isAudioFile(file.name, file.type));
  if (acceptedFiles.length !== files.length) showToast("Some selected files aren't recognized as audio.");
  const colors = ["linear-gradient(140deg,#d9ba84,#6c8165 58%,#2b463d)", "linear-gradient(150deg,#abc8d0,#698d9c 47%,#394d63)", "linear-gradient(135deg,#d88e87,#e9b69a 45%,#68735a)", "linear-gradient(140deg,#71749e,#aaa5ba 48%,#54475f)"];
  acceptedFiles.forEach((file, index) => {
    const path = file.webkitRelativePath || file.name;
    if (localTracks.some((track) => track.path.toLowerCase() === path.toLowerCase())) return;
    localTracks.push({
      file,
      path,
      url: URL.createObjectURL(file),
      title: file.name.replace(/\.[^.]+$/, "") || file.name,
      duration: NaN,
      color: colors[localTracks.length % colors.length]
    });
  });
  renderLocalTracks();
  if (acceptedFiles.length) showToast(`${acceptedFiles.length} ${acceptedFiles.length === 1 ? "track" : "tracks"} added for this session.`);
}

async function importFilesToMusicFolder() {
  if (!musicFolderHandle) {
    showToast("Choose a music folder first.");
    return;
  }
  if (!window.showOpenFilePicker) {
    localFileInput.click();
    return;
  }
  try {
    const permission = await musicFolderHandle.requestPermission({ mode: "readwrite" });
    if (permission !== "granted") {
      showToast("Folder write access was not granted.");
      return;
    }
    const fileHandles = await window.showOpenFilePicker({
      multiple: true,
      types: [{ description: "Audio files", accept: { "audio/*": [".mp3", ".m4a", ".aac", ".wav", ".ogg", ".oga", ".flac", ".opus", ".aiff", ".aif", ".weba"] } }]
    });
    let imported = 0;
    for (const fileHandle of fileHandles) {
      const file = await fileHandle.getFile();
      if (!isAudioFile(file.name, file.type)) continue;
      const nameParts = file.name.match(/^(.*?)(\.[^.]+)?$/);
      const baseName = nameParts?.[1] || file.name;
      const extension = nameParts?.[2] || "";
      let destinationName = file.name;
      let suffix = 2;
      while (true) {
        try {
          await musicFolderHandle.getFileHandle(destinationName);
          destinationName = `${baseName} (${suffix})${extension}`;
          suffix += 1;
        } catch (error) {
          if (error.name !== "NotFoundError") throw error;
          break;
        }
      }
      const destination = await musicFolderHandle.getFileHandle(destinationName, { create: true });
      const writable = await destination.createWritable();
      await writable.write(file);
      await writable.close();
      imported += 1;
    }
    await scanMusicFolder();
    showToast(`${imported} ${imported === 1 ? "track" : "tracks"} copied into “${musicFolderHandle.name}”.`);
  } catch (error) {
    if (error.name === "AbortError") return;
    console.error("Lowkey could not import music into the selected folder:", error);
    showToast("Couldn't import music into that folder.");
  }
}

function renderLocalTracks(filter = getLocalSearchFilter()) {
  const query = filter.trim().toLowerCase();
  const visible = localTracks
    .map((track, index) => ({ ...track, index }))
    .filter((track) => `${track.title} ${track.path || ""}`.toLowerCase().includes(query));

  if (!localTracks.length) {
    localTrackList.innerHTML = '<div class="local-empty-state"><span class="local-empty-icon">♫</span><strong>Your local library starts here</strong><span>Choose a folder to find music stored on your device.</span></div>';
    return;
  }
  if (!visible.length) {
    localTrackList.innerHTML = '<div class="empty-state">No local tracks match that search.</div>';
    return;
  }

  localTrackList.innerHTML = visible.map((track) => `
    <div class="local-track-row${currentSource === "local" && currentLocalIndex === track.index ? " is-playing" : ""}" role="listitem" data-local-index="${track.index}">
      <span class="local-track-icon" aria-hidden="true">${currentSource === "local" && currentLocalIndex === track.index && playing ? "♫" : "♪"}</span>
      <span class="local-track-copy"><strong>${escapeHtml(track.title)}</strong><small>${formatBytes(track.file.size)} · ${escapeHtml(track.path || track.file.name)}</small></span>
      <span class="local-track-duration">${formatDuration(track.duration)}</span>
      <button class="local-track-play" type="button" aria-label="${currentSource === "local" && currentLocalIndex === track.index && playing ? "Pause" : "Play"} ${escapeHtml(track.title)}">${playbackButtonIconHtml(currentSource === "local" && currentLocalIndex === track.index && playing)}</button>
      <button class="track-action-btn" type="button" data-local-queue="${track.index}" aria-label="Add ${escapeHtml(track.title)} to queue" title="Add to queue">＋</button>
      <button class="local-track-remove" type="button" aria-label="Remove ${escapeHtml(track.title)} from this session" title="Remove from this session">×</button>
    </div>`).join("");
}

function renderLinkedAudioTracks(filter = getLocalSearchFilter()) {
  const query = filter.trim().toLowerCase();
  const visible = streamTracks
    .map((track, index) => ({ ...track, index }))
    .filter((track) => `${track.title} ${track.artist}`.toLowerCase().includes(query));
  if (!streamTracks.length) {
    linkedAudioList.innerHTML = '<div class="empty-state">No direct audio streams added for this session.</div>';
    return;
  }
  linkedAudioList.innerHTML = visible.length
    ? visible.map((track) => {
      const active = currentSource === "local" && currentStreamIndex === track.index;
      return `
        <div class="local-track-row linked-audio-row${active ? " is-playing" : ""}" role="listitem" data-stream-index="${track.index}">
          <span class="local-track-icon" aria-hidden="true">${active && playing ? "♫" : "↗"}</span>
          <span class="local-track-copy"><strong>${escapeHtml(track.title)}</strong><small>${escapeHtml(track.artist)} · Direct stream</small></span>
          <span class="local-track-duration">${formatDuration(track.duration)}</span>
          <button class="local-track-play" type="button" aria-label="${active && playing ? "Pause" : "Play"} ${escapeHtml(track.title)}">${playbackButtonIconHtml(active && playing)}</button>
          <button class="local-track-details" type="button" data-stream-details aria-label="Credits and rights for ${escapeHtml(track.title)}" title="Credits and rights">i</button>
          <button class="local-track-remove" type="button" aria-label="Remove ${escapeHtml(track.title)} from this session" title="Remove from this session">×</button>
        </div>`;
    }).join("")
    : '<div class="empty-state">No direct audio streams match that search.</div>';
}

const playerCurrentTimeLabels = document.querySelectorAll(".player-current-time");
const playerDurationLabels = document.querySelectorAll(".player-duration");
const playerProgressRanges = document.querySelectorAll(".player-progress");
let lastRenderedProgressKey = "";

function updatePlayerProgress() {
  let currentTime = 0;
  let duration = NaN;
  if (currentSource === "youtube" && youtubePlayerReady && youtubePlayer) {
    currentTime = youtubePlayer.getCurrentTime();
    duration = youtubePlayer.getDuration();
  } else if (currentSource === "local" || currentSource === "spotube") {
    currentTime = localAudio.currentTime;
    duration = localAudio.duration;
  } else {
    return;
  }
  const hasDuration = Number.isFinite(duration) && duration > 0;
  const formattedCurrent = formatDuration(currentTime);
  const formattedDuration = hasDuration ? formatDuration(duration) : "--:--";
  const progressValue = hasDuration ? String(Math.round((currentTime / duration) * 100)) : "0";
  const nextKey = `${formattedCurrent}|${formattedDuration}|${progressValue}|${hasDuration}`;
  if (nextKey !== lastRenderedProgressKey) {
    lastRenderedProgressKey = nextKey;
    playerCurrentTimeLabels.forEach((label) => {
      if (label.textContent !== formattedCurrent) label.textContent = formattedCurrent;
    });
    playerDurationLabels.forEach((label) => {
      if (label.textContent !== formattedDuration) label.textContent = formattedDuration;
    });
    playerProgressRanges.forEach((range) => {
      if (range.value !== progressValue) range.value = progressValue;
      range.disabled = !hasDuration;
    });
  }
  updateMediaSessionPosition(currentTime, duration);
}

function stopPlaybackProgressUpdates() {
  if (playbackFrame === null) return;
  cancelAnimationFrame(playbackFrame);
  playbackFrame = null;
}

function schedulePlaybackProgressUpdate() {
  if (playbackFrame !== null || !playing || document.hidden) return;
  playbackFrame = requestAnimationFrame((timestamp) => {
    playbackFrame = null;
    if (!playing || document.hidden) return;
    if (timestamp - lastProgressUpdate >= 250) {
      updatePlayerProgress();
      lastProgressUpdate = timestamp;
    }
    schedulePlaybackProgressUpdate();
  });
}

function updateMediaSessionPosition(currentTime, duration) {
  const mediaSession = navigator.mediaSession;
  if (!mediaSession || typeof mediaSession.setPositionState !== "function" || !Number.isFinite(duration) || duration <= 0) return;
  try {
    mediaSession.setPositionState({
      duration,
      playbackRate: (currentSource === "local" || currentSource === "spotube") ? localAudio.playbackRate : 1,
      position: Math.min(Math.max(currentTime, 0), duration)
    });
  } catch (error) {
    console.warn("Lowkey could not update media session position:", error);
  }
}

function updateMediaSessionMetadata() {
  const mediaSession = navigator.mediaSession;
  if (!mediaSession || typeof MediaMetadata !== "function") return;
  try {
    const activeSpotube = currentSource === "spotube" ? spotubeQueue[currentSpotubeIndex] : null;
    const artUrl = safeExternalUrl(activeSpotube?.artworkUrl);
    const artwork = artUrl
      ? [{ src: artUrl, sizes: "300x300", type: "image/jpeg" }]
      : [{ src: "./app-icon.svg", sizes: "any", type: "image/svg+xml" }];
    mediaSession.metadata = new MediaMetadata({
      title: document.querySelector("#expanded-player-title").textContent,
      artist: document.querySelector("#expanded-player-artist").textContent,
      album: activeSpotube
        ? (activeSpotube.album || "Spotube")
        : currentSource === "youtube"
          ? (activeYoutubeItem?.channelTitle || "YouTube")
          : currentSource === "local"
            ? (currentStreamIndex >= 0 ? "Artist-submitted stream" : "Local music")
            : "Lowkey",
      artwork
    });
  } catch (error) {
    console.warn("Lowkey could not update media session metadata:", error);
  }
}

function setMediaSessionPlaybackState(isPlaying) {
  if (!navigator.mediaSession) return;
  try {
    navigator.mediaSession.playbackState = isPlaying ? "playing" : "paused";
  } catch (error) {
    console.warn("Lowkey could not update media session playback state:", error);
  }
}

function updatePlayerCover(color, imageUrl = null) {
  [document.querySelector(".mini-cover"), expandedCover, expandedBackdropImage].forEach((cover) => {
    if (!cover) return;
    cover.style.background = color || "";
    cover.style.backgroundImage = imageUrl ? `url("${imageUrl}")` : "";
    cover.classList.toggle("has-artwork", Boolean(imageUrl));
  });
}

let youtubeHdFlushTimer = 0;

function applyYoutubeVideoQuality({ flushBuffer = false } = {}) {
  clearTimeout(youtubeHdFlushTimer);
  if (!youtubePlayer || !youtubePlayerReady) return;
  try {
    if (!youtubeVideoEnabled) {
      if (audioSettings.dataSaver) {
        youtubePlayer.setPlaybackQualityRange?.("tiny", "small");
        youtubePlayer.setPlaybackQuality?.("tiny");
      } else {
        youtubePlayer.setPlaybackQualityRange?.("medium", "large");
        youtubePlayer.setPlaybackQuality?.("auto");
      }
      return;
    }
    youtubePlayer.setSize?.(window.innerWidth || 1080, window.innerHeight || 1920);
    const levels = typeof youtubePlayer.getAvailableQualityLevels === "function"
      ? (youtubePlayer.getAvailableQualityLevels() || [])
      : [];
    const targetQ = ["hd1080", "hd720", "large"].find((q) => levels.includes(q)) || "hd720";
    youtubePlayer.setPlaybackQualityRange?.("hd720", "hd1080");
    youtubePlayer.setPlaybackQuality?.(targetQ);
    if (flushBuffer && typeof youtubePlayer.getCurrentTime === "function" && typeof youtubePlayer.seekTo === "function") {
      youtubeHdFlushTimer = setTimeout(() => {
        if (!youtubeVideoEnabled || currentSource !== "youtube") return;
        const cur = Number(youtubePlayer.getCurrentTime?.() || 0);
        if (Number.isFinite(cur) && cur > 0.35) {
          youtubePlayer.setPlaybackQualityRange?.("hd720", "hd1080");
          youtubePlayer.setPlaybackQuality?.(targetQ);
          youtubePlayer.seekTo(cur, true);
        }
      }, 140);
    }
  } catch {}
}

function syncYoutubePlayerShellPosition() {
  const isYoutubeActive = Boolean(youtubePlayerShell && !youtubePlayerShell.hidden && currentSource === "youtube");
  const showLiveVideo = Boolean(isYoutubeActive && youtubeVideoEnabled);
  if (expandedPlayer) {
    expandedPlayer.classList.toggle("is-youtube-active", showLiveVideo);
  }
  if (playerBar) {
    playerBar.classList.toggle("is-youtube-active", showLiveVideo);
  }
  if (expandedModePill) {
    expandedModePill.textContent = isYoutubeActive
      ? (youtubeVideoEnabled ? "YouTube HD Video · Lowkey controls" : "YouTube Audio Mode · Tap video for HD")
      : "Full-Screen Player";
  }
  if (!youtubePlayerShell || youtubePlayerShell.hidden) return;
  youtubePlayerShell.classList.toggle("is-audio-only", !youtubeVideoEnabled);
  const isExpanded = !expandedPlayer.hidden;
  youtubePlayerShell.classList.toggle("is-expanded", isExpanded);
  youtubePlayerShell.classList.toggle("is-docked", !isExpanded);
  if (isExpanded) {
    youtubePlayerShell.style.top = "";
    youtubePlayerShell.style.left = "";
    youtubePlayerShell.style.width = "";
    youtubePlayerShell.style.height = "";
    youtubePlayerShell.style.bottom = "";
    youtubePlayerShell.style.right = "";
    youtubePlayerShell.style.borderRadius = "";
    return;
  }
  const miniCover = playerBar?.querySelector(".mini-cover");
  const rect = miniCover?.getBoundingClientRect();
  if (rect && rect.width > 0 && rect.height > 0) {
    const computed = getComputedStyle(miniCover);
    youtubePlayerShell.style.top = `${rect.top}px`;
    youtubePlayerShell.style.left = `${rect.left}px`;
    youtubePlayerShell.style.width = `${rect.width}px`;
    youtubePlayerShell.style.height = `${rect.height}px`;
    youtubePlayerShell.style.bottom = "auto";
    youtubePlayerShell.style.right = "auto";
    youtubePlayerShell.style.borderRadius = computed.borderRadius || "9px";
  }
}

function hideYoutubePlayer() {
  clearTimeout(youtubeHdFlushTimer);
  youtubeVideoEnabled = false;
  if (youtubePlayerShell) {
    youtubePlayerShell.hidden = true;
    youtubePlayerShell.classList.remove("is-audio-only");
    youtubePlayerShell.style.top = "";
    youtubePlayerShell.style.left = "";
    youtubePlayerShell.style.width = "";
    youtubePlayerShell.style.height = "";
    youtubePlayerShell.style.bottom = "";
    youtubePlayerShell.style.right = "";
    youtubePlayerShell.style.borderRadius = "";
  }
  if (youtubeShellError) youtubeShellError.hidden = true;
  youtubeOpenFallbackLink.hidden = true;
  youtubeOpenFallbackLink.removeAttribute("href");
  youtubePlayerStatus.hidden = true;
  youtubePlayerStatus.textContent = "";
  if (expandedCover) expandedCover.classList.remove("youtube-playing");
  if (expandedPlayer) expandedPlayer.classList.remove("is-youtube-active");
  if (playerBar) playerBar.classList.remove("is-youtube-active");
  if (expandedModePill) expandedModePill.textContent = "Full-Screen Player";
  if (expandedVideoToggle) expandedVideoToggle.hidden = true;
}

function clearYoutubePlayerError() {
  if (youtubePlayerContainer) youtubePlayerContainer.hidden = false;
  if (youtubeShellError) youtubeShellError.hidden = true;
  if (youtubeShellFallback) youtubeShellFallback.removeAttribute("href");
  youtubeOpenFallbackLink.hidden = true;
  youtubeOpenFallbackLink.removeAttribute("href");
  youtubeOpenFallbackLink.textContent = "Video won’t play here? Open on YouTube ↗";
  youtubePlayerStatus.hidden = true;
  youtubePlayerStatus.textContent = "";
}

function extractTitleMatchTokens(text) {
  const stopWords = new Set([
    "official", "music", "video", "song", "songs", "audio", "lyric", "lyrics",
    "full", "hd", "4k", "new", "latest", "teaser", "trailer", "feat", "ft",
    "with", "the", "and", "for", "from", "reprise", "unplugged", "version", "remix",
    "hindi", "punjabi", "tamil", "telugu", "malayalam", "marathi", "lofi", "track"
  ]);
  return (text || "")
    .toLowerCase()
    .replace(/\((?:official\s*(?:music\s*)?video|lyrics?|audio|hd|4k)[^)]*\)/gi, " ")
    .replace(/\[[^\]]*\]/g, " ")
    .replace(/\|.*$/, " ")
    .split(/[^\p{L}\p{N}]+/u)
    .filter((token) => token.length >= 3 && !stopWords.has(token));
}

function isAccurateSpotubeFallback(ytTrack, candidate) {
  if (!candidate || !resolvePlayableUrl(candidate)) return false;
  const cleanedYtTitle = (ytTrack?.title || "")
    .replace(/\((?:official\s*(?:music\s*)?video|lyrics?|audio|hd|4k)[^)]*\)/gi, " ")
    .replace(/\[[^\]]*\]/g, " ")
    .replace(/\|.*$/, " ")
    .trim();
  const songPart = cleanedYtTitle.includes(" - ")
    ? cleanedYtTitle.split(/\s+[-–—]\s+/).slice(1).join(" ")
    : cleanedYtTitle;
  const coreTokens = extractTitleMatchTokens(songPart.length >= 3 ? songPart : cleanedYtTitle);
  if (!coreTokens.length) return false;
  const candTitle = (candidate.title || "").toLowerCase();
  const matchedTokens = coreTokens.filter((token) => candTitle.includes(token));
  const requiredMatches = coreTokens.length <= 2 ? coreTokens.length : Math.ceil(coreTokens.length * 0.7);
  if (matchedTokens.length < requiredMatches) return false;

  const channelTokens = extractTitleMatchTokens(ytTrack?.channel || "");
  const artistLower = (candidate.artist || "").toLowerCase();
  const artistMatchesChannel = channelTokens.some((token) => artistLower.includes(token));
  const isPreviewOnly = candidate.streamKind === "30s preview" || candidate.provider === "Spotube · Music Catalog";
  if (isPreviewOnly && !artistMatchesChannel && coreTokens.length <= 2) {
    return false;
  }
  return true;
}

async function fallbackYoutubeToSpotube(ytTrack) {
  if (!ytTrack?.title) return false;
  const requestId = youtubeRequestId;
  const cleanedTitle = ytTrack.title
    .replace(/\((?:official\s*(?:music\s*)?video|lyrics?|audio|hd|4k)[^)]*\)/gi, "")
    .replace(/\[[^\]]*\]/g, "")
    .replace(/\|.*$/, "")
    .trim();
  const query = cleanedTitle || searchInput?.value?.trim() || ytTrack.title;
  try {
    let playable = lastSearchTracks.find((item) => isAccurateSpotubeFallback(ytTrack, item));
    if (!playable) {
      const matches = await querySpotubeTracks(query, { limit: 6 });
      playable = matches.find((item) => isAccurateSpotubeFallback(ytTrack, item));
    }
    if (currentSource !== "youtube" || requestId !== youtubeRequestId || youtubePendingPause) return false;
    if (!playable) return false;
    playSpotubeTrack([playable], 0, { type: "spotube-fallback" });
    showToast(`YouTube blocked embedding — loaded “${playable.title}” via Spotube.`);
    return true;
  } catch {
    return false;
  }
}

let youtubeStallTimer = 0;

function clearYoutubeStallTimer() {
  if (youtubeStallTimer) {
    clearTimeout(youtubeStallTimer);
    youtubeStallTimer = 0;
  }
}

function armYoutubeStallTimer(requestId) {
  clearYoutubeStallTimer();
  youtubeStallTimer = setTimeout(() => {
    youtubeStallTimer = 0;
    if (requestId !== youtubeRequestId || currentSource !== "youtube" || youtubePendingPause) return;
    if (youtubePlayerShell && !youtubePlayerShell.classList.contains("is-yt-playing")) {
      showToast("YouTube stream is taking longer than expected — tap Next to skip or wait a moment.");
    }
  }, 12000);
}

function stopYoutubeVideo({ destroy = false } = {}) {
  youtubeRequestId += 1;
  youtubePendingVideo = null;
  youtubePendingPause = false;
  activeYoutubeItem = null;
  clearYoutubeStallTimer();
  stopPlaybackProgressUpdates();
  if (youtubePlayerShell) {
    youtubePlayerShell.classList.remove("is-yt-playing");
  }
  if (youtubePlayer) {
    try {
      if (youtubePlayerReady && typeof youtubePlayer.pauseVideo === "function") youtubePlayer.pauseVideo();
      if (youtubePlayerReady && typeof youtubePlayer.stopVideo === "function") youtubePlayer.stopVideo();
      if (destroy && typeof youtubePlayer.destroy === "function") youtubePlayer.destroy();
    } catch {}
    if (destroy) {
      youtubePlayer = null;
      youtubePlayerReady = false;
      youtubeInitialVideoId = null;
      if (youtubePlayerContainer) {
        const placeholder = document.createElement("div");
        placeholder.id = "youtube-embedded-player";
        youtubePlayerContainer.replaceChildren(placeholder);
      }
    }
  }
  hideYoutubePlayer();
  currentYoutubeIndex = -1;
}

function youtubeErrorMessage(code) {
  const messages = {
    2: "YouTube rejected this video ID or embed settings.",
    5: "YouTube’s HTML5 player could not play this video. Open it on YouTube to check whether playback works in this browser; if not, try an up-to-date browser or check your network and content-blocking settings.",
    100: "This YouTube video is private, removed, or unavailable.",
    101: "The video owner does not allow this video to play in embedded players.",
    150: "The video owner does not allow this video to play in embedded players.",
    153: "YouTube could not verify Lowkey’s page address. Open the app from its normal HTTPS website and allow the browser to send referrer information."
  };
  return messages[code] || `YouTube could not play this video (error ${code}).`;
}

function handleYoutubePlayerState(event) {
  const states = window.YT?.PlayerState;
  if (!states) return;
  if (currentSource !== "youtube") {
    clearYoutubeStallTimer();
    if (event.data === states.PLAYING || event.data === states.BUFFERING) {
      try { event.target?.pauseVideo?.(); } catch {}
      try { event.target?.stopVideo?.(); } catch {}
    }
    return;
  }
  if (event.data === states.PLAYING) {
    clearYoutubeStallTimer();
    if (youtubePendingPause) {
      try { youtubePlayer?.pauseVideo?.(); } catch {}
      stopPlaybackProgressUpdates();
      updatePlayButton(false);
      return;
    }
    youtubePlayerShell?.classList.add("is-yt-playing");
    clearYoutubePlayerError();
    applyYoutubeVideoQuality({ flushBuffer: false });
    updatePlayButton(true);
    schedulePlaybackProgressUpdate();
  } else if (event.data === states.PAUSED || event.data === states.ENDED || event.data === states.CUED) {
    clearYoutubeStallTimer();
    stopPlaybackProgressUpdates();
    if (!(event.data === states.ENDED && currentSource === "youtube" && repeatMode !== "off")) {
      updatePlayButton(false);
    }
    updatePlayerProgress();
  } else {
    if (event.data === states.BUFFERING) {
      armYoutubeStallTimer(youtubeRequestId);
    }
    stopPlaybackProgressUpdates();
    updatePlayerProgress();
  }
  if (event.data === states.ENDED && currentSource === "youtube") {
    if (repeatMode === "one") {
      youtubePlayer.seekTo(0, true);
      youtubePlayer.playVideo();
    } else if (repeatMode === "all" && (spotubeQueue.length > 0 || youtubeItems.length > 0)) {
      playAdjacentTrack(1);
    } else {
      try { youtubePlayer.pauseVideo?.(); } catch {}
      try { youtubePlayer.seekTo?.(0, true); } catch {}
      stopPlaybackProgressUpdates();
      updatePlayButton(false);
      updatePlayerProgress();
    }
  }
}

async function ensureYoutubePlayer(videoId, title, requestId) {
  await loadYoutubePlayerApi();
  if (requestId !== youtubeRequestId || currentSource !== "youtube") return;
  if (youtubePlayerShell) {
    youtubePlayerShell.hidden = false;
    syncYoutubePlayerShellPosition();
  }
  expandedCover.classList.add("youtube-playing");
  if (!youtubePlayer) {
    youtubeInitialVideoId = videoId;
    const targetNode = document.getElementById("youtube-embedded-player");
    if (targetNode && targetNode.tagName !== "IFRAME") {
      const iframe = document.createElement("iframe");
      iframe.id = "youtube-embedded-player";
      iframe.title = `YouTube video: ${title}`;
      iframe.allow = "autoplay; encrypted-media; picture-in-picture; fullscreen";
      iframe.allowFullscreen = true;
      iframe.referrerPolicy = "strict-origin-when-cross-origin";
      const embedUrl = new URL(`https://www.youtube.com/embed/${videoId}`);
      embedUrl.searchParams.set("autoplay", "1");
      embedUrl.searchParams.set("controls", "0");
      embedUrl.searchParams.set("disablekb", "1");
      embedUrl.searchParams.set("fs", "0");
      embedUrl.searchParams.set("iv_load_policy", "3");
      embedUrl.searchParams.set("modestbranding", "1");
      embedUrl.searchParams.set("playsinline", "1");
      embedUrl.searchParams.set("rel", "0");
      embedUrl.searchParams.set("enablejsapi", "1");
      embedUrl.searchParams.set("origin", location.origin);
      iframe.src = embedUrl.toString();
      targetNode.replaceWith(iframe);
    }
    youtubePlayer = new window.YT.Player("youtube-embedded-player", {
      events: {
        onReady: (event) => {
          youtubePlayerReady = true;
          const iframe = event.target.getIframe();
          iframe.title = `YouTube video: ${
            youtubePendingVideo?.title || activeYoutubeItem?.title || "YouTube video"
          }`;
          iframe.allow = "autoplay; encrypted-media; picture-in-picture; fullscreen";
          iframe.referrerPolicy = "strict-origin-when-cross-origin";
          if (currentVolume === 0) {
            event.target.mute?.();
            event.target.setVolume?.(0);
          } else {
            event.target.unMute?.();
            event.target.setVolume?.(Math.round(mapAudioVolumeToGain(currentVolume, audioSettings.antiDistortion) * 100));
          }
          if (currentSource !== "youtube") {
            stopYoutubeVideo();
            return;
          }
          if (youtubePendingPause) {
            try { event.target.pauseVideo(); } catch {}
            updatePlayButton(false);
            updatePlayerProgress();
            return;
          }
          if (youtubePendingVideo) {
            const pendingVideo = youtubePendingVideo;
            youtubePendingVideo = null;
            if (pendingVideo.videoId !== youtubeInitialVideoId) {
              event.target.loadVideoById(pendingVideo.videoId);
            }
          }
          updatePlayerProgress();
        },
        onStateChange: handleYoutubePlayerState,
        onError: (event) => {
          if (currentSource !== "youtube") return;
          console.error("YouTube embedded player error:", event.data);
          updatePlayButton(false);
          const errVideoId = activeYoutubeItem?.videoId;
          const isEmbedBlocked = event.data === 101 || event.data === 150 || event.data === 153;
          if (isEmbedBlocked && errVideoId) {
            blockedYoutubeVideoIds.add(errVideoId);
            if (youtubeEmbeddableOnly && lastSearchYoutubeTracks.length) {
              lastSearchYoutubeTracks = lastSearchYoutubeTracks.filter((item) => item.videoId !== errVideoId);
            }
            if (searchYoutubeResults && !searchYoutubeWrap?.hidden) {
              renderYoutubeSearchResults(lastSearchYoutubeTracks);
            }
          }

          if (isEmbedBlocked && currentSource === "youtube" && spotubeQueue.length > 1) {
            const nextQueueIdx = spotubeQueue.findIndex(
              (item, idx) => idx > currentSpotubeIndex && item && (!item.videoId || !blockedYoutubeVideoIds.has(item.videoId))
            );
            const fallbackQueueIdx = nextQueueIdx >= 0
              ? nextQueueIdx
              : spotubeQueue.findIndex((item) => item && (!item.videoId || !blockedYoutubeVideoIds.has(item.videoId)));
            if (fallbackQueueIdx >= 0 && fallbackQueueIdx !== currentSpotubeIndex && youtubeFallbackAttempts < Math.max(4, spotubeQueue.length)) {
              youtubeFallbackAttempts += 1;
              showToast("Skipped embed-restricted track — playing next restriction-free song…");
              playQueueItem(spotubeQueue, fallbackQueueIdx, activeSpotubeContext);
              return;
            }
          }

          if (isEmbedBlocked && currentSource === "youtube" && youtubeFallbackAttempts < Math.max(3, lastSearchYoutubeTracks.length)) {
            const nextYoutube = lastSearchYoutubeTracks.find(
              (item) => item.videoId && !blockedYoutubeVideoIds.has(item.videoId)
            );
            if (nextYoutube) {
              youtubeFallbackAttempts += 1;
              showToast("Owner disabled embedding on that video — playing next restriction-free result…");
              startYoutubePlayback(nextYoutube, { openFull: !expandedPlayer.hidden, keepRetryCount: true });
              return;
            }
          }

          if (isEmbedBlocked && currentSource === "youtube" && activeYoutubeItem && !activeYoutubeItem._spotubeFallbackTried) {
            const failedItem = { ...activeYoutubeItem, _spotubeFallbackTried: true };
            void fallbackYoutubeToSpotube(failedItem).then((recovered) => {
              if (recovered) return;
              showYoutubeEmbedError(event.data, errVideoId);
            });
            return;
          }

          showYoutubeEmbedError(event.data, errVideoId);
        },
        onAutoplayBlocked: () => {
          if (currentSource !== "youtube") return;
          updatePlayButton(false);
          const message = "Browser blocked automatic playback. Tap Lowkey’s Play button below to start.";
          youtubePlayerStatus.textContent = message;
          youtubePlayerStatus.hidden = false;
          showToast(message);
        }
      }
    });
    return;
  }

  if (youtubePlayerReady) {
    youtubePendingVideo = null;
    youtubePlayer.getIframe().title = `YouTube video: ${title}`;
    if (youtubePendingPause && typeof youtubePlayer.cueVideoById === "function") {
      youtubePlayer.cueVideoById(videoId);
    } else {
      youtubePlayer.loadVideoById(videoId);
    }
    if (currentVolume === 0) {
      youtubePlayer.mute?.();
      youtubePlayer.setVolume?.(0);
    } else {
      youtubePlayer.unMute?.();
      youtubePlayer.setVolume?.(Math.round(mapAudioVolumeToGain(currentVolume, audioSettings.antiDistortion) * 100));
    }
  }
}

function loadYoutubePlayerApi() {
  if (window.YT?.Player) return Promise.resolve();
  if (youtubePlayerApiPromise) return youtubePlayerApiPromise;
  youtubePlayerApiPromise = new Promise((resolve, reject) => {
    const script = document.createElement("script");
    const timeout = setTimeout(() => {
      youtubePlayerApiPromise = null;
      reject(new Error("YouTube’s embedded player did not load. Check your connection and try again."));
    }, 15000);
    window.onYouTubeIframeAPIReady = () => {
      clearTimeout(timeout);
      resolve();
    };
    script.src = "https://www.youtube.com/iframe_api";
    script.async = true;
    script.onerror = () => {
      clearTimeout(timeout);
      youtubePlayerApiPromise = null;
      reject(new Error("YouTube’s embedded player could not be loaded. Check your connection or content blocker."));
    };
    document.head.append(script);
  });
  return youtubePlayerApiPromise;
}

function cancelPendingSearchMix() {
  searchMixGeneration += 1;
  if (searchMixAbortController) {
    searchMixAbortController.abort();
    searchMixAbortController = null;
  }
}

function playQueueItem(queue, index, context = null) {
  const item = queue?.[index];
  if (!item) return;
  cancelPendingSearchMix();
  if (item.kind === "youtube" || item.videoId) {
    spotubeQueue = queue;
    currentSpotubeIndex = index;
    activeSpotubeContext = { ...(context || {}), usesQueue: true };
    currentYoutubeIndex = -1;
    startYoutubePlayback(item, { openFull: false });
    return;
  }
  playSpotubeTrack(queue, index, context);
}

async function resolveWebSeedMetadata(clickedTrack, signal) {
  const title = String(clickedTrack?.title || "");
  const songCore = cleanDisplaySongName(title);
  const rawArtist = String(clickedTrack?.artist || clickedTrack?.channel || "").trim();
  const genericChannel = /^(youtube|7clouds|unknown|various artists)$/i.test(rawArtist)
    || /\b(t-series|sony\s*music|zee\s*music|tips|saregama|yrf|vevo|official|records)\b/i.test(rawArtist);
  let artist = genericChannel ? "" : rawArtist;
  let albumOrMovie = cleanMovieOrAlbumName(clickedTrack?.album || "", songCore)
    || extractAlbumOrMovieFromTitle(title, songCore, artist);

  if (artist && albumOrMovie) {
    return { songCore, artist, albumOrMovie };
  }
  return { songCore, artist, albumOrMovie };
}

function playSearchResultWithMix(clickedTrack, searchQuery = "") {
  if (!clickedTrack) return;
  const normalizedClicked = clickedTrack.videoId || clickedTrack.kind === "youtube"
    ? { ...clickedTrack, kind: "youtube" }
    : clickedTrack;
  const cleanSeed = cleanDisplaySongName(normalizedClicked.title, searchQuery);
  playQueueItem([normalizedClicked], 0, {
    type: "search-mix",
    usesQueue: true,
    query: searchQuery,
    label: `Mix · ${cleanSeed}`
  });

  const mixGen = searchMixGeneration;
  searchMixAbortController = new AbortController();
  const { signal } = searchMixAbortController;

  void (async () => {
    try {
      const youtubeEnabled = enabledPlatformIds.has("youtube");
      const clickedIsAudio = normalizedClicked.kind !== "youtube";
      const pid = String(normalizedClicked.providerId || "").toLowerCase();

      if (clickedIsAudio && pid === "podcasts") {
        // Open Podcasts platform is hidden and disabled in the backend.
        return;
      }

      if (clickedIsAudio && (normalizedClicked.isLive || pid === "radio")) {
        const stations = await searchOpenRadioStations(searchQuery || cleanSeed, 8, signal);
        if (mixGen !== searchMixGeneration || !spotubeQueue.length) return;
        const tail = (Array.isArray(stations) ? stations : [])
          .filter((st) => st.id !== normalizedClicked.id)
          .slice(0, 7);
        if (tail.length) {
          spotubeQueue = [...spotubeQueue, ...tail];
          renderExpandedQueue();
          saveWebPlaybackSnapshot();
        }
        return;
      }

      const { songCore, artist, albumOrMovie } = await resolveWebSeedMetadata(normalizedClicked, signal);
      if (mixGen !== searchMixGeneration) return;

      const tasteMix = buildClientSearchRecommendationPlaylist(
        [searchQuery, songCore, artist, albumOrMovie].filter(Boolean),
        locationConfig
      );
      const genreQuery = tasteMix?.seedQueries?.[1] || tasteMix?.query || (artist ? `${artist} similar songs` : `${cleanSeed} mix`);

      const filterYt = (list) => (Array.isArray(list) ? list : [])
        .filter((item) =>
          item?.videoId &&
          item.embeddable !== false &&
          !blockedYoutubeVideoIds.has(item.videoId) &&
          isSingleMusicTrack(item)
        )
        .map((item) => ({ ...item, kind: "youtube" }));

      const filterAudio = (list, allowPreviews) => (Array.isArray(list) ? list : [])
        .filter((t) =>
          Boolean(safeExternalUrl(t?.streamUrl, true)) &&
          !t.isLive &&
          t.providerId !== "catalog" &&
          t.providerId !== "podcasts" &&
          !(t.providerId === "archive" && youtubeEnabled) &&
          !/\b(srimad|bhagavatam|swami|sermon|lecture|episodio|episode|chapter|audiobook|prayers?|oraciones|discourse)\b/i.test(String(t.title || "")) &&
          (allowPreviews || !isTrackPreviewOnly(t))
        );

      const tasks = {
        sameAlbumYt: youtubeEnabled && albumOrMovie
          ? searchYoutubePublic(`${albumOrMovie} songs`, 8, signal, { embeddableOnly: true }).catch((e) => { if (e?.name === "AbortError") throw e; return []; })
          : Promise.resolve([]),
        relatedYt: youtubeEnabled && (artist || songCore)
          ? searchYoutubePublic(`${artist || songCore} hit songs`, 10, signal, { embeddableOnly: true }).catch((e) => { if (e?.name === "AbortError") throw e; return []; })
          : Promise.resolve([]),
        genreYt: youtubeEnabled && genreQuery
          ? searchYoutubePublic(buildMusicPlaylistQuery(genreQuery, tasteMix?.name || ""), 10, signal, { embeddableOnly: true }).catch((e) => { if (e?.name === "AbortError") throw e; return []; })
          : Promise.resolve([]),
        openAudio: (!youtubeEnabled || clickedIsAudio)
          ? querySpotubeTracks(albumOrMovie || artist || genreQuery, { limit: 12, signal }).catch((e) => { if (e?.name === "AbortError") throw e; return []; })
          : Promise.resolve([])
      };

      const [sameAlbumYt, relatedYt, genreYt, rawOpenAudio] = await Promise.all([
        tasks.sameAlbumYt,
        tasks.relatedYt,
        tasks.genreYt,
        tasks.openAudio
      ]);
      if (mixGen !== searchMixGeneration || !spotubeQueue.length) return;

      const allowPreviews = !youtubeEnabled && showPreviewResults;
      let cleanOpen = filterAudio(rawOpenAudio, false);
      if (!cleanOpen.length && allowPreviews) {
        cleanOpen = filterAudio(rawOpenAudio, true);
      }

      const sameAlbumOpen = (!youtubeEnabled && albumOrMovie)
        ? cleanOpen.filter((t) => String(t.album || "").toLowerCase().includes(albumOrMovie.toLowerCase()))
        : [];

      const tail = interleaveSearchMixTail({
        clickedTrack: normalizedClicked,
        seedTitle: normalizedClicked.title,
        seedArtist: artist || normalizedClicked.artist || "",
        searchQuery,
        sameAlbumTracks: [...filterYt(sameAlbumYt), ...sameAlbumOpen],
        relatedTracks: filterYt(relatedYt),
        genreTracks: filterYt(genreYt),
        openAudioTracks: cleanOpen,
        maxSize: 15
      });

      if (mixGen !== searchMixGeneration || !spotubeQueue.length || !tail.length) return;
      const existingIds = new Set(spotubeQueue.map((item) => item.videoId || item.id));
      const newTail = tail.filter((item) => {
        const id = item.videoId || item.id;
        if (existingIds.has(id)) return false;
        if (spotubeQueue.some((existing) => isSameSongVariant(existing.title, item.title, existing.artist || existing.channel || "", searchQuery))) {
          return false;
        }
        existingIds.add(id);
        return true;
      });
      if (!newTail.length) return;
      spotubeQueue = [...spotubeQueue, ...newTail];
      renderExpandedQueue();
      saveWebPlaybackSnapshot();
    } catch (err) {
      if (err?.name !== "AbortError") {
        console.warn("Lowkey could not expand search mix:", err);
      }
    }
  })();
}

function showYoutubeEmbedError(code, errVideoId) {
  const message = youtubeErrorMessage(code);
  youtubePlayerStatus.textContent = message;
  youtubePlayerStatus.hidden = false;
  if (youtubePlayerContainer) youtubePlayerContainer.hidden = true;
  if (currentSource === "youtube" && /^[A-Za-z0-9_-]{11}$/.test(errVideoId || "")) {
    const watchUrl = new URL("https://www.youtube.com/watch");
    watchUrl.searchParams.set("v", errVideoId);
    youtubeOpenFallbackLink.href = watchUrl.toString();
    youtubeOpenFallbackLink.textContent = "Open this video on YouTube ↗";
    youtubeOpenFallbackLink.hidden = false;
    if (youtubeShellError && youtubeShellErrorText && youtubeShellFallback) {
      youtubeShellErrorText.textContent = message;
      youtubeShellFallback.href = watchUrl.toString();
      youtubeShellError.hidden = false;
    }
  }
  showToast(message);
}

function startYoutubePlayback(ytTrack, { openFull = false, keepRetryCount = false } = {}) {
  const videoId = ytTrack?.videoId;
  if (!ytTrack || !/^[A-Za-z0-9_-]{11}$/.test(videoId || "")) {
    showToast("This YouTube video is unavailable.");
    return;
  }
  playbackIntentToken += 1;
  youtubePendingPause = false;
  youtubeVideoEnabled = false;
  if (!keepRetryCount) youtubeFallbackAttempts = 0;
  localAudio.pause();
  currentSource = "youtube";
  currentLocalIndex = -1;
  currentStreamIndex = -1;
  activeYoutubeItem = ytTrack;
  const requestId = ++youtubeRequestId;
  clearYoutubePlayerError();
  const title = ytTrack.title || "YouTube video";
  const channel = ytTrack.channel || ytTrack.artist || "YouTube";
  if (!youtubePlayerReady) {
    youtubePendingVideo = { videoId, title };
  }
  const posterUrl = safeExternalUrl(ytTrack.artworkUrl) || `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`;
  if (youtubeShellPosterImg) {
    youtubeShellPosterImg.src = posterUrl;
  }
  youtubePlayerShell?.classList.remove("is-yt-playing");
  armYoutubeStallTimer(requestId);
  updatePlayerText(title, channel);
  updatePlayerCover("#000", posterUrl);
  updatePlayerTime("0:00", ytTrack.duration || "--:--");
  document.querySelectorAll(".player-progress").forEach((range) => {
    range.value = "0";
    range.disabled = true;
  });
  if (youtubePlayerShell) {
    youtubePlayerShell.hidden = false;
    syncYoutubePlayerShellPosition();
  }
  expandedCover.classList.add("youtube-playing");
  if (openFull && expandedPlayer.hidden) openExpandedPlayer();
  updatePlayButton(false);
  renderExpandedQueue();
  syncExpandedPlayerActions();
  saveWebPlaybackSnapshot();
  ensureYoutubePlayer(videoId, title, requestId).catch((error) => {
    console.error("Lowkey could not initialize the YouTube player:", error);
    showToast(error.message || "YouTube’s embedded player could not be started.");
  });
}

function playYoutubeVideo(index) {
  const item = youtubeItems[index];
  const videoId = item?.contentDetails?.videoId || item?.snippet?.resourceId?.videoId;
  if (!item || !/^[A-Za-z0-9_-]{11}$/.test(videoId || "")) {
    showToast("This YouTube video is unavailable.");
    return;
  }
  currentYoutubeIndex = index;
  const channelId = item.snippet?.videoOwnerChannelId;
  startYoutubePlayback({
    id: videoId,
    videoId,
    kind: "youtube",
    title: item.snippet?.title || "YouTube video",
    artist: item.snippet?.videoOwnerChannelTitle || "YouTube",
    channel: item.snippet?.videoOwnerChannelTitle || "YouTube",
    channelId,
    channelUrl: /^[A-Za-z0-9_-]+$/.test(channelId || "") ? `https://www.youtube.com/channel/${channelId}` : null,
    album: youtubeCurrentPlaylist?.snippet?.title || youtubeCurrentPlaylist?.title || "YouTube playlist",
    provider: "YouTube",
    sourceUrl: `https://www.youtube.com/watch?v=${videoId}`
  }, { openFull: false });
}

function updatePlayerText(title, artist) {
  document.querySelector("#player-title").textContent = title;
  document.querySelector("#player-artist").textContent = artist;
  document.querySelector("#expanded-player-title").textContent = title;
  document.querySelector("#expanded-player-artist").textContent = artist;
  updateMediaSessionMetadata();
}

function updatePlayerTime(currentTime, duration) {
  document.querySelectorAll(".player-current-time").forEach((label) => { label.textContent = currentTime; });
  document.querySelectorAll(".player-duration").forEach((label) => { label.textContent = duration; });
}

function playLocalTrack(index) {
  if (!localTracks[index]) return;
  const playIntent = ++playbackIntentToken;
  stopYoutubeVideo();
  currentSource = "local";
  currentLocalIndex = index;
  currentStreamIndex = -1;
  currentSpotubeIndex = -1;
  const track = localTracks[index];
  localAudio.pause();
  localAudio.src = track.url;
  localAudio.load();
  updatePlayerText(track.title, "Local file · details not read");
  updatePlayerCover(track.color);
  updatePlayerTime("0:00", "--:--");
  document.querySelectorAll(".player-progress").forEach((range) => {
    range.value = "0";
    range.disabled = false;
  });
  updatePlayButton(false);
  renderLocalTracks();
  localAudio.play().catch((error) => {
    if (playIntent !== playbackIntentToken) return;
    console.error(`Lowkey could not play local audio "${track.title}":`, error);
    showToast("This file could not be played by your browser.");
  });
}

function playLinkedAudioTrack(index) {
  const track = streamTracks[index];
  if (!track) return;
  const playIntent = ++playbackIntentToken;
  stopYoutubeVideo();
  currentSource = "local";
  currentLocalIndex = -1;
  currentStreamIndex = index;
  currentSpotubeIndex = -1;
  localAudio.pause();
  localAudio.src = track.audioUrl;
  localAudio.load();
  updatePlayerText(track.title, track.artist);
  updatePlayerCover("linear-gradient(140deg,#d9ba84,#6c8165 58%,#2b463d)");
  updatePlayerTime("0:00", "--:--");
  document.querySelectorAll(".player-progress").forEach((range) => {
    range.value = "0";
    range.disabled = false;
  });
  updatePlayButton(false);
  renderLinkedAudioTracks();
  localAudio.play().catch((error) => {
    if (playIntent !== playbackIntentToken) return;
    console.error(`Lowkey could not play artist-submitted stream "${track.title}":`, error);
    showToast("This direct audio URL could not be played. Check the URL, format, and host’s streaming permissions.");
  });
}

function isSameSpotubeTrack(a, b) {
  if (!a || !b) return false;
  if (a.offlineId && b.offlineId) return a.offlineId === b.offlineId;
  if (a.id && b.id && a.provider && b.provider) return a.id === b.id && a.provider === b.provider;
  if (a.streamUrl && b.streamUrl && a.streamUrl === b.streamUrl) return true;
  return Boolean(a.title && b.title && a.title === b.title && a.artist === b.artist);
}

function resolvePlayableUrl(track) {
  if (!track) return null;
  const savedOffline = findOfflineTrack(track);
  if (savedOffline?.objectUrl) return savedOffline.objectUrl;
  if (track.objectUrl) return track.objectUrl;
  return safeExternalUrl(track.streamUrl, true);
}

function saveWebPlaybackSnapshot() {
  try {
    if (!spotubeQueue.length || currentSpotubeIndex < 0) return;
    if (currentSource !== "spotube" && currentSource !== "youtube") return;
    const sanitized = spotubeQueue
      .filter((track) => {
        if (!track) return false;
        if (track.kind === "youtube" || track.videoId) return /^[A-Za-z0-9_-]{11}$/.test(track.videoId || "");
        return Boolean(safeExternalUrl(track.streamUrl, true));
      })
      .slice(0, 40)
      .map((track) => {
        if (track.kind === "youtube" || track.videoId) {
          return {
            id: track.id || track.videoId,
            videoId: track.videoId,
            kind: "youtube",
            title: track.title || "YouTube video",
            artist: track.artist || track.channel || "YouTube",
            channel: track.channel || track.artist || "YouTube",
            album: track.album || "YouTube Music",
            duration: track.duration || "Video",
            artworkUrl: track.artworkUrl || `https://i.ytimg.com/vi/${track.videoId}/hqdefault.jpg`,
            provider: "YouTube",
            providerId: "youtube",
            sourceUrl: track.sourceUrl || `https://www.youtube.com/watch?v=${track.videoId}`
          };
        }
        return {
          id: track.id || "",
          title: track.title || "Untitled",
          artist: track.artist || "Artist",
          album: track.album || "",
          duration: track.duration || "--:--",
          streamUrl: track.streamUrl,
          artworkUrl: track.artworkUrl || "",
          provider: track.provider || "Spotube",
          sourceUrl: track.sourceUrl || ""
        };
      });
    if (!sanitized.length) return;
    const snapshot = {
      source: currentSource,
      playlistKey: activeHomePlaylistKey || "",
      playlistTitle: homePlaylistTitle?.textContent || "",
      index: Math.min(currentSpotubeIndex, sanitized.length - 1),
      positionSeconds: currentSource === "spotube" && Number.isFinite(localAudio.currentTime) ? localAudio.currentTime : 0,
      queue: sanitized
    };
    safeStorageSet("lowkey-playback-snapshot", JSON.stringify(snapshot), ["lowkey-playlist-collages-v1"]);
  } catch {}
}

function restoreWebPlaybackSnapshot() {
  try {
    const raw = localStorage.getItem("lowkey-playback-snapshot");
    if (!raw) return false;
    const snap = JSON.parse(raw);
    if (!Array.isArray(snap?.queue) || !snap.queue.length) return false;
    const idx = Math.min(Math.max(0, Number(snap.index) || 0), snap.queue.length - 1);
    const track = snap.queue[idx];
    if (!track) return false;
    spotubeQueue = snap.queue;
    currentSpotubeIndex = idx;
    activeHomePlaylistKey = snap.playlistKey || snap.playlistTitle || null;
    if (snap.playlistTitle && homePlaylistTitle) {
      homePlaylistTitle.textContent = snap.playlistTitle;
    }
    homePanelTracks = snap.queue;

    if (snap.source === "youtube" || track.kind === "youtube" || track.videoId) {
      currentSource = "youtube";
      activeYoutubeItem = track;
      const art = safeExternalUrl(track.artworkUrl) || (track.videoId ? `https://i.ytimg.com/vi/${track.videoId}/hqdefault.jpg` : null);
      if (youtubeShellPosterImg && art) {
        youtubeShellPosterImg.src = art;
      }
      updatePlayerText(track.title || "YouTube", track.channel || track.artist || "YouTube");
      updatePlayerCover("#000", art);
      updatePlayerTime("0:00", track.duration || "Video");
      renderExpandedQueue();
      syncExpandedPlayerActions();
      updateActiveHomePlaylistCards();
      return true;
    }

    const url = safeExternalUrl(track?.streamUrl, true);
    if (!url) return false;
    currentSource = "spotube";
    localAudio.src = url;
    const resumeTime = Math.max(0, Number(snap.positionSeconds) || 0);
    if (resumeTime > 0) {
      localAudio.addEventListener("loadedmetadata", () => {
        if (Number.isFinite(localAudio.duration) && resumeTime < localAudio.duration) {
          localAudio.currentTime = resumeTime;
        }
      }, { once: true });
    }
    updatePlayerText(track.title, track.artist);
    updatePlayerCover(track.color || spotubeTrackColors[idx % spotubeTrackColors.length], safeExternalUrl(track.artworkUrl));
    updatePlayerTime(formatDuration(resumeTime), track.duration || "--:--");
    renderExpandedQueue();
    syncExpandedPlayerActions();
    updateActiveHomePlaylistCards();
    return true;
  } catch {
    return false;
  }
}

function playSpotubeTrack(queue, index, context = null) {
  const track = queue?.[index];
  const streamUrl = resolvePlayableUrl(track);
  if (!track || !streamUrl) {
    showToast("This track does not have a playable stream URL.");
    return;
  }
  const playIntent = ++playbackIntentToken;
  stopYoutubeVideo();
  currentSource = "spotube";
  currentLocalIndex = -1;
  currentStreamIndex = -1;
  spotubeQueue = queue;
  currentSpotubeIndex = index;
  activeSpotubeContext = context;
  localAudio.pause();
  localAudio.src = streamUrl;
  localAudio.load();
  updatePlayerText(track.title, track.artist);
  updatePlayerCover(track.color || spotubeTrackColors[index % spotubeTrackColors.length], safeExternalUrl(track.artworkUrl));
  updatePlayerTime("0:00", track.duration || "--:--");
  document.querySelectorAll(".player-progress").forEach((range) => {
    range.value = "0";
    range.disabled = false;
  });
  updatePlayButton(false);
  renderExpandedQueue();
  syncExpandedPlayerActions();
  saveWebPlaybackSnapshot();
  localAudio.play().catch((error) => {
    if (playIntent !== playbackIntentToken) return;
    console.error(`Lowkey could not stream "${track.title}":`, error);
    showToast("Playback was blocked or the stream is unavailable. Tap Play to retry.");
  });
}

function playbackButtonIconHtml(isPlayingState) {
  if (isPlayingState) {
    return `<span class="play-icon-stage is-eq" aria-hidden="true"><svg class="eq-bars-svg" viewBox="0 0 24 24" width="16" height="16" fill="currentColor"><rect class="eq-bar eq-bar-1" x="4" y="6" width="3.8" height="12" rx="1.9" /><rect class="eq-bar eq-bar-2" x="10.1" y="4" width="3.8" height="16" rx="1.9" /><rect class="eq-bar eq-bar-3" x="16.2" y="7" width="3.8" height="11" rx="1.9" /></svg></span>`;
  }
  return `<span class="play-icon-stage is-arrow" aria-hidden="true"><svg class="play-arrow-svg" viewBox="0 0 24 24" width="16" height="16" fill="currentColor"><path d="M8.5 5.4C7.7 4.9 7 5.4 7 6.3v11.4c0 .9.7 1.4 1.5.9l9.6-5.7c.8-.45.8-1.35 0-1.8L8.5 5.4z" /></svg></span>`;
}

function updatePlayButton(value) {
  playing = value;
  if (expandedPlayer) expandedPlayer.classList.toggle("is-playing", value);
  playerBar.classList.toggle("is-playing", value);
  setMediaSessionPlaybackState(value);
  document.querySelectorAll(".main-play").forEach((button) => {
    button.innerHTML = playbackButtonIconHtml(playing);
    button.setAttribute("aria-label", playing ? "Pause" : "Play");
    button.title = playing ? "Pause playback" : "Play";
    button.classList.toggle("is-playing", value);
  });
  const activeSpotubeTrack = currentSource === "spotube" ? spotubeQueue[currentSpotubeIndex] : null;
  document.querySelectorAll(".track-row[data-index]").forEach((row) => {
    const index = Number(row.dataset.index);
    const active = (currentSource === "demo" && index === currentTrack)
      || (currentSource === "spotube" && activeSpotubeContext?.type === "discover" && isSameSpotubeTrack(activeSpotubeTrack, tracks[index]));
    row.classList.toggle("is-playing", active);
    const numberEl = row.querySelector(".track-number");
    if (numberEl) {
      numberEl.textContent = active && playing ? "♫" : String(row.dataset.position).padStart(2, "0");
    }
  });
  document.querySelectorAll("[data-spotube-list]").forEach((container) => {
    const listKind = container.dataset.spotubeList;
    const listTracks = listKind === "search" ? lastSearchTracks : homePanelTracks;
    container.querySelectorAll(".track-row[data-spotube-index]").forEach((row) => {
      const idx = Number(row.dataset.spotubeIndex);
      const track = listTracks[idx];
      const active = currentSource === "spotube" && isSameSpotubeTrack(activeSpotubeTrack, track);
      row.classList.toggle("is-playing", active);
      const playBtn = row.querySelector(".track-row-play");
      if (playBtn) {
        playBtn.innerHTML = playbackButtonIconHtml(active && playing);
        playBtn.setAttribute("aria-label", `${active && playing ? "Pause" : "Play"} ${track?.title || "track"}`);
      }
    });
  });
  document.querySelectorAll(".local-track-row:not(.linked-audio-row)").forEach((row) => {
    const active = currentSource === "local" && Number(row.dataset.localIndex) === currentLocalIndex;
    row.classList.toggle("is-playing", active);
    row.querySelector(".local-track-icon").textContent = active && playing ? "♫" : "♪";
    const button = row.querySelector(".local-track-play");
    const title = localTracks[Number(row.dataset.localIndex)]?.title || "track";
    button.innerHTML = playbackButtonIconHtml(active && playing);
    button.setAttribute("aria-label", `${active && playing ? "Pause" : "Play"} ${title}`);
  });
  document.querySelectorAll(".linked-audio-row").forEach((row) => {
    const active = currentSource === "local" && Number(row.dataset.streamIndex) === currentStreamIndex;
    row.classList.toggle("is-playing", active);
    row.querySelector(".local-track-icon").textContent = active && playing ? "♫" : "↗";
    const button = row.querySelector(".local-track-play");
    const title = streamTracks[Number(row.dataset.streamIndex)]?.title || "stream";
    button.innerHTML = playbackButtonIconHtml(active && playing);
    button.setAttribute("aria-label", `${active && playing ? "Pause" : "Play"} ${title}`);
  });
  document.querySelectorAll(".offline-track-row").forEach((row) => {
    const idx = Number(row.dataset.offlineIndex);
    const track = offlineTracks[idx];
    const active = currentSource === "spotube" && isSameSpotubeTrack(activeSpotubeTrack, track);
    row.classList.toggle("is-playing", active);
    const icon = row.querySelector(".local-track-icon");
    if (icon) icon.textContent = active && playing ? "♫" : "↓";
    const button = row.querySelector(".local-track-play");
    if (button) {
      button.innerHTML = playbackButtonIconHtml(active && playing);
      button.setAttribute("aria-label", `${active && playing ? "Pause" : "Play"} ${track?.title || "offline track"}`);
    }
  });
  renderExpandedQueue();
  syncExpandedPlayerActions();
  if (searchYoutubeResults && lastSearchYoutubeTracks.length) {
    renderYoutubeSearchResults(lastSearchYoutubeTracks);
  }
  if (playing) schedulePlaybackProgressUpdate();
  else stopPlaybackProgressUpdates();
}

function playAdjacentTrack(direction) {
  if (spotubeQueue.length && (currentSource === "spotube" || currentSource === "youtube")) {
    const index = shuffleEnabled && spotubeQueue.length > 1
      ? (currentSpotubeIndex + 1 + Math.floor(Math.random() * (spotubeQueue.length - 1))) % spotubeQueue.length
      : (currentSpotubeIndex + direction + spotubeQueue.length) % spotubeQueue.length;
    playQueueItem(spotubeQueue, index, { ...(activeSpotubeContext || {}), usesQueue: true });
    return;
  }
  if (currentSource === "youtube" && youtubeItems.length) {
    const index = shuffleEnabled
      ? Math.floor(Math.random() * youtubeItems.length)
      : (currentYoutubeIndex + direction + youtubeItems.length) % youtubeItems.length;
    playYoutubeVideo(index);
    return;
  }
  if (currentSource === "local" && currentStreamIndex >= 0 && streamTracks.length) {
    const index = shuffleEnabled
      ? (currentStreamIndex + 1 + Math.floor(Math.random() * Math.max(1, streamTracks.length - 1))) % streamTracks.length
      : (currentStreamIndex + direction + streamTracks.length) % streamTracks.length;
    playLinkedAudioTrack(index);
    return;
  }
  if (currentSource === "local" && localTracks.length) {
    const index = shuffleEnabled
      ? (currentLocalIndex + 1 + Math.floor(Math.random() * Math.max(1, localTracks.length - 1))) % localTracks.length
      : (currentLocalIndex + direction + localTracks.length) % localTracks.length;
    playLocalTrack(index);
    return;
  }
  const nextIndex = (currentTrack + direction + tracks.length) % tracks.length;
  void streamDiscoverTrack(nextIndex);
}

function showTrackRights(track) {
  const sourceUrl = safeExternalUrl(track.sourceUrl);
  const channelUrl = safeExternalUrl(track.channelUrl);
  const licenseUrl = safeExternalUrl(track.licenseUrl);
  let reuseStatus = "Unverified — no provider license or permission data is available.";
  if (track.redistributionAllowed === true) reuseStatus = "Provider metadata indicates redistribution is allowed. Confirm the linked license and its conditions.";
  if (track.redistributionAllowed === false) reuseStatus = "Provider metadata indicates redistribution is not allowed.";

  const source = track.provider
    ? `${escapeHtml(track.provider)}${sourceUrl ? ` · <a href="${escapeHtml(sourceUrl)}" target="_blank" rel="noopener noreferrer">Open original source ↗</a>` : ""}`
    : "No provider connected — sample track metadata";
  const license = track.licenseName
    ? `${escapeHtml(track.licenseName)}${licenseUrl ? ` · <a href="${escapeHtml(licenseUrl)}" target="_blank" rel="noopener noreferrer">Read license ↗</a>` : ""}`
    : "Not provided";
  const creditLines = Array.isArray(track.creditLines) && track.creditLines.length
    ? `<div><dt>Credits found in description</dt><dd>${track.creditLines.map((line) => escapeHtml(line)).join("<br>")}</dd></div>`
    : "";
  const tags = Array.isArray(track.tags) && track.tags.length
    ? `<div><dt>YouTube tags</dt><dd>${track.tags.map((tag) => escapeHtml(tag)).join(", ")}</dd></div>`
    : "";
  const description = track.description
    ? `<div><dt>Video description</dt><dd class="rights-description">${escapeHtml(track.description)}</dd></div>`
    : "";
  const creditsStatus = track.creditsStatus
    ? `<div><dt>Credits lookup</dt><dd>${escapeHtml(track.creditsStatus)}</dd></div>`
    : "";

  rightsDetails.innerHTML = `
    <dl>
      <div><dt>Track</dt><dd>${escapeHtml(track.title)}</dd></div>
      <div><dt>Artist credit</dt><dd>${escapeHtml(track.artist || "Not provided")}</dd></div>
      ${track.channel ? `<div><dt>Channel</dt><dd>${channelUrl ? `<a href="${escapeHtml(channelUrl)}" target="_blank" rel="noopener noreferrer">${escapeHtml(track.channel)} ↗</a>` : escapeHtml(track.channel)}</dd></div>` : ""}
      <div><dt>${escapeHtml(track.collectionLabel || "Album")}</dt><dd>${escapeHtml(track.album || "Not provided")}</dd></div>
      <div><dt>Rights holder</dt><dd>${escapeHtml(track.rightsHolder || "Not provided")}</dd></div>
      <div><dt>Source</dt><dd>${source}</dd></div>
      <div><dt>License</dt><dd>${license}</dd></div>
      ${creditsStatus}
      ${creditLines}
      ${tags}
      ${description}
      <div class="reuse-status"><dt>Redistribution</dt><dd>${escapeHtml(reuseStatus)}</dd></div>
    </dl>`;
  if (!rightsDialog.open) rightsDialog.showModal();
}

function setTrack(index) {
  playbackIntentToken += 1;
  cancelPendingSearchMix();
  stopYoutubeVideo();
  localAudio.pause();
  if (currentSource === "youtube" || currentSource === "local" || currentSource === "spotube") {
    currentSource = "demo";
    currentLocalIndex = -1;
    currentStreamIndex = -1;
    currentSpotubeIndex = -1;
    activeSpotubeContext = null;
  }
  currentTrack = (index + tracks.length) % tracks.length;
  const track = tracks[currentTrack];
  updatePlayerText(`${track.title} — ${track.artist.toLowerCase()}`, track.artist);
  updatePlayerCover(track.color);
  updatePlayerTime("0:00", track.duration);
  document.querySelectorAll(".player-progress").forEach((range) => {
    range.value = "0";
    range.disabled = true;
  });
  updatePlayButton(false);
}

function isAudioActuallyPlaying() {
  if (!localAudio.paused && !localAudio.ended) return true;
  if (currentSource === "youtube" && youtubePlayerReady && youtubePlayer && typeof youtubePlayer.getPlayerState === "function") {
    const state = youtubePlayer.getPlayerState();
    const states = window.YT?.PlayerState;
    if (states && (state === states.PLAYING || state === states.BUFFERING)) return true;
  }
  return false;
}

function setPlaying(value) {
  if (!value) {
    playbackIntentToken += 1;
    youtubePendingPause = true;
    localAudio.pause();
    if (currentSource === "youtube") {
      if (youtubePlayerReady && youtubePlayer) {
        try { youtubePlayer.pauseVideo(); } catch {}
      }
    } else if (youtubePlayer) {
      stopYoutubeVideo();
    }
    updatePlayButton(false);
    return;
  }
  youtubePendingPause = false;
  if (currentSource === "youtube") {
    localAudio.pause();
    if (!youtubePlayerReady || !youtubePlayer) {
      if (activeYoutubeItem) {
        startYoutubePlayback(activeYoutubeItem, { openFull: !expandedPlayer.hidden, keepRetryCount: true });
      } else {
        showToast("The YouTube player is still loading. Try again in a moment.");
      }
      return;
    }
    youtubePlayer.playVideo();
    return;
  }
  if (currentSource === "local" || currentSource === "spotube") {
    if (youtubePlayer) stopYoutubeVideo();
    localAudio.play().catch((error) => {
      console.error("Lowkey could not resume audio:", error);
      showToast("This stream could not be played by your browser.");
    });
    return;
  }
  void streamDiscoverTrack(currentTrack);
}

function showToast(message, options = {}) {
  const toast = document.querySelector("#toast");
  if (!toast) return;
  const { actionLabel = "", onAction = null, duration = actionLabel ? 4200 : 2200 } = options || {};
  toast.replaceChildren();
  toast.classList.toggle("has-action", Boolean(actionLabel && typeof onAction === "function"));
  const textNode = document.createElement("span");
  textNode.textContent = message;
  toast.appendChild(textNode);
  if (actionLabel && typeof onAction === "function") {
    const actionBtn = document.createElement("button");
    actionBtn.type = "button";
    actionBtn.className = "toast-action";
    actionBtn.textContent = actionLabel;
    actionBtn.addEventListener("click", () => {
      clearTimeout(toastTimer);
      toast.classList.remove("show", "has-action");
      onAction();
    });
    toast.appendChild(actionBtn);
  }
  toast.classList.add("show");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    toast.classList.remove("show", "has-action");
  }, duration);
}

function saveUserPlaylists() {
  try {
    const items = playlists
      .filter((playlist) => playlist.userCreated)
      .map((playlist) => ({
        name: playlist.name,
        thumbStyle: playlist.thumbStyle || "auto",
        color: playlist.color || "art-lime",
        mood: playlist.mood || "auto",
        query: playlist.query || "",
        coverImages: Array.isArray(playlist.coverImages) ? playlist.coverImages.slice(0, 4) : []
      }));
    localStorage.setItem(userPlaylistStorageKey, JSON.stringify(items));
    return true;
  } catch (error) {
    console.error("Lowkey could not save playlists:", error);
    return false;
  }
}

function setYoutubeStatus(message, isError = false) {
  youtubeStatus.textContent = message;
  youtubeStatus.dataset.error = String(isError);
}

function showYoutubeApiError(body, status) {
  const reason = body?.error?.errors?.[0]?.reason;
  if (reason === "channelNotFound") {
    youtubeChannelHelp.hidden = false;
    const error = new Error("YouTube sign-in worked, but no YouTube channel was found for this account.");
    error.reason = reason;
    return error;
  }
  if (reason === "accessNotConfigured") {
    return new Error("YouTube Data API v3 is not enabled for this app. Ask the Lowkey app administrator to check Google Cloud setup.");
  }
  if (reason === "quotaExceeded") {
    return new Error("YouTube API quota has been reached. Try again later.");
  }
  if (reason === "insufficientPermissions") {
    return new Error("Google did not grant YouTube read-only access. Disconnect and sign in again, approving the requested permission.");
  }
  return new Error(body?.error?.message || `YouTube API request failed (HTTP ${status}).`);
}

function setYoutubeConnectionState(connected) {
  youtubeConnectionState.textContent = connected
    ? "Connected · Google"
    : (youtubeApiKey ? "Ready · API key" : "Ready · Sign-in-free search");
  youtubeConnectButton.hidden = connected;
  youtubeDisconnectButton.hidden = !connected;
  youtubeLibrary.hidden = !connected;
  youtubeHomeSection.hidden = !connected;
}

function loadGoogleIdentityScript() {
  return new Promise((resolve, reject) => {
    if (window.google?.accounts?.oauth2) {
      resolve();
      return;
    }
    const script = document.createElement("script");
    script.src = "https://accounts.google.com/gsi/client";
    script.async = true;
    script.onload = () => {
      if (window.google?.accounts?.oauth2) resolve();
      else reject(new Error("Google sign-in loaded without its OAuth client."));
    };
    script.onerror = () => reject(new Error("Google sign-in could not be loaded."));
    document.head.append(script);
  });
}

async function fetchYoutubeApi(resource, parameters) {
  if (!youtubeAccessToken) throw new Error("Your Google sign-in has expired. Connect YouTube again.");
  const url = new URL(`https://youtube.googleapis.com/youtube/v3/${resource}`);
  for (const [key, value] of Object.entries(parameters)) {
    if (value !== undefined && value !== null) url.searchParams.set(key, String(value));
  }
  const response = await fetch(url, {
    headers: { Authorization: `Bearer ${youtubeAccessToken}` }
  });
  const body = await response.json();
  if (response.status === 401) {
    youtubeAccessToken = null;
    setYoutubeConnectionState(false);
    throw new Error("Your Google sign-in expired. Connect YouTube again.");
  }
  if (!response.ok) throw showYoutubeApiError(body, response.status);
  return body;
}

async function loadYoutubePlaylists() {
  setYoutubeStatus("Loading your YouTube playlists…");
  youtubePlaylistList.replaceChildren();
  youtubePlaylistTracks.replaceChildren();
  youtubePlaylistTracks.hidden = true;
  youtubePlaylists = [];
  youtubeRecommendedPlaylists = [];
  youtubeHomeRecommendations.replaceChildren();
  youtubeHomeStatus.textContent = "Finding public YouTube playlists…";
  youtubeHomeStatus.removeAttribute("data-error");
  try {
    let pageToken;
    do {
      const page = await fetchYoutubeApi("playlists", {
        part: "snippet,contentDetails",
        mine: true,
        maxResults: 50,
        pageToken
      });
      if (Array.isArray(page.items)) youtubePlaylists.push(...page.items);
      pageToken = page.nextPageToken;
    } while (pageToken);

    youtubePlaylistList.innerHTML = youtubePlaylists.length
      ? youtubePlaylists.map((playlist, index) => `
        <button class="youtube-playlist-card" type="button" data-youtube-playlist="${index}">
          <span><strong>${escapeHtml(playlist.snippet?.title || "Untitled playlist")}</strong><small>${Number(playlist.contentDetails?.itemCount) || 0} ${Number(playlist.contentDetails?.itemCount) === 1 ? "video" : "videos"}</small></span>
          <span aria-hidden="true">Open →</span>
        </button>`).join("")
      : '<div class="empty-state">No playlists were found on this YouTube account.</div>';
    setYoutubeStatus(`${youtubePlaylists.length} ${youtubePlaylists.length === 1 ? "playlist" : "playlists"} loaded.`);
    void loadYoutubeRecommendations();
  } catch (error) {
    console.error("Lowkey could not load YouTube playlists:", error);
    if (error.reason === "channelNotFound") {
      youtubePlaylistList.innerHTML = '<div class="empty-state">This Google account has no YouTube channel, so personal playlists are unavailable.</div>';
      setYoutubeStatus("Google connected. Loading public YouTube playlists on Home instead.");
      void loadYoutubeRecommendations();
      return;
    }
    setYoutubeStatus(error.message || "Could not load YouTube playlists. Check your connection and API setup.", true);
  }
}

async function loadYoutubeRecommendations() {
  youtubeHomeStatus.textContent = "Finding public YouTube music playlists…";
  youtubeHomeStatus.removeAttribute("data-error");
  youtubeHomeRecommendations.replaceChildren();
  youtubeRecommendedPlaylists = [];
  try {
    const preset = regionalPresetCatalog[locationConfig.location] || regionalPresetCatalog.global;
    const styles = locationConfig.regionalStyles.length ? locationConfig.regionalStyles : preset.defaultStyles;
    const eraWord = getEraSeedWord(locationConfig.eraStyle);
    const ytQuery = locationConfig.location !== "global"
      ? [eraWord, preset.label, styles[0] || "", "music playlists"].filter(Boolean).join(" ")
      : [eraWord, "music playlists"].filter(Boolean).join(" ");
    const result = await fetchYoutubeApi("search", {
      part: "snippet",
      q: ytQuery,
      type: "playlist",
      order: "viewCount",
      regionCode: preset.storeCode || undefined,
      maxResults: 8
    });
    youtubeRecommendedPlaylists = (Array.isArray(result.items) ? result.items : [])
      .filter((item) => /^[A-Za-z0-9_-]{10,100}$/.test(item.id?.playlistId || ""))
      .map((item) => ({
        id: item.id.playlistId,
        title: item.snippet?.title || "YouTube playlist",
        channel: item.snippet?.channelTitle || "YouTube"
      }));
    youtubeHomeRecommendations.innerHTML = youtubeRecommendedPlaylists.length
      ? youtubeRecommendedPlaylists.map((playlist, index) => `
        <button class="youtube-playlist-card" type="button" data-youtube-recommended="${index}" aria-label="Browse ${escapeHtml(playlist.title)} in Lowkey.">
          <span><strong>${escapeHtml(playlist.title)}</strong><small>${escapeHtml(playlist.channel)} · Public playlist</small></span>
          <span>Info</span>
        </button>`).join("")
      : '<div class="empty-state">No public playlists were found.</div>';
    youtubeHomeStatus.textContent = youtubeRecommendedPlaylists.length
      ? `${youtubeRecommendedPlaylists.length} public playlists found. Choose a video to watch it in Lowkey’s embedded YouTube player.`
      : "No public YouTube playlists were found.";
  } catch (error) {
    console.error("Lowkey could not load public YouTube playlists:", error);
    youtubeHomeStatus.textContent = error.message || "Could not load public YouTube playlists.";
    youtubeHomeStatus.dataset.error = "true";
  }
}

async function loadYoutubePlaylistItems(playlist) {
  if (!/^[A-Za-z0-9_-]{10,100}$/.test(playlist?.id || "")) return;
  youtubeCurrentPlaylist = playlist;
  youtubeItems = [];
  if (currentSource === "youtube") {
    stopYoutubeVideo();
    setTrack(0);
  }
  youtubePlaylistTracks.hidden = false;
  youtubePlaylistTracks.innerHTML = '<div class="empty-state">Loading playlist videos…</div>';
  try {
    let pageToken;
    do {
      const page = await fetchYoutubeApi("playlistItems", {
        part: "snippet,contentDetails",
        playlistId: playlist.id,
        maxResults: 50,
        pageToken
      });
      if (Array.isArray(page.items)) youtubeItems.push(...page.items);
      pageToken = page.nextPageToken;
    } while (pageToken);

    youtubeItems = youtubeItems.filter((item) =>
      /^[A-Za-z0-9_-]{11}$/.test(item.contentDetails?.videoId || item.snippet?.resourceId?.videoId || "")
    );
    youtubePlaylistTracks.innerHTML = youtubeItems.length
      ? youtubeItems.map((item, itemIndex) => `
        <div class="youtube-video-row">
          <button class="youtube-video-select" type="button" data-youtube-video="${itemIndex}" aria-label="Play ${escapeHtml(item.snippet?.title || "YouTube video")} in Lowkey">
            <span class="youtube-video-index">${String(itemIndex + 1).padStart(2, "0")}</span>
            <span class="youtube-video-copy"><strong>${escapeHtml(item.snippet?.title || "Untitled video")}</strong><small>${escapeHtml(item.snippet?.videoOwnerChannelTitle || "YouTube")}</small></span>
            <span class="youtube-video-play">Play video</span>
          </button>
          <button class="youtube-video-details" type="button" data-youtube-details="${itemIndex}" aria-label="Credits and rights for ${escapeHtml(item.snippet?.title || "YouTube video")}" title="Credits and rights">i</button>
        </div>`).join("")
      : '<div class="empty-state">This playlist has no available videos.</div>';
  } catch (error) {
    console.error("Lowkey could not load YouTube playlist videos:", error);
    youtubePlaylistTracks.innerHTML = `<div class="empty-state">${escapeHtml(error.message || "Could not load this playlist.")}</div>`;
  }
}

function showYoutubeItemRights(item) {
  const videoId = item.contentDetails?.videoId || item.snippet?.resourceId?.videoId;
  const channelId = item.snippet?.videoOwnerChannelId;
  const requestId = ++youtubeCreditsRequestId;
  const baseTrack = {
    title: item.snippet?.title || "Untitled video",
    artist: "Not provided by YouTube video metadata",
    channel: item.snippet?.videoOwnerChannelTitle || item.snippet?.channelTitle || "Not provided",
    channelUrl: /^[A-Za-z0-9_-]+$/.test(channelId || "")
      ? `https://www.youtube.com/channel/${channelId}`
      : null,
    album: youtubeCurrentPlaylist?.snippet?.title || youtubeCurrentPlaylist?.title || "YouTube playlist",
    collectionLabel: "Playlist",
    rightsHolder: null,
    provider: "YouTube",
    sourceUrl: /^[A-Za-z0-9_-]{11}$/.test(videoId || "") ? `https://www.youtube.com/watch?v=${videoId}` : null,
    licenseName: null,
    licenseUrl: null,
    redistributionAllowed: null
  };
  const cachedMetadata = youtubeVideoMetadata.get(videoId);
  showTrackRights({
    ...baseTrack,
    ...cachedMetadata,
    creditsStatus: cachedMetadata ? null : "Loading video details from YouTube…"
  });
  if (cachedMetadata || !/^[A-Za-z0-9_-]{11}$/.test(videoId || "")) return;

  fetchYoutubeApi("videos", { part: "snippet", id: videoId })
    .then((result) => {
      const snippet = result.items?.[0]?.snippet;
      if (!snippet) throw new Error("YouTube did not return details for this video.");
      const description = typeof snippet.description === "string" ? snippet.description : "";
      const creditLines = description.split(/\r?\n/)
        .map((line) => line.trim())
        .filter((line) => /(?:artist|featur(?:ing|ed)|prod(?:uced|ucer|\.?)|mix(?:ed|ing|er)|master(?:ed|ing|ing engineer)|writ(?:ten|er)|compos(?:ed|er)|vocals?|credits?|director)\s*[:—-]/i.test(line))
        .slice(0, 30);
      const metadata = {
        artist: baseTrack.artist,
        channel: snippet.channelTitle || baseTrack.channel,
        channelUrl: /^[A-Za-z0-9_-]+$/.test(snippet.channelId || "")
          ? `https://www.youtube.com/channel/${snippet.channelId}`
          : baseTrack.channelUrl,
        description,
        creditLines,
        tags: Array.isArray(snippet.tags) ? snippet.tags.slice(0, 50) : []
      };
      youtubeVideoMetadata.set(videoId, metadata);
      if (requestId === youtubeCreditsRequestId && rightsDialog.open) {
        showTrackRights({ ...baseTrack, ...metadata });
      }
    })
    .catch((error) => {
      console.error("Lowkey could not load YouTube video credits:", error);
      if (requestId === youtubeCreditsRequestId && rightsDialog.open) {
        showTrackRights({
          ...baseTrack,
          creditsStatus: error.message || "YouTube video details could not be loaded."
        });
      }
    });
}

function disconnectYoutube(message = "Your Google account is disconnected.") {
  if (currentSource === "youtube") {
    stopYoutubeVideo();
    currentSource = "demo";
    setTrack(0);
  }
  if (youtubeAccessToken && window.google?.accounts?.oauth2) {
    window.google.accounts.oauth2.revoke(youtubeAccessToken, () => {});
  }
  youtubeAccessToken = null;
  youtubeTokenClient = null;
  youtubePlaylists = [];
  youtubeItems = [];
  youtubePlaylistList.replaceChildren();
  youtubePlaylistTracks.replaceChildren();
  youtubePlaylistTracks.hidden = true;
  youtubeChannelHelp.hidden = true;
  setYoutubeConnectionState(false);
  setYoutubeStatus(message);
}

async function completeYoutubeConnection(response) {
  if (response.error || !response.access_token) {
    setYoutubeStatus(response.error_description || response.error || "Google sign-in did not grant access.", true);
    setYoutubeConnectionState(false);
    return;
  }
  youtubeAccessToken = response.access_token;
  setYoutubeConnectionState(true);
  await loadYoutubePlaylists();
}

loadGoogleIdentityScript()
  .then(() => {
    youtubeConnectButton.disabled = false;
    youtubeConnectButton.textContent = "Sign in with Google";
  })
  .catch((error) => {
    console.error("Lowkey could not load Google sign-in:", error);
    youtubeConnectButton.textContent = "Google sign-in unavailable";
    setYoutubeStatus("Google sign-in could not be loaded. Check your connection and try again.", true);
  });

youtubeConnectButton.addEventListener("click", () => {
  try {
    if (!window.google?.accounts?.oauth2) throw new Error("Google sign-in is not ready. Reload and try again.");
    youtubeTokenClient = window.google.accounts.oauth2.initTokenClient({
      client_id: youtubeClientId,
      scope: "https://www.googleapis.com/auth/youtube.readonly",
      callback: completeYoutubeConnection,
      error_callback: (error) => {
        console.error("Google sign-in popup failed:", error);
        setYoutubeStatus(error.message || "Google sign-in was blocked or failed.", true);
      }
    });
    youtubeTokenClient.requestAccessToken({ prompt: "select_account" });
  } catch (error) {
    setYoutubeStatus(error.message || "Could not start Google sign-in.", true);
  }
});

youtubeDisconnectButton.addEventListener("click", () => disconnectYoutube());
youtubePlaylistList.addEventListener("click", (event) => {
  const button = event.target.closest("[data-youtube-playlist]");
  if (button) loadYoutubePlaylistItems(youtubePlaylists[Number(button.dataset.youtubePlaylist)]);
});
youtubeHomeRecommendations.addEventListener("click", (event) => {
  const button = event.target.closest("[data-youtube-recommended]");
  if (!button) return;
  const playlist = youtubeRecommendedPlaylists[Number(button.dataset.youtubeRecommended)];
  if (!playlist) return;
  window.location.hash = "#settings";
  void loadYoutubePlaylistItems(playlist);
});
youtubePlaylistTracks.addEventListener("click", (event) => {
  const details = event.target.closest("[data-youtube-details]");
  if (details) {
    const item = youtubeItems[Number(details.dataset.youtubeDetails)];
    if (item) showYoutubeItemRights(item);
    return;
  }
  const button = event.target.closest("[data-youtube-video]");
  if (button) playYoutubeVideo(Number(button.dataset.youtubeVideo));
});

renderPlaylists();
renderTracks();
renderLocalTracks();
renderLinkedAudioTracks();
setTrack(0);
restoreMusicFolder();

const spotubeConfigKey = "lowkey-spotube-config";
function loadSpotubeConfig() {
  try {
    const raw = localStorage.getItem(spotubeConfigKey);
    if (!raw) return { provider: "hybrid", bridgeUrl: "", jamendoClientId: "" };
    const parsed = JSON.parse(raw);
    const provider = ["hybrid", "audius", "archive", "bridge"].includes(parsed?.provider) ? parsed.provider : "hybrid";
    const bridgeUrl = typeof parsed?.bridgeUrl === "string" ? parsed.bridgeUrl.trim() : "";
    const jamendoClientId = typeof parsed?.jamendoClientId === "string" ? parsed.jamendoClientId.trim() : "";
    return { provider, bridgeUrl, jamendoClientId };
  } catch {
    return { provider: "hybrid", bridgeUrl: "", jamendoClientId: "" };
  }
}

const spotubeConfig = loadSpotubeConfig();
function saveSpotubeConfig() {
  try {
    localStorage.setItem(spotubeConfigKey, JSON.stringify(spotubeConfig));
  } catch (error) {
    console.error("Lowkey could not save Spotube preferences:", error);
  }
}

function updateSpotubeSettingsUi(statusMessage = null, isError = false) {
  spotubeProviderSelect.value = spotubeConfig.provider;
  spotubeBridgeUrlInput.value = spotubeConfig.bridgeUrl;
  spotubeBridgeForm.hidden = spotubeConfig.provider !== "bridge";
  if (spotubeJamendoInput) spotubeJamendoInput.value = spotubeConfig.jamendoClientId;
  if (spotubeJamendoClear) spotubeJamendoClear.hidden = !spotubeConfig.jamendoClientId;
  const labels = {
    hybrid: spotubeConfig.jamendoClientId ? "Connected · Open providers + Jamendo" : "Connected · Open providers",
    audius: "Connected · Audius full tracks",
    archive: "Connected · Internet Archive audio",
    bridge: spotubeConfig.bridgeUrl ? "Bridge configured" : "Bridge URL needed"
  };
  spotubeConnectionState.textContent = labels[spotubeConfig.provider] || "Connected";
  if (statusMessage !== null) {
    spotubeStatus.textContent = statusMessage;
    spotubeStatus.dataset.error = String(isError);
  }
}
updateSpotubeSettingsUi();

function searchJamendoTracks(query, limit = 8, signal) {
  return searchJamendoTracksRaw(query, limit, signal, spotubeConfig.jamendoClientId);
}

function searchCatalogTracks() {
  // Catalog platform is hidden and disabled in the backend.
  return Promise.resolve([]);
}

function searchBridgeTracks(query, limit = 12, signal) {
  return searchBridgeTracksRaw(query, limit, signal, spotubeConfig.bridgeUrl);
}

function searchPodcastTracks() {
  // Open Podcasts platform is hidden and disabled in the backend.
  return Promise.resolve([]);
}

const PLAYLIST_CUSTOMIZATIONS_KEY = "lowkey-playlist-customizations-v1";
let activeHomePlaylistMeta = null;
function loadPlaylistCustomizations() {
  try {
    const raw = localStorage.getItem(PLAYLIST_CUSTOMIZATIONS_KEY);
    const parsed = raw ? JSON.parse(raw) : {};
    return parsed && typeof parsed === "object" ? parsed : {};
  } catch {
    return {};
  }
}
const playlistCustomizations = loadPlaylistCustomizations();
function savePlaylistCustomizations() {
  try {
    localStorage.setItem(PLAYLIST_CUSTOMIZATIONS_KEY, JSON.stringify(playlistCustomizations));
  } catch {}
}
function getEffectivePlaylistMeta(playlistMeta) {
  if (!playlistMeta) return playlistMeta;
  const key = String(playlistMeta.id || playlistMeta.name || "").trim().toLowerCase();
  const custom = playlistCustomizations[key];
  if (!custom) return playlistMeta;
  return {
    ...playlistMeta,
    name: custom.customName || playlistMeta.name,
    sourceMode: custom.sourceMode || "youtube_music"
  };
}
function syncHomePlaylistCover(playlistMeta) {
  if (!homePlaylistCover || !playlistMeta) return;
  homePlaylistCover.innerHTML = buildPlaylistArtHtml(playlistMeta, 0);
}

async function querySpotubeTracks(query, { limit = 10, signal } = {}) {
  const provider = spotubeConfig.provider;
  if (provider === "bridge" && safeExternalUrl(spotubeConfig.bridgeUrl, true)) {
    try {
      const bridgeResults = await searchBridgeTracks(query, limit, signal);
      if (bridgeResults.length) return bridgeResults;
    } catch (error) {
      if (error.name === "AbortError") throw error;
      console.warn("Spotube local bridge unavailable, falling back to open providers:", error);
    }
  }
  if (provider === "audius") return searchAudiusTracks(query, limit, signal);
  if (provider === "archive") return searchArchiveTracks(query, Math.min(limit, 8), signal);

  const results = await Promise.allSettled([
    searchAudiusTracks(query, Math.ceil(limit * 0.6), signal),
    searchJamendoTracks(query, Math.ceil(limit * 0.45), signal),
    searchArchiveTracks(query, Math.min(Math.ceil(limit * 0.45), 5), signal)
  ]);
  const aborted = results.find((res) => res.status === "rejected" && res.reason?.name === "AbortError");
  if (aborted) throw aborted.reason;

  const audiusTracks = results[0].status === "fulfilled" ? results[0].value : [];
  const jamendoTracks = results[1].status === "fulfilled" ? results[1].value : [];
  const archiveTracks = results[2].status === "fulfilled" ? results[2].value : [];
  return [...audiusTracks, ...jamendoTracks, ...archiveTracks];
}

function renderSpotubeTrackRows(container, listTracks, listKind) {
  if (!listTracks.length) {
    container.replaceChildren();
    return;
  }
  const activeTrack = currentSource === "spotube" ? spotubeQueue[currentSpotubeIndex] : null;
  const activeYtId = currentSource === "youtube" ? activeYoutubeItem?.videoId : null;
  container.innerHTML = listTracks.map((track, idx) => {
    const isYoutube = track.kind === "youtube";
    const active = isYoutube
      ? Boolean(activeYtId && track.videoId && activeYtId === track.videoId)
      : (currentSource === "spotube" && isSameSpotubeTrack(activeTrack, track));
    const artwork = safeExternalUrl(track.artworkUrl);
    const symbolText = escapeHtml(track.symbol || (isYoutube ? "▶" : "◎"));
    const coverHtml = artwork
      ? `<img src="${escapeHtml(artwork)}" alt="" loading="lazy" referrerpolicy="no-referrer" data-symbol="${symbolText}" onerror="this.replaceWith(document.createTextNode(this.dataset.symbol || '◎'))" />`
      : symbolText;
    const savedOffline = !isYoutube && !track.isLive && Boolean(findOfflineTrack(track));
    const isDownloading = !isYoutube && downloadingTrackKeys.has(offlineTrackKey(track));
    const sourceMeta = SEARCH_PLATFORMS.find((p) => p.id === track.providerId);
    const isBlockedYoutube = isYoutube && !youtubeEmbeddableOnly && (blockedYoutubeVideoIds.has(track.videoId) || track.embeddable === false);
    const isPreviewOnly = !savedOffline && isTrackPreviewOnly(track);
    let badgeHtml = "";
    if (isBlockedYoutube) {
      const watchUrl = `https://www.youtube.com/watch?v=${encodeURIComponent(track.videoId || "")}`;
      badgeHtml = `<a class="track-badge track-badge-link" href="${escapeHtml(watchUrl)}" target="_blank" rel="noopener noreferrer" aria-label="Open ${escapeHtml(track.title)} on YouTube">YouTube only ↗</a>`;
    } else {
      const baseLabel = savedOffline
        ? "Offline"
        : (sourceMeta
          ? sourceMeta.badge
          : (track.provider || track.streamKind || "Stream"));
      const badgeLabel = isPreviewOnly && !/30[- ]?s(?:econd)?\s+preview/i.test(baseLabel)
        ? `${baseLabel} / 30-second preview`
        : baseLabel;
      badgeHtml = `<span class="track-badge${isPreviewOnly ? " is-preview" : ""}">${escapeHtml(badgeLabel)}</span>`;
    }
    const canDownload = !isYoutube && !track.isLive && !track.needsStreamResolve && Boolean(safeExternalUrl(track.streamUrl, true));
    const downloadActionHtml = canDownload
      ? `<button class="track-action-btn track-download${savedOffline ? " is-saved" : ""}" type="button" data-spotube-download="${idx}" ${isDownloading ? "disabled" : ""} aria-label="${savedOffline ? "Saved offline" : "Download for offline"}: ${escapeHtml(track.title)}" title="${savedOffline ? "Saved in Local → Offline downloads" : "Save for offline listening"}">${isDownloading ? "…" : (savedOffline ? "✓" : "↓")}</button>`
      : '<span aria-hidden="true"></span>';
    return `
      <div class="track-row search-track-row${active ? " is-playing" : ""}" role="listitem" data-spotube-index="${idx}" data-spotube-kind="${escapeHtml(listKind)}">
        <button class="track-row-play" type="button" aria-label="${active && playing ? "Pause" : "Play"} ${escapeHtml(track.title)}">${playbackButtonIconHtml(active && playing)}</button>
        <span class="track-cover" style="background:${escapeHtml(track.color || spotubeTrackColors[idx % spotubeTrackColors.length])}">${coverHtml}</span>
        <span class="track-title"><strong>${escapeHtml(track.title)}</strong><small><span class="track-artist-text">${escapeHtml(track.artist)}</span>${badgeHtml}</small></span>
        <span class="track-album">${escapeHtml(track.album || "")}</span>
        <span class="track-duration">${escapeHtml(track.duration || "--:--")}</span>
        <button class="track-like" type="button" aria-label="Like ${escapeHtml(track.title)}">♡</button>
        <button class="track-action-btn track-queue-add" type="button" data-spotube-queue="${idx}" aria-label="Add ${escapeHtml(track.title)} to queue" title="Add to queue">＋</button>
        ${downloadActionHtml}
        <button class="track-details" type="button" data-spotube-details="${idx}" aria-label="Credits and rights for ${escapeHtml(track.title)}" title="Credits and rights">i</button>
      </div>`;
  }).join("");
}

function updateActiveHomePlaylistCards() {
  document.querySelectorAll(".playlist-card[data-playlist], .playlist-card[data-spotube-home-id], .playlist-card[data-recommended-home-id]").forEach((card) => {
    const key = card.dataset.playlist || card.dataset.spotubeHomeId || card.dataset.recommendedHomeId;
    card.classList.toggle("is-active", Boolean(activeHomePlaylistKey && key === activeHomePlaylistKey));
  });
}

function buildMusicPlaylistQuery(rawQuery, fallbackName = "") {
  const base = String(rawQuery || fallbackName || "")
    .replace(/\b(jukebox|non[- ]?stop|30 min|40 min|1 hour|playlist)\b/gi, "")
    .trim()
    .replace(/\s+/g, " ") || String(fallbackName || "").trim();
  if (!base) return "";
  if (/\b(song|songs|music|hits|track|tracks|audio|official)\b/i.test(base)) {
    return base;
  }
  return `${base} official audio song`;
}

async function openAndStreamHomePlaylist(playlistMeta, { autoPlay = false, navigateHome = false } = {}) {
  if (!playlistMeta) return;
  activeHomePlaylistMeta = playlistMeta;
  const effectiveMeta = getEffectivePlaylistMeta(playlistMeta);
  const sourceMode = effectiveMeta.sourceMode || "youtube_music";
  const isRecommendedMix = Array.isArray(playlistMeta.seedQueries) && playlistMeta.seedQueries.length > 0;
  const youtubeEnabled = typeof isPlatformEnabled === "function" ? isPlatformEnabled("youtube") : true;
  const enabledSig = typeof getEnabledSearchPlatforms === "function"
    ? getEnabledSearchPlatforms().map((p) => p.id).join(",")
    : "all";
  const filterSig = `${sourceMode}:${youtubeEnabled ? 1 : 0}:${youtubeEmbeddableOnly ? 1 : 0}:${enabledSig}`;
  const baseKey = isRecommendedMix
    ? `recommended:${playlistMeta.id}`
    : (playlistMeta.id ? `audius:${playlistMeta.id}` : `mood:${playlistMeta.name}`);
  const cacheKey = `${baseKey}|${filterSig}`;
  activeHomePlaylistKey = playlistMeta.id || playlistMeta.name;
  updateActiveHomePlaylistCards();

  if (navigateHome && pageFromHash() !== "home") {
    window.location.hash = "#home";
  }

  homePlaylistPanel.hidden = false;
  if (homePlaylistEditBar) homePlaylistEditBar.hidden = true;
  const sourceLabel = sourceMode === "open_audio" ? "OPEN AUDIO" : (sourceMode === "hybrid" ? "YOUTUBE MUSIC · HYBRID" : "YOUTUBE MUSIC");
  homePlaylistEyebrow.textContent = isRecommendedMix
    ? `${sourceLabel} · ${String(playlistMeta.mood || "TAILORED").toUpperCase()}`
    : sourceLabel;
  homePlaylistTitle.textContent = effectiveMeta.name;
  syncHomePlaylistCover(effectiveMeta);
  homePlaylistStatus.dataset.error = "false";

  if (playlistTrackCache.has(cacheKey)) {
    homePanelTracks = playlistTrackCache.get(cacheKey);
    homePlaylistStatus.textContent = `${homePanelTracks.length} streamable ${homePanelTracks.length === 1 ? "track" : "tracks"} ready.`;
    updatePlaylistCollageFromTracks(playlistMeta, homePanelTracks);
    renderSpotubeTrackRows(homePlaylistTracks, homePanelTracks, "home");
    if (autoPlay && homePanelTracks.length) {
      playQueueItem(homePanelTracks, 0, { type: "home-playlist", key: cacheKey });
    }
    return;
  }

  const playIntent = autoPlay ? ++playbackIntentToken : playbackIntentToken;

  if (homePlaylistAbortController) homePlaylistAbortController.abort();
  homePlaylistAbortController = new AbortController();
  const { signal } = homePlaylistAbortController;

  homePanelTracks = [];
  homePlaylistTracks.replaceChildren();
  homePlaylistStatus.textContent = youtubeEnabled
    ? `Loading “${playlistMeta.name}” YouTube songs based on Settings filters…`
    : `Loading “${playlistMeta.name}” streams via open providers…`;

  try {
    let loaded = [];
    const excludedSet = new Set(Array.isArray(playlistMeta.excludedTrackKeys) ? playlistMeta.excludedTrackKeys : []);

    if (sourceMode !== "open_audio" && youtubeEnabled) {
      const seeds = isRecommendedMix
        ? playlistMeta.seedQueries.slice(0, 4)
        : [playlistMeta.query || playlistMeta.name];
      const ytBatch = await Promise.allSettled(
        seeds.map((seedQuery) =>
          searchYoutubePublic(
            buildMusicPlaylistQuery(seedQuery, playlistMeta.name),
            isRecommendedMix ? 10 : 15,
            signal,
            { embeddableOnly: true }
          )
        )
      );
      const aborted = ytBatch.find((res) => res.status === "rejected" && res.reason?.name === "AbortError");
      if (aborted) throw aborted.reason;

      const perSeedFiltered = ytBatch.map((res) => {
        if (res.status !== "fulfilled" || !Array.isArray(res.value)) return [];
        const cleanItems = res.value.filter((item) =>
          item?.videoId && item.embeddable !== false && !blockedYoutubeVideoIds.has(item.videoId)
        );
        const singles = cleanItems.filter((item) => isSingleMusicTrack(item));
        return singles.length ? singles : cleanItems;
      });

      const seenYt = new Set();
      const seenNormalizedTitles = new Set();
      const maxLen = perSeedFiltered.reduce((m, arr) => Math.max(m, arr.length), 0);
      for (let round = 0; round < maxLen && loaded.length < 16; round += 1) {
        for (const list of perSeedFiltered) {
          if (round >= list.length || loaded.length >= 16) continue;
          const item = list[round];
          if (!item?.videoId || seenYt.has(item.videoId)) continue;
          const key = offlineTrackKey(item);
          if (excludedSet.has(key)) continue;
          const rawHead = String(item.title || "")
            .toLowerCase()
            .split(/\s*[|\-(\[]\s*/)[0] || "";
          const normTitle = rawHead
            .replace(/\b(official|audio|video|lyrics|lyric|full|song|hd|4k)\b/g, " ")
            .replace(/[^a-z0-9\s]/g, " ")
            .replace(/\s+/g, " ")
            .trim()
            .slice(0, 28);
          if (normTitle.length >= 4 && seenNormalizedTitles.has(normTitle)) continue;
          seenYt.add(item.videoId);
          if (normTitle.length >= 4) seenNormalizedTitles.add(normTitle);
          loaded.push({ ...item, kind: "youtube" });
        }
      }
    }

    let usedPreviewFallback = false;
    if (!loaded.length) {
      if (isRecommendedMix) {
        const seeds = playlistMeta.seedQueries.slice(0, 3);
        const batch = await Promise.allSettled(
          seeds.map((seedQuery) => querySpotubeTracks(seedQuery, { limit: 7, signal }))
        );
        const aborted = batch.find((res) => res.status === "rejected" && res.reason?.name === "AbortError");
        if (aborted) throw aborted.reason;

        const seenTrackKeys = new Set();
        const merged = [];
        const addCandidate = (track) => {
          if (!track || !safeExternalUrl(track.streamUrl, true)) return;
          const key = offlineTrackKey(track);
          if (excludedSet.has(key) || seenTrackKeys.has(key)) return;
          seenTrackKeys.add(key);
          merged.push(track);
        };
        if (Array.isArray(playlistMeta.pinnedTracks)) {
          playlistMeta.pinnedTracks.forEach(addCandidate);
        }
        for (const res of batch) {
          if (res.status === "fulfilled" && Array.isArray(res.value)) {
            res.value.forEach(addCandidate);
          }
        }
        loaded = merged.slice(0, 18);
      } else if (playlistMeta.id && !playlistMeta.regionQueryOnly) {
        loaded = await fetchAudiusPlaylistTracks(playlistMeta.id, signal);
      }
      if (!loaded.length) {
        loaded = await querySpotubeTracks(playlistMeta.query || playlistMeta.name, { limit: 14, signal });
      }
      loaded = loaded.filter((track) => Boolean(safeExternalUrl(track.streamUrl, true)));
      const nonPreview = loaded.filter((track) => !isTrackPreviewOnly(track));
      if (nonPreview.length) {
        loaded = nonPreview;
      } else if (!showPreviewResults) {
        loaded = [];
      } else if (loaded.length) {
        usedPreviewFallback = true;
      }
    }

    if (!loaded.length) {
      homePlaylistStatus.textContent = youtubeEnabled && youtubeEmbeddableOnly
        ? `No restriction-free YouTube songs were returned for “${playlistMeta.name}”. Try turning off Restriction-free in Search/Settings or pick another mix.`
        : `No streamable tracks were returned matching your Settings filters for “${playlistMeta.name}”.`;
      homePlaylistStatus.dataset.error = "true";
      return;
    }
    playlistTrackCache.set(cacheKey, loaded);
    homePanelTracks = loaded;
    updatePlaylistCollageFromTracks(playlistMeta, loaded);
    const isYtPlaylist = loaded.some((item) => item?.kind === "youtube");
    homePlaylistStatus.textContent = isYtPlaylist
      ? `${loaded.length} restriction-free YouTube songs ready`
      : usedPreviewFallback
        ? `${loaded.length} 30s preview tracks loaded (enable YouTube in Settings for full songs)`
        : (isRecommendedMix
          ? `${loaded.length} personalized tracks · ${playlistMeta.subtitle || "Tailored to your search taste"}`
          : `${loaded.length} open audio tracks ready`);
    if (playlistMeta === playlists[0] && featuredMeta) {
      featuredMeta.innerHTML = `<span>${loaded.length} songs</span><i></i><span>${isYtPlaylist ? "YouTube full" : "Open stream"}</span><i></i><span>Ready to play</span>`;
    }
    renderHomePanelTracks();
    if (autoPlay && playIntent === playbackIntentToken) {
      playQueueItem(loaded, 0, { type: "home-playlist", key: cacheKey });
    }
  } catch (error) {
    if (error.name === "AbortError") return;
    console.error("Lowkey could not load Home playlist streams:", error);
    homePlaylistStatus.textContent = error.message || "Could not load playlist streams. Check your network connection.";
    homePlaylistStatus.dataset.error = "true";
  }
}

function renderSpotubeHomePlaylists() {
  if (!spotubeHomePlaylistsContainer) return;
  if (!spotubeHomePlaylists.length) return;
  spotubeHomePlaylistsContainer.innerHTML = spotubeHomePlaylists.map((playlist, index) => `
    <button class="playlist-card" type="button" data-spotube-home-index="${index}" data-spotube-home-id="${escapeHtml(playlist.id)}">
      ${buildPlaylistArtHtml(playlist, index)}
      <span class="card-copy"><strong>${escapeHtml(playlist.name)}</strong><small>${escapeHtml(playlist.creator)} · ${escapeHtml(playlist.count)}</small></span>
      <span class="card-play" aria-label="Stream ${escapeHtml(playlist.name)}">▶</span>
    </button>`).join("");
  updateActiveHomePlaylistCards();
  observePendingCollages(spotubeHomePlaylistsContainer);
}

function renderHomePanelTracks() {
  if (!homePlaylistTracks) return;
  renderSpotubeTrackRows(homePlaylistTracks, homePanelTracks, "home");
}

async function loadSpotubeHomePlaylists() {
  const preset = regionalPresetCatalog[locationConfig.location] || regionalPresetCatalog.global;
  const styles = locationConfig.regionalStyles.length ? locationConfig.regionalStyles : preset.defaultStyles;
  const eraId = locationConfig.eraStyle || "all";

  if (locationConfig.location !== "global" || eraId !== "all") {
    const regionalMixes = buildRegionScopedPlaylists(preset, styles, eraId).slice(0, 4);
    spotubeHomePlaylists = regionalMixes.map((pl, index) => ({
      id: `spotube-${locationConfig.location.toLowerCase()}-${eraId}-${index}`,
      regionQueryOnly: true,
      name: pl.name,
      creator: "Spotube",
      count: pl.count,
      color: pl.color || userPlaylistColors[index % userPlaylistColors.length],
      art: pl.art,
      query: pl.query
    }));
    renderSpotubeHomePlaylists();
    spotubeHomeStatus.dataset.error = "false";
    spotubeHomeStatus.textContent = locationConfig.location !== "global"
      ? `Filtered strictly for ${preset.label}${eraId !== "all" ? ` · ${eraId === "90s" ? "90s Classics" : eraId === "2000s" ? "2000s Nostalgia" : "Latest Modern"}` : ""}. No other regions mixed.`
      : `Filtered for ${eraId === "90s" ? "90s Classics" : eraId === "2000s" ? "2000s Nostalgia" : "Latest Modern"}. Click any playlist to stream.`;
    updateActiveHomePlaylistCards();
    return;
  }

  spotubeHomeStatus.textContent = "Loading streamable playlists from Spotube open providers…";
  spotubeHomeStatus.dataset.error = "false";
  try {
    const payload = await fetchAudiusJson("/v1/playlists/trending?limit=8&app_name=lowkey");
    const items = (Array.isArray(payload?.data) ? payload.data : [])
      .filter((item) => item?.id && item?.playlist_name)
      .slice(0, 4);
    spotubeHomePlaylists = items.map((item, index) => ({
      id: String(item.id),
      name: item.playlist_name,
      creator: item.user?.name || "Spotube",
      count: Number(item.track_count) ? `${item.track_count} songs` : "Open playlist",
      color: userPlaylistColors[index % userPlaylistColors.length],
      art: (item.user?.name || "SPOTUBE").slice(0, 18).toUpperCase(),
      query: item.playlist_name
    }));
    if (!spotubeHomePlaylists.length) {
      spotubeHomeStatus.textContent = "No trending Spotube playlists returned right now. Click any mood playlist above or search any song.";
      spotubeHomePlaylistsContainer.replaceChildren();
      return;
    }
    renderSpotubeHomePlaylists();
    spotubeHomeStatus.textContent = "Click any playlist to stream its tracks right here on Home.";
    updateActiveHomePlaylistCards();
  } catch (error) {
    console.error("Lowkey could not load Spotube trending playlists:", error);
    spotubeHomeStatus.textContent = "Trending mixes couldn't be reached right now — click any mood playlist above or search any song.";
    spotubeHomeStatus.dataset.error = "true";
  }
}

let draftLocation = "global";
let draftRegionalStyles = [];
let draftEraStyle = "all";
let draftCustomGenres = [];
let draftCustomMoods = [];
let draftExtraKeywords = [];
let draftBlockedQueries = [];

function clearRecommendedPlaylistCache() {
  for (const key of Array.from(playlistTrackCache.keys())) {
    if (key.startsWith("recommended:")) playlistTrackCache.delete(key);
  }
}

function getEraSeedWord(eraId) {
  if (eraId === "90s") return "90s";
  if (eraId === "2000s") return "2000s";
  if (eraId === "modern") return "latest";
  return "";
}

function renderSettingsLocationUi() {
  const loc = locationConfig.location;
  const preset = regionalPresetCatalog[loc] || regionalPresetCatalog.global;
  const styles = locationConfig.regionalStyles.length ? locationConfig.regionalStyles : preset.defaultStyles;
  if (locationSelect) locationSelect.value = loc;
  if (settingsEraSelect) settingsEraSelect.value = locationConfig.eraStyle;

  if (settingsRegionalStylesWrap && settingsRegionalChips) {
    if (preset.styles.length) {
      settingsRegionalStylesWrap.hidden = false;
      settingsRegionalChips.innerHTML = preset.styles.map((style) => {
        const selected = styles.includes(style);
        return `<button class="customize-chip${selected ? " is-selected" : ""}" type="button" data-settings-style="${escapeHtml(style)}" aria-pressed="${selected}">${escapeHtml(style)}</button>`;
      }).join("");
    } else {
      settingsRegionalStylesWrap.hidden = true;
      settingsRegionalChips.replaceChildren();
    }
  }

  const eraLabels = { all: "All eras", "90s": "90s Classics", "2000s": "2000s", modern: "Latest Modern" };
  const eraText = eraLabels[locationConfig.eraStyle] || "All eras";
  if (locationConnectionState) {
    locationConnectionState.textContent = loc === "global"
      ? (locationConfig.eraStyle === "all" ? "Global · All regions" : `Global · ${eraText}`)
      : `${preset.label} · ${styles.slice(0, 2).join(", ") || eraText}`;
  }
  if (locationStatus) {
    locationStatus.textContent = loc === "global"
      ? `Global preferences active (${eraText}). Select a country above for region-tuned mixes.`
      : `${preset.label} (${styles.join(", ") || "Regional"} · ${eraText}) is active across Home, Library, and Just For You mixes.`;
  }
}

function applyLocationPreferencesToUi() {
  const preset = regionalPresetCatalog[locationConfig.location] || regionalPresetCatalog.global;
  const styles = locationConfig.regionalStyles.length ? locationConfig.regionalStyles : preset.defaultStyles;
  const eraId = locationConfig.eraStyle || "all";
  const eraWord = getEraSeedWord(eraId);
  const eraLabels = { all: "All eras", "90s": "90s Classics", "2000s": "2000s Nostalgia", modern: "Latest Modern" };
  const eraText = eraLabels[eraId] || "All eras";

  // Preserve user-created playlists while building region- and era-strict playlists
  const userPlaylists = playlists.filter((pl) => pl.userCreated);
  const regionalPlaylists = buildRegionScopedPlaylists(preset, styles, eraId)
    .filter((pl) => !hiddenPlaylistNames.has(pl.name.toLowerCase()));
  playlists.length = 0;
  if (locationConfig.location !== "global") {
    playlists.push(...regionalPlaylists, ...userPlaylists);
  } else {
    playlists.push(...userPlaylists, ...regionalPlaylists);
  }

  // Update Home Hero banner so it strictly showcases the selected region + era (no global leakage)
  if (locationConfig.location === "global" && eraId === "all") {
    if (featuredArtCaption) featuredArtCaption.innerHTML = "a softer<br />kind of sunday";
    if (featuredLabel) featuredLabel.innerHTML = "MADE FOR YOU <span>✦</span>";
    if (featuredTitle) featuredTitle.innerHTML = "Slow mornings,<br />soft landings.";
    if (featuredSubtitle) featuredSubtitle.textContent = "Ease into the day with warm sounds and nowhere to be.";
    if (featuredMeta) featuredMeta.innerHTML = "<span>Spotube ready</span><i></i><span>Open audio stream</span><i></i><span>Updated today</span>";
    if (featuredPlayButton) featuredPlayButton.setAttribute("aria-label", "Stream Slow mornings playlist");
    if (recommendedEyebrow) recommendedEyebrow.textContent = "JUST FOR YOU · BASED ON YOUR SEARCHES";
    if (homeMoodEyebrow) homeMoodEyebrow.textContent = "A PLACE TO START";
    if (homeMoodHeading) homeMoodHeading.innerHTML = "Made for your mood <span>↗</span>";
    if (spotubeHomeEyebrow) spotubeHomeEyebrow.textContent = "POWERED BY SPOTUBE OPEN PROVIDERS";
  } else if (locationConfig.location !== "global") {
    const leadStyle = styles[0] || preset.label;
    const eraHeading = eraId === "90s" ? "90s " : (eraId === "2000s" ? "2000s " : (eraId === "modern" ? "Latest " : ""));
    const eraNoun = eraId === "2000s" ? "nostalgia." : (eraId === "90s" ? "classics." : "picks.");
    if (featuredArtCaption) {
      featuredArtCaption.innerHTML = eraHeading
        ? `${escapeHtml(eraHeading.trim())}<br />${escapeHtml(leadStyle.toLowerCase())}`
        : escapeHtml(preset.hero?.artCaption || preset.label.toLowerCase()).replace(/\n/g, "<br />");
    }
    if (featuredLabel) {
      featuredLabel.innerHTML = `${escapeHtml(preset.label.toUpperCase())} ONLY${eraId !== "all" ? ` · ${escapeHtml(eraText.toUpperCase())}` : ""} <span>✦</span>`;
    }
    if (featuredTitle) {
      featuredTitle.innerHTML = `${escapeHtml(eraHeading)}${escapeHtml(preset.hero?.titleVerb || preset.label)}<br />${escapeHtml(eraNoun)}`;
    }
    if (featuredSubtitle) {
      featuredSubtitle.textContent = `${preset.label} region active (${styles.join(", ") || preset.label}${eraId !== "all" ? ` · ${eraText}` : ""}) — showing ${preset.label} songs only.`;
    }
    if (featuredMeta) {
      featuredMeta.innerHTML = `<span>${escapeHtml(preset.label)} only</span><i></i><span>${escapeHtml(eraText)}</span><i></i><span>Spotube ready</span>`;
    }
    if (featuredPlayButton && playlists[0]) {
      featuredPlayButton.setAttribute("aria-label", `Stream ${playlists[0].name} playlist`);
    }
    if (recommendedEyebrow) {
      recommendedEyebrow.textContent = `JUST FOR YOU · ${preset.label.toUpperCase()} ONLY${eraId !== "all" ? ` · ${eraText.toUpperCase()}` : ""}`;
    }
    if (homeMoodEyebrow) {
      homeMoodEyebrow.textContent = `${preset.label.toUpperCase()} PLAYLISTS ONLY`;
    }
    if (homeMoodHeading) {
      homeMoodHeading.innerHTML = `${escapeHtml(preset.label)} ${eraId !== "all" ? escapeHtml(eraText) : "Mood Mixes"} <span>↗</span>`;
    }
    if (spotubeHomeEyebrow) {
      spotubeHomeEyebrow.textContent = `SPOTUBE · ${preset.label.toUpperCase()} STREAM`;
    }
  } else {
    if (featuredArtCaption) featuredArtCaption.innerHTML = `${escapeHtml(eraText.toLowerCase())}<br />soundtrack`;
    if (featuredLabel) featuredLabel.innerHTML = `GLOBAL · ${escapeHtml(eraText.toUpperCase())} <span>✦</span>`;
    if (featuredTitle) featuredTitle.innerHTML = `${escapeHtml(eraText)}<br />favorites.`;
    if (featuredSubtitle) featuredSubtitle.textContent = `Global picks curated around ${eraText}.`;
    if (featuredMeta) featuredMeta.innerHTML = `<span>Global</span><i></i><span>${escapeHtml(eraText)}</span><i></i><span>Spotube ready</span>`;
    if (recommendedEyebrow) recommendedEyebrow.textContent = `JUST FOR YOU · ${eraText.toUpperCase()}`;
    if (homeMoodEyebrow) homeMoodEyebrow.textContent = `ERA PICK · ${eraText.toUpperCase()}`;
    if (homeMoodHeading) homeMoodHeading.innerHTML = `Made for your mood <span>↗</span>`;
    if (spotubeHomeEyebrow) spotubeHomeEyebrow.textContent = `POWERED BY SPOTUBE · ${eraText.toUpperCase()}`;
  }

  // Swap Discover tracks cleanly for selected region
  const regionTracks = (preset.tracks || baseGlobalTracks).map((t) => ({ ...t }));
  tracks.length = 0;
  tracks.push(...regionTracks);
  if (currentSource === "demo" && !playing && tracks[0]) {
    currentTrack = 0;
    updatePlayerText(tracks[0].title, tracks[0].artist);
    updatePlayerCover(tracks[0].color);
    updatePlayerTime("0:00", tracks[0].duration || "3:42");
  }

  // Update Discover & Library regional captions
  if (discoverRegionEyebrow && discoverRegionSubtitle) {
    if (locationConfig.location === "global") {
      discoverRegionEyebrow.textContent = "FIND YOUR NEXT FAVORITE";
      discoverRegionSubtitle.textContent = "A few good things, ready when you are.";
    } else {
      discoverRegionEyebrow.textContent = `DISCOVER · TUNED FOR ${preset.label.toUpperCase()}`;
      discoverRegionSubtitle.textContent = `Regional picks featuring ${styles.join(", ") || preset.label}${eraWord ? ` (${eraWord})` : ""}.`;
    }
  }
  if (libraryRegionEyebrow && libraryRegionSubtitle) {
    if (locationConfig.location === "global") {
      libraryRegionEyebrow.textContent = "YOUR COLLECTION, YOUR WAY";
      libraryRegionSubtitle.textContent = "The playlists you’ve made room for.";
    } else {
      libraryRegionEyebrow.textContent = `YOUR LIBRARY · ${preset.label.toUpperCase()}`;
      libraryRegionSubtitle.textContent = `Playlists adapted for ${preset.label}${styles.length ? ` (${styles.join(", ")})` : ""}.`;
    }
  }

  renderSettingsLocationUi();
  renderPlaylists();
  renderTracks();
}

async function syncLocationPrefsToBackend() {
  if (!hasLocalPythonBackend()) return;
  try {
    const response = await fetch("./api/recommendations", {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        location: locationConfig.location,
        regionalStyles: locationConfig.regionalStyles,
        eraStyle: locationConfig.eraStyle
      })
    });
    if (!response.ok) return;
    recommendedHomeState = await response.json();
    clearRecommendedPlaylistCache();
    renderRecommendedPlaylists();
  } catch {
    // Offline fallback still updates Home/Discover/Library via localStorage preset catalog.
  }
}

let renderedRecommendedPlaylists = [];

function getCombinedRecommendedPlaylists() {
  const backendItems = Array.isArray(recommendedHomeState?.playlists) ? recommendedHomeState.playlists : [];
  const searchMix = buildClientSearchRecommendationPlaylist(getRecentSearchQueries(), locationConfig);
  const withoutDuplicate = backendItems.filter((pl) => pl?.id !== "search-based-for-you");
  return searchMix ? [searchMix, ...withoutDuplicate] : withoutDuplicate;
}

function renderRecommendedPlaylists() {
  if (!recommendedHomePlaylistsContainer || !recommendedHomeStatus) return;
  const items = getCombinedRecommendedPlaylists();
  renderedRecommendedPlaylists = items;
  if (!items.length) {
    recommendedHomePlaylistsContainer.replaceChildren();
    recommendedHomeStatus.textContent = "Select a location in Settings or search songs above to generate a customizable “Just for you” mix.";
    recommendedHomeStatus.dataset.error = "false";
    return;
  }
  const preset = regionalPresetCatalog[locationConfig.location] || regionalPresetCatalog.global;
  const topGenre = recommendedHomeState.profile?.topGenres?.[0];
  const topMood = recommendedHomeState.profile?.topMoods?.[0];
  if (locationConfig.location !== "global") {
    const eraLabels = { all: "All eras", "90s": "90s Classics", "2000s": "2000s Nostalgia", modern: "Latest Modern" };
    const eraTag = locationConfig.eraStyle !== "all" ? ` · ${eraLabels[locationConfig.eraStyle] || locationConfig.eraStyle}` : "";
    recommendedHomeStatus.textContent = `Tuned strictly for ${preset.label}${eraTag}${topGenre ? ` · ${topGenre}` : ""}. Click any mix to stream or customize.`;
  } else if (topGenre && topMood) {
    recommendedHomeStatus.textContent = `Tuned to your ${topMood} · ${topGenre} searches. Click a mix to stream or customize anytime.`;
  } else {
    recommendedHomeStatus.textContent = "Personalized playlists tailored to your preferences. Click to stream or customize.";
  }
  recommendedHomeStatus.dataset.error = "false";
  recommendedHomePlaylistsContainer.innerHTML = items.map((pl, index) => `
    <button class="playlist-card" type="button" data-recommended-home-index="${index}" data-recommended-home-id="${escapeHtml(pl.id)}">
      ${buildPlaylistArtHtml({ ...pl, art: pl.art || "JUST FOR YOU" }, index)}
      <span class="card-copy"><strong>${escapeHtml(pl.name)}</strong><small>${escapeHtml(pl.subtitle || pl.count || "Just for you")}</small></span>
      <span class="card-play" aria-label="Stream ${escapeHtml(pl.name)}">▶</span>
    </button>`).join("");
  updateActiveHomePlaylistCards();
  observePendingCollages(recommendedHomePlaylistsContainer);
}

async function loadRecommendedPlaylists({ silent = false } = {}) {
  if (!hasLocalPythonBackend()) {
    renderRecommendedPlaylists();
    return;
  }
  try {
    const response = await fetch("./api/recommendations", { cache: "no-store" });
    if (!response.ok) return;
    const data = await response.json();
    recommendedHomeState = data;
    const serverLoc = data?.prefs?.location;
    if (serverLoc && serverLoc !== "global" && locationConfig.location === "global") {
      locationConfig.location = serverLoc;
      locationConfig.regionalStyles = Array.isArray(data.prefs.regionalStyles) ? data.prefs.regionalStyles : [];
      locationConfig.eraStyle = data.prefs.eraStyle || "all";
      saveLocationConfig();
      applyLocationPreferencesToUi();
      void loadSpotubeHomePlaylists();
      if (playlists[0]) void openAndStreamHomePlaylist(playlists[0], { autoPlay: false });
    } else if (locationConfig.location !== "global" && serverLoc === "global") {
      await syncLocationPrefsToBackend();
      return;
    }
    renderRecommendedPlaylists();
  } catch (error) {
    if (!silent) console.warn("Lowkey could not load personalized recommendations:", error);
  }
}

async function recordBackendSearchEvent(query, eventType = "search", hintTrack = null) {
  if (!hasLocalPythonBackend()) return;
  const clean = String(query || "").trim();
  if (clean.length < 2) return;
  try {
    const response = await fetch("./api/search-history", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        query: clean,
        eventType,
        hintTitle: hintTrack?.title || "",
        hintArtist: hintTrack?.artist || hintTrack?.channel || "",
        hintGenre: hintTrack?.genre || "",
        hintTags: hintTrack?.tags || ""
      })
    });
    if (response.ok) {
      clearRecommendedPlaylistCache();
      await loadRecommendedPlaylists({ silent: true });
    }
  } catch {
    // Offline or standalone static hosting without Python backend.
  }
}

function renderCustomizeDialogContents() {
  const locPreset = regionalPresetCatalog[draftLocation] || regionalPresetCatalog.global;
  if (customizeLocationSummary) {
    customizeLocationSummary.textContent = draftLocation === "global"
      ? "Location: Global · Pick eras, genres (e.g. Lo-Fi), moods, and keywords to craft your mix."
      : `Location: ${locPreset.label} · Customize regional styles (${locPreset.styles.slice(0, 3).join(", ")}), era, genre, and keywords.`;
  }
  if (customizeRegionalWrap && customizeRegionalChips) {
    if (locPreset.styles.length) {
      customizeRegionalWrap.hidden = false;
      customizeRegionalChips.innerHTML = locPreset.styles.map((style) => {
        const selected = draftRegionalStyles.includes(style);
        return `<button class="customize-chip${selected ? " is-selected" : ""}" type="button" data-custom-region-style="${escapeHtml(style)}" aria-pressed="${selected}">${escapeHtml(style)}</button>`;
      }).join("");
    } else {
      customizeRegionalWrap.hidden = true;
      customizeRegionalChips.replaceChildren();
    }
  }
  const eras = recommendedHomeState.availableEras?.length
    ? recommendedHomeState.availableEras
    : [
      { id: "all", label: "All Eras" },
      { id: "90s", label: "90s Classics" },
      { id: "2000s", label: "2000s Nostalgia" },
      { id: "modern", label: "Latest Modern" }
    ];
  if (customizeEraChips) {
    customizeEraChips.innerHTML = eras.map((era) => {
      const selected = draftEraStyle === era.id;
      return `<button class="customize-chip${selected ? " is-selected" : ""}" type="button" data-custom-era="${escapeHtml(era.id)}" aria-pressed="${selected}">${escapeHtml(era.label)}</button>`;
    }).join("");
  }

  const genres = recommendedHomeState.availableGenres?.length
    ? recommendedHomeState.availableGenres
    : ["Lo-Fi & Chill", "Hindi & Bollywood", "Tollywood & South", "Bhojpuri & Folk", "Indie & Acoustic", "Electronic & Synth", "Pop & R&B", "Hip-Hop & Rap", "Classical & Ambient", "Rock & Alt"];
  const moods = recommendedHomeState.availableMoods?.length
    ? recommendedHomeState.availableMoods
    : ["Calm & Morning", "Focus & Study", "Romantic", "Late Night", "Upbeat & Workout", "Melancholy", "Party & Dance"];

  if (customizeGenreChips) {
    customizeGenreChips.innerHTML = genres.map((genre) => {
      const selected = draftCustomGenres.includes(genre);
      return `<button class="customize-chip${selected ? " is-selected" : ""}" type="button" data-custom-genre="${escapeHtml(genre)}" aria-pressed="${selected}">${escapeHtml(genre)}</button>`;
    }).join("");
  }
  if (customizeMoodChips) {
    customizeMoodChips.innerHTML = moods.map((mood) => {
      const selected = draftCustomMoods.includes(mood);
      return `<button class="customize-chip${selected ? " is-selected" : ""}" type="button" data-custom-mood="${escapeHtml(mood)}" aria-pressed="${selected}">${escapeHtml(mood)}</button>`;
    }).join("");
  }
  if (customizeKeywordsList) {
    const recent = recommendedHomeState.profile?.recentQueries || [];
    const blockedLower = new Set(draftBlockedQueries.map((q) => q.toLowerCase()));
    const combined = [];
    const seen = new Set();
    for (const kw of [...draftExtraKeywords, ...recent]) {
      const lower = String(kw || "").trim().toLowerCase();
      if (!lower || blockedLower.has(lower) || seen.has(lower)) continue;
      seen.add(lower);
      combined.push(kw.trim());
    }
    customizeKeywordsList.innerHTML = combined.length
      ? combined.map((kw) => `
        <span class="customize-keyword-pill">
          <span>${escapeHtml(kw)}</span>
          <button type="button" data-remove-keyword="${escapeHtml(kw)}" aria-label="Remove ${escapeHtml(kw)}">×</button>
        </span>`).join("")
      : '<span class="empty-state">No keywords yet. Add keywords you want in this playlist above.</span>';
  }
}

async function openCustomizeMixDialog() {
  if (!customizeMixDialog) return;
  await loadRecommendedPlaylists({ silent: true });
  const prefs = recommendedHomeState.prefs || {};
  draftLocation = locationConfig.location || prefs.location || "global";
  const preset = regionalPresetCatalog[draftLocation] || regionalPresetCatalog.global;
  draftRegionalStyles = locationConfig.regionalStyles.length
    ? [...locationConfig.regionalStyles]
    : (Array.isArray(prefs.regionalStyles) && prefs.regionalStyles.length ? [...prefs.regionalStyles] : [...preset.defaultStyles]);
  draftEraStyle = locationConfig.eraStyle || prefs.eraStyle || "all";
  draftCustomGenres = Array.isArray(prefs.selectedGenres) && prefs.selectedGenres.length
    ? [...prefs.selectedGenres]
    : [...(recommendedHomeState.profile?.topGenres?.slice(0, 1) || [])];
  draftCustomMoods = Array.isArray(prefs.selectedMoods) && prefs.selectedMoods.length
    ? [...prefs.selectedMoods]
    : [...(recommendedHomeState.profile?.topMoods?.slice(0, 1) || [])];
  draftExtraKeywords = Array.isArray(prefs.extraKeywords) ? [...prefs.extraKeywords] : [];
  draftBlockedQueries = Array.isArray(prefs.blockedQueries) ? [...prefs.blockedQueries] : [];
  if (customizeMixTitleInput) customizeMixTitleInput.value = prefs.customTitle || "";
  if (customizeKeywordInput) customizeKeywordInput.value = "";
  renderCustomizeDialogContents();
  if (!customizeMixDialog.open) customizeMixDialog.showModal();
}

async function clearBackendTasteHistory() {
  if (!hasLocalPythonBackend()) {
    recommendedHomeState = null;
    clearRecommendedPlaylistCache();
    renderRecommendedPlaylists();
    showToast("Cleared local mix cache.");
    return;
  }
  try {
    const response = await fetch("./api/search-history", { method: "DELETE" });
    if (!response.ok) throw new Error("Failed to clear history");
    recommendedHomeState = await response.json();
    clearRecommendedPlaylistCache();
    renderRecommendedPlaylists();
    showToast("Cleared backend search taste history.");
  } catch (error) {
    console.warn("Could not clear search history:", error);
    showToast("Could not clear search history right now.");
  }
}

async function ensureDiscoverTrackResolved(track) {
  if (!track) return null;
  const savedOffline = findOfflineTrack(track);
  if (savedOffline) {
    track.streamUrl = savedOffline.objectUrl;
    track.objectUrl = savedOffline.objectUrl;
    track.artworkUrl = track.artworkUrl || savedOffline.artworkUrl;
    track.provider = savedOffline.provider || "Spotube Offline";
    track.streamKind = "Offline";
    return track;
  }
  if (track.streamUrl) return track;
  const query = `${track.title} ${track.artist}`;
  const results = await querySpotubeTracks(query, { limit: 4 });
  const match = results[0];
  if (!match?.streamUrl) return null;
  track.streamUrl = match.streamUrl;
  track.artworkUrl = match.artworkUrl;
  track.provider = match.provider;
  track.streamKind = match.streamKind;
  track.sourceUrl = match.sourceUrl;
  track.licenseName = match.licenseName;
  track.rightsHolder = match.rightsHolder;
  return track;
}

async function streamDiscoverTrack(index) {
  const track = tracks[index];
  if (!track) return;
  const playIntent = ++playbackIntentToken;
  if (track.streamUrl || findOfflineTrack(track)) {
    await ensureDiscoverTrackResolved(track);
    if (playIntent !== playbackIntentToken) return;
    playSpotubeTrack(tracks, index, { type: "discover" });
    return;
  }
  showToast(`Finding stream for “${track.title}”…`);
  try {
    const resolved = await ensureDiscoverTrackResolved(track);
    if (playIntent !== playbackIntentToken) return;
    if (!resolved?.streamUrl) {
      setTrack(index);
      showToast(`No stream found for “${track.title}” right now.`);
      return;
    }
    playSpotubeTrack(tracks, index, { type: "discover" });
  } catch (error) {
    if (playIntent !== playbackIntentToken) return;
    console.error("Lowkey could not resolve Discover stream:", error);
    showToast("Could not resolve audio stream. Check your connection.");
  }
}

function getCurrentActiveTrack() {
  if (currentSource === "spotube") return spotubeQueue[currentSpotubeIndex] || null;
  if (currentSource === "local") {
    if (currentLocalIndex >= 0 && localTracks[currentLocalIndex]) {
      const localItem = localTracks[currentLocalIndex];
      return {
        id: `local-${currentLocalIndex}`,
        title: localItem.title,
        artist: "Local audio file",
        album: localItem.path || "Local library",
        duration: formatDuration(localItem.duration),
        durationSeconds: localItem.duration,
        objectUrl: localItem.url,
        streamUrl: localItem.url,
        file: localItem.file,
        color: localItem.color,
        provider: "Local device",
        streamKind: "Local file"
      };
    }
    if (currentStreamIndex >= 0 && streamTracks[currentStreamIndex]) {
      const st = streamTracks[currentStreamIndex];
      return {
        id: `stream-${currentStreamIndex}`,
        title: st.title,
        artist: st.artist,
        album: "Artist-submitted stream",
        duration: formatDuration(st.duration),
        durationSeconds: st.duration,
        streamUrl: st.audioUrl,
        sourceUrl: st.sourceUrl || st.audioUrl,
        provider: "Direct stream",
        streamKind: "Direct stream"
      };
    }
  }
  if (currentSource === "youtube") {
    if (activeYoutubeItem) return activeYoutubeItem;
    const item = youtubeItems[currentYoutubeIndex];
    const videoId = item?.contentDetails?.videoId || item?.snippet?.resourceId?.videoId;
    return {
      title: item?.snippet?.title || "YouTube video",
      artist: item?.snippet?.videoOwnerChannelTitle || "YouTube",
      album: youtubeCurrentPlaylist?.snippet?.title || "YouTube playlist",
      provider: "YouTube",
      videoId
    };
  }
  return tracks[currentTrack] || null;
}

function syncExpandedPlayerActions() {
  const active = getCurrentActiveTrack();
  const isYtActive = Boolean(active?.videoId || currentSource === "youtube");
  if (expandedVideoToggle) {
    expandedVideoToggle.hidden = !isYtActive;
    expandedVideoToggle.setAttribute("aria-pressed", String(youtubeVideoEnabled));
    expandedVideoToggle.classList.toggle("is-saved", youtubeVideoEnabled);
    const vLabel = youtubeVideoEnabled ? "Switch back to audio mode" : "Switch to HD YouTube video";
    expandedVideoToggle.setAttribute("aria-label", vLabel);
    expandedVideoToggle.title = youtubeVideoEnabled ? "HD Video active — switch back to audio mode" : "Audio mode — switch to HD YouTube video";
  }
  if (!expandedDownloadButton) return;
  if (!active || active.videoId) {
    expandedDownloadButton.disabled = Boolean(active?.videoId);
    expandedDownloadButton.classList.remove("is-saved");
    expandedDownloadButton.innerHTML = `<span aria-hidden="true">${active?.videoId ? "–" : "↓"}</span>`;
    const label = active?.videoId ? "YouTube video cannot be saved offline" : "Save track for offline listening";
    expandedDownloadButton.setAttribute("aria-label", label);
    expandedDownloadButton.title = label;
    return;
  }
  const saved = Boolean(findOfflineTrack(active));
  const downloading = downloadingTrackKeys.has(offlineTrackKey(active));
  expandedDownloadButton.disabled = downloading;
  expandedDownloadButton.classList.toggle("is-saved", saved);
  expandedDownloadButton.innerHTML = `<span aria-hidden="true">${downloading ? "…" : (saved ? "✓" : "↓")}</span>`;
  const label = downloading
    ? "Saving track for offline listening"
    : saved
      ? "Saved in Local → Offline downloads"
      : "Save track for offline listening";
  expandedDownloadButton.setAttribute("aria-label", label);
  expandedDownloadButton.title = label;
}

expandedVideoToggle?.addEventListener("click", () => {
  if (currentSource !== "youtube") return;
  youtubeVideoEnabled = !youtubeVideoEnabled;
  syncYoutubePlayerShellPosition();
  syncExpandedPlayerActions();
  applyYoutubeVideoQuality({ flushBuffer: youtubeVideoEnabled });
  showToast(youtubeVideoEnabled ? "Video ON — upgrading stream to HD" : "Audio mode active");
});

async function addTrackToQueue(rawTrack) {
  if (!rawTrack) return;
  let track = rawTrack;
  if (Number.isInteger(track.localIndex)) {
    const localItem = localTracks[track.localIndex];
    if (!localItem) return;
    track = {
      id: `local-${track.localIndex}`,
      title: localItem.title,
      artist: "Local audio file",
      album: localItem.path || "Local library",
      duration: formatDuration(localItem.duration),
      durationSeconds: localItem.duration,
      objectUrl: localItem.url,
      streamUrl: localItem.url,
      file: localItem.file,
      color: localItem.color,
      provider: "Local device",
      streamKind: "Local file"
    };
  } else if (track.kind !== "youtube" && !track.videoId && !track.streamUrl && !track.objectUrl) {
    showToast(`Finding stream for “${track.title}”…`);
    const resolved = await ensureDiscoverTrackResolved({ ...track });
    if (!resolved?.streamUrl) {
      showToast(`No playable stream found for “${track.title}”.`);
      return;
    }
    track = resolved;
  }

  const queuedTrack = { ...track };
  if (Array.isArray(spotubeQueue) && spotubeQueue.length) {
    if (spotubeQueue === tracks || spotubeQueue === offlineTracks) {
      spotubeQueue = spotubeQueue.map((item) => ({ ...item }));
    }
    spotubeQueue.push(queuedTrack);
  } else if (currentSource === "youtube" && activeYoutubeItem) {
    spotubeQueue = [{ ...activeYoutubeItem, kind: "youtube" }, queuedTrack];
    currentSpotubeIndex = 0;
  } else {
    spotubeQueue = [queuedTrack];
    if (currentSource === "demo") {
      currentSpotubeIndex = 0;
    }
  }
  if (activeSpotubeContext) {
    activeSpotubeContext = { ...activeSpotubeContext, usesQueue: true };
  } else {
    activeSpotubeContext = { type: "queue", usesQueue: true };
  }
  renderExpandedQueue();
  showToast(`Added “${queuedTrack.title}” to queue (${spotubeQueue.length} in queue).`);
}

function moveQueueItemTo(fromIndex, toIndex) {
  if (!spotubeQueue[fromIndex] || toIndex < 0 || toIndex >= spotubeQueue.length || fromIndex === toIndex) return;
  const activeItem = (currentSource === "spotube" || (currentSource === "youtube" && activeSpotubeContext?.usesQueue))
    ? spotubeQueue[currentSpotubeIndex]
    : null;
  if (spotubeQueue === tracks || spotubeQueue === offlineTracks) {
    spotubeQueue = spotubeQueue.map((item) => ({ ...item }));
  }
  const [moved] = spotubeQueue.splice(fromIndex, 1);
  spotubeQueue.splice(toIndex, 0, moved);
  if (activeItem) {
    currentSpotubeIndex = spotubeQueue.indexOf(activeItem);
  }
  renderExpandedQueue();
}

function removeQueueItem(index) {
  if (!spotubeQueue[index]) return;
  if (spotubeQueue === tracks || spotubeQueue === offlineTracks) {
    spotubeQueue = spotubeQueue.map((item) => ({ ...item }));
  }
  const isQueueActive = currentSource === "spotube" || (currentSource === "youtube" && activeSpotubeContext?.usesQueue);
  const wasPlaying = isQueueActive && index === currentSpotubeIndex;
  const [removed] = spotubeQueue.splice(index, 1);
  if (isQueueActive) {
    if (!spotubeQueue.length) {
      stopYoutubeVideo();
      localAudio.pause();
      currentSpotubeIndex = -1;
      currentSource = "demo";
      setTrack(0);
    } else if (wasPlaying) {
      const nextIndex = Math.min(index, spotubeQueue.length - 1);
      playQueueItem(spotubeQueue, nextIndex, activeSpotubeContext);
    } else if (index < currentSpotubeIndex) {
      currentSpotubeIndex -= 1;
    }
  }
  renderExpandedQueue();
  showToast(`Removed “${removed.title}” from queue.`);
}

function renderExpandedQueue() {
  if (!expandedQueueList || !expandedQueueCount) return;
  expandedQueueCount.textContent = String(spotubeQueue.length);
  if (expandedQueueToggleCount) expandedQueueToggleCount.textContent = String(spotubeQueue.length);
  if (!spotubeQueue.length) {
    expandedQueueList.innerHTML = '<div class="empty-state">Your queue is empty. Add songs from Home, Search, or Local using ＋.</div>';
    return;
  }
  const isQueuePlaying = spotubeQueue.length > 0 && (currentSource === "spotube" || currentSource === "youtube");
  expandedQueueList.innerHTML = spotubeQueue.map((track, idx) => {
    const active = isQueuePlaying && idx === currentSpotubeIndex;
    const isYoutube = track.kind === "youtube" || Boolean(track.videoId);
    const artwork = safeExternalUrl(track.artworkUrl);
    const saved = !isYoutube && Boolean(findOfflineTrack(track));
    const isDownloading = !isYoutube && downloadingTrackKeys.has(offlineTrackKey(track));
    const coverHtml = artwork
      ? `<img src="${escapeHtml(artwork)}" alt="" loading="lazy" />`
      : escapeHtml(track.symbol || (isYoutube ? "▶" : "◎"));
    const downloadAction = isYoutube
      ? ""
      : `<button class="track-action-btn${saved ? " is-saved" : ""}" type="button" data-queue-download="${idx}" ${isDownloading ? "disabled" : ""} aria-label="${saved ? "Saved offline" : "Download for offline"}: ${escapeHtml(track.title)}" title="${saved ? "Saved in Local → Offline downloads" : "Save offline"}">${isDownloading ? "…" : (saved ? "✓" : "↓")}</button>`;
    return `
      <div class="queue-item-row${active ? " is-playing" : ""}" role="listitem" draggable="true" data-queue-index="${idx}">
        <span class="queue-drag-handle" aria-hidden="true" title="Drag to reorder">⋮⋮</span>
        <button class="track-row-play" type="button" data-queue-play="${idx}" aria-label="${active && playing ? "Pause" : "Play"} ${escapeHtml(track.title)}">${playbackButtonIconHtml(active && playing)}</button>
        <span class="queue-item-cover" style="background:${escapeHtml(track.color || spotubeTrackColors[idx % spotubeTrackColors.length])}">${coverHtml}</span>
        <span class="queue-item-copy"><strong>${escapeHtml(track.title)}</strong><small>${escapeHtml(track.artist)}${isYoutube ? " · YouTube" : (saved ? " · Offline" : "")} · ${escapeHtml(track.duration || "--:--")}</small></span>
        <span class="queue-item-actions">
          ${downloadAction}
          <button class="track-action-btn" type="button" data-queue-remove="${idx}" aria-label="Remove ${escapeHtml(track.title)} from queue" title="Remove">×</button>
        </span>
      </div>`;
  }).join("");
}

async function searchYoutubePublic(query, limit = 8, signal, { embeddableOnly = youtubeEmbeddableOnly } = {}) {
  lastYoutubeFilteredBlockedCount = 0;
  if (youtubeApiKey) {
    const url = new URL("https://youtube.googleapis.com/youtube/v3/search");
    url.searchParams.set("part", "snippet");
    url.searchParams.set("type", "video");
    url.searchParams.set("videoCategoryId", "10");
    if (embeddableOnly) {
      url.searchParams.set("videoEmbeddable", "true");
      url.searchParams.set("videoSyndicated", "true");
    }
    url.searchParams.set("maxResults", String(limit));
    url.searchParams.set("q", query);
    url.searchParams.set("key", youtubeApiKey);
    const body = await fetchJsonWithTimeout(url.toString(), signal, 10000);
    return (Array.isArray(body?.items) ? body.items : [])
      .filter((item) => /^[A-Za-z0-9_-]{11}$/.test(item?.id?.videoId || ""))
      .map((item) => {
        const videoId = item.id.videoId;
        const channelId = item.snippet?.channelId;
        return {
          id: videoId,
          videoId,
          kind: "youtube",
          title: item.snippet?.title || "YouTube video",
          artist: item.snippet?.channelTitle || "YouTube",
          channel: item.snippet?.channelTitle || "YouTube",
          channelId,
          channelUrl: /^[A-Za-z0-9_-]+$/.test(channelId || "") ? `https://www.youtube.com/channel/${channelId}` : null,
          album: "YouTube Music",
          duration: "Video",
          artworkUrl: item.snippet?.thumbnails?.high?.url || item.snippet?.thumbnails?.medium?.url || `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`,
          color: "linear-gradient(140deg,#2c1e1e,#1f2321 55%,#121312)",
          symbol: "▶",
          provider: "YouTube",
          streamKind: "YouTube · 1:1",
          sourceUrl: `https://www.youtube.com/watch?v=${videoId}`,
          redistributionAllowed: null
        };
      });
  }

  if (hasLocalPythonBackend()) {
    try {
      const localUrl = `./api/youtube/search?q=${encodeURIComponent(query)}&limit=${limit}&embeddable=${embeddableOnly ? "1" : "0"}`;
      const payload = await fetchJsonWithTimeout(localUrl, signal, 8000);
      lastYoutubeFilteredBlockedCount = Number(payload?.filteredBlockedCount) || 0;
      const mapped = (Array.isArray(payload?.items) ? payload.items : [])
        .filter((item) => /^[A-Za-z0-9_-]{11}$/.test(item?.videoId || ""))
        .filter((item) => !embeddableOnly || (item.embeddable !== false && !blockedYoutubeVideoIds.has(item.videoId)))
        .map((item) => {
          if (item.embeddable === false) {
            blockedYoutubeVideoIds.add(item.videoId);
          }
          return {
            id: item.videoId,
            videoId: item.videoId,
            kind: "youtube",
            title: item.title || "YouTube video",
            artist: item.channelTitle || "YouTube",
            channel: item.channelTitle || "YouTube",
            channelId: item.channelId || null,
            channelUrl: /^[A-Za-z0-9_-]+$/.test(item.channelId || "") ? `https://www.youtube.com/channel/${item.channelId}` : null,
            album: "YouTube Music",
            duration: item.duration || "Video",
            artworkUrl: item.thumbnailUrl || `https://i.ytimg.com/vi/${item.videoId}/hqdefault.jpg`,
            color: "linear-gradient(140deg,#2c1e1e,#1f2321 55%,#121312)",
            symbol: "▶",
            provider: "YouTube",
            providerId: "youtube",
            streamKind: item.embeddable === false ? "YouTube only" : "Embed-ready",
            sourceUrl: `https://www.youtube.com/watch?v=${item.videoId}`,
            embeddable: item.embeddable !== false,
            redistributionAllowed: null
          };
        });
      const filteredNonMusicCount = Number(payload?.filteredNonMusicCount) || 0;
      if (mapped.length || lastYoutubeFilteredBlockedCount > 0 || filteredNonMusicCount > 0) {
        return mapped;
      }
    } catch (error) {
      if (error?.name === "AbortError") throw error;
      // Fall through to CORS-enabled public YouTube search mirrors.
    }
  }

  const mirrorItems = await searchYoutubeViaPublicMirrors(query, limit, signal);
  return mirrorItems.filter((item) => !embeddableOnly || !blockedYoutubeVideoIds.has(item.videoId));
}

function renderYoutubeSearchResults(items) {
  if (!searchYoutubeResults) return;
  if (!items.length) {
    if (youtubeEmbeddableOnly && lastYoutubeFilteredBlockedCount > 0) {
      searchYoutubeResults.innerHTML = `<div class="empty-state">All ${lastYoutubeFilteredBlockedCount} YouTube results were restricted from embedded playback by their owners. Use Spotube audio above or toggle <strong>Restriction-free</strong> off to view YouTube links.</div>`;
    } else {
      searchYoutubeResults.replaceChildren();
    }
    return;
  }
  searchYoutubeResults.innerHTML = items.map((track, idx) => {
    const active = currentSource === "youtube" && activeYoutubeItem?.videoId === track.videoId;
    const isBlocked = !youtubeEmbeddableOnly && (blockedYoutubeVideoIds.has(track.videoId) || track.embeddable === false);
    const artwork = safeExternalUrl(track.artworkUrl);
    const coverHtml = artwork
      ? `<img src="${escapeHtml(artwork)}" alt="" loading="lazy" />`
      : "▶";
    const watchUrl = `https://www.youtube.com/watch?v=${encodeURIComponent(track.videoId || "")}`;
    const badgeHtml = isBlocked
      ? `<a class="track-badge track-badge-link" href="${escapeHtml(watchUrl)}" target="_blank" rel="noopener noreferrer" aria-label="Open ${escapeHtml(track.title)} on YouTube">YouTube only ↗</a>`
      : '<span class="track-badge">YouTube</span>';
    return `
      <div class="track-row search-track-row${active ? " is-playing" : ""}" role="listitem" data-yt-search-index="${idx}">
        <button class="track-row-play" type="button" aria-label="${active && playing ? "Pause" : "Play"} ${escapeHtml(track.title)}">${playbackButtonIconHtml(active && playing)}</button>
        <span class="track-cover" style="background:${escapeHtml(track.color)}">${coverHtml}</span>
        <span class="track-title"><strong>${escapeHtml(track.title)}</strong><small><span class="track-artist-text">${escapeHtml(track.channel)}</span>${badgeHtml}</small></span>
        <span class="track-album">YouTube</span>
        <span class="track-duration">${escapeHtml(track.duration || "Video")}</span>
        <button class="track-like" type="button" aria-label="Like ${escapeHtml(track.title)}">♡</button>
        <button class="track-action-btn track-queue-add" type="button" data-yt-search-queue="${idx}" aria-label="Add ${escapeHtml(track.title)} to queue" title="Add to queue">＋</button>
        <span aria-hidden="true"></span>
        <button class="track-details" type="button" data-yt-search-details="${idx}" aria-label="Credits and rights for ${escapeHtml(track.title)}" title="Credits and rights">i</button>
      </div>`;
  }).join("");
}

function buildLocalLibrarySearchItems(lower) {
  const offlineMatches = offlineTracks
    .filter((track) => `${track.title} ${track.artist} ${track.album || ""}`.toLowerCase().includes(lower))
    .map((track) => ({ ...track, provider: track.provider || "Local · Offline", streamKind: "Offline" }));
  const folderMatches = localTracks
    .map((track, idx) => ({
      id: `local-${idx}`,
      title: track.title,
      artist: "Local folder file",
      album: track.path || "On this device",
      duration: formatDuration(track.duration),
      streamUrl: track.url,
      color: track.color,
      symbol: "♪",
      provider: "Local device",
      providerId: "local",
      streamKind: "Local file",
      localIndex: idx
    }))
    .filter((t) => `${t.title} ${t.album}`.toLowerCase().includes(lower));
  const streamMatches = streamTracks
    .map((track, idx) => ({
      id: `stream-${idx}`,
      title: track.title,
      artist: track.artist,
      album: "Artist-submitted stream",
      duration: formatDuration(track.duration),
      streamUrl: track.audioUrl,
      sourceUrl: track.sourceUrl || track.audioUrl,
      color: spotubeTrackColors[idx % spotubeTrackColors.length],
      symbol: "↗",
      provider: "Direct stream",
      providerId: "local",
      streamKind: "Direct stream",
      streamIndex: idx
    }))
    .filter((t) => `${t.title} ${t.artist}`.toLowerCase().includes(lower));
  return [
    ...offlineMatches.map((t) => ({ ...t, providerId: "local" })),
    ...folderMatches,
    ...streamMatches
  ];
}

let lastSearchBuckets = {};
let lastUnifiedSearchQuery = "";
let lastUnifiedHadAll = false;

function getEnabledSearchPlatforms() {
  return SEARCH_PLATFORMS.filter((p) => isPlatformEnabled(p.id));
}

function getBucketTrackCount(platformId) {
  if (platformId === "all") {
    return Object.values(lastSearchBuckets).reduce((sum, arr) => sum + (Array.isArray(arr) ? arr.length : 0), 0);
  }
  if (platformId === "spotube") {
    const bridgeCount = (lastSearchBuckets.spotube || []).length;
    const openCount = ["audius", "archive", "jamendo"]
      .filter((id) => isPlatformEnabled(id))
      .reduce((sum, id) => sum + (lastSearchBuckets[id]?.length || 0), 0);
    return bridgeCount + openCount;
  }
  return Array.isArray(lastSearchBuckets[platformId]) ? lastSearchBuckets[platformId].length : 0;
}

function rebuildSearchPlatformControls() {
  const enabledPlatforms = getEnabledSearchPlatforms();
  if (activeSearchPlatform !== "all" && !isPlatformEnabled(activeSearchPlatform)) {
    activeSearchPlatform = "all";
    try { localStorage.setItem("lowkey-search-platform", "all"); } catch {}
  }
  const optionsHtml = [
    '<option value="all">All platforms</option>',
    ...enabledPlatforms.map((p) => `<option value="${escapeHtml(p.id)}">${escapeHtml(p.optionLabel)}</option>`)
  ].join("");
  if (searchPlatformFilter) {
    searchPlatformFilter.innerHTML = optionsHtml;
    searchPlatformFilter.value = activeSearchPlatform;
  }
  if (mobileSearchPlatformFilter) {
    mobileSearchPlatformFilter.innerHTML = optionsHtml;
    mobileSearchPlatformFilter.value = activeSearchPlatform;
  }
  syncYoutubeEmbedFilterUi();
}

function renderFossPlatformToggles() {
  if (fossConnectionState) {
    const activeCount = getEnabledSearchPlatforms().length;
    fossConnectionState.textContent = `${activeCount} / ${SEARCH_PLATFORMS.length} active`;
  }
  if (fossEnableAllBtn) {
    fossEnableAllBtn.hidden = enabledPlatformIds.size === SEARCH_PLATFORMS.length;
  }
  if (!fossToggleGrid) return;
  fossToggleGrid.innerHTML = SEARCH_PLATFORMS.map((p) => {
    const enabled = isPlatformEnabled(p.id);
    return `
      <div class="foss-toggle-card${enabled ? "" : " is-disabled"}">
        <div class="foss-toggle-copy">
          <div class="foss-toggle-title-row">
            <strong>${escapeHtml(p.optionLabel)}</strong>
            <span class="foss-toggle-cat">${escapeHtml(p.category)}</span>
          </div>
          <small>${escapeHtml(p.description)}</small>
        </div>
        <button class="foss-switch" type="button" role="switch" aria-checked="${String(enabled)}" data-toggle-platform="${escapeHtml(p.id)}" aria-label="${enabled ? "Disable" : "Enable"} ${escapeHtml(p.optionLabel)} search"></button>
      </div>`;
  }).join("");
}

function syncSearchPlatformFilterUi(platform = activeSearchPlatform) {
  const valid = platform === "all" || (allowedSearchPlatforms.includes(platform) && isPlatformEnabled(platform));
  activeSearchPlatform = valid ? platform : "all";
  try {
    localStorage.setItem("lowkey-search-platform", activeSearchPlatform);
  } catch {}
  rebuildSearchPlatformControls();
}

renderFossPlatformToggles();
syncSearchPlatformFilterUi(activeSearchPlatform);

const searchResponseCache = new Map();
const SEARCH_CACHE_TTL_MS = 240000;
let inFlightSearchKey = "";
let activeSearchToken = 0;

function getSearchCacheKey(query, platform = activeSearchPlatform) {
  const enabledSig = getEnabledSearchPlatforms().map((p) => p.id).join(",");
  return `${platform}:${youtubeEmbeddableOnly ? 1 : 0}:${enabledSig}:${String(query || "").trim().toLowerCase()}`;
}

function getCachedSearchSnapshot(cacheKey) {
  const entry = searchResponseCache.get(cacheKey);
  if (!entry) return null;
  if (Date.now() - entry.savedAt > SEARCH_CACHE_TTL_MS) {
    searchResponseCache.delete(cacheKey);
    return null;
  }
  return entry;
}

function saveCachedSearchSnapshot(cacheKey, buckets, playlistsList, youtubeTracks) {
  if (searchResponseCache.size >= 30) {
    const oldestKey = searchResponseCache.keys().next().value;
    if (oldestKey) searchResponseCache.delete(oldestKey);
  }
  searchResponseCache.set(cacheKey, {
    buckets: { ...buckets },
    playlists: [...playlistsList],
    youtubeTracks: [...youtubeTracks],
    savedAt: Date.now()
  });
}

function applySearchPlatformView(query, platform = activeSearchPlatform, { pendingLabels = [] } = {}) {
  const platformMeta = SEARCH_PLATFORMS.find((p) => p.id === platform);
  const platformLabel = platform === "all" ? "All platforms" : (platformMeta?.optionLabel || "Search");
  searchResultsHeading.textContent = platform === "all"
    ? `Results for “${query}”`
    : `${platformLabel} results for “${query}”`;

  const enabledOrder = ["youtube", "spotube", "audius", "archive", "radio", "musicbrainz", "jamendo"]
    .filter((id) => isPlatformEnabled(id));

  let visibleTracks = [];
  if (platform === "all") {
    const orderedBuckets = enabledOrder.map((id) => lastSearchBuckets[id] || []);
    visibleTracks = interleaveSearchBuckets(orderedBuckets, 48);
  } else if (platform === "spotube") {
    const spotubeOpen = ["audius", "archive", "jamendo"]
      .filter((id) => isPlatformEnabled(id))
      .map((id) => lastSearchBuckets[id] || []);
    visibleTracks = interleaveSearchBuckets([...(lastSearchBuckets.spotube?.length ? [lastSearchBuckets.spotube] : []), ...spotubeOpen], 36);
  } else {
    visibleTracks = [...(lastSearchBuckets[platform] || [])];
  }
  visibleTracks = visibleTracks.filter((track) =>
    track?.providerId !== "catalog" &&
    track?.providerId !== "podcasts" &&
    track?.providerId !== "local" &&
    !isTrackPreviewOnly(track)
  );

  lastSearchTracks = visibleTracks;
  const includePlaylists = platform === "all" || platform === "spotube" || platform === "audius";
  renderSearchPlaylistChips(includePlaylists ? lastSearchPlaylists : []);
  if (searchTrackResults) {
    searchTrackResults.hidden = false;
    if (!visibleTracks.length && pendingLabels.length > 0) {
      searchTrackResults.innerHTML = `<div class="empty-state">Searching ${escapeHtml(pendingLabels.slice(0, 3).join(", "))}…</div>`;
    } else if (!visibleTracks.length && platform === "youtube" && youtubeEmbeddableOnly && lastYoutubeFilteredBlockedCount > 0) {
      searchTrackResults.innerHTML = `<div class="empty-state">All ${lastYoutubeFilteredBlockedCount} YouTube results were restricted from embedded playback. Toggle <strong>Restriction-free</strong> off above to view links.</div>`;
    } else {
      renderSpotubeTrackRows(searchTrackResults, lastSearchTracks, "search");
    }
  }
  if (searchYoutubeWrap) searchYoutubeWrap.hidden = true;

  const ytExternal = document.querySelector("#search-youtube-external");
  if (ytExternal) {
    const showYtLink = isPlatformEnabled("youtube") && (platform === "all" || platform === "youtube");
    ytExternal.href = `https://www.youtube.com/results?search_query=${encodeURIComponent(query)}`;
    ytExternal.hidden = !showYtLink;
  }

  const pendingNote = pendingLabels.length
    ? ` · checking ${pendingLabels.slice(0, 2).join(", ")}${pendingLabels.length > 2 ? ` +${pendingLabels.length - 2}` : ""}…`
    : "";

  const total = visibleTracks.length + (includePlaylists ? lastSearchPlaylists.length : 0);
  if (!total) {
    if (pendingLabels.length) {
      searchResultsStatus.textContent = `Searching ${pendingLabels.join(", ")} for “${query}”…`;
    } else {
      searchResultsStatus.textContent = platform === "jamendo" && !spotubeConfig.jamendoClientId
        ? "Add a free Jamendo Client ID in Settings → Spotube to search Creative Commons Jamendo tracks."
        : `No matches in ${platformLabel}`;
    }
  } else if (platform === "all") {
    const activeSources = enabledOrder.filter((id) => (lastSearchBuckets[id]?.length || 0) > 0).length;
    searchResultsStatus.textContent = `${visibleTracks.length} results across ${activeSources} ${activeSources === 1 ? "platform" : "platforms"}${lastSearchPlaylists.length ? ` · ${lastSearchPlaylists.length} playlists` : ""}${pendingNote}`;
  } else {
    searchResultsStatus.textContent = `${visibleTracks.length} ${visibleTracks.length === 1 ? "result" : "results"} in ${platformLabel}${pendingNote}`;
  }
  rebuildSearchPlatformControls();
}

function clearGlobalSearch() {
  searchInput.value = "";
  clearSearchButton.hidden = true;
  if (searchClearAllButton) searchClearAllButton.hidden = true;
  if (searchAbortController) searchAbortController.abort();
  clearTimeout(searchDebounceTimer);
  activeSearchToken += 1;
  inFlightSearchKey = "";
  lastSearchTracks = [];
  lastSearchPlaylists = [];
  lastSearchYoutubeTracks = [];
  lastSearchBuckets = {};
  lastUnifiedSearchQuery = "";
  lastUnifiedHadAll = false;
  searchResultsSection.hidden = true;
  if (searchEmptyPrompt) searchEmptyPrompt.hidden = false;
  searchPlaylistResults.replaceChildren();
  searchTrackResults.replaceChildren();
  if (searchYoutubeWrap) searchYoutubeWrap.hidden = true;
  if (searchYoutubeResults) searchYoutubeResults.replaceChildren();
  const ytExternal = document.querySelector("#search-youtube-external");
  if (ytExternal) ytExternal.hidden = true;
  renderPlaylists("");
  rebuildSearchPlatformControls();
  renderSearchQuickChips();
}

function getRecentSearchQueries() {
  try {
    const parsed = JSON.parse(localStorage.getItem(RECENT_SEARCHES_KEY) || "[]");
    return Array.isArray(parsed) ? parsed.filter((q) => typeof q === "string" && q.trim().length >= 2).slice(0, 6) : [];
  } catch {
    return [];
  }
}

function saveRecentSearchQuery(rawQuery) {
  const clean = String(rawQuery || "").trim().slice(0, 80);
  if (clean.length < 2) return;
  const next = [clean, ...getRecentSearchQueries().filter((q) => q.toLowerCase() !== clean.toLowerCase())].slice(0, 6);
  safeStorageSet(RECENT_SEARCHES_KEY, JSON.stringify(next));
  renderSearchQuickChips();
  renderRecommendedPlaylists();
}

function renderSearchQuickChips() {
  if (!searchQuickChips) return;
  const recent = getRecentSearchQueries();
  const preset = regionalPresetCatalog[locationConfig.location] || regionalPresetCatalog.global;
  const suggestions = (preset?.playlists || [])
    .slice(0, 4)
    .map((pl) => pl.query || pl.name)
    .filter(Boolean);
  const seen = new Set(recent.map((q) => q.toLowerCase()));
  const extra = suggestions.filter((q) => !seen.has(q.toLowerCase())).slice(0, 4);
  const chips = [
    ...recent.map((q) => ({ query: q, recent: true })),
    ...extra.map((q) => ({ query: q, recent: false }))
  ];
  searchQuickChips.innerHTML = chips.map((chip) => `
    <button class="search-quick-chip${chip.recent ? " is-recent" : ""}" type="button" data-quick-search="${escapeHtml(chip.query)}">${chip.recent ? "↺ " : ""}${escapeHtml(chip.query)}</button>
  `).join("");
}

searchQuickChips?.addEventListener("click", (event) => {
  const btn = event.target.closest("[data-quick-search]");
  if (!btn || !searchInput) return;
  const q = btn.dataset.quickSearch || "";
  if (!q) return;
  searchInput.value = q;
  void executeGlobalSearch(q);
});

renderSearchQuickChips();

async function executeGlobalSearch(rawQuery, { navigate = true } = {}) {
  const query = rawQuery.trim();
  clearSearchButton.hidden = query.length === 0;
  if (searchClearAllButton) searchClearAllButton.hidden = query.length === 0;

  if (!query) {
    clearGlobalSearch();
    return;
  }

  if (navigate) {
    if (pageFromHash() !== "search") {
      window.location.hash = "#search";
    } else {
      showPage("search");
    }
  }

  const platform = activeSearchPlatform;
  if (searchEmptyPrompt) searchEmptyPrompt.hidden = true;
  searchResultsSection.hidden = false;

  const enabledPlatforms = getEnabledSearchPlatforms();
  if (!enabledPlatforms.length) {
    lastSearchTracks = [];
    lastSearchPlaylists = [];
    lastSearchBuckets = {};
    searchPlaylistResults.replaceChildren();
    searchTrackResults.innerHTML = '<div class="empty-state">All music platforms are turned off. Enable platforms in <a href="#settings">Settings → Open-Source Music Platforms</a>.</div>';
    searchResultsHeading.textContent = `Results for “${query}”`;
    searchResultsStatus.textContent = "0 platforms enabled";
    return;
  }

  const lower = query.toLowerCase();
  const matchingLocalPlaylists = playlists
    .filter((pl) => pl.name.toLowerCase().includes(lower))
    .map((pl) => ({ ...pl, source: "home-playlist" }));

  if (platform === "local") {
    if (!isPlatformEnabled("local")) {
      syncSearchPlatformFilterUi("all");
    } else {
      lastSearchBuckets = { local: buildLocalLibrarySearchItems(lower) };
      lastSearchPlaylists = matchingLocalPlaylists;
      lastUnifiedSearchQuery = query;
      lastUnifiedHadAll = false;
      applySearchPlatformView(query, "local");
      return;
    }
  }

  if (platform === "jamendo" && !spotubeConfig.jamendoClientId) {
    lastSearchBuckets = { jamendo: [] };
    lastSearchPlaylists = [];
    lastUnifiedSearchQuery = query;
    applySearchPlatformView(query, "jamendo");
    return;
  }

  if (query.length < 2) {
    searchResultsHeading.textContent = `Results for “${query}”`;
    searchResultsStatus.textContent = "Type at least 2 characters to search enabled platforms.";
    return;
  }

  saveRecentSearchQuery(query);

  const requestKey = getSearchCacheKey(query, platform);
  if (requestKey === inFlightSearchKey && searchAbortController && !searchAbortController.signal.aborted) {
    return;
  }
  const cachedSnapshot = getCachedSearchSnapshot(requestKey);
  if (cachedSnapshot) {
    if (searchAbortController) searchAbortController.abort();
    inFlightSearchKey = "";
    lastSearchBuckets = { ...cachedSnapshot.buckets };
    lastSearchYoutubeTracks = [...cachedSnapshot.youtubeTracks];
    lastSearchPlaylists = [...cachedSnapshot.playlists];
    lastUnifiedSearchQuery = query;
    lastUnifiedHadAll = platform === "all";
    applySearchPlatformView(query, platform);
    return;
  }

  if (searchAbortController) searchAbortController.abort();
  searchAbortController = new AbortController();
  const { signal } = searchAbortController;
  const searchToken = ++activeSearchToken;
  inFlightSearchKey = requestKey;
  searchResultsStatus.dataset.error = "false";

  const shouldRun = (id) => isPlatformEnabled(id) && (platform === "all" || platform === id || (platform === "spotube" && ["audius", "archive", "jamendo"].includes(id)));
  const tasks = [];
  const nextBuckets = {};

  if (shouldRun("youtube")) {
    tasks.push(["youtube", "YouTube", searchYoutubePublic(query, platform === "youtube" ? 10 : 7, signal)]);
  }
  if (shouldRun("audius")) {
    tasks.push(["audius", "Audius", searchAudiusTracks(query, platform === "audius" ? 12 : 7, signal)]);
  }
  if (shouldRun("radio")) {
    tasks.push(["radio", "Open Radio", searchOpenRadioStations(query, platform === "radio" ? 12 : 6, signal)]);
  }
  if (shouldRun("musicbrainz")) {
    tasks.push(["musicbrainz", "MusicBrainz", searchMusicBrainzTracks(query, platform === "musicbrainz" ? 10 : 5, signal)]);
  }
  if (shouldRun("archive")) {
    tasks.push(["archive", "Archive", searchArchiveTracks(query, platform === "archive" ? 8 : 4, signal)]);
  }
  if (shouldRun("jamendo") && spotubeConfig.jamendoClientId) {
    tasks.push(["jamendo", "Jamendo", searchJamendoTracks(query, platform === "jamendo" ? 12 : 6, signal)]);
  }
  if (shouldRun("spotube") && safeExternalUrl(spotubeConfig.bridgeUrl, true)) {
    tasks.push(["spotube", "Spotube", searchBridgeTracks(query, 8, signal)]);
  }

  const runPlaylists = (isPlatformEnabled("spotube") || isPlatformEnabled("audius"))
    && (platform === "all" || platform === "spotube" || platform === "audius");

  const pendingMap = new Map(tasks.map(([id, label]) => [id, label]));
  let remotePlaylistsList = [];
  lastSearchBuckets = nextBuckets;
  lastSearchYoutubeTracks = [];
  lastSearchPlaylists = [...matchingLocalPlaylists];
  lastUnifiedSearchQuery = query;
  lastUnifiedHadAll = platform === "all";

  let paintTimer = 0;
  let hasPaintedRemote = false;
  const flushSearchPaint = (immediate = false) => {
    if (searchToken !== activeSearchToken || signal.aborted) return;
    clearTimeout(paintTimer);
    const renderNow = () => {
      if (searchToken !== activeSearchToken || signal.aborted) return;
      lastSearchBuckets = nextBuckets;
      lastSearchYoutubeTracks = nextBuckets.youtube || [];
      lastSearchPlaylists = [...matchingLocalPlaylists, ...remotePlaylistsList];
      applySearchPlatformView(query, platform, { pendingLabels: [...pendingMap.values()] });
    };
    if (immediate || pendingMap.size === 0) {
      renderNow();
    } else {
      paintTimer = setTimeout(renderNow, 45);
    }
  };

  flushSearchPaint(true);

  const taskPromises = tasks.map(([id, , promise]) => promise
    .then((items) => {
      if (searchToken !== activeSearchToken || signal.aborted) return;
      nextBuckets[id] = Array.isArray(items) ? items : [];
    })
    .catch((err) => {
      if (err?.name === "AbortError") throw err;
      if (searchToken !== activeSearchToken || signal.aborted) return;
      nextBuckets[id] = [];
    })
    .finally(() => {
      if (searchToken !== activeSearchToken || signal.aborted) return;
      pendingMap.delete(id);
      const firstPaint = !hasPaintedRemote && (nextBuckets[id]?.length > 0 || pendingMap.size === 0);
      if (firstPaint) hasPaintedRemote = true;
      flushSearchPaint(firstPaint || pendingMap.size === 0);
    }));

  const playlistPromise = runPlaylists
    ? searchAudiusPlaylists(query, 5, signal)
      .then((items) => {
        if (searchToken !== activeSearchToken || signal.aborted) return;
        remotePlaylistsList = Array.isArray(items) ? items : [];
        flushSearchPaint(false);
      })
      .catch(() => {})
    : Promise.resolve();

  try {
    await Promise.all([...taskPromises, playlistPromise]);
    if (searchToken !== activeSearchToken || signal.aborted) return;
    inFlightSearchKey = "";
    saveCachedSearchSnapshot(requestKey, nextBuckets, lastSearchPlaylists, lastSearchYoutubeTracks);
    const hintTrack = lastSearchTracks[0] || null;
    if (hintTrack) void recordBackendSearchEvent(query, "search", hintTrack);
  } catch (error) {
    if (searchToken === activeSearchToken) inFlightSearchKey = "";
    if (error?.name === "AbortError") return;
    console.error("Lowkey search failed:", error);
    searchResultsStatus.textContent = "Could not reach open search right now. Local matches remain available below.";
    searchResultsStatus.dataset.error = "true";
  }
}

function renderSearchPlaylistChips(items) {
  if (!items.length) {
    searchPlaylistResults.hidden = true;
    searchPlaylistResults.replaceChildren();
    return;
  }
  searchPlaylistResults.hidden = false;
  searchPlaylistResults.innerHTML = items.map((pl, index) => `
    <button class="search-playlist-chip" type="button" data-search-playlist="${index}">
      <span aria-hidden="true">▶</span>
      <span>${escapeHtml(pl.name)}</span>
      <small>${escapeHtml(pl.creator || pl.count || "Playlist")}</small>
    </button>`).join("");
}

function handleSpotubeListClick(event, listTracks, context) {
  if (event.target.closest("a")) return;
  const queueBtn = event.target.closest("[data-spotube-queue]");
  if (queueBtn) {
    const track = listTracks[Number(queueBtn.dataset.spotubeQueue)];
    if (track) void addTrackToQueue(track);
    return;
  }
  const downloadBtn = event.target.closest("[data-spotube-download]");
  if (downloadBtn) {
    const track = listTracks[Number(downloadBtn.dataset.spotubeDownload)];
    if (track) void saveTrackOffline(track);
    return;
  }
  const detailsBtn = event.target.closest("[data-spotube-details]");
  if (detailsBtn) {
    const track = listTracks[Number(detailsBtn.dataset.spotubeDetails)];
    if (track) showTrackRights(track);
    return;
  }
  const likeBtn = event.target.closest(".track-like");
  if (likeBtn) {
    likeBtn.classList.toggle("liked");
    likeBtn.textContent = likeBtn.classList.contains("liked") ? "♥" : "♡";
    return;
  }
  const row = event.target.closest(".track-row[data-spotube-index]");
  if (!row) return;
  const idx = Number(row.dataset.spotubeIndex);
  const track = listTracks[idx];
  if (!track) return;
  if (track.kind === "youtube") {
    if (currentSource === "youtube" && activeYoutubeItem?.videoId === track.videoId) {
      setPlaying(!playing);
      return;
    }
    if (context?.type === "search") {
      const q = searchInput.value.trim() || track.title;
      void recordBackendSearchEvent(q, "play", track);
      playSearchResultWithMix(track, q);
      return;
    }
    const ytPool = listTracks.filter((item) => item.kind === "youtube");
    const ytIdx = Math.max(0, ytPool.findIndex((item) => item.videoId === track.videoId));
    const ytQueue = ytPool.map((item) => ({ ...item, kind: "youtube" }));
    playQueueItem(ytQueue, ytIdx, context);
    return;
  }
  if (track.needsStreamResolve && !track.streamUrl) {
    showToast(`Finding playable stream for “${track.title}”…`);
    void querySpotubeTracks(`${track.title} ${track.artist}`, { limit: 5 })
      .then((matches) => {
        const playable = (Array.isArray(matches) ? matches : []).find((m) => Boolean(safeExternalUrl(m?.streamUrl, true)));
        if (!playable) {
          showToast(`No direct stream matched “${track.title}” — try YouTube or Spotube.`);
          return;
        }
        track.streamUrl = playable.streamUrl;
        track.needsStreamResolve = false;
        if (playable.artworkUrl) track.artworkUrl = playable.artworkUrl;
        renderSpotubeTrackRows(searchTrackResults, lastSearchTracks, "search");
        if (context?.type === "search") {
          playSearchResultWithMix(track, searchInput.value.trim());
        } else {
          playSpotubeTrack(listTracks, idx, context);
        }
      })
      .catch(() => {
        showToast("Could not resolve audio stream right now.");
      });
    return;
  }
  if (Number.isInteger(track.localIndex)) {
    if (currentSource === "local" && currentLocalIndex === track.localIndex) setPlaying(!playing);
    else playLocalTrack(track.localIndex);
    return;
  }
  if (Number.isInteger(track.streamIndex)) {
    if (currentSource === "local" && currentStreamIndex === track.streamIndex) setPlaying(!playing);
    else playLinkedAudioTrack(track.streamIndex);
    return;
  }
  if (currentSource === "spotube" && isSameSpotubeTrack(spotubeQueue[currentSpotubeIndex], track)) {
    setPlaying(!playing);
    return;
  }
  if (context?.type === "search") {
    const q = searchInput.value.trim() || track.title;
    void recordBackendSearchEvent(q, "play", track);
    playSearchResultWithMix(track, q);
    return;
  }
  playSpotubeTrack(listTracks, idx, context);
}

searchInput.addEventListener("input", () => {
  if (suppressNextSlashAt && Date.now() - suppressNextSlashAt < 150 && searchInput.value === "/") {
    suppressNextSlashAt = 0;
    searchInput.value = "";
    clearSearchButton.hidden = true;
    return;
  }
  const value = searchInput.value;
  clearSearchButton.hidden = value.trim().length === 0;
  clearTimeout(searchDebounceTimer);
  if (!value.trim()) {
    clearGlobalSearch();
    return;
  }
  searchDebounceTimer = setTimeout(() => {
    void executeGlobalSearch(value);
  }, 240);
});

searchInput.addEventListener("keydown", (event) => {
  if (event.key === "Enter") {
    event.preventDefault();
    clearTimeout(searchDebounceTimer);
    void executeGlobalSearch(searchInput.value);
  } else if (event.key === "Escape" && searchInput.value) {
    event.preventDefault();
    clearGlobalSearch();
  }
});

clearSearchButton.addEventListener("click", clearGlobalSearch);
searchClearAllButton.addEventListener("click", clearGlobalSearch);

const SpeechRecognitionCtor = window.SpeechRecognition || window.webkitSpeechRecognition;
if (voiceSearchButton && SpeechRecognitionCtor) {
  let activeRecognition = null;
  const defaultSearchPlaceholder = searchInput.placeholder;
  const searchBox = searchInput.closest(".search-box");
  const clearInlineVoiceError = () => {
    if (!searchBox?.classList.contains("is-voice-error")) return;
    searchBox.classList.remove("is-voice-error");
    searchInput.placeholder = defaultSearchPlaceholder;
  };
  searchInput.addEventListener("input", clearInlineVoiceError);
  voiceSearchButton.hidden = false;
  voiceSearchButton.addEventListener("click", () => {
    if (activeRecognition) {
      try { activeRecognition.stop(); } catch {}
      return;
    }
    if (playing) {
      setPlaying(false);
    }
    const recognition = new SpeechRecognitionCtor();
    recognition.lang = navigator.language || "en-US";
    recognition.interimResults = true;
    recognition.maxAlternatives = 1;
    let voiceHadResult = false;
    let voiceErrorMessage = "";
    let latestVoiceTranscript = "";
    let finalSearchSent = false;
    activeRecognition = recognition;
    searchInput.value = "";
    searchInput.placeholder = "Listening…";
    searchInput.readOnly = true;
    searchBox?.classList.remove("is-voice-error");
    searchBox?.classList.add("is-voice-listening");
    clearSearchButton.hidden = true;
    voiceSearchButton.classList.add("is-listening");
    voiceSearchButton.setAttribute("aria-pressed", "true");
    voiceSearchButton.title = "Listening… click to stop";

    recognition.onresult = (event) => {
      let interim = "";
      let finalText = "";
      for (let i = event.resultIndex || 0; i < (event.results?.length || 0); i += 1) {
        const res = event.results[i];
        const piece = String(res?.[0]?.transcript || "").trim();
        if (!piece) continue;
        if (res.isFinal) finalText += `${piece} `;
        else interim += `${piece} `;
      }
      const combined = `${finalText}${interim}`.trim();
      if (!combined) return;
      voiceHadResult = true;
      latestVoiceTranscript = combined;
      searchInput.value = combined;
      clearSearchButton.hidden = false;
      if (finalText.trim()) {
        finalSearchSent = true;
        void executeGlobalSearch(finalText.trim());
      }
    };
    recognition.onerror = (event) => {
      const code = event?.error || "";
      if (code === "no-speech") {
        voiceErrorMessage = "No speech heard · type or mic";
      } else if (code === "network") {
        voiceErrorMessage = "Network error · type or retry";
      } else if (code === "not-allowed" || code === "service-not-allowed") {
        voiceErrorMessage = "Allow mic or type to search";
      } else if (code && code !== "aborted") {
        voiceErrorMessage = "Voice unavailable · type here";
      }
    };
    recognition.onend = () => {
      activeRecognition = null;
      searchInput.readOnly = false;
      searchBox?.classList.remove("is-voice-listening");
      voiceSearchButton.classList.remove("is-listening");
      voiceSearchButton.setAttribute("aria-pressed", "false");
      voiceSearchButton.title = "Search by voice";
      if (!voiceHadResult) {
        searchInput.placeholder = voiceErrorMessage || "Didn't catch that · type or mic";
        searchBox?.classList.add("is-voice-error");
      } else {
        searchInput.placeholder = defaultSearchPlaceholder;
        searchBox?.classList.remove("is-voice-error");
        if (!finalSearchSent && latestVoiceTranscript.trim()) {
          finalSearchSent = true;
          void executeGlobalSearch(latestVoiceTranscript.trim());
        }
      }
    };
    try {
      recognition.start();
    } catch {
      voiceErrorMessage = "Voice unavailable · type here";
      recognition.onend();
    }
  });
}

function selectOrFilterSearchPlatform(platform) {
  syncSearchPlatformFilterUi(platform);
  const currentQuery = searchInput.value.trim();
  if (!currentQuery) return;
  if (!inFlightSearchKey && lastUnifiedHadAll && lastUnifiedSearchQuery === currentQuery) {
    applySearchPlatformView(currentQuery, activeSearchPlatform);
  } else {
    void executeGlobalSearch(currentQuery);
  }
}

searchPlatformFilter?.addEventListener("change", () => {
  selectOrFilterSearchPlatform(searchPlatformFilter.value);
});
mobileSearchPlatformFilter?.addEventListener("change", () => {
  selectOrFilterSearchPlatform(mobileSearchPlatformFilter.value);
});
youtubeEmbedFilterPill?.addEventListener("click", () => {
  youtubeEmbeddableOnly = !youtubeEmbeddableOnly;
  try {
    localStorage.setItem("lowkey-yt-embeddable-only", youtubeEmbeddableOnly ? "true" : "false");
  } catch {}
  syncYoutubeEmbedFilterUi();
  if (searchInput.value.trim()) void executeGlobalSearch(searchInput.value);
});

previewFilterPill?.addEventListener("click", () => {
  showPreviewResults = !showPreviewResults;
  try {
    localStorage.setItem("lowkey-show-preview-results", showPreviewResults ? "true" : "false");
  } catch {}
  syncYoutubeEmbedFilterUi();
  const currentQuery = searchInput.value.trim();
  if (currentQuery && lastUnifiedSearchQuery === currentQuery) {
    applySearchPlatformView(currentQuery, activeSearchPlatform);
  } else if (currentQuery) {
    void executeGlobalSearch(currentQuery);
  }
});

fossToggleGrid?.addEventListener("click", (event) => {
  const toggleBtn = event.target.closest("[data-toggle-platform]");
  if (!toggleBtn) return;
  const platformId = toggleBtn.dataset.togglePlatform;
  if (!allSearchPlatformIds.includes(platformId)) return;
  if (enabledPlatformIds.has(platformId)) {
    enabledPlatformIds.delete(platformId);
  } else {
    enabledPlatformIds.add(platformId);
  }
  saveEnabledPlatforms();
  renderFossPlatformToggles();
  syncSearchPlatformFilterUi(activeSearchPlatform);
  const label = SEARCH_PLATFORMS.find((p) => p.id === platformId)?.optionLabel || platformId;
  showToast(enabledPlatformIds.has(platformId) ? `${label} enabled in search.` : `${label} disabled in search.`);
  const activeQuery = searchInput?.value.trim();
  if (activeQuery && lastUnifiedSearchQuery === activeQuery) {
    void executeGlobalSearch(activeQuery, { navigate: false });
  }
});

fossEnableAllBtn?.addEventListener("click", () => {
  allSearchPlatformIds.forEach((id) => enabledPlatformIds.add(id));
  saveEnabledPlatforms();
  renderFossPlatformToggles();
  syncSearchPlatformFilterUi(activeSearchPlatform);
  showToast("All open-source search platforms enabled.");
  const activeQuery = searchInput?.value.trim();
  if (activeQuery && lastUnifiedSearchQuery === activeQuery) {
    void executeGlobalSearch(activeQuery, { navigate: false });
  }
});

function wirePageSearchInput(inputEl, clearBtn, onFilter) {
  if (!inputEl) return;
  inputEl.addEventListener("input", () => {
    if (clearBtn) clearBtn.hidden = inputEl.value.trim().length === 0;
    onFilter();
  });
  inputEl.addEventListener("keydown", (event) => {
    if (event.key === "Escape" && inputEl.value) {
      event.preventDefault();
      inputEl.value = "";
      if (clearBtn) clearBtn.hidden = true;
      onFilter();
    }
  });
  clearBtn?.addEventListener("click", () => {
    inputEl.value = "";
    clearBtn.hidden = true;
    onFilter();
    inputEl.focus();
  });
}

wirePageSearchInput(localSearchInput, localSearchClear, () => {
  renderLocalTracks();
  renderOfflineTracks();
  renderLinkedAudioTracks();
});

searchPlaylistResults.addEventListener("click", (event) => {
  const chip = event.target.closest("[data-search-playlist]");
  if (!chip) return;
  const playlist = lastSearchPlaylists[Number(chip.dataset.searchPlaylist)];
  if (!playlist) return;
  void openAndStreamHomePlaylist(playlist, { autoPlay: true, navigateHome: true });
});

searchTrackResults.addEventListener("click", (event) => {
  handleSpotubeListClick(event, lastSearchTracks, { type: "search" });
});

searchYoutubeResults?.addEventListener("click", (event) => {
  if (event.target.closest("a")) return;
  const queueBtn = event.target.closest("[data-yt-search-queue]");
  if (queueBtn) {
    const track = lastSearchYoutubeTracks[Number(queueBtn.dataset.ytSearchQueue)];
    if (track) void addTrackToQueue(track);
    return;
  }
  const detailsBtn = event.target.closest("[data-yt-search-details]");
  if (detailsBtn) {
    const track = lastSearchYoutubeTracks[Number(detailsBtn.dataset.ytSearchDetails)];
    if (track) showTrackRights(track);
    return;
  }
  const likeBtn = event.target.closest(".track-like");
  if (likeBtn) {
    likeBtn.classList.toggle("liked");
    likeBtn.textContent = likeBtn.classList.contains("liked") ? "♥" : "♡";
    return;
  }
  const row = event.target.closest(".track-row[data-yt-search-index]");
  if (!row) return;
  const ytIdx = Number(row.dataset.ytSearchIndex);
  const track = lastSearchYoutubeTracks[ytIdx];
  if (!track) return;
  if (currentSource === "youtube" && activeYoutubeItem?.videoId === track.videoId) {
    setPlaying(!playing);
    return;
  }
  const q = searchInput.value.trim() || track.title;
  void recordBackendSearchEvent(q, "play", track);
  playSearchResultWithMix(track, q);
});

if (youtubeApiKeyInput) youtubeApiKeyInput.value = youtubeApiKey;
if (youtubeApiKeyClear) youtubeApiKeyClear.hidden = !youtubeApiKey;
setYoutubeConnectionState(Boolean(youtubeAccessToken));
if (youtubeBrowserTip && navigator.brave && typeof navigator.brave.isBrave === "function") {
  navigator.brave.isBrave()
    .then((isBrave) => {
      if (isBrave) {
        youtubeBrowserTip.textContent = "Brave detected — browser Shields handle ad and tracker filtering inside YouTube’s player.";
      }
    })
    .catch(() => {});
}
youtubeApiKeyForm?.addEventListener("submit", (event) => {
  event.preventDefault();
  const val = youtubeApiKeyInput.value.trim();
  youtubeApiKey = val;
  try {
    if (val) localStorage.setItem(youtubeApiKeyStorageKey, val);
    else localStorage.removeItem(youtubeApiKeyStorageKey);
  } catch (error) {
    console.error("Lowkey could not save YouTube API key:", error);
  }
  if (youtubeApiKeyClear) youtubeApiKeyClear.hidden = !youtubeApiKey;
  setYoutubeConnectionState(Boolean(youtubeAccessToken));
  showToast(youtubeApiKey ? "YouTube Data API v3 key saved." : "Cleared YouTube API key; using local search endpoint.");
});
youtubeApiKeyClear?.addEventListener("click", () => {
  youtubeApiKey = "";
  if (youtubeApiKeyInput) youtubeApiKeyInput.value = "";
  youtubeApiKeyClear.hidden = true;
  try {
    localStorage.removeItem(youtubeApiKeyStorageKey);
  } catch {}
  setYoutubeConnectionState(Boolean(youtubeAccessToken));
  showToast("Cleared YouTube API key.");
});

homePlaylistTracks.addEventListener("click", (event) => {
  handleSpotubeListClick(event, homePanelTracks, { type: "home-playlist", key: activeHomePlaylistKey });
});

homePlaylistPlayAllButton.addEventListener("click", () => {
  if (!homePanelTracks.length) return;
  const activeInHome = (currentSource === "spotube" || currentSource === "youtube") &&
    activeSpotubeContext?.type === "home-playlist" &&
    String(activeSpotubeContext?.key || "").includes(String(activeHomePlaylistKey));
  if (activeInHome) {
    setPlaying(!playing);
  } else {
    const startIdx = shuffleEnabled && homePanelTracks.length > 1
      ? Math.floor(Math.random() * homePanelTracks.length)
      : 0;
    playQueueItem(homePanelTracks, startIdx, { type: "home-playlist", key: activeHomePlaylistKey });
  }
});

homePlaylistAddQueueButton?.addEventListener("click", () => {
  if (!homePanelTracks.length) return;
  if (!spotubeQueue.length) {
    playQueueItem(homePanelTracks, 0, { type: "home-playlist", key: activeHomePlaylistKey });
    return;
  }
  const existingIds = new Set(spotubeQueue.map((item) => item.videoId || item.id));
  const additions = homePanelTracks.filter((item) => !existingIds.has(item.videoId || item.id));
  const finalAdd = additions.length ? additions : homePanelTracks;
  spotubeQueue = [...spotubeQueue, ...finalAdd];
  renderExpandedQueue();
  saveWebPlaybackSnapshot();
  showToast(`Added ${finalAdd.length} songs to queue.`);
});

homePlaylistEditButton?.addEventListener("click", () => {
  if (!activeHomePlaylistMeta || !homePlaylistEditBar) return;
  const eff = getEffectivePlaylistMeta(activeHomePlaylistMeta);
  if (homePlaylistEditName) homePlaylistEditName.value = eff.name || "";
  if (homePlaylistEditSource) homePlaylistEditSource.value = eff.sourceMode || "youtube_music";
  homePlaylistEditBar.hidden = !homePlaylistEditBar.hidden;
  if (!homePlaylistEditBar.hidden) homePlaylistEditName?.focus();
});

homePlaylistEditCancel?.addEventListener("click", () => {
  if (homePlaylistEditBar) homePlaylistEditBar.hidden = true;
});

homePlaylistEditSave?.addEventListener("click", () => {
  if (!activeHomePlaylistMeta) return;
  const key = String(activeHomePlaylistMeta.id || activeHomePlaylistMeta.name || "").trim().toLowerCase();
  const nextName = (homePlaylistEditName?.value || "").trim().slice(0, 42) || activeHomePlaylistMeta.name;
  const nextSource = homePlaylistEditSource?.value || "youtube_music";
  playlistCustomizations[key] = { customName: nextName, sourceMode: nextSource };
  savePlaylistCustomizations();
  if (homePlaylistEditBar) homePlaylistEditBar.hidden = true;
  showToast(`Saved playlist “${nextName}”.`);
  void openAndStreamHomePlaylist(activeHomePlaylistMeta, { autoPlay: false });
});

homePlaylistCloseButton.addEventListener("click", () => {
  homePlaylistPanel.hidden = true;
  activeHomePlaylistKey = null;
  updateActiveHomePlaylistCards();
});

spotubeHomePlaylistsContainer.addEventListener("click", (event) => {
  const card = event.target.closest("[data-spotube-home-index]");
  if (!card) return;
  const playlist = spotubeHomePlaylists[Number(card.dataset.spotubeHomeIndex)];
  if (playlist) void openAndStreamHomePlaylist(playlist, { autoPlay: false });
});

recommendedHomePlaylistsContainer?.addEventListener("click", (event) => {
  const card = event.target.closest("[data-recommended-home-index]");
  if (!card) return;
  const playlist = renderedRecommendedPlaylists[Number(card.dataset.recommendedHomeIndex)];
  if (playlist) void openAndStreamHomePlaylist(playlist, { autoPlay: false });
});

refreshRecommendedHomeButton?.addEventListener("click", () => {
  clearRecommendedPlaylistCache();
  void loadRecommendedPlaylists();
});

customizeMixButton?.addEventListener("click", () => {
  void openCustomizeMixDialog();
});

customizeMixClose?.addEventListener("click", () => customizeMixDialog?.close());

customizeGenreChips?.addEventListener("click", (event) => {
  const chip = event.target.closest("[data-custom-genre]");
  if (!chip) return;
  const genre = chip.dataset.customGenre;
  if (draftCustomGenres.includes(genre)) {
    draftCustomGenres = draftCustomGenres.filter((g) => g !== genre);
  } else {
    draftCustomGenres = [...draftCustomGenres, genre];
  }
  renderCustomizeDialogContents();
});

customizeMoodChips?.addEventListener("click", (event) => {
  const chip = event.target.closest("[data-custom-mood]");
  if (!chip) return;
  const mood = chip.dataset.customMood;
  if (draftCustomMoods.includes(mood)) {
    draftCustomMoods = draftCustomMoods.filter((m) => m !== mood);
  } else {
    draftCustomMoods = [...draftCustomMoods, mood];
  }
  renderCustomizeDialogContents();
});

customizeKeywordAddBtn?.addEventListener("click", () => {
  const val = customizeKeywordInput ? customizeKeywordInput.value.trim() : "";
  if (!val) return;
  const lower = val.toLowerCase();
  draftBlockedQueries = draftBlockedQueries.filter((q) => q.toLowerCase() !== lower);
  if (!draftExtraKeywords.some((k) => k.toLowerCase() === lower)) {
    draftExtraKeywords = [val, ...draftExtraKeywords];
  }
  if (customizeKeywordInput) customizeKeywordInput.value = "";
  renderCustomizeDialogContents();
});

customizeKeywordsList?.addEventListener("click", (event) => {
  const btn = event.target.closest("[data-remove-keyword]");
  if (!btn) return;
  const kw = btn.dataset.removeKeyword;
  const lower = kw.toLowerCase();
  draftExtraKeywords = draftExtraKeywords.filter((k) => k.toLowerCase() !== lower);
  if (!draftBlockedQueries.some((q) => q.toLowerCase() === lower)) {
    draftBlockedQueries = [...draftBlockedQueries, kw];
  }
  renderCustomizeDialogContents();
});

customizeClearHistoryBtn?.addEventListener("click", async () => {
  await clearBackendTasteHistory();
  draftCustomGenres = [];
  draftCustomMoods = [];
  draftExtraKeywords = [];
  draftBlockedQueries = [];
  if (customizeMixTitleInput) customizeMixTitleInput.value = "";
  renderCustomizeDialogContents();
});

settingsClearHistoryBtn?.addEventListener("click", () => {
  void clearBackendTasteHistory();
});

customizeMixForm?.addEventListener("submit", async (event) => {
  event.preventDefault();
  try {
    locationConfig.location = draftLocation;
    locationConfig.regionalStyles = [...draftRegionalStyles];
    locationConfig.eraStyle = draftEraStyle;
    saveLocationConfig();
    applyLocationPreferencesToUi();
    void loadSpotubeHomePlaylists();
    if (!hasLocalPythonBackend()) {
      clearRecommendedPlaylistCache();
      renderRecommendedPlaylists();
      customizeMixDialog?.close();
      showToast("Saved regional mix preferences locally.");
      return;
    }
    const response = await fetch("./api/recommendations", {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        location: draftLocation,
        regionalStyles: draftRegionalStyles,
        eraStyle: draftEraStyle,
        customTitle: customizeMixTitleInput ? customizeMixTitleInput.value.trim() : "",
        selectedGenres: draftCustomGenres,
        selectedMoods: draftCustomMoods,
        extraKeywords: draftExtraKeywords,
        blockedQueries: draftBlockedQueries
      })
    });
    if (!response.ok) throw new Error("Failed to save custom mix");
    recommendedHomeState = await response.json();
    clearRecommendedPlaylistCache();
    renderRecommendedPlaylists();
    customizeMixDialog?.close();
    const primary = recommendedHomeState.playlists?.[0];
    if (primary) {
      void openAndStreamHomePlaylist(primary, { autoPlay: false });
      showToast(`Rebuilt “${primary.name}” on Home.`);
    } else {
      showToast("Saved mix preferences.");
    }
  } catch (error) {
    console.warn("Could not save custom mix:", error);
    showToast("Could not save custom mix right now.");
  }
});

customizeRegionalChips?.addEventListener("click", (event) => {
  const chip = event.target.closest("[data-custom-region-style]");
  if (!chip) return;
  const style = chip.dataset.customRegionStyle;
  if (draftRegionalStyles.includes(style)) {
    draftRegionalStyles = draftRegionalStyles.filter((s) => s !== style);
  } else {
    draftRegionalStyles = [...draftRegionalStyles, style];
  }
  renderCustomizeDialogContents();
});

customizeEraChips?.addEventListener("click", (event) => {
  const chip = event.target.closest("[data-custom-era]");
  if (!chip) return;
  draftEraStyle = chip.dataset.customEra || "all";
  renderCustomizeDialogContents();
});

locationSelect?.addEventListener("change", () => {
  const nextLoc = regionalPresetCatalog[locationSelect.value] ? locationSelect.value : "global";
  locationConfig.location = nextLoc;
  const preset = regionalPresetCatalog[nextLoc];
  locationConfig.regionalStyles = [...preset.defaultStyles];
  saveLocationConfig();
  playlistTrackCache.clear();
  applyLocationPreferencesToUi();
  void loadSpotubeHomePlaylists();
  void syncLocationPrefsToBackend();
  if (playlists[0]) void openAndStreamHomePlaylist(playlists[0], { autoPlay: false });
  showToast(`Location updated to ${preset.label}.`);
});

settingsEraSelect?.addEventListener("change", () => {
  locationConfig.eraStyle = ["all", "90s", "2000s", "modern"].includes(settingsEraSelect.value) ? settingsEraSelect.value : "all";
  saveLocationConfig();
  playlistTrackCache.clear();
  applyLocationPreferencesToUi();
  void loadSpotubeHomePlaylists();
  void syncLocationPrefsToBackend();
  if (playlists[0]) void openAndStreamHomePlaylist(playlists[0], { autoPlay: false });
});

settingsRegionalChips?.addEventListener("click", (event) => {
  const chip = event.target.closest("[data-settings-style]");
  if (!chip) return;
  const style = chip.dataset.settingsStyle;
  const preset = regionalPresetCatalog[locationConfig.location] || regionalPresetCatalog.global;
  const current = locationConfig.regionalStyles.length ? [...locationConfig.regionalStyles] : [...preset.defaultStyles];
  const updated = current.includes(style) ? current.filter((s) => s !== style) : [...current, style];
  locationConfig.regionalStyles = updated.length ? updated : [style];
  saveLocationConfig();
  playlistTrackCache.clear();
  applyLocationPreferencesToUi();
  void loadSpotubeHomePlaylists();
  void syncLocationPrefsToBackend();
  if (playlists[0]) void openAndStreamHomePlaylist(playlists[0], { autoPlay: false });
});

locationCustomizeMixButton?.addEventListener("click", () => {
  void openCustomizeMixDialog();
});

applyLocationPreferencesToUi();

refreshSpotubeHomeButton.addEventListener("click", () => {
  void loadSpotubeHomePlaylists();
void loadRecommendedPlaylists();
void loadOfflineTracks();
const restoredSnapshot = restoreWebPlaybackSnapshot();
scheduleIdleTask(() => {
  if (!restoredSnapshot && playlists[0]) {
    void openAndStreamHomePlaylist(playlists[0], { autoPlay: false });
  }
  if (isPlatformEnabled("youtube") && !youtubePlayerApiPromise && !window.YT?.Player) {
    void loadYoutubePlayerApi().catch(() => {});
  }
}, 900);
});

spotubeProviderSelect.addEventListener("change", () => {
  spotubeConfig.provider = spotubeProviderSelect.value;
  saveSpotubeConfig();
  playlistTrackCache.clear();
  const messages = {
    hybrid: "Spotube is using Audius + Internet Archive open providers.",
    audius: "Spotube is using Audius full-length open audio streams.",
    archive: "Spotube is using Internet Archive full-length open audio.",
    bridge: "Enter your local Spotube Bridge URL below and click Connect & test."
  };
  updateSpotubeSettingsUi(messages[spotubeConfig.provider], false);
  if (searchInput.value.trim()) void executeGlobalSearch(searchInput.value);
});

spotubeJamendoForm?.addEventListener("submit", (event) => {
  event.preventDefault();
  const clientId = spotubeJamendoInput ? spotubeJamendoInput.value.trim() : "";
  spotubeConfig.jamendoClientId = clientId;
  saveSpotubeConfig();
  updateSpotubeSettingsUi(
    clientId ? "Saved Jamendo Client ID. Creative Commons full tracks are enabled in Spotube." : "Cleared Jamendo Client ID.",
    false
  );
  showToast(clientId ? "Jamendo Client ID saved." : "Cleared Jamendo Client ID.");
  if (searchInput.value.trim()) void executeGlobalSearch(searchInput.value);
});

spotubeJamendoClear?.addEventListener("click", () => {
  spotubeConfig.jamendoClientId = "";
  saveSpotubeConfig();
  updateSpotubeSettingsUi("Cleared Jamendo Client ID.", false);
  showToast("Cleared Jamendo Client ID.");
  if (searchInput.value.trim()) void executeGlobalSearch(searchInput.value);
});

spotubeBridgeForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  const raw = spotubeBridgeUrlInput.value.trim();
  const validUrl = safeExternalUrl(raw, true);
  spotubeBridgeUrlInput.setCustomValidity(validUrl ? "" : "Enter a valid HTTPS or local http://127.0.0.1 URL.");
  if (!spotubeBridgeForm.reportValidity()) return;
  spotubeConfig.bridgeUrl = validUrl;
  saveSpotubeConfig();
  updateSpotubeSettingsUi("Testing Spotube bridge connection…", false);
  try {
    await searchBridgeTracks("morning", 1);
    spotubeConnectionState.textContent = "Connected · Local bridge";
    updateSpotubeSettingsUi(`Connected to Spotube bridge at ${validUrl}.`, false);
  } catch (error) {
    console.warn("Spotube bridge test failed:", error);
    spotubeConnectionState.textContent = "Bridge unreachable";
    updateSpotubeSettingsUi("Bridge did not respond. Lowkey will fall back to open providers until your bridge is running.", true);
  }
});

void loadSpotubeHomePlaylists();
void loadRecommendedPlaylists();
void loadOfflineTracks();
const restoredSnapshot = restoreWebPlaybackSnapshot();
scheduleIdleTask(() => {
  if (!restoredSnapshot && playlists[0]) {
    void openAndStreamHomePlaylist(playlists[0], { autoPlay: false });
  }
  if (isPlatformEnabled("youtube") && !youtubePlayerApiPromise && !window.YT?.Player) {
    void loadYoutubePlayerApi().catch(() => {});
  }
}, 900);

document.querySelector("#choose-folder-button").addEventListener("click", chooseMusicFolder);
document.querySelector("#scan-folder-button").addEventListener("click", scanMusicFolder);
document.querySelector("#import-local-button").addEventListener("click", importFilesToMusicFolder);
document.querySelector("#choose-files-button").addEventListener("click", () => localFileInput.click());
localFileInput.addEventListener("change", () => {
  addSessionFiles(Array.from(localFileInput.files || []));
  localFileInput.value = "";
});
localDirectoryInput.addEventListener("change", () => {
  const files = Array.from(localDirectoryInput.files || []);
  const selectedFolder = files[0]?.webkitRelativePath.split("/")[0];
  if (selectedFolder) {
    musicFolderHandle = null;
    updateFolderControls(null, `“${selectedFolder}” is available for this session only in this browser. Folder import isn't supported here.`, selectedFolder);
  }
  addSessionFiles(files);
  localDirectoryInput.value = "";
});

localTrackList.addEventListener("click", (event) => {
  const queueBtn = event.target.closest("[data-local-queue]");
  if (queueBtn) {
    void addTrackToQueue({ localIndex: Number(queueBtn.dataset.localQueue) });
    return;
  }
  const row = event.target.closest(".local-track-row");
  if (!row) return;
  const index = Number(row.dataset.localIndex);
  if (event.target.closest(".local-track-remove")) {
    const [removed] = localTracks.splice(index, 1);
    URL.revokeObjectURL(removed.url);
    if (currentSource === "local") {
      if (currentLocalIndex === index) {
        localAudio.pause();
        localAudio.removeAttribute("src");
        localAudio.load();
        currentSource = "demo";
        currentLocalIndex = -1;
        setTrack(0);
        updatePlayButton(false);
      } else if (currentLocalIndex > index) {
        currentLocalIndex -= 1;
      }
    }
    renderLocalTracks();
    return;
  }
  if (currentSource === "local" && currentLocalIndex === index) setPlaying(!playing);
  else playLocalTrack(index);
});

artistStreamForm.addEventListener("submit", (event) => {
  event.preventDefault();
  const audioUrlInput = artistStreamForm.elements.audioUrl;
  const sourceUrlInput = artistStreamForm.elements.sourceUrl;
  audioUrlInput.setCustomValidity(safeExternalUrl(audioUrlInput.value.trim())
    ? ""
    : "Enter an HTTPS audio URL without embedded credentials.");
  sourceUrlInput.setCustomValidity(!sourceUrlInput.value.trim() || safeExternalUrl(sourceUrlInput.value.trim())
    ? ""
    : "Use an HTTPS source page without embedded credentials.");
  if (!artistStreamForm.reportValidity()) return;

  streamTracks.push({
    title: artistStreamForm.elements.title.value.trim(),
    artist: artistStreamForm.elements.artist.value.trim(),
    audioUrl: safeExternalUrl(audioUrlInput.value.trim()),
    sourceUrl: safeExternalUrl(sourceUrlInput.value.trim()),
    duration: NaN
  });
  artistStreamForm.reset();
  renderLinkedAudioTracks();
  showToast("Artist-submitted stream added for this session.");
});

linkedAudioList.addEventListener("click", (event) => {
  const row = event.target.closest(".linked-audio-row");
  if (!row) return;
  const index = Number(row.dataset.streamIndex);
  const track = streamTracks[index];
  if (!track) return;

  if (event.target.closest("[data-stream-details]")) {
    showTrackRights({
      title: track.title,
      artist: track.artist,
      album: "Artist-submitted streams",
      collectionLabel: "Collection",
      provider: "Artist-submitted audio URL",
      sourceUrl: track.sourceUrl || track.audioUrl,
      rightsHolder: null,
      licenseName: null,
      licenseUrl: null,
      redistributionAllowed: null
    });
    return;
  }
  if (event.target.closest(".local-track-remove")) {
    streamTracks.splice(index, 1);
    if (currentSource === "local" && currentStreamIndex === index) {
      localAudio.pause();
      localAudio.removeAttribute("src");
      localAudio.load();
      currentSource = "demo";
      currentStreamIndex = -1;
      setTrack(0);
      updatePlayButton(false);
    } else if (currentStreamIndex > index) {
      currentStreamIndex -= 1;
    }
    renderLinkedAudioTracks();
    return;
  }
  if (currentSource === "local" && currentStreamIndex === index) setPlaying(!playing);
  else playLinkedAudioTrack(index);
});

localAudio.addEventListener("loadedmetadata", () => {
  if (currentSource !== "local" && currentSource !== "spotube") return;
  if (currentSource === "spotube") {
    const track = spotubeQueue[currentSpotubeIndex];
    if (track && Number.isFinite(localAudio.duration) && localAudio.duration > 0) {
      track.durationSeconds = localAudio.duration;
      track.duration = formatDuration(localAudio.duration);
    }
    updatePlayerProgress();
    return;
  }
  const track = currentLocalIndex >= 0 ? localTracks[currentLocalIndex] : streamTracks[currentStreamIndex];
  if (track) track.duration = localAudio.duration;
  updatePlayerProgress();
  renderLocalTracks();
  renderLinkedAudioTracks();
});
localAudio.addEventListener("timeupdate", () => {
  if ((currentSource === "local" || currentSource === "spotube") && !localAudio.paused && !playing) {
    updatePlayButton(true);
  }
  if (document.hidden) updatePlayerProgress();
  else schedulePlaybackProgressUpdate();
});
localAudio.addEventListener("play", () => {
  if (currentSource !== "local" && currentSource !== "spotube") {
    localAudio.pause();
    return;
  }
  updatePlayButton(true);
});
localAudio.addEventListener("playing", () => {
  if (currentSource !== "local" && currentSource !== "spotube") {
    localAudio.pause();
    return;
  }
  updatePlayButton(true);
});
localAudio.addEventListener("pause", () => {
  if (currentSource === "local" || currentSource === "spotube") {
    updatePlayButton(false);
  }
});
localAudio.addEventListener("ended", () => {
  if (repeatMode === "one" && (currentSource === "local" || currentSource === "spotube")) {
    localAudio.currentTime = 0;
    localAudio.play().catch((error) => {
      console.error("Lowkey could not repeat audio:", error);
      showToast("This stream could not be repeated by your browser.");
    });
    return;
  }
  if (repeatMode === "all") {
    playAdjacentTrack(1);
    return;
  }
  localAudio.pause();
  localAudio.currentTime = 0;
  stopPlaybackProgressUpdates();
  updatePlayButton(false);
  updatePlayerProgress();
});
localAudio.addEventListener("error", () => {
  if ((currentSource === "local" || currentSource === "spotube") && localAudio.error) {
    console.error("Lowkey audio error:", localAudio.error.message || localAudio.error.code);
    if (currentSource === "spotube") {
      showToast("This Spotube stream is unavailable. Try another track or provider.");
    } else {
      showToast(currentStreamIndex >= 0
        ? "This direct audio URL could not be played. Check the URL, format, and host’s streaming permissions."
        : "This audio format may not be supported by your browser.");
    }
  }
});
window.addEventListener("beforeunload", () => {
  saveWebPlaybackSnapshot();
  for (const track of localTracks) URL.revokeObjectURL(track.url);
  for (const track of offlineTracks) {
    if (track.objectUrl) URL.revokeObjectURL(track.objectUrl);
  }
});

let suppressNextSlashAt = 0;

document.addEventListener("keydown", (event) => {
  const targetTag = event.target?.tagName || "";
  const isTypingTarget = event.target?.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(targetTag);
  if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
    event.preventDefault();
    if (pageFromHash() === "local" && localSearchInput) {
      localSearchInput.focus();
    } else {
      searchInput.focus();
    }
  } else if (!event.metaKey && !event.ctrlKey && !event.altKey && event.key === "/" && !isTypingTarget) {
    event.preventDefault();
    suppressNextSlashAt = Date.now();
    if (pageFromHash() === "local" && localSearchInput) {
      localSearchInput.focus();
    } else {
      searchInput.focus();
    }
  }
  if (event.key === "Escape") {
    if (dialog.open) dialog.close();
    else if (!expandedPlayer.hidden) closeExpandedPlayer();
  }
});

let draftPlaylistMood = "auto";
let draftPlaylistCovers = [];
let draftPlaylistPreviewTimer = 0;
let draftPlaylistPreviewAbort = null;
let draftPlaylistStatusText = "Type a name or pick a mood for an album collage";

function getDraftPlaylistMeta() {
  const rawName = (document.querySelector("#playlist-name")?.value || "").trim();
  const moodLabel = PLAYLIST_MOOD_PRESETS[draftPlaylistMood]?.label || "Auto from name";
  const inputName = rawName || (draftPlaylistMood !== "auto" ? moodLabel : "Your new playlist");
  const color = userPlaylistColors[playlists.length % userPlaylistColors.length];
  const badge = draftPlaylistMood !== "auto"
    ? (PLAYLIST_MOOD_PRESETS[draftPlaylistMood]?.badge || "PLAYLIST")
    : (rawName ? rawName.slice(0, 14).toUpperCase() : "COLLAGE");
  return {
    id: `draft:${inputName}:${draftPlaylistMood}`,
    name: inputName,
    mood: draftPlaylistMood,
    query: "",
    color,
    thumbStyle: "auto",
    art: badge,
    coverImages: draftPlaylistCovers
  };
}

function renderPlaylistDialogPreview() {
  if (!playlistPreviewWrap) return;
  const draftMeta = getDraftPlaylistMeta();
  const cached = getCachedCollageUrls(draftMeta);
  if (cached.length) {
    draftMeta.coverImages = cached;
    draftPlaylistCovers = cached;
  }
  const moodLabel = PLAYLIST_MOOD_PRESETS[draftPlaylistMood]?.label || "Auto from name";
  const derived = deriveCollageSearchQuery(draftMeta);
  const subtitle = draftMeta.coverImages?.length
    ? `2×2 collage · ${moodLabel} (${derived})`
    : draftPlaylistStatusText;
  playlistPreviewWrap.innerHTML = `
    <div class="playlist-preview-card">
      ${buildPlaylistArtHtml(draftMeta, playlists.length, { skipFetch: true })}
      <div class="playlist-preview-copy">
        <strong>${escapeHtml(draftMeta.name)}</strong>
        <small>${escapeHtml(subtitle)}</small>
      </div>
    </div>`;
}

function refreshDraftPlaylistCollage({ immediate = false } = {}) {
  clearTimeout(draftPlaylistPreviewTimer);
  const draftMeta = getDraftPlaylistMeta();
  const cached = getCachedCollageUrls({ ...draftMeta, coverImages: [] });
  if (cached.length >= 4) {
    draftPlaylistCovers = cached;
    draftPlaylistStatusText = `2×2 collage · ${PLAYLIST_MOOD_PRESETS[draftPlaylistMood]?.label || "Matched"}`;
    renderPlaylistDialogPreview();
    return;
  }
  draftPlaylistCovers = [];
  draftPlaylistStatusText = `Finding ${deriveCollageSearchQuery(draftMeta)} album covers…`;
  renderPlaylistDialogPreview();

  const runFetch = async () => {
    if (draftPlaylistPreviewAbort) draftPlaylistPreviewAbort.abort();
    draftPlaylistPreviewAbort = new AbortController();
    const { signal } = draftPlaylistPreviewAbort;
    const latestMeta = getDraftPlaylistMeta();
    const covers = await resolvePlaylistCollage({ ...latestMeta, coverImages: [] }, { signal }).catch((err) => {
      if (err?.name === "AbortError") return null;
      return [];
    });
    if (!covers) return;
    draftPlaylistCovers = covers;
    draftPlaylistStatusText = covers.length
      ? `2×2 collage · ${PLAYLIST_MOOD_PRESETS[draftPlaylistMood]?.label || "Matched"}`
      : "Using artwork fallback until songs are added";
    renderPlaylistDialogPreview();
  };

  if (immediate) {
    void runFetch();
  } else {
    draftPlaylistPreviewTimer = setTimeout(() => { void runFetch(); }, 220);
  }
}

document.querySelector("#playlist-name")?.addEventListener("input", () => refreshDraftPlaylistCollage());
playlistDialogCloseBtn?.addEventListener("click", () => dialog.close());
playlistMoodPicker?.addEventListener("click", (event) => {
  const chip = event.target.closest("[data-playlist-mood]");
  if (!chip) return;
  draftPlaylistMood = chip.dataset.playlistMood || "auto";
  playlistMoodPicker.querySelectorAll("[data-playlist-mood]").forEach((btn) => {
    const selected = btn === chip;
    btn.classList.toggle("is-selected", selected);
    btn.setAttribute("aria-pressed", String(selected));
  });
  refreshDraftPlaylistCollage({ immediate: true });
});

document.querySelectorAll(".add-playlist").forEach((button) => {
  button.addEventListener("click", () => {
    form.reset();
    draftPlaylistMood = "auto";
    draftPlaylistCovers = [];
    playlistMoodPicker?.querySelectorAll("[data-playlist-mood]").forEach((btn) => {
      const selected = btn.dataset.playlistMood === "auto";
      btn.classList.toggle("is-selected", selected);
      btn.setAttribute("aria-pressed", String(selected));
    });
    refreshDraftPlaylistCollage({ immediate: true });
    dialog.showModal();
    document.querySelector("#playlist-name").focus();
  });
});

form.addEventListener("submit", (event) => {
  event.preventDefault();
  const input = document.querySelector("#playlist-name");
  const name = input.value.trim();
  if (!name) return;
  if (playlists.some((playlist) => playlist.name.toLowerCase() === name.toLowerCase())) {
    input.setCustomValidity("You already have a playlist with that name.");
    input.reportValidity();
    input.addEventListener("input", () => input.setCustomValidity(""), { once: true });
    return;
  }
  const color = userPlaylistColors[playlists.length % userPlaylistColors.length];
  const resolvedQuery = deriveCollageSearchQuery({ name, mood: draftPlaylistMood });
  const initialCovers = draftPlaylistCovers.length
    ? draftPlaylistCovers.slice(0, 4)
    : getCachedCollageUrls({ id: name, name, mood: draftPlaylistMood, query: resolvedQuery });
  const createdPlaylist = {
    name,
    count: "0 songs",
    color,
    thumbStyle: "auto",
    mood: draftPlaylistMood,
    query: resolvedQuery,
    coverImages: initialCovers,
    art: draftPlaylistMood !== "auto"
      ? (PLAYLIST_MOOD_PRESETS[draftPlaylistMood]?.badge || "MADE BY YOU")
      : (name.slice(0, 14).toUpperCase() || "MADE BY YOU"),
    userCreated: true
  };
  playlists.unshift(createdPlaylist);
  renderPlaylists();
  dialog.close();
  if (!initialCovers.length) {
    void resolvePlaylistCollage(createdPlaylist);
  }
  showToast(saveUserPlaylists()
    ? `“${name}” created with its mood-matched album collage.`
    : `“${name}” was created, but couldn't be saved on this device.`);
});

document.querySelectorAll(".main-play").forEach((button) => button.addEventListener("click", () => {
  setPlaying(!(playing || isAudioActuallyPlaying()));
}));
document.querySelectorAll("#previous-button, [data-player-action=\"previous\"]").forEach((button) => button.addEventListener("click", () => playAdjacentTrack(-1)));
document.querySelectorAll("#next-button, [data-player-action=\"next\"]").forEach((button) => button.addEventListener("click", () => playAdjacentTrack(1)));
const openExpandedPlayer = ({ focusQueue = false } = {}) => {
  renderExpandedQueue();
  syncExpandedPlayerActions();
  if (expandedQueuePanel) {
    expandedQueuePanel.hidden = !focusQueue;
    if (expandedQueueToggle) expandedQueueToggle.setAttribute("aria-expanded", String(focusQueue));
  }
  expandedPlayer.hidden = false;
  [appShellEl, playerBar, mobileNavEl].forEach((el) => {
    if (el) el.inert = true;
  });
  expandPlayerButton.setAttribute("aria-expanded", "true");
  requestAnimationFrame(syncYoutubePlayerShellPosition);
  if (focusQueue && expandedQueuePanel) {
    (expandedQueueClearButton || document.querySelector("#collapse-player")).focus();
  } else {
    document.querySelector("#collapse-player").focus();
  }
};
const closeExpandedPlayer = () => {
  if (expandedPlayer.hidden) return;
  expandedPlayer.hidden = true;
  [appShellEl, playerBar, mobileNavEl].forEach((el) => {
    if (el) el.inert = false;
  });
  expandPlayerButton.setAttribute("aria-expanded", "false");
  syncYoutubePlayerShellPosition();
  expandPlayerButton.focus();
};
playerBar?.addEventListener("click", (event) => {
  if (event.target.closest("button:not(.player-expand-trigger):not(.fullscreen-button), input, a, select, label")) {
    return;
  }
  openExpandedPlayer();
});
(() => {
  let barTouchStartX = 0;
  let barTouchStartY = 0;
  playerBar?.addEventListener("touchstart", (event) => {
    const t = event.touches?.[0];
    if (!t) return;
    barTouchStartX = t.clientX;
    barTouchStartY = t.clientY;
  }, { passive: true });
  playerBar?.addEventListener("touchend", (event) => {
    const t = event.changedTouches?.[0];
    if (!t) return;
    const dx = t.clientX - barTouchStartX;
    const dy = t.clientY - barTouchStartY;
    if (dy < -36 && Math.abs(dy) > Math.abs(dx)) {
      openExpandedPlayer();
    }
  }, { passive: true });

  let expTouchStartX = 0;
  let expTouchStartY = 0;
  let expAllowSwipe = false;
  expandedPlayer?.addEventListener("touchstart", (event) => {
    const t = event.touches?.[0];
    if (!t) return;
    if (event.target.closest("input, button")) {
      expAllowSwipe = false;
      return;
    }
    const queueScroller = event.target.closest(".expanded-queue-list");
    if (queueScroller && queueScroller.scrollTop > 4) {
      expAllowSwipe = false;
      return;
    }
    expAllowSwipe = true;
    expTouchStartX = t.clientX;
    expTouchStartY = t.clientY;
  }, { passive: true });
  expandedPlayer?.addEventListener("touchend", (event) => {
    if (!expAllowSwipe) return;
    expAllowSwipe = false;
    const t = event.changedTouches?.[0];
    if (!t) return;
    const dx = t.clientX - expTouchStartX;
    const dy = t.clientY - expTouchStartY;
    if (dy > 64 && Math.abs(dy) > Math.abs(dx)) {
      closeExpandedPlayer();
    }
  }, { passive: true });
})();
window.addEventListener("beforeunload", () => saveWebPlaybackSnapshot());
window.addEventListener("resize", syncYoutubePlayerShellPosition);
expandedPlayer.addEventListener("scroll", syncYoutubePlayerShellPosition);
if (typeof ResizeObserver === "function") {
  const miniCoverEl = playerBar?.querySelector(".mini-cover");
  if (miniCoverEl) {
    new ResizeObserver(() => syncYoutubePlayerShellPosition()).observe(miniCoverEl);
  }
}
expandedQueueToggle?.addEventListener("click", () => {
  if (!expandedQueuePanel) return;
  const willShow = expandedQueuePanel.hidden;
  expandedQueuePanel.hidden = !willShow;
  expandedQueueToggle.setAttribute("aria-expanded", String(willShow));
});
expandedQueueClose?.addEventListener("click", () => {
  if (!expandedQueuePanel) return;
  expandedQueuePanel.hidden = true;
  if (expandedQueueToggle) expandedQueueToggle.setAttribute("aria-expanded", "false");
});
youtubeDockClickSurface?.addEventListener("click", () => openExpandedPlayer());
youtubeDockClickSurface?.addEventListener("keydown", (event) => {
  if (event.key === "Enter" || event.key === " ") {
    event.preventDefault();
    openExpandedPlayer();
  }
});
youtubeShellExpand?.addEventListener("click", () => openExpandedPlayer());
youtubeShellClose?.addEventListener("click", () => {
  stopYoutubeVideo();
  if (currentSource === "youtube") {
    currentSource = "demo";
    setTrack(0);
  }
});

expandedDownloadButton?.addEventListener("click", () => {
  const active = getCurrentActiveTrack();
  if (active) void saveTrackOffline(active);
});
expandedRightsButton?.addEventListener("click", () => {
  const active = getCurrentActiveTrack();
  if (active) showTrackRights(active);
});
expandedQueueClearButton?.addEventListener("click", () => {
  cancelPendingSearchMix();
  if (!spotubeQueue.length) return;
  if (currentSource === "spotube" && spotubeQueue[currentSpotubeIndex]) {
    spotubeQueue = [{ ...spotubeQueue[currentSpotubeIndex] }];
    currentSpotubeIndex = 0;
    showToast("Cleared upcoming tracks from queue.");
  } else {
    spotubeQueue = [];
    currentSpotubeIndex = -1;
    showToast("Cleared queue.");
  }
  renderExpandedQueue();
});
expandedQueueList?.addEventListener("click", (event) => {
  const dlBtn = event.target.closest("[data-queue-download]");
  if (dlBtn) {
    const track = spotubeQueue[Number(dlBtn.dataset.queueDownload)];
    if (track) void saveTrackOffline(track);
    return;
  }
  const removeBtn = event.target.closest("[data-queue-remove]");
  if (removeBtn) {
    removeQueueItem(Number(removeBtn.dataset.queueRemove));
    return;
  }
  const row = event.target.closest("[data-queue-index]");
  if (!row) return;
  const idx = Number(row.dataset.queueIndex);
  const isQueuePlaying = spotubeQueue.length > 0 && (currentSource === "spotube" || currentSource === "youtube");
  if (isQueuePlaying && idx === currentSpotubeIndex) {
    setPlaying(!playing);
  } else {
    playQueueItem(spotubeQueue, idx, activeSpotubeContext || { type: "queue", usesQueue: true });
  }
});
expandedQueueList?.addEventListener("dragstart", (event) => {
  const row = event.target.closest(".queue-item-row[data-queue-index]");
  if (!row) return;
  draggedQueueIndex = Number(row.dataset.queueIndex);
  row.classList.add("is-dragging");
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = "move";
    event.dataTransfer.setData("text/plain", String(draggedQueueIndex));
  }
});
expandedQueueList?.addEventListener("dragover", (event) => {
  const row = event.target.closest(".queue-item-row[data-queue-index]");
  if (!row || draggedQueueIndex < 0) return;
  event.preventDefault();
  expandedQueueList.querySelectorAll(".queue-item-row.is-drop-target").forEach((el) => {
    if (el !== row) el.classList.remove("is-drop-target");
  });
  if (Number(row.dataset.queueIndex) !== draggedQueueIndex) {
    row.classList.add("is-drop-target");
  }
});
expandedQueueList?.addEventListener("dragleave", (event) => {
  const row = event.target.closest(".queue-item-row[data-queue-index]");
  if (row) row.classList.remove("is-drop-target");
});
expandedQueueList?.addEventListener("drop", (event) => {
  const row = event.target.closest(".queue-item-row[data-queue-index]");
  if (!row || draggedQueueIndex < 0) return;
  event.preventDefault();
  const targetIndex = Number(row.dataset.queueIndex);
  const fromIndex = draggedQueueIndex;
  draggedQueueIndex = -1;
  expandedQueueList.querySelectorAll(".queue-item-row").forEach((el) => el.classList.remove("is-dragging", "is-drop-target"));
  moveQueueItemTo(fromIndex, targetIndex);
});
expandedQueueList?.addEventListener("dragend", () => {
  draggedQueueIndex = -1;
  expandedQueueList.querySelectorAll(".queue-item-row").forEach((el) => el.classList.remove("is-dragging", "is-drop-target"));
});
offlineTrackList?.addEventListener("click", (event) => {
  const queueBtn = event.target.closest("[data-offline-queue]");
  if (queueBtn) {
    const track = offlineTracks[Number(queueBtn.dataset.offlineQueue)];
    if (track) void addTrackToQueue(track);
    return;
  }
  const exportBtn = event.target.closest("[data-offline-export]");
  if (exportBtn) {
    const track = offlineTracks[Number(exportBtn.dataset.offlineExport)];
    if (track) exportOfflineTrack(track);
    return;
  }
  const removeBtn = event.target.closest("[data-offline-remove]");
  if (removeBtn) {
    const track = offlineTracks[Number(removeBtn.dataset.offlineRemove)];
    if (track) void deleteOfflineTrack(track.offlineId);
    return;
  }
  const row = event.target.closest("[data-offline-index]");
  if (!row) return;
  const idx = Number(row.dataset.offlineIndex);
  const track = offlineTracks[idx];
  if (!track) return;
  if (currentSource === "spotube" && isSameSpotubeTrack(spotubeQueue[currentSpotubeIndex], track)) {
    setPlaying(!playing);
  } else {
    playSpotubeTrack(offlineTracks, idx, { type: "offline" });
  }
});
document.querySelector("#collapse-player").addEventListener("click", closeExpandedPlayer);
document.querySelector(".feature-play").addEventListener("click", () => {
  const featuredPlaylist = (locationConfig.location === "global" && locationConfig.eraStyle === "all"
    ? playlists.find((playlist) => playlist.name === "Slow mornings")
    : null) || playlists[0];
  void openAndStreamHomePlaylist(featuredPlaylist, { autoPlay: true });
});
document.querySelectorAll(".player-progress").forEach((range) => range.addEventListener("input", (event) => {
 const value = Number(event.currentTarget.value);
 if (currentSource === "youtube" && youtubePlayerReady && youtubePlayer) {
   const duration = youtubePlayer.getDuration();
   if (!Number.isFinite(duration) || duration <= 0) return;
   youtubePlayer.seekTo(value / 100 * duration, true);
 } else if ((currentSource === "local" || currentSource === "spotube") && Number.isFinite(localAudio.duration) && localAudio.duration > 0) {
   localAudio.currentTime = value / 100 * localAudio.duration;
 } else return;
 document.querySelectorAll(".player-progress").forEach((otherRange) => { otherRange.value = String(value); });
}));
let currentVolume = 65;
let lastAudibleVolume = 65;
try {
  const savedVolume = Number(localStorage.getItem("lowkey-volume"));
  if (Number.isFinite(savedVolume) && savedVolume >= 0 && savedVolume <= 100) {
    currentVolume = Math.round(savedVolume);
    if (currentVolume > 0) lastAudibleVolume = currentVolume;
  }
} catch {}

function speakerIconSvg(volume) {
  if (volume === 0) {
    return '<svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M2.5 6.2H5L8.2 3.5V12.5L5 9.8H2.5V6.2Z" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round"/><path d="M10.8 5.8L13.8 10.2M13.8 5.8L10.8 10.2" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg>';
  }
  if (volume < 50) {
    return '<svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M2.5 6.2H5L8.2 3.5V12.5L5 9.8H2.5V6.2Z" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round"/><path d="M10.6 5.8C11.4 6.6 11.4 9.4 10.6 10.2" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg>';
  }
  return '<svg viewBox="0 0 16 16" fill="none" aria-hidden="true"><path d="M2.5 6.2H5L8.2 3.5V12.5L5 9.8H2.5V6.2Z" stroke="currentColor" stroke-width="1.4" stroke-linejoin="round"/><path d="M10.5 5.8C11.3 6.6 11.3 9.4 10.5 10.2M12.4 4.1C13.9 5.7 13.9 10.3 12.4 11.9" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg>';
}

const AUDIO_SETTINGS_KEY = "lowkey-audio-settings-v1";
function loadAudioSettings() {
  try {
    const raw = localStorage.getItem(AUDIO_SETTINGS_KEY);
    const parsed = raw ? JSON.parse(raw) : {};
    return {
      profileId: getAudioSoundProfile(parsed?.profileId).id,
      antiDistortion: parsed?.antiDistortion !== false,
      dataSaver: Boolean(parsed?.dataSaver)
    };
  } catch {
    return { profileId: "balanced", antiDistortion: true, dataSaver: false };
  }
}
const audioSettings = loadAudioSettings();
function saveAudioSettings() {
  try {
    localStorage.setItem(AUDIO_SETTINGS_KEY, JSON.stringify(audioSettings));
  } catch {}
}
function syncAudioSettingsUi() {
  const statusEl = document.querySelector("#audio-quality-state");
  const descEl = document.querySelector("#audio-profile-description");
  const profile = getAudioSoundProfile(audioSettings.profileId);
  if (statusEl) {
    statusEl.textContent = `${profile.label} · ${audioSettings.antiDistortion ? "Limiter ON" : "Limiter OFF"}${audioSettings.dataSaver ? " · Data Saver" : " · Full quality"}`;
  }
  if (descEl) descEl.textContent = profile.description;
  const selectEl = document.querySelector("#audio-profile-select");
  if (selectEl) selectEl.value = profile.id;
  const antiDistEl = document.querySelector("#audio-anti-distortion-toggle");
  if (antiDistEl) antiDistEl.checked = audioSettings.antiDistortion;
  const dataSaverEl = document.querySelector("#audio-data-saver-toggle");
  if (dataSaverEl) dataSaverEl.checked = audioSettings.dataSaver;
}
document.querySelector("#audio-profile-select")?.addEventListener("change", (event) => {
  audioSettings.profileId = getAudioSoundProfile(event.target.value).id;
  saveAudioSettings();
  syncAudioSettingsUi();
  showToast(`Sound profile: ${getAudioSoundProfile(audioSettings.profileId).label}`);
});
document.querySelector("#audio-anti-distortion-toggle")?.addEventListener("change", (event) => {
  audioSettings.antiDistortion = Boolean(event.target.checked);
  saveAudioSettings();
  syncAudioSettingsUi();
  applyPlayerVolume(currentVolume, { persist: false });
  showToast(audioSettings.antiDistortion ? "Anti-distortion limiter ON" : "Anti-distortion limiter OFF");
});
document.querySelector("#audio-data-saver-toggle")?.addEventListener("change", (event) => {
  audioSettings.dataSaver = Boolean(event.target.checked);
  saveAudioSettings();
  syncAudioSettingsUi();
  if (currentSource === "youtube") applyYoutubeVideoQuality();
  showToast(audioSettings.dataSaver ? "Audio Data Saver ON" : "Full audio quality ON");
});
syncAudioSettingsUi();

function applyPlayerVolume(nextValue, { persist = true } = {}) {
  const volume = Math.max(0, Math.min(100, Math.round(Number(nextValue) || 0)));
  currentVolume = volume;
  const muted = volume === 0;
  if (!muted) lastAudibleVolume = volume;
  const mappedGain = mapAudioVolumeToGain(volume, audioSettings.antiDistortion);

  localAudio.muted = muted;
  localAudio.volume = muted ? 0 : mappedGain;
  if (currentSource === "youtube" && youtubePlayerReady && youtubePlayer) {
    if (muted) {
      youtubePlayer.mute?.();
      youtubePlayer.setVolume?.(0);
    } else {
      youtubePlayer.unMute?.();
      youtubePlayer.setVolume?.(Math.round(mappedGain * 100));
    }
  }

  document.querySelectorAll(".player-volume").forEach((range) => {
    range.value = String(volume);
    range.style.setProperty("--volume-pct", `${volume}%`);
  });
  document.querySelectorAll(".volume-percent").forEach((el) => {
    el.textContent = `${volume}%`;
  });
  document.querySelectorAll(".volume-mute-button").forEach((btn) => {
    btn.classList.toggle("is-muted", muted);
    btn.dataset.level = muted ? "mute" : volume < 50 ? "low" : "high";
    btn.setAttribute("aria-pressed", String(muted));
    btn.setAttribute("aria-label", muted ? "Unmute volume" : "Mute volume");
    btn.title = muted
      ? `Muted (click to restore ${lastAudibleVolume}%)`
      : `Volume ${volume}% (click to mute)`;
    const glyph = btn.querySelector(".volume-icon-glyph");
    if (glyph) glyph.innerHTML = speakerIconSvg(volume);
  });

  if (persist) {
    try {
      localStorage.setItem("lowkey-volume", String(volume));
    } catch {}
  }
}

document.querySelectorAll(".player-volume").forEach((range) => {
  range.addEventListener("input", (event) => {
    applyPlayerVolume(event.currentTarget.value);
  });
  range.addEventListener("wheel", (event) => {
    event.preventDefault();
    const delta = event.deltaY < 0 ? 5 : -5;
    applyPlayerVolume(currentVolume + delta);
  }, { passive: false });
});

document.querySelectorAll(".volume-mute-button").forEach((btn) => {
  btn.addEventListener("click", (event) => {
    event.stopPropagation();
    if (currentVolume === 0) {
      applyPlayerVolume(lastAudibleVolume > 0 ? lastAudibleVolume : 65);
    } else {
      applyPlayerVolume(0);
    }
  });
});

applyPlayerVolume(currentVolume, { persist: false });

if (navigator.mediaSession) {
  const mediaActions = {
    play: () => setPlaying(true),
    pause: () => setPlaying(false),
    previoustrack: () => playAdjacentTrack(-1),
    nexttrack: () => playAdjacentTrack(1),
    seekbackward: (event) => {
      const offset = Number.isFinite(event.seekOffset) ? event.seekOffset : 10;
      seekCurrentTrack(-offset);
    },
    seekforward: (event) => {
      const offset = Number.isFinite(event.seekOffset) ? event.seekOffset : 10;
      seekCurrentTrack(offset);
    },
    seekto: (event) => {
      if (Number.isFinite(event.seekTime)) seekCurrentTrack(event.seekTime, true);
    }
  };
  for (const [action, handler] of Object.entries(mediaActions)) {
    try {
      navigator.mediaSession.setActionHandler(action, handler);
    } catch (error) {
      console.warn(`Lowkey could not register media session action "${action}":`, error);
    }
  }
}

function seekCurrentTrack(value, absolute = false) {
  if (currentSource === "youtube" && youtubePlayerReady && youtubePlayer) {
    const duration = youtubePlayer.getDuration();
    if (!Number.isFinite(duration) || duration <= 0) return;
    const position = absolute ? value : youtubePlayer.getCurrentTime() + value;
    youtubePlayer.seekTo(Math.min(duration, Math.max(0, position)), true);
  } else if ((currentSource === "local" || currentSource === "spotube") && Number.isFinite(localAudio.duration) && localAudio.duration > 0) {
    localAudio.currentTime = Math.min(
      localAudio.duration,
      Math.max(0, absolute ? value : localAudio.currentTime + value)
    );
  }
}

document.addEventListener("visibilitychange", () => {
  if (document.hidden) {
    saveWebPlaybackSnapshot();
    stopPlaybackProgressUpdates();
    return;
  }
  updateHomeGreeting();
  updatePlayerProgress();
  schedulePlaybackProgressUpdate();
});

trackList?.addEventListener("click", (event) => {
  const queueBtn = event.target.closest("[data-discover-queue]");
  if (queueBtn) {
    const track = tracks[Number(queueBtn.dataset.discoverQueue)];
    if (track) void addTrackToQueue(track);
    return;
  }
  const downloadBtn = event.target.closest("[data-discover-download]");
  if (downloadBtn) {
    const track = tracks[Number(downloadBtn.dataset.discoverDownload)];
    if (track) void saveTrackOffline(track);
    return;
  }
  const details = event.target.closest(".track-details");
  if (details) {
    showTrackRights(tracks[Number(details.closest(".track-row").dataset.index)]);
    return;
  }
  const like = event.target.closest(".track-like");
  if (like) {
    like.classList.toggle("liked");
    like.textContent = like.classList.contains("liked") ? "♥" : "♡";
    return;
  }
  const row = event.target.closest(".track-row");
  if (row) {
    const index = Number(row.dataset.index);
    if (currentSource === "spotube" && activeSpotubeContext?.type === "discover" && isSameSpotubeTrack(spotubeQueue[currentSpotubeIndex], tracks[index])) {
      setPlaying(!playing);
      return;
    }
    void streamDiscoverTrack(index);
  }
});

function syncPlaylistDeleteReadyClasses() {
  document.querySelectorAll(".playlist-card[data-playlist]").forEach((card) => {
    card.classList.toggle("is-delete-ready", Boolean(activeDeletePlaylistName && card.dataset.playlist === activeDeletePlaylistName));
  });
  document.querySelectorAll(".playlist-link-item[data-playlist-sidebar]").forEach((row) => {
    row.classList.toggle("is-delete-ready", Boolean(activeDeletePlaylistName && row.dataset.playlistSidebar === activeDeletePlaylistName));
  });
}

function clearPlaylistDeleteReady() {
  if (!activeDeletePlaylistName) return;
  activeDeletePlaylistName = "";
  syncPlaylistDeleteReadyClasses();
}

function revealPlaylistDeleteOption(name) {
  if (!name) return;
  activeDeletePlaylistName = name;
  syncPlaylistDeleteReadyClasses();
  showToast(`Click × to delete “${name}”.`, { duration: 2600 });
}

function deletePlaylistByName(name) {
  const idx = playlists.findIndex((item) => item.name === name)
    >= 0 ? playlists.findIndex((item) => item.name === name)
    : playlists.findIndex((item) => item.name.toLowerCase() === String(name || "").toLowerCase());
  if (idx < 0) return;
  const [removed] = playlists.splice(idx, 1);
  if (activeDeletePlaylistName === removed.name) {
    activeDeletePlaylistName = "";
  }
  if (removed.userCreated) {
    saveUserPlaylists();
  } else {
    hiddenPlaylistNames.add(removed.name.toLowerCase());
    saveHiddenPlaylistNames();
  }
  if (activeHomePlaylistKey === (removed.id || removed.name)) {
    activeHomePlaylistKey = null;
    if (homePlaylistPanel) homePlaylistPanel.hidden = true;
  }
  renderPlaylists(searchInput?.value || "");
  updateActiveHomePlaylistCards();
  showToast(`“${removed.name}” deleted.`, {
    actionLabel: "Undo",
    onAction: () => {
      if (removed.userCreated) {
        if (!playlists.some((pl) => pl.name.toLowerCase() === removed.name.toLowerCase())) {
          playlists.splice(Math.min(idx, playlists.length), 0, removed);
          saveUserPlaylists();
        }
      } else {
        hiddenPlaylistNames.delete(removed.name.toLowerCase());
        saveHiddenPlaylistNames();
        applyLocationPreferencesToUi();
      }
      renderPlaylists(searchInput?.value || "");
      updateActiveHomePlaylistCards();
      showToast(`Restored “${removed.name}”.`);
    }
  });
}

function attachPlaylistHoldListeners(container, itemSelector, nameAttr) {
  if (!container) return;
  let holdState = null;

  const cancelHold = () => {
    if (!holdState) return;
    clearTimeout(holdState.hintTimer);
    clearTimeout(holdState.timerId);
    holdState.el.classList.remove("is-holding");
    holdState = null;
  };

  container.addEventListener("pointerdown", (event) => {
    if (event.pointerType === "mouse" && event.button !== 0) return;
    if (event.target.closest("[data-delete-playlist]")) return;
    const el = event.target.closest(itemSelector);
    if (!el) return;
    const name = el.dataset[nameAttr];
    if (!name) return;
    cancelHold();
    const state = {
      el,
      name,
      startX: event.clientX,
      startY: event.clientY,
      fired: false,
      hintTimer: setTimeout(() => {
        el.classList.add("is-holding");
      }, 90),
      timerId: setTimeout(() => {
        state.fired = true;
        el.classList.remove("is-holding");
        suppressNextPlaylistClickFor = name;
        revealPlaylistDeleteOption(name);
      }, 480)
    };
    holdState = state;
  });

  container.addEventListener("pointermove", (event) => {
    if (!holdState) return;
    const dx = Math.abs(event.clientX - holdState.startX);
    const dy = Math.abs(event.clientY - holdState.startY);
    if (dx > 10 || dy > 10) cancelHold();
  });

  container.addEventListener("pointerup", () => {
    if (holdState?.fired) {
      const heldName = holdState.name;
      holdState.el.classList.remove("is-holding");
      holdState = null;
      setTimeout(() => {
        if (suppressNextPlaylistClickFor === heldName) suppressNextPlaylistClickFor = "";
      }, 350);
      return;
    }
    cancelHold();
  });
  container.addEventListener("pointercancel", cancelHold);

  container.addEventListener("contextmenu", (event) => {
    const el = event.target.closest(itemSelector);
    if (!el) return;
    const name = el.dataset[nameAttr];
    if (!name) return;
    event.preventDefault();
    cancelHold();
    revealPlaylistDeleteOption(name);
  });
}

playlistGrids.forEach((playlistGrid) => {
  attachPlaylistHoldListeners(playlistGrid, ".playlist-card", "playlist");

  playlistGrid.addEventListener("click", (event) => {
    const deleteBtn = event.target.closest("[data-delete-playlist]");
    if (deleteBtn) {
      event.stopPropagation();
      deletePlaylistByName(deleteBtn.dataset.deletePlaylist);
      return;
    }
    const card = event.target.closest(".playlist-card");
    if (!card) return;
    const name = card.dataset.playlist;
    if (suppressNextPlaylistClickFor === name) {
      suppressNextPlaylistClickFor = "";
      return;
    }
    if (activeDeletePlaylistName === name) {
      clearPlaylistDeleteReady();
      return;
    }
    clearPlaylistDeleteReady();
    const playlist = playlists.find((item) => item.name === name);
    if (playlist) {
      void openAndStreamHomePlaylist(playlist, { autoPlay: true, navigateHome: true });
    }
  });

  playlistGrid.addEventListener("keydown", (event) => {
    if (event.key !== "Enter" && event.key !== " ") return;
    const card = event.target.closest(".playlist-card");
    if (!card || event.target !== card) return;
    event.preventDefault();
    card.click();
  });
});

attachPlaylistHoldListeners(sidebarPlaylists, ".playlist-link-item", "playlistSidebar");
sidebarPlaylists?.addEventListener("click", (event) => {
  const deleteBtn = event.target.closest("[data-delete-playlist]");
  if (deleteBtn) {
    event.preventDefault();
    event.stopPropagation();
    deletePlaylistByName(deleteBtn.dataset.deletePlaylist);
    return;
  }
  const link = event.target.closest(".playlist-link");
  if (!link) return;
  const name = link.dataset.playlist;
  if (suppressNextPlaylistClickFor === name) {
    event.preventDefault();
    suppressNextPlaylistClickFor = "";
  }
});

document.addEventListener("pointerdown", (event) => {
  if (!activeDeletePlaylistName) return;
  if (event.target.closest("[data-delete-playlist]") || event.target.closest(".playlist-card.is-delete-ready") || event.target.closest(".playlist-link-item.is-delete-ready")) {
    return;
  }
  clearPlaylistDeleteReady();
});

document.addEventListener("keydown", (event) => {
  if (event.key === "Escape" && activeDeletePlaylistName) {
    clearPlaylistDeleteReady();
  }
});

document.querySelector(".heart-button").addEventListener("click", (event) => {
  const button = event.currentTarget;
  const saved = button.textContent === "♥";
  button.textContent = saved ? "♡" : "♥";
  button.style.color = saved ? "" : "var(--lime)";
  showToast(saved ? "Removed from your library." : "Saved to your library.");
});
document.querySelectorAll(".mini-heart").forEach((button) => button.addEventListener("click", () => {
  const saved = button.getAttribute("aria-pressed") !== "true";
  document.querySelectorAll(".mini-heart").forEach((heart) => {
    heart.textContent = saved ? "♥" : "♡";
    heart.style.color = saved ? "var(--lime)" : "";
    heart.setAttribute("aria-pressed", String(saved));
  });
  document.querySelector(".heart-button").textContent = saved ? "♥" : "♡";
}));
function syncPlaybackModeButtons() {
  document.querySelectorAll(".shuffle-button").forEach((shuffleButton) => {
    shuffleButton.classList.toggle("enabled", shuffleEnabled);
    shuffleButton.setAttribute("aria-pressed", String(shuffleEnabled));
    shuffleButton.title = shuffleEnabled ? "Shuffle ON (click to turn off)" : "Shuffle OFF (click to turn on)";
    const labelEl = shuffleButton.querySelector(".mode-pill-label");
    if (labelEl) {
      labelEl.textContent = shuffleEnabled ? "Shuffle · On" : "Shuffle · Off";
    }
  });
  const REPEAT_SVG_ALL = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="17 1 21 5 17 9" /><path d="M3 11V9a4 4 0 0 1 4-4h14" /><polyline points="7 23 3 19 7 15" /><path d="M21 13v2a4 4 0 0 1-4 4H3" /></svg>';
  const REPEAT_SVG_ONE = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="17 1 21 5 17 9" /><path d="M3 11V9a4 4 0 0 1 4-4h14" /><polyline points="7 23 3 19 7 15" /><path d="M21 13v2a4 4 0 0 1-4 4H3" /><path d="M10.8 10.2l1.4-1.2v6" /><line x1="10.4" y1="15" x2="14" y2="15" /></svg>';
  const isRepeatActive = repeatMode !== "off";
  const isRepeatOne = repeatMode === "one";
  const repeatTitle = repeatMode === "all"
    ? "Repeat Playlist — repeats whole playlist (click for Repeat One)"
    : repeatMode === "one"
      ? "Repeat One — repeats same song (click to turn off)"
      : "Repeat Off — stops after current song (click for Repeat Playlist)";
  const repeatAria = repeatMode === "all"
    ? "Repeat Whole Playlist"
    : repeatMode === "one"
      ? "Repeat Same Song"
      : "Repeat Off — stops after song";
  document.querySelectorAll(".repeat-button").forEach((repeatButton) => {
    repeatButton.classList.toggle("enabled", isRepeatActive);
    repeatButton.classList.toggle("is-repeat-one", isRepeatOne);
    repeatButton.setAttribute("aria-pressed", String(isRepeatActive));
    repeatButton.setAttribute("aria-label", repeatAria);
    repeatButton.title = repeatTitle;
    const glyphEl = repeatButton.querySelector(".repeat-glyph");
    if (glyphEl) {
      glyphEl.innerHTML = isRepeatOne ? REPEAT_SVG_ONE : REPEAT_SVG_ALL;
    }
    const labelEl = repeatButton.querySelector(".mode-pill-label");
    if (labelEl) {
      labelEl.textContent = repeatMode === "all" ? "Repeat · All" : isRepeatOne ? "Repeat · 1" : "Repeat · Off";
    }
  });
}

syncPlaybackModeButtons();

document.querySelectorAll(".shuffle-button").forEach((button) => button.addEventListener("click", () => {
  shuffleEnabled = !shuffleEnabled;
  syncPlaybackModeButtons();
  showToast(shuffleEnabled ? "Shuffle enabled for queue & playlists." : "Shuffle turned off.");
}));
document.querySelectorAll(".repeat-button").forEach((button) => button.addEventListener("click", () => {
  repeatMode = nextRepeatMode(repeatMode);
  syncPlaybackModeButtons();
  const msg = repeatMode === "all"
    ? "Repeat Playlist — whole playlist will repeat."
    : repeatMode === "one"
      ? "Repeat One — current song will repeat."
      : "Repeat off — stops after current song finishes.";
  showToast(msg);
}));
document.querySelectorAll(".text-button").forEach((button) => button.addEventListener("click", () => showToast("Premium is coming soon.")));
document.querySelector(".queue-button").addEventListener("click", () => {
  openExpandedPlayer({ focusQueue: true });
});
function getStoredProfileName() {
  try {
    return (localStorage.getItem(PROFILE_NAME_KEY) || "").trim();
  } catch {
    return "";
  }
}

let activeProfileName = getStoredProfileName();

function getEffectiveProfileName() {
  return activeProfileName || getStoredProfileName() || DEFAULT_PROFILE_NAME;
}

function getGreetingSlot(now = new Date()) {
  return resolveGreetingSlotForHour(now.getHours());
}

function updateHomeGreeting(now = new Date()) {
  const name = getEffectiveProfileName();
  const slot = getGreetingSlot(now);
  if (homeGreetingEl) {
    homeGreetingEl.classList.toggle("is-night-vibes", slot.mode === "night");
    homeGreetingEl.dataset.greetingMode = slot.mode;
  }
  if (homeGreetingEyebrow) {
    homeGreetingEyebrow.innerHTML = `<span class="live-dot"></span> ${escapeHtml(slot.eyebrow)}`;
  }
  if (homeGreetingHeading) {
    homeGreetingHeading.innerHTML = `${escapeHtml(slot.period)}, ${escapeHtml(name)}<span class="sun">${slot.icon}</span>`;
  }
  if (homeGreetingSubtitle) {
    homeGreetingSubtitle.textContent = slot.subtitle;
  }
  if (homeDateLabel) {
    homeDateLabel.textContent = now.toLocaleDateString("en-US", {
      weekday: "long",
      month: "long",
      day: "numeric"
    }).toUpperCase();
  }
}

function syncProfileUi() {
  const saved = activeProfileName || getStoredProfileName();
  activeProfileName = saved;
  const displayName = saved || DEFAULT_PROFILE_NAME;
  const initial = displayName.charAt(0).toUpperCase() || "J";
  if (sidebarProfileBtn) {
    const avatarEl = sidebarProfileBtn.querySelector(".avatar");
    const nameEl = sidebarProfileBtn.querySelector(".profile-copy strong");
    const subEl = sidebarProfileBtn.querySelector(".profile-copy small");
    if (avatarEl) avatarEl.textContent = initial;
    if (nameEl) nameEl.textContent = displayName;
    if (subEl) subEl.textContent = saved ? "Personal profile" : "Tap to set name";
  }
  if (profileSettingsAvatar) profileSettingsAvatar.textContent = initial;
  if (profileConnectionState) profileConnectionState.textContent = `Signed in as ${displayName}`;
  if (profileNameInput && profileNameInput !== document.activeElement) {
    profileNameInput.value = saved;
  }
  updateHomeGreeting();
}

function saveProfileName(rawName, { announce = true, syncBackend = true } = {}) {
  const clean = String(rawName || "").replace(/\s+/g, " ").trim().slice(0, 32);
  if (!clean) return false;
  activeProfileName = clean;
  safeStorageSet(PROFILE_NAME_KEY, clean);
  safeStorageSet(PROFILE_PROMPTED_KEY, "1");
  syncProfileUi();
  if (profileNameInput) profileNameInput.value = clean;
  if (profileStatus) {
    profileStatus.textContent = `Saved as ${clean} — Home greeting updates automatically (Night vibes 10:00 PM – 4:00 AM).`;
  }
  if (syncBackend && hasLocalPythonBackend()) {
    fetch("./api/profile", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ username: clean })
    }).catch(() => {});
  }
  if (announce) showToast(`Profile updated — welcome, ${clean}!`);
  return true;
}

async function loadBackendProfile() {
  if (!hasLocalPythonBackend()) return;
  try {
    const response = await fetch("./api/profile", { cache: "no-store" });
    if (!response.ok) return;
    const data = await response.json();
    const backendName = String(data?.username || "").trim().slice(0, 32);
    if (!backendName) return;
    if (!activeProfileName) {
      activeProfileName = backendName;
      safeStorageSet(PROFILE_NAME_KEY, backendName);
      safeStorageSet(PROFILE_PROMPTED_KEY, "1");
      syncProfileUi();
    }
  } catch {
    // Keep local profile state when offline or backend is unavailable.
  }
}

function openProfilePromptDialog() {
  if (!profileDialog) return;
  if (profileDialogInput) {
    profileDialogInput.value = activeProfileName || getStoredProfileName();
  }
  if (!profileDialog.open) {
    profileDialog.showModal();
    profileDialogInput?.focus();
  }
}

profileSettingsForm?.addEventListener("submit", (event) => {
  event.preventDefault();
  if (profileNameInput && saveProfileName(profileNameInput.value)) {
    profileNameInput.blur();
  }
});

profileOpenPopupBtn?.addEventListener("click", openProfilePromptDialog);

profileDialogForm?.addEventListener("submit", (event) => {
  event.preventDefault();
  if (profileDialogInput && saveProfileName(profileDialogInput.value)) {
    profileDialog.close();
  }
});

const dismissProfileDialog = () => {
  safeStorageSet(PROFILE_PROMPTED_KEY, "1");
  if (profileDialog?.open) profileDialog.close();
};
profileDialogClose?.addEventListener("click", dismissProfileDialog);
profileDialogSkip?.addEventListener("click", dismissProfileDialog);
profileDialog?.addEventListener("cancel", () => {
  safeStorageSet(PROFILE_PROMPTED_KEY, "1");
});

sidebarProfileBtn?.addEventListener("click", openProfilePromptDialog);

syncProfileUi();
loadBackendProfile();
setInterval(() => updateHomeGreeting(), 15_000);
document.addEventListener("visibilitychange", () => {
  if (!document.hidden) updateHomeGreeting();
});
try {
  if (!getStoredProfileName() && !localStorage.getItem(PROFILE_PROMPTED_KEY)) {
    setTimeout(() => {
      if (!activeProfileName && !getStoredProfileName() && !localStorage.getItem(PROFILE_PROMPTED_KEY)) {
        openProfilePromptDialog();
      }
    }, 350);
  }
} catch {}

window.addEventListener("beforeinstallprompt", (event) => {
  event.preventDefault();
  installPrompt = event;
  installButton.hidden = false;
});

window.addEventListener("appinstalled", () => {
  installPrompt = null;
  installButton.hidden = true;
  showToast("Lowkey is installed on your device.");
  if (!getStoredProfileName()) openProfilePromptDialog();
});

const isStandalone = window.matchMedia("(display-mode: standalone)").matches || window.navigator.standalone === true;
const isAppleMobile = /iPhone|iPad|iPod/.test(window.navigator.userAgent)
  || (window.navigator.platform === "MacIntel" && window.navigator.maxTouchPoints > 1);
if (isAppleMobile && !isStandalone) installButton.hidden = false;

installButton.addEventListener("click", async () => {
  if (!installPrompt) {
    showToast("To install, tap Share, then Add to Home Screen.");
    return;
  }

  installPrompt.prompt();
  const choice = await installPrompt.userChoice;
  if (choice.outcome === "accepted") installButton.hidden = true;
  installPrompt = null;
});

const pageLinks = document.querySelectorAll("[data-page-link]");
function showPage(pageName) {
  const validPages = ["home", "search", "library", "local", "settings"];
  const page = validPages.includes(pageName) ? pageName : "home";
  if (headerSearchEl) {
    headerSearchEl.hidden = page === "local";
  }
  document.querySelectorAll(".page-view").forEach((view) => {
    view.hidden = view.dataset.page !== page;
  });
  pageLinks.forEach((link) => {
    const active = link.dataset.pageLink === page;
    link.classList.toggle("active", active);
    if (active) link.setAttribute("aria-current", "page");
    else link.removeAttribute("aria-current");
  });
  observePendingCollages();
  window.scrollTo({ top: 0, behavior: "smooth" });
}

function pageFromHash() {
  return window.location.hash.slice(1).replace(/^page-/, "") || "home";
}

pageLinks.forEach((link) => link.addEventListener("click", (event) => {
  const page = link.dataset.pageLink;
  if (page === pageFromHash()) {
    event.preventDefault();
    showPage(page);
  }
}));
window.addEventListener("hashchange", () => showPage(pageFromHash()));
showPage(pageFromHash());

if ("serviceWorker" in navigator && window.location.protocol !== "file:") {
  window.addEventListener("load", () => {
    const hadController = Boolean(navigator.serviceWorker.controller);
    let refreshing = false;
    navigator.serviceWorker.addEventListener("controllerchange", () => {
      if (!hadController || refreshing) return;
      refreshing = true;
      window.location.reload();
    });
    navigator.serviceWorker.register("./service-worker.js", { updateViaCache: "none" })
      .then((registration) => registration.update().catch(() => {}))
      .catch((error) => console.error("Lowkey service worker registration failed:", error));
  });
}

(() => {
  const connBadge = document.querySelector("#github-update-connection-state");
  const statusEl = document.querySelector("#github-update-status");
  const checkBtn = document.querySelector("#github-update-check-btn");
  const applyBtn = document.querySelector("#github-update-apply-btn");
  const apkLink = document.querySelector("#github-update-apk-link");
  const GITHUB_RELEASES_API = "https://api.github.com/repos/harshitpsrivastava/lowkey-stream/releases?per_page=5";
  const GITHUB_COMMIT_API = "https://api.github.com/repos/harshitpsrivastava/lowkey-stream/commits/main";
  const GITHUB_RAW_CONFIG = "https://raw.githubusercontent.com/harshitpsrivastava/lowkey-stream/main/src/config.js";

  const fetchTextTimeout = async (url, timeoutMs = 5000) => {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), timeoutMs);
    try {
      const res = await fetch(url, { cache: "no-store", signal: ctrl.signal });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      return await res.text();
    } finally {
      clearTimeout(timer);
    }
  };

  const UPDATE_CHECK_STALE_MS = 15 * 60 * 1000;
  const UPDATE_POLL_INTERVAL_MS = 30 * 60 * 1000;
  const DISMISSED_REMINDER_KEY = "lowkey.web.remindedUpdateVersion";
  let lastCheckedAt = 0;
  let updateCheckInFlight = false;
  let remindedVersion = "";
  try {
    remindedVersion = window.localStorage.getItem(DISMISSED_REMINDER_KEY) || "";
  } catch {}

  const checkGitHubUpdates = async ({ userInitiated = false } = {}) => {
    if (!statusEl || !checkBtn) return;
    if (updateCheckInFlight && !userInitiated) return;
    updateCheckInFlight = true;
    lastCheckedAt = Date.now();
    checkBtn.disabled = true;
    statusEl.dataset.error = "false";
    if (connBadge) connBadge.textContent = "Checking GitHub…";
    if (userInitiated) statusEl.textContent = "Fetching latest version info from GitHub…";

    try {
      const [configRes, releasesRes, commitRes] = await Promise.allSettled([
        fetchTextTimeout(`${GITHUB_RAW_CONFIG}?_t=${Date.now()}`),
        fetchJsonWithTimeout(GITHUB_RELEASES_API, { timeoutMs: 5000 }),
        fetchJsonWithTimeout(GITHUB_COMMIT_API, { timeoutMs: 5000 })
      ]);

      const remoteWebVersion = configRes.status === "fulfilled" ? parseRemoteWebVersion(configRes.value) : null;
      const latestRelease = releasesRes.status === "fulfilled" ? parseGitHubLatestApkRelease(releasesRes.value) : null;
      const latestCommitSha = commitRes.status === "fulfilled" ? String(commitRes.value?.sha || "").slice(0, 7) : "";
      const latestCommitMsg = commitRes.status === "fulfilled"
        ? String(commitRes.value?.commit?.message || "").split("\n")[0].trim()
        : "";

      if (!remoteWebVersion && !latestRelease && !latestCommitSha) {
        throw new Error("Could not reach GitHub right now.");
      }

      const webHasUpdate = Boolean(remoteWebVersion && compareVersionNumbers(remoteWebVersion, APP_VERSION) > 0);
      if (connBadge) {
        connBadge.textContent = webHasUpdate
          ? `Update available · ${remoteWebVersion}`
          : `${APP_VERSION} · Up to date`;
      }
      if (applyBtn) {
        applyBtn.hidden = !webHasUpdate;
      }
      if (apkLink && latestRelease?.apkUrl) {
        apkLink.href = latestRelease.apkUrl;
        apkLink.textContent = `Download ${latestRelease.apkName || "APK"} (${latestRelease.tagName}) ↗`;
      }

      const parts = [`Installed web: ${APP_VERSION}`];
      if (remoteWebVersion) parts.push(`GitHub main: ${remoteWebVersion}`);
      if (latestRelease?.tagName) parts.push(`Android release: ${latestRelease.tagName}`);
      if (latestCommitSha) parts.push(`[${latestCommitSha}] ${latestCommitMsg}`);
      statusEl.textContent = parts.join(" · ");

      if (webHasUpdate && !userInitiated && remoteWebVersion !== remindedVersion) {
        remindedVersion = remoteWebVersion;
        try {
          window.localStorage.setItem(DISMISSED_REMINDER_KEY, remoteWebVersion);
        } catch {}
        showToast(`New Lowkey update (${remoteWebVersion}) found on GitHub. Open Settings to apply.`);
      }
    } catch (error) {
      if (connBadge) connBadge.textContent = `${APP_VERSION} · Offline`;
      statusEl.dataset.error = "true";
      statusEl.textContent = `GitHub check unavailable (${error?.message || "network error"}). Installed: ${APP_VERSION}.`;
    } finally {
      updateCheckInFlight = false;
      checkBtn.disabled = false;
    }
  };

  checkBtn?.addEventListener("click", () => {
    void checkGitHubUpdates({ userInitiated: true });
  });

  applyBtn?.addEventListener("click", async () => {
    if (statusEl) statusEl.textContent = "Clearing cached shell and fetching latest GitHub build…";
    try {
      if ("caches" in window) {
        const keys = await caches.keys();
        await Promise.all(keys.map((k) => caches.delete(k)));
      }
      if ("serviceWorker" in navigator) {
        const reg = await navigator.serviceWorker.getRegistration();
        await reg?.update().catch(() => {});
      }
    } catch {}
    const nextUrl = new URL(window.location.href);
    nextUrl.searchParams.set("updated", String(Date.now()));
    window.location.replace(nextUrl.toString());
  });

  if (connBadge) connBadge.textContent = `${APP_VERSION} · GitHub`;
  setTimeout(() => {
    void checkGitHubUpdates({ userInitiated: false });
  }, 1500);

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible" && Date.now() - lastCheckedAt >= UPDATE_CHECK_STALE_MS) {
      void checkGitHubUpdates({ userInitiated: false });
    }
  });
  window.setInterval(() => {
    if (document.visibilityState === "visible") {
      void checkGitHubUpdates({ userInitiated: false });
    }
  }, UPDATE_POLL_INTERVAL_MS);
})();
