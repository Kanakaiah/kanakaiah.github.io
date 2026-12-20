import { useState } from 'react';
import { Pencil, Trash2 } from 'lucide-react';
import { useApp } from '../../context/AppContext';
import { useToast } from '../../context/ToastContext';
import { Modal } from '../ui/Modal';
import { Button } from '../ui/Button';
import { Input } from '../ui/Input';
import { CollectionCreator, RemoveCollection } from './CollectionControls';
import { matchingCollection } from './passages';

interface ManageTopicsModalProps {
  onClose: () => void;
  onOpen?: (id: string) => void;
}

export function ManageTopicsModal({ onClose, onOpen }: ManageTopicsModalProps) {
  const { state, dispatch } = useApp();
  const { showToast } = useToast();
  const topics = state.topics || [];
  const [editing, setEditing] = useState<{ id: string; name: string } | null>(null);
  const [pendingId, setPendingId] = useState<string | null>(null);
  const pending = topics.find(topic => topic.id === pendingId);
  const duplicate = editing && matchingCollection(topics.filter(topic => topic.id !== editing.id), editing.name);

  return (
    <Modal isOpen onClose={onClose} variant="sheet" title="Manage collections" zIndexClass="z-[80]">
      <div className="px-5 py-4 space-y-3">
        <CollectionCreator onOpen={onOpen} />
        {!topics.length && (
          <p className="py-5 text-secondary">No collections yet. Create one to organize your passages.</p>
        )}
        <ul className="divide-y divide-card-border">
          {topics.map(topic => (
            <li key={topic.id} className="py-1">
              {editing?.id === topic.id ? (
                <form className="grid gap-2 py-2" onSubmit={e => {
                  e.preventDefault();
                  if (!editing.name.trim() || duplicate) return;
                  dispatch({ type: 'RENAME_TOPIC', payload: { id: topic.id, name: editing.name.trim() } });
                  setEditing(null);
                  showToast('Collection renamed', 'success');
                }}>
                  <Input autoFocus label="Collection name" className="min-h-[48px]!" value={editing.name}
                    onChange={e => setEditing({ ...editing, name: e.target.value })}
                    error={duplicate ? 'A collection with this name already exists.' : undefined} />
                  <div className="flex flex-wrap justify-end gap-2">
                    <Button variant="ghost" className="min-h-12" onClick={() => setEditing(null)}>Cancel</Button>
                    <Button type="submit" className="min-h-12" disabled={!editing.name.trim() || !!duplicate}>Save</Button>
                  </div>
                </form>
              ) : (
                <div className="flex items-center">
                  <span className="min-w-0 flex-1 [overflow-wrap:anywhere]">{topic.name}</span>
                  <Button variant="ghost" size="icon" className="size-12 shrink-0" aria-label={'Edit ' + topic.name}
                    onClick={() => setEditing({ id: topic.id, name: topic.name })}>
                    <Pencil size={20} aria-hidden />
                  </Button>
                  <Button variant="ghost" size="icon" className="size-12 shrink-0" aria-label={'Remove ' + topic.name}
                    onClick={() => setPendingId(topic.id)}>
                    <Trash2 size={20} aria-hidden />
                  </Button>
                </div>
              )}
            </li>
          ))}
        </ul>
      </div>
      {pending && (
        <RemoveCollection topic={pending} onClose={() => setPendingId(null)} onRemoved={() => setPendingId(null)} allowPermanent />
      )}
    </Modal>
  );
}
