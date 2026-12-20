import React, { useState, useMemo, useEffect, useRef } from 'react';
import { ChevronRight, ChevronDown, ChevronUp, BookOpen, Globe, Headphones, PlayCircle, Radio, Search, ChevronLeft, ArrowLeft, X, Eye, EyeOff, Plus, Loader2, Settings, SlidersHorizontal } from 'lucide-react';
import { useSearchParams, useNavigate, useParams, useLocation } from 'react-router-dom';
import { guidePath, parseReaderRef, readerPathFromLegacyParams } from '../utils/readerRoute';
import { NT_STUDY_GUIDES } from '../data/guides';
import { OT_STUDY_GUIDES } from '../data/otGuides';
import { NT_BOOKS } from '../data/ntBooks';
import { OT_BOOKS } from '../data/otBooks';
import { BibleBrowser, BookCard } from '../components/guides/BibleBrowser';
import { useReadingNavigation } from '../components/guides/useReadingNavigation';
import { ChapterReader } from '../components/guides/ChapterReader';
import { MemorySentence } from '../components/guides/MemorySentence';
import { KeyVerseCard } from '../components/guides/KeyVerseCard';
import { RecordCards } from '../components/guides/RecordCards';
import { CommentaryModal, TheologiansModal } from '../components/guides/StudyToolsSheet';
import { GuideBookPicker } from '../components/guides/GuideBookPicker';
import { ChainDrill, type ChainAnchor } from '../components/practice/ChainDrill';
import { GalleryLayoutToggle, SHARED_GALLERY_COLUMNS_KEY, galleryGridClass, useGalleryColumns } from '../utils/galleryView';
import { CustomSelect } from '../components/ui/CustomSelect';
import { TRANSLATION_OPTIONS } from '../data/bibleMap';
import { fetchVerseText, formatVerseNumbers, parseVerseRef } from '../utils/verseText';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/ui/Modal';
import { CollectionCreator } from '../components/dashboard/CollectionControls';
import { matchingCollection } from '../components/dashboard/passages';
import { prepareSave, type PassageDraft } from '../components/dashboard/savePassages';
import { Button } from '../components/ui/Button';
import { ManageTopicsModal } from '../components/dashboard/ManageTopicsModal';

const ALL_BOOKS = [...OT_BOOKS, ...NT_BOOKS];

type TestamentFilter = 'ALL' | 'OT' | 'NT';

const testaments: [TestamentFilter, string][] = [['ALL', 'All books'], ['OT', 'Old Testament'], ['NT', 'New Testament']];

interface LibraryView {
  key: string;
  activeTab: 'books' | 'guides';
  searchQuery: string;
  testamentFilter: TestamentFilter;
  sectionFilter: string;
  filtersOpen: boolean;
  coversOnlyMode: boolean;
  collapsedSections: Record<string, boolean>;
  collapsedSections2: Record<string, boolean>;
}

// Keep the last browsing context when a Reader, search or guide is closed.
let lastLibrary: LibraryView | null = null;

const LIBRARY_SECTION_GROUPS: {
  label: string;
  testament: 'OT' | 'NT';
  sections: string[];
}[] = [
  { label: 'Pentateuch', testament: 'OT', sections: ['Pentateuch'] },
  { label: 'Historical', testament: 'OT', sections: ['Historical Books'] },
  { label: 'Wisdom & Poetry', testament: 'OT', sections: ['Wisdom Literature'] },
  { label: 'Major Prophets', testament: 'OT', sections: ['Major Prophets'] },
  { label: 'Minor Prophets', testament: 'OT', sections: ['Minor Prophets'] },
  { label: 'Gospels', testament: 'NT', sections: ['Gospels'] },
  { label: 'History', testament: 'NT', sections: ['Acts'] },
  { label: 'Pauline Epistles', testament: 'NT', sections: ['Paul — Major', 'Paul — Minor', 'Pastorals'] },
  { label: 'General Epistles', testament: 'NT', sections: ['General Epistles', "John's Letters", 'Last Stand'] },
  { label: 'Prophecy', testament: 'NT', sections: ['Apocalypse'] },
];

// The index used to filter on book.name alone, so typing "burning bush" or
// "beginning" — the exact mnemonic vocabulary this app teaches — turned up
// nothing here even though the testament browser one level down already matched
// it. Same fields, same order, as BibleBrowser.tsx's own search, plus subtitle.
function matchesBookSearch(book: { name: string; themeWord: string; keyWord: string; subtitle: string }, query: string): boolean {
  const q = query.trim().toLowerCase();
  if (!q) return true;
  return [book.name, book.themeWord, book.keyWord, book.subtitle].some(field => field.toLowerCase().includes(q));
}

// Special sentinel IDs
const BIBLE_BROWSER_NT = '__bible-browser-nt__';
const BIBLE_BROWSER_OT = '__bible-browser-ot__';

// The two testament browsers are views, not guides, so they get readable slugs rather
// than the internal sentinels showing up in the address bar.
const BROWSER_ID_TO_SLUG: Record<string, string> = {
  [BIBLE_BROWSER_NT]: 'new-testament',
  [BIBLE_BROWSER_OT]: 'old-testament',
};
const BROWSER_SLUG_TO_ID: Record<string, string> = {
  'new-testament': BIBLE_BROWSER_NT,
  'old-testament': BIBLE_BROWSER_OT,
};

import { BOOK_SHORT } from '../data/bibleMap';
import { getBookName } from '../utils/localization';
import { GUIDE_SECTIONS, SECTIONED_CATEGORIES } from '../data/guideSections';
import { DISTRIBUTION_COLORS, divisionForSection } from '../data/palette';
import { useApp } from '../context/AppContext';
import { useMastery, masteryOf, type BookMasteryCounts } from '../utils/mastery';
import { useFocusTrap } from '../utils/useFocusTrap';
import { chapterProgressKey, blockProgressKey } from '../types/models';
import { isDue } from '../utils/sm2';


// Android-parity chapter artwork card: crisp 4:3 plate opens the Bible chapter directly,
// while the expandable anchor row below reveals/hides the mnemonic word and scene without
// cluttering chapter cards with Blank / Hard / Good / Easy grading buttons.
const ChapterAnchorCard = ({
  anchor, guideId, revealed, onReveal, prevWord, nextWord,
}: {
  anchor: any;
  guideId: string;
  revealed: boolean;
  onReveal: () => void;
  prevWord?: string | null;
  nextWord?: string | null;
}) => {
  const [imgSrc, setImgSrc] = useState(`/chapters/${guideId}/ch${anchor.ch}.png`);
  const [imgErr, setImgErr] = useState(false);
  const { openReading } = useReadingNavigation();

  useEffect(() => {
    setImgSrc(`/chapters/${guideId}/ch${anchor.ch}.png`);
    setImgErr(false);
  }, [guideId, anchor.ch]);

  const handleImageError = () => {
    if (imgSrc.endsWith('.png')) {
      setImgSrc(`/chapters/${guideId}/ch${anchor.ch}.jpg`);
    } else {
      setImgErr(true);
    }
  };

  const handleOpenChapter = () => openReading(guideId, anchor.ch);

  return (
    <div
      id={`chapter-anchor-${anchor.ch}`}
      className="group flex flex-col bg-card border border-card-border rounded-[20px] overflow-hidden hover:border-card-border-hover transition-colors"
    >
      {/* Crisp 4:3 Chapter Artwork — tapping directly opens the Bible chapter */}
      <button
        type="button"
        onClick={handleOpenChapter}
        aria-label={`Read chapter ${anchor.ch}`}
        className="relative aspect-[4/3] w-full bg-card-elevated overflow-hidden text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-accent"
      >
        {!imgErr ? (
          <img
            src={imgSrc}
            alt={`Chapter ${anchor.ch}`}
            loading="lazy"
            onError={handleImageError}
            className="absolute inset-0 w-full h-full object-cover object-top"
          />
        ) : (
          <div className="absolute inset-0 flex items-center justify-center">
            <span className="text-sm text-secondary">Picture unavailable</span>
          </div>
        )}
        <span className="absolute top-2.5 left-2.5 min-w-[28px] min-h-[28px] px-2 py-0.5 rounded-full bg-background/90 border border-card-border flex items-center justify-center font-bold text-xs text-primary tabular-nums">
          {anchor.ch}
        </span>
      </button>

      {/* Expandable Anchor Toggle Row */}
      <button
        type="button"
        onClick={onReveal}
        aria-expanded={revealed}
        aria-label={revealed ? `Hide anchor for chapter ${anchor.ch}` : `Show anchor for chapter ${anchor.ch}`}
        className="w-full min-h-[48px] px-4 py-2.5 flex items-center justify-between gap-2 text-left hover:bg-card-hover/60 transition-colors"
      >
        <span className={`font-semibold [overflow-wrap:anywhere] ${revealed ? 'text-sm uppercase text-accent' : 'text-xs font-bold text-accent'}`}>
          {revealed ? anchor.word : 'Show anchor'}
        </span>
        {revealed ? (
          <ChevronUp className="w-4 h-4 text-accent shrink-0" />
        ) : (
          <ChevronDown className="w-4 h-4 text-accent shrink-0" />
        )}
      </button>

      {/* Revealed Anchor Scene & Chain Context */}
      {revealed && (
        <div className="px-4 pb-4 flex flex-col gap-1.5">
          <p className="text-sm text-secondary italic font-serif leading-relaxed">{anchor.scene}</p>
          {(prevWord || nextWord) && (
            <p className="text-xs text-muted mt-0.5 truncate">
              {prevWord ? <>After <span className="font-semibold text-secondary">{prevWord}</span></> : null}
              {prevWord && nextWord ? ' · ' : null}
              {nextWord ? <>Before <span className="font-semibold text-secondary">{nextWord}</span></> : null}
            </p>
          )}
        </div>
      )}
    </div>
  );
};

// Full two-column Bible book index. Extracted from the book-guide view so the Bible
// landing page's bottom bar can open the same one, rather than the two levels
// offering different ways to jump between books.
const BibleIndexModal: React.FC<{
  isOpen: boolean;
  selectedId: string | null;
  onSelect: (bookId: string) => void;
  onClose: () => void;
  mastery: Record<string, BookMasteryCounts>;
}> = ({ isOpen, selectedId, onSelect, onClose, mastery }) => {
  const { state } = useApp();
  const trapRef = useFocusTrap<HTMLDivElement>(isOpen);
  // Above the early return, because hooks cannot be conditional. This overlay was a
  // bare fixed div: Escape did nothing, the page behind it still scrolled, and nothing
  // announced a dialog. It is the most-opened list in the app — three screens reach it.
  useEffect(() => {
    if (!isOpen) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose(); };
    document.addEventListener('keydown', onKey);
    document.body.style.overflow = 'hidden';
    return () => {
      document.removeEventListener('keydown', onKey);
      document.body.style.overflow = '';
    };
  }, [isOpen, onClose]);

  if (!isOpen) return null;
  return (
    <div
      ref={trapRef}
      role="dialog"
      aria-modal="true"
      aria-label="Bible books index"
      className="fixed top-0 left-0 right-0 z-[70] flex flex-col bg-background animate-[fadeIn_0.2s_ease-out]"
      style={{ height: 'var(--app-height)' }}
    >
      <div
        className="flex items-center justify-between px-4 sm:px-5 pb-3.5 border-b border-card-border shrink-0"
        style={{ paddingTop: 'calc(env(safe-area-inset-top, 0px) + 0.75rem)' }}
      >
        <button
          type="button"
          onClick={onClose}
          className="min-w-[44px] min-h-12 -ml-1.5 rounded-xl flex items-center justify-center hover:bg-card-hover transition-colors shrink-0"
          aria-label="Close index"
        >
          <X className="w-5 h-5 text-secondary" />
        </button>
        <span className="flex-1 text-center text-base font-heading font-bold text-primary tracking-tight">Bible Books</span>
        <div className="w-11 shrink-0" aria-hidden="true" />
      </div>

      <div
        className="flex-1 overflow-y-auto px-4 py-3"
        style={{ paddingBottom: 'calc(env(safe-area-inset-bottom, 0px) + 2rem)' }}
      >
        <div className="grid grid-cols-2 mb-2">
          <span className="text-right pr-4 text-[10px] font-bold text-muted uppercase tracking-widest">Old Testament</span>
          <span className="text-left pl-4 text-[10px] font-bold text-muted uppercase tracking-widest">New Testament</span>
        </div>

        <div className="grid grid-cols-2">
          {(() => {
            const rows: React.ReactNode[] = [];
            const maxLen = Math.max(OT_BOOKS.length, NT_BOOKS.length);

            for (let i = 0; i < maxLen; i++) {
              const ot = i < OT_BOOKS.length ? OT_BOOKS[i] : null;
              const nt = i < NT_BOOKS.length ? NT_BOOKS[i] : null;
              const isOtSelected = ot?.id === selectedId;
              const isNtSelected = nt?.id === selectedId;

              // Theme word alongside the name, tinted by division, plus a mastery
              // dot — this modal opens from three screens (the book page, the
              // testament browser, and the reader's own navigator), so it's the
              // most-seen list of book names in the app. It used to be pure
              // lookup: 66 names and nothing else, the one place in the product
              // least likely to teach anything despite being seen the most.
              const otDivision = ot ? divisionForSection(ot.section) : null;
              const ntDivision = nt ? divisionForSection(nt.section) : null;
              const otMastery = ot ? mastery[ot.id] : undefined;
              const ntMastery = nt ? mastery[nt.id] : undefined;

              rows.push(
                <React.Fragment key={`row-${i}`}>
                  <button
                    onClick={() => { if (ot) onSelect(ot.id); }}
                    className={`flex items-center justify-end gap-1.5 pr-4 py-2 transition-colors ${
                      isOtSelected
                        ? 'text-accent bg-accent/10 rounded-r-lg'
                        : ot ? 'text-secondary hover:text-primary' : 'pointer-events-none'
                    }`}
                    disabled={!ot}
                  >
                    {ot && (
                      <span className={`w-1.5 h-1.5 rounded-full flex-shrink-0 ${otMastery && otMastery.secure > 0 ? otDivision!.color.bg : 'bg-card-border'}`} aria-hidden="true" />
                    )}
                    <span className="flex flex-col items-end min-w-0">
                      <span className={`text-[15px] leading-tight ${isOtSelected ? 'font-bold' : 'font-medium'}`}>{ot ? getBookName(ot.id, BOOK_SHORT[ot.id] || ot.name, state.settings.bibleVersion) : ""}</span>
                      {ot && <span className={`text-xs leading-tight truncate max-w-[110px] ${otDivision!.color.text} opacity-80`}>{ot.themeWord}</span>}
                    </span>
                  </button>
                  <button
                    onClick={() => { if (nt) onSelect(nt.id); }}
                    className={`flex items-center justify-start gap-1.5 pl-4 py-2 transition-colors ${
                      isNtSelected
                        ? 'text-accent bg-accent/10 rounded-l-lg'
                        : nt ? 'text-secondary hover:text-primary' : 'pointer-events-none'
                    }`}
                    disabled={!nt}
                  >
                    <span className="flex flex-col items-start min-w-0">
                      <span className={`text-[15px] leading-tight ${isNtSelected ? 'font-bold' : 'font-medium'}`}>{nt ? getBookName(nt.id, BOOK_SHORT[nt.id] || nt.name, state.settings.bibleVersion) : ""}</span>
                      {nt && <span className={`text-xs leading-tight truncate max-w-[110px] ${ntDivision!.color.text} opacity-80`}>{nt.themeWord}</span>}
                    </span>
                    {nt && (
                      <span className={`w-1.5 h-1.5 rounded-full flex-shrink-0 ${ntMastery && ntMastery.secure > 0 ? ntDivision!.color.bg : 'bg-card-border'}`} aria-hidden="true" />
                    )}
                  </button>
                </React.Fragment>
              );
            }
            return rows;
          })()}
        </div>
      </div>
    </div>
  );
};

export const Guides: React.FC = () => {
  const { state, dispatch } = useApp();
  const { showToast } = useToast();
  // Read-only now — the screen's own state lives in the path; query params are only
  // inspected to redirect links written before that was true.
  const [searchParams] = useSearchParams();
  const location = useLocation();
  const { openReading, back, origin } = useReadingNavigation();
  const [restored] = useState(() => lastLibrary?.key === location.key ? lastLibrary : null);
  const [activeTab, setActiveTab] = useState<'books' | 'guides'>(restored?.activeTab ?? (searchParams.get('tab') === 'guides' ? 'guides' : 'books'));
  const [searchQuery, setSearchQuery] = useState(restored?.searchQuery ?? '');
  const [filtersOpen, setFiltersOpen] = useState(restored?.filtersOpen ?? false);
  const [isAddingAll, setIsAddingAll] = useState(false);
  const [addAllTranslation, setAddAllTranslation] = useState<string>(state.settings.bibleVersion || 'LSB');

  const [isGroupModalOpen, setIsGroupModalOpen] = useState(false);
  const [isManageTopicsOpen, setIsManageTopicsOpen] = useState(false);
  const [selectedTopicIds, setSelectedTopicIds] = useState<string[]>([]);
  const [isAddingGroup, setIsAddingGroup] = useState(false);
  const [saveProgress, setSaveProgress] = useState('');
  const [pendingCollection, setPendingCollection] = useState<{ id: string; name: string } | null>(null);
  const existingCollection = pendingCollection && matchingCollection(state.topics || [], pendingCollection.name);
  const collectionIds = [...new Set(selectedTopicIds.map(id =>
    existingCollection && id === pendingCollection?.id ? existingCollection.id : id
  ))];

  const [collapsedSections2, setCollapsedSections2] = useState<Record<string, boolean>>(
    () => restored?.collapsedSections2 ?? Object.fromEntries(GUIDE_SECTIONS.filter(s => !s.defaultOpen).map(s => [s.id, true]))
  );
  const [collapsedSections, setCollapsedSections] = useState<Record<string, boolean>>(restored?.collapsedSections ?? {});

  const toggleSection = (section: string) => {
    setCollapsedSections(prev => ({ ...prev, [section]: !prev[section] }));
  };

  // Chapter-anchor grid state: which chapters have been tapped open this visit, a
  // page-level "reveal all" that bypasses the per-card gate without discarding it
  // (toggling it back off returns to whatever was individually revealed), and which
  // of the book's blocks are collapsed. All three reset when the active guide
  // changes, in the same effect below.
  const [revealedAnchors, setRevealedAnchors] = useState<Set<number>>(new Set());
  const [showAllAnchors, setShowAllAnchors] = useState(state.settings.anchorReveal === 'always');
  const [collapsedBlocks, setCollapsedBlocks] = useState<Set<number>>(new Set());
  // Which block's chain drill is open, if any. blockIndex is the block's position in
  // the book, which is what its BlockProgress record is keyed by.
  const [drillBlock, setDrillBlock] = useState<{ label: string; blockIndex: number; anchors: ChainAnchor[] } | null>(null);
  const [galleryColumns, setGalleryColumns] = useGalleryColumns(SHARED_GALLERY_COLUMNS_KEY, 2);
  const [testamentFilter, setTestamentFilter] = useState<TestamentFilter>(restored?.testamentFilter ?? 'ALL');
  const [sectionFilter, setSectionFilter] = useState<string>(restored?.sectionFilter ?? 'All');
  const [chooseChapterOpen, setChooseChapterOpen] = useState(false);
  const [chooseBookOpen, setChooseBookOpen] = useState(false);
  const [blockChapterPicker, setBlockChapterPicker] = useState<{ label: string; start: number; end: number } | null>(null);
  const [chapterThemesOpen, setChapterThemesOpen] = useState(true);
  const [commentaryModalOpen, setCommentaryModalOpen] = useState(false);
  const [theologiansModalOpen, setTheologiansModalOpen] = useState(false);

  // "Covers only" — drops every book card's name/subtitle/key word on the index,
  // leaving art and theme word, so browsing becomes a recognition pass instead of
  // a lookup list. One piece of UI state; BookCard already knows how to render
  // either way (see coversOnly there).
  const [coversOnlyMode, setCoversOnlyMode] = useState(restored?.coversOnlyMode ?? false);
  const mastery = useMastery(ALL_BOOKS);
  
  const { guideId, ref: readerRefParam } = useParams();
  const navigate = useNavigate();

  const readerRef = useMemo(() => parseReaderRef(readerRefParam), [readerRefParam]);
  const activeGuideId = guideId ? (BROWSER_SLUG_TO_ID[guideId] || guideId) : null;

  const setActiveGuideId = (id: string | null) => {
    if (!id) {
      navigate('/guides');
      return;
    }
    if (activeGuideId) scrollToStart();
    navigate(guidePath(BROWSER_ID_TO_SLUG[id] || id), {
      replace: Boolean(activeGuideId && ALL_BOOKS.some(book => book.id === activeGuideId)),
      state: activeGuideId && ALL_BOOKS.some(book => book.id === activeGuideId) ? location.state : origin,
    });
  };

  // Links made before the reader had its own route — bookmarks, shares, anything still
  // in someone's history — carry ?guide=/?readerBook=. Translate rather than 404 them.
  useEffect(() => {
    const legacyReader = readerPathFromLegacyParams(searchParams);
    if (legacyReader) {
      navigate(legacyReader, { replace: true });
      return;
    }
    const legacyGuide = searchParams.get('guide');
    if (legacyGuide) {
      navigate(guidePath(BROWSER_ID_TO_SLUG[legacyGuide] || legacyGuide), { replace: true });
    }
  }, [searchParams, navigate]);

  useEffect(() => {
    if (!activeGuideId && !readerRef) {
      lastLibrary = { key: location.key, activeTab, searchQuery, testamentFilter, sectionFilter, filtersOpen,
        coversOnlyMode, collapsedSections, collapsedSections2 };
    }
  }, [activeGuideId, readerRef, location.key, activeTab, searchQuery, testamentFilter, sectionFilter, filtersOpen,
    coversOnlyMode, collapsedSections, collapsedSections2]);

  const scrollToStart = () => document.getElementById('main-scroll-container')?.scrollTo(0, 0);
  const switchTab = (tab: 'guides' | 'books') => {
    setActiveTab(tab);
    setSearchQuery('');
    setFiltersOpen(false);
    scrollToStart();
  };
  const resetFilters = () => {
    setSearchQuery('');
    setTestamentFilter('ALL');
    setSectionFilter('All');
    setCoversOnlyMode(false);
    scrollToStart();
  };

  const filtersApplied = [
    searchQuery.trim() || (testamentFilter !== 'ALL' ? testaments.find(t => t[0] === testamentFilter)?.[1] : ''),
    !searchQuery.trim() && sectionFilter !== 'All' ? sectionFilter : '',
    coversOnlyMode ? 'Covers only' : '',
  ].filter(Boolean).join(' · ');

  const handleScrollToChapter = (ch: number) => {
    const el = document.getElementById(`chapter-anchor-${ch}`);
    if (el) {
      // Scroll the element slightly into view so it's not hidden by potential fixed headers
      el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  };

  const [touchStartPos, setTouchStartPos] = useState<{x: number, y: number} | null>(null);
  const [touchEndPos, setTouchEndPos] = useState<{x: number, y: number} | null>(null);
  
  const [isIndexModalOpen, setIsIndexModalOpen] = useState(false);

  // Chrome (fixed header + bottom book-nav) visibility. Tap-to-toggle, matching
  // ChapterReader exactly: a tap on empty space toggles it, a tap on anything
  // interactive always reveals (never hides) so expanding a section doesn't feel
  // like it also yanked the navigation away. This replaces a scroll-direction
  // auto-hide, which made the identical gesture behave differently here than in
  // the reader the page links straight into.
  const [chromeVisible, setChromeVisible] = useState(true);
  const headerRef = useRef<HTMLDivElement>(null);
  const [headerHeight, setHeaderHeight] = useState(0);

  const handleGuideContentClick = (e: React.MouseEvent) => {
    const target = e.target as HTMLElement;
    if (target.closest('button, a, input, select, textarea, [role="button"]')) {
      setChromeVisible(true);
    } else {
      setChromeVisible(v => !v);
    }
  };

  // Reorient after navigating to a different guide, regardless of whether the
  // chrome happened to be hidden beforehand.
  useEffect(() => {
    setChromeVisible(true);
  }, [activeGuideId]);

  // A new book starts with every anchor hidden again — leaving them revealed would
  // mean the very first visit to a book you'd already worked through looked exactly
  // like the "answers already showing" behavior this was built to replace.
  useEffect(() => {
    setRevealedAnchors(new Set());
    setShowAllAnchors(state.settings.anchorReveal === 'always');
    setCollapsedBlocks(new Set());
    setChooseChapterOpen(false);
    setChooseBookOpen(false);
    setBlockChapterPicker(null);
    setCommentaryModalOpen(false);
    setTheologiansModalOpen(false);
  }, [activeGuideId]);

  // If the user toggles the global anchor reveal setting while on this page, reflect it
  useEffect(() => {
    setShowAllAnchors(state.settings.anchorReveal === 'always');
  }, [state.settings.anchorReveal]);

  // Sticky block ribbon — a thin bar under the fixed header naming whichever block
  // (Primeval, Abraham, Jacob, Joseph…) the reader has scrolled into, so position
  // inside a long anchor grid survives the scroll the same way the section heading
  // does one level up in the testament browser. Tracked by comparing each block
  // header's position against the scroll container as it scrolls, rather than an
  // IntersectionObserver: the "current" block is whichever header has most
  // recently passed the fixed-header's bottom edge, which a simple "last header
  // above the line" scan expresses more directly than an observer's enter/exit
  // events would.
  const [activeBlockIndex, setActiveBlockIndex] = useState<number | null>(null);
  const blockHeaderRefs = useRef<Map<number, HTMLDivElement>>(new Map());

  // Keep the content's top padding in sync with the fixed header's real rendered
  // height — it varies with the book title wrapping and with the safe-area inset,
  // so a hardcoded value would either clip the title or leave a gap.
  useEffect(() => {
    const el = headerRef.current;
    if (!el) return;
    const measure = () => setHeaderHeight(el.getBoundingClientRect().height);
    const observer = new ResizeObserver(measure);
    observer.observe(el);
    measure();
    return () => observer.disconnect();
  }, [activeGuideId]);

  // Arriving here from the Dashboard's "due for review" list — jump straight to
  // the Memory Sentence instead of leaving the reader to scroll past the whole
  // chapter-anchor grid to find it.
  useEffect(() => {
    if (!(location.state as any)?.scrollToMemorySentence) return;
    const el = document.getElementById('memory-sentence-section');
    if (el) {
      requestAnimationFrame(() => el.scrollIntoView({ behavior: 'smooth', block: 'start' }));
    }
    navigate(location.pathname, { replace: true, state: {} });
  }, [activeGuideId, location.state, location.pathname, navigate]);

  const { prevBook, nextBook } = useMemo(() => {
    if (!activeGuideId || activeGuideId === BIBLE_BROWSER_NT || activeGuideId === BIBLE_BROWSER_OT) {
      return { prevBook: null, nextBook: null };
    }
    const currentIndex = ALL_BOOKS.findIndex(b => b.id === activeGuideId);
    if (currentIndex === -1) return { prevBook: null, nextBook: null };
    return {
      prevBook: ALL_BOOKS[(currentIndex - 1 + ALL_BOOKS.length) % ALL_BOOKS.length],
      nextBook: ALL_BOOKS[(currentIndex + 1) % ALL_BOOKS.length]
    };
  }, [activeGuideId]);

  const handlePrevBook = () => { if (prevBook) setActiveGuideId(prevBook.id); };
  const handleNextBook = () => { if (nextBook) setActiveGuideId(nextBook.id); };

  const handleTouchStart = (e: React.TouchEvent) => {
    setTouchEndPos(null);
    setTouchStartPos({ x: e.targetTouches[0].clientX, y: e.targetTouches[0].clientY });
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    setTouchEndPos({ x: e.targetTouches[0].clientX, y: e.targetTouches[0].clientY });
  };

  const handleTouchEnd = () => {
    if (!touchStartPos || !touchEndPos) return;
    const distanceX = touchStartPos.x - touchEndPos.x;
    const distanceY = touchStartPos.y - touchEndPos.y;
    const minSwipeDistance = 50;

    if (Math.abs(distanceX) > Math.abs(distanceY) && Math.abs(distanceX) > minSwipeDistance) {
      if (distanceX > 0) {
        // Swipe left (drag finger left) -> Next
        handleNextBook();
      } else {
        // Swipe right (drag finger right) -> Previous
        handlePrevBook();
      }
    }
  };

  const activeGuide: any = useMemo(() => {
    if (!activeGuideId || activeGuideId === BIBLE_BROWSER_NT || activeGuideId === BIBLE_BROWSER_OT) return null;
    
    const book = ALL_BOOKS.find(b => b.id === activeGuideId);
    const existingGuide = [...OT_STUDY_GUIDES, ...NT_STUDY_GUIDES].find((g: any) => g.id === activeGuideId);
    
    if (existingGuide) {
      const merged: any = { ...existingGuide };
      if (!merged.type) merged.type = 'book-guide';
      if (!merged.title && book) merged.title = book.name;
      if (!merged.subtitle && book) merged.subtitle = book.subtitle;
      if (!merged.icon) merged.icon = '📖';
      if (!merged.chapters && book) merged.chapters = book.chapters;

      if (!merged.blocks && merged.architecture) {
        merged.blocks = merged.architecture.map((arch: any) => {
          const start = arch.chapters[0];
          const end = arch.chapters[1];
          const unit = arch.unit;
          
          let label = arch.name;
          let description = '';
          const match = arch.name.match(/^(.*?)\s*\((.*?)\)$/);
          if (match) {
            label = match[1].trim();
            description = match[2].trim();
          }
          
          return {
            chapters: start === end ? `${start}` : `${start}–${end}`,
            label: label,
            description: description,
            unit
          };
        });
      }
      return merged;
    }

    if (book) {
      return {
        id: book.id,
        type: 'book-guide',
        title: book.name,
        subtitle: book.subtitle,
        icon: '📖', // generic icon
        sections: [
          {
            heading: "Guide Coming Soon",
            description: `We are currently crafting the study guide for ${book.name}. Check back soon!`
          }
        ]
      };
    }
    
    return null;
  }, [activeGuideId]);

  const handleOpenAddAll = () => {
    if (!activeGuide) return;
    const existing = matchingCollection(state.topics || [], activeGuide.title);
    const collection = existing || { id: crypto.randomUUID(), name: activeGuide.title };
    setPendingCollection(existing ? null : collection);
    setSelectedTopicIds([collection.id]);
    setIsAddingGroup(false);
    setIsGroupModalOpen(true);
  };

  const handleAddAllKeyVerses = async () => {
    if (!activeGuide?.keyVerses?.length || isAddingAll) return;
    setIsAddingAll(true);
    const available: PassageDraft[] = [];
    const missing: string[] = [];
    try {
      for (const [index, kv] of activeGuide.keyVerses.entries()) {
        setSaveProgress(`Checking ${index + 1} of ${activeGuide.keyVerses.length} passages in ${addAllTranslation}…`);
        const parsed = parseVerseRef(kv.ref, activeGuide.id);
        if (!parsed) {
          missing.push(kv.ref);
          continue;
        }
        const bookName = ALL_BOOKS.find(b => b.id === parsed.bookId)?.name || parsed.bookId;
        const ref = `${bookName} ${parsed.chapter}:${formatVerseNumbers(parsed.verses)}`;
        const stored = state.verses.find(v => v.ref === ref && v.translation === addAllTranslation);
        try {
          const text = stored?.text || await fetchVerseText(addAllTranslation, parsed);
          available.push({ ref, text, translation: addAllTranslation });
        } catch {
          missing.push(kv.ref);
        }
      }
      const { passages, inserted, linked, unchanged } = prepareSave(state.verses, available, collectionIds);
      if (passages.length) {
        if (pendingCollection && !existingCollection && selectedTopicIds.includes(pendingCollection.id)) {
          dispatch({ type: 'ADD_TOPIC', payload: pendingCollection });
        }
        dispatch({ type: 'HYDRATE_VERSES', payload: passages });
      }
      const summary = `${inserted} new · ${linked} linked · ${unchanged} already saved`;
      if (missing.length) {
        showToast(`${summary} · ${missing.length} unavailable in ${addAllTranslation}`, 'info');
      } else {
        showToast(summary, 'success');
      }
      setIsGroupModalOpen(false);
    } finally {
      setIsAddingAll(false);
      setSaveProgress('');
    }
  };

  // The anchor grid, partitioned under the book's own blocks (Primeval, Abraham,
  // Jacob, Joseph — the same four the distribution bar above already draws) instead
  // of one flat run. Fifty cards become four sets of about twelve; a hundred and
  // fifty (Psalms) become five sets of thirty. Chunking is the mnemonic device the
  // block data was already carrying and the grid wasn't using.
  //
  // Single-chapter books (Obadiah, Philemon, Jude, 2–3 John) reuse the same
  // isVerseBased test the distribution bar and section list below use — their
  // blocks are verse ranges inside one chapter, not chapter ranges, so grouping the
  // (single) anchor by them would either produce one empty group or misattribute
  // it. Those books, and any guide with no blocks at all, get one ungrouped run.
  const anchorGroups: { block: any; colorIndex: number; anchors: any[] }[] = useMemo(() => {
    if (!activeGuide?.anchors?.length) return [];
    const isVerseBased = activeGuide.blocks?.some((b: any) => b.unit === 'verse')
      || (activeGuide.chapters === 1 && activeGuide.blocks?.length > 1);
    if (!activeGuide.blocks?.length || isVerseBased) {
      return [{ block: null, colorIndex: 0, anchors: activeGuide.anchors }];
    }
    return activeGuide.blocks
      .map((block: any, i: number) => {
        const [start, end] = String(block.chapters).split(/[-–]/).map(Number);
        const rangeEnd = end || start;
        const anchors = activeGuide.anchors.filter((a: any) => Number(a.ch) >= start && Number(a.ch) <= rangeEnd);
        return { block, colorIndex: i, anchors };
      })
      .filter((g: any) => g.anchors.length > 0);
  }, [activeGuide]);

  // Sticky block ribbon tracking — the "current" block is whichever header has most
  // recently passed the fixed header's bottom edge, found by comparing each block
  // header's position against the scroll container as it scrolls (a simple "last
  // header above the line" scan, rather than an IntersectionObserver's enter/exit
  // events, which would need more bookkeeping to express the same "most recent"
  // rule). See the activeBlockIndex/blockHeaderRefs declarations above.
  useEffect(() => {
    const scrollEl = document.getElementById('main-scroll-container');
    if (!scrollEl || anchorGroups.length < 2) {
      setActiveBlockIndex(null);
      return;
    }

    const RIBBON_LINE = 12; // px of slack below the fixed header before a block "counts"
    const updateActiveBlock = () => {
      const containerTop = scrollEl.getBoundingClientRect().top;
      const line = containerTop + headerHeight + RIBBON_LINE;
      let current: number | null = null;
      for (const [index, el] of blockHeaderRefs.current) {
        if (el.getBoundingClientRect().top <= line) {
          if (current === null || index > current) current = index;
        }
      }
      setActiveBlockIndex(current);
    };

    updateActiveBlock();
    scrollEl.addEventListener('scroll', updateActiveBlock, { passive: true });
    return () => scrollEl.removeEventListener('scroll', updateActiveBlock);
  }, [anchorGroups, headerHeight, activeGuideId]);

  // "after LADDER · before STICKS" on each revealed card — the book's own chain,
  // looked up against the whole (ungrouped) anchor order so it stays correct across
  // a block boundary, not just within the group a card happens to render in.
  const anchorNeighbors = useMemo(() => {
    const map = new Map<number, { prev: string | null; next: string | null }>();
    const arr = activeGuide?.anchors;
    if (!arr) return map;
    arr.forEach((a: any, i: number) => {
      map.set(Number(a.ch), {
        prev: i > 0 ? arr[i - 1].word : null,
        next: i < arr.length - 1 ? arr[i + 1].word : null,
      });
    });
    return map;
  }, [activeGuide]);

  const categories = useMemo(() => {
    const map: Record<string, any[]> = {};
    [...OT_STUDY_GUIDES, ...NT_STUDY_GUIDES].forEach((g: any) => {
      // Skip book-guide entries from the category listing — they live in BibleBrowser
      if (g.type === 'book-guide' || (!g.type && ALL_BOOKS.some(b => b.id === g.id))) return;
      const cat = g.category || 'Other';
      if (!map[cat]) map[cat] = [];
      map[cat].push(g);
    });
    return map;
  }, []);

  // Searching only ever filtered book names, so typing "prayer" or "Romans" turned up
  // nothing among the forty study resources. Matches title, subtitle and category, and
  // a group that matches nothing drops out rather than showing an empty heading.
  const filteredCategories = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    if (!query) return categories;

    const matched: Record<string, any[]> = {};
    for (const [category, guides] of Object.entries(categories)) {
      const hits = guides.filter((g: any) =>
        [g.title, g.subtitle, category].some(field => (field || '').toLowerCase().includes(query))
      );
      if (hits.length) matched[category] = hits;
    }
    return matched;
  }, [categories, searchQuery]);

  // Categories arranged into the three sections, dropping anything the current search
  // emptied out. A category no section claims lands under "More" rather than vanishing.
  const resourceSections = useMemo(() => {
    const claimed = GUIDE_SECTIONS.map(section => ({
      ...section,
      groups: section.groups
        .map(group => ({
          label: group.label,
          guides: group.categories.flatMap(c => filteredCategories[c] || []),
        }))
        .filter(group => group.guides.length),
    }));

    const unclaimed = Object.entries(filteredCategories)
      .filter(([category]) => !SECTIONED_CATEGORIES.has(category))
      .map(([label, guides]) => ({ label, guides }));

    if (unclaimed.length) {
      claimed.push({
        id: 'more', title: 'More', blurb: 'Everything else', defaultOpen: true, groups: unclaimed,
      });
    }

    return claimed.filter(section => section.groups.length);
  }, [filteredCategories]);

  const selectedBook = ALL_BOOKS.find(book => book.id === activeGuideId);
  const firstGroup = anchorGroups.find(group => group.anchors.length > 1);
  const jumpTo = (id: string) => document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' });

  // ── In-App Reader view ─────────────────────────────────────────────────────
  if (readerRef) {
    return (
      <ChapterReader
        bookId={readerRef.bookId}
        chapter={readerRef.chapter}
        initialVerse={readerRef.verse}
        bookTitle={ALL_BOOKS.find((b) => b.id === readerRef.bookId)?.name || activeGuide?.title || 'Book'}
        onClose={() => back(guidePath(readerRef.bookId))}
      />
    );
  }

  // ── BibleBrowser view ──────────────────────────────────────────────────────
  if (activeGuideId === BIBLE_BROWSER_NT || activeGuideId === BIBLE_BROWSER_OT) {
    const isNT = activeGuideId === BIBLE_BROWSER_NT;
    return (
      <div
        className="flex flex-col gap-6 max-w-4xl mx-auto w-full pb-24 animate-[fadeIn_0.3s_ease-out]"
        style={{ paddingTop: headerHeight ? `${headerHeight + 16}px` : 'calc(env(safe-area-inset-top, 0px) + 5rem)' }}
        onClick={handleGuideContentClick}
      >
        {/* Fixed header — same shape, transition and tap-to-toggle state as the book
            page and the chapter reader. */}
        <div
          ref={headerRef}
          className={`fixed top-0 left-0 right-0 z-40 bg-background border-b border-card-border/60 transition-transform duration-400 ease-[cubic-bezier(0.16,1,0.3,1)] ${chromeVisible ? 'translate-y-0' : '-translate-y-full'} px-2 sm:px-6`}
          style={{ paddingTop: 'calc(env(safe-area-inset-top, 0px) + 0.5rem)' }}
        >
          <div className="max-w-4xl mx-auto w-full pb-2 flex items-center justify-between gap-1 min-h-12">
            <button
              type="button"
              onClick={() => setActiveGuideId(null)}
              className="min-w-[40px] min-h-[40px] -ml-1.5 rounded-full flex items-center justify-center hover:bg-card-hover transition-colors shrink-0"
              title="Go back"
              aria-label="Go back"
            >
              <ArrowLeft className="w-5 h-5 sm:w-6 sm:h-6 text-secondary" />
            </button>
            <h2 className="flex-1 min-w-0 text-xl sm:text-3xl font-bold tracking-tight text-primary font-heading text-center leading-tight truncate">
              {isNT ? 'New Testament' : 'Old Testament'}
            </h2>
            <div className="shrink-0 flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => setActiveGuideId(BIBLE_BROWSER_OT)}
                className={`min-h-[34px] px-2.5 sm:px-3 py-1 rounded-full text-xs font-bold border transition-colors ${
                  !isNT
                    ? 'bg-accent/20 border-accent text-accent'
                    : 'bg-card border-card-border text-secondary hover:text-primary'
                }`}
              >
                OT
              </button>
              <button
                type="button"
                onClick={() => setActiveGuideId(BIBLE_BROWSER_NT)}
                className={`min-h-[34px] px-2.5 sm:px-3 py-1 rounded-full text-xs font-bold border transition-colors ${
                  isNT
                    ? 'bg-accent/20 border-accent text-accent'
                    : 'bg-card border-card-border text-secondary hover:text-primary'
                }`}
              >
                NT
              </button>
            </div>
          </div>
        </div>

        <BibleBrowser
          initialTestament={isNT ? 'NT' : 'OT'}
          onOpenGuide={(guideId) => setActiveGuideId(guideId)}
        />
      </div>
    );
  }

  // ── Individual guide detail view ───────────────────────────────────────────
  if (activeGuide) {
    return (
      <div
        className="flex flex-col gap-6 max-w-4xl mx-auto w-full pb-24 animate-[fadeIn_0.3s_ease-out]"
        // Clears the fixed header below, measured rather than hardcoded. The fallback
        // matches what the header renders to before the ResizeObserver first fires.
        style={{ paddingTop: headerHeight ? `${headerHeight + 16}px` : 'calc(env(safe-area-inset-top, 0px) + 5rem)' }}
        onTouchStart={handleTouchStart}
        onTouchMove={handleTouchMove}
        onTouchEnd={handleTouchEnd}
        onClick={handleGuideContentClick}
      >
        {/* Fixed header — mirrors ChapterReader's: back arrow at the left, centred
            title, same slide-away transition driven by the same tap-to-toggle state.
            Safe as a fixed child of the animated wrapper because fadeIn animates
            opacity only; a transform would make this element position against the
            wrapper instead of the viewport. */}
        <div
          ref={headerRef}
          className={`fixed top-0 left-0 right-0 z-40 bg-background border-b border-card-border/60 transition-transform duration-400 ease-[cubic-bezier(0.16,1,0.3,1)] ${chromeVisible ? 'translate-y-0' : '-translate-y-full'} px-5 sm:px-8 lg:px-8`}
          style={{ paddingTop: 'calc(env(safe-area-inset-top, 0px) + 0.5rem)' }}
        >
          <div className="max-w-4xl mx-auto w-full pb-3 flex items-center justify-between gap-[8px] min-h-[48px]">
            <button
              type="button"
              onClick={() => back('/guides')}
              className="size-[48px] rounded-full flex items-center justify-center hover:bg-card-hover transition-colors shrink-0"
              title="Back to Bible"
              aria-label="Back to Bible"
            >
              <ArrowLeft className="size-[22px] text-secondary" />
            </button>
            {activeGuide.type === 'book-guide' ? (
              <button
                type="button"
                onClick={() => setChooseBookOpen(true)}
                aria-label={`Change book, ${getBookName(activeGuide.id, activeGuide.title, state.settings.bibleVersion)}`}
                className="flex-1 min-w-0 min-h-[48px] inline-flex items-center gap-1 px-1 rounded-xl hover:bg-card-hover transition-colors"
              >
                <span className="text-left font-semibold tracking-tight text-primary leading-tight text-[min(1.25rem,30px)] [overflow-wrap:anywhere]">
                  {getBookName(activeGuide.id, activeGuide.title, state.settings.bibleVersion)}
                </span>
                <ChevronDown className="w-4 h-4 text-secondary shrink-0" />
              </button>
            ) : (
              <h2 className={`flex-1 min-w-0 font-bold tracking-tight text-primary font-heading text-center leading-tight line-clamp-2 ${
                activeGuide.title.length > 18 ? 'text-xl sm:text-2xl' : 'text-2xl sm:text-4xl'
              }`}>
                {activeGuide.title}
              </h2>
            )}
            {activeGuide.type === 'book-guide' ? (
              <GalleryLayoutToggle columns={galleryColumns} onChange={setGalleryColumns} />
            ) : (
              <div className="w-10 shrink-0" aria-hidden="true" />
            )}
          </div>
        </div>

        {/* Sticky block ribbon — names whichever anchor block (Primeval, Abraham…)
            is currently scrolled into view, so position inside a long grid survives
            the scroll. Pinned just under the fixed header above, and only rendered
            once activeBlockIndex has something to say (null below the grid, or on a
            book with too few blocks to bother tracking — see the effect that sets
            it). Slides with the same chrome-visibility state as everything else. */}
        {activeBlockIndex !== null && activeGuide.blocks?.[activeBlockIndex] && (() => {
          const block = activeGuide.blocks[activeBlockIndex];
          const color = DISTRIBUTION_COLORS[activeBlockIndex % DISTRIBUTION_COLORS.length];
          return (
            <div
              className={`fixed left-0 right-0 z-30 flex justify-center transition-[transform,top] duration-400 ease-[cubic-bezier(0.16,1,0.3,1)] ${chromeVisible ? 'translate-y-0' : '-translate-y-full'}`}
              style={{ top: headerHeight }}
            >
              <div className={`max-w-2xl w-full mx-5 sm:mx-8 -mt-px px-3 py-1.5 rounded-b-md border-x border-b border-card-border bg-card-elevated flex items-center gap-2 shadow-sm`}>
                <span className={`w-2 h-2 rounded-full ${color.bg} flex-shrink-0`} />
                <span className={`text-xs font-bold uppercase tracking-widest ${color.text}`}>{block.label}</span>
                <span className="text-xs text-muted">· {block.chapters}</span>
              </div>
            </div>
          );
        })()}

        {/* Title and back navigation now live in the fixed header — breadcrumb row removed to eliminate redundancy */}
        {activeGuide.type !== 'book-guide' && activeGuide.subtitle && (
          <div className="flex items-center gap-2 mb-2">
            <span className="text-2xl">{activeGuide.icon}</span>
            <p className="text-secondary text-sm font-medium">{activeGuide.subtitle}</p>
          </div>
        )}

        <div className="flex flex-col gap-8">

          {/* ── Reference guide ── */}
          {activeGuide.type === 'reference' && activeGuide.sections && (
             <div className="flex flex-col gap-10">
               {activeGuide.sections.map((sec: any, i: number) => (
                 <div key={i} className="flex flex-col gap-4">
                   {sec.heading && (
                     <h2 className="text-xl font-bold text-accent-light border-b border-card-border pb-2 inline-block">
                       {sec.heading}
                     </h2>
                   )}
                   {sec.description && (
                     <p className="text-secondary leading-relaxed">{sec.description}</p>
                   )}

                   {sec.table && (
                     <RecordCards headers={sec.table.headers} rows={sec.table.rows} />
                   )}

                   {sec.entries && (
                     <div className="flex flex-col gap-4 mt-2">
                       {sec.entries.map((entry: any, ei: number) => (
                         <div key={ei} className="bg-card border border-card-border rounded-lg p-5 flex flex-col gap-3">
                           <div className="flex flex-col sm:flex-row sm:items-center gap-2 sm:gap-4 border-b border-card-border pb-3">
                             <span className="font-bold text-accent text-xs uppercase tracking-wider">{entry.rank}</span>
                             <span className="font-heading font-bold text-lg text-primary">{entry.person}</span>
                             <span className="text-sm font-bold text-muted sm:ml-auto">{entry.reference}</span>
                           </div>
                           <p className="text-lg text-primary italic font-serif leading-relaxed border-l-2 border-accent/40 pl-4 my-1">"{entry.quote}"</p>
                           {entry.note && <p className="text-secondary text-sm">{entry.note}</p>}
                           {entry.resources && entry.resources.length > 0 && (
                             <div className="flex flex-wrap gap-2 mt-1 pt-2 border-t border-card-border/30">
                               {entry.resources.map((res: any, ri: number) => {
                                 const Icon = res.type === 'book' ? BookOpen :
                                              res.type === 'audio' ? Headphones :
                                              res.type === 'youtube' ? PlayCircle :
                                              res.type === 'podcast' ? Radio :
                                              Globe;
                                 const colorClass = res.type === 'book'
                                   ? 'text-amber-500 bg-amber-500/10 border-amber-500/20 hover:bg-amber-500/20'
                                   : res.type === 'audio'
                                   ? 'text-purple-400 bg-purple-400/10 border-purple-400/20 hover:bg-purple-400/20'
                                   : res.type === 'youtube'
                                   ? 'text-red-500 bg-red-500/10 border-red-500/20 hover:bg-red-500/20'
                                   : res.type === 'podcast'
                                   ? 'text-rose-400 bg-rose-400/10 border-rose-400/20 hover:bg-rose-400/20'
                                   : 'text-sky-400 bg-sky-400/10 border-sky-400/20 hover:bg-sky-400/20';
                                 return (
                                   <a
                                     key={ri}
                                     href={res.url}
                                     target="_blank"
                                     rel="noopener noreferrer"
                                     className={`inline-flex items-center gap-1.5 px-2.5 py-1.5 rounded-md text-xs font-medium border transition-colors ${colorClass}`}
                                   >
                                     <Icon className="w-3.5 h-3.5 flex-shrink-0" />
                                     <span className="truncate max-w-[200px]">{res.title}</span>
                                   </a>
                                 );
                               })}
                             </div>
                           )}
                         </div>
                       ))}
                     </div>
                   )}

                   {sec.note && (
                     <div className="border-l-2 border-accent/40 pl-4 py-1 mt-2">
                       <p className="text-sm text-secondary leading-relaxed"><strong className="text-accent-light">Note:</strong> {sec.note}</p>
                     </div>
                   )}

                   {sec.keyVerse && (
                     <div className="bg-card border-l-2 border-l-accent rounded-r-md p-5 mt-4">
                       <p className="font-bold text-primary mb-1">{sec.keyVerse.ref}</p>
                       <p className="text-lg text-secondary italic font-serif">"{sec.keyVerse.text}"</p>
                     </div>
                   )}
                 </div>
               ))}
             </div>
          )}

          {/* ── Book guide placeholder (no chapter architecture authored yet) ── */}
          {activeGuide.type === 'book-guide' && !activeGuide.blocks && (
            <div className="flex flex-col items-center text-center gap-3 py-16">
              <span className="text-4xl">{activeGuide.icon}</span>
              <h1 className="text-3xl font-heading font-bold text-primary">{activeGuide.title}</h1>
              {activeGuide.subtitle && <p className="text-secondary">{activeGuide.subtitle}</p>}
              {activeGuide.sections?.map((sec: any, i: number) => (
                <div key={i} className="max-w-md mt-4">
                  {sec.heading && <h2 className="text-lg font-heading font-semibold text-primary mb-2">{sec.heading}</h2>}
                  {sec.description && <p className="text-secondary leading-relaxed">{sec.description}</p>}
                </div>
              ))}
            </div>
          )}

          {/* ── Book guide ── */}
          {activeGuide.type === 'book-guide' && (
              selectedBook && (
                <section className="flex flex-col gap-3 items-start">
                  <div className="w-full relative aspect-[4/3] rounded-[20px] overflow-hidden bg-card-elevated">
                    <span className="absolute inset-0 grid place-items-center text-secondary">Cover unavailable</span>
                    <img key={selectedBook.id} src={selectedBook.image} alt={getBookName(selectedBook.id, selectedBook.name, state.settings.bibleVersion)}
                      className="absolute inset-0 size-full object-cover object-top bg-card" onError={e => { e.currentTarget.hidden = true; }} />
                  </div>
                  <p className="font-semibold text-accent">{selectedBook.themeWord}</p>
                  <h2 className="text-xl font-medium leading-snug">{activeGuide.subtitle || selectedBook.subtitle}</h2>
                  <div className="w-full flex justify-between items-center flex-wrap gap-x-4">
                    <h3 className="text-xl font-semibold">{selectedBook.chapters} {selectedBook.chapters === 1 ? 'chapter' : 'chapters'}</h3>
                    {!!activeGuide.anchors?.length && (
                      <button type="button" className="min-h-12 text-accent text-sm font-semibold" onClick={() => {
                        setChapterThemesOpen(true);
                        requestAnimationFrame(() => jumpTo('guide-chapters'));
                      }}>Chapter pictures</button>
                    )}
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {Array.from({ length: Math.min(10, selectedBook.chapters) }, (_, i) => i + 1).map(ch => (
                      <button key={ch} type="button" onClick={() => openReading(selectedBook.id, ch)}
                        aria-label={`Open ${getBookName(selectedBook.id, selectedBook.name, state.settings.bibleVersion)} ${ch}`}
                        className="min-w-12 min-h-12 px-2 text-sm font-semibold rounded-2xl bg-accent/10 text-accent hover:bg-accent/20">{ch}</button>
                    ))}
                  </div>
                  <button type="button" onClick={() => setChooseChapterOpen(true)}
                    className="w-full min-h-12 rounded-full text-sm font-semibold border border-card-border text-accent hover:bg-card-hover">
                    Choose chapter
                  </button>
                  <div className="flex flex-wrap gap-x-1.5 text-sm font-semibold text-accent [&>button]:min-h-12 [&>button]:px-2 [&>button]:rounded-full [&>button:hover]:bg-card-hover">
                    {!!activeGuide.keyVerses?.length && <button type="button" onClick={() => jumpTo('guide-key-verses')}>Jump to key verses</button>}
                    {activeGuide.memorySentence && <button type="button" onClick={() => jumpTo('memory-sentence-section')}>Jump to memory sentence</button>}
                    {!!activeGuide.blocks?.length && <button type="button" onClick={() => jumpTo('guide-structure')}>Structure</button>}
                    <button type="button" onClick={() => setCommentaryModalOpen(true)}>Commentaries</button>
                    {firstGroup?.block && <button type="button" onClick={() => setDrillBlock({
                      label: firstGroup.block.label, blockIndex: firstGroup.colorIndex, anchors: firstGroup.anchors,
                    })}>Practice first group</button>}
                  </div>
                  <p className="text-sm text-secondary">{OT_BOOKS.some(b => b.id === selectedBook.id) ? 'Old Testament' : 'New Testament'}</p>
                  {activeGuide.structureFormula && <p className="text-sm text-secondary">Chapter groups · {activeGuide.structureFormula}</p>}
                </section>
              )
          )}

          {activeGuide.type === 'book-guide' && activeGuide.blocks && (
            <div className="flex flex-col gap-6">
              {/* CHAPTER DISTRIBUTION */}
              {(() => {
                // Single-chapter books (Obadiah, Philemon, Jude, 2-3 John) have nothing
                // to subdivide by chapter, so their blocks' "chapters" field is actually
                // a verse range within that one chapter (e.g. "8-16"). Dividing those by
                // activeGuide.chapters (always 1 here) blew percentages up past 700% and
                // pushed the bar chart, its tick labels, and the section cards' percent
                // readouts far off the right edge of the screen. The true total is the
                // sum of the blocks' own verse counts, not the book's chapter count.
                const isVerseBased = activeGuide.blocks.some((b: any) => b.unit === 'verse')
                  || (activeGuide.chapters === 1 && activeGuide.blocks.length > 1);
                const totalUnits = isVerseBased
                  ? activeGuide.blocks.reduce((sum: number, b: any) => {
                      const [s, e] = String(b.chapters).split(/[-–]/).map(Number);
                      return sum + ((e || s) - s + 1);
                    }, 0)
                  : (activeGuide.chapters || 28);
                const unitLabel = isVerseBased ? 'v' : 'ch';
                const unitWord = isVerseBased ? 'verse' : 'chapter';
                // For a single-chapter book there's only one chapter-anchor element on
                // the page (id="chapter-anchor-1") — jump there instead of treating a
                // verse number as if it were a chapter number to scroll to.
                const scrollTarget = (start: number) => isVerseBased ? 1 : start;

                return (
                  <div className="flex flex-col mb-4 px-2">
                    <h3 className="text-left text-xl font-semibold text-primary mb-4">
                      {isVerseBased ? 'Verse Distribution' : 'Chapter Distribution'}
                    </h3>

                    {/* Bar chart — each segment now carries a fill for the share of
                        its own chapters graded secure (repetition >= 6, the same
                        threshold the shape meter and book cards read from), on top
                        of the block-identity color it already had. Skipped for
                        verse-based single-chapter books: their "segments" are verse
                        ranges inside one chapter, and chapter-granularity mastery
                        doesn't decompose across them. */}
                    <div className="flex w-full h-14 rounded-md overflow-hidden shadow-sm">
                      {activeGuide.blocks.map((block: any, i: number) => {
                         const [start, end] = String(block.chapters).split(/[-–]/).map(Number);
                         const count = (end || start) - start + 1;
                         const widthPercent = (count / totalUnits) * 100;
                         const color = DISTRIBUTION_COLORS[i % DISTRIBUTION_COLORS.length];
                         let securePercent = 0;
                         if (!isVerseBased) {
                           let secure = 0;
                           for (let ch = start; ch <= (end || start); ch++) {
                             if (masteryOf(state.chapterProgress[chapterProgressKey(activeGuide.id, ch)]) === 'secure') secure++;
                           }
                           securePercent = (secure / count) * 100;
                         }
                         return (
                           <button
                             key={i}
                             onClick={() => handleScrollToChapter(scrollTarget(start))}
                             className={`${color.bg} relative flex flex-col items-center justify-center border-r border-background/20 last:border-0 hover:opacity-80 transition-opacity focus:outline-none overflow-hidden`}
                             style={{ width: `${widthPercent}%` }}
                             title={`Scroll to ${unitWord} ${start}${securePercent > 0 ? ` — ${Math.round(securePercent)}% secure` : ''}`}
                           >
                             {securePercent > 0 && (
                               <div
                                 className="absolute inset-x-0 bottom-0 bg-white/25"
                                 style={{ height: `${securePercent}%` }}
                                 aria-hidden="true"
                               />
                             )}
                             <span className="relative font-bold text-white/90 text-sm">{block.chapters.replace('–', '-')}</span>
                             <span className="relative text-white/70 text-xs">{count}{unitLabel}</span>
                           </button>
                         );
                      })}
                    </div>

                    {/* Ticks below the bar chart */}
                    <div className="flex w-full mt-2 relative h-4">
                      {(() => {
                         let unitsBefore = 0;
                         return activeGuide.blocks.map((block: any, i: number) => {
                           const leftPercent = (unitsBefore / totalUnits) * 100;
                           const [start, end] = String(block.chapters).split(/[-–]/).map(Number);
                           const count = (end || start) - start + 1;
                           unitsBefore += count;
                           return (
                             <div
                               key={i}
                               className="absolute text-xs text-muted font-medium"
                               style={{ left: `${leftPercent}%` }}
                             >
                               {start}
                             </div>
                           );
                         });
                      })()}
                    </div>
                  </div>
                );
              })()}

              {/* SECTION LIST */}
              {(() => {
                const isVerseBased = activeGuide.blocks.some((b: any) => b.unit === 'verse')
                  || (activeGuide.chapters === 1 && activeGuide.blocks.length > 1);
                const totalUnits = isVerseBased
                  ? activeGuide.blocks.reduce((sum: number, b: any) => {
                      const [s, e] = String(b.chapters).split(/[-–]/).map(Number);
                      return sum + ((e || s) - s + 1);
                    }, 0)
                  : (activeGuide.chapters || 28);

                return (
              <div id="guide-structure" className="flex flex-col gap-3 scroll-mt-24">
                {activeGuide.blocks.map((block: any, i: number) => {
                  const color = DISTRIBUTION_COLORS[i % DISTRIBUTION_COLORS.length];

                  const isDiscourse = block.description.toLowerCase().includes('sermon');
                  const toTitleCase = (str: string) => str.replace(/\w\S*/g, (txt) => txt.charAt(0).toUpperCase() + txt.substr(1).toLowerCase());
                  const labelTitleCase = toTitleCase(block.label)
                    .replace('1', 'I').replace('2', 'II').replace('3', 'III')
                    .replace('4', 'IV').replace('5', 'V');

                  const [start, end] = String(block.chapters).split(/[-–]/).map(Number);
                  const rangeEnd = end || start;
                  const count = rangeEnd - start + 1;
                  const percent = ((count / totalUnits) * 100).toFixed(1) + '%';

                  let cleanDesc = block.description;
                  if (isDiscourse) {
                    cleanDesc = cleanDesc.replace(/Sermon \d+:\s*/i, '');
                    if (!cleanDesc.toLowerCase().includes('discourse') && cleanDesc.toLowerCase() !== 'sermon on the mount') {
                         cleanDesc += ' discourse';
                    }
                  }

                  const handleStructureTap = () => {
                    if (isVerseBased || (activeGuide.chapters || 1) === 1 || start === rangeEnd) {
                      openReading(activeGuide.id, isVerseBased ? 1 : start, isVerseBased ? start : undefined);
                      return;
                    }
                    if (rangeEnd > start) {
                      setBlockChapterPicker({ label: labelTitleCase, start, end: rangeEnd });
                    } else {
                      handleScrollToChapter(isVerseBased ? 1 : start);
                    }
                  };

                  return (
                    <button
                      key={i}
                      type="button"
                      onClick={handleStructureTap}
                      className="w-full text-left flex rounded-lg overflow-hidden bg-card border border-card-border hover:bg-card-hover transition-colors min-h-[80px]"
                    >
                      <div className={`w-[72px] flex-shrink-0 flex flex-col items-center justify-center border-l-4 ${color.border} border-r border-r-card-border`}>
                         <span className="text-xs uppercase font-bold text-muted tracking-widest mb-0.5">{isVerseBased ? 'V' : 'CH'}</span>
                         <span className={`text-xl font-bold ${color.text} font-heading leading-none`}>{block.chapters.replace('–', '-')}</span>
                      </div>
                      
                      <div className="flex-1 p-4 flex justify-between items-center gap-4">
                        <div className="flex flex-col gap-1 min-w-0">
                           <span className="text-[9px] uppercase tracking-widest text-muted font-bold">SECTION {String(i+1).padStart(2, '0')}</span>
                           <h3 className={`text-lg font-heading font-bold ${color.text}`}>{labelTitleCase}</h3>
                           <p className="text-[0.8125rem] text-secondary italic break-words leading-relaxed">{cleanDesc}</p>
                        </div>
                        
                        <div className="flex flex-col items-end gap-2 flex-shrink-0 self-stretch justify-between py-0.5">
                          {isDiscourse ? (
                             <span className="text-[9px] font-bold uppercase tracking-widest text-sky-300 bg-sky-900/40 border border-sky-700/50 px-2 py-0.5 rounded-full">
                               DISCOURSE
                             </span>
                          ) : <div />}
                          <span className="text-xs text-muted font-medium mt-auto">{percent}</span>
                        </div>
                      </div>
                    </button>
                  );
                })}
              </div>
                );
              })()}

              {activeGuide.anchors && (
                <div id="guide-chapters" className="mt-4 pt-6 border-t border-card-border flex flex-col gap-5 scroll-mt-24">
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <button
                      type="button"
                      onClick={() => setChapterThemesOpen(v => !v)}
                      className="flex items-center gap-2 text-left group min-h-12"
                    >
                      <h3 className="font-semibold text-primary text-xl">
                        Chapter pictures
                      </h3>
                      <span className="rounded-full bg-card-elevated px-2 py-0.5 text-xs font-semibold text-muted tabular-nums">
                        {activeGuide.anchors.length}
                      </span>
                      {chapterThemesOpen ? (
                        <ChevronDown className="w-4 h-4 text-accent" />
                      ) : (
                        <ChevronRight className="w-4 h-4 text-accent" />
                      )}
                    </button>
                    {chapterThemesOpen && (
                      <div className="flex items-center gap-3">
                        <button
                          type="button"
                          onClick={() => setShowAllAnchors(v => !v)}
                          className="flex items-center gap-1.5 text-xs font-bold uppercase tracking-wider text-accent hover:text-accent-hover transition-colors min-h-12 px-2"
                        >
                          {showAllAnchors ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                          {showAllAnchors ? 'Hide all' : 'Reveal all'}
                        </button>
                      </div>
                    )}
                  </div>

                  {chapterThemesOpen && anchorGroups.map(({ block, colorIndex, anchors }) => {
                    const color = DISTRIBUTION_COLORS[colorIndex % DISTRIBUTION_COLORS.length];
                    const isCollapsed = collapsedBlocks.has(colorIndex);
                    const revealedInBlock = anchors.filter((a: any) => showAllAnchors || revealedAnchors.has(Number(a.ch))).length;

                    return (
                      <div key={colorIndex} className="flex flex-col gap-3">
                        {/* Grouped only when the book actually has more than one block
                            (anchorGroups collapses single-chapter/no-block guides into
                            one ungrouped run with block === null) — an ungrouped run
                            skips this header entirely. */}
                        {block && (
                          <div
                            ref={el => { if (el) blockHeaderRefs.current.set(colorIndex, el); else blockHeaderRefs.current.delete(colorIndex); }}
                            className={`flex items-center gap-2 border-l-4 ${color.border} pl-3 py-1`}
                          >
                            <button
                              type="button"
                              onClick={() => setCollapsedBlocks(prev => {
                                const next = new Set(prev);
                                if (next.has(colorIndex)) next.delete(colorIndex); else next.add(colorIndex);
                                return next;
                              })}
                              aria-expanded={!isCollapsed}
                              className="flex-1 min-w-0 min-h-12 flex items-center justify-between gap-2 text-left"
                            >
                              <span className="font-semibold text-sm text-primary">
                                {block.label} <span className="text-muted font-normal">· {block.chapters}</span>
                              </span>
                              <span className="flex shrink-0 items-center gap-2 text-xs text-secondary font-medium tabular-nums whitespace-nowrap">
                                {revealedInBlock}/{anchors.length}
                                {isCollapsed ? <ChevronRight className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
                              </span>
                            </button>
                            {anchors.length > 1 && (() => {
                              // Chain state, shown where the chain is. blockProgress was
                              // written by the drill and read by nothing, so a block you
                              // had run five times looked identical to one you had never
                              // opened — and there was no way to see a chain was due.
                              const chain = state.blockProgress[blockProgressKey(activeGuide.id, colorIndex)];
                              const chainDue = chain && isDue(chain.sm2);
                              return (
                              <button
                                type="button"
                                onClick={() => setDrillBlock({ label: block.label, blockIndex: colorIndex, anchors })}
                                title={chain
                                  ? `Chain last run at ${Math.round(chain.lastAccuracy * 100)}%${chainDue ? ' — due now' : ''}`
                                  : `Drill the ${block.label} chain`}
                                className={`min-h-12 min-w-12 flex-shrink-0 text-sm font-medium rounded-2xl px-2 py-1 transition-colors border ${
                                  chainDue
                                    ? 'text-accent border-accent/50 bg-accent/10'
                                    : 'text-muted hover:text-accent border-card-border hover:border-accent/40'
                                }`}
                              >
                                {chain
                                  ? chainDue ? 'Chain due' : `Chain ${Math.round(chain.lastAccuracy * 100)}%`
                                  : 'Drill'}
                              </button>
                              );
                            })()}
                          </div>
                        )}

                        {!isCollapsed && (
                          <div className={galleryGridClass(galleryColumns)}>
                            {anchors.map((anchor: any) => {
                              const ch = Number(anchor.ch);
                              const neighbors = anchorNeighbors.get(ch);
                              return (
                                <ChapterAnchorCard
                                  key={`${activeGuide.id}-${anchor.ch}`}
                                  anchor={anchor}
                                  guideId={activeGuide.id}
                                  revealed={showAllAnchors || revealedAnchors.has(ch)}
                                  onReveal={() => setRevealedAnchors(prev => {
                                    const next = new Set(prev);
                                    if (next.has(ch)) next.delete(ch);
                                    else next.add(ch);
                                    return next;
                                  })}
                                  prevWord={neighbors?.prev}
                                  nextWord={neighbors?.next}
                                />
                              );
                            })}
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          )}

          {activeGuide.keyVerses && (
            <div id="guide-key-verses" className="mt-2 pt-6 border-t border-card-border flex flex-col gap-4 scroll-mt-24">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                <h3 className="font-semibold text-xl text-primary">Key verses</h3>
                <div className="flex items-center gap-2 flex-wrap sm:flex-nowrap w-full sm:w-auto">
                  <div className="flex-1 sm:flex-none sm:w-auto min-w-[120px]">
                    <CustomSelect
                      value={addAllTranslation}
                      onChange={setAddAllTranslation}
                      options={TRANSLATION_OPTIONS}
                    />
                  </div>
                  <button
                    onClick={handleOpenAddAll}
                    disabled={isAddingAll}
                    className="flex items-center gap-1.5 px-3 py-1.5 bg-accent/20 hover:bg-accent/30 text-accent-light border border-accent/30 rounded-md text-sm font-bold transition-colors disabled:opacity-50"
                  >
                    {isAddingAll ? <Loader2 className="w-4 h-4 animate-spin" /> : <Plus className="w-4 h-4" />}
                    Add All
                  </button>
                </div>
              </div>
              <div className="flex flex-col gap-3">
                {activeGuide.keyVerses.map((kv: any, i: number) => (
                  <KeyVerseCard key={`${activeGuide.id}-${kv.ref}-${i}`} verse={kv} bookId={activeGuide.id} preferredVersion={addAllTranslation} />
                ))}
              </div>
            </div>
          )}

          {/* Memory Sentence — not gated to book-guide type. Reference/topical
              guides (Roman Road, Names of God, etc.) carry the same hand-written
              memorySentence field but have no chapter architecture, so this has
              to live outside the type-specific blocks above to reach them. */}
          {activeGuide.memorySentence && (
            <div id="memory-sentence-section" className="pt-6 border-t border-card-border flex flex-col gap-4 scroll-mt-24">
              <h3 className="font-bold text-sm uppercase tracking-[0.15em]" style={{ color: 'var(--accent-light)' }}>Memory Sentence</h3>
              <MemorySentence sentence={activeGuide.memorySentence} anchors={activeGuide.anchors} guideId={activeGuide.id} />
            </div>
          )}

          {activeGuide.type === 'book-guide' && (
            <div id="guide-commentary" className="pt-6 border-t border-card-border flex flex-col gap-3 scroll-mt-24">
              <h3 className="font-bold text-sm uppercase tracking-[0.15em]" style={{ color: 'var(--accent-light)' }}>
                Study resources
              </h3>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <button
                  type="button"
                  onClick={() => setCommentaryModalOpen(true)}
                  className="flex items-center justify-center gap-2 rounded-xl border border-accent/30 bg-accent/15 px-4 py-3 text-sm font-bold text-accent hover:bg-accent/20 transition-colors"
                >
                  <BookOpen className="h-4 w-4" />
                  Browse commentaries
                </button>
                <button
                  type="button"
                  onClick={() => setTheologiansModalOpen(true)}
                  className="flex items-center justify-center gap-2 rounded-xl border border-card-border bg-card px-4 py-3 text-sm font-bold text-primary hover:border-accent/40 transition-colors"
                >
                  <Globe className="h-4 w-4 text-accent" />
                  Theologians
                </button>
              </div>
            </div>
          )}

        </div>

        <div inert={!chromeVisible} className={`fixed bottom-0 left-0 right-0 bg-card border-t border-card-border z-40 transition-transform duration-200 ${chromeVisible ? 'translate-y-0' : 'translate-y-full'}`}
          style={{ paddingBottom: 'env(safe-area-inset-bottom, 0px)' }}>
          <div className="max-w-4xl mx-auto flex items-center justify-between gap-1 px-2 py-1 text-sm font-medium text-accent">
            <button type="button" onClick={handlePrevBook} disabled={!prevBook} aria-label={`Previous book, ${prevBook?.name ?? ''}`}
              className="flex flex-1 min-w-0 items-center min-h-12 justify-start gap-1 rounded-full px-1.5 hover:bg-card-hover disabled:opacity-35">
              <ChevronLeft size={20} className="shrink-0" />
              <span className="truncate">{prevBook && getBookName(prevBook.id, prevBook.name, state.settings.bibleVersion)}</span>
            </button>
            <button type="button" onClick={() => setChooseBookOpen(true)} aria-haspopup="dialog"
              className="flex items-center gap-1 min-h-12 px-3 rounded-full hover:bg-card-hover">
              All books<ChevronDown size={16} />
            </button>
            <button type="button" onClick={handleNextBook} disabled={!nextBook} aria-label={`Next book, ${nextBook?.name ?? ''}`}
              className="flex flex-1 min-w-0 items-center justify-end min-h-12 gap-1 rounded-full px-1.5 hover:bg-card-hover disabled:opacity-35">
              <span className="truncate">{nextBook && getBookName(nextBook.id, nextBook.name, state.settings.bibleVersion)}</span>
              <ChevronRight size={20} className="shrink-0" />
            </button>
          </div>
        </div>

        <GuideBookPicker
          isOpen={chooseBookOpen}
          selectedBookId={activeGuideId}
          bibleVersion={state.settings.bibleVersion}
          onClose={() => setChooseBookOpen(false)}
          onSelect={(id) => {
            setChooseBookOpen(false);
            setActiveGuideId(id);
          }}
        />

        {/* Shared with the Bible landing page — defined as BibleIndexModal above. */}
        <BibleIndexModal
          isOpen={isIndexModalOpen}
          selectedId={activeGuideId}
          onSelect={(id) => { setActiveGuideId(id); setIsIndexModalOpen(false); }}
          onClose={() => setIsIndexModalOpen(false)}
          mastery={mastery}
        />

        <Modal
          isOpen={chooseChapterOpen}
          onClose={() => setChooseChapterOpen(false)}
          variant="sheet"
          size="md"
          title="Choose chapter"
          subtitle={activeGuide.title}
        >
          <div className="grid grid-cols-[repeat(auto-fit,minmax(3rem,1fr))] gap-2 p-4">
            {Array.from({ length: Number(activeGuide.chapters) || 1 }, (_, i) => i + 1).map((ch) => (
              <button
                key={ch}
                type="button"
                onClick={() => {
                  setChooseChapterOpen(false);
                  openReading(activeGuide.id, ch);
                }}
                aria-label={`Read chapter ${ch}`}
                className="min-h-12 rounded-xl border border-card-border bg-card-elevated text-sm font-bold text-primary hover:border-accent hover:text-accent transition-colors tabular-nums"
              >
                {ch}
              </button>
            ))}
          </div>
        </Modal>

        <Modal
          isOpen={Boolean(blockChapterPicker)}
          onClose={() => setBlockChapterPicker(null)}
          variant="sheet"
          size="md"
          title={blockChapterPicker?.label || 'Choose chapter'}
          subtitle={blockChapterPicker ? `Chapters ${blockChapterPicker.start}–${blockChapterPicker.end}` : undefined}
        >
          {blockChapterPicker && (
            <div className="flex flex-col gap-4 p-5">
              <div className="grid grid-cols-5 sm:grid-cols-6 gap-2">
                {Array.from(
                  { length: blockChapterPicker.end - blockChapterPicker.start + 1 },
                  (_, i) => blockChapterPicker.start + i,
                ).map((ch) => (
                  <button
                    key={ch}
                    type="button"
                    onClick={() => {
                      setBlockChapterPicker(null);
                      openReading(activeGuide.id, ch);
                    }}
                    className="min-h-12 rounded-xl border border-card-border bg-card-elevated text-sm font-bold text-primary hover:border-accent hover:text-accent transition-colors tabular-nums"
                  >
                    {ch}
                  </button>
                ))}
              </div>
              <button
                type="button"
                onClick={() => {
                  const targetCh = blockChapterPicker.start;
                  setBlockChapterPicker(null);
                  setChapterThemesOpen(true);
                  setTimeout(() => handleScrollToChapter(targetCh), 40);
                }}
                className="self-start text-xs font-semibold text-accent hover:underline"
              >
                Jump to chapter themes ↓
              </button>
            </div>
          )}
        </Modal>

        <CommentaryModal
          isOpen={commentaryModalOpen}
          onClose={() => setCommentaryModalOpen(false)}
          bookId={activeGuide.id}
          bookName={activeGuide.title}
        />

        <TheologiansModal
          isOpen={theologiansModalOpen}
          onClose={() => setTheologiansModalOpen(false)}
        />

        {drillBlock && (
          <ChainDrill
            bookId={activeGuide.id}
            blockIndex={drillBlock.blockIndex}
            label={drillBlock.label}
            anchors={drillBlock.anchors}
            onClose={() => setDrillBlock(null)}
          />
        )}

        <Modal isOpen={isGroupModalOpen} onClose={() => { if (!isAddingAll) setIsGroupModalOpen(false); }}
          variant="sheet" size="md" title="Save key verses">
          <div className="flex flex-col gap-4 p-5">
            <p>Save {activeGuide.keyVerses?.length} passages in {addAllTranslation}.</p>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <p className="text-sm font-medium">Collections (optional)</p>
              <button disabled={isAddingAll} onClick={() => setIsManageTopicsOpen(true)}
                className="min-h-12 text-sm text-accent font-semibold">Manage collections</button>
            </div>
            <div className="flex flex-wrap gap-2">
              {[...(state.topics || []), ...(pendingCollection && !existingCollection ? [pendingCollection] : [])].map(topic => {
                const active = collectionIds.includes(topic.id);
                return (
                  <button key={topic.id} type="button" disabled={isAddingAll} aria-pressed={active}
                    onClick={() => setSelectedTopicIds(active ? collectionIds.filter(id => id !== topic.id) : [...collectionIds, topic.id])}
                    className={`min-h-12 px-4 text-sm font-medium rounded-2xl border [overflow-wrap:anywhere] ${active ? 'border-accent bg-accent/10 text-accent' : 'border-card-border text-secondary'}`}>
                    {topic.name}
                  </button>
                );
              })}
            </div>
            {isAddingGroup ? <CollectionCreator onCancel={() => setIsAddingGroup(false)}
              onChoose={id => {
                setSelectedTopicIds(ids => [...new Set([...ids, id])]);
                setIsAddingGroup(false);
              }} />
              : <button type="button" disabled={isAddingAll} onClick={() => setIsAddingGroup(true)}
                  className="self-start min-h-12 flex items-center gap-2 text-accent font-medium text-sm"><Plus size={18} />Add collection</button>}
            {saveProgress && <p role="status" className="text-secondary">{saveProgress}</p>}
            <Button disabled={isAddingAll || isAddingGroup} onClick={handleAddAllKeyVerses} className="w-full min-h-12">
              {isAddingAll ? 'Saving…' : 'Save passages'}
            </Button>
          </div>
        </Modal>

        {isManageTopicsOpen && (
          <ManageTopicsModal onClose={() => setIsManageTopicsOpen(false)} />
        )}
      </div>
    );
  }

  // ── Main listing view ──────────────────────────────────────────────────────
  return (
    <div className="flex flex-col gap-4 max-w-5xl mx-auto w-full">
      <header className="@container sticky top-0 z-20 bg-background pt-3 pb-1">
        <div className="flex flex-wrap items-center gap-x-1">
          <h1 className="destination-title min-w-fit text-primary flex-1">
            {activeTab === 'books' ? 'Bible' : 'Study guides'}
          </h1>
          {activeTab === 'guides' && (
            <button type="button" className="text-sm min-h-[48px] px-3 font-medium text-accent" onClick={() => switchTab('books')}>Books</button>
          )}
          <button type="button" aria-label="Search Scripture" title="Search Scripture" className="grid place-items-center size-[48px] rounded-full text-primary hover:bg-card-hover" onClick={() => navigate('/lookup', { state: origin })}>
            <Search size={23} />
          </button>
          {activeTab === 'books' && (
            <button type="button" aria-label="Book filters" title="Book filters" aria-expanded={filtersOpen} aria-controls="book-filters"
              onClick={() => { if (!filtersOpen) scrollToStart(); setFiltersOpen(!filtersOpen); }}
              className={`grid place-items-center size-[48px] rounded-full ${filtersOpen || filtersApplied ? 'bg-accent/15 text-accent' : 'text-primary hover:bg-card-hover'}`}>
              <SlidersHorizontal size={22} />
            </button>
          )}
          <button type="button" onClick={() => window.dispatchEvent(new Event('remora:open-settings'))} aria-label="Open settings" title="Settings"
            className="grid place-items-center size-[48px] rounded-full text-secondary hover:bg-card-hover">
            <Settings size={22} />
          </button>
        </div>
        {activeTab === 'books' && (
          <div className="flex flex-wrap items-center justify-between gap-x-1 @min-[22rem]:gap-x-2 gap-y-1 mt-1">
            <button type="button" aria-haspopup="dialog" onClick={() => setChooseBookOpen(true)}
              className="flex items-center gap-[6px] min-h-[48px] px-[8px] @min-[22rem]:px-4 rounded-full border border-card-border text-accent font-semibold text-sm hover:bg-card-hover">
              All books <ChevronDown size={18} />
            </button>
            <button type="button" onClick={() => switchTab('guides')} aria-label="Study guides" title="Study guides" className="flex min-w-[48px] min-h-[48px] items-center justify-center gap-2 px-[8px] rounded-full text-sm font-medium text-accent hover:bg-card-hover">
              <BookOpen size={20} /><span className="hidden sm:inline">Study guides</span><span className="hidden @min-[20rem]:inline sm:hidden">Guides</span>
            </button>
            <GalleryLayoutToggle columns={galleryColumns} onChange={setGalleryColumns} />
          </div>
        )}
      </header>

      <GuideBookPicker isOpen={chooseBookOpen} selectedBookId={null} bibleVersion={state.settings.bibleVersion}
        onClose={() => setChooseBookOpen(false)} onSelect={id => setActiveGuideId(id)} />

      {(filtersOpen || activeTab === 'guides') && (
        <div id="book-filters" className="flex flex-col gap-3">
          <div className="relative flex items-center gap-2 border border-card-border rounded-3xl min-h-14 pl-4 pr-1 focus-within:ring-2 focus-within:ring-accent">
            <Search className="shrink-0 text-secondary" size={20} />
            <input type="text" value={searchQuery} onChange={e => setSearchQuery(e.target.value)}
              aria-label={activeTab === 'books' ? 'Search all books' : 'Search study guides'}
              placeholder={activeTab === 'books' ? 'Book, theme or keyword' : 'Guide or topic'}
              className="w-full min-w-0 text-base text-primary bg-transparent outline-none placeholder:text-secondary" />
            {searchQuery && <button type="button" onClick={() => setSearchQuery('')} aria-label="Clear search" className="grid place-items-center shrink-0 size-12 rounded-full hover:bg-card-hover"><X size={20} /></button>}
          </div>
          {activeTab === 'books' && (
            <>
              {!searchQuery.trim() && (
                <div className="flex flex-wrap gap-2 items-center text-sm font-medium">
                  {testaments.map(([key, label]) => (
                    <button key={key} type="button" aria-pressed={testamentFilter === key}
                      onClick={() => { setTestamentFilter(key); setSectionFilter('All'); }}
                      className={`min-h-12 px-3.5 rounded-2xl border ${testamentFilter === key ? 'border-transparent bg-accent/15 text-accent' : 'border-card-border text-secondary hover:bg-card-hover'}`}>
                      {label}
                    </button>
                  ))}
                  <label className="relative flex items-center gap-1.5 min-h-12 px-4 rounded-full bg-accent/10 text-accent focus-within:ring-2 focus-within:ring-accent">
                    Section · {sectionFilter}<ChevronDown size={17} />
                    <select aria-label="Book section" value={sectionFilter} onChange={e => setSectionFilter(e.target.value)} className="absolute inset-0 w-full h-full cursor-pointer opacity-0">
                      <option value="All">All sections</option>
                      {LIBRARY_SECTION_GROUPS.filter(g => testamentFilter === 'ALL' || g.testament === testamentFilter)
                        .map(g => <option key={g.label}>{g.label}</option>)}
                    </select>
                  </label>
                </div>
              )}
              <div className="flex flex-wrap gap-x-3">
                <button type="button" aria-pressed={coversOnlyMode} onClick={() => setCoversOnlyMode(v => !v)}
                  className="flex items-center gap-2 px-3 min-h-12 rounded-full text-sm font-semibold text-accent hover:bg-card-hover">
                  {coversOnlyMode ? <Eye size={18} /> : <EyeOff size={18} />}
                  {coversOnlyMode ? 'Show book names' : 'Covers only'}
                </button>
                {filtersApplied && <button type="button" onClick={resetFilters} className="text-sm min-h-12 font-medium text-accent">Reset filters</button>}
              </div>
            </>
          )}
        </div>
      )}

      {!filtersOpen && activeTab === 'books' && filtersApplied && (
        <button type="button" aria-label={`Clear book filters, ${filtersApplied}`} onClick={resetFilters}
          className="self-start flex items-center gap-2 min-h-12 max-w-full text-sm font-medium rounded-2xl px-4 bg-accent/10 text-accent">
          <span className="truncate">{filtersApplied}</span><X size={18} className="shrink-0" />
        </button>
      )}

      {activeTab === 'guides' && !resourceSections.length && (
        <p role="status" className="text-secondary">No study guides found. Try another title or topic.</p>
      )}

      <div className="flex flex-col gap-8 pb-12">
        {activeTab === 'books' && (() => {
          const q = searchQuery.trim().toLowerCase();
          const bookMatches = (book: (typeof ALL_BOOKS)[number]) =>
            matchesBookSearch(book, q)
            || getBookName(book.id, book.name, state.settings.bibleVersion).toLowerCase().includes(q);

          if (q) {
            const matchedBooks = ALL_BOOKS.filter(bookMatches);
            if (matchedBooks.length === 0) {
              return (
                <div className="rounded-xl border border-card-border bg-card p-8 text-center flex flex-col items-center gap-3">
                  <h2 className="font-heading text-lg font-bold text-primary">No books found</h2>
                  <p className="text-sm text-secondary">Try another book name, theme, or keyword.</p>
                  <button
                    type="button"
                    onClick={() => {
                      setSearchQuery('');
                      setTestamentFilter('ALL');
                      setSectionFilter('All');
                    }}
                    className="rounded-full bg-accent/15 px-4 py-1.5 text-xs font-semibold text-accent hover:bg-accent/25 transition-colors"
                  >
                    Reset filters
                  </button>
                </div>
              );
            }
            return (
              <div className="flex flex-col gap-3">
                <p className="text-xs font-bold uppercase tracking-widest text-muted">
                  {matchedBooks.length} {matchedBooks.length === 1 ? 'book' : 'books'} matched
                </p>
                <div className={galleryGridClass(galleryColumns)}>
                  {matchedBooks.map((book) => (
                    <BookCard
                      key={book.id}
                      book={book}
                      onClick={() => setActiveGuideId(book.id)}
                      mastery={mastery[book.id]}
                      coversOnly={coversOnlyMode}
                    />
                  ))}
                </div>
              </div>
            );
          }

          const visibleGroups = LIBRARY_SECTION_GROUPS.filter((group) => {
            if (testamentFilter !== 'ALL' && group.testament !== testamentFilter) return false;
            if (sectionFilter !== 'All' && group.label !== sectionFilter) return false;
            return true;
          });

          return (
            <div className="flex flex-col gap-6 animate-[fadeIn_0.2s_ease-out]">
              {visibleGroups.map((group) => {
                const source = group.testament === 'OT' ? OT_BOOKS : NT_BOOKS;
                const books = source.filter((b) => group.sections.includes(b.section));
                if (!books.length) return null;
                const division = divisionForSection(books[0].section);
                const isGroupCollapsed = sectionFilter === 'All' && collapsedSections[group.label];
                return (
                  <div key={group.label} className="flex flex-col gap-3">
                    <button
                      type="button"
                      onClick={() => toggleSection(group.label)}
                      aria-expanded={sectionFilter === 'All' ? !isGroupCollapsed : undefined}
                      className="flex items-center min-h-12 justify-between border-b border-card-border pb-1.5 w-full text-left group hover:border-accent/50 transition-colors"
                    >
                      <span className="flex items-center flex-wrap gap-x-2">
                        <span className={`size-[6px] rounded-full ${division.color.bg}`} aria-hidden="true" />
                        <span className="text-sm font-semibold text-secondary">
                          {group.label}
                        </span>
                        <span className="text-xs text-muted font-medium">
                          · {books.length} {books.length === 1 ? 'book' : 'books'}
                        </span>
                      </span>
                      {sectionFilter === 'All' && (
                        isGroupCollapsed ? (
                          <ChevronRight className="w-3.5 h-3.5 text-accent opacity-70 group-hover:opacity-100" />
                        ) : (
                          <ChevronDown className="w-3.5 h-3.5 text-accent opacity-70 group-hover:opacity-100" />
                        )
                      )}
                    </button>
                    {!isGroupCollapsed && (
                      <div className={galleryGridClass(galleryColumns)}>
                        {books.map((book) => (
                          <BookCard
                            key={book.id}
                            book={book}
                            onClick={() => setActiveGuideId(book.id)}
                            mastery={mastery[book.id]}
                            coversOnly={coversOnlyMode}
                          />
                        ))}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          );
        })()}

        {activeTab === 'guides' && (
          <>
        {/* ── Study resources ── */}
        {resourceSections.map(section => {
          // A search that matched something should show it, not leave the reader to
          // expand a collapsed section to find out.
          const isCollapsed = !searchQuery.trim() && collapsedSections2[section.id];
          const total = section.groups.reduce((sum, g) => sum + g.guides.length, 0);

          return (
            <div key={section.id} className="flex flex-col gap-3">
              <button
                onClick={() => setCollapsedSections2(prev => ({ ...prev, [section.id]: !prev[section.id] }))}
                className="flex items-center justify-between group px-1"
              >
                <div className="flex flex-col items-start">
                  <h2 className="text-sm uppercase tracking-[0.15em] font-bold text-muted group-hover:text-primary transition-colors flex items-center gap-2">
                    {section.title}
                    <span className="text-muted/60 font-normal normal-case tracking-normal">{total}</span>
                  </h2>
                  <span className="text-xs text-secondary normal-case tracking-normal">{section.blurb}</span>
                </div>
                {isCollapsed ? <ChevronRight className="w-4 h-4 text-muted" /> : <ChevronDown className="w-4 h-4 text-muted" />}
              </button>

              {!isCollapsed && section.groups.map((group, gi) => (
                <div key={group.label || gi} className="flex flex-col gap-2">
                  {/* Skipped when a section holds one group — the section heading has
                      already said what these are. */}
                  {group.label && section.groups.length > 1 && (
                    <h3 className="text-xs uppercase tracking-[0.15em] font-bold text-muted/70 ml-1">
                      {group.label}
                    </h3>
                  )}
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                    {group.guides.map((guide: any) => (
                      <button
                        key={guide.id}
                        onClick={() => setActiveGuideId(guide.id)}
                        className="flex items-center gap-4 p-4 rounded-lg bg-card border border-card-border hover:border-accent/40 transition-colors text-left group"
                      >
                        <div className="text-2xl">{guide.icon}</div>
                        <div className="flex-1 flex flex-col min-w-0">
                          <span className="font-heading font-bold text-primary text-lg truncate">{guide.title}</span>
                          <span className="text-xs text-secondary">{guide.subtitle}</span>
                        </div>
                        <ChevronRight className="w-5 h-5 text-muted group-hover:text-accent transition-colors" />
                      </button>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          );
        })}
          </>
        )}
      </div>

      {isManageTopicsOpen && (
        <ManageTopicsModal onClose={() => setIsManageTopicsOpen(false)} />
      )}
    </div>
  );
};
