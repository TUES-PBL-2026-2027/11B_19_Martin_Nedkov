import { Calendar, Timer, Users } from 'lucide-react';
import { Link, useLocation } from 'react-router-dom';
import { BrandLogo } from './BrandLogo';

const NAV_ITEMS = [
  { to: '/', label: 'Races', icon: Calendar },
  { to: '/runners', label: 'Runners', icon: Users },
  { to: '/timing', label: 'Timing Hub', icon: Timer },
];

export function Navbar() {
  const { pathname } = useLocation();

  const isActive = (to: string) =>
    to === '/' ? pathname === '/' || pathname.startsWith('/races') : pathname.startsWith(to);

  return (
    <>
      <header className="sticky top-0 z-40 border-b border-slate-800/80 bg-[#080d16]/90 backdrop-blur-xl">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4">
          <Link to="/" className="group flex items-center gap-3">
            <BrandLogo className="h-9 w-9 shadow-lg shadow-emerald-500/20 transition group-hover:scale-105" />
            <div className="leading-none">
              <div className="flex items-center gap-2">
                <span className="text-lg font-extrabold tracking-tight text-white">
                  RunScore<span className="text-emerald-400">BG</span>
                </span>
                <span className="hidden rounded-md bg-emerald-500/10 px-1.5 py-0.5 text-[10px] font-bold uppercase tracking-wider text-emerald-300 ring-1 ring-emerald-500/20 sm:inline">
                  Live
                </span>
              </div>
              <p className="mt-0.5 hidden text-[11px] font-medium text-slate-400 sm:block">
                Bulgarian Running Scoreboard
              </p>
            </div>
          </Link>

          <nav className="hidden items-center gap-1 rounded-xl border border-slate-800/80 bg-[#101826] p-1 sm:flex">
            {NAV_ITEMS.map(({ to, label, icon: Icon }) => (
              <Link
                key={to}
                to={to}
                className={`flex items-center gap-2 rounded-lg px-3.5 py-1.5 text-sm font-semibold transition ${
                  isActive(to)
                    ? 'bg-emerald-500 text-slate-950 shadow-sm shadow-emerald-500/25'
                    : 'text-slate-400 hover:bg-slate-800/70 hover:text-slate-100'
                }`}
              >
                <Icon className="h-4 w-4" />
                {label}
              </Link>
            ))}
          </nav>
        </div>
      </header>

      {/* Mobile bottom navigation bar */}
      <nav className="fixed inset-x-0 bottom-0 z-40 flex border-t border-slate-800 bg-[#0b1220]/95 backdrop-blur-xl sm:hidden">
        {NAV_ITEMS.map(({ to, label, icon: Icon }) => (
          <Link
            key={to}
            to={to}
            className={`flex flex-1 flex-col items-center gap-1 py-2.5 text-xs font-semibold transition ${
              isActive(to) ? 'text-emerald-400' : 'text-slate-400'
            }`}
          >
            <Icon className="h-5 w-5" />
            {label}
          </Link>
        ))}
      </nav>
    </>
  );
}
