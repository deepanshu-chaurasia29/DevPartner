BEGIN;
SET LOCAL lock_timeout = '5s';

ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS handle varchar(30),
    ADD COLUMN IF NOT EXISTS email varchar(320),
    ADD COLUMN IF NOT EXISTS onboarding varchar(12),
    ADD COLUMN IF NOT EXISTS student_details text,
    ADD COLUMN IF NOT EXISTS cover_path varchar(255),
    ADD COLUMN IF NOT EXISTS has_resume boolean,
    ADD COLUMN IF NOT EXISTS last_seen timestamptz,
    ADD COLUMN IF NOT EXISTS profile_visibility varchar(16),
    ADD COLUMN IF NOT EXISTS resume_visibility varchar(16),
    ADD COLUMN IF NOT EXISTS cgpa_visibility varchar(16),
    ADD COLUMN IF NOT EXISTS contact_visibility varchar(16),
    ADD COLUMN IF NOT EXISTS message_access varchar(16),
    ADD COLUMN IF NOT EXISTS call_access varchar(16),
    ADD COLUMN IF NOT EXISTS online_visibility varchar(16),
    ADD COLUMN IF NOT EXISTS seen_visibility varchar(16);

CREATE TABLE IF NOT EXISTS login_identities (
    login_key varchar(300) PRIMARY KEY,
    owner_id varchar(300) NOT NULL,
    provider varchar(16) NOT NULL,
    UNIQUE (owner_id,provider)
);
CREATE TABLE IF NOT EXISTS profile_files (profile_id uuid PRIMARY KEY, cover bytea, resume bytea);

DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_constraint WHERE conname = 'login_owner_fk' AND conrelid = 'login_identities'::regclass) THEN
        ALTER TABLE login_identities ADD CONSTRAINT login_owner_fk FOREIGN KEY (owner_id) REFERENCES profiles(account_id) ON DELETE CASCADE;
    END IF;
    IF NOT EXISTS (SELECT FROM pg_constraint WHERE conname = 'files_owner_fk' AND conrelid = 'profile_files'::regclass) THEN
        ALTER TABLE profile_files ADD CONSTRAINT files_owner_fk FOREIGN KEY (profile_id) REFERENCES profiles(public_id) ON DELETE CASCADE;
    END IF;
END $$;

-- Only pre-upgrade rows qualify. Never recreate a deliberately disconnected login on reruns.
INSERT INTO login_identities(login_key,owner_id,provider)
SELECT account_id,account_id,provider FROM profiles WHERE onboarding IS NULL ON CONFLICT DO NOTHING;

WITH handles AS (
    SELECT account_id, lower(username) AS candidate, count(*) OVER (PARTITION BY lower(username)) AS copies
    FROM profiles WHERE onboarding IS NULL
)
UPDATE profiles p SET handle = CASE WHEN h.copies = 1 AND h.candidate ~ '^[a-z][a-z0-9_-]{2,29}$'
    THEN h.candidate ELSE 'student_' || left(replace(gen_random_uuid()::text,'-',''),12) END,
    onboarding='COMPLETE',
    profile_visibility=CASE WHEN coalesce(p.bio,'') <> '' OR coalesce(p.location,'') <> ''
         OR coalesce(p.headline,'') <> '' OR coalesce(p.learning_goal,'') <> '' THEN 'private' ELSE 'members' END,
    resume_visibility='private', cgpa_visibility='private', contact_visibility='private',
    message_access='connections', call_access='connections', online_visibility='private', seen_visibility='private'
FROM handles h WHERE p.account_id=h.account_id;
CREATE UNIQUE INDEX IF NOT EXISTS profile_handle_lower_uidx ON profiles(lower(handle));
COMMIT;
