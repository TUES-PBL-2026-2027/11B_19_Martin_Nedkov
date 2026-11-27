-- ============================================================================
-- RunHub (RunScore BG) - Migration 26: Comprehensive Data Audit Cleanup
-- ============================================================================
-- 1. Removes E-MTB cycling distances (emtb-48-km / emtb-43-km) from Shumensko Plato.
-- 2. Removes physically impossible sub-world-record chip error (25:20 on 10K, faster
--    than 26:24 WR) from Wizz Air Sofia Marathon 2026.
-- 3. Corrects mountain/vertical race surfaces from 'road' to 'trail' so vertical
--    climbs & skyruns aren't flagged as slow road races.
-- 4. Removes wrong-distance tabs on Tracksport/RaceTimingBG races where an organizer
--    changed the real distance after cloning a URL slug (e.g. "Бягай с нас 2026"
--    8 km -> 5 km, "Persenk Ultra 2026" 115k/161k -> 50k/80k, "Emine Ultra 2026"
--    10 km -> 4 km, stale "Green Heart Chepelare" 49.55 km, "Biagai s usmivka" 26 km)
--    so clean discovery re-creates them with their exact real distances.
-- 5. Clears DNF/OVT-polluted results on affected Tracksport, RaceResult, and TrailSeries
--    races so the hardened parsers re-import ONLY verified finishers.
-- ============================================================================

-- 1. Delete E-MTB cycling distances
DELETE FROM race_distances
WHERE id IN (
    SELECT ss.race_distance_id
    FROM sync_sources ss
    WHERE ss.source_url ~* 'emtb|e-mtb'
);

-- 2. Remove impossible sub-world-record 10K chip glitch (25:20 < 26:24 WR) on Sofia Marathon 2026
DELETE FROM results res
USING race_distances rd, races r
WHERE res.race_distance_id = rd.id
  AND rd.race_id = r.id
  AND r.slug = 'bgmajorwizz-air-sofia-marathon-2026'
  AND rd.distance_km >= 10
  AND res.finish_time_ms < 1570000;

-- 3. Fix mountain / vertical / skyrun surfaces misclassified as road
UPDATE races
SET surface = 'trail'
WHERE surface = 'road'
  AND (
      slug IN (
          'tstodorkavertikal2026',
          'rtbgtetevenski-varhove-2025',
          'rtbgtetevenski-varhove-2026',
          'tsadventureskyrun',
          'tstroyanrun2024namerisvoiapiet'
      )
      OR name ~* 'вертикал|vertical|върхове|skyrun|sky run'
  );

-- 4. Remove stale wrong-km distances so fixed discovery re-creates exact real distances
DELETE FROM race_distances
WHERE (race_id, label) IN (
    SELECT r.id, rd.label
    FROM races r
    JOIN race_distances rd ON rd.race_id = r.id
    WHERE (r.slug = 'tsbiagaisnasspasizivot2026blagotvoritelenkrosvpodkrepaborbatasraka' AND rd.label = '8 km')
       OR (r.slug = 'tsbiagaisnasispasizivot2024blagotvoritelenkrosvpodkrepaborbatanarakanagierdata' AND rd.label = '8 km')
       OR (r.slug = 'tsdecathlonpersenkultra2026' AND rd.label IN ('115 km', '161 km', '52 km', '32 km'))
       OR (r.slug = 'rtbgemine-ultra-2026' AND rd.label = '10 km')
       OR (r.slug = 'tsgreenhearthalfultrachepelare' AND rd.distance_km > 40)
       OR (r.slug = 'tsbiagaisusmivka2026blagotvoritelnotobiaganevpolzanadecatasvcun' AND rd.label = '26 km')
);

-- 5. Clear DNF/OVT-polluted results so hardened parsers re-import ONLY official finishers
DELETE FROM results
WHERE race_distance_id IN (
    SELECT rd.id
    FROM race_distances rd
    JOIN races r ON r.id = rd.race_id
    WHERE r.slug IN (
        'tsbalkaniada2024',
        'tssalomonvitoshatrail2026',
        'tszlatitsarun',
        'tstriglavskyrun2026',
        'tsasenovgradskibairi2026',
        'rtbgobikolkata-na-lozenska-planina-2026',
        'trailseriesmalaksechkorun22results',
        'trailseriesmalaksechkorun26results',
        'trailseriesthecactusrun23results',
        'trailseriesthecactusrun24results',
        'trailseriesbirthdayrun222results',
        'trailseriespalakaria22results'
    )
);
