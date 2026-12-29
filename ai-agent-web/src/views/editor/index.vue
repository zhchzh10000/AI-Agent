<template>
  <div class="editor-page" :class="{ 'in-frame': isInFrame }">
    <!-- text类型：文档阅读视图 -->
    <template v-if="isTextType">
      <div class="doc-reader">
        <!-- 标题区 -->
        <div class="doc-header" v-if="formData.title">
          <h1 class="doc-title">{{ formData.title }}</h1>
        </div>
        <!-- 正文内容区 -->
        <div class="doc-body">
          <div class="editor-wrapper editor-page-readonly">
            <Editor v-model="formData.context" :min-height="300" :read-only="true" @click.native="onDocEditorClick" />
          </div>
        </div>

        <!-- 附件区 -->
        <div class="doc-attachments" v-if="fileList.length > 0">
          <div class="attachments-header">
            <i class="el-icon-folder-opened"></i>
            <span>附件</span>
          </div>
          <div class="attachments-list">
            <div class="attachment-chip" v-for="(file, index) in fileList" :key="index" @click="handleDownload(file)">
              <i class="el-icon-document"></i>
              <span class="attachment-name">{{ file.name }}</span>
              <i class="el-icon-download attachment-download"></i>
            </div>
          </div>
        </div>
      </div>
      <el-dialog title="反馈" :visible.sync="dialogVisible" width="30%" :before-close="resetForm">
          <el-input type="textarea" :rows="4"  v-model="dislikeCon" placeholder="请输入" clearable></el-input>
        <span slot="footer" class="dialog-footer">
          <el-button @click="resetForm">取 消</el-button>
          <el-button type="primary" @click="submitForm">提 交</el-button>
        </span>
      </el-dialog>
    </template>

    <!-- 非text类型：文件预览面板 -->
    <div v-else class="preview-panel">
      <div class="preview-header">
        <div class="preview-header-info">
          <span class="file-type-badge" :class="'type-' + (currentFile && currentFile.docType || '')">
            <img v-if="currentFile && currentFile.docType == 'pptx'" src="../../assets/images/pptx.png" alt="" class="file-icon">
            <img v-else-if="currentFile && currentFile.docType == 'pdf'" src="../../assets/images/PDF.png" alt="" class="file-icon">
            <img v-else-if="currentFile && currentFile.docType == 'docx'" src="../../assets/images/docx.png" alt="" class="file-icon">
            <img v-else-if="currentFile && (currentFile.docType == 'xlsx' || currentFile.docType == 'xls')" src="../../assets/images/xlsx.png" alt="" class="file-icon">
            <img v-else-if="currentFile && isImageDocType(currentFile.docType)" src="../../assets/images/text.png" alt="" class="file-icon">
            <img v-else src="../../assets/images/text.png" alt="" class="file-icon">
          </span>
          <span class="file-title">{{ currentFile ? currentFile.title : '' }}</span>
        </div>
        <el-button v-if="false" type="primary" size="small" icon="el-icon-download" @click="handleDownloadFile" class="download-btn">
          下载
        </el-button>
      </div>
      <div class="preview-content" ref="previewContent">
        <div v-if="previewInitializing" class="preview-loading">
          <span class="preview-loader"><span></span><span></span><span></span></span>
          <p>正在加载预览…</p>
        </div>
        <div v-else-if="showExcelLoading" class="preview-loading">
          <span class="preview-loader"><span></span><span></span><span></span></span>
          <p>正在加载表格预览…</p>
        </div>
        <div v-else-if="showExcelTable" class="excel-preview-wrap">
          <p v-if="excelPreview.truncated" class="excel-preview-truncated">仅预览每个工作表前 {{ excelMaxRowsPerSheet }} 行，完整内容请下载文件。</p>
          <el-tabs v-model="excelPreview.activeName" type="border-card" class="excel-preview-tabs">
            <el-tab-pane
              v-for="name in excelPreview.sheetNames"
              :key="name"
              :label="name"
              :name="name"
            >
              <el-table
                :data="excelPreview.rowsBySheet[name] || []"
                border
                stripe
                size="small"
                :height="excelTableHeight"
                class="excel-preview-table"
              >
                <el-table-column
                  v-for="col in (excelPreview.columnsBySheet[name] || [])"
                  :key="name + '-' + col.prop"
                  :prop="col.prop"
                  :label="col.label"
                  :min-width="col.minWidth"
                  show-overflow-tooltip
                />
              </el-table>
            </el-tab-pane>
          </el-tabs>
        </div>
        <div v-else-if="showExcelErrorOnly" class="preview-fallback">
          <p class="preview-fallback-muted">{{ excelPreview.error || 'Excel 预览失败' }}</p>
          <p class="preview-fallback-tip">可下载原始文件查看；若服务端已生成网页预览，生成完成后将自动展示。</p>
        </div>
        <div v-else-if="showImagePreviewPanel" class="image-preview-wrap">
          <img
            :src="previewImageUrl"
            alt="图片预览"
            class="image-preview-img"
            @click="showImagePreviewOverlay"
          />
          <p class="image-preview-hint">点击图片可放大查看</p>
        </div>
        <div v-else-if="showOfficePreview" class="office-preview-wrap">
          <div v-if="officePreviewLoading" class="preview-loading">
            <span class="preview-loader"><span></span><span></span><span></span></span>
            <p>正在加载文档预览…</p>
          </div>
          <vue-office-docx v-else-if="currentPreviewDocType === 'docx' && officePreviewSrc" ref="docxRef" :src="officePreviewSrc" class="office-preview-src" @rendered="onDocxRendered" />
          <vue-office-pptx v-else-if="currentPreviewDocType === 'pptx' && officePreviewSrc" :src="officePreviewSrc" class="office-preview-src" />
          <pdf-text-preview v-else-if="currentPreviewDocType === 'pdf' && officePreviewSrc" ref="pdfRef" :src="officePreviewSrc" class="office-preview-src" :initial-page="initialPage" :quote="quote" :segments="pdfQuoteSegments" @quote-sections="onPdfQuoteSections" />
        </div>
        <iframe v-else-if="previewHtmlPath" ref="previewIframe" :src="getHtmlUrl()" class="preview-iframe" frameborder="0" @load="onIframeLoad"></iframe>
        <div v-else-if="previewStatus === 'failed'" class="preview-fallback">
          <el-alert type="warning" title="网页预览不可用" :description="previewError || 'PDF 转 HTML 失败或服务不可用'" show-icon :closable="false"></el-alert>
          <p class="preview-fallback-tip">文档正文已参与检索时仍可正常使用；请下载原始文件查看版式，或稍后重试预览生成。</p>
          <el-button type="primary" size="small" icon="el-icon-refresh" :loading="previewRetryLoading" @click="handleRetryPreview">重新生成预览</el-button>
        </div>
        <div v-else-if="previewStatus === 'pending'" class="preview-loading">
          <span class="preview-loader"><span></span><span></span><span></span></span>
          <p>网页预览生成中，请稍候…</p>
        </div>
        <div v-else class="preview-fallback">
          <p class="preview-fallback-muted">暂无网页预览</p>
          <p class="preview-fallback-tip">可点击右上角「下载」查看原始文件。</p>
        </div>
      </div>

      <!-- 引用目录卡片：从聊天引用跳转而来时仅展示可点击目录定位到原文位置，不再渲染原文内容 -->
      <transition name="el-fade-in">
        <div v-if="quote && quoteSections.length && !quoteCardClosed && !quoteCardCollapsed" class="quote-card" ref="quoteCard">
          <div class="quote-card__head">
            <span class="quote-card__label">引用目录</span>
            <span class="quote-card__meta" v-if="initialPage > 1">第 {{ initialPage }} 页</span>
            <i class="el-icon-minus quote-card__close" title="收起" @click="quoteCardCollapsed = true"></i>
          </div>
          <div class="quote-card__toc">
            <div class="quote-card__toc-title">点击跳转到原文位置</div>
            <ul class="quote-card__toc-list">
              <li
                v-for="(sec, i) in quoteSections"
                :key="i"
                :class="['quote-card__toc-item', { 'is-active': activeQuoteIndex === i }]"
                @click="jumpToQuoteSection(i)"
              >
                <span class="quote-card__toc-index">{{ i + 1 }}</span>
                <span class="quote-card__toc-text">{{ sec.label || ('第 ' + (i + 1) + ' 段') }}</span>
              </li>
            </ul>
          </div>
        </div>
        <div v-else-if="quote && quoteSections.length && !quoteCardClosed" class="quote-card quote-card--collapsed" title="点击展开引用目录" @click="quoteCardCollapsed = false">
          <i class="el-icon-document quote-card__collapsed-icon"></i>
          <span class="quote-card__collapsed-label">引用目录</span>
          <i class="el-icon-plus quote-card__expand" title="展开"></i>
        </div>
      </transition>
    </div>
  </div>
</template>

<script>
import Editor from '@/components/Editor'
import { data_getInfo, setLike, docDetail, docPreviewRetry } from '@/api/knowledgeBaseManagement'
import { getToken } from '@/utils/auth'
import request from '@/utils/request'
// 在线文档预览：纯前端渲染 docx/pptx/pdf（与知识库列表页预览弹窗一致），替代后端 LibreOffice + pdf2htmlEX
import VueOfficeDocx from '@vue-office/docx'
import '@vue-office/docx/lib/index.css'
import VueOfficePptx from '@vue-office/pptx'
import PdfTextPreview from '../knowledgeBaseManagement/PdfTextPreview.vue'

export default {
  name: 'editor',
  components: {
    Editor,
    VueOfficeDocx,
    VueOfficePptx,
    PdfTextPreview
  },
  data() {
    return {
      // 是否在 iframe 内（引用面板）打开：决定 docx 是否强制贴近容器宽
      isInFrame: false,
      formData: {
        knowId: '',
        title: '',
        context: '', // HTML内容
        content: '', // 纯文本内容
        path: '', // 附件路径
        likeNum: 0,
        dislikeNum: 0
      },
      editorHeight: 760,
      esId: '',
      fileList: [],
      uploadUrl: process.env.VUE_APP_BASE_API + '/common/upload',
      showPlusOne: false,
      showDislikePlusOne: false,
      dialogVisible:false,
      dislikeCon: '',
      // 文件类型相关
      currentFile: null,
      docType: '',
      previewHtmlPath: '',
      previewStatus: '',
      previewError: '',
      previewPollTimer: null,
      previewRetryLoading: false,
      previewFilePath: '',
      isTextType: false,
      excelMaxRowsPerSheet: 2000,
      excelPreview: {
        attempted: false,
        loading: false,
        error: '',
        sheetNames: [],
        activeName: '',
        columnsBySheet: {},
        rowsBySheet: {},
        truncated: false
      },
      // docx/pptx/pdf 纯前端预览（vue-office / pdf.js），字节源与加载态
      officePreviewSrc: null,
      officePreviewLoading: false,
      // 从聊天引用跳转而来：目标页码（PDF 定位到页）与引用原文（高亮 + 兜底卡片）
      initialPage: 1,
      quote: '',
      quoteCardClosed: false,
      quoteCardCollapsed: false,
      // 引用原文在 docx 中定位到的各段落目录（点击跳转，不自动滚动）
      quoteSections: [],
      activeQuoteIndex: -1,
      quoteRoot: null
    }
  },
  computed: {
    uploadHeaders() {
      return {
        Authorization: 'Bearer ' + getToken()
      }
    },
    imageDocMode() {
      if (this.isTextType || !this.currentFile) return false
      return this.isImageDocType(this.currentFile.docType)
    },
    showImagePreviewPanel() {
      return this.imageDocMode && !!this.previewImageUrl
    },
    previewImageUrl() {
      if (!this.previewFilePath) return ''
      const p = this.previewFilePath.trim()
      if (p.startsWith('http')) return p
      if (p.startsWith('/')) return process.env.VUE_APP_BASE_API + p
      return process.env.VUE_APP_BASE_API + '/' + p
    },
    excelDocMode() {
      if (this.isTextType || !this.currentFile) return false
      const t = String(this.currentFile.docType || '').toLowerCase()
      return t === 'xlsx' || t === 'xls'
    },
    showExcelLoading() {
      return this.excelDocMode && this.excelPreview.attempted && this.excelPreview.loading
    },
    showExcelTable() {
      return (
        this.excelDocMode &&
        this.excelPreview.attempted &&
        !this.excelPreview.loading &&
        !this.excelPreview.error &&
        (this.excelPreview.sheetNames || []).length > 0
      )
    },
    showExcelErrorOnly() {
      const ps = String(this.previewStatus || '').toLowerCase().trim()
      return (
        this.excelDocMode &&
        this.excelPreview.attempted &&
        !this.excelPreview.loading &&
        !!this.excelPreview.error &&
        !this.previewHtmlPath &&
        ps !== 'pending'
      )
    },
    excelTableHeight() {
      if (typeof window === 'undefined') return 480
      return Math.max(320, window.innerHeight - 220)
    },
    currentPreviewDocType() {
      if (!this.currentFile) return ''
      return String(this.currentFile.docType || '').toLowerCase()
    },
    officeDocMode() {
      if (this.isTextType || !this.currentFile) return false
      return ['docx', 'pptx', 'pdf'].includes(this.currentPreviewDocType)
    },
    /** docx/pptx/pdf 走 vue-office / pdf.js 前端渲染（加载中或字节就绪即显示，避免异步拉取间隙闪现“预览不可用”） */
    showOfficePreview() {
      return (
        this.officeDocMode &&
        (this.officePreviewLoading || !!this.officePreviewSrc)
      )
    },
    /** 进入页面、docDetail 尚未返回、类型未知时先显示加载态，避免闪现“无法预览/暂无网页预览” */
    previewInitializing() {
      return !this.currentFile
    },
    /** PDF 引用分段（与 docx 目录同一套分段逻辑），供 pdf-text-preview 逐段定位并生成可点击目录 */
    pdfQuoteSegments() {
      return this.quote ? this._quoteSegments(this.quote) : []
    }
  },
  created() {
    this.initData()
    // 引用面板以 iframe 方式打开本页（窄而固定），独立打开则是整页标签。据此区分 docx 是否要强制贴合容器宽。
    this.isInFrame = window.self !== window.top
  },
  beforeDestroy() {
    this.clearPreviewPoll()
  },
  methods: {
    parseAttachments(attachments) {
      if (!attachments) return []
      if (Array.isArray(attachments)) {
        return attachments.map((a, i) => ({
          name: (typeof a === 'object' && a.name) ? a.name : (a.fileName ? a.fileName.split(/[/\\]/).pop() : `文件${i + 1}`),
          fileName: typeof a === 'object' ? (a.fileName || a.url || a.filePath || '') : String(a)
        })).filter(f => f.fileName)
      }
      const paths = String(attachments).split(';').map(p => p.trim()).filter(p => p)
      return paths.map((p, index) => ({
        name: p.split(/[/\\]/).pop() || `文件${index + 1}`,
        fileName: p
      }))
    },
    // 初始化数据
    initData() {
      // 从聊天引用跳转而来：解析定位页码与引用原文（PDF 定位到页 + 高亮，docx 高亮，其余用引用卡片兜底）
      const pn = Number(this.$route.query.pageNumber)
      this.initialPage = pn > 0 ? pn : 1
      this.quote = String(this.$route.query.quote || '').trim()
      // 每次从引用跳转进入，卡片默认展开
      this.quoteCardClosed = false
      this.quoteCardCollapsed = false
      // 目录项按预览类型由 onDocxRendered(为docx) 或 onPdfQuoteSections(为pdf) 填充；先清空避免上个文件的目录残留
      this.quoteSections = []
      // 优先通过 id 获取文件详情（用于判断文件类型）
      if (this.$route.query.id) {
        const fileId = this.$route.query.id
        docDetail(fileId).then(res => {
          if (res && res.code == 200) {
            let data = res.data || {}
            this.currentFile = {
              id: data.id,
              title: data.title,
              docType: data.docType
            }
            this.docType = data.docType || ''
            this.isTextType = this.docType === 'text'
            
            if (!this.isTextType) {
              this.applyPreviewDetail(data)
            } else {
              this.formData = {
                id: data.id,
                knowId: data.knowledgeId, 
                title: data.title,
                context: data.chunks[0].contentFormatted,
                content: data.chunks[0].contentPlain,
                // likeNum: data.likeNum || 0,
                // dislikeNum: data.dislikeNum || 0
              }
              // 回显附件列表（后端字段为 attachments）
              this.fileList = this.parseAttachments(data.attachments || data.path)
              // this.dislikeCon = data.dislikeCon
            }
          } else {
            this.$message.error(res.msg)
          }
        })
      }
    },
    applyPreviewDetail(data) {
      const d = data || {}
      this.previewHtmlPath = d.htmlPath || ''
      this.previewStatus = d.previewStatus != null && d.previewStatus !== '' ? d.previewStatus : ''
      this.previewError = d.previewError || ''

      const storagePath = d.originalFilePath || d.filePath || d.fileName
      this.previewFilePath = storagePath || ''

      const isExcel =
        this.currentFile &&
        ['xlsx', 'xls'].includes(String(this.currentFile.docType || '').toLowerCase())

      if (isExcel && storagePath) {
        this.clearPreviewPoll()
        this.excelPreview.attempted = true
        this.excelPreview.error = ''
        this.excelPreview.sheetNames = []
        this.excelPreview.columnsBySheet = {}
        this.excelPreview.rowsBySheet = {}
        this.excelPreview.truncated = false
        this.loadExcelPreview(storagePath)
        return
      }

      this.resetExcelPreview()

      if (this.imageDocMode && storagePath) {
        this.clearPreviewPoll()
        return
      }

      // docx/pptx/pdf：直接拉源文件字节给 vue-office / pdf.js 前端渲染，无需后端 HTML/LibreOffice 轮询
      if (this.officeDocMode && storagePath) {
        this.clearPreviewPoll()
        this.loadOfficePreview(storagePath)
        return
      }

      if (this.previewHtmlPath || this.previewStatus === 'failed' || this.previewStatus === 'success') {
        this.clearPreviewPoll()
      } else if (this.previewStatus === 'pending' || (this.previewStatus === '' && this.isFileDocType(this.currentFile))) {
        this.startPreviewPoll()
      } else {
        this.clearPreviewPoll()
      }
    },
    resetExcelPreview() {
      this.excelPreview = {
        attempted: false,
        loading: false,
        error: '',
        sheetNames: [],
        activeName: '',
        columnsBySheet: {},
        rowsBySheet: {},
        truncated: false
      }
    },
    normalizeStoragePathForRequest(path) {
      if (!path || typeof path !== 'string') return ''
      const p = path.trim()
      if (!p) return ''
      return p.startsWith('/') ? p : '/' + p
    },
    async loadExcelPreview(storagePath) {
      this.excelPreview.loading = true
      this.excelPreview.error = ''
      try {
        const raw = String(storagePath || '').trim()
        if (/^https?:\/\//i.test(raw)) {
          await this.loadExcelFromUrl(raw)
          return
        }
        const reqUrl = this.normalizeStoragePathForRequest(raw)
        const buf = await request({
          url: reqUrl,
          method: 'get',
          responseType: 'arraybuffer',
          timeout: 120000
        })
        await this.applyExcelArrayBuffer(buf)
      } catch (e) {
        const msg =
          (e && e.message) ||
          (typeof e === 'string' ? e : '') ||
          '无法下载或解析该表格'
        this.excelPreview.error = msg
        if (!this.previewHtmlPath && (this.previewStatus === '' || this.previewStatus === 'pending')) {
          this.startPreviewPoll()
        }
      } finally {
        this.excelPreview.loading = false
      }
    },
    async loadExcelFromUrl(fullUrl) {
      const token = getToken()
      const headers = {}
      if (token) headers.Authorization = 'Bearer ' + token
      const res = await fetch(fullUrl, { method: 'GET', headers, credentials: 'include' })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      const buf = await res.arrayBuffer()
      await this.applyExcelArrayBuffer(buf)
    },
    async applyExcelArrayBuffer(buf) {
      if (!buf || !(buf instanceof ArrayBuffer) || buf.byteLength === 0) {
        throw new Error('文件内容为空')
      }
      const { parseExcelWorkbookToTables } = await import('@/utils/excelFrontendPreview')
      const parsed = await parseExcelWorkbookToTables(buf, {
        maxRowsPerSheet: this.excelMaxRowsPerSheet
      })
      this.excelPreview.sheetNames = parsed.sheetNames || []
      this.excelPreview.activeName = this.excelPreview.sheetNames[0] || ''
      this.excelPreview.columnsBySheet = parsed.columnsBySheet || {}
      this.excelPreview.rowsBySheet = parsed.rowsBySheet || {}
      this.excelPreview.truncated = !!parsed.truncated
      if (!this.excelPreview.sheetNames.length) {
        throw new Error('未解析到工作表')
      }
    },
    isImageDocType(docType) {
      if (!docType) return false
      const t = String(docType).toLowerCase()
      return t === 'image' || ['jpg', 'jpeg', 'png', 'bmp', 'gif'].includes(t)
    },
    isFileDocType(row) {
      if (!row || !row.docType) return false
      const t = String(row.docType).toLowerCase()
      return t !== 'text'
    },
    /** docx/pptx/pdf：拉取源文件字节作为 vue-office / pdf.js 的 :src（ArrayBuffer），内部渲染 */
    async loadOfficePreview(storagePath) {
      this.officePreviewLoading = true
      this.officePreviewSrc = null
      this.previewError = ''
      try {
        const raw = String(storagePath || '').trim()
        if (/^https?:\/\//i.test(raw)) {
          await this.loadOfficeFromUrl(raw)
          return
        }
        const reqUrl = this.normalizeStoragePathForRequest(raw)
        const buf = await request({
          url: reqUrl,
          method: 'get',
          responseType: 'arraybuffer',
          timeout: 120000
        })
        this.applyOfficeArrayBuffer(buf)
      } catch (e) {
        const msg =
          (e && e.message) ||
          (typeof e === 'string' ? e : '') ||
          '无法下载该文档，请点击下载查看'
        this.officePreviewSrc = null
        this.previewError = msg
        // 前端字节预览不可用时，回退到服务端生成的 HTML 预览（若尚未就绪则轮询等待）
        if (!this.previewHtmlPath && (this.previewStatus === '' || this.previewStatus === 'pending')) {
          this.startPreviewPoll()
        }
      } finally {
        this.officePreviewLoading = false
      }
    },
    async loadOfficeFromUrl(fullUrl) {
      const token = getToken()
      const headers = {}
      if (token) headers.Authorization = 'Bearer ' + token
      const res = await fetch(fullUrl, { method: 'GET', headers, credentials: 'include' })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      const buf = await res.arrayBuffer()
      this.applyOfficeArrayBuffer(buf)
    },
    applyOfficeArrayBuffer(buf) {
      if (!buf || !(buf instanceof ArrayBuffer) || buf.byteLength === 0) {
        throw new Error('文件内容为空')
      }
      this.officePreviewSrc = buf
      this.previewError = ''
    },
    /** vue-office-docx 渲染完成后，在其 DOM 中解析引用原文命中的各段落，生成可点击目录（不自动滚动） */
    onDocxRendered () {
      this.$nextTick(() => this.highlightDocxQuote())
    },
    highlightDocxQuote () {
      if (!this.quote) return
      const rootEl = this.$refs.docxRef && this.$refs.docxRef.$el
      if (!rootEl) return
      this.quoteRoot = rootEl
      // 只收集命中段落生成目录，不在渲染时自动滚动/高亮（由用户点击目录项跳转）
      this.quoteSections = this._collectQuoteSections(rootEl, this.quote)
    },
    /** 去除引用原文中的 markdown 装饰（标题井号、加粗/斜体星号、反引号、引用符等），保留源文档实际会有的纯文本 */
    _stripMdChars (s) {
      return String(s || '')
        .replace(/```[\s\S]*?```/g, ' ')
        .replace(/`[^`]*`/g, ' ')
        .replace(/!\[([^\]]*)\]\([^)]*\)/g, '$1')
        .replace(/\[([^\]]*)\]\([^)]*\)/g, '$1')
        .replace(/^\s{0,3}#{1,6}\s+/gm, '')
        .replace(/\*\*([^*]+)\*\*/g, '$1')
        .replace(/(^|[^*])\*([^*]+)\*/g, '$1$2')
        .replace(/__([^_]+)__/g, '$1')
        .replace(/^>\s?/gm, '')
        .replace(/^[-*+]\s+/gm, '')
        .replace(/^\d+\.\s+/gm, '')
    },
    /** DOM 渲染文本归一化：去 markdown + 去空白 + 小写 */
    _normText (s) {
      return this._stripMdChars(s).toLowerCase().replace(/\s+/g, '')
    },
    /** 引用原文归一化：在 DOM 归一化基础上剔除「标题：…」注入前缀（该前缀非源文档内容），使引用能在源文档中命中 */
    _normQuote (s) {
      return this._stripMdChars(s)
        .replace(/标题[:：][^\n]*\n?/g, '\n')
        .toLowerCase().replace(/\s+/g, '')
    },
    /** 拆分引用为实质内容段，返回 [{label, target}]：多段引用每段一项，供目录跳转；段拼不出时退回整段 + 前缀截断 */
    _quoteSegments (quote) {
      const segs = []
      const seen = new Set()
      const push = (label, target) => {
        target = (target || '').trim()
        if (target.length < 4 || seen.has(target)) return
        seen.add(target)
        segs.push({ label: (label || '').trim(), target })
      }
      // 逐实质行拆段（去掉「标题：…」注入前缀；该前缀非源文档内容）
      const rawLines = this._stripMdChars(quote).split('\n').map(l => l.trim()).filter(Boolean)
      for (const line of rawLines) {
        if (/^标题[:：]/.test(line)) continue
        push(line, this._normQuote(line))
      }
      if (segs.length) return segs
      // 无清晰分段（纯段落正文）时退回整段 + 前缀渐进截断
      const full = this._normQuote(quote)
      const cleanFull = this._stripMdChars(quote).replace(/\s+/g, ' ').trim()
      push(cleanFull.slice(0, 60), full)
      ;[60, 40, 24, 12].forEach(n => push(cleanFull.slice(0, n), full.slice(0, n)))
      return segs
    },
    /** 将归一化偏移 [normStart,normEnd) 映射回原始字符串字符下标 */
    _sliceByNorm (raw, normStart, normEnd) {
      let cur = 0
      let start = -1
      let end = -1
      for (let i = 0; i < raw.length; i++) {
        if (/\s/.test(raw[i])) continue
        if (cur === normStart && start === -1) start = i
        if (cur === normEnd - 1) { end = i + 1; break }
        cur++
      }
      if (start === -1) return null
      if (end === -1) end = raw.length
      return { start, end }
    },
    /** 在 docx DOM 中定位引用命中段落，返回 [{label, target}] 目录项（不改动 DOM，不做滚动）。同一位置的相邻小节合并为一个目录项，避免"同一处"重复列出 */
    _collectQuoteSections (root, quote) {
      const segments = this._quoteSegments(quote)
      if (!segments.length) return []
      let buf = ''
      const bounds = []
      const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT)
      let node
      while ((node = walker.nextNode())) {
        if (!node.nodeValue) continue
        const t = this._normText(node.nodeValue)
        const start = buf.length
        buf += t
        bounds.push({ start, end: buf.length, node, norm: t })
      }
      const sections = []
      const usedNodes = new Set()
      for (const seg of segments) {
        const found = buf.indexOf(seg.target)
        if (found < 0) continue
        const qEnd = found + seg.target.length
        // 找覆盖该区间、尚未被占用的首个文本节点（不同段落各自成节点）
        for (const b of bounds) {
          if (b.end <= found || b.start >= qEnd) continue
          if (usedNodes.has(b.node)) continue
          const raw = b.node.nodeValue
          const localStart = Math.max(0, found - b.start)
          const localEnd = Math.min(b.norm.length, qEnd - b.start)
          if (localEnd <= localStart) continue
          const piece = this._sliceByNorm(raw, localStart, localEnd)
          if (!piece) continue
          usedNodes.add(b.node)
          sections.push({ ...seg, node: b.node, piece, found })
          break
        }
      }
      // 按文档位置排序后，把落点过近（同一处）的相邻命中合并：保留最靠前的一项作代表
      sections.sort((a, b) => a.found - b.found)
      const MERGE_GAP = 300 // 归一化字符距离阈值，小于该值视为"同一位置"
      const merged = []
      for (const sec of sections) {
        const last = merged[merged.length - 1]
        if (last && sec.found - last.found < MERGE_GAP) continue
        merged.push(sec)
      }
      return merged
    },
    /** 点击目录项跳转：清掉上一次高亮后，在当前干净 DOM 上重新定位该段并滚动 */
    jumpToQuoteSection (index) {
      const sel = this.quoteSections[index]
      if (!sel) return
      // PDF：交由 pdf-text-preview 跳转到命中页并高亮该段
      if (this.currentPreviewDocType === 'pdf') {
        const pdf = this.$refs.pdfRef
        if (pdf) {
          pdf.jumpToSegment(sel)
          this.activeQuoteIndex = index
        }
        return
      }
      const rootEl = this.quoteRoot || (this.$refs.docxRef && this.$refs.docxRef.$el)
      if (!rootEl) return
      this._clearQuoteMarks(rootEl)
      // 上次高亮已改动节点结构，重新定位避免偏移失效
      const fresh = this._collectQuoteSections(rootEl, this.quote)
      const target = fresh.find(s => s.target === sel.target)
      if (!target) return
      const mark = this._wrapSectionInDom(rootEl, target)
      if (mark) {
        mark.scrollIntoView({ behavior: 'smooth', block: 'center' })
        this.activeQuoteIndex = index
      }
    },
    /** PDF 生成可点击目录项后回填到卡片（结构 { label, target, page, spans }）；加载时不高亮任何项，由用户点击目录跳转 */
    onPdfQuoteSections (sections) {
      this.quoteSections = sections || []
      this.activeQuoteIndex = -1
    },
    /** 清除 docx DOM 中所有引用高亮 <mark>，恢复原文本 */
    _clearQuoteMarks (root) {
      root.querySelectorAll('mark.doc-quote-highlight').forEach(m => {
        const parent = m.parentNode
        if (!parent) return
        while (m.firstChild) parent.insertBefore(m.firstChild, m)
        parent.removeChild(m)
        parent.normalize()
      })
    },
    /** 将某段命中文字用 <mark> 包裹高亮，返回该 <mark> */
    _wrapSectionInDom (root, sec) {
      try {
        const mark = document.createElement('mark')
        mark.className = 'doc-quote-highlight'
        const range = document.createRange()
        range.setStart(sec.node, sec.piece.start)
        range.setEnd(sec.node, sec.piece.end)
        range.surroundContents(mark)
        return mark
      } catch (e) {
        // surroundContents 对跨节点/部分选区可能抛错，跳过，不影响预览
        return null
      }
    },
    startPreviewPoll() {
      this.clearPreviewPoll()
      let n = 0
      const max = 36
      this.previewPollTimer = setInterval(() => {
        n++
        if (!this.currentFile || !this.currentFile.id) {
          this.clearPreviewPoll()
          return
        }
        docDetail(this.currentFile.id).then(res => {
          if (!res || res.code !== 200 || !res.data) return
          const d = res.data
          this.previewHtmlPath = d.htmlPath || ''
          this.previewStatus = d.previewStatus != null && d.previewStatus !== '' ? d.previewStatus : this.previewStatus
          this.previewError = d.previewError || ''
          if (this.previewHtmlPath || this.previewStatus === 'failed' || this.previewStatus === 'success' || n >= max) {
            this.clearPreviewPoll()
          }
        }).catch(() => {})
      }, 5000)
    },
    clearPreviewPoll() {
      if (this.previewPollTimer) {
        clearInterval(this.previewPollTimer)
        this.previewPollTimer = null
      }
    },
    handleRetryPreview() {
      if (!this.currentFile || !this.currentFile.id) return
      this.previewRetryLoading = true
      this.resetExcelPreview()
      docPreviewRetry(this.currentFile.id).then(res => {
        if (res && res.code === 200) {
          this.$message.success(res.msg || '已提交')
          this.previewStatus = 'pending'
          this.previewHtmlPath = ''
          this.previewError = ''
          this.startPreviewPoll()
        } else {
          this.$message.error((res && res.msg) || '请求失败')
        }
      }).catch(() => {
        this.$message.error('重新生成预览失败')
      }).finally(() => {
        this.previewRetryLoading = false
      })
    },

    // 获取HTML文件URL
    getHtmlUrl() {
      if (!this.previewHtmlPath) return ''
      // 构建完整的HTML文件URL
      let htmlUrl = ''
      if (this.previewHtmlPath.startsWith('/')) {
        htmlUrl = process.env.VUE_APP_BASE_API + this.previewHtmlPath + '#pf' + this.$route.query.pageNumber
      } else if (!this.previewHtmlPath.startsWith('http')) {
        htmlUrl = process.env.VUE_APP_BASE_API + '/' + this.previewHtmlPath + '#pf' + this.$route.query.pageNumber
      } else {
        htmlUrl = this.previewHtmlPath
      }
      
      return htmlUrl
    },
    // 更新 path
    updatePath() {
      const paths = this.fileList.filter(f => f.fileName).map(f => f.fileName)
      this.formData.path = paths.join(';')
    },
    // 下载文件
    handleDownload(file) {
      if (file.fileName) {
        const base = process.env.VUE_APP_BASE_API || ''
        const path = file.fileName.startsWith('/') ? file.fileName : '/' + file.fileName
        const downloadUrl = base + path
        const link = document.createElement('a')
        link.href = downloadUrl
        link.target = '_blank'
        link.download = file.name
        document.body.appendChild(link)
        link.click()
        document.body.removeChild(link)
      }
    },
    // 点赞
    handleLike() {
      this.showPlusOne = true
      setLike(this.esId,{
        type: 'like'
      }).then(res => { 
        if (res && res.code == 200) { 
          this.formData.likeNum = res.data.likeNum
          setTimeout(() => {
            this.showPlusOne = false
          }, 600)
        } else {
          this.showPlusOne = false
          this.$message.error(res.msg)
        }
      })
    },
    // 踩
    handleDislike() {
      this.dialogVisible =true
    },
    resetForm(){
      this.dialogVisible =false
    },
    submitForm(){
      this.showDislikePlusOne = true
      setLike(this.esId,{
        type: 'dislike',
        dislikeCon: this.dislikeCon
      }).then(res => { 
        if (res && res.code == 200) { 
          this.formData.dislikeNum = res.data.dislikeNum
          this.dislikeCon = res.data.dislikeCon
          this.dialogVisible =false
          setTimeout(() => {
            this.showDislikePlusOne = false
          }, 600)
        } else {
          this.showDislikePlusOne = false
          this.$message.error(res.msg)
        }
      })
    },
    onDocEditorClick(e) {
      const target = e && e.target
      if (!target || target.tagName !== 'IMG') return
      e.preventDefault()
      e.stopPropagation()
      this.showImagePreview(target)
    },
    // iframe 加载完成后，为其中的图片添加点击放大
    onIframeLoad() {
      this.$nextTick(() => {
        const iframe = this.$refs.previewIframe
        if (!iframe || !iframe.contentDocument) return
        try {
          const doc = iframe.contentDocument
          const imgs = doc.querySelectorAll('img')
          imgs.forEach(img => {
            img.style.cursor = 'pointer'
            img.addEventListener('click', (e) => {
              e.preventDefault()
              this.showImagePreview(img)
            })
          })
        } catch (err) {
          // 跨域时无法访问 iframe 内容，忽略
        }
      })
    },
    /** 从 img 取尽量高清地址（srcset 最大候选 / data-original*），避免预览沿用缩略图 */
    _resolveEditorPreviewImgSrc (el) {
      if (!el || el.tagName !== 'IMG') return ''
      const ds = el.dataset || {}
      if (ds.originalSrc) return ds.originalSrc
      if (ds.original) return ds.original
      const srcset = el.getAttribute('srcset')
      if (srcset) {
        let bestUrl = ''
        let bestW = -1
        srcset.split(',').forEach(part => {
          const seg = part.trim().split(/\s+/).filter(Boolean)
          if (!seg.length) return
          const url = seg[0]
          const desc = seg[1] || ''
          const m = desc.match(/^(\d+)w$/i)
          const w = m ? parseInt(m[1], 10) : 0
          if (w > bestW) {
            bestW = w
            bestUrl = url
          }
        })
        if (bestUrl) return bestUrl
      }
      return el.currentSrc || el.src || ''
    },
    showImagePreviewOverlay() {
      if (this.previewImageUrl) {
        this.showImagePreview(this.previewImageUrl)
      }
    },
    // 图片放大预览弹层（string URL 或 IMG 元素）
    showImagePreview (srcOrImg) {
      const overlay = document.createElement('div')
      overlay.className = 'editor-image-preview-overlay'
      const inner = document.createElement('div')
      inner.className = 'editor-image-preview-inner'
      const img = document.createElement('img')
      const src = typeof srcOrImg === 'string'
        ? srcOrImg
        : this._resolveEditorPreviewImgSrc(srcOrImg)
      img.src = src || ''
      img.alt = '放大预览'
      img.className = 'editor-image-preview-img'
      img.decoding = 'async'
      inner.appendChild(img)
      const closeBtn = document.createElement('button')
      closeBtn.className = 'editor-image-preview-close'
      closeBtn.innerHTML = '<i class="el-icon-close"></i> 关闭'
      const hint = document.createElement('div')
      hint.className = 'editor-image-preview-hint'
      hint.textContent = 'PC: 滚轮缩放，拖拽移动 | 移动端: 双指缩放，单指拖动'
      overlay.appendChild(inner)
      overlay.appendChild(hint)
      overlay.appendChild(closeBtn)
      let scale = 1
      let offsetX = 0
      let offsetY = 0
      let minScale = 1
      let maxScale = 8
      /** 首帧适配视口的缩放比例，用于替代原「scale<=1」语义 */
      let baseFitRef = 1
      let isDragging = false
      let dragStartX = 0
      let dragStartY = 0
      let touchMode = ''
      let lastPinchDistance = 0
      let lastPinchMid = null
      let wheelTimer = null
      const clamp = (v, min, max) => Math.min(max, Math.max(min, v))
      const getPoint = (clientX, clientY) => {
        const rect = inner.getBoundingClientRect()
        return {
          x: clientX - rect.left - rect.width / 2,
          y: clientY - rect.top - rect.height / 2
        }
      }
      const applyTransform = () => {
        img.style.transform = `translate(${offsetX}px, ${offsetY}px) scale(${scale})`
        const zoomedIn = scale > baseFitRef + 0.0001
        img.style.cursor = zoomedIn ? (isDragging ? 'grabbing' : 'grab') : 'zoom-in'
      }
      const zoomAt = (clientX, clientY, nextScale) => {
        const targetScale = clamp(nextScale, minScale, maxScale)
        const p = getPoint(clientX, clientY)
        const ratio = targetScale / scale
        offsetX = p.x - (p.x - offsetX) * ratio
        offsetY = p.y - (p.y - offsetY) * ratio
        scale = targetScale
        if (scale <= baseFitRef + 0.0001) {
          offsetX = 0
          offsetY = 0
        }
        applyTransform()
      }
      const getTouchDistance = (t1, t2) => {
        const dx = t1.clientX - t2.clientX
        const dy = t1.clientY - t2.clientY
        return Math.hypot(dx, dy)
      }
      const getTouchMid = (t1, t2) => ({
        x: (t1.clientX + t2.clientX) / 2,
        y: (t1.clientY + t2.clientY) / 2
      })
      const onWheel = (e) => {
        e.preventDefault()
        if (wheelTimer) clearTimeout(wheelTimer)
        img.style.transition = 'transform 0.06s linear'
        const factor = Math.exp(-e.deltaY * 0.002)
        zoomAt(e.clientX, e.clientY, scale * factor)
        wheelTimer = setTimeout(() => {
          img.style.transition = ''
        }, 80)
      }
      const onMouseDown = (e) => {
        if (scale <= baseFitRef + 0.0001) return
        e.preventDefault()
        isDragging = true
        dragStartX = e.clientX - offsetX
        dragStartY = e.clientY - offsetY
        applyTransform()
      }
      const onMouseMove = (e) => {
        if (!isDragging) return
        e.preventDefault()
        offsetX = e.clientX - dragStartX
        offsetY = e.clientY - dragStartY
        applyTransform()
      }
      const onMouseUp = () => {
        isDragging = false
        applyTransform()
      }
      const onTouchStart = (e) => {
        if (e.touches.length === 2) {
          touchMode = 'pinch'
          lastPinchDistance = getTouchDistance(e.touches[0], e.touches[1])
          lastPinchMid = getTouchMid(e.touches[0], e.touches[1])
          return
        }
        if (e.touches.length === 1 && scale > baseFitRef + 0.0001) {
          touchMode = 'drag'
          dragStartX = e.touches[0].clientX - offsetX
          dragStartY = e.touches[0].clientY - offsetY
        }
      }
      const onTouchMove = (e) => {
        if (e.touches.length === 2) {
          e.preventDefault()
          const dist = getTouchDistance(e.touches[0], e.touches[1])
          const mid = getTouchMid(e.touches[0], e.touches[1])
          if (lastPinchDistance > 0) {
            const factor = dist / lastPinchDistance
            zoomAt(mid.x, mid.y, scale * factor)
          }
          if (lastPinchMid && scale > baseFitRef + 0.0001) {
            offsetX += mid.x - lastPinchMid.x
            offsetY += mid.y - lastPinchMid.y
            applyTransform()
          }
          lastPinchDistance = dist
          lastPinchMid = mid
          return
        }
        if (e.touches.length === 1 && touchMode === 'drag' && scale > baseFitRef + 0.0001) {
          e.preventDefault()
          offsetX = e.touches[0].clientX - dragStartX
          offsetY = e.touches[0].clientY - dragStartY
          applyTransform()
        }
      }
      const onTouchEnd = () => {
        if (scale <= baseFitRef + 0.0001) {
          offsetX = 0
          offsetY = 0
        }
        if (touchMode === 'pinch') {
          lastPinchDistance = 0
          lastPinchMid = null
        }
        if (touchMode !== 'pinch') touchMode = ''
        applyTransform()
      }
      const close = () => {
        document.removeEventListener('mousemove', onMouseMove)
        document.removeEventListener('mouseup', onMouseUp)
        document.removeEventListener('keydown', onKeyDown)
        inner.removeEventListener('wheel', onWheel)
        inner.removeEventListener('mousedown', onMouseDown)
        inner.removeEventListener('touchstart', onTouchStart)
        inner.removeEventListener('touchmove', onTouchMove)
        inner.removeEventListener('touchend', onTouchEnd)
        inner.removeEventListener('touchcancel', onTouchEnd)
        if (wheelTimer) clearTimeout(wheelTimer)
        document.body.removeChild(overlay)
        document.body.style.overflow = ''
      }
      const onKeyDown = (e) => {
        if (e.key === 'Escape') close()
      }
      inner.addEventListener('wheel', onWheel, { passive: false })
      inner.addEventListener('mousedown', onMouseDown)
      inner.addEventListener('touchstart', onTouchStart, { passive: true })
      inner.addEventListener('touchmove', onTouchMove, { passive: false })
      inner.addEventListener('touchend', onTouchEnd)
      inner.addEventListener('touchcancel', onTouchEnd)
      document.addEventListener('mousemove', onMouseMove)
      document.addEventListener('mouseup', onMouseUp)
      document.addEventListener('keydown', onKeyDown)
      closeBtn.onclick = close
      overlay.onclick = (e) => { if (e.target === overlay) close() }
      document.body.style.overflow = 'hidden'
      document.body.appendChild(overlay)
      img.style.opacity = '0'
      let layoutDone = false
      const applyNaturalLayout = () => {
        if (layoutDone) return
        const nw = img.naturalWidth
        const nh = img.naturalHeight
        if (!nw || !nh) {
          img.style.opacity = '1'
          applyTransform()
          return
        }
        layoutDone = true
        img.style.width = nw + 'px'
        img.style.height = nh + 'px'
        img.style.maxWidth = 'none'
        img.style.maxHeight = 'none'
        const applyFit = () => {
          const vw = window.innerWidth
          const isNarrow = vw <= 768
          const maxUpscale = isNarrow ? 10 : 8
          let cw = inner.clientWidth
          let ch = inner.clientHeight
          if (cw < 2 || ch < 2) {
            const padX = isNarrow ? 16 : 96
            const padBottom = isNarrow ? 132 : 200
            cw = Math.max(100, vw - padX * 2)
            ch = Math.max(100, window.innerHeight - padBottom)
          }
          const fitW = cw / nw
          const fitH = ch / nh
          let fitContain = Math.min(fitW, fitH, maxUpscale)
          fitContain *= 0.998
          const baseFit = fitContain
          baseFitRef = baseFit
          scale = baseFit
          minScale = Math.min(baseFit * 0.35, baseFit)
          maxScale = baseFit * 8
          offsetX = 0
          offsetY = 0
          img.style.opacity = '1'
          applyTransform()
        }
        requestAnimationFrame(() => {
          requestAnimationFrame(applyFit)
        })
      }
      img.onload = applyNaturalLayout
      img.onerror = () => {
        img.style.opacity = '1'
        applyTransform()
      }
      if (img.complete && img.naturalWidth > 0) {
        applyNaturalLayout()
      }
      applyTransform()
    },
    handleDownloadFile() {
      if (!this.currentFile) {
        this.$message.warning('当前没有可下载的文件')
        return
      }
      
      // 从 docDetail 接口返回的数据中获取原始文件路径
      docDetail(this.currentFile.id).then(res => {
        if(res && res.code == 200){
          const data = res.data || {}
          const originalFilePath = data.originalFilePath || data.filePath || data.fileName
          
          if (!originalFilePath) {
            this.$message.error('文件路径不存在')
            return
          }
          
          // 构建完整的下载 URL
          let downloadUrl = ''
          if (originalFilePath.startsWith('/')) {
            downloadUrl = process.env.VUE_APP_BASE_API + originalFilePath
          } else if (!originalFilePath.startsWith('http')) {
            downloadUrl = process.env.VUE_APP_BASE_API + '/' + originalFilePath
          } else {
            downloadUrl = originalFilePath
          }
          
          // 创建临时链接并触发下载
          const link = document.createElement('a')
          link.href = downloadUrl
          link.download = this.currentFile.title // 设置下载文件名
          link.style.display = 'none'
          document.body.appendChild(link)
          link.click()
          document.body.removeChild(link)
        } else {
          this.$message.error(res.msg)
        }
      }).catch(err => {
        this.$message.error('获取文件信息失败')
        console.error(err)
      })
    }
  }
}
</script>

<style lang="scss" scoped>
.editor-page {
  width: 100%;
  min-height: 100vh;
  padding: 28px 40px 40px;
  background: #f7f8fa;
  box-sizing: border-box;
  overflow-y: auto;
  display: flex;
  flex-direction: column;

  @media (max-width: 768px) {
    padding: 16px 20px 24px;
  }
}

/* ========== 文本文档阅读模式 ========== */
.doc-reader {
  max-width: 900px;
  width: 100%;
  margin: 0 auto;
  background: transparent;
  border-radius: 0;
  box-shadow: none;
  overflow: hidden;
  border: none;
  animation: docFadeIn 0.3s ease;

  @media (max-width: 768px) {
    border-radius: 0;
  }
}

@keyframes docFadeIn {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.doc-header {
  padding: 40px 36px 26px;
  border-bottom: none;

  @media (max-width: 768px) {
    padding: 28px 20px 22px;
  }
}

.doc-title {
  margin: 0;
  font-size: 30px;
  font-weight: 800;
  color: #111827;
  line-height: 1.3;
  letter-spacing: -0.5px;

  // 标题上方的靛蓝渐变强调线
  &::before {
    content: "";
    display: block;
    width: 44px;
    height: 4px;
    margin-bottom: 18px;
    border-radius: 2px;
    background: linear-gradient(90deg, #6366f1, #818cf8);
  }
}

.doc-body {
  padding: 0 36px;

  @media (max-width: 768px) {
    padding: 0 20px;
  }
}

.editor-wrapper {
  margin: 0;
  border: none;
  border-radius: 0;
}

/* 仅本页：隐藏编辑器工具栏，内容随高度展开不内滚 */
.editor-page-readonly {
  ::v-deep .ql-toolbar {
    display: none !important;
  }
  ::v-deep .ql-container {
    border: none !important;
    overflow: visible !important;
  }
  ::v-deep .ql-editor {
    padding: 4px 0 40px;
    font-size: 15px;
    line-height: 1.8;
    color: #374151;
    word-break: break-word;

    // 块级元素统一间距
    > * + * { margin-top: 1em; }

    p { margin: 0; }

    h1, h2, h3, h4, h5, h6 {
      margin: 0;
      font-weight: 700;
      line-height: 1.35;
      color: #111827;
      letter-spacing: -0.2px;
    }
    h1 { font-size: 24px; }
    h2 { font-size: 20px; }
    h3 { font-size: 17px; }
    h4, h5, h6 { font-size: 15px; }

    strong { color: #111827; font-weight: 600; }

    a {
      color: #4f46e5;
      text-decoration: none;
      border-bottom: 1px solid #c7d2fe;
      &:hover { border-bottom-color: #4f46e5; }
    }

    ul, ol { margin: 0; padding-left: 1.4em; }
    li { margin: 0.25em 0; }
    li > p { margin: 0; }

    blockquote {
      margin: 0;
      padding: 4px 16px;
      border-left: 3px solid #6366f1;
      background: #eef2ff;
      border-radius: 0 8px 8px 0;
      color: #374151;
      > p { margin: 0; }
    }

    code {
      padding: 2px 6px;
      border-radius: 4px;
      background: #eef2ff;
      color: #4338ca;
      font-size: 0.9em;
      font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, "Courier New", monospace;
    }

    pre {
      margin: 0;
      padding: 14px 16px;
      background: #f8fafc;
      border: 1px solid #eef2f6;
      border-radius: 8px;
      overflow-x: auto;
      color: #374151;
      font-size: 13px;
      line-height: 1.6;
      font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, "Courier New", monospace;
      code { padding: 0; background: none; color: inherit; }
    }

    img {
      cursor: zoom-in;
      max-width: 100%;
      height: auto;
      border-radius: 8px;
    }

    hr {
      margin: 0;
      border: none;
      border-top: 1px solid #eef2f6;
    }
  }
  ::v-deep .editor {
    height: auto !important;
    min-height: 300px;
  }
}

/* 附件区 */
.doc-attachments {
  padding: 20px 36px 32px;
  border-top: none;
  background: transparent;

  @media (max-width: 768px) {
    padding: 16px 20px 24px;
  }
}

.attachments-header {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: #6b7280;
  margin-bottom: 14px;
  i {
    font-size: 18px;
    color: #6366f1;
  }
}

.attachments-list {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.attachment-chip {
  display: inline-flex;
  align-items: center;
  padding: 10px 16px;
  background: #fff;
  border: 1px solid #eef2f6;
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.2s;
  font-size: 13px;

  .el-icon-document {
    color: #6366f1;
    margin-right: 10px;
    font-size: 16px;
  }

  .attachment-name {
    color: #374151;
    max-width: 220px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .attachment-download {
    margin-left: 12px;
    color: #9ca3af;
    font-size: 14px;
    transition: color 0.2s;
  }

  &:hover {
    border-color: #6366f1;
    box-shadow: 0 2px 8px rgba(99, 102, 241, 0.12);
    .attachment-download {
      color: #6366f1;
    }
  }
}

/* ========== 文件预览模式（PDF/docx/pptx 等） ========== */
.preview-panel {
  flex: 1;
  min-height: 0;
  width: 100%;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
  background: transparent;
  border-radius: 0;
  box-shadow: none;
  border: none;
  animation: docFadeIn 0.3s ease;
}

.preview-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 24px;
  background: transparent;
  border-bottom: none;
  flex-shrink: 0;
}

.preview-header-info {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.file-type-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 10px;
  background: linear-gradient(135deg, #f5f7fa 0%, #eef2f6 100%);
  flex-shrink: 0;

  .file-icon {
    width: 24px;
    height: 24px;
  }
}

.file-title {
  font-size: 16px;
  font-weight: 600;
  color: #111827;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.download-btn {
  flex-shrink: 0;
}

.preview-content {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  justify-content: flex-start;
  background: transparent;
  padding: 24px;
  box-sizing: border-box;
}

.excel-preview-wrap {
  flex: 1 1 0%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
  border-radius: 8px;
  padding: 12px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
  box-sizing: border-box;
}

.excel-preview-truncated {
  margin: 0 0 8px;
  font-size: 12px;
  color: #6b7280;
  flex-shrink: 0;
}

.excel-preview-tabs {
  flex: 1 1 0%;
  min-height: 0;
  display: flex;
  flex-direction: column;

  ::v-deep .el-tabs__header {
    flex-shrink: 0;
  }

  ::v-deep .el-tabs__content {
    flex: 1 1 0%;
    min-height: 0;
    padding: 8px 0 0;
    overflow: hidden;
  }

  ::v-deep .el-tab-pane {
    height: 100%;
  }
}

.excel-preview-table {
  width: 100%;
}

.preview-iframe {
  width: 100%;
  flex: 1 1 auto;
  min-height: calc(100vh - 140px);
  background: #fff;
  border: none;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
}

.image-preview-wrap {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-start;
  overflow: auto;
  padding: 16px;
  background: #fff;
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
  min-height: calc(100vh - 140px);
}

.image-preview-img {
  max-width: 100%;
  height: auto;
  cursor: zoom-in;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
}

.image-preview-hint {
  margin: 12px 0 0;
  font-size: 13px;
  color: #9ca3af;
}

.preview-loading {
  width: 100%;
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  color: #6b7280;
  font-size: 14px;
  gap: 14px;

  .preview-loader {
    display: inline-flex;
    gap: 6px;
    align-items: center;

    span {
      width: 8px;
      height: 8px;
      border-radius: 50%;
      background: #818cf8;
      animation: preview-loader-bounce 1.2s infinite ease-in-out both;

      &:nth-child(2) { animation-delay: 0.15s; }
      &:nth-child(3) { animation-delay: 0.3s; }
    }
  }

  p {
    margin: 0;
    color: #9ca3af;
    letter-spacing: 0.3px;
  }
}

@keyframes preview-loader-bounce {
  0%, 80%, 100% { transform: scale(0.6); opacity: 0.4; }
  40% { transform: scale(1); opacity: 1; }
}

.preview-fallback {
  padding: 24px;
  max-width: 560px;
  margin: 40px auto;
}
.preview-fallback-tip {
  margin: 16px 0;
  color: #606266;
  font-size: 14px;
  line-height: 1.6;
}
.preview-fallback-muted {
  color: #909399;
  font-size: 15px;
  margin: 0 0 8px 0;
}

.office-preview-wrap {
  flex: 1 1 0%;
  min-height: 0;
  width: 100%;
  padding: 12px;
  box-sizing: border-box;
  overflow: auto;
  background: #f5f7fa;
  display: flex;
  justify-content: safe center; /* 容器比文档窄时回退为起始对齐，右侧可滚动而不是被裁掉 */
  // 把 docx 内容自身的 position/z-index 困在本层，避免其内联定位元素盖住引用原文卡片
  isolation: isolate;

  .office-preview-src {
    width: 100%;
    min-width: 0; // 允许 flex 项收缩到容器宽度，配合下方图片自适应
  }
  // vue-office 内嵌图片结构为 span>div(inline-block)>img，div 宽度随图片本身（shrink-to-fit），
  // 所以仅给 img 设 max-width:100% 无效——max-width 会解析到图片自身宽度，仍撑破容器被裁切。
  // 需把包图的 span 改成可收缩的 inline-block，并对 span 及其所有后代沿 max-width:100% 逐层收紧，
  // 图片才会等比缩到容器宽，实现"宽度跟屏幕自适应、不再裁一部分"。
  ::v-deep span:has(img) {
    display: inline-block !important;
  }
  ::v-deep span:has(img),
  ::v-deep span:has(img) * {
    max-width: 100% !important;
  }
  ::v-deep img {
    max-width: 100% !important;
    height: auto !important;
  }
  // 兜底：vue-office 给 section.docx 设了 overflow:hidden，个别特殊图片结构若仍无法收缩会被裁掉且不能滚动；
  // 放开横向滚动，保证至少能左右滑动看全图。
  ::v-deep section.docx {
    overflow-x: auto !important;
  }
}

/* 引用面板（iframe 内打开）场景：docx 默认按纸张“自然页宽”渲染，容器比页宽窄时右侧文字被裁。
   仅在 iframe 中强制 section 贴近容器宽（文本随容器折行），独立打开的整页保留自然页宽居中。 */
.editor-page.in-frame {
  ::v-deep section.docx {
    width: 100% !important;
    max-width: 100% !important;
    overflow-x: auto !important;
  }
}

/* 引用目录卡片：固定在视口左上·内容区（越过左侧页边距对齐内容起点），预览面板随 docx 长文档撑高时仍可见 */
.quote-card {
  position: fixed;
  left: 40px;
  top: 16px;
  z-index: 3000;
  max-width: 46%;
  max-height: 40%;
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid #eef2f6;
  border-radius: 10px;
  box-shadow: 0 6px 24px rgba(15, 23, 42, 0.14);
  overflow: hidden;

  &__head {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 8px 12px;
    background: #eef2ff;
    border-bottom: 1px solid #c7d2fe;
    flex-shrink: 0;
  }
  &__label {
    font-size: 13px;
    font-weight: 600;
    color: #4f46e5;
  }
  &__meta {
    font-size: 12px;
    color: #818cf8;
  }
  &__close {
    margin-left: auto;
    cursor: pointer;
    color: #909399;
    font-size: 14px;
    &:hover { color: #606266; }
  }
  &__toc {
    padding: 6px 12px;
    border-bottom: 1px dashed #eef2f6;
    max-height: 45%;
    overflow: auto;
    flex-shrink: 0;
  }
  &__toc-title {
    font-size: 12px;
    color: #4f46e5;
    margin-bottom: 4px;
  }
  &__toc-list {
    margin: 0;
    padding: 0;
    list-style: none;
  }
  &__toc-item {
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 4px 6px;
    border-radius: 4px;
    cursor: pointer;
    font-size: 13px;
    color: #4b5563;
    line-height: 1.4;
    &:hover { background: #f5f7fa; }
    &.is-active {
      background: #eef2ff;
      color: #4f46e5;
      font-weight: 600;
    }
  }
  &__toc-index {
    flex-shrink: 0;
    width: 18px;
    height: 18px;
    border-radius: 50%;
    background: #f0f2f5;
    color: #909399;
    font-size: 11px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    .is-active & { background: #c7d2fe; color: #4f46e5; }
  }
  &__toc-text {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  // 收起态：浮动小胶囊，点击展开
  &--collapsed {
    position: fixed;
    left: 40px;
    top: 16px;
    z-index: 3000;
    display: inline-flex;
    align-items: center;
    gap: 8px;
    max-width: none;
    max-height: none;
    padding: 8px 14px;
    background: #fff;
    border: 1px solid #eef2f6;
    border-radius: 20px;
    box-shadow: 0 1px 3px rgba(15, 23, 42, 0.08);
    cursor: pointer;
    &:hover { border-color: #c7d2fe; box-shadow: 0 4px 20px rgba(79, 70, 229, 0.14); }
  }
  &__collapsed-icon {
    color: #4f46e5;
    font-size: 14px;
  }
  &__collapsed-label {
    font-size: 13px;
    font-weight: 600;
    color: #4f46e5;
  }
  &__expand {
    cursor: pointer;
    color: #909399;
    font-size: 14px;
    &:hover { color: #606266; }
  }
}
</style>

<style lang="scss">
/* 图片放大预览 overlay（iframe 模式使用，挂载到 body） */
.editor-image-preview-overlay {
  position: fixed;
  inset: 0;
  z-index: 9999;
  background: rgba(0, 0, 0, 0.9);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 48px;
  box-sizing: border-box;
  cursor: pointer;
}
@media (max-width: 768px) {
  .editor-image-preview-overlay {
    padding: 12px 12px 20px;
  }
  .editor-image-preview-hint {
    font-size: 12px;
    padding: 0 8px;
  }
  .editor-image-preview-close {
    margin-top: 10px;
    padding: 10px 20px;
    font-size: 15px;
  }
}
.editor-image-preview-inner {
  flex: 1;
  min-width: 0;
  min-height: 0;
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: auto;
  -webkit-overflow-scrolling: touch;
  touch-action: none;
  user-select: none;
}
/* 尺寸由 JS 设为 naturalWidth/Height，仅用 transform scale 缩放，避免 CSS 压图后再放大发糊 */
.editor-image-preview-inner img.editor-image-preview-img {
  display: block;
  max-width: none;
  max-height: none;
  width: auto;
  height: auto;
  object-fit: contain;
  cursor: zoom-in;
  transform-origin: center center;
  will-change: transform;
  backface-visibility: hidden;
  -webkit-backface-visibility: hidden;
}
.editor-image-preview-hint {
  color: rgba(255, 255, 255, 0.85);
  font-size: 13px;
  line-height: 1.5;
  margin-top: 6px;
  text-align: center;
}
.editor-image-preview-close {
  margin-top: 16px;
  padding: 8px 24px;
  font-size: 14px;
  color: #fff;
  background: rgba(255, 255, 255, 0.2);
  border: 1px solid rgba(255, 255, 255, 0.4);
  border-radius: 6px;
  cursor: pointer;
  flex-shrink: 0;
}
.editor-image-preview-close:hover {
  background: rgba(255, 255, 255, 0.3);
}
/* 引用原文高亮：docx 渲染 DOM 中命中文字的 <mark>（非 scoped，作用于 vue-office 生成的内容） */
mark.doc-quote-highlight {
  background-color: rgba(255, 213, 79, 0.55);
  color: inherit;
  padding: 0;
}
</style>
