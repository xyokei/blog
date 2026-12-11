<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { useLocaleStore } from '@/stores/locale'

const { t } = useI18n()
const locale = useLocaleStore()
</script>

<template>
  <section class="py-token-4 text-center">
    <h1 class="text-2xl font-semibold">{{ t('notFound.title') }}</h1>
    <p class="mt-token-2 text-muted">{{ t('notFound.text') }}</p>
    <RouterLink :to="`/${locale.lang}/`" class="mt-token-3 inline-block text-accent">{{ t('notFound.back') }}</RouterLink>
  </section>
</template>
