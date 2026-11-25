export interface RaceDistance {
  id: string;
  label: string;
  distanceKm: number;
  elevationGainM: number;
  difficultyIndex: number;
  startTime: string | null;
}

export interface RaceSummary {
  id: string;
  slug: string;
  name: string;
  city: string;
  region: string | null;
  startDate: string;
  surface: 'road' | 'trail' | 'track';
  surfaceBadge: string;
  status: 'upcoming' | 'live' | 'completed' | 'cancelled';
  organizerName: string | null;
  maxDifficultyIndex: number;
  distances: RaceDistance[];
}

export interface Checkpoint {
  id: string;
  raceDistanceId: string;
  name: string;
  distanceKm: number;
  orderIndex: number;
}

export interface RaceDetail extends RaceSummary {
  websiteUrl: string | null;
  registrationUrl: string | null;
  timingSourceUrl: string | null;
  checkpoints: Checkpoint[];
}

export interface LeaderboardEntry {
  resultId: string;
  runnerId: string;
  runnerSlug: string;
  bibNumber: string | null;
  runnerName: string;
  gender: string;
  club: string | null;
  category: string | null;
  status: string;
  distanceLabel: string;
  distanceKm: number;
  finishTimeMs: number | null;
  finishTimeFormatted: string | null;
  pacePerKm: string | null;
  overallRank: number | null;
  genderRank: number | null;
  categoryRank: number | null;
}

export interface LiveStanding {
  liveRank: number;
  bibNumber: string | null;
  runnerName: string;
  gender: string;
  club: string | null;
  status: string;
  distanceLabel: string;
  lastCheckpointName: string;
  lastCheckpointKm: number;
  elapsedMs: number;
  elapsedFormatted: string;
  currentPacePerKm: string | null;
  recordedAt: string;
}

export interface RunnerSummary {
  id: string;
  slug: string;
  displayName: string;
  gender: string;
  birthYear: number | null;
  city: string | null;
  club: string | null;
  hidden: boolean;
}

export interface RunnerPb {
  id: string | null;
  distanceKm: number;
  distanceLabel: string;
  pbTimeMs: number;
  pbFormatted: string;
  pbPacePerKm: string;
  raceName: string | null;
  achievedOn: string;
  verificationSource: 'official_race' | 'strava' | 'self_reported';
  proofUrl: string | null;
}

export interface RunnerHistory {
  raceSlug: string;
  raceName: string;
  startDate: string;
  distanceLabel: string;
  distanceKm: number;
  bibNumber: string | null;
  status: string;
  finishTimeFormatted: string | null;
  pacePerKm: string | null;
  overallRank: number | null;
  genderRank: number | null;
  category: string | null;
}

export interface RunnerProfile extends RunnerSummary {
  bio: string | null;
  claimed: boolean;
  ownedByCurrentUser: boolean;
  stravaConnected: boolean;
  stravaAthleteId: number | null;
  performanceIndexPct: number | null;
  performanceIndexPoints: number | null;
  performanceTier: string | null;
  personalBests: RunnerPb[];
  raceHistory: RunnerHistory[];
}

export interface RankingEntry {
  rank: number;
  runnerSlug: string;
  runnerName: string;
  gender: string;
  club: string | null;
  city: string | null;
  bestRaceSlug: string;
  bestRaceName: string;
  bestRaceDate: string;
  distanceLabel: string;
  distanceKm: number;
  elevationGainM: number;
  surface: string;
  finishTimeFormatted: string;
  pacePerKm: string | null;
  performancePct: number;
  indexPoints: number;
  tier: string;
  oppositeGenderEquivFormatted: string;
  targetDistanceLabel: string;
  targetDistanceEquivFormatted: string;
  racesLast3Years: number;
}

export interface AuthUser {
  id: string;
  email: string;
  displayName: string;
  role: string;
  claimedRunnerSlug: string | null;
  claimedRunnerName: string | null;
}

export interface AuthResponse {
  token: string;
  user: AuthUser;
}

export interface StravaStatus {
  configured: boolean;
  authorizeUrlTemplate: string | null;
}

export interface StravaSyncResponse {
  runnerSlug: string;
  activitiesScanned: number;
  verifiedPrsSaved: number;
  message: string;
}

export interface CreateRacePayload {
  name: string;
  city: string;
  region?: string;
  startDate: string;
  surface: 'road' | 'trail' | 'track';
  status?: 'upcoming' | 'live' | 'completed';
  organizerName?: string;
  websiteUrl?: string;
  registrationUrl?: string;
  distances: Array<{
    label: string;
    distanceKm: number;
    elevationGainM: number;
  }>;
}

export interface ImportCsvResponse {
  raceSlug: string;
  rowsProcessed: number;
  runnersCreated: number;
  resultsUpserted: number;
}

export interface SyncProvider {
  providerKey: string;
  displayName: string;
  description: string;
  requiresSourceUrl: boolean;
}

export interface SyncSource {
  id: string;
  raceDistanceId: string;
  raceSlug: string;
  raceName: string;
  distanceLabel: string;
  providerKey: string;
  sourceUrl: string | null;
  enabled: boolean;
  pollIntervalSeconds: number;
  lastSyncedAt: string | null;
}

export interface SyncRun {
  id: string;
  syncSourceId: string;
  raceSlug: string;
  raceName: string;
  distanceLabel: string;
  providerKey: string;
  triggerType: 'scheduled' | 'manual';
  status: 'success' | 'failed' | 'skipped';
  recordsProcessed: number;
  message: string | null;
  startedAt: string;
  finishedAt: string | null;
}

export interface DiscoveryResponse {
  racesDiscovered: number;
  distancesSynced: number;
  finishersImported: number;
  sourceSummaries: string[];
}
