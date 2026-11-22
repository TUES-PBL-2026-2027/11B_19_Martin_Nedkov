-- =============================================================================
-- RunScore BG - Sample Seed Data (Bulgaria)
-- Includes completed, live, and upcoming races so all views & queries work
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. RACES
-- -----------------------------------------------------------------------------
INSERT INTO races (slug, name, city, region, start_date, surface, status, organizer_name, website_url, registration_url)
VALUES
    ('sofia-marathon-2026', 'Sofia Marathon 2026', 'Sofia', 'Sofia-grad', '2026-10-11 09:00:00+03', 'road', 'completed',
     'Sofia Marathon Association', 'https://marathonsofia.com', 'https://marathonsofia.com'),
    ('5kmrun-yuzhen-park-612', '5kmrun Южен парк #612', 'Sofia', 'Sofia-grad', '2026-11-14 09:00:00+02', 'road', 'completed',
     '5kmrun Bulgaria', 'https://5kmrun.bg', 'https://5kmrun.bg'),
    ('vitosha-100-live-demo', 'Vitosha 100 (Live Demo)', 'Sofia', 'Sofia-grad', '2026-11-19 06:00:00+02', 'trail', 'live',
     'Vitosha 100', 'https://vitosha100km.bg', 'https://vitosha100km.bg'),
    ('pirin-ultra-2027', 'Pirin Ultra 2027', 'Bansko', 'Blagoevgrad', '2027-09-18 07:00:00+03', 'trail', 'upcoming',
     'Pirin Ultra Team', 'https://pirinultra.com', 'https://pirinultra.com'),
    ('plovdiv-half-marathon-2027', 'Plovdiv Half Marathon 2027', 'Plovdiv', 'Plovdiv', '2027-04-25 09:00:00+03', 'road', 'upcoming',
     'Plovdiv Run', 'https://example.bg/plovdiv-hm', 'https://example.bg/plovdiv-hm');

-- -----------------------------------------------------------------------------
-- 2. RACE DISTANCES
-- -----------------------------------------------------------------------------
INSERT INTO race_distances (race_id, label, distance_km, elevation_gain_m, start_time)
VALUES
    ((SELECT id FROM races WHERE slug = 'sofia-marathon-2026'), '10 km', 10.00, 75, '2026-10-11 09:15:00+03'),
    ((SELECT id FROM races WHERE slug = 'sofia-marathon-2026'), '21.1 km', 21.10, 140, '2026-10-11 09:00:00+03'),
    ((SELECT id FROM races WHERE slug = 'sofia-marathon-2026'), '42.2 km', 42.20, 280, '2026-10-11 09:00:00+03'),
    ((SELECT id FROM races WHERE slug = '5kmrun-yuzhen-park-612'), '5 km', 5.00, 35, '2026-11-14 09:00:00+02'),
    ((SELECT id FROM races WHERE slug = 'vitosha-100-live-demo'), '100 km Trail', 100.00, 2100, '2026-11-19 06:00:00+02'),
    ((SELECT id FROM races WHERE slug = 'pirin-ultra-2027'), '38 km', 38.00, 2200, '2027-09-18 08:00:00+03'),
    ((SELECT id FROM races WHERE slug = 'pirin-ultra-2027'), '66 km', 66.00, 4400, '2027-09-18 07:00:00+03'),
    ((SELECT id FROM races WHERE slug = 'plovdiv-half-marathon-2027'), '21.1 km', 21.10, 90, '2027-04-25 09:00:00+03');

-- -----------------------------------------------------------------------------
-- 3. RUNNERS
-- -----------------------------------------------------------------------------
INSERT INTO runners (slug, full_name, normalized_name, gender, birth_year, city, club)
VALUES
    ('ivan-petrov-1994', 'Иван Петров', 'ivan petrov', 'M', 1994, 'Sofia', 'Begach'),
    ('elena-dimitrova-1996', 'Елена Димитрова', 'elena dimitrova', 'F', 1996, 'Sofia', '5kmrun Sofia'),
    ('georgi-stoyanov-1991', 'Георги Стоянов', 'georgi stoyanov', 'M', 1991, 'Plovdiv', 'Plovdiv Runners'),
    ('maria-nikolova-1999', 'Мария Николова', 'maria nikolova', 'F', 1999, 'Varna', 'Sea Breeze RC'),
    ('martin-nedkov-2009', 'Мартин Недков', 'martin nedkov', 'M', 2009, 'Sofia', '5kmrun Sofia'),
    ('dimitar-kolev-1988', 'Димитър Колев', 'dimitar kolev', 'M', 1988, 'Sofia', 'Vitosha Trail'),
    ('kalina-todorova-1993', 'Калина Тодорова', 'kalina todorova', 'F', 1993, 'Bansko', 'Pirin Trail');

-- -----------------------------------------------------------------------------
-- 4. RESULTS - Sofia Marathon 2026 (21.1 km)
-- -----------------------------------------------------------------------------
INSERT INTO results (race_distance_id, runner_id, bib_number, status, finish_time_ms, category)
VALUES
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'sofia-marathon-2026' AND rd.label = '21.1 km'),
        (SELECT id FROM runners WHERE slug = 'ivan-petrov-1994'),
        '2104', 'finished', 4752000, 'M30-39' -- 01:19:12
    ),
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'sofia-marathon-2026' AND rd.label = '21.1 km'),
        (SELECT id FROM runners WHERE slug = 'georgi-stoyanov-1991'),
        '2118', 'finished', 5025000, 'M30-39' -- 01:23:45
    ),
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'sofia-marathon-2026' AND rd.label = '21.1 km'),
        (SELECT id FROM runners WHERE slug = 'elena-dimitrova-1996'),
        '2201', 'finished', 5310000, 'F30-39' -- 01:28:30
    ),
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'sofia-marathon-2026' AND rd.label = '21.1 km'),
        (SELECT id FROM runners WHERE slug = 'maria-nikolova-1999'),
        '2245', 'finished', 5640000, 'F20-29' -- 01:34:00
    );

-- -----------------------------------------------------------------------------
-- 5. RESULTS - 5kmrun Южен парк #612 (5 km)
-- -----------------------------------------------------------------------------
INSERT INTO results (race_distance_id, runner_id, bib_number, status, finish_time_ms, category)
VALUES
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = '5kmrun-yuzhen-park-612' AND rd.label = '5 km'),
        (SELECT id FROM runners WHERE slug = 'ivan-petrov-1994'),
        '101', 'finished', 1075000, 'M30-39' -- 00:17:55
    ),
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = '5kmrun-yuzhen-park-612' AND rd.label = '5 km'),
        (SELECT id FROM runners WHERE slug = 'martin-nedkov-2009'),
        '114', 'finished', 1182000, 'U18'    -- 00:19:42
    ),
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = '5kmrun-yuzhen-park-612' AND rd.label = '5 km'),
        (SELECT id FROM runners WHERE slug = 'elena-dimitrova-1996'),
        '129', 'finished', 1245000, 'F30-39' -- 00:20:45
    ),
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = '5kmrun-yuzhen-park-612' AND rd.label = '5 km'),
        (SELECT id FROM runners WHERE slug = 'dimitar-kolev-1988'),
        '142', 'finished', 1310000, 'M30-39' -- 00:21:50
    );

-- -----------------------------------------------------------------------------
-- 6. LIVE RACE DEMO - Vitosha 100 Checkpoints, Active Runners & Live Splits
-- -----------------------------------------------------------------------------
INSERT INTO checkpoints (race_distance_id, name, distance_km, order_index)
VALUES
    ((SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo'), 'Тихия кът', 12.00, 1),
    ((SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo'), 'Кладница', 28.00, 2),
    ((SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo'), 'Чуйпетлово', 50.00, 3),
    ((SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo'), 'Ярлово', 68.00, 4),
    ((SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo'), 'Финал Бояна', 100.00, 5);

INSERT INTO results (race_distance_id, runner_id, bib_number, status, finish_time_ms, category)
VALUES
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo'),
        (SELECT id FROM runners WHERE slug = 'dimitar-kolev-1988'),
        '701', 'running', NULL, 'M30-39'
    ),
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo'),
        (SELECT id FROM runners WHERE slug = 'kalina-todorova-1993'),
        '702', 'running', NULL, 'F30-39'
    ),
    (
        (SELECT rd.id FROM race_distances rd JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo'),
        (SELECT id FROM runners WHERE slug = 'georgi-stoyanov-1991'),
        '703', 'running', NULL, 'M30-39'
    );

-- Dimitar & Kalina have passed Checkpoint 3 (50 km); Georgi is at Checkpoint 2 (28 km)
INSERT INTO split_events (result_id, checkpoint_id, recorded_at, elapsed_ms)
VALUES
    -- Dimitar Kolev (Bib 701)
    (
        (SELECT res.id FROM results res JOIN runners run ON run.id = res.runner_id JOIN race_distances rd ON rd.id = res.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND run.slug = 'dimitar-kolev-1988'),
        (SELECT cp.id FROM checkpoints cp JOIN race_distances rd ON rd.id = cp.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND cp.order_index = 1),
        '2026-11-19 07:05:00+02', 3900000
    ),
    (
        (SELECT res.id FROM results res JOIN runners run ON run.id = res.runner_id JOIN race_distances rd ON rd.id = res.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND run.slug = 'dimitar-kolev-1988'),
        (SELECT cp.id FROM checkpoints cp JOIN race_distances rd ON rd.id = cp.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND cp.order_index = 2),
        '2026-11-19 08:32:00+02', 9120000
    ),
    (
        (SELECT res.id FROM results res JOIN runners run ON run.id = res.runner_id JOIN race_distances rd ON rd.id = res.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND run.slug = 'dimitar-kolev-1988'),
        (SELECT cp.id FROM checkpoints cp JOIN race_distances rd ON rd.id = cp.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND cp.order_index = 3),
        '2026-11-19 10:41:00+02', 16860000
    ),
    -- Kalina Todorova (Bib 702)
    (
        (SELECT res.id FROM results res JOIN runners run ON run.id = res.runner_id JOIN race_distances rd ON rd.id = res.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND run.slug = 'kalina-todorova-1993'),
        (SELECT cp.id FROM checkpoints cp JOIN race_distances rd ON rd.id = cp.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND cp.order_index = 1),
        '2026-11-19 07:08:00+02', 4080000
    ),
    (
        (SELECT res.id FROM results res JOIN runners run ON run.id = res.runner_id JOIN race_distances rd ON rd.id = res.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND run.slug = 'kalina-todorova-1993'),
        (SELECT cp.id FROM checkpoints cp JOIN race_distances rd ON rd.id = cp.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND cp.order_index = 2),
        '2026-11-19 08:38:00+02', 9480000
    ),
    (
        (SELECT res.id FROM results res JOIN runners run ON run.id = res.runner_id JOIN race_distances rd ON rd.id = res.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND run.slug = 'kalina-todorova-1993'),
        (SELECT cp.id FROM checkpoints cp JOIN race_distances rd ON rd.id = cp.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND cp.order_index = 3),
        '2026-11-19 10:52:00+02', 17520000
    ),
    -- Georgi Stoyanov (Bib 703)
    (
        (SELECT res.id FROM results res JOIN runners run ON run.id = res.runner_id JOIN race_distances rd ON rd.id = res.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND run.slug = 'georgi-stoyanov-1991'),
        (SELECT cp.id FROM checkpoints cp JOIN race_distances rd ON rd.id = cp.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND cp.order_index = 1),
        '2026-11-19 07:12:00+02', 4320000
    ),
    (
        (SELECT res.id FROM results res JOIN runners run ON run.id = res.runner_id JOIN race_distances rd ON rd.id = res.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND run.slug = 'georgi-stoyanov-1991'),
        (SELECT cp.id FROM checkpoints cp JOIN race_distances rd ON rd.id = cp.race_distance_id JOIN races r ON r.id = rd.race_id WHERE r.slug = 'vitosha-100-live-demo' AND cp.order_index = 2),
        '2026-11-19 08:49:00+02', 10140000
    );
