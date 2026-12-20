import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ChevronDown, FolderOpen, Library, PenLine, Search, SlidersHorizontal } from 'lucide-react';
import { useApp } from '../context/AppContext';
import { useToast } from '../context/ToastContext';
import { Input } from '../components/ui/Input';
import { Button } from '../components/ui/Button';
import { ChooseCollections } from '../components/dashboard/CollectionControls';
import { ManageTopicsModal } from '../components/dashboard/ManageTopicsModal';
import { editionLabel, matchingCollection, passageCount, visibleRef } from '../components/dashboard/passages';
import {
  BOOKS, loadCollection, loadPassage, prepareSave, separateVerses, type PassageDraft,
} from '../components/dashboard/savePassages';
import { searchVerses } from '../components/guides/searchVerses';
import { scriptureStyle } from '../components/guides/scriptureStyle';
import type { Verse } from '../types/models';
import { SEED_VERSES } from '../data/seed';
import { TOP_100_VERSES } from '../data/top100';
import { ALL_KEY_VERSES } from '../data/allKeyVerses';
import { TRANSLATION_OPTIONS } from '../data/bibleMap';
import { getBookName } from '../utils/localization';
import { parseVerseRef } from '../utils/verseText';

export type { PassageDraft };

const tabs = [
  { id: 'search', label: 'Search', icon: Search },
  { id: 'manual', label: 'Manual', icon: PenLine },
  { id: 'collections', label: 'Collections', icon: Library },
] as const;

const suggestions = [
  ['Peace and calm', 'Philippians 4:6-7'], ['Faith and trust', 'Proverbs 3:5-6'],
  ['Strength and courage', 'Joshua 1:9'], ['Love and grace', 'Romans 8:38-39'],
];

const packs = [
  { title: 'Key verses', name: 'Key Verses (66 Books)', description: 'Key passages from all 66 books, including verse ranges.', action: 'Add all key verses', entries: ALL_KEY_VERSES },
  { title: 'Top 100 verses', name: 'Top 100', description: '100 popular passages.', action: 'Add Top 100', entries: TOP_100_VERSES },
  { title: 'Well-known verses', name: 'Well-Known', description: '75 selected passages.', action: 'Add Well-Known', entries: SEED_VERSES },
];
type Pack = typeof packs[number];
type Report = { pack: Pack; missing: Verse[]; inserted: number; linked: number; unchanged: number };

interface AddVerseProps {
  onVerseAdded: () => void;
  initialTopicId?: string;
  preset?: PassageDraft;
}

const selectStyle = 'min-w-0 w-full min-h-12 rounded-xl border border-card-border px-3 py-2 bg-card-elevated text-primary';
const textAction = 'flex items-center gap-2 min-h-12 text-sm font-semibold text-accent disabled:opacity-50';

export function AddVerse({ onVerseAdded, initialTopicId, preset }: AddVerseProps) {
  const { state, dispatch } = useApp();
  const { showToast } = useToast();
  const navigate = useNavigate();
  const [tab, setTab] = useState<typeof tabs[number]['id']>('search');
  const [topicIds, setTopicIds] = useState<string[]>(initialTopicId ? [initialTopicId] : []);
  const [choosing, setChoosing] = useState(false);
  const [managing, setManaging] = useState(false);
  const [translation, setTranslation] = useState<string>(state.settings.bibleVersion || 'LSB');
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<PassageDraft[]>([]);
  const [manualRef, setManualRef] = useState('');
  const [picker, setPicker] = useState(false);
  const [book, setBook] = useState(BOOKS[0]);
  const [chapter, setChapter] = useState('1');
  const [start, setStart] = useState('1');
  const [end, setEnd] = useState('');
  const [custom, setCustom] = useState(false);
  const [customText, setCustomText] = useState('');
  const [customVersion, setCustomVersion] = useState('');
  const [keyword, setKeyword] = useState('');
  const [startNow, setStartNow] = useState(true);
  const [busy, setBusy] = useState('');
  const [error, setError] = useState('');
  const [report, setReport] = useState<Report>();
  const request = useRef<AbortController | null>(null);
  useEffect(() => () => request.current?.abort(), []);

  const topics = state.topics || [];
  const chosen = topics.filter(topic => topicIds.includes(topic.id));
  const selectedIds = chosen.map(topic => topic.id);
  const edition = editionLabel(translation);

  function resetResults() {
    request.current?.abort();
    request.current = null;
    setBusy('');
    setError('');
    setResults([]);
    setReport(undefined);
  }

  async function run(message: string, work: (signal: AbortSignal) => Promise<void>) {
    request.current?.abort();
    const controller = new AbortController();
    request.current = controller;
    setError('');
    setBusy(message);
    try {
      await work(controller.signal);
    } catch (err) {
      if (!controller.signal.aborted) {
        setError(err instanceof Error && !err.message.startsWith('Failed to fetch')
          ? err.message : 'Could not load this passage in ' + edition + '. Check your connection and try again.');
      }
    } finally {
      if (!controller.signal.aborted) setBusy('');
    }
  }

  function save(drafts: PassageDraft[]) {
    if (!drafts.length || drafts.some(d => !d.ref.trim() || !d.text.trim())) {
      setError('A complete passage is required. Nothing was saved.');
      return;
    }
    const { passages, inserted, linked, unchanged } = prepareSave(
      state.verses, drafts, selectedIds, preset ? { keyword, startNow } : undefined,
    );
    if (passages.length) dispatch({ type: 'HYDRATE_VERSES', payload: passages });
    const message = drafts.length === 1
      ? inserted ? 'Saved ' + visibleRef(drafts[0]) : linked ? 'Added to the selected collections' : 'Already in Saved'
      : inserted + ' new · ' + linked + ' linked · ' + unchanged + ' already saved';
    showToast(message, passages.length ? 'success' : 'info');
    onVerseAdded();
  }

  function search(value: string) {
    if (!value.trim()) return;
    setResults([]);
    setQuery(value);
    void run('Searching ' + edition + '…', async signal => {
      const { hits } = await searchVerses(value.trim(), translation, signal);
      if (signal.aborted) return;
      if (!hits.length) setError('No matching passages in ' + edition + '. Try a reference or fewer words.');
      setResults(hits.map(hit => ({ ref: hit.reference, text: hit.text, translation })));
    });
  }

  function manualSave() {
    if (custom && !picker) {
      save([{ ref: manualRef.trim(), text: customText.trim(), translation: customVersion.trim() || translation }]);
      return;
    }
    const ref = picker
      ? book.name + ' ' + chapter + ':' + start + (end ? '-' + end : '')
      : manualRef.trim();
    void run('Loading the passage in ' + edition + '…', async signal => {
      const draft = await loadPassage(ref, translation);
      if (!signal.aborted) save([draft]);
    });
  }

  function importPack(pack: Pack, retry?: Report) {
    const entries = retry?.missing ?? pack.entries;
    setReport(undefined);
    void run('Preparing ' + pack.title + '…', async signal => {
      const { available, missing } = await loadCollection(
        entries, translation, state.verses, signal,
        count => setBusy('Checking ' + count + ' of ' + entries.length + ' passages in ' + edition + '…'),
        // The key-verses source includes summaries. Resolve actual Scripture for that set.
        pack.entries !== ALL_KEY_VERSES,
      );
      if (signal.aborted) return;
      const existing = matchingCollection(topics, pack.name);
      const id = existing?.id || crypto.randomUUID();
      const ids = [...new Set([id, ...selectedIds])];
      const { passages, inserted, linked, unchanged } = prepareSave(state.verses, available, ids);
      if (passages.length) {
        if (!existing) dispatch({ type: 'ADD_TOPIC', payload: { id, name: pack.name } });
        dispatch({ type: 'HYDRATE_VERSES', payload: passages });
      }
      setReport({ pack, missing,
        inserted: inserted + (retry?.inserted || 0),
        linked: linked + (retry?.linked || 0),
        unchanged: unchanged + (retry?.unchanged || 0),
      });
    });
  }

  const destination = (
    <div className="flex gap-1 items-center">
      <button type="button" className="flex items-center min-w-0 flex-1 min-h-12 rounded-full px-4 py-2 border border-card-border gap-2 text-sm"
        onClick={() => setChoosing(true)} aria-haspopup="dialog">
        <FolderOpen className="shrink-0 text-accent" size={20} aria-hidden />
        <span className="flex-1 text-left [overflow-wrap:anywhere]">
          {chosen.length > 1 ? chosen.length + ' collections' : chosen[0]?.name || 'Choose collections (optional)'}
        </span>
        <ChevronDown className="shrink-0" size={18} aria-hidden />
      </button>
      <Button size="icon" variant="ghost" className="size-12 shrink-0" aria-label="Manage collections"
        onClick={() => setManaging(true)}><SlidersHorizontal size={20} aria-hidden /></Button>
    </div>
  );

  const editionChoice = (
    <label className="flex flex-col gap-1.5 min-w-0 text-sm font-medium text-secondary">
      Bible version
      <select value={translation} className={selectStyle}
        onChange={event => { setTranslation(event.target.value); resetResults(); }}>
        {TRANSLATION_OPTIONS.map(opt => <option key={opt.value} value={opt.value}>{opt.label}</option>)}
      </select>
    </label>
  );

  function saveSeparately(draft: PassageDraft) {
    void run('Checking individual verses…', async signal => {
      const verses = await separateVerses(draft);
      if (!signal.aborted) save(verses);
    });
  }

  const passage = (draft: PassageDraft) => {
    const range = parseVerseRef(draft.ref)?.verses.length || 0;
    return (
      <article className="flex flex-col gap-3 py-4 border-b border-card-border last:border-none">
        <h3 className="flex gap-2 flex-wrap items-center font-semibold">
          {visibleRef(draft)} <span className="text-accent text-sm">{editionLabel(draft.translation)}</span>
        </h3>
        <p className="whitespace-pre-wrap" style={scriptureStyle(state.settings)}>{draft.text}</p>
        {preset && (
          <>
            {destination}
            <details>
              <summary className="py-3 text-sm font-semibold text-accent cursor-pointer">More options</summary>
              <Input label="Memory keyword (optional)" value={keyword} onChange={e => setKeyword(e.target.value)} className="min-h-[48px]!" />
              <fieldset className="pt-2">
                <legend className="sr-only">First review</legend>
                {[true, false].map(now => (
                  <label className="min-h-12 flex gap-2 items-center cursor-pointer" key={String(now)}>
                    <input type="radio" name="review" className="size-5 shrink-0 accent-accent" checked={startNow === now} onChange={() => setStartNow(now)} />
                    {now ? 'Start learning now' : 'First review tomorrow'}
                  </label>
                ))}
              </fieldset>
            </details>
          </>
        )}
        <div className="flex flex-wrap gap-2 justify-end">
          {range > 1 ? (
            <Button variant="secondary" className="min-h-12" onClick={() => saveSeparately(draft)}>Save separately ({range})</Button>
          ) : null}
          <Button className="min-h-12" onClick={() => save([draft])}>{range > 1 ? 'Save together' : 'Save passage'}</Button>
        </div>
      </article>
    );
  };

  return (
    <div className="text-primary space-y-4 [overflow-wrap:anywhere]">
      {!preset && (
        <div className="flex flex-wrap gap-2" role="group" aria-label="Save method">
          {tabs.map(({ id, label, icon: Icon }) => (
            <button type="button" key={id} aria-pressed={tab === id}
              onClick={() => { if (tab !== id) { resetResults(); setTab(id); } }}
              className={'inline-flex gap-1 items-center justify-center text-sm font-medium rounded-xl px-2.5 py-2 min-h-[48px] border ' +
                (tab === id ? 'bg-[var(--primary-container)] text-[var(--on-primary-container)] border-transparent' : 'border-card-border hover:bg-card-hover')}>
              <Icon size={17} className="shrink-0" aria-hidden />{label}
            </button>
          ))}
        </div>
      )}
      {error && <p role="alert" className="text-sm text-danger leading-relaxed">{error}</p>}
      {busy && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl p-3 bg-card-elevated">
          <p role="status" className="text-sm">{busy}</p>
          <Button variant="ghost" className="min-h-12" onClick={resetResults}>Cancel</Button>
        </div>
      )}
      {report ? (
        <div className="space-y-3">
          <h3 className="text-lg font-semibold">{report.pack.title}</h3>
          <p role="status">{report.inserted} new · {report.linked} linked · {report.unchanged} already saved · {report.missing.length} unavailable</p>
          {report.missing.length > 0 && (
            <>
              <p className="text-secondary text-sm">Some passages could not be loaded in full. Existing passages and progress were kept.</p>
              <details>
                <summary className="py-3 cursor-pointer text-accent text-sm font-semibold">Show unavailable passages</summary>
                <ul className="max-h-48 overflow-auto">{report.missing.map(entry => (
                  <li key={entry.id}>{visibleRef({ ...entry, translation })}</li>
                ))}</ul>
              </details>
            </>
          )}
          <div className="flex flex-wrap gap-2 justify-end">
            {report.missing.length > 0 && <Button variant="secondary" className="min-h-12"
              onClick={() => importPack(report.pack, report)}>Retry missing passages</Button>}
            <Button className="min-h-12" onClick={onVerseAdded}>Done</Button>
          </div>
        </div>
      ) : (
        <fieldset className="grid min-w-0 gap-4" disabled={!!busy}>
          {preset ? (
            passage(preset)
          ) : tab === 'search' ? (
            <>
              <form className="grid gap-3" onSubmit={e => { e.preventDefault(); search(query); }}>
                <Input label="Search Scripture" className="min-h-[48px]!" type="search" enterKeyHint="search"
                  placeholder="Jn 3, Psalm 32:1-2 or words" value={query}
                  onChange={e => { setQuery(e.target.value); setError(''); setResults([]); }} />
                <div className="flex flex-wrap items-end gap-3 [&_label]:flex-[1_1_10rem]">
                  {editionChoice}
                  <Button type="submit" className="gap-2 min-h-12" disabled={!query.trim()}>
                    <Search size={18} aria-hidden />Search
                  </Button>
                </div>
              </form>
              {destination}
              {results.length > 0 ? (
                <section>
                  {results.length > 1 && (
                    <div className="flex flex-wrap items-center justify-between border-b border-card-border pb-2">
                      <p role="status" className="text-sm text-secondary">{passageCount(results.length)} · {edition}</p>
                      <button type="button" className={textAction} onClick={() => save(results)}>Save all ({results.length})</button>
                    </div>
                  )}
                  {results.map((item, i) => <div key={item.ref + i}>{passage(item)}</div>)}
                </section>
              ) : (
                <details>
                  <summary className="py-3 text-sm font-semibold text-accent cursor-pointer">Try a suggested passage</summary>
                  {suggestions.map(([label, ref]) => (
                    <button key={ref} type="button" onClick={() => search(ref)} className="w-full text-left min-h-12 border-b border-card-border py-2">
                      {label} <span className="text-sm text-secondary">· {visibleRef({ ref, translation })}</span>
                    </button>
                  ))}
                </details>
              )}
            </>
          ) : tab === 'manual' ? (
            <form className="grid min-w-0 gap-3" onSubmit={event => { event.preventDefault(); manualSave(); }}>
              <button type="button" className={textAction + ' justify-self-start'} onClick={() => { setPicker(!picker); setError(''); }}>
                {picker ? 'Type a reference' : 'Choose book and verse'}
              </button>
              {picker ? (
                <>
                  <label className="grid gap-1.5 min-w-0 text-sm font-medium text-secondary">Book
                    <select className={selectStyle} value={book.id} onChange={e => {
                      setBook(BOOKS.find(b => b.id === e.target.value) || BOOKS[0]);
                      setChapter('1'); setStart('1'); setEnd('');
                    }}>
                      {BOOKS.map(b => <option key={b.id} value={b.id}>{getBookName(b.id, b.name, translation)}</option>)}
                    </select>
                  </label>
                  <div className="grid gap-3 grid-cols-[repeat(auto-fit,minmax(min(100%,6rem),1fr))]">
                    <Input className="min-h-[48px]!" label="Chapter" type="number" min={1} max={book.chapters} required
                      value={chapter} onChange={e => setChapter(e.target.value)} />
                    <Input className="min-h-[48px]!" label="Verse" type="number" min={1} required
                      value={start} onChange={e => setStart(e.target.value)} />
                    <Input className="min-h-[48px]!" label="End (optional)" type="number" min={Number(start) || 1}
                      value={end} onChange={e => setEnd(e.target.value)} />
                  </div>
                </>
              ) : (
                <>
                  <Input label="Reference" className="min-h-[48px]!" placeholder="e.g. John 3:16" value={manualRef} required
                    onChange={e => setManualRef(e.target.value)} />
                  <label className="flex gap-2 items-center text-sm min-h-12">
                    <input type="checkbox" className="size-5 accent-accent" checked={custom}
                      onChange={e => setCustom(e.target.checked)} />
                    Use my own text
                  </label>
                </>
              )}
              {custom && !picker ? (
                <>
                  <Input label="Translation" className="min-h-[48px]!" placeholder={translation} value={customVersion}
                    onChange={e => setCustomVersion(e.target.value)} />
                  <label className="grid gap-2 text-sm text-secondary">Passage text
                    <textarea className={selectStyle + ' min-h-32!'} style={scriptureStyle(state.settings)} required value={customText}
                      onChange={event => setCustomText(event.target.value)} />
                  </label>
                </>
              ) : editionChoice}
              {destination}
              <Button type="submit" className="min-h-12" disabled={!picker && !manualRef.trim()}>Save passage</Button>
            </form>
          ) : (
            <>
              <div>
                <h3 className="font-semibold">Curated collections</h3>
                <p className="text-sm text-secondary">Add a collection of passages to Saved.</p>
              </div>
              {editionChoice}
              {destination}
              {packs.map(pack => (
                <article key={pack.name} className="p-4 rounded-2xl bg-card-elevated space-y-2">
                  <h3 className="font-semibold">{pack.title}</h3>
                  <p className="text-secondary text-sm">{pack.description}</p>
                  <button type="button" className={textAction} onClick={() => importPack(pack)}>{pack.action}</button>
                </article>
              ))}
              <button className={textAction} type="button" onClick={() => {
                onVerseAdded();
                navigate('/guides?tab=guides');
              }}>View collections in Guides</button>
            </>
          )}
        </fieldset>
      )}
      {choosing && <ChooseCollections selected={selectedIds} onClose={() => setChoosing(false)}
        onApply={ids => { setTopicIds(ids); setChoosing(false); }} />}
      {managing && <ManageTopicsModal onClose={() => setManaging(false)} />}
    </div>
  );
}
