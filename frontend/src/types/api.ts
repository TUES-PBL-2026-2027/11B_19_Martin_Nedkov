export interface RaceDistance {
  id: string;
  label: string;
  distanceKm: number;
  elevationGainM: number;
  difficultyIndex: number;
  startTime: string | null;
  rankingMode?: 'time' | 'distance';
  durationMinutes?: number | null;
}

export type RaceSurfaceType = 'road' | 'trail' | 'track' | 'cross_country';

export interface RaceSummary {
  id: string;
  slug: string;
  name: string;
  city: string;
  region: string | null;
  startDate: string;
  surface: RaceSurfaceType;
  surfaceBadge: string;
  status: 'upcoming' | 'live' | 'completed' | 'cancelled';
  organizerName: string | null;
  maxDifficultyIndex: number;
  seriesSlug: string | null;
  seriesName: string | null;
  editionYear: number;
  editionsCount: number;
  distances: RaceDistance[];
}

export interface RaceEdition {
  id: string;
  slug: string;
  name: string;
  editionYear: number;
  startDate: string;
  status: 'upcoming' | 'live' | 'completed' | 'cancelled';
  finishersCount: number;
}

export interface CourseRecord {
  distanceLabel: string;
  distanceKm: number;
  gender: string;
  runnerSlug: string;
  runnerName: string;
  finishTimeFormatted: string;
  pacePerKm: string | null;
  editionYear: number;
  raceSlug: string;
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
  editions: RaceEdition[];
  courseRecords: CourseRecord[];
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
  rankingMode?: 'time' | 'distance';
  distanceAchievedKm?: number | null;
  lapsCompleted?: number | null;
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
  claimed: boolean;
  racesCount: number;
}

export interface RunnerDirectoryPage {
  items: RunnerSummary[];
  page: number;
  pageSize: number;
  totalItems: number;
  totalPages: number;
  topCities: string[];
}

export interface ClaimRequest {
  id: string;
  runnerId: string;
  runnerSlug: string;
  runnerName: string;
  userId: string;
  requesterEmail: string;
  requesterDisplayName: string;
  method: 'gpx_upload' | 'bib_verify' | 'manual_review';
  status: 'pending' | 'approved' | 'rejected';
  proofSummary: string | null;
  reviewerNote: string | null;
  createdAt: string;
  reviewedAt: string | null;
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
  resultId: string | null;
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
  rankingMode?: 'time' | 'distance';
  distanceAchievedKm?: number | null;
  lapsCompleted?: number | null;
}

export interface RunnerProfile extends RunnerSummary {
  bio: string | null;
  claimed: boolean;
  ownedByCurrentUser: boolean;
  hasPendingClaimByCurrentUser: boolean;
  stravaConnected: boolean;
  stravaAthleteId: number | null;
  personalBests: RunnerPb[];
  raceHistory: RunnerHistory[];
}

export interface AuthUser {
  id: string;
  email: string;
  displayName: string;
  role: string;
  emailVerified: boolean;
  mailConfigured: boolean;
  claimedRunnerSlug: string | null;
  claimedRunnerName: string | null;
}

export interface AuthResponse {
  token: string;
  user: AuthUser;
}

export interface AuthMessage {
  message: string;
  emailSent: boolean;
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
  surface: RaceSurfaceType;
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

export interface BackfillStatus {
  running: boolean;
  startedAt: string | null;
  finishedAt: string | null;
  yearsBack: number;
  currentSource: string | null;
  sourcesCompleted: number;
  totalSources: number;
  racesDiscovered: number;
  distancesSynced: number;
  finishersImported: number;
  sourceSummaries: string[];
  errorMessage: string | null;
}

export interface AuditIssue {
  category: 'fast_pace' | 'slow_pace' | 'mixed_spread' | 'empty_completed' | 'duplicate_edition';
  severity: 'high' | 'medium' | 'low';
  raceSlug: string;
  raceName: string;
  distanceLabel: string;
  surface: string;
  finishersCount: number;
  detail: string;
}

export interface DataQualityAudit {
  generatedAt: string;
  totalIssues: number;
  fastPaceCount: number;
  slowPaceCount: number;
  mixedSpreadCount: number;
  emptyCompletedCount: number;
  duplicateEditionCount: number;
  issues: AuditIssue[];
}

export type RankingCategoryKey = '5k' | '10k' | 'half' | 'marathon' | '50k' | '100k';

export interface RankingEntry {
  rank: number;
  runnerSlug: string;
  runnerName: string;
  gender: string;
  birthYear: number | null;
  club: string | null;
  city: string | null;
  raceSlug: string;
  raceName: string;
  distanceLabel: string;
  distanceKm: number;
  finishTimeMs: number;
  finishTimeFormatted: string;
  pacePerKm: string | null;
  achievedDate: string;
  editionYear: number;
}

export interface RankingsResponse {
  category: string;
  categoryLabel: string;
  gender: string;
  year: number | null;
  entries: RankingEntry[];
}

export interface HomeRecentRace {
  slug: string;
  name: string;
  city: string;
  startDate: string;
  surface: string;
  surfaceBadge: string;
  primaryDistanceLabel: string | null;
  finishersCount: number;
  menWinnerName: string | null;
  menWinnerSlug: string | null;
  menWinnerTime: string | null;
  womenWinnerName: string | null;
  womenWinnerSlug: string | null;
  womenWinnerTime: string | null;
}

export interface HomeRecordHighlight {
  categoryKey: string;
  categoryLabel: string;
  menRunnerName: string | null;
  menRunnerSlug: string | null;
  menTimeFormatted: string | null;
  menRaceName: string | null;
  womenRunnerName: string | null;
  womenRunnerSlug: string | null;
  womenTimeFormatted: string | null;
  womenRaceName: string | null;
}

export interface HomeOverview {
  totalRaces: number;
  totalRunners: number;
  totalResults: number;
  liveRaces: RaceSummary[];
  recentResults: HomeRecentRace[];
  upcomingRaces: RaceSummary[];
  recordHighlights: HomeRecordHighlight[];
}

export interface PrivacyRemovalRequest {
  id: string;
  runnerId: string;
  runnerSlug: string;
  runnerName: string;
  requesterName: string;
  requesterEmail: string;
  reason: string | null;
  status: 'pending' | 'approved' | 'rejected';
  reviewerNote: string | null;
  createdAt: string;
  reviewedAt: string | null;
}
