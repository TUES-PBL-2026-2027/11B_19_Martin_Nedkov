import { ArrowRightLeft, Award, Gauge, Mountain } from 'lucide-react';
import { useMemo, useState } from 'react';

interface DisciplineRef {
  key: string;
  label: string;
  distanceKm: number;
  maleRefSec: number;
  femaleRefSec: number;
}

const DISCIPLINES: DisciplineRef[] = [
  { key: '5k', label: '5 km', distanceKm: 5, maleRefSec: 759, femaleRefSec: 842 },
  { key: '10k', label: '10 km', distanceKm: 10, maleRefSec: 1583, femaleRefSec: 1743 },
  { key: 'half', label: 'Half Marathon (21.1 km)', distanceKm: 21.1, maleRefSec: 3445, femaleRefSec: 3809 },
  { key: 'marathon', label: 'Marathon (42.2 km)', distanceKm: 42.2, maleRefSec: 7253, femaleRefSec: 7968 },
  { key: '50k', label: '50 km', distanceKm: 50, maleRefSec: 9523, femaleRefSec: 10794 },
  { key: '100k', label: '100 km', distanceKm: 100, maleRefSec: 22085, femaleRefSec: 25150 },
  { key: 'vitosha', label: 'Vitosha 100', distanceKm: 98, maleRefSec: 23100, femaleRefSec: 25800 },
  { key: 'custom', label: 'Custom Distance / Trail', distanceKm: 15, maleRefSec: 0, femaleRefSec: 0 },
];

const BENCHMARK_LEVELS = [
  { pct: 95, label: 'World Class' },
  { pct: 85, label: 'International Elite' },
  { pct: 75, label: 'National Elite' },
  { pct: 68, label: 'Strong Competitive' },
  { pct: 60, label: 'Competitive' },
  { pct: 52, label: 'Club Runner' },
  { pct: 45, label: 'Recreational' },
];

function parseClockToSeconds(raw: string): number | null {
  const parts = raw
    .trim()
    .split(':')
    .map((p) => Number(p));
  if (parts.some((n) => Number.isNaN(n) || n < 0)) return null;
  if (parts.length === 2) {
    const [m, s] = parts;
    if (s >= 60) return null;
    const total = m * 60 + s;
    return total > 0 ? total : null;
  }
  if (parts.length === 3) {
    const [h, m, s] = parts;
    if (m >= 60 || s >= 60) return null;
    const total = h * 3600 + m * 60 + s;
    return total > 0 ? total : null;
  }
  return null;
}

function formatClock(totalSeconds: number): string {
  if (!Number.isFinite(totalSeconds) || totalSeconds <= 0) return '—';
  const sec = Math.round(totalSeconds);
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  const s = sec % 60;
  if (h > 0) {
    return `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  }
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

function formatPace(totalSeconds: number, distanceKm: number): string {
  if (!Number.isFinite(totalSeconds) || totalSeconds <= 0 || distanceKm <= 0) return '—';
  const secPerKm = Math.round(totalSeconds / distanceKm);
  const m = Math.floor(secPerKm / 60);
  const s = secPerKm % 60;
  return `${m}:${String(s).padStart(2, '0')} /km`;
}

function referenceSecondsFor(gender: 'M' | 'F', distanceKm: number): number {
  const standards = DISCIPLINES.filter((d) => d.key !== 'custom' && d.key !== 'vitosha');
  let nearest = standards[0];
  let bestDiff = Math.abs(Math.log(distanceKm / nearest.distanceKm));
  for (const ref of standards) {
    if (Math.abs(ref.distanceKm - distanceKm) <= 0.15) {
      return gender === 'F' ? ref.femaleRefSec : ref.maleRefSec;
    }
    const diff = Math.abs(Math.log(distanceKm / ref.distanceKm));
    if (diff < bestDiff) {
      bestDiff = diff;
      nearest = ref;
    }
  }
  const base = gender === 'F' ? nearest.femaleRefSec : nearest.maleRefSec;
  return base * Math.pow(distanceKm / nearest.distanceKm, 1.06);
}

function tierForPct(pct: number): string {
  if (pct >= 90) return 'World Class';
  if (pct >= 80) return 'Elite';
  if (pct >= 70) return 'National';
  if (pct >= 60) return 'Competitive';
  if (pct >= 50) return 'Club';
  return 'Recreational';
}

export function CalculatorPage() {
  const [disciplineKey, setDisciplineKey] = useState('5k');
  const [gender, setGender] = useState<'M' | 'F'>('M');
  const [timeInput, setTimeInput] = useState('20:00');
  const [customKm, setCustomKm] = useState('15');
  const [elevationM, setElevationM] = useState('0');

  const selectedDiscipline = DISCIPLINES.find((d) => d.key === disciplineKey) ?? DISCIPLINES[0];
  const activeDistanceKm =
    disciplineKey === 'custom'
      ? Math.max(0.5, Number(customKm) || 10)
      : selectedDiscipline.distanceKm;
  const activeElevM = disciplineKey === 'custom' ? Math.max(0, Number(elevationM) || 0) : 0;

  const computed = useMemo(() => {
    const actualSec = parseClockToSeconds(timeInput);
    if (!actualSec) return null;

    const effortKm = activeElevM >= 100 ? activeDistanceKm + activeElevM / 100 : activeDistanceKm;
    const maleRef =
      disciplineKey !== 'custom' && selectedDiscipline.maleRefSec > 0
        ? selectedDiscipline.maleRefSec
        : referenceSecondsFor('M', effortKm);
    const femaleRef =
      disciplineKey !== 'custom' && selectedDiscipline.femaleRefSec > 0
        ? selectedDiscipline.femaleRefSec
        : referenceSecondsFor('F', effortKm);

    const genderRatio = femaleRef / maleRef;
    const ownRef = gender === 'F' ? femaleRef : maleRef;
    const pct = Math.min(105, (ownRef / actualSec) * 100);
    const points = Math.round(pct * 10);
    const tier = tierForPct(pct);

    const oppositeSec = gender === 'F' ? actualSec / genderRatio : actualSec * genderRatio;

    const equivalents = DISCIPLINES.filter((d) => d.key !== 'custom').map((d) => {
      const mTime = d.maleRefSec / (pct / 100);
      const fTime = d.femaleRefSec / (pct / 100);
      return {
        ...d,
        maleTime: formatClock(mTime),
        malePace: formatPace(mTime, d.distanceKm),
        femaleTime: formatClock(fTime),
        femalePace: formatPace(fTime, d.distanceKm),
      };
    });

    const levels = BENCHMARK_LEVELS.map((lvl) => ({
      ...lvl,
      maleTime: formatClock(maleRef / (lvl.pct / 100)),
      femaleTime: formatClock(femaleRef / (lvl.pct / 100)),
    }));

    return {
      actualSec,
      pct,
      points,
      tier,
      genderRatio,
      oppositeSec,
      maleRef,
      femaleRef,
      equivalents,
      levels,
    };
  }, [timeInput, gender, disciplineKey, selectedDiscipline, activeDistanceKm, activeElevM]);

  return (
    <div className="space-y-5">
      <div>
        <h1 className="text-xl font-extrabold tracking-tight text-neutral-900 sm:text-[28px]">
          Performance Index &amp; ♂/♀ Converter
        </h1>
      </div>

      {/* Input Card */}
      <div className="rounded-2xl border border-neutral-200 bg-white p-4 shadow-[0_1px_2px_rgba(0,0,0,0.04)] sm:p-6">
        <div className="grid gap-4 sm:grid-cols-12">
          <div className="sm:col-span-5">
            <label className="text-xs font-bold uppercase tracking-wider text-neutral-500">
              Discipline
            </label>
            <select
              value={disciplineKey}
              onChange={(e) => {
                const next = e.target.value;
                setDisciplineKey(next);
                if (next === '5k') setTimeInput('20:00');
                else if (next === '10k') setTimeInput('42:00');
                else if (next === 'half') setTimeInput('1:35:00');
                else if (next === 'marathon') setTimeInput('3:20:00');
                else if (next === '50k') setTimeInput('4:15:00');
                else if (next === '100k') setTimeInput('9:30:00');
                else if (next === 'vitosha') setTimeInput('11:00:00');
              }}
              className="mt-1.5 w-full rounded-xl border border-neutral-300 bg-white px-3.5 py-2.5 text-sm font-semibold text-neutral-900 outline-none focus:border-[#FC4C02]"
            >
              {DISCIPLINES.map((d) => (
                <option key={d.key} value={d.key}>
                  {d.label}
                </option>
              ))}
            </select>
          </div>

          <div className="sm:col-span-3">
            <label className="text-xs font-bold uppercase tracking-wider text-neutral-500">
              Gender
            </label>
            <div className="mt-1.5 grid grid-cols-2 rounded-xl border border-neutral-200 bg-neutral-100 p-1">
              <button
                type="button"
                onClick={() => setGender('M')}
                className={`rounded-lg py-2 text-xs font-extrabold transition ${
                  gender === 'M'
                    ? 'bg-white text-sky-700 shadow-xs'
                    : 'text-neutral-500 hover:text-neutral-900'
                }`}
              >
                ♂ Male
              </button>
              <button
                type="button"
                onClick={() => setGender('F')}
                className={`rounded-lg py-2 text-xs font-extrabold transition ${
                  gender === 'F'
                    ? 'bg-white text-rose-700 shadow-xs'
                    : 'text-neutral-500 hover:text-neutral-900'
                }`}
              >
                ♀ Female
              </button>
            </div>
          </div>

          <div className="sm:col-span-4">
            <label className="text-xs font-bold uppercase tracking-wider text-neutral-500">
              Finish Time (MM:SS or HH:MM:SS)
            </label>
            <input
              value={timeInput}
              onChange={(e) => setTimeInput(e.target.value)}
              placeholder="HH:MM:SS"
              className="mt-1.5 w-full rounded-xl border border-neutral-300 bg-white px-3.5 py-2.5 font-mono-time text-base font-bold text-neutral-900 outline-none focus:border-[#FC4C02]"
            />
          </div>
        </div>

        {disciplineKey === 'custom' && (
          <div className="mt-4 grid grid-cols-2 gap-3 border-t border-neutral-100 pt-4 sm:max-w-md">
            <div>
              <label className="text-xs font-semibold text-neutral-600">Distance (km)</label>
              <input
                type="number"
                step="0.1"
                min="1"
                value={customKm}
                onChange={(e) => setCustomKm(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 px-3 py-2 font-mono-time text-sm font-bold text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
            <div>
              <label className="inline-flex items-center gap-1 text-xs font-semibold text-neutral-600">
                <Mountain className="h-3.5 w-3.5 text-[#B45309]" /> Elevation gain (m)
              </label>
              <input
                type="number"
                min="0"
                step="50"
                value={elevationM}
                onChange={(e) => setElevationM(e.target.value)}
                className="mt-1 w-full rounded-xl border border-neutral-300 px-3 py-2 font-mono-time text-sm font-bold text-neutral-900 outline-none focus:border-[#FC4C02]"
              />
            </div>
          </div>
        )}
      </div>

      {!computed ? (
        <div className="rounded-2xl border border-neutral-200 bg-white p-8 text-center text-sm text-neutral-500">
          Enter a valid time in MM:SS or HH:MM:SS format to calculate your Performance Index.
        </div>
      ) : (
        <>
          {/* Hero Metrics Row */}
          <div className="grid gap-3 sm:grid-cols-3">
            <div className="rounded-2xl border border-neutral-200 bg-white p-5 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
              <div className="flex items-center justify-between text-xs font-bold uppercase tracking-wider text-neutral-500">
                <span className="inline-flex items-center gap-1.5">
                  <Gauge className="h-4 w-4 text-[#FC4C02]" /> Performance Index
                </span>
                <span className="rounded-full bg-orange-50 px-2 py-0.5 text-[11px] font-bold text-[#FC4C02]">
                  {computed.tier}
                </span>
              </div>
              <div className="mt-2 flex items-baseline gap-2.5">
                <span className="font-mono-time text-3xl font-extrabold text-neutral-900">
                  {computed.pct.toFixed(1)}%
                </span>
                <span className="font-mono-time text-sm font-bold text-[#FC4C02]">
                  {computed.points} pts
                </span>
              </div>
              <div className="mt-1 text-xs text-neutral-500">
                of {gender === 'F' ? '♀' : '♂'} Top-10 World Avg ({formatClock(gender === 'F' ? computed.femaleRef : computed.maleRef)})
              </div>
            </div>

            <div className="rounded-2xl border border-neutral-200 bg-white p-5 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
              <div className="flex items-center justify-between text-xs font-bold uppercase tracking-wider text-neutral-500">
                <span className="inline-flex items-center gap-1.5">
                  <ArrowRightLeft className="h-4 w-4 text-[#FC4C02]" />
                  {gender === 'F' ? '♂ Male Equivalent' : '♀ Female Equivalent'}
                </span>
                <span className="font-mono-time text-[11px] font-semibold text-neutral-500">
                  ×{computed.genderRatio.toFixed(3)}
                </span>
              </div>
              <div
                className={`mt-2 font-mono-time text-3xl font-extrabold ${
                  gender === 'F' ? 'text-sky-700' : 'text-rose-700'
                }`}
              >
                {formatClock(computed.oppositeSec)}
              </div>
              <div className="mt-1 font-mono-time text-xs text-neutral-500">
                Pace: {formatPace(computed.oppositeSec, activeDistanceKm)}
              </div>
            </div>

            <div className="rounded-2xl border border-neutral-200 bg-white p-5 shadow-[0_1px_2px_rgba(0,0,0,0.04)]">
              <div className="flex items-center gap-1.5 text-xs font-bold uppercase tracking-wider text-neutral-500">
                <Award className="h-4 w-4 text-[#FC4C02]" /> Average Pace
              </div>
              <div className="mt-2 font-mono-time text-3xl font-extrabold text-neutral-900">
                {formatPace(computed.actualSec, activeDistanceKm)}
              </div>
              <div className="mt-1 text-xs text-neutral-500">
                {activeDistanceKm} km
                {activeElevM >= 100 ? ` (+${activeElevM}m → ${(activeDistanceKm + activeElevM / 100).toFixed(1)} effort km)` : ''}
              </div>
            </div>
          </div>

          {/* Equivalent Times Across All Distances + Tier Standards */}
          <div className="grid gap-5 lg:grid-cols-12">
            <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)] lg:col-span-7">
              <div className="border-b border-neutral-200 px-4 py-3 sm:px-5">
                <h2 className="text-sm font-extrabold text-neutral-900">
                  Equivalent Times at {computed.pct.toFixed(1)}% Index
                </h2>
              </div>
              <div className="divide-y divide-neutral-100">
                {computed.equivalents.map((row) => (
                  <div
                    key={row.key}
                    className={`flex items-center justify-between gap-2 px-4 py-3 text-xs sm:px-5 ${
                      row.key === disciplineKey ? 'bg-orange-50/50' : ''
                    }`}
                  >
                    <span className="font-bold text-neutral-900">{row.label}</span>
                    <div className="flex items-center gap-4 sm:gap-6">
                      <div className="text-right">
                        <div className="font-mono-time text-sm font-extrabold text-sky-700">
                          ♂ {row.maleTime}
                        </div>
                        <div className="font-mono-time text-[10px] text-neutral-500">
                          {row.malePace}
                        </div>
                      </div>
                      <div className="text-right">
                        <div className="font-mono-time text-sm font-extrabold text-rose-700">
                          ♀ {row.femaleTime}
                        </div>
                        <div className="font-mono-time text-[10px] text-neutral-500">
                          {row.femalePace}
                        </div>
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </div>

            <div className="overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-[0_1px_2px_rgba(0,0,0,0.04)] lg:col-span-5">
              <div className="border-b border-neutral-200 px-4 py-3 sm:px-5">
                <h2 className="text-sm font-extrabold text-neutral-900">
                  Performance Levels ({selectedDiscipline.label})
                </h2>
              </div>
              <div className="divide-y divide-neutral-100">
                {computed.levels.map((lvl) => {
                  const isNear = Math.abs(computed.pct - lvl.pct) <= 4;
                  return (
                    <div
                      key={lvl.pct}
                      className={`flex items-center justify-between px-4 py-2.5 text-xs sm:px-5 ${
                        isNear ? 'bg-orange-50/70' : ''
                      }`}
                    >
                      <div>
                        <span className="font-mono-time font-extrabold text-[#FC4C02]">
                          {lvl.pct}%
                        </span>
                        <span className="ml-2 font-semibold text-neutral-800">{lvl.label}</span>
                      </div>
                      <div className="flex items-center gap-3 font-mono-time font-bold">
                        <span className="text-sky-700">♂ {lvl.maleTime}</span>
                        <span className="text-rose-700">♀ {lvl.femaleTime}</span>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
