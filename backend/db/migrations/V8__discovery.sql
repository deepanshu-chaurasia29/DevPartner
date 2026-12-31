BEGIN;
SET LOCAL lock_timeout = '5s';
ALTER TABLE profiles ADD COLUMN IF NOT EXISTS skill_ids varchar(80)[],
    ADD COLUMN IF NOT EXISTS search_text text,
    ADD COLUMN IF NOT EXISTS account_status varchar(16) DEFAULT 'ACTIVE';
CREATE INDEX IF NOT EXISTS profile_skill_ids_gin ON profiles USING gin(skill_ids);
CREATE INDEX IF NOT EXISTS profile_search_gin ON profiles USING gin(to_tsvector('simple',search_text));
CREATE INDEX IF NOT EXISTS profile_school_idx ON profiles (lower((student_details::jsonb)->'fields'->>'college'));
CREATE INDEX IF NOT EXISTS profile_branch_idx ON profiles (lower((student_details::jsonb)->'fields'->>'branch'));
CREATE INDEX IF NOT EXISTS profile_goal_gin ON profiles USING gin (((student_details::jsonb)->'openTo'));
CREATE TABLE IF NOT EXISTS discovery_feedback (
    pair_key varchar(73) PRIMARY KEY,
    viewer uuid NOT NULL REFERENCES profiles(public_id) ON DELETE CASCADE,
    subject uuid NOT NULL REFERENCES profiles(public_id) ON DELETE CASCADE,
    saved boolean NOT NULL DEFAULT false,
    hidden boolean NOT NULL DEFAULT false,
    blocked boolean NOT NULL DEFAULT false,
    preference integer NOT NULL DEFAULT 0,
    impressions integer NOT NULL DEFAULT 0,
    visits integer NOT NULL DEFAULT 0,
    accepted boolean NOT NULL DEFAULT false,
    collaborated boolean NOT NULL DEFAULT false,
    CHECK (viewer <> subject),
    UNIQUE (viewer,subject)
);
CREATE INDEX IF NOT EXISTS feedback_reverse_idx ON discovery_feedback(subject,viewer) WHERE blocked;
COMMIT;
