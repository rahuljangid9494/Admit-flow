-- Local development only. Run in the Compose database after the API starts.
-- Creates a fresh login without overwriting anyone else's account.
CREATE EXTENSION IF NOT EXISTS pgcrypto;
WITH account AS MATERIALIZED (
    SELECT 'reviewer-' || encode(gen_random_bytes(5), 'hex') AS username,
           encode(gen_random_bytes(18), 'hex') AS password
), created AS (
    INSERT INTO admissions.reviewer(username, institution, password_hash)
    SELECT username, 'ascent', crypt(password, gen_salt('bf', 11)) FROM account
    RETURNING username
)
SELECT username, password FROM account JOIN created USING (username);
