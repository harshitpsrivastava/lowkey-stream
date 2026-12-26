import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import vm from "node:vm";

import {
  APP_VERSION,
  PLAYLIST_MOOD_PRESETS,
  SEARCH_PLATFORMS,
  THEME_ORDER,
  THEME_PRESETS,
  regionalPresetCatalog
} from "../src/config.js";
import {
  buildClientSearchRecommendationPlaylist,
  deriveCollageSearchQuery,
  escapeHtml,
  extractUniqueCollageUrls,
  formatBytes,
  formatDuration,
  hasLocalPythonBackend,
  interleaveSearchBuckets,
  isHostCoolingDown,
  isSingleMusicTrack,
  isTrackPreviewOnly,
  markHostCooldown,
  parseGitHubLatestApkRelease,
  parseRemoteWebVersion,
  compareVersionNumbers,
  resetHostCooldowns,
  resolveGreetingSlotForHour,
  safeExternalUrl,
  safeStorageSet
} from "../src/utils.js";
import {
  extractYoutubeVideoId,
  normalizeAudiusTrack,
  normalizeCatalogTrack,
  normalizePipedVideoItem
} from "../src/providers.js";

test("service worker blocks common ad and tracker hosts without blocking music providers", () => {
  const serviceWorkerSource = readFileSync(new URL("../service-worker.js", import.meta.url), "utf8");
  const context = {
    URL,
    self: {
      location: { origin: "http://localhost" },
      addEventListener() {}
    }
  };
  vm.runInNewContext(serviceWorkerSource, context);

  const isBlocked = (url) => context.isBlockedTrackingRequest({ url });
  assert.equal(isBlocked("https://ads.example.doubleclick.net/banner.js"), true);
  assert.equal(isBlocked("https://www.facebook.com/tr?id=123"), true);
  assert.equal(isBlocked("https://api.audius.co/v1/tracks/search"), false);
  assert.equal(isBlocked("https://accounts.google.com/gsi/client"), false);
});

test("SEARCH_PLATFORMS and THEME_PRESETS integrity", () => {
  const ids = SEARCH_PLATFORMS.map((p) => p.id);
  assert.equal(new Set(ids).size, ids.length);
  for (const required of ["spotube", "audius", "archive", "radio", "podcasts", "musicbrainz", "catalog", "jamendo", "youtube", "local"]) {
    assert.ok(ids.includes(required), `missing platform ${required}`);
  }
  assert.match(APP_VERSION, /^v\d+$/);
  for (const id of THEME_ORDER) {
    assert.ok(THEME_PRESETS[id], `missing theme preset ${id}`);
  }
  assert.ok(PLAYLIST_MOOD_PRESETS["2000s"]);
  assert.ok(PLAYLIST_MOOD_PRESETS.romantic);
});

test("escapeHtml, formatDuration, and formatBytes", () => {
  assert.equal(escapeHtml(`<b class="x">'hi'</b>`), "&lt;b class=&quot;x&quot;&gt;&#39;hi&#39;&lt;/b&gt;");
  assert.equal(formatDuration(205), "3:25");
  assert.equal(formatDuration(NaN), "--:--");
  assert.equal(formatBytes(512000), "500 KB");
  assert.equal(formatBytes(3 * 1024 * 1024), "3.0 MB");
});

test("safeExternalUrl blocks unsafe schemes and credentials", () => {
  assert.equal(safeExternalUrl("javascript:alert(1)"), null);
  assert.equal(safeExternalUrl("https://user:pass@example.com/a.mp3"), null);
  assert.equal(safeExternalUrl("http://example.com/stream.mp3"), null);
  assert.equal(safeExternalUrl("https://example.com/stream.mp3"), "https://example.com/stream.mp3");
  assert.equal(safeExternalUrl("http://127.0.0.1:4300/search", true), "http://127.0.0.1:4300/search");
});

test("isTrackPreviewOnly flags 30-second catalog previews only", () => {
  assert.equal(isTrackPreviewOnly({ providerId: "catalog", streamKind: "30s preview", durationSeconds: 29 }), true);
  assert.equal(isTrackPreviewOnly({ providerId: "catalog", durationSeconds: 30 }), true);
  assert.equal(isTrackPreviewOnly({ providerId: "audius", streamKind: "Full track", durationSeconds: 220 }), false);
  assert.equal(isTrackPreviewOnly({ providerId: "radio", isLive: true, streamKind: "Open Radio · LIVE" }), false);
  assert.equal(isTrackPreviewOnly({ kind: "youtube", providerId: "youtube", videoId: "abcdefghijk" }), false);
});

test("interleaveSearchBuckets round-robins and deduplicates across providers", () => {
  const mixed = interleaveSearchBuckets([
    [
      { id: "y1", kind: "youtube", videoId: "vid11111111", title: "Song A" },
      { id: "y2", kind: "youtube", videoId: "vid11111111", title: "Song A duplicate" },
      { id: "y3", kind: "youtube", videoId: "vid22222222", title: "Song B" }
    ],
    [
      { id: "a1", providerId: "audius", title: "Track 1" },
      { id: "a2", providerId: "audius", title: "Track 2" }
    ]
  ], 10);

  assert.deepEqual(
    mixed.map((x) => x.videoId || x.id),
    ["vid11111111", "a1", "a2", "vid22222222"]
  );
});

test("deriveCollageSearchQuery & extractUniqueCollageUrls match mood and region", () => {
  const q2000s = deriveCollageSearchQuery({ name: "2000s nostalgia", mood: "auto" }, { location: "global" }, regionalPresetCatalog);
  assert.match(q2000s.toLowerCase(), /2000s/);

  const qRomIndia = deriveCollageSearchQuery({ name: "Romantic movies", mood: "romantic" }, { location: "IN" }, regionalPresetCatalog);
  assert.match(qRomIndia.toLowerCase(), /romantic movie/);
  assert.match(qRomIndia.toLowerCase(), /bollywood/);

  const tiles = extractUniqueCollageUrls([
    { album: "Album A", artworkUrl: "https://img.test/1/100x100bb.jpg" },
    { album: "Album A (Deluxe)", artworkUrl: "https://img.test/1b/100x100bb.jpg" },
    { album: "Album B", artworkUrl: "https://img.test/2/100x100bb.jpg" }
  ], 4);
  assert.equal(tiles.length, 4);
  assert.equal(tiles[0], "https://img.test/1/300x300bb.jpg");
  assert.equal(tiles[1], "https://img.test/2/300x300bb.jpg");
});

test("host cooldown tracking and provider normalization", () => {
  resetHostCooldowns();
  assert.equal(isHostCoolingDown("musicbrainz.org"), false);
  markHostCooldown("musicbrainz.org", 5000);
  assert.equal(isHostCoolingDown("musicbrainz.org"), true);
  resetHostCooldowns();

  const audius = normalizeAudiusTrack({
    id: "99",
    title: "Night Drive",
    duration: 185,
    user: { name: "Artist X" },
    artwork: { "480x480": "https://img.test/audius.jpg" }
  });
  assert.equal(audius.providerId, "audius");
  assert.equal(audius.duration, "3:05");

  const cat = normalizeCatalogTrack({
    trackId: 42,
    trackName: "Kesariya",
    artistName: "Arijit Singh",
    collectionName: "Brahmastra",
    previewUrl: "https://audio.test/p.m4a",
    artworkUrl100: "https://img.test/100x100bb.jpg",
    trackTimeMillis: 268000
  });
  assert.equal(cat.providerId, "catalog");
  assert.equal(cat.streamKind, "30s preview");
  assert.equal(isTrackPreviewOnly(cat), true);
});

test("safeStorageSet evicts disposable cache keys on quota overflow", () => {
  const store = new Map([["lowkey-playlist-collages-v1", "huge-cache"]]);
  const quotaStorage = {
    setItem(key, val) {
      if (store.has("lowkey-playlist-collages-v1") && key !== "lowkey-playlist-collages-v1") {
        throw new Error("QuotaExceededError");
      }
      store.set(key, val);
    },
    removeItem(key) {
      store.delete(key);
    }
  };
  const ok = safeStorageSet("lowkey-profile-name-v1", "Sam", ["lowkey-playlist-collages-v1"], quotaStorage);
  assert.equal(ok, true);
  assert.equal(store.get("lowkey-profile-name-v1"), "Sam");
  assert.equal(store.has("lowkey-playlist-collages-v1"), false);
});

test("resolveGreetingSlotForHour strictly enforces Morning/Afternoon/Evening/Night bounds", () => {
  for (let h = 4; h <= 11; h += 1) {
    assert.equal(resolveGreetingSlotForHour(h).period, "Good Morning", `hour ${h}`);
  }
  for (let h = 12; h <= 15; h += 1) {
    assert.equal(resolveGreetingSlotForHour(h).period, "Good Afternoon", `hour ${h}`);
  }
  for (let h = 16; h <= 21; h += 1) {
    assert.equal(resolveGreetingSlotForHour(h).period, "Good Evening", `hour ${h}`);
  }
  for (const h of [22, 23, 0, 1, 2, 3]) {
    assert.equal(resolveGreetingSlotForHour(h).period, "Night Vibes", `hour ${h}`);
  }
});

test("hasLocalPythonBackend distinguishes github.io, ?static=1, and file:// from Python hosts", () => {
  assert.equal(hasLocalPythonBackend({ protocol: "https:", hostname: "harshitpsrivastava.github.io" }), false);
  assert.equal(hasLocalPythonBackend({ protocol: "http:", hostname: "127.0.0.1", search: "?static=1" }), false);
  assert.equal(hasLocalPythonBackend({ protocol: "file:", hostname: "" }), false);
  assert.equal(hasLocalPythonBackend({ protocol: "http:", hostname: "127.0.0.1" }), true);
  assert.equal(hasLocalPythonBackend({ protocol: "http:", hostname: "192.168.1.25" }), true);
});

test("extractYoutubeVideoId & normalizePipedVideoItem support static YouTube mirror search", () => {
  assert.equal(extractYoutubeVideoId("/watch?v=BddP6PYo2gs"), "BddP6PYo2gs");
  assert.equal(extractYoutubeVideoId("https://www.youtube.com/shorts/abcDEF12345"), "abcDEF12345");
  assert.equal(normalizePipedVideoItem({ url: "/shorts/abcDEF12345", isShort: true }), null);

  const normalized = normalizePipedVideoItem({
    url: "/watch?v=BddP6PYo2gs",
    title: "Kesariya",
    uploaderName: "Sony Music India",
    uploaderUrl: "/channel/UC56gTxNs4f9xZ7Pa2i5xNzg",
    duration: 173,
    isShort: false
  });
  assert.equal(normalized.videoId, "BddP6PYo2gs");
  assert.equal(normalized.providerId, "youtube");
  assert.equal(normalized.duration, "2:53");
  assert.equal(normalized.channelUrl, "https://www.youtube.com/channel/UC56gTxNs4f9xZ7Pa2i5xNzg");
  assert.equal(normalized.artworkUrl, "https://i.ytimg.com/vi/BddP6PYo2gs/hqdefault.jpg");
});

test("isSingleMusicTrack rejects 30-40 minute mixes/jukeboxes and keeps individual songs", () => {
  assert.equal(isSingleMusicTrack({ title: "Kesariya - Official Audio", duration: "4:28" }), true);
  assert.equal(isSingleMusicTrack({ title: "Late Night Sukoon [30 Mins Deep Chill Mix]", duration: "29:41" }), false);
  assert.equal(isSingleMusicTrack({ title: "2000s Hindi Nonstop Jukebox", duration: "42:10" }), false);
  assert.equal(isSingleMusicTrack({ title: "Short Teaser", duration: "0:28" }), false);
});

test("buildClientSearchRecommendationPlaylist builds single-song YouTube seeds from recent searches", () => {
  assert.equal(buildClientSearchRecommendationPlaylist([]), null);
  const mix = buildClientSearchRecommendationPlaylist(["kesariya audio", "galsun"], { location: "IN" });
  assert.equal(mix.id, "search-based-for-you");
  assert.match(mix.name, /For Your Searches/i);
  assert.ok(mix.seedQueries.length >= 3 && mix.seedQueries.length <= 4);
  assert.ok(mix.seedQueries.some((q) => /kesariya/i.test(q)));
  assert.ok(mix.seedQueries.some((q) => /galsun/i.test(q)));
});

test("GitHub update helpers parse versions, compare semver/v-tags, and pick APK assets", () => {
  assert.equal(parseRemoteWebVersion('export const APP_VERSION = "v119";'), "v119");
  assert.equal(parseRemoteWebVersion("const x = 1;"), null);
  assert.equal(compareVersionNumbers("v118", "v117"), 1);
  assert.equal(compareVersionNumbers("v118", "v118"), 0);
  assert.equal(compareVersionNumbers("v1.2.1", "1.2.0"), 1);
  assert.equal(compareVersionNumbers("v1.1.0", "1.2.0"), -1);

  const rel = parseGitHubLatestApkRelease([
    { tag_name: "v9.9.9", draft: true, assets: [] },
    {
      tag_name: "v1.3.0",
      name: "Lowkey v1.3.0",
      draft: false,
      prerelease: true,
      html_url: "https://github.com/harshitpsrivastava/lowkey-stream/releases/tag/v1.3.0",
      assets: [
        { name: "app-debug.apk", size: 9000000, browser_download_url: "https://github.com/harshitpsrivastava/lowkey-stream/releases/download/v1.3.0/app-debug.apk" }
      ]
    }
  ]);
  assert.equal(rel.tagName, "v1.3.0");
  assert.equal(rel.apkName, "app-debug.apk");
  assert.match(rel.apkUrl, /app-debug\.apk$/);
});
