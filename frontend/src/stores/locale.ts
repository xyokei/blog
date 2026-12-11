import { ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { i18n } from '@/i18n'
import type { Lang } from '@/api/types'

const STORAGE_KEY = 'lr.lang'

export const LANGS: Lang[] = ['zh', 'ja', 'en']

export function isLang(v: unknown): v is Lang {
  return v === 'zh' || v === 'ja' || v === 'en'
}

/** 已保存的偏好,否则按浏览器语言,最后回到中文。 */
export function preferredLang(): Lang {
  const saved = localStorage.getItem(STORAGE_KEY)
  if (isLang(saved)) return saved
  for (const l of navigator.languages ?? [navigator.language]) {
    const code = l.slice(0, 2).toLowerCase()
    if (isLang(code)) return code
  }
  return 'zh'
}

export const useLocaleStore = defineStore('locale', () => {
  const lang = ref<Lang>(preferredLang())

  function apply(l: Lang): void {
    i18n.global.locale.value = l
    document.documentElement.lang = l
  }
  apply(lang.value)

  watch(lang, (l) => {
    apply(l)
    localStorage.setItem(STORAGE_KEY, l)
  })

  function set(l: Lang): void {
    lang.value = l
  }

  return { lang, set }
})
