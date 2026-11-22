interface StatusBadgeProps {
  status: string;
}

export function StatusBadge({ status }: StatusBadgeProps) {
  if (status === 'live') {
    return (
      <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-500/15 px-2.5 py-0.5 text-xs font-bold tracking-wide text-emerald-400 ring-1 ring-emerald-500/30">
        <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-emerald-400" />
        LIVE
      </span>
    );
  }
  if (status === 'upcoming') {
    return (
      <span className="inline-flex items-center rounded-full bg-sky-500/15 px-2.5 py-0.5 text-xs font-semibold text-sky-300 ring-1 ring-sky-500/30">
        UPCOMING
      </span>
    );
  }
  if (status === 'completed') {
    return (
      <span className="inline-flex items-center rounded-full bg-slate-700/60 px-2.5 py-0.5 text-xs font-semibold text-slate-300 ring-1 ring-slate-600/60">
        RESULTS
      </span>
    );
  }
  return (
    <span className="inline-flex items-center rounded-full bg-rose-500/15 px-2.5 py-0.5 text-xs font-semibold text-rose-300 ring-1 ring-rose-500/30">
      {status.toUpperCase()}
    </span>
  );
}

export function SurfaceBadge({ surface, label }: { surface: string; label?: string }) {
  const styles =
    surface === 'trail'
      ? 'bg-amber-500/15 text-amber-300 ring-amber-500/30'
      : surface === 'track'
        ? 'bg-purple-500/15 text-purple-300 ring-purple-500/30'
        : 'bg-cyan-500/15 text-cyan-300 ring-cyan-500/30';

  return (
    <span className={`inline-flex items-center rounded-md px-2 py-0.5 text-xs font-semibold ring-1 ${styles}`}>
      {label ?? surface.toUpperCase()}
    </span>
  );
}
