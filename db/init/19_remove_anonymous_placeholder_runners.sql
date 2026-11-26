-- 19_remove_anonymous_placeholder_runners.sql
-- Removes unregistered/anonymous placeholder runner profiles (most notably "Бегач"
-- from 5kmrun.bg bib #0, which previously merged hundreds of unrelated anonymous runs
-- onto a single profile).

DELETE FROM results
WHERE runner_id IN (
    SELECT id FROM runners
    WHERE normalized_name IN (
        'begach', 'anonimen', 'anonimen begach', 'neizvesten', 'neizvesten begach',
        'unknown', 'unknown runner', 'anonymous', 'anonymous runner',
        'runner', 'gost', 'guest', 'bez ime', 'uchastnik', 'participant', 'n a', 'none'
    )
    OR slug = 'begach'
);

DELETE FROM runners
WHERE normalized_name IN (
    'begach', 'anonimen', 'anonimen begach', 'neizvesten', 'neizvesten begach',
    'unknown', 'unknown runner', 'anonymous', 'anonymous runner',
    'runner', 'gost', 'guest', 'bez ime', 'uchastnik', 'participant', 'n a', 'none'
)
OR slug = 'begach';
