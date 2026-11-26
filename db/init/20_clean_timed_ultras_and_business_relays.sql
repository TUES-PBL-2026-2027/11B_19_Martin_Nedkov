-- 20_clean_timed_ultras_and_business_relays.sql
-- Removes fixed-time / backyard-loop endurance formats (24h, 12h, 6h, Backyard Ultra, СТЕНАТА RUN)
-- that cannot be ranked by lowest finish time or a guessed 10 km distance, plus corporate team
-- relays (Business Run) and mis-labeled 10 km fallback ultra results (Emine Ultra).

DELETE FROM races
WHERE slug IN (
    'tsdanube24hrun2026',
    'kbdanube-24h-run-20262027',
    'tsjackswinterbackyardultra27',
    'tsstenatarun2026',
    'rt-wolf2025',
    'rt-wolf2024',
    'rtbgemine-ultra-2026',
    'rtbgbusiness-run-sofia-2026',
    'rtbgbusiness-run-plovdiv-2026',
    'rtbgbusiness-run-varna-2026',
    'rtbgbusiness-run-plovdiv-2025'
)
OR name ~* '(^|[^a-zа-я0-9])(24h|12h|6h|48h|backyard|business run|бизнес рън|стената run)([^a-zа-я0-9]|$)';
