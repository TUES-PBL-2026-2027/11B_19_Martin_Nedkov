import { Calendar, LogOut, Search, Timer, User, Users, X } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';
import type { RaceSummary, RunnerSummary } from '../types/api';
import { BrandLogo } from './BrandLogo';

export function Navbar() {
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const { user, openAuthModal, logout } = useAuth();

  const [query, setQuery] = useState('');
  const [openDropdown, setOpenDropdown] = useState(false);
  const [raceHits, setRaceHits] = useState<RaceSummary[]>([]);
  const [runnerHits, setRunnerHits] = useState<RunnerSummary[]>([]);
  const [searching, setSearching] = useState(false);
  const searchBoxRef = useRef<HTMLDivElement | null>(null);

  const isRacesActive = pathname === '/' || pathname.startsWith('/races');
  const isRunnersActive = pathname.startsWith('/runners');
  const isOrganizersActive = pathname.startsWith('/timing');

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (searchBoxRef.current && !searchBoxRef.current.contains(e.target as Node)) {
        setOpenDropdown(false);
      }
    };
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpenDropdown(false);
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
    setQuery('');
    navigate(to);
  };

  return (
    <>
      <header className="sticky top-0 z-40 border-b border-neutral-200 bg-white/95 backdrop-blur-md">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-4 px-4">
          {/* Brand */}
          <Link to="/" className="flex shrink-0 items-center gap-2.5">
            <BrandLogo className="h-8 w-8" />
            <div className="leading-none">
              <span className="text-[17px] font-extrabold tracking-tight text-neutral-900">
                RunScore
              </span>
              <span className="ml-1 text-[17px] font-extrabold tracking-tight text-[#FC4C02]">
                BG
              </span>
            </div>
          </Link>

          {/* Center Global Search */}
          <div ref={searchBoxRef} className="relative hidden flex-1 max-w-md md:block">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-neutral-400" />
            <input
              type="text"
              value={query}
              onFocus={() => {
                if (query.trim().length >= 2) setOpenDropdown(true);
              }}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search Bulgarian races or runners..."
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
              <div className="absolute inset-x-0 top-full z-50 mt-2 overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-xl">
                {searching ? (
                  <div className="px-4 py-3 text-xs text-neutral-500">Searching...</div>
                ) : raceHits.length === 0 && runnerHits.length === 0 ? (
                  <div className="px-4 py-3 text-xs text-neutral-500">
                    No races or runners matching &ldquo;{query.trim()}&rdquo;
                  </div>
                ) : (
                  <div className="divide-y divide-neutral-100">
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
                            className="flex w-full items-center justify-between px-3.5 py-2 text-left text-sm transition hover:bg-neutral-50"
                          >
                            <span className="truncate font-semibold text-neutral-900">
                              {race.name}
                            </span>
                            <span className="ml-2 shrink-0 text-xs text-neutral-500">
                              {race.city}
                            </span>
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
                            className="flex w-full items-center justify-between px-3.5 py-2 text-left text-sm transition hover:bg-neutral-50"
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
            )}
          </div>

          {/* Right Navigation & Auth */}
          <div className="flex items-center gap-5">
            <nav className="hidden items-center gap-5 sm:flex">
              <Link
                to="/"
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
                to="/timing"
                className={`border-b-2 py-5 text-sm font-medium transition ${
                  isOrganizersActive
                    ? 'border-[#FC4C02] text-neutral-900'
                    : 'border-transparent text-neutral-500 hover:text-neutral-900'
                }`}
              >
                Organizers
              </Link>
            </nav>

            <div className="flex items-center gap-2">
              {user ? (
                <>
                  {user.claimedRunnerSlug ? (
                    <Link
                      to={`/runners/${user.claimedRunnerSlug}`}
                      className="inline-flex items-center gap-2 rounded-full border border-neutral-200 bg-neutral-50 px-3 py-1.5 text-xs font-bold text-neutral-800 transition hover:border-[#FC4C02]/50 hover:bg-white"
                    >
                      <span className="flex h-5 w-5 items-center justify-center rounded-full bg-[#FC4C02] text-[10px] font-extrabold text-white">
                        {(user.claimedRunnerName ?? user.displayName).charAt(0).toUpperCase()}
                      </span>
                      <span className="max-w-[120px] truncate">
                        {user.claimedRunnerName ?? user.displayName}
                      </span>
                    </Link>
                  ) : (
                    <Link
                      to="/runners"
                      className="inline-flex items-center gap-1.5 rounded-full border border-neutral-200 bg-neutral-50 px-3 py-1.5 text-xs font-semibold text-neutral-700 hover:border-neutral-300"
                      title="Find or create your runner profile"
                    >
                      <User className="h-3.5 w-3.5 text-[#FC4C02]" />
                      <span className="max-w-[110px] truncate">{user.displayName}</span>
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
                    className="rounded-lg px-3 py-1.5 text-xs font-bold text-neutral-700 transition hover:bg-neutral-100"
                  >
                    Sign in
                  </button>
                  <button
                    type="button"
                    onClick={() => openAuthModal('register')}
                    className="hidden rounded-lg bg-[#FC4C02] px-3.5 py-1.5 text-xs font-bold text-white transition hover:bg-[#E04300] sm:inline-flex"
                  >
                    Join
                  </button>
                </>
              )}
            </div>
          </div>
        </div>
      </header>

      {/* Mobile bottom navigation bar */}
      <nav className="fixed inset-x-0 bottom-0 z-40 flex border-t border-neutral-200 bg-white/95 backdrop-blur-md sm:hidden">
        <Link
          to="/"
          className={`flex flex-1 flex-col items-center gap-1 py-2 text-[11px] font-semibold ${
            isRacesActive ? 'text-[#FC4C02]' : 'text-neutral-500'
          }`}
        >
          <Calendar className="h-5 w-5" />
          Races
        </Link>
        <Link
          to="/runners"
          className={`flex flex-1 flex-col items-center gap-1 py-2 text-[11px] font-semibold ${
            isRunnersActive ? 'text-[#FC4C02]' : 'text-neutral-500'
          }`}
        >
          <Users className="h-5 w-5" />
          Runners
        </Link>
        <Link
          to="/timing"
          className={`flex flex-1 flex-col items-center gap-1 py-2 text-[11px] font-semibold ${
            isOrganizersActive ? 'text-[#FC4C02]' : 'text-neutral-500'
          }`}
        >
          <Timer className="h-5 w-5" />
          Organizers
        </Link>
        {user ? (
          <Link
            to={user.claimedRunnerSlug ? `/runners/${user.claimedRunnerSlug}` : '/runners'}
            className="flex flex-1 flex-col items-center gap-1 py-2 text-[11px] font-semibold text-neutral-700"
          >
            <User className="h-5 w-5 text-[#FC4C02]" />
            Profile
          </Link>
        ) : (
          <button
            type="button"
            onClick={() => openAuthModal('login')}
            className="flex flex-1 flex-col items-center gap-1 py-2 text-[11px] font-semibold text-neutral-500"
          >
            <User className="h-5 w-5" />
            Sign in
          </button>
        )}
      </nav>
    </>
  );
}
