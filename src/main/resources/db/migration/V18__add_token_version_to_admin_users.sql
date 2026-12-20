-- Every admin JWT carries this number. Raising it revokes all tokens issued before.
ALTER TABLE admin_users ADD COLUMN token_version INTEGER NOT NULL DEFAULT 0;
