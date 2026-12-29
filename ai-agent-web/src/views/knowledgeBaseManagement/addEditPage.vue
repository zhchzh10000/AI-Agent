<template>
  <div class="page-wrapper">
    <div class="container">
    <!-- 标题 -->
    <div class="form-item">
      <label class="label"><span v-if="!viewOnly" class="required">*</span>标<span style="display: inline-block;width: 14px;"></span>题：</label>
      <div class="input-wrapper">
        <el-input v-model="formData.title" placeholder="请输入" clearable maxlength="100" show-word-limit :disabled="viewOnly"></el-input>
        <!-- <el-button  type="text" class="check-btn" :disabled="!formData.title" @click="handleTitleConfirm">
          <i class="el-icon-circle-check"></i>
        </el-button> -->
      </div>
    </div>

    <!-- 关键词 -->
    <div class="form-item keywords-item" v-if="!viewOnly">
      <label class="label"><span class="required">*</span>关键词：</label>
      <div class="tags-wrapper">
        <el-tag v-for="(tag, index) in formData.tags" :key="index" closable @close="handleTagClose(index)" size="small"> {{ tag }} </el-tag>
        <el-input v-if="inputVisible" v-model="inputValue" ref="tagInput" size="small" class="tag-input" @keyup.enter.native="handleInputConfirm" @blur="handleInputConfirm"></el-input>
        <el-button v-else class="add-tag-btn" size="mini" @click="showInput">+ 添加关键词</el-button>
        <el-button size="mini" type="primary" plain  @click="handleTitleConfirm">自动生成</el-button>
      </div>
    </div>
    <div class="form-item keywords-item" v-else>
      <label class="label">关键词：</label>
      <div class="tags-wrapper">
        <el-tag v-for="(tag, index) in formData.tags" :key="index" size="small"> {{ tag }} </el-tag>
      </div>
    </div>

    <!-- 富文本编辑器 -->
    <div class="editor-wrapper">
      <editor v-model="formData.contentFormatted" :height="editorHeight" :readOnly="viewOnly" />
    </div>

    <!-- 附件上传 -->
    <div class="upload-section" v-if="!viewOnly">
      <div class="upload-header">
        <span class="upload-label">附件上传：</span>
        <!--  :limit="5" :on-exceed="handleExceed" -->
        <el-upload
          class="upload-btn"
          ref="fileUpload"
          :action="uploadUrl"
          :headers="uploadHeaders"
          :on-success="handleUploadSuccess"
          :on-error="handleUploadError"
          :before-upload="beforeUpload"
          :show-file-list="false"
          multiple
          accept=".zip,.pdf,.doc,.docx">
          <el-button size="small" type="primary" >点击上传</el-button>
        </el-upload>
        <span class="upload-tip">支持 zip、pdf、word 格式，单个不超过300MB</span>
      </div>
      <!-- 已上传文件列表 -->
      <div class="file-list" v-if="fileList.length > 0">
        <div class="file-item" v-for="(file, index) in fileList" :key="index">
          <i class="el-icon-document"></i>
          <span class="file-name" @click="handleDownload(file)">{{ file.name }}</span>
          <i class="el-icon-download download-icon" @click="handleDownload(file)"></i>
          <i class="el-icon-close remove-icon" @click="handleRemoveFile(index)"></i>
        </div>
      </div>
    </div>
    <div class="upload-section" v-else-if="fileList.length > 0">
      <div class="upload-header">
        <span class="upload-label">附件：</span>
      </div>
      <div class="file-list">
        <div class="file-item" v-for="(file, index) in fileList" :key="index">
          <i class="el-icon-document"></i>
          <span class="file-name" @click="handleDownload(file)">{{ file.name }}</span>
          <i class="el-icon-download download-icon" @click="handleDownload(file)"></i>
        </div>
      </div>
    </div>

  </div>

    <!-- 底部按钮 -->
    <div class="footer">
      <template v-if="viewOnly">
        <el-button size="small" type="primary" @click="handleCancel">返回</el-button>
      </template>
      <template v-else>
        <el-button size="small" @click="handleCancel">取消</el-button>
        <el-button size="small" type="primary" :loading="submitLoading" @click="handleSubmit">确认</el-button>
      </template>
    </div>
  </div>
</template>

<script>
import Editor from '@/components/Editor'
import { add_data, edit_data1, tokens, docDetail, documentAuditPermission } from '@/api/knowledgeBaseManagement' 
import { getToken } from '@/utils/auth'
import { parseNeedAudit, editResubmitSuccessMessage } from '@/utils/documentAuditUi'
import { mapState } from "vuex";

export default {
  name: 'addEditPage',
  components: {
    Editor
  },
  computed: {
    uploadHeaders() {
      return {
        Authorization: 'Bearer ' + getToken()
      }
    },
    ...mapState({
      treeId:state => state.knowledgeBaseManagement.treeId,
    }),
  },
  data() {
    return {
      type: 'add', // add 或 edit
      viewOnly: false,
      resubmit: false,
      formData: {
        knowledgeId: '',
        title: '',
        docType:'text',
        contentFormatted: '', // HTML内容
        contentPlain: '', // 纯文本内容
        attachments: '', // 附件路径
        tags: [],
      },
      inputVisible: false,
      inputValue: '',
      submitLoading: false,
      needAudit: true,
      editorHeight: 400,
      fileList: [],
      uploadUrl: process.env.VUE_APP_BASE_API + '/common/upload'
    }
  },
  watch: {
    // 监听 contentFormatted 变化，自动更新纯文本 content
    'formData.contentFormatted'(newVal) {
      if (!newVal) {
        this.formData.contentPlain = ''
        return
      }
      const div = document.createElement('div')
      div.innerHTML = newVal
      this.formData.contentPlain = div.textContent || div.innerText || ''
    }
  },
  created() {
    this.fetchAuditPermission()
    this.initData()
  },
  mounted() {
    this.calcEditorHeight()
    window.addEventListener('resize', this.calcEditorHeight)

  },
  beforeDestroy() {
    window.removeEventListener('resize', this.calcEditorHeight)
  },
  methods: {
    fetchAuditPermission() {
      documentAuditPermission().then(res => {
        if (res && res.code === 200 && res.data) {
          this.needAudit = parseNeedAudit(res.data)
        }
      }).catch(() => {})
    },
    // 计算编辑器高度
    calcEditorHeight() {
      this.editorHeight = window.innerHeight - 450
      if (this.editorHeight < 150) this.editorHeight = 150
    },
    // 初始化数据
    initData() {
        const { type, id, viewOnly, resubmit } = this.$route.query
        this.type = type || 'add'
        this.viewOnly = viewOnly === '1' || viewOnly === true
        this.resubmit = resubmit === '1' || resubmit === true
        
        // 动态设置页面标题（面包屑显示）
        this.$route.meta.title = this.viewOnly ? '查看文章' : (this.type === 'edit' ? '编辑文章' : '添加文章')
  
        if (type === 'edit' && id) {
          // 编辑模式，调用接口获取详情
          this.getDocDetail(id)
        } else {
          // 新增模式，设置 knowId
          this.formData.knowledgeId = this.treeId
        }
    },
    // 获取文档详情
    getDocDetail(id) {
      docDetail(id).then(res => {
        if (res && res.code === 200) {
          const data = res.data || {}
          let contentFormatted = data.chunks && data.chunks[0] ? data.chunks[0].contentFormatted : ''
          let contentPlain = data.chunks && data.chunks[0] ? data.chunks[0].contentPlain : ''
          if (contentFormatted) {
            contentFormatted = contentFormatted.replace(/<\s+/g, '<').replace(/\s+>/g, '>')
          } else if (contentPlain) {
            // 仅有纯文本时交给编辑器做 Markdown→HTML 回显
            contentFormatted = contentPlain
          }
          this.formData = {
            id: data.id,
            knowledgeId: data.knowledgeId || data.knowId || this.treeId,
            title: data.title || '',
            contentFormatted: contentFormatted || '',
            contentPlain: contentPlain || '',
            attachments: data.attachments || '',
            docType: 'text',
            tags: this.parseTags(data.tags)
          }
          // 回显附件列表
          if (data.attachments) {
            const paths = data.attachments.split(';').filter(p => p)
            this.fileList = paths.map((p, index) => ({
              name: p.split('/').pop() || `文件${index + 1}`,
              fileName: p
            }))
          }
        } else {
          this.$message.error(res.msg || '获取详情失败')
        }
      }).catch(() => {
        this.$message.error('获取详情失败')
      })
    },
    // 解析标签
    parseTags(tagsStr) {
      if (!tagsStr) return []
      try {
        if (typeof tagsStr === 'string' && tagsStr.startsWith('[') && tagsStr.endsWith(']')) {
          return JSON.parse(tagsStr)
        }
        if (Array.isArray(tagsStr)) {
          return tagsStr
        }
        return []
      } catch (error) {
        return []
      }
    },
    // 标题确认按钮 - 调用接口获取标签
    handleTitleConfirm() {
      if (!this.formData.title) return
      tokens({ 
        indexName:[this.formData.knowledgeId ],
        text: this.formData.title
       }).then(res => {
        if (res && res.code === 200) {
          // 解析返回的标签数据
          const newTags = res.data || []
          // 合并标签，避免重复
          newTags.forEach(tag => {
            if (tag && !this.formData.tags.includes(tag)) {
              this.formData.tags.push(tag)
            }
          })
          this.$message.success('标签获取成功')
        } else {
          this.$message.error(res.msg || '获取标签失败')
        }
      }).catch(() => {
        this.$message.error('获取标签失败')
      })
    },
    // 删除标签
    handleTagClose(index) {
      this.formData.tags.splice(index, 1)
    },
    // 显示输入框
    showInput() {
      this.inputVisible = true
      this.$nextTick(() => {
        this.$refs.tagInput.$refs.input.focus()
      })
    },
    // 确认添加标签
    handleInputConfirm() {
      if (this.inputValue && !this.formData.tags.includes(this.inputValue)) {
        this.formData.tags.push(this.inputValue)
      }
      this.inputVisible = false
      this.inputValue = ''
    },
    // 取消
    handleCancel() {
      this.$router.go(-1)
    },
    // 上传前校验
    beforeUpload(file) {
      const allowTypes = ['application/zip', 'application/x-zip-compressed', 'application/pdf', 
        'application/msword', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document']
      const isAllowType = allowTypes.includes(file.type) || /\.(zip|pdf|doc|docx)$/i.test(file.name)
      const maxBytes = 300 * 1024 * 1024
      const isWithinLimit = file.size <= maxBytes

      // 检查文件名是否包含特殊字符（中英文逗号、分号等）
      const hasSpecialChars = /[,;，；]/.test(file.name)

      if (!isAllowType) {
        this.$message.error('只能上传 zip、pdf、word 格式的文件!')
        return Promise.reject()
      }
      if (!isWithinLimit) {
        this.$message.error('上传文件大小不能超过 300MB!')
        return Promise.reject()
      }
      if (hasSpecialChars) {
        this.$message.error('文件名不能包含特殊字符（逗号、分号）!')
        return Promise.reject()
      }
      return true
    },
    // 上传成功
    handleUploadSuccess(response, file) {
      if (response.code === 200) {
        this.$message.success('上传成功')
        this.fileList.push({
          name: file.name,
          fileName: response.fileName || response.data?.fileName
        })
        this.updatePath()
      } else {
        this.$message.error(response.msg || '上传失败')
      }
    },
    // 移除文件
    handleUploadRemove(file) {
      const index = this.fileList.findIndex(f => f.name === file.name)
      if (index > -1) {
        this.fileList.splice(index, 1)
        this.updatePath()
      }
    },
    // 手动移除文件
    handleRemoveFile(index) {
      this.fileList.splice(index, 1)
      this.updatePath()
    },
    // 上传失败
    handleUploadError() {
      this.$message.error('上传失败，请重试')
    },
    // 超出限制
    handleExceed() {
      this.$message.warning('最多只能上传 5 个文件')
    },
    // 更新 path
    updatePath() {
      const paths = this.fileList.filter(f => f.fileName).map(f => f.fileName)
      this.formData.attachments = paths.join(';')
    },
    // 下载文件
    handleDownload(file) {
      if (file.fileName) {
        const downloadUrl = process.env.VUE_APP_BASE_API + file.fileName
        const link = document.createElement('a')
        link.href = downloadUrl
        link.target = '_blank'
        link.download = file.name
        document.body.appendChild(link)
        link.click()
        document.body.removeChild(link)
      }
    },
    // 提交
    async handleSubmit() {
      // 提交前同步附件列表，确保删除操作已生效
      this.updatePath()
      // 验证标题
      if (!this.formData.title || !this.formData.title.trim()) {
        this.$message.warning('请输入标题')
        return
      }
      if (this.formData.title.trim().length > 100) {
        this.$message.warning('文档标题不能超过100个字符')
        return
      }
      // 验证关键词
      if (!this.formData.tags || this.formData.tags.length === 0) {
        this.$message.warning('请添加关键词')
        return
      }
      // 验证编辑器内容
      const content = this.formData.contentFormatted.replace(/<[^>]*>/g, '').trim()
      if (!content) {
        this.$message.warning('请输入内容')
        return
      }
      this.submitLoading = true
      if(this.type === 'add'){
        let arr = [this.formData]
        add_data(arr).then(res => {
          if (res && res.code === 200) {
            this.$message.success(res.msg || '提交成功')
            this.$router.push({
              path:'/knowledgeBaseManagement/allKnowledgePage'
            })
          } else {
            this.$message.error(res.msg || '提交失败')
          }
        }).catch(() => {
          this.$message.error('提交失败，请重试')
        }).finally(() => {
          this.submitLoading = false
        })
      }else{
        // 显式从 fileList 构建 attachments，确保删除后能正确提交
        const attachmentsStr = this.fileList.filter(f => f.fileName).map(f => f.fileName).join(';')
        const submitData = {
          ...this.formData,
          attachments: attachmentsStr
        }
        edit_data1(this.formData.id, submitData, this.resubmit ? { forResubmit: true } : undefined).then(res => {
          if (res && res.code === 200) {
            const successMsg = this.resubmit
              ? editResubmitSuccessMessage(this.needAudit)
              : (res.msg || '提交成功')
            this.$message.success(successMsg)
            this.submitLoading = false
            this.$router.push({ path: '/knowledgeBaseManagement/allKnowledgePage' })
          } else {
            this.$message.error(res.msg || '提交失败')
            this.submitLoading = false
          }
        }).catch(() => {
          this.$message.error('提交失败，请重试')
          this.submitLoading = false
        })
      }
    },
  }
}
</script>

<style lang="scss" scoped>
.page-wrapper {
  box-sizing: border-box;
  height: calc(100vh - 90px);
  max-height: calc(100vh - 90px);
  padding: 20px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.container {
  flex: 1;
  min-height: 0;
  max-width: 100%;
  min-width: 0;
  padding: 20px 40px 0;
  background: #fff;
  border-radius: 4px 4px 0 0;
  box-sizing: border-box;
  overflow-y: auto;

  .form-item {
    display: flex;
    align-items: center;
    margin-bottom: 20px;

    .label {
      width: 70px;
      font-size: 14px;
      flex-shrink: 0;
      text-align: right;
      .required {
        color: red;
        margin-right: 2px;
      }
    }

    .input-wrapper {
      flex: 1;
      display: flex;
      align-items: center;
      max-width: 800px;

      .el-input {
        flex: 1;
      }

      .check-btn {
        margin-left: 10px;
        padding: 0;
        font-size: 24px;
        color: #85ce61;
        &.is-disabled {
          color: #c0c4cc;
          cursor: not-allowed;
        }
      }
    }
  }

  .keywords-item {
    align-items: flex-start;

    .tags-wrapper {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 8px;

      .el-tag {
        background-color: #f5f5f5;
        border-color: #e8e8e8;
        color: #666;
      }

      .tag-input {
        width: 100px;
      }

      .add-tag-btn {
        border-style: dashed;
        color: #999;
        
        &:hover {
          color: #1890ff;
          border-color: #1890ff;
        }
      }
    }
  }

  .editor-wrapper {
    margin-top: 20px;
    border: 1px solid #dcdfe6;
    border-radius: 4px;
    overflow: hidden;
  }

  .upload-section {
    margin-top: 20px;
    
    .upload-header {
      display: flex;
      align-items: center;
      gap: 15px;
      
      .upload-label {
        font-size: 14px;
        color: #000;
        font-weight: 700;
      }
      
      .upload-tip {
        font-size: 12px;
        color: #909399;
      }
    }
    
    .file-list {
      margin-top: 10px;
      display: flex;
      flex-wrap: wrap;
      gap: 10px;
      font-size: 12px;
      .file-item {
        display: inline-flex;
        align-items: center;
        padding: 6px 12px;
        background: #f5f7fa;
        border-radius: 4px;
        
        .el-icon-document {
          color: #909399;
          margin-right: 8px;
        }
        
        .file-name {
          color: #409eff;
          cursor: pointer;
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
          max-width: 200px;
          
          &:hover {
            text-decoration: underline;
          }
        }
        
        .download-icon {
          color: #67c23a;
          cursor: pointer;
          margin-left: 10px;
          font-size: 16px;
          
          &:hover {
            color: #85ce61;
          }
        }
        
        .remove-icon {
          color: #f56c6c;
          cursor: pointer;
          margin-left: 10px;
          font-size: 16px;
          
          &:hover {
            color: #f78989;
          }
        }
      }
    }
  }

}

.footer {
  flex-shrink: 0;
  min-width: 0;
  box-sizing: border-box;
  display: flex;
  justify-content: flex-end;
  align-items: center;
  height: 60px;
  padding: 0 24px;
  background: #fff;
  box-shadow: 0 -2px 8px rgba(0, 0, 0, 0.08);
  border-radius: 0 0 4px 4px;
  gap: 12px;
}
</style>
</style>
