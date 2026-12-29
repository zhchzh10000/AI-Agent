<template>
  <div v-loading="loading" class="sfb">
    <div class="sfb-list">
      <div v-for="group in groups" :key="group.dir" class="sfb-group">
        <div class="sfb-group-title" :title="group.dir">{{ group.dir }}</div>
        <div
          v-for="file in group.files"
          :key="file.path"
          class="sfb-file"
          :class="{ active: selectedPath === file.path }"
          @click="selectFile(file)"
        >
          <span class="sfb-file-name" :title="file.path">{{ fileName(file.path) }}</span>
          <span class="sfb-file-size">{{ formatSize(file.size) }}</span>
          <i
            v-if="file.binary && loadDownload"
            class="el-icon-download sfb-download"
            title="下载"
            @click.stop="downloadFile(file)"
          ></i>
        </div>
      </div>
      <div v-if="!files || files.length === 0" class="sfb-empty">暂无文件</div>
    </div>

    <div class="sfb-preview">
      <template v-if="selectedFile">
        <div class="sfb-preview-head">
          <span class="sfb-preview-path" :title="selectedFile.path">{{ selectedFile.path }}</span>
          <span class="sfb-preview-meta">
            <span v-if="languageLabel" class="sfb-lang">{{ languageLabel }}</span>
            {{ formatSize(selectedFile.size) }}
            <template v-if="selectedFile.sha256"> · {{ selectedFile.sha256.substring(0, 12) }}…</template>
          </span>
        </div>

        <!-- Markdown 文件支持「渲染 / 源码」切换 -->
        <div v-if="isMarkdown && content !== null" class="sfb-view-switch">
          <button
            type="button"
            class="sfb-view-btn"
            :class="{ active: viewMode === 'render' }"
            @click="viewMode = 'render'"
          >渲染</button>
          <button
            type="button"
            class="sfb-view-btn"
            :class="{ active: viewMode === 'source' }"
            @click="viewMode = 'source'"
          >源码</button>
        </div>

        <div v-if="truncated" class="sfb-truncated">内容过长，已截断；完整内容请下载查看。</div>

        <template v-if="content !== null">
          <!-- Markdown 渲染视图 -->
          <div
            v-if="isMarkdown && viewMode === 'render' && !markdownResult.failed"
            class="sfb-markdown-scroll"
          >
            <div v-if="markdownResult.meta.length" class="sfp-frontmatter">
              <div
                v-for="item in markdownResult.meta"
                :key="item.key"
                class="sfp-meta-row"
              >
                <span class="sfp-meta-key">{{ item.key }}</span>
                <span class="sfp-meta-value">{{ item.value }}</span>
              </div>
            </div>
            <div class="sfb-markdown" v-html="markdownResult.html"></div>
          </div>
          <!-- 代码高亮视图 -->
          <pre v-else-if="highlightedHtml !== null" class="sfb-content sfb-code"><code v-html="highlightedHtml"></code></pre>
          <!-- 纯文本 / 源码视图 -->
          <pre v-else class="sfb-content">{{ content }}</pre>
        </template>
        <div v-else class="sfb-placeholder">
          {{ selectedFile.binary ? '二进制文件，请点击右侧下载查看。' : '暂无可预览内容。' }}
        </div>
      </template>
      <div v-else class="sfb-placeholder">选择左侧文件查看内容</div>
    </div>
  </div>
</template>

<script>
import {
  codeLanguageOf,
  highlightSkillCode,
  isMarkdownPath,
  renderSkillMarkdown
} from '@/utils/skillFilePreview'

export default {
  name: 'SkillFileBrowser',
  props: {
    files: {
      type: Array,
      default: () => []
    },
    loadContent: {
      type: Function,
      default: null
    },
    loadDownload: {
      type: Function,
      default: null
    }
  },
  data () {
    return {
      selectedPath: '',
      selectedFile: null,
      content: null,
      truncated: false,
      loading: false,
      /** Markdown 视图模式：渲染 / 源码 */
      viewMode: 'render'
    }
  },
  computed: {
    groups () {
      const map = new Map()
      ;(this.files || []).forEach(file => {
        const path = file.path || ''
        const index = path.lastIndexOf('/')
        const dir = index > 0 ? path.substring(0, index) : '/'
        if (!map.has(dir)) {
          map.set(dir, [])
        }
        map.get(dir).push(file)
      })
      return Array.from(map.entries())
        .sort((a, b) => a[0].localeCompare(b[0]))
        .map(([dir, groupFiles]) => ({
          dir,
          files: groupFiles.sort((a, b) => (a.path || '').localeCompare(b.path || ''))
        }))
    },
    isMarkdown () {
      return !!this.selectedFile && isMarkdownPath(this.selectedFile.path)
    },
    languageLabel () {
      if (!this.selectedFile) return ''
      const language = codeLanguageOf(this.selectedFile.path)
      return language ? language.toUpperCase() : ''
    },
    /** 代码文件高亮结果；Markdown 或无语言标识时返回 null（走纯文本） */
    highlightedHtml () {
      if (this.content === null || this.isMarkdown || !this.selectedFile) return null
      const result = highlightSkillCode(this.content, this.selectedFile.path)
      return result.language ? result.html : null
    },
    /** Markdown 渲染结果（含 frontmatter 与清洗后的 HTML） */
    markdownResult () {
      if (!this.isMarkdown || this.content === null) {
        return { html: '', meta: [], failed: false }
      }
      return renderSkillMarkdown(this.content)
    }
  },
  watch: {
    files: {
      immediate: true,
      handler (list) {
        if (!list || list.length === 0) {
          this.selectedPath = ''
          this.selectedFile = null
          this.content = null
          return
        }
        if (!this.selectedPath || !list.some(file => file.path === this.selectedPath)) {
          this.selectFile(list[0])
        }
      }
    }
  },
  methods: {
    async selectFile (file) {
      this.selectedPath = file.path
      this.selectedFile = file
      this.content = null
      this.truncated = false
      this.viewMode = 'render'
      if (file.binary || !this.loadContent) {
        return
      }
      this.loading = true
      try {
        const result = await this.loadContent(file.path)
        const data = result && result.data !== undefined ? result.data : result
        this.content = data && data.content !== undefined ? data.content : (data || '')
        this.truncated = !!(data && data.truncated)
      } catch (e) {
        this.content = '（读取失败）'
      } finally {
        this.loading = false
      }
    },
    downloadFile (file) {
      if (this.loadDownload) {
        this.loadDownload(file)
      }
    },
    fileName (path) {
      if (!path) {
        return ''
      }
      const index = path.lastIndexOf('/')
      return index >= 0 ? path.substring(index + 1) : path
    },
    formatSize (size) {
      if (size == null) {
        return ''
      }
      const bytes = Number(size)
      if (bytes < 1024) {
        return bytes + ' B'
      }
      if (bytes < 1024 * 1024) {
        return (bytes / 1024).toFixed(1) + ' KB'
      }
      return (bytes / 1024 / 1024).toFixed(1) + ' MB'
    }
  }
}
</script>

<style lang="scss" scoped>
.sfb {
  display: flex;
  gap: 12px;
  min-height: 320px;
  max-height: 520px;
}

.sfb-list {
  flex: 0 0 260px;
  overflow: auto;
  padding: 8px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #fafafa;
}

.sfb-group + .sfb-group {
  margin-top: 10px;
}

.sfb-group-title {
  margin-bottom: 4px;
  overflow: hidden;
  color: #6b7280;
  font-size: 12px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sfb-file {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 5px 6px;
  border-radius: 5px;
  cursor: pointer;
  font-size: 12px;
}

.sfb-file:hover {
  background: #eef2f7;
}

.sfb-file.active {
  color: #2563eb;
  background: #e8f0ff;
}

.sfb-file-name {
  flex: 1 1 auto;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sfb-file-size {
  flex: 0 0 auto;
  color: #9ca3af;
  font-size: 11px;
}

.sfb-download {
  flex: 0 0 auto;
  color: #2563eb;
  cursor: pointer;
}

.sfb-preview {
  display: flex;
  flex: 1 1 auto;
  flex-direction: column;
  min-width: 0;
  padding: 8px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
}

.sfb-preview-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 8px;
  border-bottom: 1px solid #f3f4f6;
  font-size: 12px;
}

.sfb-preview-path {
  overflow: hidden;
  color: #111827;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sfb-preview-meta {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 8px;
  color: #9ca3af;
}

.sfb-lang {
  padding: 1px 6px;
  border-radius: 4px;
  background: #eef2ff;
  color: #4f46e5;
  font-size: 11px;
  letter-spacing: 0.3px;
}

.sfb-view-switch {
  display: flex;
  gap: 4px;
  padding: 8px 0 0;
}

.sfb-view-btn {
  padding: 3px 12px;
  border: 1px solid #e5e7eb;
  border-radius: 5px;
  background: #fff;
  color: #4b5563;
  cursor: pointer;
  font-size: 12px;
  transition: color 0.2s, border-color 0.2s, background 0.2s;
}

.sfb-view-btn:hover {
  color: #2563eb;
  border-color: #bfdbfe;
}

.sfb-view-btn.active {
  background: #e8f0ff;
  border-color: #bfdbfe;
  color: #2563eb;
}

.sfb-truncated {
  margin-top: 6px;
  color: #d97706;
  font-size: 12px;
}

.sfb-content {
  flex: 1 1 auto;
  min-height: 0;
  margin: 8px 0 0;
  padding: 10px;
  overflow: auto;
  border-radius: 6px;
  background: #f9fafb;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

/* 独立代码文件：保留换行与横向滚动 */
.sfb-code {
  background: #f8fafc;
  font-family: 'SF Mono', 'Monaco', 'Consolas', monospace;
}

.sfb-code code {
  font-family: inherit;
  white-space: pre;
}

/* Markdown 渲染区 */
.sfb-markdown-scroll {
  flex: 1 1 auto;
  min-height: 0;
  margin-top: 8px;
  padding: 0 10px 10px;
  overflow: auto;
  border-radius: 6px;
  background: #fff;
  border: 1px solid #f1f3f5;
}

.sfb-markdown {
  color: #1f2937;
  font-size: 13px;
  line-height: 1.7;
  word-break: break-word;
}

.sfb-markdown ::v-deep h1,
.sfb-markdown ::v-deep h2,
.sfb-markdown ::v-deep h3,
.sfb-markdown ::v-deep h4,
.sfb-markdown ::v-deep h5,
.sfb-markdown ::v-deep h6 {
  margin: 18px 0 8px;
  color: #111827;
  font-weight: 600;
  line-height: 1.4;
}

.sfb-markdown ::v-deep h1 {
  padding-bottom: 6px;
  border-bottom: 1px solid #eef0f4;
  font-size: 20px;
}

.sfb-markdown ::v-deep h2 {
  font-size: 17px;
}

.sfb-markdown ::v-deep h3 {
  font-size: 15px;
}

.sfb-markdown ::v-deep h4,
.sfb-markdown ::v-deep h5,
.sfb-markdown ::v-deep h6 {
  font-size: 13px;
}

.sfb-markdown ::v-deep p {
  margin: 8px 0;
}

.sfb-markdown ::v-deep ul,
.sfb-markdown ::v-deep ol {
  margin: 8px 0;
  padding-left: 22px;
}

.sfb-markdown ::v-deep li {
  margin: 3px 0;
}

.sfb-markdown ::v-deep li > ul,
.sfb-markdown ::v-deep li > ol {
  margin: 2px 0;
}

.sfb-markdown ::v-deep blockquote {
  margin: 10px 0;
  padding: 6px 12px;
  border-left: 3px solid #d0d7de;
  background: #f6f8fa;
  color: #4b5563;
}

.sfb-markdown ::v-deep blockquote p {
  margin: 2px 0;
}

.sfb-markdown ::v-deep code {
  padding: 1px 5px;
  border-radius: 4px;
  background: #f3f4f6;
  color: #be185d;
  font-family: 'SF Mono', 'Monaco', 'Consolas', monospace;
  font-size: 12px;
}

.sfb-markdown ::v-deep pre {
  margin: 10px 0;
  padding: 10px 12px;
  overflow: auto;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #f8fafc;
  line-height: 1.6;
}

.sfb-markdown ::v-deep pre code {
  padding: 0;
  background: transparent;
  color: #1f2937;
  font-size: 12px;
  white-space: pre;
}

.sfb-markdown ::v-deep table {
  display: block;
  margin: 10px 0;
  overflow-x: auto;
  border-collapse: collapse;
  font-size: 12px;
}

.sfb-markdown ::v-deep th,
.sfb-markdown ::v-deep td {
  padding: 6px 10px;
  border: 1px solid #e5e7eb;
  text-align: left;
}

.sfb-markdown ::v-deep th {
  background: #f6f8fa;
  color: #374151;
  font-weight: 600;
}

.sfb-markdown ::v-deep a {
  color: #2563eb;
  text-decoration: none;
}

.sfb-markdown ::v-deep a:hover {
  text-decoration: underline;
}

.sfb-markdown ::v-deep hr {
  margin: 14px 0;
  border: none;
  border-top: 1px solid #e5e7eb;
}

.sfb-markdown ::v-deep img {
  max-width: 100%;
}

.sfb-markdown ::v-deep .sfp-image-placeholder {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 4px;
  background: #f3f4f6;
  color: #9ca3af;
  font-size: 12px;
}

/* frontmatter 元信息卡片 */
.sfp-frontmatter {
  margin: 10px 0 4px;
  padding: 8px 12px;
  border: 1px solid #e5e7eb;
  border-radius: 8px;
  background: #f8fafc;
}

.sfp-meta-row {
  display: flex;
  gap: 10px;
  padding: 2px 0;
  font-size: 12px;
  line-height: 1.6;
}

.sfp-meta-key {
  flex: 0 0 96px;
  overflow: hidden;
  color: #6b7280;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sfp-meta-value {
  flex: 1 1 auto;
  color: #374151;
  word-break: break-word;
}

/* highlight.js token 配色（github 浅色风格） */
.sfb ::v-deep .hljs-comment,
.sfb ::v-deep .hljs-quote {
  color: #6a737d;
  font-style: italic;
}

.sfb ::v-deep .hljs-keyword,
.sfb ::v-deep .hljs-selector-tag,
.sfb ::v-deep .hljs-literal,
.sfb ::v-deep .hljs-type {
  color: #d73a49;
}

.sfb ::v-deep .hljs-string,
.sfb ::v-deep .hljs-regexp,
.sfb ::v-deep .hljs-attribute,
.sfb ::v-deep .hljs-template-tag {
  color: #032f62;
}

.sfb ::v-deep .hljs-number,
.sfb ::v-deep .hljs-symbol,
.sfb ::v-deep .hljs-bullet,
.sfb ::v-deep .hljs-link {
  color: #005cc5;
}

.sfb ::v-deep .hljs-title,
.sfb ::v-deep .hljs-section,
.sfb ::v-deep .hljs-name,
.sfb ::v-deep .hljs-selector-id,
.sfb ::v-deep .hljs-selector-class {
  color: #6f42c1;
}

.sfb ::v-deep .hljs-built_in,
.sfb ::v-deep .hljs-variable,
.sfb ::v-deep .hljs-template-variable,
.sfb ::v-deep .hljs-params {
  color: #e36209;
}

.sfb ::v-deep .hljs-meta {
  color: #b31d28;
}

.sfb ::v-deep .hljs-deletion {
  background: #ffeef0;
  color: #b31d28;
}

.sfb ::v-deep .hljs-addition {
  background: #f0fff4;
  color: #22863a;
}

.sfb ::v-deep .hljs-emphasis {
  font-style: italic;
}

.sfb ::v-deep .hljs-strong {
  font-weight: 600;
}

.sfb-placeholder,
.sfb-empty {
  color: #9ca3af;
  font-size: 12px;
}

.sfb-placeholder {
  display: flex;
  flex: 1 1 auto;
  align-items: center;
  justify-content: center;
}

.sfb-empty {
  padding: 12px;
  text-align: center;
}
</style>
