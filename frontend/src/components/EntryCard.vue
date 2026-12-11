<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { EntrySummary, Lang } from '@/api/types'
import TagChip from './TagChip.vue'

const props = defineProps<{ entry: EntrySummary; lang: Lang }>()

const { t } = useI18n()
const to = computed(() => `/${props.lang}/posts/${props.entry.slug}`)
</script>

<template>
  <article class="rounded border border-border bg-surface p-token-3">
    <header class="mb-token-2 flex flex-wrap items-center gap-token-2 text-xs text-muted">
      <span>{{ t(`type.${entry.type}`) }}</span>
      <span v-if="entry.status === 'draft'" class="rounded border border-border px-1">{{ t('entry.draft') }}</span>
      <span v-else-if="entry.visibility !== 'public'" class="rounded border border-border px-1">
        {{ t('entry.membersOnly') }}
      </span>
    </header>

    <!-- milestone:标题居中突出,不展示摘要 -->
    <template v-if="entry.type === 'milestone'">
      <h2 class="text-center text-xl font-semibold">
        <RouterLink :to="to" class="hover:text-accent">{{ entry.title }}</RouterLink>
      </h2>
    </template>

    <!-- note:短笔记,直接展示摘要,标题弱化 -->
    <template v-else-if="entry.type === 'note'">
      <p v-if="entry.summary" class="whitespace-pre-line">{{ entry.summary }}</p>
      <RouterLink :to="to" class="text-sm text-muted hover:text-accent">{{ entry.title }}</RouterLink>
    </template>

    <!-- gallery:封面大图 -->
    <template v-else-if="entry.type === 'gallery'">
      <RouterLink v-if="entry.cover" :to="to" class="mb-token-2 block overflow-hidden rounded">
        <img :src="entry.cover.url" :alt="entry.title" loading="lazy" class="max-h-80 w-full object-cover" />
      </RouterLink>
      <h2 class="text-lg font-semibold">
        <RouterLink :to="to" class="hover:text-accent">{{ entry.title }}</RouterLink>
      </h2>
      <p v-if="entry.summary" class="mt-1 text-sm text-muted">{{ entry.summary }}</p>
    </template>

    <!-- demo:标题、描述、可选截图和外链 -->
    <template v-else-if="entry.type === 'demo'">
      <img v-if="entry.cover" :src="entry.cover.url" :alt="entry.title" loading="lazy" class="mb-token-2 max-h-60 w-full rounded object-cover" />
      <h2 class="text-lg font-semibold">
        <RouterLink :to="to" class="hover:text-accent">{{ entry.title }}</RouterLink>
      </h2>
      <p v-if="entry.summary" class="mt-1 text-sm text-muted">{{ entry.summary }}</p>
      <a
        v-if="entry.demoUrl"
        :href="entry.demoUrl"
        target="_blank"
        rel="noopener noreferrer"
        class="mt-token-2 inline-block text-sm text-accent"
      >
        {{ t('entry.openDemo') }} ↗
      </a>
    </template>

    <!-- article(默认) -->
    <template v-else>
      <h2 class="text-lg font-semibold">
        <RouterLink :to="to" class="hover:text-accent">{{ entry.title }}</RouterLink>
      </h2>
      <p v-if="entry.summary" class="mt-1 text-sm text-muted">{{ entry.summary }}</p>
    </template>

    <p v-if="entry.fallback" class="mt-token-2 text-xs text-muted">{{ t('entry.fallbackNotice') }}</p>
    <ul v-if="entry.tags.length" class="mt-token-2 flex flex-wrap gap-token-1">
      <li v-for="tag in entry.tags" :key="tag.key">
        <TagChip :label="tag.label" :to="`/${lang}/tags/${tag.key}`" />
      </li>
    </ul>
  </article>
</template>
