<script setup lang="ts">
/** 竖线上的一个节点:小圆点 + 日期(按精度显示)+ 卡片内容。 */
defineProps<{ date: string }>()
</script>

<template>
  <li class="relative pb-token-4 pl-token-4">
    <span class="absolute left-0 top-1.5 h-2.5 w-2.5 -translate-x-1/2 rounded-full bg-accent" aria-hidden="true"></span>
    <time class="mb-token-1 block text-xs text-muted">{{ date }}</time>
    <slot />
  </li>
</template>
