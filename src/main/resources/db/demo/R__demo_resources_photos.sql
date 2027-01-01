-- Tylko profil demo. Uruchamiane po R__demo_resources_more.sql.
-- Zachowaj istniejące galerie, także zdjęcia dodane ręcznie.
WITH pics(id, resource_id, filename, mime, original_name, bytes) AS (
  VALUES
    ('b7ba485e-9957-5203-a9e8-4f75e84f5b12'::uuid, 'c1000000-0000-4000-8000-000000000001'::uuid,
     '951d71ed-af04-528b-be78-1beb2cba7150.webp', 'image/webp', 'sala-konferencyjna-b204.webp', 46276),
    ('38767ec3-addc-5ea5-99af-486d9cef6d50'::uuid, 'c1000000-0000-4000-8000-000000000002'::uuid,
     'e3e7c95b-8a11-5019-9843-96aa570013de.webp', 'image/webp', 'sala-seminaryjna-c112.webp', 32634),
    ('e0406c7a-d092-50e3-bf7f-ff2ba62464ba'::uuid, 'c1000000-0000-4000-8000-000000000003'::uuid,
     '529dd591-cda4-5131-afbe-d8c1b9a3accb.webp', 'image/webp', 'sala-konferencyjna-d301.webp', 44808),
    ('49c33cae-c909-52fe-8c55-fb0f58baf8ac'::uuid, 'c1000000-0000-4000-8000-000000000004'::uuid,
     '22f734aa-e6eb-5a6c-906d-cce6f5b4886e.webp', 'image/webp', 'lenovo-thinkpad-t14-3.webp', 25810),
    ('7407f97f-5b02-5989-8f98-f375231f1aaf'::uuid, 'c1000000-0000-4000-8000-000000000005'::uuid,
     '51e1c407-220b-5c67-bc0e-6343cda38062.webp', 'image/webp', 'dell-precision-4.webp', 26112),
    ('86ce75aa-0cf5-52b0-9995-d0100d6478ba'::uuid, 'c1000000-0000-4000-8000-000000000006'::uuid,
     '80a4bbe3-e128-587b-8e68-286b35c7d730.webp', 'image/webp', 'hp-elitebook-5.webp', 28700),
    ('e3ef12aa-fd3c-53f0-959b-e92b1218f637'::uuid, 'c1000000-0000-4000-8000-000000000007'::uuid,
     'b7cd33ef-bace-5c1b-994b-e2a2e7df42a4.webp', 'image/webp', 'skoda-octavia-wx-20001.webp', 68576),
    ('d059d674-7751-5cbc-be62-948c33438e68'::uuid, 'c1000000-0000-4000-8000-000000000008'::uuid,
     'bf77498e-0c9d-56a6-a117-a5f85b46c91e.webp', 'image/webp', 'renault-trafic-wx-20002.webp', 58136),
    ('e7f3f246-fe9a-5547-a3b8-0fa0202c1360'::uuid, 'c1000000-0000-4000-8000-000000000009'::uuid,
     'e118eae2-97a4-544c-8618-c968222bb7ce.webp', 'image/webp', 'nissan-leaf-wx-20003.webp', 74292),
    ('74d66e27-fa3e-5909-af9f-616a3866880c'::uuid, 'c1000000-0000-4000-8000-000000000010'::uuid,
     'b47a58c1-fc42-5a5b-b5a8-6e9a7ed3e2ee.webp', 'image/webp', 'projektor-mobilny-av01.webp', 20932),
    ('e115ea86-89a0-523a-955c-05a2beb40e79'::uuid, 'c1000000-0000-4000-8000-000000000011'::uuid,
     '8b0520ec-9198-50ea-9c4e-80a35aae7ac5.webp', 'image/webp', 'projektor-laserowy-av02.webp', 23666),
    ('64363cb0-b069-5e4f-852a-622fa4eff367'::uuid, 'c1000000-0000-4000-8000-000000000012'::uuid,
     'a32c7377-d989-58c0-8375-06d11c0424b1.webp', 'image/webp', 'kamera-av03.webp', 28608),
    ('46a9e3a3-2793-5001-a93f-ffb4cd80d7ba'::uuid, 'c1000000-0000-4000-8000-000000000013'::uuid,
     'c991dbd1-aa6d-52f0-989c-62c1a8cb7d21.webp', 'image/webp', 'zestaw-audio-av04.webp', 42028),
    ('391d0544-2e67-53d0-9ffa-a846d2d88395'::uuid, 'c1000000-0000-4000-8000-000000000014'::uuid,
     'd5285dda-c2cc-5510-bf4d-d4b208928246.webp', 'image/webp', 'apple-ipad-air-1.webp', 26150),
    ('566ac554-b221-5c00-8709-f2032dcbf73e'::uuid, 'c1000000-0000-4000-8000-000000000015'::uuid,
     '82407b33-acc8-55cf-baf3-041cec3ec35c.webp', 'image/webp', 'samsung-galaxy-tab-s9-2.webp', 26312),
    ('ac4bfa03-a364-54dc-b2d6-69a0300833ea'::uuid, 'c1000000-0000-4000-8000-000000000016'::uuid,
     '31e3faa4-ed12-5f1a-9b92-f7bd26399e05.webp', 'image/webp', 'meta-quest-3-1.webp', 31548),
    ('b3cdbaa5-f15a-50e2-8b62-6137d701a940'::uuid, 'c1000000-0000-4000-8000-000000000017'::uuid,
     '0a0c134d-a5d1-5f0e-bb95-9c0f26c63fef.webp', 'image/webp', 'meta-quest-3-2.webp', 55560),
    ('d11cdfaa-9de8-50b9-8ce3-528042027f8f'::uuid, 'c1000000-0000-4000-8000-000000000018'::uuid,
     '5b98bf3c-2ee5-57b9-a74d-daac55582e1d.webp', 'image/webp', 'tp-link-m7350-1.webp', 30230)
)
INSERT INTO resource_photo (id, resource_id, storage_path, content_type, original_filename, size_bytes, sort_order)
SELECT p.id, r.id, r.id::text || '/' || p.filename, p.mime, p.original_name, p.bytes, 0
FROM pics p JOIN resource r ON r.id = p.resource_id
WHERE NOT EXISTS (SELECT 1 FROM resource_photo old WHERE old.resource_id = r.id)
ON CONFLICT (id) DO NOTHING;
