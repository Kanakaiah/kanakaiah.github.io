import type { Verse } from '../../types/models';
import { NT_BOOKS } from '../../data/ntBooks';
import { OT_BOOKS } from '../../data/otBooks';
import { fetchChapterVerses, fetchVerseText, formatVerseNumbers, parseVerseRef } from '../../utils/verseText';
import { memoryVerseText } from '../../utils/studyText';
import { passageKey } from './passages';

export const BOOKS = [...OT_BOOKS, ...NT_BOOKS];
export type PassageDraft = Pick<Verse, 'ref' | 'translation' | 'text'>;

export function prepareSave(
  current: Verse[], drafts: (PassageDraft | Verse)[], topicIds: string[],
  options?: { keyword: string; startNow: boolean },
) {
  const existing = new Map(current.map(v => [passageKey(v), v]));
  const unique = new Map(drafts.map(draft => [passageKey(draft), draft]));
  const passages: Verse[] = [];
  let inserted = 0;
  let linked = 0;
  let unchanged = 0;
  const due = new Date();
  const today = due.toISOString();
  if (options?.startNow === false) due.setDate(due.getDate() + 1);
  for (const [key, draft] of unique) {
    const stored = existing.get(key);
    if (stored) {
      if (topicIds.every(id => stored.topicIds?.includes(id))) {
        unchanged++;
        continue;
      }
      linked++;
      passages.push({ ...stored, topicIds });
    } else {
      inserted++;
      // Curated cards carry their own schedule. Options apply only to newly saved passages.
      const initial = 'sm2' in draft ? draft : {
        ...draft, addedDate: today, status: 'learning' as const, attempts: 0, streak: 0,
        keyword: options?.keyword.trim() || undefined,
        sm2: { interval: 0, repetition: 0, efactor: 2.5, nextDueDate: due.toISOString() },
      };
      passages.push({ ...initial, id: crypto.randomUUID(), topicIds });
    }
  }
  return { passages, inserted, linked, unchanged };
}

export async function separateVerses(draft: PassageDraft) {
  const parsed = parseVerseRef(draft.ref);
  if (!parsed) throw new Error('Check the reference and try again.');
  const chapter = await fetchChapterVerses(draft.translation, parsed.bollsId, parsed.chapter);
  return parsed.verses.map(number => {
    const text = chapter.find(row => row.verse === number)?.text;
    if (!text) throw new Error('The entire range is unavailable. No verses were saved.');
    return { ref: BOOKS[parsed.bollsId - 1].name + ' ' + parsed.chapter + ':' + number, text, translation: draft.translation };
  });
}

export async function loadPassage(ref: string, translation: string) {
  const parsed = parseVerseRef(ref);
  const book = parsed && BOOKS[parsed.bollsId - 1];
  if (!parsed || !book || parsed.chapter > book.chapters) {
    throw new Error('Check the book, chapter and verses. Choose a range of up to 12 verses.');
  }
  const verses = [...parsed.verses].sort((a, b) => a - b);
  const text = await fetchVerseText(translation, { ...parsed, verses });
  return { ref: book.name + ' ' + parsed.chapter + ':' + formatVerseNumbers(verses), text, translation };
}

export async function loadCollection(
  source: Verse[], edition: string, saved: Verse[], signal: AbortSignal,
  onProgress: (count: number) => void, bundled: boolean,
) {
  const existing = new Map(saved.map(v => [passageKey(v), v]));
  const available: Verse[] = [];
  const missing: Verse[] = [];
  // Resolve a few chapters at a time, preserving the preset order. Each range
  // succeeds or fails as a whole. Only one write is made after all reads complete.
  for (let start = 0; start < source.length; start += 4) {
    signal.throwIfAborted();
    const batch = source.slice(start, start + 4);
    const results = await Promise.allSettled(batch.map(async item => {
      const match = existing.get(passageKey({ ref: item.ref, translation: edition }));
      if (match) return match;
      if (bundled && edition === item.translation && item.text.trim()) {
        const parsed = parseVerseRef(item.ref);
        const text = memoryVerseText(item.text, parsed?.bookId, parsed?.verses[0], edition);
        if (text) return { ...item, text };
      }
      return { ...item, ...await loadPassage(item.ref, edition) };
    }));
    signal.throwIfAborted();
    results.forEach((result, index) => {
      if (result.status === 'fulfilled') available.push(result.value);
      else missing.push(batch[index]);
    });
    onProgress(available.length + missing.length);
  }
  return { available, missing };
}
