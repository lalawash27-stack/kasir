// Lala Wash - Kasir : cache offline sederhana
// PENTING: versi CACHE dinaikkan (v1 -> v2) supaya begitu sw.js baru ini
// ter-install, cache lama (yg mungkin masih berisi index.html versi lawas
// dari kunjungan2 sebelumnya) langsung DIBUANG oleh 'activate' di bawah -
// jadi user yg sudah pernah buka aplikasi ini TIDAK nyangkut selamanya di
// versi lama walau sudah update ke file terbaru berkali-kali.
const CACHE = 'lalawash-v2';
const ASSETS = ['./', './index.html', './manifest.json', './icon-192.png', './icon-512.png'];

self.addEventListener('install', e=>{
  e.waitUntil(caches.open(CACHE).then(c=>c.addAll(ASSETS)).catch(()=>{}));
  self.skipWaiting();
});

self.addEventListener('activate', e=>{
  e.waitUntil(
    caches.keys().then(keys=>Promise.all(keys.filter(k=>k!==CACHE).map(k=>caches.delete(k))))
  );
  self.clients.claim();
});

// STRATEGI DIUBAH: dulu "cache dulu, baru update diam2 di belakang layar utk
// kunjungan BERIKUTNYA" (stale-while-revalidate) - efeknya user SELALU
// ketinggalan 1 versi drpd file yang sebenarnya ada sekarang, bahkan reload
// manual pun tetap disodori cache lama. Sekarang jadi NETWORK-FIRST: kalau
// ada koneksi, SELALU pakai file terbaru dari server/disk (baru cache-nya
// diperbarui utk cadangan) - cache HANYA dipakai sbg fallback kalau benar2
// tidak ada koneksi (mati internet), yang memang tujuan awal fitur "bisa
// dipakai walau internet mati" ini dibuat.
self.addEventListener('fetch', e=>{
  if(e.request.method !== 'GET') return; // biarkan POST ke api.php lewat apa adanya
  e.respondWith(
    fetch(e.request).then(res=>{
      if(res && res.status===200 && e.request.url.startsWith(self.location.origin)){
        const copy = res.clone();
        caches.open(CACHE).then(c=>c.put(e.request, copy));
      }
      return res;
    }).catch(()=> caches.match(e.request))
  );
});
