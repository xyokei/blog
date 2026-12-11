<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import AppHeader from '@/components/AppHeader.vue'
import type { Lang } from '@/api/types'
import { useAuthStore } from '@/stores/auth'
import { LANGS, useLocaleStore } from '@/stores/locale'
import { useThemeStore } from '@/stores/theme'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const locale = useLocaleStore()
const theme = useThemeStore()

/** 切换语言时保持在同一页面,只替换 URL 中的语言段。 */
function changeLang(lang: Lang): void {
  locale.set(lang)
  if (route.params.lang) {
    router.push({ path: route.path.replace(/^\/(zh|ja|en)/, `/${lang}`), query: route.query })
  }
}

function logout(): void {
  auth.logout()
}
</script>

<template>
  <AppHeader
    :lang="locale.lang"
    :langs="LANGS"
    :dark="theme.theme === 'dark'"
    :logged-in="auth.isLoggedIn"
    @change-lang="changeLang"
    @toggle-theme="theme.toggle()"
    @logout="logout"
  />
  <main class="mx-auto max-w-3xl px-token-3 py-token-4">
    <RouterView />
  </main>
</template>
