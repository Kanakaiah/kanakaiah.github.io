import { savePausedReview } from '../components/practice/pausedReview';
import { appReducer, initialState, type AppAction } from '../context/appReducer';
import { TRANSLATION_OPTIONS } from '../data/bibleMap';
import type { AppState } from '../types/models';
import { clearSession } from './sessionStore';

type Row = Record<string, unknown>;
const object = (v: unknown): v is Row => !!v && typeof v === 'object' && !Array.isArray(v);
const text = (v: unknown): v is string => typeof v === 'string' && !!v.trim();
const date = (v: unknown) => text(v) && Number.isFinite(Date.parse(v));
const count = (v: unknown): v is number => typeof v === 'number' && Number.isSafeInteger(v) && v >= 0;
const number = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v) && v >= 0;
const optional = (v: unknown, valid: (v: unknown) => boolean) => v === undefined || valid(v);
const list = (v: unknown, valid: (v: unknown) => boolean) => Array.isArray(v) && v.every(valid);

function scheduled(row: Row) {
  const s = row.sm2;
  return object(s) && number(s.interval) && count(s.repetition) && number(s.efactor) &&
    s.efactor > 0 && date(s.nextDueDate) && optional(s.lapses, count) &&
    optional(s.preLapseInterval, number) && count(row.attempts) &&
    (row.status === 'learning' || row.status === 'review');
}

function identified(rows: unknown, valid: (row: Row) => boolean) {
  const ids = new Set<string>();
  return list(rows, row => {
    if (!object(row) || !text(row.id) || ids.has(row.id)) return false;
    ids.add(row.id);
    return valid(row);
  });
}

function progress(rows: unknown, valid: (row: Row) => boolean) {
  return rows === undefined || (object(rows) && Object.values(rows).every(row =>
    object(row) && scheduled(row) && number(row.lastScore) &&
    (row.lastAttemptDate === '' || date(row.lastAttemptDate)) && valid(row)));
}

function settingsValid(settings: Row) {
  const toggles = ['ttsEnabled', 'recallMasking', 'bionicReading', 'showSectionHeadings',
    'showVerseNumbers', 'showParagraphMarks', 'showCrossRefMarkers', 'streakIncludesChapters', 'continueChapters'];
  return toggles.every(key => optional(settings[key], v => typeof v === 'boolean')) &&
    ['fontFamily', 'lineSpacing', 'bionicIntensity', 'bibleVersion', 'anchorReveal'].every(key => optional(settings[key], text)) &&
    optional(settings.fontSize, v => number(v) && v > 0) &&
    optional(settings.dailyChapterTarget, v => count(v) && v > 0) &&
    optional(settings.intervalScale, v => number(v) && v >= 0.5 && v <= 1.5);
}

function invalid(section: string): never {
  throw new Error(`Cannot restore this file. Check the ${section} in your Remora web backup.`);
}

/** Web exports have always contained the profile and settings, even with an empty library.
 * Progress and history were added later. Backfill absent sections from a *fresh* profile
 * and reject damaged sections as a whole instead of silently dropping individual records. */
export function parseWebBackup(json: string): AppState {
  const data: unknown = JSON.parse(json);
  if (!object(data) || !Array.isArray(data.verses) || !object(data.settings) || !text(data.theme) ||
      !count(data.streak) || !(data.lastActiveDate === null || date(data.lastActiveDate)) ||
      !optional(data.lastGraceDate, date) || !optional(data.sortOrder, text)) {
    throw new Error('Choose a JSON backup downloaded from Remora on the web.');
  }
  if (!settingsValid(data.settings)) invalid('settings');
  if (!identified(data.verses, row => text(row.ref) && text(row.text) && text(row.translation) &&
      date(row.addedDate) && count(row.streak) && scheduled(row) && optional(row.topicIds, ids => list(ids, text)) &&
      [row.keyword, row.note].every(value => optional(value, v => typeof v === 'string')))) invalid('saved passages');
  if (data.topics !== undefined && !identified(data.topics, row =>
      text(row.name) && optional(row.createdAt, date))) invalid('collections');

  if (!progress(data.memorySentenceProgress, row => text(row.guideId)) ||
      !progress(data.themeProgress, row => text(row.bookId)) ||
      !progress(data.blockProgress, row => text(row.bookId) && count(row.blockIndex) && text(row.label) && number(row.lastAccuracy)) ||
      !progress(data.chapterProgress, row => text(row.bookId) && count(row.chapter) && row.chapter > 0 &&
        count(row.readCount) && (row.lastReadDate === null || date(row.lastReadDate)) &&
        optional(row.chainHits, count) && optional(row.chainMisses, count) &&
        (row.lastChainDate === null || optional(row.lastChainDate, date)))) invalid('reading progress');

  if (data.reviewLog !== undefined && !identified(data.reviewLog, row =>
      date(row.ts) && text(row.itemId) && text(row.itemKind) && text(row.mode) &&
      [row.gradeSubmitted, row.gradeCeiling, row.cueLevel, row.elapsedMs, row.intervalBefore, row.intervalAfter,
        row.efactorAfter, row.daysLate].every(number) && (row.scheduledFor === null || date(row.scheduledFor)) &&
      (row.committed === null || typeof row.committed === 'string') &&
      (row.measuredAccuracy === null || number(row.measuredAccuracy)))) invalid('review history');
  if (!optional(data.coldChecks, rows => list(rows, row => object(row) && date(row.ts) &&
      count(row.correct) && count(row.total) && number(row.medianColdFor))) ||
      !optional(data.adherence, row => object(row) &&
        Object.keys(initialState.adherence).every(key => optional(row[key], count)))) invalid('practice history');

  // Match the theme and edition migrations applied when opening an older local profile.
  const profile = data as unknown as AppState;
  if (!['black', 'dark', 'white', 'sepia'].includes(profile.theme)) profile.theme = initialState.theme;
  const edition = TRANSLATION_OPTIONS.find(o => o.value === profile.settings.bibleVersion?.toUpperCase());
  if (edition) profile.settings.bibleVersion = edition.value as AppState['settings']['bibleVersion'];
  for (const passage of profile.verses) {
    const translation = passage.translation.toLowerCase();
    if (translation === 'world english bible' || translation === 'web') passage.translation = 'WEB';
    if (translation === 'king james version' || translation === 'kjv') passage.translation = 'KJV';
    if (translation === 'berean standard bible' || translation === 'bsb') passage.translation = 'BSB';
  }
  profile.adherence = { ...initialState.adherence, ...profile.adherence };
  return appReducer(initialState, { type: 'HYDRATE', payload: profile });
}

/** Only call after confirmation. A quota failure must leave the current library and
 * paused practice intact. HYDRATE merges, so reset first in the same React event. */
export function replaceWebProfile(dispatch: (action: AppAction) => void, backup: AppState | null) {
  if (backup) localStorage.setItem('remora_data', JSON.stringify(backup));
  else localStorage.removeItem('remora_data');
  clearSession();
  savePausedReview(null);
  savePausedReview(null, true);
  dispatch({ type: 'CLEAR_DATA' });
  if (backup) dispatch({ type: 'HYDRATE', payload: backup });
}
