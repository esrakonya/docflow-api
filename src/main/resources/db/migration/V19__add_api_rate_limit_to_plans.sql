-- Per-minute limit for every API-key call except the two uploads (which keep
-- rate_limit_per_min). Clients poll for results, so this limit is higher.
ALTER TABLE plans ADD COLUMN api_rate_limit_per_min INTEGER NOT NULL DEFAULT 60;

UPDATE plans SET api_rate_limit_per_min = 60 WHERE name = 'FREE';
UPDATE plans SET api_rate_limit_per_min = 600 WHERE name = 'PRO';
UPDATE plans SET api_rate_limit_per_min = 3000 WHERE name = 'ENTERPRISE';
