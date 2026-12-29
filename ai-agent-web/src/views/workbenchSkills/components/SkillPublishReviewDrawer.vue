<template>
  <el-drawer
    :visible="visible"
    size="78%"
    direction="rtl"
    append-to-body
    :with-header="false"
    @update:visible="$emit('update:visible', $event)"
  >
    <div class="spr">
      <div class="spr-header">
        <div>
          <h3 class="spr-title">申请详情：{{ request ? request.skillName : '' }}</h3>
          <p class="spr-subtitle">审核通过后技能对所有工作台用户可见，内容冻结。</p>
        </div>
        <el-button size="small" @click="$emit('update:visible', false)">关闭</el-button>
      </div>

      <template v-if="request">
        <div class="spr-meta">
          <span>申请人：{{ request.applicantUserKey }}</span>
          <span>申请时间：{{ request.createTime }}</span>
          <span>指定审核人：{{ request.assignedReviewerUserKey || '—' }}</span>
          <span>状态：{{ request.status }}</span>
          <span>内容哈希：{{ request.contentHash || '—' }}</span>
        </div>
        <p class="spr-reason">{{ request.applyReason || '（未填写申请说明）' }}</p>

        <div class="spr-section-title">文件清单</div>
        <SkillFileBrowser
          :files="request.files || []"
          :load-content="loadContent"
          :load-download="loadDownload"
        />

        <div class="spr-section-title">审核</div>
        <el-form label-width="90px" size="small">
          <el-form-item label="审核意见">
            <el-input
              v-model="comment"
              type="textarea"
              :rows="3"
              maxlength="1024"
              show-word-limit
              placeholder="驳回时必填"
            />
          </el-form-item>
          <el-form-item label="检查项">
            <el-checkbox-group v-model="checklist">
              <el-checkbox label="hardcodedSecrets">无硬编码密钥</el-checkbox>
              <el-checkbox label="dangerousCommands">无危险命令</el-checkbox>
              <el-checkbox label="descriptionAccurate">描述准确</el-checkbox>
              <el-checkbox label="dependenciesConsistent">依赖一致</el-checkbox>
            </el-checkbox-group>
          </el-form-item>
        </el-form>

        <div v-if="logs && logs.length" class="spr-logs">
          <div class="spr-section-title">操作日志</div>
          <div v-for="log in logs" :key="log.id" class="spr-log">
            <span class="spr-log-action">{{ log.action }}</span>
            <span>{{ log.operatorUserKey }}</span>
            <span class="spr-log-reason">{{ log.reason }}</span>
            <span class="spr-log-time">{{ log.createTime }}</span>
          </div>
        </div>
      </template>

      <div class="spr-footer">
        <el-button @click="$emit('update:visible', false)">关 闭</el-button>
        <el-button
          type="danger"
          :loading="submitting"
          :disabled="!request || !request.canReview"
          @click="submit('REJECT')"
        >驳 回</el-button>
        <el-button
          type="primary"
          :loading="submitting"
          :disabled="!request || !request.canReview"
          @click="submit('APPROVE')"
        >通 过</el-button>
      </div>
    </div>
  </el-drawer>
</template>

<script>
import {
  getPublishFileContent,
  downloadPublishFile
} from '@/api/agentWorkbench'
import SkillFileBrowser from './SkillFileBrowser.vue'

export default {
  name: 'SkillPublishReviewDrawer',
  components: { SkillFileBrowser },
  props: {
    visible: {
      type: Boolean,
      default: false
    },
    request: {
      type: Object,
      default: null
    },
    logs: {
      type: Array,
      default: () => []
    },
    submitting: {
      type: Boolean,
      default: false
    }
  },
  data () {
    return {
      comment: '',
      checklist: []
    }
  },
  watch: {
    request () {
      this.comment = ''
      this.checklist = []
    }
  },
  methods: {
    async loadContent (path) {
      if (!this.request) {
        return { content: '' }
      }
      const res = await getPublishFileContent(this.request.id, path)
      // 拦截器已返回 AjaxResult，取 data 即 WorkbenchFileContent（不要再解一层）
      return res && res.data ? res.data : null
    },
    async loadDownload (file) {
      if (!this.request) {
        return
      }
      const res = await downloadPublishFile(this.request.id, file.path)
      // 响应类型为 blob 时拦截器直接返回 Blob
      const blob = res instanceof Blob ? res : new Blob([res])
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = file.path.substring(file.path.lastIndexOf('/') + 1)
      document.body.appendChild(link)
      link.click()
      document.body.removeChild(link)
      URL.revokeObjectURL(url)
    },
    submit (action) {
      if (action === 'REJECT' && !this.comment.trim()) {
        this.$message.warning('驳回时必须填写原因')
        return
      }
      if (action === 'APPROVE') {
        this.$confirm(
          '通过后技能对所有用户可见，内容冻结。确认通过本次公开申请？',
          '确认通过审核',
          {
            confirmButtonText: '确认通过',
            cancelButtonText: '取消',
            type: 'warning'
          }
        ).then(() => {
          this.emitReview(action)
        }).catch(() => {})
        return
      }
      this.emitReview(action)
    },
    emitReview (action) {
      const checklist = {}
      this.checklist.forEach(key => {
        checklist[key] = true
      })
      this.$emit('review', { action, comment: this.comment, checklist })
    }
  }
}
</script>

<style lang="scss" scoped>
.spr {
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 20px 24px;
  overflow: auto;
}

.spr-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 12px;
  border-bottom: 1px solid #eef0f4;
}

.spr-title {
  margin: 0;
  color: #111827;
  font-size: 18px;
}

.spr-subtitle {
  margin: 4px 0 0;
  color: #6b7280;
  font-size: 12px;
}

.spr-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  padding: 12px 0 4px;
  color: #4b5563;
  font-size: 12px;
}

.spr-reason {
  margin: 8px 0 12px;
  color: #374151;
  font-size: 13px;
  white-space: pre-wrap;
}

.spr-section-title {
  margin: 14px 0 8px;
  color: #111827;
  font-size: 13px;
  font-weight: 600;
}

.spr-logs {
  margin-top: 16px;
}

.spr-log {
  display: flex;
  gap: 12px;
  padding: 5px 0;
  border-bottom: 1px solid #f6f7f9;
  color: #4b5563;
  font-size: 12px;
}

.spr-log-action {
  min-width: 110px;
  color: #111827;
  font-weight: 600;
}

.spr-log-reason {
  flex: 1 1 auto;
}

.spr-log-time {
  flex: 0 0 auto;
  color: #9ca3af;
}

.spr-footer {
  position: sticky;
  bottom: 0;
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 20px;
  padding-top: 12px;
  border-top: 1px solid #eef0f4;
  background: #fff;
}
</style>
