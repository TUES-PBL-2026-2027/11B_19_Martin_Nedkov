-- ============================================================================
-- RunHub (RunScore BG) - Migration 32: Override Foreign BG-Registered Athletes
-- ============================================================================
-- Explicitly assigns true IOC nationality codes (overwriting NULL, '', or 'BUL')
-- for foreign athletes who registered with BG/BUL on timing platforms, raced
-- in PDFs without a nationality column, or appear in Sofia 2025/2026 Half.
-- Keeps all finishers on race result pages while excluding them from Bulgarian
-- all-time rankings.
-- ============================================================================

-- Uganda (Ismail Ssenyange and Bulgarian Cyrillic transliterations)
UPDATE runners
SET nationality = 'UGA',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '' OR UPPER(nationality) = 'BUL')
  AND (
      LOWER(full_name) LIKE '%ismail%ssen%'
      OR LOWER(normalized_name) LIKE 'ismail ssen%'
      OR LOWER(normalized_name) LIKE 'ismail senand%'
      OR LOWER(full_name) LIKE '%исмаил%сен%'
  );

-- Italy (Filipo Trevizani, Ahmed Nasaf / Nasef, Alessandra Serra)
UPDATE runners
SET nationality = 'ITA',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '' OR UPPER(nationality) = 'BUL')
  AND LOWER(normalized_name) IN (
      'filipo trevizani',
      'filippo trevisani',
      'filippo trevizani',
      'filipo trevisani',
      'ahmed nasaf',
      'ahmed nasef',
      'ahmed naseb',
      'alessandra serra'
  );

-- Croatia (Sofia 2024 Women's Marathon PDF lacked a nationality column)
UPDATE runners
SET nationality = 'CRO',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '' OR UPPER(nationality) = 'BUL')
  AND LOWER(normalized_name) = 'marija vrajic';

-- Poland (Sofia 2024 Women's Marathon PDF lacked a nationality column)
UPDATE runners
SET nationality = 'POL',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '' OR UPPER(nationality) = 'BUL')
  AND LOWER(normalized_name) IN (
      'agnieszka kujach',
      'siylwia kolecka',
      'sylwia kolecka'
  );

-- Kenya (Sofia 2025/2026 Half elites belt-and-suspenders immediate tagging)
UPDATE runners
SET nationality = 'KEN',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '' OR UPPER(nationality) = 'BUL')
  AND LOWER(normalized_name) IN (
      'derrick chege njoroge',
      'mercy chemutai koech',
      'beatrice jemutai sang',
      'esther kakuri'
  );

-- France (Sofia 2025 Half elite belt-and-suspenders immediate tagging)
UPDATE runners
SET nationality = 'FRA',
    updated_at = NOW()
WHERE (nationality IS NULL OR nationality = '' OR UPPER(nationality) = 'BUL')
  AND LOWER(normalized_name) = 'helene proenca';
