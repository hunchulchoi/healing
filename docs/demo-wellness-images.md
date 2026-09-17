# 데모 샵 가상 웰니스 이미지

## 목적

개발·검수 seed 샵에 실제 업소 사진 대신 **샵당 전용 가상 웰니스 이미지 1장**을 붙인다.
순환·캐스트 없음. EX-12(선정적 이미지 제외) 준수.

## 자산

경로: `server/src/main/resources/static/demo-wellness/01.jpg` … `33.jpg` (33장, 바이트 전부 상이)

## DB 매핑 (V903)

| storage_key | 대상 |
|-------------|------|
| `seed/shop-01.jpg` … `seed/shop-33.jpg` | `shops`를 `id` 순으로 번호 매긴 1–33번 샵 |

샵당 `is_primary` 사진 **1장만**. 구 `seed/placeholder-*` / `seed/wellness-*` 키는 삭제.

## 서빙

`PhotoServeController`가 `seed/shop-NN.jpg` → `static/demo-wellness/NN.jpg` 그대로 반환.
해시 순환·파스텔 오버레이 없음.

## 검증

- `mvn -Dtest=DemoWellnessPhotosTest,PhotoServeTest,ProductionDemoBootstrapMigrationTest test`
