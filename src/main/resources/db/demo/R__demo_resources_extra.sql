-- Tylko profil demo. Po R__demo_data.sql. Zachowujemy lokalne zmiany.
INSERT INTO resource (id, type_id, name, description, location, attributes,
                      requires_approval, check_in_required, max_duration_min, min_advance_min, is_active)
SELECT 'f4410fa1-eaf7-44bf-8728-2564775c6a5a'::uuid, 'b0000000-0000-4000-8000-000000000001'::uuid,
       'Sala konferencyjna A-205',
       'Nowoczesna sala konferencyjna wyposażona w projektor i tablicę suchościeralną.',
       'Budynek A, piętro 2', '{"seats":22,"projector":true,"board":"WHITE"}'::jsonb,
       TRUE, FALSE, 240, 60, TRUE
WHERE NOT EXISTS (SELECT 1 FROM resource WHERE name = 'Sala konferencyjna A-205'
                  AND location = 'Budynek A, piętro 2')
ON CONFLICT (id) DO NOTHING;

-- Zachowaj istniejące galerie. Nazwa pliku na dysku jest niezależna od ID zdjęcia.
WITH pics(id, resource_id, filename, mime, original_name, bytes) AS (
  VALUES
    ('c150bd87-d100-4522-a3ca-be4a179cc902'::uuid, 'c0000000-0000-4000-8000-000000000001'::uuid,
     '70f001fd-43d4-4c6f-89e5-fd34b4c342b0.webp', 'image/webp', 'sala-a101.webp', 123058),
    ('79e91c16-77b0-4fce-bfed-8a3268c6678d'::uuid, 'c0000000-0000-4000-8000-000000000002'::uuid,
     '30c95250-5024-401a-9610-90256f24c850.png', 'image/png', 'aula-a244.png', 2572296),
    ('2b4dc20d-c3d8-4be7-9cf6-90844745e78a'::uuid, 'c0000000-0000-4000-8000-000000000003'::uuid,
     '317c5639-df75-474c-abd2-5630f24d6af5.webp', 'image/webp', 'laboratorium-b12.webp', 190370),
    ('aee4558d-f675-4e9e-b2e8-8a62306c2ae0'::uuid, 'c0000000-0000-4000-8000-000000000004'::uuid,
     'f05e7d2a-368d-4514-8715-0325d5fab3af.webp', 'image/webp', 'salka-konferencyjna-c1.webp', 168986),
    ('335a97ca-2751-4350-b6c4-f6116e53e1fb'::uuid, 'c0000000-0000-4000-8000-000000000005'::uuid,
     '36a3f4cf-d7a6-415e-b9df-3df581f7eba0.webp', 'image/webp', 'toyota-corolla-wx-12345.webp', 204574),
    ('82c4b352-465c-4f7f-9a8e-1e202c39991b'::uuid, 'c0000000-0000-4000-8000-000000000006'::uuid,
     '8b757605-1845-432a-b101-44dde8b936e8.webp', 'image/webp', 'dell-latitude-1.webp', 105704),
    ('f146c206-227d-4bc9-9ee1-d6a3ff4cb636'::uuid, 'c0000000-0000-4000-8000-000000000007'::uuid,
     '0659b84a-1767-4cf1-bf86-4548f916c776.webp', 'image/webp', 'macbook-pro-2.webp', 59074),
    ('84173b0f-51c6-4839-9139-1aadb626f64d'::uuid, 'c0000000-0000-4000-8000-000000000008'::uuid,
     '2f0ace31-7b69-44a2-8ddb-d8fc5a9f9c5e.webp', 'image/webp', 'sala-d05.webp', 123630),
    ('caaf0fef-072b-4347-9912-0bf787246e50'::uuid, 'f4410fa1-eaf7-44bf-8728-2564775c6a5a'::uuid,
     '59f88d46-5012-4329-bc37-aad305b8510c.png', 'image/png', 'sala A-205.png', 2348406)
)
INSERT INTO resource_photo (id, resource_id, storage_path, content_type, original_filename, size_bytes, sort_order)
SELECT p.id, r.id, r.id::text || '/' || p.filename, p.mime, p.original_name, p.bytes, 0
FROM pics p JOIN resource r ON r.id = p.resource_id
WHERE NOT EXISTS (SELECT 1 FROM resource_photo old WHERE old.resource_id = r.id)
ON CONFLICT (id) DO NOTHING;
