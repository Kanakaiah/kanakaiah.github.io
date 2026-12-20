import React, { useState } from 'react';
import { useApp } from '../../context/AppContext';

interface ReadModeProps {
  text: string;
  isImmersed?: boolean;
}

export const ReadMode: React.FC<ReadModeProps> = ({ text, isImmersed = false }) => {
  const { state } = useApp();
  const [unmaskedIndices, setUnmaskedIndices] = useState<number[]>([]);

  const [lastText, setLastText] = useState(text);
  if (lastText !== text) {
    setLastText(text);
    setUnmaskedIndices([]);
  }

  // Split into sentences using the legacy regex logic
  const parts = React.useMemo(() => {
    const tokens = text.split(/([.?!;:,]["']?\s+)/);
    const result: string[] = [];
    for (let i = 0; i < tokens.length; i += 2) {
      const phrase = tokens[i];
      const separator = tokens[i + 1] || '';
      if (phrase || separator) {
        result.push(phrase + separator);
      }
    }
    return result;
  }, [text]);

  const toggleMask = (index: number, e: React.MouseEvent) => {
    e.stopPropagation(); // Prevent immersive click-through navigation
    if (!unmaskedIndices.includes(index)) {
      setUnmaskedIndices(prev => [...prev, index]);
    }
  };

  const renderBionicText = (str: string) => {
    if (!state.settings.bionicReading) return str;
    
    const words = str.split(/(\b[\w']+\b)/);
    return words.map((w, i) => {
      if (/^[\w']+$/.test(w)) {
        const boldLen = Math.ceil(w.length / 2);
        return (
          <React.Fragment key={i}>
            <b className="font-bold opacity-100">{w.slice(0, boldLen)}</b>
            <span className="opacity-80">{w.slice(boldLen)}</span>
          </React.Fragment>
        );
      }
      return <React.Fragment key={i}>{w}</React.Fragment>;
    });
  };

  return (
    <div 
      className={`font-normal ${!isImmersed ? 'transition-none' : 'transition-none'} ${
        state.settings.fontFamily === 'serif' ? 'font-serif' : 
        state.settings.fontFamily === 'hyper' ? 'font-hyper tracking-normal' : 
        'font-sans'
      }`}
      style={{
        // Immersive reading gets a much larger, fluid measure that scales with the
        // viewport; a unitless line-height then tracks the type size automatically.
        fontSize: isImmersed
          ? `calc(clamp(1.5rem, 3.2vw, 2.25rem) * ${(state.settings.fontSize || 1)})`
          : `${1.125 * (state.settings.fontSize || 1)}rem`,
        lineHeight: isImmersed
          ? 1.5
          : `${1.625 * (state.settings.fontSize || 1)}rem`
      }}
    >
      {parts.map((part, index) => {
        const isMaskEnabled = state.settings.recallMasking;
        const isMasked = isMaskEnabled && !unmaskedIndices.includes(index);
        
        const displayPart = part.trim();
        if (!displayPart) return null;
        
        if (isMasked) return (
          <button key={index} type="button"
            className="w-full min-h-12 block mb-5 py-3 rounded-2xl bg-card-elevated text-secondary font-semibold text-sm"
            onClick={e => toggleMask(index, e)}>Reveal sentence {index + 1}</button>
        );
        return (
          <span
            key={index}
            className="block mb-5"
          >
            {renderBionicText(displayPart)}
          </span>
        );
      })}
    </div>
  );
};
