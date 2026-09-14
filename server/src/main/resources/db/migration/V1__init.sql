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
  sort_order  int          NOT NULL DEFAULT 0,
  created_at  timestamptz  NOT NULL DEFAULT now(),
  updated_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_regions_parent ON regions(parent_id);
CREATE INDEX idx_regions_visible ON regions(is_visible) WHERE is_visible;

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

CREATE TABLE shop_photos (
  id          bigserial PRIMARY KEY,
  shop_id     bigint       NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
  storage_key varchar(300) NOT NULL,
  alt_text    varchar(200),
  mime_type   varchar(50),
  size_bytes  int,
  is_primary  boolean      NOT NULL DEFAULT false,
  sort_order  int          NOT NULL DEFAULT 0,
  created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_shop_photos_shop ON shop_photos(shop_id);

CREATE TABLE business_hours (
  id           bigserial PRIMARY KEY,
  shop_id      bigint    NOT NULL REFERENCES shops(id) ON DELETE CASCADE,
  day_of_week  smallint  NOT NULL CHECK (day_of_week BETWEEN 0 AND 6),
  open_time    time,
  close_time   time,
  is_closed    boolean   NOT NULL DEFAULT false,
  note         varchar(200),
  UNIQUE (shop_id, day_of_week)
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

-- audit_logs 불변: UPDATE/DELETE 차단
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
  resolved_at timestamptz
);
CREATE INDEX idx_reports_status ON reports(status);
