import React, { useCallback, useEffect, useMemo, useLayoutEffect, useState } from 'react';
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { BookOpen, ChevronLeft, ChevronRight, ArrowLeft } from 'lucide-react';
import { useApp } from '../context/AppContext';
import { useToast } from '../context/ToastContext';
import { evaluateSM2, formatInterval, isDue, suggestedScore } from '../utils/sm2';
import { PracticeHub } from '../components/practice/PracticeHub';
import { loadPausedReview, savePausedReview, type PausedReview } from '../components/practice/pausedReview';
import { savedCollections, visibleRef, editionLabel } from '../components/dashboard/passages';
import { scriptureStyle } from '../components/guides/scriptureStyle';
import { parseVerseRef } from '../utils/verseText';
import { readerPath } from '../utils/readerRoute';
import '../components/practice/practice.css';
import { BIBLE_BOOKS_ORDER, parseReference } from '../utils/bible';
import { cueForRepetition, cueLevelToNumber } from '../utils/cue';
import { buildReviewEvent } from '../utils/reviewLog';
import { practicePassage } from '../utils/studyText';
import type { ReviewEvent, SortOrder, Verse } from '../types/models';
import { useWakeLock } from '../hooks/useWakeLock';
import { Button } from '../components/ui/Button';
import { Modal } from '../components/ui/Modal';

import { FirstLetterMode } from '../components/practice/FirstLetterMode';
import { EraserMode } from '../components/practice/EraserMode';
import { ScrambleMode } from '../components/practice/ScrambleMode';
import { TypingMode } from '../components/practice/TypingMode';
import { SpeechMode } from '../components/practice/SpeechMode';
import { ListenMode } from '../components/practice/ListenMode';
import { ImmersedReader } from '../components/practice/ImmersedReader';
import { AnchorDrill } from '../components/practice/AnchorDrill';
import { ThemeDrill } from '../components/practice/ThemeDrill';
import { Session } from '../components/practice/Session';
import {
  BuildPassageMode,
  ReferenceRecallMode,
} from '../components/practice/PassageLearningModes';
import { IS_LEARNING_MODE, type PracticeModeKey } from '../components/practice/modes';
import {
  PracticeModePicker,
  PracticeOrderMenu,
  ReviewAnswer,
  ReviewGrades,
} from '../components/practice/PracticeFeedback';

type Subject = 'theme' | 'anchor' | 'verse';

const MODE_TO_LOG: Partial<Record<PracticeModeKey, ReviewEvent['mode']>> = {
  typing: 'type',
  speech: 'speak',
  read: 'reveal',
  scramble: 'scramble',
  eraser: 'erase',
  'first-letter': 'reveal',
  build: 'assisted',
  listen: 'assisted',
  immersed: 'assisted',
  reference: 'reference',
};

function sortVersesList(
  list: Verse[],
  order: SortOrder,
  randomKeys: Map<string, number>
): Verse[] {
  const copy = [...list];
  const now = new Date();
  copy.sort((a, b) => {
    if (order === 'bible-asc') {
      const refA = parseReference(a.ref);
      const refB = parseReference(b.ref);
      if (refA.bookIndex !== refB.bookIndex) return refA.bookIndex - refB.bookIndex;
      if (refA.chapter !== refB.chapter) return refA.chapter - refB.chapter;
      return refA.verse - refB.verse;
    }
    if (order === 'random') {
      return (randomKeys.get(a.id) ?? 0) - (randomKeys.get(b.id) ?? 0);
    }
    if (order === 'smart') {
      const aDue = isDue(a.sm2, now) ? 0 : 1;
      const bDue = isDue(b.sm2, now) ? 0 : 1;
      if (aDue !== bDue) return aDue - bDue;
      const efactorDiff = (a.sm2?.efactor ?? 2.5) - (b.sm2?.efactor ?? 2.5);
      if (Math.abs(efactorDiff) > 0.01) return efactorDiff;
      return (a.sm2?.repetition ?? 0) - (b.sm2?.repetition ?? 0);
    }
    if (order === 'date-asc') {
      return new Date(a.addedDate || 0).getTime() - new Date(b.addedDate || 0).getTime();
    }
    if (order === 'date-desc') {
      return new Date(b.addedDate || 0).getTime() - new Date(a.addedDate || 0).getTime();
    }
    return a.ref.localeCompare(b.ref);
  });
  return copy;
}

export const Practice: React.FC = () => {
  const location = useLocation();
  const { state } = useApp();
  const scripture = scriptureStyle(state.settings);
  return <div className="practice-screen min-h-full" style={{
    '--practice-scripture-size': scripture.fontSize,
    '--practice-scripture-font': scripture.fontFamily,
    '--practice-scripture-height': scripture.lineHeight,
  } as React.CSSProperties}>
    <PracticeRoute key={location.key + location.search} />
  </div>;
};

function randomKeys(verses: Verse[]) {
  return new Map(verses.map(verse => [verse.id, Math.random()]));
}

function PracticeRoute() {
  const { state, dispatch } = useApp();
  const { showToast } = useToast();
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();

  const navState = location.state as {
    subject?: Subject;
    sweepBookIds?: string[];
    focusBookId?: string;
    queueIds?: string[];
    fromChoices?: boolean;
  } | null;

  const origin = location.key + location.search;
  const modeParam = searchParams.get('mode');
  const targetId = searchParams.get('id');
  const reviewing = modeParam === 'review' || modeParam === 'resume';
  const returning = modeParam === 'return';
  const hub = !targetId && (!modeParam || modeParam === 'free') && navState?.subject !== 'anchor' && navState?.subject !== 'theme' && !navState?.focusBookId;
  const [paused] = useState(() => loadPausedReview(state.verses));
  const [restored] = useState(() => {
    if (modeParam === 'resume' || (reviewing && paused?.origin === origin)) return paused;
    const reader = loadPausedReview(state.verses, true);
    return returning || (!hub && !reviewing && reader?.origin === origin) ? reader : null;
  });
  const reviewOrder = searchParams.get('order');
  const initialOrder = reviewOrder === 'canonical' ? 'bible-asc' : reviewOrder === 'random' ? 'random' : 'smart';
  const [activeTopicFilter, setActiveTopicFilter] = useState(restored ? restored.topic : searchParams.get('topic'));
  const [practiceDueOnly, setPracticeDueOnly] = useState(searchParams.get('due') === 'true');
  const [isTopicModalOpen, setIsTopicModalOpen] = useState(false);
  const [showPause, setShowPause] = useState(false);
  const [verseOrder, setVerseOrder] = useState<SortOrder>(restored?.order || (reviewing ? initialOrder : state.sortOrder || 'smart'));
  const exercise = searchParams.get('exercise');
  const [activeMode, setActiveMode] = useState<PracticeModeKey>(() => restored?.mode ??
    (exercise && Object.hasOwn(IS_LEARNING_MODE, exercise) ? exercise as PracticeModeKey : 'read'));
  const [lastMode, setLastMode] = useState<PracticeModeKey | null>(null);
  useWakeLock(!hub && activeMode !== 'immersed');

  const [activeIndex, setActiveIndex] = useState(restored?.index ?? 0);
  const [isFinished, setIsFinished] = useState(false);
  const [isRevealed, setIsRevealed] = useState(restored?.revealed ?? false);
  const [assistedIds, setAssistedIds] = useState(() => new Set<string>(restored?.assisted));
  const [firstLetterSeenByVerse, setFirstLetterSeenByVerse] = useState<PausedReview['hints']>(restored?.hints ?? {});

  const [modeAccuracy, setModeAccuracy] = useState<number | null>(restored?.accuracy ?? null);
  const [modeCommitted, setModeCommitted] = useState<string | null>(restored?.committed ?? null);
  const [hintRevealedRatio, setHintRevealedRatio] = useState<number | null>(null);
  const [eraserHiddenRatio, setEraserHiddenRatio] = useState<number | null>(null);
  const [scrambleAccuracy, setScrambleAccuracy] = useState<number | null>(null);
  const [lastReviewMessage, setLastReviewMessage] = useState<string | null>(null);
  const [attemptVersion, setAttemptVersion] = useState(0);
  const [listenSet, setListenSet] = useState(0);
  const [isAutoPlaying, setIsAutoPlaying] = useState(false);

  const stopSpeech = useCallback(() => {
    setIsAutoPlaying(false);
    if ('speechSynthesis' in window) {
      window.speechSynthesis.cancel();
    }
  }, []);

  useEffect(() => () => stopSpeech(), [stopSpeech]);

  const collections = useMemo(() => savedCollections(state.topics ?? [], state.verses), [state.topics, state.verses]);
  const selectedCollection = collections.find(t => t.id === activeTopicFilter ||
    (activeTopicFilter === '__general__' && t.name.trim().toLowerCase() === 'general'));
  const collectionPool = activeTopicFilter ? selectedCollection?.verses ?? [] : state.verses;
  const dueCount = collectionPool.filter(v => isDue(v.sm2)).length;

  // Freeze IDs when starting a set. A newly graded item can cease to be due or
  // move down the smart sort, but neither should skip its successor.
  const [queueIds, setQueueIds] = useState(() => {
    if (restored) return restored.ids;
    if (returning || modeParam === 'resume' || hub) return [];
    const dueOnly = reviewing || practiceDueOnly;
    const pool = dueOnly ? collectionPool.filter(v => isDue(v.sm2)) : collectionPool;
    // A bookmarked review or a fresh due-only set can be empty. Even IDs
    // supplied by browser history may have been graded since the link opened.
    const requested = targetId ? [targetId] : navState?.queueIds;
    if (requested) {
      if (!dueOnly) return requested;
      const eligible = new Set(pool.map(verse => verse.id));
      return requested.filter(id => eligible.has(id));
    }
    const sorted = reviewing && reviewOrder === 'due-date'
      ? [...pool].sort((a, b) => Date.parse(a.sm2.nextDueDate) - Date.parse(b.sm2.nextDueDate))
      : reviewing && verseOrder === 'smart'
      ? [...pool].sort((a, b) => (a.sm2?.repetition || 0) - (b.sm2?.repetition || 0) ||
        (a.sm2?.interval || 0) - (b.sm2?.interval || 0))
      : sortVersesList(pool, verseOrder, randomKeys(pool));
    return (reviewing && searchParams.get('limit') !== 'all' ? sorted.slice(0, 5) : sorted).map(v => v.id);
  });
  const verses = useMemo(() => {
    const byId = new Map(state.verses.map(v => [v.id, v]));
    return queueIds.flatMap(id => byId.get(id) ?? []);
  }, [queueIds, state.verses]);

  const safeIndex = Math.min(activeIndex, Math.max(0, verses.length - 1));
  const currentVerse = verses[safeIndex];
  const snapshot = useMemo<PausedReview>(() => ({
    origin, ids: queueIds, index: safeIndex, topic: activeTopicFilter, order: verseOrder, mode: activeMode,
    revealed: isRevealed, assisted: [...assistedIds], hints: firstLetterSeenByVerse,
    accuracy: modeAccuracy, committed: modeCommitted,
  }), [origin, queueIds, safeIndex, activeTopicFilter, verseOrder, activeMode, isRevealed, assistedIds,
    firstLetterSeenByVerse, modeAccuracy, modeCommitted]);

  useEffect(() => {
    if (reviewing && queueIds.length) savePausedReview(isFinished ? null : snapshot);
    if (!reviewing && restored && queueIds.length) savePausedReview(isFinished ? null : snapshot, true);
  }, [reviewing, restored, queueIds, isFinished, snapshot]);

  useLayoutEffect(() => {
    document.getElementById('main-scroll-container')?.scrollTo(0, 0);
  }, [safeIndex, isRevealed, activeMode, attemptVersion, isFinished]);

  const goToChoices = () => {
    stopSpeech();
    if (navState?.fromChoices && window.history.state?.idx > 0) {
      navigate(-1);
      return;
    }
    const options = new URLSearchParams({ mode: 'free' });
    if (activeTopicFilter) options.set('topic', activeTopicFilter);
    if (practiceDueOnly) options.set('due', 'true');
    navigate(options.size > 1 ? '/practice?' + options : '/practice', { replace: true });
  };
  const handleExitImmersed = () => {
    stopSpeech();
    if (lastMode || reviewing) setActiveMode(lastMode ?? 'read');
    else goToChoices();
  };

  const resetAttempt = useCallback(() => {
    setIsRevealed(false);
    setModeAccuracy(null);
    setModeCommitted(null);
    setHintRevealedRatio(null);
    setEraserHiddenRatio(null);
    setScrambleAccuracy(null);
    setAttemptVersion(v => v + 1);
  }, []);

  const handleSelectOrder = (nextOrder: SortOrder) => {
    stopSpeech();
    if (!hub) {
      setListenSet(version => version + 1);
      const ordered = sortVersesList(verses, nextOrder, randomKeys(verses));
      setQueueIds(ordered.map(verse => verse.id));
    }
    setVerseOrder(nextOrder);
    dispatch({ type: 'SET_SORT_ORDER', payload: nextOrder });
    setActiveIndex(0);
    setIsFinished(false);
    resetAttempt();
  };
  const handleChangeMode = (nextMode: PracticeModeKey) => {
    stopSpeech();
    if (nextMode === 'immersed') setLastMode(activeMode);
    setActiveMode(nextMode);
    resetAttempt();
  };

  const advanceVerse = useCallback(() => {
    stopSpeech();
    resetAttempt();
    if (safeIndex < verses.length - 1) {
      setActiveIndex(safeIndex + 1);
    } else {
      setIsFinished(true);
    }
  }, [stopSpeech, resetAttempt, safeIndex, verses.length]);

  const handlePrev = useCallback(() => {
    if (safeIndex <= 0) return;
    stopSpeech();
    resetAttempt();
    setActiveIndex(safeIndex - 1);
  }, [safeIndex, stopSpeech, resetAttempt]);

  const handleNext = useCallback(() => {
    if (safeIndex >= verses.length - 1) return;
    stopSpeech();
    resetAttempt();
    setActiveIndex(safeIndex + 1);
  }, [safeIndex, verses.length, stopSpeech, resetAttempt]);

  const cleanText = useMemo(
    () => (currentVerse ? practicePassage(currentVerse.text).text : ''),
    [currentVerse]
  );

  const isEnglishText = useMemo(() => {
    const ver = currentVerse?.translation || state.settings.bibleVersion;
    return ver !== 'TBSI' && ver !== 'TELIRV';
  }, [currentVerse?.translation, state.settings.bibleVersion]);

  // Speak active verse in ImmersedReader mode.
  const handleToggleTTS = useCallback(() => {
    if (!currentVerse) return;
    if (isAutoPlaying) {
      stopSpeech();
      return;
    }
    if (!('speechSynthesis' in window) || !('SpeechSynthesisUtterance' in window)) {
      showToast('Text-to-speech is unavailable in this browser.', 'error');
      return;
    }
    window.speechSynthesis.cancel();
    const utterance = new SpeechSynthesisUtterance(cleanText);
    utterance.lang = currentVerse.translation === 'TBSI' ? 'ta-IN' : isEnglishText ? 'en-US' : 'te-IN';
    utterance.onend = () => setIsAutoPlaying(false);
    utterance.onerror = event => {
      setIsAutoPlaying(false);
      if (!['canceled', 'interrupted'].includes(event.error)) showToast('Could not read this passage aloud. Check your device voices.', 'error');
    };
    try {
      setIsAutoPlaying(true);
      window.speechSynthesis.speak(utterance);
    } catch {
      setIsAutoPlaying(false);
      showToast('Could not read this passage aloud. Check your device voices.', 'error');
    }
  }, [currentVerse, isAutoPlaying, stopSpeech, cleanText, isEnglishText, showToast]);

  const currentCollectionTitle = selectedCollection?.name || (activeTopicFilter ? 'Collection' : 'All passages');

  const isCurrentAssisted = useMemo(() => {
    if (!currentVerse) return false;
    if (IS_LEARNING_MODE[activeMode]) return true;
    if (assistedIds.has(currentVerse.id)) return true;
    const fl = firstLetterSeenByVerse[currentVerse.id];
    return Boolean(fl && fl.seen.length > 0);
  }, [currentVerse, activeMode, assistedIds, firstLetterSeenByVerse]);

  const gradeCeiling = useMemo(() => {
    if (isCurrentAssisted) return 1;
    if (activeMode === 'typing' || activeMode === 'speech') {
      if (modeAccuracy === null) return 5;
      const base = suggestedScore(modeAccuracy);
      return modeAccuracy < 100 && base === 5 ? 4 : base;
    }
    if (activeMode === 'eraser' && eraserHiddenRatio !== null) {
      if (eraserHiddenRatio >= 0.75) return 5;
      if (eraserHiddenRatio >= 0.5) return 4;
      if (eraserHiddenRatio >= 0.25) return 3;
      return 1;
    }
    if (activeMode === 'scramble' && scrambleAccuracy !== null) {
      if (scrambleAccuracy >= 0.9) return 5;
      if (scrambleAccuracy >= 0.75) return 4;
      if (scrambleAccuracy >= 0.5) return 3;
      return 1;
    }
    if (hintRevealedRatio !== null) {
      if (hintRevealedRatio <= 0.05) return 5;
      if (hintRevealedRatio <= 0.25) return 4;
      if (hintRevealedRatio <= 0.75) return 3;
      return 1;
    }
    return 5;
  }, [
    isCurrentAssisted,
    activeMode,
    modeAccuracy,
    eraserHiddenRatio,
    scrambleAccuracy,
    hintRevealedRatio,
  ]);

  const handleGrade = useCallback(
    (score: number) => {
      if (!currentVerse) return;
      const { newSM2, newStatus } = evaluateSM2(
        currentVerse.sm2,
        score,
        'verse',
        state.settings.intervalScale ?? 1
      );
      dispatch({
        type: 'UPDATE_VERSE',
        payload: { ...currentVerse, sm2: newSM2, status: newStatus },
      });
      dispatch({
        type: 'RECORD_REVIEW',
        payload: buildReviewEvent({
          itemKind: 'verse',
          itemId: currentVerse.id,
          gradeSubmitted: score,
          before: currentVerse.sm2,
          after: newSM2,
          mode: MODE_TO_LOG[activeMode] || 'reveal',
          cueLevel: cueLevelToNumber(cueForRepetition(currentVerse.sm2?.repetition || 0)),
          ...(modeAccuracy !== null ? { accuracy: modeAccuracy } : {}),
          ...(modeCommitted !== null ? { committed: modeCommitted } : {}),
        }),
      });
      dispatch({ type: 'RECORD_ACTIVITY' });
      const msg = `Saved ${visibleRef(currentVerse)} · next review in ${formatInterval(
        newSM2.interval
      )}.`;
      setLastReviewMessage(msg);
      showToast(msg, 'success');
      advanceVerse();
    },
    [
      currentVerse,
      state.settings.intervalScale,
      dispatch,
      activeMode,
      modeAccuracy,
      modeCommitted,
      showToast,
      advanceVerse,
    ]
  );

  const handleSaveAssisted = useCallback(() => {
    if (!currentVerse) return;
    dispatch({
      type: 'RECORD_REVIEW',
      payload: buildReviewEvent({
        itemKind: 'verse',
        itemId: currentVerse.id,
        gradeSubmitted: 1,
        before: currentVerse.sm2,
        after: currentVerse.sm2,
        mode: 'assisted',
        cueLevel: 4,
      }),
    });
    dispatch({ type: 'RECORD_ACTIVITY' });
    const msg = `Saved ${visibleRef(currentVerse)} (with help) · schedule unchanged.`;
    setLastReviewMessage(msg);
    showToast('Assisted practice saved', 'info');
    advanceVerse();
  }, [currentVerse, dispatch, showToast, advanceVerse]);

  const handleSaveReferencePractice = useCallback(
    (score: number) => {
      if (!currentVerse) return;
      dispatch({
        type: 'RECORD_REVIEW',
        payload: buildReviewEvent({
          itemKind: 'verse',
          itemId: currentVerse.id,
          gradeSubmitted: score,
          before: currentVerse.sm2,
          after: currentVerse.sm2,
          mode: 'reference',
          cueLevel: 0,
        }),
      });
      dispatch({ type: 'RECORD_ACTIVITY' });
      const msg = `Reference practice saved for ${visibleRef(currentVerse)}.`;
      setLastReviewMessage(msg);
      showToast('Reference practice saved', 'success');
      advanceVerse();
    },
    [currentVerse, dispatch, showToast, advanceVerse]
  );

  const goToHub = () => navigate('/practice', { replace: true });
  const subject = navState?.subject || modeParam;
  if (subject === 'theme') return <ThemeDrill onExit={goToHub} />;
  if (subject === 'anchor') return <AnchorDrill onExit={goToHub} sweepBookIds={navState?.sweepBookIds} />;
  if (modeParam === 'mixed' || navState?.focusBookId) {
    return <Session onExit={() => navigate('/', { replace: true })} onFreePractice={goToHub} bookId={navState?.focusBookId} />;
  }

  if (hub) {
    const options = [
      { id: null, name: 'All passages', count: state.verses.length },
      ...collections.map(t => ({ id: t.id, name: t.name, count: t.verses.length })),
    ];
    const dueOnly = practiceDueOnly && dueCount > 0;
    return <>
      <PracticeHub
        collection={currentCollectionTitle}
        topic={activeTopicFilter}
        total={collectionPool.length}
        due={dueCount}
        dueOnly={dueOnly}
        order={verseOrder}
        paused={paused}
        pausedCollection={options.find(t => t.id === paused?.topic)?.name || 'Saved passages'}
        onFilter={() => setIsTopicModalOpen(true)}
        onDueOnly={setPracticeDueOnly}
        onOrder={handleSelectOrder}
        onStart={mode => {
          const params = new URLSearchParams({ mode: 'exercise', exercise: mode });
          if (activeTopicFilter) params.set('topic', activeTopicFilter);
          if (dueOnly) params.set('due', 'true');
          const selectedVerses = dueOnly ? collectionPool.filter(v => isDue(v.sm2)) : collectionPool;
          const ids = sortVersesList(selectedVerses, verseOrder, randomKeys(selectedVerses)).map(v => v.id);
          const fromChoices = activeTopicFilter === searchParams.get('topic') && dueOnly === (searchParams.get('due') === 'true');
          navigate('/practice?' + params, { state: { queueIds: ids, fromChoices } });
        }}
      />
      <Modal isOpen={isTopicModalOpen} onClose={() => setIsTopicModalOpen(false)} title="Choose collection" variant="sheet">
        <div className="p-4 flex flex-col gap-1">
          {options.filter(t => t.count || t.id === null).map(t => (
            <button key={t.id ?? 'all'} type="button"
              onClick={() => {
                setActiveTopicFilter(t.id);
                setPracticeDueOnly(false);
                setIsTopicModalOpen(false);
              }}
              aria-pressed={t.id === (selectedCollection?.id ?? activeTopicFilter)}
              className="px-4 py-3 min-h-12 flex items-center justify-between gap-3 rounded-2xl text-left text-primary hover:bg-card-hover aria-pressed:bg-[var(--primary-container)] aria-pressed:text-[var(--on-primary-container)]">
              <span>{t.name}</span><span>{t.count}</span>
            </button>
          ))}
        </div>
      </Modal>
    </>;
  }

  if (!currentVerse) {
    if ((modeParam === 'review' || practiceDueOnly) && !restored && collectionPool.length && !dueCount) {
      return <section className="max-w-xl mx-auto px-5 py-12 flex flex-col items-center text-center gap-4">
        <BookOpen size={36} className="text-accent" aria-hidden />
        <h1 className="text-2xl font-serif">You’re caught up</h1>
        <p className="text-secondary">{activeTopicFilter ? 'No passages in this collection are due right now.' : 'No passages are due right now.'}</p>
        <Button onClick={() => navigate('/', { replace: true })}>Back to Today</Button>
        <Button variant="secondary" onClick={goToChoices}>Practice choices</Button>
      </section>;
    }
    return <div className="max-w-xl mx-auto px-5 py-12 flex flex-col items-center text-center gap-4">
      <BookOpen size={36} className="text-accent" />
      <h1 className="text-2xl font-serif">{state.verses.length ? 'This practice set is unavailable' : 'Your practice starts here'}</h1>
      <p className="text-secondary">{state.verses.length ? 'The set expired or a passage was removed. Choose a new set to continue.' : 'Save a passage or explore book and chapter themes.'}</p>
      <Button onClick={goToHub}>Practice choices</Button>
      <Button variant="secondary" onClick={() => navigate('/guides')}>Browse Bible</Button>
    </div>;
  }

  if (isFinished) {
    return <section className="max-w-xl mx-auto px-5 py-10 text-center flex flex-col gap-4">
      <h1 className="font-serif text-3xl">Practice complete</h1>
      <p className="text-secondary">You finished this practice set.</p>
      {lastReviewMessage && <p role="status" className="text-sm text-accent">{lastReviewMessage}</p>}
      <Button onClick={() => navigate('/', { replace: true })}>Back to Today</Button>
      <Button variant="secondary" onClick={() => {
        setIsFinished(false);
        setActiveIndex(0);
        resetAttempt();
      }}>Practice again</Button>
      <Button variant="secondary" onClick={() => navigate('/guides')}>Browse Bible</Button>
      <button type="button" className="text-accent" onClick={goToHub}>Practice choices</button>
      <div className="flex flex-wrap gap-4 justify-center">
        <button type="button" className="text-accent" onClick={() => navigate('/practice?mode=anchor')}>Chapter themes</button>
        <button type="button" className="text-accent" onClick={() => navigate('/practice?mode=theme')}>Book themes</button>
      </div>
    </section>;
  }

  if (activeMode === 'immersed') {
    return (
      <ImmersedReader
        verse={{ ...currentVerse, ref: visibleRef(currentVerse) }}
        index={safeIndex}
        total={verses.length}
        onPrev={handlePrev}
        onNext={handleNext}
        onExit={handleExitImmersed}
        isAutoPlaying={isAutoPlaying}
        onToggleAutoPlay={handleToggleTTS}
        onExposure={() => {
          setAssistedIds(prev => {
            if (prev.has(currentVerse.id)) return prev;
            const next = new Set(prev);
            next.add(currentVerse.id);
            return next;
          });
        }}
        verseOrder={verseOrder}
        onChangeVerseOrder={handleSelectOrder}
        bibleVersion={currentVerse.translation || state.settings.bibleVersion}
      />
    );
  }

  const prompt = activeMode === 'read' && !isRevealed;
  const reference = parseReference(currentVerse.ref);
  const book = BIBLE_BOOKS_ORDER[reference.bookIndex]?.replace(/\s/g, '');
  const parsed = parseVerseRef(currentVerse.ref);
  const chapterLink = parsed ? readerPath(parsed.bookId, parsed.chapter, parsed.verses[0])
    : book && reference.chapter !== 999 ? readerPath(book, reference.chapter, reference.verse) : null;
  const edition = currentVerse.translation || state.settings.bibleVersion || '';
  const heading = editionLabel(edition);
  const requestExit = () => {
    if (reviewing) setShowPause(true);
    else if (targetId) navigate('/saved', { replace: true });
    else goToChoices();
  };
  return (
    <section className="max-w-[680px] mx-auto min-h-full w-full px-5 py-4 flex flex-col gap-3.5">
      <Modal isOpen={showPause} onClose={() => setShowPause(false)} title="Pause your review?" size="sm">
        <div className="p-5 flex flex-col gap-3">
          <p className="text-secondary">Return to passage {safeIndex + 1} of {verses.length} when you’re ready. Completed reviews stay saved. This passage hasn’t been graded.</p>
          <Button onClick={() => {
            if (savePausedReview(snapshot)) navigate('/', { replace: true });
            else showToast('Could not save your place. Check browser storage and try again.', 'error');
          }}>Pause and go to Today</Button>
          <Button variant="secondary" onClick={() => setShowPause(false)}>Keep reviewing</Button>
        </div>
      </Modal>
      <header>
        <div className="practice-top">
          <button type="button" className="-ml-2 rounded-full p-3 hover:bg-card-hover" onClick={requestExit}
            aria-label={reviewing ? 'Pause review' : targetId ? 'Back to Saved' : 'Practice choices'}><ArrowLeft size={22} /></button>
          <h1 className="flex-1 text-lg font-semibold text-primary">{reviewing ? 'Review' : 'Practice'}</h1>
          <span aria-live="polite" className="counter text-sm text-secondary font-medium tabular-nums">{safeIndex + 1} of {verses.length}</span>
        </div>
        <progress max={verses.length} value={safeIndex + 1} aria-label="Passage progress" className="block w-full h-1 mb-3 rounded-full overflow-hidden accent-[var(--accent)]" />
        {activeTopicFilter && activeMode !== 'reference' && <p className="text-sm text-secondary">{currentCollectionTitle}</p>}
        {!isRevealed && <div className="practice-actions flex items-center gap-1 flex-wrap">
          <PracticeModePicker mode={activeMode} onSelect={handleChangeMode} disabled={isRevealed} />
          {verses.length > 1 && <PracticeOrderMenu order={verseOrder} onSelect={handleSelectOrder} disabled={isRevealed} />}
          {verses.length > 1 && !isRevealed && activeMode !== 'listen' && (
            <div className="flex items-center shrink-0 ml-auto">
              <button type="button" disabled={safeIndex === 0} onClick={handlePrev} aria-label="Previous passage" className="rounded-full p-3 text-secondary hover:bg-card-hover disabled:opacity-35"><ChevronLeft size={22} /></button>
              <button type="button" disabled={safeIndex === verses.length - 1} onClick={handleNext} aria-label="Next passage" className="rounded-full p-3 text-secondary hover:bg-card-hover disabled:opacity-35"><ChevronRight size={22} /></button>
            </div>
          )}
        </div>}
      </header>
      {lastReviewMessage && <p className="text-sm font-medium text-accent">{lastReviewMessage}</p>}
      {!prompt && <div className="flex flex-wrap gap-2.5 items-baseline">
        {activeMode !== 'reference' && <h2 className="text-2xl font-serif text-primary">{visibleRef(currentVerse)}</h2>}
        <span className="text-sm font-medium text-secondary">{heading}</span>
      </div>}
      {!cleanText ? <div className="flex flex-col gap-4 text-center my-auto">
        <p>This passage isn’t available in {heading}.</p>
        <Button onClick={() => navigate('/guides')}>Browse Bible</Button>
      </div> : prompt ? (
        <>
          <div className="my-auto py-6 flex flex-col items-center text-center gap-3.5">
            <p className="text-sm text-accent font-medium">{heading} · From memory</p>
            <h2 className="font-serif text-4xl text-primary text-balance">{visibleRef(currentVerse)}</h2>
            <p className="text-secondary">Say the passage aloud or to yourself.</p>
            <button type="button" className="text-accent font-semibold text-sm px-4" onClick={() => {
              setAssistedIds(prev => new Set(prev).add(currentVerse.id));
              setIsRevealed(true);
            }}>I need to read it first</button>
            <div className="flex flex-wrap gap-2 justify-center">
              <button type="button" className="text-accent text-sm font-medium px-3" onClick={() => handleChangeMode('typing')}>Type instead</button>
              <button type="button" className="text-accent text-sm font-medium px-3" onClick={() => handleChangeMode('speech')}>Speak instead</button>
            </div>
          </div>
          <button type="button" className="w-full min-h-[52px] px-5 py-3 rounded-full bg-accent text-on-accent font-semibold hover:bg-accent-hover" onClick={() => setIsRevealed(true)}>Show passage</button>
        </>
      ) : (
      <div className="pt-1">
        {isRevealed && activeMode !== 'listen' ? (
          <ReviewAnswer
            text={cleanText}
            submitted={modeCommitted}
            accuracy={modeAccuracy}
            showWordDiff={activeMode === 'typing' || activeMode === 'speech'}
          />
        ) : (
          // Reset each attempt except continuous listening, which keeps its playback settings.
          <React.Fragment key={activeMode === 'listen' ? `listen-${listenSet}` : `${currentVerse.id}-${activeMode}-${attemptVersion}`}>
            {activeMode === 'build' && (
              <BuildPassageMode
                text={cleanText}
                onComplete={() => setIsRevealed(true)}
              />
            )}

            {activeMode === 'reference' && (
              <ReferenceRecallMode
                verse={currentVerse}
                text={cleanText}
                onSave={handleSaveReferencePractice}
              />
            )}

            {activeMode === 'first-letter' && (
              <FirstLetterMode
                interactive
                text={cleanText}
                previouslySeen={firstLetterSeenByVerse[currentVerse.id]?.seen || []}
                onSeenChanged={(seen, total) =>
                  setFirstLetterSeenByVerse(prev => ({
                    ...prev,
                    [currentVerse.id]: { seen, total },
                  }))
                }
                onComplete={ratio => {
                  setHintRevealedRatio(ratio);
                  setIsRevealed(true);
                }}
              />
            )}

            {activeMode === 'eraser' && (
              <EraserMode
                text={cleanText}
                onComplete={ratio => {
                  setEraserHiddenRatio(ratio);
                  setIsRevealed(true);
                }}
              />
            )}

            {activeMode === 'scramble' && (
              <ScrambleMode
                text={cleanText}
                onComplete={acc => {
                  setScrambleAccuracy(acc);
                  setIsRevealed(true);
                }}
              />
            )}

            {activeMode === 'typing' && (
              <TypingMode
                text={cleanText}
                onAttempt={({ accuracy, committed }) => {
                  setModeAccuracy(accuracy);
                  setModeCommitted(committed);
                  setIsRevealed(true);
                }}
              />
            )}

            {activeMode === 'speech' && (
              <SpeechMode
                text={cleanText}
                isEnglish={isEnglishText}
                onTypeInstead={() => handleChangeMode('typing')}
                language={edition === 'TBSI' ? 'ta-IN' : isEnglishText ? 'en-US' : 'te-IN'}
                onAttempt={({ accuracy, committed }) => {
                  setModeAccuracy(accuracy);
                  setModeCommitted(committed);
                  setIsRevealed(true);
                }}
              />
            )}

            {activeMode === 'listen' && (
              <ListenMode
                text={cleanText}
                isEnglish={isEnglishText}
                onPrev={handlePrev}
                onNext={handleNext}
                passageId={currentVerse.id}
                language={edition === 'TBSI' ? 'ta-IN' : isEnglishText ? 'en-US' : 'te-IN'}
                onReadInstead={() => handleChangeMode('immersed')}
                canGoPrev={safeIndex > 0}
                canGoNext={safeIndex < verses.length - 1}
                onComplete={handleSaveAssisted}
              />
            )}

          </React.Fragment>
        )}
      </div>)}

      {/* Grading or Assisted Practice Completion */}
      {isRevealed && activeMode !== 'listen' && (
        <div className="pt-2 border-t border-card-border flex flex-col gap-3">
          {chapterLink && <button type="button" className="inline-flex self-start items-center gap-2 text-accent text-sm font-semibold" onClick={() => {
            if (!savePausedReview(snapshot, !reviewing)) {
              showToast('Could not save your place. Check browser storage and try again.', 'error');
              return;
            }
            navigate(chapterLink, { state: { fromReview: true, popOnReturn: true, readerVersion: edition, returnTo: reviewing ? '/practice?mode=resume' : '/practice?mode=return' } });
          }}><BookOpen size={18} aria-hidden />Read in chapter</button>}
          {isCurrentAssisted ? (
            <div className="flex flex-col gap-3">
              <h3 className="text-base font-bold text-primary">
                Practiced with help
              </h3>
              <p className="text-xs sm:text-sm text-secondary">
                A later review will check what you remember without help. This practice will not increase your recall grade.
              </p>
              <button
                type="button"
                onClick={handleSaveAssisted}
                className="w-full min-h-[48px] rounded-2xl bg-accent text-on-accent font-bold text-sm hover:opacity-95"
              >
                Save practice and continue
              </button>
              <button
                type="button"
                onClick={() => {
                  setAssistedIds(prev => {
                    const next = new Set(prev);
                    next.delete(currentVerse.id);
                    return next;
                  });
                  setFirstLetterSeenByVerse(prev => {
                    const copy = { ...prev };
                    delete copy[currentVerse.id];
                    return copy;
                  });
                  handleChangeMode('read');
                }}
                className="self-start text-xs font-semibold text-accent hover:underline"
              >
                Try without hints
              </button>
            </div>
          ) : (
            <ReviewGrades ceiling={gradeCeiling} onGrade={handleGrade} />
          )}
        </div>
      )}
    </section>
  );
}
