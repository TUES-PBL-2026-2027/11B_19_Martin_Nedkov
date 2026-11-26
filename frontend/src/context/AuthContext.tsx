import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { api, clearStoredToken, getStoredToken, setStoredToken } from '../api/client';
import type { AuthUser } from '../types/api';

export type AuthModalMode = 'login' | 'register' | 'verify' | 'forgot' | 'reset';

export interface AuthModalPrefill {
  email?: string;
  code?: string;
}

interface AuthContextValue {
  user: AuthUser | null;
  loading: boolean;
  authModalOpen: boolean;
  authMode: AuthModalMode;
  authPrefill: AuthModalPrefill | null;
  openAuthModal: (mode?: AuthModalMode, prefill?: AuthModalPrefill) => void;
  closeAuthModal: () => void;
  login: (email: string, password: string) => Promise<void>;
  register: (email: string, password: string, displayName: string) => Promise<AuthUser>;
  logout: () => void;
  refreshMe: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [loading, setLoading] = useState<boolean>(() => Boolean(getStoredToken()));
  const [authModalOpen, setAuthModalOpen] = useState(false);
  const [authMode, setAuthMode] = useState<AuthModalMode>('login');
  const [authPrefill, setAuthPrefill] = useState<AuthModalPrefill | null>(null);

  const refreshMe = useCallback(async () => {
    if (!getStoredToken()) {
      setUser(null);
      setLoading(false);
      return;
    }
    try {
      const me = await api.me();
      setUser(me);
    } catch {
      clearStoredToken();
      setUser(null);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void refreshMe();
  }, [refreshMe]);

  // Detect one-click email verification or password reset links in the URL
  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    const verifyEmail = params.get('verifyEmail');
    const resetEmail = params.get('resetEmail');
    const code = params.get('code') ?? '';

    if (verifyEmail) {
      setAuthPrefill({ email: verifyEmail, code });
      setAuthMode('verify');
      setAuthModalOpen(true);
      params.delete('verifyEmail');
      params.delete('code');
      const nextUrl = `${window.location.pathname}${params.toString() ? `?${params.toString()}` : ''}`;
      window.history.replaceState({}, '', nextUrl);
    } else if (resetEmail) {
      setAuthPrefill({ email: resetEmail, code });
      setAuthMode('reset');
      setAuthModalOpen(true);
      params.delete('resetEmail');
      params.delete('code');
      const nextUrl = `${window.location.pathname}${params.toString() ? `?${params.toString()}` : ''}`;
      window.history.replaceState({}, '', nextUrl);
    }
  }, []);

  const openAuthModal = useCallback(
    (mode: AuthModalMode = 'login', prefill?: AuthModalPrefill) => {
      setAuthMode(mode);
      setAuthPrefill(prefill ?? null);
      setAuthModalOpen(true);
    },
    []
  );

  const closeAuthModal = useCallback(() => {
    setAuthModalOpen(false);
  }, []);

  const login = useCallback(async (email: string, password: string) => {
    const res = await api.login({ email, password });
    setStoredToken(res.token);
    setUser(res.user);
    setAuthModalOpen(false);
  }, []);

  const register = useCallback(async (email: string, password: string, displayName: string) => {
    const res = await api.register({ email, password, displayName });
    setStoredToken(res.token);
    setUser(res.user);
    if (!res.user.emailVerified) {
      setAuthPrefill({ email: res.user.email });
      setAuthMode('verify');
      setAuthModalOpen(true);
    } else {
      setAuthModalOpen(false);
    }
    return res.user;
  }, []);

  const logout = useCallback(() => {
    clearStoredToken();
    setUser(null);
  }, []);

  return (
    <AuthContext.Provider
      value={{
        user,
        loading,
        authModalOpen,
        authMode,
        authPrefill,
        openAuthModal,
        closeAuthModal,
        login,
        register,
        logout,
        refreshMe,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return ctx;
}
