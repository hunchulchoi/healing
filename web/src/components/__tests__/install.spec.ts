import { afterEach, describe, expect, it, vi } from 'vitest';
import { mount, flushPromises } from '@vue/test-utils';
import InstallHint from '../InstallHint.vue';
import { createPinia, setActivePinia } from 'pinia';

const mem = new Map<string, string>();
const fakeStorage = {
  getItem: (k: string) => mem.get(k) ?? null,
  setItem: (k: string, v: string) => { mem.set(k, v); },
  clear: () => mem.clear(),
};

function stubUA(ua: string, standalone = false) {
  vi.stubGlobal('navigator', {
    userAgent: ua,
    standalone,
  });
  vi.stubGlobal('localStorage', fakeStorage);
}

afterEach(() => {
  vi.unstubAllGlobals();
  mem.clear();
});

describe('InstallHint (SCR-U-07)', () => {
  it('shows iOS manual instructions on iPhone Safari', async () => {
    setActivePinia(createPinia());
    stubUA('Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1');
    const w = mount(InstallHint);
    await flushPromises();
    expect(w.text()).toContain('홈 화면에 추가');
    expect(w.text()).toContain('공유');
  });

  it('hidden on Android without install prompt', async () => {
    setActivePinia(createPinia());
    stubUA('Mozilla/5.0 (Linux; Android 14) Chrome/120');
    const w = mount(InstallHint);
    await flushPromises();
    expect(w.find('.install-hint').exists()).toBe(false);
  });

  it('hidden when already standalone (iOS)', async () => {
    setActivePinia(createPinia());
    stubUA('Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Mobile/15E148', true);
    const w = mount(InstallHint);
    await flushPromises();
    expect(w.find('.install-hint').exists()).toBe(false);
  });

  it('shows banner on beforeinstallprompt and calls prompt() on click', async () => {
    setActivePinia(createPinia());
    stubUA('Mozilla/5.0 (Linux; Android 14) Chrome/120');
    const promptFn = vi.fn();
    const ev = new Event('beforeinstallprompt');
    Object.assign(ev, { prompt: promptFn, userChoice: Promise.resolve({ outcome: 'accepted' }) });
    const w = mount(InstallHint);
    await flushPromises();
    window.dispatchEvent(ev);
    await flushPromises();
    expect(w.find('.install-btn').exists()).toBe(true);
    await w.find('.install-btn').trigger('click');
    await flushPromises();
    expect(promptFn).toHaveBeenCalled();
    expect(w.find('.install-hint').exists()).toBe(false); // accepted → 숨김
  });

  it('dismiss persists via localStorage', async () => {
    setActivePinia(createPinia());
    stubUA('Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Mobile/15E148 Safari/604.1');
    const w = mount(InstallHint);
    await flushPromises();
    await w.find('.dismiss').trigger('click');
    expect(localStorage.getItem('installHintDismissed')).toBe('1');
    const w2 = mount(InstallHint);
    await flushPromises();
    expect(w2.find('.install-hint').exists()).toBe(false);
  });
});
