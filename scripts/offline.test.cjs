// Run with node --test scripts/offline.test.cjs. Model a browser that still has
// the previous site's HTML in its HTTP cache when a service worker is updated.
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const vm = require('node:vm');

const source = readFileSync(join(__dirname, '../public/sw.js'), 'utf8');
const origin = 'https://remora.test';
const html = id => `<script type="module" src="/assets/${id}.js"></script><link rel="stylesheet" href="/assets/${id}.css">`;
const document = id => new Response(html(id), { headers: { 'Content-Type': 'text/html' } });

function installedBrowser() {
  const events = {};
  const entries = new Map([['./index.html', document('old')], ['./', document('old')]]);
  const server = { release: 'next', missing: '', offline: false };
  const cache = {
    match: async url => entries.get(url)?.clone(),
    put: async (url, response) => entries.set(url, response),
    add: async () => {},
    addAll: async urls => {
      if (urls.includes(server.missing)) throw new Error('503');
      for (const url of urls) entries.set(url, new Response('asset'));
    },
  };
  class WorkerRequest extends Request {
    constructor(url, options) { super(new URL(url, origin), options); }
  }
  vm.runInNewContext(source, {
    self: { location: new URL(origin), addEventListener: (name, fn) => { events[name] = fn; }, skipWaiting() {} },
    caches: { open: async () => cache },
    URL, Request: WorkerRequest,
    fetch: async (_, options) => {
      if (server.offline) throw new Error('Offline');
      return document(['reload', 'no-cache'].includes(options?.cache) ? server.release : 'old');
    },
  });
  const install = async () => {
    let done;
    events.install({ waitUntil: promise => { done = promise; } });
    await done;
  };
  const navigate = async () => {
    let done, response;
    events.fetch({
      request: { url: origin + '/', mode: 'navigate', method: 'GET' },
      waitUntil: promise => { done = promise; },
      respondWith: result => { response = result; },
    });
    const text = await (await response).text();
    await done;
    return text;
  };
  return { entries, server, install, navigate };
}

test('an upgrade refreshes the offline document despite a fresh HTTP cache', async () => {
  const { server, entries, install, navigate } = installedBrowser();
  await install();
  assert.ok(entries.has('/assets/next.js') && entries.has('/assets/next.css'));
  server.offline = true;
  assert.equal(await navigate(), html('next'));
});

test('a failed bundle keeps the previous shell until an online navigation repairs it', async () => {
  const { server, install, navigate } = installedBrowser();
  server.missing = '/assets/next.js';
  await install();
  assert.equal(await navigate(), html('next'));
  server.offline = true;
  assert.equal(await navigate(), html('old'));
  server.offline = false;
  server.missing = '';
  await navigate();
  server.offline = true;
  assert.equal(await navigate(), html('next'));
});

test('a new bundle can update the offline app without changing the worker', async () => {
  const { server, install, navigate } = installedBrowser();
  await install();
  server.release = 'later';
  await navigate();
  server.offline = true;
  assert.equal(await navigate(), html('later'));
});
