import { useState } from 'react';
import { ArrowLeft, ArrowRight, BookOpen, Check, ChevronDown, Plus, Trash2 } from 'lucide-react';
import type { Verse } from '../../types/models';
import { useApp } from '../../context/AppContext';
import { useNow } from '../../utils/useNow';
import { parseVerseRef } from '../../utils/verseText';
import { TRANSLATION_OPTIONS } from '../../data/bibleMap';
import { useReadingNavigation } from '../guides/useReadingNavigation';
import { scriptureStyle } from '../guides/scriptureStyle';
import { Modal } from '../ui/Modal';
import { ConfirmDialog } from '../ui/ConfirmDialog';
import { Button } from '../ui/Button';
import { CollectionCreator } from './CollectionControls';
import { editionLabel, nextReview, visibleRef } from './passages';

interface VerseDetailModalProps {
  verse: Verse;
  isOpen: boolean;
  onClose: () => void;
  onPractice: () => void;
  onDelete: () => void;
  onNext?: () => void;
  onPrev?: () => void;
}

export function VerseDetailModal({ verse, isOpen, onClose, onPractice, onDelete, onNext, onPrev }: VerseDetailModalProps) {
  const { openReading } = useReadingNavigation();
  const { state, dispatch } = useApp();
  const now = useNow();
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [creating, setCreating] = useState(false);
  const [showReview, setShowReview] = useState(false);
  const parsed = parseVerseRef(verse.ref);
  const edition = TRANSLATION_OPTIONS.find(option => option.value === verse.translation?.toUpperCase())?.value;
  const ref = visibleRef(verse);
  const toggle = (topicId: string) => dispatch({ type: 'TOGGLE_VERSE_TOPIC', payload: { verseId: verse.id, topicId } });

  return (
    <Modal isOpen={isOpen} onClose={onClose} title={ref} variant="sheet" zIndexClass="z-[75]">
      <div className="px-5 pb-6 space-y-4 [overflow-wrap:anywhere]">
        <div className="flex flex-wrap gap-2 items-center">
          <span className="text-sm text-accent font-semibold flex-1">{editionLabel(verse.translation)}</span>
          <Button variant="ghost" size="icon" className="size-12" onClick={onPrev} disabled={!onPrev} aria-label="Previous passage">
            <ArrowLeft size={22} aria-hidden />
          </Button>
          <Button variant="ghost" size="icon" className="size-12" onClick={onNext} disabled={!onNext} aria-label="Next passage">
            <ArrowRight size={22} aria-hidden />
          </Button>
        </div>
        <p className="whitespace-pre-wrap" style={scriptureStyle(state.settings)}>{verse.text || 'Text unavailable in this edition'}</p>
        <div className="flex flex-wrap gap-2">
          <Button variant="secondary" className="min-h-12" onClick={onPractice}>Practice</Button>
          <Button className="gap-2 min-h-12" disabled={!parsed} onClick={() => {
            if (parsed) openReading(parsed.bookId, parsed.chapter, parsed.verses[0], edition);
          }}>
            <BookOpen size={18} aria-hidden />Read in chapter
          </Button>
        </div>
        {!parsed && <p className="text-sm text-secondary">This reference could not be matched to a chapter.</p>}
        <section className="pt-4 border-t border-card-border space-y-3">
          <h3 className="font-semibold">Collections</h3>
          <div className="flex flex-wrap gap-2">
            {state.topics?.map(topic => {
              const selected = !!verse.topicIds?.includes(topic.id);
              return (
                <button key={topic.id} type="button" aria-pressed={selected} onClick={() => toggle(topic.id)}
                  className={'min-h-12 max-w-full flex gap-2 items-center border rounded-xl py-2 px-3 text-sm font-medium ' +
                    (selected ? 'border-transparent bg-[var(--primary-container)] text-[var(--on-primary-container)]' : 'border-card-border hover:bg-card-hover')}>
                  {selected && <Check size={18} className="shrink-0" aria-hidden />}<span>{topic.name}</span>
                </button>
              );
            })}
            {!creating && (
              <Button variant="secondary" className="min-h-12 gap-1" onClick={() => setCreating(true)}>
                <Plus size={18} aria-hidden /> New collection
              </Button>
            )}
          </div>
          {creating && (
            <CollectionCreator onCancel={() => setCreating(false)} onChoose={id => {
              if (!verse.topicIds?.includes(id)) toggle(id);
              setCreating(false);
            }} />
          )}
        </section>
        <div className="border-t border-card-border pt-2">
          <button type="button" aria-expanded={showReview} onClick={() => setShowReview(!showReview)}
            className="min-h-12 text-accent text-sm font-semibold inline-flex items-center gap-2">
            {showReview ? 'Hide review details' : 'Review details'}
            <ChevronDown aria-hidden size={18} className={showReview ? 'rotate-180' : ''} />
          </button>
          {showReview && (
            <dl className="grid gap-2 py-2 text-sm text-secondary">
              {[
                ['Mastery', Math.min(100, Math.round((verse.sm2.repetition / 6) * 100)) + '%'],
                ['Attempts', String(verse.attempts || 0)],
                ['Reviews', String(verse.sm2.repetition)],
                ['Interval', verse.sm2.interval + (verse.sm2.interval === 1 ? ' day' : ' days')],
                ['Next review', nextReview(new Date(verse.sm2.nextDueDate), now)],
              ].map(([label, value]) => (
                <div key={label} className="flex flex-wrap justify-between gap-2">
                  <dt>{label}</dt><dd className="text-primary font-medium">{value}</dd>
                </div>
              ))}
            </dl>
          )}
          <button type="button" className="min-h-12 flex items-center gap-2 text-danger text-sm font-semibold"
            onClick={() => setConfirmingDelete(true)}>
            <Trash2 size={18} aria-hidden /> Delete passage
          </button>
        </div>
      </div>
      <ConfirmDialog isOpen={confirmingDelete} title={'Delete ' + ref + '?'}
        description="This deletes the passage from Saved and all its collections, including its practice progress."
        confirmLabel="Delete passage" onCancel={() => setConfirmingDelete(false)} onConfirm={onDelete} />
    </Modal>
  );
}
