import { Cookie } from 'lucide-react';
import { useState } from 'react';
import { Link } from 'react-router-dom';

const CONSENT_KEY = 'runhub_cookie_consent_v1';
export type CookieConsentChoice = 'essential' | 'all';

export function getCookieConsent(): CookieConsentChoice | null {
  try {
    const val = localStorage.getItem(CONSENT_KEY);
    return val === 'essential' || val === 'all' ? val : null;
  } catch {
    return null;
  }
}

export function hasAnalyticsConsent(): boolean {
  return getCookieConsent() === 'all';
}

export function CookieBanner() {
  const [choice, setChoice] = useState<CookieConsentChoice | null>(() => getCookieConsent());

  if (choice !== null) {
    return null;
  }

  const saveChoice = (next: CookieConsentChoice) => {
    try {
      localStorage.setItem(CONSENT_KEY, next);
    } catch {
      // ignore storage quota errors
    }
    setChoice(next);
  };

  return (
    <div
      role="dialog"
      aria-label="Cookie preferences"
      className="fixed inset-x-0 bottom-0 z-40 border-t border-neutral-200 bg-white/95 p-3.5 shadow-[0_-4px_20px_rgba(0,0,0,0.08)] backdrop-blur-sm sm:p-4"
    >
      <div className="mx-auto flex max-w-6xl flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-start gap-2.5 text-xs leading-relaxed text-neutral-600">
          <Cookie className="mt-0.5 h-4 w-4 shrink-0 text-[#FC4C02]" />
          <p>
            Използваме само технически необходими данни в браузъра за вход и бързо зареждане.
            Незадължителни бисквитки за анализ или партньорски реклами се активират единствено с
            Ваше съгласие. Вижте{' '}
            <Link to="/privacy" className="font-semibold text-[#FC4C02] hover:underline">
              Политиката за поверителност
            </Link>
            .
          </p>
        </div>

        <div className="flex shrink-0 items-center gap-2 self-end sm:self-center">
          <button
            type="button"
            onClick={() => saveChoice('essential')}
            className="rounded-xl border border-neutral-300 bg-white px-3.5 py-2 text-xs font-bold text-neutral-700 transition hover:bg-neutral-50"
          >
            Само задължителни
          </button>
          <button
            type="button"
            onClick={() => saveChoice('all')}
            className="rounded-xl bg-neutral-900 px-3.5 py-2 text-xs font-bold text-white transition hover:bg-neutral-800"
          >
            Приеми всички
          </button>
        </div>
      </div>
    </div>
  );
}
