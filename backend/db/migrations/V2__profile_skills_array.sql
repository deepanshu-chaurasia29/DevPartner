-- Run once with the application stopped and the target schema on the search path.
-- Existing installations have profile_skills. Fresh Hibernate schemas already have skills.
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE profiles IN ACCESS EXCLUSIVE MODE;

DO $migration$
BEGIN
    IF to_regclass('profile_skills') IS NOT NULL THEN
        LOCK TABLE profile_skills IN ACCESS EXCLUSIVE MODE;
        ALTER TABLE profiles ADD COLUMN skills varchar(40)[] NOT NULL DEFAULT '{}';

        UPDATE profiles AS p
        SET skills = ordered.tags
        FROM (
            SELECT account_id, array_agg(skill ORDER BY skill_index) AS tags
            FROM profile_skills
            GROUP BY account_id
        ) AS ordered
        WHERE p.account_id = ordered.account_id;

        -- Compare the original tags and their zero-based positions before retiring the table.
        IF (SELECT count(*) FROM profile_skills) <>
           (SELECT coalesce(sum(cardinality(skills)), 0) FROM profiles)
           OR EXISTS (
               SELECT 1 FROM profile_skills AS s
               LEFT JOIN profiles AS p USING (account_id)
               WHERE p.skills[s.skill_index + 1] IS DISTINCT FROM s.skill
           ) THEN
            RAISE EXCEPTION 'Skill migration failed. Check account IDs and skill positions.';
        END IF;

        DROP TABLE profile_skills;
    END IF;
END;
$migration$;

-- Counting distinct values also rejects null elements. The API keeps the first spelling.
CREATE FUNCTION profile_skills_are_distinct(tags varchar[])
RETURNS boolean LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE
AS $$
    SELECT cardinality(tags) = count(DISTINCT lower(btrim(tag)))
    FROM unnest(tags) AS items(tag)
$$;

ALTER TABLE profiles
    ALTER COLUMN skills SET DEFAULT '{}',
    ADD CONSTRAINT profiles_skills_valid CHECK (
        cardinality(skills) <= 30
        AND (cardinality(skills) = 0 OR (array_ndims(skills) = 1 AND array_lower(skills, 1) = 1))
        AND profile_skills_are_distinct(skills)
    );
COMMIT;
