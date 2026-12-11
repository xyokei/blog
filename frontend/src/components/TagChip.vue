<script setup lang="ts">
defineProps<{ label: string; to?: string }>()
</script>

<template>
  <component
    :is="to ? 'RouterLink' : 'span'"
    :to="to"
    class="inline-block rounded border border-border px-2 py-0.5 text-xs text-muted hover:text-accent"
  >
    {{ label }}
  </component>
</template>
