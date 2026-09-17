-- 운영 데모용 가상 웰니스 샵 확장.
-- demo-seed로 만든 데이터만 대상으로 하며, 실제 운영 샵은 변경하지 않는다.
DO $$
DECLARE
  demo_admin bigint;
  dong record;
  published_count integer;
  shop_no integer;
  new_shop bigint;
  seed_lat double precision;
  seed_lng double precision;
BEGIN
  SELECT id INTO demo_admin FROM admin_users WHERE username = 'demo-seed';
  IF demo_admin IS NULL THEN
    RETURN;
  END IF;

  -- 기존 데모 행도 웰니스 톤의 중립적인 상호로 정리한다.
  UPDATE shops
  SET name = CASE phone
    WHEN '0507-0000-0001' THEN '마음정원 웰니스'
    WHEN '0507-0000-0002' THEN '온결 휴식공간'
    WHEN '0507-0000-0003' THEN '숨결 아로마룸'
    WHEN '0507-0000-0004' THEN '라온 휴식라운지'
    WHEN '0507-0000-0005' THEN '초록빛 웰니스'
  END
  WHERE phone IN ('0507-0000-0001', '0507-0000-0002', '0507-0000-0003', '0507-0000-0004', '0507-0000-0005')
    AND (created_by = demo_admin OR phone LIKE '0507-0000-%');

  FOR dong IN
    SELECT id, code, name,
           CASE code
             WHEN '41281110' THEN 37.6520
             WHEN '41281120' THEN 37.6430
             WHEN '41281130' THEN 37.6710
             WHEN '41461530' THEN 37.7600
             WHEN '41461700' THEN 37.7240
           END AS lat,
           CASE code
             WHEN '41281110' THEN 126.7770
             WHEN '41281120' THEN 126.7890
             WHEN '41281130' THEN 126.7920
             WHEN '41461530' THEN 126.7750
             WHEN '41461700' THEN 126.7690
           END AS lng
    FROM regions
    WHERE level = 'dong' AND is_visible
      AND code IN ('41281110', '41281120', '41281130', '41461530', '41461700')
  LOOP
    SELECT COUNT(*) INTO published_count
    FROM shops
    WHERE region_id = dong.id AND status = 'PUBLISHED'
      AND (created_by = demo_admin OR phone LIKE '0507-0000-%');

    FOR shop_no IN (published_count + 1)..6 LOOP
      seed_lat := dong.lat + ((shop_no % 3) - 1) * 0.0012;
      seed_lng := dong.lng + ((shop_no % 4) - 2) * 0.0010;
      INSERT INTO shops (
        region_id, name, intro, address, road_address, lat, lng, phone,
        status, approved_by, approved_at, created_by, updated_by
      ) VALUES (
        dong.id,
        format('%s 웰니스 %s', dong.name, to_char(shop_no, 'FM00')),
        '몸과 마음의 휴식을 위한 가상 웰니스 공간입니다. 검수용 데모 데이터입니다.',
        format('경기도 %s 휴식로 %s', dong.name, 100 + shop_no),
        format('경기도 %s 휴식로 %s', dong.name, 100 + shop_no),
        seed_lat, seed_lng, format('0507-0000-%s', lpad((100 + shop_no)::text, 4, '0')),
        'PUBLISHED', demo_admin, now(), demo_admin, demo_admin
      ) RETURNING id INTO new_shop;

      INSERT INTO business_hours (shop_id, day_of_week, open_time, close_time, is_closed)
      SELECT new_shop, d,
             CASE WHEN d IN (0, 6) THEN '10:00'::time ELSE '09:30'::time END,
             CASE WHEN d IN (0, 6) THEN '20:00'::time ELSE '21:00'::time END,
             false
      FROM generate_series(0, 6) AS days(d);
    END LOOP;
  END LOOP;

  INSERT INTO shop_photos (shop_id, storage_key, alt_text, mime_type, size_bytes, is_primary, sort_order)
  SELECT s.id,
         'seed/wellness-' || s.id || '-' || g.n || '.jpg',
         '가상 웰니스 공간 이미지 ' || g.n,
         'image/jpeg', 102400,
         g.n = 1 AND NOT EXISTS (
           SELECT 1 FROM shop_photos p2 WHERE p2.shop_id = s.id AND p2.is_primary
         ),
         g.n
  FROM shops s
  CROSS JOIN generate_series(1, 2) g(n)
  WHERE (s.created_by = demo_admin OR s.phone LIKE '0507-0000-%')
    AND s.status = 'PUBLISHED'
    AND NOT EXISTS (
      SELECT 1 FROM shop_photos p
      WHERE p.shop_id = s.id AND p.storage_key LIKE 'seed/wellness-' || s.id || '-%'
    );
END $$;
