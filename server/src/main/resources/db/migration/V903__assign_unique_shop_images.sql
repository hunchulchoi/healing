-- 샵마다 전용 가상 이미지 1장 고정(순환 없음). seed/shop-01.jpg … seed/shop-33.jpg
DO $$
BEGIN
  DELETE FROM shop_photos
  WHERE storage_key LIKE 'seed/placeholder-%'
     OR storage_key LIKE 'seed/wellness-%'
     OR storage_key LIKE 'seed/shop-%';

  INSERT INTO shop_photos (shop_id, storage_key, alt_text, mime_type, size_bytes, is_primary, sort_order)
  SELECT s.id,
         'seed/shop-' || lpad(r.rn::text, 2, '0') || '.jpg',
         '가상 웰니스 공간 ' || r.rn,
         'image/jpeg',
         200000,
         true,
         1
  FROM (
    SELECT id, row_number() OVER (ORDER BY id) AS rn
    FROM shops
  ) r
  JOIN shops s ON s.id = r.id
  WHERE r.rn <= 33;
END $$;
