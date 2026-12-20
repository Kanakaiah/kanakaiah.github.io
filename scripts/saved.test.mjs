// Run with the other PWA checks, using vite-node scripts/saved.test.mjs.
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { ALL_KEY_VERSES } from '../src/data/allKeyVerses.ts';
import { SEED_VERSES } from '../src/data/seed.ts';
import { appReducer, initialState } from '../src/context/appReducer.ts';
import { GENERAL_ID, matchingCollection, nextReview, savedCollections, visibleRef } from '../src/components/dashboard/passages.ts';
import { loadCollection, loadPassage, prepareSave, separateVerses } from '../src/components/dashboard/savePassages.ts';

const signal = new AbortController().signal;
const topics = [{ id: 'faith', name: 'Faith' }, { id: 'hope', name: 'Hope' }];
assert.equal(matchingCollection(topics, ' FAITH ').id, 'faith');
assert.equal(matchingCollection(topics, ''), undefined);
const original = { ...SEED_VERSES[0], attempts: 7, topicIds: ['faith'] };
const unfiled = { ...SEED_VERSES[1], topicIds: [] };
const list = savedCollections(topics, [original, unfiled]);
assert.equal(list[0].id, GENERAL_ID);
assert.deepEqual(list.map(c => c.verses.length), [1, 1, 0]);
assert.equal(savedCollections([{ id: 'g', name: 'General' }], [unfiled])[0].id, 'g');

const drafts = prepareSave([original], [original, original, { ...original, translation: 'BSB' }], ['hope']);
assert.equal(drafts.linked, 1);
assert.equal(drafts.inserted, 1);
const saved = appReducer({ ...initialState, topics, verses: [original] }, { type: 'HYDRATE_VERSES', payload: drafts.passages });
assert.equal(saved.verses[0].attempts, 7);
assert.deepEqual(saved.verses[0].topicIds, ['faith', 'hope']);
assert.notEqual(saved.verses[0].id, saved.verses[1].id);
assert.equal(prepareSave(saved.verses, [original], ['hope']).unchanged, 1);
const delayed = prepareSave([], [{ref: 'John 3:17', text: 'Example', translation: 'BSB'}], [],
  {keyword: '  save  ', startNow: false}).passages[0];
assert.equal(delayed.keyword, 'save');
assert.equal(nextReview(new Date(delayed.sm2.nextDueDate), new Date(delayed.addedDate)), 'Tomorrow');

assert.equal(nextReview(new Date(2026, 2, 8, 23), new Date(2026, 2, 8, 1)), 'Later today');
assert.equal(nextReview(new Date(2026, 10, 2, 0), new Date(2026, 10, 1, 0)), 'Tomorrow');
assert.match(visibleRef({ ref: 'John 3:16', translation: 'TELIRV' }), /^[\u0c00-\u0c7f ]+ 3:16$/);
const bundled = await loadCollection(SEED_VERSES, 'LSB', [], signal, () => {}, true);
assert.equal(bundled.available.length, SEED_VERSES.length);
assert.match(bundled.available.find(v => v.ref === 'Psalm 32:1-2').text, /^How blessed/);

// Exercise the book files and the same correction map as Reader without an HTTP server.
const oldFetch = globalThis.fetch;
const calls = [];
globalThis.fetch = async path => {
  assert.match(path, /^\/bible\/bsb\/\d+\.json$/);
  calls.push(path);
  return new Response(await readFile('public' + path));
};
try {
  const john = await loadPassage('Jn 3:16-17', 'BSB');
  assert.equal(john.ref, 'John 3:16-17');
  assert.doesNotMatch(john.text, /3:16 Or only begotten/);
  assert.equal((await separateVerses(john)).length, 2);
  await assert.rejects(() => loadPassage('John 3:36-37', 'BSB'));
  const progress = [];
  const keys = await loadCollection(ALL_KEY_VERSES, 'BSB', [], signal, n => progress.push(n), false);
  assert.equal(keys.missing.length, 0);
  assert.equal(keys.available.length, ALL_KEY_VERSES.length);
  assert.equal(progress.at(-1), ALL_KEY_VERSES.length);
  assert.equal(new Set(calls).size, calls.length);
  assert(keys.available.every(item => item.translation === 'BSB' && item.text));
  const partial = await loadCollection([SEED_VERSES[0], { ...SEED_VERSES[1], ref: 'John 3:36-37' }],
    'BSB', [], signal, () => {}, false);
  assert.equal(partial.available.length, 1);
  assert.equal(partial.missing.length, 1);
  await assert.rejects(() => loadCollection(SEED_VERSES, 'BSB', [], AbortSignal.abort(), () => {}, false));
  console.log('Saved checks passed, including all ' + keys.available.length + ' BSB key passages.');
} finally {
  globalThis.fetch = oldFetch;
}
