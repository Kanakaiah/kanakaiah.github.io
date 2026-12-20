import { useState } from 'react';
import { Check, Plus } from 'lucide-react';
import { useApp } from '../../context/AppContext';
import { useToast } from '../../context/ToastContext';
import { matchingCollection, passageCount, visibleRef } from './passages';
import { Button } from '../ui/Button';
import { Input } from '../ui/Input';
import { Modal } from '../ui/Modal';

interface CreatorProps {
  onChoose?: (id: string) => void;
  onOpen?: (id: string) => void;
  onCancel?: () => void;
  onNameChange?: (value: string) => void;
}

export function CollectionCreator({ onChoose, onOpen, onCancel, onNameChange }: CreatorProps) {
  const { state, dispatch } = useApp();
  const { showToast } = useToast();
  const [name, setName] = useState('');
  const match = matchingCollection(state.topics || [], name);

  function update(value: string) {
    setName(value);
    onNameChange?.(value);
  }

  return (
    <form className="grid gap-2" onSubmit={event => {
      event.preventDefault();
      if (!name.trim() || match) return;
      const id = crypto.randomUUID();
      dispatch({ type: 'ADD_TOPIC', payload: { id, name: name.trim() } });
      showToast('Created “' + name.trim() + '”', 'success');
      update('');
      onChoose?.(id);
    }}>
      <Input label="New collection name" value={name} onChange={e => update(e.target.value)}
        className="min-h-[48px]!" error={match ? 'A collection with this name already exists.' : undefined} />
      <div className="flex items-center justify-end gap-2 flex-wrap">
        {onCancel && <Button variant="ghost" onClick={onCancel}>Cancel</Button>}
        {match && (onChoose || onOpen) ? (
          <Button variant="secondary" className="gap-2 min-h-12 max-w-full" onClick={() => {
            update('');
            onChoose?.(match.id);
            onOpen?.(match.id);
          }}>
            <span className="[overflow-wrap:anywhere]">{onChoose ? 'Use ' : 'Open '}{match.name}</span>
          </Button>
        ) : (
          <Button variant="ghost" type="submit" className="gap-2 text-accent min-h-12" disabled={!name.trim() || !!match}>
            <Plus size={18} aria-hidden />Add collection
          </Button>
        )}
      </div>
    </form>
  );
}

export function ChooseCollections({ selected, onApply, onClose }: {
  selected: string[]; onApply: (ids: string[]) => void; onClose: () => void;
}) {
  const { state } = useApp();
  const [ids, setIds] = useState(selected);
  const [pendingName, setPendingName] = useState('');
  return (
    <Modal isOpen title="Choose collections" onClose={onClose} size="sm" zIndexClass="z-[85]">
      <div className="p-5 space-y-4">
        <p className="text-secondary text-sm">Every passage is available in Saved.</p>
        <div>
          {state.topics?.map(topic => (
            <label key={topic.id} className="min-h-12 py-2 flex items-center gap-3 cursor-pointer">
              <input type="checkbox" className="size-5 shrink-0 accent-accent" checked={ids.includes(topic.id)}
                onChange={e => setIds(e.target.checked ? [...ids, topic.id] : ids.filter(id => id !== topic.id))} />
              <span className="[overflow-wrap:anywhere]">{topic.name}</span>
            </label>
          ))}
        </div>
        <CollectionCreator onNameChange={setPendingName} onChoose={id => setIds(old => [...new Set([...old, id])])} />
        <div className="flex flex-wrap justify-end gap-2">
          <Button variant="ghost" className="min-h-12" onClick={onClose}>Cancel</Button>
          <Button disabled={!!pendingName.trim()} className="min-h-12 gap-2" onClick={() => onApply(ids)}>
            <Check size={18} aria-hidden />Done
          </Button>
        </div>
      </div>
    </Modal>
  );
}

export function RemoveCollection({ topic, onClose, onRemoved, allowPermanent = false }: {
  topic: { id: string; name: string }; onClose: () => void; onRemoved: () => void; allowPermanent?: boolean;
}) {
  const { state, dispatch } = useApp();
  const { showToast } = useToast();
  // Capture the list before the final confirmation so later additions can't be deleted unseen.
  const [confirmed, setConfirmed] = useState<string[] | null>(null);
  const exclusive = state.verses.filter(v => v.topicIds?.length === 1 && v.topicIds[0] === topic.id &&
    (!confirmed || confirmed.includes(v.id)));
  const permanent = confirmed && exclusive.length > 0;
  const count = passageCount(exclusive.length);
  return (
    <Modal isOpen onClose={onClose} role="alertdialog" size="sm" zIndexClass="z-[90]"
      title={permanent ? 'Delete ' + count + ' permanently?' : 'Remove collection?'}>
      <div className="p-5 space-y-4">
        <p className="font-semibold [overflow-wrap:anywhere]">{topic.name}</p>
        {permanent ? (
          <>
            <p className="text-secondary">This deletes the passages below and their review progress. Shared passages stay in Saved. This cannot be undone.</p>
            <ul className="divide-y divide-card-border">
              {exclusive.map(v => (
                <li key={v.id} className="py-2">
                  {visibleRef(v)} · {v.translation}
                  <p className="text-secondary text-sm">{v.attempts} practice {v.attempts === 1 ? 'attempt' : 'attempts'}</p>
                </li>
              ))}
            </ul>
          </>
        ) : (
          <>
            <p className="text-secondary">All passages and their review history will stay in Saved.</p>
            {allowPermanent && exclusive.length > 0 && (
              <Button variant="ghost" className="text-danger min-h-12" onClick={() => setConfirmed(exclusive.map(v => v.id))}>
                Other deletion options
              </Button>
            )}
          </>
        )}
        <div className="flex flex-wrap justify-end gap-2">
          <Button variant="ghost" className="min-h-12" onClick={onClose}>Cancel</Button>
          <Button variant={permanent ? 'danger' : 'primary'} className="min-h-12" onClick={() => {
            dispatch({ type: 'DELETE_TOPIC', payload: topic.id, deletePassageIds: permanent ? exclusive.map(v => v.id) : undefined });
            showToast('Removed “' + topic.name + '”', 'info');
            onRemoved();
          }}>
            {permanent ? 'Delete ' + count + ' and collection' : 'Remove collection only'}
          </Button>
        </div>
      </div>
    </Modal>
  );
}
