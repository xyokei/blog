<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { fetchTags } from '@/api/endpoints'
import type { Lang, TagItem } from '@/api/types'
import TagChip from '@/components/TagChip.vue'
import { useDocumentHead } from '@/composables/useDocumentHead'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const { t } = useI18n()
const auth = useAuthStore()

const lang = computed(() => route.params.lang as Lang)
const tags = ref<TagItem[]>([])
const loaded = ref(false)

watch(
  [lang, () => auth.token],
  async () => {
    try {
      tags.value = await fetchTags(lang.value)
    } catch {
      tags.value = []
    } finally {
      loaded.value = true
    }
  },
  { immediate: true },
)

useDocumentHead(() => ({ title: `${t('tags.title')} - ${t('app.name')}` }))
</script>

<template>
  <section>
    <h1 class="mb-token-3 text-xl font-semibold">{{ t('tags.title') }}</h1>
    <p v-if="loaded && tags.length === 0" class="text-muted">{{ t('tags.empty') }}</p>
    <ul class="flex flex-wrap gap-token-2">
      <li v-for="tag in tags" :key="tag.key" class="flex items-center gap-1">
        <TagChip :label="tag.label" :to="`/${lang}/tags/${tag.key}`" />
        <span class="text-xs text-muted">{{ t('tags.entries', { count: tag.count }) }}</span>
      </li>
    </ul>
  </section>
</template>
