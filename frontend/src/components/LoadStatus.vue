<script setup lang="ts">
import { useI18n } from 'vue-i18n'

defineProps<{ loading: boolean; failed: boolean; ended: boolean; empty: boolean }>()
defineEmits<{ retry: [] }>()

const { t } = useI18n()
</script>

<template>
  <div class="py-token-4 text-center text-sm text-muted" aria-live="polite">
    <p v-if="loading">{{ t('timeline.loading') }}</p>
    <div v-else-if="failed" class="flex flex-col items-center gap-token-2">
      <p>{{ t('timeline.loadFailed') }}</p>
      <button
        type="button"
        class="rounded border border-border px-3 py-1 text-text hover:text-accent"
        @click="$emit('retry')"
      >
        {{ t('timeline.retry') }}
      </button>
    </div>
    <p v-else-if="ended && empty">{{ t('timeline.empty') }}</p>
    <p v-else-if="ended">{{ t('timeline.end') }}</p>
  </div>
</template>
