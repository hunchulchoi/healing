# 보안·운영 기본선 (Issue #16)

기준일: 2026-09-14
근거: docs/tech-design.md §5, 문서01 공고, 문서02 §8, Plane GPMAP #16
상태: 내부 보안 기본선 구현분. 발주자 승인 사실 아님.

## 1. 환경 분리

| 프로필 | 용도 | seed | 세션 Secure | 비밀정보 |
|---|---|---|---|---|
| (기본)/test | 단위·통합 테스트 | 테스트에서 명시 주입 | env 제어 | Testcontainers 자격증명 |
| dev | 로컬 개발 | `db/seed` 로드(가상 데이터만) | `SESSION_COOKIE_SECURE` 기본 false | 로컬 기본값 허용 |
| staging | 검증(배포 전 확인) | 마이그레이션만 | true 강제 | env 필수, 기본값 없음 |
| prod | 운영 | 마이그레이션만 | true 강제 | env 필수, 기본값 없음 |

- 활성화: `SPRING_PROFILES_ACTIVE=dev|staging|prod`. staging·prod는 동일 fail-fast 규칙(`ProdConfigValidator`), env 값만 다르다.
- prod는 리버스 프록시 뒤 `server.forward-headers-strategy=framework`로 HTTPS 인식.

## 2. 비밀정보·fail-fast

- 비밀정보는 `.env`/환경변수로만 주입 — `server/.env.example`·`web/.env.example`만 버전 관리. `.env`는 `.gitignore` 처리됨.
- prod 필수 env: `DATABASE_URL`, `DB_USER`, `DB_PASSWORD`, `PHOTO_DIR`. 미설정 시 플레이스홀더 해석 실패 또는 `ProdConfigValidator`가 기동 중단.
- `ProdConfigValidator`(prod·staging 전용) 검사 항목: datasource url/username/password 비어있지 않음, `app.photo-dir` 비어있지 않고 **절대 경로**여야 함, `server.servlet.session.cookie.secure=true`, `spring.flyway.clean-disabled=true`. 위반은 전부 모아 `IllegalStateException`으로 보고.
- 저장소 내 서버 비밀정보 없음을 확인: dev seed의 `admin/admin-dev-only`는 bcrypt 해시 + dev 전용 주석, 운영 계정은 별도 발급·교체 대상.
- 지도 키: `VITE_KAKAO_MAP_KEY`는 JS 키로 번들 노출 허용. 비밀정보가 아니며 **카카오 콘솔 허용 도메인 등록**으로 보호. REST/로컬 키는 서버 `.env` 전용, 클라이언트·저장소 포함 금지.

## 3. 요청 제한 (bounded)

| 대상 | 규칙 | 키 |
|---|---|---|
| `POST /api/admin/auth/login` | 분당 30회 시도(`LOGIN_ATTEMPT_RATE_LIMIT`) **계정별·IP별 각각** + 실패 5회 → 5분 잠금(429) **계정·IP 어느 쪽이든** | username, IP (독립 2축) |
| `/api/admin/**` 쓰기(POST/PUT/DELETE/PATCH) | 분당 60회(`ADMIN_WRITE_RATE_LIMIT`), 초과 429 | 인증 시 username, 아니면 IP |
| `POST /api/reports` | IP당 시간당 10건, 초과 429 | IP |

- 공용 `RateLimiter`: 슬라이딩 윈도우, 키 상한 10,000 — 상한 도달 시 만료 엔트리를 먼저 정리해 수용력 회복, 그래도 초과면 가장 오래 쉰 키부터 축소(전역 리셋 없음 — 한도 우회 방지). 로그인 실패 카운터도 동일 상한이며 활성 잠금 키는 제거하지 않는다.
- 로그인 한도는 계정·IP 2축 독립 적용: IP를 바꿔도 계정 잠금이 유지되고, 계정을 바꿔도 IP 잠금이 유지된다. 성공한 로그인은 해당 계정 카운터만 초기화한다(IP 카운터는 유지 — 유효 계정 성공으로 IP 한도를 리셋하는 우회 차단). 잠금 만료 후 첫 실패는 카운트 1부터 재개해 공유 IP의 영구 잠금을 방지한다.
- 관리자 응답에는 `Cache-Control: no-store` 부여.

## 4. 보안 헤더·세션·CSRF

- 세션 쿠키: HttpOnly + SameSite=Strict + prod Secure.
- CSRF: `CookieCsrfTokenRepository`(XSRF-TOKEN/X-XSRF-TOKEN). `/api/reports`만 면제 — 나머지 쓰기는 토큰 없으면 403.
- 응답 헤더: `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'; base-uri 'none'`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Permissions-Policy: camera=(), microphone=(), geolocation=(self)`, HTTPS 요청 시 `Strict-Transport-Security: max-age=31536000; includeSubDomains`.
- 에러 응답에 내부 메시지·스택트레이스 미포함(`server.error.include-*=never`).
- 인증·권한: `/api/admin/**` 세션 인증, 승인·공개·정지·신고처리·감사조회는 ROLE_ADMIN, 그 외 경로 deny-all.

## 5. 업로드 안전성

- 매직 바이트(jpg/png/webp) → **실제 디코딩 검증**: jpeg/png는 헤더 차원 선검사 후 ImageIO 디코딩 성공 필수, webp는 JDK 미지원이라 RIFF 청크 순회 후 VP8/VP8L 비트스트림 헤더에서 차원 파싱(fail-closed — 비트스트림 없는 컨테이너·애니메이션 거부, VP8X 캔버스 차원도 상한 검사).
- 차원 상한: 변당 ≤10,000px, 총 ≤2,500만px — 디코딩 폭탄은 래스터 할당 전 차원 게이트에서 차단.
- 선언 Content-Type이 `image/*`인데 감지 mime과 다르면 400.
- 기존 유지: 장당 ≤10MB(multipart 상한과 이중), 샵당 ≤10장, 저장 키는 서버 생성 UUID(확장자는 감지 mime 기준), DB 실패 시 고아 파일 삭제, 공개 서빙은 PUBLISHED+visible 지역 연결분만.

## 6. 감사·운영 로그 민감정보

- `AuditLogger`가 summary 직렬화 전 정화: `password|secret|token|credential|apikey` 키와 업소 PII·위치 필드(`address`, `roadAddress`/`road_address`, `intro`, `lat`/`latitude`, `lng`/`longitude`, `phone`)는 값을 `***`로 전체 마스킹하되 필드명은 유지해 변경 추적이 가능하다. 그 외 문자열 안의 전화번호 패턴은 `NNN-****-NNNN`로 부분 마스킹(중첩 맵·리스트 재귀).
- 운영 로그는 SLF4J로 인증 성공/실패·잠금·레이트리밋·업로드 거부만 기록 — 비밀번호·토큰·파일 내용 로깅 금지. 사용자 GPS 좌표는 수집 자체 없음(EX-09).
- 로그 레벨: prod `root=warn, com.healingmap=info`, dev `debug`.

## 7. 경고·상태 확인 절차

1. **기동 실패**: 로그에서 `prod config invalid:` 메시지 확인 → 누락 env 보완 후 재기동.
2. **상태 확인(헬스)**: `GET /api/regions` 200 + `GET /api/shops` 200으로 API·DB 연동 확인. 별도 actuator 미도입(의존성 추가 없음).
3. **경고 로그 감시**: `admin login failed`/`locked`·`rate limit exceeded`·`rejected upload` WARN 반복 시 비정상 접근으로 간주 — IP·계정 확인.
4. **감사 이력 확인**: `GET /api/admin/audit-logs`에서 비인가 상태 변경·대량 삭제 흔적 점검(주 1회 또는 경고 발생 시).
5. **레이트리밋 동작 확인**: 로그인 5회 실패 → 429·5분 잠금, 쓰기 분당 한도 초과 → 429. 배포 후 수동 1회 확인.
6. **지도 키 도메인 제한 확인(배포·도메인 변경 시)**: 카카오 개발자 콘솔 → 앱 → 플랫폼(Web)에 운영 도메인만 등록됐는지 확인하고, 미등록 도메인에서 지도 로드가 거부되는지 브라우저로 1회 검증 후 증빙(스크린샷/콘솔 목록)을 남긴다.
7. **로그 위조 방지**: 사용자 입력(사용자명·URI·Content-Type)은 `LogSafe`로 제어문자 제거·길이 상한 후 로깅한다.

## 검증

- `SecurityBaselineTest` 11개: 보안 헤더, CSRF 없는 쓰기 403, 로그인 5회 실패→429 잠금, IP 로테이션 후 계정 잠금 유지, 계정 로테이션 후 IP 잠금 유지, 감사 PII 마스킹, 디코딩 불가 jpeg 400, 실 인코딩 png 200, Content-Type 불일치 400, webp(VP8L·VP8 허용, 초대형 차원·비트스트림 없는 컨테이너 400).
- `AdminWriteRateLimitTest` 2개: 관리자 쓰기 분당 한도 429·읽기 무영향, 로그인 분당 시도 한도.
- `RateLimiterTest` 3개: 키 상한 도달 시 만료 키 정리로 수용력 회복, 활성 한도 비파괴, 부분 만료 맵 동작(결정적 Clock).
- `ProdConfigValidatorTest` 8개: prod/staging 필수값·secure·clean-disabled·photo-dir 누락/상대경로 위반 시 fail-fast.
- `AuditMaskingTest` 5개: 비밀키 전체 마스킹·중첩 PII 필드·임의 깊이/대소문자·비하이픈 번호.
- 서버 전체 green (Testcontainers PostgreSQL 16).

## 8. 백업·복구·롤백 (2026-09-17 리허설 완료)

### 백업
```bash
ssh choi.ncloud 'docker exec postgres pg_dump -U healing -d healing -Fc -f /tmp/healing-backup.dump \
  && docker cp postgres:/tmp/healing-backup.dump ~/backups/healing/healing-$(date +%Y%m%d).dump'
```
- 보관 위치: `choi.ncloud:~/backups/healing/` (컨테이너 /tmp는 비영속 — 반드시 docker cp로 호스트 인출)
- 사진 데이터: `healing_photos_data` 볼륨 — `docker run --rm -v healing_photos_data:/d -v ~/backups/healing:/b alpine tar czf /b/photos-$(date +%Y%m%d).tgz -C /d .`

### 복구 (리허설 검증됨 — shops 33 / regions 10 / photos 64 / flyway 3 성공)
```bash
ssh choi.ncloud 'docker exec postgres psql -U postgres -c "CREATE DATABASE healing_restore OWNER healing;" \
  && docker exec postgres pg_restore -U postgres -d healing_restore --no-owner /tmp/healing-backup.dump'
```
- `healing` 계정은 CREATEDB 없음 → postgres 슈퍼유저로 CREATE/RESTORE 수행
- 복원 후 카운트 대조: shops·regions·shop_photos·flyway_schema_history

### 롤백
- 이미지는 동일 태그(`healing-server`/`healing-web`)로 덮어써 이전 이미지 미보관 → 롤백은 `git revert` 또는 이전 커밋 checkout 후 재빌드:
  `cd /tmp/healing-fix && git checkout <이전커밋> && docker compose -p healing build server web && docker compose -p healing up -d`
- DB 마이그레이션 롤백: Flyway는 down-migration 없음 → 덤프 복원이 유일한 DB 롤백 수단. 스키마 변경 배포 전 덤프 필수.
