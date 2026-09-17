<script setup lang="ts">
import { ref } from 'vue';
import { cycleTheme, getTheme, type ThemeMode } from '../theme';

const mode = ref<ThemeMode>(getTheme());
const ICONS: Record<ThemeMode, string> = { auto: '◐', light: '☀', dark: '☾' };
const LABELS: Record<ThemeMode, string> = { auto: '시스템', light: '라이트', dark: '다크' };

function toggle() {
  mode.value = cycleTheme();
}
</script>

<template>
  <button
    class="theme-toggle"
    type="button"
    :aria-label="`테마: ${LABELS[mode]} — 눌러 변경`"
    :title="`테마: ${LABELS[mode]}`"
    @click="toggle"
  >{{ ICONS[mode] }}</button>
</template>

<style scoped>
.theme-toggle {
  position: fixed; top: 14px; right: 14px; z-index: 50; width: 44px; height: 44px;
  border: 1px solid rgba(51, 91, 62, .25); border-radius: 50%;
  background: rgba(255, 255, 255, .82); color: #2f4a38; font-size: 19px;
  backdrop-filter: blur(8px); box-shadow: 0 8px 20px rgba(40, 70, 48, .16);
  transition: transform .3s ease;
}
.theme-toggle:hover { transform: scale(1.07); }
html[data-theme="dark"] .theme-toggle {
  background: rgba(24, 32, 26, .85); color: #cfe3d2; border-color: rgba(160, 200, 170, .3);
}
</style>
