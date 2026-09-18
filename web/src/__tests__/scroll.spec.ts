import { describe, expect, it } from 'vitest';
import { scrollBehavior } from '../scrollBehavior';

const Home = { template: '<div/>' };
const Detail = { template: '<div/>' };
const route = (c: any) => ({ matched: [{ components: { default: c } }] }) as any;

describe('router scrollBehavior', () => {
  it('restores saved position on back/forward', () => {
    expect(scrollBehavior(route(Detail), route(Home), { top: 420, left: 0 }))
      .toEqual({ top: 420, left: 0 });
  });
  it('keeps scroll on same-view route replace (dong filter)', () => {
    expect(scrollBehavior(route(Home), route(Home), null)).toBe(false);
  });
  it('scrolls to top when navigating to a different view', () => {
    expect(scrollBehavior(route(Detail), route(Home), null)).toEqual({ top: 0 });
  });
});
