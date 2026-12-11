import DOMPurify from 'dompurify'
import hljs from 'highlight.js/lib/core'
import bash from 'highlight.js/lib/languages/bash'
import css from 'highlight.js/lib/languages/css'
import java from 'highlight.js/lib/languages/java'
import javascript from 'highlight.js/lib/languages/javascript'
import json from 'highlight.js/lib/languages/json'
import python from 'highlight.js/lib/languages/python'
import sql from 'highlight.js/lib/languages/sql'
import typescript from 'highlight.js/lib/languages/typescript'
import xml from 'highlight.js/lib/languages/xml'
import yaml from 'highlight.js/lib/languages/yaml'
import MarkdownIt from 'markdown-it'
import type { Lang, MediaView } from '@/api/types'

// 按需注册语言,避免把整个 highlight.js 打进包里
hljs.registerLanguage('bash', bash)
hljs.registerLanguage('css', css)
hljs.registerLanguage('java', java)
hljs.registerLanguage('javascript', javascript)
hljs.registerLanguage('json', json)
hljs.registerLanguage('python', python)
hljs.registerLanguage('sql', sql)
hljs.registerLanguage('typescript', typescript)
hljs.registerLanguage('xml', xml)
hljs.registerLanguage('yaml', yaml)
hljs.registerAliases(['sh', 'shell', 'zsh'], { languageName: 'bash' })
hljs.registerAliases(['js'], { languageName: 'javascript' })
hljs.registerAliases(['ts'], { languageName: 'typescript' })
hljs.registerAliases(['html'], { languageName: 'xml' })
hljs.registerAliases(['yml'], { languageName: 'yaml' })

export interface RenderContext {
  lang: Lang
  media: MediaView[]
}

const MEDIA_PREFIX = 'media:'
const ENTRY_PREFIX = 'entry:'

/** html: false,正文中的原始 HTML 一律按文本处理。 */
function createRenderer(ctx: RenderContext): MarkdownIt {
  const md = new MarkdownIt({
    html: false,
    linkify: true,
    breaks: false,
    highlight(code, language) {
      if (language && hljs.getLanguage(language)) {
        return hljs.highlight(code, { language, ignoreIllegals: true }).value
      }
      return '' // 交给 markdown-it 转义
    },
  })

  const mediaById = new Map(ctx.media.map((m) => [m.id, m]))

  // media:<ULID> -> 媒体 URL;视频渲染为原生 <video>
  md.renderer.rules.image = (tokens, idx, options, _env, self) => {
    const token = tokens[idx]
    const src = token.attrGet('src') ?? ''
    if (src.startsWith(MEDIA_PREFIX)) {
      const media = mediaById.get(src.slice(MEDIA_PREFIX.length))
      if (!media) return ''
      if (media.type === 'video') {
        return `<video controls preload="metadata" src="${md.utils.escapeHtml(media.url)}"></video>`
      }
      token.attrSet('src', media.url)
      token.attrSet('data-lightbox', '1')
    }
    token.attrSet('alt', self.renderInlineAsText(token.children ?? [], options, _env))
    token.attrSet('loading', 'lazy')
    return self.renderToken(tokens, idx, options)
  }

  const defaultLinkOpen =
    md.renderer.rules.link_open ?? ((tokens, idx, options, _env, self) => self.renderToken(tokens, idx, options))

  // entry:<slug> -> 站内链接;外链在新标签页打开并带 noopener noreferrer
  md.renderer.rules.link_open = (tokens, idx, options, env, self) => {
    const token = tokens[idx]
    const href = token.attrGet('href') ?? ''
    if (href.startsWith(ENTRY_PREFIX)) {
      token.attrSet('href', `/${ctx.lang}/posts/${href.slice(ENTRY_PREFIX.length)}`)
      token.attrSet('data-internal', '1')
    } else if (/^https?:\/\//i.test(href)) {
      token.attrSet('target', '_blank')
      token.attrSet('rel', 'noopener noreferrer')
    }
    return defaultLinkOpen(tokens, idx, options, env, self)
  }

  return md
}

/** Markdown -> 已净化的 HTML。净化后才能交给 v-html。 */
export function renderMarkdown(body: string, ctx: RenderContext): string {
  const html = createRenderer(ctx).render(body)
  return DOMPurify.sanitize(html, {
    ADD_ATTR: ['target', 'data-internal', 'data-lightbox'],
  })
}
