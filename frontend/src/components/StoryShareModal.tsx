import { Check, Copy, Download, Share2, Sparkles, X } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import {
  renderStoryCard,
  type StoryCardPayload,
  type StoryTheme,
} from '../utils/storyCardRenderer';

interface StoryShareModalProps {
  payload: StoryCardPayload | null;
  onClose: () => void;
}

const THEME_OPTIONS: Array<{ key: StoryTheme; label: string; hint: string }> = [
  { key: 'editorial', label: 'Editorial', hint: 'Clean paper white' },
  { key: 'carbon', label: 'Carbon', hint: 'Matte race black' },
  { key: 'sticker', label: 'Photo Sticker', hint: 'Transparent PNG overlay' },
];

function buildFilename(payload: StoryCardPayload): string {
  const base =
    payload.kind === 'race_finish'
      ? `${payload.runnerName}-${payload.raceName}`
      : `${payload.runnerName}-prs`;
  const clean = base
    .toLowerCase()
    .replace(/[^a-z0-9\u0400-\u04ff]+/gi, '-')
    .replace(/^-+|-+$/g, '');
  return `runscore-${clean || 'story'}.png`;
}

export function StoryShareModal({ payload, onClose }: StoryShareModalProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const [theme, setTheme] = useState<StoryTheme>('editorial');
  const [rendering, setRendering] = useState(false);
  const [copied, setCopied] = useState(false);
  const [shareNote, setShareNote] = useState<string | null>(null);

  useEffect(() => {
    if (!payload || !canvasRef.current) return;
    let cancelled = false;
    setRendering(true);
    void renderStoryCard(canvasRef.current, payload, theme).finally(() => {
      if (!cancelled) setRendering(false);
    });
    return () => {
      cancelled = true;
    };
  }, [payload, theme]);

  if (!payload) return null;

  const exportBlob = (): Promise<Blob | null> =>
    new Promise((resolve) => {
      if (!canvasRef.current) {
        resolve(null);
        return;
      }
      canvasRef.current.toBlob((blob) => resolve(blob), 'image/png');
    });

  const handleDownload = async () => {
    setShareNote(null);
    const blob = await exportBlob();
    if (!blob) return;
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = buildFilename(payload);
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    URL.revokeObjectURL(url);
    setShareNote('Saved 1080×1920 PNG — ready for Instagram Stories.');
  };

  const handleNativeShare = async () => {
    setShareNote(null);
    const blob = await exportBlob();
    if (!blob) return;

    const file = new File([blob], buildFilename(payload), { type: 'image/png' });
    const nav = navigator as Navigator & {
      canShare?: (data?: ShareData) => boolean;
    };

    if (typeof nav.share === 'function' && (!nav.canShare || nav.canShare({ files: [file] }))) {
      try {
        await nav.share({
          files: [file],
          title:
            payload.kind === 'race_finish'
              ? `${payload.runnerName} — ${payload.raceName}`
              : `${payload.runnerName} — RunScore BG`,
          text: 'Check out my RunScore BG result!',
        });
        return;
      } catch (err) {
        if ((err as Error).name === 'AbortError') return;
      }
    }
    // Fallback to direct download on desktop browsers that don't support file sharing
    await handleDownload();
  };

  const handleCopyLink = async () => {
    try {
      await navigator.clipboard.writeText(payload.shareUrl);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      setShareNote('Copy the URL from your browser bar.');
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-neutral-950/50 p-4 backdrop-blur-[2px]">
      <div className="w-full max-w-3xl overflow-hidden rounded-2xl border border-neutral-200 bg-white shadow-2xl">
        <div className="flex items-center justify-between border-b border-neutral-200 px-6 py-4">
          <div>
            <h2 className="text-base font-extrabold text-neutral-900">
              Share Story Card (1080×1920)
            </h2>
            <p className="text-xs text-neutral-500">
              Export a 9:16 graphic for Instagram Stories, Strava, or Messenger.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-neutral-400 hover:bg-neutral-100 hover:text-neutral-700"
            aria-label="Close"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="grid gap-6 p-6 md:grid-cols-12">
          {/* Live 9:16 Preview */}
          <div className="flex flex-col items-center justify-center md:col-span-6">
            <div
              className={`relative flex items-center justify-center overflow-hidden rounded-2xl border border-neutral-200 shadow-sm ${
                theme === 'sticker'
                  ? 'bg-[radial-gradient(#3f3f46_1px,transparent_1px)] bg-neutral-800 [background-size:14px_14px]'
                  : 'bg-neutral-100'
              }`}
            >
              <canvas
                ref={canvasRef}
                className="aspect-[9/16] h-[440px] w-auto max-w-full object-contain sm:h-[500px]"
              />
              {rendering && (
                <div className="absolute inset-0 flex items-center justify-center bg-white/50 text-xs font-bold text-neutral-700">
                  Rendering...
                </div>
              )}
            </div>
            {theme === 'sticker' && (
              <p className="mt-2 inline-flex items-center gap-1 text-[11px] font-medium text-neutral-500">
                <Sparkles className="h-3.5 w-3.5 text-[#FC4C02]" />
                Transparent PNG — paste directly over your finish-line photo.
              </p>
            )}
          </div>

          {/* Theme & Export Controls */}
          <div className="flex flex-col justify-between space-y-5 md:col-span-6">
            <div className="space-y-4">
              <div>
                <div className="text-xs font-bold uppercase tracking-wider text-neutral-500">
                  Card style
                </div>
                <div className="mt-2 grid gap-2">
                  {THEME_OPTIONS.map((opt) => {
                    const active = theme === opt.key;
                    return (
                      <button
                        key={opt.key}
                        type="button"
                        onClick={() => setTheme(opt.key)}
                        className={`flex items-center justify-between rounded-xl border px-3.5 py-2.5 text-left transition ${
                          active
                            ? 'border-[#FC4C02] bg-orange-50/60'
                            : 'border-neutral-200 bg-white hover:bg-neutral-50'
                        }`}
                      >
                        <div>
                          <div className="text-xs font-bold text-neutral-900">{opt.label}</div>
                          <div className="text-[11px] text-neutral-500">{opt.hint}</div>
                        </div>
                        <span
                          className={`h-3.5 w-3.5 rounded-full border ${
                            active
                              ? 'border-[#FC4C02] bg-[#FC4C02]'
                              : 'border-neutral-300 bg-white'
                          }`}
                        />
                      </button>
                    );
                  })}
                </div>
              </div>

              <div className="rounded-xl border border-neutral-200 bg-[#F5F6F8] p-3.5 text-xs text-neutral-600">
                <span className="font-bold text-neutral-900">Tip for Instagram Stories:</span>{' '}
                Choose <strong>Photo Sticker</strong>, download the PNG, add your finish photo to
                your story, and paste this transparent sticker on top.
              </div>
            </div>

            <div className="space-y-2.5">
              {shareNote && (
                <p className="rounded-xl border border-emerald-200 bg-emerald-50 px-3 py-2 text-xs font-medium text-emerald-800">
                  {shareNote}
                </p>
              )}

              <button
                type="button"
                onClick={() => void handleDownload()}
                className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-[#FC4C02] py-2.5 text-sm font-bold text-white transition hover:bg-[#E04300]"
              >
                <Download className="h-4 w-4" />
                Download PNG (1080×1920)
              </button>

              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={() => void handleNativeShare()}
                  className="inline-flex items-center justify-center gap-1.5 rounded-xl border border-neutral-200 bg-white py-2 text-xs font-bold text-neutral-800 hover:bg-neutral-50"
                >
                  <Share2 className="h-3.5 w-3.5 text-[#FC4C02]" />
                  Share
                </button>
                <button
                  type="button"
                  onClick={() => void handleCopyLink()}
                  className="inline-flex items-center justify-center gap-1.5 rounded-xl border border-neutral-200 bg-white py-2 text-xs font-bold text-neutral-800 hover:bg-neutral-50"
                >
                  {copied ? (
                    <>
                      <Check className="h-3.5 w-3.5 text-[#15803D]" />
                      Link copied
                    </>
                  ) : (
                    <>
                      <Copy className="h-3.5 w-3.5 text-neutral-500" />
                      Copy link
                    </>
                  )}
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
