import {
  CheckCircle2,
  Clock,
  Play,
  Power,
  Radio,
  RefreshCw,
  Upload,
  Zap,
} from 'lucide-react';
import { FormEvent, useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api } from '../api/client';
import type {
  ImportCsvResponse,
  LiveStanding,
  RaceDetail,
  RaceSummary,
  SyncProvider,
  SyncRun,
  SyncSource,
} from '../types/api';

const SAMPLE_CSV = `bib,name,gender,birth_year,club,category,time,status
401,Стефан Илиев,M,1997,Begach,M20-29,00:18:14,finished
402,Nikolay Georgiev,M,1992,Plovdiv Runners,M30-39,00:19:05,finished
403,Виктория Атанасова,F,2000,5kmrun Sofia,F20-29,00:21:12,finished`;

export function TimingHubPage() {
  const [searchParams] = useSearchParams();
  const [races, setRaces] = useState<RaceSummary[]>([]);
  const [selectedSlug, setSelectedSlug] = useState(searchParams.get('race') ?? '');
  const [raceDetail, setRaceDetail] = useState<RaceDetail | null>(null);
  const [tab, setTab] = useState<'auto' | 'live' | 'csv'>('auto');

  // Auto-Sync Engine state
  const [providers, setProviders] = useState<SyncProvider[]>([]);
  const [syncSources, setSyncSources] = useState<SyncSource[]>([]);
  const [syncRuns, setSyncRuns] = useState<SyncRun[]>([]);
  const [newProviderKey, setNewProviderKey] = useState('http-csv');
  const [newDistanceId, setNewDistanceId] = useState('');
  const [newSourceUrl, setNewSourceUrl] = useState('');
  const [newPollSeconds, setNewPollSeconds] = useState('30');
  const [syncFeedback, setSyncFeedback] = useState<string | null>(null);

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

  const loadSyncData = async () => {
    try {
      const [prov, src, runs] = await Promise.all([
        api.listSyncProviders(),
        api.listSyncSources(),
        api.listSyncRuns(15),
      ]);
      setProviders(prov);
      setSyncSources(src);
      setSyncRuns(runs);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load automation engine data');
    }
  };

  useEffect(() => {
    const loadInitial = async () => {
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
      await loadSyncData();
    };
    void loadInitial();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Poll sync audit logs every 5 seconds while on Auto-Sync tab and any source is enabled
  useEffect(() => {
    if (tab !== 'auto') return;
    const anyEnabled = syncSources.some((s) => s.enabled);
    if (!anyEnabled) return;

    const timer = setInterval(() => {
      void loadSyncData();
    }, 5000);
    return () => clearInterval(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tab, syncSources]);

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
          setNewDistanceId(detail.distances[0].id);
        }
        const live = await api.getLiveStandings(selectedSlug);
        setLiveStandings(live);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Failed to load race details');
      }
    };
    void loadDetail();
  }, [selectedSlug]);

  const handleToggleSource = async (source: SyncSource) => {
    setBusy(true);
    setError(null);
    setSyncFeedback(null);
    try {
      await api.toggleSyncSource(source.id, !source.enabled);
      await loadSyncData();
      setSyncFeedback(
        !source.enabled
          ? `Auto-Sync ENABLED for ${source.raceName} (Spring @Scheduled polls every ${source.pollIntervalSeconds}s).`
          : `Auto-Sync PAUSED for ${source.raceName}.`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to toggle sync source');
    } finally {
      setBusy(false);
    }
  };

  const handleRunSyncNow = async (source: SyncSource) => {
    setBusy(true);
    setError(null);
    setSyncFeedback(null);
    try {
      const run = await api.runSyncSource(source.id);
      await loadSyncData();
      if (selectedSlug === source.raceSlug) {
        setLiveStandings(await api.getLiveStandings(selectedSlug));
      }
      setSyncFeedback(`${run.status.toUpperCase()}: ${run.message ?? 'Sync finished'}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Manual sync failed');
    } finally {
      setBusy(false);
    }
  };

  const handleCreateSyncSource = async (e: FormEvent) => {
    e.preventDefault();
    if (!newDistanceId) return;
    setBusy(true);
    setError(null);
    setSyncFeedback(null);
    try {
      await api.createSyncSource({
        raceDistanceId: newDistanceId,
        providerKey: newProviderKey,
        sourceUrl: newSourceUrl.trim() || undefined,
        enabled: true,
        pollIntervalSeconds: Number(newPollSeconds) || 30,
      });
      setNewSourceUrl('');
      await loadSyncData();
      setSyncFeedback('Automated feed source connected and saved to PostgreSQL.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create sync source');
    } finally {
      setBusy(false);
    }
  };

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

  const selectedProvider = providers.find((p) => p.providerKey === newProviderKey);

  return (
    <div className="space-y-6">
      <div>
        <p className="text-xs font-bold uppercase tracking-widest text-emerald-400">
          Automation &amp; Timing Center
        </p>
        <h1 className="mt-1 text-2xl font-extrabold tracking-tight text-white sm:text-3xl">
          Live Timing &amp; Auto-Sync Engine
        </h1>
        <p className="mt-1 text-sm text-slate-400">
          Automated Java <code className="rounded bg-slate-800 px-1.5 py-0.5 text-xs text-emerald-300">@Scheduled</code>{' '}
          feed polling, volunteer checkpoint tapping, and CSV imports.
        </p>
      </div>

      {/* Mode Switch Bar */}
      <div className="flex flex-col gap-3 rounded-2xl border border-slate-800 bg-[#111927] p-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex flex-wrap gap-1 rounded-xl border border-slate-800 bg-[#080d16] p-1">
          <button
            onClick={() => setTab('auto')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'auto' ? 'bg-emerald-500 text-slate-950' : 'text-slate-400 hover:text-white'
            }`}
          >
            <Zap className="h-3.5 w-3.5" /> Auto-Sync Engine
          </button>
          <button
            onClick={() => setTab('live')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'live' ? 'bg-emerald-500 text-slate-950' : 'text-slate-400 hover:text-white'
            }`}
          >
            <Radio className="h-3.5 w-3.5" /> DIY Checkpoint Tapper
          </button>
          <button
            onClick={() => setTab('csv')}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-bold transition ${
              tab === 'csv' ? 'bg-emerald-500 text-slate-950' : 'text-slate-400 hover:text-white'
            }`}
          >
            <Upload className="h-3.5 w-3.5" /> Manual CSV
          </button>
        </div>

        <select
          value={selectedSlug}
          onChange={(e) => setSelectedSlug(e.target.value)}
          className="w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-xs font-semibold text-white outline-none focus:border-emerald-500 sm:max-w-xs"
        >
          {races.map((r) => (
            <option key={r.id} value={r.slug}>
              [{r.status.toUpperCase()}] {r.name}
            </option>
          ))}
        </select>
      </div>

      {error && (
        <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-200">
          {error}
        </div>
      )}

      {/* TAB 1: AUTOMATED SYNC ENGINE */}
      {tab === 'auto' && (
        <div className="space-y-6">
          {syncFeedback && (
            <div className="flex items-center gap-2 rounded-xl border border-emerald-500/30 bg-emerald-500/15 px-4 py-3 text-sm text-emerald-200">
              <CheckCircle2 className="h-5 w-5 shrink-0 text-emerald-400" />
              {syncFeedback}
            </div>
          )}

          {/* Active Sync Sources */}
          <div className="grid gap-6 lg:grid-cols-5">
            <div className="space-y-3 lg:col-span-3">
              <div className="flex items-center justify-between">
                <h2 className="text-sm font-extrabold uppercase tracking-wider text-slate-300">
                  Configured Automated Feeds ({syncSources.length})
                </h2>
                <button
                  onClick={() => void loadSyncData()}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-[#111927] px-2.5 py-1 text-xs font-semibold text-slate-300 hover:border-emerald-500"
                >
                  <RefreshCw className="h-3.5 w-3.5" /> Refresh
                </button>
              </div>

              {syncSources.length === 0 ? (
                <div className="rounded-2xl border border-slate-800 bg-[#111927] p-6 text-sm text-slate-400">
                  No automated sync sources configured yet. Add one on the right.
                </div>
              ) : (
                <div className="space-y-3">
                  {syncSources.map((src) => (
                    <div
                      key={src.id}
                      className={`rounded-2xl border p-4 transition ${
                        src.enabled
                          ? 'border-emerald-500/40 bg-emerald-500/5'
                          : 'border-slate-800 bg-[#111927]'
                      }`}
                    >
                      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                        <div>
                          <div className="flex flex-wrap items-center gap-2">
                            <Link
                              to={`/races/${src.raceSlug}`}
                              className="text-base font-bold text-white hover:text-emerald-300"
                            >
                              {src.raceName}
                            </Link>
                            <span className="rounded bg-slate-800 px-2 py-0.5 text-xs font-semibold text-slate-300">
                              {src.distanceLabel}
                            </span>
                            <span className="rounded bg-cyan-500/15 px-2 py-0.5 font-mono-time text-[11px] font-bold text-cyan-300">
                              {src.providerKey}
                            </span>
                          </div>
                          <div className="mt-1.5 flex flex-wrap items-center gap-3 text-xs text-slate-400">
                            <span className="inline-flex items-center gap-1">
                              <Clock className="h-3.5 w-3.5 text-slate-500" />
                              Every {src.pollIntervalSeconds}s
                            </span>
                            <span>
                              Last sync:{' '}
                              {src.lastSyncedAt
                                ? new Date(src.lastSyncedAt).toLocaleTimeString('bg-BG')
                                : 'Never'}
                            </span>
                            {src.sourceUrl && (
                              <span className="max-w-xs truncate text-slate-500">
                                {src.sourceUrl}
                              </span>
                            )}
                          </div>
                        </div>

                        <div className="flex items-center gap-2">
                          <button
                            onClick={() => void handleToggleSource(src)}
                            disabled={busy}
                            className={`inline-flex items-center gap-1.5 rounded-xl px-3 py-2 text-xs font-bold transition ${
                              src.enabled
                                ? 'bg-emerald-500 text-slate-950 hover:bg-emerald-400'
                                : 'border border-slate-700 bg-[#080d16] text-slate-300 hover:border-emerald-500'
                            }`}
                          >
                            <Power className="h-3.5 w-3.5" />
                            {src.enabled ? 'Auto-Poll ON' : 'Auto-Poll OFF'}
                          </button>

                          <button
                            onClick={() => void handleRunSyncNow(src)}
                            disabled={busy}
                            className="inline-flex items-center gap-1.5 rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-xs font-bold text-emerald-300 hover:border-emerald-500 disabled:opacity-50"
                          >
                            <Play className="h-3.5 w-3.5" />
                            Run Now
                          </button>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            {/* Connect New External Feed Form */}
            <form
              onSubmit={handleCreateSyncSource}
              className="space-y-3.5 rounded-2xl border border-slate-800 bg-[#111927] p-5 lg:col-span-2"
            >
              <h2 className="text-base font-bold text-white">Connect Automated Feed</h2>
              <p className="text-xs text-slate-400">
                Attach a <code className="text-emerald-300">TimingFeedProvider</code> adapter to any
                race distance so the Java scheduler syncs it automatically.
              </p>

              <div>
                <label className="text-xs font-semibold text-slate-300">Provider Adapter</label>
                <select
                  value={newProviderKey}
                  onChange={(e) => setNewProviderKey(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
                >
                  {providers.map((p) => (
                    <option key={p.providerKey} value={p.providerKey}>
                      {p.displayName}
                    </option>
                  ))}
                </select>
                {selectedProvider && (
                  <p className="mt-1 text-[11px] text-slate-400">{selectedProvider.description}</p>
                )}
              </div>

              <div>
                <label className="text-xs font-semibold text-slate-300">
                  Target Distance ({raceDetail?.name})
                </label>
                <select
                  required
                  value={newDistanceId}
                  onChange={(e) => setNewDistanceId(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
                >
                  {raceDetail?.distances.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.label} ({d.distanceKm} km)
                    </option>
                  ))}
                </select>
              </div>

              {selectedProvider?.requiresSourceUrl && (
                <div>
                  <label className="text-xs font-semibold text-slate-300">Remote Feed URL</label>
                  <input
                    required
                    type="url"
                    value={newSourceUrl}
                    onChange={(e) => setNewSourceUrl(e.target.value)}
                    placeholder="https://organizer.bg/results.csv"
                    className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500"
                  />
                </div>
              )}

              <div>
                <label className="text-xs font-semibold text-slate-300">
                  Poll Interval (seconds)
                </label>
                <input
                  type="number"
                  min={5}
                  required
                  value={newPollSeconds}
                  onChange={(e) => setNewPollSeconds(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 font-mono-time text-sm text-white outline-none focus:border-emerald-500"
                />
              </div>

              <button
                type="submit"
                disabled={busy || !newDistanceId}
                className="w-full rounded-xl bg-emerald-500 py-2.5 text-sm font-extrabold text-slate-950 transition hover:bg-emerald-400 disabled:opacity-50"
              >
                Save &amp; Enable Auto-Sync
              </button>
            </form>
          </div>

          {/* Sync Audit Log Table */}
          <div className="overflow-hidden rounded-2xl border border-slate-800 bg-[#111927]">
            <div className="flex items-center justify-between border-b border-slate-800 px-4 py-3">
              <span className="text-sm font-bold text-white">
                Sync Audit Log (PostgreSQL <code className="text-xs text-emerald-300">sync_runs</code>)
              </span>
              <span className="text-xs text-slate-400">Latest {syncRuns.length} runs</span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-800 bg-[#0b1220] uppercase tracking-wider text-slate-400">
                  <tr>
                    <th className="px-4 py-2.5">Time</th>
                    <th className="px-4 py-2.5">Race</th>
                    <th className="px-4 py-2.5">Trigger</th>
                    <th className="px-4 py-2.5">Status</th>
                    <th className="px-4 py-2.5 text-right">Records</th>
                    <th className="px-4 py-2.5">Details</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/70">
                  {syncRuns.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="px-4 py-8 text-center text-slate-400">
                        No sync runs recorded yet. Click <strong>Run Now</strong> or toggle{' '}
                        <strong>Auto-Poll ON</strong> above!
                      </td>
                    </tr>
                  ) : (
                    syncRuns.map((run) => (
                      <tr key={run.id} className="hover:bg-slate-800/40">
                        <td className="whitespace-nowrap px-4 py-2.5 font-mono-time text-slate-400">
                          {new Date(run.startedAt).toLocaleTimeString('bg-BG')}
                        </td>
                        <td className="px-4 py-2.5 font-semibold text-white">
                          <Link to={`/races/${run.raceSlug}`} className="hover:text-emerald-300">
                            {run.raceName}
                          </Link>{' '}
                          <span className="text-slate-500">({run.providerKey})</span>
                        </td>
                        <td className="px-4 py-2.5 uppercase text-slate-400">{run.triggerType}</td>
                        <td className="px-4 py-2.5">
                          <span
                            className={`rounded-full px-2 py-0.5 font-bold uppercase ${
                              run.status === 'success'
                                ? 'bg-emerald-500/15 text-emerald-300'
                                : run.status === 'failed'
                                  ? 'bg-rose-500/15 text-rose-300'
                                  : 'bg-slate-700/70 text-slate-300'
                            }`}
                          >
                            {run.status}
                          </span>
                        </td>
                        <td className="px-4 py-2.5 text-right font-mono-time font-bold text-white">
                          {run.recordsProcessed}
                        </td>
                        <td className="px-4 py-2.5 text-slate-300">{run.message ?? '—'}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {/* TAB 2: DIY CHECKPOINT TAPPER */}
      {tab === 'live' && (
        <div className="grid gap-6 lg:grid-cols-5">
          <form
            onSubmit={handleRecordSplit}
            className="space-y-4 rounded-2xl border border-slate-800 bg-[#111927] p-5 lg:col-span-2"
          >
            <h2 className="text-base font-bold text-white">Record Checkpoint Split</h2>
            <p className="text-xs text-slate-400">
              For small local races without chip timing: tap bib numbers as runners pass each checkpoint.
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
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2.5 text-sm text-white outline-none focus:border-emerald-500"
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
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2.5 font-mono-time text-base text-white outline-none focus:border-emerald-500"
              />
            </div>

            <div>
              <label className="text-xs font-semibold text-slate-300">
                Elapsed Time (HH:MM:SS — optional)
              </label>
              <input
                value={elapsedTime}
                onChange={(e) => setElapsedTime(e.target.value)}
                placeholder="e.g. 04:35:00"
                className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2.5 font-mono-time text-sm text-white outline-none focus:border-emerald-500"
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

          <div className="overflow-hidden rounded-2xl border border-slate-800 bg-[#111927] lg:col-span-3">
            <div className="border-b border-slate-800 px-4 py-3 text-sm font-bold text-white">
              Current Live Standings
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-slate-800 bg-[#0b1220] text-xs uppercase text-slate-400">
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
      )}

      {/* TAB 3: MANUAL CSV IMPORTER */}
      {tab === 'csv' && (
        <form
          onSubmit={handleImportCsv}
          className="space-y-4 rounded-2xl border border-slate-800 bg-[#111927] p-6"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div>
              <h2 className="text-base font-bold text-white">Bulk Import Race Results (CSV)</h2>
              <p className="text-xs text-slate-400">
                Columns: <code>bib,name,gender,birth_year,club,category,time,status</code> (auto-matches Cyrillic &amp; Latin names).
              </p>
            </div>
            <button
              type="button"
              onClick={() => setCsvContent(SAMPLE_CSV)}
              className="rounded-lg border border-slate-700 bg-[#080d16] px-3 py-1.5 text-xs font-semibold text-slate-200 hover:border-emerald-500"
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
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] px-3 py-2 text-sm text-white outline-none focus:border-emerald-500 sm:max-w-xs"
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
              className="mt-1 w-full rounded-xl border border-slate-700 bg-[#080d16] p-3 font-mono-time text-xs text-slate-100 outline-none focus:border-emerald-500"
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
