import React, { useEffect, useRef, useState } from 'react';
import { RotateCcw } from 'lucide-react';
import { studyThoughts } from '../../utils/studyText';

interface ScrambleModeProps {
  text: string;
  onComplete?: (accuracy: number) => void;
}

type WordTile = { id: string; word: string };

function shuffledWords(words: string[], part: number): WordTile[] {
  const pool = words.map((word, i) => ({ id: `scramble-${part}-${i}`, word }));
  for (let index = pool.length - 1; index > 0; index--) {
    const target = Math.floor(Math.random() * (index + 1));
    [pool[index], pool[target]] = [pool[target], pool[index]];
  }
  return pool;
}

export const ScrambleMode: React.FC<ScrambleModeProps> = ({ text, onComplete }) => {
  const [chunks] = useState(() => {
    const thoughtChunks = studyThoughts(text)
      .map(t =>
        t
          .replace(/[.,/#!$%^&*;:{}=\-_`~()]/g, '')
          .trim()
          .split(/\s+/)
          .filter(w => w.length > 0)
      )
      .filter(chunk => chunk.length > 0);
    return thoughtChunks.length > 0 ? thoughtChunks : [[]];
  });
  const [currentChunkIndex, setCurrentChunkIndex] = useState(0);
  const [placedWords, setPlacedWords] = useState<WordTile[]>([]);
  const [bankWords, setBankWords] = useState(() => shuffledWords(chunks[0], 0));
  const [feedback, setFeedback] = useState<string | null>(null);
  const [isSuccess, setIsSuccess] = useState(false);
  const advanceTimer = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(advanceTimer.current), []);
  const [mistakes, setMistakes] = useState(0);

  const targetWords = chunks[currentChunkIndex] || [];

  const handlePlaceWord = (item: WordTile) => {
    if (isSuccess) return;
    setBankWords(prev => prev.filter(w => w.id !== item.id));
    setPlacedWords(prev => [...prev, item]);
    setFeedback(null);
  };

  const handleRemoveWord = (item: WordTile) => {
    if (isSuccess) return;
    setPlacedWords(prev => prev.filter(w => w.id !== item.id));
    setBankWords(prev => [...prev, item]);
    setFeedback(null);
  };

  const handleReset = () => {
    setBankWords(prev => [...prev, ...placedWords]);
    setPlacedWords([]);
    setFeedback(null);
  };

  const handleCheckOrder = () => {
    if (placedWords.length < targetWords.length) {
      setFeedback('Place all words into the slots before checking order.');
      return;
    }

    const isCorrect = placedWords.every(
      (item, idx) => item.word.toLowerCase() === targetWords[idx].toLowerCase()
    );

    if (isCorrect) {
      setIsSuccess(true);
      setFeedback(
        currentChunkIndex < chunks.length - 1
          ? 'Correct! Moving to next thought…'
          : 'Excellent! You put all the words in order.'
      );

      advanceTimer.current = window.setTimeout(() => {
        if (currentChunkIndex < chunks.length - 1) {
          const next = currentChunkIndex + 1;
          setCurrentChunkIndex(next);
          setBankWords(shuffledWords(chunks[next], next));
          setPlacedWords([]);
          setFeedback(null);
          setIsSuccess(false);
        } else if (onComplete) {
          const totalWords = chunks.flat().length;
          const acc = totalWords + mistakes > 0 ? totalWords / (totalWords + mistakes) : 1;
          onComplete(Math.min(1, Math.max(0, acc)));
        }
      }, 700);
    } else {
      setMistakes(prev => prev + 1);
      setFeedback('The order is not quite right. Tap words to return them to the bank.');
    }
  };

  if (chunks.length === 0 || targetWords.length === 0) return null;

  return (
    <div className="flex flex-col gap-4 w-full py-1">
      <p className="text-base text-secondary">
        With help · Put the words in order.{chunks.length > 1 && ` Part ${currentChunkIndex + 1} of ${chunks.length}`}
      </p>
      <div className="flex flex-wrap items-center gap-x-3">
        <span role="status" className="mr-auto text-sm font-semibold text-secondary">
          Your order · {placedWords.length} of {targetWords.length}
        </span>
        {placedWords.length > 0 && !isSuccess && <>
          <button type="button" onClick={() => handleRemoveWord(placedWords[placedWords.length - 1])} className="text-sm text-accent font-semibold">Undo</button>
          <button type="button" onClick={handleReset} className="flex gap-1 items-center text-accent font-semibold text-sm">
            <RotateCcw size={16} /> Start over
          </button>
        </>}
      </div>
      <div
        className={`w-full min-h-[64px] p-4 rounded-2xl bg-card border flex flex-wrap gap-2.5 items-center transition-colors ${
          isSuccess ? 'border-accent' : 'border-card-border'
        }`}
      >
        {placedWords.map(item => (
          <button
            key={item.id}
            type="button"
            onClick={() => handleRemoveWord(item)}
            aria-label={`Return ${item.word} to word bank`}
            className="scripture-text px-3 py-1.5 rounded-full bg-[var(--primary-container)] text-[var(--on-primary-container)] text-sm font-semibold hover:opacity-95 active:scale-95 transition-all"
            title="Tap to return to bank"
          >
            {item.word}
          </button>
        ))}

        {!placedWords.length && <p className="text-sm text-secondary">Choose words from the bank below.</p>}
      </div>

      {feedback && (
        <div
          role="status"
          className={`w-full px-4 py-2.5 rounded-xl text-sm font-semibold text-center border ${
            isSuccess
              ? 'bg-accent/15 border-accent text-accent'
              : 'bg-red-500/15 border-red-500/40 text-[var(--danger)]'
          }`}
        >
          {feedback}
        </div>
      )}

      {bankWords.length > 0 && (
        <div className="flex flex-col gap-2 w-full mt-1">
          <span className="text-xs font-bold tracking-wider text-muted uppercase">
            Word bank · {bankWords.length} left
          </span>
          <div className="flex flex-wrap gap-2.5">
            {bankWords.map(item => (
              <button
                key={item.id}
                type="button"
                onClick={() => handlePlaceWord(item)}
                className="scripture-text px-3.5 py-2 rounded-full bg-card-elevated border border-card-border text-sm font-medium text-primary hover:border-accent active:scale-95 transition-all shadow-sm"
              >
                {item.word}
              </button>
            ))}
          </div>
        </div>
      )}

      <button
        type="button"
        disabled={placedWords.length < targetWords.length || isSuccess}
        onClick={handleCheckOrder}
        className="w-full min-h-[48px] px-4 py-3 rounded-2xl bg-accent text-on-accent font-bold text-sm disabled:opacity-40 transition-opacity"
      >
        Check order
      </button>
    </div>
  );
};
