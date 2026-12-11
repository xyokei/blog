<script setup lang="ts">
import type { EntrySummary, Lang } from '@/api/types'
import EntryCard from './EntryCard.vue'
import TimelineNode from './TimelineNode.vue'

defineProps<{ entries: EntrySummary[]; lang: Lang }>()
</script>

<template>
  <!-- 极简竖线时间线:左侧一条细线,每个 Entry 一个圆点;不按年月分组 -->
  <ol class="ml-1 border-l border-border">
    <TimelineNode v-for="e in entries" :key="e.slug" :date="e.occurredAt">
      <EntryCard :entry="e" :lang="lang" />
    </TimelineNode>
  </ol>
</template>
