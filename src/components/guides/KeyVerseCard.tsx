import React, { useEffect, useMemo, useState } from 'react';
import { useReadingNavigation } from './useReadingNavigation';
import { scriptureStyle } from './scriptureStyle';
import { AddVerseSheet } from '../layout/AddVerseSheet';
import { getBookName } from '../../utils/localization';
import { Check, Plus } from 'lucide-react';
import { useApp } from '../../context/AppContext';
import { BIBLE_VERSION_LABELS } from '../../data/bibleMap';
import { NT_BOOKS } from '../../data/ntBooks';
import { OT_BOOKS } from '../../data/otBooks';
import { fetchVerseText, formatVerseNumbers, parseVerseRef, stripWrappingQuotes } from '../../utils/verseText';
import type { GuideVerse } from '../../data/types';

const ALL_BOOKS = [...OT_BOOKS, ...NT_BOOKS];

interface KeyVerseCardProps {
  verse: GuideVerse;
  /** Guide id, used as the book for book-relative refs like "2:4". */
  bookId?: string;
  /** Override the global bible version for fetching this verse */
  preferredVersion?: string;
}

export const KeyVerseCard: React.FC<KeyVerseCardProps> = ({ verse, bookId, preferredVersion }) => {
  const { state } = useApp();
  const { openReading } = useReadingNavigation();
  const [save, setSave] = useState(false);
  const bibleVersion = preferredVersion || state.settings.bibleVersion || 'LSB';

  const parsedRef = useMemo(() => parseVerseRef(verse.ref, bookId), [verse.ref, bookId]);
  const storedText = useMemo(() => stripWrappingQuotes(verse.text), [verse.text]);

  // Holds the version the live text was loaded in, so the badge can never label a
  // verse with a version it wasn't fetched in (during a switch, or on fallback).
  const [live, setLive] = useState<{ version: string; text: string } | null>(null);

  useEffect(() => {
    if (!parsedRef) return;

    let cancelled = false;
    fetchVerseText(bibleVersion, parsedRef)
      .then(text => {
        if (!cancelled) setLive({ version: bibleVersion, text });
      })
      .catch(() => {
        // Offline, or the reference doesn't exist in this translation — the stored
        // snippet below stays on screen rather than blanking the card.
        if (!cancelled) setLive(null);
      });

    return () => { cancelled = true; };
  }, [parsedRef, bibleVersion]);

  const available = live?.version === bibleVersion ? live : null;
  const displayText = available?.text || storedText;
  const versionLabel = available ? (BIBLE_VERSION_LABELS[available.version] || available.version) : 'Study excerpt';

  // Written in the chapter reader's ref format ("Habakkuk 2:4") so the library treats
  // both entry points as the same passage.
  const libraryRef = useMemo(() => {
    if (!parsedRef) return null;
    const book = ALL_BOOKS.find(b => b.id === parsedRef.bookId);
    if (!book) return null;
    return `${book.name} ${parsedRef.chapter}:${formatVerseNumbers(parsedRef.verses)}`;
  }, [parsedRef]);

  const alreadySaved = state.verses.some(v => v.ref === libraryRef && v.translation === bibleVersion);
  const book = ALL_BOOKS.find(book => book.id === parsedRef?.bookId);
  const label = book && parsedRef
    ? `${getBookName(book.id, book.name, bibleVersion)} ${parsedRef.chapter}:${formatVerseNumbers(parsedRef.verses)}`
    : verse.ref;
  if (!displayText && !parsedRef) return null;

  return (
    <article className="bg-card rounded-3xl border border-card-border px-4 py-3">
      <div className="flex items-center flex-wrap gap-x-3 mb-1.5">
        <span className="font-semibold text-accent">{label}</span>
        <span className="text-sm text-secondary">{versionLabel}</span>
        {available && libraryRef && (
          <button
            type="button" onClick={() => setSave(true)} disabled={alreadySaved}
            className="ml-auto grid place-items-center size-12 rounded-full text-accent hover:bg-card-hover"
            aria-label={alreadySaved ? `${label} is saved` : `Save ${label}`}
          >
            {alreadySaved ? <Check size={21} /> : <Plus size={22} />}
          </button>
        )}
      </div>
      <p className="text-primary mb-1.5" style={scriptureStyle(state.settings)}>
        {displayText || 'Verse text unavailable'}
      </p>
      {verse.theme && <p className="text-sm text-secondary">{verse.theme}</p>}
      {parsedRef && (
        <button type="button" className="min-h-12 text-sm text-accent font-semibold hover:underline"
          aria-label={`Read ${label}`}
          onClick={() => openReading(parsedRef.bookId, parsedRef.chapter, parsedRef.verses[0], bibleVersion)}>
          Read in chapter
        </button>
      )}
      {save && libraryRef && available && <AddVerseSheet isOpen onClose={() => setSave(false)}
        preset={{ ref: libraryRef, text: available.text, translation: bibleVersion }} />}
    </article>
  );
};
