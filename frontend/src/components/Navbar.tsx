import { Calendar, Home, LogOut, Search, Timer, Trophy, User, Users, X } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';
import type { RaceSummary, RunnerSummary } from '../types/api';
import { BrandLogo } from './BrandLogo';
import { ThemeSwitcher } from './ThemeSwitcher';

export function Navbar() {
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const { user, openAuthModal, logout } = useAuth();

  const [query, setQuery] = useState('');
  const [openDropdown, setOpenDropdown] = useState(false);
  const [mobileSearchOpen, setMobileSearchOpen] = useState(false);
  const [raceHits, setRaceHits] = useState<RaceSummary[]>([]);
  const [runnerHits, setRunnerHits] = useState<RunnerSummary[]>([]);
  const [searching, setSearching] = useState(false);
  const searchBoxRef = useRef<HTMLDivElement | null>(null);
  const mobileSearchRef = useRef<HTMLDivElement | null>(null);

  const isHomeActive = pathname === '/';
  const isRacesActive = pathname.startsWith('/races');
  const isRunnersActive = pathname.startsWith('/runners');
  const isRankingsActive = pathname.startsWith('/rankings');
  const isOrganizersActive = pathname.startsWith('/timing');
  const canManageRaces = user?.role === 'admin' || user?.role === 'organizer';

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      const target = e.target as Node;
      const insideDesktop = searchBoxRef.current?.contains(target);
      const insideMobile = mobileSearchRef.current?.contains(target);
      if (!insideDesktop && !insideMobile) {
        setOpenDropdown(false);
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpenDropdown(false);
        setMobileSearchOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, []);

  useEffect(() => {
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      setRaceHits([]);
      setRunnerHits([]);
      setSearching(false);
      return;
    }

    setSearching(true);
    const timer = setTimeout(async () => {
      try {
        const [races, runners] = await Promise.all([
          api.listRaces({ q: trimmed }),
          api.searchRunners(trimmed),
        ]);
        setRaceHits(races.slice(0, 4));
        setRunnerHits(runners.slice(0, 5));
        setOpenDropdown(true);
      } catch {
        setRaceHits([]);
        setRunnerHits([]);
      } finally {
        setSearching(false);
      }
    }, 200);

    return () => clearTimeout(timer);
  }, [query]);

  const handleSelectResult = (to: string) => {
    setOpenDropdown(false);
    setMobileSearchOpen(false);
    setQuery('');
    navigate(to);
  };

  const renderSearchResults = () => (
    <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-xl">
      {searching ? (
        <div className="px-4 py-3 text-xs text-neutral-500">Searching...</div>
      ) : raceHits.length === 0 && runnerHits.length === 0 ? (
        <div className="px-4 py-3 text-xs text-neutral-500">
          No races or runners matching &ldquo;{query.trim()}&rdquo;
        </div>
      ) : (
        <div className="max-h-[65vh] divide-y divide-neutral-100 overflow-y-auto">
          {raceHits.length > 0 && (
            <div className="py-1.5">
              <div className="px-3.5 py-1 text-[10px] font-bold uppercase tracking-wider text-neutral-400">
                Races
              </div>
              {raceHits.map((race) => (
                <button
                  key={race.id}
                  type="button"
                  onClick={() => handleSelectResult(`/races/${race.slug}`)}
                  className="flex w-full items-center justify-between px-3.5 py-2.5 text-left text-sm transition hover:bg-neutral-50 active:bg-neutral-100"
                >
                  <span className="truncate font-semibold text-neutral-900">{race.name}</span>
                  <span className="ml-2 shrink-0 text-xs text-neutral-500">{race.city}</span>
                </button>
              ))}
            </div>
          )}

          {runnerHits.length > 0 && (
            <div className="py-1.5">
              <div className="px-3.5 py-1 text-[10px] font-bold uppercase tracking-wider text-neutral-400">
                Runners
              </div>
              {runnerHits.map((runner) => (
                <button
                  key={runner.id}
                  type="button"
                  onClick={() => handleSelectResult(`/runners/${runner.slug}`)}
                  className="flex w-full items-center justify-between px-3.5 py-2.5 text-left text-sm transition hover:bg-neutral-50 active:bg-neutral-100"
                >
                  <span className="truncate font-semibold text-neutral-900">
                    {runner.displayName}
                  </span>
                  <span className="ml-2 shrink-0 text-xs text-neutral-500">
                    {runner.club ?? runner.city ?? runner.gender}
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );

  return (
    <>
      <header className="sticky top-0 z-40 border-b border-neutral-200 bg-white/95 backdrop-blur-md">
        <div className="mx-auto flex h-14 max-w-6xl items-center justify-between gap-3 px-3.5 sm:h-16 sm:gap-4 sm:px-4">
          {/* Brand */}
          <Link to="/" className="flex shrink-0 items-center gap-2">
            <BrandLogo className="h-7 w-7 sm:h-8 sm:w-8" />
            <div className="leading-none">
              <span className="text-[16px] font-extrabold tracking-tight text-neutral-900 sm:text-[17px]">
                Run
              </span>
              <span className="text-[16px] font-extrabold tracking-tight text-[#FC4C02] sm:text-[17px]">
                Hub
              </span>
            </div>
          </Link>

          {/* Center Global Search (Desktop) */}
          <div ref={searchBoxRef} className="relative hidden flex-1 max-w-md md:block">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-neutral-400" />
            <input
              type="text"
              value={query}
              onFocus={() => {
                if (query.trim().length >= 2) setOpenDropdown(true);
              }}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search races, runners, clubs..."
              className="w-full rounded-xl border border-neutral-200 bg-[#F5F6F8] py-2 pl-9 pr-8 text-sm text-neutral-900 placeholder-neutral-400 outline-none transition focus:border-[#FC4C02] focus:bg-white"
            />
            {query && (
              <button
                type="button"
                onClick={() => {
                  setQuery('');
                  setOpenDropdown(false);
                }}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 text-neutral-400 hover:text-neutral-700"
                aria-label="Clear search"
              >
                <X className="h-4 w-4" />
              </button>
            )}

            {openDropdown && query.trim().length >= 2 && (
              <div className="absolute inset-x-0 top-full z-50 mt-2">{renderSearchResults()}</div>
            )}
          </div>

          {/* Right Navigation & Auth */}
          <div className="flex items-center gap-2 sm:gap-5">
            <nav className="hidden items-center gap-5 sm:flex">
              <Link
                to="/"
                className={`border-b-2 py-5 text-sm font-semibold transition ${
                  isHomeActive
                    ? 'border-[#FC4C02] text-neutral-900'
                    : 'border-transparent text-neutral-500 hover:text-neutral-900'
                }`}
              >
                Home
              </Link>
              <Link
                to="/races"
                className={`border-b-2 py-5 text-sm font-semibold transition ${
                  isRacesActive
                    ? 'border-[#FC4C02] text-neutral-900'
                    : 'border-transparent text-neutral-500 hover:text-neutral-900'
                }`}
              >
                Races
              </Link>
              <Link
                to="/runners"
                className={`border-b-2 py-5 text-sm font-semibold transition ${
                  isRunnersActive
                    ? 'border-[#FC4C02] text-neutral-900'
                    : 'border-transparent text-neutral-500 hover:text-neutral-900'
                }`}
              >
                Runners
              </Link>
              <Link
                to="/rankings"
                className={`border-b-2 py-5 text-sm font-semibold transition ${
                  isRankingsActive
                    ? 'border-[#FC4C02] text-neutral-900'
                    : 'border-transparent text-neutral-500 hover:text-neutral-900'
                }`}
              >
                Rankings
              </Link>
              {canManageRaces && (
                <Link
                  to="/timing"
                  className={`border-b-2 py-5 text-sm font-medium transition ${
                    isOrganizersActive
                      ? 'border-[#FC4C02] text-neutral-900'
                      : 'border-transparent text-neutral-500 hover:text-neutral-900'
                  }`}
                >
                  Studio
                </Link>
              )}
            </nav>

            <div className="flex items-center gap-1.5 sm:gap-2">
              <ThemeSwitcher />
              <button
                type="button"
                onClick={() => setMobileSearchOpen((v) => !v)}
                aria-label="Search races or runners"
                className={`inline-flex h-9 w-9 items-center justify-center rounded-xl border transition md:hidden ${
                  mobileSearchOpen
                    ? 'border-[#FC4C02] bg-orange-50 text-[#FC4C02]'
                    : 'border-neutral-200 bg-neutral-50 text-neutral-600 hover:bg-neutral-100'
                }`}
              >
                {mobileSearchOpen ? <X className="h-4 w-4" /> : <Search className="h-4 w-4" />}
              </button>

              {user ? (
                <>
                  {user.claimedRunnerSlug ? (
                    <Link
                      to={`/runners/${user.claimedRunnerSlug}`}
                      className="inline-flex items-center gap-1.5 rounded-full border border-neutral-200 bg-neutral-50 px-2.5 py-1 text-xs font-bold text-neutral-800 transition hover:border-[#FC4C02]/50 hover:bg-white sm:gap-2 sm:px-3 sm:py-1.5"
                    >
                      <span className="flex h-5 w-5 items-center justify-center rounded-full bg-[#FC4C02] text-[10px] font-extrabold text-white">
                        {(user.claimedRunnerName ?? user.displayName).charAt(0).toUpperCase()}
                      </span>
                      <span className="max-w-[90px] truncate sm:max-w-[120px]">
                        {user.claimedRunnerName ?? user.displayName}
                      </span>
                    </Link>
                  ) : (
                    <Link
                      to="/runners"
                      className="inline-flex items-center gap-1.5 rounded-full border border-neutral-200 bg-neutral-50 px-2.5 py-1 text-xs font-semibold text-neutral-700 hover:border-neutral-300 sm:px-3 sm:py-1.5"
                      title="Find or create your runner profile"
                    >
                      <User className="h-3.5 w-3.5 text-[#FC4C02]" />
                      <span className="max-w-[90px] truncate sm:max-w-[110px]">
                        {user.displayName}
                      </span>
                    </Link>
                  )}
                  <button
                    type="button"
                    onClick={logout}
                    title="Sign out"
                    className="rounded-lg p-2 text-neutral-400 transition hover:bg-neutral-100 hover:text-neutral-800"
                  >
                    <LogOut className="h-4 w-4" />
                  </button>
                </>
              ) : (
                <>
                  <button
                    type="button"
                    onClick={() => openAuthModal('login')}
                    className="rounded-lg px-2.5 py-1.5 text-xs font-bold text-neutral-700 transition hover:bg-neutral-100 sm:px-3"
                  >
                    Sign in
                  </button>
                  <button
                    type="button"
                    onClick={() => openAuthModal('register')}
                    className="inline-flex rounded-xl bg-[#FC4C02] px-3 py-1.5 text-xs font-bold text-white transition hover:bg-[#E04300] sm:px-3.5"
                  >
                    Join
                  </button>
                </>
              )}
            </div>
          </div>
        </div>

        {/* Expandable Mobile Global Search Bar */}
        {mobileSearchOpen && (
          <div
            ref={mobileSearchRef}
            className="border-t border-neutral-100 bg-white px-3.5 py-2.5 md:hidden"
          >
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-neutral-400" />
              <input
                type="text"
                autoFocus
                value={query}
                onFocus={() => {
                  if (query.trim().length >= 2) setOpenDropdown(true);
                }}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search races, runners, clubs..."
                className="w-full rounded-xl border border-neutral-200 bg-[#F5F6F8] py-2 pl-9 pr-8 text-sm text-neutral-900 placeholder-neutral-400 outline-none focus:border-[#FC4C02] focus:bg-white"
              />
              {query && (
                <button
                  type="button"
                  onClick={() => {
                    setQuery('');
                    setOpenDropdown(false);
                  }}
                  className="absolute right-2.5 top-1/2 -translate-y-1/2 text-neutral-400"
                  aria-label="Clear search"
                >
                  <X className="h-4 w-4" />
                </button>
              )}
              {openDropdown && query.trim().length >= 2 && (
                <div className="mt-2">{renderSearchResults()}</div>
              )}
            </div>
          </div>
        )}
      </header>

      {/* Mobile bottom navigation bar */}
      <nav className="fixed inset-x-0 bottom-0 z-40 flex border-t border-neutral-200 bg-white/95 pb-[env(safe-area-inset-bottom)] backdrop-blur-md sm:hidden">
        <Link
          to="/"
          className={`flex flex-1 flex-col items-center gap-0.5 py-2 text-[10px] font-semibold transition ${
            isHomeActive ? 'text-[#FC4C02]' : 'text-neutral-500'
          }`}
        >
          <span
            className={`rounded-full px-2.5 py-0.5 ${isHomeActive ? 'bg-[#FC4C02]/10' : ''}`}
          >
            <Home className="h-5 w-5" />
          </span>
          Home
        </Link>
        <Link
          to="/races"
          className={`flex flex-1 flex-col items-center gap-0.5 py-2 text-[10px] font-semibold transition ${
            isRacesActive ? 'text-[#FC4C02]' : 'text-neutral-500'
          }`}
        >
          <span
            className={`rounded-full px-2.5 py-0.5 ${isRacesActive ? 'bg-[#FC4C02]/10' : ''}`}
          >
            <Calendar className="h-5 w-5" />
          </span>
          Races
        </Link>
        <Link
          to="/runners"
          className={`flex flex-1 flex-col items-center gap-0.5 py-2 text-[10px] font-semibold transition ${
            isRunnersActive ? 'text-[#FC4C02]' : 'text-neutral-500'
          }`}
        >
          <span
            className={`rounded-full px-2.5 py-0.5 ${isRunnersActive ? 'bg-[#FC4C02]/10' : ''}`}
          >
            <Users className="h-5 w-5" />
          </span>
          Runners
        </Link>
        <Link
          to="/rankings"
          className={`flex flex-1 flex-col items-center gap-0.5 py-2 text-[10px] font-semibold transition ${
            isRankingsActive ? 'text-[#FC4C02]' : 'text-neutral-500'
          }`}
        >
          <span
            className={`rounded-full px-2.5 py-0.5 ${isRankingsActive ? 'bg-[#FC4C02]/10' : ''}`}
          >
            <Trophy className="h-5 w-5" />
          </span>
          Rankings
        </Link>
        {canManageRaces && (
          <Link
            to="/timing"
            className={`flex flex-1 flex-col items-center gap-0.5 py-2 text-[10px] font-semibold transition ${
              isOrganizersActive ? 'text-[#FC4C02]' : 'text-neutral-500'
            }`}
          >
            <span
              className={`rounded-full px-2.5 py-0.5 ${isOrganizersActive ? 'bg-[#FC4C02]/10' : ''}`}
            >
              <Timer className="h-5 w-5" />
            </span>
            Studio
          </Link>
        )}
        {user ? (
          <Link
            to={user.claimedRunnerSlug ? `/runners/${user.claimedRunnerSlug}` : '/runners'}
            className="flex flex-1 flex-col items-center gap-0.5 py-2 text-[10px] font-semibold text-neutral-700"
          >
            <span className="rounded-full bg-orange-50 px-2.5 py-0.5">
              <User className="h-5 w-5 text-[#FC4C02]" />
            </span>
            Profile
          </Link>
        ) : (
          <button
            type="button"
            onClick={() => openAuthModal('login')}
            className="flex flex-1 flex-col items-center gap-0.5 py-2 text-[10px] font-semibold text-neutral-500"
          >
            <span className="rounded-full px-2.5 py-0.5">
              <User className="h-5 w-5" />
            </span>
            Sign in
          </button>
        )}
      </nav>
    </>
  );
}
