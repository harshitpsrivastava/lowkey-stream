const CACHE_NAME = "lowkey-shell-v120";
const APP_SHELL = [
  "./",
  "./index.html",
  "./styles.css?v=120",
  "./app.js?v=120",
  "./src/config.js?v=120",
  "./src/utils.js?v=120",
  "./src/providers.js?v=120",
  "./manifest.webmanifest",
  "./app-icon.svg"
];
const TRACKER_HOSTS = [
  "doubleclick.net",
  "googlesyndication.com",
  "googleadservices.com",
  "google-analytics.com",
  "googletagmanager.com",
  "adservice.google.com",
  "connect.facebook.net",
  "analytics.tiktok.com",
  "bat.bing.com",
  "clarity.ms",
  "hotjar.com",
  "segment.io"
];

function isBlockedTrackingRequest(request) {
  const url = new URL(request.url);
  const hostname = url.hostname.toLowerCase();
  return TRACKER_HOSTS.some((domain) => hostname === domain || hostname.endsWith(`.${domain}`))
    || (hostname === "www.facebook.com" && (url.pathname === "/tr" || url.pathname.startsWith("/tr/")));
}

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME)
      .then((cache) => cache.addAll(APP_SHELL))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys()
      .then((cacheNames) => Promise.all(
        cacheNames
          .filter((cacheName) => cacheName !== CACHE_NAME)
          .map((cacheName) => caches.delete(cacheName))
      ))
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  const url = new URL(request.url);

  if (isBlockedTrackingRequest(request)) {
    event.respondWith(new Response(null, { status: 204 }));
    return;
  }

  if (request.method !== "GET" || url.origin !== self.location.origin) return;

  if (url.pathname.startsWith("/api/")) {
    event.respondWith(fetch(request, { cache: "no-store" }));
    return;
  }

  const isStaticAsset = url.search.includes("v=")
    || /\.(css|js|svg|png|webp|webmanifest)$/i.test(url.pathname);

  if (isStaticAsset) {
    event.respondWith(
      caches.open(CACHE_NAME).then((cache) => cache.match(request).then((cached) => {
        const networkFetch = fetch(request)
          .then((response) => {
            if (response && response.ok) {
              cache.put(request, response.clone());
            }
            return response;
          })
          .catch(() => cached);
        return cached || networkFetch;
      }))
    );
    return;
  }

  event.respondWith(
    fetch(request, { cache: "no-store" })
      .then((networkResponse) => {
        if (networkResponse && networkResponse.ok) {
          const responseClone = networkResponse.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(request, responseClone));
        }
        return networkResponse;
      })
      .catch(() => caches.match(request).then((cached) => (
        cached || (request.mode === "navigate" ? caches.match("./index.html") : Response.error())
      )))
  );
});
