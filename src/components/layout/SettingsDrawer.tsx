import React, { useEffect, useRef, useState } from 'react';
import { Download, Upload, Trash2, Palette, Type, Brain, EyeOff, Volume2, AlertTriangle, BookOpen, Layers, Flame } from 'lucide-react';
import { useApp } from '../../context/AppContext';
import { useToast } from '../../context/ToastContext';
import type { AppState } from '../../types/models';
import { parseWebBackup, replaceWebProfile } from '../../utils/backup';
import { Card } from '../ui/Card';
import { Button } from '../ui/Button';
import { CustomSelect } from '../ui/CustomSelect';
import { Modal } from '../ui/Modal';
import { Switch } from '../ui/Switch';
import { activePreset, READING_PRESET_LABELS, READING_PRESETS } from '../../data/readingPresets';
import { TRANSLATION_OPTIONS } from '../../data/bibleMap';

const THEME_OPTIONS = [
  { value: 'black', label: 'Midnight', swatch: '#101c20' },
  { value: 'dark', label: 'Walnut', swatch: '#281f1b' },
  { value: 'sepia', label: 'Sepia', swatch: '#f7eed9' },
  { value: 'white', label: 'Paper', swatch: '#fafaf5' },
];

const FONT_SIZE_OPTIONS = [
  { value: '0.85', label: 'Small' },
  { value: '1', label: 'Normal / System Match' },
  { value: '1.15', label: 'Large' },
  { value: '1.3', label: 'Extra Large' },
];

const ANCHOR_REVEAL_OPTIONS = [
  { value: 'tap', label: 'Tap to reveal (default)' },
  { value: 'always', label: 'Always show' },
  { value: 'never', label: 'Never show inline' },
];

const DAILY_CHAPTER_TARGET_OPTIONS = Array.from({ length: 10 }, (_, i) => {
  const n = i + 1;
  return { value: String(n), label: `${n} chapter${n === 1 ? '' : 's'} / day` };
});

interface SettingsDrawerProps {
  isOpen: boolean;
  showBackup?: boolean;
  onClose: () => void;
}

const READING_TOGGLES: { key: 'showSectionHeadings' | 'showVerseNumbers' | 'showParagraphMarks' | 'showCrossRefMarkers'; label: string }[] = [
  { key: 'showSectionHeadings', label: 'Section headings' },
  { key: 'showVerseNumbers', label: 'Verse numbers' },
  { key: 'showParagraphMarks', label: 'Paragraph marks' },
  { key: 'showCrossRefMarkers', label: 'Cross-reference marks' },
];

export const SettingsDrawer: React.FC<SettingsDrawerProps> = ({ isOpen, onClose, showBackup }) => {
  const { state, dispatch } = useApp();
  const currentPreset = activePreset(state.settings);
  const { showToast } = useToast();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);

  const backupSection = useRef<HTMLElement>(null);
  const [pendingBackup, setPendingBackup] = useState<AppState | null>(null);
  const [backupError, setBackupError] = useState('');
  useEffect(() => {
    if (showBackup && isOpen) {
      backupSection.current?.focus({ preventScroll: true });
      backupSection.current?.scrollIntoView({ block: 'start' });
    }
  }, [showBackup, isOpen]);

  const handleToggle = (key: keyof typeof state.settings) => {
    dispatch({
      type: 'UPDATE_SETTINGS',
      payload: { [key]: !state.settings[key] }
    });
  };

  const handleBackup = () => {
    const dataStr = JSON.stringify(state, null, 2);
    const blob = new Blob([dataStr], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `remora_backup_${new Date().toISOString().slice(0, 10)}.json`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
    showToast('Backup download started', 'success');
  };

  const handleRestore = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    setBackupError('');
    setShowDeleteConfirm(false);
    const reader = new FileReader();
    reader.onload = (event) => {
      try {
        setPendingBackup(parseWebBackup(event.target?.result as string));
      } catch (error) {
        setBackupError(error instanceof Error && !(error instanceof SyntaxError)
          ? error.message : 'This file is not valid JSON. Choose a Remora web backup.');
      }
    };
    reader.onerror = () => setBackupError('Could not read this file. Please choose it again.');
    reader.readAsText(file);
    if (fileInputRef.current) fileInputRef.current.value = '';
  };

  const confirmReplacement = (backup: AppState | null) => {
    try {
      replaceWebProfile(dispatch, backup);
    } catch {
      showToast('Could not update browser storage. Your current data is unchanged.', 'error');
      return;
    }
    onClose();
    showToast(backup ? 'Backup restored' : 'Saved data cleared', 'success');
  };

  return (
    <Modal isOpen={isOpen} onClose={onClose} variant="drawer" title="Settings">
      <div className="settings-panel flex-1 overflow-y-auto p-4">
        <div className="flex flex-col gap-8 pb-8">

            <section className="flex flex-col gap-4 relative z-30">
              <div className="flex items-center gap-2 px-1">
                <div className="w-5 h-5 rounded-md bg-accent/15 flex items-center justify-center">
                  <Palette className="w-3 h-3 text-accent" />
                </div>
                <h2 className="text-lg font-medium text-accent">Appearance</h2>
              </div>
              <Card className="p-1 overflow-visible">
                <div className="flex flex-col divide-y divide-card-border">
                  <div className="p-4 flex flex-col gap-3">
                    <div>
                      <h3 className="font-bold text-primary">Theme</h3>
                      <p className="text-xs text-secondary">Choose your preferred color scheme</p>
                    </div>
                    <div className="palette-choices grid gap-2">
                      {THEME_OPTIONS.map(t => (
                        <button
                          key={t.value}
                          onClick={() => dispatch({ type: 'SET_THEME', payload: t.value })}
                          className={`flex flex-col items-center gap-1.5 p-2 rounded-md transition-colors ${
                            state.theme === t.value
                              ? 'bg-accent/15 ring-2 ring-accent'
                              : 'hover:bg-card-hover'
                          }`}
                          aria-pressed={state.theme === t.value}
                          aria-label={`Switch to ${t.label} theme`}
                        >
                          <div
                            className={`w-8 h-8 rounded-full border-2 ${
                              state.theme === t.value ? 'border-accent' : 'border-card-border'
                            }`}
                            style={{ backgroundColor: t.swatch }}
                          />
                          <span className="text-xs font-medium text-secondary leading-tight text-center">{t.label}</span>
                        </button>
                      ))}
                    </div>
                  </div>
                </div>
              </Card>
            </section>

            {/* Practice & Reading Section */}
            <section className="flex flex-col gap-4 relative z-20">
              <div className="flex items-center gap-2 px-1">
                <div className="w-5 h-5 rounded-md bg-accent/15 flex items-center justify-center">
                  <Brain className="w-3 h-3 text-accent" />
                </div>
                <h2 className="text-lg font-medium text-accent">Practice and reading</h2>
              </div>
              <Card className="p-1 overflow-visible">
                <div className="flex flex-col divide-y divide-card-border">

                  <div onClick={() => handleToggle('ttsEnabled')} className="p-4 flex items-center justify-between gap-3 cursor-pointer hover:bg-card-hover transition-colors rounded-t-2xl">
                    <div className="flex items-center gap-3 min-w-0">
                      <div className="w-9 h-9 rounded-full bg-info-soft text-info flex items-center justify-center shrink-0">
                        <Volume2 className="w-4 h-4" />
                      </div>
                      <div>
                        <h3 className="font-bold text-primary text-sm">Text-to-Speech</h3>
                        <p className="text-xs text-secondary">Saved preference. To hear a passage, open Listen in Practice and press Play.</p>
                      </div>
                    </div>
                    <Switch
                      checked={Boolean(state.settings.ttsEnabled)}
                      onChange={() => handleToggle('ttsEnabled')}
                      ariaLabel="Text-to-Speech"
                    />
                  </div>

                  <div onClick={() => handleToggle('recallMasking')} className="p-4 flex items-center justify-between gap-3 cursor-pointer hover:bg-card-hover transition-colors">
                    <div className="flex items-center gap-3 min-w-0">
                      <div className="w-9 h-9 rounded-full bg-success-soft text-success flex items-center justify-center shrink-0">
                        <EyeOff className="w-4 h-4" />
                      </div>
                      <div>
                        <h3 className="font-bold text-primary text-sm">Recall Masking</h3>
                        <p className="text-xs text-secondary">Hide passage previews in Saved until you open them.</p>
                      </div>
                    </div>
                    <Switch
                      checked={Boolean(state.settings.recallMasking)}
                      onChange={() => handleToggle('recallMasking')}
                      ariaLabel="Recall Masking"
                    />
                  </div>

                  <div onClick={() => handleToggle('bionicReading')} className="p-4 flex items-center justify-between gap-3 cursor-pointer hover:bg-card-hover transition-colors">
                    <div className="flex items-center gap-3 min-w-0">
                      <div className="w-9 h-9 rounded-full bg-accent/15 text-accent flex items-center justify-center shrink-0">
                        <Type className="w-4 h-4" />
                      </div>
                      <div>
                        <h3 className="font-bold text-primary text-sm">Bionic Reading</h3>
                        <p className="text-xs text-secondary">Bold first letters to read faster</p>
                      </div>
                    </div>
                    <Switch
                      checked={Boolean(state.settings.bionicReading)}
                      onChange={() => handleToggle('bionicReading')}
                      ariaLabel="Bionic Reading"
                    />
                  </div>

                  {/* Reader apparatus. Presets are the common cases in one tap; the
                      toggles below are the same three settings individually, so changing
                      one simply reads as "Custom". */}
                  <div className="p-4 flex flex-col gap-3 border-t border-card-border">
                    <div>
                      <h3 className="font-bold text-primary text-sm">Chapter Display</h3>
                      <p className="text-xs text-secondary">How much the reader shows alongside the text</p>
                    </div>
                    <div className="grid grid-cols-2 gap-1 p-1 rounded-xl bg-card-elevated border border-card-border">
                      {(['study', 'reading', 'clean', 'custom'] as const).map(preset => {
                        const isActive = currentPreset === preset;
                        const isCustom = preset === 'custom';
                        return (
                          <button
                            key={preset}
                            type="button"
                            disabled={isCustom}
                            onClick={() => !isCustom && dispatch({ type: 'UPDATE_SETTINGS', payload: READING_PRESETS[preset] })}
                            className={`min-h-[48px] py-1.5 rounded-lg text-xs font-bold transition-colors ${
                              isActive ? 'bg-accent text-on-accent' : isCustom ? 'text-muted' : 'text-secondary hover:bg-card-hover'
                            }`}
                          >
                            {READING_PRESET_LABELS[preset]}
                          </button>
                        );
                      })}
                    </div>
                    <div className="flex flex-col">
                      {READING_TOGGLES.map(({ key, label }) => {
                        const isOn = state.settings[key] !== false;
                        return (
                          <div
                            key={key}
                            onClick={() => dispatch({ type: 'UPDATE_SETTINGS', payload: { [key]: !isOn } })}
                            className="py-2.5 flex items-center justify-between gap-3 cursor-pointer"
                          >
                            <span className="text-sm text-primary">{label}</span>
                            <Switch
                              checked={isOn}
                              onChange={(next) => dispatch({ type: 'UPDATE_SETTINGS', payload: { [key]: next } })}
                              ariaLabel={label}
                            />
                          </div>
                        );
                      })}
                    </div>
                  </div>

                  <div className="p-4 flex flex-col gap-3">
                    <div>
                      <h3 className="font-bold text-primary text-sm">Scripture text size</h3>
                      <p className="text-xs text-secondary">Adjust Scripture in the Reader, Saved and Practice.</p>
                    </div>
                    <div className="w-full">
                      <CustomSelect
                        value={(state.settings.fontSize || 1).toString()}
                        onChange={(v) => dispatch({ type: 'UPDATE_SETTINGS', payload: { fontSize: parseFloat(v) } })}
                        ariaLabel="Scripture text size" options={FONT_SIZE_OPTIONS}
                      />
                    </div>
                  </div>

                  <div className="p-4 flex flex-col gap-3">
                    <div className="flex items-center gap-3">
                      <div className="w-9 h-9 rounded-full bg-accent/10 text-accent flex items-center justify-center shrink-0">
                        <BookOpen className="w-4 h-4" />
                      </div>
                      <div>
                        <h3 className="font-bold text-primary text-sm">Bible Version</h3>
                        <p className="text-xs text-secondary">Translation used in the chapter reader and guide key verses</p>
                      </div>
                    </div>
                    <div className="w-full">
                      <CustomSelect
                        value={state.settings.bibleVersion || 'LSB'}
                        onChange={(v) => dispatch({ type: 'UPDATE_SETTINGS', payload: { bibleVersion: v as AppState['settings']['bibleVersion'] } })}
                        ariaLabel="Bible version" options={TRANSLATION_OPTIONS}
                      />
                    </div>
                  </div>

                </div>
              </Card>
            </section>

            {/* Memory Section — chapter/book recall had no settings at all despite
                being the reason the app exists, while the reading apparatus above
                is finely configurable. Also where the reveal-inverting moves in
                the reader and the book guide (default: tap to reveal) get their
                escape hatch back to the old always-visible behavior. */}
            <section className="flex flex-col gap-4 relative z-[15]">
              <div className="flex items-center gap-2 px-1">
                <div className="w-5 h-5 rounded-md bg-accent/15 flex items-center justify-center">
                  <Layers className="w-3 h-3 text-accent" />
                </div>
                <h2 className="text-lg font-medium text-accent">Memory</h2>
              </div>
              <Card className="p-1 overflow-visible">
                <div className="flex flex-col divide-y divide-card-border">

                  <div className="p-4 flex flex-col gap-3">
                    <div>
                      <h3 className="font-bold text-primary text-sm">Chapter Anchor Reveal</h3>
                      <p className="text-xs text-secondary">When a chapter's memory anchor shows in the reader and the book guide</p>
                    </div>
                    <div className="w-full">
                      <CustomSelect
                        value={state.settings.anchorReveal || 'tap'}
                        onChange={(v) => dispatch({ type: 'UPDATE_SETTINGS', payload: { anchorReveal: v as 'always' | 'tap' | 'never' } })}
                        ariaLabel="Show chapter anchor" options={ANCHOR_REVEAL_OPTIONS}
                      />
                    </div>
                  </div>

                  <div className="p-4 flex flex-col gap-3">
                    <div>
                      <h3 className="font-bold text-primary text-sm">Daily Chapter Target</h3>
                      <p className="text-xs text-secondary">How many chapter anchors Book Recall aims for each day</p>
                    </div>
                    <div className="w-full">
                      <CustomSelect
                        value={String(state.settings.dailyChapterTarget || 3)}
                        onChange={(v) => dispatch({ type: 'UPDATE_SETTINGS', payload: { dailyChapterTarget: parseInt(v, 10) } })}
                        ariaLabel="Daily chapter target" options={DAILY_CHAPTER_TARGET_OPTIONS}
                      />
                    </div>
                  </div>

                  <div
                    onClick={() =>
                      dispatch({
                        type: 'UPDATE_SETTINGS',
                        payload: { streakIncludesChapters: state.settings.streakIncludesChapters === false },
                      })
                    }
                    className="p-4 flex items-center justify-between gap-3 cursor-pointer hover:bg-card-hover transition-colors rounded-b-2xl"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      <div className="w-9 h-9 rounded-full bg-warning-soft text-warning flex items-center justify-center shrink-0">
                        <Flame className="w-4 h-4" />
                      </div>
                      <div>
                        <h3 className="font-bold text-primary text-sm">Streak Includes Chapters</h3>
                        <p className="text-xs text-secondary">Count chapter and Memory Sentence reviews toward your daily streak</p>
                      </div>
                    </div>
                    <Switch
                      checked={state.settings.streakIncludesChapters !== false}
                      onChange={(next) =>
                        dispatch({
                          type: 'UPDATE_SETTINGS',
                          payload: { streakIncludesChapters: next },
                        })
                      }
                      ariaLabel="Streak Includes Chapters"
                    />
                  </div>

                </div>
              </Card>
            </section>

            {/* Backup and restore Section */}
            <section ref={backupSection} tabIndex={-1} aria-label="Backup and restore" className="flex flex-col gap-4 relative z-10">
              <div className="flex items-center gap-2 px-1">
                <div className="w-5 h-5 rounded-md bg-accent/15 flex items-center justify-center">
                  <Download className="w-3 h-3 text-accent" />
                </div>
                <h2 className="text-lg font-medium text-accent">Backup and restore</h2>
              </div>
              <Card className="p-1">
                <div className="flex flex-col divide-y divide-card-border">

                  <div className="p-4 flex flex-col gap-3">
                    <div>
                      <h3 className="font-bold text-primary text-sm">Download a backup</h3>
                      <p className="text-sm text-secondary">Save your passages, collections, review history, progress and settings in a JSON file. Keep it private. Paused sessions and your place in the Bible are not included.</p>
                    </div>
                    <Button variant="secondary" onClick={handleBackup} className="whitespace-nowrap w-full">
                      <Download className="w-4 h-4 mr-2" /> Backup
                    </Button>
                  </div>

                  <div className="p-4 flex flex-col gap-3">
                    <div>
                      <h3 className="font-bold text-primary text-sm">Restore a backup</h3>
                      <p className="text-sm text-secondary">Choose a Remora web backup. Review the contents before replacing data in this browser.</p>
                    </div>
                    <div>
                      <input
                        type="file"
                        accept=".json,application/json"
                        ref={fileInputRef}
                        onChange={handleRestore}
                        className="hidden"
                        id="drawer-restore-upload"
                      />
                      <Button variant="secondary" onClick={() => fileInputRef.current?.click()} className="whitespace-nowrap w-full">
                        <Upload className="w-4 h-4 mr-2" /> Restore
                      </Button>
                      {backupError && <p role="alert" className="mt-2 text-sm text-danger">{backupError} Your data is unchanged.</p>}
                    </div>
                  </div>

                  <div className="p-4 flex flex-col gap-3">
                    <div>
                      <h3 className="font-bold text-danger text-sm">Clear saved data</h3>
                      <p className="text-sm text-secondary">Delete your saved passages, collections, progress and paused practice in this browser and reset your settings. Downloaded backups stay on your device.</p>
                    </div>
                    {showDeleteConfirm ? (
                      <div className="flex flex-col gap-2 p-3 rounded-md bg-danger-soft border border-danger/40 animate-[fadeIn_0.2s_ease-out]">
                        <div className="flex items-center gap-2 text-danger">
                          <AlertTriangle className="w-4 h-4 shrink-0" />
                          <span className="text-sm font-bold">Are you sure? This cannot be undone.</span>
                        </div>
                        <div className="flex flex-wrap gap-2">
                          <Button variant="danger" onClick={() => confirmReplacement(null)} className="flex-1" size="sm">
                            Yes, Delete All
                          </Button>
                          <Button variant="secondary" onClick={() => setShowDeleteConfirm(false)} className="flex-1" size="sm">
                            Cancel
                          </Button>
                        </div>
                      </div>
                    ) : (
                      <Button variant="danger" onClick={() => setShowDeleteConfirm(true)} className="whitespace-nowrap w-full">
                        <Trash2 className="w-4 h-4 mr-2" /> Clear All Data
                      </Button>
                    )}
                  </div>

                </div>
              </Card>
            </section>

          </div>
        </div>
      <Modal isOpen={!!pendingBackup} onClose={() => setPendingBackup(null)}
        title="Replace saved data?" size="sm" role="alertdialog" zIndexClass="z-[90]">
        <div className="p-5 space-y-4">
          {pendingBackup && <p>This backup contains {pendingBackup.verses.length} saved {pendingBackup.verses.length === 1 ? 'passage' : 'passages'} and {pendingBackup.topics?.length ?? 0} {pendingBackup.topics?.length === 1 ? 'collection' : 'collections'}.</p>}
          <p>Restoring replaces your {state.verses.length} saved {state.verses.length === 1 ? 'passage' : 'passages'}, collections, settings and progress in this browser. It also ends paused practice.</p>
          <div className="flex flex-wrap gap-3">
            <Button variant="secondary" onClick={() => setPendingBackup(null)}>Cancel</Button>
            <Button onClick={() => pendingBackup && confirmReplacement(pendingBackup)}>Restore backup</Button>
          </div>
        </div>
      </Modal>
    </Modal>
  );
};
