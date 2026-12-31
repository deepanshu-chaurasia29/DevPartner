-- Bound values only. Keep optional profile details out of the searchable document.
WITH wanted AS NOT MATERIALIZED (
    SELECT CAST(string_to_array(:must, ',') AS varchar[]) AS required,
           CAST(string_to_array(:target, ',') AS varchar[]) AS targets,
           CAST(string_to_array(:goals, ',') AS varchar[]) AS goals,
           CAST(string_to_array(:partial, ',') AS varchar[]) AS prefixes,
           CAST(string_to_array(:desired, ',') AS varchar[]) AS desired
), skill_pairs AS (
    SELECT DISTINCT ON (s.account_id, s.skill_key) s.account_id, s.skill_key
    FROM profile_skills s CROSS JOIN wanted w
    WHERE s.skill_key IS NOT NULL AND
          ((:personalized AND (cardinality(w.targets)>0 OR :complement OR :roleSearch)) OR s.skill_key=ANY(w.targets) OR s.skill_key=ANY(w.prefixes))
    ORDER BY s.account_id, s.skill_key
), hits AS (
    SELECT s.account_id, count(*) AS total,
           count(*) FILTER (WHERE s.skill_key=ANY(w.required)) AS required_count,
           count(*) FILTER (WHERE s.skill_key=ANY(w.targets)) AS shared,
           bool_or(s.skill_key=ANY(w.prefixes)) AS partial_hit,
           bool_or(s.skill_key=ANY(w.desired)) AS offers
    FROM skill_pairs s CROSS JOIN wanted w
    GROUP BY s.account_id
), partners AS (
    SELECT recipient_id AS peer FROM connection_requests WHERE sender_id=:account AND status='ACCEPTED'
    UNION ALL
    SELECT sender_id FROM connection_requests WHERE recipient_id=:account AND status='ACCEPTED'
), shared_goals AS (
    SELECT g.account_id, count(*) AS shared
    FROM profile_collaboration_goals g CROSS JOIN wanted w
    WHERE g.goal=ANY(w.goals)
    GROUP BY g.account_id
)
SELECT p.account_id
FROM profiles p CROSS JOIN wanted w
LEFT JOIN profile_education e ON e.account_id=p.account_id
LEFT JOIN profile_preferences pref ON pref.account_id=p.account_id
LEFT JOIN hits h ON h.account_id=p.account_id
LEFT JOIN shared_goals g ON g.account_id=p.account_id
LEFT JOIN discovery_feedback f ON f.viewer=:viewer AND f.subject=p.public_id
WHERE p.account_id<>:account AND (p.account_status IS NULL OR p.account_status='ACTIVE')
  AND (p.profile_visibility IS NULL OR p.profile_visibility='members')
  AND NOT EXISTS (SELECT 1 FROM discovery_feedback rev
                  WHERE rev.viewer=p.public_id AND rev.subject=:viewer AND rev.blocked)
  AND (CASE WHEN :hidden THEN (f.hidden OR f.blocked OR f.preference<0)
            ELSE NOT coalesce(f.hidden,false) AND NOT coalesce(f.blocked,false)
              AND (:saved OR coalesce(f.preference,0)>=0) END)
  AND (NOT :saved OR f.saved)
  AND (:saved OR :hidden OR NOT EXISTS (SELECT 1 FROM partners WHERE peer=p.account_id))
  AND (cardinality(w.required)=0 OR h.required_count=cardinality(w.required))
  AND (NOT :requireHit OR h.shared>0)
  -- A reverse need can also qualify. Java evaluates those free-text needs in batches.
  AND (NOT :complement OR nullif(trim(pref.needs),'') IS NOT NULL OR
       (CASE WHEN cardinality(w.desired)=0 THEN h.total>h.shared ELSE h.offers END))
  AND (:college='' OR lower(e.college)=lower(:college))
  AND (:branch='' OR lower(e.branch)=lower(:branch))
  AND (:academicYear='' OR e.study_year=:academicYear)
  AND (:availability='' OR pref.availability=:availability)
  AND (:goal='' OR EXISTS (SELECT 1 FROM profile_collaboration_goals g
                           WHERE g.account_id=p.account_id AND g.goal=:goal))
  AND (:project='' OR EXISTS (
       SELECT 1 FROM profile_projects pr WHERE pr.account_id=p.account_id
       AND to_tsvector('simple',concat_ws(' ',pr.name,pr.description,pr.technologies,pr.contribution))
           @@ plainto_tsquery('simple',:project)))
  AND (:keywords='' OR to_tsvector('simple',p.search_text) @@ plainto_tsquery('simple',:keywords)
       OR position(lower(:keywords) in lower(p.search_text))>0
       OR EXISTS (SELECT 1 FROM profile_collaboration_goals badge
                  WHERE badge.account_id=p.account_id AND position(lower(:keywords) in lower(badge.goal))>0))
  AND (:level=0 OR (
       EXISTS (SELECT 1 FROM profile_skills s
         JOIN profile_skill_levels l ON l.account_id=s.account_id AND l.skill_key=s.skill_key
         WHERE s.account_id=p.account_id AND ((:personalized AND NOT :requireHit) OR s.skill_key=ANY(w.targets))
         AND array_position(ARRAY['Beginner','Intermediate','Advanced','Expert'],l.proficiency) >= :level)
       AND NOT EXISTS (SELECT 1 FROM unnest(w.required) k WHERE NOT EXISTS (
           SELECT 1 FROM profile_skill_levels l WHERE l.account_id=p.account_id AND l.skill_key=k
           AND array_position(ARRAY['Beginner','Intermediate','Advanced','Expert'],l.proficiency) >= :level))))
-- Rank before the shortlist limit. A large skill list can have many hits but a low Dice score.
-- Optional prefix matches get their exact partial credit in the final Java comparison.
ORDER BY CASE WHEN :roleSearch AND g.shared>0 THEN
    CASE WHEN h.offers THEN 2 ELSE 1 END ELSE 0 END DESC, (
    :skillWeight * CASE
        WHEN cardinality(w.targets)=0 OR h.shared IS NULL THEN 0
        WHEN :personalized THEN 2.0*h.shared / (cardinality(w.targets)+h.total)
        ELSE 1.0*h.shared / cardinality(w.targets) END
    + :goalWeight * coalesce(1.0*g.shared / nullif(cardinality(w.goals),0),0)
) DESC, coalesce(h.partial_hit,false) DESC, p.public_id
