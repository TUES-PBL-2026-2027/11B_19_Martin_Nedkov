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
      : surface === 'track'
        ? 'border-neutral-200 bg-neutral-50 text-neutral-700'
        : 'border-neutral-200 bg-white text-neutral-600';

  return (
    <span className={`inline-flex items-center rounded-md border px-2 py-0.5 text-[11px] font-semibold ${styles}`}>
      {label ?? surface}
    </span>
  );
}
