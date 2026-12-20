import { OT_BOOKS } from '../../data/otBooks';
import { NT_BOOKS } from '../../data/ntBooks';
import {
  parseVerseRef,
  parseChapterRef,
  fetchVerseText,
  fetchChapterVerses,
  searchBibleByKeyword,
  formatVerseNumbers,
} from '../../utils/verseText';
import { getBookName } from '../../utils/localization';

const ALL_BOOKS = [...OT_BOOKS, ...NT_BOOKS];


export interface Hit {
  reference: string;
  bookId: string;
  chapter: number;
  verse: number;
  text: string;
}

export interface VerseResults {
  kind: 'verses';
  hits: Hit[];
  wholeChapter?: boolean;
  keyword?: boolean;
}

export const HIT_LIMIT = 50;

export async function searchVerses(query: string, edition: string, signal: AbortSignal): Promise<VerseResults> {
  const chapter = parseChapterRef(query);
  if (chapter) {
    const book = ALL_BOOKS.find(b => b.id === chapter.bookId);
    if (!book || chapter.chapter > book.chapters) throw new Error('Check the chapter number and try again.');
    const verses = await fetchChapterVerses(edition, chapter.bollsId, chapter.chapter);
    return {
      kind: 'verses', wholeChapter: true,
      hits: verses.map(v => ({
        reference: `${book.name} ${chapter.chapter}:${v.verse}`,
        bookId: book.id, chapter: chapter.chapter, verse: v.verse, text: v.text,
      })),
    };
  }

  const parts = query.replace(/[–—]/g, '-').split(';').map(s => s.trim()).filter(Boolean);
  let lastBook: string | undefined;
  const refs = parts.map(part => {
    const ref = parseVerseRef(part.replace(/(\d)\s+(?=\d)/g, '$1,'), lastBook);
    if (ref) lastBook = ref.bookId;
    return ref;
  });
  if (refs.some(Boolean) || query.includes(':')) {
    const hits: Hit[] = [];
    for (const [i, parsed] of refs.entries()) {
      signal.throwIfAborted();
      // Resolve unfamiliar spellings to coordinates only. The displayed text always
      // comes from the chosen edition, including multi-reference searches.
      let ref = parsed;
      if (!ref && refs.some(Boolean)) {
        const res = await fetch(`https://bible-api.com/${encodeURIComponent(parts[i])}?translation=web`, { signal });
        if (res.ok) {
          const data: { verses?: { book_name: string; chapter: number; verse: number }[] } = await res.json();
          const first = data.verses?.[0];
          if (first && data.verses?.every(v => v.book_name === first.book_name && v.chapter === first.chapter)) {
            const parsedBook = parseVerseRef(`${first.book_name} ${first.chapter}:${first.verse}`);
            if (parsedBook) ref = { ...parsedBook, verses: data.verses.map(v => v.verse) };
          }
        }
      }
      if (!ref) throw new Error(`Check the reference “${parts[i]}”. Try a verse or a shorter range.`);
      const book = ALL_BOOKS.find(b => b.id === ref.bookId);
      if (!book || ref.chapter > book.chapters) throw new Error('Check the book and chapter and try again.');
      const numbers = [...ref.verses].sort((a, b) => a - b);
      hits.push({
        reference: `${book.name} ${ref.chapter}:${formatVerseNumbers(numbers)}`,
        bookId: book.id, chapter: ref.chapter, verse: numbers[0],
        text: await fetchVerseText(edition, { ...ref, verses: numbers }),
      });
    }
    return { kind: 'verses', hits };
  }

  const rows = await searchBibleByKeyword(edition, query, HIT_LIMIT, signal);
  return {
    kind: 'verses', keyword: true,
    hits: rows.flatMap(row => {
      const book = ALL_BOOKS[row.bollsId - 1];
      return !book ? [] : [{
        reference: `${book.name} ${row.chapter}:${row.verse}`,
        bookId: book.id, chapter: row.chapter, verse: row.verse, text: row.text,
      }];
    }),
  };
}

export function localizedReference(hit: Hit, edition: string) {
  const name = ALL_BOOKS.find(book => book.id === hit.bookId)?.name || hit.bookId;
  return getBookName(hit.bookId, name, edition) + hit.reference.slice(name.length);
}
