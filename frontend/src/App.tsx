import { useEffect } from 'react';
import { BrowserRouter, Link, Route, Routes } from 'react-router-dom';
import { api } from './api/client';
import { AuthModal } from './components/AuthModal';
import { CookieBanner } from './components/CookieBanner';
import { EmailVerificationBanner } from './components/EmailVerificationBanner';
import { Navbar } from './components/Navbar';
import { AuthProvider } from './context/AuthContext';
import { ThemeProvider } from './context/ThemeContext';
import { HomePage } from './pages/HomePage';
import { PrivacyPolicyPage } from './pages/PrivacyPolicyPage';
import { RaceDetailPage } from './pages/RaceDetailPage';
import { RacesPage } from './pages/RacesPage';
import { RankingsPage } from './pages/RankingsPage';
import { RunnerProfilePage } from './pages/RunnerProfilePage';
import { RunnersPage } from './pages/RunnersPage';
import { TermsPage } from './pages/TermsPage';
import { TimingHubPage } from './pages/TimingHubPage';

const IS_COMMERCIAL = import.meta.env.VITE_COMMERCIAL_MODE === 'true';

export function App() {
  useEffect(() => {
    api.warmup();
  }, []);

  return (
    <ThemeProvider>
      <AuthProvider>
        <BrowserRouter>
          <div className="min-h-screen bg-[#F5F6F8] pb-24 text-neutral-900 sm:pb-12">
            <Navbar />
            <EmailVerificationBanner />
            <AuthModal />
            <main className="mx-auto max-w-6xl px-3.5 py-4 sm:px-4 sm:py-7">
              <Routes>
                <Route path="/" element={<HomePage />} />
                <Route path="/races" element={<RacesPage />} />
                <Route path="/races/:slug" element={<RaceDetailPage />} />
                <Route path="/runners" element={<RunnersPage />} />
                <Route path="/runners/:slug" element={<RunnerProfilePage />} />
                <Route path="/rankings" element={<RankingsPage />} />
                <Route path="/timing" element={<TimingHubPage />} />
                <Route path="/privacy" element={<PrivacyPolicyPage />} />
                <Route path="/terms" element={<TermsPage />} />
              </Routes>
            </main>
            <footer className="mx-auto max-w-6xl border-t border-neutral-200 px-3.5 py-5 text-xs text-neutral-500 sm:px-4">
              <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
                <span>
                  {IS_COMMERCIAL
                    ? 'RunHub Bulgaria — Official race results linked to their original organizers.'
                    : 'RunHub Bulgaria — Non-commercial community project. Official results linked to their original organizers.'}
                </span>
                <div className="flex flex-wrap items-center gap-4">
                  <Link to="/privacy" className="font-semibold text-neutral-700 hover:text-[#FC4C02]">
                    Privacy &amp; GDPR / Поверителност
                  </Link>
                  <Link to="/terms" className="font-semibold text-neutral-700 hover:text-[#FC4C02]">
                    Terms / Общи условия
                  </Link>
                </div>
              </div>
            </footer>
            <CookieBanner />
          </div>
        </BrowserRouter>
      </AuthProvider>
    </ThemeProvider>
  );
}

export default App;
