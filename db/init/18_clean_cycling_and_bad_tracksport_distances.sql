-- 18_clean_cycling_and_bad_tracksport_distances.sql
-- Removes disguised road cycling (Gran Fondo, Giro), cyclocross, ski, street fitness,
-- and triathlon events from the running catalog, plus resets Tracksport races whose
-- decimal distances were previously multiplied 10x (211 km / 422 km / 1055 km / 1609 km).

-- 1. Delete disguised cycling, ski, triathlon, and street-fitness events (CASCADE cleans distances & results)
DELETE FROM races
WHERE slug IN (
    'tsgranfondo',
    'tsgirodilyaskovetskidsrace',
    'tsskiidieski2027malyovica',
    'tsdlskolokroskupadolcini',
    'kbdlsh-kolokros-kupa-dolchini2027',
    'tstrilegendbatak2026',
    'rtbgdp-olimpiyska-distantsiya-plovdiv-01-2026',
    'rtbgdp-sprintova-distantsiya-plovdiv-04-2026',
    'tsturnirpoulicenfitnestroyanrun2026',
    'tsviestanicitenastarazagora2'
)
OR name ~* '(gran fondo|medio fondo|giro di|колокрос|ски и дъски|олимпийска дистанция|спринтова дистанция|tri legend|уличен фитнес)';

-- 2. Delete Tracksport races with corrupted 10x-multiplied decimal distances (> 250 km)
--    so startup discovery re-imports them cleanly with true 1.61 / 10.55 / 21.1 / 42.2 / 11.2 / 28.6 km distances
DELETE FROM races
WHERE slug LIKE 'ts%'
  AND EXISTS (
      SELECT 1
      FROM race_distances rd
      WHERE rd.race_id = races.id
        AND rd.distance_km > 250
  );
