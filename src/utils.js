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

const COMPILATION_TITLE_RE = /\b(jukebox|non[- ]?stop|mega[- ]?mix|back to back|full album|hour mix|\d+\s*(?:min|mins|minute|minutes|hr|hrs|hour|hours)|songs collection|hits collection|mashup compilation|playlist)\b/i;

export function parseDurationTextSeconds(value) {
  const parts = String(value || "").trim().split(":").map((part) => (/^\d+$/.test(part) ? Number(part) : NaN));
  if (parts.some((n) => !Number.isFinite(n))) return -1;
  if (parts.length === 2) return parts[0] * 60 + parts[1];
  if (parts.length === 3) return parts[0] * 3600 + parts[1] * 60 + parts[2];
  return -1;
}

/**
 * Filters out 30-40 minute mixes, jukeboxes, full albums, and short clips so
 * playlists stay populated with individual songs (~45s to 10 minutes).
 */
const YT_SHORTS_CLIP_RE = /(?:#shorts?|#short)\b|\b(?:youtube shorts?|short clip|shorts? video|whatsapp status|status video|lyric status|love status|sad status|30 sec(?:onds?)?(?:\s+status)?|reels compilation|tiktok compilation|funny clips?|try not to laugh|official teaser|movie teaser|teaser trailer|official trailer|movie trailer|film trailer)\b/i;
const YT_HARD_NON_MUSIC_RE = /\b(?:diy|do it yourself|5-?minute crafts?|life hacks?|how to (?:make|build|fix|draw|create|cook|install|use|lagaye|banaye)|kaise (?:banaye|lagaye)|tutorial|unboxing|(?:tech|product|honest|hands[- ]?on)\s+review|gameplay|walkthrough|playthrough|speedrun|(?:valorant|gaming)\s+montage|podcast|full episode|documentary|downfall of|storytime|daily vlog|vlogs?|recipes?|cooking|kitchen|makeup tutorial|skincare|webinar|coding|python tutorial|programming|breaking news|latest news|live news|today news|daily news|news today|news bulletin|news update|newsroom|headlines?|samachar|khabar|khobor|aaj tak|zee news|ndtv|abp news|bbc news|fox news|cnn|wion|republic tv|al jazeera|atn bangla news|news ganga|press conference|weather report|weather forecast|stock market|share market|(?:match|cricket|football|sports|nba|ipl|news)\s+highlights|live wallpaper|screensaver|wallpapers?|visuals? only|visual purpose|no sound|no music|without music|silent|abstract liquid|satisfy?ing video|satisfaying|stock footage|drone footage|aerial views?|astro[- ]?lapse|time[- ]?lapse|walking tour|virtual walk|scenic relaxation|relaxation film|fantastic views|views of nature|scenic view|nature film|nature relaxation|calm horizon|relaxation time|(?:4k|8k)\s*[•|\-]?(?:uhd|hdr|scenic|nature|earth|europe|norway|views|ambience)|unreal places|dolby vision|fireplace\s+\d+\s+hours?)\b/i;
const YT_VISUAL_MEDIA_RE = /\b(?:4k|8k)\s*(?:uhd|hdr|ultra\s*hd|60\s*fps|video|nature|scenic|relaxation|film)\b|\b(?:60\s*fps|uhd|ultra\s*hd|relaxation film|scenic view|nature film|nature relaxation|background video|live background)\b/i;
const YT_MUSIC_TITLE_RE = /\b(?:song|songs|music|album|full album|playlist|audio|jukebox|lyrics|lyric|mv|m\/v|music video|official video|track|soundtrack|ost|lofi|lo-fi|beats?|mix|remix|unplugged|acoustic|cover|mashup|instrumental|symphony|concerto|ghazal|qawwali|bhajan|rap|freestyle|cipher|dj mix|megamix|ep|lp)\b/i;
const YT_MUSIC_POSITIVE_TITLE_RE = /\b(?:official\s+(?:music\s+)?video|official\s+audio|official\s+(?:lyric|lyrics)\s+video|lyric\s+video|lyrics\s+video|official\s+song|full\s+song|full\s+album|audio\s+jukebox|jukebox|music\s+album|music\s+playlist|lofi\s+(?:mix|beats|playlist|hip\s*hop|radio)|soundtrack|ost|instrumental|unplugged|acoustic\s+(?:version|cover|session)|remix|mashup|ghazal|qawwali)\b/i;
const YT_MUSIC_CHANNEL_RE = /(?:-\s*topic|\bvevo)$/i;
const YT_BARE_NEWS_RE = /\bnews\b/i;

/**
 * Filters out DIY, news, tutorials, visual-only 4K/wallpaper videos, and short clips (<45s / Shorts)
 * so YouTube mirror search only returns songs, music albums, and music playlists.
 */
export function isMusicYoutubeCandidate(item, { requireAuthority = false } = {}) {
  if (!item) return false;
  const title = String(item.title || "").trim();
  if (!title) return false;
  const channel = String(item.channel || item.channelTitle || item.artist || item.uploaderName || "").trim();
  const navUrl = String(item.navUrl || item.url || item.sourceUrl || "").trim();
  const lowerNav = navUrl.toLowerCase();
  if (item.isShort === true || lowerNav.includes("/shorts/")) return false;
  if (YT_SHORTS_CLIP_RE.test(`${title} ${navUrl}`)) return false;

  const secs = Number.isFinite(item.durationSeconds)
    ? item.durationSeconds
    : parseDurationTextSeconds(item.duration);
  if (secs > 0 && secs < 45) return false;

  const combined = `${title} ${channel} ${String(item.snippet || "")}`;
  if (YT_HARD_NON_MUSIC_RE.test(combined)) return false;

  const hasTitleMusic = YT_MUSIC_TITLE_RE.test(title);
  if (YT_VISUAL_MEDIA_RE.test(combined) && !hasTitleMusic) return false;

  const hasRdList = lowerNav.includes("list=rd");
  const hasArtistBadge = Boolean(item.hasArtistBadge);
  const isMusicChannel = YT_MUSIC_CHANNEL_RE.test(channel);
  const hasExplicitMusic = YT_MUSIC_POSITIVE_TITLE_RE.test(title);

  if (YT_BARE_NEWS_RE.test(combined) && !(hasArtistBadge || isMusicChannel || hasExplicitMusic || (hasRdList && hasTitleMusic))) {
    return false;
  }

  if (secs <= 0) {
    return hasTitleMusic && (requireAuthority ? (hasRdList || hasArtistBadge || isMusicChannel) : true);
  }
  if (!requireAuthority) return true;
  return hasRdList || hasArtistBadge || isMusicChannel || hasExplicitMusic;
}

export function nextRepeatMode(current) {
  if (current === "all") return "one";
  if (current === "one") return "off";
  return "all";
}

export function isSingleMusicTrack(item) {
  if (!item) return false;
  if (COMPILATION_TITLE_RE.test(String(item.title || ""))) return false;
  const secs = Number.isFinite(item.durationSeconds)
    ? item.durationSeconds
    : parseDurationTextSeconds(item.duration);
  if (secs > 0 && (secs < 45 || secs > 600)) return false;
  return true;
}

const SEARCH_GENRE_RULES = [
  { label: "Bollywood", seed: "hindi bollywood hit songs", re: /\b(hindi|bollywood|arijit|pritam|kesariya|tum|tera|ishq|dil|shreya|atif|jubin|armaan|sufi|tseries|kk|sonu)\b/gi },
  { label: "Punjabi", seed: "punjabi romantic hit songs", re: /\b(punjabi|galsun|gal sun|jass|manak|diljit|sidhu|moosewala|ap dhillon|karan aujla|shubh|gurinder|bhangra)\b/gi },
  { label: "Tollywood", seed: "telugu tollywood hit songs", re: /\b(telugu|tollywood|anirudh|sid sriram|dsp|thaman|pushpa|rrr|baahubali|tamil|kollywood)\b/gi },
  { label: "K-Pop", seed: "kpop hit songs", re: /\b(kpop|k-pop|bts|dynamite|blackpink|jungkook|newjeans|stray kids|twice|ive|seventeen)\b/gi },
  { label: "Pop Hits", seed: "pop hit songs", re: /\b(taylor|swift|ed sheeran|weeknd|dua lipa|ariana|billie|shawn|justin|coldplay|shape of you|blank space|pop)\b/gi },
  { label: "Hip-Hop", seed: "hip hop rap songs", re: /\b(rap|hip hop|hiphop|drake|kendrick|eminem|travis|kanye|divine|raftaar|kr\$na|badshah)\b/gi },
  { label: "Lo-Fi", seed: "lofi chill single tracks", re: /\b(lofi|lo-fi|chill|sukoon|reverb|slowed|study|night|ambient)\b/gi },
  { label: "Romantic", seed: "romantic love songs", re: /\b(love|romantic|heart|pyaar|mohabbat|ballad|acoustic|sad)\b/gi }
];

function normalizeSearchTopicKey(raw) {
  return String(raw || "")
    .toLowerCase()
    .replace(/\b(official|audio|video|lyrics|lyric|full|song|songs|music|hd|4k|track|tracks)\b/g, " ")
    .replace(/[^a-z0-9\s]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

export function buildClientSearchRecommendationPlaylist(recentQueries, locationCfg = null, presetsCatalog = regionalPresetCatalog) {
  const cleaned = [];
  const seenTopics = new Set();
  for (const raw of (Array.isArray(recentQueries) ? recentQueries : [])) {
    const clean = String(raw || "").trim().replace(/\s+/g, " ");
    if (clean.length < 2) continue;
    const topic = normalizeSearchTopicKey(clean) || clean.toLowerCase();
    if (seenTopics.has(topic)) continue;
    seenTopics.add(topic);
    cleaned.push(clean);
  }
  if (!cleaned.length) return null;

  let bestRule = null;
  let bestScore = 0;
  for (const rule of SEARCH_GENRE_RULES) {
    let weighted = 0;
    cleaned.slice(0, 6).forEach((term, idx) => {
      const recencyWeight = Math.max(1, 5 - idx);
      const matches = term.match(rule.re);
      weighted += (matches ? matches.length : 0) * recencyWeight;
    });
    if (weighted > bestScore) {
      bestScore = weighted;
      bestRule = rule;
    }
  }
  const regionPreset = locationCfg?.location && locationCfg.location !== "global"
    ? presetsCatalog?.[locationCfg.location]
    : null;
  const genreLabel = bestRule?.label || regionPreset?.defaultStyles?.[0] || "Your Vibe";
  const genreSeed = bestRule?.seed
    || (regionPreset ? `${regionPreset.label.toLowerCase()} ${genreLabel.toLowerCase()} single songs` : `${cleaned[0]} similar songs`);

  const seeds = [];
  const seenSeeds = new Set();
  const addSeed = (rawSeed) => {
    const s = String(rawSeed || "").trim().replace(/\s+/g, " ");
    if (s.length >= 2 && !seenSeeds.has(s.toLowerCase())) {
      seenSeeds.add(s.toLowerCase());
      seeds.push(s);
    }
  };
  for (const q of cleaned.slice(0, 2)) {
    const single = q.replace(COMPILATION_TITLE_RE, "").replace(/\s+/g, " ").trim() || q;
    addSeed(single);
  }
  addSeed(`trending ${genreSeed}`);
  addSeed(`best ${genreLabel.toLowerCase()} romantic hit songs`);
  if (seeds.length < 4) {
    addSeed(`${cleaned[0]} similar artist songs`);
  }

  return {
    id: "search-based-for-you",
    name: `For Your Searches · ${genreLabel}`,
    subtitle: `From: ${cleaned.slice(0, 3).join(", ")} · ${genreLabel} YouTube picks`,
    mood: genreLabel,
    art: "YOUR SEARCHES",
    query: seeds[0],
    seedQueries: seeds.slice(0, 4),
    regionQueryOnly: true
  };
}

export function parseRemoteWebVersion(configText) {
  const match = String(configText || "").match(/APP_VERSION\s*=\s*"([^"]+)"/);
  return match ? match[1].trim() : null;
}

export function compareVersionNumbers(remoteTag, currentTag) {
  const extract = (v) => {
    const m = String(v || "").trim().match(/\d+(?:\.\d+)*/);
    return m ? m[0].split(".").map((n) => Number.parseInt(n, 10) || 0) : null;
  };
  const r = extract(remoteTag);
  const c = extract(currentTag);
  if (!r || !c) return 0;
  const maxLen = Math.max(r.length, c.length);
  for (let i = 0; i < maxLen; i += 1) {
    const rv = r[i] ?? 0;
    const cv = c[i] ?? 0;
    if (rv !== cv) return rv > cv ? 1 : -1;
  }
  return 0;
}

export function parseGitHubLatestApkRelease(releases) {
  const list = Array.isArray(releases) ? releases : [];
  for (const rel of list) {
    if (!rel || rel.draft) continue;
    const assets = Array.isArray(rel.assets) ? rel.assets : [];
    const apks = assets.filter((a) => typeof a?.name === "string" && a.name.toLowerCase().endsWith(".apk") && typeof a?.browser_download_url === "string");
    const preferredApk = apks.find((a) => !a.name.toLowerCase().includes("debug")) || apks[0] || null;
    return {
      tagName: String(rel.tag_name || "").trim(),
      name: String(rel.name || rel.tag_name || "").trim(),
      htmlUrl: safeExternalUrl(rel.html_url) || "https://github.com/harshitpsrivastava/lowkey-stream/releases",
      prerelease: Boolean(rel.prerelease),
      apkName: preferredApk?.name || null,
      apkUrl: preferredApk ? safeExternalUrl(preferredApk.browser_download_url) : null,
      apkSize: Number(preferredApk?.size || 0)
    };
  }
  return null;
}

const VARIANT_NOISE_RE = /\b(official|audio|video|lyrics|lyric|mv|m\/v|hd|4k|8k|uhd|full|song|songs|music|visualizer|version|film|mix|remix|dance|karaoke|lofi|lo-fi|slowed|reverb|unplugged|acoustic|cover|instrumental|reprise|status|teaser|extended|radio|edit|8d|sped|bass|boosted|male|female|feat\.?|ft\.?)\b/gi;
const BRACKET_CONTENT_RE = /[\(\[\{].*?[\)\]\}]/g;
const GENERIC_LABEL_RE = /\b(t-series|sony\s*music|zee\s*music|tips\s*official|speed\s*records|saregama|yrf|desi\s*music\s*factory|wave\s*music|vevo|topic|official|records|youtube)\b/i;
const FROM_MOVIE_RE = /(?:\(|\[|\b)from\s+["“']?([^"”'\)\]\|\-]{2,40})["”']?/i;
const ALBUM_EDITION_RE = /(?:\((?:Original\s+(?:Motion\s+Picture\s+)?Soundtrack|Deluxe(?:\s+Edition)?|From\s+[^)]+|OST)\)|\s*-\s*(?:Single|EP|Original\s+(?:Motion\s+Picture\s+)?Soundtrack))$/i;
const GENERIC_ALBUM_VALUES = new Set([
  "audius", "audius open stream", "catalog", "music catalog", "open podcasts",
  "open radio", "live radio stream", "internet archive", "musicbrainz", "local",
  "local library", "unknown", "unknown album", "single", "pop", "rock", "electronic",
  "hip-hop/rap", "hip-hop", "indie", "alternative", "classical", "jazz", "r&b/soul", "lofi",
  "youtube music"
]);
const VARIANT_VERSION_TOKENS = new Set([
  "official", "audio", "video", "lyrics", "lyric", "mv", "hd", "4k", "8k", "uhd",
  "full", "song", "songs", "music", "visualizer", "version", "film", "mix", "remix",
  "dance", "karaoke", "lofi", "slowed", "reverb", "unplugged", "acoustic", "cover",
  "instrumental", "reprise", "status", "teaser", "extended", "radio", "edit", "8d",
  "sped", "bass", "boosted", "male", "female", "live", "mashup", "duet", "feat", "ft"
]);

function normalizeVariantSegment(raw) {
  return String(raw || "")
    .replace(BRACKET_CONTENT_RE, " ")
    .toLowerCase()
    .replace(VARIANT_NOISE_RE, " ")
    .replace(/[^\p{L}\p{N}\s]+/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
}

export function cleanDisplaySongName(rawTitle, fallback = "") {
  const segments = String(rawTitle || "")
    .replace(BRACKET_CONTENT_RE, " ")
    .split(/\s*[|\-–—•]\s*/)
    .map((s) => s.replace(VARIANT_NOISE_RE, " ").replace(/\s+/g, " ").replace(/^[ ,\-|:]+|[ ,\-|:]+$/g, "").trim())
    .filter((s) => s.length >= 2);
  return (segments[0] || String(fallback || "").trim() || "Now Playing").slice(0, 40);
}

export function cleanMovieOrAlbumName(rawAlbum, songCore = "") {
  const stripped = String(rawAlbum || "")
    .trim()
    .replace(ALBUM_EDITION_RE, "")
    .replace(/\s+/g, " ")
    .replace(/^[ \-|:'"]+|[ \-|:'"]+$/g, "")
    .trim();
  if (stripped.length < 2) return "";
  if (GENERIC_ALBUM_VALUES.has(stripped.toLowerCase())) return "";
  const coreNorm = normalizeVariantSegment(songCore);
  const albumNorm = normalizeVariantSegment(stripped);
  if (albumNorm.length < 2 || (coreNorm && albumNorm === coreNorm)) return "";
  return stripped;
}

export function extractAlbumOrMovieFromTitle(rawTitle, songCore = "", artistHint = "") {
  const fromMatch = String(rawTitle || "").match(FROM_MOVIE_RE);
  if (fromMatch?.[1]) {
    const cleaned = cleanMovieOrAlbumName(fromMatch[1], songCore);
    if (cleaned) return cleaned;
  }
  const artistNorm = normalizeVariantSegment(artistHint);
  const coreNorm = normalizeVariantSegment(songCore);
  const segments = String(rawTitle || "")
    .replace(BRACKET_CONTENT_RE, " ")
    .split(/\s*[|\-–—•]\s*/)
    .slice(1, 3);
  for (const seg of segments) {
    const trimmed = seg.trim();
    if (!trimmed || trimmed.startsWith("@") || trimmed.includes(",")) continue;
    const norm = normalizeVariantSegment(trimmed);
    if (norm.length < 3 || norm.length > 34 || trimmed.split(/\s+/).length > 4) continue;
    if (GENERIC_LABEL_RE.test(trimmed)) continue;
    if (artistNorm && (norm === artistNorm || artistNorm.includes(norm) || norm.includes(artistNorm))) continue;
    if (coreNorm && (norm === coreNorm || norm.startsWith(`${coreNorm} `))) continue;
    const cleaned = cleanMovieOrAlbumName(trimmed, songCore);
    if (cleaned) return cleaned;
  }
  return "";
}

function extractSongCores(rawTitle, artistHint = "") {
  const noBrackets = String(rawTitle || "").replace(BRACKET_CONTENT_RE, " ");
  const artistNorm = normalizeVariantSegment(artistHint);
  const cores = new Set();
  const segments = noBrackets.split(/\s*[|\-–—•]\s*/).slice(0, 3);
  segments.forEach((seg, idx) => {
    const norm = normalizeVariantSegment(seg);
    if (norm.length >= 2 && !(idx === 0 && artistNorm && norm === artistNorm)) {
      if (idx === 0 || idx === 1) cores.add(norm);
    }
  });
  return [...cores];
}

export function isSameSongVariant(seedTitle, candidateTitle, seedArtist = "", searchQuery = "") {
  const seedCores = extractSongCores(seedTitle, seedArtist);
  const cleanQuery = normalizeVariantSegment(searchQuery);
  if (cleanQuery.length >= 3 && seedCores.some((c) => c.includes(cleanQuery) || cleanQuery.includes(c))) {
    if (!seedCores.includes(cleanQuery)) seedCores.push(cleanQuery);
  }
  if (!seedCores.length) return false;

  const candCores = extractSongCores(candidateTitle, seedArtist);
  if (candCores.some((c) => seedCores.includes(c))) return true;

  const allSeedTokens = new Set(normalizeVariantSegment(seedTitle).split(" ").filter((t) => t.length >= 2));
  const candPrimaryTokens = (candCores[0] || "").split(" ").filter((t) => t.length >= 2);
  if (!candPrimaryTokens.length) return false;
  const candTokenSet = new Set(candPrimaryTokens);

  for (const seedCore of seedCores) {
    const seedTokens = seedCore.split(" ").filter((t) => t.length >= 2);
    if (!seedTokens.length) continue;
    if (seedTokens.every((t) => candTokenSet.has(t))) {
      const extra = candPrimaryTokens.filter((t) => !seedTokens.includes(t));
      if (!extra.length || extra.every((t) => VARIANT_VERSION_TOKENS.has(t) || allSeedTokens.has(t))) {
        return true;
      }
    }
  }
  return false;
}

function mixEntryId(item) {
  if (!item) return "";
  if (item.videoId) return `yt:${item.videoId}`;
  return String(item.id || `${item.providerId || "track"}:${item.title || ""}:${item.artist || ""}`);
}

export function interleaveSearchMixTail({
  clickedTrack,
  seedTitle,
  seedArtist = "",
  searchQuery = "",
  sameAlbumTracks = [],
  relatedTracks = [],
  genreTracks = [],
  openAudioTracks = [],
  maxSize = 15
}) {
  if (!maxSize || maxSize <= 0) return [];
  const clickedId = mixEntryId(clickedTrack);
  const seenIds = new Set(clickedId ? [clickedId] : []);
  const seenCores = new Set();
  const seedCore = normalizeVariantSegment(seedTitle);
  if (seedCore.length >= 2) seenCores.add(seedCore);

  const isEligible = (item) => {
    const id = mixEntryId(item);
    if (!id || id === clickedId || seenIds.has(id)) return false;
    if (isSameSongVariant(seedTitle, item.title || "", seedArtist, searchQuery)) return false;
    const core = normalizeVariantSegment(extractSongCores(item.title || "", item.artist || "")[0] || item.title || "");
    if (core.length >= 4 && seenCores.has(core)) return false;
    return true;
  };

  const reserve = (item) => {
    seenIds.add(mixEntryId(item));
    const core = normalizeVariantSegment(extractSongCores(item.title || "", item.artist || "")[0] || item.title || "");
    if (core.length >= 4) seenCores.add(core);
  };

  const albumPool = [];
  for (const item of sameAlbumTracks) {
    if (!isEligible(item)) continue;
    reserve(item);
    albumPool.push(item);
    if (albumPool.length >= 3) break;
  }

  const buckets = [relatedTracks, genreTracks, openAudioTracks].map((list) =>
    list.filter((item) => {
      if (!isEligible(item)) return false;
      reserve(item);
      return true;
    })
  );
  const restPool = interleaveSearchBuckets(buckets, maxSize);

  const finalTail = [];
  const albumSlots = new Set([0, 2, 5]);
  let lastArtist = String(clickedTrack?.artist || "").trim().toLowerCase();
  const takeWithDifferentArtist = (pool) => {
    if (!pool.length) return null;
    const idx = pool.findIndex((c) => {
      const a = String(c?.artist || "").trim().toLowerCase();
      return !lastArtist || !a || a !== lastArtist;
    });
    return pool.splice(idx >= 0 ? idx : 0, 1)[0];
  };

  let slot = 0;
  while (finalTail.length < maxSize && (albumPool.length || restPool.length)) {
    let pick = null;
    if (albumSlots.has(slot) && albumPool.length) {
      pick = takeWithDifferentArtist(albumPool);
    } else if (restPool.length) {
      pick = takeWithDifferentArtist(restPool);
    } else {
      pick = takeWithDifferentArtist(albumPool);
    }
    if (pick) {
      finalTail.push(pick);
      lastArtist = String(pick.artist || "").trim().toLowerCase();
    }
    slot += 1;
  }
  return finalTail;
}

export const AUDIO_ANTI_DISTORTION_CEILING = 0.841;
export const AUDIO_PERCEPTUAL_EXPONENT = 1.45;

export const AUDIO_SOUND_PROFILES = Object.freeze([
  Object.freeze({
    id: "balanced",
    label: "Balanced",
    description: "Warm low end, softened sharpness",
    preAmpDb: -2.5,
    bandGainsDb: Object.freeze([2.5, 1.2, 0.0, -1.5, -0.5])
  }),
  Object.freeze({
    id: "warm_bass",
    label: "Warm Bass",
    description: "Fuller bass with extra headroom",
    preAmpDb: -4.0,
    bandGainsDb: Object.freeze([4.0, 2.0, -0.5, -1.5, -1.0])
  }),
  Object.freeze({
    id: "vocal_clear",
    label: "Vocal Clear",
    description: "Present vocals, tamed sibilance",
    preAmpDb: -2.0,
    bandGainsDb: Object.freeze([0.5, 0.5, 1.8, -1.0, 0.5])
  }),
  Object.freeze({
    id: "flat",
    label: "Flat",
    description: "Original unmodified audio",
    preAmpDb: 0.0,
    bandGainsDb: Object.freeze([0.0, 0.0, 0.0, 0.0, 0.0])
  })
]);

export function getAudioSoundProfile(rawId) {
  const clean = String(rawId || "").trim().toLowerCase();
  return AUDIO_SOUND_PROFILES.find((p) => p.id === clean) || AUDIO_SOUND_PROFILES[0];
}

export function mapAudioVolumeToGain(volumePercent, antiDistortion = true) {
  const clamped = Math.max(0, Math.min(1, (Number(volumePercent) || 0) / 100));
  if (clamped <= 0) return 0;
  const curved = Math.pow(clamped, AUDIO_PERCEPTUAL_EXPONENT);
  const ceiling = antiDistortion ? AUDIO_ANTI_DISTORTION_CEILING : 1;
  return Math.max(0, Math.min(1, curved * ceiling));
}
