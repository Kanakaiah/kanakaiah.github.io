import corrections from '../../android/app/src/main/assets/bsb_lookup_corrections.json';
import { BOLLS_BIBLE_MAP } from '../data/bibleMap';
import { fromVerseIndex } from './verseConnections';
import { LOCALIZED_BOOK_NAMES } from './localization';
import { memoryVerseText } from './studyText';

// Shared "quote a verse in the reader's version" helpers, used anywhere the app shows
// verse text outside the chapter reader itself (guide key verses, cross-references,
// original word occurrences).

export interface ParsedVerseRef {
  /** Normalized book key, e.g. "habakkuk" or "1corinthians". */
  bookId: string;
  bollsId: number;
  chapter: number;
  verses: number[];
}

interface BollsVerse {
  verse: number;
  text: string;
}

const BOOK_ALIASES: Record<string, string> = {
  gen: 'genesis',
  ge: 'genesis',
  ex: 'exodus',
  exod: 'exodus',
  lev: 'leviticus',
  num: 'numbers',
  deut: 'deuteronomy',
  deu: 'deuteronomy',
  josh: 'joshua',
  judg: 'judges',
  jdg: 'judges',
  '1sam': '1samuel',
  '1sa': '1samuel',
  '2sam': '2samuel',
  '2sa': '2samuel',
  '1kgs': '1kings',
  '1ki': '1kings',
  '2kgs': '2kings',
  '2ki': '2kings',
  '1chr': '1chronicles',
  '1ch': '1chronicles',
  '2chr': '2chronicles',
  '2ch': '2chronicles',
  neh: 'nehemiah',
  est: 'esther',
  ps: 'psalms',
  psa: 'psalms',
  psalm: 'psalms',
  prov: 'proverbs',
  pro: 'proverbs',
  eccl: 'ecclesiastes',
  eccles: 'ecclesiastes',
  ecc: 'ecclesiastes',
  song: 'songofsolomon',
  songofsongs: 'songofsolomon',
  sng: 'songofsolomon',
  canticles: 'songofsolomon',
  isa: 'isaiah',
  jer: 'jeremiah',
  lam: 'lamentations',
  ezek: 'ezekiel',
  ezk: 'ezekiel',
  dan: 'daniel',
  hos: 'hosea',
  obad: 'obadiah',
  oba: 'obadiah',
  jon: 'jonah',
  mic: 'micah',
  nah: 'nahum',
  nam: 'nahum',
  hab: 'habakkuk',
  zeph: 'zephaniah',
  zep: 'zephaniah',
  hag: 'haggai',
  zech: 'zechariah',
  zec: 'zechariah',
  mal: 'malachi',
  matt: 'matthew',
  mat: 'matthew',
  mk: 'mark',
  mrk: 'mark',
  lk: 'luke',
  luk: 'luke',
  jn: 'john',
  jhn: 'john',
  act: 'acts',
  rom: 'romans',
  '1cor': '1corinthians',
  '1co': '1corinthians',
  '2cor': '2corinthians',
  '2co': '2corinthians',
  gal: 'galatians',
  eph: 'ephesians',
  phil: 'philippians',
  php: 'philippians',
  col: 'colossians',
  '1thess': '1thessalonians',
  '1th': '1thessalonians',
  '2thess': '2thessalonians',
  '2th': '2thessalonians',
  '1tim': '1timothy',
  '1ti': '1timothy',
  '2tim': '2timothy',
  '2ti': '2timothy',
  tit: 'titus',
  philem: 'philemon',
  phm: 'philemon',
  heb: 'hebrews',
  jas: 'james',
  '1pet': '1peter',
  '1pe': '1peter',
  '2pet': '2peter',
  '2pe': '2peter',
  '1jn': '1john',
  '2jn': '2john',
  '3jn': '3john',
  jud: 'jude',
  rev: 'revelation',
  revelations: 'revelation',
};

const normalizeBookName = (name: string) => {
  if (/\P{ASCII}/u.test(name)) {
    for (const names of Object.values(LOCALIZED_BOOK_NAMES)) {
      const book = Object.entries(names).find(([, title]) => title === name.trim());
      if (book) return book[0];
    }
  }
  const key = name.toLowerCase().replace(/[^a-z0-9]/g, '');
  return BOOK_ALIASES[key] || key;
};

export interface ParsedChapterRef {
  bookId: string;
  bollsId: number;
  chapter: number;
}

/** Parses a chapter-only reference like "John 3" or "Gen 1" (ignores refs with ":verse"). */
export function parseChapterRef(ref: string, fallbackBookId?: string): ParsedChapterRef | null {
  if (!ref || ref.includes(':')) return null;
  const match = ref.trim().match(/^(?:(.+?)\s+)?(\d+)$/);
  if (!match) return null;

  const [, bookName, chapterStr] = match;
  const bookKey = bookName ? normalizeBookName(bookName) : normalizeBookName(fallbackBookId || '');
  const bollsId = BOLLS_BIBLE_MAP[bookKey];
  if (!bollsId) return null;

  const chapter = parseInt(chapterStr, 10);
  if (!chapter) return null;

  return { bookId: bookKey, bollsId, chapter };
}

// Guards against a typo like "3:1-999" pulling half a chapter into a key-verse card.
const MAX_RANGE_LENGTH = 12;

export function parseVerseRef(ref: string, fallbackBookId?: string): ParsedVerseRef | null {
  if (!ref) return null;

  const match = ref.trim().match(/^(?:(.+?)\s+)?(\d+):([\d\s,–—-]+)$/);
  if (!match) return null;

  const [, bookName, chapterStr, versePart] = match;
  const bookKey = bookName ? normalizeBookName(bookName) : normalizeBookName(fallbackBookId || '');
  const bollsId = BOLLS_BIBLE_MAP[bookKey];
  if (!bollsId) return null;

  const chapter = parseInt(chapterStr, 10);
  if (!chapter) return null;

  const verses: number[] = [];
  for (const segment of versePart.split(',')) {
    const range = segment.trim().match(/^(\d+)(?:\s*[–—-]\s*(\d+))?$/);
    if (!range) return null;

    const start = parseInt(range[1], 10);
    const end = range[2] ? parseInt(range[2], 10) : start;
    if (!start || end < start || end - start >= MAX_RANGE_LENGTH) return null;

    for (let v = start; v <= end; v++) {
      if (!verses.includes(v)) verses.push(v);
    }
  }

  return verses.length ? { bookId: bookKey, bollsId, chapter, verses } : null;
}

export function formatVerseNumbers(verses: number[]): string {
  const sorted = [...verses].sort((a, b) => a - b);
  const isContiguous = sorted.every((v, i) => i === 0 || v === sorted[i - 1] + 1);

  if (sorted.length > 1 && isContiguous) return `${sorted[0]}-${sorted[sorted.length - 1]}`;
  return sorted.join(',');
}

// Book-level cache for static offline JSON files (/bible/{folder}/{bollsId}.json)
const localBookCache = new Map<string, Promise<Record<string, BollsVerse[]>>>();
// Chapter-level cache for all translations
const chapterCache = new Map<string, Promise<BollsVerse[]>>();

const bsbCorrections: Record<string, string> = corrections;

export function localBook(vUpper: string, bollsId: number) {
  const folder = vUpper === 'TELIRV' ? 'telugu_irv' : vUpper === 'TBSI' ? 'tamil_bsi' : 'bsb';
  const bookKey = `${folder}:${bollsId}`;
  let bookPromise = localBookCache.get(bookKey);
  if (!bookPromise) {
    const base = (import.meta.env.BASE_URL || '/').replace(/\/+$/, '');
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 15000);
    bookPromise = fetch(`${base}/bible/${folder}/${bollsId}.json`, { signal: controller.signal }).then(async res => {
      if (!res.ok) throw new Error('Failed to fetch local Bible book.');
      const data: Record<string, BollsVerse[]> = await res.json();
      // Share Android's verified BSB footnote corrections with Reader, Lookup,
      // key verses, Save and practice imports. Never change existing saved text.
      if (vUpper === 'BSB') {
        for (const [chapter, verses] of Object.entries(data)) {
          for (const verse of verses) {
            verse.text = bsbCorrections[`${bollsId}:${chapter}:${verse.verse}`] ?? verse.text;
            if (bollsId === 19 && chapter === '14' && verse.verse === 1) {
              verse.text = verse.text.replace('The foolsays', 'The fool says');
            }
          }
        }
      }
      return data;
    }).finally(() => clearTimeout(timeout));
    bookPromise.catch(() => localBookCache.delete(bookKey));
    localBookCache.set(bookKey, bookPromise);
  }
  return bookPromise;
}

function fetchChapter(version: string, bollsId: number, chapter: number): Promise<BollsVerse[]> {
  const cacheKey = `${version}:${bollsId}:${chapter}`;
  const cached = chapterCache.get(cacheKey);
  if (cached) return cached;

  let pending: Promise<BollsVerse[]>;

  if (version.toUpperCase() === 'TELIRV' || version.toUpperCase() === 'TBSI' || version.toUpperCase() === 'BSB') {
    const vUpper = version.toUpperCase();
    const bookPromise = localBook(vUpper, bollsId);
    pending = bookPromise.then(bookData => {
      const verses = bookData[String(chapter)];
      if (!verses) throw new Error('Missing chapter in local Bible file.');
      return verses;
    });
  } else {
    pending = fetch(`https://bolls.life/get-text/${version}/${bollsId}/${chapter}/`)
      .then(res => {
        if (!res.ok) throw new Error('Failed to fetch verse text.');
        return res.json();
      });
  }

  pending.catch(() => chapterCache.delete(cacheKey));
  chapterCache.set(cacheKey, pending);
  return pending;
}

function toPlainText(html: string, bookId?: string | number, verse?: number, version?: string): string {
  return memoryVerseText(html, bookId, verse, version);
}

export interface PlainChapterVerse {
  verse: number;
  text: string;
}

/** Fetches every verse in a chapter with clean plain text for the selected version. */
export async function fetchChapterVerses(
  version: string,
  bollsId: number,
  chapter: number
): Promise<PlainChapterVerse[]> {
  const chapterData = await fetchChapter(version, bollsId, chapter);
  return chapterData
    .map(v => ({
      verse: v.verse,
      text: toPlainText(v.text, bollsId, v.verse, version),
    }))
    .filter(v => Boolean(v.text));
}

export interface BibleSearchHit {
  bollsId: number;
  chapter: number;
  verse: number;
  text: string;
}

/** Keep matches and wording in the selected edition. A different edition's index
 * can return a completely different set of verses, especially for Telugu and Tamil. */
export async function searchBibleByKeyword(
  version: string, query: string, limit = 30, signal?: AbortSignal
): Promise<BibleSearchHit[]> {
  const cleanQuery = query.trim().normalize().toLowerCase().replace(/\s+/g, ' ');
  if (!cleanQuery || limit < 1) return [];
  const edition = version.toUpperCase();
  if (['BSB', 'TELIRV', 'TBSI'].includes(edition)) {
    const hits: BibleSearchHit[] = [];
    const books = Object.values(BOLLS_BIBLE_MAP).sort((a, b) => a - b);
    // Read in small groups in canonical order. Reuse the book requests used by
    // reference searches, and stop as soon as the result limit has been reached.
    for (let start = 0; start < books.length; start += 4) {
      signal?.throwIfAborted();
      const group = books.slice(start, start + 4);
      const data = await Promise.allSettled(group.map(id => localBook(edition, id)));
      for (const [index, book] of data.entries()) {
        signal?.throwIfAborted();
        if (book.status === 'rejected') {
          throw new Error(`Some books in ${edition} could not be loaded. Reconnect and try again.`);
        }
        const bollsId = group[index];
        for (const [chapter, verses] of Object.entries(book.value)) {
          for (const verse of verses) {
            const text = toPlainText(verse.text, bollsId, verse.verse, edition);
            if (text.normalize().toLowerCase().includes(cleanQuery)) {
              hits.push({ bollsId, chapter: Number(chapter), verse: verse.verse, text });
              if (hits.length >= limit) return hits;
            }
          }
        }
      }
    }
    return hits;
  }

  const res = await fetch(`https://bolls.life/search/${edition}/?search=${encodeURIComponent(cleanQuery)}`, { signal });
  if (!res.ok) throw new Error(`Search is unavailable in ${edition}. Please try again.`);
  const rows: Array<{ book: number; chapter: number; verse: number; text: string }> = await res.json();
  return rows.slice(0, limit).map(r => ({
    bollsId: r.book,
    chapter: r.chapter,
    verse: r.verse,
    text: toPlainText(r.text, r.book, r.verse, edition),
  })).filter(hit => hit.text);
}

/** Fetches the referenced verses in `version` and joins them into one quotable line. */
export async function fetchVerseText(version: string, ref: ParsedVerseRef): Promise<string> {
  const chapterData = await fetchChapter(version, ref.bollsId, ref.chapter);

  const parts = ref.verses.map(n => {
    const verse = chapterData.find(v => v.verse === n);
    return verse ? toPlainText(verse.text, ref.bollsId, n, version) : '';
  });
  if (parts.length === 0 || parts.some(text => !text)) {
    throw new Error(`The complete passage is unavailable in ${version}. Check the reference or try another version.`);
  }
  return parts.join(' ');
}

export interface PassageSnippetVerse {
  vid: number;
  bollsId: number;
  bookName: string;
  chapter: number;
  verse: number;
  text: string;
}

export interface PassageSnippetResult {
  verses: PassageSnippetVerse[];
  moreCount: number;
}

/**
 * Fetches up to `maxVerses` (default 12, matching `trekhleb/bible-cross-references`)
 * from an inclusive `startVid..endVid` range so multi-verse passages render with
 * superscript verse numbers and `+ N more verses` when truncated.
 */
export async function fetchPassageRangeSnippet(
  version: string,
  startVid: number,
  endVid: number,
  maxVerses = 12
): Promise<PassageSnippetResult> {
  const lastVid = Math.min(endVid, startVid + maxVerses - 1);
  const moreCount = Math.max(0, endVid - lastVid);
  const vids: number[] = [];
  for (let v = startVid; v <= lastVid; v++) {
    vids.push(v);
  }

  // Group required chapters so each distinct (bollsId, chapter) is fetched once
  const chapterMap = new Map<string, Promise<BollsVerse[]>>();
  for (const vid of vids) {
    const coord = fromVerseIndex(vid);
    const key = `${coord.bollsId}:${coord.chapter}`;
    if (!chapterMap.has(key)) {
      chapterMap.set(key, fetchChapter(version, coord.bollsId, coord.chapter));
    }
  }

  const verses: PassageSnippetVerse[] = [];
  for (const vid of vids) {
    const coord = fromVerseIndex(vid);
    const key = `${coord.bollsId}:${coord.chapter}`;
    const chVerses = await chapterMap.get(key)!;
    const found = chVerses.find(v => v.verse === coord.verse);
    verses.push({
      vid,
      bollsId: coord.bollsId,
      bookName: coord.bookName,
      chapter: coord.chapter,
      verse: coord.verse,
      text: found ? toPlainText(found.text, coord.bollsId, coord.verse, version) : '',
    });
  }

  return { verses, moreCount };
}

export function stripWrappingQuotes(text: string): string {
  return text ? text.trim().replace(/^["“”]+|["“”]+$/g, '').trim() : '';
}
