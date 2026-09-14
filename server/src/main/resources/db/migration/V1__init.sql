-- V1: regions, shops, shop_photos, business_hours, admin_users, audit_logs, reports
-- 근거: docs/tech-design.md §3 ERD

CREATE TABLE regions (
  id          bigserial PRIMARY KEY,
  code        varchar(20)  NOT NULL UNIQUE,
  name        varchar(100) NOT NULL,
  level       varchar(10)  NOT NULL CHECK (level IN ('si','gu','dong')),
  parent_id   bigint REFERENCES regions(id),
  dong_type   varchar(10)  CHECK (dong_type IN ('ADMIN','LEGAL')),
  is_visible  boolean      NOT NULL DEFAULT true,
  is_enabled  boolean      NOT NULL DEFAULT false,  -- 2차 확장 지점: 지역 ON/OFF (1차 미노출)
  sort_order  int          NOT NULL DEFAULT 0,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_regions_parent ON regions(parent_id);
CREATE INDEX idx_regions_visible ON regions(is_visible) WHERE is_visible;

-- 지역 계층 무결성: si는 부모 없음, gu는 si 하위, dong은 gu 하위. dong_type은 dong만.
CREATE OR REPLACE FUNCTION check_region_hierarchy() RETURNS trigger AS $$
DECLARE
  parent_level varchar(10);
BEGIN
  IF NEW.level = 'si' AND NEW.parent_id IS NOT NULL THEN
    RAISE EXCEPTION 'si cannot have a parent';
  END IF;
  IF NEW.level IN ('gu','dong') THEN
    IF NEW.parent_id IS NULL THEN
      RAISE EXCEPTION '% must have a parent', NEW.level;
    END IF;
    SELECT level INTO parent_level FROM regions WHERE id = NEW.parent_id;
    IF NEW.level = 'gu' AND parent_level <> 'si' THEN
      RAISE EXCEPTION 'gu parent must be si';
    END IF;
    IF NEW.level = 'dong' AND parent_level <> 'gu' THEN
      RAISE EXCEPTION 'dong parent must be gu';
    END IF;
  END IF;
  IF NEW.dong_type IS NOT NULL AND NEW.level <> 'dong' THEN
    RAISE EXCEPTION 'dong_type only allowed on dong level';
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_region_hierarchy
  BEFORE INSERT OR UPDATE OF level, parent_id, dong_type ON regions
  FOR EACH ROW EXECUTE FUNCTION check_region_hierarchy();

CREATE TABLE admin_users (
  id            bigserial PRIMARY KEY,
  username      varchar(50)  NOT NULL UNIQUE,
  password_hash varchar(100) NOT NULL,
  display_name  varchar(50)  NOT NULL,
  role          varchar(20)  NOT NULL DEFAULT 'OPERATOR' CHECK (role IN ('ADMIN','OPERATOR')),
  is_active     boolean      NOT NULL DEFAULT true,
  last_login_at timestamptz,
  created_at    timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE shops (
  id           bigserial PRIMARY KEY,
  region_id    bigint       NOT NULL REFERENCES regions(id),
  name         varchar(100) NOT NULL,
  intro        text,
  address      varchar(200) NOT NULL,
  road_address varchar(200),
  lat          double precision,
  lng          double precision,
  phone        varchar(20)  NOT NULL,
  status       varchar(20)  NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT','PENDING','APPROVED','PUBLISHED','SUSPENDED','ARCHIVED')),
  approved_by  bigint REFERENCES admin_users(id),
  approved_at  timestamptz,
  partner_flag boolean      NOT NULL DEFAULT false,  -- 2차 확장 지점: 제휴 여부 (1차 미노출)
  version      bigint       NOT NULL DEFAULT 0,
  created_at   timestamptz  NOT NULL DEFAULT now(),
  updated_at   timestamptz  NOT NULL DEFAULT now(),
  created_by   bigint REFERENCES admin_users(id),
  updated_by   bigint REFERENCES admin_users(id)
);
CREATE INDEX idx_shops_status ON shops(status);
CREATE INDEX idx_shops_region ON shops(region_id);

-- shop의 region은 반드시 고양시/파주시 소속 dong이어야 함
CREATE OR REPLACE FUNCTION check_shop_region() RETURNS trigger AS $$
DECLARE
  lv       varchar(10);
  top_name varchar(100);
BEGIN
  SELECT r.level INTO lv FROM regions r WHERE r.id = NEW.region_id;
  IF lv IS NULL OR lv <> 'dong' THEN
    RAISE EXCEPTION 'shops.region_id must reference a dong-level region';
  END IF;
  SELECT s.name INTO top_name
    FROM regions d
    JOIN regions g ON d.parent_id = g.id
    JOIN regions s ON g.parent_id = s.id
    WHERE d.id = NEW.region_id;
  IF top_name IS NULL OR top_name NOT IN ('고양시','파주시') THEN
    RAISE EXCEPTION 'shops.region_id must belong to 고양시 or 파주시';
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_shops_region
  BEFORE INSERT OR UPDATE OF region_id ON shops
  FOR EACH ROW EXECUTE FUNCTION check_shop_region();

-- 상태 전이 규칙 (docs/tech-design.md §4): PUBLISHED는 승인자·승인시각 필수
CREATE OR REPLACE FUNCTION check_shop_status_transition() RETURNS trigger AS $$
BEGIN
  IF TG_OP = 'INSERT' THEN RETURN NEW; END IF;
  IF NEW.status IS DISTINCT FROM OLD.status THEN
    IF NOT (
      (OLD.status = 'DRAFT'     AND NEW.status = 'PENDING')   OR
      (OLD.status = 'PENDING'   AND NEW.status IN ('APPROVED','DRAFT')) OR
      (OLD.status = 'APPROVED'  AND NEW.status = 'PUBLISHED') OR
      (OLD.status = 'PUBLISHED' AND NEW.status IN ('SUSPENDED','PENDING')) OR -- 수정 시 재심사 전환
      (OLD.status = 'SUSPENDED' AND NEW.status = 'PENDING')   OR
      NEW.status = 'ARCHIVED'
    ) THEN
      RAISE EXCEPTION 'invalid shop status transition: % -> %', OLD.status, NEW.status;
    END IF;
    IF NEW.status = 'PUBLISHED' AND (NEW.approved_by IS NULL OR NEW.approved_at IS NULL) THEN
      RAISE EXCEPTION 'PUBLISHED requires approved_by and approved_at';
    END IF;
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_shops_status
  BEFORE UPDATE OF status ON shops
  FOR EACH ROW EXECUTE FUNCTION check_shop_status_transition();

-- updated_at 자동 갱신
CREATE OR REPLACE FUNCTION touch_updated_at() RETURNS trigger AS $$
BEGIN
  NEW.updated_at := now();
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_regions_touch BEFORE UPDATE ON regions
  FOR EACH ROW EXECUTE FUNCTION touch_updated_at();
CREATE TRIGGER trg_shops_touch BEFORE UPDATE ON shops
  FOR EACH ROW EXECUTE FUNCTION touch_updated_at();

CREATE TABLE shop_photos (
  id          bigserial PRIMARY KEY,
  shop_id     bigint       NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
  storage_key varchar(300) NOT NULL,
  alt_text    varchar(200),
  mime_type   varchar(50)  CHECK (mime_type IS NULL OR mime_type IN ('image/jpeg','image/png','image/webp')),
  size_bytes  int          CHECK (size_bytes IS NULL OR (size_bytes >= 0 AND size_bytes <= 10485760)),
  is_primary  boolean      NOT NULL DEFAULT false,
  sort_order  int          NOT NULL DEFAULT 0,
  created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_shop_photos_shop ON shop_photos(shop_id);
-- 샵당 대표 사진 최대 1장
CREATE UNIQUE INDEX uq_shop_photos_primary ON shop_photos(shop_id) WHERE is_primary;
-- 샵당 최대 10장
CREATE OR REPLACE FUNCTION check_photo_count() RETURNS trigger AS $$
BEGIN
  IF (SELECT COUNT(*) FROM shop_photos WHERE shop_id = NEW.shop_id) >= 10 THEN
    RAISE EXCEPTION 'shop % exceeds max 10 photos', NEW.shop_id;
  END IF;
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER trg_photo_count BEFORE INSERT ON shop_photos
  FOR EACH ROW EXECUTE FUNCTION check_photo_count();

CREATE TABLE business_hours (
  id           bigserial PRIMARY KEY,
  shop_id      bigint    NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
  day_of_week  smallint  NOT NULL CHECK (day_of_week BETWEEN 0 AND 6),
  open_time    time,
  close_time   time,
  is_closed    boolean   NOT NULL DEFAULT false,
  note         varchar(200),
  UNIQUE (shop_id, day_of_week),
  CHECK (is_closed OR (open_time IS NOT NULL AND close_time IS NOT NULL))
);

CREATE TABLE audit_logs (
  id            bigserial PRIMARY KEY,
  admin_user_id bigint REFERENCES admin_users(id),
  target_type   varchar(50)  NOT NULL,
  target_id     bigint       NOT NULL,
  action        varchar(50)  NOT NULL,
  summary       jsonb,
  created_at    timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_target ON audit_logs(target_type, target_id);

-- audit_logs 불변: UPDATE/DELETE/TRUNCATE 차단
-- 참고: 트리거는 SQL 수준 방어. 테이블 소유자 계정은 트리거 삭제 가능하므로
-- 운영에서는 앱 접속 계정과 DDL 소유 계정을 분리해야 함 (배포 문서에서 다룸).
CREATE OR REPLACE FUNCTION audit_logs_immutable() RETURNS trigger AS $$
BEGIN
  RAISE EXCEPTION 'audit_logs is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_immutable
  BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_logs
  FOR EACH STATEMENT EXECUTE FUNCTION audit_logs_immutable();

CREATE TABLE reports (
  id          bigserial PRIMARY KEY,
  shop_id     bigint      NOT NULL REFERENCES shops(id),
  reason      varchar(30) NOT NULL
    CHECK (reason IN ('FALSE_INFO','INAPPROPRIATE_PHOTO','CLOSED','OTHER')),
  detail      text,
  status      varchar(20) NOT NULL DEFAULT 'RECEIVED'
    CHECK (status IN ('RECEIVED','DISMISSED','RESOLVED')),
  action      varchar(20) NOT NULL DEFAULT 'NONE'
    CHECK (action IN ('NONE','TEMP_HIDE','DISMISS','RESOLVE')),
  resolved_by bigint REFERENCES admin_users(id),
  created_at  timestamptz NOT NULL DEFAULT now(),
  resolved_at timestamptz,
  CHECK (status = 'RECEIVED' OR (resolved_by IS NOT NULL AND resolved_at IS NOT NULL)),
  CHECK (action <> 'TEMP_HIDE' OR status = 'RESOLVED')
);
CREATE INDEX idx_reports_status ON reports(status);
