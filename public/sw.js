// Offline support for Remora.
//
// This file used to cache `verses_100.json` and a lucide bundle from unpkg — assets
// from an earlier incarnation of the app, neither of which exists any more — and
// index.html actively unregistered every service worker on boot, so none of it ran.
// A daily-habit memorization app that cannot open a chapter on a plane, on a train, or
// in a dead zone is unusable in exactly the moments it is meant for.
//
// Two caches, two strategies, because the two kinds of content fail differently:
//
//   SHELL   the built app itself. Cache-first: the bundle is content-hashed, so a
//           cached hit is never stale, and this is what makes a cold offline launch
//           work at all.
//   CONTENT chapter text, cross-references and Strong's entries fetched from the
//           network. Stale-while-revalidate: serve what we have immediately, refresh
//           in the background. Scripture does not change, so a stale hit is correct.
//
// Chapter art (/chapters/**) and book covers (/books/**) are cached on first use
// rather than pre-cached: there are well over a thousand plates and pre-caching them
// would mean a very large download for images most readers will never open.

const VERSION = 'v11';
const SHELL_CACHE = `remora-shell-${VERSION}`;
const CONTENT_CACHE = `remora-content-${VERSION}`;
// Reviewed covers bypass old shell-cached copies while preserving offline text.
const BOOK_COVER_CACHE = 'remora-book-covers-v1';
// Keep updated Deuteronomy plates separate from previously cached artwork, without
// deleting offline Bible text or other books when the new artwork is published.
const DEUTERONOMY_ART_CACHE = 'remora-deuteronomy-art-v1';
// Genesis also has a newly approved image set; isolate it from older shell art.
const GENESIS_ART_CACHE = 'remora-genesis-art-v1';
// Exodus artwork is refreshed independently so other offline content is preserved.
const EXODUS_ART_CACHE = 'remora-exodus-art-v1';
const REVELATION_ART_CACHE = 'remora-revelation-art-v1';
const DANIEL_ART_CACHE = 'remora-daniel-art-v1';
const MATTHEW_ART_CACHE = 'remora-matthew-art-v1';
const MARK_ART_CACHE = 'remora-mark-art-v1';
const LUKE_ART_CACHE = 'remora-luke-art-v1';
const JOHN_ART_CACHE = 'remora-john-art-v1';
// Reviewed legacy artwork must bypass older copies in the shell cache.
const ART_JOB_CACHE = 'remora-job-art-v1';
const ART_EZEKIEL_CACHE = 'remora-ezekiel-art-v1';
const ART_ROMANS_CACHE = 'remora-romans-art-v1';
const ART_JEREMIAH_CACHE = 'remora-jeremiah-art-v1';
const ART_PSALMS_CACHE = 'remora-psalms-art-v1';
const ART_MALACHI_CACHE = 'remora-malachi-art-v1';
const ART_ISAIAH_CACHE = 'remora-isaiah-art-v1';
const ART_ZECHARIAH_CACHE = 'remora-zechariah-art-v1';
const ART_HAGGAI_CACHE = 'remora-haggai-art-v1';
const ART_ZEPHANIAH_CACHE = 'remora-zephaniah-art-v1';
const ART_HABAKKUK_CACHE = 'remora-habakkuk-art-v1';
const ART_NAHUM_CACHE = 'remora-nahum-art-v1';
const ART_MICAH_CACHE = 'remora-micah-art-v1';
const ART_JONAH_CACHE = 'remora-jonah-art-v1';
const ART_OBADIAH_CACHE = 'remora-obadiah-art-v1';
const ART_AMOS_CACHE = 'remora-amos-art-v1';
const ART_JOEL_CACHE = 'remora-joel-art-v1';
const ART_HOSEA_CACHE = 'remora-hosea-art-v1';
const ART_LAMENTATIONS_CACHE = 'remora-lamentations-art-v1';
const ART_SONGOFSOLOMON_CACHE = 'remora-songofsolomon-art-v1';
const ART_ECCLESIASTES_CACHE = 'remora-ecclesiastes-art-v1';
const ART_PROVERBS_CACHE = 'remora-proverbs-art-v1';
const ART_ESTHER_CACHE = 'remora-esther-art-v1';
const ART_NEHEMIAH_CACHE = 'remora-nehemiah-art-v1';
const ART_2CHRONICLES_CACHE = 'remora-2chronicles-art-v1';
const ART_EZRA_CACHE = 'remora-ezra-art-v1';
const ART_1CHRONICLES_CACHE = 'remora-1chronicles-art-v1';
const ART_2KINGS_CACHE = 'remora-2kings-art-v1';
const ART_1KINGS_CACHE = 'remora-1kings-art-v1';
const ART_2SAMUEL_CACHE = 'remora-2samuel-art-v1';
const ART_1SAMUEL_CACHE = 'remora-1samuel-art-v1';
const ART_RUTH_CACHE = 'remora-ruth-art-v1';
const ART_JUDGES_CACHE = 'remora-judges-art-v1';
const ART_JOSHUA_CACHE = 'remora-joshua-art-v1';
const ART_NUMBERS_CACHE = 'remora-numbers-art-v1';
const ART_LEVITICUS_CACHE = 'remora-leviticus-art-v1';
const ART_JUDE_CACHE = 'remora-jude-art-v1';
const ART_3JOHN_CACHE = 'remora-3john-art-v1';
const ART_2JOHN_CACHE = 'remora-2john-art-v1';
const ART_1JOHN_CACHE = 'remora-1john-art-v1';
const ART_2PETER_CACHE = 'remora-2peter-art-v1';
const ART_1PETER_CACHE = 'remora-1peter-art-v1';
const ART_JAMES_CACHE = 'remora-james-art-v1';
const ART_HEBREWS_CACHE = 'remora-hebrews-art-v1';
const ART_PHILEMON_CACHE = 'remora-philemon-art-v1';
const ART_TITUS_CACHE = 'remora-titus-art-v1';
const ART_2TIMOTHY_CACHE = 'remora-2timothy-art-v1';
const ART_1TIMOTHY_CACHE = 'remora-1timothy-art-v1';
const ART_2THESSALONIANS_CACHE = 'remora-2thessalonians-art-v1';
const ART_1THESSALONIANS_CACHE = 'remora-1thessalonians-art-v1';
const ART_COLOSSIANS_CACHE = 'remora-colossians-art-v1';
const ART_PHILIPPIANS_CACHE = 'remora-philippians-art-v1';
const ART_EPHESIANS_CACHE = 'remora-ephesians-art-v1';
const ART_GALATIANS_CACHE = 'remora-galatians-art-v1';
const ART_2CORINTHIANS_CACHE = 'remora-2corinthians-art-v1';
const ART_1CORINTHIANS_CACHE = 'remora-1corinthians-art-v1';
const ART_ACTS_CACHE = 'remora-acts-art-v1';

const SHELL_EXTRAS = ['./manifest.json', './icon.png', './favicon.svg'];

const CONTENT_HOSTS = ['bolls.life', 'bible-api.com'];

// Publish a new offline entry only after its hashed JS and CSS are available.
// An interrupted deploy must leave the previous working entry and its assets intact.
async function rememberShell(response) {
  if (!response.ok || response.redirected || !response.headers.get('content-type')?.includes('text/html')) return;
  const html = await response.clone().text();
  const refs = [...new Set([...html.matchAll(/(?:src|href)="(\/assets\/[^"]+)"/g)].map(m => m[1]))];
  if (!refs.some(ref => ref.endsWith('.js'))) return;
  const cache = await caches.open(SHELL_CACHE);
  const present = await Promise.all(refs.map(ref => cache.match(ref, MATCH_OPTS)));
  const missing = refs.filter((_, i) => !present[i]);
  if (missing.length) {
    await cache.addAll(missing);
  } else {
    const previous = await cache.match('./index.html', MATCH_OPTS);
    if (previous && await previous.text() === html) return;
  }
  await cache.put('./index.html', response.clone());
  await cache.put('./', response);
}

async function precacheShell() {
  const cache = await caches.open(SHELL_CACHE);
  // cache.add can reuse a still-fresh HTTP copy of the previous release. The old
  // bundle cannot render a new hash route such as #/saved after an offline restart.
  await Promise.allSettled([
    fetch('./', { cache: 'reload' }).then(rememberShell),
    ...SHELL_EXTRAS.map(url => cache.add(new Request(url, { cache: 'reload' }))),
  ]);
}

self.addEventListener('install', event => {
  event.waitUntil(precacheShell().then(() => self.skipWaiting()));
});

// Caches left behind by earlier versions of this worker, under names that don't match
// the current prefix. Without naming them explicitly they survive forever as orphaned
// storage — the v2 cache still held ~28 entries of a build that no longer exists.
const LEGACY_CACHES = ['bible-mem-cache-v1', 'bible-mem-cache-v2'];

self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys()
      .then(names => Promise.all(
        names
          .filter(n =>
            LEGACY_CACHES.includes(n) ||
            (n.startsWith('remora-') && n !== SHELL_CACHE && n !== CONTENT_CACHE && n !== BOOK_COVER_CACHE && n !== DEUTERONOMY_ART_CACHE && n !== GENESIS_ART_CACHE && n !== EXODUS_ART_CACHE && n !== REVELATION_ART_CACHE && n !== DANIEL_ART_CACHE && n !== MATTHEW_ART_CACHE && n !== MARK_ART_CACHE && n !== LUKE_ART_CACHE && n !== JOHN_ART_CACHE && n !== ART_JOB_CACHE && n !== ART_EZEKIEL_CACHE && n !== ART_ROMANS_CACHE && n !== ART_JEREMIAH_CACHE && n !== ART_PSALMS_CACHE && n !== ART_MALACHI_CACHE && n !== ART_ISAIAH_CACHE && n !== ART_ZECHARIAH_CACHE && n !== ART_HAGGAI_CACHE && n !== ART_ZEPHANIAH_CACHE && n !== ART_HABAKKUK_CACHE && n !== ART_NAHUM_CACHE && n !== ART_MICAH_CACHE && n !== ART_JONAH_CACHE && n !== ART_OBADIAH_CACHE && n !== ART_AMOS_CACHE && n !== ART_JOEL_CACHE && n !== ART_HOSEA_CACHE && n !== ART_LAMENTATIONS_CACHE && n !== ART_SONGOFSOLOMON_CACHE && n !== ART_ECCLESIASTES_CACHE && n !== ART_PROVERBS_CACHE && n !== ART_ESTHER_CACHE && n !== ART_NEHEMIAH_CACHE && n !== ART_2CHRONICLES_CACHE && n !== ART_EZRA_CACHE && n !== ART_1CHRONICLES_CACHE && n !== ART_2KINGS_CACHE && n !== ART_1KINGS_CACHE && n !== ART_2SAMUEL_CACHE && n !== ART_1SAMUEL_CACHE && n !== ART_RUTH_CACHE && n !== ART_JUDGES_CACHE && n !== ART_JOSHUA_CACHE && n !== ART_NUMBERS_CACHE && n !== ART_LEVITICUS_CACHE && n !== ART_JUDE_CACHE && n !== ART_3JOHN_CACHE && n !== ART_2JOHN_CACHE && n !== ART_1JOHN_CACHE && n !== ART_2PETER_CACHE && n !== ART_1PETER_CACHE && n !== ART_JAMES_CACHE && n !== ART_HEBREWS_CACHE && n !== ART_PHILEMON_CACHE && n !== ART_TITUS_CACHE && n !== ART_2TIMOTHY_CACHE && n !== ART_1TIMOTHY_CACHE && n !== ART_2THESSALONIANS_CACHE && n !== ART_1THESSALONIANS_CACHE && n !== ART_COLOSSIANS_CACHE && n !== ART_PHILIPPIANS_CACHE && n !== ART_EPHESIANS_CACHE && n !== ART_GALATIANS_CACHE && n !== ART_2CORINTHIANS_CACHE && n !== ART_1CORINTHIANS_CACHE && n !== ART_ACTS_CACHE))
          .map(n => caches.delete(n))
      ))
      .then(() => self.clients.claim())
  );
});

function isAsset(url) {
  return url.origin === self.location.origin && (
    url.pathname.startsWith('/assets/') ||
    url.pathname.startsWith('/chapters/') ||
    url.pathname.startsWith('/books/') ||
    url.pathname.endsWith('.png') ||
    url.pathname.endsWith('.svg') ||
    url.pathname.endsWith('.json')
  );
}

// `ignoreVary` is load-bearing, not defensive tidying.
//
// The dev/preview server sends `Vary: Origin` on assets. A cached entry stored from
// one request shape is then considered a miss for a request whose Origin header
// differs — and a module script's request does differ from a plain fetch(). Offline
// that miss falls through to a dead network, so the page loads its cached HTML,
// silently fails to load its own bundle, and renders a white screen. Matching on the
// URL is what we actually want here: these files are content-hashed.
const MATCH_OPTS = { ignoreVary: true };

// Version only replaced plates. Keep the old entry available offline until
// the approved image has been fetched, without evicting the rest of the book.
const ART_REVISIONS = new Map([
  ['/chapters/1samuel/ch20', '47b41dd2'],
  ['/chapters/2chronicles/ch35', 'ed92363e'],
  ['/chapters/revelation/ch4', '776ea9e3'],
  ['/chapters/revelation/ch12', 'bebc1eb6'],
  ['/chapters/revelation/ch13', '53c10e9f'],
  ['/chapters/genesis/ch21', '6374c8a4'],
  ['/chapters/genesis/ch48', 'ce3190b3'],
  ['/chapters/isaiah/ch41', '46eae2a1'],
  ['/chapters/joshua/ch4', '1005049a'],
  ['/chapters/daniel/ch5', '5b5fe5d3'],
  ['/chapters/proverbs/ch27', '1931c93d'],
  ['/chapters/ezekiel/ch27', 'ef31e6b5'],
  ['/chapters/matthew/ch12', '5e62a2c4'],
  ['/chapters/mark/ch3', 'b452649c'],
  ['/chapters/mark/ch4', '72495c23'],
  ['/chapters/mark/ch6', 'ced8e2c8'],
  ['/chapters/mark/ch9', '7f7fc4e7'],
  ['/chapters/mark/ch12', '00ce1d2b'],
  ['/chapters/mark/ch14', 'ab0b7b92'],
  ['/chapters/mark/ch15', '50e74309'],
  ['/chapters/matthew/ch1', '9704d1e8'],
  ['/chapters/matthew/ch10', '60a41060'],
  ['/chapters/mark/ch11', '2e37a08b'],
  ['/chapters/luke/ch3', '14fbaed6'],
  ['/chapters/genesis/ch2', '1d26d56a'],
  ['/chapters/exodus/ch22', '42aaad14'],
  ['/chapters/leviticus/ch18', '676099f0'],
  ['/chapters/numbers/ch8', '32621a64'],
  ['/chapters/numbers/ch20', '3208a73e'],
  ['/chapters/numbers/ch29', '15e9d4d0'],
  ['/chapters/deuteronomy/ch24', '20bf274c'],
  ['/chapters/joshua/ch3', '3d11a261'],
  ['/chapters/2kings/ch13', '48b30452'],
  ['/chapters/esther/ch3', '6644cd6a'],
  ['/chapters/job/ch6', 'dcf9fcd0'],
  ['/chapters/job/ch23', '7f7b1be9'],
  ['/chapters/psalms/ch32', '05aaf7d5'],
  ['/chapters/psalms/ch53', '2ed07eb8'],
  ['/chapters/psalms/ch66', '52ba37f9'],
  ['/chapters/psalms/ch94', '5826d40a'],
  ['/chapters/psalms/ch114', '6a2f3e57'],
  ['/chapters/ecclesiastes/ch6', '6784fb52'],
  ['/chapters/isaiah/ch7', 'dd558912'],
  ['/chapters/isaiah/ch14', '3f1e36ab'],
  ['/chapters/jeremiah/ch33', '29acebee'],
  ['/chapters/ezekiel/ch3', '51c986b1'],
  ['/chapters/ezekiel/ch30', '669ac938'],
  ['/chapters/ezekiel/ch36', 'ef22f390'],
  ['/chapters/ezekiel/ch38', '3745ee9f'],
  ['/chapters/nahum/ch3', '0ea55ae5'],
  ['/chapters/romans/ch12', '3643f66c'],
  ['/chapters/1corinthians/ch12', '3ccb0f03'],
  ['/chapters/2corinthians/ch11', 'ddf522a2'],
  ['/chapters/2peter/ch3', 'de4859e5'],
  ['/chapters/1john/ch3', 'ce4cf63f'],
  // Keep these covers in their existing shell cache for offline fallback.
  ['/books/galatians', '8abf2d84'],
  ['/books/philippians', 'bdee0bd8'],
  ['/books/1timothy', '8e9b6fff'],
  ['/books/james', '265b443c'],
  ['/books/3john', 'a0219961'],
  ['/books/leviticus', 'ea32c62a'],
  ['/books/hosea', 'eca89ed6'],
  ['/books/1corinthians', '3a4fd1e9'],
]);

async function cacheFirst(request, cacheName) {
  const cache = await caches.open(cacheName);
  const url = new URL(request.url);
  const revision = ART_REVISIONS.get(url.pathname.replace(/\.(png|jpg)$/, ''));
  if (revision) url.searchParams.set('art-rev', revision);
  const key = revision ? url.href : request;
  const cached = await cache.match(key, MATCH_OPTS);
  if (cached) return cached;
  try {
    const response = await fetch(request, { cache: 'no-cache' });
    if (revision) {
      if (!response.ok) return (await cache.match(request, MATCH_OPTS)) || response;
      await cache.put(key, response.clone())
        .then(() => cache.delete(request, MATCH_OPTS))
        .catch(() => {}); // A full cache must not prevent displaying the new image.
    } else if (response && response.ok) {
      cache.put(request, response.clone());
    }
    return response;
  } catch (err) {
    const byUrl = await cache.match(request.url, MATCH_OPTS);
    if (byUrl) return byUrl;
    throw err;
  }
}

async function staleWhileRevalidate(request, cacheName) {
  const cache = await caches.open(cacheName);
  const cached = await cache.match(request, MATCH_OPTS);
  const network = fetch(request, { cache: 'no-cache' })
    .then(response => {
      if (response && response.ok) cache.put(request, response.clone());
      return response;
    })
    .catch(() => null);
  // A cached copy wins the race outright; without one we have to wait for the network,
  // and if that fails too the caller gets a real rejection rather than a hang.
  if (cached) return cached;
  const response = await network;
  if (response) return response;
  throw new Error('offline and uncached');
}

self.addEventListener('fetch', event => {
  const { request } = event;
  if (request.method !== 'GET') return;

  const url = new URL(request.url);

  // The updated plates use their own cache so existing shell-cache images do not
  // mask the new artwork. Each image remains available offline after first use.
  if (url.origin === self.location.origin && /^\/chapters\/deuteronomy\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, DEUTERONOMY_ART_CACHE));
    return;
  }
  if (url.origin === self.location.origin && /^\/chapters\/genesis\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, GENESIS_ART_CACHE));
    return;
  }
  if (url.origin === self.location.origin && /^\/chapters\/exodus\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, EXODUS_ART_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/revelation\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, REVELATION_ART_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/daniel\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, DANIEL_ART_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/matthew\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, MATTHEW_ART_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/mark\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, MARK_ART_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/luke\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, LUKE_ART_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/john\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, JOHN_ART_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/acts\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_ACTS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/1corinthians\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_1CORINTHIANS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/2corinthians\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_2CORINTHIANS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/galatians\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_GALATIANS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/ephesians\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_EPHESIANS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/philippians\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_PHILIPPIANS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/colossians\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_COLOSSIANS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/1thessalonians\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_1THESSALONIANS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/2thessalonians\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_2THESSALONIANS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/1timothy\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_1TIMOTHY_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/2timothy\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_2TIMOTHY_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/titus\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_TITUS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/philemon\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_PHILEMON_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/hebrews\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_HEBREWS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/james\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_JAMES_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/1peter\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_1PETER_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/2peter\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_2PETER_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/1john\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_1JOHN_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/2john\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_2JOHN_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/3john\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_3JOHN_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/jude\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_JUDE_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/leviticus\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_LEVITICUS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/numbers\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_NUMBERS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/joshua\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_JOSHUA_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/judges\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_JUDGES_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/ruth\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_RUTH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/1samuel\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_1SAMUEL_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/2samuel\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_2SAMUEL_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/1kings\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_1KINGS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/2kings\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_2KINGS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/1chronicles\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_1CHRONICLES_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/ezra\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_EZRA_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/2chronicles\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_2CHRONICLES_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/nehemiah\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_NEHEMIAH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/esther\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_ESTHER_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/proverbs\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_PROVERBS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/ecclesiastes\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_ECCLESIASTES_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/songofsolomon\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_SONGOFSOLOMON_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/lamentations\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_LAMENTATIONS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/hosea\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_HOSEA_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/joel\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_JOEL_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/amos\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_AMOS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/obadiah\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_OBADIAH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/jonah\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_JONAH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/micah\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_MICAH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/nahum\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_NAHUM_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/habakkuk\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_HABAKKUK_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/zephaniah\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_ZEPHANIAH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/haggai\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_HAGGAI_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/zechariah\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_ZECHARIAH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/isaiah\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_ISAIAH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/malachi\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_MALACHI_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/psalms\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_PSALMS_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/jeremiah\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_JEREMIAH_CACHE));
    return;
  }

  if (url.origin === self.location.origin && /^\/chapters\/job\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_JOB_CACHE));
    return;
  }
  if (url.origin === self.location.origin && /^\/chapters\/ezekiel\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_EZEKIEL_CACHE));
    return;
  }
  if (url.origin === self.location.origin && /^\/chapters\/romans\/ch\d+\.(png|jpg)$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, ART_ROMANS_CACHE));
    return;
  }

  // Retained covers keep using their existing offline cache.
  if (url.origin === self.location.origin && /^\/books\/(joshua|2samuel|1chronicles|ecclesiastes|isaiah|zephaniah|zechariah|matthew|mark|luke|john)\.png$/.test(url.pathname)) {
    event.respondWith(cacheFirst(request, BOOK_COVER_CACHE));
    return;
  }

  // Scripture and lexicon data from the APIs the reader depends on.
  if (CONTENT_HOSTS.some(h => url.hostname.endsWith(h))) {
    event.respondWith(staleWhileRevalidate(request, CONTENT_CACHE));
    return;
  }

  // Navigations: try the network so a deploy is picked up, fall back to the cached
  // shell so a cold offline launch still boots. The app is a hash router, so any
  // in-app route resolves from index.html once it is running.
  if (request.mode === 'navigate') {
    const network = fetch(request, { cache: 'no-cache' });
    if (url.origin === self.location.origin && (url.pathname === '/' || url.pathname === '/index.html')) {
      // Hashed bundles may change without a worker update. Refresh on navigation
      // too, keeping the online response independent of storage or download errors.
      event.waitUntil(network.then(response => rememberShell(response.clone())).catch(() => {}));
    }
    event.respondWith(
      network.catch(async () => {
        const cache = await caches.open(SHELL_CACHE);
        return (await cache.match('./index.html', MATCH_OPTS))
            || (await cache.match('./', MATCH_OPTS))
            || Response.error();
      })
    );
    return;
  }

  if (isAsset(url)) {
    event.respondWith(cacheFirst(request, SHELL_CACHE));
  }
});
