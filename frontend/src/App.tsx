import { useEffect } from 'react';
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { api } from './api/client';
import { AuthModal } from './components/AuthModal';
import { EmailVerificationBanner } from './components/EmailVerificationBanner';
import { Navbar } from './components/Navbar';
import { AuthProvider } from './context/AuthContext';
import { RaceDetailPage } from './pages/RaceDetailPage';
import { RacesPage } from './pages/RacesPage';
import { RunnerProfilePage } from './pages/RunnerProfilePage';
import { RunnersPage } from './pages/RunnersPage';
import { TimingHubPage } from './pages/TimingHubPage';

export function App() {
  useEffect(() => {
    api.warmup();
  }, []);

  return (
    <AuthProvider>
      <BrowserRouter>
        <div className="min-h-screen bg-[#F5F6F8] pb-24 text-neutral-900 sm:pb-12">
          <Navbar />
          <EmailVerificationBanner />
          <AuthModal />
          <main className="mx-auto max-w-6xl px-3.5 py-4 sm:px-4 sm:py-7">
            <Routes>
              <Route path="/" element={<RacesPage />} />
              <Route path="/races/:slug" element={<RaceDetailPage />} />
              <Route path="/runners" element={<RunnersPage />} />
              <Route path="/runners/:slug" element={<RunnerProfilePage />} />
              <Route path="/timing" element={<TimingHubPage />} />
            </Routes>
          </main>
        </div>
      </BrowserRouter>
    </AuthProvider>
  );
}

export default App;
