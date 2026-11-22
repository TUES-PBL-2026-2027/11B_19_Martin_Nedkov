import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { Navbar } from './components/Navbar';
import { RaceDetailPage } from './pages/RaceDetailPage';
import { RacesPage } from './pages/RacesPage';
import { RunnerProfilePage } from './pages/RunnerProfilePage';
import { RunnersPage } from './pages/RunnersPage';
import { TimingHubPage } from './pages/TimingHubPage';

export function App() {
  return (
    <BrowserRouter>
      <div className="min-h-screen bg-[#0b111b] pb-20 sm:pb-10">
        <Navbar />
        <main className="mx-auto max-w-6xl px-4 py-6 sm:py-8">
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
  );
}

export default App;
