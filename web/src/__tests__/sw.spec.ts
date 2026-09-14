import { describe, expect, it, vi, beforeEach } from 'vitest';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

// public/sw.js를 샌드박스에서 평가해 캐시 규칙을 검증 (vitest cwd = web/)
const swSource = readFileSync(resolve(process.cwd(), 'public/sw.js'), 'utf-8');

function makeSwEnv() {
  const listeners: Record<string, Function[]> = {};
  const store = new Map<string, any>();
  const cachesObj = {
    match: vi.fn(async (req: any) => store.get(typeof req === 'string' ? req : req.url)),
    open: vi.fn(async () => ({ put: vi.fn(async (req: any, res: any) => store.set(typeof req === 'string' ? req : req.url, res)) })),
    keys: vi.fn(async () => ['healingmap-static-v1', 'healingmap-static-v2', 'other-app-cache']),
    delete: vi.fn(async (k: string) => store.delete(k)),
  };
  const self: any = {
    location: { origin: 'https://demo.example' },
    addEventListener: (t: string, fn: Function) => { (listeners[t] ||= []).push(fn); },
    skipWaiting: vi.fn(async () => {}),
    clients: { claim: vi.fn(async () => {}) },
    caches: cachesObj,
    fetch: vi.fn(),
  };
  // eslint-disable-next-line no-new-func
  new Function('self', 'caches', 'fetch', swSource)(self, cachesObj, self.fetch);
  return { listeners, self, cachesObj, store };
}

function respond(req: { url: string; method?: string; mode?: string }, env: ReturnType<typeof makeSwEnv>) {
  const event: any = { request: { method: 'GET', ...req } };
  let promise: Promise<any> | undefined;
  event.respondWith = (p: Promise<any>) => { promise = p; };
  event.waitUntil = (p: Promise<any>) => { event._waited = p; };
  env.listeners['fetch']?.forEach((fn) => fn(event));
  return { promise, event };
}

describe('sw.js 캐시 규칙 (Issue #14)', () => {
  let env: ReturnType<typeof makeSwEnv>;
  beforeEach(() => { env = makeSwEnv(); });

  it('정적 자산은 cache-first + res.ok 시 캐시 저장', async () => {
    env.cachesObj.match.mockResolvedValueOnce(undefined);
    env.self.fetch.mockResolvedValueOnce({ ok: true, clone: () => ({}) });
    const { promise, event } = respond({ url: 'https://demo.example/assets/index-abc.js' }, env);
    await promise;
    await event._waited;
    expect(env.cachesObj.open).toHaveBeenCalledWith('healingmap-static-v2');
  });

  it('비정상(404/5xx) 응답은 캐시하지 않음', async () => {
    env.cachesObj.match.mockResolvedValueOnce(undefined);
    env.self.fetch.mockResolvedValueOnce({ ok: false, clone: () => ({}) });
    const { promise, event } = respond({ url: 'https://demo.example/assets/x.js' }, env);
    await promise;
    expect(event._waited).toBeUndefined();
  });

  it('/api 요청은 캐시하지 않고 네트워크만', () => {
    expect(respond({ url: 'https://demo.example/api/shops' }, env).promise).toBeUndefined();
  });

  it('/api/admin, /photos, 외부(지도타일)도 캐시 없음', () => {
    expect(respond({ url: 'https://demo.example/api/admin/shops' }, env).promise).toBeUndefined();
    expect(respond({ url: 'https://demo.example/photos/seed/x.jpg' }, env).promise).toBeUndefined();
    expect(respond({ url: 'https://map.daumcdn.net/tile.png' }, env).promise).toBeUndefined();
  });

  it('/admin·/api 내비게이션도 캐시하지 않음', () => {
    expect(respond({ url: 'https://demo.example/admin/shops', mode: 'navigate' }, env).promise).toBeUndefined();
    expect(respond({ url: 'https://demo.example/api/shops', mode: 'navigate' }, env).promise).toBeUndefined();
  });

  it('네비게이션은 network-first, 오프라인 시 캐시 index', async () => {
    env.self.fetch.mockRejectedValueOnce(new Error('offline'));
    env.cachesObj.match.mockResolvedValueOnce('CACHED_INDEX');
    const { promise } = respond({ url: 'https://demo.example/shops/3', mode: 'navigate' }, env);
    expect(await promise).toBe('CACHED_INDEX');
  });

  it('activate에서 healingmap-* 구버전만 삭제', async () => {
    const event: any = { waitUntil: (p: Promise<any>) => p };
    for (const fn of env.listeners['activate'] || []) await fn(event);
    expect(env.cachesObj.delete).toHaveBeenCalledWith('healingmap-static-v1');
    expect(env.cachesObj.delete).not.toHaveBeenCalledWith('healingmap-static-v2');
    expect(env.cachesObj.delete).not.toHaveBeenCalledWith('other-app-cache');
  });

  it('POST 등 비GET 요청은 무시', () => {
    expect(respond({ url: 'https://demo.example/api/reports', method: 'POST' }, env).promise).toBeUndefined();
  });
});
