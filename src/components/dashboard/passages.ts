import { BIBLE_VERSION_LABELS } from '../../data/bibleMap';
import { getBookName } from '../../utils/localization';
import { parseVerseRef } from '../../utils/verseText';
import type { Topic, Verse } from '../../types/models';

export const GENERAL_ID = '__general__';

export function matchingCollection(topics: Topic[], name: string) {
  const key = name.trim().toLowerCase();
  return key ? topics.find(topic => topic.name.trim().toLowerCase() === key) : undefined;
}

export function savedCollections(topics: Topic[], verses: Verse[]) {
  const general = matchingCollection(topics, 'General');
  const byId = new Map(topics.map(topic => [topic.id, { ...topic, verses: [] as Verse[] }]));
  const unfiled = { id: GENERAL_ID, name: 'General', verses: [] as Verse[] };
  for (const verse of verses) {
    const ids = verse.topicIds?.filter(id => byId.has(id)) || [];
    if (ids.length === 0) {
      const target = general && byId.get(general.id);
      (target || unfiled).verses.push(verse);
    } else {
      for (const id of new Set(ids)) byId.get(id)?.verses.push(verse);
    }
  }
  return unfiled.verses.length ? [unfiled, ...byId.values()] : [...byId.values()];
}

export function passageCount(count: number) {
  return count === 1 ? '1 passage' : count + ' passages';
}

export function editionLabel(code: string) {
  return BIBLE_VERSION_LABELS[code?.toUpperCase()] || code || 'Edition unknown';
}

export function visibleRef(verse: Pick<Verse, 'ref' | 'translation'>) {
  const parsed = parseVerseRef(verse.ref);
  if (!parsed) return verse.ref;
  const name = getBookName(parsed.bookId, '', verse.translation);
  return name ? verse.ref.replace(/^.+?\s+(?=\d+:)/, name + ' ') : verse.ref;
}

export function passageKey(passage: Pick<Verse, 'ref' | 'translation'>) {
  const parsed = parseVerseRef(passage.ref);
  const ref = parsed
    ? [parsed.bookId, parsed.chapter, ...parsed.verses].join('.')
    : passage.ref.trim().toLowerCase();
  return ref + '-' + (passage.translation || 'lsb').toLowerCase();
}

export function nextReview(due: Date, now: Date) {
  if (isNaN(due.getTime())) return 'Date unavailable';
  if (due <= now) return 'Due now';
  const day = new Date(now);
  day.setHours(0, 0, 0, 0);
  for (let n = 0; n < 7; n++) {
    day.setDate(day.getDate() + 1);
    if (due < day) return n === 0 ? 'Later today' : n === 1 ? 'Tomorrow' : 'In ' + n + ' days';
  }
  return due.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
}
