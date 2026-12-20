import { Modal } from '../ui/Modal';
import { AddVerse, type PassageDraft } from '../../screens/AddVerse';

interface AddVerseSheetProps {
  isOpen: boolean;
  onClose: () => void;
  initialTopicId?: string;
  preset?: PassageDraft;
}

export function AddVerseSheet({ isOpen, onClose, initialTopicId, preset }: AddVerseSheetProps) {
  return (
    <Modal isOpen={isOpen} onClose={onClose} variant="sheet" size="lg" title="Save a passage" zIndexClass="z-[75]">
      <div className="px-5 pt-4 pb-6">
        <AddVerse onVerseAdded={onClose} initialTopicId={initialTopicId} preset={preset} />
      </div>
    </Modal>
  );
}
