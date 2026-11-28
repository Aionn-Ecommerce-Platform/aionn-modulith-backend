-- Spread demo signup timestamps across the last 12 months so admin dashboards
-- (new users / new merchants chart) show a realistic trend instead of a single
-- historical spike. Only demo fixtures are touched.
UPDATE users
SET created_at = NOW() - ((ABS(hashtext(user_id)) % 360) * INTERVAL '1 day'),
    updated_at = GREATEST(updated_at, NOW() - ((ABS(hashtext(user_id)) % 360) * INTERVAL '1 day'))
WHERE email LIKE '%@example.test';

UPDATE merchants
SET created_at = NOW() - ((ABS(hashtext(merchant_id)) % 360) * INTERVAL '1 day'),
    updated_at = GREATEST(updated_at, NOW() - ((ABS(hashtext(merchant_id)) % 360) * INTERVAL '1 day'))
WHERE merchant_id LIKE '01M74%';
