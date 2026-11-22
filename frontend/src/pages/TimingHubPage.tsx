import { CheckCircle2, Radio, Upload } from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api } from '../api/client';
import type { ImportCsvResponse, LiveStanding, RaceDetail, RaceSummary } from '../types/api';

const SAMPLE_CSV = `bib,name,gender,birth_year,club,category,time,status
401,Стефан Илиев,M,1997,Begach,M20-29,00:18:14,finished
402,Nikolay Georgiev,M,1992,Plovdiv Runners,M30-39,00:19:05,finished
403,Виктория Атанасова,F,2000,5kmrun Sofia,F20-29,00:21:12,finished`;

export function TimingHubPage() {
  const [searchParams] = useSearchParams();
  const [races, setRaces] = useState<RaceSummary[]>([]);
  const [selectedSlug, setSelectedSlug] = useState(searchParams.get('race') ?? '');
  const [raceDetail, setRaceDetail] = useState<RaceDetail | null>(null);
  const [tab, setTab] = useState<'live' | 'csv'>('live');

  // DIY Checkpoint state
  const [checkpointId, setCheckpointId] = useState('');
  const [bibNumber, setBibNumber] = useState('703');
  const [elapsedTime, setElapsedTime] = useState('04:35:00');
  const [liveStandings, setLiveStandings] = useState<LiveStanding[]>([]);
  const [liveFeedback, setLiveFeedback] = useState<string | null>(null);

  // CSV Import state
  const [csvDistanceId, setCsvDistanceId] = useState('');
  const [csvContent, setCsvContent] = useState(SAMPLE_CSV);
  const [importResult, setImportResult] = useState<ImportCsvResponse | null>(null);

  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const loadRaces = async () => {
      try {
        const list = await api.listRaces();
        setRaces(list);
        if (!selectedSlug && list.length > 0) {
          const liveRace = list.find((r) => r.status === 'live') ?? list[0];
          setSelectedSlug(liveRace.slug);
        }
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load races');
      }
    };
    void loadRaces();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!selectedSlug) return;
    const loadDetail = async () => {
      setError(null);
      try {
        const detail = await api.getRaceDetail(selectedSlug);
        setRaceDetail(detail);
        if (detail.checkpoints.length > 0) {
          setCheckpointId(detail.checkpoints[Math.min(2, detail.checkpoints.length - 1)].id);
        } else {
          setCheckpointId('');
        }
        if (detail.distances.length > 0) {
          setCsvDistanceId(detail.distances[0].id);
        }
        const live = await api.getLiveStandings(selectedSlug);
        setLiveStandings(live);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load race details');
      }
    };
    void loadDetail();
  }, [selectedSlug]);

  const handleRecordSplit = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedSlug || !checkpointId) return;
    setBusy(true);
    setError(null);
    setLiveFeedback(null);
    try {
      const updated = await api.recordSplit(selectedSlug, checkpointId, bibNumber, elapsedTime);
      setLiveStandings(updated);
      setLiveFeedback(`Split recorded for bib #${bibNumber} — live standings updated!`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to record split');
    } finally {
      setBusy(false);
    }
  };

  const handleImportCsv = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedSlug || !csvDistanceId) return;
    setBusy(true);
    setError(null);
    setImportResult(null);
    try {
      const result = await api.importCsv(selectedSlug, csvDistanceId, csvContent);
      setImportResult(result);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'CSV import failed');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <p className="text-xs font-bold uppercase tracking-widest text-emerald-400">
          Organizer &amp; Volunteer Tools
        </p>
        <h1 className="mt-1 text-2xl font-extrabold tracking-tight text-white sm:text-3xl">
          Live Timing &amp; Result Importer
        </h1>
        <p className="mt-1 text-sm text-slate-400">
          Record live checkpoint splits from any phone or bulk-import CSV results using the Java{' '}
          <code className="rounded bg-slate-800 px-1.5 py-0.5 text-xs text-emerald-300">
            TimingImporter
          </code>{' '}
          strategy.
        </p>
      </div>

      {/* Race selector + Tab switch */}
      <div className="flex flex-col gap-3 rounded-2xl border border-slate-800 bg-[#131c2b] p-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex-1">
          <label className="text-xs font-semibold text-slate-400">Select Race</label>
          <select
            value={selectedSlug}
            onChange={(e) => setSelectedSlug(e.target.value)}
            className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500 sm:max-w-md"
          >
            {races.map((r) => (
              <option key={r.id} value={r.slug}>
                [{r.status.toUpperCase()}] {r.name} ({r.city})
              </option>
            ))}
          </select>
        </div>

        <div className="inline-flex rounded-xl border border-slate-700/80 bg-[#0b111b] p-1">
          <button
            onClick={() => setTab('live')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold ${
              tab === 'live' ? 'bg-emerald-500 text-slate-950' : 'text-slate-400 hover:text-white'
            }`}
          >
            <Radio className="h-3.5 w-3.5" /> DIY Checkpoint Tapper
          </button>
          <button
            onClick={() => setTab('csv')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold ${
              tab === 'csv' ? 'bg-emerald-500 text-slate-950' : 'text-slate-400 hover:text-white'
            }`}
          >
            <Upload className="h-3.5 w-3.5" /> CSV Importer
          </button>
        </div>
      </div>

      {error && (
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error}
        </div>
      )}

      {tab === 'live' ? (
        <div className="grid gap-6 lg:grid-cols-5">
          <form
            onSubmit={handleRecordSplit}
            className="space-y-4 rounded-2xl border border-slate-800 bg-[#131c2b] p-5 lg:col-span-2"
          >
            <h2 className="text-base font-bold text-white">Record Checkpoint Split</h2>
            <p className="text-xs text-slate-400">
              Try Vitosha 100 Live Demo with bib <span className="font-mono-time text-emerald-300">703</span>{' '}
              at checkpoint <span className="text-amber-300">Чуйпетлово (50 km)</span> to watch Georgi jump into 1st!
            </p>

            {liveFeedback && (
              <div className="flex items-center gap-2 rounded-xl bg-emerald-500/15 px-3 py-2 text-xs font-semibold text-emerald-300">
                <CheckCircle2 className="h-4 w-4 shrink-0" />
                {liveFeedback}
              </div>
            )}

            <div>
              <label className="text-xs font-semibold text-slate-300">Checkpoint</label>
              <select
                required
                value={checkpointId}
                onChange={(e) => setCheckpointId(e.target.value)}
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2.5 text-sm text-white outline-none focus:border-emerald-500"
              >
                {raceDetail?.checkpoints.length === 0 && (
                  <option value="">No checkpoints configured</option>
                )}
                {raceDetail?.checkpoints.map((cp) => (
                  <option key={cp.id} value={cp.id}>
                    #{cp.orderIndex} {cp.name} ({cp.distanceKm} km)
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-300">Runner Bib Number</label>
              <input
                required
                value={bibNumber}
                onChange={(e) => setBibNumber(e.target.value)}
                placeholder="e.g. 703"
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2.5 font-mono-time text-base text-white outline-none focus:border-emerald-500"
              />
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-300">
                Elapsed Time (HH:MM:SS — optional, leave blank for live clock)
              </label>
              <input
                value={elapsedTime}
                onChange={(e) => setElapsedTime(e.target.value)}
                placeholder="e.g. 04:35:00"
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2.5 font-mono-time text-sm text-white outline-none focus:border-emerald-500"
              />
            </div>

            <button
              type="submit"
              disabled={busy || !checkpointId}
              className="w-full rounded-xl bg-emerald-500 py-3 text-sm font-extrabold text-slate-950 transition hover:bg-emerald-400 disabled:opacity-50"
            >
              {busy ? 'Recording...' : 'Record Split & Update Standings'}
            </button>
          </form>

          <div className="overflow-hidden rounded-2xl border border-slate-800 bg-[#131c2b] lg:col-span-3">
            <div className="border-b border-slate-800 px-4 py-3 text-sm font-bold text-white">
              Current Live Standings
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-800 bg-[#0d1522] text-xs uppercase text-slate-400">
                  <tr>
                    <th className="px-4 py-2.5">#</th>
                    <th className="px-4 py-2.5">Bib</th>
                    <th className="px-4 py-2.5">Runner</th>
                    <th className="px-4 py-2.5">Checkpoint</th>
                    <th className="px-4 py-2.5 text-right">Elapsed</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/70">
                  {liveStandings.length === 0 ? (
                    <tr>
                      <td colSpan={5} className="px-4 py-8 text-center text-slate-400">
                        No live splits for this race yet.
                      </td>
                    </tr>
                  ) : (
                    liveStandings.map((s) => (
                      <tr key={`${s.bibNumber}-${s.liveRank}`}>
                        <td className="px-4 py-2.5 font-mono-time font-bold text-emerald-400">
                          {s.liveRank}
                        </td>
                        <td className="px-4 py-2.5 font-mono-time text-slate-300">#{s.bibNumber}</td>
                        <td className="px-4 py-2.5 font-semibold text-white">{s.runnerName}</td>
                        <td className="px-4 py-2.5 text-xs text-amber-300">
                          {s.lastCheckpointName} ({s.lastCheckpointKm} km)
                        </td>
                        <td className="px-4 py-2.5 text-right font-mono-time font-bold text-white">
                          {s.elapsedFormatted}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      ) : (
        <form
          onSubmit={handleImportCsv}
          className="space-y-4 rounded-2xl border border-slate-800 bg-[#131c2b] p-6"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-bold text-white">Bulk Import Race Results (CSV)</h2>
              <p className="text-xs text-slate-400">
                Columns: <code>bib,name,gender,birth_year,club,category,time,status</code> (auto-matches Cyrillic &amp; Latin runner names).
              </p>
            </div>
            <button
              type="button"
              onClick={() => setCsvContent(SAMPLE_CSV)}
              className="rounded-lg border border-slate-700 bg-[#0b111b] px-3 py-1.5 text-xs font-semibold text-slate-200 hover:border-emerald-500"
            >
              Load Sample BG CSV
            </button>
          </div>

          {importResult && (
            <div className="flex items-center gap-2 rounded-xl bg-emerald-500/15 px-4 py-3 text-sm text-emerald-200">
              <CheckCircle2 className="h-5 w-5 shrink-0 text-emerald-400" />
              Imported <strong>{importResult.rowsProcessed}</strong> rows (
              {importResult.runnersCreated} new runner profiles created,{' '}
              {importResult.resultsUpserted} results saved).
            </div>
          )}

          <div>
            <label className="text-xs font-semibold text-slate-300">Target Distance</label>
            <select
              required
              value={csvDistanceId}
              onChange={(e) => setCsvDistanceId(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500 sm:max-w-xs"
            >
              {raceDetail?.distances.map((d) => (
                <option key={d.id} value={d.id}>
                  {d.label} ({d.distanceKm} km)
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="text-xs font-semibold text-slate-300">CSV Content</label>
            <textarea
              rows={7}
              required
              value={csvContent}
              onChange={(e) => setCsvContent(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#0b111b] p-3 font-mono-time text-xs text-slate-100 outline-none focus:border-emerald-500"
            />
          </div>

          <button
            type="submit"
            disabled={busy || !csvDistanceId}
            className="rounded-xl bg-emerald-500 px-5 py-2.5 text-sm font-bold text-slate-950 hover:bg-emerald-400 disabled:opacity-50"
          >
            {busy ? 'Importing...' : 'Import Results to PostgreSQL'}
          </button>
        </form>
      )}
    </div>
  );
}
