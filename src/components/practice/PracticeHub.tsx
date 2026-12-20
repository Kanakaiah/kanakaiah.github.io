import { useNavigate } from 'react-router-dom';
import { useReadingNavigation } from '../guides/useReadingNavigation';
import { ArrowRight, BookOpen, Brain, ChartColumn, Filter, Fullscreen, GalleryHorizontal,
  Headphones, Keyboard, Layers, MapPin, Mic, Search, Shuffle, Space, WholeWord, type LucideIcon } from 'lucide-react';
import { PracticeOrderMenu } from './PracticeFeedback';
import { PRACTICE_MODE_LABELS, type PracticeModeKey } from './modes';
import type { PausedReview } from './pausedReview';
import type { SortOrder } from '../../types/models';

const MODES: [PracticeModeKey, LucideIcon, string][] = [
  ['read', Brain, 'Say the passage, then check'],
  ['immersed', Fullscreen, 'Read one passage at a time'],
  ['listen', Headphones, 'Repeat or keep listening'],
  ['typing', Keyboard, 'Check the words you remember'],
  ['speech', Mic, 'Speak and compare'],
  ['first-letter', WholeWord, 'Use the first letter of each word'],
  ['eraser', Space, 'Fill in the missing words'],
  ['scramble', Shuffle, 'Put the words back in order'],
  ['build', Layers, 'Join one thought at a time'],
  ['reference', MapPin, 'Name the book, chapter and verse'],
];

function Choice({ icon: Icon, title, detail, action }: {
  icon: LucideIcon; title: string; detail: string; action: () => void;
}) {
  return (
    <button type="button" onClick={action} className="practice-choice flex w-full items-center gap-3.5 py-3.5 text-left border-b border-card-border hover:bg-card-hover transition-colors">
      <span className="rounded-full p-3 bg-[var(--primary-container)] text-[var(--on-primary-container)]"><Icon size={22} aria-hidden /></span>
      <span className="flex-1 min-w-0">
        <span className="block font-semibold text-primary">{title}</span>
        <span className="block mt-0.5 text-sm text-secondary">{detail}</span>
      </span>
      <ArrowRight size={20} className="shrink-0 text-secondary" aria-hidden />
    </button>
  );
}

type HubProps = {
  collection: string;
  topic: string | null;
  total: number;
  due: number;
  dueOnly: boolean;
  order: SortOrder;
  paused: PausedReview | null;
  pausedCollection: string;
  onFilter: () => void;
  onDueOnly: (value: boolean) => void;
  onOrder: (order: SortOrder) => void;
  onStart: (mode: PracticeModeKey) => void;
};

export function PracticeHub({ collection, topic, total, due, dueOnly, order, paused,
  pausedCollection, onFilter, onDueOnly, onOrder, onStart }: HubProps) {
  const navigate = useNavigate();
  const { origin } = useReadingNavigation();
  const ready = due > 0;
  const selected = dueOnly ? due : total;
  const title = paused ? 'Your paused review' : !total ? 'Your practice starts here'
    : ready ? 'Review what’s ready' : 'Practice at your pace';
  const detail = paused ? `Passage ${paused.index + 1} of ${paused.ids.length} · ${pausedCollection}`
    : !total ? 'Save a passage to practice it here, or try a book or chapter theme below.'
    : ready ? `${due} ready · ${collection}` : 'No passages are due. You can still practice whenever you like.';
  const start = () => {
    if (paused) navigate('/practice?mode=resume');
    else if (!total) navigate('/guides');
    else if (!ready) onStart('read');
    else navigate('/practice?mode=review' + (topic ? '&topic=' + encodeURIComponent(topic) : ''));
  };
  return (
    <section className="max-w-[720px] mx-auto w-full px-5 pt-4 pb-6 flex flex-col gap-4">
      <header className="practice-heading">
        <h1 className="flex-1 destination-title text-primary">Practice</h1>
        <button type="button" aria-label="Search Scripture" onClick={() => navigate('/lookup', { state: origin })} className="p-3 rounded-full hover:bg-card-hover"><Search /></button>
        <button type="button" aria-label="Your progress" onClick={() => navigate('/retention', { state: origin })} className="p-3 rounded-full hover:bg-card-hover"><ChartColumn /></button>
      </header>
      <div className="practice-panel rounded-[28px] p-5 flex flex-col gap-2.5 bg-[var(--primary-container)] text-[var(--on-primary-container)]">
        <h2 className="text-[1.375rem] leading-snug font-semibold">{title}</h2>
        <p>{detail}</p>
        <button type="button" className="mt-1 min-h-12 rounded-full bg-accent text-on-accent font-semibold text-sm px-4 py-3 hover:bg-accent-hover" onClick={start}>
          {paused ? 'Resume review' : !total ? 'Browse Bible' : due > 5 ? 'Review 5' : ready ? 'Start review' : 'Practice from memory'}
        </button>
      </div>
      {(total > 0 || topic) && (
        <section>
          <h2 className="text-[1.375rem] font-semibold text-primary">Practice your way</h2>
          <button type="button" aria-label={`Choose collection, ${collection}, ${selected} selected`} onClick={onFilter} className="flex items-center min-h-12 text-sm font-medium text-accent text-left gap-2">
            <Filter size={17} className="shrink-0" aria-hidden />{collection} · {selected} selected
          </button>
          {total > 0 && <>
            <div className="flex flex-wrap items-center gap-1 pb-1">
              {([[true, `Due · ${due}`], [false, `All · ${total}`]] as const).map(([value, label]) => (
                <button key={String(value)} type="button" disabled={value && !ready}
                  onClick={() => onDueOnly(value)} aria-pressed={dueOnly === value}
                  className="rounded-full px-3 min-h-12 font-semibold text-sm text-accent disabled:opacity-45 aria-pressed:bg-[var(--primary-container)] aria-pressed:text-[var(--on-primary-container)]">
                  {label}
                </button>
              ))}
              <PracticeOrderMenu order={order} onSelect={onOrder} disabled={selected <= 1} />
            </div>
            {MODES.map(([mode, icon, description]) =>
              <Choice key={mode} title={PRACTICE_MODE_LABELS[mode]} icon={icon} detail={description} action={() => onStart(mode)} />)}
          </>}
        </section>
      )}
      <section>
        <h2 className="text-[1.375rem] font-semibold text-primary">Explore themes</h2>
        <Choice title="Chapter themes" icon={GalleryHorizontal} detail="Connect a chapter to its word or picture" action={() => navigate('/practice?mode=anchor')} />
        <Choice title="Book themes" icon={BookOpen} detail="Remember the main idea of a book" action={() => navigate('/practice?mode=theme')} />
        <Choice title="Mixed practice" icon={Shuffle} detail="Review passages, chapters and books together" action={() => navigate('/practice?mode=mixed')} />
      </section>
    </section>
  );
}
