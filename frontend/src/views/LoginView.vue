<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ApiError } from '@/api/client'
import type { Lang } from '@/api/types'
import { useDocumentHead } from '@/composables/useDocumentHead'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const auth = useAuthStore()

const lang = computed(() => route.params.lang as Lang)
const username = ref('')
const password = ref('')
const submitting = ref(false)
const message = ref<string | null>(null)

useDocumentHead(() => ({ title: `${t('login.title')} - ${t('app.name')}` }))

function messageFor(e: unknown): string {
  if (!(e instanceof ApiError)) return t('login.network')
  if (e.status === 401) return t('login.failed')
  if (e.status === 403) return t('login.httpsRequired')
  if (e.status === 429) return t('login.rateLimited')
  if (e.status === 0) return t('login.network')
  return t('error.generic')
}

async function submit(): Promise<void> {
  submitting.value = true
  message.value = null
  try {
    await auth.login(username.value.trim(), password.value)
    password.value = ''
    await router.push(`/${lang.value}/`)
  } catch (e) {
    message.value = messageFor(e)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <section class="mx-auto max-w-sm">
    <h1 class="mb-token-3 text-xl font-semibold">{{ t('login.title') }}</h1>
    <form class="flex flex-col gap-token-3" @submit.prevent="submit">
      <label class="flex flex-col gap-1 text-sm">
        {{ t('login.username') }}
        <input
          v-model="username"
          type="text"
          autocomplete="username"
          required
          class="rounded border border-border bg-surface px-token-2 py-1"
        />
      </label>
      <label class="flex flex-col gap-1 text-sm">
        {{ t('login.password') }}
        <input
          v-model="password"
          type="password"
          autocomplete="current-password"
          required
          class="rounded border border-border bg-surface px-token-2 py-1"
        />
      </label>
      <p v-if="message" class="text-sm text-accent" role="alert">{{ message }}</p>
      <button
        type="submit"
        :disabled="submitting"
        class="rounded border border-border px-3 py-1 hover:text-accent disabled:opacity-50"
      >
        {{ t('login.submit') }}
      </button>
    </form>
  </section>
</template>
