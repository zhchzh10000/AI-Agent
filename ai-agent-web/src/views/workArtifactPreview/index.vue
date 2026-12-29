<template>
  <div class="artifact-preview-page">
    <div v-if="!isInFrame" class="artifact-preview-header">
      <span class="artifact-preview-name" :title="name">{{ name || '产物预览' }}</span>
      <el-button
        v-if="!loading && !error"
        type="primary"
        size="mini"
        icon="el-icon-download"
        @click="download"
      >下载</el-button>
    </div>
    <div class="artifact-preview-body">
      <div v-if="loading" class="artifact-preview-loading">
        <i class="el-icon-loading"></i>
        <p>正在加载预览…</p>
      </div>
      <div v-else-if="error" class="artifact-preview-fallback">
        <p class="artifact-preview-error">{{ error }}</p>
        <el-button v-if="blob" type="primary" size="small" icon="el-icon-download" @click="download">下载文件</el-button>
      </div>
      <template v-else>
        <vue-office-docx
          v-if="previewType === 'docx' && source"
          :src="source"
          class="artifact-preview-office"
        />
        <vue-office-pptx
          v-else-if="previewType === 'pptx' && source"
          :src="source"
          class="artifact-preview-office artifact-preview-pptx"
        />
        <div v-else-if="previewType === 'xlsx'" class="artifact-preview-excel">
          <p v-if="excelPreview.truncated" class="artifact-preview-tip">仅预览每个工作表前 2000 行，完整内容请下载文件。</p>
          <el-tabs v-model="excelPreview.activeName" type="border-card">
            <el-tab-pane
              v-for="sheetName in excelPreview.sheetNames"
              :key="sheetName"
              :label="sheetName"
              :name="sheetName"
            >
              <el-table
                :data="excelPreview.rowsBySheet[sheetName] || []"
                border
                stripe
                size="small"
                :height="tableHeight"
                class="artifact-preview-table"
              >
                <el-table-column
                  v-for="col in (excelPreview.columnsBySheet[sheetName] || [])"
                  :key="sheetName + '-' + col.prop"
                  :prop="col.prop"
                  :label="col.label"
                  :min-width="col.minWidth"
                  show-overflow-tooltip
                />
              </el-table>
            </el-tab-pane>
          </el-tabs>
        </div>
        <iframe
          v-else-if="previewType === 'pdf' && objectUrl"
          :src="objectUrl"
          class="artifact-preview-frame"
          frameborder="0"
        ></iframe>
        <video
          v-else-if="previewType === 'video' && objectUrl"
          :src="objectUrl"
          class="artifact-preview-video"
          controls
          playsinline
          preload="metadata"
        ></video>
        <div v-else-if="previewType === 'image' && objectUrl" class="artifact-preview-image-wrap">
          <img :src="objectUrl" alt="图片预览" class="artifact-preview-image" />
        </div>
      </template>
    </div>
  </div>
</template>

<script>
import { downloadArtifact } from '@/api/agentWorkbench'
import VueOfficeDocx from '@vue-office/docx'
import '@vue-office/docx/lib/index.css'
import VueOfficePptx from '@vue-office/pptx'

const IMAGE_EXTS = ['png', 'jpg', 'jpeg', 'gif', 'bmp', 'webp']
const VIDEO_EXTS = ['mp4', 'webm', 'ogg']

export default {
  name: 'WorkArtifactPreview',
  components: { VueOfficeDocx, VueOfficePptx },
  data () {
    return {
      artifactId: '',
      name: '',
      isInFrame: false,
      loading: true,
      error: '',
      previewType: '',
      source: null,
      objectUrl: '',
      blob: null,
      viewportHeight: typeof window !== 'undefined' ? window.innerHeight : 800,
      excelPreview: {
        sheetNames: [],
        activeName: '',
        columnsBySheet: {},
        rowsBySheet: {},
        truncated: false
      }
    }
  },
  computed: {
    tableHeight () {
      return Math.max(240, this.viewportHeight - (this.isInFrame ? 140 : 190))
    }
  },
  created () {
    this.artifactId = String(this.$route.query.id || '')
    this.name = String(this.$route.query.name || '')
  },
  mounted () {
    try {
      this.isInFrame = window.self !== window.top
    } catch (e) {
      this.isInFrame = true
    }
    window.addEventListener('resize', this.onResize)
    this.load()
  },
  beforeDestroy () {
    window.removeEventListener('resize', this.onResize)
    if (this.objectUrl) {
      URL.revokeObjectURL(this.objectUrl)
      this.objectUrl = ''
    }
  },
  methods: {
    onResize () {
      this.viewportHeight = window.innerHeight
    },
    extOf (fileName) {
      const n = String(fileName || '')
      const idx = n.lastIndexOf('.')
      return idx >= 0 ? n.slice(idx + 1).toLowerCase() : ''
    },
    async load () {
      if (!this.artifactId) {
        this.loading = false
        this.error = '缺少产物 ID'
        return
      }
      this.loading = true
      this.error = ''
      try {
        const blob = await downloadArtifact(this.artifactId)
        if (!blob || !blob.size) throw new Error('文件内容为空')
        this.blob = blob
        const ext = this.extOf(this.name)
        if (ext === 'docx' || ext === 'pptx' || ext === 'pdf') {
          this.previewType = ext
        } else if (ext === 'xlsx' || ext === 'xls') {
          this.previewType = 'xlsx'
        } else if (IMAGE_EXTS.includes(ext)) {
          this.previewType = 'image'
        } else if (VIDEO_EXTS.includes(ext)) {
          this.previewType = 'video'
        } else {
          throw new Error('该文件类型暂不支持在线预览，请下载查看')
        }

        if (this.previewType === 'docx' || this.previewType === 'pptx') {
          this.source = await blob.arrayBuffer()
        } else if (this.previewType === 'xlsx') {
          const buf = await blob.arrayBuffer()
          const { parseExcelWorkbookToTables } = await import('@/utils/excelFrontendPreview')
          const parsed = await parseExcelWorkbookToTables(buf, { maxRowsPerSheet: 2000 })
          const sheetNames = parsed.sheetNames || []
          if (!sheetNames.length) throw new Error('未解析到工作表')
          this.excelPreview = {
            sheetNames,
            activeName: sheetNames[0],
            columnsBySheet: parsed.columnsBySheet || {},
            rowsBySheet: parsed.rowsBySheet || {},
            truncated: !!parsed.truncated
          }
        } else {
          this.objectUrl = URL.createObjectURL(blob)
        }
      } catch (e) {
        this.error = (e && e.message) || '预览加载失败，请下载查看'
      } finally {
        this.loading = false
      }
    },
    download () {
      if (!this.blob) return
      const url = URL.createObjectURL(this.blob)
      const link = document.createElement('a')
      link.href = url
      link.download = this.name || 'artifact'
      document.body.appendChild(link)
      link.click()
      document.body.removeChild(link)
      URL.revokeObjectURL(url)
    }
  }
}
</script>

<style lang="scss" scoped>
.artifact-preview-page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f5f7fa;
}

.artifact-preview-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 16px;
  border-bottom: 1px solid #e5e7eb;
  background: #fff;
  flex-shrink: 0;
}

.artifact-preview-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #111827;
  font-size: 14px;
  font-weight: 500;
}

.artifact-preview-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 8px;
  box-sizing: border-box;
}

.artifact-preview-loading,
.artifact-preview-fallback {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 240px;
  color: #6b7280;
}

.artifact-preview-loading i {
  font-size: 24px;
}

.artifact-preview-error {
  margin: 0;
  color: #ef4444;
}

.artifact-preview-office {
  width: 100%;
}

/* pptx 组件默认高度 540px，会让面板下半部分留白；撑满可用高度 */
.artifact-preview-pptx {
  height: 100%;
}

.artifact-preview-tip {
  margin: 0 0 8px;
  color: #9ca3af;
  font-size: 12px;
}

.artifact-preview-frame {
  width: 100%;
  height: 100%;
  min-height: 70vh;
  border: 0;
  background: #fff;
}

.artifact-preview-video {
  display: block;
  width: 100%;
  max-height: 80vh;
  margin: 0 auto;
  background: #000;
  border-radius: 8px;
}

.artifact-preview-image-wrap {
  display: flex;
  justify-content: center;
  padding: 8px 0;
}

.artifact-preview-image {
  max-width: 100%;
  max-height: 80vh;
  object-fit: contain;
}
</style>
