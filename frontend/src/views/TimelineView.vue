<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { fetchTimeline } from '@/api/endpoints'
import type { Lang } from '@/api/types'
import DateJump from '@/components/DateJump.vue'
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
const from = computed(() => (typeof route.query.from === 'string' ? route.query.from : null))

const list = usePagedList((cursor, signal) =>
  fetchTimeline({ lang: lang.value, from: from.value, cursor, signal }),
)

// 语言、起始日期或登录状态变化时:丢弃旧游标和已加载内容,从头请求
watch([lang, from, () => auth.token], () => list.reset(), { immediate: true })

const sentinel = ref<HTMLElement | null>(null)
useInfiniteScroll(sentinel, () => {
  if (list.loaded.value) list.loadMore()
})

useDocumentHead(() => ({ title: t('app.name') }))

function jump(target: string): void {
  router.push({ query: { from: target } })
}
function latest(): void {
  router.push({ query: {} })
}
</script>

<template>
  <section>
    <div class="mb-token-3">
      <DateJump :from="from" @jump="jump" @latest="latest" />
    </div>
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
