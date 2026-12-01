import { isHex } from '../theme/color';

export function ColourPicker({ label, value, onChange }: { label: string; value: string; onChange: (hex: string) => void }) {
  const valid = isHex(value);
  return (
    <div>
      <span className="label">{label}</span>
      <div className="flex items-center gap-2">
        <input
          type="color"
          aria-label={`${label} colour picker`}
          className="h-9 w-12 cursor-pointer rounded border border-site-border bg-white p-0.5"
          value={valid && value.length === 7 ? value : '#000000'}
          onChange={(e) => onChange(e.target.value.toUpperCase())}
        />
        <input
          className={`input w-32 font-mono uppercase ${valid ? '' : 'border-site-danger'}`}
          value={value}
          maxLength={7}
          onChange={(e) => {
            const v = e.target.value.startsWith('#') ? e.target.value : `#${e.target.value}`;
            onChange(v.toUpperCase());
          }}
        />
      </div>
    </div>
  );
}
