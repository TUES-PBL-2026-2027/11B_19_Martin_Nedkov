import type {
  AuthMessage,
  AuthResponse,
  AuthUser,
  BackfillStatus,
  ClaimRequest,
  CreateRacePayload,
  DataQualityAudit,
  DiscoveryResponse,
  HomeOverview,
  ImportCsvResponse,
  LeaderboardEntry,
  LiveStanding,
  PrivacyRemovalRequest,
  RaceDetail,
  RaceSummary,
  RankingsResponse,
  RunnerDirectoryPage,
  RunnerProfile,
  RunnerSummary,
  StravaStatus,
  StravaSyncResponse,
  SyncProvider,
  SyncRun,
  SyncSource,
} from '../types/api';

const API_BASE = (import.meta.env.VITE_API_BASE ?? '').replace(/\/+$/, '');
const TOKEN_STORAGE_KEY = 'runscore_auth_token';

export function getStoredToken(): string | null {
  try {
    return localStorage.getItem(TOKEN_STORAGE_KEY);
  } catch {
    return null;
  }
}

export function setStoredToken(token: string): void {
  try {
    localStorage.setItem(TOKEN_STORAGE_KEY, token);
  } catch {
    // ignore storage quota errors
  }
}

export function clearStoredToken(): void {
  try {
    localStorage.removeItem(TOKEN_STORAGE_KEY);
  } catch {
    // ignore
  }
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const token = getStoredToken();
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(init?.headers as Record<string, string> | undefined),
  };
  if (token && !headers['Authorization']) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  const method = (init?.method ?? 'GET').toUpperCase();
  // Safe to retry ANY method on 502/503/504 or pre-response network failure (server never processed it while asleep)
  const maxAttempts = 4;
  const retryDelaysMs = [2500, 5000, 8000];

  let lastError: Error | null = null;
  for (let attempt = 0; attempt < maxAttempts; attempt++) {
    const controller = new AbortController();
    // Allow up to 55s on first cold-start attempt so Render wakes cleanly in one round-trip
    const timeoutId = setTimeout(() => controller.abort(), attempt === 0 ? 55000 : 35000);
    try {
      const res = await fetch(`${API_BASE}${path}`, {
        ...init,
        headers,
        signal: init?.signal ?? controller.signal,
      });
      clearTimeout(timeoutId);

      if (res.ok) {
        return (await res.json()) as T;
      }

      if ([502, 503, 504].includes(res.status) && attempt < maxAttempts - 1) {
        await sleep(retryDelaysMs[attempt] ?? 5000);
        continue;
      }

      let message = `Request failed (${res.status})`;
      try {
        const err = (await res.json()) as { message?: string };
        if (err.message) message = err.message;
      } catch {
        // keep default error message
      }
      throw new Error(message);
    } catch (err) {
      clearTimeout(timeoutId);
      const isAbort = err instanceof DOMException && err.name === 'AbortError';
      const isNetworkError = err instanceof TypeError || isAbort;
      if (isNetworkError && attempt < maxAttempts - 1) {
        // Wake the Render container cleanly before retrying
        if (method !== 'GET') {
          await fetch(`${API_BASE}/api/health`).catch(() => {});
        }
        await sleep(retryDelaysMs[attempt] ?? 5000);
        continue;
      }
      lastError =
        isNetworkError
          ? new Error('Server is waking up — please try again in a few seconds.')
          : err instanceof Error
            ? err
            : new Error('Request failed');
      break;
    }
  }

  throw lastError ?? new Error('Request failed');
}

export const api = {
  warmup(): void {
    fetch(`${API_BASE}/api/health`).catch(() => {});
  },

  register(payload: { email: string; password: string; displayName: string }): Promise<AuthResponse> {
    return request<AuthResponse>('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  login(payload: { email: string; password: string }): Promise<AuthResponse> {
    return request<AuthResponse>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  me(): Promise<AuthUser> {
    return request<AuthUser>('/api/auth/me');
  },

  verifyEmail(payload: { email?: string; code: string }): Promise<AuthMessage> {
    return request<AuthMessage>('/api/auth/verify-email', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  resendVerification(): Promise<AuthMessage> {
    return request<AuthMessage>('/api/auth/resend-verification', {
      method: 'POST',
    });
  },

  forgotPassword(email: string): Promise<AuthMessage> {
    return request<AuthMessage>('/api/auth/forgot-password', {
      method: 'POST',
      body: JSON.stringify({ email }),
    });
  },

  resetPassword(payload: {
    email: string;
    code: string;
    newPassword: string;
  }): Promise<AuthMessage> {
    return request<AuthMessage>('/api/auth/reset-password', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  listRaces(params?: { status?: string; surface?: string; q?: string }): Promise<RaceSummary[]> {
    const search = new URLSearchParams();
    if (params?.status) search.set('status', params.status);
    if (params?.surface) search.set('surface', params.surface);
    if (params?.q) search.set('q', params.q);
    const qs = search.toString();
    return request<RaceSummary[]>(`/api/races${qs ? `?${qs}` : ''}`);
  },

  getRaceDetail(slug: string): Promise<RaceDetail> {
    return request<RaceDetail>(`/api/races/${encodeURIComponent(slug)}`);
  },

  createRace(payload: CreateRacePayload): Promise<RaceDetail> {
    return request<RaceDetail>('/api/races', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  getLeaderboard(
    slug: string,
    params?: { distanceId?: string; gender?: string; q?: string }
  ): Promise<LeaderboardEntry[]> {
    const search = new URLSearchParams();
    if (params?.distanceId) search.set('distanceId', params.distanceId);
    if (params?.gender) search.set('gender', params.gender);
    if (params?.q) search.set('q', params.q);
    const qs = search.toString();
    return request<LeaderboardEntry[]>(
      `/api/races/${encodeURIComponent(slug)}/leaderboard${qs ? `?${qs}` : ''}`
    );
  },

  getLiveStandings(slug: string, distanceId?: string): Promise<LiveStanding[]> {
    const qs = distanceId ? `?distanceId=${encodeURIComponent(distanceId)}` : '';
    return request<LiveStanding[]>(`/api/races/${encodeURIComponent(slug)}/live${qs}`);
  },

  searchRunners(q?: string): Promise<RunnerSummary[]> {
    const qs = q ? `?q=${encodeURIComponent(q)}` : '';
    return request<RunnerSummary[]>(`/api/runners${qs}`);
  },

  getRunnerDirectory(params?: {
    q?: string;
    gender?: string;
    city?: string;
    claimedOnly?: boolean;
    page?: number;
    pageSize?: number;
  }): Promise<RunnerDirectoryPage> {
    const search = new URLSearchParams();
    if (params?.q) search.set('q', params.q);
    if (params?.gender) search.set('gender', params.gender);
    if (params?.city && params.city !== 'All') search.set('city', params.city);
    if (params?.claimedOnly) search.set('claimedOnly', 'true');
    if (params?.page) search.set('page', String(params.page));
    if (params?.pageSize) search.set('pageSize', String(params.pageSize));
    const qs = search.toString();
    return request<RunnerDirectoryPage>(`/api/runners/directory${qs ? `?${qs}` : ''}`);
  },

  claimRunnerWithGpx(slug: string, gpxContent: string, fileName?: string): Promise<RunnerProfile> {
    return request<RunnerProfile>(`/api/runners/${encodeURIComponent(slug)}/claim-gpx`, {
      method: 'POST',
      body: JSON.stringify({ gpxContent, fileName }),
    });
  },

  submitManualClaimRequest(slug: string, note: string): Promise<RunnerProfile> {
    return request<RunnerProfile>(`/api/runners/${encodeURIComponent(slug)}/claim-request`, {
      method: 'POST',
      body: JSON.stringify({ note }),
    });
  },

  unlinkRaceResult(slug: string, resultId: string): Promise<RunnerProfile> {
    return request<RunnerProfile>(
      `/api/runners/${encodeURIComponent(slug)}/results/${encodeURIComponent(resultId)}/unlink`,
      { method: 'POST' }
    );
  },

  listClaimRequests(status = 'pending'): Promise<ClaimRequest[]> {
    return request<ClaimRequest[]>(
      `/api/runners/claim-requests?status=${encodeURIComponent(status)}`
    );
  },

  reviewClaimRequest(
    claimId: string,
    approve: boolean,
    reviewerNote?: string
  ): Promise<ClaimRequest> {
    return request<ClaimRequest>(
      `/api/runners/claim-requests/${encodeURIComponent(claimId)}/review`,
      {
        method: 'POST',
        body: JSON.stringify({ approve, reviewerNote: reviewerNote?.trim() || undefined }),
      }
    );
  },

  createRunner(payload: {
    fullName: string;
    gender: string;
    birthYear?: number;
    city?: string;
    club?: string;
    bio?: string;
  }): Promise<RunnerProfile> {
    return request<RunnerProfile>('/api/runners', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  getRunnerProfile(slug: string): Promise<RunnerProfile> {
    return request<RunnerProfile>(`/api/runners/${encodeURIComponent(slug)}`);
  },

  claimRunner(slug: string, bibOrFiveKmId?: string): Promise<RunnerProfile> {
    return request<RunnerProfile>(`/api/runners/${encodeURIComponent(slug)}/claim`, {
      method: 'POST',
      body: JSON.stringify({ bibOrFiveKmId: bibOrFiveKmId?.trim() || undefined }),
    });
  },

  updateRunnerProfile(
    slug: string,
    payload: { birthYear?: number | null; city?: string; club?: string; bio?: string }
  ): Promise<RunnerProfile> {
    return request<RunnerProfile>(`/api/runners/${encodeURIComponent(slug)}`, {
      method: 'PUT',
      body: JSON.stringify(payload),
    });
  },

  addPersonalRecord(
    slug: string,
    payload: {
      distanceLabel: string;
      distanceKm: number;
      time: string;
      achievedDate: string;
      eventName?: string;
      proofUrl?: string;
    }
  ): Promise<RunnerProfile> {
    return request<RunnerProfile>(`/api/runners/${encodeURIComponent(slug)}/prs`, {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  deletePersonalRecord(slug: string, recordId: string): Promise<RunnerProfile> {
    return request<RunnerProfile>(
      `/api/runners/${encodeURIComponent(slug)}/prs/${encodeURIComponent(recordId)}`,
      { method: 'DELETE' }
    );
  },

  updateRunnerPrivacy(slug: string, hidden: boolean): Promise<RunnerProfile> {
    return request<RunnerProfile>(`/api/runners/${encodeURIComponent(slug)}/privacy`, {
      method: 'PATCH',
      body: JSON.stringify({ hidden }),
    });
  },

  submitPrivacyRemovalRequest(
    slug: string,
    payload: { requesterName: string; requesterEmail: string; reason?: string }
  ): Promise<PrivacyRemovalRequest> {
    return request<PrivacyRemovalRequest>(
      `/api/runners/${encodeURIComponent(slug)}/privacy-request`,
      {
        method: 'POST',
        body: JSON.stringify({
          requesterName: payload.requesterName.trim(),
          requesterEmail: payload.requesterEmail.trim(),
          reason: payload.reason?.trim() || undefined,
        }),
      }
    );
  },

  listPrivacyRemovalRequests(status = 'pending'): Promise<PrivacyRemovalRequest[]> {
    return request<PrivacyRemovalRequest[]>(
      `/api/runners/privacy-requests?status=${encodeURIComponent(status)}`
    );
  },

  reviewPrivacyRemovalRequest(
    requestId: string,
    approve: boolean,
    reviewerNote?: string
  ): Promise<PrivacyRemovalRequest> {
    return request<PrivacyRemovalRequest>(
      `/api/runners/privacy-requests/${encodeURIComponent(requestId)}/review`,
      {
        method: 'POST',
        body: JSON.stringify({ approve, reviewerNote: reviewerNote?.trim() || undefined }),
      }
    );
  },

  getStravaStatus(): Promise<StravaStatus> {
    return request<StravaStatus>('/api/strava/status');
  },

  getStravaConnectUrl(slug: string): Promise<{ authorizeUrl: string }> {
    return request<{ authorizeUrl: string }>(`/api/strava/connect/${encodeURIComponent(slug)}`);
  },

  getStravaClaimUrl(slug: string): Promise<{ authorizeUrl: string }> {
    return request<{ authorizeUrl: string }>(
      `/api/strava/claim-connect/${encodeURIComponent(slug)}`
    );
  },

  syncStrava(slug: string): Promise<StravaSyncResponse> {
    return request<StravaSyncResponse>(`/api/strava/sync/${encodeURIComponent(slug)}`, {
      method: 'POST',
    });
  },

  importCsv(slug: string, raceDistanceId: string, csvContent: string): Promise<ImportCsvResponse> {
    return request<ImportCsvResponse>(`/api/timing/races/${encodeURIComponent(slug)}/import-csv`, {
      method: 'POST',
      body: JSON.stringify({ raceDistanceId, csvContent }),
    });
  },

  async importPdf(slug: string, raceDistanceId: string, file: File): Promise<ImportCsvResponse> {
    const token = getStoredToken();
    const form = new FormData();
    form.append('file', file);
    const headers: Record<string, string> = {};
    if (token) {
      headers['Authorization'] = `Bearer ${token}`;
    }
    const res = await fetch(
      `${API_BASE}/api/timing/races/${encodeURIComponent(slug)}/import-pdf?raceDistanceId=${encodeURIComponent(raceDistanceId)}`,
      {
        method: 'POST',
        headers,
        body: form,
      }
    );
    if (!res.ok) {
      let message = `PDF import failed (${res.status})`;
      try {
        const err = (await res.json()) as { message?: string };
        if (err.message) message = err.message;
      } catch {
        // keep default
      }
      throw new Error(message);
    }
    return (await res.json()) as ImportCsvResponse;
  },

  recordSplit(
    slug: string,
    checkpointId: string,
    bibNumber: string,
    elapsedTime?: string
  ): Promise<LiveStanding[]> {
    return request<LiveStanding[]>(`/api/timing/races/${encodeURIComponent(slug)}/splits`, {
      method: 'POST',
      body: JSON.stringify({
        checkpointId,
        bibNumber,
        elapsedTime: elapsedTime?.trim() || undefined,
      }),
    });
  },

  listSyncProviders(): Promise<SyncProvider[]> {
    return request<SyncProvider[]>('/api/sync/providers');
  },

  listSyncSources(): Promise<SyncSource[]> {
    return request<SyncSource[]>('/api/sync/sources');
  },

  createSyncSource(payload: {
    raceDistanceId: string;
    providerKey: string;
    sourceUrl?: string;
    enabled: boolean;
    pollIntervalSeconds: number;
  }): Promise<SyncSource> {
    return request<SyncSource>('/api/sync/sources', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  toggleSyncSource(id: string, enabled: boolean): Promise<SyncSource> {
    return request<SyncSource>(`/api/sync/sources/${encodeURIComponent(id)}/toggle`, {
      method: 'PATCH',
      body: JSON.stringify({ enabled }),
    });
  },

  runSyncSource(id: string): Promise<SyncRun> {
    return request<SyncRun>(`/api/sync/sources/${encodeURIComponent(id)}/run`, {
      method: 'POST',
    });
  },

  listSyncRuns(limit = 20): Promise<SyncRun[]> {
    return request<SyncRun[]>(`/api/sync/runs?limit=${limit}`);
  },

  discoverBulgarianRaces(maxEvents = 12, syncResults = true): Promise<DiscoveryResponse> {
    return request<DiscoveryResponse>(
      `/api/sync/discover?maxEvents=${maxEvents}&syncResults=${syncResults}`,
      { method: 'POST' }
    );
  },

  backfillHistoricalArchive(
    yearsBack = 3,
    maxEvents = 30,
    syncResults = true
  ): Promise<BackfillStatus> {
    return request<BackfillStatus>(
      `/api/sync/backfill?yearsBack=${yearsBack}&maxEvents=${maxEvents}&syncResults=${syncResults}`,
      { method: 'POST' }
    );
  },

  getBackfillStatus(): Promise<BackfillStatus> {
    return request<BackfillStatus>('/api/sync/backfill/status');
  },

  getDataQualityAudit(): Promise<DataQualityAudit> {
    return request<DataQualityAudit>('/api/sync/audit');
  },

  getHomeOverview(): Promise<HomeOverview> {
    return request<HomeOverview>('/api/home');
  },

  getRankings(params: {
    category: string;
    gender: string;
    year?: number;
    limit?: number;
  }): Promise<RankingsResponse> {
    const search = new URLSearchParams();
    search.set('category', params.category);
    search.set('gender', params.gender);
    if (params.year !== undefined) search.set('year', String(params.year));
    if (params.limit !== undefined) search.set('limit', String(params.limit));
    return request<RankingsResponse>(`/api/rankings?${search.toString()}`);
  },
};
