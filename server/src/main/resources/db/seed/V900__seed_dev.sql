-- V900: 개발·검수용 가상 seed (dev 프로필에서만 로드)
-- 규칙: 가상 상호·예시 이미지·테스트 전화번호만 사용. 실제 업소 데이터 없음.
-- 전화번호는 전부 테스트용 가상 번호(0507-XXXX-XXXX, 오발신 방지용)

-- 지역: 고양시(일산동구/덕양구), 파주시
INSERT INTO regions (code, name, level, parent_id, sort_order) VALUES
  ('41280', '고양시', 'si', NULL, 1),
  ('41460', '파주시', 'si', NULL, 2);

INSERT INTO regions (code, name, level, parent_id, sort_order) VALUES
  ('41281', '일산동구', 'gu', (SELECT id FROM regions WHERE code='41280'), 1),
  ('41285', '덕양구',   'gu', (SELECT id FROM regions WHERE code='41280'), 2),
  ('41461', '파주읍·금촌', 'gu', (SELECT id FROM regions WHERE code='41460'), 1);

INSERT INTO regions (code, name, level, parent_id, dong_type, is_visible, sort_order) VALUES
  ('41281110', '마두동', 'dong', (SELECT id FROM regions WHERE code='41281'), 'ADMIN', true, 1),
  ('41281120', '백석동', 'dong', (SELECT id FROM regions WHERE code='41281'), 'ADMIN', true, 2),
  ('41281130', '식사동', 'dong', (SELECT id FROM regions WHERE code='41281'), 'ADMIN', true, 3),
  ('41285100', '행신동', 'dong', (SELECT id FROM regions WHERE code='41285'), 'ADMIN', false, 4),
  ('41461530', '금촌동', 'dong', (SELECT id FROM regions WHERE code='41461'), 'ADMIN', true, 1),
  ('41461700', '운정동', 'dong', (SELECT id FROM regions WHERE code='41461'), 'ADMIN', true, 2);

-- 관리자 (개발용 계정 — 비밀번호 'admin-dev-only', 운영 사용 금지)
INSERT INTO admin_users (username, password_hash, display_name, role) VALUES
  ('admin', '$2b$12$H24Cij0vvWzGRFrjOhEHfuwj/7qZQs1OgBuRaTNO.0Qq.CL2BQo9y', '개발관리자', 'ADMIN');

-- 가상 샵 (전부 가상 상호·테스트 전화번호)
INSERT INTO shops (region_id, name, intro, address, road_address, lat, lng, phone, status, approved_by, approved_at, created_by) VALUES
  ((SELECT id FROM regions WHERE code='41281110'), '가상테라피A', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 고양시 일산동구 가상로 100, 2층', '경기도 고양시 일산동구 가상로 100', 37.6520, 126.7770, '0507-0000-0001', 'PUBLISHED', 1, now(), 1),
  ((SELECT id FROM regions WHERE code='41461530'), '가상스웨디시B', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 파주시 가상길 20, 3층', '경기도 파주시 가상길 20', 37.7600, 126.7750, '0507-0000-0002', 'PUBLISHED', 1, now(), 1),
  ((SELECT id FROM regions WHERE code='41281120'), '가상아로마C', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 고양시 일산동구 백석동 가상로 5', '경기도 고양시 일산동구 가상로 5', 37.6430, 126.7890, '0507-0000-0003', 'PENDING', NULL, NULL, 1),
  ((SELECT id FROM regions WHERE code='41461700'), '가상힐링D', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 파주시 운정동 가상길 7', '경기도 파주시 가상길 7', 37.7240, 126.7690, '0507-0000-0004', 'SUSPENDED', 1, now() - interval '7 days', 1),
  ((SELECT id FROM regions WHERE code='41281130'), '가상마사지E', '가상 소개 문구입니다. 검수용 데이터입니다.', '경기도 고양시 일산동구 식사동 가상로 9', NULL, 37.6710, 126.7920, '0507-0000-0005', 'DRAFT', NULL, NULL, 1);

-- 사진 (예시 이미지 placeholder)
INSERT INTO shop_photos (shop_id, storage_key, alt_text, mime_type, size_bytes, is_primary, sort_order)
SELECT s.id, 'seed/placeholder-' || s.id || '-' || g.n || '.jpg', '가상 예시 이미지 ' || g.n, 'image/jpeg', 102400, g.n = 1, g.n
FROM shops s CROSS JOIN generate_series(1, 2) g(n)
WHERE s.status = 'PUBLISHED';

-- 영업시간 (월~금 11~23, 주말 12~22, 수요일 휴무 예시)
INSERT INTO business_hours (shop_id, day_of_week, open_time, close_time, is_closed)
SELECT s.id, g.d,
  CASE WHEN g.d IN (0,6) THEN '12:00'::time ELSE '11:00'::time END,
  CASE WHEN g.d IN (0,6) THEN '22:00'::time ELSE '23:00'::time END,
  g.d = 3
FROM shops s CROSS JOIN generate_series(0, 6) g(d);

-- 감사 로그 예시
INSERT INTO audit_logs (admin_user_id, target_type, target_id, action, summary) VALUES
  ((SELECT id FROM admin_users WHERE username='admin'), 'shop',
   (SELECT id FROM shops WHERE name='가상테라피A'), 'STATUS', '{"from":"APPROVED","to":"PUBLISHED"}'),
  ((SELECT id FROM admin_users WHERE username='admin'), 'shop',
   (SELECT id FROM shops WHERE name='가상힐링D'), 'STATUS', '{"from":"PUBLISHED","to":"SUSPENDED"}');

-- 신고 예시
INSERT INTO reports (shop_id, reason, detail, status, action, resolved_by, resolved_at) VALUES
  ((SELECT id FROM shops WHERE name='가상힐링D'), 'FALSE_INFO',
   '가상 신고 — 영업시간이 다릅니다.', 'RESOLVED', 'TEMP_HIDE',
   (SELECT id FROM admin_users WHERE username='admin'), now());
