<template>
  <div
    v-if="attachments.length"
    class="chat-att-preview"
    :class="{ 'chat-att-preview--end': align === 'end' }"
  >
    <component
      :is="chipRootTag(att)"
      v-for="att in attachments"
      :key="att.id || att.tempId || att.name"
      class="chat-attach-chip"
      :class="chipClasses(att)"
      :title="chipTitle(att)"
      :href="chipHref(att) || undefined"
      :target="chipHref(att) ? '_blank' : undefined"
      :rel="chipHref(att) ? 'noopener noreferrer' : undefined"
    >
      <span class="chat-attach-file-icon" :class="fileIconClass(att)">
        <el-progress
          v-if="isUploading(att)"
          type="circle"
          :percentage="uploadProgress(att)"
          :width="26"
          :stroke-width="3"
          class="chat-attach-upload-ring"
        />
        <i v-else-if="isParsing(att)" class="el-icon-loading chat-attach-parse-spinner" />
        <svg v-else-if="fileIconClass(att) === 'pdf'" class="file-type-svg" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
          <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8l-6-6z" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
          <path d="M14 2v6h6M9 13h2M9 17h2M13 13h3v4" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
        <svg v-else-if="isWord(att)" class="file-type-svg" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
          <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8l-6-6z" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
          <path d="M14 2v6h6M8 13h2l1 5 1-5h2M16 13v5" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
        <svg v-else-if="isPpt(att)" class="file-type-svg" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
          <rect x="3" y="3" width="18" height="14" rx="2" stroke="currentColor" stroke-width="2"/>
          <path d="M3 9h18M8 13v4M12 13v4M16 13v4" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>
        </svg>
        <svg v-else-if="isExcel(att)" class="file-type-svg" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
          <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8l-6-6z" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
          <path d="M14 2v6h6M8 13h2l1 4 1-4h2M16 13v4" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
        <svg v-else-if="isImage(att)" class="file-type-svg" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
          <rect x="3" y="3" width="18" height="18" rx="2" stroke="currentColor" stroke-width="2"/>
          <circle cx="8.5" cy="8.5" r="2" stroke="currentColor" stroke-width="2"/>
          <path d="M21 15l-5-5L5 21" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
        <svg v-else class="file-type-svg" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
          <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8l-6-6z" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
          <path d="M14 2v6h6" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
        </svg>
      </span>

      <span class="chat-attach-chip-main">
        <span class="chat-attach-chip-name">{{ displayFileName(att) }}</span>
        <span v-if="chipStatusText(att)" class="chat-attach-chip-status">{{ chipStatusText(att) }}</span>
      </span>

      <button
        v-if="removable"
        type="button"
        class="chat-chip-x"
        title="移除"
        :disabled="isUploading(att)"
        @click.stop.prevent="$emit('remove', att.id || att.tempId)"
      >
        <i class="el-icon-close" />
      </button>

      <span
        v-if="isUploading(att)"
        class="chat-attach-chip-progress"
      >
        <span
          class="chat-attach-chip-progress-inner"
          :style="{ width: uploadProgress(att) + '%' }"
        />
      </span>
      <span
        v-else-if="isParsing(att)"
        class="chat-attach-chip-progress chat-attach-chip-progress--indeterminate"
      >
        <span class="chat-attach-chip-progress-inner chat-attach-chip-progress-inner--indeterminate" />
      </span>
    </component>
  </div>
</template>

<script>
import { formatAttachmentParseStatus, isAttachmentUploading, isAttachmentParsing, formatChars } from '@/utils/chatAttachment'

const IMAGE_TYPES = ['jpg', 'jpeg', 'png', 'bmp', 'gif']

export default {
  name: 'ChatAttachmentPreview',
  props: {
    attachments: {
      type: Array,
      default: () => []
    },
    removable: {
      type: Boolean,
      default: true
    },
    linkable: {
      type: Boolean,
      default: false
    },
    linkResolver: {
      type: Function,
      default: null
    },
    align: {
      type: String,
      default: 'start'
    }
  },
  methods: {
    displayFileName (att) {
      return (att && (att.fileName || att.name)) || '附件'
    },
    normalizeType (att) {
      const fromField = (att && att.fileType) ? String(att.fileType).toLowerCase() : ''
      if (fromField && !fromField.includes('/')) return fromField
      const name = this.displayFileName(att)
      const ext = name.includes('.') ? name.split('.').pop().toLowerCase() : ''
      if (ext) return ext
      if (att && att.type === 'image') return 'jpg'
      return ''
    },
    isWord (att) {
      const t = this.normalizeType(att)
      return t === 'doc' || t === 'docx'
    },
    isPpt (att) {
      const t = this.normalizeType(att)
      return t === 'ppt' || t === 'pptx'
    },
    isExcel (att) {
      const t = this.normalizeType(att)
      return t === 'xls' || t === 'xlsx'
    },
    isImage (att) {
      return IMAGE_TYPES.includes(this.normalizeType(att))
    },
    fileIconClass (att) {
      const t = this.normalizeType(att)
      if (t === 'pdf') return 'pdf'
      if (t === 'doc' || t === 'docx') return 'doc'
      if (t === 'ppt' || t === 'pptx') return 'ppt'
      if (t === 'xls' || t === 'xlsx') return 'xls'
      if (IMAGE_TYPES.includes(t)) return 'jpg'
      return 'default'
    },
    isUploading (att) {
      return isAttachmentUploading(att)
    },
    isParsing (att) {
      return isAttachmentParsing(att)
    },
    isFailed (att) {
      return att.parseStatus === 'failed' || att.status === 'failed'
    },
    chipStatus (att) {
      if (this.isUploading(att)) return 'uploading'
      if (this.isParsing(att)) return 'processing'
      if (this.isFailed(att)) return 'failed'
      if (att.parseStatus === 'success' || att.accessUrl) return 'success'
      return 'success'
    },
    chipClasses (att) {
      return [
        'is-' + this.chipStatus(att),
        {
          'is-icon-failed': this.isFailed(att),
          'chat-attach-chip--editable': this.removable,
          'chat-attach-chip--link': this.chipHref(att)
        }
      ]
    },
    chipRootTag (att) {
      return this.chipHref(att) ? 'a' : 'span'
    },
    chipHref (att) {
      if (!this.linkable || !att || !att.accessUrl) return ''
      return this.linkResolver ? this.linkResolver(att.accessUrl) : att.accessUrl
    },
    uploadProgress (att) {
      const p = att.uploadProgress
      if (p == null || Number.isNaN(Number(p))) return 0
      return Math.min(100, Math.max(0, Math.round(Number(p))))
    },
    chipStatusText (att) {
      if (att && att.statusText) return att.statusText
      if (this.isUploading(att)) {
        return `上传中 ${this.uploadProgress(att)}%`
      }
      const parseLabel = formatAttachmentParseStatus(att)
      if (parseLabel) return parseLabel
      if (this.isFailed(att)) {
        return (att.attachmentId && att.parseStatus === 'failed') ? '解析失败' : '上传失败'
      }
      // 已解析成功且带处理摘要：显示「原始X → 送入Y」(+片段)
      if (att && att.processStat) {
        const ps = att.processStat
        const parts = [`原始 ${formatChars(ps.originalChars)}`, '→', `送入 ${formatChars(ps.effectiveChars)}`]
        if (ps.snipped) parts.push('片段')
        return parts.join(' ')
      }
      return ''
    },
    chipTitle (att) {
      const parts = [this.displayFileName(att)]
      const status = this.chipStatusText(att)
      if (status) parts.push(status)
      if (att.fileSize) parts.push(this.formatFileSize(att.fileSize))
      return parts.filter(Boolean).join(' · ')
    },
    formatFileSize (bytes) {
      if (bytes == null || bytes <= 0) return ''
      if (bytes < 1024) return bytes + ' B'
      if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB'
      return (bytes / (1024 * 1024)).toFixed(1) + ' MB'
    }
  }
}
</script>

<style scoped lang="scss">
.chat-att-preview {
  margin-bottom: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  max-height: 140px;
  overflow-y: auto;
  -webkit-overflow-scrolling: touch;

  &.chat-att-preview--end {
    justify-content: flex-end;
  }
}

.chat-att-preview--inline {
  margin-bottom: 0;
  max-height: none;
  overflow: visible;
}

.chat-attach-chip {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  max-width: 100%;
  padding: 6px 8px 6px 6px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  font-size: 13px;
  color: #334155;
  box-sizing: border-box;
  overflow: hidden;
  text-decoration: none;

  &.chat-attach-chip--editable {
    padding-right: 4px;
  }

  &.chat-attach-chip--link {
    cursor: pointer;

    &:hover {
      border-color: #cbd5e1;
      background: #f1f5f9;
    }
  }

  &.is-uploading {
    background: #fafafa;
    border-color: #dcdfe6;
  }

  &.is-processing {
    background: #fffbeb;
    border-color: #fde68a;
    color: #92400e;
  }

  &.is-failed {
    background: #fef2f2;
    border-color: #fecaca;
    color: #b91c1c;
  }

  &.is-success {
    background: #f8fafc;
    border-color: #e2e8f0;
    color: #334155;
  }
}

.chat-attach-file-icon {
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;

  .file-type-svg {
    width: 18px;
    height: 18px;
  }

  &.pdf {
    background: linear-gradient(145deg, #e53935 0%, #c62828 100%);
    box-shadow: 0 2px 4px rgba(229, 57, 53, 0.28);
  }

  &.doc {
    background: linear-gradient(145deg, #2b579a 0%, #1e3a5f 100%);
    box-shadow: 0 2px 4px rgba(43, 87, 154, 0.28);
  }

  &.ppt {
    background: linear-gradient(145deg, #d24726 0%, #b33d1e 100%);
    box-shadow: 0 2px 4px rgba(210, 71, 38, 0.28);
  }

  &.xls {
    background: linear-gradient(145deg, #217346 0%, #1e5c3a 100%);
    box-shadow: 0 2px 4px rgba(33, 115, 70, 0.28);
  }

  &.jpg {
    background: linear-gradient(145deg, #43a047 0%, #2e7d32 100%);
    box-shadow: 0 2px 4px rgba(67, 160, 71, 0.28);
  }

  &.default {
    background: linear-gradient(145deg, #5c6bc0 0%, #3949ab 100%);
    box-shadow: 0 2px 4px rgba(92, 107, 192, 0.28);
  }
}

.chat-attach-chip.is-icon-failed .chat-attach-file-icon {
  background: linear-gradient(145deg, #78909c 0%, #546e7a 100%) !important;
  box-shadow: none;
}

.chat-attach-parse-spinner {
  font-size: 18px;
  color: #fff;
  animation: chat-attach-spin 1.6s linear infinite;
}

@keyframes chat-attach-spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.chat-attach-chip-progress--indeterminate {
  overflow: hidden;
}

.chat-attach-chip-progress-inner--indeterminate {
  width: 40% !important;
  animation: chat-attach-indeterminate 2.4s ease-in-out infinite;
}

@keyframes chat-attach-indeterminate {
  0% { transform: translateX(-120%); }
  100% { transform: translateX(320%); }
}

.chat-attach-upload-ring {
  display: flex;
  align-items: center;
  justify-content: center;

  ::v-deep .el-progress__text {
    font-size: 9px !important;
    color: #fff !important;
    min-width: auto;
  }

  ::v-deep .el-progress-circle {
    width: 26px !important;
    height: 26px !important;
  }

  ::v-deep path.el-progress-circle__track {
    stroke: rgba(255, 255, 255, 0.35);
  }

  ::v-deep path.el-progress-circle__path {
    stroke: #fff;
  }
}

.chat-attach-chip-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.chat-attach-chip-name {
  min-width: 0;
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  line-height: 1.35;
  color: inherit;
}

.chat-attach-chip-status {
  font-size: 11px;
  line-height: 1.3;
  opacity: 0.78;
}

.chat-attach-chip-progress {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 3px;
  background: rgba(148, 163, 184, 0.25);
}

.chat-attach-chip-progress-inner {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #6366f1, #8b5cf6);
  transition: width 0.15s ease;
}

.chat-chip-x {
  flex-shrink: 0;
  border: none;
  background: transparent;
  cursor: pointer;
  padding: 2px;
  color: #94a3b8;
  margin-left: 2px;
  line-height: 1;
  -webkit-tap-highlight-color: transparent;

  &:hover:not(:disabled) {
    color: #64748b;
  }

  &:disabled {
    cursor: not-allowed;
    opacity: 0.35;
  }
}

@media (max-width: 768px) {
  .chat-att-preview {
    margin-bottom: 6px;
    max-height: min(32vh, 120px);
  }

  .chat-attach-chip {
    padding: 8px 6px 8px 6px;
    gap: 8px;
  }

  .chat-attach-file-icon {
    width: 34px;
    height: 34px;
  }

  .chat-attach-chip-name {
    max-width: min(168px, 40vw);
    font-size: 14px;
  }

  .chat-chip-x {
    width: 28px;
    height: 28px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    margin: -4px -2px -4px 0;
  }
}
</style>
