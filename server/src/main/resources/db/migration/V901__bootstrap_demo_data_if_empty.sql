-- 공개 데모 배포용 bootstrap. 빈 DB에서만 가상 데이터로 첫 화면을 검증 가능하게 만든다.
-- 실제 업소·실전화번호는 넣지 않으며, 이미 데이터가 있는 운영 DB는 절대 변경하지 않는다.
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM shops) THEN
    RETURN;
  END IF;

  INSERT INTO regions (code, name, level, parent_id, sort_order) VALUES
    ('41280', '고양시', 'si', NULL, 1),
    ('41460', '파주시', 'si', NULL, 2);
  INSERT INTO regions (code, name, level, parent_id, sort_order) VALUES
    ('41281', '일산동구', 'gu', (SELECT id FROM regions WHERE code='41280'), 1),
    ('41285', '덕양구', 'gu', (SELECT id FROM regions WHERE code='41280'), 2),
    ('41461', '파주읍·금촌', 'gu', (SELECT id FROM regions WHERE code='41460'), 1);
  INSERT INTO regions (code, name, level, parent_id, dong_type, is_visible, sort_order) VALUES
    ('41281110', '마두동', 'dong', (SELECT id FROM regions WHERE code='41281'), 'ADMIN', true, 1),
    ('41281120', '백석동', 'dong', (SELECT id FROM regions WHERE code='41281'), 'ADMIN', true, 2),
    ('41281130', '식사동', 'dong', (SELECT id FROM regions WHERE code='41281'), 'ADMIN', true, 3),
    ('41461530', '금촌동', 'dong', (SELECT id FROM regions WHERE code='41461'), 'ADMIN', true, 1),
    ('41461700', '운정동', 'dong', (SELECT id FROM regions WHERE code='41461'), 'ADMIN', true, 2);

  -- 실제 로그인이 불가능한 승인자. PUBLISHED의 승인 메타데이터 무결성만 제공한다.
  INSERT INTO admin_users (username, password_hash, display_name, role, is_active)
  VALUES ('demo-seed', '!', '가상 데모 시드', 'ADMIN', false);

  INSERT INTO shops (region_id, name, intro, address, road_address, lat, lng, phone, status, approved_by, approved_at) VALUES
    ((SELECT id FROM regions WHERE code='41281110'), '가상테라피A', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 고양시 일산동구 가상로 100, 2층', '경기도 고양시 일산동구 가상로 100', 37.6520, 126.7770, '0507-0000-0001', 'PUBLISHED', (SELECT id FROM admin_users WHERE username='demo-seed'), now()),
    ((SELECT id FROM regions WHERE code='41461530'), '가상스웨디시B', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 파주시 가상길 20, 3층', '경기도 파주시 가상길 20', 37.7600, 126.7750, '0507-0000-0002', 'PUBLISHED', (SELECT id FROM admin_users WHERE username='demo-seed'), now()),
    ((SELECT id FROM regions WHERE code='41281120'), '가상아로마C', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 고양시 일산동구 백석동 가상로 5', '경기도 고양시 일산동구 가상로 5', 37.6430, 126.7890, '0507-0000-0003', 'PENDING', NULL, NULL),
    ((SELECT id FROM regions WHERE code='41461700'), '가상힐링D', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 파주시 운정동 가상길 7', '경기도 파주시 운정동 가상길 7', 37.7240, 126.7690, '0507-0000-0004', 'SUSPENDED', NULL, NULL),
    ((SELECT id FROM regions WHERE code='41281130'), '가상마사지E', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 고양시 일산동구 식사동 가상로 9', NULL, 37.6710, 126.7920, '0507-0000-0005', 'DRAFT', NULL, NULL);

  INSERT INTO shop_photos (shop_id, storage_key, alt_text, mime_type, size_bytes, is_primary, sort_order)
  SELECT s.id, 'seed/placeholder-' || s.id || '-' || g.n || '.jpg', '가상 예시 이미지 ' || g.n,
         'image/jpeg', 102400, g.n = 1, g.n
  FROM shops s CROSS JOIN generate_series(1, 2) g(n)
  WHERE s.status = 'PUBLISHED';

  INSERT INTO business_hours (shop_id, day_of_week, open_time, close_time, is_closed)
  SELECT s.id, g.d,
    CASE WHEN g.d IN (0, 6) THEN '12:00'::time ELSE '11:00'::time END,
    CASE WHEN g.d IN (0, 6) THEN '22:00'::time ELSE '23:00'::time END,
    g.d = 3
  FROM shops s CROSS JOIN generate_series(0, 6) g(d);
END $$;
