-- V8 -> V9. Stop the API and make a backup before running this transaction.
BEGIN;
SET LOCAL lock_timeout = '5s';
LOCK TABLE profiles IN ACCESS EXCLUSIVE MODE;

CREATE TABLE profile_education (
    account_id varchar(300) NOT NULL REFERENCES profiles(account_id) ON DELETE CASCADE PRIMARY KEY,
    college varchar(120),
    university varchar(120),
    degree varchar(120),
    branch varchar(120),
    admission_year varchar(120),
    graduation_year varchar(120),
    study_year varchar(120),
    semester varchar(120),
    cgpa varchar(120)
);
CREATE TABLE profile_preferences (
    account_id varchar(300) NOT NULL REFERENCES profiles(account_id) ON DELETE CASCADE PRIMARY KEY,
    languages varchar(120),
    programming varchar(300),
    tools varchar(300),
    learning varchar(300),
    goals varchar(300),
    interests varchar(300),
    contact_email varchar(120),
    needs varchar(120),
    availability varchar(120),
    measure_discovery varchar(120)
);
CREATE TABLE profile_skills (
    account_id varchar(300) NOT NULL REFERENCES profiles(account_id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    label varchar(40) NOT NULL,
    skill_key varchar(80),
    PRIMARY KEY (account_id, position)
);
CREATE TABLE profile_skill_levels (
    account_id varchar(300) NOT NULL REFERENCES profiles(account_id) ON DELETE CASCADE,
    skill_key varchar(80) NOT NULL,
    proficiency varchar(16) NOT NULL CHECK (proficiency IN ('Beginner','Intermediate','Advanced','Expert')),
    PRIMARY KEY (account_id, skill_key)
);
CREATE TABLE profile_collaboration_goals (
    account_id varchar(300) NOT NULL REFERENCES profiles(account_id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    goal varchar(60) NOT NULL,
    PRIMARY KEY (account_id, position),
    UNIQUE (account_id, goal) DEFERRABLE INITIALLY DEFERRED
);
CREATE TABLE profile_links (
    account_id varchar(300) NOT NULL REFERENCES profiles(account_id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    platform varchar(30) NOT NULL, label varchar(50), url text,
    PRIMARY KEY (account_id, position)
);
CREATE TABLE profile_projects (
    account_id varchar(300) NOT NULL REFERENCES profiles(account_id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    name varchar(100) NOT NULL, description varchar(700), technologies varchar(250),
    repository text, demo text, status varchar(25), contribution varchar(400),
    PRIMARY KEY (account_id, position)
);
CREATE TABLE profile_experience (
    account_id varchar(300) NOT NULL REFERENCES profiles(account_id) ON DELETE CASCADE,
    position integer NOT NULL CHECK (position >= 0),
    entry_type varchar(50) NOT NULL, title varchar(120), organization varchar(120),
    entry_date varchar(60), description varchar(600), url text,
    PRIMARY KEY (account_id, position)
);

-- Keep the labels in their original order. V8's sorted IDs cannot be paired by array position.
INSERT INTO profile_skills(account_id,position,label)
SELECT p.account_id, i-1, tag FROM profiles p, unnest(p.skills) WITH ORDINALITY AS s(tag,i);

CREATE TEMP TABLE original_students ON COMMIT DROP AS
SELECT account_id, student_details::jsonb AS details, student_details::jsonb->'fields' AS fields
FROM profiles WHERE student_details IS NOT NULL;
ALTER TABLE original_students ADD PRIMARY KEY(account_id);

INSERT INTO profile_education(account_id,college,university,degree,branch,admission_year,graduation_year,study_year,semester,cgpa)
SELECT account_id, fields->>'college',
       fields->>'university',
       fields->>'degree',
       fields->>'branch',
       fields->>'admission',
       fields->>'graduation',
       fields->>'year',
       fields->>'semester',
       fields->>'cgpa'
FROM profiles LEFT JOIN original_students USING (account_id);
INSERT INTO profile_preferences(account_id,languages,programming,tools,learning,goals,interests,contact_email,needs,availability,measure_discovery)
SELECT account_id, fields->>'languages',
       fields->>'programming',
       fields->>'tools',
       fields->>'learning',
       fields->>'goals',
       fields->>'interests',
       fields->>'contactEmail',
       fields->>'needs',
       fields->>'availability',
       fields->>'measureDiscovery'
FROM profiles LEFT JOIN original_students USING (account_id);
INSERT INTO profile_skill_levels(account_id,skill_key,proficiency)
SELECT account_id, substr(key,7), value FROM original_students, jsonb_each_text(fields)
WHERE key LIKE 'level.%';
INSERT INTO profile_collaboration_goals(account_id,position,goal)
SELECT account_id, i-1, goal FROM original_students,
    jsonb_array_elements_text(details->'openTo') WITH ORDINALITY AS g(goal,i);
INSERT INTO profile_links(account_id,position,platform,label,url)
SELECT account_id, i-1, item->>'platform', item->>'label', item->>'url' FROM original_students,
    jsonb_array_elements(details->'links') WITH ORDINALITY AS l(item,i);
INSERT INTO profile_projects(account_id,position,name,description,technologies,repository,demo,status,contribution)
SELECT account_id, i-1, item->>'name', item->>'description', item->>'technologies', item->>'repository',
       item->>'demo', item->>'status', item->>'contribution' FROM original_students,
    jsonb_array_elements(details->'projects') WITH ORDINALITY AS p(item,i);
INSERT INTO profile_experience(account_id,position,entry_type,title,organization,entry_date,description,url)
SELECT account_id, i-1, item->>'type', item->>'title', item->>'organization',
       item->>'date', item->>'description', item->>'url' FROM original_students,
    jsonb_array_elements(details->'experience') WITH ORDINALITY AS x(item,i);

-- Reconstruct each section from its new rows. Unknown fields or changed list order abort the whole upgrade.
DO $verify$
BEGIN
    IF EXISTS (
        SELECT FROM profiles p WHERE p.skills IS DISTINCT FROM ARRAY(
            SELECT s.label FROM profile_skills s WHERE s.account_id=p.account_id ORDER BY s.position)
    ) THEN
        RAISE EXCEPTION 'V9 stopped because the skills changed';
    END IF;
    IF EXISTS (
        SELECT FROM original_students s
        LEFT JOIN profile_education e USING (account_id)
        LEFT JOIN profile_preferences pref USING (account_id)
        WHERE s.details IS DISTINCT FROM jsonb_build_object(
            'fields', jsonb_strip_nulls(jsonb_build_object(
                'college',e.college,
                'university',e.university,
                'degree',e.degree,
                'branch',e.branch,
                'admission',e.admission_year,
                'graduation',e.graduation_year,
                'year',e.study_year,
                'semester',e.semester,
                'cgpa',e.cgpa,
                'languages',pref.languages,
                'programming',pref.programming,
                'tools',pref.tools,
                'learning',pref.learning,
                'goals',pref.goals,
                'interests',pref.interests,
                'contactEmail',pref.contact_email,
                'needs',pref.needs,
                'availability',pref.availability,
                'measureDiscovery',pref.measure_discovery
            )) || coalesce((SELECT jsonb_object_agg('level.' || skill_key,proficiency)
                           FROM profile_skill_levels l WHERE l.account_id=s.account_id),'{}'),
            'openTo', coalesce((SELECT jsonb_agg(g.goal ORDER BY position)
                              FROM profile_collaboration_goals g WHERE g.account_id=s.account_id),'[]'),
            'links', coalesce((SELECT jsonb_agg(to_jsonb(l)-'account_id'-'position' ORDER BY position)
                              FROM profile_links l WHERE l.account_id=s.account_id),'[]'),
            'projects', coalesce((SELECT jsonb_agg(to_jsonb(p)-'account_id'-'position' ORDER BY position)
                                 FROM profile_projects p WHERE p.account_id=s.account_id),'[]'),
            'experience', coalesce((SELECT jsonb_agg(jsonb_build_object('type',x.entry_type,'title',x.title,
                          'organization',x.organization,'date',x.entry_date,'description',x.description,'url',x.url)
                          ORDER BY position) FROM profile_experience x WHERE x.account_id=s.account_id),'[]')
        )
    ) THEN
        RAISE EXCEPTION 'V9 stopped because a student section changed or contained an unknown field';
    END IF;
END $verify$;

CREATE INDEX profile_skills_lookup ON profile_skills(skill_key,account_id);
CREATE INDEX profile_goals_lookup ON profile_collaboration_goals(goal,account_id);
CREATE INDEX profile_education_college ON profile_education(lower(college));
CREATE INDEX profile_education_branch ON profile_education(lower(branch));
ALTER TABLE profiles DROP COLUMN student_details, DROP COLUMN skills, DROP COLUMN skill_ids;
-- DiscoveryIndex fills canonical keys and refreshes the search document on first start.
UPDATE profiles SET search_text=NULL;
COMMIT;
