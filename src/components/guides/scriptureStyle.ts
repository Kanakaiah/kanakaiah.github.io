import type { CSSProperties } from 'react';
import type { UserSettings } from '../../types/models';

export function readerFontFamilyCss(family?: UserSettings['fontFamily']): string {
  if (family === 'system') return '-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
  if (family === 'merriweather' || family === 'serif') return "'Merriweather', Georgia, serif";
  if (family === 'atkinson' || family === 'hyper') return "'Atkinson Hyperlegible', sans-serif";
  if (family === 'mono') return "'JetBrains Mono', ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace";
  return "'Inter', sans-serif";
}

export function readerLineHeightMultiplier(spacing?: UserSettings['lineSpacing']): number {
  if (spacing === 'tight' || spacing === 'compact') return 1.3;
  if (spacing === 'roomy' || spacing === 'spacious') return 2.05;
  if (spacing === 'relaxed') return 1.85;
  return 1.65;
}

export function scriptureStyle(settings: UserSettings): CSSProperties {
  return {
    fontFamily: readerFontFamilyCss(settings.fontFamily),
    fontSize: `${1.25 * (settings.fontSize || 1)}rem`,
    lineHeight: readerLineHeightMultiplier(settings.lineSpacing),
  };
}

export function bionicBoldLength(wordLength: number, intensity?: UserSettings['bionicIntensity']): number {
  const ratio =
    intensity === 'light' || intensity === 'low'
      ? 0.35
      : intensity === 'strong' || intensity === 'high'
      ? 0.62
      : 0.48;
  return Math.min(wordLength, Math.max(1, Math.ceil(wordLength * ratio)));
}
