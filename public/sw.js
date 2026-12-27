// Service worker mínimo: solo cachea la "carcasa" de la app para que sea instalable.
// Los datos (notas, imágenes, PDF) siempre van directos a la red, nunca a esta caché.
const CACHE = "notas-shell-v2";
const CARCASA = ["./", "./index.html", "./manifest.webmanifest", "./icon-192.png", "./icon-512.png"];

self.addEventListener("install", event => {
  event.waitUntil(caches.open(CACHE).then(c => c.addAll(CARCASA)));
  self.skipWaiting();
});

self.addEventListener("activate", event => {
  event.waitUntil(
    caches.keys().then(claves => Promise.all(claves.filter(k => k !== CACHE).map(k => caches.delete(k)))),
  );
  self.clients.claim();
});

self.addEventListener("fetch", event => {
  const url = new URL(event.request.url);
  if (event.request.method !== "GET" || url.pathname.includes("/api/")) return; // datos: siempre a la red
  event.respondWith(
    fetch(event.request)
      .then(respuesta => {
        const copia = respuesta.clone();
        caches.open(CACHE).then(c => c.put(event.request, copia));
        return respuesta;
      })
      .catch(() => caches.match(event.request)),
  );
});
