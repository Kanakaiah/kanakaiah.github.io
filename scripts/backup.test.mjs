// Run with vite-node scripts/backup.test.mjs.
import assert from 'node:assert/strict';
import { appReducer, initialState } from '../src/context/appReducer.ts';
import { SEED_VERSES } from '../src/data/seed.ts';
import { parseWebBackup, replaceWebProfile } from '../src/utils/backup.ts';
import { buildReviewEvent } from '../src/utils/reviewLog.ts';

const passage = { ...SEED_VERSES[0], translation: 'TELIRV', text: 'ఆదియందు', topicIds: ['faith'] };
const event = buildReviewEvent({ itemKind: 'verse', itemId: passage.id, gradeSubmitted: 4, after: passage.sm2 });
const profile = appReducer({
  ...initialState, verses: [passage], settings: { ...initialState.settings, bibleVersion: 'TELIRV', intervalScale: 1.15 },
  topics: [{ id: 'faith', name: 'Faith', createdAt: event.ts }], reviewLog: [event],
  coldChecks: [{ ts: event.ts, correct: 2, total: 5, medianColdFor: 10 }],
}, { type: 'MARK_CHAPTER_READ', payload: { bookId: 'genesis', chapter: 32 } });
const read = obj => parseWebBackup(JSON.stringify(obj));
assert.deepEqual(read(initialState), initialState);
assert.deepEqual(read(profile), profile);
const legacy = read({
  verses: [{ ...SEED_VERSES[1], translation: 'King James Version' }],
  theme: 'nebula', sortOrder: 'smart', streak: 1, lastActiveDate: event.ts,
  settings: { ttsEnabled: true, bionicReading: false, recallMasking: false },
});
assert.equal(legacy.verses[0].translation, 'KJV');
assert.equal(legacy.theme, 'black');
assert.equal(legacy.settings.ttsEnabled, true);
assert.equal(legacy.settings.fontSize, initialState.settings.fontSize);
assert.deepEqual(legacy.topics, []);
assert.deepEqual(legacy.chapterProgress, {});
assert.deepEqual(legacy.reviewLog, []);

assert.throws(() => parseWebBackup('invalid'));
assert.throws(() => read({ verses: [] }));
for (const broken of [
  { verses: [{ id: 'x', ref: 'John 3:16' }] }, { verses: [passage, passage] },
  ...[{ translation: 2 }, { text: null }, { id: '' }, { topicIds: 'faith' },
    { sm2: undefined }, { sm2: { ...passage.sm2, nextDueDate: 'invalid' } },
    { sm2: { ...passage.sm2, efactor: -2 } }].map(change => ({ verses: [{ ...passage, ...change }] })),
  { topics: [{ id: 'x', name: [] }] }, { settings: { bibleVersion: 2 } },
  { settings: { intervalScale: '0.5' } }, { settings: { fontSize: -1 } },
  { chapterProgress: { 'genesis:32': null } }, { blockProgress: [] }, { themeProgress: null },
  { memorySentenceProgress: { genesis: { guideId: 'genesis' } } },
  { reviewLog: [null] }, { reviewLog: [{ ...event, ts: 'yesterday' }] },
  { coldChecks: {} }, { adherence: { completed: 'one' } },
]) assert.throws(() => read({ ...profile, ...broken }));

// Never touch a real browser profile. Model a storage quota failure and both confirmed actions.
function fakeStorage() {
  const values = new Map();
  return { setItem: (k, v) => values.set(k, v), removeItem: k => values.delete(k), getItem: k => values.get(k) };
}
const local = fakeStorage(), session = fakeStorage();
Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: local });
Object.defineProperty(globalThis, 'sessionStorage', { configurable: true, value: session });
let state = { ...profile, lastGraceDate: event.ts, settings: { ...profile.settings, lineSpacing: 'roomy' } };
const dispatch = action => { state = appReducer(state, action); };
function pause() {
  local.setItem('remora_session', 'saved plan');
  local.setItem('remora_passage_review', 'paused');
  session.setItem('remora_practice_reader_return', 'paused');
}
function cleared() {
  assert.equal(local.getItem('remora_session'), undefined);
  assert.equal(local.getItem('remora_passage_review'), undefined);
  assert.equal(session.getItem('remora_practice_reader_return'), undefined);
}
pause();
const old = state;
const write = local.setItem;
local.setItem = () => { throw new Error('quota'); };
assert.throws(() => replaceWebProfile(dispatch, legacy), /quota/);
assert.equal(state, old);
assert.equal(local.getItem('remora_session'), 'saved plan');
local.setItem = write;
replaceWebProfile(dispatch, legacy);
cleared();
assert.deepEqual(state, legacy);
assert.deepEqual(JSON.parse(local.getItem('remora_data')), legacy);
pause();
replaceWebProfile(dispatch, null);
cleared();
assert.deepEqual(state, initialState);
assert.equal(local.getItem('remora_data'), undefined);
console.log('Web backup validation, legacy migration, storage safety and session cleanup passed.');
