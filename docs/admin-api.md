# 관리자 API 구현 (Issue #6)

기준: `docs/tech-design.md` §4, `docs/plane/03-delivery-evidence.txt` §4

## 구현 엔드포인트

| Method | Path | 권한 | 설명 |
|---|---|---|---|
| POST | /api/admin/auth/login | 공개 | 로그인. 실패 5회 → 5분 잠금(429). 성공 시 세션 ID 교체(고정 공격 방어) |
| POST | /api/admin/auth/logout | 인증 | 세션 무효화 |
| GET | /api/admin/regions | 인증 | dong 목록 (is_visible·sort_order 포함) |
| PUT | /api/admin/regions | 인증 | 노출·순서 일괄 변경 + audit |
| GET | /api/admin/shops?status=&q= | 인증 | 목록·상태필터·이름/주소 검색 |
| GET | /api/admin/shops/{id} | 인증 | 단건 + 사진·영업시간·최근 감사이력 20건 |
| POST | /api/admin/shops | 인증 | 등록(DRAFT). region=dong 검증, DB 트리거로 고양·파주 외 차단 |
| PUT | /api/admin/shops/{id} | 인증 | 수정. version 낙관적 잠금(충돌 409). PUBLISHED 샵 수정 시 자동 PENDING(재심사) |
| POST | /api/admin/shops/{id}/status | ADMIN만 | 상태 전이. DB 트리거가 유효 전이 강제. 승인·공개 시 approved_by/at 기록 |
| PUT | /api/admin/shops/{id}/hours | 인증 | 영업시간 일괄 저장. HH:mm 검증, 요일 중복·영업일 시간 필수 검증 |
| POST | /api/admin/shops/{id}/photos | 인증 | 업로드. magic bytes(jpg/png/webp), ≤10MB, 샵당 ≤10장, 첫 사진 자동 대표 |
| PUT | /api/admin/shops/{id}/photos/order | 인증 | 순서 재배치(전수·중복 검증) + primaryId 대표 지정 |
| DELETE | /api/admin/photos/{id} | 인증 | 삭제 + 스토리지 객체 제거 + audit |

## 보안

- 세션 쿠키: HttpOnly, SameSite=Strict, Secure(기본 true, `SESSION_COOKIE_SECURE`로 환경 제어)
- CSRF: CookieCsrfTokenRepository (XSRF-TOKEN 쿠키 + X-XSRF-TOKEN 헤더)
- 비밀번호: bcrypt (DB 해시만)
- `/api/admin/**` 인증 필수, 그 외 경로 deny-by-default
- 로그인 rate limit: username+IP 기준 5회 실패 → 300초 잠금
- 상태 전이(승인·공개·정지·보관)는 ROLE_ADMIN만 (`@PreAuthorize`)
- 사진 저장소: `PhotoStorage` 인터페이스 — 현재 로컬(`app.photo-dir`), 운영 S3 교체 예정. 삭제 시 경로 탈출 검증
- 감사 로그: 모든 등록·수정·상태·사진·지역 변경 기록 (Jackson 직렬화, append-only 테이블)

## 정책

- PUBLISHED 샵의 정보 수정·사진 추가/삭제 → 자동 PENDING 전환 (문서03 §4 재심사 정책)
- 샵 등록은 항상 DRAFT 시작 — 자동 공개 없음

## 검증

`AdminApiTest` 10개 + `SchemaMigrationTest` 12개 = 22/22 green (Testcontainers PostgreSQL 16)

커버: 비인증 401, 잘못된 비밀번호 401, 로그인→목록→로그아웃, 상태/검색 필터, 필수값·지역 검증 400, 생성→수정→영업시간, 사진 magic bytes 400/정상 업로드, 순서+대표+불완전 순서 400, 삭제, 상태 전이 플로우(DRAFT→PUBLISHED 차단, 정상 체인, 수정 시 자동 PENDING), dong 목록.

## 잔여 (후속 이슈)

- #8: 신고 접수·임시 숨김·콘텐츠 검토
- #9: 공개 조회 API 동 필터·동일 노출 규칙 상세
- #16: 쓰기 API 전체 rate limit, 운영 로그 마스킹
- 이미지 실제 디코딩 검증은 magic bytes 수준 — 심화 검증 필요 시 후속

---

# Issue #7 추가분 — 공개 노출 통제·감사 이력

## 공개 API (PUBLISHED만)

| Method | Path | 설명 |
|---|---|---|
| GET | /api/regions | is_visible 지역 계층 |
| GET | /api/shops?dong={code} | PUBLISHED + visible dong만 |
| GET | /api/shops/{id} | PUBLISHED 아니면 404 (직접 URL 차단) |

- 공개 경로는 인증 불필요, 그 외 경로 deny-by-default
- 상세 응답: 사진(스토리지 키·대표·alt), 영업시간 포함. 승인자·내부 상태·버전 등 관리 필드 미노출

## 승인·공개·정지 (Issue #7 완료 기준 대응)

- 상태 전이: `POST /api/admin/shops/{id}/status`, ROLE_ADMIN만
- APPROVED/PUBLISHED 전이 시 approved_by·approved_at 자동 기록 (DB 트리거도 강제)
- SUSPENDED→PUBLISHED 직접 재공개 차단 (재승인 경유 필수)
- 미승인·정지 샵: 공개 목록·상세에서 404/미노출 — 테스트로 증빙
- 감사 조회: `GET /api/admin/audit-logs?targetType=&targetId=&limit=`
- 감사 내용: 수정 시 변경 필드 from/to diff, 생성 시 입력값, 전이 시 from/to 상태
- audit_logs 테이블은 UPDATE/DELETE/TRUNCATE 차단 → 일반 관리 UI 임의 삭제 불가

## 테스트 추가 (Issue #7)

`PublicApiTest` 3개: PUBLISHED만 목록, 비공개 상세 404, 공개 경로 무인증
`AuditAndStatusTest` 3개: 감사 조회, 전이+승인자 기록+재공개 차단+정지 후 404, OPERATOR 상태변경 403

누계 28/28 green.

---

# Issue #8 추가분 — 신고 접수·임시 숨김·콘텐츠 검토

## 엔드포인트

| Method | Path | 권한 | 설명 |
|---|---|---|---|
| POST | /api/reports | 공개(CSRF 면제) | 신고 접수. shopId+reason+detail만 수집(최소 정보). IP당 시간당 10건 제한 |
| GET | /api/admin/reports?status= | 인증 | 신고 목록·상태 필터 |
| PUT | /api/admin/reports/{id} | ADMIN만 | 처리. RECEIVED만 처리 가능(재처리 409). 조합 검증: DISMISSED↔DISMISS, RESOLVED↔RESOLVE/TEMP_HIDE/NONE |

## 정책

- 신고는 PUBLISHED 샵에만 접수 (비공개 샵 대상 신고 → 404)
- TEMP_HIDE → 같은 트랜잭션에서 `shops.status='SUSPENDED'` (원자적 `WHERE status='PUBLISHED'` 조건 갱신) + audit
- DISMISS → 샵 상태 변경 없음
- 자동 탐지 없음 — 콘텐츠 판단은 관리자가 수행 (문서03 §4)
- 처리 시 resolved_by·resolved_at 필수 (DB CHECK 강제), audit REPORT_RESOLVE 기록

## 테스트 (Issue #8)

`ReportApiTest` 4개: 공개 접수/잘못된 reason/미존재 샵, IP rate limit, TEMP_HIDE→SUSPENDED→공개 404→audit, 기각+재처리·조합 차단.

누계 32/32 green.

---

# Issue #9 추가분 — 공개 조회 규칙

## 동일 노출 규칙

- 목록·지도는 같은 `GET /api/shops?dong=` 응답 사용 → 필터·정렬 일치 보장
- 정렬: `ORDER BY name` — 제휴·랭킹 가중치 없음. `partner_flag`는 쿼리에 미사용(2차 예비)
- `partner_flag=true` 샵도 이름순 — 테스트로 검증

## 검증 (PublicFilterTest 5개)

- dong 필터 → 해당 동만
- 미등록 dong 코드 → 빈 배열 200
- `is_visible=false` 동의 PUBLISHED 샵 → 목록·필터·직접 상세 모두 비노출
- 제휴 플래그 샵 포함해도 이름순 유지
- 목록의 모든 id → 상세 200 (목록/상세 집합 일치)

누계 37/37 green.

---

# Issue #16 추가분 — 보안·운영 기본선

상세는 `docs/security-ops.md` 참조.

- 환경 분리: dev(seed·디버그 로그) / prod(비밀정보 env 필수·fail-fast 검증 `ProdConfigValidator`)
- 요청 제한: 로그인 분당 시도 한도 + 실패 잠금(기존)·관리자 쓰기 분당 60·신고 시간당 10 — 전부 키 상한으로 메모리 bounded
- 보안 헤더: CSP `default-src 'none'`, nosniff, DENY, no-referrer, Permissions-Policy, HSTS(HTTPS)
- 업로드: 매직 + 실제 디코딩(jpg/png)·RIFF 차원 파싱(webp), 차원·픽셀 상한, Content-Type 불일치 400
- 감사 로그: 비밀키 `***`·전화번호 부분 마스킹 후 저장; 운영 로그에 비밀번호·토큰 미기록
- `server/.env.example`·`web/.env.example` 추가, `.env`는 git 제외 유지

누계 60/60 green.
