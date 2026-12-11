<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

const props = defineProps<{ from: string | null }>()
const emit = defineEmits<{ jump: [from: string]; latest: [] }>()

const { t } = useI18n()
const currentYear = new Date().getFullYear()
const years = computed(() => Array.from({ length: currentYear - 1999 }, (_, i) => currentYear - i))

const year = ref<number>(currentYear)
const month = ref<number | ''>('')

watch(
  () => props.from,
  (f) => {
    if (!f) return
    const [y, m] = f.split('-')
    year.value = Number(y)
    month.value = m ? Number(m) : ''
  },
  { immediate: true },
)

function go(): void {
  const mm = month.value === '' ? '' : `-${String(month.value).padStart(2, '0')}`
  emit('jump', `${year.value}${mm}`)
}
</script>

<template>
  <form class="flex flex-wrap items-center gap-token-2 text-sm" @submit.prevent="go">
    <label class="text-muted" for="jump-year">{{ t('timeline.jumpTo') }}</label>
    <select id="jump-year" v-model.number="year" class="rounded border border-border bg-surface px-2 py-1">
      <option v-for="y in years" :key="y" :value="y">{{ y }}</option>
    </select>
    <select
      v-model="month"
      :aria-label="t('timeline.month')"
      class="rounded border border-border bg-surface px-2 py-1"
    >
      <option value="">—</option>
      <option v-for="m in 12" :key="m" :value="m">{{ m }}</option>
    </select>
    <button type="submit" class="rounded border border-border px-3 py-1 hover:text-accent">
      {{ t('timeline.go') }}
    </button>
    <button
      v-if="from"
      type="button"
      class="rounded border border-border px-3 py-1 hover:text-accent"
      @click="emit('latest')"
    >
      {{ t('timeline.latest') }}
    </button>
  </form>
</template>
