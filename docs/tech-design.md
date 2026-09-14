# 기술 설계 (TECH-DESIGN)

기준일: 2026-09-14
근거: docs/requirements.md, docs/screen-design.md, 문서02 §5~8
상태: 내부 기술안. 지도 공급자·운영비 책임은 계약 전 확정(Q-08).

## 1. 지도 공급자 비교

| 항목 | 카카오맵 Web SDK | 네이버지도 (NCP Maps) |
|---|---|---|
| 인증 수단 | JavaScript 키 + 플랫폼 도메인 등록 | Client ID + Web 서비스 URL 등록 |
| 무료 한도 | 지도 표시·로컬 검색 무상(일 호출 상한 있음) | 월 무료 구간 후 건당 과금 |
| 지오코딩 | 카카오 로컬 API(주소→좌표) | NCP Geocoding(과금 구간) |
| 모바일 웹 | 지원 | 지원 |
| 비용 부담 주체 | 키 소유자 계정 — 운영비 책임 Q-08 | 동일 |
| 키 보호 | 허용 도메인 등록·사용량 알림 | 동일 정책 설정 가능 |

**잠정 선택: 카카오맵** — 지도 표시·로컬 검색 무상 구간이 있고 도메인 키 등록 절차가 단순해 MVP 예상 호출량(수십 샵·일 수백 뷰 수준)에서 비용 위험이 낮을 것으로 판단. 단, **요금표·호출 한도·업종 관련 이용정책(ToS)은 계약 전 공식 문서로 재확인하고 네이버와 최종 비교 후 확정** (문서02 §5, REQ-S-03). 본 도메인(마사지 업소 안내)의 광고·업종 정책 적합성도 양사 약관으로 확인한다.

지도 실패 대체: SDK 로드 실패·할당 초과 시 목록 모드 + 오류 안내 (SCR-U-05).

## 2. 기술 스택·버전 (잠정)

| 계층 | 선택 | 비고 |
|---|---|---|
| 사용자·관리자 웹 | Vue 3 + TypeScript + Vite | 모바일 우선, 관리자는 동일 스택 별도 라우트/번들 |
| PWA | Web App Manifest + 서비스 워커 | 사용자 웹만 (EX-11) |
| API 서버 | Java 21 + Spring Boot 3.x | LTS. Bean Validation, Spring Security(세션) |
| DB | PostgreSQL 16 + Flyway | 마이그레이션 버전 관리 |
| 사진 | S3 호환(MinIO) | .env 엔드포인트·버킷 `healing` |
| 배포 | Docker, HTTPS 리버스 프록시 | dev/stage/prod 분리 |

## 3. ERD

```
regions (시·구·동 계층)
  id PK, code UQ, name, level(si|gu|dong), parent_id FK→regions,
  dong_type enum(ADMIN,LEGAL) — 행정동/법정동 구분 (Q-05 확정 시 기준값 설정),
  is_visible bool, sort_order int, created_at, updated_at

shops
  id PK, region_id FK→regions (level='dong'이고 고양·파주 소속만 — 앱 검증+FK 제약 보강),
  name, intro text, address, road_address,
  lat double, lng double, phone,
  status enum(DRAFT,PENDING,APPROVED,PUBLISHED,SUSPENDED,ARCHIVED),
  approved_by FK→admin_users, approved_at timestamptz,
  version bigint (낙관적 잠금), created_at, updated_at, created_by, updated_by

shop_photos
  id PK, shop_id FK→shops, storage_key, alt_text,
  mime_type, size_bytes int, is_primary bool, sort_order int, created_at

business_hours
  id PK, shop_id FK→shops, day_of_week smallint(0=일..6=토),
  open_time time, close_time time, is_closed bool, note

admin_users
  id PK, username UQ, password_hash, display_name,
  role enum(ADMIN,OPERATOR), is_active bool, last_login_at, created_at
  — 권한: 승인·공개·정지는 ADMIN만, 등록·수정은 OPERATOR 가능 (세부 권한 범위 Q-07 확정 후 조정)

audit_logs (append-only)
  id PK, admin_user_id FK, target_type, target_id, action,
  summary jsonb, created_at
  — UPDATE/DELETE 금지: 앱 계정에 UPDATE/DELETE·TRUNCATE 권한 미부여(DB 롤 제한), 백업에 포함

reports
  id PK, shop_id FK→shops,
  reason enum(FALSE_INFO,INAPPROPRIATE_PHOTO,CLOSED,OTHER), detail text,
  status enum(RECEIVED,DISMISSED,RESOLVED), action enum(NONE,TEMP_HIDE,DISMISS,RESOLVE),
  resolved_by FK→admin_users, created_at, resolved_at
```

확장 지점(1차 미노출, REQ-S-08): `regions.is_enabled`(지역 ON/OFF), `shops.partner_flag`(제휴 여부) — 컬럼 예비 설계만, 화면·정렬에 미반영. 예약·결제·리뷰는 별도 테이블로 2차 추가.

## 4. API 명세 (OpenAPI 요약)

### 공개 API (인증 불필요, REQ-U 계열)
| Method | Path | 설명 |
|---|---|---|
| GET | /api/regions | 노출 지역 트리(is_visible만) |
| GET | /api/shops?dong={code} | PUBLISHED 샵 목록·동 필터. 정렬: 전 샵 동일 규칙(REQ-U-11), 정렬 키·지도영역 재검색 여부 Q-06 확정 후 추가 |
| GET | /api/shops/{id} | 상세(사진·영업시간 포함). PUBLISHED 외 404 |
| POST | /api/reports | 신고 접수(shop_id, reason, detail) — rate limit |

GPS 경계(EX-09): 기기 위치는 클라이언트에서 지도 중심 이동에만 사용. 서버로 위치 좌표를 전송·저장하지 않으며, 사용자 위치 이력 테이블·로그 없음.

### 관리자 API (세션 인증 + ADMIN 권한)
| Method | Path | 설명 |
|---|---|---|
| POST | /api/admin/auth/login | 로그인(세션 쿠키 HttpOnly·Secure·SameSite=Lax, CSRF 토큰, 실패 횟수 제한) |
| POST | /api/admin/auth/logout | 로그아웃 |
| GET | /api/admin/shops?status=&q= | 목록 검색·상태 필터 |
| GET | /api/admin/shops/{id} | 수정 폼 로드용 단건(사진·영업시간·이력 요약 포함) |
| POST | /api/admin/shops | 등록(DRAFT) |
| PUT | /api/admin/shops/{id} | 수정 |
| POST | /api/admin/shops/{id}/status | 상태 전이(유효 전이만, 승인자·시각 기록) |
| POST | /api/admin/shops/{id}/photos | 사진 업로드 — 서버 수신 후 S3 저장 방식. 검증: jpg/png/webp, 장당 ≤10MB, 샵당 ≤10장, 실제 형식(magic bytes) 검사 |
| PUT | /api/admin/shops/{id}/photos/order | 순서·대표 지정 |
| DELETE | /api/admin/photos/{id} | 삭제(audit_logs에 삭제 이력 기록) |
| PUT | /api/admin/shops/{id}/hours | 영업시간 일괄 저장 |
| GET/PUT | /api/admin/regions | 지역 노출·순서 |
| GET | /api/admin/reports / PUT /api/admin/reports/{id} | 신고 조회·처리. action=TEMP_HIDE 시 동일 트랜잭션에서 샵 SUSPENDED + audit_logs 기록 |
| GET | /api/admin/audit-logs | 변경 이력 조회 |

지오코딩(REQ-A-06): 관리자 화면에서 카카오 JS SDK 주소→좌표 사용(키 도메인 제한). 서버 측 지오코딩 필요 시 카카오 로컬 REST를 서버 프록시로 호출 — REST 키는 비밀정보로 관리(§5).

상태 전이 규칙(문서03 §4 정본):
- DRAFT→PENDING(검토 요청), PENDING→APPROVED(승인) 또는 PENDING→DRAFT(반려)
- APPROVED→PUBLISHED(공개), PUBLISHED→SUSPENDED(정지)
- SUSPENDED→PENDING(재검토) — **SUSPENDED→PUBLISHED 직접 재공개 금지**, 재공개는 재승인 경유
- 모든 상태→ARCHIVED(보관)
- PUBLISHED 샵의 주소·사진·소개·전화 수정 시 자동 PENDING 전환(재심사) — 정책 확정 필요 시 체크포인트 C에서 승인
- 모든 전이·수정은 audit_logs 기록(승인은 approved_by/approved_at에도 기록)
- 전체 쓰기 API에 요청 횟수 제한 적용(문서02 §8)

## 5. 비밀정보 구분

| 항목 | 저장 | 규칙 |
|---|---|---|
| DB 자격증명, S3 키, 세션 시크릿 | `.env`(git 제외), 환경별 분리 | 저장소 커밋 금지, `.env.example`만 버전 관리 |
| 지도 JS 키 | 프런트 노출됨 — 허용 도메인 등록으로 보호 | 비밀키 아님. 사용량 알림 설정 |
| 지도 REST/로컬 API 키(서버 지오코딩 사용 시), 네이버 선택 시 NCP 시크릿 | `.env` 서버 전용 | 클라이언트 번들 포함 금지, 서버 프록시 경유만 |
| 세션 쿠키·CSRF | HttpOnly·Secure·SameSite 쿠키 + CSRF 토큰 | 관리자 API 전면 적용 |
| 관리자 비밀번호 | bcrypt 해시만 DB 저장 | 평문 로그 금지 |
| 로그 | 구조화 로그, 전화번호·개인정보·위치 마스킹 | GPS 좌표는 수집 자체 금지(EX-09) |

운영 적용 상세(프로필 분리·fail-fast·요청 제한·보안 헤더·점검 절차): `docs/security-ops.md` (Issue #16).

## 6. 운영비 책임 (Q-08 미확정)

| 항목 | 잠정 제안 |
|---|---|
| 지도 API 키 | 발주자 명의 발급 권장(인계 쉬움) |
| 서버·도메인·저장소 | 발주자 명의, 개발자 구성 대행 |
| 문자·알림톡 | 1차 미사용(EX-03) |

## 7. 2차 확장 경계 (설명만, 구현 금지)

- 예약·결제: 별도 테이블·API 네임스페이스. PG 카드정보 미저장 원칙.
- 사용자/사장님 앱: 화면-API 분리 구조라 같은 공개 API 재사용이 가능하도록 여지를 둠 — 실제 재사용은 2차 인증·버전 정책 확정 시 결정(확정 사항 아님).
- 별점·Top3·제휴: 스키마 확장 지점만 마련.
