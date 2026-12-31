-- Wyłącznie profil demo. Uruchamiane po R__demo_data oraz R__demo_resources_extra.
-- Stałe identyfikatory, bez aktualizacji istniejących rekordów.
INSERT INTO resource_type (id, code, name, description, attribute_schema)
VALUES
    ('b1000000-0000-4000-8000-000000000001', 'AV', 'Sprzęt AV', 'Sprzęt do prezentacji, nagrań i spotkań',
     '[{"key": "kind", "label": "Rodzaj sprzętu", "type": "ENUM", "required": true, "allowedValues": ["PROJECTOR", "CAMERA", "AUDIO"], "min": null, "max": null},
       {"key": "portable", "label": "Przenośny", "type": "BOOLEAN", "required": true, "allowedValues": [], "min": null, "max": null}]'::jsonb),
    ('b1000000-0000-4000-8000-000000000002', 'ELECTRONICS', 'Sprzęt elektroniczny', 'Tablety, gogle VR i przenośny sprzęt elektroniczny',
     '[{"key": "kind", "label": "Rodzaj sprzętu", "type": "ENUM", "required": true, "allowedValues": ["TABLET", "VR", "ROUTER"], "min": null, "max": null},
       {"key": "manufacturer", "label": "Producent", "type": "ENUM", "required": true, "allowedValues": ["Apple", "Samsung", "Meta", "TP-Link"], "min": null, "max": null},
       {"key": "portable", "label": "Przenośny", "type": "BOOLEAN", "required": true, "allowedValues": [], "min": null, "max": null}]'::jsonb)
ON CONFLICT DO NOTHING;

-- Okna dostępności tworzymy tylko dla nowo dodanych zasobów.
-- Ostatnie trzy pola oznaczają ostatni dzień ISO, godzinę otwarcia i zamknięcia.
WITH catalog (id, type_code, name, description, location, attributes,
              approval, check_in, duration_min, advance_min, last_day, opens, closes) AS (
  VALUES
    ('c1000000-0000-4000-8000-000000000001'::uuid, 'ROOM', 'Sala konferencyjna B-204',
     'Stół konferencyjny, projektor i tablica suchościeralna.', 'Budynek B, piętro 2',
     '{"seats": 16, "projector": true, "board": "WHITE"}'::jsonb, FALSE, TRUE, 180, 30, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000002'::uuid, 'ROOM', 'Sala seminaryjna C-112',
     'Sala do pracy w małych grupach z tablicą kredową.', 'Budynek C, piętro 1',
     '{"seats": 12, "projector": false, "board": "CHALK"}'::jsonb, FALSE, FALSE, 120, 0, 6, TIME '8:00', TIME '20:00'),
    ('c1000000-0000-4000-8000-000000000003'::uuid, 'ROOM', 'Sala konferencyjna D-301',
     'Sala na warsztaty i prezentacje dla 48 osób.', 'Budynek D, piętro 3',
     '{"seats": 48, "projector": true, "board": "WHITE"}'::jsonb, TRUE, TRUE, 360, 1440, 5, TIME '9:00', TIME '19:00'),
    ('c1000000-0000-4000-8000-000000000004'::uuid, 'LAPTOP', 'Lenovo ThinkPad T14 #3',
     'Laptop do pracy biurowej z zasilaczem USB-C.', 'Budynek A, pokój 012',
     '{"ram_gb": 16, "os": "WINDOWS", "gpu": false}'::jsonb, FALSE, FALSE, 480, 30, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000005'::uuid, 'LAPTOP', 'Dell Precision #4',
     'Mobilna stacja robocza do modelowania 3D.', 'Budynek A, pokój 012',
     '{"ram_gb": 32, "os": "WINDOWS", "gpu": true}'::jsonb, TRUE, FALSE, 480, 30, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000006'::uuid, 'LAPTOP', 'HP EliteBook #5',
     'Laptop z systemem Linux do zajęć z programowania.', 'Budynek A, pokój 012',
     '{"ram_gb": 16, "os": "LINUX", "gpu": false}'::jsonb, FALSE, FALSE, 240, 30, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000007'::uuid, 'CAR', 'Škoda Octavia WX 20001',
     'Kombi do wyjazdów służbowych. Kluczyki w portierni.', 'Parking P1',
     '{"seats": 5, "fuel": "PB95", "plate": "WX 20001"}'::jsonb, TRUE, FALSE, 600, 120, 6, TIME '7:00', TIME '21:00'),
    ('c1000000-0000-4000-8000-000000000008'::uuid, 'CAR', 'Renault Trafic WX 20002',
     'Bus do przewozu zespołów projektowych. Kluczyki w portierni.', 'Parking P2',
     '{"seats": 9, "fuel": "ON", "plate": "WX 20002"}'::jsonb, TRUE, FALSE, 600, 120, 6, TIME '7:00', TIME '21:00'),
    ('c1000000-0000-4000-8000-000000000009'::uuid, 'CAR', 'Nissan Leaf WX 20003',
     'Samochód elektryczny do przejazdów miejskich. Kluczyki w portierni.', 'Parking P2',
     '{"seats": 5, "fuel": "EV", "plate": "WX 20003"}'::jsonb, TRUE, FALSE, 600, 120, 6, TIME '7:00', TIME '21:00'),
    ('c1000000-0000-4000-8000-000000000010'::uuid, 'AV', 'Projektor mobilny AV-01',
     'Projektor Full HD z przewodem HDMI.', 'Budynek B, pokój 014',
     '{"kind": "PROJECTOR", "portable": true}'::jsonb, FALSE, FALSE, 360, 60, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000011'::uuid, 'AV', 'Projektor laserowy AV-02',
     'Zestaw do projekcji w dużych salach.', 'Budynek B, pokój 014',
     '{"kind": "PROJECTOR", "portable": true}'::jsonb, TRUE, FALSE, 360, 60, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000012'::uuid, 'AV', 'Kamera AV-03',
     'Kamera ze statywem do nagrywania wykładów.', 'Budynek B, pokój 014',
     '{"kind": "CAMERA", "portable": true}'::jsonb, TRUE, FALSE, 360, 60, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000013'::uuid, 'AV', 'Zestaw audio AV-04',
     'Głośnik i dwa mikrofony bezprzewodowe.', 'Budynek B, pokój 014',
     '{"kind": "AUDIO", "portable": true}'::jsonb, FALSE, FALSE, 360, 60, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000014'::uuid, 'ELECTRONICS', 'Apple iPad Air #1',
     'Tablet z etui i ładowarką USB-C.', 'Budynek A, pokój 012',
     '{"kind": "TABLET", "manufacturer": "Apple", "portable": true}'::jsonb, FALSE, FALSE, 480, 30, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000015'::uuid, 'ELECTRONICS', 'Samsung Galaxy Tab S9 #2',
     'Tablet z rysikiem S Pen i ładowarką.', 'Budynek A, pokój 012',
     '{"kind": "TABLET", "manufacturer": "Samsung", "portable": true}'::jsonb, FALSE, FALSE, 480, 30, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000016'::uuid, 'ELECTRONICS', 'Meta Quest 3 #1',
     'Gogle VR z kontrolerami i ładowarką.', 'Budynek A, pokój 012',
     '{"kind": "VR", "manufacturer": "Meta", "portable": true}'::jsonb, TRUE, TRUE, 240, 60, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000017'::uuid, 'ELECTRONICS', 'Meta Quest 3 #2',
     'Drugi zestaw gogli VR z kontrolerami i ładowarką.', 'Budynek A, pokój 012',
     '{"kind": "VR", "manufacturer": "Meta", "portable": true}'::jsonb, TRUE, TRUE, 240, 60, 5, TIME '8:00', TIME '18:00'),
    ('c1000000-0000-4000-8000-000000000018'::uuid, 'ELECTRONICS', 'TP-Link M7350 #1',
     'Mobilny router LTE z przewodem USB.', 'Budynek A, pokój 012',
     '{"kind": "ROUTER", "manufacturer": "TP-Link", "portable": true}'::jsonb, FALSE, FALSE, 600, 30, 5, TIME '8:00', TIME '18:00')
), added AS (
  INSERT INTO resource (id, type_id, name, description, location, attributes,
                        requires_approval, check_in_required, max_duration_min, min_advance_min, is_active)
  SELECT c.id, t.id, c.name, c.description, c.location, c.attributes,
         c.approval, c.check_in, c.duration_min, c.advance_min, TRUE
    FROM catalog c JOIN resource_type t ON t.code = c.type_code
   WHERE NOT EXISTS (SELECT 1 FROM resource r WHERE r.name = c.name AND r.location = c.location)
  ON CONFLICT (id) DO NOTHING
  RETURNING id
)
INSERT INTO availability_window (resource_id, day_of_week, start_time, end_time)
SELECT a.id, days.n, c.opens, c.closes
  FROM added a JOIN catalog c ON c.id = a.id
 CROSS JOIN LATERAL generate_series(1, c.last_day) AS days(n)
ON CONFLICT DO NOTHING;
