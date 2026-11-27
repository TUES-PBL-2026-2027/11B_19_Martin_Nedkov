import { Loader2, Server } from 'lucide-react';
import { useEffect, useState } from 'react';

interface LoadingNoticeProps {
  title: string;
  subtitle?: string;
  compact?: boolean;
}

/**
 * Clear loading banner that automatically explains Render free-tier cold starts
 * if a request takes longer than 4 seconds, with a live elapsed timer so visitors
 * never wonder if the page is stuck.
 */
export function LoadingNotice({ title, subtitle, compact = false }: LoadingNoticeProps) {
  const [elapsedSec, setElapsedSec] = useState(0);

  useEffect(() => {
    const started = Date.now();
    const timer = setInterval(() => {
      setElapsedSec(Math.floor((Date.now() - started) / 1000));
    }, 1000);
    return () => clearInterval(timer);
  }, []);

  const isColdStart = elapsedSec >= 4;

  return (
    <div
      role="status"
      aria-live="polite"
      className={`rounded-2xl border transition-colors ${
        isColdStart
          ? 'border-orange-200 bg-orange-50/75'
          : 'border-neutral-200 bg-white'
      } ${compact ? 'px-3.5 py-2.5' : 'px-4 py-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)]'}`}
    >
      <div className="flex items-start gap-3">
        <div
          className={`mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-xl ${
            isColdStart ? 'bg-[#FC4C02]/15 text-[#FC4C02]' : 'bg-neutral-100 text-[#FC4C02]'
          }`}
        >
          {isColdStart ? (
            <Server className="h-4 w-4 animate-pulse" />
          ) : (
            <Loader2 className="h-4 w-4 animate-spin" />
          )}
        </div>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-sm font-bold text-neutral-900">
              {isColdStart ? 'Waking up the server...' : title}
            </p>
            {elapsedSec >= 2 && (
              <span className="inline-flex items-center gap-1.5 rounded-full bg-white/80 px-2 py-0.5 font-mono-time text-[11px] font-semibold text-neutral-600 ring-1 ring-neutral-200/80">
                <Loader2 className="h-3 w-3 animate-spin text-[#FC4C02]" />
                {elapsedSec}s
              </span>
            )}
          </div>
          <p className="mt-0.5 text-xs leading-relaxed text-neutral-600">
            {isColdStart
              ? 'Our server sleeps after inactivity and usually takes 20–40 seconds to wake up. Data will appear automatically.'
              : subtitle ?? 'Fetching the latest official data...'}
          </p>
        </div>
      </div>
    </div>
  );
}
