<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ApiError } from '@/api/client'
import { fetchEntry } from '@/api/endpoints'
import type { EntryDetail, Lang } from '@/api/types'
import Lightbox from '@/components/Lightbox.vue'
import MarkdownView from '@/components/MarkdownView.vue'
import MediaGallery from '@/components/MediaGallery.vue'
import TagChip from '@/components/TagChip.vue'
import { renderMarkdown } from '@/composables/markdown'
import { useDocumentHead } from '@/composables/useDocumentHead'
import { useAuthStore } from '@/stores/auth'
import NotFoundView from './NotFoundView.vue'

const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const auth = useAuthStore()

const lang = computed(() => route.params.lang as Lang)
const slug = computed(() => route.params.slug as string)

const entry = ref<EntryDetail | null>(null)
const loading = ref(true)
const notFound = ref(false)
const failed = ref(false)
const lightbox = ref<string | null>(null)

let controller: AbortController | null = null

async function load(): Promise<void> {
  controller?.abort()
  controller = new AbortController()
  loading.value = true
  notFound.value = false
  failed.value = false
  try {
    entry.value = await fetchEntry(slug.value, lang.value, controller.signal)
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') return
    entry.value = null
    if (e instanceof ApiError && e.isNotFound) notFound.value = true
    else failed.value = true
  } finally {
    loading.value = false
  }
}

// 路由参数或登录状态变化时重新加载(登录后 members 内容才可见)
watch([lang, slug, () => auth.token], load, { immediate: true })

const html = computed(() =>
  entry.value?.body ? renderMarkdown(entry.value.body, { lang: entry.value.lang, media: entry.value.media }) : '',
)

// 画廊:正文没有引用到的媒体放在文末(cover/screenshot 已在页首展示)
const galleryMedia = computed(() => {
  const e = entry.value
  if (!e) return []
  const referenced = e.body ?? ''
  return e.media.filter((m) => m.role === 'item' && !referenced.includes(`media:${m.id}`))
})

useDocumentHead(() => ({
  title: entry.value ? `${entry.value.title} - ${t('app.name')}` : t('app.name'),
  hreflangs: (entry.value?.availableLanguages ?? []).map((l) => ({
    lang: l,
    href: `${window.location.origin}/${l}/posts/${slug.value}`,
  })),
}))

function goInternal(path: string): void {
  router.push(path)
}
</script>

<template>
  <NotFoundView v-if="notFound" />
  <p v-else-if="loading && !entry" class="py-token-4 text-center text-muted">{{ t('timeline.loading') }}</p>
  <div v-else-if="failed" class="py-token-4 text-center text-muted">
    <p>{{ t('error.generic') }}</p>
    <button type="button" class="mt-token-2 rounded border border-border px-3 py-1" @click="load">
      {{ t('timeline.retry') }}
    </button>
  </div>
  <article v-else-if="entry">
    <RouterLink :to="`/${lang}/`" class="text-sm text-muted hover:text-accent">← {{ t('entry.back') }}</RouterLink>

    <header class="mt-token-3">
      <p class="flex flex-wrap items-center gap-token-2 text-xs text-muted">
        <span>{{ t(`type.${entry.type}`) }}</span>
        <time>{{ entry.occurredAt }}</time>
        <span v-if="entry.status === 'draft'" class="rounded border border-border px-1">{{ t('entry.draft') }}</span>
        <span v-else-if="entry.visibility !== 'public'" class="rounded border border-border px-1">
          {{ t('entry.membersOnly') }}
        </span>
      </p>
      <h1 class="mt-1 text-2xl font-semibold">{{ entry.title }}</h1>
      <p v-if="entry.fallback" class="mt-token-2 rounded border border-border bg-surface px-token-2 py-1 text-sm text-muted">
        {{ t('entry.fallbackNotice') }}
      </p>
    </header>

    <img
      v-if="entry.cover && entry.cover.type === 'image'"
      :src="entry.cover.url"
      :alt="entry.title"
      class="mt-token-3 max-h-96 w-full cursor-zoom-in rounded object-cover"
      @click="lightbox = entry.cover?.url ?? null"
    />

    <div v-if="entry.demo" class="mt-token-3 rounded border border-border bg-surface p-token-3">
      <img
        v-if="entry.demo.screenshot"
        :src="entry.demo.screenshot.url"
        :alt="entry.title"
        class="mb-token-2 max-h-80 w-full rounded object-cover"
      />
      <a :href="entry.demo.url" target="_blank" rel="noopener noreferrer" class="text-accent">
        {{ t('entry.openDemo') }} ↗
      </a>
    </div>

    <MarkdownView
      v-if="html"
      class="mt-token-3 block"
      :html="html"
      @internal-link="goInternal"
      @image-click="lightbox = $event"
    />

    <MediaGallery v-if="galleryMedia.length" class="mt-token-4 block" :media="galleryMedia" @image-click="lightbox = $event" />

    <ul v-if="entry.tags.length" class="mt-token-4 flex flex-wrap gap-token-2">
      <li v-for="tag in entry.tags" :key="tag.key">
        <TagChip :label="tag.label" :to="`/${lang}/tags/${tag.key}`" />
      </li>
    </ul>

    <Lightbox v-if="lightbox" :src="lightbox" @close="lightbox = null" />
  </article>
</template>
