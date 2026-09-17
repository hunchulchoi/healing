// 테마: 'auto'(시스템) | 'light' | 'dark'. localStorage 유지, <html data-theme>로 적용.
// 저장소 접근 실패(프라이빗 모드·테스트 환경) 시 메모리 폴백.
export type ThemeMode = 'auto' | 'light' | 'dark';

const KEY = 'healingmap-theme';
let memoryMode: ThemeMode | null = null;

const storage = {
  get(): string | null {
    try { return localStorage.getItem(KEY); } catch { return null; }
  },
  set(v: string) {
    try { localStorage.setItem(KEY, v); } catch { /* ignore */ }
  },
};

export function getTheme(): ThemeMode {
  const v = storage.get() ?? memoryMode;
  return v === 'light' || v === 'dark' || v === 'auto' ? v : 'auto';
}

export function applyTheme(mode: ThemeMode = getTheme()): void {
  if (mode === 'auto') delete document.documentElement.dataset.theme;
  else document.documentElement.dataset.theme = mode;
}

export function setTheme(mode: ThemeMode): void {
  memoryMode = mode;
  storage.set(mode);
  applyTheme(mode);
}

export function cycleTheme(): ThemeMode {
  const cur = getTheme();
  const next: ThemeMode = cur === 'auto' ? 'dark' : cur === 'dark' ? 'light' : 'auto';
  setTheme(next);
  return next;
}

// auto 모드에서 시스템 전환을 따르려면 prefers-color-scheme 미디어를 CSS가 처리한다.
export function initTheme(): void {
  applyTheme();
}
