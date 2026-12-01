import { Check, Contrast, Monitor, Moon, Sun } from 'lucide-react';
import { useEffect, useRef, useState, type CSSProperties } from 'react';
import { useTheme, type ThemePreference } from '../context/ThemeContext';

const THEME_OPTIONS: Array<{
  key: ThemePreference;
  label: string;
  description: string;
  swatchStyle: CSSProperties;
  iconColor: string;
  Icon: typeof Sun;
}> = [
  {
    key: 'light',
    label: 'Light',
    description: 'Crisp daylight scoreboard',
    swatchStyle: { backgroundColor: '#F5F6F8', border: '1px solid #D1D5DB' },
    iconColor: '#374151',
    Icon: Sun,
  },
  {
    key: 'dark',
    label: 'Dark',
    description: 'Charcoal slate surface',
    swatchStyle: { backgroundColor: '#171A21', border: '1px solid #4B5563' },
    iconColor: '#E5E7EB',
    Icon: Moon,
  },
  {
    key: 'black',
    label: 'Pitch Black',
    description: 'True OLED pure black',
    swatchStyle: { backgroundColor: '#000000', border: '1px solid #4B5563' },
    iconColor: '#E5E7EB',
    Icon: Contrast,
  },
  {
    key: 'system',
    label: 'System',
    description: 'Match device setting',
    swatchStyle: {
      background: 'linear-gradient(135deg, #F5F6F8 50%, #171A21 50%)',
      border: '1px solid #6B7280',
    },
    iconColor: '#FC4C02',
    Icon: Monitor,
  },
];

export function ThemeSwitcher() {
  const { preference, resolvedTheme, setPreference } = useTheme();
  const [open, setOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;
    const handleOutside = (e: MouseEvent) => {
      if (!containerRef.current?.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleKey);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleKey);
    };
  }, [open]);

  const ActiveIcon =
    preference === 'system'
      ? Monitor
      : resolvedTheme === 'black'
        ? Contrast
        : resolvedTheme === 'dark'
          ? Moon
          : Sun;

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-label="Customize appearance theme"
        aria-expanded={open}
        aria-haspopup="menu"
        title="Appearance & Theme"
        className={`inline-flex h-9 w-9 items-center justify-center rounded-xl border transition ${
          open
            ? 'border-[#FC4C02] bg-orange-50 text-[#FC4C02]'
            : 'border-neutral-200 bg-neutral-50 text-neutral-600 hover:bg-neutral-100 hover:text-neutral-900'
        }`}
      >
        <ActiveIcon className="h-4 w-4" />
      </button>

      {open && (
        <div
          role="menu"
          aria-label="Theme selection"
          className="absolute right-0 top-full z-50 mt-2 w-60 overflow-hidden rounded-2xl border border-neutral-200 bg-white p-1.5 shadow-xl"
        >
          <div className="px-2.5 py-1.5 text-[10px] font-bold uppercase tracking-wider text-neutral-400">
            Appearance
          </div>
          <div className="space-y-0.5">
            {THEME_OPTIONS.map(({ key, label, description, swatchStyle, iconColor, Icon }) => {
              const selected = preference === key;
              return (
                <button
                  key={key}
                  type="button"
                  role="menuitemradio"
                  aria-checked={selected}
                  onClick={() => {
                    setPreference(key);
                    setOpen(false);
                  }}
                  className={`flex w-full items-center justify-between gap-2.5 rounded-xl px-2.5 py-2 text-left transition ${
                    selected ? 'bg-orange-50/80' : 'hover:bg-neutral-50'
                  }`}
                >
                  <div className="flex min-w-0 items-center gap-2.5">
                    <span
                      style={swatchStyle}
                      className="flex h-6 w-6 shrink-0 items-center justify-center rounded-lg"
                    >
                      <Icon style={{ color: iconColor }} className="h-3.5 w-3.5" />
                    </span>
                    <div className="min-w-0">
                      <div className="text-xs font-bold text-neutral-900">{label}</div>
                      <div className="truncate text-[11px] text-neutral-500">{description}</div>
                    </div>
                  </div>
                  {selected && <Check className="h-4 w-4 shrink-0 text-[#FC4C02]" />}
                </button>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
