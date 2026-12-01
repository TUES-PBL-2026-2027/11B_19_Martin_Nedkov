-- ============================================================================
-- RunHub (RunScore BG) - Migration 31: Runner Nationality & Bulgarian Rankings
-- ============================================================================
-- 1. Adds runners.nationality (3-letter IOC code, e.g. 'BUL', 'KEN', 'ETH')
--    and a partial index so /api/rankings filters to Bulgarian athletes
--    (nationality IS NULL OR UPPER(nationality) = 'BUL') while preserving all
--    international finishers on individual race result pages.
-- 2. Immediately tags known invited international elites across Sofia, Varna,
--    Burgas, and Stara Zagora Marathons (including Sofia 2024 Women's Marathon
--    PDF rows where the source PDF omitted the nat column) before the startup
--    nationality backfill sync runs across all remaining feeds.
-- ============================================================================

ALTER TABLE runners
    ADD COLUMN IF NOT EXISTS nationality TEXT;

CREATE INDEX IF NOT EXISTS idx_runners_nationality
    ON runners (nationality)
    WHERE nationality IS NOT NULL;

-- Kenyan elites
UPDATE runners
SET nationality = 'KEN',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '')
  AND normalized_name IN (
      'harriet jepchumba chebore',
      'ruth matebo',
      'chelangat sang',
      'chelengat sang',
      'stella chepkorir',
      'faith jeruto kipsum',
      'mercy chepngetich',
      'sheila chebet',
      'lina kaino',
      'valentine benedek jebet',
      'valentine jebet',
      'jacinta kavindu paul',
      'dolphin kemunto nyagaka',
      'caren chepkemoi chepkwony',
      'winnie jebet',
      'kennedy kipkemboi rono',
      'kennedy kipkemoi rono',
      'kennedy rono',
      'albert kipkorir tonui',
      'albert tonui',
      'cosmas kigen',
      'hillary kimaiyo',
      'mathew kiplagat',
      'shedrack kiptoo kimaiyo',
      'shedrak kimaiyo',
      'cornelius kibiwott chepkok',
      'peter murithi wahome',
      'abraham kiplimo',
      'hillary kipchumba',
      'john chege waweru',
      'bonface mburu mungai',
      'hosea kipkemboy',
      'duncan koech',
      'laban cheruiyot',
      'rebeka chepkwemoi',
      'ruth mbata',
      'mercy chemutai',
      'evans kipruto',
      'john njuguna kuria',
      'gladys biwott',
      'hellen kimutai'
  );

-- Ethiopian elites
UPDATE runners
SET nationality = 'ETH',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '')
  AND normalized_name IN ('alem niguse', 'sintayeho kibebo');

-- Moroccan elites
UPDATE runners
SET nationality = 'MAR',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '')
  AND normalized_name IN (
      'chakib latrache',
      'bilal marhoum',
      'alaa hrioued',
      'morade chaaboud',
      'mohamed chaaboud',
      'abdelghafour ahizoune',
      'redouan nouini',
      'mohammed zouioula'
  );

-- Other international marathon/half elites
UPDATE runners SET nationality = 'TUR', updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '') AND normalized_name = 'omer alkanoglu';

UPDATE runners SET nationality = 'MKD', updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '') AND normalized_name = 'dario ivanovski';

UPDATE runners SET nationality = 'HUN', updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '') AND normalized_name IN ('adam lomb', 'levente szemerey');

UPDATE runners SET nationality = 'UKR', updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '') AND normalized_name IN ('nataliya semeonovich', 'oleksandr rohovnin');

UPDATE runners SET nationality = 'ZIM', updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '') AND normalized_name = 'ngonidzashe ncube';

UPDATE runners SET nationality = 'SUI', updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '') AND normalized_name = 'rachel poffet';

UPDATE runners SET nationality = 'GRE', updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '') AND normalized_name = 'mihalis hatziioannou';
