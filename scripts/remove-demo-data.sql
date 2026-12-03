-- Removes exactly the demo users/books added by scripts/seed-demo-data.sql, and nothing else.
-- Books go automatically via "ON DELETE CASCADE" on books.user_id - no need to delete them here.
--
-- Belt and suspenders: matches only rows that are BOTH in the fixed demo UUID range AND have an
-- @example.com email, so this can never touch a real account even if the id range or the email
-- convention were reused by coincidence.
--
-- Run (from the project root):
--   docker compose exec -T db psql -U library -d library_db < scripts/remove-demo-data.sql

BEGIN;

DELETE FROM users
WHERE email LIKE '%@example.com'
  AND id = ANY (ARRAY[
    'aaaaaaaa-0000-4000-8000-000000000001',
    'aaaaaaaa-0000-4000-8000-000000000002',
    'aaaaaaaa-0000-4000-8000-000000000003',
    'aaaaaaaa-0000-4000-8000-000000000004',
    'aaaaaaaa-0000-4000-8000-000000000005',
    'aaaaaaaa-0000-4000-8000-000000000006',
    'aaaaaaaa-0000-4000-8000-000000000007',
    'aaaaaaaa-0000-4000-8000-000000000008',
    'aaaaaaaa-0000-4000-8000-000000000009',
    'aaaaaaaa-0000-4000-8000-000000000010',
    'aaaaaaaa-0000-4000-8000-000000000011',
    'aaaaaaaa-0000-4000-8000-000000000012'
  ]::uuid[]);

COMMIT;
