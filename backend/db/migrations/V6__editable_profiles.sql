BEGIN;
SET LOCAL lock_timeout = '5s';

ALTER TABLE profiles
    ADD COLUMN IF NOT EXISTS name_edited boolean,
    ADD COLUMN IF NOT EXISTS custom_avatar varchar(255),
    ADD COLUMN IF NOT EXISTS headline varchar(80),
    ADD COLUMN IF NOT EXISTS location varchar(80),
    ADD COLUMN IF NOT EXISTS bio varchar(400),
    ADD COLUMN IF NOT EXISTS learning_goal varchar(160),
    ADD COLUMN IF NOT EXISTS profile_revision bigint;

CREATE TABLE IF NOT EXISTS profile_photos (
    profile_id uuid PRIMARY KEY,
    jpeg bytea NOT NULL
);

DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_constraint WHERE conname = 'profile_photos_owner_fk'
                   AND conrelid = 'profile_photos'::regclass) THEN
        ALTER TABLE profile_photos ADD CONSTRAINT profile_photos_owner_fk
            FOREIGN KEY (profile_id) REFERENCES profiles(public_id) ON DELETE CASCADE;
    END IF;
END $$;
COMMIT;
