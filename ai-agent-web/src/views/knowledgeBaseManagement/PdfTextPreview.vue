<template>
  <div class="pdf-text-preview" ref="root">
    <div class="pdf-pages" ref="pages"></div>
    <div v-if="state === 'loading'" class="ptp-status">
      <i class="el-icon-loading ptp-status__icon"></i>
      <p>正在加载 PDF 预览…</p>
    </div>
    <div v-else-if="state === 'error'" class="ptp-status ptp-status--error">
      <p class="ptp-status__muted">PDF 预览失败</p>
      <p class="ptp-status__msg" v-if="errMsg">{{ errMsg }}</p>
      <p class="ptp-status__tip">请点击下载查看原文档。</p>
    </div>
  </div>
</template>

<script>
import * as pdfjs from 'pdfjs-dist'
// 注册 pdf.js fake worker（webpack 下走主线程，避免额外 worker 打包配置）
import 'pdfjs-dist/build/pdf.worker.entry'

/**
 * PDF 文本层预览：canvas 渲染 + pdf.js 文本层，支持选中/复制文字。
 * 用于替换 @vue-office/pdf（其内置 pdf.js 只画 canvas、无文本层）。
 *
 * 额外支持从引用跳转定位：
 * - initialPage：渲染完成后滚动到该页（页码定位）；
 * - quote：在文本层 DOM 中归一化搜索引用原文，命中则高亮并滚动到对应页（原文高亮）。
 *   找不到引用时降级用 initialPage（若有），保证不空白滚动。
 */
export default {
  name: 'PdfTextPreview',
  props: {
    // ArrayBuffer（文件字节）或可访问的 http(s) URL
    src: { type: [ArrayBuffer, String], default: null },
    // 定位到第 N 页（>=1），渲染后 scrollIntoView
    initialPage: { type: Number, default: 1 },
    // 引用原文：渲染后在文本层搜该段并高亮定位
    quote: { type: String, default: '' },
    // 引用分段 [{label, target}]（target 为已归一化文本）：存在时按段逐个在文本层搜索，
    // 构建可点击目录（emit quote-sections）并可点击跳转；为空则退回整段 quote 一次定位。
    segments: { type: Array, default: () => [] }
  },
  data() {
    return {
      state: 'loading',
      errMsg: '',
      loadingTask: null,
      pageRenderTasks: [],
      _pdf: null,
      _quoteSections: []
    }
  },
  watch: {
    src: {
      immediate: true,
      handler(v) {
        this.$nextTick(() => this.render(v))
      }
    },
    // quote 分段变化（如换文件/重新跳转）时，在已渲染完成的 PDF 上重新定位
    segments: {
      handler() {
        if (this._pdf && this.state === 'done') this.$nextTick(() => this.locate())
      }
    }
  },
  beforeDestroy() {
    this.cancelRender()
  },
  methods: {
    cancelRender() {
      if (this.loadingTask) {
        try { this.loadingTask.destroy() } catch (e) { /* ignore */ }
        this.loadingTask = null
      }
      if (this.pageRenderTasks && this.pageRenderTasks.length) {
        this.pageRenderTasks.forEach(t => { try { t.cancel() } catch (e) { /* ignore */ } })
        this.pageRenderTasks = []
      }
    },
    async render(src) {
      this.state = 'loading'
      this.errMsg = ''
      this.cancelRender()
      const pagesEl = this.$refs.pages
      if (pagesEl) pagesEl.innerHTML = ''
      if (!src) { this.state = 'error'; return }

      // 注意：pdf.js 会把 data 转移(transfer)给 worker，从而 detach 原 ArrayBuffer。
      // 这里先做一份拷贝，避免把外部传入的 officePreviewSrc 弄成已分离、导致二次打开/复用报 detached。
      let data
      try {
        data = src instanceof ArrayBuffer ? src.slice(0) : await (await fetch(src)).arrayBuffer()
      } catch (e) {
        this.errMsg = '读取文件失败: ' + (e && e.message)
        this.state = 'error'
        return
      }

      try {
        this.loadingTask = pdfjs.getDocument({ data })
        const pdf = await this.loadingTask.promise
        this._pdf = pdf
        const root = this.$refs.root
        const targetWidth = Math.min((root ? root.clientWidth - 24 : 800), 900)

        for (let n = 1; n <= pdf.numPages; n++) {
          const page = await pdf.getPage(n)
          const base = page.getViewport({ scale: 1 })
          const scale = Math.max(targetWidth / base.width, 0.5)
          const viewport = page.getViewport({ scale })

          const wrap = document.createElement('div')
          wrap.className = 'pdf-page'
          wrap.style.cssText =
            'position:relative;margin:0 auto 12px;' +
            `width:${viewport.width}px;height:${viewport.height}px;` +
            'background:#fff;box-shadow:0 2px 12px rgba(0,0,0,.12);flex-shrink:0;'

          const canvas = document.createElement('canvas')
          canvas.width = viewport.width
          canvas.height = viewport.height
          canvas.style.cssText = 'position:absolute;inset:0;'
          wrap.appendChild(canvas)

          // 文本层叠加在 canvas 之上，透明文字可选中/复制
          const textDiv = document.createElement('div')
          textDiv.className = 'textLayer'
          textDiv.style.cssText = 'position:absolute;inset:0;overflow:hidden;'
          wrap.appendChild(textDiv)

          pagesEl.appendChild(wrap)

          const ctx = canvas.getContext('2d')
          const renderTask = page.render({ canvasContext: ctx, viewport })
          this.pageRenderTasks.push(renderTask)
          await renderTask.promise

          try {
            const textContent = await page.getTextContent()
            pdfjs.renderTextLayer({ textContent, container: textDiv, viewport, textDivs: [] })
          } catch (e) { /* 文本层失败不影响画布渲染 */ }

          // 不调用 page.cleanup()：保留页面对象供下面 highlightQuote 复用 getPage/getTextContent
        }
        this.state = 'done'
        this.$nextTick(() => this.locate())
      } catch (e) {
        if (e && e.name === 'RenderingCancelledException') return
        this.errMsg = (e && e.message) || String(e)
        this.state = 'error'
      }
    },
    /** 归一化匹配文本：去空行/空白 + 转小写，使 chunk 原文与文本层抽取对齐 */
    _norm(s) {
      return String(s || '').toLowerCase().replace(/\s+/g, '')
    },
    scrollToPage(n) {
      const pagesEl = this.$refs.pages
      if (!pagesEl) return
      const pageEl = pagesEl.children[Math.max(0, n - 1)]
      if (pageEl) pageEl.scrollIntoView({ behavior: 'smooth', block: 'start' })
    },
    /** 在文本层 DOM 中搜引用原文，命中则高亮 + 定位到该页；返回命中页码或 null */
    async highlightQuote() {
      if (!this.quote || !this._pdf) return null
      const quoteNorm = this._norm(this.quote)
      if (quoteNorm.length < 6) return null
      const pagesEl = this.$refs.pages
      const pdf = this._pdf
      const total = pdf.numPages
      // 引用 chunk 基本落在其所属页（initialPage），优先命中该页可快速定位；未命中再顺次扫其余页
      const ip = Math.max(1, Number(this.initialPage) || 1)
      const order = []
      if (ip <= total) order.push(ip)
      for (let n = 1; n <= total; n++) {
        if (n !== ip) order.push(n)
      }
      for (const n of order) {
        const pageEl = pagesEl.children[n - 1]
        if (!pageEl) continue
        const textLayer = pageEl.querySelector('.textLayer')
        if (!textLayer) continue
        // pdf.js 文本层把连续文本拆成多个 span；按 DOM 顺序拼接并记录每个 span 的字符边界
        const spans = Array.prototype.slice.call(textLayer.querySelectorAll('span'))
        if (!spans.length) continue
        let buf = ''
        const bounds = []
        spans.forEach(sp => {
          const s = this._norm(sp.textContent)
          const st = buf.length
          buf += s
          bounds.push({ el: sp, start: st, end: buf.length })
        })
        const found = buf.indexOf(quoteNorm)
        if (found < 0) continue
        const qEnd = found + quoteNorm.length
        bounds.forEach(b => {
          if (b.end > found && b.start < qEnd) {
            b.el.classList.add('ptp-highlight')
          }
        })
        this.scrollToPage(n)
        return n
      }
      return null
    },
    /** 清掉所有已加的引用高亮类 */
    _clearHighlights() {
      const pagesEl = this.$refs.pages
      if (!pagesEl) return
      pagesEl.querySelectorAll('.ptp-highlight').forEach(el => el.classList.remove('ptp-highlight'))
    },
    /** 在文本层中搜索单个目标归一化文本，命中返回 { page, spans }（被命中的 span 元素）或 null；优先 initialPage 所在页 */
    _searchTarget(target) {
      if (!target || !this._pdf) return null
      const targetNorm = this._norm(target)
      if (targetNorm.length < 4) return null
      const pagesEl = this.$refs.pages
      const total = this._pdf.numPages
      const ip = Math.max(1, Number(this.initialPage) || 1)
      const order = []
      if (ip <= total) order.push(ip)
      for (let n = 1; n <= total; n++) if (n !== ip) order.push(n)
      for (const n of order) {
        const pageEl = pagesEl.children[n - 1]
        if (!pageEl) continue
        const textLayer = pageEl.querySelector('.textLayer')
        if (!textLayer) continue
        const spans = Array.prototype.slice.call(textLayer.querySelectorAll('span'))
        if (!spans.length) continue
        let buf = ''
        const bounds = []
        spans.forEach(sp => {
          const s = this._norm(sp.textContent)
          const st = buf.length
          buf += s
          bounds.push({ el: sp, start: st, end: buf.length })
        })
        const found = buf.indexOf(targetNorm)
        if (found < 0) continue
        const qEnd = found + targetNorm.length
        const hit = []
        bounds.forEach(b => { if (b.end > found && b.start < qEnd) hit.push(b.el) })
        return { page: n, spans: hit }
      }
      return null
    },
    /** 基于 segments 逐段搜索，构建可点击目录项并 emit；不在加载时自动滚动/高亮（由用户点击目录项跳转），与 docx 目录行为一致 */
    async locateSegments() {
      this._quoteSections = []
      for (const seg of this.segments) {
        const target = seg.target || seg.label
        const hit = this._searchTarget(target)
        if (hit) this._quoteSections.push({ label: seg.label || (target || '').slice(0, 24), target, page: hit.page, spans: hit.spans })
      }
      this.$emit('quote-sections', this._quoteSections)
      // 只展示目录卡片，不自动定位；仅当整段引用都未命中时，降级滚到初始页兜底
      if (!this._quoteSections.length) {
        const ip = Number(this.initialPage) || 1
        if (ip > 1) this.scrollToPage(ip)
      }
    },
    /** 点击目录项：跳到该段所在页，并只高亮该段 */
    jumpToSegment(sec) {
      if (!sec || !sec.page) return
      this._clearHighlights()
      if (sec.spans && sec.spans.length) sec.spans.forEach(el => el.classList.add('ptp-highlight'))
      this.scrollToPage(sec.page)
    },
    /** 定位：有 segments 时按段构建目录定位；否则退回整段 quote 命中定位，再降级到初始页 */
    async locate() {
      if (this.segments && this.segments.length) return this.locateSegments()
      const hitPage = await this.highlightQuote()
      if (hitPage != null) return
      const ip = Number(this.initialPage) || 1
      if (ip > 1) this.scrollToPage(ip)
    }
  }
}
</script>

<style>
/* 非 scoped：作用于动态创建的文本层 DOM */
.textLayer {
  position: absolute;
  text-align: initial;
  inset: 0;
  overflow: hidden;
  opacity: 1;
  line-height: 1;
  -webkit-text-size-adjust: none;
  text-size-adjust: none;
  transform-origin: 0 0;
  z-index: 2;
}
.textLayer span,
.textLayer br {
  color: transparent;
  position: absolute;
  white-space: pre;
  cursor: text;
  transform-origin: 0% 0%;
}
.textLayer span.selected {
  background: rgba(64, 158, 255, 0.25);
}
/* 引用原文高亮：透明文字 + 黄底背景，命中 span 盖在 canvas 上 */
.textLayer span.ptp-highlight {
  background: rgba(255, 213, 79, 0.55);
}
.textLayer ::selection {
  background: rgba(64, 158, 255, 0.3);
}
@media screen and (forced-colors: active) {
  .textLayer span {
    forced-color-adjust: none;
  }
}
</style>

<style scoped>
.pdf-text-preview {
  flex: 1 1 0%;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  align-items: safe center; /* 面板比页面窄时回退为起始对齐，右侧变为可滚动而不是被裁掉 */
  padding: 12px;
  box-sizing: border-box;
  background: #f5f7fa;
}
.pdf-pages {
  display: flex;
  flex-direction: column;
  align-items: safe center; /* 同理：页面超宽时不再左右居中裁切，可横向滚动看全 */
}
.ptp-status {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  margin-top: 80px;
  color: #606266;
}
.ptp-status__icon {
  font-size: 24px;
  color: #409eff;
}
.ptp-status p {
  margin: 8px 0 0;
  font-size: 14px;
}
.ptp-status--error {
  color: #909399;
}
.ptp-status__muted {
  color: #606266;
}
.ptp-status__msg {
  color: #f56c6c;
  font-size: 13px;
  max-width: 80%;
  word-break: break-all;
  text-align: center;
}
.ptp-status__tip {
  color: #909399;
}
</style>
