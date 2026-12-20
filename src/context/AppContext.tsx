import React, { createContext, useContext, useReducer, useEffect, useLayoutEffect, useRef } from 'react';
import { scriptureStyle } from '../components/guides/scriptureStyle';
import type { AppState, Verse } from '../types/models';
import { appReducer, initialState, type AppAction } from './appReducer';
import { TRANSLATION_OPTIONS } from '../data/bibleMap';

// Re-exported so the many screens that already import their action type from here keep
// working; the shape itself now lives beside the reducer that consumes it.
export type { AppAction } from './appReducer';

// --- CONTEXT ---
interface AppContextProps {
  state: AppState;
  dispatch: React.Dispatch<AppAction>;
}

const AppContext = createContext<AppContextProps | undefined>(undefined);

/**
 * The one write to storage, and the only place that can fail.
 *
 * Both writes were bare `localStorage.setItem`. One of them runs inside a setTimeout,
 * where a throw has nowhere to go: it is not caught by React, does not surface to the
 * reader, and — because the rejection kills the callback before it can reschedule —
 * simply stops all persistence for the rest of the session while the app carries on
 * looking perfectly healthy. Quota is a real possibility now that the review history can
 * hold four thousand events alongside a thousand-plus chapter records.
 *
 * There is no good recovery here: the reader's progress for this session is already in
 * memory and will be written on the next successful attempt. What matters is that a
 * failed write cannot take the write *loop* down with it, and that it says so once.
 */
let storageWarned = false;
function persist(state: AppState): void {
  try {
    localStorage.setItem('remora_data', JSON.stringify(state));
    storageWarned = false;
  } catch (e) {
    if (!storageWarned) {
      storageWarned = true;
      console.warn('Could not save progress to local storage — it may be full.', e);
    }
  }
}

// Reads and merges any saved state synchronously, before the first render, via
// useReducer's lazy-init argument below. This used to happen in a mount effect
// that dispatched HYDRATE — but that effect's own sibling "save to localStorage"
// effect runs in the same post-mount flush, before the dispatch's state update
// has landed, so it saw isHydrated already flipped true but `state` still equal
// to initialState and wrote that stale, pre-hydration value straight back over
// the real saved data. React's Strict Mode double-invoke made this reliably
// reproducible: any field updated in the same session it was hydrated (verses
// included) would be silently reverted to its default on the very next reload.
// Loading synchronously here means the first render already has the right data,
// so there's no separate hydration phase left for the save effect to race.
function loadInitialState(): AppState {
  try {
    const stored = localStorage.getItem('remora_data');
    if (stored) {
      const parsed = JSON.parse(stored);
      if (parsed && Array.isArray(parsed.verses)) {
        // Migrate old themes
        if (parsed.theme && !['black', 'dark', 'sepia', 'white'].includes(parsed.theme)) {
          parsed.theme = 'black';
        }
        // Deduplicate verses on load to clean up any corrupted state from older versions
        const seen = new Set<string>();
        const uniqueVerses: Verse[] = [];
        for (const v of parsed.verses as Verse[]) {
          const key = `${v.ref.toLowerCase()}-${v.translation?.toLowerCase() || 'lsb'}`;
          if (!seen.has(key)) {
            seen.add(key);
            
            // Clean up accidental psalm titles from the Top 100 starter pack
            if (v.ref.toLowerCase() === 'psalms 46:1' && v.text.includes('Alamoth')) {
              v.text = v.text.replace(/For the choir director.*?A Song\.?/i, '').trim();
            }
            if ((v.ref.toLowerCase() === 'psalms 14:1' || v.ref.toLowerCase() === 'psalm 14:1') && v.text.includes('Of David.')) {
              v.text = v.text.replace(/For the choir director\.\s*Of David\.?/i, '').trim();
            }
            
            // Migrate old long translation names to short codes
            if (v.translation) {
              const t = v.translation.toLowerCase();
              if (t === 'world english bible' || t === 'web') v.translation = 'WEB';
              else if (t === 'king james version' || t === 'kjv') v.translation = 'KJV';
              else if (t === 'berean standard bible' || t === 'bsb') v.translation = 'BSB';
            }
            
            uniqueVerses.push(v);
          }
        }
        const finalSettings = { ...initialState.settings, ...(parsed.settings || {}) };
        if (finalSettings.bibleVersion) {
          const valid = TRANSLATION_OPTIONS.find(opt => opt.value.toLowerCase() === finalSettings.bibleVersion?.toLowerCase());
          if (valid) finalSettings.bibleVersion = valid.value;
        }

        return {
          ...initialState,
          ...parsed,
          verses: uniqueVerses,
          settings: finalSettings,
          // A profile saved before chapterProgress existed has no key for it —
          // spreading `parsed` over `initialState` above already backfills {},
          // this just guards against a stored `null` from a corrupted write.
          chapterProgress: parsed.chapterProgress || {},
          // Profiles saved before theme recall existed have no key for it. The spread
          // above already backfills {}; this guards a stored null from a bad write.
          themeProgress: parsed.themeProgress || {},
          blockProgress: parsed.blockProgress || {},
          // Profiles saved before the review history existed have no key for it. The
          // spread above backfills [], and this guards a stored null from a bad write —
          // an Array check rather than `|| []` because a corrupted object here would make
          // every selector throw, on screens the reader then cannot get out of.
          reviewLog: Array.isArray(parsed.reviewLog) ? parsed.reviewLog : [],
          // Same guard as reviewLog, for the same reason: a profile written before these
          // existed has no key, and a corrupted non-array would make every selector throw
          // on a screen the reader then cannot leave.
          coldChecks: Array.isArray(parsed.coldChecks) ? parsed.coldChecks : [],
          adherence: { ...initialState.adherence, ...(parsed.adherence || {}) },
          topics: Array.isArray(parsed.topics) ? parsed.topics : [],
        };
      }
    }
  } catch (e) {
    console.error("Failed to parse local storage", e);
  }
  return initialState;
}

// --- PROVIDER ---
export const AppProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [state, dispatch] = useReducer(appReducer, undefined, loadInitialState);

  // Save to localStorage, debounced. Every dispatch used to re-serialize the whole
  // state synchronously in this effect — cheap with a verse library, much less so
  // once chapterProgress can hold over a thousand records (the full Bible), so a
  // burst of dispatches (typing in Add Verse, paging through a reading session)
  // would otherwise re-stringify the growing blob on every keystroke. Trailing
  // debounce coalesces a burst into one write; the visibilitychange flush makes
  // sure the last write still lands if the tab is closed or backgrounded mid-burst.
  const saveTimeout = useRef<ReturnType<typeof setTimeout> | null>(null);
  const latestState = useRef(state);
  useLayoutEffect(() => {
    latestState.current = state;
  }, [state]);

  useEffect(() => {
    // Apply theme immediately — a visual change shouldn't wait on the debounce.
    document.documentElement.setAttribute('data-theme', state.theme);

    // Keep mobile PWA status bar color synced with the active palette
    const root = document.documentElement;
    const style = scriptureStyle(state.settings);
    root.style.setProperty('--scripture-font', String(style.fontFamily));
    root.style.setProperty('--scripture-size', String(style.fontSize));
    root.style.setProperty('--scripture-leading', String(style.lineHeight));
    const color = getComputedStyle(root).getPropertyValue('--bg-color').trim();
    document.querySelector('meta[name="theme-color"]')?.setAttribute('content', color);

    if (saveTimeout.current) clearTimeout(saveTimeout.current);
    saveTimeout.current = setTimeout(() => {
      persist(latestState.current);
    }, 300);

    return () => {
      if (saveTimeout.current) clearTimeout(saveTimeout.current);
    };
  }, [state]);

  useEffect(() => {
    const flush = () => {
      if (document.visibilityState === 'hidden') {
        if (saveTimeout.current) clearTimeout(saveTimeout.current);
        persist(latestState.current);
      }
    };
    document.addEventListener('visibilitychange', flush);
    window.addEventListener('pagehide', flush);
    return () => {
      document.removeEventListener('visibilitychange', flush);
      window.removeEventListener('pagehide', flush);
    };
  }, []);

  return (
    <AppContext.Provider value={{ state, dispatch }}>
      {children}
    </AppContext.Provider>
  );
};

export const useApp = () => {
  const context = useContext(AppContext);
  if (!context) {
    throw new Error('useApp must be used within an AppProvider');
  }
  return context;
};
