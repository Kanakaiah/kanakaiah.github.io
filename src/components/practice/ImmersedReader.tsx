import React, { useEffect, useMemo, useState, useRef, useLayoutEffect } from 'react';
import {
  ArrowDownUp,
  ChevronLeft,
  ChevronRight,
  Eye,
  EyeOff,
  Focus,
  Loader2,
  Maximize2,
  Minimize2,
  Square,
  Type,
  Volume2,
  X,
} from 'lucide-react';
import type { SortOrder, Verse } from '../../types/models';
import { practicePassage, readingSentences, studyThoughts } from '../../utils/studyText';
import { useKeepImmerseAwake, useWakeLock } from '../../hooks/useWakeLock';
import { useFocusTrap } from '../../utils/useFocusTrap';
import { BIBLE_VERSION_LABELS } from '../../data/bibleMap';
import { Switch } from '../ui/Switch';
import { Slider } from '../ui/Slider';
import { PracticeOrderSheet } from './PracticeFeedback';
import './practice.css';

const IMMERSE_APPEARANCE_KEY = 'remora_immerse_appearance';

export interface ImmerseAppearanceSettings {
  fontSize: number;
  lineHeight: number;
  layout: 'paragraph' | 'thought';
  masking: boolean;
  readingWidth: 'narrow' | 'comfort' | 'wide';
  font: 'serif' | 'sans' | 'system';
  theme: 'app' | 'paper' | 'night';
}

const DEFAULT_APPEARANCE: ImmerseAppearanceSettings = {
  fontSize: 26,
  lineHeight: 1.6,
  layout: 'paragraph',
  masking: false,
  readingWidth: 'comfort',
  font: 'serif',
  theme: 'app',
};

function loadAppearance(): ImmerseAppearanceSettings {
  try {
    const raw = localStorage.getItem(IMMERSE_APPEARANCE_KEY);
    if (!raw) return DEFAULT_APPEARANCE;
    const parsed = JSON.parse(raw) as Partial<ImmerseAppearanceSettings>;
    return {
      fontSize:
        typeof parsed.fontSize === 'number'
          ? Math.min(40, Math.max(22, parsed.fontSize))
          : DEFAULT_APPEARANCE.fontSize,
      lineHeight:
        typeof parsed.lineHeight === 'number'
          ? Math.min(2.0, Math.max(1.5, parsed.lineHeight))
          : DEFAULT_APPEARANCE.lineHeight,
      layout: parsed.layout === 'thought' ? 'thought' : 'paragraph',
      masking: Boolean(parsed.masking),
      readingWidth:
        parsed.readingWidth === 'narrow' || parsed.readingWidth === 'wide'
          ? parsed.readingWidth
          : 'comfort',
      font:
        parsed.font === 'sans' || parsed.font === 'system' ? parsed.font : 'serif',
      theme:
        parsed.theme === 'paper' || parsed.theme === 'night'
          ? parsed.theme
          : 'app',
    };
  } catch {
    return DEFAULT_APPEARANCE;
  }
}

function saveAppearance(settings: ImmerseAppearanceSettings) {
  try {
    localStorage.setItem(IMMERSE_APPEARANCE_KEY, JSON.stringify(settings));
  } catch {
    // Ignore storage quota errors in restricted browsing modes.
  }
}

const WIDTH_MAX_PX: Record<ImmerseAppearanceSettings['readingWidth'], string> = {
  narrow: '420px',
  comfort: '620px',
  wide: '840px',
};

const FONT_FAMILY_CSS: Record<ImmerseAppearanceSettings['font'], string> = {
  serif: "'Merriweather', 'Lora', Georgia, serif",
  sans: "'Inter', system-ui, -apple-system, sans-serif",
  system: 'system-ui, -apple-system, BlinkMacSystemFont, sans-serif',
};

export interface ImmersedReaderProps {
  verse: Verse;
  index: number;
  total: number;
  onPrev: () => void;
  onNext: () => void;
  onExit: () => void;
  isAutoPlaying: boolean;
  onToggleAutoPlay: () => void;
  onExposure?: () => void;
  verseOrder?: SortOrder;
  onChangeVerseOrder?: (order: SortOrder) => void;
  bibleVersion?: string;
  previousAvailable?: boolean;
  nextAvailable?: boolean;
  boundaryLabel?: string | null;
  isLoadingChapter?: boolean;
  chapterError?: string | null;
  onRetryChapter?: () => void;
  backgroundPlayback?: boolean;
  continueChapters?: boolean;
  onContinueChaptersChange?: (enabled: boolean) => void;
}

export const ImmersedReader: React.FC<ImmersedReaderProps> = ({
  verse,
  index,
  total,
  onPrev,
  onNext,
  onExit,
  isAutoPlaying,
  onToggleAutoPlay,
  onExposure,
  verseOrder,
  onChangeVerseOrder,
  bibleVersion,
  previousAvailable,
  nextAvailable,
  boundaryLabel,
  isLoadingChapter = false,
  chapterError = null,
  onRetryChapter,
  backgroundPlayback = false,
  continueChapters,
  onContinueChaptersChange,
}) => {
  const [keepAwake, setKeepAwake] = useKeepImmerseAwake();
  useWakeLock(keepAwake);

  const canPrev = previousAvailable ?? (total > 1 && index > 0);
  const canNext = nextAvailable ?? (total > 1 && index < total - 1);

  const [appearance, setAppearance] = useState<ImmerseAppearanceSettings>(loadAppearance);
  const [controlsVisible, setControlsVisible] = useState(true);
  type AppearanceDraft = ImmerseAppearanceSettings & { keepAwake: boolean; continueChapters?: boolean };
  const [draft, setDraft] = useState<AppearanceDraft | null>(null);
  const appearanceOpen = Boolean(draft);
  const dialog = useFocusTrap<HTMLDivElement>(appearanceOpen);
  const viewport = useRef<HTMLElement>(null);
  const adjust = (change: Partial<AppearanceDraft>) => setDraft(prev => prev && { ...prev, ...change });
  const [orderMenuOpen, setOrderMenuOpen] = useState(false);

  const [thoughtIndex, setThoughtIndex] = useState(0);
  const [thoughtHidden, setThoughtHidden] = useState(false);
  const [showContext, setShowContext] = useState(false);
  const [revealedSentences, setRevealedSentences] = useState<number[]>([]);

  const updateAppearance = (
    patch:
      | Partial<ImmerseAppearanceSettings>
      | ((prev: ImmerseAppearanceSettings) => ImmerseAppearanceSettings)
  ) => {
    const next = typeof patch === 'function' ? patch(appearance) : { ...appearance, ...patch };
    saveAppearance(next);
    setAppearance(next);
  };

  const passage = useMemo(() => practicePassage(verse.text || ''), [verse.text]);
  const text = passage.text;
  const sentences = useMemo(() => studyThoughts(text), [text]);
  const readingBlocks = useMemo(
    () =>
      text
        .split(/\n\s*\n/)
        .map(b => b.trim())
        .filter(Boolean),
    [text]
  );

  useLayoutEffect(() => {
    viewport.current?.scrollTo(0, 0);
  }, [verse.id, text, thoughtIndex, appearance.layout, appearance.masking]);

  // Reset before display, so a revealed sentence never flashes on the next passage.
  const [previous, setPrevious] = useState({ id: verse.id, text });
  if (previous.id !== verse.id || previous.text !== text) {
    setPrevious({ id: verse.id, text });
    setThoughtIndex(0);
    setThoughtHidden(false);
    setShowContext(false);
    setRevealedSentences([]);
  }

  // Report passage exposure once full passage or all sentences become visible/heard.
  useEffect(() => {
    if (!onExposure) return;
    if (!appearance.masking || isAutoPlaying) {
      onExposure();
    }
  }, [verse.id, text, appearance.masking, isAutoPlaying, onExposure]);

  // Keyboard shortcuts for desktop accessibility.
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (orderMenuOpen) {
        if (e.key === 'Escape') setOrderMenuOpen(false);
        return;
      }
      if (appearanceOpen) {
        if (e.key === 'Escape') setDraft(null);
        return;
      }
      if (e.key === 'Escape') {
        onExit();
      } else if (e.key === 'ArrowLeft' && canPrev && !isLoadingChapter) {
        onPrev();
      } else if (e.key === 'ArrowRight' && canNext && !isLoadingChapter) {
        onNext();
      } else if (e.key === ' ') {
        const tag = (e.target as HTMLElement | null)?.tagName;
        if (tag !== 'BUTTON' && tag !== 'INPUT') {
          e.preventDefault();
          onToggleAutoPlay();
        }
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [appearanceOpen, orderMenuOpen, canPrev, canNext, isLoadingChapter, onExit, onPrev, onNext, onToggleAutoPlay]);

  const themeFor = (theme: ImmerseAppearanceSettings['theme']) =>
    theme === 'paper' ? 'white' : theme === 'night' ? 'dark' : undefined;
  const themeClasses = useMemo(() => {
    if (appearance.theme === 'paper') {
      return {
        root: 'bg-[#FAF8F4] text-[#1E1B16]',
        muted: 'text-[#665F54]',
        surface: 'bg-[#EFECE4] border-[#DDD6C7]',
        sheet: 'bg-[#FAF8F4] text-[#1E1B16] border-[#DDD6C7]',
        chipIdle: 'bg-[#EFECE4] border-[#DDD6C7] text-[#4E473E]',
        chipActive: 'bg-accent border-accent text-on-accent',
      };
    }
    if (appearance.theme === 'night') {
      return {
        root: 'bg-[#000000] text-[#F1EEE8]',
        muted: 'text-[#9B9589]',
        surface: 'bg-[#121212] border-[#262626]',
        sheet: 'bg-[#111111] text-[#F1EEE8] border-[#262626]',
        chipIdle: 'bg-[#171717] border-[#2C2C2C] text-[#BDB7AB]',
        chipActive: 'bg-accent border-accent text-on-accent',
      };
    }
    return {
      root: 'bg-background text-primary',
      muted: 'text-secondary',
      surface: 'bg-card border-card-border',
      sheet: 'bg-card-elevated text-primary border-card-border',
      chipIdle: 'bg-card border-card-border text-secondary hover:text-primary',
      chipActive: 'bg-accent border-accent text-on-accent',
    };
  }, [appearance.theme]);

  const safeThoughtIndex = Math.min(thoughtIndex, Math.max(0, sentences.length - 1));
  const currentThought = sentences[safeThoughtIndex] || text;
  const previewThought =
    sentences.length > 1
      ? (sentences[safeThoughtIndex + 1] ?? sentences[safeThoughtIndex - 1] ?? '').trim()
      : '';

  const hiddenControlClass = (visible: boolean) =>
    visible ? 'opacity-100' : 'opacity-0 pointer-events-none select-none';

  const revealSentence = (idx: number) => {
    setRevealedSentences(prev => (prev.includes(idx) ? prev : [...prev, idx]));
    onExposure?.();
  };

  return (
    <div
      data-theme={themeFor(appearance.theme)}
      className={`immerse-reader fixed top-0 left-0 right-0 z-50 flex flex-col min-h-0 w-full transition-colors ${themeClasses.root}`}
      style={{
        height: 'var(--app-height)',
        paddingTop: 'env(safe-area-inset-top, 0px)',
        paddingBottom: 'env(safe-area-inset-bottom, 0px)',
      }}
    >
      {/* Top Bar (fixed slot stability in Focus Mode) */}
      <header className="shrink-0 flex items-center justify-between gap-1 px-2 sm:px-5 min-h-14 py-1.5">
        <button
          type="button"
          onClick={onExit}
          disabled={!controlsVisible}
          aria-hidden={!controlsVisible}
          aria-label="Exit immersed reader"
          className={`w-12 h-12 rounded-full flex items-center justify-center transition-opacity ${hiddenControlClass(
            controlsVisible
          )} hover:bg-black/10 dark:hover:bg-white/10`}
        >
          <X className="w-5 h-5" />
        </button>

        <div className="min-w-0 flex-1 text-center px-2">
          <p className="font-serif font-semibold text-base sm:text-lg leading-tight">
            {verse.ref}
          </p>
          <p className={`text-sm ${themeClasses.muted}`}>
            {onChangeVerseOrder ? 'Passage' : 'Verse'} {index + 1} of {Math.max(1, total)}
            {bibleVersion ? ` · ${BIBLE_VERSION_LABELS[bibleVersion] || bibleVersion}` : ''}
          </p>
        </div>

        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={() => setDraft({ ...appearance, keepAwake, continueChapters })}
            disabled={!controlsVisible}
            aria-hidden={!controlsVisible}
            aria-label="Reading appearance"
            title="Reading appearance"
            className={`w-12 h-12 rounded-full flex items-center justify-center transition-opacity ${hiddenControlClass(
              controlsVisible
            )} hover:bg-black/10 dark:hover:bg-white/10`}
          >
            <Type className="w-5 h-5" />
          </button>

          <button
            type="button"
            onClick={() => {
              setControlsVisible(v => !v);
              setOrderMenuOpen(false);
            }}
            aria-label={controlsVisible ? 'Hide controls' : 'Show controls'}
            title={controlsVisible ? 'Hide controls' : 'Show controls'}
            className="w-12 h-12 rounded-full flex items-center justify-center hover:bg-black/10 dark:hover:bg-white/10 transition-colors"
          >
            {controlsVisible ? (
              <Minimize2 className="w-5 h-5" />
            ) : (
              <Maximize2 className="w-5 h-5" />
            )}
          </button>
        </div>
      </header>

      {/* Main Scrollable Viewport */}
      <section
        ref={viewport}
        aria-label="Immersed passage"
        tabIndex={0}
        className="flex-1 min-h-0 overflow-y-auto px-5 py-4 sm:py-8 flex flex-col items-center"
        onClick={() => {
          if (!controlsVisible) setControlsVisible(true);
        }}
      >
        <div
          className="w-full my-auto shrink-0 flex flex-col gap-5 text-center text-balance"
          style={{ maxWidth: WIDTH_MAX_PX[appearance.readingWidth] }}
        >
          {!text ? <p>This passage is unavailable in the selected edition.</p> : appearance.layout === 'thought' ? (
            <div className="flex flex-col gap-5">
              <div className="flex items-center justify-between gap-2">
                <span className={`text-xs font-semibold uppercase tracking-wider ${themeClasses.muted}`}>
                  Thought {safeThoughtIndex + 1} of {Math.max(1, sentences.length)}
                </span>
                {verse.note && controlsVisible && (
                  <span className={`text-xs italic truncate max-w-[60%] ${themeClasses.muted}`}>
                    {verse.note}
                  </span>
                )}
              </div>

              {thoughtHidden ? (
                <div className={`rounded-2xl border p-6 text-center ${themeClasses.surface}`}>
                  <p className="font-heading font-bold text-xl">Recall this thought.</p>
                  <p className={`text-sm mt-1 ${themeClasses.muted}`}>
                    Say or picture the line in your mind, then check yourself.
                  </p>
                </div>
              ) : (
                <p
                  style={{
                    fontSize: `${appearance.fontSize / 16}rem`,
                    lineHeight: appearance.lineHeight,
                    fontFamily: FONT_FAMILY_CSS[appearance.font],
                  }}
                  className="font-normal tracking-[-0.01em] whitespace-pre-wrap"
                >
                  {currentThought.trim()}
                </p>
              )}

              {!thoughtHidden && !showContext && previewThought && (
                <p
                  style={{
                    fontSize: `${Math.round(appearance.fontSize * 0.85) / 16}rem`,
                    lineHeight: appearance.lineHeight,
                    fontFamily: FONT_FAMILY_CSS[appearance.font],
                  }}
                  className={`${themeClasses.muted} whitespace-pre-wrap`}
                >
                  {previewThought}
                </p>
              )}

              <div className="flex flex-wrap items-center justify-center gap-2.5 pt-2">
                <button
                  type="button"
                  disabled={safeThoughtIndex <= 0}
                  onClick={() => {
                    setThoughtIndex(i => Math.max(0, i - 1));
                    setThoughtHidden(false);
                    setShowContext(false);
                  }}
                  className={`px-3.5 py-2 rounded-xl border text-xs font-semibold transition-opacity disabled:opacity-35 ${themeClasses.surface}`}
                >
                  Previous thought
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setThoughtHidden(h => !h);
                    setShowContext(false);
                  }}
                  className="px-4 py-2 rounded-xl bg-accent text-on-accent text-xs font-bold inline-flex items-center gap-1.5"
                >
                  {thoughtHidden ? (
                    <>
                      <Eye className="w-3.5 h-3.5" />
                      Show thought
                    </>
                  ) : (
                    <>
                      <EyeOff className="w-3.5 h-3.5" />
                      Hide to recall
                    </>
                  )}
                </button>

                <button
                  type="button"
                  disabled={safeThoughtIndex >= sentences.length - 1}
                  onClick={() => {
                    setThoughtIndex(i => Math.min(sentences.length - 1, i + 1));
                    setThoughtHidden(false);
                    setShowContext(false);
                  }}
                  className={`px-3.5 py-2 rounded-xl border text-xs font-semibold transition-opacity disabled:opacity-35 ${themeClasses.surface}`}
                >
                  Next thought
                </button>
              </div>

              {!thoughtHidden && (
                <div>
                  <button
                    type="button"
                    onClick={() => setShowContext(v => !v)}
                    className="text-xs font-semibold text-accent hover:underline"
                  >
                    {showContext ? 'Close whole passage' : 'Read in context'}
                  </button>
                  {showContext && (
                    <div
                      className={`mt-3 rounded-2xl border p-4 whitespace-pre-wrap ${themeClasses.surface}`}
                      style={{
                        fontSize: `${Math.max(18, Math.round(appearance.fontSize * 0.85)) / 16}rem`,
                        lineHeight: appearance.lineHeight,
                        fontFamily: FONT_FAMILY_CSS[appearance.font],
                      }}
                    >
                      {text}
                    </div>
                  )}
                </div>
              )}
            </div>
          ) : !appearance.masking ? (
            <div className="flex flex-col gap-5">
              {(readingBlocks.length > 0 ? readingBlocks : [text]).map((block, bIdx) => (
                <p
                  key={bIdx}
                  style={{
                    fontSize: `${appearance.fontSize / 16}rem`,
                    lineHeight: appearance.lineHeight,
                    fontFamily: FONT_FAMILY_CSS[appearance.font],
                  }}
                  className="font-normal tracking-[-0.01em] whitespace-pre-wrap"
                >
                  {readingSentences(block).map((clause, i) => (
                    <span key={i} className="block text-balance">{clause.trim()}{' '}</span>
                  ))}
                </p>
              ))}
            </div>
          ) : (
            <div className="flex flex-col gap-3.5">
              {sentences.map((sentence, idx) => {
                const isRevealed = revealedSentences.includes(idx);
                if (isRevealed) {
                  return (
                    <p
                      key={idx}
                      style={{
                        fontSize: `${appearance.fontSize / 16}rem`,
                        lineHeight: appearance.lineHeight,
                        fontFamily: FONT_FAMILY_CSS[appearance.font],
                      }}
                      className="font-normal tracking-[-0.01em] whitespace-pre-wrap"
                    >
                      {sentence.trim()}
                    </p>
                  );
                }
                return (
                  <button
                    key={idx}
                    type="button"
                    onClick={() => revealSentence(idx)}
                    className={`w-full min-h-[52px] px-4 py-3 rounded-2xl border text-sm font-semibold text-center transition-colors hover:border-accent ${themeClasses.surface}`}
                  >
                    Reveal sentence {idx + 1}
                  </button>
                );
              })}
            </div>
          )}
        </div>
      </section>

      {text && controlsVisible && (
        <div className="immerse-quick flex flex-wrap items-center justify-between gap-x-2 px-4 max-w-[720px] mx-auto w-full shrink-0">
          <button type="button" disabled={appearance.masking || thoughtHidden}
            aria-label={appearance.layout === 'paragraph' ? 'Focus' : 'Whole passage'}
            className="inline-flex items-center gap-2 text-sm text-accent font-semibold px-2 disabled:opacity-40"
            onClick={() => {
              updateAppearance({ layout: appearance.layout === 'paragraph' ? 'thought' : 'paragraph', masking: false });
              setShowContext(false);
              setThoughtHidden(false);
            }}>
            <Focus size={19} aria-hidden /><span className="quick-label">{appearance.layout === 'paragraph' ? 'Focus' : 'Whole passage'}</span>
          </button>
          {appearance.layout === 'paragraph' && <button type="button" aria-label={appearance.masking ? 'Show words' : 'Hide words'} className="inline-flex gap-2 items-center px-2 text-sm font-semibold text-accent"
            onClick={() => {
              updateAppearance({ masking: !appearance.masking });
              setRevealedSentences([]);
            }}>
            {appearance.masking ? <Eye size={19} aria-hidden /> : <EyeOff size={19} aria-hidden />}
            <span className="quick-label">{appearance.masking ? 'Show words' : 'Hide words'}</span>
          </button>}
        </div>
      )}


      {(isLoadingChapter || chapterError || boundaryLabel) && (
        <div className={`shrink-0 px-4 sm:px-6 pt-2 flex items-center justify-center gap-2 text-xs ${themeClasses.muted}`}>
          {isLoadingChapter && <Loader2 className="w-3.5 h-3.5 animate-spin text-accent shrink-0" />}
          <span className={`text-center ${chapterError ? 'text-[var(--danger)] font-medium' : ''}`}>
            {isLoadingChapter ? 'Loading chapter…' : chapterError || boundaryLabel}
          </span>
          {chapterError && onRetryChapter && (
            <button
              type="button"
              onClick={onRetryChapter}
              className="text-accent font-semibold hover:underline shrink-0"
            >
              Retry
            </button>
          )}
        </div>
      )}

      {/* Bottom Bar (keeps slot layout stable when Focus Mode hides outer controls) */}
      <footer className="shrink-0 mx-auto max-w-[720px] w-full px-2 sm:px-6 min-h-16 py-2 flex items-center justify-between gap-1">
        <button
          type="button"
          onClick={onPrev}
          disabled={!controlsVisible || !canPrev || isLoadingChapter}
          aria-hidden={!controlsVisible || !(total > 1 || canPrev || canNext)}
          aria-label="Previous verse"
          className={`w-12 h-12 rounded-full flex items-center justify-center border transition-opacity disabled:opacity-30 ${
            themeClasses.surface
          } ${hiddenControlClass(controlsVisible && (total > 1 || canPrev || canNext))}`}
        >
          <ChevronLeft className="w-5 h-5" />
        </button>

        <div className="flex items-center gap-2 relative">
          <button
            type="button"
            onClick={onToggleAutoPlay}
            disabled={(!controlsVisible && !isAutoPlaying) || (!isAutoPlaying && isLoadingChapter)}
            aria-label={isAutoPlaying ? 'Stop reading aloud' : 'Read aloud'}
            className={`listen-toggle px-3 sm:px-5 min-h-12 rounded-full font-semibold text-sm inline-flex justify-center items-center gap-2 transition-all ${
              isAutoPlaying
                ? 'bg-accent text-on-accent shadow-sm'
                : `${themeClasses.surface} border hover:border-accent/60 disabled:opacity-40`
            } ${hiddenControlClass(controlsVisible || isAutoPlaying)}`}
          >
            {isAutoPlaying ? (
              <>
                <Square className="w-4 h-4 fill-current" />
                <span className="listen-label">Stop</span>
              </>
            ) : (
              <>
                <Volume2 className="w-4 h-4" />
                <span className="listen-label">{backgroundPlayback && !onChangeVerseOrder ? 'Listen from here' : 'Listen'}</span>
              </>
            )}
          </button>

          {onChangeVerseOrder && total > 1 && (
            <div className={hiddenControlClass(controlsVisible)}>
              <button
                type="button"
                disabled={!controlsVisible || total <= 1}
                onClick={() => setOrderMenuOpen(o => !o)}
                aria-haspopup="dialog"
                aria-expanded={orderMenuOpen}
                aria-label="Verse order"
                title="Verse order"
                className={`w-12 h-12 rounded-full border flex items-center justify-center transition-colors disabled:opacity-40 ${themeClasses.surface}`}
              >
                <ArrowDownUp className="w-4 h-4" />
              </button>

              <PracticeOrderSheet
                open={orderMenuOpen && controlsVisible}
                order={verseOrder}
                onSelect={onChangeVerseOrder}
                onDismiss={() => setOrderMenuOpen(false)}
              />
            </div>
          )}
        </div>

        <button
          type="button"
          onClick={onNext}
          disabled={!controlsVisible || !canNext || isLoadingChapter}
          aria-hidden={!controlsVisible || !(total > 1 || canPrev || canNext)}
          aria-label="Next verse"
          className={`w-12 h-12 rounded-full flex items-center justify-center border transition-opacity disabled:opacity-30 ${
            themeClasses.surface
          } ${hiddenControlClass(controlsVisible && (total > 1 || canPrev || canNext))}`}
        >
          <ChevronRight className="w-5 h-5" />
        </button>
      </footer>

      {/* Reading Appearance Bottom Sheet */}
      {draft && (
        <div
          className="fixed inset-0 z-[60] bg-scrim backdrop-blur-[2px] flex items-end sm:items-center justify-center"
          onClick={() => setDraft(null)}
        >
          <div
            ref={dialog}
            data-theme={themeFor(draft.theme)}
            role="dialog"
            aria-modal="true"
            aria-label="Reading appearance"
            className={`appearance-panel w-full max-w-lg max-h-[85dvh] overflow-y-auto rounded-t-[24px] sm:rounded-[20px] border p-6 flex flex-col gap-5 shadow-2xl animate-[slideInUp_0.28s_cubic-bezier(0.16,1,0.3,1)] sm:animate-[fadeScaleIn_0.2s_ease-out] bg-card text-primary border-card-border`}
            onClick={e => e.stopPropagation()}
          >
            <div className="flex justify-center -mt-2 pb-1 sm:hidden" aria-hidden="true">
              <div className="w-10 h-1 rounded-full bg-card-border-hover" />
            </div>
            <div className="flex items-center justify-between gap-3">
              <h2 className="text-xl font-heading font-bold">Reading appearance</h2>
              <button type="button" onClick={() => setDraft(null)} aria-label="Cancel appearance changes" className="rounded-full p-3 text-secondary hover:bg-card-hover"><X size={20} /></button>
            </div>
            <div className="rounded-2xl bg-card-elevated text-primary border border-card-border p-4 text-center text-balance"
              style={{ fontSize: `${draft.fontSize / 16}rem`, lineHeight: draft.lineHeight, fontFamily: FONT_FAMILY_CSS[draft.font] }}>
              {appearance.masking || thoughtHidden ? 'Preview your reading style' : readingBlocks[0]?.trim() || 'Reading preview'}
            </div>


            <div
              onClick={() => adjust({ keepAwake: !draft.keepAwake })}
              className="flex items-center justify-between gap-3 cursor-pointer py-1"
            >
              <div className="flex flex-col">
                <span className="text-sm font-medium">Keep Immerse awake</span>
                <span className={`text-xs ${'text-secondary'}`}>While Immerse is on screen</span>
              </div>
              <Switch
                checked={draft.keepAwake}
                onChange={keepAwake => adjust({ keepAwake })}
                ariaLabel="Keep Immerse awake"
              />
            </div>

            {continueChapters !== undefined && onContinueChaptersChange !== undefined && (
              <div
                onClick={() => adjust({ continueChapters: !draft.continueChapters })}
                className="flex items-center justify-between gap-3 cursor-pointer py-1"
              >
                <span className="text-sm font-medium">Continue chapters</span>
                <Switch
                  checked={Boolean(draft.continueChapters)}
                  onChange={continueChapters => adjust({ continueChapters })}
                  ariaLabel="Continue chapters"
                />
              </div>
            )}

            <Slider
              label="Text size"
              valueLabel={`${draft.fontSize}px`}
              min={22}
              max={40}
              step={2}
              value={draft.fontSize}
              onChange={(val) => adjust({ fontSize: val })}
              ariaLabel="Text size"
            />

            <Slider
              label="Line spacing"
              valueLabel={draft.lineHeight.toFixed(1)}
              min={1.5}
              max={2.0}
              step={0.1}
              value={draft.lineHeight}
              onChange={(val) => adjust({ lineHeight: val })}
              ariaLabel="Line spacing"
            />

            <div className="flex flex-col gap-2">
              <span className="text-sm font-medium">Layout</span>
              <div className="flex flex-wrap gap-2">
                {(
                  [
                    { key: 'paragraph', label: 'Whole passage' },
                    { key: 'thought', label: 'Thought focus' },
                  ] as const
                ).map(opt => (
                  <button
                    key={opt.key}
                    type="button"
                    onClick={() => adjust({ layout: opt.key, masking: false })}
                    aria-pressed={draft.layout === opt.key}
                    className={`px-3.5 py-1.5 rounded-full border text-sm font-semibold transition-colors ${
                      draft.layout === opt.key
                        ? 'bg-accent border-accent text-on-accent'
                        : 'bg-card-elevated border-card-border text-secondary'
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
              <p className={`text-xs ${'text-secondary'}`}>
                Complete sentences are kept together when reviewed thought boundaries are unavailable.
              </p>
              {draft.layout === 'paragraph' && (
                <div>
                  <button
                    type="button"
                    onClick={() => adjust({ masking: !draft.masking })}
                    className="text-xs font-semibold text-accent hover:underline"
                  >
                    {draft.masking ? 'Show whole passage' : 'Hide to recall'}
                  </button>
                </div>
              )}
            </div>

            <div className="flex flex-col gap-2">
              <span className="text-sm font-medium">Reading width</span>
              <div className="flex flex-wrap gap-2">
                {(
                  [
                    { key: 'narrow', label: 'Narrow' },
                    { key: 'comfort', label: 'Comfort' },
                    { key: 'wide', label: 'Wide' },
                  ] as const
                ).map(opt => (
                  <button
                    key={opt.key}
                    type="button"
                    onClick={() => adjust({ readingWidth: opt.key })}
                    aria-pressed={draft.readingWidth === opt.key}
                    className={`px-3.5 py-1.5 rounded-full border text-sm font-semibold transition-colors ${
                      draft.readingWidth === opt.key
                        ? 'bg-accent border-accent text-on-accent'
                        : 'bg-card-elevated border-card-border text-secondary'
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="flex flex-col gap-2">
              <span className="text-sm font-medium">Typeface</span>
              <div className="flex flex-wrap gap-2">
                {(
                  [
                    { key: 'serif', label: 'Serif' },
                    { key: 'sans', label: 'Sans' },
                    { key: 'system', label: 'System' },
                  ] as const
                ).map(opt => (
                  <button
                    key={opt.key}
                    type="button"
                    onClick={() => adjust({ font: opt.key })}
                    aria-pressed={draft.font === opt.key}
                    className={`px-3.5 py-1.5 rounded-full border text-sm font-semibold transition-colors ${
                      draft.font === opt.key
                        ? 'bg-accent border-accent text-on-accent'
                        : 'bg-card-elevated border-card-border text-secondary'
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>

            <div className="flex flex-col gap-2">
              <span className="text-sm font-medium">Theme</span>
              <div className="flex flex-wrap gap-2">
                {(
                  [
                    { key: 'app', label: 'App theme' },
                    { key: 'paper', label: 'Paper' },
                    { key: 'night', label: 'Night' },
                  ] as const
                ).map(opt => (
                  <button
                    key={opt.key}
                    type="button"
                    onClick={() => adjust({ theme: opt.key })}
                    aria-pressed={draft.theme === opt.key}
                    className={`px-3.5 py-1.5 rounded-full border text-sm font-semibold transition-colors ${
                      draft.theme === opt.key
                        ? 'bg-accent border-accent text-on-accent'
                        : 'bg-card-elevated border-card-border text-secondary'
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            </div>
            <div className="appearance-actions sticky -bottom-6 -mx-6 px-6 pt-3 pb-5 bg-card border-t border-card-border flex flex-wrap justify-end gap-2">
              <button type="button" className="min-h-12 px-4 text-accent font-semibold text-sm" onClick={() => setDraft(null)}>Cancel</button>
              <button type="button" className="min-h-12 rounded-full px-6 bg-accent text-on-accent font-semibold text-sm" onClick={() => {
                if (draft.layout !== appearance.layout || draft.masking !== appearance.masking) {
                  setThoughtHidden(false);
                  setShowContext(false);
                  setRevealedSentences([]);
                }
                const { keepAwake: awake, continueChapters: continuous, ...next } = draft;
                updateAppearance(next);
                setKeepAwake(awake);
                if (continuous !== undefined && continuous !== continueChapters) {
                  onContinueChaptersChange?.(continuous);
                }
                setDraft(null);
              }}>Apply</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
