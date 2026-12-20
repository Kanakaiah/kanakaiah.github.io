// Rules the reducer has to obey. Run: npx vite-node scripts/reducer.test.mjs
//
// The review history is written by six different screens, and whether an event actually
// lands is not something a type checker can tell you — the dispatch either reaches the
// reducer and is appended, or it silently does nothing and the app goes on looking
// perfectly healthy while recording nothing. That is precisely the failure this history
// exists to stop, so it gets a test rather than a click-through.

import { appReducer } from '../src/context/appReducer.ts';
import { buildReviewEvent, MAX_REVIEW_LOG } from '../src/utils/reviewLog.ts';

let pass = 0, fail = 0;
const t = (name, cond) => {
  if (cond) { pass++; console.log('  ok  ' + name); }
  else { fail++; console.log('  FAIL ' + name); }
};

const sm2 = (over = {}) => ({ interval: 10, repetition: 3, efactor: 2.5,
  nextDueDate: new Date().toISOString(), ...over });

const base = () => ({
  verses: [], streak: 0, lastActiveDate: null, theme: 'black', sortOrder: 'smart',
  memorySentenceProgress: {}, chapterProgress: {}, themeProgress: {}, blockProgress: {},
  reviewLog: [], settings: {},
});

const ev = (over = {}) => buildReviewEvent({
  itemKind: 'verse', itemId: 'v1', gradeSubmitted: 4,
  before: sm2(), after: sm2({ interval: 25 }), ...over,
});

// ── The event actually lands ────────────────────────────────────────────────────
let s = appReducer(base(), { type: 'RECORD_REVIEW', payload: ev() });
t('RECORD_REVIEW appends the event', s.reviewLog.length === 1 && s.reviewLog[0].itemId === 'v1');

s = appReducer(s, { type: 'RECORD_REVIEW', payload: ev({ itemId: 'v2' }) });
t('a second event appends rather than replacing',
  s.reviewLog.length === 2 && s.reviewLog[1].itemId === 'v2');

t('the rest of the state is untouched',
  s.verses.length === 0 && s.streak === 0 && s.theme === 'black');

// A profile written before the history existed has no key for it. The reducer must not
// throw on the first grade after an upgrade.
s = appReducer({ ...base(), reviewLog: undefined }, { type: 'RECORD_REVIEW', payload: ev() });
t('a profile with no history yet gains one', s.reviewLog.length === 1);

// ── The cap holds at the reducer, not only in the helper ────────────────────────
let full = base();
full.reviewLog = Array.from({ length: MAX_REVIEW_LOG }, (_, i) => ev({ itemId: 'old' + i }));
s = appReducer(full, { type: 'RECORD_REVIEW', payload: ev({ itemId: 'newest' }) });
t('the log never exceeds the cap', s.reviewLog.length === MAX_REVIEW_LOG);
t('the newest event survives the cap', s.reviewLog[s.reviewLog.length - 1].itemId === 'newest');
t('the oldest event is the one dropped', s.reviewLog[0].itemId === 'old1');

// ── Grading a verse and recording it are separate writes ────────────────────────
// Both have to happen for a graded review to be both scheduled and remembered.
const verse = { id: 'v1', ref: 'John 3:16', text: 'x', translation: 'LSB',
  addedDate: '', status: 'review', sm2: sm2(), streak: 0, attempts: 0 };
s = appReducer({ ...base(), verses: [verse] },
  { type: 'UPDATE_VERSE', payload: { ...verse, attempts: 1 } });
t('UPDATE_VERSE alone records no history', s.reviewLog.length === 0 && s.verses[0].attempts === 1);
s = appReducer(s, { type: 'RECORD_REVIEW', payload: ev() });
t('the pair leaves both a schedule and a record',
  s.verses[0].attempts === 1 && s.reviewLog.length === 1);

// Collection changes must never reset a passage or its history.
const saved = { ...base(), topics: [{ id: 'a', name: 'Faith' }, { id: 'b', name: 'Hope' }],
  reviewLog: [ev()], verses: [
    { ...verse, topicIds: ['a'], attempts: 8 },
    { ...verse, id: 'v2', ref: 'John 3:17', topicIds: ['a', 'b'] },
    { ...verse, id: 'v3', ref: 'John 3:18', topicIds: ['a'] },
  ] };
s = appReducer(saved, { type: 'DELETE_TOPIC', payload: 'a' });
t('removing a collection keeps exclusive passages and progress',
  s.topics.length === 1 && s.verses.length === 3 && !s.verses[0].topicIds.length &&
  s.verses[0].attempts === 8 && s.verses[0].sm2 === verse.sm2 && s.reviewLog === saved.reviewLog);
t('removing a collection preserves other links', s.verses[1].topicIds.join() === 'b');
s = appReducer(saved, { type: 'DELETE_TOPIC', payload: 'a', deletePassageIds: ['v1', 'v2'] });
t('permanent removal only deletes confirmed exclusive passages',
  s.verses.map(v => v.id).join() === 'v2,v3' && s.verses[0].topicIds.join() === 'b');
s = appReducer(saved, { type: 'HYDRATE_VERSES', payload: [
  { ...verse, topicIds: ['b'] }, { ...verse, ref: 'John 3:19', id: 'v4', topicIds: ['a'] },
  { ...verse, ref: 'john 3:19', id: 'v5', topicIds: ['b'] },
] });
t('saving a preset links existing passages without replacing progress',
  s.verses[0].attempts === 8 && s.verses[0].topicIds.join() === 'a,b');
t('repeated references in one batch link each collection once',
  s.verses.length === 4 && s.verses[3].topicIds.join() === 'a,b');

// ── A chain pass still records evidence, never a grade ──────────────────────────
s = appReducer(base(), { type: 'RECORD_CHAIN_PASS', payload: {
  bookId: 'genesis', results: [{ chapter: 1, revealed: false }, { chapter: 2, revealed: true }] } });
t('a chain hit is counted', s.chapterProgress['genesis:1'].chainHits === 1);
t('a chain miss is counted', s.chapterProgress['genesis:2'].chainMisses === 1);
t('a chain pass never grades a chapter',
  s.chapterProgress['genesis:1'].attempts === 0 && s.chapterProgress['genesis:1'].sm2.repetition === 0);

// ── The streak counts calendar days ─────────────────────────────────────────────
s = appReducer(base(), { type: 'RECORD_ACTIVITY' });
t('first activity starts the streak at 1', s.streak === 1);
const again = appReducer(s, { type: 'RECORD_ACTIVITY' });
t('a second review the same day does not double-count', again.streak === 1);

const yesterday = new Date(); yesterday.setDate(yesterday.getDate() - 1);
s = appReducer({ ...base(), streak: 6, lastActiveDate: yesterday.toISOString() }, { type: 'RECORD_ACTIVITY' });
t('a consecutive day extends the streak', s.streak === 7);

// Grace is real but finite. A hundred-day run collapsing over a single bad Tuesday is the
// moment people abandon a daily habit — but forgiving *every* one-day gap would let
// Mon/Wed/Fri/Sun grow a "daily streak" forever while the reader practised half the time.
// A streak that survives anything measures nothing.
const daysAgo = (n) => { const d = new Date(); d.setDate(d.getDate() - n); return d; };
const logOn = (offsets) => offsets.map(n => ({ ts: daysAgo(n).toISOString() }));

// The grace is tracked rather than inferred from the review log — see the block at the
// end of this file for the full rule. Here: never spent, so a one-day gap is forgiven.
s = appReducer({ ...base(), streak: 100, lastActiveDate: daysAgo(2).toISOString() },
  { type: 'RECORD_ACTIVITY' });
t('one missed day is forgiven when the grace is available', s.streak === 101);

s = appReducer({ ...base(), streak: 100, lastActiveDate: daysAgo(1).toISOString(),
  reviewLog: logOn([1, 2, 3]) }, { type: 'RECORD_ACTIVITY' });
t('an unbroken run never needs the grace at all', s.streak === 101);

const longAgo = new Date(); longAgo.setDate(longAgo.getDate() - 5);
s = appReducer({ ...base(), streak: 200, lastActiveDate: longAgo.toISOString() }, { type: 'RECORD_ACTIVITY' });
t('a real gap still resets the streak', s.streak === 1);

// ── Postponing a backlog reschedules; it never pretends anything was recalled ────
const late = (d) => ({ interval: 30, repetition: 5, efactor: 2.5,
  nextDueDate: new Date(Date.now() - d * 86400000).toISOString() });
const big = { ...base(), verses: [
  ...Array.from({ length: 20 }, (_, i) =>
    ({ id: 'v' + i, ref: 'R' + i, text: 't', sm2: late(50), status: 'review', attempts: 4 })),
  { id: 'future', ref: 'Later', text: 't', status: 'review', attempts: 4,
    sm2: { interval: 30, repetition: 5, efactor: 2.5,
      nextDueDate: new Date(Date.now() + 20 * 86400000).toISOString() } },
] };

s = appReducer(big, { type: 'POSTPONE_BACKLOG', payload: { days: 14 } });
const nowMs = Date.now();
t('every overdue item moves out of the past',
  s.verses.filter(v => v.id !== 'future')
    .every(v => new Date(v.sm2.nextDueDate).getTime() >= nowMs - 1000));
t('an item that was not overdue is untouched',
  s.verses.find(v => v.id === 'future').sm2.nextDueDate ===
  big.verses.find(v => v.id === 'future').sm2.nextDueDate);
// Dropping the whole backlog on one future date would just rebuild the same wall.
t('the backlog is fanned out rather than stacked on one day',
  new Set(s.verses.map(v => v.sm2.nextDueDate.slice(0, 10))).size > 1);
t('postponing never touches interval, repetition or efactor',
  s.verses.every(v => v.sm2.interval === 30 && v.sm2.repetition === 5 && v.sm2.efactor === 2.5));
t('postponing records no review history', (s.reviewLog || []).length === 0);


// ── Grace is one free miss per week, tracked rather than inferred ────────────────
// Inferring it from the review log made the rule depend on which surface earned the day
// and denied it entirely to anyone with under a week of history.
const dAgo = (n) => { const d = new Date(); d.setDate(d.getDate() - n); return d; };

// Four days old, practised daily, misses one. Nothing has been forgiven yet.
s = appReducer({ ...base(), streak: 4, lastActiveDate: dAgo(2).toISOString() },
  { type: 'RECORD_ACTIVITY' });
t('a new reader gets the free miss too', s.streak === 5);
t('spending the grace is recorded', !!s.lastGraceDate);

// Having just spent it, a second gap this week is a real break.
s = appReducer({ ...base(), streak: 40, lastActiveDate: dAgo(2).toISOString(),
  lastGraceDate: dAgo(3).toISOString() }, { type: 'RECORD_ACTIVITY' });
t('a second gap in the same week costs the streak', s.streak === 1);

// A week later the grace is available again.
s = appReducer({ ...base(), streak: 40, lastActiveDate: dAgo(2).toISOString(),
  lastGraceDate: dAgo(9).toISOString() }, { type: 'RECORD_ACTIVITY' });
t('the grace comes back after a week', s.streak === 41);

// A streak kept by a surface that writes no review event must still get its grace.
s = appReducer({ ...base(), streak: 30, lastActiveDate: dAgo(2).toISOString(), reviewLog: [] },
  { type: 'RECORD_ACTIVITY' });
t('grace does not depend on the review log', s.streak === 31);

// ── Postponing actually moves everything ────────────────────────────────────────
// The first version put item zero at day zero — still overdue — and never reached the
// far end of the window.
const stale = (d) => ({ interval: 30, repetition: 5, efactor: 2.5,
  nextDueDate: new Date(Date.now() - d * 86400000).toISOString() });
const oneOverdue = { ...base(), verses: [
  { id: 'only', ref: 'R', text: 't', sm2: stale(40), status: 'review', attempts: 4 }] };
s = appReducer(oneOverdue, { type: 'POSTPONE_BACKLOG', payload: { days: 14 } });
t('a single overdue item is genuinely moved',
  new Date(s.verses[0].sm2.nextDueDate).getTime() > Date.now() + 86000000);

const manyOverdue = { ...base(), verses: Array.from({ length: 10 }, (_, i) =>
  ({ id: 'v' + i, ref: 'R' + i, text: 't', sm2: stale(40), status: 'review', attempts: 4 })) };
s = appReducer(manyOverdue, { type: 'POSTPONE_BACKLOG', payload: { days: 14 } });
const soonest = Math.min(...s.verses.map(v => new Date(v.sm2.nextDueDate).getTime()));
t('no item is left due today', soonest > Date.now() + 3600000);
t('the spread still reaches across the window',
  new Set(s.verses.map(v => v.sm2.nextDueDate.slice(0, 10))).size > 1);

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
