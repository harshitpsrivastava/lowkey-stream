import { COLLAGE_KEYWORD_RULES, PLAYLIST_MOOD_PRESETS, regionalPresetCatalog } from "./config.js";

const apiHostCooldowns = new Map();

export function isHostCoolingDown(hostKey) {
  const until = apiHostCooldowns.get(hostKey) || 0;
  if (!until) return false;
  if (Date.now() >= until) {
    apiHostCooldowns.delete(hostKey);
    return false;
  }
  return true;
}

export function markHostCooldown(hostKey, durationMs = 45000) {
  apiHostCooldowns.set(hostKey, Date.now() + durationMs);
}

export function resetHostCooldowns() {
  apiHostCooldowns.clear();
}

export function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, (character) => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
  })[character]);
}

export function formatDuration(seconds) {
  if (!Number.isFinite(seconds) || seconds < 0) return "--:--";
  const minutes = Math.floor(seconds / 60);
  return `${minutes}:${String(Math.floor(seconds % 60)).padStart(2, "0")}`;
}

export function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes < 0) return "Audio file";
  if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function hashStringSeed(text) {
  let hash = 0;
  const str = String(text || "lowkey");
  for (let i = 0; i < str.length; i += 1) {
    hash = ((hash << 5) - hash + str.charCodeAt(i)) | 0;
  }
  return Math.abs(hash);
}

export function safeExternalUrl(value, allowLocalHttp = false) {
  if (!value) return null;
  try {
    const url = new URL(value);
    if (url.username || url.password) return null;
    if (url.protocol === "https:") return url.href;
    if (allowLocalHttp && url.protocol === "http:" && (url.hostname === "127.0.0.1" || url.hostname === "localhost")) {
      return url.href;
    }
    return null;
  } catch {
    return null;
  }
}

export function isTrackPreviewOnly(track) {
  if (!track || track.kind === "youtube" || track.isLive) return false;
  return /preview/i.test(String(track.streamKind || ""))
    || (track.providerId === "catalog" && (!Number.isFinite(track.durationSeconds) || track.durationSeconds <= 45));
}

export function interleaveSearchBuckets(orderedBuckets, maxItems = 48) {
  const combined = [];
  const seenKeys = new Set();
  const maxLen = orderedBuckets.reduce((m, list) => Math.max(m, list.length), 0);
  for (let round = 0; round < maxLen && combined.length < maxItems; round += 1) {
    for (const list of orderedBuckets) {
      if (round >= list.length) continue;
      const item = list[round];
      if (!item) continue;
      const dedupeKey = item.kind === "youtube"
        ? `yt:${item.videoId}`
        : `${item.providerId || "open"}:${String(item.id || item.title).toLowerCase()}`;
      if (seenKeys.has(dedupeKey)) continue;
      seenKeys.add(dedupeKey);
      combined.push(item);
      if (combined.length >= maxItems) break;
    }
  }
  return combined;
}

export function deriveCollageSearchQuery(playlist, locationCfg = null, presetsCatalog = regionalPresetCatalog) {
  const name = String(playlist?.name || "").trim();
  const moodKey = String(playlist?.mood || "auto").toLowerCase();
  const preset = PLAYLIST_MOOD_PRESETS[moodKey];
  const rawQuery = String(playlist?.query || "").trim();
  const subtitle = String(playlist?.subtitle || "").trim();
  const combinedText = `${name} ${rawQuery} ${subtitle}`.trim();
  const activeRegion = locationCfg && locationCfg.location !== "global" ? locationCfg.location : "";
  const regionalPreset = activeRegion && presetsCatalog
    ? presetsCatalog[activeRegion]
    : null;
  const regionTag = regionalPreset?.defaultStyles?.[0] || activeRegion || "";

  let base = rawQuery || name || preset?.query || "top music hits";
  if (preset && moodKey !== "auto") {
    base = name && name.toLowerCase() !== "your new playlist" && !preset.label.toLowerCase().includes(name.toLowerCase())
      ? `${name} ${preset.query}`
      : preset.query;
  } else if (!rawQuery) {
    for (const [pattern, expansion] of COLLAGE_KEYWORD_RULES) {
      if (pattern.test(combinedText)) {
        const lowerName = name.toLowerCase();
        base = expansion.includes(lowerName) || lowerName.length > 18
          ? expansion
          : `${name} ${expansion}`;
        break;
      }
    }
  }

  if (regionTag && !/bollywood|hindi|tamil|telugu|tollywood|punjabi|bhojpuri|k-pop|j-pop|afrobeats|latin|uk|india/i.test(base)) {
    base = `${base} ${regionTag}`.trim();
  }
  return base.replace(/\s+/g, " ").trim().slice(0, 90);
}

export function extractUniqueCollageUrls(tracksList, maxCount = 4) {
  if (!Array.isArray(tracksList) || !tracksList.length) return [];
  const primary = [];
  const secondary = [];
  const seenAlbums = new Set();
  const seenUrls = new Set();
  for (const track of tracksList) {
    const rawUrl = String(track?.artworkUrl || "").trim();
    if (!/^https?:\/\//i.test(rawUrl)) continue;
    const url = rawUrl.replace(/\/(100x100|60x60)bb\./i, "/300x300bb.");
    if (seenUrls.has(url)) continue;
    seenUrls.add(url);
    const albumKey = String(track?.album || track?.title || "")
      .toLowerCase()
      .replace(/\s*[\(\[].*?[\)\]]\s*/g, " ")
      .trim();
    if (albumKey && !seenAlbums.has(albumKey)) {
      seenAlbums.add(albumKey);
      primary.push(url);
    } else {
      secondary.push(url);
    }
  }
  const unique = [...primary, ...secondary];
  if (!unique.length) return [];
  const filled = [];
  for (let i = 0; i < maxCount; i += 1) {
    filled.push(unique[i % unique.length]);
  }
  return filled;
}

export function scheduleIdleTask(task, timeoutMs = 800) {
  if (typeof globalThis.requestIdleCallback === "function") {
    globalThis.requestIdleCallback(() => task(), { timeout: timeoutMs });
  } else {
    setTimeout(task, Math.min(timeoutMs, 450));
  }
}

export async function fetchJsonWithTimeout(url, userSignal, timeoutMs = 10000) {
  let controller = null;
  let timer = null;
  let signal = userSignal;
  if (typeof AbortSignal !== "undefined" && typeof AbortSignal.timeout === "function") {
    const timeoutSignal = AbortSignal.timeout(timeoutMs);
    signal = userSignal && typeof AbortSignal.any === "function"
      ? AbortSignal.any([userSignal, timeoutSignal])
      : (userSignal || timeoutSignal);
  } else {
    controller = new AbortController();
    signal = controller.signal;
    if (userSignal) {
      if (userSignal.aborted) controller.abort(userSignal.reason);
      else userSignal.addEventListener("abort", () => controller.abort(userSignal.reason), { once: true });
    }
    timer = setTimeout(() => controller.abort(new DOMException("Request timed out", "TimeoutError")), timeoutMs);
  }
  try {
    const response = await fetch(url, { signal });
    if (!response.ok) throw new Error(`Provider request failed (HTTP ${response.status}).`);
    return await response.json();
  } finally {
    if (timer) clearTimeout(timer);
  }
}

/**
 * Writes a key to storage, evicting disposable cache entries on quota overflow.
 */
export function safeStorageSet(
  key,
  value,
  disposableKeys = ["lowkey-playlist-collages-v1", "lowkey-playback-snapshot"],
  storage = globalThis.localStorage
) {
  if (!storage || typeof storage.setItem !== "function") return false;
  const serialized = String(value);
  try {
    storage.setItem(key, serialized);
    return true;
  } catch {
    for (const dropKey of disposableKeys) {
      if (dropKey === key) continue;
      try {
        storage.removeItem?.(dropKey);
        storage.setItem(key, serialized);
        return true;
      } catch {
        // Keep trying remaining disposable caches before giving up.
      }
    }
    return false;
  }
}

/**
 * Resolves the greeting slot strictly by local 24-hour clock bounds:
 * - 04:00–11:59 -> Good Morning
 * - 12:00–15:59 -> Good Afternoon
 * - 16:00–21:59 -> Good Evening
 * - 22:00–03:59 -> Night Vibes
 */
export function resolveGreetingSlotForHour(hourInput) {
  const hour = ((Math.floor(Number(hourInput) || 0) % 24) + 24) % 24;
  if (hour >= 4 && hour < 12) {
    return {
      mode: "morning",
      period: "Good Morning",
      icon: "✳",
      eyebrow: "YOUR MORNING MIX",
      subtitle: "Ease into the day with warm sounds and nowhere to be."
    };
  }
  if (hour >= 12 && hour < 16) {
    return {
      mode: "afternoon",
      period: "Good Afternoon",
      icon: "☀",
      eyebrow: "YOUR AFTERNOON MIX",
      subtitle: "Keep the day moving with steady rhythms and favorites."
    };
  }
  if (hour >= 16 && hour < 22) {
    return {
      mode: "evening",
      period: "Good Evening",
      icon: "✦",
      eyebrow: "YOUR EVENING MIX",
      subtitle: "Slow the pace down as the evening settles in."
    };
  }
  return {
    mode: "night",
    period: "Night Vibes",
    icon: "☾",
    eyebrow: "NIGHT VIBES · 10:00 PM – 4:00 AM",
    subtitle: "Quiet hours, low lights, and late-night tracks tuned for you."
  };
}

/**
 * Returns true when running under Lowkey's Python server rather than static file/GitHub Pages hosting.
 */
export function hasLocalPythonBackend(loc = globalThis.location) {
  if (!loc) return false;
  const protocol = String(loc.protocol || "").toLowerCase();
  const host = String(loc.hostname || "").toLowerCase();
  const search = String(loc.search || "");
  if (new URLSearchParams(search).get("static") === "1") return false;
  if (protocol === "file:") return false;
  if (host.endsWith(".github.io") || host === "github.io") return false;
  return true;
}
