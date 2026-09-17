import { describe, expect, it, beforeEach } from 'vitest';
import { mount } from '@vue/test-utils';
import { getTheme, setTheme, applyTheme } from '../theme';
import ThemeToggle from '../components/ThemeToggle.vue';

describe('theme', () => {
  beforeEach(() => {
    try { localStorage.clear(); } catch { /* jsdom localStorage 미지원 */ }
    setTheme('auto');
    delete document.documentElement.dataset.theme;
  });

  it('defaults to auto (no data-theme, follows system)', () => {
    expect(getTheme()).toBe('auto');
    applyTheme();
    expect(document.documentElement.dataset.theme).toBeUndefined();
  });

  it('persists and applies explicit dark/light', () => {
    setTheme('dark');
    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(getTheme()).toBe('dark');
    setTheme('light');
    expect(document.documentElement.dataset.theme).toBe('light');
    setTheme('auto');
    expect(document.documentElement.dataset.theme).toBeUndefined();
  });

  it('toggle cycles auto -> dark -> light -> auto', async () => {
    const w = mount(ThemeToggle);
    await w.trigger('click');
    expect(getTheme()).toBe('dark');
    expect(document.documentElement.dataset.theme).toBe('dark');
    await w.trigger('click');
    expect(getTheme()).toBe('light');
    await w.trigger('click');
    expect(getTheme()).toBe('auto');
    expect(document.documentElement.dataset.theme).toBeUndefined();
  });
});
