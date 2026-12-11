<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { Lang } from '@/api/types'

defineProps<{ lang: Lang; langs: Lang[]; dark: boolean; loggedIn: boolean }>()
const emit = defineEmits<{ changeLang: [lang: Lang]; toggleTheme: []; logout: [] }>()

const { t } = useI18n()
</script>

<template>
  <header class="border-b border-border">
    <div class="mx-auto flex max-w-3xl flex-wrap items-center justify-between gap-token-2 px-token-3 py-token-2">
      <nav class="flex flex-wrap items-center gap-token-3 text-sm">
        <RouterLink :to="`/${lang}/`" class="font-semibold hover:text-accent">{{ t('app.name') }}</RouterLink>
        <RouterLink :to="`/${lang}/tags`" class="text-muted hover:text-accent">{{ t('nav.tags') }}</RouterLink>
        <RouterLink :to="`/${lang}/search`" class="text-muted hover:text-accent">{{ t('nav.search') }}</RouterLink>
      </nav>
      <div class="flex items-center gap-token-2 text-sm">
        <select
          :value="lang"
          class="rounded border border-border bg-surface px-1 py-0.5"
          aria-label="language"
          @change="emit('changeLang', ($event.target as HTMLSelectElement).value as Lang)"
        >
          <option v-for="l in langs" :key="l" :value="l">{{ t(`lang.${l}`) }}</option>
        </select>
        <button
          type="button"
          class="rounded border border-border px-2 py-0.5 hover:text-accent"
          :aria-label="dark ? t('theme.toLight') : t('theme.toDark')"
          @click="emit('toggleTheme')"
        >
          {{ dark ? '☀' : '☾' }}
        </button>
        <button v-if="loggedIn" type="button" class="text-muted hover:text-accent" @click="emit('logout')">
          {{ t('nav.logout') }}
        </button>
        <RouterLink v-else :to="`/${lang}/login`" class="text-muted hover:text-accent">{{ t('nav.login') }}</RouterLink>
      </div>
    </div>
  </header>
</template>
