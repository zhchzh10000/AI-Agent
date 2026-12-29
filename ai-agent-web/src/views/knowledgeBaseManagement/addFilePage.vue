<template>
  <div class="container">
    <!-- 顶部标题栏 -->
    <div class="header">
      <div class="back-btn" :class="{ 'is-disabled': submitLoading }" @click="handleBack">
        <i class="el-icon-arrow-left"></i>
        <span>返回</span>
      </div>
      <span class="title">添加文档</span>
    </div>

    <!-- 内容区域 -->
    <div class="content">
      <div class="upload-section">
        <div class="section-header">
          <h3 class="section-title">上传文件</h3>
        </div>
        <p v-if="fileList.length > 0" class="upload-pending-hint">
          文件上传完成后，请点击页面底部「确认」将其添加到知识库；仅上传未确认不会入库。
        </p>
        <!-- 上传区域 -->
        <div class="upload-area" :class="{ 'has-files': fileList.length > 0 }">
          <el-upload
            ref="upload"
            class="upload-dragger"
            drag
            :action="uploadUrl"
            :headers="uploadHeaders"
            :show-file-list="false"
            :on-success="handleUploadSuccess"
            :on-error="handleUploadError"
            :on-progress="handleUploadProgress"
            :before-upload="beforeUpload"
            accept=".xlsx,.xls,.docx,.doc,.pdf,.pptx,.jpg,.jpeg,.png,.bmp"
            multiple>
            <div class="upload-content" :class="{ 'is-compact': fileList.length > 0 }">
              <template v-if="fileList.length === 0">
                <img src="../../assets/images/上传.png" alt="">
                <div class="upload-text">
                  <span>拖拽文件至此，或者</span>
                  <span class="upload-link">选择文件</span>
                </div>
                <p class="upload-tip">已支持 XLSX、DOCX、DOC、PDF、PPTX、JPG、PNG、BMP 格式，每个文件不超过 300MB。图片将自动 OCR 识别文字入库。</p>
              </template>
              <template v-else>
                <div class="upload-compact">
                  <i class="el-icon-upload2"></i>
                  <span class="upload-compact-text">
                    拖拽或 <span class="upload-link">继续添加文件</span>
                  </span>
                  <span class="upload-compact-count">已选 {{ fileList.length }} 个</span>
                </div>
              </template>
            </div>
          </el-upload>

          <!-- 已选文件列表（回显在上传框内，独立滚动） -->
          <div class="file-list" v-if="fileList.length > 0">
            <div
              class="file-item"
              v-for="(file, index) in fileList"
              :key="file.uid || file.name"
              :class="{ 'is-uploading': file.uploading || uploadProgress[file.name], 'is-done': isFileUploadDone(file) }">
              <img :src="getFileIconSrc(file)" alt="" class="file-icon-img">
              <div class="file-info">
                <span class="file-name" :title="file.name">{{ file.name }}</span>
                <el-progress
                  v-if="uploadProgress[file.name]"
                  :percentage="uploadProgress[file.name]"
                  :format="() => `${uploadProgress[file.name]}%`"
                  :stroke-width="4"
                  size="small" />
              </div>
              <i
                v-if="isFileUploadDone(file)"
                class="el-icon-success done-icon"
                title="上传完成"></i>
              <i
                v-if="!submitLoading"
                class="el-icon-close remove-icon"
                title="移除"
                @click.stop="removeFile(index)"></i>
            </div>
          </div>
        </div>
        <div class="add-article-link">
          <a href="javascript:;" @click="handleAddArticle">没有初始化文件?点击添加新的文章</a>
        </div>
      </div>
    </div>

    <!-- 底部按钮 -->
    <div class="footer">
      <el-button size="small" :disabled="submitLoading" @click="handleBack">取消</el-button>
      <el-button
        size="small"
        type="primary"
        :loading="submitLoading"
        :disabled="!canConfirm"
        @click="handleSubmit">确认</el-button>
    </div>
  </div>
</template>

<script>
import { getToken } from '@/utils/auth'
import { mapState } from "vuex";
import { add_data, docList } from '@/api/knowledgeBaseManagement'
import { validateExcelSize } from '@/utils/excelUploadLimit'
import { isOfficeTempFile, isGifFile, validateUploadFile } from '@/utils/fileUploadValidate'

/** 从文件名末尾解析扩展名（docx 优先于 doc，避免误判） */
const KB_UPLOAD_EXT_RE = /\.(xlsx|xls|docx|doc|pdf|pptx|jpg|jpeg|png|bmp)$/i

export default {
  name: 'addFilePage',
  computed: {
    uploadHeaders() {
      return {
        Authorization: 'Bearer ' + getToken()
      }
    },
    ...mapState({
      treeId:state => state.knowledgeBaseManagement.treeId,
    }),
    /** 所有文件均已上传完成且列表非空时可点击确认 */
    canConfirm() {
      if (this.fileList.length === 0) return false
      return this.fileList.every(file => !file.uploading && file.fileName)
    },
  },
  data() {
    return {
      fileList: [],
      submitLoading: false,
      uploadUrl: process.env.VUE_APP_BASE_API + '/common/upload',
      uploadProgress: {},
      existingDocNames: [], // 当前知识库已有文档名称，用于批量上传去重
      batchLimit: 30 // 与后端批量接口上限一致
    }
  },
  created() {
    this.resetPageState()
    this.loadExistingDocNames()
  },
  activated() {
    this.loadExistingDocNames()
  },
  methods: {
    resetPageState() {
      this.fileList = []
      this.uploadProgress = {}
      this.submitLoading = false
    },
    parseFileExtension(filename) {
      const name = (filename || '').trim()
      const m = name.match(KB_UPLOAD_EXT_RE)
      return m ? m[1].toLowerCase() : ''
    },
    resolveDocType(file) {
      const ext = this.parseFileExtension(file && (file.originalFilename || file.name))
      if (!ext) return (file && file.docType) || ''
      return this.isImageDocType(ext) ? 'image' : ext
    },
    getFileIconSrc(file) {
      const docType = this.resolveDocType(file)
      if (docType === 'pptx') return require('../../assets/images/pptx.png')
      if (docType === 'pdf') return require('../../assets/images/PDF.png')
      if (docType === 'docx' || docType === 'doc') return require('../../assets/images/docx.png')
      if (docType === 'xlsx' || docType === 'xls') return require('../../assets/images/xlsx.png')
      return require('../../assets/images/text.png')
    },
    hasUnconfirmedUploads() {
      return this.fileList.length > 0
    },
    confirmLeaveIfNeeded() {
      if (this.submitLoading) {
        this.$message.warning('正在提交，请稍候…')
        return Promise.reject(new Error('submitting'))
      }
      if (!this.hasUnconfirmedUploads()) {
        return Promise.resolve()
      }
      const uploadedCount = this.fileList.filter(f => f.fileName && !f.uploading).length
      const uploadingCount = this.fileList.filter(f => f.uploading).length
      let msg = '当前有文件尚未确认入库，离开后需重新上传，确定离开吗？'
      if (uploadedCount > 0 && uploadingCount > 0) {
        msg = `您有 ${uploadedCount} 个文件已上传、${uploadingCount} 个文件仍在上传中，尚未确认入库。离开后需重新上传，确定离开吗？`
      } else if (uploadedCount > 0) {
        msg = `您有 ${uploadedCount} 个文件已上传但尚未确认入库，离开后需重新上传，确定离开吗？`
      } else if (uploadingCount > 0) {
        msg = `您有 ${uploadingCount} 个文件仍在上传中，确定离开吗？`
      }
      return this.$confirm(msg, '提示', {
        confirmButtonText: '离开',
        cancelButtonText: '留下',
        type: 'warning'
      })
    },
    // 加载当前知识库已有文档名称，用于过滤重复上传
    loadExistingDocNames() {
      if (!this.treeId) return
      docList({
        knowledgeId: this.treeId,
        pageNum: 1,
        pageSize: 9999
      }).then(res => {
        if (res && res.code === 200 && res.rows) {
          this.existingDocNames = (res.rows || []).map(doc => (doc.title || '').trim().toLowerCase())
        }
      }).catch(() => {})
    },
    // 返回 / 取消
    handleBack() {
      this.confirmLeaveIfNeeded()
        .then(() => {
          this.resetPageState()
          this.$router.go(-1)
        })
        .catch(() => {})
    },
    // 移除文件
    removeFile(index) {
      this.fileList.splice(index, 1)
    },
    // 上传前校验：Office/PDF/图片；Excel 不超过 1MB，其余不超过 300MB；按名称去重
    // 异步：读完文件头做魔数校验后再放行（防改扩展名的假文件）
    async beforeUpload(file) {
      // 明确的非法类型：Office 临时锁文件 / GIF
      if (isOfficeTempFile(file.name)) {
        this.$message.error('检测到 Office 临时文件（~$ 开头），请勿上传')
        return Promise.reject()
      }
      if (isGifFile(file.name)) {
        this.$message.error('不支持 GIF 格式，请上传文档或可识别文字的静态图片')
        return Promise.reject()
      }
      const allowExtensions = /\.(xlsx|xls|docx|doc|pdf|pptx|jpg|jpeg|png|bmp)$/i
      const isAllowType = allowExtensions.test(file.name)
      const excelCheck = validateExcelSize(file)
      if (!excelCheck.ok) {
        this.$message.error(excelCheck.msg)
        return Promise.reject()
      }
      const maxSize = 300 * 1024 * 1024 // 300MB
      const isLtMaxSize = file.size <= maxSize
      const hasSpecialChars = /[,;，；]/.test(file.name)

      if (!isAllowType) {
        this.$message.error('只支持 XLS、XLSX、DOCX、DOC、PDF、PPTX、JPG、PNG、BMP 格式的文件!')
        return Promise.reject()
      }
      if (!isLtMaxSize) {
        this.$message.error('上传文件大小不能超过 300MB!')
        return Promise.reject()
      }
      if (hasSpecialChars) {
        this.$message.error('文件名不能包含特殊字符（逗号、分号）!')
        return Promise.reject()
      }
      if (file.name.length > 100) {
        this.$message.error(`文档名称不能超过100个字符，当前「${file.name}」为${file.name.length}个字符`)
        return Promise.reject()
      }
      // 按名称过滤：本次批量中已选过的同名文件不再上传
      const nameInBatch = this.fileList.some(item => (item.name || '').toLowerCase() === file.name.toLowerCase())
      if (nameInBatch) {
        this.$message.warning(`文件「${file.name}」已在本次列表中，已跳过`)
        return Promise.reject()
      }
      // 按名称过滤：知识库中已存在的同名文档不再上传
      const nameLower = file.name.trim().toLowerCase()
      if (this.existingDocNames.some(n => n === nameLower)) {
        this.$message.warning(`文件「${file.name}」在该知识库中已存在，已跳过`)
        return Promise.reject()
      }

      // 内容级魔数校验：文件头与声明的扩展名须匹配（防改扩展名的假文件）
      const contentCheck = await validateUploadFile(file)
      if (!contentCheck.ok) {
        this.$message.error(contentCheck.msg)
        return Promise.reject()
      }

      // 上传前将文件添加到文件列表，用于显示进度条
      const ext = this.parseFileExtension(file.name)
      const docType = ext ? (this.isImageDocType(ext) ? 'image' : ext) : ''
      this.fileList.push({
        uid: `${Date.now()}_${Math.random().toString(36).slice(2, 9)}`,
        name: file.name,
        fileName: '',
        originalFilename: file.name,
        docType,
        uploading: true
      })
      
      return true
    },
    isImageDocType(docType) {
      if (!docType) return false
      const t = String(docType).toLowerCase()
      return t === 'image' || ['jpg', 'jpeg', 'png', 'bmp'].includes(t)
    },
    // 上传成功：列表项打勾，不再弹全局「上传成功」提示
    handleUploadSuccess(response, file) {
      if (response.code === 200) {
        // 更新已存在的文件信息：同名文件取第一个尚未写入 filePath 的项，避免上传两个相同文件时第二个 filePath 为空
        const fileIndex = this.fileList.findIndex(item => item.name === file.name && (item.fileName === '' || item.fileName == null))
        if (fileIndex !== -1) {
          const originalFilename = response.originalFilename || response.data?.originalFilename || file.name
          const ext = this.parseFileExtension(originalFilename)
          const docType = ext ? (this.isImageDocType(ext) ? 'image' : ext) : this.fileList[fileIndex].docType
          this.$set(this.fileList, fileIndex, {
            ...this.fileList[fileIndex],
            fileName: response.fileName || response.data?.fileName,
            originalFilename,
            docType,
            uploading: false
          })
        }
      } else {
        this.$message.error(response.msg || `文件 ${file.name} 上传失败`)
        // 上传失败时从文件列表中移除
        this.fileList = this.fileList.filter(item => item.name !== file.name)
      }
      // 清除上传进度
      delete this.uploadProgress[file.name]
    },
    isFileUploadDone(file) {
      return !!(file && !file.uploading && file.fileName)
    },
    // 上传失败
    handleUploadError(err, file) {
      this.$message.error(`文件 ${file.name} 上传失败，请重试`)
      // 上传失败时从文件列表中移除
      this.fileList = this.fileList.filter(item => item.name !== file.name)
      // 清除上传进度
      delete this.uploadProgress[file.name]
    },
    // 上传进度
    handleUploadProgress(event, file) {
      const percentage = Math.round((event.loaded / event.total) * 100)
      this.$set(this.uploadProgress, file.name, percentage)
    },
    // 添加文章
    handleAddArticle() {
      const go = () => {
        const knowId = this.$route.query.knowId
        this.resetPageState()
        this.$router.push({
          path: '/knowledgeBaseManagement/addEditPage',
          query: {
            type: 'add',
            knowId: knowId
          }
        })
      }
      if (!this.hasUnconfirmedUploads()) {
        go()
        return
      }
      this.confirmLeaveIfNeeded().then(go).catch(() => {})
    },
    // 提交
    handleSubmit() {
      if (this.fileList.length === 0) {
        this.$message.warning('请先上传文件')
        return
      }
      if (!this.canConfirm) {
        this.$message.warning('请等待文件上传完成')
        return
      }
      // 后端批量接口单次上限 30，超出提示分批
      if (this.fileList.length > this.batchLimit) {
        this.$message.warning(`单次最多批量处理 ${this.batchLimit} 个文件，请分批提交（本次 ${this.fileList.length} 个）`)
        return
      }

      this.submitLoading = true
      
      // 构建提交数据，每个文件对应一个对象（文档名称限制100字符）
      const submitDataList = this.fileList.map(file => {
        const title = (file.originalFilename || file.name || '').length > 100
          ? (file.originalFilename || file.name || '').substring(0, 100)
          : (file.originalFilename || file.name || '')
        return {
          knowledgeId: this.treeId,
          title,
          docType: this.resolveDocType(file) || file.docType,
          filePath: file.fileName
        }
      })
      
      // 一次性提交所有文件数据
      add_data(submitDataList).then(res => {
        if (res && res.code === 200) {
          this.$message.success('文档已添加到知识库')
          this.resetPageState()
          setTimeout(() => {
            this.$router.go(-1)
          }, 400)
        } else {
          this.$message.error(res.msg || '提交失败')
        }
      }).catch(() => {
        this.$message.error('提交失败，请重试')
      }).finally(() => {
        this.submitLoading = false
      })
    }
  }
}
</script>

<style lang="scss" scoped>
.container {
  box-sizing: border-box;
  height: calc(100vh - 90px);
  margin: 20px;
  background: #fff;
  border-radius: 4px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  padding: 16px 24px;
  border-bottom: 1px solid #f0f0f0;
  .back-btn {
    display: flex;
    align-items: center;
    cursor: pointer;
    color: #606266;
    font-size: 14px;

    i {
      margin-right: 4px;
    }

    &.is-disabled {
      cursor: not-allowed;
      opacity: 0.5;
    }
  }

  .title {
    margin-left: 16px;
    font-size: 16px;
    font-weight: 500;
    color: #303133;
  }
}

.content {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  justify-content: center;
  padding: 64px 24px 24px;
}

.upload-section {
  width: 100%;
  max-width: 720px;
  padding: 0;

  .section-header {
    margin-bottom: 20px;
  }

  .section-title {
    font-size: 16px;
    font-weight: 500;
    color: #303133;
    margin: 0;
  }

  .upload-pending-hint {
    margin: 0 0 16px;
    padding: 10px 12px;
    font-size: 13px;
    line-height: 1.5;
    color: #e6a23c;
    background: #fdf6ec;
    border: 1px solid #faecd8;
    border-radius: 4px;
  }
}

.upload-area {
  border: 2px dashed #d9d9d9;
  border-radius: 8px;
  transition: border-color 0.2s, background 0.2s;
  overflow: hidden;
  background: #fafbfc;

  &:hover {
    border-color: #409eff;
  }

  &.has-files {
    display: flex;
    flex-direction: column;
    height: 360px;
    max-height: 360px;
    border-style: solid;
    border-color: #e4e7ed;
    background: #fff;
  }
}

.upload-dragger {
  width: 100%;

  ::v-deep .el-upload {
    width: 100%;
    display: block;
  }

  ::v-deep .el-upload-dragger {
    width: 100%;
    height: auto;
    border: none;
    background: transparent;
    padding: 48px 24px;
  }
}

.upload-area.has-files {
  .upload-dragger {
    flex-shrink: 0;
  }

  .upload-dragger ::v-deep .el-upload-dragger {
    padding: 0;
    min-height: 0;
  }

  &:hover {
    border-color: #c6e2ff;
  }
}

.upload-content {
  text-align: center;

  &.is-compact {
    text-align: left;
  }

  .upload-icon {
    font-size: 50px;
    color: #409eff;
    margin-bottom: 16px;
  }

  .upload-text {
    font-size: 14px;
    color: #606266;
    margin-bottom: 12px;

    .upload-link {
      color: #409eff;
      cursor: pointer;

      &:hover {
        text-decoration: underline;
      }
    }
  }

  .upload-tip {
    font-size: 12px;
    color: #909399;
    margin: 0;
    line-height: 1.6;
  }
}

.upload-compact {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  background: #f5f7fa;
  border-bottom: 1px solid #ebeef5;
  color: #606266;
  font-size: 13px;

  .el-icon-upload2 {
    font-size: 16px;
    color: #409eff;
  }

  .upload-compact-text {
    flex: 1;
    min-width: 0;
  }

  .upload-link {
    color: #409eff;
    cursor: pointer;

    &:hover {
      text-decoration: underline;
    }
  }

  .upload-compact-count {
    flex-shrink: 0;
    padding: 2px 8px;
    border-radius: 10px;
    background: #ecf5ff;
    color: #409eff;
    font-size: 12px;
    line-height: 18px;
  }
}

.file-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  scrollbar-width: none;
  -ms-overflow-style: none;

  &::-webkit-scrollbar {
    width: 0;
    height: 0;
    display: none;
  }

  .file-item {
    display: flex;
    align-items: center;
    padding: 10px 16px;
    border-bottom: 1px solid #f0f2f5;
    min-width: 0;
    transition: background-color 0.15s ease;

    &:last-child {
      border-bottom: none;
    }

    &:hover {
      background: #f5f7fa;
    }

    &.is-uploading {
      align-items: flex-start;
      padding-top: 12px;
      padding-bottom: 12px;
    }

    .file-icon-img {
      width: 22px;
      height: 22px;
      margin-right: 12px;
      flex-shrink: 0;
    }

    .file-info {
      flex: 1;
      min-width: 0;
      margin-right: 12px;
      overflow: hidden;

      .file-name {
        display: block;
        width: 100%;
        font-size: 14px;
        color: #303133;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        line-height: 22px;
      }
    }

    &.is-uploading .file-info .file-name {
      margin-bottom: 6px;
    }

    ::v-deep .el-progress {
      margin: 0;
    }

    ::v-deep .el-progress-bar__inner {
      background-color: #409eff;
    }

    .done-icon {
      flex-shrink: 0;
      font-size: 16px;
      color: #67c23a;
      margin-right: 4px;
    }

    .remove-icon {
      flex-shrink: 0;
      font-size: 14px;
      color: #c0c4cc;
      cursor: pointer;
      padding: 4px;
      border-radius: 4px;
      transition: color 0.15s ease, background-color 0.15s ease;

      &:hover {
        color: #f56c6c;
        background: #fef0f0;
      }
    }
  }
}

.add-article-link {
  margin-top: 16px;
  text-align: center;

  a {
    font-size: 14px;
    color: #1990FF;
    text-decoration: none;

    &:hover {
      text-decoration: underline;
    }
  }
}

.footer {
  flex-shrink: 0;
  display: flex;
  justify-content: flex-end;
  align-items: center;
  height: 56px;
  padding: 0 24px;
  background: #fff;
  border-top: 1px solid #f0f0f0;
  gap: 12px;
}
</style>
