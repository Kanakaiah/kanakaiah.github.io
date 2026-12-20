import React from 'react';

export interface SwitchProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  ariaLabel?: string;
  disabled?: boolean;
  className?: string;
}

/**
 * Keyboard-accessible pill switch meeting WCAG 2.1 AA touch target and ARIA switch semantics.
 */
export const Switch: React.FC<SwitchProps> = ({
  checked,
  onChange,
  ariaLabel,
  disabled = false,
  className = '',
}) => {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={ariaLabel}
      disabled={disabled}
      onClick={(e) => {
        e.stopPropagation();
        if (!disabled) onChange(!checked);
      }}
      className={`relative inline-flex h-[48px] w-[52px] shrink-0 items-center justify-center rounded-full disabled:opacity-50 ${className}`}
    >
      <span aria-hidden="true" className={`flex items-center w-[52px] h-[32px] rounded-full border transition-colors ${checked
        ? 'border-accent bg-accent' : 'bg-card-elevated border-card-border-hover'}`}>
        <span className={`block rounded-full transition-transform ${checked
          ? 'size-[24px] translate-x-[23px] bg-on-accent'
          : 'size-[16px] translate-x-[7px] bg-muted'}`} />
      </span>
    </button>
  );
};
