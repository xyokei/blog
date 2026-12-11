import { ref, watch } from 'vue'
import { defineStore } from 'pinia'

const STORAGE_KEY = 'lr.theme'

export type Theme = 'light' | 'dark'

function initial(): Theme {
  const saved = localStorage.getItem(STORAGE_KEY)
  if (saved === 'light' || saved === 'dark') return saved
  // 首次访问且未保存选择:按系统颜色偏好
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

export const useThemeStore = defineStore('theme', () => {
  const theme = ref<Theme>(initial())

  function apply(t: Theme): void {
    document.documentElement.dataset.theme = t
  }
  apply(theme.value)

  watch(theme, (t) => {
    apply(t)
    localStorage.setItem(STORAGE_KEY, t)
  })

  function toggle(): void {
    theme.value = theme.value === 'dark' ? 'light' : 'dark'
  }

  return { theme, toggle }
})
