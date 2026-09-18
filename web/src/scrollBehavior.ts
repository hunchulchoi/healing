// 라우터 스크롤 정책 — 뒤로가기는 저장 위치 복원.
// 같은 뷰 안의 경로 전환(/→/dong/:code 필터 replace)은 스크롤 유지,
// 다른 뷰로의 이동(목록→상세 등)은 상단으로 이동한다.
export function scrollBehavior(to: any, from: any, savedPosition: any) {
  if (savedPosition) return savedPosition;
  const sameView = to.matched?.[0]?.components?.default != null &&
    to.matched[0].components.default === from.matched?.[0]?.components?.default;
  return sameView ? false : { top: 0 };
}
