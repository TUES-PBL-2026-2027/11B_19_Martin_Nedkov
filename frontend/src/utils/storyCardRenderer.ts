export type StoryTheme = 'editorial' | 'carbon' | 'sticker';

export interface RaceFinishCardPayload {
  kind: 'race_finish';
  raceName: string;
  city?: string | null;
  dateIso: string;
  distanceLabel: string;
  runnerName: string;
  club?: string | null;
  finishTimeFormatted: string;
  pacePerKm?: string | null;
  overallRank?: number | null;
  genderRank?: number | null;
  gender?: string | null;
  category?: string | null;
  shareUrl: string;
}

export interface AthleteSummaryCardPayload {
  kind: 'athlete_summary';
  runnerName: string;
  club?: string | null;
  city?: string | null;
  verified: boolean;
  stravaConnected: boolean;
  totalRaces: number;
  totalKm: number;
  bestRank: number | null;
  personalBests: Array<{
    distanceLabel: string;
    timeFormatted: string;
    pacePerKm: string;
    verificationSource: 'official_race' | 'strava' | 'self_reported';
  }>;
  shareUrl: string;
}

export type StoryCardPayload = RaceFinishCardPayload | AthleteSummaryCardPayload;

interface Palette {
  bg: string | null;
  textPrimary: string;
  textSecondary: string;
  textMuted: string;
  divider: string;
  cardSurface: string;
  accent: string;
  verifiedGreen: string;
  shadow: boolean;
}

const THEMES: Record<StoryTheme, Palette> = {
  editorial: {
    bg: '#FAFAFA',
    textPrimary: '#111827',
    textSecondary: '#4B5563',
    textMuted: '#6B7280',
    divider: '#E5E7EB',
    cardSurface: '#FFFFFF',
    accent: '#FC4C02',
    verifiedGreen: '#15803D',
    shadow: false,
  },
  carbon: {
    bg: '#0D0E11',
    textPrimary: '#FFFFFF',
    textSecondary: '#D1D5DB',
    textMuted: '#9CA3AF',
    divider: '#26272B',
    cardSurface: '#15171C',
    accent: '#FC4C02',
    verifiedGreen: '#22C55E',
    shadow: false,
  },
  sticker: {
    bg: null,
    textPrimary: '#FFFFFF',
    textSecondary: 'rgba(255, 255, 255, 0.90)',
    textMuted: 'rgba(255, 255, 255, 0.78)',
    divider: 'rgba(255, 255, 255, 0.35)',
    cardSurface: 'rgba(17, 24, 39, 0.55)',
    accent: '#FC4C02',
    verifiedGreen: '#4ADE80',
    shadow: true,
  },
};

const CANVAS_WIDTH = 1080;
const CANVAS_HEIGHT = 1920;
const MARGIN_X = 88;
const CONTENT_WIDTH = CANVAS_WIDTH - MARGIN_X * 2;

export function formatStoryTime(raw: string): string {
  const trimmed = raw.trim();
  const parts = trimmed.split(':');
  if (parts.length !== 3) {
    return trimmed;
  }
  const [hh, mm, ss] = parts;
  if (hh === '00') {
    return `${mm}:${ss}`;
  }
  if (hh.startsWith('0') && hh.length === 2) {
    return `${hh.slice(1)}:${mm}:${ss}`;
  }
  return trimmed;
}

function wrapLines(
  ctx: CanvasRenderingContext2D,
  text: string,
  maxWidth: number,
  maxLines: number
): string[] {
  const words = text.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return [];

  const lines: string[] = [];
  let current = words[0];

  for (let i = 1; i < words.length; i++) {
    const candidate = `${current} ${words[i]}`;
    if (ctx.measureText(candidate).width <= maxWidth) {
      current = candidate;
    } else {
      lines.push(current);
      current = words[i];
      if (lines.length === maxLines) {
        break;
      }
    }
  }

  if (lines.length < maxLines) {
    lines.push(current);
  } else if (lines.length === maxLines && words.length > 1) {
    // Ensure final line fits cleanly with ellipsis if truncated
    let last = lines[maxLines - 1];
    while (last.length > 3 && ctx.measureText(`${last}…`).width > maxWidth) {
      last = last.slice(0, -1).trimEnd();
    }
    const rebuiltWordsCount = lines.join(' ').split(/\s+/).length;
    if (rebuiltWordsCount < words.length) {
      lines[maxLines - 1] = `${last}…`;
    }
  }

  // Clamp any single oversized token
  return lines.map((line) => {
    if (ctx.measureText(line).width <= maxWidth) return line;
    let clipped = line;
    while (clipped.length > 3 && ctx.measureText(`${clipped}…`).width > maxWidth) {
      clipped = clipped.slice(0, -1);
    }
    return `${clipped}…`;
  });
}

function fillRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  const radius = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.arcTo(x + w, y, x + w, y + h, radius);
  ctx.arcTo(x + w, y + h, x, y + h, radius);
  ctx.arcTo(x, y + h, x, y, radius);
  ctx.arcTo(x, y, x + w, y, radius);
  ctx.closePath();
  ctx.fill();
}

function strokeRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  const radius = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.arcTo(x + w, y, x + w, y + h, radius);
  ctx.arcTo(x + w, y + h, x, y + h, radius);
  ctx.arcTo(x, y + h, x, y, radius);
  ctx.arcTo(x, y, x + w, y, radius);
  ctx.closePath();
  ctx.stroke();
}

function drawBrandMark(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  size: number,
  bgColor: string,
  accentColor: string
) {
  const s = size / 64;
  ctx.save();
  ctx.translate(x, y);
  ctx.scale(s, s);

  ctx.fillStyle = bgColor;
  fillRoundedRect(ctx, 3, 3, 58, 58, 16);

  // Outer stadium-track curve forming aerodynamic R
  ctx.strokeStyle = '#FFFFFF';
  ctx.lineWidth = 4.6;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.beginPath();
  ctx.moveTo(18, 47);
  ctx.lineTo(18, 25);
  ctx.arc(30, 25, 12, Math.PI, Math.PI * 1.5, false);
  ctx.lineTo(37, 13);
  ctx.arc(37, 25, 12, -Math.PI / 2, Math.PI / 2, false);
  ctx.lineTo(26, 37);
  ctx.stroke();

  // Inner parallel running lane
  ctx.save();
  ctx.globalAlpha = 0.42;
  ctx.lineWidth = 2.8;
  ctx.beginPath();
  ctx.moveTo(25.5, 47);
  ctx.lineTo(25.5, 25);
  ctx.arc(30, 25, 4.5, Math.PI, Math.PI * 1.5, false);
  ctx.lineTo(36.5, 20.5);
  ctx.arc(36.5, 25, 4.5, -Math.PI / 2, Math.PI / 2, false);
  ctx.lineTo(31, 29.5);
  ctx.stroke();
  ctx.restore();

  // Hub core dot
  ctx.fillStyle = accentColor;
  ctx.beginPath();
  ctx.arc(33.5, 25, 3.4, 0, Math.PI * 2);
  ctx.fill();

  // Forward stride leg
  ctx.strokeStyle = accentColor;
  ctx.lineWidth = 5;
  ctx.beginPath();
  ctx.moveTo(34, 36.5);
  ctx.lineTo(46.5, 49);
  ctx.stroke();

  ctx.restore();
}

function applyShadow(ctx: CanvasRenderingContext2D, enabled: boolean) {
  if (enabled) {
    ctx.shadowColor = 'rgba(0, 0, 0, 0.55)';
    ctx.shadowBlur = 20;
    ctx.shadowOffsetX = 0;
    ctx.shadowOffsetY = 4;
  } else {
    ctx.shadowColor = 'transparent';
    ctx.shadowBlur = 0;
    ctx.shadowOffsetX = 0;
    ctx.shadowOffsetY = 0;
  }
}

function drawHeader(
  ctx: CanvasRenderingContext2D,
  palette: Palette,
  rightEyebrow: string,
  rightSublabel: string
) {
  applyShadow(ctx, palette.shadow);
  drawBrandMark(ctx, MARGIN_X, 92, 64, '#111827', palette.accent);

  ctx.textBaseline = 'middle';
  ctx.font = '800 32px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.textPrimary;
  ctx.fillText('RUN', MARGIN_X + 84, 124);

  const runWidth = ctx.measureText('RUN').width;
  ctx.fillStyle = palette.accent;
  ctx.fillText('HUB', MARGIN_X + 84 + runWidth, 124);

  ctx.textAlign = 'right';
  ctx.font = '800 22px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.accent;
  ctx.fillText(rightEyebrow.toUpperCase(), CANVAS_WIDTH - MARGIN_X, 112);

  ctx.font = '600 24px "JetBrains Mono", monospace';
  ctx.fillStyle = palette.textMuted;
  ctx.fillText(rightSublabel, CANVAS_WIDTH - MARGIN_X, 144);
  ctx.textAlign = 'left';
}

function drawHorizontalDivider(ctx: CanvasRenderingContext2D, y: number, color: string) {
  ctx.save();
  ctx.shadowColor = 'transparent';
  ctx.fillStyle = color;
  ctx.fillRect(MARGIN_X, y, CONTENT_WIDTH, 2);
  ctx.restore();
}

function drawFooter(ctx: CanvasRenderingContext2D, palette: Palette) {
  drawHorizontalDivider(ctx, 1745, palette.divider);

  applyShadow(ctx, palette.shadow);
  ctx.textBaseline = 'middle';
  ctx.font = '700 24px "JetBrains Mono", monospace';
  ctx.fillStyle = palette.textMuted;
  ctx.fillText('runhub.bg', MARGIN_X, 1810);

  ctx.textAlign = 'right';
  ctx.font = '600 24px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillText('All-in-One Running Hub', CANVAS_WIDTH - MARGIN_X, 1810);
  ctx.textAlign = 'left';
}

function renderRaceFinishCard(
  ctx: CanvasRenderingContext2D,
  payload: RaceFinishCardPayload,
  palette: Palette
) {
  const dateLabel = new Date(payload.dateIso)
    .toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' })
    .toUpperCase();

  drawHeader(ctx, palette, 'Official Result', dateLabel);
  drawHorizontalDivider(ctx, 212, palette.divider);

  // Race Title & Location
  applyShadow(ctx, palette.shadow);
  ctx.textBaseline = 'top';
  ctx.font = '800 64px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.textPrimary;

  const titleLines = wrapLines(ctx, payload.raceName, CONTENT_WIDTH, 2);
  let y = 276;
  for (const line of titleLines) {
    ctx.fillText(line, MARGIN_X, y);
    y += 78;
  }

  const metaParts = [payload.city, payload.distanceLabel].filter(Boolean);
  ctx.font = '600 32px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.textSecondary;
  ctx.fillText(metaParts.join('  ·  '), MARGIN_X, y + 18);

  // Hero Finish Time
  const timeSectionY = 620;
  ctx.font = '800 24px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.accent;
  ctx.fillText('FINISH TIME', MARGIN_X, timeSectionY);

  const formattedTime = formatStoryTime(payload.finishTimeFormatted);
  const timeFontSize = formattedTime.length > 6 ? 148 : 182;
  ctx.font = `700 ${timeFontSize}px "JetBrains Mono", monospace`;
  ctx.fillStyle = palette.textPrimary;
  ctx.fillText(formattedTime, MARGIN_X, timeSectionY + 48);

  // Vermilion signature accent underline
  ctx.save();
  ctx.shadowColor = 'transparent';
  ctx.fillStyle = palette.accent;
  fillRoundedRect(ctx, MARGIN_X, timeSectionY + 258, 128, 10, 5);
  ctx.restore();

  // 3-Column Metrics Grid
  const gridTop = 980;
  drawHorizontalDivider(ctx, gridTop, palette.divider);

  const colWidth = CONTENT_WIDTH / 3;
  const metrics = [
    {
      label: 'AVG PACE',
      value: payload.pacePerKm ? `${payload.pacePerKm}` : '—',
      sub: payload.pacePerKm ? 'min / km' : '',
    },
    {
      label: 'OVERALL RANK',
      value: payload.overallRank ? `#${payload.overallRank}` : 'FINISHER',
      sub:
        payload.genderRank && payload.gender
          ? `${payload.gender} #${payload.genderRank}`
          : payload.category ?? '',
    },
    {
      label: 'DISTANCE',
      value: payload.distanceLabel,
      sub: payload.city ?? 'Bulgaria',
    },
  ];

  metrics.forEach((m, idx) => {
    const colX = MARGIN_X + idx * colWidth;
    if (idx > 0) {
      ctx.save();
      ctx.shadowColor = 'transparent';
      ctx.fillStyle = palette.divider;
      ctx.fillRect(colX - 18, gridTop + 44, 2, 172);
      ctx.restore();
    }

    applyShadow(ctx, palette.shadow);
    ctx.font = '800 20px "Plus Jakarta Sans", system-ui, sans-serif';
    ctx.fillStyle = palette.textMuted;
    ctx.fillText(m.label, colX, gridTop + 50);

    ctx.font = '700 54px "JetBrains Mono", monospace';
    ctx.fillStyle = idx === 1 && payload.overallRank ? palette.accent : palette.textPrimary;
    const clampedVal = wrapLines(ctx, m.value, colWidth - 28, 1)[0] ?? m.value;
    ctx.fillText(clampedVal, colX, gridTop + 102);

    if (m.sub) {
      ctx.font = '600 26px "Plus Jakarta Sans", system-ui, sans-serif';
      ctx.fillStyle = palette.textSecondary;
      ctx.fillText(m.sub, colX, gridTop + 178);
    }
  });

  drawHorizontalDivider(ctx, gridTop + 260, palette.divider);

  // Athlete Identity Footer
  const runnerY = 1390;
  applyShadow(ctx, palette.shadow);
  ctx.font = '800 20px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.textMuted;
  ctx.fillText('ATHLETE', MARGIN_X, runnerY);

  ctx.font = '800 56px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.textPrimary;
  const runnerLines = wrapLines(ctx, payload.runnerName, CONTENT_WIDTH, 2);
  let ry = runnerY + 44;
  for (const line of runnerLines) {
    ctx.fillText(line, MARGIN_X, ry);
    ry += 68;
  }

  if (payload.club) {
    ctx.font = '600 32px "Plus Jakarta Sans", system-ui, sans-serif';
    ctx.fillStyle = palette.textSecondary;
    ctx.fillText(payload.club, MARGIN_X, ry + 14);
  }

  drawFooter(ctx, palette);
}

function renderAthleteSummaryCard(
  ctx: CanvasRenderingContext2D,
  payload: AthleteSummaryCardPayload,
  palette: Palette
) {
  drawHeader(ctx, palette, 'Athlete Card', 'PERSONAL BESTS');
  drawHorizontalDivider(ctx, 212, palette.divider);

  applyShadow(ctx, palette.shadow);
  ctx.textBaseline = 'top';
  ctx.font = '800 70px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.textPrimary;

  const nameLines = wrapLines(ctx, payload.runnerName, CONTENT_WIDTH, 2);
  let y = 276;
  for (const line of nameLines) {
    ctx.fillText(line, MARGIN_X, y);
    y += 82;
  }

  const subParts = [payload.club, payload.city].filter(Boolean);
  if (subParts.length > 0) {
    ctx.font = '600 32px "Plus Jakarta Sans", system-ui, sans-serif';
    ctx.fillStyle = palette.textSecondary;
    ctx.fillText(subParts.join('  ·  '), MARGIN_X, y + 12);
    y += 56;
  }

  // Verification badges
  if (payload.verified || payload.stravaConnected) {
    const badges: Array<{ label: string; color: string }> = [];
    if (payload.verified) badges.push({ label: 'VERIFIED ATHLETE', color: palette.verifiedGreen });
    if (payload.stravaConnected) badges.push({ label: 'STRAVA LINKED', color: palette.accent });

    let bx = MARGIN_X;
    const by = y + 22;
    for (const b of badges) {
      ctx.font = '800 20px "Plus Jakarta Sans", system-ui, sans-serif';
      const w = ctx.measureText(b.label).width + 36;
      ctx.save();
      ctx.shadowColor = 'transparent';
      ctx.strokeStyle = b.color;
      ctx.lineWidth = 2.5;
      strokeRoundedRect(ctx, bx, by, w, 46, 23);
      ctx.restore();

      applyShadow(ctx, palette.shadow);
      ctx.fillStyle = b.color;
      ctx.fillText(b.label, bx + 18, by + 13);
      bx += w + 16;
    }
  }

  // Career Metrics Row
  const statsY = 580;
  drawHorizontalDivider(ctx, statsY, palette.divider);
  const colW = CONTENT_WIDTH / 3;
  const stats = [
    { label: 'OFFICIAL RACES', value: String(payload.totalRaces) },
    { label: 'RACE DISTANCE', value: `${payload.totalKm.toFixed(1)} km` },
    { label: 'BEST FINISH', value: payload.bestRank ? `#${payload.bestRank}` : '—' },
  ];
  stats.forEach((s, idx) => {
    const x = MARGIN_X + idx * colW;
    applyShadow(ctx, palette.shadow);
    ctx.font = '800 20px "Plus Jakarta Sans", system-ui, sans-serif';
    ctx.fillStyle = palette.textMuted;
    ctx.fillText(s.label, x, statsY + 38);

    ctx.font = '700 52px "JetBrains Mono", monospace';
    ctx.fillStyle = idx === 2 && payload.bestRank ? palette.accent : palette.textPrimary;
    ctx.fillText(s.value, x, statsY + 84);
  });
  drawHorizontalDivider(ctx, statsY + 184, palette.divider);

  // Personal Bests List
  const pbsY = 824;
  applyShadow(ctx, palette.shadow);
  ctx.font = '800 22px "Plus Jakarta Sans", system-ui, sans-serif';
  ctx.fillStyle = palette.accent;
  ctx.fillText('TOP PERSONAL BESTS', MARGIN_X, pbsY);

  const topPbs = payload.personalBests.slice(0, 4);
  if (topPbs.length === 0) {
    ctx.font = '600 32px "Plus Jakarta Sans", system-ui, sans-serif';
    ctx.fillStyle = palette.textMuted;
    ctx.fillText('No personal records logged yet.', MARGIN_X, pbsY + 80);
  } else {
    let rowY = pbsY + 64;
    const rowH = 186;
    topPbs.forEach((pb) => {
      ctx.save();
      ctx.shadowColor = 'transparent';
      ctx.fillStyle = palette.cardSurface;
      fillRoundedRect(ctx, MARGIN_X, rowY, CONTENT_WIDTH, rowH - 22, 24);
      ctx.strokeStyle = palette.divider;
      ctx.lineWidth = 2;
      strokeRoundedRect(ctx, MARGIN_X, rowY, CONTENT_WIDTH, rowH - 22, 24);
      ctx.restore();

      applyShadow(ctx, palette.shadow);
      ctx.font = '800 38px "Plus Jakarta Sans", system-ui, sans-serif';
      ctx.fillStyle = palette.textPrimary;
      ctx.fillText(pb.distanceLabel.toUpperCase(), MARGIN_X + 36, rowY + 36);

      const sourceLabel =
        pb.verificationSource === 'official_race'
          ? 'OFFICIAL RACE'
          : pb.verificationSource === 'strava'
            ? 'STRAVA VERIFIED'
            : 'SELF-REPORTED';
      ctx.font = '800 20px "Plus Jakarta Sans", system-ui, sans-serif';
      ctx.fillStyle =
        pb.verificationSource === 'official_race'
          ? palette.verifiedGreen
          : pb.verificationSource === 'strava'
            ? palette.accent
            : palette.textMuted;
      ctx.fillText(sourceLabel, MARGIN_X + 36, rowY + 98);

      ctx.textAlign = 'right';
      ctx.font = '700 62px "JetBrains Mono", monospace';
      ctx.fillStyle = palette.textPrimary;
      ctx.fillText(formatStoryTime(pb.timeFormatted), CANVAS_WIDTH - MARGIN_X - 36, rowY + 28);

      ctx.font = '600 26px "JetBrains Mono", monospace';
      ctx.fillStyle = palette.textMuted;
      ctx.fillText(`${pb.pacePerKm} /km`, CANVAS_WIDTH - MARGIN_X - 36, rowY + 104);
      ctx.textAlign = 'left';

      rowY += rowH;
    });
  }

  drawFooter(ctx, palette);
}

export async function renderStoryCard(
  canvas: HTMLCanvasElement,
  payload: StoryCardPayload,
  theme: StoryTheme
): Promise<void> {
  if (typeof document !== 'undefined' && document.fonts?.ready) {
    await document.fonts.ready;
  }

  canvas.width = CANVAS_WIDTH;
  canvas.height = CANVAS_HEIGHT;

  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  ctx.clearRect(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);
  const palette = THEMES[theme];

  if (palette.bg) {
    ctx.save();
    ctx.shadowColor = 'transparent';
    ctx.fillStyle = palette.bg;
    ctx.fillRect(0, 0, CANVAS_WIDTH, CANVAS_HEIGHT);
    // Crisp top athletic edge accent bar
    ctx.fillStyle = palette.accent;
    ctx.fillRect(0, 0, CANVAS_WIDTH, 14);
    ctx.restore();
  }

  if (payload.kind === 'race_finish') {
    renderRaceFinishCard(ctx, payload, palette);
  } else {
    renderAthleteSummaryCard(ctx, payload, palette);
  }
}
