import type { SortOrder, Verse } from '../../types/models';
import { IS_LEARNING_MODE, type PracticeModeKey } from './modes';

// Store a cursor, never a second copy of Scripture or a pending grade. The next visit
// always reads the current saved passages and their schedules from AppContext.
export interface PausedReview {
  origin: string;
  ids: string[];
  index: number;
  topic: string | null;
  order: SortOrder;
  mode: PracticeModeKey;
  revealed: boolean;
  assisted: string[];
  hints: Record<string, { seen: number[]; total: number }>;
  accuracy: number | null;
  committed: string | null;
}

const key = 'remora_passage_review';
const readerKey = 'remora_practice_reader_return';

export function loadPausedReview(verses: Verse[], fromReader = false): PausedReview | null {
  try {
    const raw = fromReader ? sessionStorage.getItem(readerKey) : localStorage.getItem(key);
    if (!raw) return null;
    const saved = JSON.parse(raw);
    if (saved.day !== new Date().toDateString() || !Array.isArray(saved.ids) ||
        !Number.isInteger(saved.index) || !saved.ids[saved.index] || !Array.isArray(saved.assisted) ||
        !saved.hints || typeof saved.hints !== 'object' || !Object.hasOwn(IS_LEARNING_MODE, saved.mode) ||
        typeof saved.origin !== 'string' || typeof saved.revealed !== 'boolean' ||
        (saved.committed !== null && typeof saved.committed !== 'string') ||
        (saved.accuracy !== null && !Number.isFinite(saved.accuracy))) return null;
    for (const hint of Object.values(saved.hints)) {
      if (!hint || typeof hint !== 'object' || !('seen' in hint) || !Array.isArray(hint.seen) ||
          !hint.seen.every(Number.isInteger)) return null;
    }
    const ids = new Set(verses.map(verse => verse.id));
    if (saved.ids.some((id: string) => !ids.has(id))) return null;
    return saved;
  } catch {
    return null;
  }
}

export function savePausedReview(snapshot: PausedReview | null, forReader = false): boolean {
  try {
    const storage = forReader ? sessionStorage : localStorage;
    const name = forReader ? readerKey : key;
    if (snapshot) storage.setItem(name, JSON.stringify({ ...snapshot, day: new Date().toDateString() }));
    else storage.removeItem(name);
    return true;
  } catch {
    return false;
  }
}
