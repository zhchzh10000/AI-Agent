<template>
  <div class="kb-supplement-dialog-root">
  <el-dialog
    :visible.sync="dialogVisible"
    :width="dialogWidth"
    :top="dialogTop"
    append-to-body
    :close-on-click-modal="false"
    custom-class="kb-supplement-dialog-mobile agent-chat-dialog--admin-desktop"
    @open="onDialogOpen"
    @closed="onDialogClosed"
  >
    <span slot="title" class="kb-supplement-dialog-title-wrap">
      <span class="kb-supplement-dialog-title-text">{{ dialogTitle }}</span>
      <div v-if="questionOptions.length > 0" class="kb-supplement-question-select-wrap">
        <div class="kb-supplement-question-select-row">
          <i
            v-if="selectedQuestionOption"
            :class="[selectedQuestionOption.statusIcon, 'kb-question-select-prefix', selectedQuestionOption.statusClass]"
            aria-hidden="true"
          />
          <el-select
            ref="questionSelectRef"
            :value="selectedQuestionKey"
            class="kb-supplement-question-select"
            filterable
            placeholder="选择要补充的问答或手动录入"
            popper-class="kb-supplement-question-popper"
            :title="selectedQuestionTitle"
            :disabled="loading"
            @visible-change="onQuestionSelectVisible"
            @change="onQuestionSelectChange"
          >
            <el-option
              v-for="opt in questionOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            >
              <span class="kb-question-option">
                <i :class="[opt.statusIcon, 'kb-question-option-icon', opt.statusClass]" aria-hidden="true" />
                <span class="kb-question-option-text">{{ opt.optionLabel || opt.label }}</span>
                <span v-if="opt.statusLabel" class="kb-question-option-status">{{ opt.statusLabel }}</span>
              </span>
            </el-option>
          </el-select>
        </div>
        <el-button
          v-if="showNewManualEntryBtn"
          type="text"
          size="mini"
          class="kb-supplement-new-manual-btn"
          :disabled="loading"
          @click="startNewManualEntry"
        >+ 新建一条</el-button>
      </div>
    </span>
    <div v-loading="loading" class="kb-supplement-body">
      <div v-if="(isViewMode || isResubmit) && record && record.submitted" class="kb-supplement-status-section">
        <div class="kb-supplement-status-bar">
          <div class="kb-supplement-status-tags">
            <template v-if="isResubmit">
              <el-tag size="small" :type="statusTagType" effect="plain">{{ record.documentStatusLabel || '未知' }}</el-tag>
              <span v-if="!showRejectReason" class="kb-supplement-resubmit-tip">{{ resubmitTip }}</span>
            </template>
            <template v-else>
              <el-tag size="small" type="success" effect="plain">已补充录入</el-tag>
              <el-tag size="small" :type="statusTagType" effect="plain">{{ record.documentStatusLabel || '未知' }}</el-tag>
            </template>
          </div>
          <el-button
            v-if="isViewMode"
            type="text"
            size="mini"
            class="kb-supplement-refresh-btn"
            icon="el-icon-refresh"
            :loading="refreshing"
            @click="handleRefreshStatus"
          >刷新状态</el-button>
        </div>
        <div v-if="showRejectReason" class="kb-supplement-reject-reason">
          <i class="el-icon-warning-outline kb-supplement-reject-reason__icon" aria-hidden="true" />
          <div class="kb-supplement-reject-reason__body">
            <div class="kb-supplement-reject-reason__head">
              <span class="kb-supplement-reject-reason__label">驳回原因</span>
              <span v-if="isResubmit" class="kb-supplement-reject-reason__hint">请根据原因修改后重新提交</span>
            </div>
            <p class="kb-supplement-reject-reason__text">{{ rejectReasonText }}</p>
          </div>
        </div>
      </div>

      <div class="kb-supplement-field">
        <label class="kb-supplement-label"><span v-if="!isViewMode" class="required">*</span>知识库</label>
        <template v-if="isViewMode">
          <div class="kb-supplement-readonly">{{ knowledgeLabel }}</div>
        </template>
        <template v-else>
          <el-cascader
            ref="knowledgeCascaderRef"
            v-model="knowledgeId"
            :options="cascaderOptions"
            :props="cascaderProps"
            placeholder="请选择二级知识库（叶子节点）"
            filterable
            clearable
            append-to-body
            placement="bottom-start"
            popper-class="kb-supplement-cascader-popper"
            class="kb-supplement-cascader"
            :disabled="!cascaderOptions.length"
            @visible-change="onKnowledgeCascaderVisible"
          />
          <p v-if="cascaderEmptyTip" class="kb-supplement-empty-tip">{{ cascaderEmptyTip }}</p>
        </template>
      </div>

      <div class="kb-supplement-field">
        <label class="kb-supplement-label"><span v-if="!isViewMode" class="required">*</span>标题</label>
        <el-input
          v-if="!isViewMode"
          v-model="title"
          :placeholder="isManualEntry ? '请输入知识库文档标题' : '默认为当前用户问题，可修改'"
          maxlength="100"
          show-word-limit
          clearable
        />
        <div v-else class="kb-supplement-readonly">{{ record.title }}</div>
      </div>

      <div v-if="isViewMode && !isManualEntry && record.questionText" class="kb-supplement-field">
        <label class="kb-supplement-label">用户问题</label>
        <div class="kb-supplement-readonly kb-supplement-readonly--block">{{ record.questionText }}</div>
      </div>

      <div
        class="kb-supplement-field kb-supplement-editor-field"
        :class="{ 'kb-supplement-editor-field--mobile': isMobile && !isViewMode }"
      >
        <label class="kb-supplement-label"><span v-if="!isViewMode" class="required">*</span>正文</label>
        <template v-if="!isViewMode">
          <div v-if="isMobile" class="kb-supplement-editor-mobile">
            <button
              type="button"
              class="kb-insert-image-btn"
              aria-label="插入图片"
              @click="insertEditorImage"
            >
              <span class="kb-insert-image-btn__icon" aria-hidden="true">
                <svg viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg">
                  <rect x="3" y="5" width="18" height="14" rx="2" stroke="currentColor" stroke-width="1.8"/>
                  <circle cx="8.5" cy="10" r="1.5" fill="currentColor"/>
                  <path d="M21 17l-5.2-5.2a1.2 1.2 0 0 0-1.7 0L7 19" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>
                  <path d="M14 8h4M16 6v4" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
                </svg>
              </span>
              <span class="kb-insert-image-btn__text">
                <span class="kb-insert-image-btn__title">插入图片</span>
                <span class="kb-insert-image-btn__hint">点击从相册选择，可插入多张</span>
              </span>
              <i class="el-icon-arrow-right kb-insert-image-btn__chevron" aria-hidden="true" />
            </button>
            <editor
              :key="'kb-editor-' + editorResetKey"
              ref="contentEditorRef"
              v-model="contentFormatted"
              :height="editorHeight"
              toolbar-preset="none"
            />
          </div>
          <editor
            v-else
            :key="'kb-editor-' + editorResetKey"
            ref="contentEditorRef"
            v-model="contentFormatted"
            :height="editorHeight"
            toolbar-preset="full"
          />
        </template>
        <div v-else class="kb-supplement-readonly kb-supplement-readonly--html markdown-body" v-html="readonlyContentHtml" />
      </div>
    </div>

    <span slot="footer" class="dialog-footer kb-supplement-dialog-footer">
      <el-button @click="dialogVisible = false">{{ isViewMode ? '关 闭' : '取 消' }}</el-button>
      <el-button
        v-if="isViewMode && record && record.canWithdraw"
        type="warning"
        plain
        :loading="withdrawing"
        @click="handleWithdraw"
      >撤回提交</el-button>
      <el-button
        v-if="!isViewMode"
        type="primary"
        :loading="submitting"
        :disabled="!canSubmit"
        :title="submitDisabledTip"
        @click="handleSubmit"
      >{{ isResubmit ? '重新提交' : '确认录入' }}</el-button>
    </span>
  </el-dialog>

  <!-- 撤回确认：不用 MessageBox，避免移动端叠在补充弹窗上位置错乱 -->
  <el-dialog
    title="撤回提交"
    :visible.sync="withdrawConfirmVisible"
    width="450px"
    append-to-body
    custom-class="edit-session-dialog-mobile agent-chat-dialog--admin-desktop kb-supplement-withdraw-confirm"
    :close-on-click-modal="false"
  >
    <p class="delete-confirm-msg">确定撤回该条知识库补充吗？撤回后可修改内容并重新提交。</p>
    <span slot="footer" class="dialog-footer">
      <el-button @click="withdrawConfirmVisible = false">取 消</el-button>
      <el-button type="warning" :loading="withdrawing" :disabled="withdrawing" @click="executeWithdraw">确定撤回</el-button>
    </span>
  </el-dialog>
  </div>
</template>

<script>
import Editor from '@/components/Editor'
import { documentAuditPermission, tokens } from '@/api/knowledgeBaseManagement'
import { kbSupplementStatusHint } from '@/utils/documentAuditUi'
import { looksLikeMarkdown, normalizeEditorContent } from '@/utils/editorMarkdown'
import {
  buildKbSupplementCascaderOptions,
  buildDefaultKbSupplementHtml,
  formatKbKnowledgeLabel,
  getKbSupplementEmptyTip,
  htmlToPlainText,
  hasSelectableKbLeaves,
  resolveSupplementKnowledgeId,
  resolveOneSupplementTag,
  normalizeSupplementSessionId,
  isManualKbSupplementMessageId,
  isManualKbSupplementNewOption
} from '@/utils/chatKbSupplement'

export default {
  name: 'ChatKbSupplementDialog',
  components: { Editor },
  props: {
    visible: { type: Boolean, default: false },
    /** 与页面 currentChatApi 一致 */
    chatApi: { type: Object, required: true },
    knowledgeBases: { type: Array, default: () => [] },
    agentId: { type: [Number, String], default: null },
    sessionId: { type: [Number, String], default: null },
    messageId: { type: [Number, String], default: null },
    versionOrder: { type: Number, default: 0 },
    userQuestion: { type: String, default: '' },
    /** 打开时若已有记录则直接查看 */
    initialRecord: { type: Object, default: null },
    /** 当前会话可补充的问答列表 */
    questionOptions: { type: Array, default: () => [] },
    selectedQuestionKey: { type: String, default: '' }
  },
  data() {
    return {
      dialogVisible: false,
      loading: false,
      isViewMode: false,
      isResubmit: false,
      record: null,
      knowledgeId: null,
      title: '',
      contentFormatted: '',
      submitting: false,
      withdrawing: false,
      withdrawConfirmVisible: false,
      refreshing: false,
      needAudit: true,
      auditRoleType: 'REQUIRED',
      loadingPermission: false,
      isMobile: false,
      editorHeight: 280,
      editorResetKey: 0,
      cascaderProps: {
        value: 'value',
        label: 'label',
        children: 'children',
        emitPath: false,
        checkStrictly: false
      }
    }
  },
  computed: {
    dialogTitle() {
      if (this.isResubmit) {
        const s = this.record && this.record.documentStatus
        if (s === 'withdrawn') return '撤回后重新提交'
        if (s === 'rejected') return '驳回后重新提交'
        return '重新提交补充录入'
      }
      return this.isViewMode ? '已补充录入知识库' : '补充录入知识库'
    },
    resubmitTip() {
      const s = this.record && this.record.documentStatus
      const hint = kbSupplementStatusHint(s, this.needAudit)
      if (hint) return hint
      return '修改内容后可重新提交'
    },
    rejectReasonText() {
      return ((this.record && this.record.rejectReason) || '').trim()
    },
    showRejectReason() {
      return this.record && this.record.documentStatus === 'rejected' && !!this.rejectReasonText
    },
    readonlyContentHtml() {
      const html = ((this.record && this.record.contentFormatted) || '').trim()
      const plain = ((this.record && this.record.contentPlain) || '').trim()
      const raw = html || plain
      if (!raw) return '—'
      return normalizeEditorContent(raw) || '—'
    },
    isManualEntry() {
      return isManualKbSupplementMessageId(this.messageId)
    },
    resolvedSessionId() {
      return normalizeSupplementSessionId(this.sessionId)
    },
    resolvedKnowledgeId() {
      const v = this.knowledgeId
      if (Array.isArray(v)) {
        return v.length ? v[v.length - 1] : null
      }
      return v
    },
    selectedQuestionOption() {
      if (!this.selectedQuestionKey) return null
      return (this.questionOptions || []).find(o => o.value === this.selectedQuestionKey) || null
    },
    selectedQuestionTitle() {
      const opt = this.selectedQuestionOption
      if (!opt) return ''
      if (isManualKbSupplementNewOption(opt)) {
        return opt.questionLabel || opt.label || '手动录入'
      }
      return opt.question || opt.optionLabel || opt.label || ''
    },
    showNewManualEntryBtn() {
      return (this.questionOptions || []).some(o => isManualKbSupplementNewOption(o))
    },
    cascaderOptions() {
      return buildKbSupplementCascaderOptions(this.knowledgeBases)
    },
    cascaderEmptyTip() {
      return getKbSupplementEmptyTip(this.knowledgeBases, this.cascaderOptions)
    },
    knowledgeLabel() {
      return formatKbKnowledgeLabel(this.record) || '—'
    },
    statusTagType() {
      const s = this.record && this.record.documentStatus
      if (s === 'pending' || s === 'processing') return 'warning'
      if (s === 'enabled') return 'success'
      if (s === 'rejected') return 'danger'
      if (s === 'withdrawn') return 'info'
      if (s === 'failed') return 'danger'
      return 'info'
    },
    canSubmit() {
      if (!hasSelectableKbLeaves(this.cascaderOptions)) return false
      const resolved = resolveSupplementKnowledgeId(
        this.resolvedKnowledgeId,
        this.knowledgeBases,
        this.cascaderOptions
      )
      if (!resolved.id || resolved.error) return false
      if (!(this.title || '').trim()) return false
      return !!htmlToPlainText(this.contentFormatted)
    },
    submitDisabledTip() {
      if (this.canSubmit) return ''
      if (!hasSelectableKbLeaves(this.cascaderOptions)) {
        return '当前无可选二级知识库'
      }
      const resolved = resolveSupplementKnowledgeId(
        this.resolvedKnowledgeId,
        this.knowledgeBases,
        this.cascaderOptions
      )
      if (!resolved.id || resolved.error) {
        return resolved.error || '请选择二级知识库'
      }
      if (!(this.title || '').trim()) {
        return this.isManualEntry ? '请填写标题' : '请填写标题（或确认用户问题）'
      }
      return '请填写正文内容'
    },
    dialogWidth() {
      return this.isMobile ? '100%' : '720px'
    },
    dialogTop() {
      return this.isMobile ? '2vh' : '8vh'
    }
  },
  watch: {
    visible: {
      immediate: true,
      handler(v) {
        this.dialogVisible = !!v
      }
    },
    dialogVisible(v) {
      this.$emit('update:visible', v)
    },
    selectedQuestionKey(val, oldVal) {
      if (!this.dialogVisible || !val || val === oldVal) return
      const opt = (this.questionOptions || []).find(o => o.value === val)
      // 「+ 新建手动录入」在 onQuestionSelectChange / startNewManualEntry 中清空表单
      if (isManualKbSupplementNewOption(opt)) return
      this.onDialogOpen()
    }
  },
  mounted() {
    this.syncMobile()
    this.calcEditorHeight()
    window.addEventListener('resize', this.onWindowResize)
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.onWindowResize)
  },
  methods: {
    syncMobile() {
      this.isMobile = typeof window !== 'undefined' && window.innerWidth <= 768
    },
    onWindowResize() {
      this.syncMobile()
      this.calcEditorHeight()
      this.syncQuestionSelectPopperWidth()
    },
    calcEditorHeight() {
      const vh = window.innerHeight || 600
      if (this.isMobile) {
        // 预留标题、表单字段、底栏与安全区，正文区尽量可用
        const reserved = this.isViewMode ? 220 : 260
        const h = vh - reserved
        this.editorHeight = Math.max(120, Math.min(h, Math.floor(vh * 0.38)))
      } else {
        const h = vh - 420
        this.editorHeight = h < 160 ? 160 : Math.min(h, 360)
      }
    },
    async fetchViewRecord() {
      if (this.isManualEntry && !this.resolvedSessionId) {
        return null
      }
      const res = await this.chatApi.kbSupplementGetByMessage(
        this.messageId,
        this.versionOrder,
        this.isManualEntry ? this.resolvedSessionId : undefined
      )
      if (res && res.code === 200 && res.data && res.data.submitted) {
        return res.data
      }
      return null
    },
    insertEditorImage() {
      const editor = this.$refs.contentEditorRef
      if (editor && typeof editor.openImageUpload === 'function') {
        editor.openImageUpload()
      }
    },
    onKnowledgeCascaderVisible(visible) {
      if (!visible) {
        document.querySelectorAll('.kb-supplement-cascader-popper').forEach((p) => {
          p.style.minWidth = ''
        })
        return
      }
      if (!this.isMobile) return
      this.$nextTick(() => {
        const triggerEl = this.$refs.knowledgeCascaderRef && this.$refs.knowledgeCascaderRef.$el
        const poppers = document.querySelectorAll('.kb-supplement-cascader-popper')
        const popper = poppers[poppers.length - 1]
        if (!triggerEl || !popper) return
        const w = Math.round(triggerEl.getBoundingClientRect().width)
        if (w > 0) {
          popper.style.minWidth = `${w}px`
        }
        popper.style.width = ''
        popper.style.maxWidth = ''
      })
    },
    onQuestionSelectChange(value) {
      const opt = (this.questionOptions || []).find(o => o.value === value)
      if (!opt) return
      const isNewManual = isManualKbSupplementNewOption(opt)
      if (value === this.selectedQuestionKey && !isNewManual) return
      this.$emit('question-change', opt)
      if (isNewManual) {
        this.$nextTick(() => {
          this.$nextTick(() => this.applyNewManualEntryBlank())
        })
      }
    },
    startNewManualEntry() {
      const opt = (this.questionOptions || []).find(o => isManualKbSupplementNewOption(o))
      if (!opt) return
      this.$emit('question-change', opt)
      this.$nextTick(() => {
        this.$nextTick(() => this.applyNewManualEntryBlank())
      })
    },
    applyNewManualEntryBlank() {
      this.isViewMode = false
      this.isResubmit = false
      this.record = null
      this.resetCreateForm()
      this.editorResetKey += 1
      this.fetchPermission().then(() => this.calcEditorHeight())
    },
    onQuestionSelectVisible(visible) {
      if (!visible) return
      this.$nextTick(() => this.syncQuestionSelectPopperWidth())
    },
    syncQuestionSelectPopperWidth() {
      const selectEl = this.$refs.questionSelectRef && this.$refs.questionSelectRef.$el
      if (!selectEl) return
      const rawW = Math.round(selectEl.getBoundingClientRect().width)
      const maxW = Math.round(window.innerWidth - 32)
      const width = rawW > 0 ? Math.min(rawW, maxW) : 0
      if (width <= 0) return
      const poppers = document.querySelectorAll('.kb-supplement-question-popper.el-select-dropdown')
      const popper = poppers[poppers.length - 1]
      if (!popper) return
      popper.style.width = `${width}px`
      popper.style.minWidth = `${width}px`
      popper.style.maxWidth = `${maxW}px`
    },
    async onDialogOpen() {
      this.loading = true
      try {
        const cached = this.initialRecord && this.initialRecord.submitted ? this.initialRecord : null
        // batch 列表不含正文，查看模式必须拉 by-message 详情（与「刷新状态」一致）
        let rec = await this.fetchViewRecord()
        if (!rec && cached) {
          rec = cached
        }
        if (rec && rec.submitted) {
          if (this.canRecordResubmit(rec)) {
            this.isViewMode = false
            this.isResubmit = true
            this.record = rec
            this.fillFormFromRecord(rec)
            await this.fetchPermission()
          } else {
            this.isViewMode = true
            this.isResubmit = false
            this.record = rec
          }
        } else {
          this.isViewMode = false
          this.isResubmit = false
          this.record = null
          this.resetCreateForm()
          await this.fetchPermission()
        }
        this.calcEditorHeight()
      } catch (e) {
        this.isViewMode = false
        this.isResubmit = false
        this.resetCreateForm()
      } finally {
        this.loading = false
      }
    },
    async handleRefreshStatus() {
      if (!this.isViewMode || this.messageId == null) return
      this.refreshing = true
      try {
        const rec = await this.fetchViewRecord()
        if (rec) {
          this.record = rec
          if (this.canRecordResubmit(rec)) {
            this.isViewMode = false
            this.isResubmit = true
            this.fillFormFromRecord(rec)
          } else {
            this.isViewMode = true
            this.isResubmit = false
          }
          this.$emit('refreshed', rec)
          this.$message.success('文档状态已更新')
        } else {
          this.$message.warning('未找到补充记录')
        }
      } catch (e) {
        console.warn('handleRefreshStatus', e)
        this.$message.error('刷新失败，请稍后重试')
      } finally {
        this.refreshing = false
      }
    },
    onDialogClosed() {
      this.submitting = false
      this.withdrawing = false
      this.withdrawConfirmVisible = false
      this.refreshing = false
      this.isViewMode = false
      this.isResubmit = false
      this.record = null
    },
    canRecordResubmit(rec) {
      if (!rec || !rec.submitted) return false
      if (rec.canResubmit === true) return true
      const s = rec.documentStatus
      return s === 'rejected' || s === 'withdrawn'
    },
    fillFormFromRecord(rec) {
      const q = (this.isManualEntry ? '' : (this.userQuestion || rec.questionText || '')).trim()
      const title = (rec.title || '').trim()
      this.title = title || (q.length > 100 ? q.slice(0, 100) : q)
      this.knowledgeId = rec.knowledgeId != null ? rec.knowledgeId : null
      const html = (rec.contentFormatted || '').trim()
      const plain = (rec.contentPlain || '').trim()
      if (html) {
        this.contentFormatted = html
      } else if (plain) {
        if (looksLikeMarkdown(plain)) {
          this.contentFormatted = plain
        } else {
          const esc = plain
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
          this.contentFormatted = `<p>${esc}</p>`
        }
      } else {
        this.contentFormatted = buildDefaultKbSupplementHtml()
      }
    },
    resetCreateForm() {
      if (this.isManualEntry) {
        this.title = ''
      } else {
        const q = (this.userQuestion || '').trim()
        this.title = q.length > 100 ? q.slice(0, 100) : q
      }
      this.knowledgeId = null
      this.contentFormatted = buildDefaultKbSupplementHtml()
    },
    fetchPermission() {
      this.loadingPermission = true
      return documentAuditPermission()
        .then(res => {
          if (res && res.code === 200 && res.data) {
            this.needAudit = res.data.needAudit !== false
            this.auditRoleType = res.data.auditRoleType || (this.needAudit ? 'REQUIRED' : 'EXEMPT_ROLE')
          }
        })
        .catch(() => {
          this.needAudit = true
          this.auditRoleType = 'REQUIRED'
        })
        .finally(() => {
          this.loadingPermission = false
        })
    },
    async handleSubmit() {
      if (!this.canSubmit) return
      const sessionId = this.resolvedSessionId
      if (!sessionId) {
        this.$message.warning('请先选择或创建会话')
        return
      }
      const plain = htmlToPlainText(this.contentFormatted)
      if (!plain) {
        this.$message.warning('请输入正文内容')
        return
      }
      const resolved = resolveSupplementKnowledgeId(
        this.resolvedKnowledgeId,
        this.knowledgeBases,
        this.cascaderOptions
      )
      if (resolved.error) {
        this.$message.warning(resolved.error)
        return
      }
      const title = (this.title || '').trim()
      this.submitting = true
      let tagList = []
      try {
        const qForTag = this.isManualEntry ? '' : this.userQuestion
        tagList = await resolveOneSupplementTag(tokens, resolved.id, title, qForTag)
      } catch (e) {
        console.warn('resolveOneSupplementTag', e)
      }
      const payload = {
        agentId: Number(this.agentId),
        sessionId,
        messageId: Number(this.messageId),
        versionOrder: this.versionOrder != null ? this.versionOrder : 0,
        questionText: (this.isManualEntry ? '' : (this.userQuestion || '')).trim(),
        knowledgeId: resolved.id,
        title,
        docType: 'text',
        contentFormatted: this.contentFormatted,
        contentPlain: plain,
        attachments: '',
        tags: tagList
      }
      this.chatApi.kbSupplementSubmit(payload)
        .then(res => {
          if (res && res.code === 200) {
            const data = res.data || {}
            const pendingMsg = this.isResubmit
              ? '已重新提交，文档进入待审核，审核通过后将纳入知识库'
              : '已提交，文档进入待审核，审核通过后将纳入知识库'
            const okMsg = this.isResubmit
              ? (res.msg || '已重新提交并生效')
              : (res.msg || '已录入知识库并生效')
            const msg = this.auditRoleType === 'REQUIRED' || this.needAudit
              ? pendingMsg
              : okMsg
            this.$message.success(msg)
            this.dialogVisible = false
            this.$emit('success', data)
          } else {
            this.$message.error((res && res.msg) || '提交失败')
          }
        })
        .catch((err) => {
          const msg = (err && err.message) || (typeof err === 'string' ? err : '') || '提交失败，请重试'
          this.$message.error(msg)
        })
        .finally(() => {
          this.submitting = false
        })
    },
    handleWithdraw() {
      if (!this.record || !this.record.id) return
      this.withdrawConfirmVisible = true
    },
    executeWithdraw() {
      if (!this.record || !this.record.id || this.withdrawing) return
      this.withdrawing = true
      this.chatApi.kbSupplementWithdraw(this.record.id)
        .then(async res => {
          if (res && res.code === 200) {
            const data = res.data || {}
            this.$message.success('已撤回，可修改后重新提交')
            this.record = data
            this.withdrawConfirmVisible = false
            this.$emit('withdrawn', data)
            if (this.canRecordResubmit(data)) {
              this.isViewMode = false
              this.isResubmit = true
              this.fillFormFromRecord(data)
              await this.fetchPermission()
              this.calcEditorHeight()
            } else {
              this.dialogVisible = false
            }
          } else {
            this.$message.error((res && res.msg) || '撤回失败')
          }
        })
        .catch(() => this.$message.error('撤回失败'))
        .finally(() => {
          this.withdrawing = false
        })
    }
  }
}
</script>

<style lang="scss" scoped>
.kb-supplement-dialog-root {
  display: contents;
}

.kb-supplement-dialog-title-wrap {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  width: 100%;
  max-width: 100%;
  box-sizing: border-box;
}

.kb-supplement-dialog-title-text {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  line-height: 1.4;
  padding-right: 28px;
  box-sizing: border-box;
}

.kb-supplement-question-select-wrap {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  width: 100%;
  max-width: 100%;
  min-width: 0;
  box-sizing: border-box;
}

.kb-supplement-question-select-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  min-width: 0;
  position: relative;
  box-sizing: border-box;
}

.kb-supplement-new-manual-btn {
  align-self: flex-end;
  flex-shrink: 0;
  padding: 0 2px;
  margin: 0;
  font-weight: 500;
  font-size: 13px;
  color: #4f46e5;
  white-space: nowrap;
}

@media (min-width: 769px) {
  .kb-supplement-question-select-wrap {
    flex-direction: row;
    align-items: center;
    flex-wrap: nowrap;
  }

  .kb-supplement-new-manual-btn {
    order: -1;
    align-self: center;
  }

  .kb-supplement-question-select-row {
    order: 0;
    flex: 1;
    min-width: 0;
  }
}

.kb-question-select-prefix {
  flex-shrink: 0;
  font-size: 16px;
  line-height: 1;
}

.kb-supplement-question-select {
  flex: 1;
  min-width: 0;
  max-width: 100%;
  width: 100%;

  ::v-deep .el-input {
    display: block;
    width: 100%;
    max-width: 100%;
  }

  ::v-deep .el-input__inner,
  ::v-deep input.el-select__input {
    display: block;
    width: 100%;
    max-width: 100%;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    padding-right: 30px;
    box-sizing: border-box;
  }
}

.kb-supplement-body {
  overflow: visible;
}

.kb-supplement-status-section {
  margin-bottom: 12px;
}

.kb-supplement-status-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.kb-supplement-reject-reason {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin-top: 10px;
  padding: 10px 12px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  border-radius: 8px;
  box-sizing: border-box;
}

.kb-supplement-reject-reason__icon {
  flex-shrink: 0;
  margin-top: 2px;
  font-size: 16px;
  line-height: 1;
  color: #dc2626;
}

.kb-supplement-reject-reason__body {
  flex: 1;
  min-width: 0;
}

.kb-supplement-reject-reason__head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 6px;
}

.kb-supplement-reject-reason__label {
  font-size: 13px;
  font-weight: 600;
  color: #b91c1c;
  line-height: 1.4;
}

.kb-supplement-reject-reason__hint {
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.4;
}

.kb-supplement-reject-reason__text {
  margin: 0;
  font-size: 14px;
  line-height: 1.55;
  color: #7f1d1d;
  word-break: break-word;
  white-space: pre-wrap;
}

.kb-supplement-status-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  flex: 1;
  min-width: 0;
}

.kb-supplement-resubmit-tip {
  font-size: 13px;
  color: #64748b;
  line-height: 1.4;
}

.kb-supplement-refresh-btn {
  flex-shrink: 0;
  padding: 4px 8px;
  color: #3b82f6;
}

.kb-supplement-field {
  margin-bottom: 16px;
}

.kb-supplement-label {
  display: block;
  margin-bottom: 8px;
  font-size: 14px;
  color: #334155;
  font-weight: 500;

  .required {
    color: #f56c6c;
    margin-right: 4px;
  }
}

.kb-supplement-readonly {
  font-size: 14px;
  color: #1e293b;
  line-height: 1.5;
  word-break: break-word;

  &--block {
    padding: 10px 12px;
    background: #f8fafc;
    border-radius: 8px;
    border: 1px solid #e2e8f0;
  }

  &--html {
    min-height: 80px;
    max-height: 280px;
    overflow-y: auto;
    scrollbar-width: none;
    -ms-overflow-style: none;

    &::-webkit-scrollbar {
      display: none;
      width: 0;
      height: 0;
    }
  }
}

.kb-supplement-cascader {
  width: 100%;
}

.kb-supplement-empty-tip {
  margin: 6px 0 0;
  font-size: 12px;
  color: #94a3b8;
}

.kb-supplement-editor-field {
  margin-bottom: 0;
}

.kb-supplement-editor-mobile {
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  overflow: hidden;
  background: #fff;
}

.kb-insert-image-btn {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  min-height: 56px;
  padding: 10px 14px;
  margin: 0;
  border: none;
  border-bottom: 1px solid #e2e8f0;
  background: linear-gradient(180deg, #f8fafc 0%, #f1f5f9 100%);
  cursor: pointer;
  box-sizing: border-box;
  -webkit-tap-highlight-color: transparent;
  transition: background 0.15s ease;

  &:active {
    background: #e2e8f0;
  }
}

.kb-insert-image-btn__icon {
  flex-shrink: 0;
  width: 44px;
  height: 44px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 12px;
  background: linear-gradient(145deg, #eef2ff 0%, #e0e7ff 100%);
  color: #6366f1;
  box-shadow: inset 0 0 0 1px rgba(99, 102, 241, 0.12);

  svg {
    width: 24px;
    height: 24px;
  }
}

.kb-insert-image-btn__text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  text-align: left;
}

.kb-insert-image-btn__title {
  font-size: 15px;
  font-weight: 600;
  color: #334155;
  line-height: 1.3;
}

.kb-insert-image-btn__hint {
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.35;
}

.kb-insert-image-btn__chevron {
  flex-shrink: 0;
  font-size: 14px;
  color: #cbd5e1;
}
</style>

<style lang="scss">
/* 弹窗内可滚动区域：保留滚动能力，隐藏滚动条 */
.el-dialog.kb-supplement-dialog-mobile .el-dialog__body,
.el-dialog.kb-supplement-dialog-mobile .kb-supplement-readonly--html,
.el-dialog.kb-supplement-dialog-mobile .kb-supplement-editor-field .ql-toolbar,
.el-dialog.kb-supplement-dialog-mobile .kb-supplement-editor-field .ql-container .ql-editor {
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.el-dialog.kb-supplement-dialog-mobile .el-dialog__body::-webkit-scrollbar,
.el-dialog.kb-supplement-dialog-mobile .kb-supplement-readonly--html::-webkit-scrollbar,
.el-dialog.kb-supplement-dialog-mobile .kb-supplement-editor-field .ql-toolbar::-webkit-scrollbar,
.el-dialog.kb-supplement-dialog-mobile .kb-supplement-editor-field .ql-container .ql-editor::-webkit-scrollbar {
  display: none;
  width: 0;
  height: 0;
}

/* 与强反馈/编辑会话一致：wrapper 居中 + 安全区 */
.el-dialog__wrapper:has(.kb-supplement-dialog-mobile) {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: max(12px, env(safe-area-inset-top)) max(12px, env(safe-area-inset-right)) max(12px, env(safe-area-inset-bottom)) max(12px, env(safe-area-inset-left));
  box-sizing: border-box;
}

.el-dialog.kb-supplement-dialog-mobile {
  margin-top: 0 !important;
  margin-bottom: 0 !important;
  border-radius: 14px;
  overflow: hidden;
  box-shadow: 0 8px 32px rgba(15, 23, 42, 0.12);
  display: flex;
  flex-direction: column;
  max-height: 92vh;
}

@media (min-width: 769px) {
  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop {
    width: 720px !important;
    max-height: 90vh;
  }
  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__header {
    padding: 18px 20px 12px;
    flex-shrink: 0;
  }
  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__title {
    display: block;
    font-size: 16px;
    line-height: 1.4;
    padding-right: 0;
    width: 100%;
    max-width: 100%;
    overflow: hidden;
    box-sizing: border-box;
  }

  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop .kb-supplement-question-select-wrap {
    max-width: 100%;
    min-width: 0;
  }

  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop .kb-supplement-question-select .el-input__inner {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop .kb-supplement-dialog-title-text {
    padding-right: 32px;
  }

  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop .kb-supplement-question-select-wrap .el-select {
    display: block;
    width: 100%;
  }
  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__body {
    padding: 16px 20px;
    flex: 1 1 auto;
    min-height: 0;
    max-height: calc(90vh - 130px);
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
  }
  .el-dialog.kb-supplement-dialog-mobile.agent-chat-dialog--admin-desktop .el-dialog__footer {
    padding: 12px 20px 16px;
    flex-shrink: 0;
  }
}

@media (max-width: 768px) {
  .el-dialog.kb-supplement-dialog-mobile {
    width: calc(100vw - 24px) !important;
    max-width: 100% !important;
    max-height: min(92vh, calc(100dvh - 24px));
    margin-left: auto !important;
    margin-right: auto !important;
  }

  .el-dialog.kb-supplement-dialog-mobile .el-dialog__header {
    padding: 14px 16px 10px;
    flex-shrink: 0;
  }

  .el-dialog.kb-supplement-dialog-mobile .el-dialog__title {
    display: block;
    font-size: 16px;
    line-height: 1.4;
    padding-right: 0;
    width: 100%;
    max-width: 100%;
    overflow: hidden;
    box-sizing: border-box;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-question-select-wrap {
    width: 100%;
    max-width: 100%;
    min-width: 0;
    gap: 6px;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-new-manual-btn {
    align-self: stretch;
    text-align: right;
    padding: 2px 0 0;
    min-height: 28px;
    line-height: 1.3;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-question-select-row {
    width: 100%;
    max-width: 100%;
    min-width: 0;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-question-select-row .kb-supplement-question-select {
    width: 100%;
    max-width: 100%;
    flex: 1;
    min-width: 0;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-question-select-row .kb-question-select-prefix {
    position: absolute;
    left: 10px;
    top: 50%;
    transform: translateY(-50%);
    z-index: 2;
    pointer-events: none;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-question-select-row .el-select {
    display: block;
    width: 100%;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-question-select-row .el-input {
    width: 100%;
    max-width: 100%;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-question-select-row .el-input__inner {
    width: 100%;
    max-width: 100%;
    height: 36px;
    line-height: 36px;
    padding-left: 30px;
    padding-right: 28px;
    font-size: 15px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    box-sizing: border-box;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-cascader .el-input__inner {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .el-dialog.kb-supplement-dialog-mobile .el-dialog__body {
    padding: 12px 16px 8px;
    flex: 1 1 auto;
    min-height: 0;
    max-height: none;
    overflow-y: auto;
    -webkit-overflow-scrolling: touch;
    box-sizing: border-box;
  }

  .el-dialog.kb-supplement-dialog-mobile .el-dialog__footer {
    padding: 10px 16px max(14px, env(safe-area-inset-bottom, 0px));
    flex-shrink: 0;
    box-sizing: border-box;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-dialog-footer {
    display: flex !important;
    flex-direction: row;
    flex-wrap: wrap;
    align-items: stretch;
    justify-content: stretch;
    gap: 10px;
    width: 100%;
    box-sizing: border-box;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-dialog-footer .el-button {
    flex: 1 1 calc(50% - 6px);
    min-width: 0;
    margin: 0 !important;
    min-height: 44px;
    padding: 10px 12px !important;
    font-size: 15px;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-dialog-footer .el-button:only-child {
    flex: 1 1 100%;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-dialog-footer .el-button + .el-button {
    margin-left: 0 !important;
  }

  .kb-supplement-field {
    margin-bottom: 14px;
  }

  .kb-supplement-label {
    font-size: 15px;
    margin-bottom: 6px;
  }

  .kb-supplement-reject-reason {
    margin-top: 8px;
    padding: 10px;
  }

  .kb-supplement-reject-reason__head {
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
    margin-bottom: 8px;
  }

  .kb-supplement-reject-reason__label {
    font-size: 14px;
  }

  .kb-supplement-reject-reason__text {
    font-size: 15px;
  }

  .kb-supplement-cascader {
    width: 100%;
  }

  .kb-supplement-cascader .el-input__inner {
    font-size: 16px;
  }

  .kb-supplement-field .el-input__inner {
    font-size: 16px;
  }

  .kb-supplement-readonly--html {
    max-height: min(40vh, 240px);
    font-size: 14px;
  }

  /* 移动端正文：自定义插入图片条 + 无 Quill 工具栏 */
  .kb-supplement-editor-field--mobile .kb-supplement-editor-mobile {
    border-color: #e2e8f0;
  }

  .kb-supplement-editor-field--mobile .kb-insert-image-btn {
    min-height: 58px;
    padding: 12px 14px;
  }

  .kb-supplement-editor-field--mobile .kb-insert-image-btn__icon {
    width: 46px;
    height: 46px;
  }

  .kb-supplement-editor-field--mobile .kb-insert-image-btn__title {
    font-size: 16px;
  }

  .kb-supplement-editor-field--mobile .kb-insert-image-btn__hint {
    font-size: 13px;
  }

  .kb-supplement-editor-field--mobile .editor.editor--no-toolbar .ql-toolbar {
    display: none !important;
  }

  .kb-supplement-editor-field--mobile .editor.editor--no-toolbar .ql-container {
    border: none !important;
    font-size: 16px;
  }

  .kb-supplement-editor-field--mobile .editor.editor--no-toolbar .ql-editor {
    min-height: 120px;
    padding: 14px;
    line-height: 1.55;
    font-size: 16px;
  }

  .kb-supplement-editor-field--mobile .editor.editor--no-toolbar .ql-editor.ql-blank::before {
    font-size: 16px;
    color: #94a3b8;
    font-style: normal;
  }

  .kb-supplement-editor-field--mobile .ql-editor img {
    max-width: 100%;
    height: auto;
    border-radius: 8px;
    margin: 8px 0;
  }
}

@media (max-width: 480px) {
  .el-dialog.kb-supplement-dialog-mobile {
    width: calc(100vw - 16px) !important;
    max-height: min(94vh, calc(100dvh - 16px));
    border-radius: 12px;
  }

  .el-dialog.kb-supplement-dialog-mobile .el-dialog__header {
    padding: 12px 14px 8px;
  }

  .el-dialog.kb-supplement-dialog-mobile .el-dialog__title {
    font-size: 15px;
  }

  .el-dialog.kb-supplement-dialog-mobile .el-dialog__body {
    padding: 10px 14px 6px;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-dialog-footer {
    flex-direction: column-reverse;
    gap: 8px;
  }

  .el-dialog.kb-supplement-dialog-mobile .kb-supplement-dialog-footer .el-button {
    flex: none !important;
    width: 100% !important;
    min-height: 42px;
    font-size: 14px;
  }
}
</style>

<style lang="scss">
/* 下拉挂载在 body，需非 scoped */
.kb-supplement-question-popper {
  box-sizing: border-box;

  .el-select-dropdown__item {
    height: auto;
    min-height: 34px;
    padding: 8px 12px;
    line-height: 1.35;
  }

  .kb-question-option {
    display: flex;
    align-items: center;
    gap: 8px;
    width: 100%;
    min-width: 0;
  }

  .kb-question-option-icon {
    flex-shrink: 0;
    font-size: 15px;
    line-height: 1;
  }

  .kb-question-option-text {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    color: #334155;
    font-size: 13px;
  }

  .kb-question-option-status {
    flex-shrink: 0;
    font-size: 11px;
    font-weight: 600;
    padding: 1px 6px;
    border-radius: 4px;
    line-height: 1.3;
    white-space: nowrap;
  }

  .kb-supplement--none {
    color: #6366f1;
  }

  .kb-supplement--none + .kb-question-option-text + .kb-question-option-status,
  .kb-question-option-status:empty {
    display: none;
  }

  .kb-supplement--pending {
    color: #d97706;
  }

  .kb-supplement--pending + .kb-question-option-text + .kb-question-option-status,
  .el-select-dropdown__item .kb-supplement--pending ~ .kb-question-option-status {
    color: #b45309;
    background: #fffbeb;
  }

  .kb-supplement--enabled {
    color: #059669;
  }

  .el-select-dropdown__item .kb-supplement--enabled ~ .kb-question-option-status {
    color: #047857;
    background: #ecfdf5;
  }

  .kb-supplement--rejected {
    color: #dc2626;
  }

  .el-select-dropdown__item .kb-supplement--rejected ~ .kb-question-option-status {
    color: #b91c1c;
    background: #fef2f2;
  }

  .kb-supplement--withdrawn {
    color: #64748b;
  }

  .el-select-dropdown__item .kb-supplement--withdrawn ~ .kb-question-option-status {
    color: #475569;
    background: #f1f5f9;
  }

  .kb-supplement--failed {
    color: #dc2626;
  }

  .el-select-dropdown__item .kb-supplement--failed ~ .kb-question-option-status {
    color: #b91c1c;
    background: #fef2f2;
  }

  .kb-supplement--default {
    color: #3b82f6;
  }

  .kb-supplement--manual {
    color: #6366f1;
  }

  .el-select-dropdown__item .kb-supplement--manual ~ .kb-question-option-status {
    color: #4338ca;
    background: #eef2ff;
  }

  .el-select-dropdown__item .kb-supplement--default ~ .kb-question-option-status {
    color: #1d4ed8;
    background: #eff6ff;
  }
}

@media (max-width: 768px) {
  .kb-supplement-question-popper.el-select-dropdown {
    max-width: calc(100vw - 32px) !important;
    box-sizing: border-box;
  }

  .kb-supplement-question-popper {
    .el-select-dropdown__item {
      height: auto;
      min-height: 40px;
      padding: 10px 12px;
      white-space: normal;
    }

    .kb-question-option {
      align-items: flex-start;
    }

    .kb-question-option-text {
      white-space: normal;
      word-break: break-word;
      line-height: 1.45;
      display: -webkit-box;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 3;
      overflow: hidden;
    }

    .kb-question-option-status {
      margin-top: 2px;
    }
  }

  .kb-supplement-cascader-popper {
    box-sizing: border-box;
    max-width: calc(100vw - 32px) !important;

    .el-cascader-panel {
      display: inline-flex;
      vertical-align: top;
      max-width: calc(100vw - 32px);
      overflow-x: auto;
      -webkit-overflow-scrolling: touch;
    }

    .el-cascader-menu {
      min-width: 130px !important;
      flex-shrink: 0;
    }

    .el-cascader-node__label {
      max-width: 220px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }
}

/* 桌面端：级联列宽适中 */
@media (min-width: 769px) {
  .kb-supplement-cascader-popper {
    box-sizing: border-box;

    .el-cascader-panel {
      display: inline-flex;
      vertical-align: top;
    }

    .el-cascader-menu {
      min-width: 160px;
      flex-shrink: 0;
    }
  }
}

.kb-supplement-question-select-wrap {
  .kb-supplement--none {
    color: #6366f1;
  }

  .kb-supplement--pending {
    color: #d97706;
  }

  .kb-supplement--enabled {
    color: #059669;
  }

  .kb-supplement--rejected {
    color: #dc2626;
  }

  .kb-supplement--withdrawn {
    color: #64748b;
  }

  .kb-supplement--failed {
    color: #dc2626;
  }

  .kb-supplement--default {
    color: #3b82f6;
  }

  .kb-supplement--manual {
    color: #6366f1;
  }
}
</style>
