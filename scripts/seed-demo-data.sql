-- Demo data so the Ask agent, Insights, Recommendations and the Admin page have something to
-- show without creating accounts one by one. Safe to run twice: users are keyed on a fixed,
-- clearly-synthetic UUID range (see below) with ON CONFLICT DO NOTHING, and each user's books are
-- only inserted while that user has none yet, so a second run inserts nothing new.
--
-- These users cannot log in - there is no matching Keycloak account, no password, nothing in the
-- Keycloak database. They only exist as rows in this app's own "users" table, exactly like any
-- other row created by /api/me on first login, just inserted directly instead of through a login.
--
-- Run (from the project root, after `docker compose ... up -d`):
--   docker compose exec -T db psql -U library -d library_db < scripts/seed-demo-data.sql
-- Remove again with scripts/remove-demo-data.sql.

BEGIN;

-- ============================================================================================
-- 1. Demo users
-- ============================================================================================
-- id: a fixed, obviously-synthetic UUID range (aaaaaaaa-0000-4000-8000-00000000000N) - version 4
-- shaped so it is a valid UUID, but nowhere near the random space Keycloak actually issues, so it
-- can never collide with a real user. This is the same id a real user would get in /api/me (the
-- Keycloak token's "sub"), just chosen by hand instead of issued by Keycloak.
-- email: @example.com is reserved for documentation/testing (RFC 2606) and is never a real
-- address, so these rows are unambiguously demo data.
INSERT INTO users (id, username, email, first_name, last_name, created_at) VALUES
    ('aaaaaaaa-0000-4000-8000-000000000001', 'arben.krasniqi.demo',  'arben.krasniqi@example.com',  'Arben',  'Krasniqi',  now() - interval '62 days'),
    ('aaaaaaaa-0000-4000-8000-000000000002', 'elira.hoxha.demo',     'elira.hoxha@example.com',     'Elira',  'Hoxha',     now() - interval '59 days'),
    ('aaaaaaaa-0000-4000-8000-000000000003', 'marco.bellini.demo',   'marco.bellini@example.com',   'Marco',  'Bellini',   now() - interval '55 days'),
    ('aaaaaaaa-0000-4000-8000-000000000004', 'sofia.martins.demo',   'sofia.martins@example.com',   'Sofia',  'Martins',   now() - interval '50 days'),
    ('aaaaaaaa-0000-4000-8000-000000000005', 'driton.gashi.demo',    'driton.gashi@example.com',    'Driton', 'Gashi',     now() - interval '47 days'),
    ('aaaaaaaa-0000-4000-8000-000000000006', 'yuki.tanaka.demo',     'yuki.tanaka@example.com',     'Yuki',   'Tanaka',    now() - interval '44 days'),
    ('aaaaaaaa-0000-4000-8000-000000000007', 'besa.shehu.demo',      'besa.shehu@example.com',      'Besa',   'Shehu',     now() - interval '40 days'),
    ('aaaaaaaa-0000-4000-8000-000000000008', 'liam.oconnor.demo',    'liam.oconnor@example.com',    'Liam',   'O''Connor', now() - interval '37 days'),
    ('aaaaaaaa-0000-4000-8000-000000000009', 'vera.nielsen.demo',    'vera.nielsen@example.com',    'Vera',   'Nielsen',   now() - interval '33 days'),
    ('aaaaaaaa-0000-4000-8000-000000000010', 'fatjon.berisha.demo',  'fatjon.berisha@example.com',  'Fatjon', 'Berisha',   now() - interval '30 days'),
    ('aaaaaaaa-0000-4000-8000-000000000011', 'amira.haddad.demo',    'amira.haddad@example.com',    'Amira',  'Haddad',    now() - interval '20 days'),
    ('aaaaaaaa-0000-4000-8000-000000000012', 'nora.lindqvist.demo',  'nora.lindqvist@example.com',  'Nora',   'Lindqvist', now() - interval '18 days')
ON CONFLICT (id) DO NOTHING;

-- ============================================================================================
-- 2. Books
-- ============================================================================================
-- A shared catalog of real, recognizable titles (so the same book shows up under several owners
-- - that's what makes "most popular book" and the "similar readers" recommendation signal mean
-- anything) plus a per-user ownership list (which catalog book, and that user's reading status).
-- The actual INSERT only runs per user while that user currently has zero books, so re-running
-- this script after books already exist is a no-op - no unique constraint on (user, title) is
-- needed for that.
WITH catalog (book_key, title, author, genre, price, pages) AS (
    VALUES
        -- Fantasy
        (1,  'The Hobbit',                          'J.R.R. Tolkien',       'Fantasy',          9.99, 310),
        (2,  'A Game of Thrones',                    'George R.R. Martin',   'Fantasy',         14.99, 694),
        (3,  'The Name of the Wind',                  'Patrick Rothfuss',     'Fantasy',         12.50, 662),
        (4,  'Mistborn: The Final Empire',            'Brandon Sanderson',    'Fantasy',         11.99, 541),
        (5,  'The Witcher: The Last Wish',            'Andrzej Sapkowski',    'Fantasy',         10.99, 352),
        -- Thriller
        (6,  'Gone Girl',                             'Gillian Flynn',        'Thriller',         8.99, 419),
        (7,  'The Girl with the Dragon Tattoo',       'Stieg Larsson',        'Thriller',         9.50, 465),
        (8,  'The Da Vinci Code',                     'Dan Brown',            'Thriller',         7.99, 489),
        (9,  'Shutter Island',                        'Dennis Lehane',        'Thriller',         8.50, 325),
        (10, 'The Silent Patient',                    'Alex Michaelides',     'Thriller',        10.99, 325),
        -- Historical drama
        (11, 'All the Light We Cannot See',           'Anthony Doerr',        'Historical drama', 13.99, 531),
        (12, 'The Book Thief',                        'Markus Zusak',         'Historical drama',  9.99, 552),
        (13, 'Kronike ne Gur',                        'Ismail Kadare',        'Historical drama',  6.50, 180),
        (14, 'Gjenerali i Ushtrise se Vdekur',        'Ismail Kadare',        'Historical drama',  7.00, 210),
        (15, 'The Nightingale',                       'Kristin Hannah',       'Historical drama', 12.99, 440),
        -- Aksion
        (16, 'Killing Floor',                         'Lee Child',            'Aksion',            7.50, 400),
        (17, 'The Bourne Identity',                   'Robert Ludlum',        'Aksion',            8.00, 480),
        (18, 'Rainbow Six',                           'Tom Clancy',           'Aksion',            9.99, 896),
        (19, 'First Blood',                           'David Morrell',        'Aksion',            6.99, 165),
        (20, 'Die Trying',                            'Lee Child',            'Aksion',            7.99, 467),
        -- Sci-Fi
        (21, 'Dune',                                  'Frank Herbert',        'Sci-Fi',           12.00, 688),
        (22, 'Children of Dune',                      'Frank Herbert',        'Sci-Fi',           11.50, 408),
        (23, '1984',                                  'George Orwell',        'Sci-Fi',            6.99, 328),
        (24, 'Project Hail Mary',                     'Andy Weir',            'Sci-Fi',           13.99, 496),
        (25, 'The Martian',                           'Andy Weir',            'Sci-Fi',           10.99, 369),
        (26, 'Foundation',                            'Isaac Asimov',         'Sci-Fi',            9.99, 255),
        -- Romance
        (27, 'Pride and Prejudice',                   'Jane Austen',          'Romance',           5.99, 180),
        (28, 'The Notebook',                          'Nicholas Sparks',      'Romance',           7.99, 214),
        (29, 'Me Before You',                         'Jojo Moyes',           'Romance',           9.50, 369),
        (30, 'Outlander',                             'Diana Gabaldon',       'Romance',          11.99, 627),
        (31, 'It Ends with Us',                       'Colleen Hoover',       'Romance',          10.99, 376),
        -- Non-fiction
        (32, 'Sapiens: A Brief History of Humankind', 'Yuval Noah Harari',    'Non-fiction',      14.99, 443),
        (33, 'Atomic Habits',                         'James Clear',          'Non-fiction',      11.99, 320),
        (34, 'Educated',                              'Tara Westover',        'Non-fiction',      10.50, 334),
        (35, 'Thinking, Fast and Slow',                'Daniel Kahneman',      'Non-fiction',      12.99, 499)
),
ownership (user_id, book_key, status) AS (
    VALUES
        -- Arben Krasniqi - 15 books (tied for most)
        ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  1, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  2, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  3, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  4, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  5, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  6, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  7, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  8, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000001'::uuid,  9, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000001'::uuid, 10, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000001'::uuid, 21, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000001'::uuid, 22, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000001'::uuid, 23, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000001'::uuid, 32, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000001'::uuid, 33, 'TO_READ'),

        -- Elira Hoxha - 15 books (tied for most)
        ('aaaaaaaa-0000-4000-8000-000000000002'::uuid,  1, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000002'::uuid,  2, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 11, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 12, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 13, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 14, 'READING'),
        ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 15, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 27, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 28, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 29, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 30, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 31, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 21, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 24, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000002'::uuid, 25, 'TO_READ'),

        -- Marco Bellini - 12 books
        ('aaaaaaaa-0000-4000-8000-000000000003'::uuid,  6, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000003'::uuid,  7, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000003'::uuid,  8, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000003'::uuid,  9, 'READING'),
        ('aaaaaaaa-0000-4000-8000-000000000003'::uuid, 10, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000003'::uuid, 16, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000003'::uuid, 17, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000003'::uuid, 18, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000003'::uuid, 19, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000003'::uuid, 20, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000003'::uuid, 21, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000003'::uuid, 24, 'TO_READ'),

        -- Sofia Martins - 10 books
        ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 11, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 12, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 13, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 14, 'READING'),
        ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 15, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 27, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 28, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 29, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 30, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000004'::uuid, 31, 'TO_READ'),

        -- Driton Gashi - 9 books
        ('aaaaaaaa-0000-4000-8000-000000000005'::uuid, 16, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000005'::uuid, 17, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000005'::uuid, 18, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000005'::uuid, 19, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000005'::uuid, 20, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000005'::uuid,  1, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000005'::uuid,  2, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000005'::uuid,  3, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000005'::uuid, 21, 'COMPLETED'),

        -- Yuki Tanaka - 8 books
        ('aaaaaaaa-0000-4000-8000-000000000006'::uuid, 21, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000006'::uuid, 22, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000006'::uuid, 23, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000006'::uuid, 24, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000006'::uuid, 25, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000006'::uuid, 26, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000006'::uuid, 32, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000006'::uuid, 33, 'COMPLETED'),

        -- Besa Shehu - 7 books (one per genre)
        ('aaaaaaaa-0000-4000-8000-000000000007'::uuid,  1, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000007'::uuid,  6, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000007'::uuid, 11, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000007'::uuid, 16, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000007'::uuid, 21, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000007'::uuid, 27, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000007'::uuid, 32, 'TO_READ'),

        -- Liam O'Connor - 6 books
        ('aaaaaaaa-0000-4000-8000-000000000008'::uuid,  2, 'TO_READ'),   ('aaaaaaaa-0000-4000-8000-000000000008'::uuid,  7, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000008'::uuid, 12, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000008'::uuid, 17, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000008'::uuid, 22, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000008'::uuid, 28, 'TO_READ'),

        -- Vera Nielsen - 5 books
        ('aaaaaaaa-0000-4000-8000-000000000009'::uuid,  3, 'COMPLETED'), ('aaaaaaaa-0000-4000-8000-000000000009'::uuid,  8, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000009'::uuid, 13, 'READING'),   ('aaaaaaaa-0000-4000-8000-000000000009'::uuid, 18, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000009'::uuid, 23, 'TO_READ'),

        -- Fatjon Berisha - 3 books
        ('aaaaaaaa-0000-4000-8000-000000000010'::uuid,  4, 'TO_READ'),
        ('aaaaaaaa-0000-4000-8000-000000000010'::uuid,  9, 'COMPLETED'),
        ('aaaaaaaa-0000-4000-8000-000000000010'::uuid, 14, 'READING')

        -- Amira Haddad and Nora Lindqvist deliberately own 0 books (new, empty accounts).
)
INSERT INTO books (user_id, title, author, genre, status, price, pages, created_at, updated_at)
SELECT o.user_id, c.title, c.author, c.genre, o.status, c.price, c.pages,
       now() - (c.book_key || ' days')::interval, now() - (c.book_key || ' days')::interval
FROM ownership o
JOIN catalog c ON c.book_key = o.book_key
WHERE NOT EXISTS (SELECT 1 FROM books b WHERE b.user_id = o.user_id);

COMMIT;
