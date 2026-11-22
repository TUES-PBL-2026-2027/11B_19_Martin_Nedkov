import { Activity, Calendar, Timer, Users } from 'lucide-react';
import { Link, useLocation } from 'react-router-dom';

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
      <header className="sticky top-0 z-40 border-b border-slate-800/80 bg-[#0b111b]/90 backdrop-blur-md">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4">
          <Link to="/" className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-emerald-500/15 text-emerald-400 ring-1 ring-emerald-500/30">
              <Activity className="h-5 w-5" />
            </div>
            <div>
              <span className="text-lg font-extrabold tracking-tight text-white">
                RunScore<span className="text-emerald-400">BG</span>
              </span>
              <span className="ml-2 hidden rounded bg-slate-800 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400 sm:inline">
                Bulgaria
              </span>
            </div>
          </Link>

          <nav className="hidden items-center gap-1 sm:flex">
            {NAV_ITEMS.map(({ to, label, icon: Icon }) => (
              <Link
                key={to}
                to={to}
                className={`flex items-center gap-2 rounded-lg px-3.5 py-2 text-sm font-semibold transition ${
                  isActive(to)
                    ? 'bg-emerald-500/15 text-emerald-300 ring-1 ring-emerald-500/30'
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
      <nav className="fixed inset-x-0 bottom-0 z-40 flex border-t border-slate-800 bg-[#0d1522]/95 backdrop-blur-md sm:hidden">
        {NAV_ITEMS.map(({ to, label, icon: Icon }) => (
          <Link
            key={to}
            to={to}
            className={`flex flex-1 flex-col items-center gap-1 py-2.5 text-xs font-semibold ${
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
