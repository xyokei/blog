<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'

defineProps<{ src: string; alt?: string }>()
const emit = defineEmits<{ close: [] }>()

const { t } = useI18n()

function onKey(e: KeyboardEvent): void {
  if (e.key === 'Escape') emit('close')
}

onMounted(() => document.addEventListener('keydown', onKey))
onBeforeUnmount(() => document.removeEventListener('keydown', onKey))
</script>

<template>
  <div
    class="fixed inset-0 z-50 flex items-center justify-center bg-bg p-token-3"
    role="dialog"
    aria-modal="true"
    @click.self="emit('close')"
  >
    <button
      type="button"
      class="absolute right-token-3 top-token-3 rounded border border-border bg-surface px-3 py-1 text-sm"
      @click="emit('close')"
    >
      {{ t('gallery.close') }}
    </button>
    <img :src="src" :alt="alt ?? ''" class="max-h-full max-w-full object-contain" />
  </div>
</template>
