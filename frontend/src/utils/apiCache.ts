interface CacheEnvelope<T> {
  savedAt: number;
  data: T;
}

const memoryCache = new Map<string, CacheEnvelope<unknown>>();
const CACHE_PREFIX = 'runhub_cache_v1:';
const DEFAULT_MAX_AGE_MS = 1000 * 60 * 60 * 12; // 12 hours stale-while-revalidate

export function readCache<T>(key: string, maxAgeMs = DEFAULT_MAX_AGE_MS, persistent = false): T | null {
  const fullKey = CACHE_PREFIX + key;
  const inMem = memoryCache.get(fullKey) as CacheEnvelope<T> | undefined;
  if (inMem && Date.now() - inMem.savedAt <= maxAgeMs) {
    return inMem.data;
  }

  try {
    const storage = persistent ? localStorage : sessionStorage;
    const raw = storage.getItem(fullKey);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as CacheEnvelope<T>;
    if (!parsed || typeof parsed.savedAt !== 'number' || Date.now() - parsed.savedAt > maxAgeMs) {
      storage.removeItem(fullKey);
      return null;
    }
    memoryCache.set(fullKey, parsed);
    return parsed.data;
  } catch {
    return null;
  }
}

export function writeCache<T>(key: string, data: T, persistent = false): void {
  const fullKey = CACHE_PREFIX + key;
  const envelope: CacheEnvelope<T> = { savedAt: Date.now(), data };
  memoryCache.set(fullKey, envelope);
  try {
    const storage = persistent ? localStorage : sessionStorage;
    storage.setItem(fullKey, JSON.stringify(envelope));
  } catch {
    // Ignore storage quota or private-browsing errors
  }
}
