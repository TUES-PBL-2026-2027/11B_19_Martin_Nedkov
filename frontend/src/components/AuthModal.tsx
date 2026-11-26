import { ArrowLeft, CheckCircle2, MailCheck, X } from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { api } from '../api/client';
import { type AuthModalMode, useAuth } from '../context/AuthContext';
import { BrandLogo } from './BrandLogo';

export function AuthModal() {
  const {
    user,
    authModalOpen,
    authMode,
    authPrefill,
    closeAuthModal,
    login,
    register,
    refreshMe,
  } = useAuth();
  const [mode, setMode] = useState<AuthModalMode>(authMode);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [code, setCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [resending, setResending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    setMode(authMode);
    setError(null);
    setNotice(null);
    if (authPrefill?.email) {
      setEmail(authPrefill.email);
    } else if (authMode === 'verify' && user?.email) {
      setEmail(user.email);
    }
    if (authPrefill?.code) {
      setCode(authPrefill.code);
    } else if (authMode !== 'verify' && authMode !== 'reset') {
      setCode('');
    }
  }, [authMode, authPrefill, authModalOpen, user?.email]);

  if (!authModalOpen) {
    return null;
  }

  const switchMode = (next: AuthModalMode) => {
    setMode(next);
    setError(null);
    setNotice(null);
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    setNotice(null);
    try {
      if (mode === 'login') {
        await login(email, password);
        setPassword('');
      } else if (mode === 'register') {
        const created = await register(email, password, displayName);
        setPassword('');
        if (!created.emailVerified) {
          setEmail(created.email);
          setCode('');
          setMode('verify');
          setNotice(
            `We sent a 6-digit verification code to ${created.email}. Enter it below to verify your account.`
          );
        }
      } else if (mode === 'verify') {
        const res = await api.verifyEmail({
          email: email.trim() || user?.email || undefined,
          code: code.trim(),
        });
        await refreshMe();
        setCode('');
        if (user) {
          closeAuthModal();
        } else {
          setMode('login');
          setNotice(res.message);
        }
      } else if (mode === 'forgot') {
        const res = await api.forgotPassword(email.trim());
        setMode('reset');
        setCode('');
        setNewPassword('');
        setNotice(res.message);
      } else if (mode === 'reset') {
        const res = await api.resetPassword({
          email: email.trim(),
          code: code.trim(),
          newPassword,
        });
        setPassword('');
        setNewPassword('');
        setCode('');
        setMode('login');
        setNotice(res.message);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Request failed');
    } finally {
      setSubmitting(false);
    }
  };

  const handleResendCode = async () => {
    setResending(true);
    setError(null);
    setNotice(null);
    try {
      if (mode === 'verify') {
        const res = await api.resendVerification();
        setNotice(res.message);
      } else if (mode === 'reset') {
        const res = await api.forgotPassword(email.trim());
        setNotice(res.message);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not resend code');
    } finally {
      setResending(false);
    }
  };

  const heading =
    mode === 'login'
      ? 'Sign in to RunHub'
      : mode === 'register'
        ? 'Join RunHub'
        : mode === 'verify'
          ? 'Verify your email'
          : mode === 'forgot'
            ? 'Reset your password'
            : 'Choose a new password';

  const subtitle =
    mode === 'login'
      ? 'Your races, PRs, and running life — all in one hub.'
      : mode === 'register'
        ? 'Track your races, verify PRs, and connect with Bulgarian runners.'
        : mode === 'verify'
          ? 'Enter the 6-digit code sent to your inbox.'
          : mode === 'forgot'
            ? 'Enter your account email and we will send you a 6-digit reset code.'
            : 'Enter the 6-digit code from your email and your new password.';

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-neutral-950/40 p-4 backdrop-blur-[2px]">
      <div className="w-full max-w-md rounded-2xl border border-neutral-200 bg-white p-6 shadow-xl">
        <div className="flex items-start justify-between">
          <div className="flex items-center gap-3">
            <BrandLogo className="h-9 w-9" />
            <div>
              <h2 className="text-lg font-extrabold text-neutral-900">{heading}</h2>
              <p className="text-xs text-neutral-500">{subtitle}</p>
            </div>
          </div>
          <button
            type="button"
            onClick={closeAuthModal}
            className="rounded-lg p-1.5 text-neutral-400 transition hover:bg-neutral-100 hover:text-neutral-700"
            aria-label="Close"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        {(mode === 'login' || mode === 'register') && (
          <div className="mt-5 grid grid-cols-2 rounded-xl bg-neutral-100 p-1">
            <button
              type="button"
              onClick={() => switchMode('login')}
              className={`rounded-lg py-1.5 text-xs font-bold transition ${
                mode === 'login'
                  ? 'bg-white text-neutral-900 shadow-xs'
                  : 'text-neutral-500 hover:text-neutral-800'
              }`}
            >
              Sign in
            </button>
            <button
              type="button"
              onClick={() => switchMode('register')}
              className={`rounded-lg py-1.5 text-xs font-bold transition ${
                mode === 'register'
                  ? 'bg-white text-neutral-900 shadow-xs'
                  : 'text-neutral-500 hover:text-neutral-800'
              }`}
            >
              Create account
            </button>
          </div>
        )}

        {(mode === 'forgot' || mode === 'reset') && (
          <button
            type="button"
            onClick={() => switchMode('login')}
            className="mt-4 inline-flex items-center gap-1.5 text-xs font-semibold text-neutral-500 hover:text-neutral-900"
          >
            <ArrowLeft className="h-3.5 w-3.5" /> Back to sign in
          </button>
        )}

        <form onSubmit={handleSubmit} className="mt-4 space-y-3.5">
          {error && (
            <div className="rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-xs font-medium text-red-700">
              {error}
            </div>
          )}

          {notice && (
            <div className="flex items-start gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-3.5 py-2.5 text-xs font-medium text-emerald-800">
              <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-[#15803D]" />
              <span>{notice}</span>
            </div>
          )}

          {mode === 'register' && (
            <div>
              <label className="text-xs font-semibold text-neutral-700">Username</label>
              <input
                required
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                placeholder="Choose a username"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3.5 py-2.5 text-sm text-neutral-900 placeholder-neutral-400 outline-none transition focus:border-[#FC4C02]"
              />
            </div>
          )}

          {(mode !== 'verify' || !user) && (
            <div>
              <label className="text-xs font-semibold text-neutral-700">Email</label>
              <input
                type="email"
                required
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="Email address"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3.5 py-2.5 text-sm text-neutral-900 placeholder-neutral-400 outline-none transition focus:border-[#FC4C02]"
              />
            </div>
          )}

          {mode === 'verify' && user && (
            <div className="flex items-center gap-2 rounded-xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-xs text-neutral-700">
              <MailCheck className="h-4 w-4 shrink-0 text-[#FC4C02]" />
              <span className="truncate font-semibold">{user.email}</span>
            </div>
          )}

          {(mode === 'login' || mode === 'register') && (
            <div>
              <div className="flex items-center justify-between">
                <label className="text-xs font-semibold text-neutral-700">
                  Password{' '}
                  {mode === 'register' && (
                    <span className="font-normal text-neutral-400">(min 6 characters)</span>
                  )}
                </label>
                {mode === 'login' && (
                  <button
                    type="button"
                    onClick={() => switchMode('forgot')}
                    className="text-xs font-semibold text-[#FC4C02] hover:underline"
                  >
                    Forgot password?
                  </button>
                )}
              </div>
              <input
                type="password"
                required
                minLength={6}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="••••••••"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3.5 py-2.5 text-sm text-neutral-900 placeholder-neutral-400 outline-none transition focus:border-[#FC4C02]"
              />
            </div>
          )}

          {(mode === 'verify' || mode === 'reset') && (
            <div>
              <label className="text-xs font-semibold text-neutral-700">6-digit code</label>
              <input
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                required
                maxLength={6}
                value={code}
                onChange={(e) => setCode(e.target.value.replace(/[^0-9]/g, '').slice(0, 6))}
                placeholder="000000"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3.5 py-2.5 text-center font-mono-time text-lg font-extrabold tracking-[0.35em] text-neutral-900 placeholder-neutral-300 outline-none transition focus:border-[#FC4C02]"
              />
            </div>
          )}

          {mode === 'reset' && (
            <div>
              <label className="text-xs font-semibold text-neutral-700">
                New password <span className="font-normal text-neutral-400">(min 6 characters)</span>
              </label>
              <input
                type="password"
                required
                minLength={6}
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
                placeholder="••••••••"
                className="mt-1 w-full rounded-xl border border-neutral-300 bg-white px-3.5 py-2.5 text-sm text-neutral-900 placeholder-neutral-400 outline-none transition focus:border-[#FC4C02]"
              />
            </div>
          )}

          <button
            type="submit"
            disabled={submitting}
            className="w-full rounded-xl bg-[#FC4C02] py-2.5 text-sm font-bold text-white transition hover:bg-[#E04300] disabled:opacity-60"
          >
            {submitting
              ? mode === 'login'
                ? 'Signing in...'
                : mode === 'register'
                  ? 'Creating account...'
                  : mode === 'verify'
                    ? 'Verifying...'
                    : mode === 'forgot'
                      ? 'Sending code...'
                      : 'Updating password...'
              : mode === 'login'
                ? 'Sign in'
                : mode === 'register'
                  ? 'Create account'
                  : mode === 'verify'
                    ? 'Verify email'
                    : mode === 'forgot'
                      ? 'Send reset code'
                      : 'Reset password'}
          </button>

          {(mode === 'verify' || mode === 'reset') && (
            <div className="flex items-center justify-between pt-1 text-xs">
              <button
                type="button"
                disabled={resending || (mode === 'reset' && !email.trim())}
                onClick={() => void handleResendCode()}
                className="font-semibold text-[#FC4C02] hover:underline disabled:opacity-50"
              >
                {resending ? 'Sending...' : 'Resend code'}
              </button>
              {mode === 'verify' && user && (
                <button
                  type="button"
                  onClick={closeAuthModal}
                  className="font-medium text-neutral-500 hover:text-neutral-800"
                >
                  Verify later
                </button>
              )}
            </div>
          )}
        </form>
      </div>
    </div>
  );
}
