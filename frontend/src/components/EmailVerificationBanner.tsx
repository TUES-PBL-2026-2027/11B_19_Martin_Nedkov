import { MailWarning } from 'lucide-react';
import { useState } from 'react';
import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';

export function EmailVerificationBanner() {
  const { user, openAuthModal } = useAuth();
  const [resending, setResending] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);

  if (!user || user.emailVerified) {
    return null;
  }

  const handleResend = async () => {
    setResending(true);
    setFeedback(null);
    try {
      const res = await api.resendVerification();
      setFeedback(res.message);
    } catch (err) {
      setFeedback(err instanceof Error ? err.message : 'Could not resend verification email');
    } finally {
      setResending(false);
    }
  };

  return (
    <div className="border-b border-amber-200 bg-amber-50">
      <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-2 px-3.5 py-2.5 text-xs text-amber-900 sm:px-4">
        <div className="flex min-w-0 items-center gap-2">
          <MailWarning className="h-4 w-4 shrink-0 text-amber-600" />
          <span className="truncate font-medium">
            {feedback ?? `Verify ${user.email} to unlock runner profile claiming.`}
          </span>
        </div>
        <div className="flex shrink-0 items-center gap-2">
          <button
            type="button"
            onClick={() => openAuthModal('verify', { email: user.email })}
            className="rounded-lg bg-amber-900 px-2.5 py-1 font-bold text-white transition hover:bg-amber-950"
          >
            Enter code
          </button>
          <button
            type="button"
            disabled={resending}
            onClick={() => void handleResend()}
            className="rounded-lg border border-amber-300 bg-white px-2.5 py-1 font-semibold text-amber-900 transition hover:bg-amber-100 disabled:opacity-50"
          >
            {resending ? 'Sending...' : 'Resend'}
          </button>
        </div>
      </div>
    </div>
  );
}
