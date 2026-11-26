interface StatusBadgeProps {
  status: string;
}

export function StatusBadge({ status }: StatusBadgeProps) {
  if (status === 'live') {
    return (
      <span className="inline-flex items-center gap-1.5 rounded-full bg-red-50 px-2.5 py-0.5 text-[11px] font-bold uppercase tracking-wide text-[#DC2626] ring-1 ring-red-200">
        <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-[#DC2626]" />
        Live
      </span>
    );
  }
  if (status === 'upcoming') {
    return (
      <span className="inline-flex items-center rounded-full bg-neutral-100 px-2.5 py-0.5 text-[11px] font-semibold text-neutral-700 ring-1 ring-neutral-200">
        Upcoming
      </span>
    );
  }
  if (status === 'completed') {
    return (
      <span className="inline-flex items-center rounded-full bg-neutral-100 px-2.5 py-0.5 text-[11px] font-semibold text-neutral-600 ring-1 ring-neutral-200">
        Results
      </span>
    );
  }
  return (
    <span className="inline-flex items-center rounded-full bg-neutral-100 px-2.5 py-0.5 text-[11px] font-semibold text-neutral-600 ring-1 ring-neutral-200">
      {status}
    </span>
  );
}

export function SurfaceBadge({ surface, label }: { surface: string; label?: string }) {
  const styles =
    surface === 'trail'
      ? 'border-amber-200 bg-amber-50 text-[#B45309]'
      : surface === 'cross_country'
        ? 'border-emerald-200 bg-emerald-50 text-emerald-700'
        : surface === 'track'
          ? 'border-indigo-200 bg-indigo-50 text-indigo-700'
          : 'border-sky-200 bg-sky-50 text-sky-700';

  const dotColor =
    surface === 'trail'
      ? 'bg-[#B45309]'
      : surface === 'cross_country'
        ? 'bg-emerald-600'
        : surface === 'track'
          ? 'bg-indigo-600'
          : 'bg-sky-600';

  const fallbackLabel =
    surface === 'cross_country'
      ? 'Cross Country'
      : surface.charAt(0).toUpperCase() + surface.slice(1);

  return (
    <span className={`inline-flex items-center gap-1.5 rounded-md border px-2 py-0.5 text-[11px] font-semibold ${styles}`}>
      <span className={`h-1.5 w-1.5 rounded-full ${dotColor}`} />
      {label ?? fallbackLabel}
    </span>
  );
}
