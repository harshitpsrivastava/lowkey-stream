import { spotubeTrackColors, userPlaylistColors } from "./config.js";
import { fetchJsonWithTimeout, formatDuration, isHostCoolingDown, markHostCooldown, safeExternalUrl } from "./utils.js";

export const audiusHosts = [
  "https://api.audius.co",
  "https://discoveryprovider.audius.co",
  "https://discoveryprovider2.audius.co"
];

export const RADIO_BROWSER_MIRRORS = [
  "https://de1.api.radio-browser.info",
  "https://fr1.api.radio-browser.info",
  "https://at1.api.radio-browser.info"
];

export async function fetchAudiusJson(path, signal) {
  let lastError = null;
  for (const host of audiusHosts) {
    if (isHostCoolingDown(host)) continue;
    try {
      return await fetchJsonWithTimeout(`${host}${path}`, signal, 3500);
    } catch (error) {
      if (error.name === "AbortError") throw error;
      if (error.name === "TimeoutError" || /HTTP 5\d\d|failed/i.test(String(error.message))) {
        markHostCooldown(host, 60000);
      }
      lastError = error;
    }
  }
  throw lastError || new Error("Audius discovery nodes are unreachable.");
}

export function normalizeAudiusTrack(item, index = 0) {
  if (!item?.id || item.is_streamable === false) return null;
  const durationSeconds = Number(item.duration);
  const artworkUrl = item.artwork?.["480x480"] || item.artwork?.["150x150"] || item.artwork?.["1000x1000"] || null;
  const artistName = item.user?.name || item.user?.handle || "Independent artist";
  return {
    id: String(item.id),
    title: item.title || "Untitled track",
    artist: artistName,
    album: item.album_name || item.genre || "Audius open stream",
    durationSeconds: Number.isFinite(durationSeconds) ? durationSeconds : NaN,
    duration: Number.isFinite(durationSeconds) ? formatDuration(durationSeconds) : "--:--",
    streamUrl: `https://api.audius.co/v1/tracks/${encodeURIComponent(item.id)}/stream?app_name=lowkey`,
    artworkUrl,
    color: spotubeTrackColors[index % spotubeTrackColors.length],
    symbol: "◎",
    provider: "Spotube · Audius",
    providerId: "audius",
    streamKind: "Full track",
    sourceUrl: item.permalink ? `https://audius.co${item.permalink}` : null,
    rightsHolder: artistName,
    licenseName: item.license || "Audius streamable release",
    redistributionAllowed: null
  };
}

export function normalizeCatalogTrack(item, index = 0) {
  if (!item?.previewUrl) return null;
  const durationSeconds = Number.isFinite(item.trackTimeMillis) ? Math.round(item.trackTimeMillis / 1000) : NaN;
  const artworkUrl = typeof item.artworkUrl100 === "string"
    ? item.artworkUrl100.replace(/100x100bb/i, "300x300bb")
    : null;
  return {
    id: String(item.trackId || `${item.trackName}-${item.artistName}`),
    title: item.trackName || "Untitled track",
    artist: item.artistName || "Unknown artist",
    album: item.collectionName || "Music catalog",
    durationSeconds,
    duration: Number.isFinite(durationSeconds) ? formatDuration(durationSeconds) : "0:30",
    streamUrl: item.previewUrl,
    artworkUrl,
    color: spotubeTrackColors[index % spotubeTrackColors.length],
    symbol: "♫",
    provider: "Spotube · Catalog",
    providerId: "catalog",
    streamKind: "30s preview",
    sourceUrl: item.trackViewUrl || null,
    rightsHolder: item.artistName || null,
    licenseName: "Catalog 30-second preview",
    redistributionAllowed: false
  };
}

export async function searchAudiusTracks(query, limit = 10, signal) {
  const path = `/v1/tracks/search?query=${encodeURIComponent(query)}&limit=${limit}&app_name=lowkey`;
  const payload = await fetchAudiusJson(path, signal);
  return (Array.isArray(payload?.data) ? payload.data : [])
    .map((item, idx) => normalizeAudiusTrack(item, idx))
    .filter(Boolean);
}

export async function searchAudiusPlaylists(query, limit = 6, signal) {
  const path = `/v1/playlists/search?query=${encodeURIComponent(query)}&limit=${limit}&app_name=lowkey`;
  const payload = await fetchAudiusJson(path, signal);
  return (Array.isArray(payload?.data) ? payload.data : [])
    .filter((item) => item?.id && item?.playlist_name)
    .map((item, index) => ({
      id: String(item.id),
      name: item.playlist_name,
      creator: item.user?.name || "Spotube community",
      count: Number(item.track_count) ? `${item.track_count} songs` : "Open playlist",
      color: userPlaylistColors[index % userPlaylistColors.length],
      art: (item.playlist_name || "MIX").slice(0, 18).toUpperCase(),
      artworkUrl: item.artwork?.["480x480"] || item.artwork?.["150x150"] || null,
      source: "audius-playlist"
    }));
}

export async function fetchAudiusPlaylistTracks(playlistId, signal) {
  const path = `/v1/playlists/${encodeURIComponent(playlistId)}/tracks?app_name=lowkey`;
  const payload = await fetchAudiusJson(path, signal);
  return (Array.isArray(payload?.data) ? payload.data : [])
    .map((item, idx) => normalizeAudiusTrack(item, idx))
    .filter(Boolean);
}

function parseArchiveDuration(rawLength) {
  if (!rawLength) return NaN;
  const text = String(rawLength).trim();
  if (/^\d+(?:\.\d+)?$/.test(text)) {
    const secs = Math.round(Number(text));
    return secs > 0 ? secs : NaN;
  }
  const parts = text.split(":").map((part) => Number(part));
  if (parts.some((n) => !Number.isFinite(n))) return NaN;
  if (parts.length === 2) return parts[0] * 60 + Math.round(parts[1]);
  if (parts.length === 3) return parts[0] * 3600 + parts[1] * 60 + Math.round(parts[2]);
  return NaN;
}

function pickArchiveAudioFile(files) {
  if (!Array.isArray(files) || !files.length) return null;
  const audioCandidates = files.filter((file) => {
    const name = String(file?.name || "").toLowerCase();
    if (!name || name.endsWith(".afpk") || name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".xml") || name.endsWith(".sqlite")) return false;
    return /\.(mp3|m4a|aac|ogg|flac)$/i.test(name);
  });
  if (!audioCandidates.length) return null;
  const priority = [/\.mp3$/i, /\.m4a$/i, /\.aac$/i, /\.ogg$/i, /\.flac$/i];
  for (const pattern of priority) {
    const match = audioCandidates.find((file) => pattern.test(file.name));
    if (match) return match;
  }
  return audioCandidates[0];
}

export async function searchArchiveTracks(query, limit = 6, signal) {
  const cleanedQuery = query.replace(/["():\\]/g, " ").trim();
  if (!cleanedQuery) return [];
  const searchUrl = new URL("https://archive.org/advancedsearch.php");
  searchUrl.searchParams.set("q", `(${cleanedQuery}) AND mediatype:audio`);
  searchUrl.searchParams.append("fl[]", "identifier");
  searchUrl.searchParams.append("fl[]", "title");
  searchUrl.searchParams.append("fl[]", "creator");
  searchUrl.searchParams.append("fl[]", "licenseurl");
  searchUrl.searchParams.set("rows", String(Math.min(Math.max(limit, 1), 8)));
  searchUrl.searchParams.set("output", "json");

  const payload = await fetchJsonWithTimeout(searchUrl.toString(), signal, 4000);
  const docs = Array.isArray(payload?.response?.docs) ? payload.response.docs : [];
  if (!docs.length) return [];

  const fileLookups = await Promise.allSettled(
    docs.slice(0, limit).map(async (doc, idx) => {
      const identifier = String(doc?.identifier || "").trim();
      if (!identifier) return null;
      const metaUrl = `https://archive.org/metadata/${encodeURIComponent(identifier)}/files`;
      const meta = await fetchJsonWithTimeout(metaUrl, signal, 3500);
      const audioFile = pickArchiveAudioFile(meta?.result);
      if (!audioFile?.name) return null;
      const encodedName = encodeURIComponent(audioFile.name).replace(/%2F/g, "/");
      const streamUrl = safeExternalUrl(`https://archive.org/download/${encodeURIComponent(identifier)}/${encodedName}`);
      if (!streamUrl) return null;
      const rawTitle = Array.isArray(doc.title) ? doc.title[0] : doc.title;
      const rawCreator = Array.isArray(doc.creator) ? doc.creator.join(", ") : doc.creator;
      const artist = String(rawCreator || "Internet Archive").trim();
      const durationSeconds = parseArchiveDuration(audioFile.length);
      return {
        id: `archive-${identifier}`,
        title: String(rawTitle || identifier).trim(),
        artist,
        album: "Internet Archive",
        durationSeconds,
        duration: Number.isFinite(durationSeconds) ? formatDuration(durationSeconds) : "Full track",
        streamUrl,
        artworkUrl: safeExternalUrl(`https://archive.org/services/img/${encodeURIComponent(identifier)}`),
        color: spotubeTrackColors[idx % spotubeTrackColors.length],
        symbol: "◎",
        provider: "Internet Archive",
        providerId: "archive",
        streamKind: "Full track",
        sourceUrl: safeExternalUrl(`https://archive.org/details/${encodeURIComponent(identifier)}`),
        rightsHolder: artist,
        licenseName: safeExternalUrl(doc.licenseurl) ? "Internet Archive Open Audio (Licensed)" : "Internet Archive Open Audio",
        redistributionAllowed: null
      };
    })
  );

  const aborted = fileLookups.find((res) => res.status === "rejected" && res.reason?.name === "AbortError");
  if (aborted) throw aborted.reason;

  return fileLookups
    .filter((res) => res.status === "fulfilled" && res.value)
    .map((res) => res.value);
}

export async function searchJamendoTracks(query, limit = 8, signal, jamendoClientId = "") {
  if (!jamendoClientId) return [];
  const url = new URL("https://api.jamendo.com/v3.0/tracks/");
  url.searchParams.set("client_id", jamendoClientId);
  url.searchParams.set("format", "json");
  url.searchParams.set("search", query);
  url.searchParams.set("limit", String(limit));
  url.searchParams.set("audioformat", "mp32");
  const payload = await fetchJsonWithTimeout(url.toString(), signal, 8000);
  const results = Array.isArray(payload?.results) ? payload.results : [];
  return results
    .map((item, idx) => {
      const streamUrl = safeExternalUrl(item?.audio);
      if (!streamUrl) return null;
      const durationSeconds = Number(item.duration) || NaN;
      return {
        id: `jamendo-${item.id}`,
        title: item.name || "Untitled track",
        artist: item.artist_name || "Jamendo Artist",
        album: item.album_name || "Jamendo",
        durationSeconds,
        duration: Number.isFinite(durationSeconds) ? formatDuration(durationSeconds) : "--:--",
        streamUrl,
        artworkUrl: safeExternalUrl(item.image),
        color: spotubeTrackColors[idx % spotubeTrackColors.length],
        symbol: "◎",
        provider: "Jamendo",
        providerId: "jamendo",
        streamKind: "Full track",
        sourceUrl: safeExternalUrl(item.shareurl),
        rightsHolder: item.artist_name || null,
        licenseName: safeExternalUrl(item.license_ccurl) ? "Creative Commons (Jamendo)" : "Jamendo Streaming",
        redistributionAllowed: null
      };
    })
    .filter(Boolean);
}

export async function searchCatalogTracks(query, limit = 10, signal, storeCode = "") {
  const countryParam = storeCode ? `&country=${encodeURIComponent(storeCode)}` : "";
  const url = `https://itunes.apple.com/search?term=${encodeURIComponent(query)}&entity=song${countryParam}&limit=${limit}`;
  const payload = await fetchJsonWithTimeout(url, signal, 4500);
  return (Array.isArray(payload?.results) ? payload.results : [])
    .map((item, idx) => normalizeCatalogTrack(item, idx))
    .filter(Boolean);
}

export async function searchBridgeTracks(query, limit = 12, signal, bridgeUrl = "") {
  const baseUrl = safeExternalUrl(bridgeUrl, true);
  if (!baseUrl) return [];
  const url = new URL("search", baseUrl.endsWith("/") ? baseUrl : `${baseUrl}/`);
  url.searchParams.set("q", query);
  url.searchParams.set("limit", String(limit));
  const payload = await fetchJsonWithTimeout(url.toString(), signal, 6000);
  const list = Array.isArray(payload?.tracks) ? payload.tracks : (Array.isArray(payload?.data) ? payload.data : []);
  return list
    .map((item, idx) => {
      const streamUrl = safeExternalUrl(item.streamUrl || item.url, true);
      if (!streamUrl) return null;
      return {
        id: String(item.id || `${item.title}-${idx}`),
        title: item.title || "Untitled track",
        artist: item.artist || "Unknown artist",
        album: item.album || "Spotube Bridge",
        durationSeconds: Number(item.durationSeconds) || NaN,
        duration: item.duration || (Number.isFinite(Number(item.durationSeconds)) ? formatDuration(Number(item.durationSeconds)) : "--:--"),
        streamUrl,
        artworkUrl: safeExternalUrl(item.artworkUrl, true),
        color: spotubeTrackColors[idx % spotubeTrackColors.length],
        symbol: "◎",
        provider: "Spotube · Bridge",
        providerId: "spotube",
        streamKind: item.streamKind || "Bridge stream",
        sourceUrl: safeExternalUrl(item.sourceUrl, true),
        rightsHolder: item.artist || null,
        licenseName: "Local Spotube Bridge",
        redistributionAllowed: null
      };
    })
    .filter(Boolean);
}

export async function searchOpenRadioStations(query, limit = 8, signal) {
  const cleanQuery = String(query || "").trim();
  if (!cleanQuery) return [];
  const fetchStations = async (paramKey) => {
    for (const mirror of RADIO_BROWSER_MIRRORS) {
      if (isHostCoolingDown(mirror)) continue;
      const url = `${mirror}/json/stations/search?${paramKey}=${encodeURIComponent(cleanQuery)}&limit=${limit * 2}&hidebroken=true&order=votes&reverse=true`;
      try {
        const list = await fetchJsonWithTimeout(url, signal, 5000);
        if (Array.isArray(list)) return list;
      } catch (err) {
        if (err?.name === "AbortError") throw err;
        markHostCooldown(mirror, 60000);
      }
    }
    return [];
  };
  let stations = await fetchStations("name");
  if (stations.length < 3) {
    const tagStations = await fetchStations("tag");
    const seenIds = new Set(stations.map((s) => s?.stationuuid).filter(Boolean));
    for (const st of tagStations) {
      if (st?.stationuuid && !seenIds.has(st.stationuuid)) {
        seenIds.add(st.stationuuid);
        stations.push(st);
      }
    }
  }
  return stations
    .map((station, idx) => {
      const streamUrl = safeExternalUrl(station?.url_resolved || station?.url);
      if (!streamUrl || station?.lastcheckok === 0) return null;
      const tags = String(station?.tags || "")
        .split(",")
        .map((t) => t.trim())
        .filter(Boolean)
        .slice(0, 2)
        .join(" · ");
      const country = String(station?.countrycode || station?.country || "").trim();
      const subtitle = [country, tags].filter(Boolean).join(" · ") || "Live Internet Radio";
      const codec = [station?.codec, station?.bitrate ? `${station.bitrate}kbps` : ""].filter(Boolean).join(" ");
      return {
        id: `radio-${station.stationuuid || idx}`,
        title: String(station.name || "Open Radio Station").trim(),
        artist: subtitle,
        album: codec ? `Open Radio · ${codec}` : "Live Radio Stream",
        durationSeconds: NaN,
        duration: "LIVE",
        isLive: true,
        streamUrl,
        artworkUrl: safeExternalUrl(station.favicon),
        color: spotubeTrackColors[idx % spotubeTrackColors.length],
        symbol: "◐",
        provider: "Open Radio",
        providerId: "radio",
        streamKind: "Open Radio · LIVE",
        sourceUrl: safeExternalUrl(station.homepage) || streamUrl,
        rightsHolder: String(station.name || "Community Radio").trim(),
        licenseName: "Public Open Web Radio Stream (Radio Browser)",
        redistributionAllowed: null
      };
    })
    .filter(Boolean)
    .slice(0, limit);
}

export async function searchPodcastTracks(query, limit = 8, signal, storeCode = "") {
  const cleanQuery = String(query || "").trim();
  if (!cleanQuery) return [];
  const countryParam = storeCode ? `&country=${encodeURIComponent(storeCode)}` : "";
  const url = `https://itunes.apple.com/search?term=${encodeURIComponent(cleanQuery)}&media=podcast&entity=podcastEpisode${countryParam}&limit=${limit}`;
  const payload = await fetchJsonWithTimeout(url, signal, 4500);
  const results = Array.isArray(payload?.results) ? payload.results : [];
  return results
    .map((item, idx) => {
      const streamUrl = safeExternalUrl(item?.episodeUrl || item?.previewUrl);
      if (!streamUrl) return null;
      const durationSeconds = Number.isFinite(item?.trackTimeMillis) ? Math.round(item.trackTimeMillis / 1000) : NaN;
      const artworkUrl = safeExternalUrl(item?.artworkUrl600 || item?.artworkUrl160 || item?.artworkUrl60);
      return {
        id: `podcast-${item.trackId || idx}`,
        title: item.trackName || "Podcast Episode",
        artist: item.collectionName || "Open Podcast",
        album: "Open Podcasts",
        durationSeconds,
        duration: Number.isFinite(durationSeconds) ? formatDuration(durationSeconds) : "Episode",
        streamUrl,
        artworkUrl,
        color: spotubeTrackColors[idx % spotubeTrackColors.length],
        symbol: "🎙",
        provider: "Open Podcasts",
        providerId: "podcasts",
        streamKind: "Podcast",
        sourceUrl: safeExternalUrl(item.trackViewUrl || item.collectionViewUrl) || streamUrl,
        rightsHolder: item.collectionName || null,
        licenseName: "Open Podcast RSS Audio Feed",
        redistributionAllowed: null
      };
    })
    .filter(Boolean)
    .slice(0, limit);
}

export async function searchMusicBrainzTracks(query, limit = 8, signal) {
  const cleanQuery = String(query || "").trim();
  if (!cleanQuery || isHostCoolingDown("musicbrainz.org")) return [];
  const url = `https://musicbrainz.org/ws/2/recording/?query=${encodeURIComponent(cleanQuery)}&fmt=json&limit=${limit}`;
  let payload = null;
  try {
    payload = await fetchJsonWithTimeout(url, signal, 4500);
  } catch (err) {
    if (err?.name === "AbortError") throw err;
    markHostCooldown("musicbrainz.org", 45000);
    return [];
  }
  const recordings = Array.isArray(payload?.recordings) ? payload.recordings : [];
  return recordings
    .map((rec, idx) => {
      if (!rec?.id || !rec?.title) return null;
      const credits = Array.isArray(rec["artist-credit"])
        ? rec["artist-credit"].map((c) => `${c?.name || c?.artist?.name || ""}${c?.joinphrase || ""}`).join("").trim()
        : "";
      const artist = credits || "Unknown artist";
      const firstRelease = Array.isArray(rec.releases) && rec.releases.length ? rec.releases[0] : null;
      const album = firstRelease?.title || "MusicBrainz Release";
      const releaseId = firstRelease?.id || "";
      const durationSeconds = Number.isFinite(rec.length) ? Math.round(rec.length / 1000) : NaN;
      const tags = Array.isArray(rec.tags)
        ? rec.tags.slice(0, 2).map((t) => t?.name).filter(Boolean).join(" · ")
        : "";
      return {
        id: `mb-${rec.id}`,
        title: rec.title,
        artist,
        album: tags ? `${album} · ${tags}` : album,
        durationSeconds,
        duration: Number.isFinite(durationSeconds) ? formatDuration(durationSeconds) : "--:--",
        streamUrl: null,
        needsStreamResolve: true,
        artworkUrl: releaseId ? `https://coverartarchive.org/release/${encodeURIComponent(releaseId)}/front-250` : null,
        color: spotubeTrackColors[idx % spotubeTrackColors.length],
        symbol: "◈",
        provider: "MusicBrainz",
        providerId: "musicbrainz",
        streamKind: "MusicBrainz",
        sourceUrl: `https://musicbrainz.org/recording/${encodeURIComponent(rec.id)}`,
        rightsHolder: artist,
        licenseName: "MusicBrainz Open Encyclopedia (Streams resolved on play)",
        redistributionAllowed: null
      };
    })
    .filter(Boolean);
}

export const PIPED_SEARCH_MIRRORS = [
  "https://api.piped.private.coffee",
  "https://pipedapi.kavin.rocks",
  "https://pipedapi.adminforge.de",
  "https://pipedapi.leptons.xyz"
];

export function extractYoutubeVideoId(urlOrId) {
  const raw = String(urlOrId || "").trim();
  if (/^[A-Za-z0-9_-]{11}$/.test(raw)) return raw;
  const watchMatch = raw.match(/[?&]v=([A-Za-z0-9_-]{11})/);
  if (watchMatch) return watchMatch[1];
  const shortMatch = raw.match(/\/(?:shorts|embed|live)\/([A-Za-z0-9_-]{11})/);
  return shortMatch ? shortMatch[1] : "";
}

export function normalizePipedVideoItem(item) {
  const videoId = extractYoutubeVideoId(item?.url || item?.videoId);
  if (!videoId || item?.isShort === true) return null;
  const channelPath = String(item?.uploaderUrl || "");
  const channelMatch = channelPath.match(/\/channel\/([A-Za-z0-9_-]+)/);
  const channelId = channelMatch ? channelMatch[1] : null;
  const durationSec = Number(item?.duration);
  return {
    id: videoId,
    videoId,
    kind: "youtube",
    title: item?.title || "YouTube video",
    artist: item?.uploaderName || "YouTube",
    channel: item?.uploaderName || "YouTube",
    channelId,
    channelUrl: channelId ? `https://www.youtube.com/channel/${channelId}` : null,
    album: "YouTube Music",
    duration: Number.isFinite(durationSec) && durationSec > 0 ? formatDuration(durationSec) : "Video",
    artworkUrl: `https://i.ytimg.com/vi/${videoId}/hqdefault.jpg`,
    color: "linear-gradient(140deg,#2c1e1e,#1f2321 55%,#121312)",
    symbol: "▶",
    provider: "YouTube",
    providerId: "youtube",
    streamKind: "YouTube · Public",
    sourceUrl: `https://www.youtube.com/watch?v=${videoId}`,
    embeddable: true,
    redistributionAllowed: null
  };
}

/**
 * Fetches YouTube search results via CORS-enabled Piped public instances for static hosts (e.g. GitHub Pages).
 */
export async function searchYoutubeViaPublicMirrors(query, limit = 8, signal) {
  const cleanQuery = String(query || "").trim();
  if (!cleanQuery) return [];
  for (const host of PIPED_SEARCH_MIRRORS) {
    if (isHostCoolingDown(host)) continue;
    try {
      const payload = await fetchJsonWithTimeout(
        `${host}/search?q=${encodeURIComponent(cleanQuery)}&filter=videos`,
        signal,
        5000
      );
      const items = (Array.isArray(payload?.items) ? payload.items : [])
        .map(normalizePipedVideoItem)
        .filter(Boolean)
        .slice(0, limit);
      if (items.length) return items;
    } catch (error) {
      if (error?.name === "AbortError") throw error;
      markHostCooldown(host, 60000);
    }
  }
  return [];
}
