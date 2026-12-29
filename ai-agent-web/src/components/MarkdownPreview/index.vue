<template>
  <div class="markdown-preview-root">
    <div
      ref="container"
      class="markdown-preview vditor-reset markdown-body"
    ></div>
  </div>
</template>

<script>
import Vditor from 'vditor/dist/method.min'
import 'vditor/dist/css/content-theme/light.css'
import * as echarts from 'echarts'
import 'echarts/theme/dark'
import VChart from '@visactor/vchart'
import { preprocessTableSeparator, preprocessMermaid, preprocessIncompleteMermaidForStreaming, preprocessIncompleteEchartsForStreaming, preprocessIncompleteChartDataForStreaming, preprocessChartDataTags, preprocessIncompleteVchartForStreaming, preprocessFeishuVchartTags, preprocessLlmMarkdownLayout, preprocessGluedGfmTableRows, preprocessGluedAtxHeadingAfterTableRow, preprocessLlmReportGluedMarkdown, preprocessSqlAgentBrokenTableRows, mergeSplitGfmTableHeaderLines, repairGfmTableRowTrailingPipe, preprocessGluedFenceLangCommands, repairMisalignedPipeTableSeparators, normalizePseudoPathFencedCodeBlocks, stripOrphanTrailingCodeFenceLine, balanceTrailingFencedCodeBlocks, replaceReferencesInHtml, removeRefListFromMarkdown, stripBrokenReference, extractMermaidCodeBlocks, extractEchartsCodeBlocks, extractVchartCodeBlocks, parseEchartsOption, parseVchartSpec, getMarkdownCodeBlockLang, isLikelyEchartsOption, isLikelyVchartSpec, preprocessMarkdownImageUrls, isLikelyImageUrl, normalizeUrlForCompare } from '@/utils/markdownPreview'

const MIN_ZOOM = 0.5
const ZOOM_STEP = 0.5

function escapeHtmlForCode (text) {
  if (!text || typeof text !== 'string') return ''
  const div = document.createElement('div')
  div.textContent = text
  return div.innerHTML
}

export default {
  name: 'MarkdownPreview',
  props: {
    content: {
      type: String,
      default: ''
    },
    references: {
      type: Array,
      default: () => []
    },
    /**
     * 为 true 时保留 Markdown 中的「参考来源」列表并参与渲染（批量评测评分回显等）。
     * 默认 false：与聊天页一致，正文中剥离后由外部卡片展示。
     */
    preserveReferenceSection: {
      type: Boolean,
      default: false
    },
    /** 流式渲染时显示「图片绘制中」占位，渲染完再显示；会话回显时直接显示 */
    mermaidLazyMode: {
      type: String,
      default: 'echo' // 'streaming' | 'echo'
    },
    /**
     * 是否启用 preprocessLlmMarkdownLayout（中文黏连标题/列表等启发式）。
     * 与智能体聊天一致默认开启；若某场景正文极规整且出现误伤可关。
     */
    llmLayoutFix: {
      type: Boolean,
      default: true
    },
    /**
     * ECharts 图表主题：light 亮色 / dark 暗色 / auto 跟随系统 prefers-color-scheme。
     * 图表工具栏可单独切换亮/暗（仅当前图表）。
     */
    echartsTheme: {
      type: String,
      default: 'light'
    },
    /**
     * 为 true 时跳过 Vditor 重渲（用户上滑读历史时）。
     * 文本仍由父组件更新；恢复 false 或流结束时再补一次完整渲染。
     */
    pauseHeavyRender: {
      type: Boolean,
      default: false
    },
    /** 流式两次 Vditor 排版的最短间隔(ms)；思考区可传更大值以减轻卡顿 */
    streamThrottleMs: {
      type: Number,
      default: 80
    }
  },
  data () {
    return {
      renderTimer: null,
      /** 流式：尾部节流计时器（与 debounce 不同，高速更新时仍可稳定按间隔绘制，减小长帧卡顿） */
      streamThrottleTimer: null,
      renderId: 0
    }
  },
  watch: {
    pauseHeavyRender (paused) {
      if (paused) {
        if (this.streamThrottleTimer) {
          clearTimeout(this.streamThrottleTimer)
          this.streamThrottleTimer = null
        }
        if (this.renderTimer) {
          clearTimeout(this.renderTimer)
          this.renderTimer = null
        }
        return
      }
      if (this.content === this._lastRenderedContent) return
      if (this.mermaidLazyMode === 'streaming') {
        this.scheduleStreamingThrottleRender()
      } else {
        this.render()
      }
    },
    content: {
      handler (newVal) {
        if (newVal === this._lastRenderedContent) return
        if (this.pauseHeavyRender) return
        if (this.mermaidLazyMode === 'streaming') {
          this.scheduleStreamingThrottleRender()
          return
        }
        if (this.streamThrottleTimer) {
          clearTimeout(this.streamThrottleTimer)
          this.streamThrottleTimer = null
        }
        if (this.renderTimer) {
          clearTimeout(this.renderTimer)
          this.renderTimer = null
        }
        this.renderTimer = setTimeout(() => {
          this.renderTimer = null
          if (this.pauseHeavyRender) return
          if (this.content === this._lastRenderedContent) return
          this.render()
        }, 50)
      },
      immediate: true
    },
    references: {
      handler (newVal) {
        const refStr = JSON.stringify(newVal || [])
        if (refStr === this._lastReferencesStr) return
        this._lastReferencesStr = refStr
        if (this.pauseHeavyRender) return
        if (this.mermaidLazyMode === 'streaming') {
          this.scheduleStreamingThrottleRender()
          return
        }
        if (this.renderTimer) {
          clearTimeout(this.renderTimer)
          this.renderTimer = null
        }
        this.renderTimer = setTimeout(() => {
          this.renderTimer = null
          if (this.pauseHeavyRender) return
          this.render()
        }, 50)
      },
      deep: true
    },
    preserveReferenceSection () {
      if (this.renderTimer) {
        clearTimeout(this.renderTimer)
        this.renderTimer = null
      }
      if (this.streamThrottleTimer) {
        clearTimeout(this.streamThrottleTimer)
        this.streamThrottleTimer = null
      }
      this.renderTimer = setTimeout(() => {
        this.renderTimer = null
        this.render()
      }, 50)
    },
    echartsTheme () {
      if (this.renderTimer) {
        clearTimeout(this.renderTimer)
        this.renderTimer = null
      }
      this.renderTimer = setTimeout(() => {
        this.renderTimer = null
        this.render()
      }, 50)
    }
  },
  mounted () {
    this.render()
  },
  beforeDestroy () {
    this._disconnectMediaResizeObservers()
    if (this.renderTimer) {
      clearTimeout(this.renderTimer)
      this.renderTimer = null
    }
    if (this.streamThrottleTimer) {
      clearTimeout(this.streamThrottleTimer)
      this.streamThrottleTimer = null
    }
    this.abortRender = true
    this.disposeEchartsInstances()
    this.disposeVchartInstances()
  },
  methods: {
    /** @returns {'light'|'dark'} */
    resolveEchartsThemePreference () {
      const t = (this.echartsTheme || 'light').toLowerCase()
      if (t === 'dark') return 'dark'
      if (t === 'auto' && typeof window !== 'undefined' && window.matchMedia) {
        return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
      }
      return 'light'
    },
    echartsInitThemeName (mode) {
      return mode === 'dark' ? 'dark' : undefined
    },
    applyEchartsDiagramTheme (wrap, chartHost, mode) {
      if (!wrap) return
      wrap.classList.toggle('is-dark', mode === 'dark')
      if (chartHost) {
        chartHost.style.background = mode === 'dark' ? '#1e1e1e' : '#ffffff'
      }
    },
    initEchartsChart (host, mode, option) {
      const chart = echarts.init(host, this.echartsInitThemeName(mode))
      chart.setOption(option, { notMerge: true })
      return chart
    },
    /** 流式正文：用固定最小间隔调度 Vditor，避免 debounce 被 SSE 持续打断而合并成「一次巨型重绘」 */
    scheduleStreamingThrottleRender () {
      if (this.pauseHeavyRender) return
      if (this.streamThrottleTimer) {
        clearTimeout(this.streamThrottleTimer)
        this.streamThrottleTimer = null
      }
      const gap = Math.max(48, Number(this.streamThrottleMs) || 80)
      const now =
        typeof performance !== 'undefined' && typeof performance.now === 'function'
          ? performance.now()
          : Date.now()
      const last =
        typeof this._streamLastVditorPaint === 'number' && this._streamLastVditorPaint > 0
          ? this._streamLastVditorPaint
          : 0
      const elapsed = last === 0 ? gap : now - last
      const wait = elapsed >= gap ? 0 : gap - elapsed

      const run = () => {
        this.streamThrottleTimer = null
        if (this.pauseHeavyRender) return
        this._streamLastVditorPaint =
          typeof performance !== 'undefined' && typeof performance.now === 'function'
            ? performance.now()
            : Date.now()
        if (this.content === this._lastRenderedContent) return
        this.render()
      }
      if (wait === 0 && last === 0) {
        run()
        return
      }
      this.streamThrottleTimer = setTimeout(run, wait === 0 && last !== 0 ? 0 : wait)
    },
    async render () {
      if (this.pauseHeavyRender) return
      const content = this.content
      const container = this.$refs.container
      if (!container) return
      if (!content || !content.trim()) {
        container.innerHTML = ''
        this._disconnectMediaResizeObservers()
        return
      }
      this.renderId += 1
      const currentRenderId = this.renderId
      this.abortRender = false
      this.disposeEchartsInstances()
      this.disposeVchartInstances()
      this._disconnectMediaResizeObservers()
      const refs = this.references || []
      this._lastRenderedContent = content
      this._lastReferencesStr = JSON.stringify(refs)
      let md = content
      if (!this.preserveReferenceSection) {
        md = removeRefListFromMarkdown(md)
        md = stripBrokenReference(md)
      }
      // <chart-data> 须在布局启发式之前转成 echarts 围栏，否则标题同行粘连时
      // 「中文-中文」会被拆成列表，JSON 损坏后图表无法渲染。
      if (this.mermaidLazyMode === 'streaming') {
        md = preprocessIncompleteChartDataForStreaming(md)
        md = preprocessIncompleteVchartForStreaming(md)
      }
      md = preprocessChartDataTags(md)
      md = preprocessFeishuVchartTags(md)
      md = preprocessGluedFenceLangCommands(md)
      md = preprocessLlmReportGluedMarkdown(md)
      md = repairGfmTableRowTrailingPipe(md)
      md = mergeSplitGfmTableHeaderLines(md)
      md = preprocessSqlAgentBrokenTableRows(md)
      md = preprocessGluedAtxHeadingAfterTableRow(md)
      md = preprocessGluedGfmTableRows(md)
      md = preprocessTableSeparator(md)
      if (this.llmLayoutFix) {
        md = preprocessLlmMarkdownLayout(md)
      }
      md = repairMisalignedPipeTableSeparators(md)
      md = normalizePseudoPathFencedCodeBlocks(md)
      md = stripOrphanTrailingCodeFenceLine(md)
      md = balanceTrailingFencedCodeBlocks(md)
      if (this.mermaidLazyMode === 'streaming') {
        md = preprocessIncompleteMermaidForStreaming(md)
        md = preprocessIncompleteEchartsForStreaming(md)
      }
      md = preprocessMermaid(md)
      md = preprocessMarkdownImageUrls(md)
      const mermaidCodes = extractMermaidCodeBlocks(md)
      const echartsCodes = extractEchartsCodeBlocks(md)
      const vchartCodes = extractVchartCodeBlocks(md)
      const self = this
      try {
        await Vditor.preview(container, md, {
          mode: 'light',
          lang: 'zh_CN',
          hljs: {
            enable: true,
            style: 'github',
            lineNumber: false
          },
          transform (html) {
            if (self.renderId !== currentRenderId) return html
            return replaceReferencesInHtml(html, refs, {
              preserveRefList: self.preserveReferenceSection
            })
          },
          after () {
            if (self.renderId !== currentRenderId) return
            // 临时调试：抓 Vditor 渲染后 mermaid 块的实际 DOM 结构
            if (self.mermaidLazyMode === 'streaming') {
              const all = container.querySelectorAll('[class*="mermaid"], [class*="flowchart"], code.language-mermaid, pre.language-mermaid')
              all.forEach((el, i) => {
                if (i < 3) console.log('[MERMAID_DOM]', el.tagName, el.className, 'hasSvg=', !!el.querySelector('svg'), 'text=', (el.textContent || '').slice(0, 60))
              })
            }
            self.replaceMermaidErrorUI(container, self.mermaidLazyMode === 'streaming')
            // 先渲染 ECharts（避免 wrapCodeBlocks 把仅 pre 带 language-echarts 的块包进代码工具栏）
            self.scheduleEchartsWrap(container, echartsCodes, self.mermaidLazyMode)
            self.scheduleVchartWrap(container, vchartCodes, self.mermaidLazyMode)
            // 视频/网页媒体：流式阶段先不挂载，避免半截 URL 反复创建播放器
            self.renderMarkdownMedia(container, self.mermaidLazyMode === 'streaming')
            // 流式阶段跳过代码块 Toolbar 包裹（createElement DOM 很贵）；流结束时 key 会从 streaming→echo 并重渲染一次
            if (self.mermaidLazyMode !== 'streaming') {
              self.wrapCodeBlocks(container)
            }
            self.convertImageLinksToImages(container)
            self.repairOrphanImageUrlParagraphs(container)
            self.repairStrayBangBeforeImages(container)
            self.enhanceExternalLinks(container)
            self.layoutMarkdownImages(container)
            self.enhanceMarkdownImages(container)
            self.attachReferenceClickListeners(container)
            self.$emit('rendered')
            self.scheduleMermaidWrap(container, mermaidCodes, self.mermaidLazyMode)
          }
        })
      } catch (e) {
        console.error('MarkdownPreview render error', e)
        container.innerHTML = ''
        container.textContent = content
      }
    },
    /**
     * 视频/网页媒体渲染（第一阶段）：
     * - ```video / ```webpage / ```iframe 围栏；
     * - 独立一行的 mp4/webm/ogg URL；
     * 流式阶段先跳过，结束后再挂载，避免半截 URL 反复创建。
     */
    renderMarkdownMedia (container, streaming) {
      if (!container || streaming) return
      const videoExt = /\.(mp4|webm|ogg)(?:[?#].*)?$/i
      const DESIGN_WIDTH = 1920
      const DESIGN_HEIGHT = 920
      const normalizeUrl = (raw) => {
        const url = String(raw || '').trim()
        if (!url || /^(javascript|data):/i.test(url)) return ''
        if (/^https?:\/\//i.test(url) || url.startsWith('//') || url.startsWith('/')) return url
        return ''
      }
      const firstUrl = (text) => {
        const raw = String(text || '').trim()
        const firstLine = raw.split(/\s+/).find(Boolean)
        const direct = normalizeUrl(firstLine)
        if (direct) return direct
        const match = raw.match(/(?:https?:\/\/|\/\/)[^\s<>"']+/i)
        return match ? normalizeUrl(match[0]) : ''
      }
      const sizeOf = (text) => {
        const raw = String(text || '')
        const widthMatch = raw.match(/(?:^|\s)width\s*=\s*(\d{2,5})/i)
        const heightMatch = raw.match(/(?:^|\s)height\s*=\s*(\d{2,5})/i)
        const width = widthMatch ? Number(widthMatch[1]) : DESIGN_WIDTH
        const height = heightMatch ? Number(heightMatch[1]) : DESIGN_HEIGHT
        return {
          width: Number.isFinite(width) && width > 0 ? width : DESIGN_WIDTH,
          height: Number.isFinite(height) && height > 0 ? height : DESIGN_HEIGHT
        }
      }
      const mediaTypeOfLang = (code) => {
        const className = (code && code.className) || ''
        const match = className.match(/(?:^|\s)language-(video|webpage|iframe)(?:\s|$)/i)
        return match ? match[1].toLowerCase() : ''
      }
      const replaceWithMedia = (node, type, url, size) => {
        if (!node || !url) return
        const wrap = document.createElement('div')
        wrap.className = 'markdown-media markdown-media--' + (type === 'video' ? 'video' : 'webpage')
        let webFrame = null
        if (type === 'video') {
          const video = document.createElement('video')
          video.className = 'markdown-media-video'
          video.src = url
          video.controls = true
          video.preload = 'metadata'
          video.playsInline = true
          video.setAttribute('controlslist', 'nodownload')
          wrap.appendChild(video)
        } else {
          const designWidth = size ? size.width : DESIGN_WIDTH
          const designHeight = size ? size.height : DESIGN_HEIGHT
          const iframe = document.createElement('iframe')
          iframe.className = 'markdown-media-iframe'
          iframe.src = url
          iframe.loading = 'lazy'
          iframe.referrerPolicy = 'no-referrer'
          iframe.allowFullscreen = true
          iframe.style.width = designWidth + 'px'
          iframe.style.height = designHeight + 'px'
          wrap.appendChild(iframe)
          webFrame = { iframe, designWidth, designHeight }
        }
        node.parentNode && node.parentNode.replaceChild(wrap, node)
        if (webFrame) {
          this._fitWebpageFrame(wrap, webFrame.iframe, webFrame.designWidth, webFrame.designHeight)
        }
      }

      // 1. 显式围栏：```video / ```webpage / ```iframe
      container.querySelectorAll('pre > code').forEach((code) => {
        const type = mediaTypeOfLang(code)
        if (!type) return
        const url = firstUrl(code.textContent)
        if (!url) return
        const pre = code.closest('pre')
        replaceWithMedia(pre, type, url, sizeOf(code.textContent))
      })

      // 2. 裸视频 URL：Vditor 会渲染成链接，只在链接文本就是 URL 时自动转播放器
      container.querySelectorAll('a[href]').forEach((a) => {
        if (a.closest('.markdown-media')) return
        if (a.classList.contains('reference-link')) return
        const href = normalizeUrl(a.getAttribute('href'))
        if (!href || !videoExt.test(href)) return
        const text = (a.textContent || '').trim()
        if (text && text !== href) return
        const paragraph = a.closest('p')
        if (paragraph && paragraph.textContent.trim() === text) {
          replaceWithMedia(paragraph, 'video', href)
        } else {
          replaceWithMedia(a, 'video', href)
        }
      })
    },
    /** 网页 iframe 按固定设计尺寸整体缩放，宽度自适应容器 */
    _fitWebpageFrame (wrap, iframe, designWidth, designHeight) {
      if (!wrap || !iframe || !designWidth || !designHeight) return
      const apply = () => {
        const width = wrap.clientWidth
        if (!width || width <= 0) return
        const scale = width / designWidth
        iframe.style.transform = 'scale(' + scale + ')'
        // +2 为容器上下边框；iframe 内容区高度保持 designHeight*scale
        wrap.style.height = (Math.round(designHeight * scale) + 2) + 'px'
      }
      if (!this._mediaResizeObservers) this._mediaResizeObservers = []
      apply()
      if (typeof ResizeObserver !== 'undefined') {
        const observer = new ResizeObserver(apply)
        observer.observe(wrap)
        this._mediaResizeObservers.push(observer)
      }
    },
    _disconnectMediaResizeObservers () {
      if (!this._mediaResizeObservers || !this._mediaResizeObservers.length) return
      this._mediaResizeObservers.forEach(observer => {
        try { observer.disconnect() } catch (e) {}
      })
      this._mediaResizeObservers = []
    },
    /** 将指向图片的 <a> 转为 <img>（模型输出裸 URL 时 Vditor 会渲染成链接） */
    convertImageLinksToImages (container) {
      if (!container || !container.querySelectorAll) return
      const excluded = '.diagram-wrap, .mermaid, .echarts-diagram-wrap'
      container.querySelectorAll('a[href]').forEach((a) => {
        if (a.classList.contains('reference-link')) return
        if (a.closest(excluded)) return
        const href = (a.getAttribute('href') || '').trim()
        if (!isLikelyImageUrl(href)) return
        const inTableCell = !!a.closest('td, th')
        const text = (a.textContent || '').trim()
        const sameText = text === href
          || normalizeUrlForCompare(text) === normalizeUrlForCompare(href)
          || /^https?:\/\//i.test(text)
        if (!inTableCell && !sameText) return
        const img = document.createElement('img')
        img.src = href
        img.alt = inTableCell ? '' : text
        img.loading = 'lazy'
        img.className = 'markdown-inline-image'
        if (a.parentNode) a.parentNode.replaceChild(img, a)
      })
    },
    /** 兜底：](http:// 换行截断后 Vditor 会把 URL 残片渲染成单独 <p>…png)</p> */
    repairOrphanImageUrlParagraphs (container) {
      if (!container || !container.querySelectorAll) return
      const excluded = '.diagram-wrap, .mermaid, .echarts-diagram-wrap'
      container.querySelectorAll('p').forEach((p) => {
        if (p.closest(excluded) || p.querySelector('img, a')) return
        const text = (p.textContent || '').trim()
        const m = text.match(/^((?:https?:\/\/)?[^\s]+\.(?:png|jpe?g|gif|webp|bmp|svg|ico))\)?$/i)
        if (!m) return
        let u = m[1]
        if (!/^https?:\/\//i.test(u)) u = 'http://' + u
        if (!isLikelyImageUrl(u)) return
        const img = document.createElement('img')
        img.src = u
        img.alt = ''
        img.loading = 'lazy'
        img.className = 'markdown-inline-image'
        p.textContent = ''
        p.appendChild(img)
      })
    },
    /** 去掉误渲染在 <img> 前的孤立「!」（![alt](url) 被预处理重复加 ! 时的兜底） */
    repairStrayBangBeforeImages (container) {
      if (!container || !container.querySelectorAll) return
      container.querySelectorAll('p, td, th, li').forEach((block) => {
        const imgs = block.querySelectorAll('img')
        imgs.forEach((img) => {
          const prev = img.previousSibling
          if (!prev || prev.nodeType !== 3) return
          const t = (prev.textContent || '').replace(/\s+/g, '')
          if (t === '!' || t === '！') prev.textContent = ''
        })
      })
    },
    /**
     * 助手正文中的 Markdown 链接由 Vditor 生成 <a href>；默认在本页打开。
     * 对外链（http/https/协议相对/mailto）使用新标签页打开并补齐 rel，便于「点击下载」类内网/公网地址直接访问。
     * 排除知识库 reference-link（由 attachReferenceClickListeners 走文档预览）。
     */
    enhanceExternalLinks (container) {
      if (!container || !container.querySelectorAll) return
      const anchors = container.querySelectorAll('a[href]')
      anchors.forEach((a) => {
        if (a.classList.contains('reference-link')) return
        const href = (a.getAttribute('href') || '').trim()
        if (!href || href.startsWith('#')) return
        const lower = href.toLowerCase()
        if (lower.startsWith('javascript:') || lower.startsWith('data:')) return
        if (/^(https?:|\/\/)/i.test(href) || lower.startsWith('mailto:')) {
          if (!a.getAttribute('target')) a.setAttribute('target', '_blank')
          const rel = (a.getAttribute('rel') || '').split(/\s+/).filter(Boolean)
          ;['noopener', 'noreferrer'].forEach((x) => {
            if (!rel.includes(x)) rel.push(x)
          })
          a.setAttribute('rel', rel.join(' '))
        }
      })
    },
    /** 将连续的单图段落整理为卡片画廊，减少纵向堆叠并展示 alt 说明 */
    layoutMarkdownImages (container) {
      if (!container || !container.children) return
      const excluded = '.diagram-wrap, .mermaid, .echarts-diagram-wrap, .markdown-image-gallery, table'
      const isImageOnlyParagraph = (el) => {
        if (!el || el.tagName !== 'P') return false
        if (el.closest(excluded)) return false
        const imgs = el.querySelectorAll(':scope > img')
        if (imgs.length !== 1) return false
        const clone = el.cloneNode(true)
        clone.querySelectorAll('img').forEach((n) => n.remove())
        return !(clone.textContent || '').trim()
      }
      const processParent = (parent) => {
        if (!parent || !parent.children) return
        let idx = 0
        while (idx < parent.children.length) {
          const child = parent.children[idx]
          if (!isImageOnlyParagraph(child)) {
            if (child.children && child.children.length) processParent(child)
            idx++
            continue
          }
          let scan = idx
          while (scan < parent.children.length && isImageOnlyParagraph(parent.children[scan])) {
            scan++
          }
          const count = scan - idx
          const gallery = document.createElement('div')
          gallery.className = count >= 2
            ? 'markdown-image-gallery'
            : 'markdown-image-gallery markdown-image-gallery--single'
          for (let g = idx; g < scan; g++) {
            const p = parent.children[idx]
            const img = p && p.querySelector('img')
            if (!img) continue
            const card = document.createElement('div')
            card.className = 'markdown-image-card'
            const figure = document.createElement('figure')
            figure.className = 'markdown-image-figure'
            const media = document.createElement('div')
            media.className = 'markdown-image-media'
            media.appendChild(img)
            figure.appendChild(media)
            const alt = (img.getAttribute('alt') || '').trim()
            if (alt) {
              const caption = document.createElement('figcaption')
              caption.className = 'markdown-image-caption'
              caption.textContent = alt
              caption.title = alt
              figure.appendChild(caption)
            }
            card.appendChild(figure)
            gallery.appendChild(card)
            p.remove()
          }
          parent.insertBefore(gallery, parent.children[idx] || null)
          idx++
        }
      }
      processParent(container)
    },
    enhanceMarkdownImages (container) {
      if (!container || !container.querySelectorAll) return
      const excluded = '.diagram-wrap, .mermaid, .echarts-diagram-wrap'
      container.querySelectorAll('img').forEach((img) => {
        if (img.closest(excluded)) return
        img.classList.add('markdown-image-zoomable')
        img.onclick = (e) => {
          e.preventDefault()
          e.stopPropagation()
          this.openImageFullscreen(img)
        }
      })
    },
    openImageFullscreen (img) {
      const src = (img && (img.currentSrc || img.src)) || ''
      if (!src) return
      const gallery = img.closest('.markdown-image-gallery')
      const imageEls = gallery
        ? Array.from(gallery.querySelectorAll('img.markdown-image-zoomable'))
        : [img]
      let currentIndex = Math.max(0, imageEls.indexOf(img))
      const overlay = document.createElement('div')
      overlay.className = 'image-fullscreen-overlay'
      const inner = document.createElement('div')
      inner.className = 'image-fullscreen-inner'
      const fullImg = document.createElement('img')
      fullImg.className = 'image-fullscreen-img'
      inner.appendChild(fullImg)
      const caption = document.createElement('div')
      caption.className = 'image-fullscreen-caption'
      const navPrev = document.createElement('button')
      navPrev.className = 'image-fullscreen-nav image-fullscreen-nav--prev'
      navPrev.type = 'button'
      navPrev.setAttribute('aria-label', '上一张')
      navPrev.innerHTML = '<i class="el-icon-arrow-left"></i>'
      const navNext = document.createElement('button')
      navNext.className = 'image-fullscreen-nav image-fullscreen-nav--next'
      navNext.type = 'button'
      navNext.setAttribute('aria-label', '下一张')
      navNext.innerHTML = '<i class="el-icon-arrow-right"></i>'
      const closeBtn = document.createElement('button')
      closeBtn.className = 'image-fullscreen-close'
      closeBtn.type = 'button'
      closeBtn.innerHTML = '<i class="el-icon-close"></i> 关闭'
      const showImage = (index) => {
        currentIndex = index
        const el = imageEls[currentIndex]
        if (!el) return
        fullImg.src = (el.currentSrc || el.src) || ''
        fullImg.alt = el.alt || ''
        const alt = (el.alt || '').trim()
        const total = imageEls.length
        if (alt) {
          caption.textContent = total > 1 ? `${alt}（${currentIndex + 1}/${total}）` : alt
        } else {
          caption.textContent = total > 1 ? `${currentIndex + 1} / ${total}` : ''
        }
        caption.style.display = caption.textContent ? '' : 'none'
        const showNav = total > 1
        navPrev.style.display = showNav ? '' : 'none'
        navNext.style.display = showNav ? '' : 'none'
      }
      const cleanup = () => {
        if (overlay.parentNode) document.body.removeChild(overlay)
        document.body.style.overflow = ''
        document.removeEventListener('keydown', onKeyDown)
      }
      const onKeyDown = (e) => {
        if (e.key === 'Escape') cleanup()
        if (imageEls.length > 1 && e.key === 'ArrowLeft') {
          e.preventDefault()
          showImage((currentIndex - 1 + imageEls.length) % imageEls.length)
        }
        if (imageEls.length > 1 && e.key === 'ArrowRight') {
          e.preventDefault()
          showImage((currentIndex + 1) % imageEls.length)
        }
      }
      navPrev.onclick = (e) => {
        e.stopPropagation()
        showImage((currentIndex - 1 + imageEls.length) % imageEls.length)
      }
      navNext.onclick = (e) => {
        e.stopPropagation()
        showImage((currentIndex + 1) % imageEls.length)
      }
      closeBtn.onclick = cleanup
      overlay.onclick = (e) => { if (e.target === overlay) cleanup() }
      inner.onclick = (e) => e.stopPropagation()
      overlay.appendChild(navPrev)
      overlay.appendChild(inner)
      overlay.appendChild(navNext)
      overlay.appendChild(caption)
      overlay.appendChild(closeBtn)
      showImage(currentIndex)
      document.body.style.overflow = 'hidden'
      document.body.appendChild(overlay)
      document.addEventListener('keydown', onKeyDown)
    },
    attachReferenceClickListeners (container) {
      if (!container || !container.querySelectorAll) return
      const links = container.querySelectorAll('.reference-link')
      links.forEach(el => {
        el.style.cursor = 'pointer'
        el.onclick = (e) => {
          e.preventDefault()
          e.stopPropagation()
          const docId = el.getAttribute('data-doc-id')
          const docTitle = el.getAttribute('data-doc-title')
          if (docId) this.$emit('referenceClick', { docId, docTitle })
        }
      })
    },
    /** 清理 Mermaid 解析失败/中间态的 DOM：
     *  - 流式阶段（isStreaming=true）：任何 mermaid 块若没有生成 SVG（解析中或中间态语法不完整），
     *    连同 Vditor 写入的错误文本一起换成「图片绘制中」占位。不依赖错误文本正则，彻底去掉错误信息。
     *  - done 阶段：仅把含「Syntax error / Parse error」等明确错误的块换成「图片绘制失败」。 */
    replaceMermaidErrorUI (container, isStreaming = false) {
      if (!container || !container.querySelectorAll) return
      if (isStreaming) {
        // 流式：无 SVG 的 mermaid 块一律占位（含错误文本）
        const blocks = container.querySelectorAll('div.language-mermaid, div.language-flowchart, pre.language-mermaid, pre.language-flowchart, .mermaid')
        blocks.forEach((block) => {
          if (block.closest('.mermaid-streaming-wrap') || block.closest('.diagram-wrap')) return
          if (block.querySelector('svg')) return // 已生成 SVG，正常
          const toReplace = block.closest('pre') || block
          if (toReplace && toReplace.parentNode && !toReplace.dataset.replaced) {
            toReplace.dataset.replaced = '1'
            const fallback = document.createElement('div')
            fallback.className = 'mermaid-streaming-placeholder'
            fallback.innerHTML = '<span class="mermaid-placeholder-hint">图片绘制中</span>'
            toReplace.parentNode.replaceChild(fallback, toReplace)
          }
        })
        return
      }
      const walk = (node) => {
        if (!node || node.nodeType !== 1) return
        const text = (node.textContent || '').trim()
        if (/Syntax error in text|Lexical error|mermaid version \d+\.\d+|Parse error|Expecting .* got/i.test(text)) {
          const toReplace = node.closest('pre') || node.closest('.mermaid') || node.closest('div[class*="mermaid"]') || node.parentElement
          if (toReplace && toReplace.parentNode && !toReplace.dataset.replaced) {
            toReplace.dataset.replaced = '1'
            const fallback = document.createElement('div')
            fallback.className = 'mermaid-error-fallback'
            fallback.innerHTML = '<span class="mermaid-lazy-hint mermaid-lazy-error">图片绘制失败</span>'
            toReplace.parentNode.replaceChild(fallback, toReplace)
          }
          return
        }
        for (let i = 0; i < node.childNodes.length; i++) {
          walk(node.childNodes[i])
        }
      }
      walk(container)
    },
    wrapCodeBlocks (container) {
      if (!container || !container.querySelectorAll) return
      const pres = container.querySelectorAll('pre')
      const self = this
      pres.forEach((pre) => {
        const code = pre.querySelector('code')
        if (!code || pre.closest('.code-block-wrap') || pre.closest('.diagram-wrap') || pre.closest('.echarts-diagram-wrap') || pre.closest('.vchart-diagram-wrap')) return
        const lang = getMarkdownCodeBlockLang(pre, code)
        if (['mermaid', 'flowchart', 'echarts', 'vchart', 'visactor', 'lark-vchart', 'larkchart', 'mindmap', 'plantuml', 'markmap', 'graphviz', 'abc', 'math', 'smiles'].includes(lang)) return
        if (lang === 'json' && this.isFeishuCardJsonText(code.textContent || '') && parseVchartSpec(code.textContent || '')) return
        if (lang === 'json' && isLikelyEchartsOption(parseEchartsOption(code.textContent || ''))) return
        const wrap = document.createElement('div')
        wrap.className = 'code-block-wrap code-block-wrap--light'
        const parent = pre.parentNode
        parent.insertBefore(wrap, pre)
        pre.querySelectorAll('.vditor-copy').forEach(el => el.remove())
        const header = document.createElement('div')
        header.className = 'code-block-header'
        if (lang) {
          wrap.classList.add('has-lang')
          const label = document.createElement('span')
          label.className = 'code-block-lang'
          label.textContent = lang
          header.appendChild(label)
        }
        wrap.appendChild(header)
        const codeText = code ? code.textContent || '' : ''
        const contentArea = document.createElement('div')
        contentArea.className = 'code-block-content'
        const lineCount = codeText.split('\n').length
        const collapsible = lineCount > 12
        if (collapsible) {
          contentArea.classList.add('code-block-collapsed')
          const toggleBtn = document.createElement('button')
          toggleBtn.className = 'code-block-toggle'
          toggleBtn.innerHTML = '<i class="el-icon-arrow-down"></i> 展开'
          toggleBtn.onclick = () => {
            const isCollapsed = contentArea.classList.toggle('code-block-collapsed')
            toggleBtn.innerHTML = isCollapsed ? '<i class="el-icon-arrow-down"></i> 展开' : '<i class="el-icon-arrow-up"></i> 收起'
          }
          contentArea.appendChild(pre)
          contentArea.appendChild(toggleBtn)
        } else {
          contentArea.appendChild(pre)
        }
        wrap.appendChild(contentArea)
        const toolbar = document.createElement('div')
        toolbar.className = 'code-block-toolbar'
        toolbar.innerHTML = `
          <span class="code-tool-btn" title="复制"><i class="el-icon-document-copy"></i></span>
          <span class="code-tool-btn" title="切换浅色/深色"><i class="el-icon-s-operation"></i></span>
          <span class="code-tool-btn" title="全屏"><i class="el-icon-full-screen"></i></span>
        `
        toolbar.querySelectorAll('.code-tool-btn').forEach((btn, idx) => {
          btn.addEventListener('click', () => {
            if (idx === 0) self.copyCodeToClipboard(codeText, btn)
            else if (idx === 1) wrap.classList.toggle('code-block-wrap--light')
            else if (idx === 2) self.openCodeFullscreen(wrap, codeText, lang)
          })
        })
        header.appendChild(toolbar)
      })
    },
    scheduleMermaidWrap (container, mermaidCodes, mermaidLazyMode = 'echo') {
      const self = this
      const isStreaming = mermaidLazyMode === 'streaming'
      // 覆盖 Vditor preview 下 mermaid 的各种 DOM 形态：code.language-mermaid、div.language-mermaid、.mermaid div
      const diagramSelectors = 'code.language-mermaid, code.language-flowchart, div.language-mermaid, div.language-flowchart, .mermaid'
      const wrapReady = () => {
        if (self.abortRender || !container) return
        const diagramEls = container.querySelectorAll(diagramSelectors)
        const ready = Array.from(diagramEls).filter(el => el.querySelector('svg') && !el.closest('.diagram-wrap'))
        if (ready.length > 0) {
          self.wrapMermaidDiagrams(container, mermaidCodes, ready, isStreaming)
        }
      }
      const diagramEls = container.querySelectorAll(diagramSelectors)
      if (diagramEls.length === 0) return
      const showPendingFallback = () => {
        if (self.abortRender || !container) return
        container.querySelectorAll('.mermaid-streaming-wrap').forEach((wrap) => {
          const block = wrap.querySelector('.language-mermaid, .language-flowchart')
          if (block && !block.querySelector('svg')) {
            // 流式期间 mermaid 异步解析常被频繁重绘打断，3s 超时不能判定为真失败——
            // 保持「图片绘制中」，交给下一个 chunk 重绘继续尝试，避免「失败/绘制中」反复跳。
            // 仅 done 阶段（isStreaming=false）才显示真实失败。
            if (isStreaming) return
            wrap.classList.add('mermaid-streaming-fallback')
            const hint = wrap.querySelector('.mermaid-placeholder-hint')
            if (hint) hint.textContent = '图片绘制失败'
            if (block) block.style.visibility = ''
          }
        })
      }
      // 流式渲染时：显示「图片绘制中」占位，隐藏实际区块；会话回显时直接显示
      if (isStreaming) {
        diagramEls.forEach((el) => {
          const block = el.closest('pre') || el
          if (block && !block.closest('.diagram-wrap') && !block.closest('.mermaid-streaming-wrap')) {
            const wrapper = document.createElement('div')
            wrapper.className = 'mermaid-streaming-wrap'
            const hint = document.createElement('div')
            hint.className = 'mermaid-placeholder-hint'
            hint.textContent = '图片绘制中'
            block.parentNode.insertBefore(wrapper, block)
            wrapper.appendChild(hint)
            wrapper.appendChild(block)
            block.style.visibility = 'hidden'
          }
        })
      }
      // Mermaid 异步生成 SVG，用 MutationObserver 检测到后再包裹；仅保留一次兜底定时器
      diagramEls.forEach((el) => {
        if (el.querySelector('svg')) {
          wrapReady()
          return
        }
        const observer = new MutationObserver(() => {
          if (el.querySelector('svg') && !el.closest('.diagram-wrap')) {
            observer.disconnect()
            wrapReady()
          }
        })
        observer.observe(el, { childList: true, subtree: true })
        setTimeout(() => {
          observer.disconnect()
          wrapReady()
          if (isStreaming) setTimeout(showPendingFallback, 300)
        }, 3000)
      })
      setTimeout(wrapReady, 150)
      setTimeout(wrapReady, 2000)
    },
    wrapMermaidDiagrams (container, mermaidCodes, mermaidEls, isStreaming = false) {
      if (!container || !mermaidEls || !mermaidEls.length) return
      const allDiagrams = Array.from(container.querySelectorAll('.language-mermaid, .language-flowchart'))
      const els = Array.from(mermaidEls).filter(el => el.querySelector('svg') && !el.closest('.diagram-wrap'))
      const self = this
      els.forEach((mermaidEl) => {
        let toReplace = mermaidEl.closest('pre') || mermaidEl
        if (isStreaming && toReplace.closest('.mermaid-streaming-wrap')) {
          toReplace = toReplace.closest('.mermaid-streaming-wrap')
        }
        if (!toReplace.parentNode || toReplace.closest('.diagram-wrap')) return
        const idx = allDiagrams.indexOf(mermaidEl)
        const code = idx >= 0 && mermaidCodes[idx] != null ? mermaidCodes[idx] : ''
        const scrollWrap = document.createElement('div')
        scrollWrap.className = 'diagram-scroll-wrap'
        const wrap = document.createElement('div')
        wrap.className = 'diagram-wrap'
        const inner = document.createElement('div')
        inner.className = 'diagram-inner'
        inner.style.transformOrigin = 'center center'
        const mermaidDiv = document.createElement('div')
        mermaidDiv.className = 'mermaid'
        const cloned = mermaidEl.cloneNode(true)
        // 流式套占位时 block 被设了 visibility:hidden（scheduleMermaidWrap），
        // cloneNode 会带过来，导致 SVG 已生成却仍不可见（白屏，直到流结束 done 重渲染才显示）。
        // 这里克隆后显式清除，使流式阶段图一画好即可见。
        cloned.style.visibility = ''
        if (cloned.querySelectorAll) {
          cloned.querySelectorAll('[style*="visibility"]').forEach((n) => {
            n.style.visibility = ''
          })
        }
        mermaidDiv.appendChild(cloned)
        inner.appendChild(mermaidDiv)
        const codeView = document.createElement('div')
        codeView.className = 'diagram-code-view'
        codeView.style.display = 'none'
        const codePre = document.createElement('pre')
        codePre.className = 'diagram-code-content'
        codePre.textContent = code
        codeView.appendChild(codePre)
        const copySib = toReplace.previousElementSibling && toReplace.previousElementSibling.classList.contains('vditor-copy')
          ? toReplace.previousElementSibling
          : null
        if (copySib) copySib.remove()
        scrollWrap.appendChild(wrap)
        toReplace.parentNode.replaceChild(scrollWrap, toReplace)
        wrap.appendChild(inner)
        wrap.appendChild(codeView)
        const toolbar = document.createElement('div')
        toolbar.className = 'diagram-toolbar'
        let viewingCode = false
        let scale = 1
        let translateX = 0
        let translateY = 0
        let isDragging = false
        let dragStartX = 0
        let dragStartY = 0
        let dragStartTx = 0
        let dragStartTy = 0
        const updateTransform = () => {
          inner.style.transform = `translate(${translateX}px, ${translateY}px) scale(${scale})`
        }
        const onMouseDown = (e) => {
          if (viewingCode || e.target.closest('.diagram-toolbar')) return
          e.preventDefault()
          isDragging = true
          dragStartX = e.clientX
          dragStartY = e.clientY
          dragStartTx = translateX
          dragStartTy = translateY
          inner.style.cursor = 'grabbing'
          inner.style.transition = 'none'
        }
        const onMouseMove = (e) => {
          if (!isDragging) return
          translateX = dragStartTx + e.clientX - dragStartX
          translateY = dragStartTy + e.clientY - dragStartY
          updateTransform()
        }
        const onMouseUp = () => {
          if (!isDragging) return
          isDragging = false
          inner.style.cursor = 'grab'
          inner.style.transition = 'transform 0.2s ease'
        }
        inner.style.cursor = 'grab'
        inner.addEventListener('mousedown', onMouseDown)
        document.addEventListener('mousemove', onMouseMove)
        document.addEventListener('mouseup', onMouseUp)
        wrap.addEventListener('mouseleave', onMouseUp)
        const renderToolbar = () => {
          if (viewingCode) {
            toolbar.innerHTML = `
              <span class="diagram-tool-btn" title="返回预览"><i class="el-icon-picture-outline"></i> 返回预览</span>
              <span class="diagram-tool-btn" title="复制代码"><i class="el-icon-document-copy"></i></span>
            `
          } else {
            toolbar.innerHTML = `
              <span class="diagram-tool-btn" title="下载图片"><i class="el-icon-download"></i></span>
              <span class="diagram-tool-btn" title="缩小"><i class="el-icon-zoom-out"></i></span>
              <span class="diagram-tool-btn" title="放大"><i class="el-icon-zoom-in"></i></span>
              <span class="diagram-tool-btn" title="适应屏幕"><i class="el-icon-c-scale-to-original"></i></span>
              <span class="diagram-tool-btn" title="全屏"><i class="el-icon-full-screen"></i></span>
              <span class="diagram-tool-btn" title="查看代码"><i class="el-icon-document"></i> 查看代码</span>
            `
          }
          toolbar.querySelectorAll('.diagram-tool-btn').forEach((btn, idx) => {
            btn.addEventListener('click', () => {
              if (viewingCode) {
                if (idx === 0) {
                  viewingCode = false
                  inner.style.display = ''
                  codeView.style.display = 'none'
                  renderToolbar()
                } else if (idx === 1) {
                  self.copyCodeToClipboard(code, btn)
                }
              } else {
                if (idx === 0) self.downloadDiagramAsImage(wrap)
                else if (idx === 1) { scale = Math.max(MIN_ZOOM, scale - ZOOM_STEP); updateTransform() }
                else if (idx === 2) { scale = scale + ZOOM_STEP; updateTransform() }
                else if (idx === 3) {
                  scale = self.calcFitScale(wrap)
                  translateX = 0
                  translateY = 0
                  updateTransform()
                }
                else if (idx === 4) { self.openDiagramFullscreen(wrap) }
                else if (idx === 5) {
                  viewingCode = true
                  inner.style.display = 'none'
                  codeView.style.display = 'block'
                  renderToolbar()
                }
              }
            })
          })
        }
        renderToolbar()
        wrap.appendChild(toolbar)
        requestAnimationFrame(() => {
          scale = self.calcFitScale(wrap)
          updateTransform()
        })
      })
      this.$nextTick(() => this.$emit('diagramRendered'))
    },
    disposeEchartsInstances () {
      const list = this._echartsInstances || []
      list.forEach((inst) => {
        try {
          if (inst && typeof inst.dispose === 'function') inst.dispose()
        } catch (e) { /* noop */ }
      })
      this._echartsInstances = []
      if (this._echartsResizeObservers) {
        this._echartsResizeObservers.forEach((ro) => {
          try { ro.disconnect() } catch (e) { /* noop */ }
        })
        this._echartsResizeObservers = []
      }
    },
    scheduleEchartsWrap (container, echartsCodes, mermaidLazyMode = 'echo') {
      if (!container) return
      const self = this
      const run = () => {
        if (self.abortRender || !container.isConnected) return
        self._renderEchartsBlocks(container, echartsCodes, mermaidLazyMode === 'streaming')
      }
      // hljs / Vditor 可能在 after 回调之后才写完 pre.language-echarts
      run()
      requestAnimationFrame(() => {
        run()
        setTimeout(run, 48)
        setTimeout(run, 200)
      })
    },
    _collectEchartsDomBlocks (container, echartsCodes) {
      const blocks = []
      const seen = new Set()
      const pushBlock = (node, text, mdIdxOverride) => {
        if (!node || seen.has(node)) return
        const raw = (text || '').trim()
        if (!raw) return
        const option = parseEchartsOption(raw)
        if (!isLikelyEchartsOption(option)) return
        seen.add(node)
        const mdIdx = mdIdxOverride != null ? mdIdxOverride : blocks.length
        const codeFromMd = echartsCodes && echartsCodes[mdIdx] != null ? echartsCodes[mdIdx] : raw
        blocks.push({ preNode: node, code: codeFromMd, option })
      }

      // Vditor preview：```echarts → <div class="language-echarts">（非 pre/code）
      container.querySelectorAll('div.language-echarts').forEach((div, idx) => {
        if (div.closest('.diagram-wrap') || div.closest('.echarts-diagram-wrap')) return
        pushBlock(div, div.innerText || div.textContent, idx)
      })

      // 回退：hljs / 其它路径下的 pre>code
      container.querySelectorAll('pre').forEach((pre) => {
        if (pre.closest('.diagram-wrap') || pre.closest('.echarts-diagram-wrap')) return
        const codeEl = pre.querySelector('code') || pre
        const lang = getMarkdownCodeBlockLang(pre, codeEl)
        const text = (codeEl.textContent || '').trim()
        if (!text) return
        if (lang !== 'echarts' && lang !== 'json' && lang) return
        if (lang !== 'echarts' && lang !== 'json') {
          const opt = parseEchartsOption(text)
          if (!isLikelyEchartsOption(opt)) return
        }
        pushBlock(pre, text)
      })
      return blocks
    },
    _renderEchartsBlocks (container, echartsCodes, isStreaming) {
      const blocks = this._collectEchartsDomBlocks(container, echartsCodes)
      if (!blocks.length) return

      if (isStreaming) {
        blocks.forEach(({ preNode }) => {
          if (preNode.closest('.echarts-streaming-wrap')) return
          const wrapper = document.createElement('div')
          wrapper.className = 'echarts-streaming-wrap'
          const hint = document.createElement('div')
          hint.className = 'mermaid-placeholder-hint'
          hint.textContent = '图表绘制中'
          preNode.parentNode.insertBefore(wrapper, preNode)
          wrapper.appendChild(hint)
          wrapper.appendChild(preNode)
          preNode.style.display = 'none'
        })
      }

      const ready = blocks.filter((b) => b.option)
      if (ready.length > 0) {
        this.wrapEchartsDiagrams(container, ready, isStreaming)
        return
      }
      if (isStreaming) return
      blocks.forEach(({ preNode }) => {
        if (preNode.closest('.echarts-error-fallback')) return
        const fallback = document.createElement('div')
        fallback.className = 'echarts-error-fallback'
        fallback.innerHTML = '<span class="mermaid-lazy-hint mermaid-lazy-error">图表配置解析失败</span>'
        if (preNode.parentNode) preNode.parentNode.replaceChild(fallback, preNode)
      })
    },
    wrapEchartsDiagrams (container, blocks, isStreaming = false) {
      if (!container || !blocks || !blocks.length) return
      const self = this
      if (!self._echartsInstances) self._echartsInstances = []
      if (!self._echartsResizeObservers) self._echartsResizeObservers = []

      blocks.forEach(({ preNode, code, option }) => {
        let toReplace = preNode
        if (isStreaming && toReplace.closest('.echarts-streaming-wrap')) {
          toReplace = toReplace.closest('.echarts-streaming-wrap')
        }
        if (!toReplace.parentNode || toReplace.closest('.echarts-diagram-wrap')) return
        const chartOption = option || parseEchartsOption(code)
        if (!isLikelyEchartsOption(chartOption)) return

        const scrollWrap = document.createElement('div')
        scrollWrap.className = 'diagram-scroll-wrap echarts-diagram-scroll-wrap'
        const wrap = document.createElement('div')
        wrap.className = 'diagram-wrap echarts-diagram-wrap'
        const chartHost = document.createElement('div')
        chartHost.className = 'echarts-chart-host'
        const codeView = document.createElement('div')
        codeView.className = 'diagram-code-view'
        codeView.style.display = 'none'
        const codePre = document.createElement('pre')
        codePre.className = 'diagram-code-content'
        codePre.textContent = code
        codeView.appendChild(codePre)

        const copySib = toReplace.previousElementSibling && toReplace.previousElementSibling.classList.contains('vditor-copy')
          ? toReplace.previousElementSibling
          : null
        if (copySib) copySib.remove()
        scrollWrap.appendChild(wrap)
        toReplace.parentNode.replaceChild(scrollWrap, toReplace)
        wrap.appendChild(chartHost)
        wrap.appendChild(codeView)

        let chartThemeMode = self.resolveEchartsThemePreference()
        self.applyEchartsDiagramTheme(wrap, chartHost, chartThemeMode)

        let chart = null
        const remountChart = () => {
          if (chart) {
            try {
              chart.dispose()
              self._echartsInstances = (self._echartsInstances || []).filter((c) => c !== chart)
            } catch (e) { /* noop */ }
          }
          self.applyEchartsDiagramTheme(wrap, chartHost, chartThemeMode)
          try {
            chart = self.initEchartsChart(chartHost, chartThemeMode, chartOption)
            self._echartsInstances.push(chart)
          } catch (e) {
            console.error('ECharts init error', e)
            scrollWrap.innerHTML = '<div class="echarts-error-fallback"><span class="mermaid-lazy-hint mermaid-lazy-error">图表渲染失败</span></div>'
          }
        }
        try {
          remountChart()
          if (!chart) return
        } catch (e) {
          console.error('ECharts init error', e)
          scrollWrap.innerHTML = '<div class="echarts-error-fallback"><span class="mermaid-lazy-hint mermaid-lazy-error">图表渲染失败</span></div>'
          return
        }

        if (typeof ResizeObserver !== 'undefined') {
          const ro = new ResizeObserver(() => {
            try { chart && chart.resize() } catch (err) { /* noop */ }
          })
          ro.observe(chartHost)
          self._echartsResizeObservers.push(ro)
        }

        const toolbar = document.createElement('div')
        toolbar.className = 'diagram-toolbar'
        let viewingCode = false
        const renderToolbar = () => {
          if (viewingCode) {
            toolbar.innerHTML = `
              <span class="diagram-tool-btn" title="返回预览"><i class="el-icon-picture-outline"></i> 返回预览</span>
              <span class="diagram-tool-btn" title="复制代码"><i class="el-icon-document-copy"></i></span>
            `
          } else {
            const themeLabel = chartThemeMode === 'dark' ? '亮色' : '暗色'
            toolbar.innerHTML = `
              <span class="diagram-tool-btn" title="下载图片"><i class="el-icon-download"></i></span>
              <span class="diagram-tool-btn diagram-tool-btn--theme" title="切换为${themeLabel}主题"><i class="el-icon-moon"></i> ${themeLabel}</span>
              <span class="diagram-tool-btn" title="全屏"><i class="el-icon-full-screen"></i></span>
              <span class="diagram-tool-btn" title="查看代码"><i class="el-icon-document"></i> 查看代码</span>
            `
          }
          toolbar.querySelectorAll('.diagram-tool-btn').forEach((btn, idx) => {
            btn.addEventListener('click', () => {
              if (viewingCode) {
                if (idx === 0) {
                  viewingCode = false
                  chartHost.style.display = ''
                  codeView.style.display = 'none'
                  renderToolbar()
                  requestAnimationFrame(() => { try { chart && chart.resize() } catch (e) {} })
                } else if (idx === 1) {
                  self.copyCodeToClipboard(code, btn)
                }
              } else {
                if (idx === 0) self.downloadEchartsAsImage(chart, chartThemeMode)
                else if (idx === 1) {
                  chartThemeMode = chartThemeMode === 'dark' ? 'light' : 'dark'
                  remountChart()
                  renderToolbar()
                } else if (idx === 2) self.openEchartsFullscreen(chartOption, chartThemeMode)
                else if (idx === 3) {
                  viewingCode = true
                  chartHost.style.display = 'none'
                  codeView.style.display = 'block'
                  renderToolbar()
                }
              }
            })
          })
        }
        renderToolbar()
        wrap.appendChild(toolbar)
      })
      this.$nextTick(() => this.$emit('diagramRendered'))
    },
    downloadEchartsAsImage (chart, themeMode = 'light') {
      if (!chart || typeof chart.getDataURL !== 'function') {
        this.$message && this.$message.warning('无法导出图表')
        return
      }
      try {
        const bg = themeMode === 'dark' ? '#1e1e1e' : '#ffffff'
        const url = chart.getDataURL({ type: 'png', pixelRatio: 2, backgroundColor: bg })
        const ts = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)
        const a = document.createElement('a')
        a.href = url
        a.download = `echarts-${ts}.png`
        a.click()
        this.$message && this.$message.success('图片已下载')
      } catch (e) {
        console.error('downloadEchartsAsImage', e)
        this.$message && this.$message.error('下载图片失败')
      }
    },
    openEchartsFullscreen (option, themeMode = 'light') {
      if (!option) {
        this.$message && this.$message.warning('无法获取图表')
        return
      }
      const overlay = document.createElement('div')
      overlay.className = 'diagram-fullscreen-overlay echarts-fullscreen-overlay'
      if (themeMode === 'dark') overlay.classList.add('is-dark')
      const inner = document.createElement('div')
      inner.className = 'diagram-fullscreen-inner echarts-fullscreen-inner'
      const host = document.createElement('div')
      host.className = 'echarts-fullscreen-host'
      if (themeMode === 'dark') host.style.background = '#1e1e1e'
      inner.appendChild(host)
      const closeBtn = document.createElement('button')
      closeBtn.className = 'diagram-fullscreen-close'
      closeBtn.innerHTML = '<i class="el-icon-close"></i> 退出全屏'
      let fsChart = null
      const cleanup = () => {
        try { fsChart && fsChart.dispose() } catch (e) { /* noop */ }
        fsChart = null
        if (overlay.parentNode) document.body.removeChild(overlay)
        document.body.style.overflow = ''
        window.removeEventListener('resize', onResize)
      }
      const onResize = () => {
        try { fsChart && fsChart.resize() } catch (e) { /* noop */ }
      }
      closeBtn.onclick = cleanup
      overlay.onclick = (e) => { if (e.target === overlay) cleanup() }
      overlay.appendChild(inner)
      overlay.appendChild(closeBtn)
      document.body.style.overflow = 'hidden'
      document.body.appendChild(overlay)
      try {
        fsChart = this.initEchartsChart(host, themeMode, option)
        window.addEventListener('resize', onResize)
        requestAnimationFrame(() => { try { fsChart && fsChart.resize() } catch (e) {} })
      } catch (e) {
        cleanup()
        this.$message && this.$message.error('全屏图表渲染失败')
      }
    },
    cloneVchartSpec (spec) {
      try {
        return JSON.parse(JSON.stringify(spec))
      } catch (e) {
        return spec
      }
    },
    initVchartChart (host, mode, spec) {
      const cloned = this.cloneVchartSpec(spec)
      const VChartCtor = VChart && (VChart.default || VChart)
      const chart = new VChartCtor(cloned, {
        dom: host,
        autoFit: true,
        theme: mode === 'dark' ? 'dark' : 'light'
      })
      chart.renderSync()
      return chart
    },
    applyVchartDiagramTheme (wrap, chartHost, mode) {
      if (!wrap) return
      wrap.classList.toggle('is-dark', mode === 'dark')
      if (chartHost) {
        chartHost.style.background = mode === 'dark' ? '#1e1e1e' : '#ffffff'
      }
    },
    disposeVchartInstances () {
      const list = this._vchartInstances || []
      list.forEach((inst) => {
        try {
          if (inst && typeof inst.release === 'function') inst.release()
        } catch (e) { /* noop */ }
      })
      this._vchartInstances = []
      if (this._vchartResizeObservers) {
        this._vchartResizeObservers.forEach((ro) => {
          try { ro.disconnect() } catch (e) { /* noop */ }
        })
        this._vchartResizeObservers = []
      }
    },
    scheduleVchartWrap (container, vchartCodes, mermaidLazyMode = 'echo') {
      if (!container) return
      const self = this
      const run = () => {
        if (self.abortRender || !container.isConnected) return
        self._renderVchartBlocks(container, vchartCodes, mermaidLazyMode === 'streaming')
      }
      run()
      requestAnimationFrame(() => {
        run()
        setTimeout(run, 48)
        setTimeout(run, 200)
      })
    },
    isVchartFenceLang (lang) {
      return lang === 'vchart' || lang === 'visactor' || lang === 'lark-vchart' || lang === 'larkchart'
    },
    isFeishuCardJsonText (text) {
      if (!text) return false
      return /"tag"\s*:\s*"chart"/i.test(text) || /"chart_spec"/i.test(text) || /"chartSpec"/i.test(text)
    },
    _collectVchartDomBlocks (container, vchartCodes) {
      const blocks = []
      const seen = new Set()
      const pushBlock = (node, text, mdIdxOverride) => {
        if (!node || seen.has(node)) return
        const raw = (text || '').trim()
        if (!raw) return
        const spec = parseVchartSpec(raw)
        if (!isLikelyVchartSpec(spec)) return
        seen.add(node)
        const mdIdx = mdIdxOverride != null ? mdIdxOverride : blocks.length
        const codeFromMd = vchartCodes && vchartCodes[mdIdx] != null ? vchartCodes[mdIdx] : raw
        blocks.push({ preNode: node, code: codeFromMd, spec })
      }

      container.querySelectorAll('div.language-vchart, div.language-visactor, div.language-lark-vchart, div.language-larkchart').forEach((div, idx) => {
        if (div.closest('.diagram-wrap') || div.closest('.vchart-diagram-wrap')) return
        pushBlock(div, div.innerText || div.textContent, idx)
      })

      container.querySelectorAll('pre').forEach((pre) => {
        if (pre.closest('.diagram-wrap') || pre.closest('.vchart-diagram-wrap') || pre.closest('.echarts-diagram-wrap')) return
        const codeEl = pre.querySelector('code') || pre
        const lang = getMarkdownCodeBlockLang(pre, codeEl)
        const text = (codeEl.textContent || '').trim()
        if (!text) return
        if (this.isVchartFenceLang(lang)) {
          pushBlock(pre, text)
          return
        }
        if (lang === 'json' && this.isFeishuCardJsonText(text)) {
          pushBlock(pre, text)
        }
      })
      return blocks
    },
    _renderVchartBlocks (container, vchartCodes, isStreaming) {
      const blocks = this._collectVchartDomBlocks(container, vchartCodes)
      if (!blocks.length) return

      if (isStreaming) {
        blocks.forEach(({ preNode }) => {
          if (preNode.closest('.vchart-streaming-wrap')) return
          const wrapper = document.createElement('div')
          wrapper.className = 'vchart-streaming-wrap'
          const hint = document.createElement('div')
          hint.className = 'mermaid-placeholder-hint'
          hint.textContent = '图表绘制中'
          preNode.parentNode.insertBefore(wrapper, preNode)
          wrapper.appendChild(hint)
          wrapper.appendChild(preNode)
          preNode.style.display = 'none'
        })
      }

      const ready = blocks.filter((b) => b.spec)
      if (ready.length > 0) {
        this.wrapVchartDiagrams(container, ready, isStreaming)
        return
      }
      if (isStreaming) return
      blocks.forEach(({ preNode }) => {
        if (preNode.closest('.vchart-error-fallback')) return
        const fallback = document.createElement('div')
        fallback.className = 'vchart-error-fallback'
        fallback.innerHTML = '<span class="mermaid-lazy-hint mermaid-lazy-error">图表配置解析失败</span>'
        if (preNode.parentNode) preNode.parentNode.replaceChild(fallback, preNode)
      })
    },
    wrapVchartDiagrams (container, blocks, isStreaming = false) {
      if (!container || !blocks || !blocks.length) return
      const self = this
      if (!self._vchartInstances) self._vchartInstances = []
      if (!self._vchartResizeObservers) self._vchartResizeObservers = []

      blocks.forEach(({ preNode, code, spec }) => {
        let toReplace = preNode
        if (isStreaming && toReplace.closest('.vchart-streaming-wrap')) {
          toReplace = toReplace.closest('.vchart-streaming-wrap')
        }
        if (!toReplace.parentNode || toReplace.closest('.vchart-diagram-wrap')) return
        const chartSpec = spec || parseVchartSpec(code)
        if (!isLikelyVchartSpec(chartSpec)) return

        const scrollWrap = document.createElement('div')
        scrollWrap.className = 'diagram-scroll-wrap vchart-diagram-scroll-wrap'
        const wrap = document.createElement('div')
        wrap.className = 'diagram-wrap vchart-diagram-wrap'
        const chartHost = document.createElement('div')
        chartHost.className = 'vchart-chart-host'
        const codeView = document.createElement('div')
        codeView.className = 'diagram-code-view'
        codeView.style.display = 'none'
        const codePre = document.createElement('pre')
        codePre.className = 'diagram-code-content'
        codePre.textContent = code
        codeView.appendChild(codePre)

        const copySib = toReplace.previousElementSibling && toReplace.previousElementSibling.classList.contains('vditor-copy')
          ? toReplace.previousElementSibling
          : null
        if (copySib) copySib.remove()
        scrollWrap.appendChild(wrap)
        toReplace.parentNode.replaceChild(scrollWrap, toReplace)
        wrap.appendChild(chartHost)
        wrap.appendChild(codeView)

        let chartThemeMode = self.resolveEchartsThemePreference()
        self.applyVchartDiagramTheme(wrap, chartHost, chartThemeMode)

        let chart = null
        const remountChart = () => {
          if (chart) {
            try {
              chart.release()
              self._vchartInstances = (self._vchartInstances || []).filter((c) => c !== chart)
            } catch (e) { /* noop */ }
          }
          self.applyVchartDiagramTheme(wrap, chartHost, chartThemeMode)
          try {
            chart = self.initVchartChart(chartHost, chartThemeMode, chartSpec)
            self._vchartInstances.push(chart)
          } catch (e) {
            console.error('VChart init error', e)
            scrollWrap.innerHTML = '<div class="vchart-error-fallback"><span class="mermaid-lazy-hint mermaid-lazy-error">图表渲染失败</span></div>'
          }
        }
        try {
          remountChart()
          if (!chart) return
        } catch (e) {
          console.error('VChart init error', e)
          scrollWrap.innerHTML = '<div class="vchart-error-fallback"><span class="mermaid-lazy-hint mermaid-lazy-error">图表渲染失败</span></div>'
          return
        }

        if (typeof ResizeObserver !== 'undefined') {
          const ro = new ResizeObserver(() => {
            try {
              const rect = chartHost.getBoundingClientRect()
              if (chart && rect.width > 0 && rect.height > 0 && typeof chart.resizeSync === 'function') {
                chart.resizeSync(rect.width, rect.height)
              }
            } catch (err) { /* noop */ }
          })
          ro.observe(chartHost)
          self._vchartResizeObservers.push(ro)
        }

        const toolbar = document.createElement('div')
        toolbar.className = 'diagram-toolbar'
        let viewingCode = false
        const renderToolbar = () => {
          if (viewingCode) {
            toolbar.innerHTML = `
              <span class="diagram-tool-btn" title="返回预览"><i class="el-icon-picture-outline"></i> 返回预览</span>
              <span class="diagram-tool-btn" title="复制代码"><i class="el-icon-document-copy"></i></span>
            `
          } else {
            const themeLabel = chartThemeMode === 'dark' ? '亮色' : '暗色'
            toolbar.innerHTML = `
              <span class="diagram-tool-btn" title="下载图片"><i class="el-icon-download"></i></span>
              <span class="diagram-tool-btn diagram-tool-btn--theme" title="切换为${themeLabel}主题"><i class="el-icon-moon"></i> ${themeLabel}</span>
              <span class="diagram-tool-btn" title="全屏"><i class="el-icon-full-screen"></i></span>
              <span class="diagram-tool-btn" title="查看代码"><i class="el-icon-document"></i> 查看代码</span>
            `
          }
          toolbar.querySelectorAll('.diagram-tool-btn').forEach((btn, idx) => {
            btn.addEventListener('click', () => {
              if (viewingCode) {
                if (idx === 0) {
                  viewingCode = false
                  chartHost.style.display = ''
                  codeView.style.display = 'none'
                  renderToolbar()
                  requestAnimationFrame(() => {
                    try {
                      const rect = chartHost.getBoundingClientRect()
                      chart && chart.resizeSync && chart.resizeSync(rect.width, rect.height)
                    } catch (e) {}
                  })
                } else if (idx === 1) {
                  self.copyCodeToClipboard(code, btn)
                }
              } else {
                if (idx === 0) self.downloadVchartAsImage(chart)
                else if (idx === 1) {
                  chartThemeMode = chartThemeMode === 'dark' ? 'light' : 'dark'
                  remountChart()
                  renderToolbar()
                } else if (idx === 2) self.openVchartFullscreen(chartSpec, chartThemeMode)
                else if (idx === 3) {
                  viewingCode = true
                  chartHost.style.display = 'none'
                  codeView.style.display = 'block'
                  renderToolbar()
                }
              }
            })
          })
        }
        renderToolbar()
        wrap.appendChild(toolbar)
      })
      this.$nextTick(() => this.$emit('diagramRendered'))
    },
    downloadVchartAsImage (chart) {
      if (!chart || typeof chart.getDataURL !== 'function') {
        this.$message && this.$message.warning('无法导出图表')
        return
      }
      Promise.resolve(chart.getDataURL()).then((url) => {
        if (!url) {
          this.$message && this.$message.warning('无法导出图表')
          return
        }
        const ts = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)
        const a = document.createElement('a')
        a.href = url
        a.download = `vchart-${ts}.png`
        a.click()
        this.$message && this.$message.success('图片已下载')
      }).catch((e) => {
        console.error('downloadVchartAsImage', e)
        this.$message && this.$message.error('下载图片失败')
      })
    },
    openVchartFullscreen (spec, themeMode = 'light') {
      if (!spec) {
        this.$message && this.$message.warning('无法获取图表')
        return
      }
      const overlay = document.createElement('div')
      overlay.className = 'diagram-fullscreen-overlay vchart-fullscreen-overlay'
      if (themeMode === 'dark') overlay.classList.add('is-dark')
      const inner = document.createElement('div')
      inner.className = 'diagram-fullscreen-inner vchart-fullscreen-inner'
      const host = document.createElement('div')
      host.className = 'vchart-fullscreen-host'
      if (themeMode === 'dark') host.style.background = '#1e1e1e'
      inner.appendChild(host)
      const closeBtn = document.createElement('button')
      closeBtn.className = 'diagram-fullscreen-close'
      closeBtn.innerHTML = '<i class="el-icon-close"></i> 退出全屏'
      let fsChart = null
      const cleanup = () => {
        try { fsChart && fsChart.release() } catch (e) { /* noop */ }
        fsChart = null
        if (overlay.parentNode) document.body.removeChild(overlay)
        document.body.style.overflow = ''
        window.removeEventListener('resize', onResize)
      }
      const onResize = () => {
        try {
          const rect = host.getBoundingClientRect()
          fsChart && fsChart.resizeSync && fsChart.resizeSync(rect.width, rect.height)
        } catch (e) { /* noop */ }
      }
      closeBtn.onclick = cleanup
      overlay.onclick = (e) => { if (e.target === overlay) cleanup() }
      overlay.appendChild(inner)
      overlay.appendChild(closeBtn)
      document.body.style.overflow = 'hidden'
      document.body.appendChild(overlay)
      try {
        fsChart = this.initVchartChart(host, themeMode, spec)
        window.addEventListener('resize', onResize)
        requestAnimationFrame(() => onResize())
      } catch (e) {
        cleanup()
        this.$message && this.$message.error('全屏图表渲染失败')
      }
    },
    calcFitScale (wrap) {
      const svg = wrap && wrap.querySelector('.diagram-inner .mermaid svg')
      if (!svg) return 1
      const wrapRect = wrap.getBoundingClientRect()
      const svgRect = svg.getBoundingClientRect()
      const pad = 24
      const w = wrapRect.width - pad
      const h = wrapRect.height - pad
      if (w <= 0 || h <= 0 || svgRect.width <= 0 || svgRect.height <= 0) return 1
      const fitScale = Math.min(w / svgRect.width, h / svgRect.height)
      return Math.max(1, fitScale)
    },
    openCodeFullscreen (wrap, codeText, lang) {
      const overlay = document.createElement('div')
      overlay.className = 'code-fullscreen-overlay'
      const inner = document.createElement('div')
      inner.className = 'code-fullscreen-inner'
      inner.innerHTML = `
        <div class="code-fullscreen-header">
          <span class="code-fullscreen-lang">${(lang || 'plaintext')}</span>
          <button class="code-fullscreen-close"><i class="el-icon-close"></i> 退出全屏</button>
        </div>
        <pre class="code-fullscreen-pre"><code>${escapeHtmlForCode(codeText)}</code></pre>
      `
      const closeBtn = inner.querySelector('.code-fullscreen-close')
      closeBtn.onclick = () => {
        document.body.removeChild(overlay)
        document.body.style.overflow = ''
      }
      overlay.appendChild(inner)
      overlay.onclick = (e) => {
        if (e.target === overlay) {
          document.body.removeChild(overlay)
          document.body.style.overflow = ''
        }
      }
      document.body.style.overflow = 'hidden'
      document.body.appendChild(overlay)
    },
    openDiagramFullscreen (wrap) {
      const svg = wrap && wrap.querySelector('.diagram-inner .mermaid svg')
      if (!svg) {
        this.$message && this.$message.warning('无法获取图表')
        return
      }
      const overlay = document.createElement('div')
      overlay.className = 'diagram-fullscreen-overlay'
      const clone = svg.cloneNode(true)
      if (!clone.hasAttribute('viewBox') && svg.getBBox) {
        try {
          const b = svg.getBBox()
          clone.setAttribute('viewBox', `${b.x} ${b.y} ${b.width} ${b.height}`)
        } catch (e) {}
      }
      clone.setAttribute('preserveAspectRatio', 'xMidYMid meet')
      let intrinsicW = 800
      let intrinsicH = 400
      try {
        const bbox = svg.getBBox()
        intrinsicW = bbox.width
        intrinsicH = bbox.height
      } catch (e) {
        const vb = svg.viewBox?.baseVal
        if (vb) { intrinsicW = vb.width; intrinsicH = vb.height }
      }
      clone.style.minWidth = intrinsicW + 'px'
      clone.style.minHeight = intrinsicH + 'px'
      const inner = document.createElement('div')
      inner.className = 'diagram-fullscreen-inner'
      inner.appendChild(clone)
      const closeBtn = document.createElement('button')
      closeBtn.className = 'diagram-fullscreen-close'
      closeBtn.innerHTML = '<i class="el-icon-close"></i> 退出全屏'
      closeBtn.onclick = () => {
        document.body.removeChild(overlay)
        document.body.style.overflow = ''
      }
      overlay.appendChild(inner)
      overlay.appendChild(closeBtn)
      inner.scrollTop = 0
      inner.scrollLeft = 0
      overlay.onclick = (e) => {
        if (e.target === overlay) {
          document.body.removeChild(overlay)
          document.body.style.overflow = ''
        }
      }
      document.body.style.overflow = 'hidden'
      document.body.appendChild(overlay)
    },
    downloadDiagramAsImage (wrap) {
      const svg = wrap && wrap.querySelector('.diagram-inner .mermaid svg')
      if (!svg) {
        this.$message && this.$message.warning('无法获取图表')
        return
      }
      try {
        const serializer = new XMLSerializer()
        let svgStr = serializer.serializeToString(svg)
        const bbox = svg.getBBox ? svg.getBBox() : { width: 800, height: 400 }
        const vb = svg.viewBox?.baseVal
        const intrinsicW = svg.width?.baseVal?.value || vb?.width || bbox.width || 800
        const intrinsicH = svg.height?.baseVal?.value || vb?.height || bbox.height || 400
        const exportScale = Math.max(2, 1200 / intrinsicW, 600 / intrinsicH)
        const w = Math.ceil(intrinsicW * exportScale)
        const h = Math.ceil(intrinsicH * exportScale)
        if (!svgStr.includes('xmlns=')) {
          svgStr = svgStr.replace(/<svg/, '<svg xmlns="http://www.w3.org/2000/svg"')
        }
        svgStr = svgStr.replace(/<svg([^>]*)>/i, (m, attrs) => {
          let a = attrs.replace(/\s(width|height)=["'][^"']*["']/gi, '')
          return `<svg${a} width="${w}" height="${h}">`
        })
        const img = new Image()
        img.onload = () => {
          const canvas = document.createElement('canvas')
          canvas.width = w
          canvas.height = h
          const ctx = canvas.getContext('2d')
          ctx.fillStyle = '#fff'
          ctx.fillRect(0, 0, w, h)
          ctx.drawImage(img, 0, 0, w, h)
          canvas.toBlob(blob => {
            if (!blob) {
              (this.$message && this.$message.error)('生成图片失败')
              return
            }
            const ts = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)
            const filename = `mermaid-diagram-${ts}.png`
            const url = URL.createObjectURL(blob)
            const a = document.createElement('a')
            a.href = url
            a.download = filename
            a.click()
            URL.revokeObjectURL(url)
            (this.$message && this.$message.success)('图片已下载')
          }, 'image/png')
        }
        img.onerror = () => (this.$message && this.$message.error)('下载图片失败')
        img.src = 'data:image/svg+xml;base64,' + btoa(unescape(encodeURIComponent(svgStr)))
      } catch (e) {
        console.error('downloadDiagramAsImage', e)
        (this.$message && this.$message.error)('下载图片失败')
      }
    },
    showCopySuccessState (copyBtn) {
      if (!copyBtn) return
      const originalHtml = copyBtn.innerHTML
      const originalTitle = copyBtn.title || '复制'
      copyBtn.innerHTML = '<i class="el-icon-check"></i>'
      copyBtn.title = '已复制'
      if (copyBtn._copyResetTimer) clearTimeout(copyBtn._copyResetTimer)
      copyBtn._copyResetTimer = setTimeout(() => {
        copyBtn.innerHTML = originalHtml
        copyBtn.title = originalTitle
      }, 3000)
    },
    copyCodeToClipboard (code, copyBtn) {
      const content = code || ''
      if (!content) return
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(content).then(() => {
          this.showCopySuccessState(copyBtn)
        }).catch(() => this.copyCodeFallback(content, copyBtn))
      } else {
        this.copyCodeFallback(content, copyBtn)
      }
    },
    copyCodeFallback (content, copyBtn) {
      const ta = document.createElement('textarea')
      ta.value = content
      document.body.appendChild(ta)
      ta.select()
      const ok = document.execCommand('copy')
      document.body.removeChild(ta)
      if (ok) this.showCopySuccessState(copyBtn)
    }
  }
}
</script>

<style lang="scss" scoped>
.markdown-preview {
  width: 100%;
  word-break: break-word;
}

/* 图片画廊：连续单图段落合并为网格卡片，减少纵向堆叠 */
.markdown-preview::v-deep .markdown-image-gallery {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin: 12px 0;
  width: 100%;
}
.markdown-preview::v-deep .markdown-image-gallery--single {
  grid-template-columns: minmax(0, 1fr);
  max-width: min(100%, 480px);
}
.markdown-preview::v-deep .markdown-image-card {
  border: 1px solid #e5e7eb;
  border-radius: 10px;
  overflow: hidden;
  background: #f8fafc;
  transition: border-color 0.2s ease, box-shadow 0.2s ease, transform 0.2s ease;
}
.markdown-preview::v-deep .markdown-image-card:hover {
  border-color: #c7d2fe;
  box-shadow: 0 4px 14px rgba(99, 102, 241, 0.12);
}
.markdown-preview::v-deep .markdown-image-figure {
  margin: 0;
  display: flex;
  flex-direction: column;
  height: 100%;
}
.markdown-preview::v-deep .markdown-image-media {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #0f172a;
  aspect-ratio: 16 / 9;
  overflow: hidden;
}
.markdown-preview::v-deep .markdown-image-media::after {
  content: '';
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, transparent 55%, rgba(15, 23, 42, 0.35) 100%);
  opacity: 0;
  transition: opacity 0.2s ease;
  pointer-events: none;
}
.markdown-preview::v-deep .markdown-image-card:hover .markdown-image-media::after {
  opacity: 1;
}
.markdown-preview::v-deep .markdown-image-caption {
  padding: 8px 10px;
  font-size: 12px;
  line-height: 1.4;
  color: #4b5563;
  background: #fff;
  border-top: 1px solid #eef0f4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
/* 未归入画廊的散落图片（表格内、段落混排等） */
.markdown-preview::v-deep p:has(> img) {
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
  margin: 10px 0;
}
.markdown-preview::v-deep img {
  max-width: min(100%, 320px);
  max-height: 220px;
  width: auto;
  height: auto;
  object-fit: contain;
  vertical-align: middle;
}
.markdown-preview::v-deep .markdown-image-gallery img {
  display: block;
  width: 100%;
  max-width: 100%;
  max-height: none;
  height: 100%;
  object-fit: contain;
  border-radius: 0;
  background: #0f172a;
}
.markdown-preview::v-deep td img,
.markdown-preview::v-deep th img {
  max-width: min(100%, 240px);
  max-height: 160px;
  display: block;
}
.markdown-preview::v-deep img.markdown-image-zoomable {
  cursor: zoom-in;
  transition: opacity 0.2s ease;
}
.markdown-preview::v-deep .markdown-image-card img.markdown-image-zoomable:hover {
  opacity: 0.94;
}
.markdown-preview::v-deep p:has(> img) img.markdown-image-zoomable:hover {
  opacity: 0.92;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.12);
  border-radius: 6px;
}
@media (max-width: 480px) {
  .markdown-preview::v-deep .markdown-image-gallery {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (min-width: 768px) {
  .markdown-preview::v-deep .markdown-image-gallery:not(.markdown-image-gallery--single) {
    grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  }
}

/* 表格样式：圆角容器、浅灰表头、极细边框、白底数据区，超出时横向滚动 */
.markdown-preview::v-deep .markdown-table-wrap {
  width: 100%;
  margin: 14px 0;
  overflow-x: auto;
  overflow-y: visible;
  -webkit-overflow-scrolling: touch;
  border-radius: 10px;
  border: 1px solid #e8eaef;
  background: #ffffff;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
}
.markdown-preview::v-deep table {
  width: 100%;
  min-width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  border: none;
  border-radius: 10px;
  overflow: hidden;
}
.markdown-preview::v-deep th,
.markdown-preview::v-deep td {
  padding: 12px 16px;
  border: 1px solid #e8eaef;
  text-align: left;
  white-space: normal;
  color: #111827;
}
.markdown-preview::v-deep th {
  background: #f4f5f7;
  font-weight: 600;
  color: #374151;
  border-bottom: 1px solid #e8eaef;
}
.markdown-preview::v-deep tbody tr {
  background: #ffffff;
}
.markdown-preview::v-deep tbody tr:nth-child(even) {
  background: #fafbfc;
}
.markdown-preview::v-deep tbody tr:nth-child(odd) {
  background: #ffffff;
}

/* Mermaid 渲染失败时显示「图片绘制失败」 */
.markdown-preview::v-deep .mermaid-error-fallback {
  min-height: 120px;
  margin: 14px 0;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f8fafc;
  border: 1px dashed #e2e8f0;
  border-radius: 10px;
}
.markdown-preview::v-deep .mermaid-lazy-hint { color: #94a3b8; font-size: 13px; }
.markdown-preview::v-deep .mermaid-lazy-error { color: #ef4444; }
/* 流式渲染时未闭合 mermaid 块的占位（由 preprocessIncompleteMermaidForStreaming 插入） */
.markdown-preview::v-deep .mermaid-streaming-placeholder {
  margin: 14px 0;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 120px;
  background: #f8fafc;
  border: 1px dashed #e2e8f0;
  border-radius: 8px;
}
/* 流式渲染 Mermaid 时的占位提示 */
.markdown-preview::v-deep .mermaid-streaming-wrap {
  margin: 14px 0;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f8fafc;
  border: 1px dashed #e2e8f0;
  border-radius: 10px;
}
.markdown-preview::v-deep .mermaid-placeholder-hint {
  color: #94a3b8;
  font-size: 13px;
}
.markdown-preview::v-deep .mermaid-streaming-fallback .mermaid-placeholder-hint {
  color: #ef4444;
}

/* Mermaid 流程图/图表支持，超出时横向滚动 */
.markdown-preview::v-deep .mermaid {
  display: block;
  margin: 14px 0;
  text-align: center;
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
}

.markdown-preview::v-deep .mermaid svg {
  display: block;
  height: auto;
}
.markdown-preview::v-deep .mermaid .node rect,
.markdown-preview::v-deep .mermaid .node polygon {
  rx: 6;
  ry: 6;
  fill: #eef2ff;
  stroke: #6366f1;
  stroke-width: 1.2px;
}
.markdown-preview::v-deep .mermaid .cluster rect {
  rx: 8;
  ry: 8;
  fill: #e0f2fe;
  stroke: #7dd3fc;
}
.markdown-preview::v-deep .mermaid .edgePath path {
  stroke: #4b5563;
  stroke-width: 1.2px;
}
.markdown-preview::v-deep .mermaid .label {
  color: #111827;
  font-size: 13px;
}
.markdown-preview::v-deep .mermaid .arrowheadPath {
  fill: #4b5563;
}

/* Vditor 原生 echarts 块在 CDN 失败时会留白；替换前也保证可见高度 */
.markdown-preview::v-deep div.language-echarts {
  min-height: 360px;
}
.markdown-preview::v-deep div.language-echarts:not(.echarts-diagram-wrap *) {
  overflow: visible;
}

.markdown-preview::v-deep .echarts-diagram-wrap.is-dark {
  background: #1e1e1e;
  border-color: rgba(255, 255, 255, 0.12);
}
.markdown-preview::v-deep .echarts-diagram-wrap.is-dark .diagram-tool-btn {
  background: rgba(30, 30, 30, 0.92);
  border-color: rgba(255, 255, 255, 0.14);
  color: #e2e8f0;
}
.markdown-preview::v-deep .echarts-diagram-wrap.is-dark .diagram-tool-btn:hover {
  color: #a5b4fc;
  background: rgba(51, 65, 85, 0.95);
  border-color: rgba(165, 180, 252, 0.35);
}

/* ECharts 图表容器 */
.markdown-preview::v-deep .echarts-chart-host {
  width: 100%;
  height: 100%;
  min-height: 360px;
}
.markdown-preview::v-deep .echarts-diagram-wrap {
  min-width: 480px;
}
.markdown-preview::v-deep .echarts-streaming-placeholder,
.markdown-preview::v-deep .echarts-streaming-wrap {
  margin: 14px 0;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 120px;
  background: #f8fafc;
  border: 1px dashed #e2e8f0;
  border-radius: 10px;
}
.markdown-preview::v-deep .echarts-error-fallback {
  min-height: 120px;
  margin: 14px 0;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f8fafc;
  border: 1px dashed #e2e8f0;
  border-radius: 10px;
}

.markdown-preview::v-deep div.language-vchart,
.markdown-preview::v-deep div.language-visactor {
  min-height: 360px;
}
.markdown-preview::v-deep .vchart-diagram-wrap.is-dark {
  background: #1e1e1e;
  border-color: rgba(255, 255, 255, 0.12);
}
.markdown-preview::v-deep .vchart-diagram-wrap.is-dark .diagram-tool-btn {
  background: rgba(30, 30, 30, 0.92);
  border-color: rgba(255, 255, 255, 0.14);
  color: #e2e8f0;
}
.markdown-preview::v-deep .vchart-diagram-wrap.is-dark .diagram-tool-btn:hover {
  color: #a5b4fc;
  background: rgba(51, 65, 85, 0.95);
  border-color: rgba(165, 180, 252, 0.35);
}
.markdown-preview::v-deep .vchart-chart-host {
  width: 100%;
  height: 100%;
  min-height: 360px;
}
.markdown-preview::v-deep .vchart-diagram-wrap {
  min-width: 480px;
}
.markdown-preview::v-deep .vchart-streaming-placeholder,
.markdown-preview::v-deep .vchart-streaming-wrap {
  margin: 14px 0;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 120px;
  background: #f8fafc;
  border: 1px dashed #e2e8f0;
  border-radius: 10px;
}
.markdown-preview::v-deep .vchart-error-fallback {
  min-height: 120px;
  margin: 14px 0;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #f8fafc;
  border: 1px dashed #e2e8f0;
  border-radius: 10px;
}

/* 回答中的图表：固定高度容器 + 工具栏，超出时在图表边框上显示横向滚动条 */
.markdown-preview::v-deep .diagram-scroll-wrap {
  width: 100%;
  max-width: 100%;
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
  margin: 14px 0;
  border-radius: 10px;
  border: 1px solid #e8eaef;
  background: #fff;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
}
.markdown-preview::v-deep .diagram-wrap {
  position: relative;
  width: 100%;
  min-width: 600px;
  height: 480px;
  margin: 0;
  border-radius: 10px;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.markdown-preview::v-deep .diagram-inner {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  transition: transform 0.2s ease;
  cursor: grab;
  user-select: none;
}
.markdown-preview::v-deep .diagram-inner:active {
  cursor: grabbing;
}
.markdown-preview::v-deep .diagram-inner .mermaid {
  margin: 0;
}
.markdown-preview::v-deep .diagram-code-view {
  position: absolute;
  inset: 0;
  z-index: 1;
  overflow: hidden;
}
.markdown-preview::v-deep .diagram-code-view .diagram-code-content {
  width: 100%;
  height: 100%;
  margin: 0;
  padding: 12px 16px;
  overflow: auto;
  font-size: 13px;
  line-height: 1.5;
  background: #f8fafc;
  white-space: pre-wrap;
  word-break: break-all;
  font-family: 'SF Mono', 'Monaco', 'Consolas', monospace;
  box-sizing: border-box;
}
.markdown-preview::v-deep .diagram-toolbar {
  position: absolute;
  top: 8px;
  right: 8px;
  display: flex;
  align-items: center;
  gap: 4px;
  z-index: 3;
}
.markdown-preview::v-deep .diagram-tool-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 8px;
  font-size: 12px;
  color: #606266;
  background: #fff;
  border: 1px solid #e8eaef;
  border-radius: 6px;
  cursor: pointer;
  white-space: nowrap;
  transition: color 0.2s, background 0.2s, border-color 0.2s;
}
.markdown-preview::v-deep .diagram-tool-btn:hover {
  color: #6366f1;
  background: #f5f5ff;
  border-color: #c7d2fe;
}
.markdown-preview::v-deep .diagram-tool-btn i {
  font-size: 14px;
}
.markdown-preview-root {
  width: 100%;
}


/* 代码块优化：容器、语言标签、工具栏 */
.markdown-preview::v-deep .code-block-wrap {
  position: relative;
  margin: 14px 0;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid #334155;
  background: #282c34;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.12);
}
.markdown-preview::v-deep .code-block-wrap--light {
  border-color: #e2e8f0;
  background: #fff;
}
.markdown-preview::v-deep .code-block-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 4px 8px 4px 12px;
  min-height: 36px;
  background: rgba(0, 0, 0, 0.2);
  border-bottom: 1px solid #334155;
}
.markdown-preview::v-deep .code-block-wrap--light .code-block-header {
  background: #f8f8f8;
  border-bottom-color: #e8eaef;
}
.markdown-preview::v-deep .code-block-lang {
  display: inline-block;
  padding: 6px 12px;
  font-size: 12px;
  font-weight: 500;
  color: #94a3b8;
  background: transparent;
  font-family: 'SF Mono', 'Monaco', 'Consolas', monospace;
}
.markdown-preview::v-deep .code-block-wrap--light .code-block-lang {
  color: #606266;
}
.markdown-preview::v-deep .code-block-content {
  position: relative;
  background: #282c34;
}
.markdown-preview::v-deep .code-block-wrap--light .code-block-content {
  background: #ffffff;
}
.markdown-preview::v-deep .code-block-wrap--light .code-block-content pre code {
  color: #334155 !important;
}
.markdown-preview::v-deep .code-block-content.code-block-collapsed {
  max-height: 320px;
  overflow: hidden;
}
.markdown-preview::v-deep .code-block-content.code-block-collapsed .code-block-toggle {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(transparent, rgba(0, 0, 0, 0.4));
  border: none;
  color: #94a3b8;
  font-size: 12px;
  cursor: pointer;
  gap: 4px;
}
.markdown-preview::v-deep .code-block-wrap--light .code-block-content.code-block-collapsed .code-block-toggle {
  background: linear-gradient(transparent, rgba(0, 0, 0, 0.06));
  color: #64748b;
}
.markdown-preview::v-deep .code-block-content:not(.code-block-collapsed) .code-block-toggle {
  position: sticky;
  bottom: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 32px;
  margin-top: 8px;
  background: rgba(0, 0, 0, 0.15);
  border: none;
  color: #94a3b8;
  font-size: 12px;
  cursor: pointer;
  gap: 4px;
  border-radius: 0 0 10px 10px;
}
.markdown-preview::v-deep .code-block-content:not(.code-block-collapsed) .code-block-toggle:hover {
  background: rgba(0, 0, 0, 0.25);
}
.markdown-preview::v-deep .code-block-toggle i {
  font-size: 12px;
}
.markdown-preview::v-deep .code-block-wrap .code-block-content pre {
  margin: 0 !important;
  padding: 36px 80px 14px 16px !important;
  background: transparent !important;
  border: none !important;
  overflow-x: auto;
  -webkit-overflow-scrolling: touch;
}
.markdown-preview::v-deep .code-block-wrap pre code {
  font-family: 'SF Mono', 'Monaco', 'Consolas', 'Liberation Mono', monospace !important;
  font-size: 13px !important;
  line-height: 1.55 !important;
  color: #abb2bf !important;
  background: transparent !important;
  padding: 0 !important;
}
.markdown-preview::v-deep .code-block-toolbar {
  display: flex;
  align-items: center;
  gap: 4px;
  z-index: 2;
}
.markdown-preview::v-deep .code-tool-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 8px;
  font-size: 12px;
  color: #94a3b8;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 6px;
  cursor: pointer;
  white-space: nowrap;
  transition: color 0.2s, background 0.2s;
}
.markdown-preview::v-deep .code-tool-btn:hover {
  color: #e2e8f0;
  background: rgba(255, 255, 255, 0.15);
}
.markdown-preview::v-deep .code-block-wrap--light .code-tool-btn {
  color: #64748b;
  background: rgba(0, 0, 0, 0.05);
  border-color: #e2e8f0;
}
.markdown-preview::v-deep .code-block-wrap--light .code-tool-btn:hover {
  color: #334155;
  background: rgba(0, 0, 0, 0.08);
}
.markdown-preview::v-deep .code-tool-btn i {
  font-size: 14px;
}
/* 无 wrap 时的 fallback（Vditor 原生 pre） */
.markdown-preview::v-deep pre:not(.diagram-inner pre) {
  margin: 14px 0;
  padding: 14px 16px;
  background: #282c34;
  border-radius: 10px;
  border: 1px solid #334155;
  overflow-x: auto;
}
.markdown-preview::v-deep pre code {
  font-family: 'SF Mono', 'Monaco', 'Consolas', monospace;
  font-size: 13px;
  line-height: 1.55;
  color: #abb2bf;
}
.markdown-preview::v-deep :not(pre) > code {
  padding: 2px 6px;
  font-size: 12px;
  background: #f1f5f9;
  color: #6366f1;
  border-radius: 4px;
  border: 1px solid #e2e8f0;
}
.markdown-preview::v-deep .reference-link {
  color: #6366f1;
  cursor: pointer;
  text-decoration: none;
}
.markdown-preview::v-deep .reference-link:hover {
  text-decoration: underline;
}

/* 深色代码块内的进度条 */
.markdown-preview::v-deep .code-block-wrap:not(.code-block-wrap--light) .el-progress {
  margin: 10px 0 0 0;
}
.markdown-preview::v-deep .code-block-wrap:not(.code-block-wrap--light) .el-progress-bar__outer {
  background: #374151 !important;
  border-radius: 6px;
}
.markdown-preview::v-deep .code-block-wrap:not(.code-block-wrap--light) .el-progress-bar__inner {
  background: linear-gradient(90deg, #6b7280 0%, #9ca3af 50%, #d1d5db 100%) !important;
  border-radius: 6px;
  box-shadow: 0 0 8px rgba(209, 213, 219, 0.15);
}
.markdown-preview::v-deep .code-block-wrap:not(.code-block-wrap--light) .el-progress-circle__path {
  stroke: #9ca3af !important;
}
.markdown-preview::v-deep .code-block-wrap:not(.code-block-wrap--light) .el-progress-circle__track {
  stroke: #374151 !important;
}

/* 聊天等场景：去掉 Vditor light 主题默认的标题底边线 + HR，避免多条灰色横线与模型输出的 --- 叠加 */
.markdown-preview.vditor-reset::v-deep h1,
.markdown-preview.vditor-reset::v-deep h2 {
  border-bottom: none !important;
  padding-bottom: 0 !important;
}
.markdown-preview.vditor-reset::v-deep hr {
  display: none !important;
}
/* 视频 / 内嵌网页 */
.markdown-preview::v-deep .markdown-media {
  margin: 12px 0;
  max-width: 100%;
}
.markdown-preview::v-deep .markdown-media-video {
  display: block;
  width: 100%;
  max-height: min(70vh, 560px);
  background: #000;
  border-radius: 8px;
}
.markdown-preview::v-deep .markdown-media--webpage {
  position: relative;
  width: 100%;
  height: auto;
  /* JS 未执行时的兜底比例；正常由 ResizeObserver 写入实际高度 */
  aspect-ratio: 1920 / 920;
  overflow: hidden;
  background: #fff;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  box-sizing: border-box;
}
.markdown-preview::v-deep .markdown-media-iframe {
  position: absolute;
  top: 0;
  left: 0;
  display: block;
  width: 1920px;
  height: 920px;
  border: 0;
  transform-origin: top left;
}
@media (max-width: 768px) {
  .markdown-preview::v-deep .markdown-media-video {
    max-height: 60vh;
  }
}
</style>

<style lang="scss">
/* 全屏 overlay（挂载到 body，非 scoped） */
.diagram-fullscreen-overlay {
  position: fixed;
  inset: 0;
  z-index: 9999;
  background: rgba(0, 0, 0, 0.85);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 48px;
  box-sizing: border-box;
}
.diagram-fullscreen-inner {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  min-width: 0; /* 允许 flex 子项收缩，使 overflow 滚动生效 */
  max-width: calc(100vw - 96px); /* 占满可用宽度，宽图可横向滚动 */
  height: calc(100vh - 96px);
  overflow-x: auto;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;
}
.diagram-fullscreen-inner svg {
  flex: 0 0 auto;
  min-width: 800px;
  min-height: 400px;
  width: auto;
  height: auto;
  max-width: none;
  max-height: none;
  /* margin:auto 让图在容器内水平垂直居中；图大于容器时仍可向左/上滚动到两侧（flex 子项 margin auto 特性） */
  margin: auto;
  background: #fff;
  border-radius: 8px;
}
/* 移动端全屏：占满视口，图表可横向纵向滚动补全展示 */
@media (max-width: 768px) {
  .diagram-fullscreen-overlay {
    padding: 56px 12px 12px;
    padding-top: max(56px, calc(env(safe-area-inset-top) + 48px));
    padding-bottom: max(12px, env(safe-area-inset-bottom));
    padding-left: max(12px, env(safe-area-inset-left));
    padding-right: max(12px, env(safe-area-inset-right));
  }
  .diagram-fullscreen-inner {
    width: 100%;
    height: calc(100vh - 64px);
    height: calc(100dvh - 64px);
    min-height: 0;
    overflow-x: auto;
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
  }
  .diagram-fullscreen-inner svg {
    min-width: 600px;
    min-height: 300px;
  }
  .diagram-fullscreen-close {
    top: max(12px, env(safe-area-inset-top));
    right: max(12px, env(safe-area-inset-right));
  }
}
.diagram-fullscreen-close {
  position: fixed;
  top: 16px;
  right: 16px;
  padding: 8px 16px;
  font-size: 14px;
  color: #fff;
  background: rgba(255, 255, 255, 0.15);
  border: 1px solid rgba(255, 255, 255, 0.3);
  border-radius: 6px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.diagram-fullscreen-close:hover {
  background: rgba(255, 255, 255, 0.25);
}

.echarts-fullscreen-overlay.is-dark {
  background: rgba(0, 0, 0, 0.92);
}
.echarts-fullscreen-overlay.is-dark .echarts-fullscreen-host {
  background: #1e1e1e;
}

.echarts-fullscreen-inner {
  align-items: stretch;
  justify-content: stretch;
}
.echarts-fullscreen-host {
  flex: 1 1 auto;
  width: 100%;
  min-width: 320px;
  min-height: calc(100vh - 120px);
  background: #fff;
  border-radius: 8px;
}

.vchart-fullscreen-overlay.is-dark {
  background: rgba(0, 0, 0, 0.92);
}
.vchart-fullscreen-overlay.is-dark .vchart-fullscreen-host {
  background: #1e1e1e;
}
.vchart-fullscreen-inner {
  align-items: stretch;
  justify-content: stretch;
}
.vchart-fullscreen-host {
  flex: 1 1 auto;
  width: 100%;
  min-width: 320px;
  min-height: calc(100vh - 120px);
  background: #fff;
  border-radius: 8px;
}

/* 代码块全屏 overlay */
.code-fullscreen-overlay {
  position: fixed;
  inset: 0;
  z-index: 9999;
  background: rgba(0, 0, 0, 0.9);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px;
  box-sizing: border-box;
}
.code-fullscreen-inner {
  width: 100%;
  max-width: 900px;
  max-height: calc(100vh - 96px);
  background: #282c34;
  border-radius: 10px;
  border: 1px solid #334155;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}
.code-fullscreen-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 16px;
  background: rgba(0, 0, 0, 0.2);
  border-bottom: 1px solid #334155;
}
.code-fullscreen-lang {
  font-size: 12px;
  font-weight: 500;
  color: #94a3b8;
  font-family: 'SF Mono', 'Monaco', 'Consolas', monospace;
}
.code-fullscreen-close {
  padding: 6px 12px;
  font-size: 13px;
  color: #94a3b8;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 6px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.code-fullscreen-close:hover {
  color: #e2e8f0;
  background: rgba(255, 255, 255, 0.15);
}
.code-fullscreen-pre {
  flex: 1;
  margin: 0;
  padding: 16px;
  overflow: auto;
  font-size: 13px;
  line-height: 1.55;
  color: #abb2bf;
  font-family: 'SF Mono', 'Monaco', 'Consolas', monospace;
  white-space: pre-wrap;
  word-break: break-all;
}

/* Markdown 图片全屏预览 */
.image-fullscreen-overlay {
  position: fixed;
  inset: 0;
  z-index: 9999;
  background: rgba(15, 23, 42, 0.92);
  display: grid;
  grid-template-columns: 56px 1fr 56px;
  grid-template-rows: 1fr auto;
  align-items: center;
  justify-items: center;
  padding: 56px 12px 20px;
  box-sizing: border-box;
  gap: 12px;
}
.image-fullscreen-inner {
  grid-column: 2;
  grid-row: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  min-width: 0;
  max-width: calc(100vw - 136px);
  height: calc(100vh - 120px);
  overflow: auto;
  -webkit-overflow-scrolling: touch;
}
.image-fullscreen-img {
  flex: 0 0 auto;
  max-width: 100%;
  max-height: calc(100vh - 120px);
  width: auto;
  height: auto;
  object-fit: contain;
  margin: auto;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.35);
}
.image-fullscreen-caption {
  grid-column: 1 / -1;
  grid-row: 2;
  max-width: min(720px, calc(100vw - 48px));
  padding: 8px 14px;
  font-size: 13px;
  line-height: 1.5;
  color: #e5e7eb;
  text-align: center;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 8px;
}
.image-fullscreen-nav {
  grid-row: 1;
  width: 44px;
  height: 44px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.12);
  color: #fff;
  font-size: 18px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  transition: background 0.2s ease;
}
.image-fullscreen-nav:hover {
  background: rgba(255, 255, 255, 0.22);
}
.image-fullscreen-nav--prev {
  grid-column: 1;
}
.image-fullscreen-nav--next {
  grid-column: 3;
}
.image-fullscreen-close {
  position: fixed;
  top: 16px;
  right: 16px;
  padding: 8px 16px;
  font-size: 14px;
  color: #fff;
  background: rgba(255, 255, 255, 0.15);
  border: 1px solid rgba(255, 255, 255, 0.3);
  border-radius: 6px;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.image-fullscreen-close:hover {
  background: rgba(255, 255, 255, 0.25);
}
@media (max-width: 768px) {
  .image-fullscreen-overlay {
    grid-template-columns: 40px 1fr 40px;
    padding: 56px 8px 16px;
    padding-top: max(56px, calc(env(safe-area-inset-top) + 48px));
    padding-bottom: max(16px, env(safe-area-inset-bottom));
  }
  .image-fullscreen-inner {
    max-width: calc(100vw - 96px);
    height: calc(100vh - 104px);
    height: calc(100dvh - 104px);
    min-height: 0;
  }
  .image-fullscreen-img {
    max-height: calc(100vh - 104px);
    max-height: calc(100dvh - 104px);
  }
  .image-fullscreen-nav {
    width: 36px;
    height: 36px;
    font-size: 16px;
  }
  .image-fullscreen-close {
    top: max(12px, env(safe-area-inset-top));
    right: max(12px, env(safe-area-inset-right));
  }
}
</style>
