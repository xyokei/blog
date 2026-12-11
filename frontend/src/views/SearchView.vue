<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { searchEntries } from '@/api/endpoints'
import type { Lang } from '@/api/types'
import LoadStatus from '@/components/LoadStatus.vue'
import TimelineList from '@/components/TimelineList.vue'
import { useDocumentHead } from '@/composables/useDocumentHead'
import { useInfiniteScroll } from '@/composables/useInfiniteScroll'
import { usePagedList } from '@/composables/usePagedList'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const auth = useAuthStore()

const lang = computed(() => route.params.lang as Lang)
const q = computed(() => (typeof route.query.q === 'string' ? route.query.q.trim() : ''))
const input = ref(q.value)

const list = usePagedList((cursor, signal) =>
  searchEntries({ q: q.value, lang: lang.value, cursor, signal }),
)

watch(
  [lang, q, () => auth.token],
  () => {
    input.value = q.value
    // 关键词为空时后端返回 400,所以不发请求
    if (q.value) list.reset()
  },
  { immediate: true },
)

const sentinel = ref<HTMLElement | null>(null)
useInfiniteScroll(sentinel, () => {
  if (q.value && list.loaded.value) list.loadMore()
})

useDocumentHead(() => ({ title: `${t('nav.search')} - ${t('app.name')}` }))

function submit(): void {
  router.push({ query: input.value.trim() ? { q: input.value.trim() } : {} })
}
</script>

<template>
  <section>
    <form class="mb-token-3 flex gap-token-2" role="search" @submit.prevent="submit">
      <input
        v-model="input"
        type="search"
        maxlength="100"
        :placeholder="t('search.placeholder')"
        class="min-w-0 flex-1 rounded border border-border bg-surface px-token-2 py-1"
      />
      <button type="submit" class="rounded border border-border px-3 py-1 hover:text-accent">
        {{ t('search.button') }}
      </button>
    </form>

    <p v-if="!q" class="text-muted">{{ t('search.hint') }}</p>
    <template v-else>
      <TimelineList :entries="list.items.value" :lang="lang" />
      <div ref="sentinel"></div>
      <LoadStatus
        :loading="list.loading.value"
        :failed="list.failed.value"
        :ended="list.ended.value"
        :empty="list.items.value.length === 0"
        @retry="list.retry()"
      />
    </template>
  </section>
</template>
