-- =============================================================================
-- SchemeSathi CLI - read-only prerequisite check (NO schema changes are needed)
-- The CLI reuses the existing scheme_sathi database exactly as the website created it.
-- This script only READS; run it to confirm the tables the CLI uses are present:
--   mysql -u root -p scheme_sathi < sql\check-prerequisites.sql
-- =============================================================================
USE scheme_sathi;

-- 1. Tables used by the CLI (expect 14 rows)
SELECT TABLE_NAME
  FROM information_schema.TABLES
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME IN ('users','user_profiles','sessions','saved_schemes','schemes','categories','departments',
                      'states','scheme_benefits','eligibility_criteria','scheme_documents','required_documents',
                      'eligibility_rules','attribute_options')
 ORDER BY TABLE_NAME;

-- 2. Row counts the CLI depends on
SELECT (SELECT COUNT(*) FROM schemes WHERE is_active = TRUE)  AS active_schemes,
       (SELECT COUNT(*) FROM categories)                      AS categories,
       (SELECT COUNT(*) FROM eligibility_rules)               AS eligibility_rules,
       (SELECT COUNT(*) FROM attribute_options
         WHERE attribute_code IN ('OCCUPATION','GENDER','EDUCATION_LEVEL')) AS profile_options,
       (SELECT COUNT(*) FROM users)                           AS users;

-- 3. Keys that enforce the CLI's rules (unique username, no duplicate saved scheme)
SELECT TABLE_NAME, CONSTRAINT_NAME, CONSTRAINT_TYPE
  FROM information_schema.TABLE_CONSTRAINTS
 WHERE TABLE_SCHEMA = DATABASE()
   AND TABLE_NAME IN ('users','saved_schemes','user_profiles')
 ORDER BY TABLE_NAME, CONSTRAINT_TYPE;

-- 4. Privileges of the application account (needs SELECT, INSERT, UPDATE, DELETE)
SHOW GRANTS FOR CURRENT_USER();
