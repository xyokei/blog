import { onBeforeUnmount, watchEffect } from 'vue'
import type { Lang } from '@/api/types'

/** 设置页面标题,并为每个已存在的语言版本输出 hreflang 链接。 */
export function useDocumentHead(source: () => { title: string; hreflangs?: { lang: Lang; href: string }[] }) {
  const created: HTMLLinkElement[] = []

  function clearLinks(): void {
    created.splice(0).forEach((el) => el.remove())
  }

  watchEffect(() => {
    const { title, hreflangs } = source()
    document.title = title
    clearLinks()
    for (const h of hreflangs ?? []) {
      const link = document.createElement('link')
      link.rel = 'alternate'
      link.hreflang = h.lang
      link.href = h.href
      document.head.appendChild(link)
      created.push(link)
    }
  })

  onBeforeUnmount(clearLinks)
}
