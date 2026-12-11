import { onBeforeUnmount, onMounted, type Ref } from 'vue'

/** 哨兵元素接近视口时调用 onVisible。 */
export function useInfiniteScroll(sentinel: Ref<HTMLElement | null>, onVisible: () => void, margin = '400px') {
  let observer: IntersectionObserver | null = null

  onMounted(() => {
    if (!sentinel.value || typeof IntersectionObserver === 'undefined') return
    observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((e) => e.isIntersecting)) onVisible()
      },
      { rootMargin: margin },
    )
    observer.observe(sentinel.value)
  })

  onBeforeUnmount(() => observer?.disconnect())
}
