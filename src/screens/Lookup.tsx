import React, { useEffect, useMemo, useRef, useState } from 'react';
import { Search, ArrowLeft, ChevronDown, X, Settings, BookmarkPlus, Check, ArrowRight, Languages, Loader2 } from 'lucide-react';
import { useLocation, useSearchParams } from 'react-router-dom';
import { AddVerseSheet } from '../components/layout/AddVerseSheet';
import { useReadingNavigation } from '../components/guides/useReadingNavigation';
import { scriptureStyle } from '../components/guides/scriptureStyle';
import { useApp } from '../context/AppContext';
import { TRANSLATION_OPTIONS, BIBLE_VERSION_LABELS } from '../data/bibleMap';
import type { BibleVersion } from '../types/models';
import { searchVerses, localizedReference, HIT_LIMIT, type VerseResults } from '../components/guides/searchVerses';
import {
  loadStrongsDictionary,
  normalizeStrongsRef,
  type StrongsDefinition,
} from '../utils/strongs';
import { StrongsRefText } from '../components/strongs/StrongsRefText';
import { useStrongsOccurrences } from '../components/strongs/useStrongsOccurrences';
import { StrongsOccurrencesModal } from '../components/StrongsOccurrencesModal';

interface StrongsLookupResult {
  code: string;
  def: StrongsDefinition;
}

type Results = { kind: 'strongs'; entries: StrongsLookupResult[] }
  | VerseResults;

async function searchStrongs(q: string): Promise<StrongsLookupResult[]> {
  const codeMatch = q.match(/^([GHgh])0*(\d+)$/);
  if (codeMatch) {
    const prefix = codeMatch[1].toUpperCase();
    const norm = normalizeStrongsRef(q);
    const dict = await loadStrongsDictionary(prefix);
    const exact = dict[norm];
    if (exact) {
      return [{ code: norm, def: exact }];
    }
  }

  const [greekDict, hebrewDict] = await Promise.all([
    loadStrongsDictionary('G'),
    loadStrongsDictionary('H'),
  ]);

  const lower = q.toLowerCase();
  const hits: Array<{ score: number; item: StrongsLookupResult }> = [];
  const scan = (dict: Record<string, StrongsDefinition>) => {
    for (const [code, def] of Object.entries(dict)) {
      const xlit = (def.xlit || '').toLowerCase();
      const lemma = (def.lemma || '').toLowerCase();
      const sDef = (def.strongs_def || '').toLowerCase();
      const kDef = (def.kjv_def || '').toLowerCase();
      const cLower = code.toLowerCase();

      let score = 0;
      if (cLower === lower || xlit === lower || lemma === lower) score = 100;
      else if (xlit.startsWith(lower) || cLower.startsWith(lower)) score = 70;
      else if (kDef.includes(lower)) score = 45;
      else if (sDef.includes(lower)) score = 25;

      if (score > 0) hits.push({ score, item: { code, def } });
    }
  };

  scan(greekDict);
  scan(hebrewDict);

  hits.sort((a, b) => b.score - a.score || a.item.code.localeCompare(b.item.code));
  const top = hits.slice(0, 30).map(h => h.item);
  return top;
}

// Back from Reader can restore the exact list and scroll position immediately.
// This lives in memory for one search and is never persisted with the user’s data.
let previousSearch: { key: string; results: Results } | null = null;

export const Lookup: React.FC = () => {
  const { state, dispatch } = useApp();
  const { openReading, back } = useReadingNavigation();
  const location = useLocation();
  const [params, setParams] = useSearchParams();
  const requested = params.get('t')?.toUpperCase();
  const preferred = state.settings.bibleVersion || 'LSB';
  const [openingVersion] = useState(preferred);
  const edition = preferred === openingVersion && TRANSLATION_OPTIONS.some(opt => opt.value === requested)
    ? requested! : preferred;
  const version = BIBLE_VERSION_LABELS[edition] || edition;
  const submitted = params.get('q')?.trim() || '';
  const mode = params.get('mode') === 'strongs' ? 'strongs' : 'verses';
  const [query, setQuery] = useState(submitted);
  const input = useRef<HTMLInputElement>(null);
  const [preset, setPreset] = useState<{ ref: string; translation: string; text: string } | undefined>();
  const key = JSON.stringify([location.key, submitted, mode, edition]);
  const [snapshot, setSnapshot] = useState<{ key: string; results?: Results; error?: string } | null>(
    () => previousSearch?.key === key ? previousSearch : null,
  );
  const active = query.trim() === submitted && !!submitted;
  const result = active && snapshot?.key === key ? snapshot.results : undefined;
  const error = active && snapshot?.key === key ? snapshot.error : undefined;
  const strongsResults = result?.kind === 'strongs' ? result.entries : undefined;
  const strongsLemmaMap = useMemo(
    () => new Map(strongsResults?.map(item => [item.code, item.def.lemma])),
    [strongsResults],
  );
  const { occurrence, loadingRef, openOccurrences, closeOccurrences } = useStrongsOccurrences(
    ref => strongsLemmaMap.get(ref)
  );

  useEffect(() => {
    if (!active || result || error) return;
    const controller = new AbortController();
    const run = async () => {
      try {
        const results: Results = mode === 'strongs'
          ? { kind: 'strongs', entries: await searchStrongs(submitted) }
          : await searchVerses(submitted, edition, controller.signal);
        if (controller.signal.aborted) return;
        previousSearch = { key, results };
        setSnapshot(previousSearch);
      } catch (err: unknown) {
        if (controller.signal.aborted) return;
        setSnapshot({ key, error: err instanceof Error ? err.message : 'Search is unavailable. Please try again.' });
      }
    };
    void run();
    return () => controller.abort();
  }, [key, edition, mode, submitted, active, result, error]);

  function submit(nextMode = mode, nextVersion = edition, nextQuery = query.trim()) {
    input.current?.blur();
    setParams({ q: nextQuery, t: nextVersion, mode: nextMode }, { replace: true, state: location.state });
    document.getElementById('main-scroll-container')?.scrollTo(0, 0);
  }

  return (
    <div className="w-full max-w-[720px] mx-auto pb-8 text-primary">
      <header className="@container flex items-center flex-wrap gap-x-1 sticky top-0 z-10 bg-background py-2">
        <button type="button" onClick={() => back('/guides')} className="size-[48px] shrink-0 grid place-items-center rounded-full hover:bg-card-hover" aria-label="Back">
          <ArrowLeft size={23} />
        </button>
        <h1 className="flex-1 min-w-fit text-[min(1.5rem,36px)] font-semibold tracking-tight">Search</h1>
        <label className="relative min-h-[48px] min-w-[48px] px-[12px] rounded-full inline-flex justify-center gap-1 items-center bg-accent/10 text-accent text-sm font-semibold focus-within:ring-2 focus-within:ring-accent">
          <span className="hidden @min-[21rem]:inline">{version}</span>
          <span className="hidden @min-[17rem]:inline @min-[21rem]:hidden">{edition === 'TELIRV' ? 'IRV' : edition === 'TBSI' ? 'TBSI' : version}</span>
          <Languages size={21} className="@min-[17rem]:hidden" />
          <ChevronDown size={18} className="hidden @min-[17rem]:inline" />
          <select
            className="absolute inset-0 w-full h-full opacity-0 cursor-pointer"
            aria-label="Change Bible version"
            value={edition}
            onChange={e => {
              const value = e.target.value as BibleVersion;
              dispatch({ type: 'UPDATE_SETTINGS', payload: { bibleVersion: value } });
              submit(mode, value, active ? submitted : '');
            }}
          >
            {TRANSLATION_OPTIONS.map(opt => <option value={opt.value} key={opt.value}>{opt.label}</option>)}
          </select>
        </label>
        <button type="button" onClick={() => window.dispatchEvent(new Event('remora:open-settings'))} className="size-[48px] shrink-0 grid place-items-center rounded-full hover:bg-card-hover" aria-label="Settings">
          <Settings size={22} />
        </button>
      </header>

      <form className="flex flex-col gap-3 mt-2" onSubmit={e => { e.preventDefault(); if (query.trim()) submit(); }}>
        <div className="flex gap-3 items-center min-h-14 border border-card-border rounded-[20px] pl-4 pr-1 focus-within:ring-2 focus-within:ring-accent">
          <Search className="text-secondary shrink-0" size={21} />
          <input
            ref={input} value={query} type="text" enterKeyHint="search" autoFocus={!submitted}
            aria-label={mode === 'verses' ? 'Search verses' : "Search Strong's"}
            className="flex-1 min-w-0 bg-transparent text-base focus:outline-none text-primary placeholder:text-secondary"
            placeholder={mode === 'verses' ? 'Book, verse or words' : 'Number or word'}
            onChange={e => setQuery(e.target.value)}
          />
          {query && (
            <button type="button" className="grid size-12 place-items-center rounded-full hover:bg-card-hover" aria-label="Clear search" onClick={() => { setQuery(''); submit(mode, edition, ''); input.current?.focus(); }}>
              <X size={20} />
            </button>
          )}
        </div>
        <div className="flex flex-wrap gap-2 items-center text-sm font-medium">
          {(['verses', 'strongs'] as const).map(id => (
            <button
              type="button" key={id} aria-pressed={id === mode}
              onClick={() => { if (id !== mode) submit(id); }}
              className={`rounded-2xl min-h-12 px-3 border ${mode === id ? 'bg-accent/15 text-accent border-transparent' : 'border-card-border hover:bg-card-hover'}`}
            >
              {id === 'verses' ? 'Bible verses' : "Strong's"}
            </button>
          ))}
          <button className="min-h-12 px-3 min-[23rem]:px-5 rounded-full bg-accent text-on-accent disabled:opacity-50 hover:bg-accent-hover" disabled={!query.trim()} type="submit">Search</button>
        </div>
      </form>
      <div aria-live="polite" className="mt-5 text-secondary">
        {!active ? (
          <p>{mode === 'verses' ? `Try a reference like Jn 3 or search for a phrase in ${version}.` : 'Enter a Greek or Hebrew number or word, such as G3056 or logos.'}</p>
        ) : error ? (
          <div><p className="text-danger break-words">{error}</p><button type="button" onClick={() => submit()} className="min-h-12 text-accent font-semibold">Try again</button></div>
        ) : !result ? (
          <p className="flex items-center gap-2"><Loader2 className="animate-spin" size={20} />Searching {mode === 'verses' ? version : "Strong’s"}…</p>
        ) : result.kind === 'verses' && result.hits.length === 0 ? (
          <p>No verses found in {version}. Check the reference or try fewer words.</p>
        ) : strongsResults?.length === 0 ? (
          <p>No Strong’s entries found. Try another word or number.</p>
        ) : null}
      </div>
      {strongsResults && strongsResults.length > 0 && (
        <div className="flex flex-col gap-4 mt-2">
          <div className="flex justify-between items-center px-1">
            <h3 className="text-lg font-heading font-bold text-primary">
              {strongsResults.length} Strong&apos;s {strongsResults.length === 1 ? 'Entry' : 'Entries'}
            </h3>
          </div>
          <div className="grid gap-4 sm:grid-cols-1 md:grid-cols-1">
            {strongsResults.map(({ code, def }) => (
              <div key={code} className="p-5 border border-card-border bg-card rounded-xl shadow-sm flex flex-col gap-3">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <span className="px-2 py-0.5 rounded-full text-xs font-bold bg-accent/10 text-accent tracking-wider uppercase">
                      {code} · {code.startsWith('G') ? 'Greek' : 'Hebrew'}
                    </span>
                    <h4 className="text-2xl font-serif text-accent-light mt-1.5">{def.lemma}</h4>
                    {(def.xlit || def.pron) && (
                      <p className="text-sm text-secondary mt-0.5">
                        {def.xlit} {def.pron ? `/${def.pron}/` : ''}
                      </p>
                    )}
                  </div>
                  {def.pos && (
                    <span className="px-2 py-0.5 rounded-full text-xs font-bold bg-card-elevated text-secondary border border-card-border uppercase">
                      {def.pos}
                    </span>
                  )}
                </div>
                <p className="text-sm text-primary leading-relaxed">
                  <StrongsRefText
                    text={def.strongs_def}
                    onRefClick={(ref) => openOccurrences(ref)}
                    loadingRef={loadingRef}
                  />
                </p>
                {def.kjv_def && (
                  <p className="text-xs text-muted italic">
                    KJV: {def.kjv_def}
                  </p>
                )}
                <button
                  type="button"
                  onClick={() => openOccurrences(code)}
                  className="mt-auto min-h-12 self-start inline-flex items-center gap-1.5 text-xs font-bold uppercase tracking-wider text-accent hover:underline pt-1"
                >
                  View all occurrences <ArrowRight className="w-3.5 h-3.5" />
                </button>
              </div>
            ))}
          </div>
        </div>
      )}

      {result?.kind === 'verses' && result.hits.length > 0 && (() => {
        const { hits, wholeChapter, keyword } = result;
        const first = hits[0];
        return (
          <section aria-label="Search results">
            <div className="flex items-center justify-between flex-wrap gap-3 mb-2">
              <div role="status">
                <h2 className="font-semibold text-xl">{wholeChapter ? localizedReference(first, edition).split(':')[0] : 'Search results'}</h2>
                <p className="text-secondary text-sm">{keyword && hits.length === HIT_LIMIT ? 'First ' : ''}{hits.length} {hits.length === 1 ? 'verse' : 'verses'} · {version}</p>
              </div>
              {wholeChapter && <button type="button" onClick={() => openReading(first.bookId, first.chapter, undefined, edition)} className="min-h-12 px-4 flex items-center rounded-full text-sm font-semibold bg-accent/10 text-accent hover:bg-accent/20">Open chapter</button>}
            </div>
            <ul className="divide-y divide-card-border/60">
              {hits.map((hit, i) => {
                const inMemory = state.verses.some(v => v.ref.toLowerCase() === hit.reference.toLowerCase() && v.translation.toUpperCase() === edition);
                const label = localizedReference(hit, edition);
                return (
                  <li key={hit.reference + i} className="flex min-w-0 items-start gap-1 py-1.5">
                    <div className="min-w-0 flex-1">
                      <button
                        type="button" onClick={() => openReading(hit.bookId, hit.chapter, hit.verse, edition)}
                        className="block w-full min-h-12 rounded-xl p-1.5 text-left hover:bg-card-hover"
                        aria-label={`Read ${label}. ${hit.text}`}
                      >
                        {!wholeChapter && <span className="block font-semibold text-accent mb-1">{label}</span>}
                        <span className="break-words" style={scriptureStyle(state.settings)} lang={edition === 'TELIRV' ? 'te' : edition === 'TBSI' ? 'ta' : 'en'}>
                          {wholeChapter && <span className="font-medium text-accent text-sm tabular-nums mr-2">{hit.verse}</span>}
                          {hit.text}
                        </span>
                      </button>
                      {!wholeChapter && <button type="button" onClick={() => openReading(hit.bookId, hit.chapter, undefined, edition)} className="min-h-12 px-2 text-sm text-accent font-medium hover:underline">Open chapter</button>}
                    </div>
                    <button
                      type="button" className="grid place-items-center size-12 shrink-0 rounded-full text-accent hover:bg-accent/10"
                      onClick={() => setPreset({ ref: hit.reference, translation: edition, text: hit.text })}
                      disabled={inMemory || !hit.text}
                      aria-label={inMemory ? `${label} is saved` : `Save ${label}`}
                      title={inMemory ? 'Saved' : 'Save to memory'}
                    >
                      {inMemory ? <Check size={22} /> : <BookmarkPlus size={22} />}
                    </button>
                  </li>
                );
              })}
            </ul>
          </section>
        );
      })()}

      {preset && <AddVerseSheet isOpen onClose={() => setPreset(undefined)} preset={preset} />}
      {occurrence && (
        <StrongsOccurrencesModal
          strongsNumber={occurrence.ref}
          lemma={occurrence.lemma}
          onClose={closeOccurrences}
          onNavigateToVerse={(bookId, chapter, verse) => {
            closeOccurrences();
            openReading(bookId, chapter, verse, edition);
          }}
        />
      )}
    </div>
  );
};
