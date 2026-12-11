<script setup lang="ts">
/** 渲染已净化的 HTML。点击站内链接与图片以事件向上抛出,由页面处理(组件本身不依赖路由或接口)。 */
defineProps<{ html: string }>()
const emit = defineEmits<{ internalLink: [path: string]; imageClick: [src: string] }>()

function onClick(e: MouseEvent): void {
  const target = e.target as HTMLElement | null
  if (!target) return
  const anchor = target.closest('a[data-internal]')
  if (anchor instanceof HTMLAnchorElement) {
    e.preventDefault()
    emit('internalLink', anchor.getAttribute('href') ?? '/')
    return
  }
  if (target instanceof HTMLImageElement && target.dataset.lightbox) {
    emit('imageClick', target.src)
  }
}
</script>

<template>
  <!-- eslint-disable-next-line vue/no-v-html -->
  <div class="markdown" @click="onClick" v-html="html"></div>
</template>
