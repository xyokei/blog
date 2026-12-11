<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { fetchEntries, fetchTags } from '@/api/endpoints'
import type { Lang } from '@/api/types'
import LoadStatus from '@/components/LoadStatus.vue'
import TimelineList from '@/components/TimelineList.vue'
import { useDocumentHead } from '@/composables/useDocumentHead'
import { useInfiniteScroll } from '@/composables/useInfiniteScroll'
import { usePagedList } from '@/composables/usePagedList'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const { t } = useI18n()
const auth = useAuthStore()

const lang = computed(() => route.params.lang as Lang)
const key = computed(() => route.params.key as string)
const label = ref<string>('')

const list = usePagedList((cursor, signal) =>
  fetchEntries({ lang: lang.value, tag: key.value, cursor, signal }),
)

watch(
  [lang, key, () => auth.token],
  async () => {
    label.value = key.value
    list.reset()
    try {
      const found = (await fetchTags(lang.value)).find((x) => x.key === key.value)
      if (found) label.value = found.label
    } catch {
      // 标题回退到 key
    }
  },
  { immediate: true },
)

const sentinel = ref<HTMLElement | null>(null)
useInfiniteScroll(sentinel, () => {
  if (list.loaded.value) list.loadMore()
})

useDocumentHead(() => ({ title: `${t('tags.tagTitle', { name: label.value })} - ${t('app.name')}` }))
</script>

<template>
  <section>
    <h1 class="mb-token-3 text-xl font-semibold">{{ t('tags.tagTitle', { name: label }) }}</h1>
    <TimelineList :entries="list.items.value" :lang="lang" />
    <div ref="sentinel"></div>
    <LoadStatus
      :loading="list.loading.value"
      :failed="list.failed.value"
      :ended="list.ended.value"
      :empty="list.items.value.length === 0"
      @retry="list.retry()"
    />
  </section>
</template>
