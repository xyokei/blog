<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { MediaView } from '@/api/types'

defineProps<{ media: MediaView[] }>()
const emit = defineEmits<{ imageClick: [src: string] }>()

const { t } = useI18n()
</script>

<template>
  <ul class="grid grid-cols-2 gap-token-2 md:grid-cols-3">
    <li v-for="m in media" :key="m.id" class="overflow-hidden rounded border border-border bg-surface">
      <video v-if="m.type === 'video'" :src="m.url" controls preload="metadata" class="h-full w-full"></video>
      <button v-else type="button" class="block w-full" :aria-label="t('gallery.open')" @click="emit('imageClick', m.url)">
        <img :src="m.url" :alt="m.caption ?? ''" loading="lazy" class="aspect-square w-full object-cover" />
      </button>
      <p v-if="m.caption" class="px-token-2 py-1 text-xs text-muted">{{ m.caption }}</p>
    </li>
  </ul>
</template>
