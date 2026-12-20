import { useState } from 'react';
import { useApp } from '../../context/AppContext';
import type { UserSettings } from '../../types/models';
import { useKeepImmerseAwake } from '../../hooks/useWakeLock';
import { Modal } from '../ui/Modal';
import { Switch } from '../ui/Switch';
import { bionicBoldLength, scriptureStyle } from './scriptureStyle';

function Choices<T extends number | string>({ label, options, value, onChange }: {
  label: string;
  options: readonly (readonly [T, string])[];
  value: T;
  onChange: (value: T) => void;
}) {
  return (
    <fieldset>
      <legend className="font-medium mb-2">{label}</legend>
      <div className="flex flex-wrap gap-2">
        {options.map(([id, name]) => (
          <button type="button" key={id} aria-pressed={value === id} onClick={() => onChange(id)}
            className={`rounded-2xl min-h-12 px-3 text-sm font-medium border ${value === id
              ? 'bg-accent/15 text-accent border-accent'
              : 'text-secondary border-card-border hover:bg-card-hover'}`}>
            {name}
          </button>
        ))}
      </div>
    </fieldset>
  );
}

function Toggle({ title, note, checked, onChange }: {
  title: string; note?: string; checked: boolean; onChange: (value: boolean) => void;
}) {
  return (
    <div className="flex items-center justify-between gap-3 min-h-12 cursor-pointer" onClick={() => onChange(!checked)}>
      <div>
        <span className="font-medium">{title}</span>
        {note && <p className="text-sm text-secondary mt-1">{note}</p>}
      </div>
      <Switch checked={checked} onChange={onChange} ariaLabel={title} className="after:absolute after:-inset-y-2.5 after:inset-x-0" />
    </div>
  );
}

export function ReadingSettings({ sample, number, onClose }: {
  sample: string; number: number; onClose: () => void;
}) {
  const { state, dispatch } = useApp();
  const [changes, setChanges] = useState<Partial<UserSettings>>({});
  const [palette, setPalette] = useState(state.theme);
  const [awake, setAwake] = useKeepImmerseAwake();
  const [stayAwake, setStayAwake] = useState(awake);
  const settings = { ...state.settings, ...changes };
  const update = (patch: Partial<UserSettings>) => setChanges(previous => ({ ...previous, ...patch }));
  const family = settings.fontFamily === 'serif' ? 'merriweather' : settings.fontFamily === 'hyper' ? 'atkinson' : settings.fontFamily || 'inter';
  const spacing = settings.lineSpacing === 'compact' ? 'tight' : settings.lineSpacing === 'spacious' ? 'roomy' : settings.lineSpacing || 'normal';
  const intensity = settings.bionicIntensity === 'low' ? 'light' : settings.bionicIntensity === 'high' ? 'strong' : settings.bionicIntensity || 'medium';
  function apply() {
    if (Object.keys(changes).length) dispatch({ type: 'UPDATE_SETTINGS', payload: changes });
    if (palette !== state.theme) dispatch({ type: 'SET_THEME', payload: palette });
    if (stayAwake !== awake) setAwake(stayAwake);
    onClose();
  }

  return (
    <Modal isOpen onClose={onClose} variant="sheet" size="md" title="Reading settings">
      <div className="flex flex-col gap-5 px-5 pt-3">
        <div className="sticky top-0 z-10 bg-card pb-2">
          <div data-theme={palette} style={scriptureStyle(settings)}
            className="rounded-2xl border border-card-border text-primary bg-background p-4 max-h-[22dvh] overflow-y-auto [overflow-wrap:anywhere]">
            {settings.showVerseNumbers !== false && <sup className="text-accent text-[0.65em] font-semibold mr-1.5">{number}</sup>}
            {(sample || 'Preview your reading size, typeface and spacing here.').split(/(\s+)/).map((word, i) => {
              if (!settings.bionicReading || !/^[a-zA-Z]/.test(word)) return word;
              const cut = bionicBoldLength(word.length, settings.bionicIntensity);
              return <span key={i}><b>{word.slice(0, cut)}</b>{word.slice(cut)}</span>;
            })}
          </div>
        </div>
        <Choices label="Scripture text size" value={settings.fontSize || 1} onChange={fontSize => update({ fontSize })}
          options={[[0.88, 'Small'], [1, 'Default'], [1.15, 'Large'], [1.3, 'Extra large'], [1.5, 'Huge']]} />
        <Choices label="Typeface" value={family} onChange={fontFamily => update({ fontFamily })}
          options={[['inter', 'Inter'], ['merriweather', 'Merriweather'], ['atkinson', 'Atkinson'], ['mono', 'Monospace'], ['system', 'System']] as const} />
        <Choices label="Line spacing" value={spacing} onChange={lineSpacing => update({ lineSpacing })}
          options={[['tight', 'Tight'], ['normal', 'Normal'], ['relaxed', 'Relaxed'], ['roomy', 'Roomy']] as const} />
        <Choices label="App theme" value={palette} onChange={setPalette}
          options={[['black', 'Midnight'], ['dark', 'Walnut'], ['sepia', 'Sepia'], ['white', 'Paper']]} />
        <div className="flex flex-col gap-2">
          <Toggle title="Verse numbers" checked={settings.showVerseNumbers !== false}
            onChange={showVerseNumbers => update({ showVerseNumbers })} />
          <Toggle title="Keep Immerse awake" note="While Immerse is on screen" checked={stayAwake} onChange={setStayAwake} />
          <Toggle title="Continue chapters" checked={settings.continueChapters !== false}
            note="Scroll or listen into the next chapter. In Immerse, tap Next after the last verse."
            onChange={continueChapters => update({ continueChapters })} />
        </div>
        <details>
          <summary className="min-h-12 font-semibold text-accent py-3 cursor-pointer">Advanced reading options</summary>
          <Toggle title="Section headings" checked={settings.showSectionHeadings !== false} onChange={showSectionHeadings => update({ showSectionHeadings })} />
          <Toggle title="Paragraph marks" checked={settings.showParagraphMarks !== false} onChange={showParagraphMarks => update({ showParagraphMarks })} />
          <Toggle title="Cross-reference markers" checked={settings.showCrossRefMarkers !== false} onChange={showCrossRefMarkers => update({ showCrossRefMarkers })} />
          <Toggle title="Bionic reading" checked={!!settings.bionicReading} onChange={bionicReading => update({ bionicReading })} />
          {settings.bionicReading && <Choices label="Bionic intensity" value={intensity}
            options={[['light', 'Light'], ['medium', 'Medium'], ['strong', 'Strong']] as const}
            onChange={bionicIntensity => update({ bionicIntensity })} />}
        </details>
        <button type="button" className="min-h-12 text-accent font-medium text-sm self-start" onClick={() => {
          update({ fontSize: 1, fontFamily: 'inter', lineSpacing: 'normal', bionicReading: false,
            bionicIntensity: 'medium', showVerseNumbers: true, continueChapters: true });
          setPalette('black');
        }}>Reset reading settings</button>
        <div className="flex justify-end gap-2 sticky bottom-0 z-10 py-3 bg-card border-t border-card-border">
          <button type="button" className="min-h-12 px-4 rounded-full text-accent font-semibold hover:bg-card-hover" onClick={onClose}>Cancel</button>
          <button type="button" className="min-h-12 px-6 rounded-full bg-accent text-on-accent font-semibold" onClick={apply}>Apply</button>
        </div>
      </div>
    </Modal>
  );
}
