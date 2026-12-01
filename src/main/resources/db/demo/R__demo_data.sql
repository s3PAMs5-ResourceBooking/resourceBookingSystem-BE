-- =====================================================================================
-- Dane demonstracyjne (TYLKO profil "demo" — patrz application-demo.yaml).
--
-- Migracja powtarzalna (R__): Flyway uruchamia ją po wszystkich migracjach wersjonowanych
-- i ponownie tylko wtedy, gdy zmieni się treść pliku. Wszystkie wiersze mają stałe UUID
-- i ON CONFLICT DO NOTHING, więc ponowne wykonanie niczego nie dubluje.
--
-- Terminy liczone są względem chwili uruchomienia (bieżący tydzień, czas Europe/Warsaw),
-- żeby kalendarz zawsze pokazywał coś „na teraz”.
--
-- Konta w aplikacji (keycloak_id = "seed:<email>" — nie zależą od Keycloak):
--   admin@test.local      Anna Admin       administrator (is_admin = true)
--   user@test.local       Jan Testowy      użytkownik
--   pracownik@test.local  Piotr Pracownik  użytkownik, grupa /pracownicy (laboratorium B-12)
-- Wystarczy ręcznie założyć w Keycloak użytkownika z tym samym, zweryfikowanym adresem e-mail:
-- przy pierwszym logowaniu konto „seed:” zostanie z nim powiązane (UserProvisioningService)
-- wraz z rezerwacjami i powiadomieniami. Administrator musi mieć w Keycloak rolę realmu ADMIN —
-- flaga is_admin jest przy każdym logowaniu odświeżana z tokenu.
-- =====================================================================================

-- Termin: tydzień względem bieżącego (0 = ten, 1 = następny, -1 = poprzedni),
-- dzień tygodnia ISO (1 = poniedziałek) i godzina lokalna.
CREATE OR REPLACE FUNCTION pg_temp.demo_at(week_offset INT, iso_day INT, local_time TIME) RETURNS TIMESTAMPTZ
    LANGUAGE sql STABLE AS
$$
SELECT (date_trunc('week', now() AT TIME ZONE 'Europe/Warsaw')
            + make_interval(days => week_offset * 7 + iso_day - 1)
            + local_time) AT TIME ZONE 'Europe/Warsaw'
$$;

-- ---------------------------------------------------------------- użytkownicy ----------
INSERT INTO app_user (id, keycloak_id, email, first_name, last_name, blocked, is_admin, ical_token)
VALUES ('a0000000-0000-4000-8000-000000000001', 'seed:admin@test.local',
        'admin@test.local', 'Anna', 'Admin', FALSE, TRUE, NULL),
       ('a0000000-0000-4000-8000-000000000002', 'seed:user@test.local',
        'user@test.local', 'Jan', 'Testowy', FALSE, FALSE, 'demo-user-calendar-token'),
       ('a0000000-0000-4000-8000-000000000003', 'seed:pracownik@test.local',
        'pracownik@test.local', 'Piotr', 'Pracownik', FALSE, FALSE, NULL)
ON CONFLICT DO NOTHING;

-- -------------------------------------------------------------- typy zasobów ----------
INSERT INTO resource_type (id, code, name, description, attribute_schema)
VALUES ('b0000000-0000-4000-8000-000000000001', 'ROOM', 'Sala', 'Sale wykładowe, laboratoria i salki spotkań',
        '[{"key": "seats", "label": "Liczba miejsc", "type": "INTEGER", "required": true, "allowedValues": [], "min": 1, "max": 500},
          {"key": "projector", "label": "Projektor", "type": "BOOLEAN", "required": false, "allowedValues": [], "min": null, "max": null},
          {"key": "board", "label": "Tablica", "type": "ENUM", "required": false, "allowedValues": ["WHITE", "CHALK", "NONE"], "min": null, "max": null}]'),
       ('b0000000-0000-4000-8000-000000000002', 'CAR', 'Samochód służbowy', 'Pojazdy floty uczelni',
        '[{"key": "seats", "label": "Liczba miejsc", "type": "INTEGER", "required": true, "allowedValues": [], "min": 1, "max": 9},
          {"key": "fuel", "label": "Napęd", "type": "ENUM", "required": true, "allowedValues": ["PB95", "ON", "HYBRID", "EV"], "min": null, "max": null},
          {"key": "plate", "label": "Numer rejestracyjny", "type": "STRING", "required": true, "allowedValues": [], "min": null, "max": null}]'),
       ('b0000000-0000-4000-8000-000000000003', 'LAPTOP', 'Laptop', 'Sprzęt komputerowy do wypożyczenia',
        '[{"key": "ram_gb", "label": "Pamięć RAM (GB)", "type": "INTEGER", "required": true, "allowedValues": [], "min": 4, "max": 128},
          {"key": "os", "label": "System", "type": "ENUM", "required": true, "allowedValues": ["WINDOWS", "LINUX", "MACOS"], "min": null, "max": null},
          {"key": "gpu", "label": "Dedykowana karta graficzna", "type": "BOOLEAN", "required": false, "allowedValues": [], "min": null, "max": null}]')
ON CONFLICT DO NOTHING;

-- --------------------------------------------------------------------- zasoby ----------
INSERT INTO resource (id, type_id, name, description, location, attributes,
                      requires_approval, max_duration_min, min_advance_min, is_active)
VALUES
    -- sala ogólnodostępna, dni robocze 7–21
    ('c0000000-0000-4000-8000-000000000001', 'b0000000-0000-4000-8000-000000000001', 'Sala A-101',
     'Sala ćwiczeniowa z projektorem', 'Budynek A, piętro 1',
     '{"seats": 30, "projector": true, "board": "WHITE"}', FALSE, 240, NULL, TRUE),
    -- aula wymaga akceptacji i rezerwacji z dobowym wyprzedzeniem
    ('c0000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000001', 'Aula A-244',
     'Duża aula wykładowa z nagłośnieniem', 'Budynek A, piętro 2',
     '{"seats": 120, "projector": true, "board": "CHALK"}', TRUE, 480, 1440, TRUE),
    -- laboratorium tylko dla grupy /pracownicy
    ('c0000000-0000-4000-8000-000000000003', 'b0000000-0000-4000-8000-000000000001', 'Laboratorium B-12',
     'Laboratorium komputerowe, 24 stanowiska', 'Budynek B, parter',
     '{"seats": 24, "projector": true, "board": "WHITE"}', FALSE, 180, NULL, TRUE),
    -- salka bez okien dostępności (całą dobę)
    ('c0000000-0000-4000-8000-000000000004', 'b0000000-0000-4000-8000-000000000001', 'Salka konferencyjna C-1',
     'Mała salka na spotkania i rozmowy', 'Budynek C, piętro 1',
     '{"seats": 8, "projector": false, "board": "NONE"}', FALSE, 120, NULL, TRUE),
    ('c0000000-0000-4000-8000-000000000005', 'b0000000-0000-4000-8000-000000000002', 'Toyota Corolla WX 12345',
     'Samochód na wyjazdy służbowe — kluczyki w portierni', 'Parking P1',
     '{"seats": 5, "fuel": "HYBRID", "plate": "WX 12345"}', TRUE, 600, 120, TRUE),
    ('c0000000-0000-4000-8000-000000000006', 'b0000000-0000-4000-8000-000000000003', 'Laptop Dell Latitude #1',
     'Do odbioru w dziale IT', 'Budynek A, pokój 012',
     '{"ram_gb": 16, "os": "WINDOWS", "gpu": false}', FALSE, 480, NULL, TRUE),
    ('c0000000-0000-4000-8000-000000000007', 'b0000000-0000-4000-8000-000000000003', 'MacBook Pro #2',
     'Do odbioru w dziale IT', 'Budynek A, pokój 012',
     '{"ram_gb": 32, "os": "MACOS", "gpu": true}', FALSE, 480, NULL, TRUE),
    -- wycofana z rezerwacji (widoczna tylko w panelu administratora)
    ('c0000000-0000-4000-8000-000000000008', 'b0000000-0000-4000-8000-000000000001', 'Sala D-05',
     'Remont do końca semestru', 'Budynek D, parter',
     '{"seats": 20, "projector": false}', FALSE, NULL, NULL, FALSE)
ON CONFLICT DO NOTHING;

INSERT INTO availability_window (resource_id, day_of_week, start_time, end_time)
SELECT 'c0000000-0000-4000-8000-000000000001'::uuid, d, TIME '07:00', TIME '21:00' FROM generate_series(1, 5) d
UNION ALL
SELECT 'c0000000-0000-4000-8000-000000000002'::uuid, d, TIME '07:00', TIME '21:00' FROM generate_series(1, 6) d
UNION ALL
SELECT 'c0000000-0000-4000-8000-000000000003'::uuid, d, TIME '08:00', TIME '20:00' FROM generate_series(1, 5) d
ON CONFLICT DO NOTHING;

INSERT INTO resource_allowed_group (resource_id, group_path)
VALUES ('c0000000-0000-4000-8000-000000000003', '/pracownicy')
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------- seria (wtorki, 4 tygodnie) ----
INSERT INTO reservation_series (id, user_id, resource_id, rrule, first_start_at, duration_min, time_zone, title)
VALUES ('e0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000003',
        'c0000000-0000-4000-8000-000000000003', 'FREQ=WEEKLY;BYDAY=TU;COUNT=4',
        pg_temp.demo_at(1, 2, TIME '10:00'), 90, 'Europe/Warsaw', 'Laboratorium — grupa 1')
ON CONFLICT DO NOTHING;

INSERT INTO reservation (id, resource_id, user_id, series_id, start_at, end_at, title, status)
SELECT format('d0000000-0000-4000-8000-%s', lpad(w::text, 12, '0'))::uuid,
       'c0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000003',
       'e0000000-0000-4000-8000-000000000001',
       pg_temp.demo_at(w, 2, TIME '10:00'), pg_temp.demo_at(w, 2, TIME '11:30'),
       'Laboratorium — grupa 1', 'APPROVED'
FROM generate_series(1, 4) w
ON CONFLICT DO NOTHING;

-- ----------------------------------------------------------------- rezerwacje ----------
-- kolumny: id, zasób, użytkownik, początek, koniec, tytuł, status, utworzono,
--          decyzja (kiedy, kto, powód), anulowanie (kiedy, kto)
INSERT INTO reservation (id, resource_id, user_id, start_at, end_at, title, status, created_at,
                         decided_at, decided_by, reject_reason, cancelled_at, cancelled_by)
VALUES
    -- następny tydzień
    ('f0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000002',
     pg_temp.demo_at(1, 1, TIME '10:00'), pg_temp.demo_at(1, 1, TIME '11:30'), 'Konsultacje projektowe',
     'APPROVED', now() - INTERVAL '2 days', NULL, NULL, NULL, NULL, NULL),
    ('f0000000-0000-4000-8000-000000000002', 'c0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001',
     pg_temp.demo_at(1, 1, TIME '12:00'), pg_temp.demo_at(1, 1, TIME '14:00'), 'Spotkanie zespołu',
     'APPROVED', now() - INTERVAL '3 days', NULL, NULL, NULL, NULL, NULL),
    -- wniosek czekający na decyzję administratora
    ('f0000000-0000-4000-8000-000000000003', 'c0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000002',
     pg_temp.demo_at(1, 2, TIME '09:00'), pg_temp.demo_at(1, 2, TIME '12:00'), 'Seminarium dyplomowe',
     'PENDING', now() - INTERVAL '1 day', NULL, NULL, NULL, NULL, NULL),
    -- termin zajęty — na niego czeka Jan z listy oczekujących
    ('f0000000-0000-4000-8000-000000000004', 'c0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000001',
     pg_temp.demo_at(1, 3, TIME '10:00'), pg_temp.demo_at(1, 3, TIME '12:00'), 'Wykład gościnny',
     'APPROVED', now() - INTERVAL '4 days', NULL, NULL, NULL, NULL, NULL),
    ('f0000000-0000-4000-8000-000000000005', 'c0000000-0000-4000-8000-000000000005', 'a0000000-0000-4000-8000-000000000003',
     pg_temp.demo_at(1, 4, TIME '08:00'), pg_temp.demo_at(1, 4, TIME '16:00'), 'Wyjazd służbowy — Wrocław',
     'PENDING', now() - INTERVAL '5 hours', NULL, NULL, NULL, NULL, NULL),
    ('f0000000-0000-4000-8000-000000000006', 'c0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000002',
     pg_temp.demo_at(1, 4, TIME '10:00'), pg_temp.demo_at(1, 4, TIME '12:00'), 'Warsztaty koła naukowego',
     'REJECTED', now() - INTERVAL '3 days', now() - INTERVAL '2 days', 'a0000000-0000-4000-8000-000000000001',
     'Aula zarezerwowana na egzamin poprawkowy.', NULL, NULL),
    ('f0000000-0000-4000-8000-000000000007', 'c0000000-0000-4000-8000-000000000004', 'a0000000-0000-4000-8000-000000000002',
     pg_temp.demo_at(1, 5, TIME '13:00'), pg_temp.demo_at(1, 5, TIME '14:00'), 'Rozmowa z promotorem',
     'CANCELLED', now() - INTERVAL '6 days', NULL, NULL, NULL, now() - INTERVAL '1 day',
     'a0000000-0000-4000-8000-000000000002'),
    ('f0000000-0000-4000-8000-000000000008', 'c0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000002',
     pg_temp.demo_at(1, 3, TIME '08:00'), pg_temp.demo_at(1, 3, TIME '16:00'), 'Prezentacja na konferencji',
     'APPROVED', now() - INTERVAL '1 day', NULL, NULL, NULL, NULL, NULL),
    -- poprzedni tydzień (historia do statystyk i heatmapy)
    ('f0000000-0000-4000-8000-000000000011', 'c0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000002',
     pg_temp.demo_at(-1, 1, TIME '10:00'), pg_temp.demo_at(-1, 1, TIME '12:00'), 'Projekt zespołowy',
     'APPROVED', now() - INTERVAL '14 days', NULL, NULL, NULL, NULL, NULL),
    ('f0000000-0000-4000-8000-000000000012', 'c0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000003',
     pg_temp.demo_at(-1, 2, TIME '14:00'), pg_temp.demo_at(-1, 2, TIME '16:00'), 'Zebranie katedry',
     'APPROVED', now() - INTERVAL '12 days', NULL, NULL, NULL, NULL, NULL),
    ('f0000000-0000-4000-8000-000000000013', 'c0000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000003',
     pg_temp.demo_at(-1, 4, TIME '10:00'), pg_temp.demo_at(-1, 4, TIME '13:00'), 'Zajęcia laboratoryjne',
     'APPROVED', now() - INTERVAL '12 days', NULL, NULL, NULL, NULL, NULL),
    ('f0000000-0000-4000-8000-000000000014', 'c0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000003',
     pg_temp.demo_at(-1, 5, TIME '10:00'), pg_temp.demo_at(-1, 5, TIME '12:00'), 'Obrona prac inżynierskich',
     'APPROVED', now() - INTERVAL '13 days', now() - INTERVAL '13 days' + INTERVAL '3 hours',
     'a0000000-0000-4000-8000-000000000001', NULL, NULL, NULL),
    ('f0000000-0000-4000-8000-000000000015', 'c0000000-0000-4000-8000-000000000006', 'a0000000-0000-4000-8000-000000000002',
     pg_temp.demo_at(-1, 3, TIME '09:00'), pg_temp.demo_at(-1, 3, TIME '17:00'), 'Praca w terenie',
     'APPROVED', now() - INTERVAL '10 days', NULL, NULL, NULL, NULL, NULL)
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------ check-in / no-show (V7) --------
-- Sala A-101 wymaga potwierdzenia obecności. W zeszłym tygodniu Jan potwierdził obecność,
-- a Piotr nie przyszedł (NO_SHOW). Rezerwacje na przyszły tydzień czekają na check-in.
UPDATE resource SET check_in_required = TRUE
WHERE id = 'c0000000-0000-4000-8000-000000000001' AND NOT check_in_required;

UPDATE reservation SET check_in_required = TRUE, checked_in_at = start_at + INTERVAL '4 minutes'
WHERE id = 'f0000000-0000-4000-8000-000000000011' AND checked_in_at IS NULL;

UPDATE reservation SET check_in_required = TRUE, status = 'NO_SHOW'
WHERE id = 'f0000000-0000-4000-8000-000000000012' AND status = 'APPROVED';

UPDATE reservation SET check_in_required = TRUE
WHERE id IN ('f0000000-0000-4000-8000-000000000001', 'f0000000-0000-4000-8000-000000000002')
  AND NOT check_in_required;

-- ---------------------------------------------------------- lista oczekujących ---------
INSERT INTO waitlist_entry (id, resource_id, user_id, start_at, end_at, status, created_at)
VALUES ('f1000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000002',
        'a0000000-0000-4000-8000-000000000002',
        pg_temp.demo_at(1, 3, TIME '10:00'), pg_temp.demo_at(1, 3, TIME '12:00'), 'WAITING', now() - INTERVAL '2 days')
ON CONFLICT DO NOTHING;

-- ----------------------------------------------------------------- powiadomienia -------
INSERT INTO notification (id, user_id, category, title, body, link, read_at, created_at)
VALUES ('f2000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000002', 'RESERVATION_PENDING',
        'Wniosek oczekuje na akceptację',
        'Rezerwacja „Seminarium dyplomowe” (Aula A-244) czeka na decyzję administratora.',
        '/reservations/f0000000-0000-4000-8000-000000000003', NULL, now() - INTERVAL '1 day'),
       ('f2000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000002', 'RESERVATION_REJECTED',
        'Wniosek odrzucony',
        'Rezerwacja „Warsztaty koła naukowego” (Aula A-244) została odrzucona przez administratora.'
            || E'\nUzasadnienie: Aula zarezerwowana na egzamin poprawkowy.',
        '/reservations/f0000000-0000-4000-8000-000000000006', now() - INTERVAL '1 day', now() - INTERVAL '2 days'),
       ('f2000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000001', 'APPROVAL_REQUESTED',
        'Nowy wniosek do akceptacji',
        'Jan Testowy (user@test.local) — Rezerwacja „Seminarium dyplomowe” (Aula A-244) czeka na Twoją decyzję.',
        '/admin/reservations?status=PENDING', NULL, now() - INTERVAL '1 day'),
       ('f2000000-0000-4000-8000-000000000004', 'a0000000-0000-4000-8000-000000000001', 'APPROVAL_REQUESTED',
        'Nowy wniosek do akceptacji',
        'Piotr Pracownik (pracownik@test.local) — Rezerwacja „Wyjazd służbowy — Wrocław” (Toyota Corolla WX 12345) czeka na Twoją decyzję.',
        '/admin/reservations?status=PENDING', NULL, now() - INTERVAL '5 hours')
ON CONFLICT DO NOTHING;
