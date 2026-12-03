import { OCR_CACHE, OCR_FILES } from "./ocr-assets.js";

const SHELL_CACHE = "drishtiflow-shell-v1";
const SHELL = ["/", "/styles.css", "/app.js", "/voice.js", "/pcm-worklet.js", "/ocr-assets.js"];

self.addEventListener("install", event => {
  event.waitUntil(caches.open(SHELL_CACHE).then(cache => cache.addAll(SHELL)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(keys
    .filter(key => /^drishtiflow-(?:shell|ocr)-/.test(key) && ![SHELL_CACHE, OCR_CACHE].includes(key))
    .map(key => caches.delete(key)))).then(() => self.clients.claim()));
});
self.addEventListener("fetch", event => {
  const { request } = event;
  const { pathname, origin } = new URL(request.url);
  if (origin !== self.location.origin || request.method !== "GET") return;
  if (OCR_FILES.includes(pathname)) {
    event.respondWith(caches.open(OCR_CACHE).then(async cache => {
      const saved = await cache.match(request);
      if (saved) return saved;
      const response = await fetch(request);
      if (response.ok) await cache.put(request, response.clone());
      return response;
    }));
  } else if (SHELL.includes(pathname)) {
    event.respondWith(caches.open(SHELL_CACHE).then(async cache => {
      try {
        const response = await fetch(request);
        if (response.ok && !new URL(request.url).search) await cache.put(request, response.clone());
        return response;
      } catch {
        return await cache.match(pathname) || Response.error();
      }
    }));
  }
});
