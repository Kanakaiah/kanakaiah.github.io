import React, { useMemo, useState } from 'react';
import { ArrowDownUp, ChevronDown, X } from 'lucide-react';
import type { SortOrder } from '../../types/models';
import { Modal } from '../ui/Modal';
import { scoreAttempt } from '../../utils/cue';

import { PRACTICE_MODE_LABELS, type PracticeModeKey } from './modes';

const MODE_CATEGORIES: { label: string; modes: PracticeModeKey[] }[] = [
  { label: 'Recall', modes: ['read', 'typing', 'speech', 'reference'] },
  { label: 'Learn', modes: ['build', 'first-letter', 'eraser', 'scramble'] },
  { label: 'Read and listen', modes: ['listen', 'immersed'] },
];

export const PracticeHeader: React.FC<{
  title: string;
  subtitle: string;
  index: number;
  total: number;
  onExit: () => void;
  exitLabel?: string;
  disabled?: boolean;
}> = ({
  title,
  subtitle,
  index,
  total,
  onExit,
  exitLabel = 'Exit',
  disabled = false,
}) => (
  <div className="flex flex-col gap-1.5">
    <div className="practice-top">
      <button
        type="button"
        onClick={onExit}
        disabled={disabled}
        aria-label={exitLabel}
        className="w-10 h-10 -ml-2 rounded-full flex items-center justify-center text-secondary hover:text-primary hover:bg-card-elevated transition-colors disabled:opacity-40"
      >
        <X className="w-5 h-5" />
      </button>
      <h1 className="flex-1 text-lg sm:text-xl font-semibold text-primary">
        {title}
      </h1>
      {total > 0 && (
        <span className="counter text-sm font-semibold text-secondary tabular-nums shrink-0">
          {Math.min(index + 1, total)} of {total}
        </span>
      )}
    </div>
    {subtitle && <p className="text-sm text-secondary">{subtitle}</p>}
  </div>
);

const ORDER_LABELS: Record<SortOrder, string> = {
  smart: 'Review priority',
  'bible-asc': 'Bible order',
  random: 'Random order',
  'date-desc': 'Newest first',
  'date-asc': 'Oldest first',
  'bible-desc': 'Bible (Z–A)',
};

export const PracticeOrderMenu: React.FC<{
  order: SortOrder;
  onSelect: (order: SortOrder) => void;
  disabled?: boolean;
}> = ({ order, onSelect, disabled = false }) => {
  const [open, setOpen] = useState(false);

  return <>
    <button type="button" disabled={disabled} onClick={() => setOpen(true)}
      aria-haspopup="dialog" aria-expanded={open} aria-label={ORDER_LABELS[order] || 'Verse order'}
      title={ORDER_LABELS[order] || 'Verse order'}
      className="inline-flex items-center gap-1.5 px-3 min-h-12 rounded-full text-sm font-medium text-accent hover:bg-card-hover disabled:opacity-45">
      <ArrowDownUp size={18} aria-hidden /><span className="order-label">{ORDER_LABELS[order] || 'Verse order'}</span>
    </button>
    <PracticeOrderSheet open={open && !disabled} order={order} onSelect={onSelect} onDismiss={() => setOpen(false)} />
  </>;
};

export function PracticeOrderSheet({ open, order, onSelect, onDismiss }: {
  open: boolean;
  order?: SortOrder;
  onSelect: (order: SortOrder) => void;
  onDismiss: () => void;
}) {
  const options: [SortOrder, string][] = [
    ['smart', 'Review priority · due and weakest first'],
    ['bible-asc', 'Bible order · Genesis to Revelation'],
    ['random', order === 'random' ? 'Shuffle again' : 'Random order'],
  ];

  return (
    <Modal isOpen={open} onClose={onDismiss} variant="sheet" title="Verse order">
      <div className="p-4 flex flex-col gap-1">
        {options.map(([key, label]) => (
          <button key={key} type="button" aria-pressed={order === key}
            className="text-left rounded-2xl min-h-12 px-4 py-3 text-primary hover:bg-card-hover aria-pressed:bg-[var(--primary-container)] aria-pressed:text-[var(--on-primary-container)]"
            onClick={() => { onDismiss(); onSelect(key); }}>{label}</button>
        ))}
      </div>
    </Modal>
  );
}

export const PracticeModePicker: React.FC<{
  mode: PracticeModeKey;
  onSelect: (mode: PracticeModeKey) => void;
  disabled?: boolean;
}> = ({ mode, onSelect, disabled = false }) => {
  const [open, setOpen] = useState(false);

  return <>
    <button type="button" disabled={disabled} onClick={() => setOpen(true)}
      aria-haspopup="dialog" aria-expanded={open}
      className="inline-flex items-center gap-1.5 rounded-full min-h-12 px-3.5 bg-[var(--primary-container)] text-[var(--on-primary-container)] font-semibold text-sm disabled:opacity-45">
      {PRACTICE_MODE_LABELS[mode]}<ChevronDown size={18} aria-hidden />
    </button>
    <Modal isOpen={open && !disabled} onClose={() => setOpen(false)} variant="sheet" title="Practice mode">
      <div className="p-4">
        {MODE_CATEGORIES.map(group => (
          <section key={group.label} className="flex flex-col">
            <h3 className="px-4 py-2 font-semibold text-sm text-secondary">{group.label}</h3>
            {group.modes.map(option => (
              <button key={option} type="button" aria-pressed={mode === option}
                onClick={() => { setOpen(false); onSelect(option); }}
                className="text-left min-h-12 px-4 py-3 rounded-2xl text-primary hover:bg-card-hover aria-pressed:bg-[var(--primary-container)] aria-pressed:text-[var(--on-primary-container)]">
                {PRACTICE_MODE_LABELS[option]}
              </button>
            ))}
          </section>
        ))}
      </div>
    </Modal>
  </>;
};

export const ReviewAnswer: React.FC<{
  text: string;
  submitted?: string | null;
  accuracy?: number | null;
  showWordDiff?: boolean;
}> = ({ text, submitted, accuracy, showWordDiff = false }) => {
  const [correcting, setCorrecting] = useState(false);
  const [correction, setCorrection] = useState(submitted ?? '');
  const [result, setResult] = useState<number | null>(null);
  const score = useMemo(() => {
    if (!showWordDiff || !submitted?.trim()) return null;
    return scoreAttempt(text, submitted);
  }, [text, submitted, showWordDiff]);

  const missingWords = score
    ? score.words.filter(w => w.missing).map(w => w.word).join(' ')
    : '';
  const changedWords = score
    ? score.words.filter(w => !w.ok && !w.missing).map(w => w.word).join(' ')
    : '';

  return (
    <div className="flex flex-col gap-3.5">
      <div className="rounded-2xl bg-card-elevated border border-card-border p-5">
        {score ? (
          <p className="font-serif text-base sm:text-lg leading-relaxed text-primary">
            {score.words.map((w, idx) => (
              <React.Fragment key={idx}>
                {idx > 0 ? ' ' : ''}
                <span
                  className={
                    w.ok
                      ? 'text-primary'
                      : 'text-[var(--danger)] underline decoration-current underline-offset-4'
                  }
                >
                  {w.word}
                </span>
              </React.Fragment>
            ))}
          </p>
        ) : (
          <p className="font-serif text-base sm:text-lg leading-relaxed text-primary whitespace-pre-wrap">
            {text}
          </p>
        )}
      </div>

      {score && (
        <div className="flex flex-col gap-1 text-xs sm:text-sm text-secondary">
          <p>
            {score.matched} of {score.total} words matched. Underlined words need attention.
          </p>
          {missingWords && (
            <p className="text-primary">
              <span className="text-secondary font-medium">Missing: </span>
              {missingWords}
            </p>
          )}
          {changedWords && (
            <p className="text-primary">
              <span className="text-secondary font-medium">Different: </span>
              {changedWords}
            </p>
          )}
          {score.addedWords.length > 0 && (
            <p className="text-primary">
              <span className="text-secondary font-medium">Added: </span>
              {score.addedWords.join(' ')}
            </p>
          )}
        </div>
      )}

      {submitted?.trim() && (
        <div className="flex flex-col gap-1 rounded-xl bg-card border border-card-border p-3.5">
          <span className="text-xs font-bold uppercase tracking-wider text-muted">
            Your answer
          </span>
          <p className="text-sm text-secondary whitespace-pre-wrap">{submitted}</p>
        </div>
      )}

      {typeof accuracy === 'number' && (
        <p className="text-sm font-semibold text-primary tabular-nums">
          {accuracy}% word match · this attempt
        </p>
      )}
      {score && score.accuracy < 100 && (!correcting ?
        <button type="button" className="self-start text-sm font-semibold text-accent" onClick={() => setCorrecting(true)}>Practice a correction</button>
      : <div className="flex flex-col gap-2">
          <label className="text-sm font-medium">
            Practice a correction
            <textarea value={correction} onChange={e => { setCorrection(e.target.value.slice(0, 20000)); setResult(null); }}
              className="w-full p-3 my-2 block min-h-24 bg-card border border-card-border rounded-xl text-base text-primary" />
          </label>
          <button type="button" disabled={!correction.trim()} onClick={() => setResult(scoreAttempt(text, correction).accuracy)}
            className="rounded-full text-accent border border-card-border px-4 font-semibold text-sm disabled:opacity-40">Check correction</button>
          <p role="status" className="text-sm text-secondary">{result !== null && `${result}% word match · `}Your first attempt still determines the available grades.</p>
        </div>
      )}
    </div>
  );
};

const GRADE_OPTIONS: { score: number; label: string; hint: string }[] = [
  {
    score: 1,
    label: 'Again',
    hint: 'Could not recall',
  },
  {
    score: 3,
    label: 'Hard',
    hint: 'With effort',
  },
  {
    score: 4,
    label: 'Good',
    hint: 'Correct recall',
  },
  {
    score: 5,
    label: 'Easy',
    hint: 'Effortless recall',
  },
];

export const ReviewGrades: React.FC<{
  ceiling?: number;
  onGrade: (score: number) => void;
  disabled?: boolean;
}> = ({ ceiling = 5, onGrade, disabled = false }) => (
  <div className="flex flex-col gap-2.5">
    <h3 className="text-sm font-bold text-primary">How well did you remember?</h3>
    {ceiling < 5 && (
      <p className="text-xs text-secondary">
        Revisit the words that differed before your next review.
      </p>
    )}
    <div className="grid grid-cols-[repeat(auto-fit,minmax(min(8rem,100%),1fr))] gap-2.5">
      {GRADE_OPTIONS.map(opt => {
        const isDisabled = disabled || opt.score > ceiling;
        return (
          <button
            key={opt.score}
            type="button"
            disabled={isDisabled}
            onClick={() => onGrade(opt.score)}
            className="min-h-[54px] px-3.5 py-2.5 rounded-xl border text-left flex flex-col justify-center transition-all active:scale-[0.98] disabled:opacity-35 disabled:pointer-events-none bg-card text-primary border-card-border hover:bg-card-hover"
          >
            <span className="text-sm font-bold leading-tight">{opt.label}</span>
            <span className="text-sm text-secondary leading-tight mt-1">{opt.hint}</span>
          </button>
        );
      })}
    </div>
  </div>
);
