import { useMemo, useState } from 'react';
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { BookmarkPlus, ChevronRight, CircleMinus, Folder, Plus, Search, SlidersHorizontal, Trash2 } from 'lucide-react';
import { useApp } from '../context/AppContext';
import { useToast } from '../context/ToastContext';
import type { Verse } from '../types/models';
import { isDue } from '../utils/sm2';
import { useNow } from '../utils/useNow';
import { parseVerseRef } from '../utils/verseText';
import { Button } from '../components/ui/Button';
import { Modal } from '../components/ui/Modal';
import { ConfirmDialog } from '../components/ui/ConfirmDialog';
import { ManageTopicsModal } from '../components/dashboard/ManageTopicsModal';
import { RemoveCollection } from '../components/dashboard/CollectionControls';
import { VerseDetailModal } from '../components/dashboard/VerseDetailModal';
import { editionLabel, GENERAL_ID, passageCount, savedCollections, visibleRef } from '../components/dashboard/passages';
import { AddVerseSheet } from '../components/layout/AddVerseSheet';
import { scriptureStyle } from '../components/guides/scriptureStyle';

function CollectionCover({ verse }: { verse?: Verse }) {
  const id = verse && parseVerseRef(verse.ref)?.bookId;
  const [broken, setBroken] = useState<string>();
  return (
    <span className="size-[56px] shrink-0 rounded-[12px] overflow-hidden grid place-items-center bg-[var(--primary-container)] text-[var(--on-primary-container)]">
      {id && id !== broken ? (
        <img className="size-full object-cover" loading="lazy" src={import.meta.env.BASE_URL + 'books/' + id + '.png'}
          alt="" onError={() => setBroken(id)} />
      ) : <Folder aria-hidden size={22} />}
    </span>
  );
}

function PassageRow({ verse, onOpen, onRemove }: { verse: Verse; onOpen: () => void; onRemove?: () => void }) {
  const { state } = useApp();
  const ref = visibleRef(verse);
  const preview = verse.text?.replace(/<[^>]+>/g, '').replace(/&nbsp;|\s+/g, ' ').trim();
  return (
    <li className="flex items-center border-b border-card-border">
      <button type="button" className="flex flex-1 min-w-0 min-h-16 py-3 items-center gap-3 text-left hover:bg-card-hover"
        onClick={onOpen}>
        <span className="min-w-0 flex-1 space-y-1 [overflow-wrap:anywhere]">
          <span className="block font-semibold text-primary">{ref}</span>
          <span className="block font-medium text-sm text-accent">{editionLabel(verse.translation)}</span>
          <span className="line-clamp-2 text-secondary" style={scriptureStyle(state.settings)}>{state.settings.recallMasking ? 'Open to read the passage' : preview || 'Text unavailable in this edition'}</span>
        </span>
        {!onRemove && <ChevronRight aria-hidden className="text-secondary shrink-0" size={22} />}
      </button>
      {onRemove && (
        <Button variant="ghost" size="icon" className="size-12 ml-1 shrink-0" onClick={onRemove}
          aria-label={'Remove ' + ref + ' from collection'}>
          <CircleMinus size={22} aria-hidden />
        </Button>
      )}
    </li>
  );
}

export function Saved() {
  const { state, dispatch } = useApp();
  const { showToast } = useToast();
  useNow(); // Re-render every minute and on resume. Newly saved passages are due immediately.
  const navigate = useNavigate();
  const location = useLocation();
  const [params, setParams] = useSearchParams();
  const [removing, setRemoving] = useState(false);
  const [unfile, setUnfile] = useState<Verse | null>(null);
  const [adding, setAdding] = useState(false);
  const collections = useMemo(() => savedCollections(state.topics || [], state.verses), [state.topics, state.verses]);
  const collection = collections.find(c => c.id === params.get('topic'));
  const search = params.get('search')?.trim() || '';
  const matches = useMemo(() => {
    if (!search) return state.verses;
    const query = search.toLowerCase();
    return state.verses.filter(v => [v.ref, visibleRef(v), v.text, v.keyword]
      .some(value => value?.toLowerCase().includes(query)));
  }, [search, state.verses]);
  const current = collection?.verses || matches;
  const index = current.findIndex(v => v.id === params.get('passage'));
  // Editing collection membership must not dismiss the passage mid-edit.
  const selected = current[index] || state.verses.find(v => v.id === params.get('passage'));
  const canRemove = collection && collection.id !== GENERAL_ID;

  // Keep the passage and collection in history so Back from a chapter or practice
  // returns to the exact sheet. Direct links have no parent entry to pop.
  function open(key: string, value: string, replace = false) {
    const next = new URLSearchParams(params);
    next.set(key, value);
    if (key === 'topic') next.delete('manage');
    setParams(next, { replace, state: { savedSheet: key } });
  }

  function close(key: string) {
    if (location.state?.savedSheet === key) {
      navigate(-1);
    } else {
      const next = new URLSearchParams(params);
      next.delete(key);
      setParams(next, { replace: true });
    }
  }

  return (
    <div className="w-full max-w-[720px] mx-auto pt-3 pb-6 text-primary">
      <header className="flex items-center gap-1 mb-4">
        <h1 className="flex-1 min-w-0 destination-title">Saved</h1>
        <Button variant="ghost" size="icon" className="size-[48px] shrink-0" aria-label="Search Scripture"
          onClick={() => navigate('/lookup', { state: { returnTo: '/saved', popOnReturn: true } })}>
          <Search size={24} aria-hidden />
        </Button>
        <Button variant="ghost" size="icon" className="size-[48px] shrink-0" aria-label="Manage collections" onClick={() => open('manage', 'true')}>
          <SlidersHorizontal size={23} aria-hidden />
        </Button>
      </header>
      <Button className="w-full min-h-[52px] rounded-full! gap-2" onClick={() => setAdding(true)}>
        <BookmarkPlus size={20} className="shrink-0" aria-hidden />Save a passage
      </Button>
      {state.verses.length === 0 && (
        <section className="mt-6 space-y-1">
          <h2 className="text-[1.375rem] leading-snug font-heading">Keep a verse close</h2>
          <p className="text-secondary">Save a passage to practice later. Collections are optional.</p>
        </section>
      )}
      <section className="mt-5">
        <div className="flex items-center justify-between flex-wrap">
          <h2 className="text-[1.375rem] leading-snug font-heading">Collections</h2>
          <button type="button" className="min-h-12 inline-flex gap-1 items-center text-accent text-sm font-semibold px-2"
            aria-label="New collection" onClick={() => open('manage', 'true')}>
            <Plus size={18} aria-hidden />New
          </button>
        </div>
        <ul>
          {collections.map(c => (
            <li key={c.id} className="border-b border-card-border">
              <button type="button" className="flex items-center w-full gap-[14px] py-3 text-left hover:bg-card-hover"
                onClick={() => open('topic', c.id)}>
                <CollectionCover verse={c.verses[0]} />
                <span className="min-w-0 flex-1 [overflow-wrap:anywhere]">
                  <span className="block font-semibold">{c.name}</span>
                  <span className="block text-sm text-secondary">{passageCount(c.verses.length)}</span>
                </span>
                <ChevronRight size={22} aria-hidden className="text-secondary shrink-0" />
              </button>
            </li>
          ))}
        </ul>
      </section>
      {(state.verses.length > 0 || search) && (
        <section className="mt-6">
          <div className="flex gap-2 items-center justify-between mb-2">
            <h2 className="text-[1.375rem] leading-snug font-heading [overflow-wrap:anywhere]">
              {search ? 'Saved passages for “' + search.replace(/:$/, '') + '”' : 'All passages'}
            </h2>
            <span className="text-secondary text-sm">{matches.length}</span>
          </div>
          {search && (
            <button className="text-sm min-h-12 text-accent font-semibold" onClick={() => close('search')}>Show all passages</button>
          )}
          <ul>
            {matches.map(v => <PassageRow key={v.id} verse={v} onOpen={() => open('passage', v.id)} />)}
          </ul>
        </section>
      )}
      {params.get('manage') === 'true' && (
        <ManageTopicsModal onClose={() => close('manage')} onOpen={id => open('topic', id, true)} />
      )}
      {collection && (
        <Modal isOpen title={collection.name} variant="sheet" size="lg" onClose={() => close('topic')}>
          <div className="px-5 pb-6">
            <div className="flex items-center justify-between gap-3 pt-2">
              <p className="text-secondary text-sm">
                {passageCount(current.length)} · {current.filter(v => isDue(v.sm2)).length} due
              </p>
              {canRemove && (
                <Button variant="ghost" size="icon" className="size-12 shrink-0" aria-label="Remove collection"
                  onClick={() => setRemoving(true)}><Trash2 size={20} aria-hidden /></Button>
              )}
            </div>
            <div className="flex flex-wrap gap-2 py-3 border-b border-card-border">
              <Button className="min-h-12" disabled={!current.length}
                onClick={() => navigate('/practice?mode=free&topic=' + encodeURIComponent(collection.id))}>Practice</Button>
              <Button className="min-h-12" variant="secondary" onClick={() => setAdding(true)}>Add verses</Button>
            </div>
            {current.length === 0 && <p className="py-6 text-secondary">No verses in this collection yet.</p>}
            <ul>
              {current.map(v => (
                <PassageRow key={v.id} verse={v} onOpen={() => open('passage', v.id)}
                  onRemove={canRemove && v.topicIds?.includes(collection.id) &&
                    (collection.name.trim().toLowerCase() !== 'general' || v.topicIds.length > 1)
                    ? () => setUnfile(v) : undefined} />
              ))}
            </ul>
          </div>
          {removing && <RemoveCollection topic={collection} onClose={() => setRemoving(false)}
            onRemoved={() => { setRemoving(false); close('topic'); }} />}
          {unfile && (
            <ConfirmDialog isOpen title={'Remove ' + visibleRef(unfile) + ' from ' + collection.name + '?'}
              description="This passage and its review history will stay in Saved." tone="primary"
              confirmLabel="Remove from collection" onCancel={() => setUnfile(null)}
              onConfirm={() => {
                dispatch({ type: 'TOGGLE_VERSE_TOPIC', payload: { verseId: unfile.id, topicId: collection.id } });
                setUnfile(null);
              }} />
          )}
        </Modal>
      )}
      <AddVerseSheet isOpen={adding} onClose={() => setAdding(false)} initialTopicId={canRemove ? collection.id : undefined} />
      {selected && (
        <VerseDetailModal key={selected.id} verse={selected} isOpen onClose={() => close('passage')}
          onNext={index >= 0 && index + 1 < current.length ? () => open('passage', current[index + 1].id, true) : undefined}
          onPrev={index > 0 ? () => open('passage', current[index - 1].id, true) : undefined}
          onPractice={() => navigate('/practice?id=' + encodeURIComponent(selected.id))}
          onDelete={() => {
            dispatch({ type: 'DELETE_VERSE', payload: selected.id });
            close('passage');
            showToast('Deleted ' + visibleRef(selected), 'info', {
              label: 'Undo', onClick: () => dispatch({ type: 'ADD_VERSE', payload: selected }),
            });
          }} />
      )}
    </div>
  );
}
