import { createRouter, createWebHistory } from 'vue-router'
import { preferredLang, useLocaleStore, isLang } from '@/stores/locale'

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    // 根路径按保存的偏好或浏览器语言重定向
    { path: '/', redirect: () => `/${preferredLang()}/` },
    // lang 只匹配 zh|ja|en,其余路径落到兜底的"未找到"页(Req 9.10)
    { path: '/:lang(zh|ja|en)/', component: () => import('@/views/TimelineView.vue') },
    { path: '/:lang(zh|ja|en)/posts/:slug', component: () => import('@/views/EntryView.vue') },
    { path: '/:lang(zh|ja|en)/tags', component: () => import('@/views/TagsView.vue') },
    { path: '/:lang(zh|ja|en)/tags/:key', component: () => import('@/views/TagEntriesView.vue') },
    { path: '/:lang(zh|ja|en)/search', component: () => import('@/views/SearchView.vue') },
    { path: '/:lang(zh|ja|en)/login', component: () => import('@/views/LoginView.vue') },
    { path: '/:pathMatch(.*)*', component: () => import('@/views/NotFoundView.vue') },
  ],
  scrollBehavior: (_to, _from, saved) => saved ?? { top: 0 },
})

// 页面语言跟随 URL
router.afterEach((to) => {
  const lang = to.params.lang
  if (isLang(lang)) {
    const locale = useLocaleStore()
    if (locale.lang !== lang) locale.set(lang)
  }
})
