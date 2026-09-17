# DB 스키마·seed 구현 (Issue #5)

기준 문서: `docs/tech-design.md` §3 ERD, `docs/plane/03-delivery-evidence.txt` §3·§6

## 파일

- `server/src/main/resources/db/migration/V1__init.sql` — 스키마 마이그레이션
- `server/src/main/resources/db/seed/V900__seed_dev.sql` — dev/검수용 가상 seed
- `server/src/test/java/com/healingmap/SchemaMigrationTest.java` — Testcontainers 통합 테스트

## 테이블

`regions`, `shops`, `shop_photos`, `business_hours`, `admin_users`, `audit_logs`, `reports`

## 무결성 규칙 (DB 트리거/CHECK)

| 규칙 | 구현 |
|---|---|
| 지역 계층 si→gu→dong | `trg_region_hierarchy` |
| dong_type은 dong만 | 동일 트리거 |
| shop.region = 고양/파주 dong | `trg_shops_region` |
| 상태 전이 유효성 | `trg_shops_status` (DRAFT→PENDING→APPROVED→PUBLISHED; SUSPENDED→PENDING 재심사; SUSPENDED→PUBLISHED 직접 불가) |
| PUBLISHED 시 approved_by/at 필수 | 동일 트리거 |
| updated_at 자동 갱신 | `trg_*_touch` |
| audit_logs append-only | `trg_audit_immutable` (UPDATE/DELETE/TRUNCATE 차단) |
| 대표사진 샵당 1장 | `uq_shop_photos_primary` 부분 유니크 |
| 사진 최대 10장/샵 | `trg_photo_count` |
| 사진 MIME/크기 화이트리스트 | CHECK (jpeg/png/webp, ≤10MB) |
| 영업시간: 휴무 아니면 open/close 필수 | CHECK |
| 신고 RESOLVED 시 처리자/시각 필수 | CHECK |

## 2차 확장 예비 컬럼 (1차 미노출)

- `regions.is_enabled` — 지역 ON/OFF
- `shops.partner_flag` — 제휴 여부

## 가상 seed 규칙

- 상호 `가상*`, 주소 `가상로/가상길`, 전화 `0507-0000-****`, 사진 `seed/placeholder-*` / `seed/wellness-*`
- seed 사진은 `static/demo-wellness/01–06.jpg` 순환 서빙 (밝은 웰니스, 인물·퇴폐 톤 없음) — 상세는 `docs/demo-wellness-images.md`
- 상태 분포: PUBLISHED 2, PENDING 1, SUSPENDED 1, DRAFT 1
- 실업소 수집 없음 (납품 문서 §3 준수)
- seed FK는 id 하드코딩 대신 서브쿼리 사용
- seed는 `db/seed` 경로로 분리 — 운영 Flyway location에 미포함

## 검증

- `mvn test` → Tests run: 12, Failures: 0, Errors: 0
- 빈 DB 재구성, 상태 전이, 지역 제한, audit 불변, 확장 컬럼, 가상데이터 검증 포함
- 공개 API 미노출 검증은 Issue #9(공개 조회 API)에서 통합 테스트로 증빙 예정

## 잔여 주의

- audit_logs 트리거는 SQL 수준 방어. 테이블 소유자 계정은 트리거 삭제 가능 → 운영 배포 시 앱 접속 계정과 DDL 소유 계정 분리 필요 (Issue #16/#19 범위)
