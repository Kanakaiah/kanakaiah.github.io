import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Check, Search, X } from 'lucide-react';
import { Modal } from '../ui/Modal';
import { OT_BOOKS, type OTBook } from '../../data/otBooks';
import { NT_BOOKS, type NTBook } from '../../data/ntBooks';
import { BOOK_SHORT } from '../../data/bibleMap';
import { getBookName } from '../../utils/localization';

type AnyBook = OTBook | NTBook;

const ALL_BOOKS: AnyBook[] = [...OT_BOOKS, ...NT_BOOKS];

interface GuideBookPickerProps {
  isOpen: boolean;
  selectedBookId: string | null;
  bibleVersion?: string;
  onClose: () => void;
  onSelect: (bookId: string) => void;
}

/**
 * Android-parity book picker bottom sheet with cover thumbnails, testament filters,
 * section headers, localized names, and cross-testament search across all 66 books.
 */
export const GuideBookPicker: React.FC<GuideBookPickerProps> = ({
  isOpen,
  selectedBookId,
  bibleVersion,
  onClose,
  onSelect,
}) => {
  const initialTestament: 'OT' | 'NT' = useMemo(() => {
    if (selectedBookId && NT_BOOKS.some(b => b.id === selectedBookId)) return 'NT';
    return 'OT';
  }, [selectedBookId]);

  const [query, setQuery] = useState('');
  const [testament, setTestament] = useState<'OT' | 'NT'>(initialTestament);
  const selectedRowRef = useRef<HTMLButtonElement | null>(null);

  useEffect(() => {
    if (isOpen) {
      setQuery('');
      setTestament(initialTestament);
    }
  }, [isOpen, initialTestament]);

  useEffect(() => {
    if (!isOpen || query.trim()) return;
    const raf = requestAnimationFrame(() => {
      selectedRowRef.current?.scrollIntoView({ block: 'center', behavior: 'instant' as ScrollBehavior });
    });
    return () => cancelAnimationFrame(raf);
  }, [isOpen, testament, query]);

  const filteredBooks = useMemo(() => {
    const clean = query.trim().toLowerCase().replace(/\s+/g, '');
    if (!clean) {
      return testament === 'OT' ? OT_BOOKS : NT_BOOKS;
    }
    return ALL_BOOKS.filter(book => {
      const localized = getBookName(book.id, book.name, bibleVersion);
      const short = BOOK_SHORT[book.id] || '';
      return [book.name, localized, short, book.themeWord, book.keyWord]
        .filter(Boolean)
        .some(field => field.toLowerCase().replace(/\s+/g, '').includes(clean));
    });
  }, [query, testament, bibleVersion]);

  const isSearching = query.trim().length > 0;

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      variant="sheet"
      size="md"
      zIndexClass="z-[75]"
      title="Choose book"
      subtitle="Jump to any of the 66 books"
    >
      <div className="flex flex-col">
        {/* Sticky Search & Testament Controls */}
        <div className="sticky top-0 z-10 bg-card px-5 pt-3 pb-3 border-b border-card-border flex flex-col gap-3">
          <div className="relative">
            <Search className="w-4 h-4 text-muted absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={query}
              onChange={e => setQuery(e.target.value)}
              placeholder="Find a book"
              aria-label="Find a book"
              className="w-full min-h-[44px] pl-10 pr-10 py-2 rounded-full bg-card-elevated border border-card-border text-sm text-primary placeholder:text-muted focus:outline-none focus:border-accent transition-colors"
            />
            {query && (
              <button
                type="button"
                onClick={() => setQuery('')}
                aria-label="Clear book search"
                className="absolute right-1.5 top-1/2 -translate-y-1/2 min-w-[36px] min-h-[36px] flex items-center justify-center rounded-full text-muted hover:text-primary"
              >
                <X className="w-4 h-4" />
              </button>
            )}
          </div>

          {!isSearching ? (
            <div className="flex items-center gap-2">
              {([
                { key: 'OT', label: 'Old Testament' },
                { key: 'NT', label: 'New Testament' },
              ] as const).map(opt => {
                const active = testament === opt.key;
                return (
                  <button
                    key={opt.key}
                    type="button"
                    onClick={() => setTestament(opt.key)}
                    className={`min-h-[38px] px-4 py-1.5 rounded-full border text-xs font-semibold transition-colors ${
                      active
                        ? 'bg-accent/15 border-accent text-accent'
                        : 'bg-card-elevated border-card-border text-secondary hover:text-primary'
                    }`}
                  >
                    {opt.label}
                  </button>
                );
              })}
            </div>
          ) : (
            <p className="text-xs font-medium text-muted">
              Searching all {ALL_BOOKS.length} books
            </p>
          )}
        </div>

        {/* Scrollable Book List */}
        <div className="px-4 py-3 flex flex-col gap-1" role="radiogroup" aria-label="Bible books">
          {filteredBooks.length === 0 ? (
            <p className="text-sm text-secondary text-center py-10">
              No books found. Try another name.
            </p>
          ) : (
            filteredBooks.map((book, idx) => {
              const isOT = OT_BOOKS.some(b => b.id === book.id);
              const groupLabel = isSearching
                ? (isOT ? 'Old Testament' : 'New Testament')
                : book.section;
              const prevBook = idx > 0 ? filteredBooks[idx - 1] : null;
              const prevIsOT = prevBook ? OT_BOOKS.some(b => b.id === prevBook.id) : null;
              const showGroupHeader =
                idx === 0 ||
                (isSearching ? prevIsOT !== isOT : prevBook?.section !== book.section);
              const isSelected = book.id === selectedBookId;
              const displayName = getBookName(book.id, book.name, bibleVersion);

              return (
                <React.Fragment key={book.id}>
                  {showGroupHeader && (
                    <div className="px-2 pt-3 pb-1 text-xs font-bold uppercase tracking-wider text-muted">
                      {groupLabel}
                    </div>
                  )}
                  <button
                    ref={isSelected ? selectedRowRef : undefined}
                    type="button"
                    role="radio"
                    aria-checked={isSelected}
                    onClick={() => {
                      onSelect(book.id);
                      onClose();
                    }}
                    className={`w-full flex items-center gap-3 px-2.5 py-2.5 rounded-2xl text-left transition-colors border ${
                      isSelected
                        ? 'bg-accent/12 border-accent/35'
                        : 'bg-transparent border-transparent hover:bg-card-hover'
                    }`}
                  >
                    <img
                      src={book.image}
                      alt=""
                      loading="lazy"
                      className="w-[52px] h-[40px] rounded-lg object-cover object-top bg-card-elevated shrink-0 border border-card-border/60"
                    />
                    <div className="flex-1 min-w-0">
                      <div className="flex items-baseline flex-wrap gap-x-2 gap-y-0.5">
                        <span className={`text-sm font-heading font-bold truncate ${isSelected ? 'text-accent' : 'text-primary'}`}>
                          {displayName}
                        </span>
                        <span className="text-xs text-muted tabular-nums shrink-0">
                          {book.chapters} {book.chapters === 1 ? 'chapter' : 'chapters'}
                        </span>
                      </div>
                      {book.themeWord && (
                        <p className={`text-xs truncate mt-0.5 ${isSelected ? 'text-primary/90 font-medium' : 'text-secondary'}`}>
                          {book.themeWord}
                        </p>
                      )}
                    </div>
                    {isSelected && <Check className="w-5 h-5 text-accent shrink-0" />}
                  </button>
                </React.Fragment>
              );
            })
          )}
        </div>
      </div>
    </Modal>
  );
};
