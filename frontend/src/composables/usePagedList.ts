import { ref, type Ref } from 'vue'
import type { PageResponse } from '@/api/types'

/**
 * 游标分页列表。已加载的内容在失败时保留;重试只重发失败的那一批(游标不前进);
 * 同一时刻只有一个请求在途,所以不会重复请求已成功的批次。
 * 换查询条件时调用 reset(),旧请求的结果会被丢弃。
 */
export function usePagedList<T>(fetchPage: (cursor: string | null, signal: AbortSignal) => Promise<PageResponse<T>>) {
  const items = ref<T[]>([]) as Ref<T[]>
  const nextCursor = ref<string | null>(null)
  const loading = ref(false)
  const failed = ref(false)
  const ended = ref(false)
  /** 至少完成过一次加载(用来区分"还没加载"和"加载后为空") */
  const loaded = ref(false)

  let generation = 0
  let controller: AbortController | null = null

  async function loadMore(): Promise<void> {
    if (loading.value || ended.value) return
    const myGeneration = generation
    controller = new AbortController()
    loading.value = true
    failed.value = false
    try {
      const page = await fetchPage(nextCursor.value, controller.signal)
      if (myGeneration !== generation) return
      items.value = [...items.value, ...page.items]
      nextCursor.value = page.nextCursor
      ended.value = page.nextCursor === null
      loaded.value = true
    } catch (e) {
      if (myGeneration !== generation) return
      if (e instanceof DOMException && e.name === 'AbortError') return
      failed.value = true
    } finally {
      if (myGeneration === generation) loading.value = false
    }
  }

  function retry(): Promise<void> {
    return loadMore()
  }

  /** 丢弃全部状态和在途请求,然后从头加载。 */
  function reset(): Promise<void> {
    generation++
    controller?.abort()
    items.value = []
    nextCursor.value = null
    loading.value = false
    failed.value = false
    ended.value = false
    loaded.value = false
    return loadMore()
  }

  return { items, loading, failed, ended, loaded, loadMore, retry, reset }
}
