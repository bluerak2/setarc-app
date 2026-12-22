// build 2026-12-22 · RAKFIT 1.0.14 (락핏) — 루틴 편집 시트 상단 컴팩트화(이름 전폭 1줄 · 순서 Day 칩 가로 1줄 스크롤 · 힌트) · 성별·단백질 기준 칩 컴팩트화 · 배지 한 줄 고정 · Good Lock 유리 대응 투명 앱 아이콘 · 5열 세트 행 · 컬러 RIR 바텀시트 · 핵심 23종 AI 3초 루프 영상 · 내 식단 · dark charcoal + blue default · red art · evidence · posture
const CACHE_NAME = 'rakfit-v1.0.14';
const ASSETS = ['./', './index.html', './manifest.json', './icon-180.png', './icon-192-v14.png', './icon-512-v14.png'];

self.addEventListener('install', e => {
  e.waitUntil(
    caches.open(CACHE_NAME)
      .then(c => Promise.all(ASSETS.map(url =>
        fetch(url, { cache: 'no-store' })
          .then(res => res.ok ? c.put(url, res.clone()) : null)
          .catch(() => null)
      )))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', e => {
  e.waitUntil(
    caches.keys()
      .then(ks => Promise.all(ks.filter(k => k !== CACHE_NAME).map(k => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', e => {
  if (e.request.method !== 'GET') return;
  const reqUrl = new URL(e.request.url);
  if (reqUrl.origin !== self.location.origin) return;
  const isDoc = e.request.mode === 'navigate' || e.request.destination === 'document' || reqUrl.pathname.endsWith('/') || reqUrl.pathname.endsWith('/index.html');
  if (isDoc) {
    e.respondWith(
      fetch(new Request(e.request.url, { cache: 'no-store' }))
        .then(r => {
          if (r && r.ok) {
            const cl = r.clone();
            caches.open(CACHE_NAME).then(c => c.put('./index.html', cl));
          }
          return r;
        })
        .catch(() => caches.match('./index.html').then(r => r || caches.match('./')))
    );
    return;
  }
  e.respondWith(
    caches.match(e.request).then(cached => cached || fetch(e.request).then(r => {
      if (r && r.ok) {
        const cl = r.clone();
        caches.open(CACHE_NAME).then(c => c.put(e.request, cl));
      }
      return r;
    }))
  );
});

let swRestTimer = null;
let swPre10Timer = null;

function hasVisibleClient() {
  return self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(list =>
    list.some(c => c.visibilityState === 'visible')
  ).catch(() => false);
}

function clearSwRestTimers() {
  if (swRestTimer) { clearTimeout(swRestTimer); swRestTimer = null; }
  if (swPre10Timer) { clearTimeout(swPre10Timer); swPre10Timer = null; }
}

self.addEventListener('message', e => {
  const data = e.data || {};
  if (data.type === 'SKIP_WAITING') {
    self.skipWaiting();
    return;
  }
  if (data.type === 'SCHEDULE_REST') {
    clearSwRestTimers();
    const alertMode = data.alertMode || 'both';
    if (alertMode === 'mute') return;
    const silentFlag = alertMode !== 'both';
    const endTime = Number(data.endTime) || 0;
    const delay = Math.max(0, endTime - Date.now());

    if (data.preWarn10 && delay > 11000) {
      const delay10 = Math.max(0, endTime - 10000 - Date.now());
      swPre10Timer = setTimeout(() => {
        hasVisibleClient().then(vis => {
          if (vis) return;
          return self.registration.showNotification('RAKFIT · 휴식 10초 전', {
            body: data.preBody || '10초 뒤 휴식이 종료됩니다. 다음 세트를 준비하세요!',
            icon: './icon-192-v14.png',
            badge: './badge-96.png',
            vibrate: [200],
            tag: 'setarc-rest-10s',
            renotify: true,
            requireInteraction: false,
            silent: silentFlag
          });
        }).catch(() => {});
        swPre10Timer = null;
      }, delay10);
    }

    swRestTimer = setTimeout(() => {
      self.registration.getNotifications({ tag: 'setarc-rest-10s' })
        .then(ns => ns.forEach(n => n.close()))
        .catch(() => {});
      self.registration.showNotification('RAKFIT · 휴식 완료!', {
        body: data.body || '휴식이 끝났습니다. 다음 세트를 시작하세요!',
        icon: './icon-192-v14.png',
        badge: './badge-96.png',
        vibrate: [250, 90, 250, 90, 380],
        tag: 'setarc-rest-done',
        renotify: true,
        requireInteraction: true,
        silent: silentFlag
      }).catch(() => {});
      swRestTimer = null;
    }, delay);
  } else if (data.type === 'CANCEL_REST') {
    clearSwRestTimers();
    self.registration.getNotifications({ tag: 'setarc-rest-10s' })
      .then(ns => ns.forEach(n => n.close()))
      .catch(() => {});
  } else if (data.type === 'NOTIFY_NOW') {
    const alertMode = data.alertMode || 'both';
    if (alertMode === 'mute') return;
    self.registration.showNotification(data.title || 'RAKFIT · 휴식 완료!', {
      body: data.body || '다음 세트를 시작하세요!',
      icon: './icon-192-v14.png',
      badge: './badge-96.png',
      vibrate: Array.isArray(data.vibrate) ? data.vibrate : [250, 90, 250, 90, 380],
      tag: data.tag || 'setarc-rest-done',
      renotify: true,
      requireInteraction: data.requireInteraction !== false,
      silent: alertMode !== 'both'
    }).catch(() => {});
  }
});

self.addEventListener('notificationclick', e => {
  e.notification.close();
  e.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(clientList => {
      for (const client of clientList) {
        if ('focus' in client) return client.focus();
      }
      if (self.clients.openWindow) return self.clients.openWindow('./');
    })
  );
});
